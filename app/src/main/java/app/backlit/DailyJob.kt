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
 * Once a day: reads play time and writes the weekly backup if it is due. Android forgets which app was on screen
 * after about a week, so phone hours would be lost if Backlit only looked when opened.
 */
class DailyJob : JobService() {
    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.Default)

    override fun onStartJob(params: JobParameters?): Boolean {
        val app = application as BacklitApp
        scope.launch {
            app.quiet.withLock {
                app.sync.phone()
                try {
                    app.sync.steam()
                } catch (e: SteamException) {
                    // Offline or refused. The next read catches up, and Settings shows the problem when opened.
                }
                try { app.sync.xbox() } catch (e: LinkException) { /* The same. */ }
                try { app.sync.retro() } catch (e: LinkException) { /* The same. */ }
                app.autoBackup.runIfDue()
                app.sync.releases()
                app.sync.prices()
                app.lookups.gather()
                Reminder.run(app)
                Reminder.news(app)
                Reminder.month(app)
                HomeWidget.refresh(app)
            }
            jobFinished(params, false)
        }
        return true
    }

    override fun onStopJob(params: JobParameters) = true

    override fun onDestroy() = scope.cancel()

    companion object {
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
