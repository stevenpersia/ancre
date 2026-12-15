package app.bonport

import android.Manifest
import android.app.Notification
import android.app.NotificationChannel
import android.app.NotificationManager
import android.app.PendingIntent
import android.content.Context
import android.content.Intent
import android.content.pm.PackageManager
import android.os.Build
import androidx.core.app.NotificationCompat
import androidx.core.app.NotificationManagerCompat
import androidx.core.content.ContextCompat
import app.bonport.service.ActionReceiver
import app.bonport.ui.MainActivity

object Notifier {
    const val CH_PLACES = "places"
    const val CH_BATTERY = "battery"
    const val CH_LOCATION = "location"
    const val CH_SOS = "sos"
    const val CH_INFO = "info"
    const val CH_SERVICE = "service"

    const val ID_SERVICE = 1
    const val ID_SOS = 2

    fun createChannels(ctx: Context) {
        val nm = ctx.getSystemService(NotificationManager::class.java)
        val channels = listOf(
            NotificationChannel(CH_PLACES, "Arrivées et départs", NotificationManager.IMPORTANCE_HIGH),
            NotificationChannel(CH_BATTERY, "Batterie", NotificationManager.IMPORTANCE_HIGH),
            NotificationChannel(CH_LOCATION, "Positions partagées", NotificationManager.IMPORTANCE_DEFAULT),
            NotificationChannel(CH_SOS, "SOS", NotificationManager.IMPORTANCE_HIGH).apply {
                description = "Alerte SOS de l'autre : sonne même en silencieux"
                setSound(null, null) // l'app fait sonner l'alarme elle-même
                enableVibration(true)
                setBypassDnd(true)
                lockscreenVisibility = Notification.VISIBILITY_PUBLIC
            },
            NotificationChannel(CH_INFO, "Informations", NotificationManager.IMPORTANCE_LOW),
            NotificationChannel(CH_SERVICE, "Service en arrière-plan", NotificationManager.IMPORTANCE_MIN).apply {
                description = "Notification permanente obligatoire : tu peux la masquer ici."
                setShowBadge(false)
            },
        )
        nm.createNotificationChannels(channels)
    }

    fun openApp(ctx: Context): PendingIntent = PendingIntent.getActivity(
        ctx, 0,
        Intent(ctx, MainActivity::class.java).addFlags(Intent.FLAG_ACTIVITY_SINGLE_TOP or Intent.FLAG_ACTIVITY_CLEAR_TOP),
        PendingIntent.FLAG_IMMUTABLE or PendingIntent.FLAG_UPDATE_CURRENT,
    )

    private fun mapPending(ctx: Context, req: Int, lat: Double, lng: Double, label: String): PendingIntent =
        PendingIntent.getActivity(ctx, req, Places.mapIntent(lat, lng, label), PendingIntent.FLAG_IMMUTABLE or PendingIntent.FLAG_UPDATE_CURRENT)

    fun action(ctx: Context, req: Int, action: String, extra: String? = null): PendingIntent =
        PendingIntent.getBroadcast(
            ctx, req,
            Intent(ctx, ActionReceiver::class.java).setAction(action).putExtra("extra", extra),
            PendingIntent.FLAG_IMMUTABLE or PendingIntent.FLAG_UPDATE_CURRENT,
        )

    private fun canNotify(ctx: Context) =
        Build.VERSION.SDK_INT < 33 ||
            ContextCompat.checkSelfPermission(ctx, Manifest.permission.POST_NOTIFICATIONS) == PackageManager.PERMISSION_GRANTED

    private fun post(ctx: Context, id: Int, n: Notification) {
        if (!canNotify(ctx)) return
        try {
            NotificationManagerCompat.from(ctx).notify(id, n)
        } catch (_: SecurityException) {
        }
    }

    fun cancel(ctx: Context, id: Int) = NotificationManagerCompat.from(ctx).cancel(id)

    fun idFor(memberId: String, kind: String) = (memberId + kind).hashCode() and 0x7fffffff or 0x100

    /** Notification simple, avec bouton « Voir sur la carte » si on a une position. */
    fun event(
        ctx: Context, channel: String, id: Int, title: String, text: String,
        lat: Double? = null, lng: Double? = null, mapLabel: String = title,
        extraAction: NotificationCompat.Action? = null,
    ) {
        val b = NotificationCompat.Builder(ctx, channel)
            .setSmallIcon(R.drawable.ic_notif)
            .setColor(0xFF1F5FAD.toInt())
            .setContentTitle(title)
            .setContentText(text)
            .setStyle(NotificationCompat.BigTextStyle().bigText(text))
            .setContentIntent(openApp(ctx))
            .setAutoCancel(true)
            .setPriority(if (channel == CH_INFO) NotificationCompat.PRIORITY_LOW else NotificationCompat.PRIORITY_HIGH)
        if (lat != null && lng != null) {
            b.addAction(0, "Voir sur la carte", mapPending(ctx, id, lat, lng, mapLabel))
        }
        extraAction?.let(b::addAction)
        post(ctx, id, b.build())
    }

    fun sos(ctx: Context, name: String, text: String, lat: Double?, lng: Double?) {
        val b = NotificationCompat.Builder(ctx, CH_SOS)
            .setSmallIcon(R.drawable.ic_notif)
            .setColor(0xFFC62828.toInt())
            .setContentTitle("🚨 SOS de $name")
            .setContentText(text)
            .setStyle(NotificationCompat.BigTextStyle().bigText(text))
            .setCategory(NotificationCompat.CATEGORY_ALARM)
            .setPriority(NotificationCompat.PRIORITY_MAX)
            .setVisibility(NotificationCompat.VISIBILITY_PUBLIC)
            .setContentIntent(openApp(ctx))
            .setDeleteIntent(action(ctx, 11, ActionReceiver.STOP_ALARM))
            .setOngoing(true)
            .addAction(0, "Arrêter l'alarme", action(ctx, 10, ActionReceiver.STOP_ALARM))
        if (lat != null && lng != null) b.addAction(0, "Voir sur la carte", mapPending(ctx, ID_SOS, lat, lng, "SOS de $name"))
        post(ctx, ID_SOS, b.build())
    }

    fun serviceNotification(ctx: Context): Notification =
        NotificationCompat.Builder(ctx, CH_SERVICE)
            .setSmallIcon(R.drawable.ic_notif)
            .setContentTitle("Bon Port veille")
            .setContentText("Prêt à recevoir les alertes du foyer")
            .setContentIntent(openApp(ctx))
            .setOngoing(true)
            .setSilent(true)
            .setPriority(NotificationCompat.PRIORITY_MIN)
            .build()

    fun sendingNotification(ctx: Context): Notification =
        NotificationCompat.Builder(ctx, CH_SERVICE)
            .setSmallIcon(R.drawable.ic_notif)
            .setContentTitle("Envoi d'une alerte…")
            .setSilent(true)
            .build()
}
