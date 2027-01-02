package app.backlit

import kotlinx.coroutines.flow.first
import app.backlit.social.Client
import app.backlit.social.Hosts
import app.backlit.social.Social
import app.backlit.social.Vault
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import app.backlit.data.Search
import android.app.Activity
import android.app.Application
import android.os.Bundle
import android.os.SystemClock
import android.content.Context
import android.content.res.Configuration
import androidx.room.Room
import app.backlit.data.AGENT
import app.backlit.data.AppStore
import app.backlit.data.AutoBackup
import app.backlit.data.BacklitDatabase
import app.backlit.data.Backup
import app.backlit.data.Covers
import app.backlit.data.Finder
import app.backlit.data.GridDb
import app.backlit.data.Igdb
import app.backlit.data.Library
import app.backlit.data.Lookups
import app.backlit.data.MadeArtFetcher
import app.backlit.data.MadeArtKeyer
import app.backlit.data.Phone
import app.backlit.data.Rawg
import app.backlit.data.Settings
import app.backlit.data.Steam
import app.backlit.data.Suggest
import app.backlit.data.SteamStore
import app.backlit.data.Sync
import app.backlit.data.Wikidata
import app.backlit.data.Wikipedia
import app.backlit.data.Xbox
import coil3.ComponentRegistry
import coil3.ImageLoader
import coil3.SingletonImageLoader
import coil3.network.okhttp.OkHttpNetworkFetcherFactory
import coil3.request.crossfade
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.launch
import okhttp3.Interceptor
import okhttp3.OkHttpClient
import okhttp3.Response

open class BacklitApp : Application(), SingletonImageLoader.Factory {
    override fun newImageLoader(context: Context) = pictures(context).crossfade(240).build()

    protected fun pictures(context: Context, more: ComponentRegistry.Builder.() -> Unit = {}) = ImageLoader.Builder(context).components {
        more()
        add(OkHttpNetworkFetcherFactory(callFactory = { OkHttpClient.Builder().addInterceptor(::named).build() }))
        add(MadeArtKeyer())
        add(MadeArtFetcher.Factory())
    }

    /** Wikipedia turns away whoever gives only the name of a library, and asks for a moment when many pictures are wanted at once. */
    private fun named(chain: Interceptor.Chain): Response {
        val asked = chain.request().newBuilder().header("User-Agent", AGENT).build()
        var answer = chain.proceed(asked)
        var tries = 0
        while (answer.code == 429 && tries++ < 2 && !chain.call().isCanceled()) {
            val wait = answer.header("Retry-After")?.toLongOrNull()?.times(1_000) ?: 1_500
            // Nobody looks at a page for that long. It is asked for again when it is next shown.
            if (wait > 10_000) break
            answer.close(); Thread.sleep(maxOf(wait, 500)); answer = chain.proceed(asked)
        }
        return answer
    }

    open val database by lazy { Room.databaseBuilder(this, BacklitDatabase::class.java, "backlit.db").build() }
    val library by lazy { Library(database) }
    val covers by lazy { Covers(this) }
    val settings by lazy { Settings(this) }
    val backup by lazy { Backup(library, covers, { social.kept() }, { social.remember(it) }, { settings.values.first().goals }, { all -> all.forEach { (year, goal) -> settings.setGoal(goal, year) } }, { vault.apart(it) }) }
    val autoBackup by lazy { AutoBackup(this, backup, library, settings) }
    open val rawg by lazy { Rawg() }
    open val steam by lazy { Steam() }
    open val wikipedia by lazy { Wikipedia() }
    open val wikidata by lazy { Wikidata() }
    open val phone by lazy { Phone(this) }
    open val steamStore by lazy { SteamStore() }
    open val appStore by lazy { AppStore() }
    open val gridDb by lazy { GridDb() }
    open val igdb by lazy { Igdb() }
    open val xbox by lazy { Xbox() }
    /** Asks nobody anything until the user has joined. */
    open val social by lazy { Social(this, Hosts(), Client(BuildConfig.SIGN_IN_PAGE), CoroutineScope(SupervisorJob() + Dispatchers.IO + careful())) }

    /** The library in the user's account. It does nothing for anyone who has none. */
    open val vault by lazy { Vault(this, social, library, covers, settings, CoroutineScope(SupervisorJob() + Dispatchers.IO + careful())) }
    /** Set once the app was opened, so that nothing is started only to be left. */
    @Volatile var following = false

    override fun onCreate() {
        super.onCreate()
        Crash.watch(this)
        Language.choose(this)
        registerActivityLifecycleCallbacks(object : ActivityLifecycleCallbacks {
            override fun onActivityStarted(activity: Activity) { if (shown++ == 0) { looked.set(0); UpdateJob.back(this@BacklitApp) } }
            override fun onActivityStopped(activity: Activity) { if (--shown == 0) left = SystemClock.elapsedRealtime(); if (shown == 0 && following) { vault.left(); social.left() }; if (shown == 0 && updater.state.value.ready != null) UpdateJob.left(this@BacklitApp) }
            override fun onActivityCreated(activity: Activity, state: Bundle?) { if (!warmed) { warmed = true; warm() } }
            override fun onActivityResumed(activity: Activity) {}
            override fun onActivityPaused(activity: Activity) {}
            override fun onActivitySaveInstanceState(activity: Activity, state: Bundle) {}
            override fun onActivityDestroyed(activity: Activity) {}
        })
    }

    private var warmed = false
    /** Reads the saved posts while the first page is still being set up, as that takes a moment for whoever has many. What runs every hour has no use for them. */
    protected open fun warm() { if (java.io.File(filesDir, "social/known.json").exists()) CoroutineScope(Dispatchers.IO).launch { social } }

    override fun onConfigurationChanged(now: Configuration) {
        super.onConfigurationChanged(now)
        Language.choose(this, now.locales)
    }

    /** How many pages of the app are on the screen. */
    @Volatile var shown = 0
        private set
    @Volatile private var left = -UpdateJob.AWAY
    /** Whether nobody has looked at the app for long enough to come back from a browser or a file list that it opened. */
    val away get() = shown == 0 && SystemClock.elapsedRealtime() - left >= UpdateJob.AWAY - 5_000

    /** Set while the daily job reads. */
    @Volatile var daily = false
    private val looked = java.util.concurrent.atomic.AtomicInteger()
    private val network get() = getSystemService(android.net.ConnectivityManager::class.java)
    open val online get() = network.activeNetwork != null

    /**
     * Whether to go on filling in games that nobody has opened. That stops with the app out of sight, and the next start goes on. Where data is
     * counted it comes to a few games each time the app is opened, and the daily job leaves them be.
     */
    open fun mayLook(): Boolean = if (network.isActiveNetworkMetered) shown > 0 && looked.incrementAndGet() <= COUNTED else shown > 0 || daily

    /** Held by whatever writes in the background, so that no update closes the app in the middle of it. */
    val quiet = Mutex()
    /** The same for an export, which must not have to wait for the daily job. */
    val exporting = Mutex()
    /** Android remembers when an app first came and when it last changed. */
    open val updated get() = packageManager.getPackageInfo(packageName, 0).let { it.firstInstallTime < it.lastUpdateTime }
    open val updater by lazy { Updater(this) }

    /** One change to the timer at a time, whether from the app, the lock screen or a widget. */
    val timing = Mutex()
    val lookups by lazy { Lookups(library, settings, rawg, steamStore, appStore, gridDb, steam, igdb, xbox, covers::iconFrom, ::mayLook, java.io.File(cacheDir, "boxes.json"), wikipedia, wikidata) }
    val search by lazy { Search(settings, rawg, igdb, steamStore, appStore, wikidata, wikipedia, steam) }
    val suggest by lazy { Suggest(steam, java.io.File(cacheDir, "ideas.json")) }
    val finder by lazy { Finder(settings, rawg, steamStore, appStore, wikidata) }
    /** A number for this phone, made once. It stays here when Android copies the rest to another one. */
    private val device by lazy { java.io.File(noBackupFilesDir, "device").let { file -> file.takeIf { it.exists() }?.readText()?.takeIf { it.isNotBlank() } ?: java.util.UUID.randomUUID().toString().take(8).also { file.writeText(it) } } }
    val sync by lazy { Sync({ device }, library, settings, steam, wikidata, phone, rawg, xbox, steamStore) }

    private companion object { /** How many games are asked about at a time on a connection that is paid for by use. */ const val COUNTED = 40 }
}
