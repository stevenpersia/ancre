package app.bonport

import android.app.Application
import app.bonport.data.Store
import app.bonport.net.StatusWorker
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob

class BonPortApp : Application() {
    override fun onCreate() {
        super.onCreate()
        Store.init(this)
        Notifier.createChannels(this)
        // WorkManager est prêt ici en vrai (App Startup) ; pas forcément en test.
        runCatching { StatusWorker.schedule(this) }
    }

    companion object {
        val scope = CoroutineScope(SupervisorJob() + Dispatchers.IO)
    }
}
