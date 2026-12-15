package app.bonport.service

import android.annotation.SuppressLint
import android.app.PendingIntent
import android.app.StatusBarManager
import android.content.ComponentName
import android.content.Context
import android.content.Intent
import android.graphics.drawable.Icon
import android.os.Build
import android.service.quicksettings.Tile
import android.service.quicksettings.TileService
import app.bonport.R
import app.bonport.data.Store
import app.bonport.ui.SosActivity

/**
 * Tuile « SOS » des réglages rapides (le volet tiré depuis le haut de l'écran).
 * Un appui ouvre le compte à rebours de 5 s, même téléphone verrouillé.
 */
class SosTileService : TileService() {
    override fun onStartListening() {
        super.onStartListening()
        Store.init(this)
        val tile = qsTile ?: return
        val active = Store.current.mySosActive
        tile.label = "SOS"
        tile.state = if (active) Tile.STATE_ACTIVE else Tile.STATE_INACTIVE
        if (Build.VERSION.SDK_INT >= 29) tile.subtitle = if (active) "en cours" else "Ancre"
        tile.updateTile()
    }

    @SuppressLint("StartActivityAndCollapseDeprecated")
    override fun onClick() {
        super.onClick()
        val intent = Intent(this, SosActivity::class.java).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
        if (Build.VERSION.SDK_INT >= 34) {
            startActivityAndCollapse(PendingIntent.getActivity(this, 0, intent, PendingIntent.FLAG_IMMUTABLE or PendingIntent.FLAG_UPDATE_CURRENT))
        } else {
            @Suppress("DEPRECATION")
            startActivityAndCollapse(intent)
        }
    }

    companion object {
        fun component(ctx: Context) = ComponentName(ctx, SosTileService::class.java)

        /** Redemande l'état de la tuile (SOS en cours ou non). */
        fun refresh(ctx: Context) {
            runCatching { requestListeningState(ctx, component(ctx)) }
        }

        /** Android 13+ sait proposer d'ajouter la tuile en un appui. */
        val canAskToAdd: Boolean get() = Build.VERSION.SDK_INT >= 33

        /** Demande à Android d'ajouter la tuile ; [onResult] reçoit un texte à afficher. */
        fun askToAdd(ctx: Context, onResult: (String) -> Unit) {
            if (Build.VERSION.SDK_INT < 33) return
            val sbm = ctx.getSystemService(StatusBarManager::class.java)
            sbm.requestAddTileService(
                component(ctx), "SOS Ancre", Icon.createWithResource(ctx, R.drawable.ic_tile_sos), ctx.mainExecutor,
            ) { code ->
                onResult(
                    when (code) {
                        StatusBarManager.TILE_ADD_REQUEST_RESULT_TILE_ADDED -> "Bouton SOS ajouté aux réglages rapides"
                        StatusBarManager.TILE_ADD_REQUEST_RESULT_TILE_ALREADY_ADDED -> "Le bouton SOS est déjà dans tes réglages rapides"
                        StatusBarManager.TILE_ADD_REQUEST_RESULT_TILE_NOT_ADDED -> "Pas ajouté"
                        else -> "Ton téléphone ne le permet pas : ajoute-le à la main (voir ci-dessous)"
                    },
                )
            }
        }
    }
}
