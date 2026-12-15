package app.bonport.ui

import android.Manifest
import android.content.Context
import android.content.Intent
import android.graphics.Bitmap
import android.net.Uri
import android.os.Build
import android.os.PowerManager
import android.provider.Settings
import androidx.compose.foundation.Image
import androidx.compose.foundation.layout.size
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableLongStateOf
import androidx.compose.runtime.produceState
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.FilterQuality
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.unit.Dp
import androidx.core.content.IntentCompat
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.compose.LifecycleEventEffect
import app.bonport.geo.Perms
import com.google.zxing.BarcodeFormat
import com.google.zxing.EncodeHintType
import com.google.zxing.qrcode.QRCodeWriter
import kotlinx.coroutines.delay

/** Heure courante, rafraîchie toutes les 30 s (pour les « il y a 5 min »). */
@Composable
fun rememberNow(): Long {
    val now by produceState(System.currentTimeMillis()) {
        while (true) {
            delay(30_000)
            value = System.currentTimeMillis()
        }
    }
    return now
}

/** Change à chaque retour sur l'app (pour revérifier les autorisations). */
@Composable
fun rememberResumeTick(): Int {
    var tick by remember { mutableIntStateOf(0) }
    LifecycleEventEffect(Lifecycle.Event.ON_RESUME) { tick++ }
    return tick
}

@Composable
fun QrCode(text: String, size: Dp) {
    val bmp = remember(text) {
        val matrix = QRCodeWriter().encode(text, BarcodeFormat.QR_CODE, 512, 512, mapOf(EncodeHintType.MARGIN to 1))
        val pixels = IntArray(matrix.width * matrix.height) { i ->
            if (matrix.get(i % matrix.width, i / matrix.width)) 0xFF000000.toInt() else 0xFFFFFFFF.toInt()
        }
        Bitmap.createBitmap(pixels, matrix.width, matrix.height, Bitmap.Config.ARGB_8888).asImageBitmap()
    }
    Image(bmp, "QR code d'invitation", Modifier.size(size), filterQuality = FilterQuality.None)
}

enum class SetupStep { NOTIFICATIONS, LOCATION, BACKGROUND_LOCATION, BATTERY, UNUSED_APP, SOS_DND }

data class SetupItem(val step: SetupStep, val title: String, val help: String, val ok: Boolean, val optional: Boolean = false)

/** Ce qu'il faut autoriser pour qu'Ancre fonctionne en arrière-plan. */
fun setupItems(ctx: Context): List<SetupItem> {
    val pm = ctx.getSystemService(PowerManager::class.java)
    val items = mutableListOf(
        SetupItem(
            SetupStep.NOTIFICATIONS, "Notifications",
            "Pour être prévenu·e quand l'autre arrive, part, a peu de batterie ou envoie un SOS.",
            Perms.notifications(ctx),
        ),
        SetupItem(
            SetupStep.LOCATION, "Localisation précise",
            "Pour savoir quand tu arrives dans un lieu, et répondre à « Où es-tu ? ».",
            Perms.fine(ctx),
        ),
        SetupItem(
            SetupStep.BACKGROUND_LOCATION, "Localisation « Toujours autoriser »",
            "Indispensable pour les arrivées/départs, appli fermée. Choisis « Toujours autoriser » dans l'écran qui s'ouvre.",
            Perms.background(ctx),
        ),
        SetupItem(
            SetupStep.BATTERY, "Pas d'économie de batterie pour Ancre",
            "Sinon Android coupe l'app en arrière-plan et les alertes arrivent en retard (ou jamais).",
            pm.isIgnoringBatteryOptimizations(ctx.packageName),
        ),
    )
    if (Build.VERSION.SDK_INT >= 30) {
        items += SetupItem(
            SetupStep.UNUSED_APP, "Garder les autorisations",
            "Android retire les autorisations des applis peu ouvertes. Désactive « Suspendre l'activité si inutilisée » (ou « Retirer les autorisations »).",
            ctx.packageManager.isAutoRevokeWhitelisted,
        )
    }
    val sosChannel = ctx.getSystemService(android.app.NotificationManager::class.java).getNotificationChannel(app.bonport.Notifier.CH_SOS)
    items += SetupItem(
        SetupStep.SOS_DND, "SOS même en « Ne pas déranger » (conseillé)",
        "Le SOS sonne déjà en mode silencieux. Pour qu'il passe aussi quand « Ne pas déranger » est activé, " +
            "active « Ignorer Ne pas déranger » (ou « Passer outre ») dans l'écran qui s'ouvre.",
        sosChannel?.canBypassDnd() == true,
        optional = true,
    )
    return items
}

fun sosChannelIntent(ctx: Context): Intent =
    Intent(Settings.ACTION_CHANNEL_NOTIFICATION_SETTINGS)
        .putExtra(Settings.EXTRA_APP_PACKAGE, ctx.packageName)
        .putExtra(Settings.EXTRA_CHANNEL_ID, app.bonport.Notifier.CH_SOS)

fun batteryOptimizationIntent(ctx: Context): Intent =
    Intent(Settings.ACTION_REQUEST_IGNORE_BATTERY_OPTIMIZATIONS, Uri.parse("package:${ctx.packageName}"))

fun unusedAppIntent(ctx: Context): Intent =
    IntentCompat.createManageUnusedAppRestrictionsIntent(ctx, ctx.packageName)

fun appSettingsIntent(ctx: Context): Intent =
    Intent(Settings.ACTION_APPLICATION_DETAILS_SETTINGS, Uri.parse("package:${ctx.packageName}"))

val backgroundLocationPermission: String
    get() = if (Build.VERSION.SDK_INT >= 29) Manifest.permission.ACCESS_BACKGROUND_LOCATION else Manifest.permission.ACCESS_FINE_LOCATION
