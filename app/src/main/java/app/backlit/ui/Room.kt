package app.backlit.ui

import androidx.compose.runtime.Composable
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.LocalWindowInfo
import androidx.compose.ui.unit.DpSize
import androidx.compose.ui.unit.dp
import androidx.compose.ui.layout.Layout
import androidx.compose.ui.unit.Constraints
import androidx.compose.ui.unit.Dp

/** The app's own window in dp, which on a tablet or an unfolded phone can be split with another app. */
internal val window: DpSize
    @Composable get() = with(LocalDensity.current) { LocalWindowInfo.current.containerSize.let { DpSize(it.width.toDp(), it.height.toDp()) } }

/** Wide enough for the tabs to stand at the side: tablets, unfolded phones, and phones on their side. */
internal val railed: Boolean @Composable get() = window.width >= 600.dp

/** Wide enough for two things next to each other. */
internal val twoPanes: Boolean @Composable get() = window.width >= 840.dp

/** Parts below each other, or in two columns where there is room: each goes under the shorter one. */
@Composable
internal fun Halves(gap: Dp = 12.dp, content: @Composable () -> Unit) {
    val panes = twoPanes
    Layout(content) { parts, room ->
        val space = gap.roundToPx()
        // Half a page has no room for two columns.
        val two = panes && room.maxWidth >= 720.dp.roundToPx()
        val between = if (two) space * 2 else 0
        val width = if (two) (room.maxWidth - between) / 2 else room.maxWidth
        val heights = IntArray(2)
        val placed = parts.map { it.measure(Constraints(minWidth = width, maxWidth = width)) }.filter { it.height > 0 }.map { part ->
            val column = if (two && heights[1] < heights[0]) 1 else 0
            val at = heights[column]
            heights[column] = at + part.height + space
            Triple(part, column * (width + between), at)
        }
        layout(room.maxWidth, (heights.max() - space).coerceAtLeast(0)) { placed.forEach { (part, x, y) -> part.placeRelative(x, y) } }
    }
}

/** How wide a page of such parts gets. */
internal val pageWidth: Dp @Composable get() = if (twoPanes) 1080.dp else 600.dp
