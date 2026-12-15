package app.bonport.geo

import android.annotation.SuppressLint
import android.app.PendingIntent
import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import app.bonport.data.MsgType
import app.bonport.data.Runtime
import app.bonport.data.Store
import app.bonport.net.Sender
import com.google.android.gms.location.Geofence
import com.google.android.gms.location.GeofencingEvent
import com.google.android.gms.location.GeofencingRequest
import com.google.android.gms.location.LocationServices

/** Enregistre les lieux auprès d'Android : il nous réveille quand on y entre / en sort. */
object Geofences {
    private fun pendingIntent(ctx: Context): PendingIntent = PendingIntent.getBroadcast(
        ctx, 0, Intent(ctx, GeofenceReceiver::class.java),
        PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_MUTABLE,
    )

    @SuppressLint("MissingPermission")
    fun sync(ctx: Context) {
        val app = ctx.applicationContext
        val client = LocationServices.getGeofencingClient(app)
        val pi = pendingIntent(app)
        client.removeGeofences(pi).addOnCompleteListener {
            val s = Store.current
            val mine = s.places.filter { it.members.isEmpty() || s.myId in it.members }.take(90)
            if (s.household == null || mine.isEmpty()) {
                Runtime.geofencesActive.value = null
                return@addOnCompleteListener
            }
            if (!Perms.fine(app) || !Perms.background(app)) {
                Runtime.geofencesActive.value = false
                return@addOnCompleteListener
            }
            val request = GeofencingRequest.Builder()
                .setInitialTrigger(0)
                .addGeofences(mine.map {
                    Geofence.Builder()
                        .setRequestId(it.id)
                        .setCircularRegion(it.lat, it.lng, it.radius.toFloat())
                        .setExpirationDuration(Geofence.NEVER_EXPIRE)
                        .setTransitionTypes(Geofence.GEOFENCE_TRANSITION_ENTER or Geofence.GEOFENCE_TRANSITION_EXIT)
                        .setNotificationResponsiveness(30_000)
                        .build()
                })
                .build()
            try {
                client.addGeofences(request, pi)
                    .addOnSuccessListener { Runtime.geofencesActive.value = true }
                    .addOnFailureListener { Runtime.geofencesActive.value = false }
            } catch (_: SecurityException) {
                Runtime.geofencesActive.value = false
            }
        }
    }
}

class GeofenceReceiver : BroadcastReceiver() {
    override fun onReceive(context: Context, intent: Intent) {
        Store.init(context)
        val event = GeofencingEvent.fromIntent(intent) ?: return
        if (event.hasError()) return
        val enter = when (event.geofenceTransition) {
            Geofence.GEOFENCE_TRANSITION_ENTER -> true
            Geofence.GEOFENCE_TRANSITION_EXIT -> false
            else -> return
        }
        val now = System.currentTimeMillis()
        for (g in event.triggeringGeofences.orEmpty()) {
            val s = Store.current
            val place = s.places.firstOrNull { it.id == g.requestId } ?: continue
            val key = "${place.id}:${if (enter) "in" else "out"}"
            // Anti-rebond : pas deux fois le même événement en 10 min (GPS qui hésite en bordure).
            if (now - (s.lastGeoEvents[key] ?: 0) < 10 * 60_000) continue
            val text = if (enter) "✅ Arrivée : ${place.name}" else "🚗 Départ : ${place.name}"
            Store.update {
                it.copy(
                    lastGeoEvents = it.lastGeoEvents + (key to now),
                    myLastEvent = text, myLastEventAt = now,
                ).let { st ->
                    if (enter) st.copy(myToPlace = place.name, myToAt = now)
                    else st.copy(myFromPlace = place.name, myFromAt = now, myToPlace = null, myToAt = 0)
                }
            }
            if (if (enter) !place.notifyEnter else !place.notifyExit) continue
            val loc = event.triggeringLocation
            Sender.send(
                context,
                Sender.base(context, MsgType.GEO).copy(
                    placeId = place.id, placeName = place.name,
                    transition = if (enter) "enter" else "exit",
                    lat = loc?.latitude, lng = loc?.longitude, acc = loc?.accuracy,
                ),
                urgent = true,
            )
            Store.log("Toi", "$text (envoyé)")
        }
    }
}
