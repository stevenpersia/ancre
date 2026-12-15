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
}
