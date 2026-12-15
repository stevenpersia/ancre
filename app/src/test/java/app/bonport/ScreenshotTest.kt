package app.bonport

import android.graphics.Bitmap
import androidx.compose.ui.test.junit4.createAndroidComposeRule
import androidx.test.ext.junit.runners.AndroidJUnit4
import androidx.work.testing.WorkManagerTestInitHelper
import androidx.test.core.app.ApplicationProvider
import app.bonport.data.Household
import app.bonport.data.MemberState
import app.bonport.data.Place
import app.bonport.data.Store
import app.bonport.ui.AncreTheme
import app.bonport.ui.MainScaffold
import org.junit.Assume.assumeTrue
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.annotation.Config
import org.robolectric.annotation.GraphicsMode
import java.io.File

/** Capture de l'accueil (lancé seulement avec SHOTS=dossier). */
@RunWith(AndroidJUnit4::class)
@Config(sdk = [34], qualifiers = "w393dp-h852dp-xxhdpi")
@GraphicsMode(GraphicsMode.Mode.NATIVE)
class ScreenshotTest {
    @get:Rule
    val rule = createAndroidComposeRule<androidx.activity.ComponentActivity>()

    @Test
    fun home() {
        val out = System.getenv("SHOTS")
        assumeTrue(out != null)
        WorkManagerTestInitHelper.initializeTestWorkManager(ApplicationProvider.getApplicationContext())
        val now = System.currentTimeMillis()
        Store.update {
            it.copy(
                myName = "Steven",
                household = Household("https://ntfy.sh", "bp-test", "k", now),
                places = listOf(Place("1", "Maison", 0.0, 0.0), Place("2", "École", 0.0, 0.0), Place("3", "Travail", 0.0, 0.0)),
                members = mapOf(
                    "m" to MemberState(
                        "m", "Marie", lastSeenAt = now - 4 * 60_000, battery = 54, charging = false,
                        fromPlace = "Maison", fromAt = now - 23 * 60_000, toPlace = "École", toAt = now - 4 * 60_000,
                        lat = 1.0, lng = 1.0, locationAt = now - 4 * 60_000, locationLabel = "à École",
                    ),
                ),
            )
        }
        rule.setContent { AncreTheme { MainScaffold(Store.current) } }
        rule.waitForIdle()
        val view = rule.activity.window.decorView
        val bmp = Bitmap.createBitmap(view.width, view.height, Bitmap.Config.ARGB_8888)
        view.draw(android.graphics.Canvas(bmp))
        File(out!!).mkdirs()
        File(out, "home.png").outputStream().use { bmp.compress(Bitmap.CompressFormat.PNG, 100, it) }
    }

    @Test
    fun journal() {
        val out = System.getenv("SHOTS")
        assumeTrue(out != null)
        WorkManagerTestInitHelper.initializeTestWorkManager(ApplicationProvider.getApplicationContext())
        val now = System.currentTimeMillis()
        val m = 60_000L
        val log = listOf(
            app.bonport.data.LogEntry(now - 4 * m, "Marie", "✅ Arrivée : École"),
            app.bonport.data.LogEntry(now - 23 * m, "Marie", "🚗 Départ : Maison"),
            app.bonport.data.LogEntry(now - 30 * m, "Toi", "🚗 Départ : Maison (envoyé)"),
            app.bonport.data.LogEntry(now - 55 * m, "Marie", "🔋 Batterie faible : 14 %"),
            app.bonport.data.LogEntry(now - 70 * m, "Marie", "📍 a demandé ta position (envoyée)"),
            app.bonport.data.LogEntry(now - 26 * 60 * m, "Toi", "👍 « Bien arrivé·e » envoyé"),
            app.bonport.data.LogEntry(now - 27 * 60 * m, "Marie", "🔌 Téléphone en charge (12 %)"),
            app.bonport.data.LogEntry(now - 28 * 60 * m, "Marie", "🚨 SOS"),
            app.bonport.data.LogEntry(now - 28 * 60 * m + 5 * m, "Marie", "✅ SOS annulé : tout va bien"),
        )
        Store.update { it.copy(myName = "Steven", log = log.sortedByDescending { e -> e.at }) }
        rule.setContent {
            AncreTheme {
                androidx.compose.material3.Surface(color = app.bonport.ui.Ancre.Cream) {
                    app.bonport.ui.JournalScreen(Store.current, androidx.compose.ui.Modifier)
                }
            }
        }
        rule.waitForIdle()
        val view = rule.activity.window.decorView
        val bmp = Bitmap.createBitmap(view.width, view.height, Bitmap.Config.ARGB_8888)
        view.draw(android.graphics.Canvas(bmp))
        File(out!!).mkdirs()
        File(out, "journal.png").outputStream().use { bmp.compress(Bitmap.CompressFormat.PNG, 100, it) }
    }
}
