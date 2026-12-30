package app.backlit

import android.app.PendingIntent
import android.appwidget.AppWidgetManager
import android.appwidget.AppWidgetProvider
import android.content.ComponentName
import android.content.Context
import android.content.Intent
import android.graphics.Bitmap
import android.graphics.BitmapShader
import android.graphics.Canvas
import android.graphics.Matrix
import android.graphics.Paint
import android.graphics.Shader
import android.view.View
import android.widget.RemoteViews
import app.backlit.data.GameEntry
import app.backlit.data.Releases
import app.backlit.data.YearReview
import app.backlit.data.upNext
import java.time.LocalDate
import android.os.SystemClock
import app.backlit.data.Running
import app.backlit.ui.exactly
import app.backlit.ui.hours
import coil3.SingletonImageLoader
import coil3.request.ImageRequest
import coil3.request.SuccessResult
import coil3.request.allowHardware
import coil3.toBitmap
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.launch

/** The current game on the home screen, with a button that opens straight into logging. The smaller widgets share its work. */
open class HomeWidget : AppWidgetProvider() {
    override fun onUpdate(context: Context, manager: AppWidgetManager, ids: IntArray) {
        val pending: PendingResult? = goAsync()
        CoroutineScope(Dispatchers.Default).launch {
            try {
                refresh(context.applicationContext as BacklitApp)
            } finally {
                pending?.finish()
            }
        }
    }

    override fun onDeleted(context: Context, ids: IntArray) {
        val pending: PendingResult? = goAsync()
        CoroutineScope(Dispatchers.Default).launch {
            try {
                ids.forEach { (context.applicationContext as BacklitApp).settings.setWidget(it, null) }
            } finally {
                pending?.finish()
            }
        }
    }

    companion object {
        /** The kinds that show one game, which the user can choose. */
        val CHOOSING = listOf(HomeWidget::class.java, CoverWidget::class.java, TimerWidget::class.java)

        suspend fun refresh(app: BacklitApp) {
            val manager = AppWidgetManager.getInstance(app) ?: return
            fun ids(kind: Class<*>) = manager.getAppWidgetIds(ComponentName(app, kind))
            val (wide, small, row) = CHOOSING.map(::ids)
            val (soon, queue, goal) = listOf(ReleaseWidget::class.java, QueueWidget::class.java, GoalWidget::class.java).map(::ids)
            if (listOf(wide, small, row, soon, queue, goal).all { it.isEmpty() }) return
            val saved = app.settings.values.first()
            val timer = saved.timer
            val entries = app.library.all()
            val lead = entries.lead()
            val today = LocalDate.now()
            if (soon.isNotEmpty()) Releases(entries, today.toEpochDay()).next.let { manager.updateAppWidget(soon, release(app, it, it?.let { game -> cover(app, game) }, today)) }
            if (queue.isNotEmpty()) entries.upNext().firstOrNull().let { manager.updateAppWidget(queue, upNext(app, it, it?.let { game -> cover(app, game) })) }
            if (goal.isNotEmpty()) manager.updateAppWidget(goal, goal(app, YearReview(entries, today.year).finished.size, saved.goal, today.year))
            // Null follows the current game, also once the chosen one was deleted.
            fun chosen(widget: Int) = saved.widgets[widget]?.let { id -> entries.find { it.game.id == id } }
            for ((entry, some) in (wide + small).groupBy { chosen(it) ?: lead }) {
                val cover = entry?.let { cover(app, it) }
                val counted = entry?.let(saved::countedBy) != null
                some.filter { it in wide }.takeIf { it.isNotEmpty() }?.let { manager.updateAppWidget(it.toIntArray(), views(app, entry, cover, counted)) }
                some.filter { it in small }.takeIf { it.isNotEmpty() }?.let { manager.updateAppWidget(it.toIntArray(), small(app, entry, cover, counted)) }
            }
            for ((entry, some) in row.groupBy(::chosen)) manager.updateAppWidget(
                some.toIntArray(),
                if (entry != null) row(app, entry, timer?.takeIf { it.gameId == entry.game.id }, saved.countedBy(entry) != null, chosen = true)
                else (timer?.let { app.library.entry(it.gameId) } ?: PlayTimer.lead(app)).let { row(app, it ?: lead, timer, it == null) },
            )
        }

        fun views(context: Context, lead: GameEntry?, cover: Bitmap?, counted: Boolean = false) = RemoteViews(context.packageName, R.layout.widget).apply {
            setTextViewText(R.id.title, lead?.game?.title ?: tr("Nothing playing now"))
            setTextViewText(R.id.detail, if (lead == null) tr("Pick a game to play") else soFar(lead))
            setTextViewText(R.id.action, if (lead == null) tr("Open Backlit") else if (counted) tr("Add a note") else tr("Log session"))
            if (cover != null) setImageViewBitmap(R.id.cover, rounded(cover, 300, 400, 48f))
            setViewVisibility(R.id.cover, if (cover == null) View.GONE else View.VISIBLE)
            setOnClickPendingIntent(R.id.widget, open(context, 0, null))
            setOnClickPendingIntent(R.id.action, open(context, 1, lead?.game?.id))
        }

        /** Two by two: the cover with its title, and a tap logs. */
        fun small(context: Context, lead: GameEntry?, cover: Bitmap?, counted: Boolean = false) = RemoteViews(context.packageName, R.layout.widget_cover).apply {
            setTextViewText(R.id.title, lead?.game?.title ?: tr("Nothing playing now"))
            setTextViewText(R.id.detail, if (lead == null) tr("Open Backlit") else if (counted) tr("Tap to add a note") else tr("Tap to log"))
            if (cover != null) setImageViewBitmap(R.id.cover, rounded(cover, 400, 400, 60f))
            setViewVisibility(R.id.cover, if (cover == null) View.GONE else View.VISIBLE)
            setOnClickPendingIntent(R.id.widget, open(context, 1, lead?.game?.id))
        }

        /** One row: start and stop the timer without opening the app. */
        fun row(context: Context, entry: GameEntry?, timer: Running?, counted: Boolean = false, /** Whether it stays with this game. */ chosen: Boolean = false) = RemoteViews(context.packageName, R.layout.widget_timer).apply {
            setTextViewText(R.id.title, entry?.game?.title ?: tr("Nothing playing now"))
            val counting = timer != null && !timer.paused
            setViewVisibility(R.id.clock, if (counting) View.VISIBLE else View.GONE)
            setViewVisibility(R.id.detail, if (counting) View.GONE else View.VISIBLE)
            if (counting) setChronometer(R.id.clock, SystemClock.elapsedRealtime() - timer.millis(), null, true) else setChronometer(R.id.clock, 0, null, false)
            setTextViewText(R.id.detail, if (entry == null) tr("Pick a game to play") else if (timer != null) tr("Paused at {1}", exactly(timer.minutes())) else soFar(entry))
            setTextViewText(R.id.action, if (entry == null) tr("Open") else if (counting) tr("Stop") else if (timer != null) tr("Resume") else if (counted) tr("Note") else tr("Start"))
            setOnClickPendingIntent(R.id.widget, open(context, 0, null))
            setOnClickPendingIntent(R.id.action, if (entry == null) open(context, 0, null) else if (counted) open(context, 1, entry.game.id) else if (counting) PlayTimer.does(context, TimerReceiver.STOP) else PlayTimer.does(context, TimerReceiver.START, entry.game.id.takeIf { chosen }))
        }

        /** The first game to come out, with the days until then. */
        fun release(context: Context, next: GameEntry?, cover: Bitmap?, today: LocalDate) = line(
            context, tr("Next release"), next, cover, tr("Nothing to wait for"), next?.game?.releasedOn?.let { app.backlit.ui.release(it, today) } ?: tr("Add a game with a release day"), 2,
        ).apply {
            val days = next?.game?.releasedOn?.let { it - today.toEpochDay() }
            setTextViewText(R.id.count, if (days != null && days > 0) "$days" else "")
            setTextViewText(R.id.unit, trn(days ?: 0, "day", "days"))
            (if (days != null && days > 0) View.VISIBLE else View.GONE).let { setViewVisibility(R.id.count, it); setViewVisibility(R.id.unit, it) }
        }

        /** The first game in the queue. */
        fun upNext(context: Context, next: GameEntry?, cover: Bitmap?) = line(
            context, tr("Up next"), next, cover, tr("Nothing lined up"),
            if (next == null) tr("Queue a game from your backlog") else next.game.lengthHours?.let { tr("Usually {1}\u00A0h", it) } ?: next.platform.ifBlank { next.game.shelf.label }, 3,
        ).apply { setViewVisibility(R.id.count, View.GONE); setViewVisibility(R.id.unit, View.GONE) }

        private fun line(context: Context, label: String, entry: GameEntry?, cover: Bitmap?, none: String, detail: String, code: Int) = RemoteViews(context.packageName, R.layout.widget_line).apply {
            setTextViewText(R.id.label, label)
            setTextViewText(R.id.title, entry?.game?.title ?: none)
            setTextViewText(R.id.detail, detail)
            if (cover != null) setImageViewBitmap(R.id.cover, rounded(cover, 180, 240, 30f))
            setViewVisibility(R.id.cover, if (cover == null) View.GONE else View.VISIBLE)
            setOnClickPendingIntent(R.id.widget, open(context, code, entry?.game?.id, MainActivity.OPEN))
        }

        /** How many games were finished this year, against the number the user set. */
        fun goal(context: Context, finished: Int, goal: Int, year: Int) = RemoteViews(context.packageName, R.layout.widget_goal).apply {
            setTextViewText(R.id.count, "$finished")
            setTextViewText(R.id.unit, if (goal > 0) tr("of {1} finished", goal) else tr("finished in {1}", year))
            setProgressBar(R.id.bar, goal.coerceAtLeast(1), finished.coerceAtMost(goal), false)
            setViewVisibility(R.id.bar, if (goal > 0) View.VISIBLE else View.GONE)
            setOnClickPendingIntent(R.id.widget, open(context, 0, null))
        }

        private fun soFar(entry: GameEntry) = entry.current?.minutes?.takeIf { it > 0 }?.let { tr("{1} so far", hours(it)) } ?: tr("Just started")

        private fun open(context: Context, code: Int, id: Long?, what: String = MainActivity.LOG): PendingIntent {
            val intent = Inside.own(context, Intent(context, MainActivity::class.java)).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_ACTIVITY_CLEAR_TOP)
            // Widgets can stand for different games, and Android tells their taps apart by the action.
            if (id != null) intent.setAction("$what.$id").putExtra(what, id)
            return PendingIntent.getActivity(context, code, intent, PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE)
        }

        /** Crops to a shape and rounds its corners, as older Android cannot clip a widget. */
        fun rounded(art: Bitmap, width: Int, height: Int, corner: Float): Bitmap {
            val tile = Bitmap.createBitmap(width, height, Bitmap.Config.ARGB_8888)
            val scale = maxOf(width.toFloat() / art.width, height.toFloat() / art.height)
            val fill = BitmapShader(art, Shader.TileMode.CLAMP, Shader.TileMode.CLAMP).apply {
                setLocalMatrix(Matrix().apply { setScale(scale, scale); postTranslate((width - art.width * scale) / 2, (height - art.height * scale) / 2) })
            }
            val paint = Paint(Paint.ANTI_ALIAS_FLAG or Paint.FILTER_BITMAP_FLAG).apply { shader = fill }
            Canvas(tile).drawRoundRect(0f, 0f, width.toFloat(), height.toFloat(), corner, corner, paint)
            return tile
        }

        suspend fun cover(app: BacklitApp, entry: GameEntry): Bitmap? {
            for (model in app.covers.art(entry.game).covers) {
                val request = ImageRequest.Builder(app).data(model).size(300, 400).allowHardware(false).build()
                (SingletonImageLoader.get(app).execute(request) as? SuccessResult)?.let { return it.image.toBitmap() }
            }
            return null
        }
    }
}

/** Two by two. */
class CoverWidget : HomeWidget()

/** One row with the timer. */
class TimerWidget : HomeWidget()

/** What comes out next. */
class ReleaseWidget : HomeWidget()

/** The first game in the queue. */
class QueueWidget : HomeWidget()

/** Games finished this year. */
class GoalWidget : HomeWidget()
