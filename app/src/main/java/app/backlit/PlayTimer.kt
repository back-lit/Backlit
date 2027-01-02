package app.backlit

import android.app.Notification
import android.app.NotificationChannel
import android.app.NotificationManager
import android.app.PendingIntent
import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import android.graphics.drawable.Icon
import app.backlit.data.GameEntry
import app.backlit.data.Mode
import app.backlit.data.Running
import app.backlit.data.Shelf
import app.backlit.ui.exactly
import app.backlit.ui.hours
import java.time.Instant
import java.time.LocalDate
import java.time.ZoneId
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.sync.withLock

/**
 * Keeps time on one game. Only the moment it started is stored, so it goes on while the app is closed and after a restart,
 * and costs no battery. The notification counts by itself and can stop it from the lock screen.
 */
object PlayTimer {
    private const val CHANNEL = "timer"
    private const val TAG = "timer"

    /** Starts on [gameId]. Time kept on another game is logged first, so it is never lost. */
    suspend fun start(app: BacklitApp, gameId: Long) = app.timing.withLock {
        val now = app.settings.values.first().timer
        val at = System.currentTimeMillis()
        if (now?.gameId == gameId) {
            // What was played before a night's pause belongs to its own day.
            if (now.paused) if (day(now) < LocalDate.now().toEpochDay()) { log(app, now, ""); app.settings.setTimer(Running(gameId, at, 0, at)) } else app.settings.setTimer(now.copy(at = at))
        } else {
            if (now != null) log(app, now, "")
            app.settings.setTimer(Running(gameId, at, 0, at))
        }
        shown(app)
    }

    suspend fun pause(app: BacklitApp) = app.timing.withLock {
        val now = app.settings.values.first().timer ?: return@withLock
        if (!now.paused) app.settings.setTimer(now.copy(at = 0, spent = now.millis()))
        shown(app)
    }

    /** Ends it and logs the time. Returns the minutes, or null when nothing was running. Under half a minute is not logged. */
    suspend fun stop(app: BacklitApp, note: String = ""): Int? = app.timing.withLock {
        val now = app.settings.values.first().timer ?: return@withLock null
        // Logged before it is forgotten, so nothing is lost when Android ends the app in between.
        log(app, now, note)
        app.settings.setTimer(null)
        shown(app)
        now.minutes()
    }

    /** Ends it without logging. The session form logs for itself, and the user can throw time away. */
    suspend fun clear(app: BacklitApp) = app.timing.withLock { app.settings.setTimer(null); shown(app) }

    private suspend fun log(app: BacklitApp, timer: Running, note: String) {
        val minutes = timer.minutes()
        val title = app.library.entry(timer.gameId)?.game?.title ?: return
        if (minutes > 0) app.library.history.doing(title, timer.gameId, say = { tr("Session logged, {1}", exactly(minutes)) }) { app.library.logSession(timer.gameId, day(timer), minutes, note) }
    }

    /** A night's play belongs to the day it began. */
    fun day(timer: Running): Long = Instant.ofEpochMilli(timer.began.takeIf { it > 0 } ?: (System.currentTimeMillis() - timer.millis())).atZone(ZoneId.systemDefault()).toLocalDate().toEpochDay()

    /** What the tile and the widget start: the game on the Playing screen, or the next one whose time nobody else counts. */
    suspend fun lead(app: BacklitApp): GameEntry? = app.settings.values.first().let { saved -> app.library.all().filter { saved.countedBy(it) == null }.lead() }

    suspend fun show(app: BacklitApp) = app.timing.withLock { shown(app) }

    private suspend fun shown(app: BacklitApp) {
        val timer = app.settings.values.first().timer
        val entry = timer?.let { app.library.entry(it.gameId) }
        // Its game was deleted.
        if (timer != null && entry == null) app.settings.setTimer(null)
        val manager = app.getSystemService(NotificationManager::class.java)
        if (timer == null || entry == null) manager.cancel(TAG, 1)
        else if (Reminder.allowed(app)) manager.notify(TAG, 1, notification(app, entry, timer))
        HomeWidget.refresh(app)
    }

    fun notification(context: Context, entry: GameEntry, timer: Running): Notification {
        channel(context)
        val left = entry.timeLeft?.let { it - timer.minutes() }?.takeIf { it > 0 }
        val text = listOfNotNull(if (timer.paused) tr("Paused at {1}", exactly(timer.minutes())) else null, left?.let { tr("About {1} left to finish", hours(it)) }).joinToString(", ")
        fun action(icon: Int, label: String, does: String) = Notification.Action.Builder(Icon.createWithResource(context, icon), label, does(context, does)).build()
        return Notification.Builder(context, CHANNEL).setSmallIcon(R.drawable.ic_timer).setContentTitle(entry.game.title)
            .setContentText(text.ifEmpty { tr("Playing now") })
            .setOngoing(true).setOnlyAlertOnce(true).setCategory(Notification.CATEGORY_STOPWATCH).setVisibility(Notification.VISIBILITY_PUBLIC)
            .setShowWhen(!timer.paused).setUsesChronometer(!timer.paused).setWhen(System.currentTimeMillis() - timer.millis())
            .setContentIntent(Reminder.opens(context, entry.game.id))
            .addAction(action(R.drawable.ic_stop, tr("Stop and log"), TimerReceiver.STOP))
            .addAction(if (timer.paused) action(R.drawable.ic_play, tr("Resume"), TimerReceiver.START) else action(R.drawable.ic_pause, tr("Pause"), TimerReceiver.PAUSE))
            .build()
    }

    /** Says what was logged when it was stopped outside the app. It goes away by itself. */
    fun told(context: Context, entry: GameEntry, minutes: Int) {
        if (!Reminder.allowed(context)) return
        channel(context)
        val text = if (minutes == 0) tr("Under a minute, so nothing was logged") else tr("{1} logged. Tap to add a note", exactly(minutes))
        context.getSystemService(NotificationManager::class.java).notify(TAG, 2, Notification.Builder(context, CHANNEL).setSmallIcon(R.drawable.ic_timer)
            .setContentTitle(entry.game.title).setContentText(text).setAutoCancel(true).setVisibility(Notification.VISIBILITY_PUBLIC).setTimeoutAfter(10 * 60_000L)
            .setContentIntent(Reminder.opens(context, entry.game.id)).build())
    }

    private fun channel(context: Context) = context.getSystemService(NotificationManager::class.java).createNotificationChannel(
        // Silent, yet important enough for the lock screen.
        NotificationChannel(CHANNEL, tr("Session timer"), NotificationManager.IMPORTANCE_DEFAULT).apply { setSound(null, null); enableVibration(false); lockscreenVisibility = Notification.VISIBILITY_PUBLIC },
    )

    /** With [gameId], a start is for that game and no other. */
    fun does(context: Context, what: String, gameId: Long? = null): PendingIntent =
        PendingIntent.getBroadcast(context, gameId?.toInt() ?: 0, Intent(context, TimerReceiver::class.java).setAction(what).apply { if (gameId != null) putExtra(TimerReceiver.GAME, gameId) }, PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE)
}

/** The game that leads the Playing screen: the last one played that is not paused. */
fun List<GameEntry>.lead(): GameEntry? = filter { it.game.shelf == Shelf.PLAYING }
    .sortedWith(compareBy<GameEntry> { it.game.status == Mode.PAUSED }.thenByDescending { it.game.touchedAt }.thenByDescending { it.game.id }).firstOrNull()

/** The buttons of the notification and the widget. */
class TimerReceiver : BroadcastReceiver() {
    override fun onReceive(context: Context, intent: Intent) {
        val app = context.applicationContext as BacklitApp
        work { act(app, intent.action, intent.getLongExtra(GAME, 0).takeIf { it > 0 }) }
    }

    companion object {
        const val START = "app.backlit.TIMER_START"
        const val PAUSE = "app.backlit.TIMER_PAUSE"
        const val STOP = "app.backlit.TIMER_STOP"

        const val GAME = "game"

        suspend fun act(app: BacklitApp, action: String?, gameId: Long? = null) {
            when (action) {
                // With nothing to resume, it starts on the current game.
                START -> (gameId?.takeIf { app.library.entry(it) != null } ?: app.settings.values.first().timer?.gameId ?: PlayTimer.lead(app)?.game?.id)?.let { PlayTimer.start(app, it) }
                PAUSE -> PlayTimer.pause(app)
                STOP -> {
                    val entry = app.settings.values.first().timer?.let { app.library.entry(it.gameId) }
                    val minutes = PlayTimer.stop(app)
                    if (entry != null && minutes != null) PlayTimer.told(app, entry, minutes)
                }
            }
        }
    }
}
