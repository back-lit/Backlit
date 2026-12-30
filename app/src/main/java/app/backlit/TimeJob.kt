package app.backlit

import android.app.job.JobInfo
import android.app.job.JobParameters
import android.app.job.JobScheduler
import android.app.job.JobService
import android.content.ComponentName
import android.content.Context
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
    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.Default)

    override fun onStartJob(params: JobParameters?): Boolean {
        val app = application as BacklitApp
        scope.launch {
            read(app)
            jobFinished(params, false)
        }
        return true
    }

    override fun onStopJob(params: JobParameters) = false

    override fun onDestroy() = scope.cancel()

    companion object {
        private const val ID = 2
        private const val EVERY = 3_600_000L

        /** Reads both totals, then asks about an evening that is over. */
        suspend fun read(app: BacklitApp) = app.quiet.withLock {
            var gained = 0
            var playing: Long? = null
            // Without an answer nobody knows whether the game is over, so the question waits.
            val sure = try { app.sync.steam()?.let { gained += it.updated; playing = it.playing; it.sure } ?: true } catch (e: SteamException) { false }
            // Xbox does not say who is playing. Time that still grew just now may not be over.
            var growing = emptySet<Long>()
            try { app.sync.xbox()?.let { gained += it.updated; growing = it.touched } } catch (e: LinkException) { /* The next read catches up. */ }
            if (sure) Evening.ask(app, playing, growing)
            if (gained > 0) HomeWidget.refresh(app)
        }

        fun schedule(context: Context, needed: Boolean) {
            NightRead.set(context, needed)
            val jobs = context.getSystemService(JobScheduler::class.java)
            if (!needed) jobs.cancel(ID)
            else if (jobs.getPendingJob(ID)?.intervalMillis != EVERY) jobs.schedule(
                JobInfo.Builder(ID, ComponentName(context, TimeJob::class.java)).setPeriodic(EVERY).setPersisted(true).build(),
            )
        }
    }
}
