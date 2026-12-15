package app.bonport

import app.bonport.data.UpdateInfo
import app.bonport.update.Updater
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Assume.assumeTrue
import org.junit.Test

/** Lecture des versions publiées sur GitHub. */
class UpdaterTest {
    private val sample = """
        {
          "tag_name": "v1.0.12",
          "name": "Ancre 1.0.12",
          "draft": false,
          "prerelease": false,
          "body": "Mises à jour intégrées\n\nDétails…\n\nCo-Authored-By: Claude <x@y>\nClaude-Session: https://example",
          "assets": [
            {"name": "Ancre.apk", "browser_download_url": "https://github.com/stevenpersia/ancre/releases/download/v1.0.12/Ancre.apk", "size": 2900000, "other": 1}
          ],
          "unknown_field": true
        }
    """.trimIndent()

    @Test
    fun parsesRelease() {
        val u = Updater.parse(sample)!!
        assertEquals(12, u.code)
        assertEquals("1.0.12", u.name)
        assertEquals(2_900_000L, u.size)
        assertTrue(u.url.endsWith("/Ancre.apk"))
        assertEquals("Mises à jour intégrées\n\nDétails…", u.notes)
    }

    @Test
    fun ignoresDraftsAndReleasesWithoutApk() {
        assertNull(Updater.parse(sample.replace("\"draft\": false", "\"draft\": true")))
        assertNull(Updater.parse("""{"tag_name": "v1.0.3", "assets": []}"""))
    }

    @Test
    fun versionCodeFromTag() {
        assertEquals(8, Updater.codeOf("v1.0.8"))
        assertEquals(123, Updater.codeOf("1.0.123"))
        assertNull(Updater.codeOf("latest"))
    }

    @Test
    fun onlyNewerVersionsCount() {
        val current = BuildConfig.VERSION_CODE
        assertTrue(Updater.isNewer(UpdateInfo(current + 1, "", "", "", 0)))
        assertFalse(Updater.isNewer(UpdateInfo(current, "", "", "", 0)))
        assertFalse(Updater.isNewer(null))
    }

    /** Interroge le vrai GitHub (seulement avec LIVE_GITHUB=1). */
    @Test
    fun liveLatestRelease() {
        assumeTrue(System.getenv("LIVE_GITHUB") == "1")
        val req = okhttp3.Request.Builder().url("https://api.github.com/repos/${Updater.REPO}/releases/latest")
            .header("User-Agent", "Ancre").build()
        okhttp3.OkHttpClient().newCall(req).execute().use { r ->
            assertTrue("GitHub répond ${r.code}", r.isSuccessful)
            val u = Updater.parse(r.body!!.string())
            println("Dernière version publiée : $u")
            assertTrue(u != null && u.code > 5)
        }
    }
}
