package app.bonport

import android.content.Context
import android.content.Intent
import android.net.Uri
import android.os.BatteryManager
import app.bonport.data.Place
import java.text.SimpleDateFormat
import java.util.Calendar
import java.util.Date
import java.util.Locale
import kotlin.math.roundToInt

object Battery {
    /** (niveau en %, en charge ?) */
    fun read(ctx: Context): Pair<Int?, Boolean?> {
        val bm = ctx.getSystemService(Context.BATTERY_SERVICE) as? BatteryManager ?: return null to null
        val level = bm.getIntProperty(BatteryManager.BATTERY_PROPERTY_CAPACITY).takeIf { it in 0..100 }
        return level to bm.isCharging
    }
}

object Fmt {
    private val hm = SimpleDateFormat("HH:mm", Locale.FRANCE)
    private val dayHm = SimpleDateFormat("d MMM à HH:mm", Locale.FRANCE)

    fun ago(at: Long, now: Long = System.currentTimeMillis()): String {
        if (at <= 0) return "jamais"
        val min = (now - at) / 60_000
        return when {
            min < 1 -> "à l'instant"
            min < 60 -> "il y a $min min"
            min < 6 * 60 -> "il y a ${min / 60} h ${(min % 60).toString().padStart(2, '0')}"
            isToday(at, now) -> "aujourd'hui à ${hm.format(Date(at))}"
            isToday(at + 86_400_000, now) -> "hier à ${hm.format(Date(at))}"
            else -> "le ${dayHm.format(Date(at))}"
        }
    }

    fun time(at: Long): String = hm.format(Date(at))

    /** Une durée en minutes : « 19 min », « 1 h 05 ». */
    fun duration(min: Long): String = if (min < 60) "$min min" else "${min / 60} h ${(min % 60).toString().padStart(2, '0')}"

    /** Version courte pour les coins de cartes : « il y a 4 min », « il y a 3 h », « 12 déc. ». */
    fun short(at: Long, now: Long = System.currentTimeMillis()): String {
        if (at <= 0) return "jamais"
        val min = (now - at) / 60_000
        return when {
            min < 1 -> "à l'instant"
            min < 60 -> "il y a $min min"
            min < 24 * 60 -> "il y a ${min / 60} h"
            else -> SimpleDateFormat("d MMM", Locale.FRANCE).format(Date(at))
        }
    }

    fun today(now: Long = System.currentTimeMillis()): String =
        SimpleDateFormat("EEEE d MMMM", Locale.FRANCE).format(Date(now)).replaceFirstChar { it.uppercase() }

    fun dateTime(at: Long, now: Long = System.currentTimeMillis()): String =
        if (isToday(at, now)) hm.format(Date(at)) else dayHm.format(Date(at))

    private fun isToday(at: Long, now: Long): Boolean {
        val a = Calendar.getInstance().apply { timeInMillis = at }
        val b = Calendar.getInstance().apply { timeInMillis = now }
        return a.get(Calendar.YEAR) == b.get(Calendar.YEAR) && a.get(Calendar.DAY_OF_YEAR) == b.get(Calendar.DAY_OF_YEAR)
    }

    fun distance(m: Float): String =
        if (m < 1000) "${(m / 10).roundToInt() * 10} m"
        else String.format(Locale.FRANCE, "%.1f km", m / 1000)
}

object Places {
    fun distance(lat1: Double, lng1: Double, lat2: Double, lng2: Double): Float {
        val r = FloatArray(1)
        android.location.Location.distanceBetween(lat1, lng1, lat2, lng2, r)
        return r[0]
    }

    /** « à Maison », « à 1,2 km de Travail »… */
    fun describe(lat: Double, lng: Double, places: List<Place>): String {
        val nearest = places.minByOrNull { distance(lat, lng, it.lat, it.lng) }
            ?: return "position partagée"
        val d = distance(lat, lng, nearest.lat, nearest.lng)
        return when {
            d <= nearest.radius -> "à ${nearest.name}"
            d < 100_000 -> "à ${Fmt.distance(d)} de ${nearest.name}"
            else -> "loin des lieux enregistrés"
        }
    }

    fun mapIntent(lat: Double, lng: Double, label: String): Intent =
        Intent(Intent.ACTION_VIEW, Uri.parse("geo:$lat,$lng?q=$lat,$lng(${Uri.encode(label)})"))
            .addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
}
