package app.bonport

import app.bonport.data.AppJson
import app.bonport.data.Crypto
import app.bonport.data.Household
import app.bonport.data.Msg
import app.bonport.data.MsgType
import app.bonport.data.PairCode
import app.bonport.data.Place
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class CryptoTest {
    private val key = Crypto.newKey()

    @Test
    fun roundTrip() {
        val plain = """{"type":"sos","name":"Élodie","note":"ça va ? 🚨"}"""
        val enc = Crypto.encrypt(key, plain)
        assertTrue(enc.startsWith("1."))
        assertTrue("pas de texte en clair", !enc.contains("sos"))
        assertEquals(plain, Crypto.decrypt(key, enc))
    }

    @Test
    fun wrongKeyOrTamperedFails() {
        val enc = Crypto.encrypt(key, "secret")
        assertNull(Crypto.decrypt(Crypto.newKey(), enc))
        val tampered = enc.dropLast(2) + (if (enc.last() == 'A') "BB" else "AA")
        assertNull(Crypto.decrypt(key, tampered))
        assertNull(Crypto.decrypt(key, "n'importe quoi"))
    }

    @Test
    fun sameMessageEncryptsDifferently() {
        assertNotEquals(Crypto.encrypt(key, "x"), Crypto.encrypt(key, "x"))
    }

    @Test
    fun manyPlacesStayUnderNtfyLimit() {
        val places = (1..40).map { Place("id$it", "Lieu numéro $it", 48.8 + it / 100.0, 2.3 + it / 100.0, 150) }
        val msg = Msg(type = MsgType.PLACES, from = "abc", name = "Steven", at = 1L, places = places, placesUpdatedAt = 2L)
        val enc = Crypto.encrypt(key, AppJson.encodeToString(Msg.serializer(), msg))
        assertTrue("taille ${enc.length}", enc.length < 4000)
    }

    @Test
    fun pairCode() {
        val h = Household(PairCode.DEFAULT_SERVER, Crypto.newTopic(), key, 0)
        val decoded = PairCode.decode(PairCode.encode(h))!!
        assertEquals(h.copy(joinedAt = decoded.joinedAt), decoded)
        assertNull(PairCode.decode("BONPORT1|https://ntfy.sh|bp-abc|tropcourte"))
        assertNull(PairCode.decode("http://example.com"))
        assertNull(PairCode.decode("BONPORT1|http://ntfy.sh|${h.topic}|$key"))
    }
}
