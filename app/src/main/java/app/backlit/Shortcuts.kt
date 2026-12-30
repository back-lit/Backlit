package app.backlit

import android.content.Context
import android.content.Intent
import android.content.pm.ShortcutInfo
import android.content.pm.ShortcutManager
import android.graphics.Bitmap
import android.graphics.drawable.Icon
import app.backlit.data.GameEntry
import app.backlit.data.Mode
import app.backlit.data.Shelf
import kotlinx.coroutines.flow.first

/** What holding the app icon offers: keep time on the current game, or log one of the last three. */
object Shortcuts {
    suspend fun refresh(app: BacklitApp, entries: List<GameEntry>) {
        val manager = app.getSystemService(ShortcutManager::class.java) ?: return
        val saved = app.settings.values.first()
        val playing = entries.filter { it.game.shelf == Shelf.PLAYING }.sortedWith(compareBy<GameEntry> { it.game.status == Mode.PAUSED }.thenByDescending { it.game.touchedAt })
        val covers = playing.take(3).map { HomeWidget.cover(app, it)?.let(::square) }
        // A phone may refuse when it is asked too often. The next change brings it up to date.
        try { manager.dynamicShortcuts = make(app, playing, covers, playing.filter { saved.countedBy(it) != null }.map { it.game.id }.toSet()) } catch (e: IllegalStateException) { }
    }

    fun make(context: Context, playing: List<GameEntry>, covers: List<Bitmap?>, counted: Set<Long> = emptySet()): List<ShortcutInfo> = buildList {
        playing.firstOrNull { it.game.id !in counted }?.let { add(shortcut(context, "time", tr("Time {1}", it.game.title), MainActivity.TIME, it.game.id, Icon.createWithResource(context, R.drawable.shortcut_timer), 0)) }
        playing.take(3).forEachIndexed { i, entry ->
            val icon = covers.getOrNull(i)?.let(Icon::createWithBitmap) ?: Icon.createWithResource(context, R.mipmap.ic_launcher)
            add(shortcut(context, "log-$i", if (entry.game.id in counted) tr("Note on {1}", entry.game.title) else tr("Log {1}", entry.game.title), MainActivity.LOG, entry.game.id, icon, i + 1))
        }
    }

    private fun shortcut(context: Context, id: String, label: String, extra: String, game: Long, icon: Icon, rank: Int) =
        ShortcutInfo.Builder(context, id).setShortLabel(label.take(40)).setLongLabel(label.take(60)).setIcon(icon).setRank(rank)
            .setIntent(Inside.own(context, Intent(Intent.ACTION_VIEW, null, context, MainActivity::class.java)).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_ACTIVITY_CLEAR_TOP).putExtra(extra, game)).build()

    /** The middle of the cover's upper part, where faces and titles are. */
    private fun square(cover: Bitmap): Bitmap = HomeWidget.rounded(cover, 192, 192, 96f)
}
