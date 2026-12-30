package app.backlit.data

import android.app.AppOpsManager
import android.app.usage.UsageEvents
import android.app.usage.UsageStatsManager
import android.content.Context
import android.content.Intent
import android.content.pm.ApplicationInfo
import android.content.pm.verify.domain.DomainVerificationManager
import android.content.pm.verify.domain.DomainVerificationUserState
import android.graphics.Bitmap
import android.graphics.Canvas
import android.graphics.drawable.AdaptiveIconDrawable
import android.graphics.drawable.Drawable
import android.os.Build
import android.os.Process
import androidx.core.graphics.drawable.toBitmap
import app.backlit.BuildConfig
import java.time.Instant
import java.time.ZoneId
import kotlin.math.roundToInt

data class InstalledApp(val packageName: String, val title: String, val isGame: Boolean, val icon: Bitmap?, val minutes: Int, val lastPlayed: Long)

data class PhoneGame(val packageName: String, val title: String, val minutes: Int, val lastPlayed: Long, val iconFile: String?)

/** Play time of one game on one day. [newMinutes] is the part not counted before. */
data class PhoneUse(val packageName: String, val day: Long, val totalMinutes: Int, val newMinutes: Int, val lastAt: Long)

data class UseEvent(val packageName: String, val at: Long, val kind: Kind) {
    enum class Kind { SHOWN, HIDDEN, SHUTDOWN }
}

/** Reads Android's own record of which app was on screen. Needs usage access, which the user grants in system settings. */
open class Phone(private val context: Context) {
    private val stats get() = context.getSystemService(UsageStatsManager::class.java)

    open fun allowed(): Boolean {
        val ops = context.getSystemService(AppOpsManager::class.java)
        @Suppress("DEPRECATION")
        val mode = if (Build.VERSION.SDK_INT >= 29) ops.unsafeCheckOpNoThrow(AppOpsManager.OPSTR_GET_USAGE_STATS, Process.myUid(), context.packageName)
        else ops.checkOpNoThrow(AppOpsManager.OPSTR_GET_USAGE_STATS, Process.myUid(), context.packageName)
        return mode == AppOpsManager.MODE_ALLOWED
    }

    /** Whether a tap on a link to a post leads here and not to the browser. True as well where Android does not say. */
    open fun links(): Boolean {
        if (Build.VERSION.SDK_INT < 31 || BuildConfig.SIGN_IN_PAGE.isEmpty()) return true
        val now = runCatching { context.getSystemService(DomainVerificationManager::class.java).getDomainVerificationUserState(context.packageName) }.getOrNull() ?: return true
        return now.isLinkHandlingAllowed && now.hostToStateMap.values.none { it == DomainVerificationUserState.DOMAIN_STATE_NONE }
    }

    /** Every app with a launcher icon, most played first. */
    open fun apps(): List<InstalledApp> {
        val packages = context.packageManager
        val now = System.currentTimeMillis()
        // Yearly records go back furthest. How far depends on the phone.
        val past = stats.queryUsageStats(UsageStatsManager.INTERVAL_YEARLY, now - 2 * 365 * 86_400_000L, now).orEmpty().groupBy { it.packageName }
        return packages.queryIntentActivities(Intent(Intent.ACTION_MAIN).addCategory(Intent.CATEGORY_LAUNCHER), 0)
            .map { it.activityInfo.applicationInfo }
            .distinctBy { it.packageName }
            .filter { it.packageName != context.packageName }
            .map { app ->
                val used = past[app.packageName].orEmpty()
                @Suppress("DEPRECATION")
                InstalledApp(
                    packageName = app.packageName,
                    title = app.loadLabel(packages).toString(),
                    isGame = app.category == ApplicationInfo.CATEGORY_GAME || app.flags and ApplicationInfo.FLAG_IS_GAME != 0,
                    icon = runCatching { square(app.loadIcon(packages)) }.getOrNull(),
                    minutes = (used.sumOf { it.totalTimeInForeground } / 60_000).toInt(),
                    lastPlayed = used.maxOfOrNull { it.lastTimeUsed } ?: 0,
                )
            }
            .sortedWith(compareByDescending<InstalledApp> { it.minutes }.thenBy { it.title.lowercase() })
    }

    /** Null when the app is no longer installed. */
    open fun icon(packageName: String): Bitmap? = runCatching { square(context.packageManager.getApplicationIcon(packageName)) }.getOrNull()

    /** The whole picture, before the launcher cuts it to a circle or another shape. */
    private fun square(icon: Drawable): Bitmap {
        if (icon !is AdaptiveIconDrawable) return icon.toBitmap(ICON, ICON)
        val out = Bitmap.createBitmap(ICON, ICON, Bitmap.Config.ARGB_8888)
        val canvas = Canvas(out)
        val over = (ICON * AdaptiveIconDrawable.getExtraInsetFraction()).toInt()
        listOfNotNull(icon.background, icon.foreground).forEach {
            it.setBounds(-over, -over, ICON + over, ICON + over)
            it.draw(canvas)
        }
        return out
    }

    private companion object { const val ICON = 288 }

    open fun events(from: Long, to: Long): List<UseEvent> {
        val source = stats.queryEvents(from, to) ?: return emptyList()
        val event = UsageEvents.Event()
        return buildList {
            while (source.getNextEvent(event)) {
                val kind = when (event.eventType) {
                    1 -> UseEvent.Kind.SHOWN // ACTIVITY_RESUMED, called MOVE_TO_FOREGROUND before Android 10
                    2 -> UseEvent.Kind.HIDDEN // ACTIVITY_PAUSED, called MOVE_TO_BACKGROUND before Android 10
                    26 -> UseEvent.Kind.SHUTDOWN // DEVICE_SHUTDOWN
                    else -> continue
                }
                add(UseEvent(event.packageName.orEmpty(), event.timeStamp, kind))
            }
        }
    }
}

private const val NIGHT = 12 * 3_600_000L

fun startOfDay(at: Long, zone: ZoneId = ZoneId.systemDefault()): Long =
    Instant.ofEpochMilli(at).atZone(zone).toLocalDate().atStartOfDay(zone).toInstant().toEpochMilli()

/**
 * Turns screen events into play time per game and day. [events] start at midnight of the day [readTo] falls on,
 * so the day's total is known as well as the part after [readTo].
 */
fun playTime(events: List<UseEvent>, games: Set<String>, readTo: Long, now: Long, zone: ZoneId = ZoneId.systemDefault()): List<PhoneUse> {
    class Sum(var total: Long = 0, var old: Long = 0, var last: Long = 0)
    val sums = sortedMapOf<Pair<Long, String>, Sum>(compareBy({ it.first }, { it.second }))
    val from = startOfDay(readTo, zone)

    fun span(app: String, start: Long, end: Long) {
        if (app !in games) return
        var at = start
        while (at < end) {
            val date = Instant.ofEpochMilli(at).atZone(zone).toLocalDate()
            val stop = minOf(end, date.plusDays(1).atStartOfDay(zone).toInstant().toEpochMilli())
            val sum = sums.getOrPut(date.toEpochDay() to app) { Sum() }
            sum.total += stop - at
            sum.old += (minOf(stop, readTo) - at).coerceAtLeast(0)
            sum.last = maxOf(sum.last, stop)
            at = stop
        }
    }

    var shown: Pair<String, Long>? = null
    var first = true
    for (event in events.sortedBy { it.at }) {
        val open = shown
        when (event.kind) {
            UseEvent.Kind.SHOWN -> if (open?.first != event.packageName) {
                if (open != null) span(open.first, open.second, event.at)
                shown = event.packageName to event.at
            }
            UseEvent.Kind.HIDDEN -> {
                if (open?.first == event.packageName) {
                    span(open.first, open.second, event.at)
                    shown = null
                } else if (first && event.at - from < NIGHT) span(event.packageName, from, event.at) // On screen since before midnight. Android forgets after a week, and what is left then can start anywhere.
            }
            UseEvent.Kind.SHUTDOWN -> {
                if (open != null) span(open.first, open.second, event.at)
                shown = null
            }
        }
        first = false
    }
    shown?.let { span(it.first, it.second, now) }

    fun minutes(millis: Long) = (millis / 60_000.0).roundToInt()
    // Rounding the running totals, not each piece, keeps many short reads from losing time.
    return sums.map { (key, sum) -> PhoneUse(key.second, key.first, minutes(sum.total), minutes(sum.total) - minutes(sum.old), sum.last) }
        .filter { it.newMinutes > 0 }
}
