package app.bonport

import android.app.Application
import app.bonport.data.Store
import app.bonport.net.StatusWorker
import app.bonport.service.SosTileService
import app.bonport.update.UpdateWorker
import app.bonport.widget.Widgets
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.FlowPreview
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.flow.debounce
import kotlinx.coroutines.flow.drop
import kotlinx.coroutines.launch

@OptIn(FlowPreview::class)
class BonPortApp : Application() {
    override fun onCreate() {
        super.onCreate()
        Store.init(this)
        Notifier.createChannels(this)
        // WorkManager est prêt ici en vrai (App Startup) ; pas forcément en test.
        runCatching { StatusWorker.schedule(this) }
        runCatching { UpdateWorker.schedule(this) }
        // Les widgets se redessinent dès que l'état change (message reçu, batterie, SOS…).
        scope.launch {
            Store.state.drop(1).debounce(500).collect {
                Widgets.refresh(this@BonPortApp)
                SosTileService.refresh(this@BonPortApp)
            }
        }
    }

    companion object {
        val scope = CoroutineScope(SupervisorJob() + Dispatchers.IO)
    }
}
