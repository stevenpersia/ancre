package app.bonport

import android.content.Context
import app.bonport.data.ActiveSos
import app.bonport.data.Crypto
import app.bonport.data.Household
import app.bonport.data.MsgType
import app.bonport.data.PairCode
import app.bonport.data.Place
import app.bonport.data.Store
import app.bonport.geo.Geofences
import app.bonport.geo.LocationHelper
import app.bonport.net.Sender
import app.bonport.service.LinkService
import kotlinx.coroutines.launch

/** Les actions de l'utilisateur, appelées par l'interface et les boutons des notifications. */
object Actions {
    fun createHousehold(ctx: Context) {
        val h = Household(PairCode.DEFAULT_SERVER, Crypto.newTopic(), Crypto.newKey(), System.currentTimeMillis())
        joinWith(ctx, h)
    }

    fun joinWith(ctx: Context, h: Household) {
        Store.update {
            it.copy(household = h, members = emptyMap(), lastMsgTime = 0, seenIds = emptyList(), activeSos = null, mySosActive = false)
        }
        Store.log("Toi", "Foyer rejoint")
        LinkService.start(ctx)
        Geofences.sync(ctx)
        Sender.send(ctx, Sender.base(ctx, MsgType.HELLO))
    }

    fun leave(ctx: Context) {
        LinkService.stop(ctx)
        Store.update {
            it.copy(household = null, members = emptyMap(), places = emptyList(), placesUpdatedAt = 0, activeSos = null, mySosActive = false)
        }
        Geofences.sync(ctx)
    }

    fun rename(ctx: Context, name: String) {
        Store.update { it.copy(myName = name.trim()) }
        if (Store.current.household != null) Sender.send(ctx, Sender.base(ctx, MsgType.STATUS))
    }

    fun savePlaces(ctx: Context, places: List<Place>) {
        val now = System.currentTimeMillis()
        Store.update { it.copy(places = places, placesUpdatedAt = now) }
        Geofences.sync(ctx)
        broadcastPlaces(ctx)
    }

    fun broadcastPlaces(ctx: Context) {
        val s = Store.current
        Sender.send(ctx, Sender.base(ctx, MsgType.PLACES).copy(places = s.places, placesUpdatedAt = s.placesUpdatedAt))
    }

    fun locate(ctx: Context, memberId: String, name: String) {
        Sender.send(ctx, Sender.base(ctx, MsgType.LOCATE).copy(to = memberId), urgent = true)
        Store.log("Toi", "« Où es-tu ? » envoyé à $name")
    }

    /** Envoie ma position (réponse à « Où es-tu ? », ou après un SOS). */
    fun shareLocation(ctx: Context, to: String?, onDone: (() -> Unit)? = null) {
        BonPortApp.scope.launch {
            val loc = LocationHelper.current(ctx)
            val base = Sender.base(ctx, MsgType.LOCATION).copy(to = to)
            val msg = if (loc != null) {
                base.copy(
                    lat = loc.latitude, lng = loc.longitude, acc = loc.accuracy, fixAt = loc.time,
                    label = Places.describe(loc.latitude, loc.longitude, Store.current.places),
                )
            } else {
                base.copy(label = "position indisponible (localisation coupée ?)")
            }
            Sender.send(ctx, msg, urgent = true)
            onDone?.invoke()
        }
    }

    fun arrived(ctx: Context) {
        BonPortApp.scope.launch { arrivedNow(ctx) }
    }

    /** Version qui attend la fin (pour les widgets, dont le travail doit finir avant de rendre la main). */
    suspend fun arrivedNow(ctx: Context) {
        val loc = LocationHelper.current(ctx)
        val label = loc?.let { Places.describe(it.latitude, it.longitude, Store.current.places) }
        Sender.send(
            ctx,
            Sender.base(ctx, MsgType.ARRIVED).copy(lat = loc?.latitude, lng = loc?.longitude, acc = loc?.accuracy, label = label),
            urgent = true,
        )
        val now = System.currentTimeMillis()
        Store.update {
            it.copy(myLastEvent = "👍 Bien arrivé·e" + (label?.let { l -> " ($l)" } ?: ""), myLastEventAt = now, arrivedSentAt = now)
        }
        Store.log("Toi", "👍 « Bien arrivé·e » envoyé")
        // Les widgets restent verts une minute, puis reviennent à l'orange.
        app.bonport.widget.Widgets.refreshLater(ctx, app.bonport.widget.Widgets.SENT_MS + 1_000)
    }

    fun sendSos(ctx: Context) {
        Store.update { it.copy(mySosActive = true) }
        Store.log("Toi", "🚨 SOS envoyé")
        // Tout de suite, sans attendre le GPS…
        Sender.send(ctx, Sender.base(ctx, MsgType.SOS), urgent = true)
        // …puis la position précise dès qu'elle est connue.
        shareLocation(ctx, null)
    }

    fun endSos(ctx: Context) {
        Store.update { it.copy(mySosActive = false) }
        Store.log("Toi", "✅ SOS annulé")
        Sender.send(ctx, Sender.base(ctx, MsgType.SOS_END), urgent = true)
    }

    fun stopAlarm(ctx: Context) {
        SosAlarm.stop()
        Notifier.cancel(ctx, Notifier.ID_SOS)
        val sos = Store.current.activeSos ?: return
        Notifier.event(
            ctx, Notifier.CH_INFO, Notifier.idFor(sos.from, "sos-seen"),
            "🚨 SOS de ${sos.name} (${Fmt.time(sos.at)})", sos.label ?: "Ouvre Ancre pour voir sa position",
            sos.lat, sos.lng, "SOS de ${sos.name}",
        )
    }

    fun dismissSos(ctx: Context) {
        stopAlarm(ctx)
        Store.update { it.copy(activeSos = null) }
    }

    fun test(ctx: Context) {
        Sender.send(ctx, Sender.base(ctx, MsgType.TEST), urgent = true)
        Store.log("Toi", "🔔 Notification de test envoyée")
    }

    internal fun sosFrom(from: String, name: String, at: Long, lat: Double?, lng: Double?, label: String?) =
        ActiveSos(from, name, at, lat, lng, label)
}
