package app.bonport.ui

import android.content.Intent
import android.widget.Toast
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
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
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.shadow
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import app.bonport.Actions
import app.bonport.Battery
import app.bonport.Fmt
import app.bonport.Places
import app.bonport.data.AppState
import app.bonport.data.MemberState
import app.bonport.data.PairCode
import app.bonport.data.Runtime
import app.bonport.data.arrived

private val Btn = RoundedCornerShape(14.dp)
private val BigBtn = RoundedCornerShape(18.dp)

@Composable
fun HomeScreen(s: AppState, modifier: Modifier, openSettings: () -> Unit, openPlaces: () -> Unit) {
    val ctx = LocalContext.current
    val now = rememberNow()
    val tick = rememberResumeTick()
    val connected by Runtime.connected.collectAsStateWithLifecycle()
    val missing = remember(tick) { setupItems(ctx).count { !it.ok && !it.optional } }
    var confirmSos by remember { mutableStateOf(false) }
    val (myLevel, myCharging) = remember(now, tick) { Battery.read(ctx) }
    val others = s.others

    Column(modifier.fillMaxSize()) {
        Column(
            Modifier.weight(1f).verticalScroll(rememberScrollState()).padding(start = 20.dp, end = 20.dp, top = 24.dp, bottom = 12.dp),
            verticalArrangement = Arrangement.spacedBy(18.dp),
        ) {
            Column(verticalArrangement = Arrangement.spacedBy(2.dp)) {
                Text(Fmt.today(now), fontSize = 14.sp, color = Ancre.Muted)
                Text("Bonjour ${s.myName}", style = MaterialTheme.typography.headlineMedium)
            }

            s.activeSos?.let { sos ->
                Card(colors = CardDefaults.cardColors(containerColor = Color(0xFFC62828), contentColor = Color.White), shape = RoundedCornerShape(26.dp)) {
                    Column(Modifier.padding(20.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                        Text("SOS de ${sos.name}", style = MaterialTheme.typography.titleLarge)
                        Text("Envoyé ${Fmt.ago(sos.at, now)}")
                        Text(sos.label?.let { "Position : $it" } ?: "Position en cours de récupération…")
                        Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                            if (sos.lat != null && sos.lng != null) {
                                Button(
                                    onClick = { ctx.startActivity(Places.mapIntent(sos.lat, sos.lng, "SOS de ${sos.name}")) },
                                    colors = ButtonDefaults.buttonColors(containerColor = Color.White, contentColor = Color(0xFFC62828)),
                                    shape = Btn,
                                ) { Text("Voir sur la carte") }
                            }
                            OutlinedButton(onClick = { Actions.stopAlarm(ctx) }, shape = Btn, border = BorderStroke(1.5.dp, Color.White)) {
                                Text("Couper le son", color = Color.White)
                            }
                        }
                        TextButton(onClick = { Actions.dismissSos(ctx) }) { Text("C'est réglé : fermer l'alerte", color = Color.White) }
                    }
                }
            }

            UpdateBanner(s)

            if (s.mySosActive) {
                Notice(Color(0xFFFFE4E4), "Ton alerte SOS est en cours", null, "Tout va bien : annuler l'alerte") { Actions.endSos(ctx) }
            }
            if (missing > 0) {
                Notice(
                    Color(0xFFFFF0D6), "Configuration incomplète",
                    "Il reste $missing autorisation(s) à donner, sinon des alertes peuvent se perdre.",
                    "Terminer la configuration", openSettings,
                )
            }

            if (others.isEmpty()) {
                WhiteCard {
                    Column(Modifier.fillMaxWidth(), verticalArrangement = Arrangement.spacedBy(10.dp), horizontalAlignment = Alignment.CenterHorizontally) {
                        Text("Invite ton/ta partenaire", style = MaterialTheme.typography.titleMedium)
                        Text("Installe Ancre sur son téléphone, puis « Rejoindre : scanner le QR code » :", color = Ancre.Muted, fontSize = 14.sp)
                        s.household?.let { QrCode(PairCode.encode(it), 230.dp) }
                        OutlinedButton(onClick = {
                            val code = s.household?.let(PairCode::encode) ?: return@OutlinedButton
                            ctx.startActivity(
                                Intent.createChooser(
                                    Intent(Intent.ACTION_SEND).setType("text/plain").putExtra(Intent.EXTRA_TEXT, code),
                                    "Envoyer le code d'invitation",
                                ),
                            )
                        }, shape = Btn) { Text("Envoyer le code par message") }
                    }
                }
            }

            others.forEach { m ->
                PartnerCard(m, now) {
                    Actions.locate(ctx, m.id, m.name)
                    Toast.makeText(ctx, "Demande envoyée à ${m.name}", Toast.LENGTH_SHORT).show()
                }
            }

            if (s.places.isEmpty()) {
                Notice(Color.White, "Aucun lieu pour l'instant", "Ajoute la maison, l'école, le travail… pour être prévenus des arrivées et départs.", "Ajouter un lieu", openPlaces)
            }

            val tiles = buildList {
                others.forEach { m ->
                    add(Tile("Batterie de ${m.name}", m.battery?.let { "$it %" } ?: "—", if (m.charging == true) "en charge" else "mise à jour ${Fmt.short(m.lastSeenAt, now)}"))
                }
                add(Tile("Ta batterie", myLevel?.let { "$it %" } ?: "—", if (myCharging == true) "en charge" else "alerte sous ${s.settings.batteryThreshold} %"))
                add(Tile("Lieux surveillés", s.places.size.toString(), s.places.joinToString(", ") { it.name }.ifEmpty { "aucun" }))
                add(Tile("Relais", if (connected) "Relié" else "Hors ligne", if (connected) "messages chiffrés" else "reconnexion…"))
            }
            tiles.chunked(2).forEach { row ->
                Row(horizontalArrangement = Arrangement.spacedBy(12.dp)) {
                    row.forEach { t -> TileCard(t, Modifier.weight(1f)) }
                    if (row.size == 1) Spacer(Modifier.weight(1f))
                }
            }
        }

        Row(
            Modifier.fillMaxWidth().padding(start = 20.dp, end = 20.dp, top = 8.dp, bottom = 16.dp),
            horizontalArrangement = Arrangement.spacedBy(10.dp),
        ) {
            Button(
                onClick = { Actions.arrived(ctx); Toast.makeText(ctx, "C'est envoyé", Toast.LENGTH_SHORT).show() },
                colors = ButtonDefaults.buttonColors(containerColor = Ancre.Orange, contentColor = Ancre.Ink),
                shape = BigBtn,
                modifier = Modifier.weight(1f).height(58.dp),
            ) { Text("Je suis bien arrivé·e", fontSize = 16.sp, fontWeight = FontWeight.SemiBold) }
            if (!s.mySosActive) {
                OutlinedButton(
                    onClick = { confirmSos = true },
                    shape = BigBtn,
                    border = BorderStroke(2.dp, Ancre.RedBorder),
                    colors = ButtonDefaults.outlinedButtonColors(containerColor = Color.White, contentColor = Ancre.Red),
                    modifier = Modifier.width(96.dp).height(58.dp),
                ) { Text("SOS", fontFamily = Grotesk, fontWeight = FontWeight.Bold, fontSize = 18.sp) }
            }
        }
    }

    if (confirmSos) {
        AlertDialog(
            onDismissRequest = { confirmSos = false },
            title = { Text("Envoyer un SOS ?") },
            text = { Text("Le téléphone de l'autre va sonner fort (même en silencieux) avec ta position.") },
            confirmButton = {
                Button(
                    onClick = { confirmSos = false; Actions.sendSos(ctx) },
                    colors = ButtonDefaults.buttonColors(containerColor = Ancre.RedBorder, contentColor = Color.White),
                ) { Text("Envoyer le SOS") }
            },
            dismissButton = { TextButton(onClick = { confirmSos = false }) { Text("Annuler") } },
        )
    }
}

@Composable
private fun WhiteCard(content: @Composable () -> Unit) {
    Box(
        Modifier.fillMaxWidth()
            .shadow(14.dp, RoundedCornerShape(26.dp), ambientColor = Color(0x1A3C2814), spotColor = Color(0x1A3C2814))
            .clip(RoundedCornerShape(26.dp))
            .background(Color.White)
            .padding(20.dp),
    ) { content() }
}

@Composable
private fun Notice(bg: Color, title: String, text: String?, action: String, onAction: () -> Unit) {
    Column(
        Modifier.fillMaxWidth().clip(RoundedCornerShape(20.dp)).background(bg).padding(18.dp),
        verticalArrangement = Arrangement.spacedBy(8.dp),
    ) {
        Text(title, style = MaterialTheme.typography.titleMedium)
        text?.let { Text(it, fontSize = 14.sp, color = Ancre.Ink) }
        Button(onClick = onAction, shape = Btn) { Text(action) }
    }
}

private data class Tile(val label: String, val value: String, val sub: String)

@Composable
private fun TileCard(t: Tile, modifier: Modifier) {
    Column(
        modifier.clip(RoundedCornerShape(20.dp)).background(Color.White).padding(16.dp),
        verticalArrangement = Arrangement.spacedBy(6.dp),
    ) {
        Text(t.label, fontSize = 13.sp, color = Ancre.Muted, maxLines = 1, overflow = TextOverflow.Ellipsis)
        Text(t.value, fontFamily = Grotesk, fontWeight = FontWeight.Bold, fontSize = 24.sp, maxLines = 1)
        Text(t.sub, fontSize = 12.sp, color = Ancre.Muted, maxLines = 1, overflow = TextOverflow.Ellipsis)
    }
}

@Composable
private fun PartnerCard(m: MemberState, now: Long, onLocate: () -> Unit) {
    val ctx = LocalContext.current
    val arrived = m.arrived
    val subtitle = when {
        arrived -> "à ${m.toPlace} depuis ${Fmt.time(m.toAt)}"
        m.fromPlace != null -> "a quitté ${m.fromPlace} à ${Fmt.time(m.fromAt)}"
        else -> m.lastEvent ?: "en attente de nouvelles"
    }
    WhiteCard {
        Column(verticalArrangement = Arrangement.spacedBy(18.dp)) {
            Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(12.dp)) {
                Box(Modifier.size(46.dp).clip(CircleShape).background(Ancre.Orange), contentAlignment = Alignment.Center) {
                    Text(m.name.take(1).uppercase(), fontFamily = Grotesk, fontWeight = FontWeight.Bold, fontSize = 20.sp, color = Ancre.Ink)
                }
                Column(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(2.dp)) {
                    Text(m.name, fontSize = 18.sp, fontWeight = FontWeight.SemiBold)
                    Text(subtitle, fontSize = 13.sp, color = Ancre.Muted)
                }
                Text(Fmt.short(m.lastSeenAt, now), fontSize = 13.sp, color = Ancre.Muted)
            }

            if (m.fromPlace != null || m.toPlace != null) {
                Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        Box(Modifier.size(14.dp).clip(CircleShape).border(3.dp, Ancre.Line, CircleShape))
                        if (arrived) {
                            Box(Modifier.weight(1f).height(4.dp).background(Ancre.Orange))
                            Box(
                                Modifier.size(34.dp).clip(CircleShape).background(Ancre.Orange.copy(alpha = 0.18f)),
                                contentAlignment = Alignment.Center,
                            ) { Box(Modifier.size(22.dp).clip(CircleShape).background(Ancre.Orange)) }
                        } else {
                            Box(Modifier.weight(1f).height(4.dp).background(Ancre.Orange))
                            Box(Modifier.size(16.dp).clip(CircleShape).background(Ancre.Orange))
                            Box(Modifier.weight(1f).height(4.dp).background(Ancre.Line))
                            Box(Modifier.size(14.dp).clip(CircleShape).border(3.dp, Ancre.Line, CircleShape))
                        }
                    }
                    Row {
                        Text(m.fromPlace?.let { "$it · ${Fmt.time(m.fromAt)}" } ?: "", fontSize = 13.sp, color = Ancre.Muted, modifier = Modifier.weight(1f))
                        Text(
                            if (arrived) "${m.toPlace} · ${Fmt.time(m.toAt)}" else "en route…",
                            fontSize = 13.sp, fontWeight = FontWeight.SemiBold, color = Ancre.Ink,
                        )
                    }
                }
            }

            if (m.lat != null && m.lng != null) {
                Text("Position : ${m.locationLabel ?: "partagée"} · ${Fmt.short(m.locationAt, now)}", fontSize = 13.sp, color = Ancre.Muted)
            }

            Row(horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                Button(
                    onClick = onLocate, shape = Btn,
                    colors = ButtonDefaults.buttonColors(containerColor = Ancre.Ink, contentColor = Color.White),
                    modifier = Modifier.weight(1f).height(48.dp),
                ) { Text("Où es-tu ?", fontSize = 15.sp, fontWeight = FontWeight.SemiBold) }
                if (m.lat != null && m.lng != null) {
                    OutlinedButton(
                        onClick = { ctx.startActivity(Places.mapIntent(m.lat, m.lng, m.name)) },
                        shape = Btn, border = BorderStroke(1.5.dp, Ancre.Line),
                        colors = ButtonDefaults.outlinedButtonColors(contentColor = Ancre.Ink),
                        modifier = Modifier.width(96.dp).height(48.dp),
                    ) { Text("Carte", fontSize = 15.sp) }
                }
            }
        }
    }
}
