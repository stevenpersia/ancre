package app.bonport.ui

import android.os.Bundle
import androidx.activity.ComponentActivity
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.safeDrawingPadding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import app.bonport.Actions
import app.bonport.data.Store
import kotlinx.coroutines.delay

/**
 * Ouvert par les widgets : compte à rebours de 5 s avant d'envoyer le SOS,
 * pour qu'un appui par erreur (dans la poche…) puisse être annulé.
 */
class SosActivity : ComponentActivity() {
    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        // S'affiche par-dessus l'écran de verrouillage : un SOS ne doit pas attendre le code.
        if (android.os.Build.VERSION.SDK_INT >= 27) setShowWhenLocked(true)
        enableEdgeToEdge()
        Store.init(this)
        setContent { AncreTheme { SosScreen(onClose = { finish() }) } }
    }
}

@Composable
fun SosScreen(onClose: () -> Unit, seconds: Int = 5) {
    val s by Store.state.collectAsStateWithLifecycle()
    val ctx = androidx.compose.ui.platform.LocalContext.current
    var left by rememberSaveable { mutableIntStateOf(seconds) }
    var sent by rememberSaveable { mutableStateOf(false) }
    val partner = s.others.firstOrNull()?.name ?: "l'autre"

    // Pas de foyer : rien à envoyer.
    if (s.household == null) {
        Panel(Color.White) {
            Title("Ancre n'est pas encore configuré", Ancre.Ink)
            Body("Ouvre l'app pour créer ou rejoindre votre foyer.", Ancre.Muted)
            Button(onClick = onClose, shape = RoundedCornerShape(18.dp), modifier = Modifier.fillMaxWidth().height(56.dp)) { Text("Fermer") }
        }
        return
    }

    // Un SOS est déjà en cours (envoyé ici ou ailleurs).
    if (s.mySosActive || sent) {
        Panel(Ancre.Red) {
            Title("SOS envoyé", Color.White)
            Body("Le téléphone de $partner sonne avec ta position. Il continuera jusqu'à ce que $partner le coupe.", Color.White)
            Button(
                onClick = { Actions.endSos(ctx); onClose() },
                colors = ButtonDefaults.buttonColors(containerColor = Color.White, contentColor = Ancre.Red),
                shape = RoundedCornerShape(18.dp),
                modifier = Modifier.fillMaxWidth().height(58.dp),
            ) { Text("Tout va bien : annuler l'alerte", fontSize = 16.sp, fontWeight = FontWeight.SemiBold) }
            OutlinedButton(
                onClick = onClose, shape = RoundedCornerShape(18.dp), border = BorderStroke(1.5.dp, Color.White),
                modifier = Modifier.fillMaxWidth().height(52.dp),
            ) { Text("Fermer", color = Color.White) }
        }
        return
    }

    LaunchedEffect(Unit) {
        while (left > 0) {
            delay(1000)
            left--
        }
        Actions.sendSos(ctx)
        sent = true
    }

    Panel(Color.White) {
        Title("SOS dans…", Ancre.Ink)
        Box(Modifier.size(150.dp).clip(CircleShape).background(Ancre.Red), contentAlignment = Alignment.Center) {
            Text("$left", fontFamily = Grotesk, fontWeight = FontWeight.Bold, fontSize = 72.sp, color = Color.White)
        }
        Body("Le téléphone de $partner va sonner fort, même en silencieux, avec ta position.", Ancre.Muted)
        Button(
            onClick = onClose,
            colors = ButtonDefaults.buttonColors(containerColor = Ancre.Ink, contentColor = Color.White),
            shape = RoundedCornerShape(18.dp),
            modifier = Modifier.fillMaxWidth().height(64.dp),
        ) { Text("Annuler", fontSize = 18.sp, fontWeight = FontWeight.SemiBold) }
        OutlinedButton(
            onClick = { left = 0 },
            shape = RoundedCornerShape(18.dp), border = BorderStroke(2.dp, Ancre.RedBorder),
            modifier = Modifier.fillMaxWidth().height(52.dp),
        ) { Text("Envoyer maintenant", color = Ancre.Red, fontWeight = FontWeight.SemiBold) }
    }
}

@Composable
private fun Panel(bg: Color, content: @Composable () -> Unit) {
    Box(Modifier.fillMaxSize().background(bg).safeDrawingPadding().padding(28.dp), contentAlignment = Alignment.Center) {
        Column(
            Modifier.fillMaxWidth(),
            horizontalAlignment = Alignment.CenterHorizontally,
            verticalArrangement = Arrangement.spacedBy(20.dp),
        ) { content() }
    }
}

@Composable
private fun Title(text: String, color: Color) =
    Text(text, fontFamily = Grotesk, fontWeight = FontWeight.Bold, fontSize = 30.sp, color = color, textAlign = TextAlign.Center)

@Composable
private fun Body(text: String, color: Color) =
    Text(text, fontSize = 16.sp, color = color, textAlign = TextAlign.Center)
