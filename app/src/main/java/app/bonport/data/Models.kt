package app.bonport.data

import kotlinx.serialization.Serializable
import kotlinx.serialization.json.Json

val AppJson = Json {
    ignoreUnknownKeys = true
    encodeDefaults = false
    explicitNulls = false
}

/** Le « foyer » : un canal ntfy secret et la clé qui chiffre tout ce qui y passe. */
@Serializable
data class Household(
    val server: String,
    val topic: String,
    val key: String,
    val joinedAt: Long,
)

/** Un lieu surveillé (maison, école, travail…). [members] vide = tout le monde. */
@Serializable
data class Place(
    val id: String,
    val name: String,
    val lat: Double,
    val lng: Double,
    val radius: Int = 150,
    val members: List<String> = emptyList(),
    val notifyEnter: Boolean = true,
    val notifyExit: Boolean = true,
)

/** Ce qu'on sait d'un membre du foyer, d'après ses derniers messages. */
@Serializable
data class MemberState(
    val id: String,
    val name: String,
    val lastSeenAt: Long = 0,
    val battery: Int? = null,
    val charging: Boolean? = null,
    val lastEvent: String? = null,
    val lastEventAt: Long = 0,
    val lat: Double? = null,
    val lng: Double? = null,
    val accuracy: Float? = null,
    val locationAt: Long = 0,
    val locationLabel: String? = null,
    // Trajet : dernier lieu quitté → dernier lieu atteint
    val fromPlace: String? = null,
    val fromAt: Long = 0,
    val toPlace: String? = null,
    val toAt: Long = 0,
)

/** Une version plus récente d'Ancre, trouvée sur GitHub. */
@Serializable
data class UpdateInfo(
    val code: Int,
    val name: String,
    val notes: String,
    val url: String,
    val size: Long,
)

@Serializable
data class LogEntry(val at: Long, val who: String, val text: String)

@Serializable
data class Settings(
    val batteryThreshold: Int = 15,
    val autoShareLocation: Boolean = true,
)

@Serializable
data class ActiveSos(
    val from: String,
    val name: String,
    val at: Long,
    val lat: Double? = null,
    val lng: Double? = null,
    val label: String? = null,
)

@Serializable
data class AppState(
    val myId: String = "",
    val myName: String = "",
    val household: Household? = null,
    val members: Map<String, MemberState> = emptyMap(),
    val places: List<Place> = emptyList(),
    val placesUpdatedAt: Long = 0,
    val log: List<LogEntry> = emptyList(),
    val settings: Settings = Settings(),
    // Suivi interne
    val lastMsgTime: Long = 0,
    val seenIds: List<String> = emptyList(),
    val batteryLowSent: Boolean = false,
    val batteryCriticalSent: Boolean = false,
    val lastGeoEvents: Map<String, Long> = emptyMap(),
    val myLastEvent: String? = null,
    val myLastEventAt: Long = 0,
    val activeSos: ActiveSos? = null,
    val mySosActive: Boolean = false,
    // Mon propre trajet (d'après mes entrées / sorties de lieux)
    val myFromPlace: String? = null,
    val myFromAt: Long = 0,
    val myToPlace: String? = null,
    val myToAt: Long = 0,
    /** Dernier « Bien arrivé·e » envoyé (les widgets passent au vert une minute). */
    val arrivedSentAt: Long = 0,
    /** Lieux déjà déclarés à Android (pour ne pas les redéclarer sans raison). */
    val geoSig: String? = null,
    val geoSyncedAt: Long = 0,
    // Mises à jour de l'app (publiées sur GitHub)
    val update: UpdateInfo? = null,
    val updateCheckedAt: Long = 0,
    val updateNotifiedCode: Int = 0,
) {
    val others: List<MemberState> get() = members.values.filter { it.id != myId }.sortedBy { it.name }

    /** Moi, vu comme un membre (pour afficher mon trajet comme celui de l'autre). */
    val me: MemberState
        get() = MemberState(
            id = myId, name = myName, lastEvent = myLastEvent, lastEventAt = myLastEventAt,
            fromPlace = myFromPlace, fromAt = myFromAt, toPlace = myToPlace, toAt = myToAt,
        )
}

/** Où en est un membre : arrivé quelque part, parti de quelque part, ou on ne sait pas. */
val MemberState.arrived: Boolean get() = toPlace != null && toAt >= fromAt

/** Message échangé entre les téléphones (chiffré avant de partir sur ntfy). */
@Serializable
data class Msg(
    val v: Int = 1,
    val type: String,
    val from: String,
    val name: String,
    val at: Long,
    val battery: Int? = null,
    val charging: Boolean? = null,
    val placeId: String? = null,
    val placeName: String? = null,
    val transition: String? = null,
    val lat: Double? = null,
    val lng: Double? = null,
    val acc: Float? = null,
    val fixAt: Long? = null,
    val label: String? = null,
    val level: String? = null,
    val to: String? = null,
    val places: List<Place>? = null,
    val placesUpdatedAt: Long? = null,
)

object MsgType {
    const val HELLO = "hello"
    const val PLACES = "places"
    const val GEO = "geo"
    const val ARRIVED = "arrived"
    const val BATTERY = "battery"
    const val LOCATE = "locate"
    const val LOCATION = "location"
    const val SOS = "sos"
    const val SOS_END = "sos_end"
    const val STATUS = "status"
    const val TEST = "test"
}
