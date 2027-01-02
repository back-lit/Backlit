package app.backlit.ui

import androidx.compose.foundation.background
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.shape.CircleShape
import app.backlit.tr
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.wrapContentWidth
import androidx.compose.foundation.pager.PagerState
import androidx.compose.foundation.selection.selectable
import androidx.compose.foundation.selection.selectableGroup
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Icon
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.Stable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.clipToBounds
import androidx.compose.ui.draw.drawWithContent
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.RoundRect
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.drawscope.DrawScope
import androidx.compose.ui.graphics.drawscope.clipPath
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.layout.Layout
import androidx.compose.ui.layout.layout
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.clearAndSetSemantics
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.rememberTextMeasurer
import androidx.compose.ui.unit.Constraints
import androidx.compose.ui.unit.Density
import androidx.compose.ui.unit.coerceIn
import androidx.compose.ui.unit.dp
import androidx.compose.ui.util.lerp
import kotlin.math.PI
import kotlin.math.ceil
import kotlin.math.roundToInt
import kotlin.math.sin

/** Where the highlight is on its way from one tab to a later one. [part] runs from 0 to 1. */
private class Spot(val from: Int, val to: Int, val part: Float) {
    /** The edge on the far side leaves first and the near one follows, so the pill stretches on the way and closes on arrival. */
    val far = ease(part / LEAD)
    val near = ease((part - (1 - LEAD)) / LEAD)
    /** How much of its room tab [i] has. */
    fun share(i: Int) = if (i == from && i == to) 1f else if (i == from) 1 - ease(part) else if (i == to) ease(part) else 0f
}

private const val LEAD = .7f

private fun ease(x: Float) = x.coerceIn(0f, 1f).let { it * it * (3 - 2 * it) }

/** Follows the pages, so a finger moves the highlight as it moves them. A tap further away passes the tabs between without opening them. */
@Stable
internal class DockState(private val pages: PagerState, val tabs: List<Tab>) {
    /** The first and last tab of a jump over others, while it lasts. */
    var leap by mutableStateOf<IntRange?>(null)
    val target get() = pages.targetPage
    /** How much is new on the page of a tab. Its icon carries a dot until the user has looked. */
    var fresh by mutableStateOf(emptyMap<Tab, Int>())
    /** A page that a jump only passes stays empty, so the jump is as smooth as a step. */
    fun passes(page: Int) = leap?.let { page > it.first && page < it.last } == true

    fun leaveFor(page: Int) { leap = pages.currentPage.let { minOf(it, page)..maxOf(it, page) }.takeIf { it.last - it.first > 1 } }

    private fun spot(): Spot {
        val at = (pages.currentPage + pages.currentPageOffsetFraction).coerceIn(0f, tabs.lastIndex.toFloat())
        leap?.takeIf { (target == it.first || target == it.last) && at >= it.first && at <= it.last }?.let { return Spot(it.first, it.last, (at - it.first) / (it.last - it.first)) }
        val from = at.toInt()
        return Spot(from, ceil(at).toInt(), at - from)
    }

    /** Start and length of every tab, for tabs [closed] long that grow by [extra] when open. */
    fun places(closed: Float, extra: List<Float>, gap: Float): List<Pair<Float, Float>> {
        val spot = spot()
        var at = 0f
        return extra.mapIndexed { i, more -> (at to closed + more * spot.share(i)).also { at += it.second + gap } }
    }

    /** Start and end of the highlight on tabs that lie at [places], and how far it is drawn in at the sides, from 0 to 1. */
    fun pill(places: List<Pair<Float, Float>>): Triple<Float, Float, Float> {
        val spot = spot()
        val (a, b) = places[spot.from] to places[spot.to]
        return Triple(lerp(a.first, b.first, spot.near), lerp(a.first + a.second, b.first + b.second, spot.far), sin(spot.part * PI.toFloat()))
    }
}

@Composable
internal fun rememberDock(pages: PagerState, tabs: List<Tab>): DockState {
    val dock = remember(pages, tabs) { DockState(pages, tabs) }
    LaunchedEffect(pages.isScrollInProgress) { if (!pages.isScrollInProgress) dock.leap = null }
    return dock
}

private val HIGH = 48.dp
/** A closed tab: the icon with 14 dp on each side. */
private val CLOSED = 50.dp
private val TIGHT = 40.dp
private val GAP = 4.dp

/** The tabs of the bar. Only the open one spells out its name, and the others say theirs to a screen reader. */
@Composable
internal fun DockTabs(dock: DockState, modifier: Modifier = Modifier, go: (Tab) -> Unit) = BoxWithConstraints(modifier) {
    val measurer = rememberTextMeasurer()
    val style = Backlit.nav
    val density = LocalDensity.current
    val extra = remember(style, density, dock.tabs) { with(density) { dock.tabs.map { measurer.measure(it.label, style, maxLines = 1, softWrap = false).size.width + 12.dp.toPx() } } }.let { needed ->
        // The tabs move together a little on a small phone. When a name still does not fit, as on one 320 dp wide or with large text, there are only icons.
        with(density) { needed.takeIf { it.max() + (TIGHT * it.size + GAP * (it.size - 1)).toPx() <= constraints.maxWidth } }
    } ?: dock.tabs.map { 0f }
    val closed = with(density) { ((constraints.maxWidth - extra.max() - (GAP * (extra.size - 1)).toPx()) / extra.size).coerceIn(TIGHT.toPx(), CLOSED.toPx()) }
    fun places(density: Density) = with(density) { dock.places(closed, extra, GAP.toPx()) }

    @Composable fun Layer(color: Color, modifier: Modifier, tab: @Composable (Tab, @Composable () -> Unit) -> Unit) = Layout({
        dock.tabs.forEachIndexed { i, one ->
            tab(one) {
                Row(Modifier.wrapContentWidth(Alignment.Start, unbounded = true).padding(start = (closed.toInt() / density.density).dp / 2 - 11.dp).height(HIGH), verticalAlignment = Alignment.CenterVertically) {
                    DockIcon(one, dock, color)
                    Text(
                        one.label, Modifier.padding(start = 8.dp, end = 20.dp).clearAndSetSemantics {}.graphicsLayer { alpha = if (extra[i] == 0f) 0f else ((places(this)[i].second - closed) / extra[i] * 2 - 1).coerceIn(0f, 1f) },
                        color, style = style, maxLines = 1, softWrap = false,
                    )
                }
            }
        }
    }, modifier) { tabs, _ ->
        val places = places(this)
        val put = tabs.mapIndexed { i, tab -> tab.measure(Constraints.fixed(places[i].second.roundToInt(), HIGH.roundToPx())) }
        layout(places.last().let { it.first + it.second }.roundToInt(), HIGH.roundToPx()) { put.forEachIndexed { i, tab -> tab.place(places[i].first.roundToInt(), 0) } }
    }
    val pill = { scope: DrawScope -> with(scope) { dock.pill(places(this)).let { (left, right, thin) -> RoundRect(left, 3.dp.toPx() * thin, right, size.height - 3.dp.toPx() * thin, CornerRadius(size.height / 2)) } } }
    TwoInks(pill, Modifier) { color, over ->
        Layer(color, Modifier) { tab, content ->
            Box(if (over) Modifier.clipToBounds() else Modifier.clip(RoundedCornerShape(HIGH / 2)).tab(tab, dock, go)) { content() }
        }
    }
}

/** The same at the side of a wide screen, where every tab has its name under it. */
@Composable
internal fun DockColumn(dock: DockState, modifier: Modifier = Modifier, go: (Tab) -> Unit) {
    val pill = { scope: DrawScope -> with(scope) {
        val (top, bottom, thin) = dock.pill(dock.places(60.dp.toPx(), dock.tabs.map { 0f }, GAP.toPx()))
        RoundRect(3.dp.toPx() * thin, top, size.width - 3.dp.toPx() * thin, bottom, CornerRadius(22.dp.toPx()))
    } }
    TwoInks(pill, modifier) { color, over ->
        Column(Modifier.fillMaxWidth(), Arrangement.spacedBy(GAP)) {
            dock.tabs.forEach { tab ->
                Column(
                    Modifier.fillMaxWidth().height(60.dp).then(if (over) Modifier else Modifier.clip(RoundedCornerShape(22.dp)).tab(tab, dock, go)),
                    Arrangement.Center, Alignment.CenterHorizontally,
                ) {
                    DockIcon(tab, dock, color)
                    Text(tab.label, Modifier.padding(top = 2.dp).clearAndSetSemantics {}, color, style = Backlit.meta, maxLines = 1, softWrap = false)
                }
            }
        }
    }
}

@Composable
private fun DockIcon(tab: Tab, dock: DockState, color: Color) = Box {
    Icon(tab.icon, null, tint = color)
    if ((dock.fresh[tab] ?: 0) > 0) Box(Modifier.align(Alignment.TopEnd).offset(x = 2.dp, y = (-1).dp).size(7.dp).clip(CircleShape).background(color))
}

private fun Modifier.tab(tab: Tab, dock: DockState, go: (Tab) -> Unit) = this.selectable(dock.tabs.indexOf(tab) == dock.target, role = Role.Tab) { go(tab) }.semantics { contentDescription = dock.fresh[tab]?.takeIf { it > 0 }?.let { tr("{1}, {2} new", tab.label, it) } ?: tab.label }

/** Draws the tabs, the highlight over them, and inside it the tabs again in the ink that reads on it. So a half covered icon is half in each. */
@Composable
private fun TwoInks(pill: (DrawScope) -> RoundRect, modifier: Modifier, tabs: @Composable (Color, Boolean) -> Unit) {
    val c = Backlit.colors
    val path = remember { Path() }
    Box(modifier.selectableGroup()) {
        tabs(c.ink, false)
        Box(Modifier.matchParentSize().clearAndSetSemantics {}.drawWithContent {
            path.reset(); path.addRoundRect(pill(this))
            drawPath(path, c.main)
            clipPath(path) { this@drawWithContent.drawContent() }
        }) { tabs(c.onMain, true) }
    }
}
