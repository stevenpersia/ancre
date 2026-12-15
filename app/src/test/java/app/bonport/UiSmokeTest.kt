package app.bonport

import android.content.Context
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.junit4.createAndroidComposeRule
import androidx.compose.ui.test.onAllNodesWithText
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performScrollTo
import androidx.compose.ui.test.performTextInput
import androidx.test.core.app.ApplicationProvider
import androidx.test.ext.junit.runners.AndroidJUnit4
import androidx.work.testing.WorkManagerTestInitHelper
import app.bonport.data.AppJson
import app.bonport.data.Crypto
import app.bonport.data.Msg
import app.bonport.data.MsgType
import app.bonport.data.Place
import app.bonport.data.Store
import app.bonport.net.NtfyEvent
import app.bonport.service.MessageHandler
import app.bonport.ui.MainActivity
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.annotation.Config

/** Parcours complet des écrans sur un Android simulé (Robolectric). */
@RunWith(AndroidJUnit4::class)
@Config(sdk = [34], qualifiers = "w411dp-h891dp-xhdpi")
class UiSmokeTest {
    @get:Rule
    val rule = createAndroidComposeRule<MainActivity>()

    private val ctx: Context get() = ApplicationProvider.getApplicationContext()

    @Before
    fun setUp() {
        WorkManagerTestInitHelper.initializeTestWorkManager(ctx)
    }

    private var n = 0
    private fun receive(msg: Msg) {
        val h = Store.current.household!!
        val ev = NtfyEvent(id = "m${n++}", time = System.currentTimeMillis() / 1000, event = "message",
            message = Crypto.encrypt(h.key, AppJson.encodeToString(Msg.serializer(), msg)))
        MessageHandler.onEvent(ctx, h, ev)
        rule.waitForIdle()
    }

    @Test
    fun onboardingThenEveryScreen() {
        rule.onNodeWithText("Ton prénom").performTextInput("Steven")
        rule.onNodeWithText("Continuer").performClick()
        rule.onNodeWithText("Créer notre foyer").performClick()
        rule.waitForIdle()
        assertNotNull(Store.current.household)
        rule.onNodeWithText("Invite ton/ta partenaire").assertIsDisplayed()

        // L'autre téléphone rejoint et envoie des nouvelles.
        val now = System.currentTimeMillis()
        val base = Msg(type = MsgType.HELLO, from = "marie1", name = "Marie", at = now, battery = 80, charging = false)
        receive(base)
        val maison = Place("p1", "Maison", 48.85, 2.35)
        receive(base.copy(type = MsgType.PLACES, places = listOf(maison), placesUpdatedAt = now))
        assertEquals(listOf(maison), Store.current.places)
        receive(base.copy(type = MsgType.GEO, placeId = "p1", placeName = "Maison", transition = "enter", lat = 48.85, lng = 2.35))
        receive(base.copy(type = MsgType.BATTERY, battery = 14, level = "low"))
        receive(base.copy(type = MsgType.LOCATION, battery = 14, lat = 48.851, lng = 2.351, acc = 12f, label = "à Maison", to = Store.current.myId))
        rule.onNodeWithText("Marie").assertIsDisplayed()
        rule.onNodeWithText("✅ Arrivée : Maison", substring = true).assertIsDisplayed()
        rule.onNodeWithText("🪫 14 %", substring = true).assertIsDisplayed()

        // SOS reçu, puis annulé.
        receive(base.copy(type = MsgType.SOS, lat = 48.85, lng = 2.35, label = "à Maison"))
        rule.onNodeWithText("🚨 SOS de Marie").assertIsDisplayed()
        rule.onNodeWithText("Couper le son").performClick()
        receive(base.copy(type = MsgType.SOS_END))
        assertTrue(rule.onAllNodesWithText("🚨 SOS de Marie").fetchSemanticsNodes().isEmpty())

        // Mes propres actions.
        rule.onNodeWithText("Où es-tu ?").performClick()
        rule.onNodeWithText("👍 Je suis bien arrivé·e").performScrollTo().performClick()
        rule.onNodeWithText("🚨 SOS").performScrollTo().performClick()
        rule.onNodeWithText("Envoyer le SOS").performClick()
        rule.waitForIdle()
        assertTrue(Store.current.mySosActive)
        rule.onNodeWithText("Tout va bien : annuler l'alerte").performClick()
        rule.waitForIdle()

        // Lieux
        rule.onNodeWithText("Lieux").performClick()
        rule.onNodeWithText("Maison").assertIsDisplayed()
        rule.onNodeWithText("Ajouter un lieu", useUnmergedTree = true).performClick()
        rule.onNodeWithText("Nouveau lieu").assertIsDisplayed()
        rule.onNodeWithText("Annuler").performClick()

        // Journal
        rule.onNodeWithText("Journal").performClick()
        assertTrue(rule.onAllNodesWithText("✅ SOS annulé").fetchSemanticsNodes().isNotEmpty())
        assertTrue(Store.current.log.any { it.who == "Marie" && it.text == "🔋 Batterie faible : 14 %" })

        // Réglages
        rule.onNodeWithText("Réglages").performClick()
        rule.onNodeWithText("Pour que tout marche en arrière-plan").assertIsDisplayed()
        rule.onNodeWithText("Afficher le QR code d'invitation").performScrollTo().performClick()
        rule.onNodeWithText("Inviter dans le foyer").assertIsDisplayed()
        rule.onNodeWithText("Fermer").performClick()
        rule.onNodeWithText("Quitter le foyer").performScrollTo().performClick()
        rule.onNodeWithText("Quitter").performClick()
        rule.waitForIdle()
        assertEquals(null, Store.current.household)
        rule.onNodeWithText("Créer notre foyer").assertIsDisplayed()
    }
}
