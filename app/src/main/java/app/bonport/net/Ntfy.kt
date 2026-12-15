package app.bonport.net

import app.bonport.data.Household
import kotlinx.serialization.Serializable
import okhttp3.Call
import okhttp3.MediaType.Companion.toMediaType
import okhttp3.OkHttpClient
import okhttp3.Request
import okhttp3.RequestBody.Companion.toRequestBody
import java.util.concurrent.TimeUnit

/** Relais ntfy (https://ntfy.sh) : publier un message, écouter le canal du foyer. */
object Ntfy {
    private val http = OkHttpClient.Builder()
        .connectTimeout(20, TimeUnit.SECONDS)
        .readTimeout(30, TimeUnit.SECONDS)
        .writeTimeout(30, TimeUnit.SECONDS)
        .build()

    // ntfy envoie un « keepalive » toutes les 45 s : au-delà de 2 min sans rien, on reconnecte.
    private val streamHttp = http.newBuilder().readTimeout(120, TimeUnit.SECONDS).build()

    fun publish(h: Household, body: String): Boolean {
        val req = Request.Builder()
            .url("${h.server}/${h.topic}")
            .header("User-Agent", "BonPort")
            .post(body.toRequestBody("text/plain".toMediaType()))
            .build()
        http.newCall(req).execute().use { return it.isSuccessful }
    }

    fun stream(h: Household, sinceSeconds: Long): Call = streamHttp.newCall(
        Request.Builder()
            .url("${h.server}/${h.topic}/json?since=$sinceSeconds")
            .header("User-Agent", "BonPort")
            .build()
    )
}

@Serializable
data class NtfyEvent(
    val id: String = "",
    val time: Long = 0,
    val event: String = "",
    val message: String? = null,
)
