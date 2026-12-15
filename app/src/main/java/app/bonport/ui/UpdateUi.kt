package app.bonport.ui

import android.widget.Toast
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.compose.foundation.BorderStroke
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import app.bonport.BuildConfig
import app.bonport.Fmt
import app.bonport.data.AppState
import app.bonport.data.UpdateInfo
import app.bonport.update.Updater
import kotlinx.coroutines.launch

/** Lance la mise à jour, en demandant d'abord l'autorisation d'installer si besoin. */
private fun startUpdate(ctx: android.content.Context, u: UpdateInfo) {
    if (!Updater.canInstall(ctx)) {
        Toast.makeText(ctx, "Autorise Ancre à installer des applis, puis reviens et touche « Mettre à jour »", Toast.LENGTH_LONG).show()
        runCatching { ctx.startActivity(Updater.allowInstallIntent(ctx)) }
        return
    }
    Updater.start(ctx, u)
}

/** Bandeau de l'accueil quand une nouvelle version est disponible. */
@Composable
fun UpdateBanner(s: AppState) {
    val u = s.update?.takeIf(Updater::isNewer) ?: return
    val ctx = LocalContext.current
    val status by Updater.status.collectAsStateWithLifecycle()
    Column(
        Modifier.fillMaxWidth().clip(RoundedCornerShape(20.dp)).background(Ancre.OrangeSoft).padding(18.dp),
        verticalArrangement = Arrangement.spacedBy(8.dp),
    ) {
        Text("Mise à jour disponible", style = MaterialTheme.typography.titleMedium)
        Text(
            "Ancre ${u.name}" + (u.notes.lineSequence().firstOrNull()?.takeIf { it.isNotBlank() }?.let { " : $it" } ?: ""),
            fontSize = 14.sp, color = Ancre.Ink,
        )
        UpdateAction(u, status) { startUpdate(ctx, u) }
    }
}

@Composable
private fun UpdateAction(u: UpdateInfo, status: Updater.Status, onStart: () -> Unit) {
    when (status) {
        is Updater.Status.Downloading -> {
            Text("Téléchargement… ${status.percent} %", fontSize = 13.sp, color = Ancre.Muted)
            LinearProgressIndicator(
                progress = { status.percent / 100f }, color = Ancre.Orange, trackColor = Color.White,
                modifier = Modifier.fillMaxWidth().height(6.dp).clip(RoundedCornerShape(3.dp)),
            )
        }
        Updater.Status.Installing -> Text("Installation… confirme sur l'écran d'Android.", fontSize = 13.sp, color = Ancre.Muted)
        else -> {
            if (status is Updater.Status.Failed) Text("Échec : ${status.message}", fontSize = 13.sp, color = Ancre.Red)
            Button(
                onClick = onStart, shape = RoundedCornerShape(14.dp),
                colors = ButtonDefaults.buttonColors(containerColor = Ancre.Orange, contentColor = Ancre.Ink),
            ) {
                Text(
                    if (status is Updater.Status.Failed) "Réessayer" else "Mettre à jour" + (if (u.size > 0) " (${u.size / 1_000_000 + 1} Mo)" else ""),
                    fontWeight = FontWeight.SemiBold,
                )
            }
        }
    }
}

/** Bloc « Version » des réglages : version installée, vérification à la demande. */
@Composable
fun UpdateSection(s: AppState) {
    val ctx = LocalContext.current
    val scope = rememberCoroutineScope()
    val status by Updater.status.collectAsStateWithLifecycle()
    val u = s.update?.takeIf(Updater::isNewer)
    Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
        Row {
            Text("Ancre ${BuildConfig.VERSION_NAME}", fontWeight = FontWeight.SemiBold, modifier = Modifier.weight(1f))
            Text(if (u != null) "${u.name} disponible" else "à jour", fontSize = 13.sp, color = if (u != null) Ancre.OrangeText else Ancre.Muted)
        }
        if (s.updateCheckedAt > 0) Text("Dernière vérification ${Fmt.ago(s.updateCheckedAt)}", fontSize = 12.sp, color = Ancre.Muted)
        if (u != null) {
            if (u.notes.isNotBlank()) Text(u.notes, fontSize = 13.sp, color = Ancre.Ink)
            UpdateAction(u, status) { startUpdate(ctx, u) }
        } else {
            OutlinedButton(
                onClick = {
                    Updater.status.value = Updater.Status.Checking
                    scope.launch {
                        val found = runCatching { Updater.check(ctx) }
                        Updater.status.value = Updater.Status.Idle
                        Toast.makeText(
                            ctx,
                            found.fold({ if (it == null) "Tu as la dernière version" else "Nouvelle version : ${it.name}" }, { "Vérification impossible : pas de réseau ?" }),
                            Toast.LENGTH_SHORT,
                        ).show()
                    }
                },
                enabled = status != Updater.Status.Checking,
                shape = RoundedCornerShape(14.dp), border = BorderStroke(1.5.dp, Ancre.Line),
                modifier = Modifier.fillMaxWidth().height(46.dp),
            ) { Text(if (status == Updater.Status.Checking) "Vérification…" else "Vérifier les mises à jour", color = Ancre.Ink) }
        }
    }
}
