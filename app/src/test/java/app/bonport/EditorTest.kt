package app.bonport

import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.test.onNodeWithText
import androidx.test.ext.junit.runners.AndroidJUnit4
import app.bonport.data.AppState
import app.bonport.data.Place
import app.bonport.ui.PlaceEditor
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.annotation.Config

/** La fenêtre « Nouveau lieu » doit se stabiliser (un bouton dans le champ de recherche la faisait boucler). */
@RunWith(AndroidJUnit4::class)
@Config(sdk = [34], qualifiers = "w411dp-h891dp-xhdpi")
class EditorTest {
    @get:Rule
    val rule = createComposeRule()

    @Test
    fun editorSettles() {
        rule.setContent { PlaceEditor(Place("x", "", 0.0, 0.0), AppState(myId = "me", myName = "Steven"), onDismiss = {}, onSave = {}) }
        rule.onNodeWithText("Nouveau lieu").assertExists()
        rule.onNodeWithText("Pour qui ?").assertExists()
    }
}
