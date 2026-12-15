package app.bonport.update

import android.app.PendingIntent
import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import android.content.pm.PackageInstaller
import android.net.Uri
import android.os.Build
import android.provider.Settings
import androidx.core.content.IntentCompat
import androidx.work.Constraints
import androidx.work.CoroutineWorker
import androidx.work.ExistingPeriodicWorkPolicy
import androidx.work.NetworkType
import androidx.work.PeriodicWorkRequestBuilder
import androidx.work.WorkManager
import androidx.work.WorkerParameters
import app.bonport.BonPortApp
import app.bonport.BuildConfig
import app.bonport.Notifier
import app.bonport.data.AppJson
import app.bonport.data.Store
import app.bonport.data.UpdateInfo
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import kotlinx.serialization.SerialName
import kotlinx.serialization.Serializable
import okhttp3.OkHttpClient
import okhttp3.Request
import java.io.File
import java.util.concurrent.TimeUnit

/**
 * Mises à jour intégrées : GitHub publie chaque version signée (« Releases » du dépôt public),
 * Ancre la trouve, la télécharge et demande à Android de l'installer.
 * Android vérifie lui-même que la nouvelle version est signée avec la même clé.
 */
object Updater {
    const val REPO = "stevenpersia/ancre"
    private const val API = "https://api.github.com/repos/$REPO/releases/latest"
    private const val APK_NAME = "Ancre.apk"

    sealed interface Status {
        data object Idle : Status
        data object Checking : Status
        data class Downloading(val percent: Int) : Status
        data object Installing : Status
        data class Failed(val message: String) : Status
    }

    val status = MutableStateFlow<Status>(Status.Idle)

    /** Vrai quand l'écran d'Ancre est affiché (pour savoir si on peut ouvrir l'écran d'installation). */
    @Volatile var appVisible = false

    private val http = OkHttpClient.Builder()
        .connectTimeout(20, TimeUnit.SECONDS)
        .readTimeout(60, TimeUnit.SECONDS)
        .build()

    // ——— Lecture de la dernière version publiée ———

    @Serializable
    internal data class GhAsset(
        val name: String,
        @SerialName("browser_download_url") val url: String,
        val size: Long = 0,
    )

    @Serializable
    internal data class GhRelease(
        @SerialName("tag_name") val tag: String,
        val name: String? = null,
        val body: String? = null,
        val draft: Boolean = false,
        val prerelease: Boolean = false,
        val assets: List<GhAsset> = emptyList(),
    )

    /** « v1.0.12 » → 12 (le dernier nombre est le numéro de version Android). */
    internal fun codeOf(tag: String): Int? = Regex("""(\d+)\s*$""").find(tag)?.groupValues?.get(1)?.toIntOrNull()

    /** Les notes de version, sans les lignes techniques ajoutées aux commits. */
    internal fun cleanNotes(body: String?): String =
        body.orEmpty().lines()
            .filterNot { it.startsWith("Co-Authored-By:") || it.startsWith("Claude-Session:") }
            .joinToString("\n").trim()

    /** Analyse la réponse de GitHub ; null si rien d'installable. */
    internal fun parse(json: String): UpdateInfo? {
        val r = AppJson.decodeFromString(GhRelease.serializer(), json)
        if (r.draft || r.prerelease) return null
        val code = codeOf(r.tag) ?: return null
        val apk = r.assets.firstOrNull { it.name == APK_NAME } ?: r.assets.firstOrNull { it.name.endsWith(".apk") } ?: return null
        return UpdateInfo(code, r.tag.removePrefix("v"), cleanNotes(r.body), apk.url, apk.size)
    }

    fun isNewer(u: UpdateInfo?): Boolean = u != null && u.code > BuildConfig.VERSION_CODE

    /** Interroge GitHub et enregistre le résultat. Renvoie la mise à jour trouvée (ou null). */
    suspend fun check(ctx: Context): UpdateInfo? = withContext(Dispatchers.IO) {
        Store.init(ctx)
        val req = Request.Builder().url(API)
            .header("Accept", "application/vnd.github+json")
            .header("User-Agent", "Ancre")
            .build()
        val found = http.newCall(req).execute().use { r ->
            when {
                r.code == 404 -> null // aucune version publiée pour l'instant
                !r.isSuccessful -> throw IllegalStateException("GitHub répond ${r.code}")
                else -> parse(r.body!!.string())
            }
        }
        val update = found?.takeIf(::isNewer)
        Store.update { it.copy(update = update, updateCheckedAt = System.currentTimeMillis()) }
        update
    }

    /** Vérifie en tâche de fond si la dernière vérification date de plus de [maxAgeMs]. */
    fun checkIfStale(ctx: Context, maxAgeMs: Long = 6 * 3_600_000L) {
        val s = Store.current
        if (s.update != null && !isNewer(s.update)) Store.update { it.copy(update = null) } // déjà installée
        if (System.currentTimeMillis() - s.updateCheckedAt < maxAgeMs) return
        BonPortApp.scope.launch { runCatching { check(ctx) } }
    }

    // ——— Téléchargement et installation ———

    /** Android doit autoriser Ancre à installer des applis (demandé une seule fois). */
    fun canInstall(ctx: Context): Boolean =
        Build.VERSION.SDK_INT < 26 || ctx.packageManager.canRequestPackageInstalls()

    fun allowInstallIntent(ctx: Context): Intent =
        Intent(Settings.ACTION_MANAGE_UNKNOWN_APP_SOURCES, Uri.parse("package:${ctx.packageName}"))

    /** Télécharge puis installe la mise à jour [u]. Suivre l'avancement avec [status]. */
    fun start(ctx: Context, u: UpdateInfo) {
        val app = ctx.applicationContext
        if (status.value is Status.Downloading || status.value is Status.Installing) return
        BonPortApp.scope.launch {
            try {
                status.value = Status.Downloading(0)
                val file = download(app, u)
                status.value = Status.Installing
                install(app, file)
            } catch (e: Exception) {
                status.value = Status.Failed(e.message ?: "erreur inconnue")
            }
        }
    }

    private fun download(ctx: Context, u: UpdateInfo): File {
        val dir = File(ctx.cacheDir, "updates").apply { mkdirs() }
        dir.listFiles()?.forEach { it.delete() } // anciennes versions
        val file = File(dir, "ancre-${u.code}.apk")
        val req = Request.Builder().url(u.url).header("User-Agent", "Ancre").build()
        http.newCall(req).execute().use { r ->
            if (!r.isSuccessful) throw IllegalStateException("téléchargement impossible (${r.code})")
            val body = r.body ?: throw IllegalStateException("téléchargement vide")
            val total = body.contentLength().takeIf { it > 0 } ?: u.size
            body.byteStream().use { input ->
                file.outputStream().use { out ->
                    val buf = ByteArray(64 * 1024)
                    var done = 0L
                    var lastPct = -1
                    while (true) {
                        val n = input.read(buf)
                        if (n < 0) break
                        out.write(buf, 0, n)
                        done += n
                        if (total > 0) {
                            val pct = (done * 100 / total).toInt().coerceIn(0, 100)
                            if (pct != lastPct) { lastPct = pct; status.value = Status.Downloading(pct) }
                        }
                    }
                }
            }
        }
        if (u.size > 0 && file.length() != u.size) throw IllegalStateException("fichier incomplet, réessaie")
        return file
    }

    private fun install(ctx: Context, file: File) {
        val installer = ctx.packageManager.packageInstaller
        val params = PackageInstaller.SessionParams(PackageInstaller.SessionParams.MODE_FULL_INSTALL).apply {
            setAppPackageName(ctx.packageName)
            // Android 12+ : plus de confirmation dès qu'Ancre s'est déjà mise à jour elle-même une fois.
            if (Build.VERSION.SDK_INT >= 31) setRequireUserAction(PackageInstaller.SessionParams.USER_ACTION_NOT_REQUIRED)
        }
        val id = installer.createSession(params)
        installer.openSession(id).use { session ->
            session.openWrite("ancre.apk", 0, file.length()).use { out ->
                file.inputStream().use { it.copyTo(out) }
                session.fsync(out)
            }
            val intent = Intent(ctx, UpdateReceiver::class.java).setAction(UpdateReceiver.ACTION)
            val flags = PendingIntent.FLAG_UPDATE_CURRENT or (if (Build.VERSION.SDK_INT >= 31) PendingIntent.FLAG_MUTABLE else 0)
            session.commit(PendingIntent.getBroadcast(ctx, id, intent, flags).intentSender)
        }
    }

    /** Notifie une seule fois par version (quand l'app n'est pas ouverte). */
    internal fun notifyIfNew(ctx: Context, u: UpdateInfo) {
        if (Store.current.updateNotifiedCode >= u.code) return
        Store.update { it.copy(updateNotifiedCode = u.code) }
        Notifier.event(
            ctx, Notifier.CH_INFO, ID_NOTIF, "Mise à jour d'Ancre disponible",
            "Version ${u.name}" + (u.notes.lineSequence().firstOrNull()?.takeIf { it.isNotBlank() }?.let { " : $it" } ?: "") +
                ". Ouvre Ancre pour l'installer.",
        )
    }

    const val ID_NOTIF = 3
}

/** Réponse d'Android à l'installation. */
class UpdateReceiver : BroadcastReceiver() {
    override fun onReceive(context: Context, intent: Intent) {
        when (val code = intent.getIntExtra(PackageInstaller.EXTRA_STATUS, Int.MIN_VALUE)) {
            PackageInstaller.STATUS_PENDING_USER_ACTION -> {
                val confirm = IntentCompat.getParcelableExtra(intent, Intent.EXTRA_INTENT, Intent::class.java) ?: return
                confirm.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
                if (Updater.appVisible) {
                    context.startActivity(confirm)
                } else {
                    // Ancre n'est plus à l'écran : Android interdit d'ouvrir une fenêtre, on passe par une notification.
                    Updater.status.value = Updater.Status.Idle
                    Notifier.event(context, Notifier.CH_INFO, Updater.ID_NOTIF, "Mise à jour d'Ancre prête", "Ouvre Ancre et touche « Mettre à jour » pour l'installer.")
                }
            }
            PackageInstaller.STATUS_SUCCESS -> Updater.status.value = Updater.Status.Idle
            PackageInstaller.STATUS_FAILURE_ABORTED -> Updater.status.value = Updater.Status.Idle // « Annuler » sur l'écran d'Android
            else -> {
                val msg = intent.getStringExtra(PackageInstaller.EXTRA_STATUS_MESSAGE)
                Updater.status.value = Updater.Status.Failed(
                    if (code == PackageInstaller.STATUS_FAILURE_CONFLICT) {
                        "cette version n'est pas signée avec la même clé"
                    } else {
                        msg ?: "installation refusée ($code)"
                    },
                )
            }
        }
    }

    companion object {
        const val ACTION = "app.bonport.UPDATE_STATUS"
    }
}

/** Vérification régulière (deux fois par jour) des nouvelles versions. */
class UpdateWorker(ctx: Context, params: WorkerParameters) : CoroutineWorker(ctx, params) {
    override suspend fun doWork(): Result {
        val u = runCatching { Updater.check(applicationContext) }.getOrElse { return Result.retry() }
        if (u != null && !Updater.appVisible) Updater.notifyIfNew(applicationContext, u)
        return Result.success()
    }

    companion object {
        fun schedule(ctx: Context) {
            val req = PeriodicWorkRequestBuilder<UpdateWorker>(12, TimeUnit.HOURS)
                .setConstraints(Constraints.Builder().setRequiredNetworkType(NetworkType.CONNECTED).build())
                .build()
            WorkManager.getInstance(ctx).enqueueUniquePeriodicWork("update-check", ExistingPeriodicWorkPolicy.KEEP, req)
        }
    }
}
