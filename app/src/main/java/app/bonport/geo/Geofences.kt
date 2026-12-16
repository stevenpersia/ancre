package app.bonport.geo

import android.annotation.SuppressLint
import android.app.PendingIntent
import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import android.location.Location
import android.location.LocationManager
import androidx.core.location.LocationManagerCompat
import androidx.work.CoroutineWorker
import androidx.work.ExistingWorkPolicy
import androidx.work.OneTimeWorkRequestBuilder
import androidx.work.WorkManager
import androidx.work.WorkerParameters
import androidx.work.workDataOf
import app.bonport.Places
import app.bonport.data.AppState
import app.bonport.data.MsgType
import app.bonport.data.Place
import app.bonport.data.Runtime
import app.bonport.data.Store
import app.bonport.net.Sender
import com.google.android.gms.location.Geofence
import com.google.android.gms.location.GeofencingEvent
import com.google.android.gms.location.GeofencingRequest
import com.google.android.gms.location.LocationServices
import java.util.concurrent.TimeUnit

/** Enregistre les lieux auprès d'Android : il nous réveille quand on y entre / en sort. */
object Geofences {
    private fun pendingIntent(ctx: Context): PendingIntent = PendingIntent.getBroadcast(
        ctx, 0, Intent(ctx, GeofenceReceiver::class.java),
        PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_MUTABLE,
    )

    /**
     * Redéclarer les lieux remet à zéro ce qu'Android sait de nous : il peut alors annoncer
     * d'un coup des « départs » de tous les lieux où l'on n'est pas. On ne le fait donc que
     * si quelque chose a changé ([force] après un redémarrage ou le retour de la localisation,
     * quand Android a lui-même oublié les lieux), ou au plus une fois par jour par sécurité.
     */
    @SuppressLint("MissingPermission")
    fun sync(ctx: Context, force: Boolean = false) {
        val app = ctx.applicationContext
        val s0 = Store.current
        val sig = signature(app, s0)
        val now = System.currentTimeMillis()
        if (!force && sig != null && sig == s0.geoSig && now - s0.geoSyncedAt < 24 * 3_600_000L) {
            if (Runtime.geofencesActive.value == null) Runtime.geofencesActive.value = true
            return
        }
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
                    .addOnSuccessListener {
                        Runtime.geofencesActive.value = true
                        Store.update { st -> st.copy(geoSig = sig, geoSyncedAt = System.currentTimeMillis()) }
                    }
                    .addOnFailureListener { Runtime.geofencesActive.value = false }
            } catch (_: SecurityException) {
                Runtime.geofencesActive.value = false
            }
        }
    }

    /** Résumé des lieux à surveiller ; null si rien à surveiller ou s'il manque une autorisation. */
    private fun signature(ctx: Context, s: AppState): String? {
        if (s.household == null || !Perms.fine(ctx) || !Perms.background(ctx)) return null
        val mine = s.places.filter { it.members.isEmpty() || s.myId in it.members }.take(90)
        if (mine.isEmpty()) return null
        return mine.sortedBy { it.id }.joinToString("|") { "${it.id},${it.lat},${it.lng},${it.radius}" }.hashCode().toString()
    }

    private var locationOn: Boolean? = null

    /** La localisation vient d'être activée ou coupée. Android oublie les lieux quand on la coupe. */
    fun onProvidersChanged(ctx: Context) {
        val lm = ctx.getSystemService(LocationManager::class.java) ?: return
        val on = LocationManagerCompat.isLocationEnabled(lm)
        val before = locationOn
        locationOn = on
        if (on && before == false) sync(ctx, force = true)
    }

    /** À appeler quand on commence à écouter les changements de localisation. */
    fun rememberLocationState(ctx: Context) {
        val lm = ctx.getSystemService(LocationManager::class.java) ?: return
        locationOn = LocationManagerCompat.isLocationEnabled(lm)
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
        val loc = event.triggeringLocation
        for (g in event.triggeringGeofences.orEmpty()) {
            val place = Store.current.places.firstOrNull { it.id == g.requestId } ?: continue
            val where = loc?.let { GeoCheck.where(place, it.latitude, it.longitude, it.accuracy) } ?: GeoCheck.Where.UNSURE
            when {
                // Position nette qui confirme : on prévient tout de suite.
                where == GeoCheck.expected(enter) -> GeoCheck.apply(context, place, enter, now, loc)
                // Position nette qui contredit : rebond du GPS, on ignore.
                where != GeoCheck.Where.UNSURE -> GeoCheck.cancel(context, place.id)
                // Position floue (en intérieur, Wi-Fi…) : on revérifie dans 2 minutes.
                else -> GeoVerifyWorker.enqueue(context, place.id, enter, now, attempt = 1)
            }
        }
    }
}

/**
 * Filtre anti « faux départs / fausses arrivées ».
 * En intérieur, la position estimée par Wi-Fi ou antennes peut sauter de 100 à 300 m :
 * Android croit alors qu'on est sorti d'un lieu puis qu'on y est revenu.
 */
object GeoCheck {
    enum class Where { INSIDE, OUTSIDE, UNSURE }

    fun expected(enter: Boolean) = if (enter) Where.INSIDE else Where.OUTSIDE

    /** Où est-on par rapport au lieu, compte tenu de la précision de la position ? */
    fun classify(distance: Float, accuracy: Float, radius: Int): Where = when {
        distance + accuracy <= radius + 30 -> Where.INSIDE // même dans le pire cas, on est dedans
        distance - accuracy > radius -> Where.OUTSIDE // même dans le meilleur cas, on est dehors
        else -> Where.UNSURE
    }

    fun where(place: Place, lat: Double, lng: Double, accuracy: Float): Where =
        classify(Places.distance(lat, lng, place.lat, place.lng), accuracy, place.radius)

    /** Dernier recours, quand la position reste floue : on se fie au centre estimé. */
    fun bestGuess(place: Place, lat: Double, lng: Double): Where =
        if (Places.distance(lat, lng, place.lat, place.lng) <= place.radius) Where.INSIDE else Where.OUTSIDE

    /**
     * Ce changement contredit-il ce qu'on sait déjà ?
     * - arrivée à un lieu où l'on est déjà ;
     * - départ d'un lieu où l'on n'est pas (Android en annonce parfois toute une série d'un coup,
     *   par exemple la nuit, alors qu'on n'a pas bougé de chez soi).
     */
    fun isDuplicate(s: AppState, place: Place, enter: Boolean): Boolean {
        val atPlace = s.myToPlace == place.name && s.myToAt >= s.myFromAt
        if (enter) return atPlace
        val unknown = s.myToPlace == null && s.myFromPlace == null
        return !atPlace && !unknown
    }

    fun cancel(ctx: Context, placeId: String) {
        runCatching { WorkManager.getInstance(ctx).cancelUniqueWork(GeoVerifyWorker.name(placeId)) }
    }

    /** Enregistre l'arrivée / le départ et prévient l'autre téléphone. */
    fun apply(ctx: Context, place: Place, enter: Boolean, at: Long, loc: Location?) {
        cancel(ctx, place.id)
        val s = Store.current
        if (isDuplicate(s, place, enter)) return
        val key = "${place.id}:${if (enter) "in" else "out"}"
        // Anti-rebond : pas deux fois le même événement en 10 min.
        if (at - (s.lastGeoEvents[key] ?: 0) < 10 * 60_000) return
        val text = if (enter) "✅ Arrivée : ${place.name}" else "🚗 Départ : ${place.name}"
        Store.update {
            it.copy(
                lastGeoEvents = it.lastGeoEvents + (key to at),
                myLastEvent = text, myLastEventAt = at,
            ).let { st ->
                if (enter) st.copy(myToPlace = place.name, myToAt = at)
                else st.copy(myFromPlace = place.name, myFromAt = at, myToPlace = null, myToAt = 0)
            }
        }
        if (if (enter) !place.notifyEnter else !place.notifyExit) return
        Sender.send(
            ctx,
            Sender.base(ctx, MsgType.GEO).copy(
                at = at,
                placeId = place.id, placeName = place.name,
                transition = if (enter) "enter" else "exit",
                lat = loc?.latitude, lng = loc?.longitude, acc = loc?.accuracy,
            ),
            urgent = true,
        )
        Store.log("Toi", "$text (envoyé)", at)
    }
}

/** Revérifie une arrivée / un départ douteux avec une position fraîche. */
class GeoVerifyWorker(ctx: Context, params: WorkerParameters) : CoroutineWorker(ctx, params) {
    override suspend fun doWork(): Result {
        Store.init(applicationContext)
        val placeId = inputData.getString("place") ?: return Result.success()
        val enter = inputData.getBoolean("enter", true)
        val at = inputData.getLong("at", System.currentTimeMillis())
        val attempt = inputData.getInt("attempt", 1)
        val place = Store.current.places.firstOrNull { it.id == placeId } ?: return Result.success()
        val loc = LocationHelper.current(applicationContext)
        var where = loc?.let { GeoCheck.where(place, it.latitude, it.longitude, it.accuracy) } ?: GeoCheck.Where.UNSURE
        if (where == GeoCheck.Where.UNSURE) {
            if (attempt < MAX_ATTEMPTS) {
                enqueue(applicationContext, placeId, enter, at, attempt + 1)
                return Result.success()
            }
            // Toujours flou après plusieurs essais : on tranche avec le centre estimé (ou on fait confiance à Android).
            where = loc?.let { GeoCheck.bestGuess(place, it.latitude, it.longitude) } ?: GeoCheck.expected(enter)
        }
        if (where == GeoCheck.expected(enter)) GeoCheck.apply(applicationContext, place, enter, at, loc)
        return Result.success()
    }

    companion object {
        const val MAX_ATTEMPTS = 3

        fun name(placeId: String) = "geo-verify-$placeId"

        fun enqueue(ctx: Context, placeId: String, enter: Boolean, at: Long, attempt: Int) {
            val req = OneTimeWorkRequestBuilder<GeoVerifyWorker>()
                .setInitialDelay(2, TimeUnit.MINUTES)
                .setInputData(workDataOf("place" to placeId, "enter" to enter, "at" to at, "attempt" to attempt))
                .build()
            // Un nouvel événement pour ce lieu remplace la vérification en cours (sortie puis retour = rebond).
            WorkManager.getInstance(ctx).enqueueUniqueWork(name(placeId), ExistingWorkPolicy.REPLACE, req)
        }
    }
}
