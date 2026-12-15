package app.bonport

import app.bonport.data.AppJson
import app.bonport.data.Crypto
import app.bonport.data.Household
import app.bonport.data.Msg
import app.bonport.data.MsgType
import app.bonport.data.PairCode
import app.bonport.net.Ntfy
import app.bonport.net.NtfyEvent
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Assume.assumeTrue
import org.junit.Test

/** Aller-retour réel via ntfy.sh (lancé seulement avec LIVE_NTFY=1). */
class NtfyLiveTest {
    @Test
    fun publishAndReceive() {
        assumeTrue(System.getenv("LIVE_NTFY") == "1")
        val h = Household(PairCode.DEFAULT_SERVER, Crypto.newTopic(), Crypto.newKey(), System.currentTimeMillis())
        val msg = Msg(type = MsgType.GEO, from = "a1", name = "Test", at = System.currentTimeMillis(), placeName = "Maison", transition = "enter")
        assertTrue(Ntfy.publish(h, Crypto.encrypt(h.key, AppJson.encodeToString(Msg.serializer(), msg))))

        Ntfy.stream(h, h.joinedAt / 1000 - 5).execute().use { resp ->
            assertTrue(resp.isSuccessful)
            val src = resp.body!!.source()
            while (true) {
                val line = src.readUtf8Line() ?: error("flux terminé")
                val ev = AppJson.decodeFromString(NtfyEvent.serializer(), line)
                if (ev.event != "message") continue
                val back = AppJson.decodeFromString(Msg.serializer(), Crypto.decrypt(h.key, ev.message!!)!!)
                assertEquals(msg, back)
                break
            }
        }
    }
}
