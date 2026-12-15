package app.bonport

import android.service.quicksettings.Tile
import androidx.test.ext.junit.runners.AndroidJUnit4
import app.bonport.data.Store
import app.bonport.service.SosTileService
import app.bonport.ui.SosActivity
import org.junit.Assert.assertEquals
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.Robolectric
import org.robolectric.Shadows.shadowOf
import org.robolectric.annotation.Config

/** La tuile SOS des réglages rapides. */
@RunWith(AndroidJUnit4::class)
class SosTileTest {
    @Test
    @Config(sdk = [33])
    fun clickOpensCountdown() {
        val service = Robolectric.setupService(SosTileService::class.java)
        service.onClick()
        val started = shadowOf(org.robolectric.RuntimeEnvironment.getApplication()).nextStartedActivity
        assertEquals(SosActivity::class.java.name, started?.component?.className)
    }

    @Test
    @Config(sdk = [33])
    fun showsSosInProgress() {
        val service = Robolectric.setupService(SosTileService::class.java)
        Store.update { it.copy(mySosActive = false) }
        service.onStartListening()
        assertEquals(Tile.STATE_INACTIVE, service.qsTile.state)
        assertEquals("SOS", service.qsTile.label)

        Store.update { it.copy(mySosActive = true) }
        service.onStartListening()
        assertEquals(Tile.STATE_ACTIVE, service.qsTile.state)
        assertEquals("en cours", service.qsTile.subtitle)
    }
}
