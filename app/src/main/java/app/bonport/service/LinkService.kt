package app.bonport.service

import android.app.Service
import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import android.content.IntentFilter
import android.content.pm.ServiceInfo
import android.location.LocationManager
import android.net.ConnectivityManager
import android.net.Network
import android.os.BatteryManager
import android.os.Build
import android.os.IBinder
import androidx.core.content.ContextCompat
import app.bonport.Notifier
import app.bonport.data.AppJson
import app.bonport.data.MsgType
import app.bonport.data.Runtime
import app.bonport.data.Store
import app.bonport.geo.Geofences
import app.bonport.net.Ntfy
import app.bonport.net.NtfyEvent
import app.bonport.net.Sender
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.cancel
import kotlinx.coroutines.channels.Channel
import kotlinx.coroutines.isActive
import kotlinx.coroutines.launch
import kotlinx.coroutines.withTimeoutOrNull
import okhttp3.Call
import java.io.IOException

/**
 * Service permanent : reste connecté au canal ntfy du foyer pour recevoir les alertes
 * en temps réel, et surveille la batterie.
 */
class LinkService : Service() {
    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.IO)
    private var loop: Job? = null
    @Volatile private var call: Call? = null
    private val kick = Channel<Unit>(Channel.CONFLATED)
    private var netCallback: ConnectivityManager.NetworkCallback? = null

    private val batteryReceiver = object : BroadcastReceiver() {
        override fun onReceive(c: Context, i: Intent) {
            val level = i.getIntExtra(BatteryManager.EXTRA_LEVEL, -1)
            val scale = i.getIntExtra(BatteryManager.EXTRA_SCALE, 100)
            if (level < 0 || scale <= 0) return
            val plugged = i.getIntExtra(BatteryManager.EXTRA_PLUGGED, 0) != 0
            onBattery(level * 100 / scale, plugged)
        }
    }

    private val providersReceiver = object : BroadcastReceiver() {
        override fun onReceive(c: Context, i: Intent) = Geofences.onProvidersChanged(c)
    }

    override fun onBind(intent: Intent?): IBinder? = null

    override fun onCreate() {
        super.onCreate()
        Store.init(this)
        ContextCompat.registerReceiver(this, batteryReceiver, IntentFilter(Intent.ACTION_BATTERY_CHANGED), ContextCompat.RECEIVER_NOT_EXPORTED)
        Geofences.rememberLocationState(this)
        ContextCompat.registerReceiver(this, providersReceiver, IntentFilter(LocationManager.PROVIDERS_CHANGED_ACTION), ContextCompat.RECEIVER_NOT_EXPORTED)
        val cm = getSystemService(ConnectivityManager::class.java)
        netCallback = object : ConnectivityManager.NetworkCallback() {
            override fun onAvailable(network: Network) {
                kick.trySend(Unit)
            }
        }.also { runCatching { cm.registerDefaultNetworkCallback(it) } }
    }

    override fun onStartCommand(intent: Intent?, flags: Int, startId: Int): Int {
        val n = Notifier.serviceNotification(this)
        if (Build.VERSION.SDK_INT >= 34) {
            startForeground(Notifier.ID_SERVICE, n, ServiceInfo.FOREGROUND_SERVICE_TYPE_REMOTE_MESSAGING)
        } else {
            startForeground(Notifier.ID_SERVICE, n)
        }
        if (Store.current.household == null) {
            stopSelf()
            return START_NOT_STICKY
        }
        if (loop?.isActive != true) loop = scope.launch { listen() }
        return START_STICKY
    }

    private suspend fun listen() {
        var backoff = 2_000L
        val topic = Store.current.household?.topic
        while (scope.isActive) {
            val h = Store.current.household ?: break
            if (h.topic != topic) break
            try {
                val s = Store.current
                // Reprend là où on s'était arrêté (ntfy garde les messages 12 h).
                val since = maxOf(s.lastMsgTime - 5, h.joinedAt / 1000 - 60)
                val c = Ntfy.stream(h, since).also { call = it }
                c.execute().use { resp ->
                    if (!resp.isSuccessful) throw IOException("HTTP ${resp.code}")
                    Runtime.connected.value = true
                    backoff = 2_000L
                    val src = resp.body!!.source()
                    while (!src.exhausted()) {
                        val line = src.readUtf8Line() ?: break
                        if (line.isBlank()) continue
                        val ev = runCatching { AppJson.decodeFromString(NtfyEvent.serializer(), line) }.getOrNull() ?: continue
                        if (ev.event == "message") {
                            runCatching { MessageHandler.onEvent(applicationContext, h, ev) }
                        }
                    }
                }
            } catch (_: Exception) {
            }
            Runtime.connected.value = false
            if (!scope.isActive) break
            withTimeoutOrNull(backoff) { kick.receive() }
            backoff = (backoff * 2).coerceAtMost(60_000L)
        }
    }

    private fun onBattery(level: Int, charging: Boolean) {
        val s = Store.current
        if (s.household == null) return
        val threshold = s.settings.batteryThreshold
        when {
            charging -> if (s.batteryLowSent || s.batteryCriticalSent) {
                Store.update { it.copy(batteryLowSent = false, batteryCriticalSent = false) }
                sendBattery("charging")
            }
            level <= 5 && !s.batteryCriticalSent -> {
                Store.update { it.copy(batteryLowSent = true, batteryCriticalSent = true) }
                sendBattery("critical")
                Store.log("Toi", "🪫 Batterie presque vide ($level %) : alerte envoyée")
            }
            level <= threshold && !s.batteryLowSent -> {
                Store.update { it.copy(batteryLowSent = true) }
                sendBattery("low")
                Store.log("Toi", "🔋 Batterie faible ($level %) : alerte envoyée")
            }
            level > threshold + 5 && (s.batteryLowSent || s.batteryCriticalSent) ->
                Store.update { it.copy(batteryLowSent = false, batteryCriticalSent = false) }
        }
    }

    private fun sendBattery(level: String) =
        Sender.send(this, Sender.base(this, MsgType.BATTERY).copy(level = level), urgent = level == "critical")

    override fun onDestroy() {
        Runtime.connected.value = false
        call?.cancel()
        scope.cancel()
        runCatching { unregisterReceiver(batteryReceiver) }
        runCatching { unregisterReceiver(providersReceiver) }
        netCallback?.let { cb -> runCatching { getSystemService(ConnectivityManager::class.java).unregisterNetworkCallback(cb) } }
        super.onDestroy()
    }

    companion object {
        fun start(ctx: Context) {
            Store.init(ctx)
            if (Store.current.household == null) return
            try {
                ContextCompat.startForegroundService(ctx, Intent(ctx, LinkService::class.java))
            } catch (_: Exception) {
                // Android refuse parfois un démarrage depuis l'arrière-plan : on réessaiera.
            }
        }

        fun stop(ctx: Context) {
            ctx.stopService(Intent(ctx, LinkService::class.java))
        }
    }
}
