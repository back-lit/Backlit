package app.backlit

import android.app.PendingIntent
import android.app.job.JobInfo
import android.app.job.JobParameters
import android.app.job.JobScheduler
import android.app.job.JobService
import android.content.BroadcastReceiver
import android.content.ComponentName
import android.content.Context
import android.content.Intent
import android.content.pm.PackageInfo
import android.content.pm.PackageInstaller
import android.content.pm.PackageManager
import android.os.Build
import app.backlit.data.http
import java.io.File
import java.io.IOException
import java.net.HttpURLConnection
import java.net.URL
import java.security.MessageDigest
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.cancel
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import kotlinx.coroutines.withContext
import kotlinx.serialization.SerialName
import kotlinx.serialization.Serializable
import kotlinx.serialization.json.Json

/** [ready] is the version that is downloaded and waits. [failed] when Android would not install it. */
data class UpdateState(val ready: String? = null, val busy: Boolean = false, val failed: Boolean = false)

/**
 * Keeps Backlit up to date from its releases on GitHub. What it downloads must be a newer Backlit signed with the same key,
 * and Android checks that key again. From Android 12 on an app may update itself without a question. Before that, and when
 * Android wants to ask all the same, the user starts it with a tap.
 */
class Updater(
    private val app: BacklitApp,
    /** Off in builds for trying things out, as those are signed with another key. */
    val on: Boolean = BuildConfig.RELEASES.isNotEmpty() && !BuildConfig.DEBUG,
    private val asks: String = "https://api.github.com/repos/${BuildConfig.RELEASES}/releases/latest",
    private val gives: String = "https://github.com/${BuildConfig.RELEASES}/releases/download/",
    private val current: String = BuildConfig.VERSION_NAME,
    private val installer: Installer = Installer(app),
) {
    enum class Answer { NEWEST, READY, SILENT }

    @Serializable private class Release(@SerialName("tag_name") val tag: String, val assets: List<Asset> = emptyList())
    @Serializable private class Asset(val name: String, @SerialName("browser_download_url") val url: String, val size: Long = 0, val digest: String? = null)

    /** It came whole, and is not what it should be. */
    private class Unfit : IOException("Not a newer Backlit")

    private val now = MutableStateFlow(UpdateState())
    val state = now.asStateFlow()
    private val turn = Mutex()
    private val folder get() = File(app.cacheDir, "update")
    private fun file(version: String) = File(folder, "$version.apk")

    /** Finds what an earlier look downloaded, and clears away what is installed by now. */
    suspend fun load() = turn.withLock { withContext(Dispatchers.IO) { find() } }

    private fun find() {
        if (now.value.ready?.let { file(it).exists() } == true) return
        val (newer, old) = folder.listFiles().orEmpty().partition { it.extension == "apk" && it.nameWithoutExtension newerThan current }
        old.forEach { it.delete() }
        now.update { it.copy(ready = newer.maxByOrNull { file -> file.lastModified() }?.nameWithoutExtension) }
    }

    /** Asks GitHub for the newest release and downloads it if it is newer than this one. */
    suspend fun check(): Answer = turn.withLock {
        now.update { it.copy(busy = true, failed = false) }
        try {
            withContext(Dispatchers.IO) {
                find()
                val (status, body) = http(asks)
                // No release at all is an answer too.
                if (status != 200 && status != 404) return@withContext Answer.SILENT
                val release = if (status == 200) JSON.decodeFromString<Release>(body) else null
                val version = release?.tag?.removePrefix("v")?.takeIf { it.matches(VERSION) && it newerThan current }
                val asset = release?.assets?.find { it.name.endsWith(".apk") && it.url.startsWith(gives) }
                // One that was taken back must not be installed any more.
                now.value.ready?.let { had -> if (version == null || had newerThan version) { file(had).delete(); now.update { it.copy(ready = null) } } }
                if (version != null && asset != null && now.value.ready != version) try {
                    fetch(asset, version)
                    now.update { it.copy(ready = version) }
                } catch (e: Unfit) {
                    // The same file would be no better the next time the app opens. Tomorrow there may be another.
                    app.settings.setUpdateCheckedAt(System.currentTimeMillis())
                    throw e
                }
                app.settings.setUpdateCheckedAt(System.currentTimeMillis())
                if (now.value.ready != null) Answer.READY else Answer.NEWEST
            }
        } catch (e: IOException) {
            Answer.SILENT
        } catch (e: IllegalArgumentException) {
            // Something other than what GitHub is known to send.
            Answer.SILENT
        } finally {
            now.update { it.copy(busy = false) }
        }
    }

    /** Leaves nothing behind that is cut off, was changed on the way, or is not a newer Backlit from the same hand. */
    private fun fetch(asset: Asset, version: String) {
        folder.mkdirs(); folder.listFiles().orEmpty().forEach { it.delete() }
        now.update { it.copy(ready = null) }
        val part = File(folder, "part.apk")
        val connection = URL(asset.url).openConnection() as HttpURLConnection
        connection.connectTimeout = 10_000; connection.readTimeout = 30_000
        connection.setRequestProperty("User-Agent", "Backlit")
        try {
            if (connection.responseCode != 200) throw IOException("${connection.responseCode}")
            val sum = MessageDigest.getInstance("SHA-256")
            var size = 0L
            connection.inputStream.use { from ->
                part.outputStream().use { to ->
                    val some = ByteArray(65_536)
                    while (true) {
                        val read = from.read(some); if (read < 0) break
                        size += read; if (size > MOST) throw IOException("Too long")
                        sum.update(some, 0, read); to.write(some, 0, read)
                    }
                }
            }
            val found = "sha256:" + sum.digest().joinToString("") { "%02x".format(it) }
            if (size != asset.size || asset.digest != null && asset.digest != found) throw Unfit()
            if (!installer.fits(part)) throw Unfit()
            if (!part.renameTo(file(version))) throw IOException("Not kept")
        } finally {
            connection.disconnect(); part.delete()
        }
    }

    /** Whether the version that waits needs a tap, because Android asks first. */
    fun needsTap(saved: app.backlit.data.Preferences) = !installer.quiet || saved.updateAsks == state.value.ready

    /** Installs what waits, if nobody is looking and nothing is being written. Android closes the app for it. */
    suspend fun installQuietly() {
        load()
        val saved = app.settings.values.first()
        val version = state.value.ready ?: return
        if (!on || !saved.updates || needsTap(saved)) return
        // The daily look can come seconds after the app was left.
        if (app.away) app.quiet.withLock { app.exporting.withLock { if (app.away) install(version, tapped = false) } } else if (app.shown == 0) UpdateJob.left(app)
    }

    suspend fun installNow() { state.value.ready?.let { now.update { was -> was.copy(failed = false) }; install(it, tapped = true) } }

    private suspend fun install(version: String, tapped: Boolean) {
        try { withContext(Dispatchers.IO) { installer.install(file(version), version, tapped) } }
        catch (e: IOException) { refused(version, tapped) }
        catch (e: SecurityException) { refused(version, tapped) }
    }

    /** Android asks or refuses. From here on this version waits for a tap instead of trying again every day. */
    suspend fun refused(version: String, tapped: Boolean) {
        app.settings.setUpdateAsks(version)
        if (tapped) now.update { it.copy(failed = true) }
    }

    companion object {
        private val JSON = Json { ignoreUnknownKeys = true }
        private val VERSION = Regex("""\d{1,6}(\.\d{1,6}){0,3}""")
        private const val MOST = 100_000_000L

        /** "3.10" is newer than "3.9", and "3.3.0" is the same as "3.3". */
        infix fun String.newerThan(other: String): Boolean {
            fun parts(of: String) = of.split(".").map { it.toIntOrNull() ?: 0 }
            val (a, b) = parts(this) to parts(other)
            return (0 until maxOf(a.size, b.size)).map { a.getOrElse(it) { 0 }.compareTo(b.getOrElse(it) { 0 }) }.firstOrNull { it != 0 }?.let { it > 0 } ?: false
        }
    }
}

/** The part Android does. */
open class Installer(private val context: Context) {
    open val quiet get() = Build.VERSION.SDK_INT >= 31

    /** A newer version of this app, signed with the same key. */
    open fun fits(file: File): Boolean {
        val packages = context.packageManager
        val flag = if (Build.VERSION.SDK_INT >= 28) PackageManager.GET_SIGNING_CERTIFICATES else @Suppress("DEPRECATION") PackageManager.GET_SIGNATURES
        val new = packages.getPackageArchiveInfo(file.path, flag) ?: return false
        val own = packages.getPackageInfo(context.packageName, flag)
        // Some versions of Android do not say who signed a file. They still look when it is installed.
        return new.packageName == context.packageName && new.code > own.code && (new.keys == null || new.keys == own.keys)
    }

    @Suppress("DEPRECATION")
    private val PackageInfo.code get() = if (Build.VERSION.SDK_INT >= 28) longVersionCode else versionCode.toLong()

    @Suppress("DEPRECATION")
    private val PackageInfo.keys get() = (if (Build.VERSION.SDK_INT >= 28) signingInfo?.apkContentsSigners else signatures)?.toSet()?.takeIf { it.isNotEmpty() }

    /** Hands the file to Android. The answer comes to [UpdateAnswer]. */
    open fun install(file: File, version: String, tapped: Boolean) {
        val installer = context.packageManager.packageInstaller
        // One that was left lying, such as a question nobody answered.
        installer.mySessions.forEach { try { installer.abandonSession(it.sessionId) } catch (e: SecurityException) { } }
        val wish = PackageInstaller.SessionParams(PackageInstaller.SessionParams.MODE_FULL_INSTALL)
        wish.setAppPackageName(context.packageName); wish.setSize(file.length())
        if (Build.VERSION.SDK_INT >= 31) wish.setRequireUserAction(PackageInstaller.SessionParams.USER_ACTION_NOT_REQUIRED)
        val id = installer.createSession(wish)
        try {
            installer.openSession(id).use { session ->
                session.openWrite("backlit", 0, file.length()).use { to -> file.inputStream().use { it.copyTo(to) }; session.fsync(to) }
                val answer = Intent(context, UpdateAnswer::class.java).putExtra(UpdateAnswer.VERSION, version).putExtra(UpdateAnswer.TAPPED, tapped)
                // Android writes its answer into this one, so it has to be open to change.
                val open = if (Build.VERSION.SDK_INT >= 31) PendingIntent.FLAG_MUTABLE else 0
                session.commit(PendingIntent.getBroadcast(context, 0, answer, PendingIntent.FLAG_UPDATE_CURRENT or open).intentSender)
            }
        } catch (e: IOException) {
            installer.abandonSession(id); throw e
        }
    }
}

/** What Android says to an update. When it went well, this version is gone before it could hear. */
class UpdateAnswer : BroadcastReceiver() {
    override fun onReceive(context: Context, intent: Intent) {
        val status = intent.getIntExtra(PackageInstaller.EXTRA_STATUS, PackageInstaller.STATUS_FAILURE)
        val version = intent.getStringExtra(VERSION) ?: return
        val tapped = intent.getBooleanExtra(TAPPED, false)
        // "Cancel" in Android's question is an answer, not a failure.
        if (status == PackageInstaller.STATUS_SUCCESS || tapped && status == PackageInstaller.STATUS_FAILURE_ABORTED) return
        if (status == PackageInstaller.STATUS_PENDING_USER_ACTION && tapped) {
            @Suppress("DEPRECATION") val question = intent.getParcelableExtra<Intent>(Intent.EXTRA_INTENT) ?: return
            return context.startActivity(question.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK))
        }
        val app = context.applicationContext as BacklitApp
        val pending = goAsync()
        CoroutineScope(Dispatchers.Default).launch { try { app.updater.refused(version, tapped) } finally { pending.finish() } }
    }

    companion object {
        const val VERSION = "app.backlit.VERSION"
        const val TAPPED = "app.backlit.TAPPED"
    }
}

/** Once a day it looks for a new version. A quarter of an hour after the app was left, it installs the one that waits. */
class UpdateJob : JobService() {
    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.Default)

    override fun onStartJob(params: JobParameters): Boolean {
        val updater = (application as BacklitApp).updater
        scope.launch {
            try {
                if (params.jobId == DAILY) DailyJob.step { updater.check() }
                DailyJob.step { updater.installQuietly() }
            } finally { jobFinished(params, false) }
        }
        return true
    }

    override fun onStopJob(params: JobParameters) = false

    override fun onDestroy() = scope.cancel()

    companion object {
        const val DAILY = 3
        const val SOON = 4
        /** Long enough to come back from a browser or a file list that Backlit opened. */
        const val AWAY = 900_000L

        private fun job(context: Context, id: Int) = JobInfo.Builder(id, ComponentName(context, UpdateJob::class.java))

        fun schedule(context: Context, needed: Boolean) {
            val jobs = context.getSystemService(JobScheduler::class.java)
            if (!needed) { jobs.cancel(DAILY); jobs.cancel(SOON) }
            else if (jobs.getPendingJob(DAILY)?.networkType != JobInfo.NETWORK_TYPE_ANY) jobs.schedule(job(context, DAILY).setRequiredNetworkType(JobInfo.NETWORK_TYPE_ANY).setPeriodic(86_400_000L).setPersisted(true).build())
        }

        fun left(context: Context) { context.getSystemService(JobScheduler::class.java).schedule(job(context, SOON).setMinimumLatency(AWAY).build()) }
        fun back(context: Context) = context.getSystemService(JobScheduler::class.java).cancel(SOON)
    }
}
