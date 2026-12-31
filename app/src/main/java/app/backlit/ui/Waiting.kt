package app.backlit.ui

import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.tween
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.semantics.LiveRegionMode
import androidx.compose.ui.semantics.clearAndSetSemantics
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.liveRegion
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp

/** Whether something is still on its way. What arrives in its place fades in, and what is scrolled to later does not. */
class Wait { internal var showing = false; internal var left = 0L }

@Composable
fun rememberWait() = remember { Wait() }

/** Faint shapes where something will be. They hold still, and a screen reader hears [what] is awaited. A quick answer comes before they are seen. */
@Composable
fun Waiting(what: String, wait: Wait, modifier: Modifier = Modifier, shapes: @Composable () -> Unit) {
    DisposableEffect(wait) { wait.showing = true; onDispose { wait.showing = false; wait.left = System.nanoTime() } }
    val seen = remember { Animatable(0f) }
    LaunchedEffect(Unit) { seen.animateTo(1f, tween(260, 100, EnterEasing)) }
    Box(modifier.graphicsLayer { alpha = seen.value }.clearAndSetSemantics { contentDescription = what; liveRegion = LiveRegionMode.Polite }) { shapes() }
}

/** Fades in when it takes the place of faint shapes. */
@Composable
fun Modifier.after(wait: Wait): Modifier {
    val seen = remember { Animatable(if (wait.showing || wait.left != 0L && System.nanoTime() - wait.left < 400_000_000) 0f else 1f) }
    LaunchedEffect(Unit) { seen.animateTo(1f, tween(320, easing = EnterEasing)) }
    return graphicsLayer { alpha = seen.value }
}

@Composable
private fun Faint(modifier: Modifier, corner: Dp = 6.dp) = Backlit.colors.quiet.let { Box(modifier.clip(RoundedCornerShape(corner)).background(it.copy(alpha = it.alpha * .75f))) }

/** Lines of text, each as wide as its part of the row. */
@Composable
fun FaintLines(vararg wide: Float, modifier: Modifier = Modifier, high: Dp = 12.dp, gap: Dp = 12.dp) = Column(modifier.fillMaxWidth(), Arrangement.spacedBy(gap)) {
    wide.forEach { Faint(Modifier.fillMaxWidth(it).height(high)) }
}

/** Games in a list: a small cover with a title and a line under it. */
@Composable
fun FaintGames(count: Int = 5) = Column(verticalArrangement = Arrangement.spacedBy(12.dp)) {
    repeat(count) { i ->
        Row(Modifier.fillMaxWidth().acrylic().padding(12.dp), Arrangement.spacedBy(12.dp), Alignment.CenterVertically) {
            Faint(Modifier.size(48.dp, 64.dp), 12.dp)
            FaintLines(if (i % 2 == 0) .62f else .48f, .34f, Modifier.weight(1f), high = 10.dp)
        }
    }
}

@Composable
private fun FaintLines(first: Float, second: Float, modifier: Modifier, high: Dp) = FaintLines(first, second, modifier = modifier, high = high, gap = 10.dp)

/** Covers side by side. */
@Composable
fun FaintCovers(rows: Int = 2, across: Int = 3) = Column(verticalArrangement = Arrangement.spacedBy(12.dp)) {
    repeat(rows) { Row(horizontalArrangement = Arrangement.spacedBy(12.dp)) { repeat(across) { Faint(Modifier.weight(1f).aspectRatio(2 / 3f), 18.dp) } } }
}

/** People: a face, a name and a handle. */
@Composable
fun FaintPeople(count: Int = 4) = Column {
    repeat(count) { i ->
        Row(Modifier.fillMaxWidth().height(72.dp), Arrangement.spacedBy(12.dp), Alignment.CenterVertically) {
            Faint(Modifier.size(48.dp), 24.dp)
            FaintLines(if (i % 2 == 0) .42f else .55f, .30f, Modifier.weight(1f), high = 10.dp)
        }
    }
}

/** Posts: who each is from, and a cover with a few words beside it. */
@Composable
fun FaintPosts(count: Int = 2) = Column(verticalArrangement = Arrangement.spacedBy(12.dp)) {
    repeat(count) {
        Row(Modifier.outset(12.dp).fillMaxWidth().acrylic(), Arrangement.spacedBy(16.dp)) {
            Faint(Modifier.size(142.dp, 213.dp), 0.dp)
            Column(Modifier.weight(1f).padding(top = 20.dp, end = 16.dp), Arrangement.spacedBy(20.dp)) {
                Row(Modifier.fillMaxWidth(), Arrangement.spacedBy(8.dp), Alignment.CenterVertically) { Faint(Modifier.size(32.dp), 16.dp); FaintLines(.7f, .4f, Modifier.weight(1f), high = 10.dp) }
                FaintLines(.8f, .5f, Modifier.fillMaxWidth(), high = 12.dp)
            }
        }
    }
}

/** Reviews, which are mostly words. */
@Composable
fun FaintReviews(count: Int = 3) = Column(verticalArrangement = Arrangement.spacedBy(12.dp)) {
    repeat(count) {
        Column(Modifier.fillMaxWidth().acrylic().padding(20.dp), Arrangement.spacedBy(16.dp)) {
            Row(Modifier.fillMaxWidth(), Arrangement.spacedBy(12.dp), Alignment.CenterVertically) { Faint(Modifier.size(40.dp), 20.dp); FaintLines(.5f, .24f, Modifier.weight(1f), high = 10.dp) }
            FaintLines(1f, .62f, Modifier, high = 10.dp)
        }
    }
}
