package app.bonport.ui

import android.content.Intent
import android.widget.Toast
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import app.bonport.Actions
import app.bonport.Battery
import app.bonport.Fmt
import app.bonport.Places
import app.bonport.data.AppState
import app.bonport.data.MemberState
import app.bonport.data.PairCode
import app.bonport.data.Runtime

private val SosRed = Color(0xFFC62828)

@Composable
fun HomeScreen(s: AppState, modifier: Modifier, openSettings: () -> Unit, openPlaces: () -> Unit) {
    val ctx = LocalContext.current
    val now = rememberNow()
    val tick = rememberResumeTick()
    val connected by Runtime.connected.collectAsStateWithLifecycle()
    val missing = remember(tick) { setupItems(ctx).count { !it.ok } }
    var confirmSos by remember { mutableStateOf(false) }

    Column(
        modifier.fillMaxSize().verticalScroll(rememberScrollState()).padding(16.dp),
        verticalArrangement = Arrangement.spacedBy(12.dp),
    ) {
        s.activeSos?.let { sos ->
            Card(colors = CardDefaults.cardColors(containerColor = SosRed, contentColor = Color.White)) {
                Column(Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    Text("🚨 SOS de ${sos.name}", style = MaterialTheme.typography.titleLarge, fontWeight = FontWeight.Bold)
                    Text("Envoyé ${Fmt.ago(sos.at, now)}")
                    Text(sos.label?.let { "Position : $it" } ?: "Position en cours de récupération…")
                    Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                        if (sos.lat != null && sos.lng != null) {
                            Button(
                                onClick = { ctx.startActivity(Places.mapIntent(sos.lat, sos.lng, "SOS de ${sos.name}")) },
                                colors = ButtonDefaults.buttonColors(containerColor = Color.White, contentColor = SosRed),
                            ) { Text("Voir sur la carte") }
                        }
                        OutlinedButton(onClick = { Actions.stopAlarm(ctx) }) { Text("Couper le son", color = Color.White) }
                    }
                    TextButton(onClick = { Actions.dismissSos(ctx) }) { Text("C'est réglé : fermer l'alerte", color = Color.White) }
                }
            }
        }

        if (s.mySosActive) {
            Card(colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.errorContainer)) {
                Column(Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    Text("Ton alerte SOS est en cours", style = MaterialTheme.typography.titleMedium)
                    Button(onClick = { Actions.endSos(ctx) }) { Text("Tout va bien : annuler l'alerte") }
                }
            }
        }

        if (missing > 0) {
            Card(colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.tertiaryContainer)) {
                Column(Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    Text("⚠️ Configuration incomplète", style = MaterialTheme.typography.titleMedium)
                    Text("Il reste $missing autorisation(s) à donner, sinon des alertes peuvent se perdre.")
                    Button(onClick = openSettings) { Text("Terminer la configuration") }
                }
            }
        }

        val others = s.others
        if (others.isEmpty()) {
            Card {
                Column(
                    Modifier.padding(16.dp).fillMaxWidth(),
                    verticalArrangement = Arrangement.spacedBy(8.dp),
                    horizontalAlignment = Alignment.CenterHorizontally,
                ) {
                    Text("Invite ton/ta partenaire", style = MaterialTheme.typography.titleMedium)
                    Text("Installe Bon Port sur son téléphone, puis « Rejoindre : scanner le QR code » :")
                    s.household?.let { QrCode(PairCode.encode(it), 240.dp) }
                    OutlinedButton(onClick = {
                        val code = s.household?.let(PairCode::encode) ?: return@OutlinedButton
                        ctx.startActivity(
                            Intent.createChooser(
                                Intent(Intent.ACTION_SEND).setType("text/plain").putExtra(Intent.EXTRA_TEXT, code),
                                "Envoyer le code d'invitation",
                            ),
                        )
                    }) { Text("Envoyer le code par message") }
                }
            }
        }
        others.forEach { MemberCard(it, now, onLocate = { Actions.locate(ctx, it.id, it.name); Toast.makeText(ctx, "Demande envoyée à ${it.name}", Toast.LENGTH_SHORT).show() }) }

        if (s.places.isEmpty()) {
            Card {
                Column(Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    Text("Aucun lieu pour l'instant", style = MaterialTheme.typography.titleMedium)
                    Text("Ajoute la maison, l'école, le travail… pour être prévenus des arrivées et départs.")
                    Button(onClick = openPlaces) { Text("Ajouter un lieu") }
                }
            }
        }

        // Moi
        val (level, charging) = remember(now, tick) { Battery.read(ctx) }
        Card(colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.secondaryContainer)) {
            Column(Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(4.dp)) {
                Text("Toi (${s.myName})", style = MaterialTheme.typography.titleMedium)
                Text(batteryText(level, charging))
                s.myLastEvent?.let { Text("$it · ${Fmt.ago(s.myLastEventAt, now)}") }
                Text(
                    if (connected) "🟢 Relié au foyer" else "🟠 Connexion au relais en cours…",
                    style = MaterialTheme.typography.bodySmall,
                )
            }
        }

        Button(onClick = { Actions.arrived(ctx); Toast.makeText(ctx, "C'est envoyé 👍", Toast.LENGTH_SHORT).show() }, modifier = Modifier.fillMaxWidth()) {
            Text("👍 Je suis bien arrivé·e")
        }
        if (!s.mySosActive) {
            Button(
                onClick = { confirmSos = true },
                colors = ButtonDefaults.buttonColors(containerColor = SosRed),
                modifier = Modifier.fillMaxWidth().height(64.dp),
            ) { Text("🚨 SOS", style = MaterialTheme.typography.titleLarge) }
        }
        Spacer(Modifier.height(8.dp))
    }

    if (confirmSos) {
        AlertDialog(
            onDismissRequest = { confirmSos = false },
            title = { Text("Envoyer un SOS ?") },
            text = { Text("Le téléphone de l'autre va sonner fort (même en silencieux) avec ta position.") },
            confirmButton = {
                Button(
                    onClick = { confirmSos = false; Actions.sendSos(ctx) },
                    colors = ButtonDefaults.buttonColors(containerColor = SosRed),
                ) { Text("Envoyer le SOS") }
            },
            dismissButton = { TextButton(onClick = { confirmSos = false }) { Text("Annuler") } },
        )
    }
}

@Composable
private fun MemberCard(m: MemberState, now: Long, onLocate: () -> Unit) {
    val ctx = LocalContext.current
    Card {
        Column(Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(4.dp)) {
            Text(m.name, style = MaterialTheme.typography.titleLarge)
            Text(m.lastEvent?.let { "$it · ${Fmt.ago(m.lastEventAt, now)}" } ?: "Pas encore d'arrivée/départ")
            Text(batteryText(m.battery, m.charging) + " · nouvelles ${Fmt.ago(m.lastSeenAt, now)}", style = MaterialTheme.typography.bodyMedium)
            if (m.lat != null && m.lng != null) {
                Text("📍 ${m.locationLabel ?: "position"} · ${Fmt.ago(m.locationAt, now)}", style = MaterialTheme.typography.bodyMedium)
            }
            Spacer(Modifier.height(4.dp))
            Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                Button(onClick = onLocate) { Text("Où es-tu ?") }
                if (m.lat != null && m.lng != null) {
                    OutlinedButton(onClick = { ctx.startActivity(Places.mapIntent(m.lat, m.lng, m.name)) }) { Text("Carte") }
                }
            }
        }
    }
}

private fun batteryText(level: Int?, charging: Boolean?): String = when {
    level == null -> "🔋 batterie inconnue"
    charging == true -> "🔌 $level % (en charge)"
    level <= 15 -> "🪫 $level %"
    else -> "🔋 $level %"
}
