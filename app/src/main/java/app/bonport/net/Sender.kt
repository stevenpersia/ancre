package app.bonport.net

import android.content.Context
import androidx.work.BackoffPolicy
import androidx.work.Constraints
import androidx.work.CoroutineWorker
import androidx.work.ExistingPeriodicWorkPolicy
import androidx.work.ForegroundInfo
import androidx.work.NetworkType
import androidx.work.OneTimeWorkRequestBuilder
import androidx.work.OutOfQuotaPolicy
import androidx.work.PeriodicWorkRequestBuilder
import androidx.work.WorkManager
import androidx.work.WorkerParameters
import androidx.work.workDataOf
import app.bonport.Battery
import app.bonport.Notifier
import app.bonport.data.AppJson
import app.bonport.data.Crypto
import app.bonport.data.Msg
import app.bonport.data.MsgType
import app.bonport.data.Store
import app.bonport.service.LinkService
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import java.util.concurrent.TimeUnit

/** Envoi des messages : file d'attente WorkManager, réessaie tant qu'il n'y a pas de réseau. */
object Sender {
    fun base(ctx: Context, type: String): Msg {
        val s = Store.current
        val (level, charging) = Battery.read(ctx)
        return Msg(type = type, from = s.myId, name = s.myName, at = System.currentTimeMillis(), battery = level, charging = charging)
    }

    fun send(ctx: Context, msg: Msg, urgent: Boolean = false) {
        val req = OneTimeWorkRequestBuilder<SendWorker>()
            .setInputData(workDataOf("msg" to AppJson.encodeToString(Msg.serializer(), msg)))
            .setConstraints(Constraints.Builder().setRequiredNetworkType(NetworkType.CONNECTED).build())
            .setBackoffCriteria(BackoffPolicy.EXPONENTIAL, 15, TimeUnit.SECONDS)
            .apply { if (urgent) setExpedited(OutOfQuotaPolicy.RUN_AS_NON_EXPEDITED_WORK_REQUEST) }
            .build()
        WorkManager.getInstance(ctx).enqueue(req)
    }
}

class SendWorker(ctx: Context, params: WorkerParameters) : CoroutineWorker(ctx, params) {
    override suspend fun doWork(): Result {
        Store.init(applicationContext)
        val h = Store.current.household ?: return Result.success()
        val raw = inputData.getString("msg") ?: return Result.failure()
        val ok = withContext(Dispatchers.IO) {
            runCatching { Ntfy.publish(h, Crypto.encrypt(h.key, raw)) }.getOrDefault(false)
        }
        return when {
            ok -> Result.success()
            runAttemptCount >= 20 -> Result.failure()
            else -> Result.retry()
        }
    }

    override suspend fun getForegroundInfo(): ForegroundInfo =
        ForegroundInfo(4242, Notifier.sendingNotification(applicationContext))
}

/** Toutes les 3 h : donne des nouvelles (batterie) et relance le service s'il a été tué. */
class StatusWorker(ctx: Context, params: WorkerParameters) : CoroutineWorker(ctx, params) {
    override suspend fun doWork(): Result {
        Store.init(applicationContext)
        if (Store.current.household == null) return Result.success()
        LinkService.start(applicationContext)
        Sender.send(applicationContext, Sender.base(applicationContext, MsgType.STATUS))
        return Result.success()
    }

    companion object {
        fun schedule(ctx: Context) {
            val req = PeriodicWorkRequestBuilder<StatusWorker>(3, TimeUnit.HOURS)
                .setConstraints(Constraints.Builder().setRequiredNetworkType(NetworkType.CONNECTED).build())
                .build()
            WorkManager.getInstance(ctx).enqueueUniquePeriodicWork("status", ExistingPeriodicWorkPolicy.KEEP, req)
        }
    }
}
