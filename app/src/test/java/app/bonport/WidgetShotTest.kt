package app.bonport

import android.graphics.Bitmap
import android.graphics.Canvas
import android.view.View
import android.widget.FrameLayout
import androidx.compose.ui.unit.DpSize
import androidx.compose.ui.unit.dp
import androidx.glance.appwidget.ExperimentalGlanceRemoteViewsApi
import androidx.glance.appwidget.GlanceAppWidget
import androidx.glance.appwidget.compose
import androidx.test.core.app.ApplicationProvider
import androidx.test.ext.junit.runners.AndroidJUnit4
import app.bonport.data.ActiveSos
import app.bonport.data.Household
import app.bonport.data.MemberState
import app.bonport.data.Store
import app.bonport.widget.ActionsWidget
import app.bonport.widget.ArrivedWidget
import app.bonport.widget.BigWidget
import app.bonport.widget.DuoWidget
import app.bonport.widget.MiniWidget
import app.bonport.widget.SosWidget
import app.bonport.widget.StatusWidget
import kotlinx.coroutines.runBlocking
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.annotation.Config
import org.robolectric.annotation.GraphicsMode
import java.io.File

/**
 * Dessine chaque widget comme le ferait l'écran d'accueil.
 * Vérifie qu'ils se construisent ; avec SHOTS=dossier, enregistre aussi les images.
 */
@RunWith(AndroidJUnit4::class)
@Config(sdk = [34], qualifiers = "xhdpi")
@GraphicsMode(GraphicsMode.Mode.NATIVE)
class WidgetShotTest {
    private val ctx get() = ApplicationProvider.getApplicationContext<android.content.Context>()

    private fun setup(alert: Boolean = false) {
        val bm = ctx.getSystemService(android.os.BatteryManager::class.java)
        org.robolectric.Shadows.shadowOf(bm).setIntProperty(android.os.BatteryManager.BATTERY_PROPERTY_CAPACITY, 81)
        val now = System.currentTimeMillis()
        val t = java.util.Calendar.getInstance().apply { set(java.util.Calendar.HOUR_OF_DAY, 8); set(java.util.Calendar.MINUTE, 31) }.timeInMillis
        Store.update {
            it.copy(
                myName = "Steven",
                household = Household("https://ntfy.sh", "bp-test", "k", now),
                members = mapOf(
                    "m" to MemberState(
                        "m", "Marie", lastSeenAt = t + 4 * 60_000, battery = if (alert) 4 else 54, charging = false,
                        fromPlace = "Maison", fromAt = t - 19 * 60_000, toPlace = "École", toAt = t,
                    ),
                ),
                myFromPlace = "Maison", myFromAt = t + 9 * 60_000, myToPlace = null, myToAt = 0,
                activeSos = null, mySosActive = false, arrivedSentAt = 0,
            )
        }
    }

    @OptIn(ExperimentalGlanceRemoteViewsApi::class)
    private fun render(widget: GlanceAppWidget, w: Int, h: Int, name: String) {
        val views = runBlocking { widget.compose(ctx, size = DpSize(w.dp, h.dp)) }
        val parent = FrameLayout(ctx)
        val view: View = views.apply(ctx, parent)
        val d = ctx.resources.displayMetrics.density
        val pw = (w * d).toInt()
        val ph = (h * d).toInt()
        view.measure(View.MeasureSpec.makeMeasureSpec(pw, View.MeasureSpec.EXACTLY), View.MeasureSpec.makeMeasureSpec(ph, View.MeasureSpec.EXACTLY))
        view.layout(0, 0, pw, ph)
        val bmp = Bitmap.createBitmap(pw, ph, Bitmap.Config.ARGB_8888)
        view.draw(Canvas(bmp))
        // Le widget dessine bien quelque chose (pas une image vide).
        var opaque = 0
        for (x in 0 until pw step 4) for (y in 0 until ph step 4) if (bmp.getPixel(x, y) ushr 24 != 0) opaque++
        assertTrue("$name est vide", opaque > 10)
        System.getenv("SHOTS")?.let { out ->
            File(out).mkdirs()
            File(out, "$name.png").outputStream().use { bmp.compress(Bitmap.CompressFormat.PNG, 100, it) }
        }
    }

    @Test
    fun all() {
        setup()
        render(StatusWidget(), 344, 168, "widget_status")
        render(ActionsWidget(), 344, 76, "widget_actions")
        render(DuoWidget(), 344, 168, "widget_duo")
        render(SosWidget(), 76, 76, "widget_sos")
        render(ArrivedWidget(), 76, 76, "widget_arrived")
        render(MiniWidget(), 164, 76, "widget_mini")
        render(BigWidget(), 164, 168, "widget_big")
    }

    @Test
    fun justSent() {
        setup()
        Store.update { it.copy(arrivedSentAt = System.currentTimeMillis()) }
        render(ArrivedWidget(), 76, 76, "sent_arrived")
        render(ActionsWidget(), 344, 76, "sent_actions")
        render(DuoWidget(), 344, 168, "sent_duo")
    }

    @Test
    fun alerts() {
        setup(alert = true)
        render(BigWidget(), 164, 168, "alert_battery_big")
        Store.update { it.copy(activeSos = ActiveSos("m", "Marie", System.currentTimeMillis(), label = "à 300 m de École")) }
        render(StatusWidget(), 344, 168, "alert_sos_status")
        render(MiniWidget(), 164, 76, "alert_sos_mini")
        render(DuoWidget(), 344, 168, "alert_sos_duo")
        render(BigWidget(), 164, 168, "alert_sos_big")
    }
}
