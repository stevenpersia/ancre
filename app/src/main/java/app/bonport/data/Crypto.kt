package app.bonport.data

import java.io.ByteArrayOutputStream
import java.security.SecureRandom
import java.util.zip.Deflater
import java.util.zip.DeflaterOutputStream
import java.util.zip.InflaterInputStream
import javax.crypto.Cipher
import javax.crypto.spec.GCMParameterSpec
import javax.crypto.spec.SecretKeySpec

/**
 * Chiffrement de bout en bout (AES-256-GCM) avec la clé partagée du foyer :
 * le relais ntfy ne voit passer que du charabia.
 */
object Crypto {
    private val rnd = SecureRandom()
    private val encoder = java.util.Base64.getUrlEncoder().withoutPadding()
    private val decoder = java.util.Base64.getUrlDecoder()

    fun newKey(): String = b64(ByteArray(32).also(rnd::nextBytes))

    fun newTopic(): String {
        val alphabet = "abcdefghijkmnpqrstuvwxyz23456789"
        return "bp-" + (1..28).map { alphabet[rnd.nextInt(alphabet.length)] }.joinToString("")
    }

    fun isValidKey(key: String): Boolean =
        runCatching { decoder.decode(key).size == 32 }.getOrDefault(false)

    fun encrypt(key: String, plain: String): String {
        val compressed = ByteArrayOutputStream().also { bos ->
            DeflaterOutputStream(bos, Deflater(Deflater.BEST_COMPRESSION)).use { it.write(plain.toByteArray()) }
        }.toByteArray()
        val nonce = ByteArray(12).also(rnd::nextBytes)
        val cipher = Cipher.getInstance("AES/GCM/NoPadding")
        cipher.init(Cipher.ENCRYPT_MODE, SecretKeySpec(decoder.decode(key), "AES"), GCMParameterSpec(128, nonce))
        return "1." + b64(nonce + cipher.doFinal(compressed))
    }

    fun decrypt(key: String, text: String): String? = runCatching {
        if (!text.startsWith("1.")) return null
        val data = decoder.decode(text.substring(2))
        val cipher = Cipher.getInstance("AES/GCM/NoPadding")
        cipher.init(
            Cipher.DECRYPT_MODE,
            SecretKeySpec(decoder.decode(key), "AES"),
            GCMParameterSpec(128, data, 0, 12),
        )
        val compressed = cipher.doFinal(data, 12, data.size - 12)
        InflaterInputStream(compressed.inputStream()).use { it.readBytes() }.decodeToString()
    }.getOrNull()

    private fun b64(bytes: ByteArray) = encoder.encodeToString(bytes)
}

/** Code d'invitation (affiché en QR code) : BONPORT1|serveur|canal|clé */
object PairCode {
    const val DEFAULT_SERVER = "https://ntfy.sh"

    fun encode(h: Household) = "BONPORT1|${h.server}|${h.topic}|${h.key}"

    fun decode(raw: String): Household? {
        val parts = raw.trim().split("|")
        if (parts.size != 4 || parts[0] != "BONPORT1") return null
        val (_, server, topic, key) = parts
        if (!server.startsWith("https://") || topic.length < 10 || !Crypto.isValidKey(key)) return null
        return Household(server.trimEnd('/'), topic, key, System.currentTimeMillis())
    }
}
