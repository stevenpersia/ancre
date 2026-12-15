@file:OptIn(ExperimentalLayoutApi::class)

package app.bonport.ui

import android.Manifest
import android.appwidget.AppWidgetManager
import android.content.ComponentName
import android.content.Intent
import android.os.Build
import android.widget.Toast
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.CheckCircle
import androidx.compose.material.icons.filled.Warning
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.FilterChip
import androidx.compose.material3.FilterChipDefaults
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import app.bonport.Actions
import app.bonport.BuildConfig
import app.bonport.Fmt
import app.bonport.data.AppState
import app.bonport.data.PairCode
import app.bonport.data.Runtime
import app.bonport.data.Store
import app.bonport.geo.Geofences
import app.bonport.geo.Perms
import app.bonport.widget.Widgets

private val Btn = RoundedCornerShape(14.dp)

@Composable
fun SettingsScreen(s: AppState, modifier: Modifier) {
    val ctx = LocalContext.current
    val now = rememberNow()
    val tick = rememberResumeTick()
    var refresh by remember { mutableIntStateOf(0) }
    val items = remember(tick, refresh) { setupItems(ctx) }
    val connected by Runtime.connected.collectAsStateWithLifecycle()
    val geofences by Runtime.geofencesActive.collectAsStateWithLifecycle()
    var showInvite by remember { mutableStateOf(false) }
    var confirmLeave by remember { mutableStateOf(false) }
    var name by remember(s.myName) { mutableStateOf(s.myName) }

    val afterPermission = { _: Any ->
        refresh++
        Geofences.sync(ctx)
    }
    val notifLauncher = rememberLauncherForActivityResult(ActivityResultContracts.RequestPermission()) { granted ->
        afterPermission(granted)
        // Après deux refus, Android n'affiche plus la demande : on ouvre les réglages de l'app.
        if (!granted) runCatching { ctx.startActivity(appSettingsIntent(ctx)) }
    }
    val fineLauncher = rememberLauncherForActivityResult(ActivityResultContracts.RequestMultiplePermissions(), afterPermission)
    val backgroundLauncher = rememberLauncherForActivityResult(ActivityResultContracts.RequestPermission()) { granted ->
        afterPermission(granted)
        if (!granted) runCatching { ctx.startActivity(appSettingsIntent(ctx)) }
    }

    fun fix(step: SetupStep) {
        try {
            when (step) {
                SetupStep.NOTIFICATIONS ->
                    if (Build.VERSION.SDK_INT >= 33) notifLauncher.launch(Manifest.permission.POST_NOTIFICATIONS)
                SetupStep.LOCATION ->
                    fineLauncher.launch(arrayOf(Manifest.permission.ACCESS_FINE_LOCATION, Manifest.permission.ACCESS_COARSE_LOCATION))
                SetupStep.BACKGROUND_LOCATION ->
                    if (!Perms.fine(ctx)) Toast.makeText(ctx, "Autorise d'abord la localisation précise", Toast.LENGTH_LONG).show()
                    else backgroundLauncher.launch(backgroundLocationPermission)
                SetupStep.BATTERY -> ctx.startActivity(batteryOptimizationIntent(ctx))
                SetupStep.UNUSED_APP -> ctx.startActivity(unusedAppIntent(ctx))
                SetupStep.SOS_DND -> ctx.startActivity(sosChannelIntent(ctx))
            }
        } catch (_: Exception) {
            runCatching { ctx.startActivity(appSettingsIntent(ctx)) }
        }
    }

    val missing = items.count { !it.ok && !it.optional }
    val chip = FilterChipDefaults.filterChipColors(selectedContainerColor = Ancre.Orange, selectedLabelColor = Ancre.Ink, containerColor = Color.White)

    Column(
        modifier.fillMaxSize().verticalScroll(rememberScrollState()).padding(start = 20.dp, end = 20.dp, top = 4.dp, bottom = 28.dp),
        verticalArrangement = Arrangement.spacedBy(12.dp),
    ) {
        // ——— Résumé ———
        Row(
            Modifier.fillMaxWidth().clip(RoundedCornerShape(22.dp))
                .background(if (missing == 0) Ancre.Orange else Color(0xFFFFF0D6)).padding(18.dp),
            verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(14.dp),
        ) {
            IconBadge(
                if (missing == 0) Icons.Filled.CheckCircle else Icons.Filled.Warning,
                Color.White, Ancre.OrangeText,
            )
            Column(Modifier.weight(1f)) {
                Text(
                    if (missing == 0) "Tout est prêt" else "$missing réglage${if (missing > 1) "s" else ""} à faire",
                    style = MaterialTheme.typography.titleMedium,
                )
                Text(
                    listOf(
                        if (connected) "relié au relais" else "relais : reconnexion…",
                        when (geofences) {
                            true -> "lieux surveillés"
                            false -> "lieux non surveillés"
                            null -> "aucun lieu à surveiller"
                        },
                    ).joinToString(" · ").replaceFirstChar { it.uppercase() },
                    fontSize = 13.sp, color = Ancre.Ink,
                )
            }
        }

        // ——— Autorisations ———
        SectionTitle("Pour que tout marche en arrière-plan")
        AncreCard(spacing = 0.dp, padding = 6.dp) {
            items.forEachIndexed { i, item ->
                if (i > 0) HorizontalDivider(Modifier.padding(horizontal = 12.dp), color = Ancre.Line)
                SetupRow(item) { fix(item.step) }
            }
        }
        Text(
            "Samsung, Xiaomi, Huawei… : vérifie aussi dans Paramètres > Batterie qu'Ancre n'est pas « mise en veille » " +
                "(sur Samsung : « Applis jamais en veille »).",
            fontSize = 12.sp, color = Ancre.Muted, modifier = Modifier.padding(horizontal = 4.dp),
        )

        // ——— Moi ———
        SectionTitle("Moi")
        AncreCard {
            Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                OutlinedTextField(
                    value = name, onValueChange = { name = it }, label = { Text("Mon prénom") }, singleLine = true,
                    shape = Btn, modifier = Modifier.weight(1f),
                )
                Button(
                    onClick = { Actions.rename(ctx, name) }, enabled = name.isNotBlank() && name.trim() != s.myName,
                    shape = Btn, colors = ButtonDefaults.buttonColors(containerColor = Ancre.Ink, contentColor = Color.White),
                ) { Text("OK") }
            }
            HorizontalDivider(color = Ancre.Line)
            Text("Prévenir l'autre quand ma batterie descend sous", fontSize = 15.sp, fontWeight = FontWeight.Medium)
            FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                listOf(10, 15, 20, 30).forEach { t ->
                    FilterChip(
                        selected = s.settings.batteryThreshold == t,
                        onClick = { Store.update { it.copy(settings = it.settings.copy(batteryThreshold = t), batteryLowSent = false) } },
                        label = { Text("$t %") },
                        colors = chip,
                    )
                }
            }
            Text("Puis une dernière alerte à 5 %, et un message quand le téléphone est remis en charge.", fontSize = 13.sp, color = Ancre.Muted)
            HorizontalDivider(color = Ancre.Line)
            SwitchRow(
                "Répondre tout seul à « Où es-tu ? »",
                "Sinon, tu reçois une notification pour accepter.",
                s.settings.autoShareLocation,
            ) { v -> Store.update { it.copy(settings = it.settings.copy(autoShareLocation = v)) } }
        }

        // ——— Foyer ———
        SectionTitle("Notre foyer")
        AncreCard {
            MemberRow(s.myName.ifBlank { "Moi" }, "toi, sur ce téléphone", Ancre.OrangeSoft, Ancre.OrangeText)
            s.others.forEach { m ->
                MemberRow(m.name, "dernières nouvelles ${Fmt.ago(m.lastSeenAt, now)}", Ancre.Orange, Ancre.Ink)
            }
            if (s.others.isEmpty()) Text("Ton/ta partenaire n'a pas encore rejoint le foyer.", fontSize = 13.sp, color = Ancre.Muted)
            HorizontalDivider(color = Ancre.Line)
            OutlinedButton(
                onClick = { showInvite = true }, shape = Btn, border = BorderStroke(1.5.dp, Ancre.Line),
                modifier = Modifier.fillMaxWidth().height(48.dp),
            ) { Text("Afficher le QR code d'invitation", color = Ancre.Ink) }
            OutlinedButton(
                onClick = { Actions.test(ctx); Toast.makeText(ctx, "Test envoyé : l'autre téléphone doit sonner", Toast.LENGTH_LONG).show() },
                shape = Btn, border = BorderStroke(1.5.dp, Ancre.Line),
                modifier = Modifier.fillMaxWidth().height(48.dp),
            ) { Text("Envoyer une notification de test", color = Ancre.Ink) }
        }

        // ——— Widgets ———
        SectionTitle("Bouton SOS rapide")
        SosTileCard()

        SectionTitle("Widgets")
        WidgetsCard()

        // ——— À propos ———
        SectionTitle("À propos")
        AncreCard(spacing = 8.dp) {
            Text("Ancre ${BuildConfig.VERSION_NAME}", fontWeight = FontWeight.SemiBold)
            Text(
                "Les messages passent par le relais gratuit ${s.household?.server?.removePrefix("https://")}, " +
                    "chiffrés avec une clé que seuls vos téléphones connaissent : le relais ne peut rien lire.",
                fontSize = 13.sp, color = Ancre.Muted,
            )
        }

        TextButton(onClick = { confirmLeave = true }, modifier = Modifier.fillMaxWidth()) {
            Text("Quitter le foyer", color = Ancre.Red, fontWeight = FontWeight.SemiBold)
        }
    }

    if (showInvite) {
        val code = s.household?.let(PairCode::encode) ?: ""
        AlertDialog(
            onDismissRequest = { showInvite = false },
            title = { Text("Inviter dans le foyer") },
            text = {
                Column(horizontalAlignment = Alignment.CenterHorizontally, verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    QrCode(code, 240.dp)
                    Text(
                        "Ce code donne accès à vos alertes et positions : ne le montre qu'à ton/ta partenaire.",
                        style = MaterialTheme.typography.bodySmall,
                    )
                }
            },
            confirmButton = { TextButton(onClick = { showInvite = false }) { Text("Fermer") } },
            dismissButton = {
                TextButton(onClick = {
                    ctx.startActivity(
                        Intent.createChooser(Intent(Intent.ACTION_SEND).setType("text/plain").putExtra(Intent.EXTRA_TEXT, code), "Envoyer le code"),
                    )
                }) { Text("Envoyer le code") }
            },
        )
    }
    if (confirmLeave) {
        AlertDialog(
            onDismissRequest = { confirmLeave = false },
            title = { Text("Quitter le foyer ?") },
            text = { Text("Vous ne recevrez plus les alertes l'un de l'autre. Il faudra rescanner un QR code pour revenir.") },
            confirmButton = {
                Button(
                    onClick = { confirmLeave = false; Actions.leave(ctx) },
                    colors = ButtonDefaults.buttonColors(containerColor = Ancre.RedBorder, contentColor = Color.White),
                ) { Text("Quitter") }
            },
            dismissButton = { TextButton(onClick = { confirmLeave = false }) { Text("Annuler") } },
        )
    }
}

@Composable
private fun SetupRow(item: SetupItem, onFix: () -> Unit) {
    Row(Modifier.fillMaxWidth().padding(12.dp), horizontalArrangement = Arrangement.spacedBy(12.dp)) {
        val color = when {
            item.ok -> Ancre.OrangeText
            item.optional -> Ancre.Muted
            else -> Ancre.Red
        }
        Icon(if (item.ok) Icons.Filled.CheckCircle else Icons.Filled.Warning, null, tint = color, modifier = Modifier.padding(top = 2.dp).size(22.dp))
        Column(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(6.dp)) {
            Text(item.title.removeSuffix(" (conseillé)"), fontSize = 15.sp, fontWeight = FontWeight.Medium)
            if (item.optional && !item.ok) Pill("Conseillé", Ancre.OrangeSoft, Ancre.Ink)
            if (!item.ok) {
                Text(item.help, fontSize = 13.sp, color = Ancre.Muted)
                Button(
                    onClick = onFix, shape = Btn,
                    colors = ButtonDefaults.buttonColors(containerColor = if (item.optional) Ancre.Ink else Ancre.Orange, contentColor = if (item.optional) Color.White else Ancre.Ink),
                    contentPadding = PaddingValues(horizontal = 18.dp),
                ) { Text(if (item.optional) "Régler" else "Autoriser", fontWeight = FontWeight.SemiBold) }
            }
        }
    }
}

@Composable
private fun MemberRow(name: String, sub: String, bg: Color, fg: Color) {
    Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(12.dp)) {
        Initial(name, bg, fg, 40.dp)
        Column(Modifier.weight(1f)) {
            Text(name, fontSize = 16.sp, fontWeight = FontWeight.SemiBold)
            Text(sub, fontSize = 13.sp, color = Ancre.Muted)
        }
    }
}

/** Liste des widgets, avec un bouton pour les poser directement sur l'écran d'accueil. */
@Composable
private fun WidgetsCard() {
    val ctx = LocalContext.current
    val manager = remember { AppWidgetManager.getInstance(ctx) }
    val canPin = remember { runCatching { manager.isRequestPinAppWidgetSupported }.getOrDefault(false) }
    AncreCard(spacing = 10.dp) {
        Text(
            if (canPin) "Touche « Ajouter » pour poser un widget sur ton écran d'accueil."
            else "Appui long sur le fond d'écran > Widgets > Ancre, puis glisse celui que tu veux.",
            fontSize = 13.sp, color = Ancre.Muted,
        )
        Widgets.all.forEach { w ->
            Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(12.dp)) {
                Box(
                    Modifier.size(width = 40.dp, height = 28.dp).clip(RoundedCornerShape(8.dp)).background(Ancre.OrangeSoft),
                    contentAlignment = Alignment.Center,
                ) { Text(w.size, fontSize = 11.sp, fontWeight = FontWeight.SemiBold, color = Ancre.OrangeText) }
                Text(w.title, fontSize = 15.sp, fontWeight = FontWeight.Medium, modifier = Modifier.weight(1f))
                if (canPin) {
                    TextButton(onClick = {
                        val ok = runCatching { manager.requestPinAppWidget(ComponentName(ctx, w.receiver), null, null) }.getOrDefault(false)
                        if (!ok) Toast.makeText(ctx, "Ton téléphone ne le permet pas : passe par le fond d'écran > Widgets", Toast.LENGTH_LONG).show()
                    }) { Text("Ajouter", color = Ancre.OrangeText, fontWeight = FontWeight.SemiBold) }
                }
            }
        }
    }
}

/** La tuile SOS des réglages rapides : explication et ajout en un appui (Android 13+). */
@Composable
private fun SosTileCard() {
    val ctx = LocalContext.current
    AncreCard(spacing = 10.dp) {
        Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(14.dp)) {
            Box(
                Modifier.size(44.dp).clip(RoundedCornerShape(14.dp)).background(Ancre.RedBorder),
                contentAlignment = Alignment.Center,
            ) {
                Icon(androidx.compose.ui.res.painterResource(app.bonport.R.drawable.ic_tile_sos), null, tint = Color.White, modifier = Modifier.size(24.dp))
            }
            Column(Modifier.weight(1f)) {
                Text("SOS dans le volet du haut", fontSize = 15.sp, fontWeight = FontWeight.Medium)
                Text("Accessible partout, même téléphone verrouillé.", fontSize = 13.sp, color = Ancre.Muted)
            }
        }
        Text(
            "Tire le haut de l'écran vers le bas et touche « SOS » : un compte à rebours de 5 s démarre, " +
                "que tu peux annuler.",
            fontSize = 13.sp, color = Ancre.Muted,
        )
        if (app.bonport.service.SosTileService.canAskToAdd) {
            Button(
                onClick = { app.bonport.service.SosTileService.askToAdd(ctx) { Toast.makeText(ctx, it, Toast.LENGTH_LONG).show() } },
                shape = Btn,
                colors = ButtonDefaults.buttonColors(containerColor = Ancre.Ink, contentColor = Color.White),
                modifier = Modifier.fillMaxWidth().height(48.dp),
            ) { Text("Ajouter aux réglages rapides", fontWeight = FontWeight.SemiBold) }
        }
        Text(
            "À la main : tire deux fois le haut de l'écran, touche le crayon (« Modifier »), puis glisse « SOS Ancre » parmi les premières tuiles.",
            fontSize = 12.sp, color = Ancre.Muted,
        )
    }
}
