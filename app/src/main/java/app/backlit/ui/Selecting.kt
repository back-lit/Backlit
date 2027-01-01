package app.backlit.ui

import app.backlit.tr
import app.backlit.trn
import androidx.compose.runtime.remember
import app.backlit.data.ownLists
import app.backlit.data.Ownership
import app.backlit.data.Platform
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.tween
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.drawWithCache
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.StrokeJoin
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.semantics.LiveRegionMode
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.liveRegion
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.input.KeyboardCapitalization
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import app.backlit.AppState
import app.backlit.data.GameEntry
import app.backlit.data.Shelf

/** Shows on a cover whether it is chosen: a ring and a tick, or an empty circle. Null draws nothing. [small] is for thumbnails, where the mark sits in the middle. */
@Composable
internal fun Modifier.marked(chosen: Boolean?, corner: Dp, small: Boolean = false): Modifier {
    if (chosen == null) return this
    val c = Backlit.colors
    val fill = c.main
    val ink = c.onMain
    val on by animateFloatAsState(if (chosen) 1f else 0f, tween(180, easing = TouchEasing), label = "chosen")
    return drawWithCache {
        val radius = 12.dp.toPx()
        val at = if (small) center(size) else Offset(size.width - radius - 8.dp.toPx(), radius + 8.dp.toPx())
        val unit = radius / 12
        val tick = Path().apply { moveTo(at.x - 5 * unit, at.y + .4f * unit); lineTo(at.x - 1.6f * unit, at.y + 3.8f * unit); lineTo(at.x + 5 * unit, at.y - 3 * unit) }
        val line = 3.dp.toPx()
        val round = CornerRadius(corner.toPx() - line / 2)
        onDrawWithContent {
            drawContent()
            drawRoundRect(Shade.copy(alpha = .24f * on), cornerRadius = CornerRadius(corner.toPx()))
            drawRoundRect(fill, Offset(line / 2, line / 2), Size(size.width - line, size.height - line), round, Stroke(line), alpha = on)
            drawCircle(Shade.copy(alpha = .62f), radius, at)
            drawCircle(fill, radius, at, alpha = on)
            drawCircle(OnShade, radius - 1.dp.toPx(), at, style = Stroke(2.dp.toPx()))
            drawPath(tick, ink, on, Stroke(2.dp.toPx(), cap = StrokeCap.Round, join = StrokeJoin.Round))
        }
    }
}

private fun center(size: Size) = Offset(size.width / 2, size.height / 2)

/** Stands where the tabs were while games are being chosen. [modifier] brings the glass. */
@Composable
internal fun SelectPanel(count: Int, move: () -> Unit, lists: () -> Unit, edit: () -> Unit, delete: () -> Unit, stop: () -> Unit, modifier: Modifier) = Column(modifier.padding(12.dp), Arrangement.spacedBy(8.dp)) {
    Row(Modifier.padding(start = 8.dp), Arrangement.spacedBy(8.dp), Alignment.CenterVertically) {
        Text(if (count == 0) tr("Tap the games you want") else tr("{1} selected", gameCount(count)), Modifier.weight(1f).semantics { liveRegion = LiveRegionMode.Polite }, style = Backlit.section)
        IconAction(Icons.Close, tr("Stop selecting"), stop)
    }
    val ways = listOf(tr("Move") to move, tr("Lists") to lists, tr("Edit") to edit, tr("Delete") to delete)
    // Four fit beside each other until the text is large.
    ways.chunked(if (LocalDensity.current.fontScale > 1.15f) 2 else 4).forEach { row ->
        Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) { row.forEach { (name, go) -> QuietButton(name, go, Modifier.weight(1f), count > 0, 4.dp) } }
    }
}

internal fun gameCount(count: Int) = trn(count, "1 game", "{n} games")

/** One tap puts all of them on a shelf. */
@Composable
internal fun MoveForm(games: List<GameEntry>, move: (Shelf) -> Unit) {
    SheetTitle(tr("Move {1}", gameCount(games.size)))
    Column(Modifier.fillMaxWidth().acrylic()) {
        Shelf.entries.forEachIndexed { i, shelf ->
            if (i > 0) HorizontalDivider(Modifier.padding(horizontal = 20.dp), color = Backlit.colors.line)
            val here = games.count { it.game.shelf == shelf }
            Row(
                Modifier.fillMaxWidth().clickable(here < games.size, role = Role.Button) { move(shelf) }.heightIn(min = 56.dp).padding(horizontal = 20.dp, vertical = 8.dp),
                Arrangement.spacedBy(8.dp), Alignment.CenterVertically,
            ) {
                Text(shelf.label, Modifier.weight(1f), if (here < games.size) Backlit.colors.ink else Backlit.colors.muted, style = Backlit.item)
                if (here == games.size) Muted(tr("Already here")) else if (here > 0) Muted(tr("{1} already here", here))
            }
        }
    }
    Muted(tr("Games moved to Finished or Dropped get no date."), style = Backlit.meta)
}

/** One platform and one kind of copy for all of them. What is not chosen stays as it is on each game. */
@Composable
internal fun CopyForSeveral(games: List<GameEntry>, save: (String?, Ownership?) -> Unit) {
    var platform by rememberSaveable { mutableStateOf<Platform?>(null) }
    var ownership by rememberSaveable { mutableStateOf<Ownership?>(null) }
    SheetTitle(tr("Platform and copy"), gameCount(games.size))
    SectionTitle(tr("Played on"))
    Options(Platform.entries.map { Triple(it.label, iconOf(it.usual), platform == it) }) { i -> platform = Platform.entries[i].takeIf { it != platform } }
    SectionTitle(tr("Owned as"), Modifier.padding(top = 8.dp))
    Options(Ownership.entries.map { Triple(it.label, iconOf(it), ownership == it) }) { i -> ownership = Ownership.entries[i].takeIf { it != ownership } }
    Muted(tr("What you leave open stays as it is"), style = Backlit.meta)
    MainButton(tr("Save"), { save(platform?.usual, ownership) }, Modifier.fillMaxWidth(), platform != null || ownership != null)
}

/** A chip is filled once every chosen game is on that list. What nobody touches stays as it was. */
@OptIn(ExperimentalLayoutApi::class)
@Composable
internal fun ListsForSeveral(games: List<GameEntry>, state: AppState, save: (Set<String>, Set<String>) -> Unit) {
    var on by rememberSaveable { mutableStateOf(ArrayList<String>()) }
    var off by rememberSaveable { mutableStateOf(ArrayList<String>()) }
    var fresh by rememberSaveable { mutableStateOf("") }
    val names = remember(state.entries, state.smartLists) { ownLists(state.entries, state.smartLists).map { it.name } }
    SheetTitle(tr("Lists"), gameCount(games.size))
    if (names.isNotEmpty()) FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
        names.forEach { name ->
            val here = games.count { name in it.game.listNames }
            val all = name in on || name !in off && here == games.size
            Chip(all, {
                on = ArrayList(if (all) on - name else on + name)
                off = ArrayList(if (all) off + name else off - name)
            }, name, count = here.takeIf { it in 1 until games.size && name !in on && name !in off })
        }
    }
    if (names.any { name -> games.count { name in it.game.listNames } in 1 until games.size }) Muted(tr("The number is how many of these are on the list"), style = Backlit.meta)
    OutlinedTextField(
        fresh, { fresh = it.take(30) }, Modifier.fillMaxWidth(), label = { Text(tr("New list")) }, singleLine = true,
        shape = RoundedCornerShape(20.dp), textStyle = Backlit.body, keyboardOptions = KeyboardOptions(KeyboardCapitalization.Sentences),
    )
    MainButton(tr("Save lists"), {
        val name = fresh.trim().let { typed -> names.find { it.equals(typed, ignoreCase = true) } ?: typed }
        save(if (name.isEmpty()) on.toSet() else on.toSet() + name, off.toSet() - name)
    }, Modifier.fillMaxWidth(), on.isNotEmpty() || off.isNotEmpty() || fresh.isNotBlank())
}
