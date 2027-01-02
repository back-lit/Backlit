package app.backlit

import app.backlit.data.Recap
import app.backlit.social.Happening
import app.backlit.social.What
import app.backlit.ui.didWhat
import app.backlit.ui.namesOf
import app.backlit.ui.hours
import java.time.YearMonth
import java.time.format.TextStyle
import android.app.AlarmManager
import android.app.Notification
import android.app.NotificationChannel
import android.app.NotificationManager
import android.app.PendingIntent
import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import app.backlit.data.Service
import app.backlit.ui.money
import java.time.LocalDate
import java.time.ZoneId
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.launch
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import kotlin.math.roundToInt

/**
 * Says that a wished-for game is out, at nine in the morning of its release day. Android may move it by a few minutes.
 * It also runs after a restart, an update or a change of time zone, which all lose or shift the alarm.
 */
class Reminder : BroadcastReceiver() {
    override fun onReceive(context: Context, intent: Intent) {
        work {
            val app = context.applicationContext as BacklitApp
            run(app)
            app.settings.values.first().let { NightRead.set(app, it.steamConnected || it.xboxConnected) }
            // A restart takes every notification away, and the time is still running.
            PlayTimer.show(app)
        }
    }

    companion object {
        private const val WEEK = 7 * 86_400_000L
        private val turn = Mutex()

        fun allowed(context: Context) = context.getSystemService(NotificationManager::class.java).areNotificationsEnabled()

        /** Tells about every game that is due and sets the alarm for the next one. */
        suspend fun run(app: BacklitApp, now: Long = System.currentTimeMillis()) = turn.withLock {
            val waiting = app.library.all().map { it.game }.filter { it.remind && it.releasedOn != null }
            val (due, later) = waiting.partition { morning(it.releasedOn!!) <= now }
            due.forEach { game ->
                // Old news helps nobody, and a blocked reminder waits in case it is allowed soon.
                if (now - morning(game.releasedOn!!) > WEEK) app.library.reminded(game.id)
                else if (allowed(app)) {
                    show(app, "release", "releases", tr("Release days"), game.id, tr("{1} is out", game.title), tr("It is on your wishlist"))
                    app.library.reminded(game.id)
                }
            }
            val alarms = app.getSystemService(AlarmManager::class.java)
            val wake = PendingIntent.getBroadcast(app, 0, Intent(app, Reminder::class.java), PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE)
            val next = later.minOfOrNull { morning(it.releasedOn!!) }
            if (next == null) alarms.cancel(wake) else alarms.setAndAllowWhileIdle(AlarmManager.RTC_WAKEUP, next, wake)
        }

        /** New sales on the wishlist, and games about to leave a subscription. Each is told once. */
        suspend fun news(app: BacklitApp) = turn.withLock {
            if (!allowed(app)) return@withLock
            if (app.settings.values.first().sales) app.library.newSales().forEach { game ->
                val off = 100 - (game.price!! * 100.0 / game.fullPrice!!).roundToInt()
                show(app, "sale", "sales", tr("Sales"), game.id, tr("{1} is {2}% off", game.title, off), tr("{1} on Steam, from {2}", money(game.price, game.currency), money(game.fullPrice, game.currency)))
                app.library.toldPrice(game.id)
            }
            app.library.leaving().forEach { game ->
                val days = game.leavesOn!! - LocalDate.now().toEpochDay()
                val service = game.service?.takeIf { it != Service.OTHER }?.label ?: tr("your subscription")
                show(app, "leaving", "leaving", tr("Leaving a subscription"), game.id, when (days) { 0L -> tr("{1} leaves {2} today", game.title, service); 1L -> tr("{1} leaves {2} tomorrow", game.title, service); else -> trn(days, "{1} leaves {2} in 1 day", "{1} leaves {2} in {n} days", game.title, service) }, game.lengthHours?.let { trn(it, "It usually takes 1 hour", "It usually takes {n} hours") } ?: tr("It is not finished yet"))
                app.library.toldLeaving(game.id)
            }
        }

        /** Says once, in the first week of a month, that the one before can be looked back on. Only when something was played in it. */
        suspend fun month(app: BacklitApp, today: LocalDate = LocalDate.now()) = turn.withLock {
            val saved = app.settings.values.first()
            val last = YearMonth.from(today).minusMonths(1)
            if (!saved.monthly || saved.monthTold == "$last" || today.dayOfMonth > 7 || !allowed(app)) return@withLock
            val recap = Recap(app.library.all().map { it.without(saved.hidden) }, last.year, last.monthValue)
            app.settings.setMonthTold("$last")
            if (recap.minutes == 0) return@withLock
            val games = recap.most.size
            val open = Inside.own(app, Intent(app, MainActivity::class.java)).setAction("$last").addFlags(Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_ACTIVITY_CLEAR_TOP).putExtra(MainActivity.RECAP, "$last")
            show(
                app, "month", "months", tr("Your month"), 0, tr("Your {1} in games", last.month.getDisplayName(TextStyle.FULL_STANDALONE, Language.locale)),
                recap.most.first().first.game.title.let { most -> trn(games, "{1} in {2}", "{1} in {n} games, most of it in {2}", hours(recap.minutes), most) },
                PendingIntent.getActivity(app, 4, open, PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE),
            )
        }

        /** Says once a day that others answered, liked, voted or followed. Nothing the user has looked at already, and nothing twice. */
        suspend fun replies(app: BacklitApp, now: Long = System.currentTimeMillis()) = turn.withLock {
            val saved = app.settings.values.first()
            if (!saved.replies || !app.social.state.value.signedIn || !allowed(app)) return@withLock
            app.social.refresh()
            val people = app.social.state.value
            val fresh = people.activity.filter { it.found > maxOf(people.known.lookedAt, saved.repliesTold) }
            if (fresh.isEmpty()) return@withLock
            app.settings.setRepliesTold(now)
            val open = Inside.own(app, Intent(app, MainActivity::class.java)).setAction("activity").addFlags(Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_ACTIVITY_CLEAR_TOP).putExtra(MainActivity.ACTIVITY, true)
            fun line(one: Happening) = "${namesOf(one.by.map { people.person(it).short })} ${didWhat(one)}"
            // A comment says more than a like.
            val first = fresh.firstOrNull { it.reply != null && it.what != What.LIKED_COMMENT } ?: fresh.first()
            show(
                app, REPLIES, REPLIES, tr("Replies and likes"), 0, line(first), if (fresh.size > 1) trn(fresh.size - 1, "And 1 more", "And {n} more") else first.reply?.text?.takeIf { first.what != What.LIKED_COMMENT }.orEmpty(),
                PendingIntent.getActivity(app, 5, open, PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE), quiet = true,
            )
        }

        /** Says once that the library is no longer saved in the account, as someone who lives in the library sees no card about it. */
        suspend fun ended(app: BacklitApp) = turn.withLock {
            val told = app.settings.values.first().endedTold
            val ended = app.vault.ended()
            if (ended == told || ended && !allowed(app)) return@withLock
            app.settings.setEndedTold(ended)
            val manager = app.getSystemService(NotificationManager::class.java)
            if (!ended) return@withLock manager.cancel(ACCOUNT, 0)
            val open = Inside.own(app, Intent(app, MainActivity::class.java)).setAction("account").addFlags(Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_ACTIVITY_CLEAR_TOP)
            show(
                app, ACCOUNT, ACCOUNT, tr("Your account"), 0, tr("Your Bluesky sign-in has ended"), tr("Sign in again to keep saving your library"),
                PendingIntent.getActivity(app, 6, open, PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE), quiet = true,
            )
        }
        private const val ACCOUNT = "account"

        /** Whoever looked at it needs no notification of it any more. */
        fun told(context: Context) = context.getSystemService(NotificationManager::class.java).cancel(REPLIES, 0)
        private const val REPLIES = "replies"

        private fun morning(day: Long) = LocalDate.ofEpochDay(day).atTime(9, 0).atZone(ZoneId.systemDefault()).toInstant().toEpochMilli()

        /** [tag] keeps two kinds of news about one game apart. */
        private fun show(context: Context, tag: String, channel: String, channelName: String, id: Long, title: String, text: String, opens: PendingIntent = opens(context, id), quiet: Boolean = false) {
            val manager = context.getSystemService(NotificationManager::class.java)
            manager.createNotificationChannel(NotificationChannel(channel, channelName, if (quiet) NotificationManager.IMPORTANCE_LOW else NotificationManager.IMPORTANCE_DEFAULT))
            manager.notify(tag, id.toInt(), Notification.Builder(context, channel).setSmallIcon(R.drawable.ic_note).setContentTitle(title)
                .setContentText(text).setAutoCancel(true).setContentIntent(opens).build())
        }

        /** Opens a game's page. Codes under 1000 belong to the widgets and the timer. */
        fun opens(context: Context, id: Long): PendingIntent {
            val open = Inside.own(context, Intent(context, MainActivity::class.java)).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_ACTIVITY_CLEAR_TOP).putExtra(MainActivity.OPEN, id)
            return PendingIntent.getActivity(context, 1000 + id.toInt(), open, PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE)
        }
    }
}
