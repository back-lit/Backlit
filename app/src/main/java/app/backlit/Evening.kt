package app.backlit

import android.app.AlarmManager
import android.app.Notification
import android.app.NotificationChannel
import android.app.NotificationManager
import android.app.PendingIntent
import android.app.RemoteInput
import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import android.graphics.drawable.Icon
import android.net.Uri
import android.os.Build
import app.backlit.data.FROM_STEAM
import app.backlit.data.FROM_XBOX
import app.backlit.data.Feel
import app.backlit.data.GameEntry
import app.backlit.data.Session
import app.backlit.ui.exactly
import java.time.LocalDate
import java.time.LocalTime
import java.time.ZoneId
import java.time.ZonedDateTime
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.launch

/** Reads Steam and Xbox shortly after midnight, which closes the day: what comes in later belongs to the next one. */
class NightRead : BroadcastReceiver() {
    override fun onReceive(context: Context, intent: Intent) {
        val app = context.applicationContext as BacklitApp
        val pending = goAsync()
        CoroutineScope(Dispatchers.Default).launch {
            try {
                val saved = app.settings.values.first()
                val needed = saved.steamConnected || saved.xboxConnected
                set(app, needed)
                // A job has the time that a receiver has not, and may wait for another one that is at work.
                if (needed) TimeJob.now(app)
            } finally {
                pending.finish()
            }
        }
    }

    companion object {
        /** Steam can be half an hour behind, and some evenings run on. */
        private val TIMES = listOf(LocalTime.of(0, 35), LocalTime.of(2, 5))

        fun next(now: ZonedDateTime): ZonedDateTime =
            listOf(now.toLocalDate(), now.toLocalDate().plusDays(1)).flatMap { day -> TIMES.map { day.atTime(it).atZone(now.zone) } }.first { it > now }

        fun set(context: Context, needed: Boolean, now: ZonedDateTime = ZonedDateTime.now(ZoneId.systemDefault())) {
            val alarms = context.getSystemService(AlarmManager::class.java)
            val wake = PendingIntent.getBroadcast(context, 0, Intent(context, NightRead::class.java), PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE)
            if (needed) alarms.setAndAllowWhileIdle(AlarmManager.RTC_WAKEUP, next(now).toInstant().toEpochMilli(), wake) else alarms.cancel(wake)
        }
    }
}

/** Asks how it was once a synced game is over. The answer can be given in the notification. */
object Evening {
    const val TAG = "evening"
    const val SESSION = "session"
    const val WORDS = "words"
    private const val CHANNEL = "evening"
    /** Shorter than this is a look, not an evening. */
    private const val WORTH_ASKING = 10

    suspend fun ask(app: BacklitApp, playing: Long?, growing: Set<Long> = emptySet()) {
        val saved = app.settings.values.first()
        if (saved.toAsk.isEmpty()) return
        val today = LocalDate.now().toEpochDay()
        val entries = app.library.all()
        val over = saved.toAsk.filter { id ->
            val entry = entries.holding(id)
            val session = entry?.session(id)
            if (id in growing || entry != null && playing != null && entry.game.steamAppId == playing) return@filter false
            // An old evening, or one that has its note already, is nothing to ask about.
            if (session != null && saved.askAfter && session.minutes >= WORTH_ASKING && session.playedOn >= today - 1 && session.since == null && session.bare && Reminder.allowed(app))
                manager(app).apply { createNotificationChannel(NotificationChannel(CHANNEL, tr("After you play"), NotificationManager.IMPORTANCE_DEFAULT)) }.notify(TAG, id.toInt(), question(app, entry, session))
            true
        }
        app.settings.asked(over)
    }

    private fun List<GameEntry>.holding(session: Long) = find { it.session(session) != null }
    private fun GameEntry.session(id: Long) = playthroughs.firstNotNullOfOrNull { p -> p.sessions.find { it.id == id } }
    private fun manager(context: Context) = context.getSystemService(NotificationManager::class.java)

    fun question(context: Context, entry: GameEntry, session: Session): Notification {
        val here = Uri.parse("backlit:session/${session.id}")
        // The system puts what was typed into this one, so it has to be open to change.
        val open = if (Build.VERSION.SDK_INT >= 31) PendingIntent.FLAG_MUTABLE else 0
        val answer = PendingIntent.getBroadcast(context, 0, Intent(context, EveningReply::class.java).setData(here).putExtra(SESSION, session.id), PendingIntent.FLAG_UPDATE_CURRENT or open)
        val page = Inside.own(context, Intent(context, MainActivity::class.java).setData(here).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_ACTIVITY_CLEAR_TOP).putExtra(MainActivity.LOG, entry.game.id))
        val words = RemoteInput.Builder(WORDS).setLabel(tr("Where you left off")).setChoices(Feel.entries.map { it.label }.toTypedArray()).build()
        val on = when (session.source) { FROM_STEAM -> tr("{1} on Steam", exactly(session.minutes)); FROM_XBOX -> tr("{1} on Xbox", exactly(session.minutes)); else -> exactly(session.minutes) }
        return Notification.Builder(context, CHANNEL).setSmallIcon(R.drawable.ic_note).setContentTitle(entry.game.title)
            .setContentText(tr("{1}. How was it?", on)).setAutoCancel(true).setOnlyAlertOnce(true)
            .setContentIntent(PendingIntent.getActivity(context, 0, page, PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE))
            .addAction(Notification.Action.Builder(Icon.createWithResource(context, R.drawable.ic_note), tr("Write a note"), answer).addRemoteInput(words).setAllowGeneratedReplies(false).build())
            .build()
    }

    /** One of the three feelings, tapped or typed, is a feeling. Anything else is a note. */
    suspend fun answer(app: BacklitApp, session: Long, words: String) {
        val feel = Feel.entries.find { it.label.equals(words.trim(), ignoreCase = true) }
        val entry = app.library.all().holding(session)
        if (entry != null && words.isNotBlank()) app.library.history.doing(entry.game.title, entry.game.id, say = { tr("Note added") }) { app.library.answer(session, if (feel == null) words else "", feel) }
        // Android waits for the notification to change before it takes the text field away.
        manager(app).notify(TAG, session.toInt(), Notification.Builder(app, CHANNEL).setSmallIcon(R.drawable.ic_note).setContentTitle(entry?.game?.title ?: "Backlit")
            .setContentText(if (entry != null) tr("Saved in your log") else tr("This entry is no longer in your log")).setAutoCancel(true).setTimeoutAfter(5_000).build())
    }
}

class EveningReply : BroadcastReceiver() {
    override fun onReceive(context: Context, intent: Intent) {
        val words = RemoteInput.getResultsFromIntent(intent)?.getCharSequence(Evening.WORDS)?.toString() ?: return
        val pending = goAsync()
        CoroutineScope(Dispatchers.Default).launch {
            try { Evening.answer(context.applicationContext as BacklitApp, intent.getLongExtra(Evening.SESSION, 0), words) } finally { pending.finish() }
        }
    }
}
