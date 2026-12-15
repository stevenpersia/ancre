@file:OptIn(ExperimentalLayoutApi::class)

package app.bonport.ui

import android.Manifest
import android.content.Intent
import android.os.Build
import android.widget.Toast
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.Card
import androidx.compose.material3.FilterChip
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Switch
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import app.bonport.Actions
import app.bonport.BuildConfig
import app.bonport.data.AppState
import app.bonport.data.PairCode
import app.bonport.data.Runtime
import app.bonport.data.Store
import app.bonport.geo.Geofences
import app.bonport.geo.Perms

@Composable
fun SettingsScreen(s: AppState, modifier: Modifier) {
    val ctx = LocalContext.current
    val tick = rememberResumeTick()
    var refresh by remember { mutableStateOf(0) }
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

    Column(
        modifier.fillMaxSize().verticalScroll(rememberScrollState()).padding(16.dp),
        verticalArrangement = Arrangement.spacedBy(12.dp),
    ) {
        Text("Pour que tout marche en arrière-plan", style = MaterialTheme.typography.titleMedium)
        items.forEach { item ->
            Card(Modifier.fillMaxWidth()) {
                Column(Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(6.dp)) {
                    Text((if (item.ok) "✅ " else "⚠️ ") + item.title, style = MaterialTheme.typography.titleSmall)
                    if (!item.ok) {
                        Text(item.help, style = MaterialTheme.typography.bodySmall)
                        Button(onClick = { fix(item.step) }) { Text("Autoriser") }
                    }
                }
            }
        }
        Text(
            "Samsung, Xiaomi, Huawei… : vérifie aussi dans Paramètres > Batterie qu'Ancre n'est pas « mise en veille » " +
                "(sur Samsung : « Applis jamais en veille »).",
            style = MaterialTheme.typography.bodySmall,
        )
        Text(
            (if (connected) "🟢 Relié au foyer" else "🟠 Pas encore relié au relais") +
                when (geofences) {
                    true -> " · 📍 surveillance des lieux active"
                    false -> " · ⚠️ lieux non surveillés (autorisations ?)"
                    null -> ""
                },
            style = MaterialTheme.typography.bodySmall,
        )

        HorizontalDivider()
        Text("Moi", style = MaterialTheme.typography.titleMedium)
        Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            OutlinedTextField(value = name, onValueChange = { name = it }, label = { Text("Mon prénom") }, singleLine = true, modifier = Modifier.weight(1f))
            TextButton(onClick = { Actions.rename(ctx, name) }, enabled = name.isNotBlank() && name.trim() != s.myName) { Text("OK") }
        }

        Text("Prévenir l'autre quand ma batterie descend sous :", style = MaterialTheme.typography.bodyMedium)
        FlowRow(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
            listOf(10, 15, 20, 30).forEach { t ->
                FilterChip(
                    selected = s.settings.batteryThreshold == t,
                    onClick = { Store.update { it.copy(settings = it.settings.copy(batteryThreshold = t), batteryLowSent = false) } },
                    label = { Text("$t %") },
                )
            }
        }
        Text("(et une dernière alerte à 5 %, puis un message quand le téléphone est remis en charge)", style = MaterialTheme.typography.bodySmall)

        Row(verticalAlignment = Alignment.CenterVertically) {
            Column(Modifier.weight(1f)) {
                Text("Répondre tout seul à « Où es-tu ? »")
                Text("Sinon, tu reçois une notification pour accepter.", style = MaterialTheme.typography.bodySmall)
            }
            Switch(
                checked = s.settings.autoShareLocation,
                onCheckedChange = { v -> Store.update { it.copy(settings = it.settings.copy(autoShareLocation = v)) } },
            )
        }

        HorizontalDivider()
        Text("Foyer", style = MaterialTheme.typography.titleMedium)
        Text(
            "Membres : " + (listOf(s.myName) + s.others.map { it.name }).joinToString(", "),
            style = MaterialTheme.typography.bodyMedium,
        )
        OutlinedButton(onClick = { Actions.test(ctx); Toast.makeText(ctx, "Test envoyé : l'autre téléphone doit sonner", Toast.LENGTH_LONG).show() }, modifier = Modifier.fillMaxWidth()) {
            Text("🔔 Envoyer une notification de test")
        }
        OutlinedButton(onClick = { showInvite = true }, modifier = Modifier.fillMaxWidth()) { Text("Afficher le QR code d'invitation") }
        OutlinedButton(onClick = { confirmLeave = true }, modifier = Modifier.fillMaxWidth()) { Text("Quitter le foyer") }

        HorizontalDivider()
        Text(
            "Ancre ${BuildConfig.VERSION_NAME}. Les messages passent par le relais gratuit ${s.household?.server?.removePrefix("https://")}, " +
                "chiffrés avec une clé que seuls vos téléphones connaissent.",
            style = MaterialTheme.typography.bodySmall,
        )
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
            confirmButton = { Button(onClick = { confirmLeave = false; Actions.leave(ctx) }) { Text("Quitter") } },
            dismissButton = { TextButton(onClick = { confirmLeave = false }) { Text("Annuler") } },
        )
    }
}
