package app.backlit

import java.io.IOException
import kotlinx.coroutines.flow.first
import android.app.job.JobInfo
import android.app.job.JobParameters
import android.app.job.JobScheduler
import android.app.job.JobService
import android.content.ComponentName
import android.content.Context
import android.os.Build
import app.backlit.data.LinkException
import app.backlit.data.SteamException
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.cancel
import kotlinx.coroutines.launch
import kotlinx.coroutines.sync.withLock

/**
 * Every hour: asks Steam and Xbox for their totals. They do not say when the time was played, only when a game
 * was last played, so two evenings that are read together would become one entry. Looking often keeps them apart.
 */
class TimeJob : JobService() {
    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.Default + careful())

    override fun onStartJob(params: JobParameters?): Boolean {
        val app = application as BacklitApp
        scope.launch {
            try { read(app) } finally { jobFinished(params, false) }
        }
        return true
    }

    override fun onStopJob(params: JobParameters) = false

    override fun onDestroy() = scope.cancel()

    companion object {
        private const val ID = 2
        private const val NIGHT = 5
        private const val EVERY = 3_600_000L

        /** Reads both totals, then asks about an evening that is over. */
        suspend fun read(app: BacklitApp) = app.quiet.withLock {
            var gained = 0
            var playing: Long? = null
            // Time that still grew just now may not be over, unless Steam shows that nobody is playing. Xbox never does.
            val growing = mutableSetOf<Long>()
            // Without an answer nobody knows whether a game on Steam is over, so questions about those wait.
            val silent = try { app.sync.steam()?.let { gained += it.updated; playing = it.playing; growing += it.growing }; false } catch (e: SteamException) { true }
            try { app.sync.xbox()?.let { gained += it.updated; growing += it.touched } } catch (e: LinkException) { /* The next read catches up. */ }
            Evening.ask(app, playing, growing, silent)
            if (gained > 0) {
                HomeWidget.refresh(app)
                // So that the web, or another phone, knows of it as well.
                if (app.settings.values.first().let { it.steamConnected || it.xboxConnected }) try { app.vault.sync(look = false) } catch (e: IOException) { /* The app sends it the next time. */ }
            }
        }

        /** Reads right away. */
        fun now(context: Context) {
            val job = JobInfo.Builder(NIGHT, ComponentName(context, TimeJob::class.java)).setRequiredNetworkType(JobInfo.NETWORK_TYPE_ANY)
            if (Build.VERSION.SDK_INT >= 31) job.setExpedited(true) else job.setOverrideDeadline(60_000)
            context.getSystemService(JobScheduler::class.java).schedule(job.build())
        }

        fun schedule(context: Context, needed: Boolean) {
            NightRead.set(context, needed)
            val jobs = context.getSystemService(JobScheduler::class.java)
            if (!needed) jobs.cancel(ID)
            else if (jobs.getPendingJob(ID)?.let { it.intervalMillis == EVERY && it.networkType != JobInfo.NETWORK_TYPE_NONE } != true) jobs.schedule(
                JobInfo.Builder(ID, ComponentName(context, TimeJob::class.java)).setPeriodic(EVERY).setRequiredNetworkType(JobInfo.NETWORK_TYPE_ANY).setPersisted(true).build(),
            )
        }
    }
}
