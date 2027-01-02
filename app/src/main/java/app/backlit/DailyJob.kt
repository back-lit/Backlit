package app.backlit

import android.app.job.JobInfo
import android.app.job.JobParameters
import android.app.job.JobScheduler
import android.app.job.JobService
import android.content.ComponentName
import android.content.Context
import android.util.Log
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.cancel
import kotlinx.coroutines.launch
import kotlinx.coroutines.sync.withLock

/**
 * Once a day: reads play time and writes the weekly backup if it is due. Android forgets which app was on screen
 * after about a week, so phone hours would be lost if Backlit only looked when opened.
 */
class DailyJob : JobService() {
    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.Default)

    override fun onStartJob(params: JobParameters?): Boolean {
        val app = application as BacklitApp
        scope.launch {
            try { app.quiet.withLock {
                step { app.sync.phone() }
                // The hours on this phone are read either way. Everything else waits for a connection.
                if (!app.online) { step { app.autoBackup.runIfDue() }; step { Reminder.month(app) }; step { Reminder.run(app) }; step { HomeWidget.refresh(app) }; return@withLock }
                // Offline or refused, the next read catches up, and Settings shows the problem when opened.
                step { app.sync.steam() }
                step { app.sync.xbox() }
                step { app.vault.sync() }
                step { Reminder.ended(app) }
                step { app.autoBackup.runIfDue() }
                step { Reminder.month(app) }
                step { app.sync.releases() }
                step { Reminder.run(app) }
                step { HomeWidget.refresh(app) }
                // These can take minutes, and Android may stop the job in the middle.
                step { Reminder.replies(app) }
                step { app.sync.feats() }
                step { app.sync.prices() }
                step { Reminder.news(app) }
                app.daily = true
                try { step { app.lookups.gather() } } finally { app.daily = false }
            } } finally { jobFinished(params, false) }
        }
        return true
    }

    override fun onStopJob(params: JobParameters) = true

    override fun onDestroy() = scope.cancel()

    companion object {
        /** One part that fails leaves the ones after it standing. */
        internal suspend fun step(block: suspend () -> Unit) { try { block() } catch (e: CancellationException) { throw e } catch (e: Exception) { Log.w("Backlit", "Part of the daily job failed: ${e.javaClass.name}") } }

        private const val ID = 1

        fun schedule(context: Context, needed: Boolean) {
            val jobs = context.getSystemService(JobScheduler::class.java)
            if (!needed) jobs.cancel(ID)
            else if (jobs.getPendingJob(ID) == null) jobs.schedule(
                JobInfo.Builder(ID, ComponentName(context, DailyJob::class.java)).setPeriodic(86_400_000L).setPersisted(true).build(),
            )
        }
    }
}
