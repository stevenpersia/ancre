package app.bonport.service

import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import app.bonport.Actions
import app.bonport.data.Store
import app.bonport.geo.Geofences
import app.bonport.net.StatusWorker

/** Redémarrage du téléphone ou mise à jour de l'app : on relance tout. */
class BootReceiver : BroadcastReceiver() {
    override fun onReceive(context: Context, intent: Intent) {
        Store.init(context)
        LinkService.start(context)
        // Android oublie les lieux au redémarrage et à la mise à jour : on les redéclare.
        Geofences.sync(context, force = true)
        StatusWorker.schedule(context)
    }
}

/** Boutons des notifications. */
class ActionReceiver : BroadcastReceiver() {
    override fun onReceive(context: Context, intent: Intent) {
        Store.init(context)
        when (intent.action) {
            STOP_ALARM -> Actions.stopAlarm(context)
            SHARE_LOCATION -> {
                val pending = goAsync()
                Actions.shareLocation(context, intent.getStringExtra("extra")) { pending.finish() }
            }
        }
    }

    companion object {
        const val STOP_ALARM = "app.bonport.STOP_ALARM"
        const val SHARE_LOCATION = "app.bonport.SHARE_LOCATION"
    }
}
