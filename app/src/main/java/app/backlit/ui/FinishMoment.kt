package app.backlit.ui

import app.backlit.tr
import androidx.activity.compose.BackHandler
import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.spring
import androidx.compose.animation.core.tween
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.shadow
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.hapticfeedback.HapticFeedbackType
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.LocalHapticFeedback
import androidx.compose.ui.semantics.LiveRegionMode
import androidx.compose.ui.semantics.clearAndSetSemantics
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.liveRegion
import androidx.compose.ui.semantics.onClick
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.util.lerp
import app.backlit.AppState
import app.backlit.BacklitViewModel
import app.backlit.data.Shelf
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch

/** A game that was just finished, with the score it got. */
class Finished(val id: Long, val tenths: Int?)

private val SLOT = 56.dp
private val SLOT_HIGH = 84.dp
private val BETWEEN = 12.dp

/**
 * A game is finished: its cover rises, the score counts up, and the cover takes its place on the shelf between the ones finished before it.
 * It takes about three seconds, asks for nothing, and a tap or the back button ends it. With animations off it never opens.
 */
@Composable
fun FinishMoment(model: BacklitViewModel, state: AppState, finished: Finished, over: () -> Unit) {
    val entry = remember(finished) { state.entry(finished.id) }
    if (entry == null) { LaunchedEffect(finished) { over() }; return }
    val game = entry.game
    val others = remember(finished) { state.seen.filter { it.game.shelf == Shelf.FINISHED && it.game.id != finished.id }.sortedByDescending { it.lastPlayedOn ?: 0 }.take(4) }
    val haptics = LocalHapticFeedback.current
    val veil = remember { Animatable(0f) }
    val lift = remember { Animatable(0f) }
    val words = remember { Animatable(0f) }
    val land = remember { Animatable(0f) }
    var counting by remember { mutableStateOf(false) }
    LaunchedEffect(finished) {
        launch { veil.animateTo(1f, tween(280, easing = EnterEasing)) }
        launch { lift.animateTo(1f, spring(.64f, 120f, .001f)) }
        delay(420)
        counting = true
        launch { words.animateTo(1f, tween(260, easing = EnterEasing)) }
        delay(if (finished.tenths != null) 1_800 else 900)
        launch { words.animateTo(0f, tween(180, easing = TouchEasing)) }
        launch { delay(260); haptics.performHapticFeedback(HapticFeedbackType.Confirm) }
        land.animateTo(1f, spring(.70f, 170f, .001f))
        delay(320)
        veil.animateTo(0f, tween(300, easing = TouchEasing))
        over()
    }
    BackHandler(onBack = over)
    val said = listOfNotNull(game.title, tr("moved to Finished"), finished.tenths?.let { tr("{1} out of 10", score(it)) }).joinToString(", ")
    // It brings its own light, and leaves that of the page beneath as it was.
    CompositionLocalProvider(LocalLastLight provides null) { LightOf(model.covers.art(game), own = true) {
        val c = Backlit.colors
        BoxWithConstraints(
            Modifier.fillMaxSize().graphicsLayer { alpha = veil.value }.clickable(remember { MutableInteractionSource() }, null) { over() }
                .clearAndSetSemantics { contentDescription = said; liveRegion = LiveRegionMode.Polite; onClick(tr("Close")) { over(); true } },
        ) {
            Glow()
            // On its side a phone has no room for words between the cover and the shelf, so they stand beside it.
            val low = maxHeight < 560.dp
            val high = minOf(maxHeight * (if (low) .44f else .36f), maxWidth * .82f, 420.dp)
            val wide = high * (2 / 3f)
            val middle = maxHeight * (if (low) .30f else .33f)
            val shelf = maxHeight * (if (low) .90f else .86f)
            val roomy = maxWidth >= SLOT * 5 + BETWEEN * 4 + 24.dp

            val row = SLOT * 5 + BETWEEN * 4
            others.take(if (roomy) 4 else 2).forEachIndexed { i, other ->
                // The last one finished stands at the left of the gap, the one before it at the right, and so on outward.
                val place = (if (i % 2 == 0) -1 else 1) * (i / 2 + 1)
                Cover(
                    model.covers.art(other.game), other.game.title, 8.dp,
                    Modifier.offset(maxWidth / 2 - SLOT / 2 + (SLOT + BETWEEN) * place, shelf - SLOT_HIGH).size(SLOT, SLOT_HIGH).graphicsLayer {
                        alpha = lift.value.coerceIn(0f, 1f)
                        // They stand close until the new one needs its place.
                        translationX = -(1 - land.value.coerceIn(0f, 1.2f)) * place / kotlin.math.abs(place) * (SLOT + BETWEEN).toPx() / 2
                    }, small = true,
                )
            }
            Box(
                Modifier.offset(maxWidth / 2 - row / 2 - 8.dp, shelf).width(row + 16.dp).height(4.dp).graphicsLayer { alpha = lift.value.coerceIn(0f, 1f) }
                    .clip(RoundedCornerShape(2.dp)).background(c.ink.copy(alpha = .28f)),
            )
            Column(
                if (low) Modifier.offset(maxWidth / 2 + wide / 2 + 24.dp, middle - high / 2).size((maxWidth / 2 - wide / 2 - 48.dp).coerceAtLeast(0.dp), high)
                else Modifier.offset(24.dp, middle + high / 2 + 16.dp).size(maxWidth - 48.dp, (shelf - SLOT_HIGH - middle - high / 2 - 32.dp).coerceAtLeast(0.dp)),
                Arrangement.Center, if (low) Alignment.Start else Alignment.CenterHorizontally,
            ) {
                val much = LocalDensity.current.fontScale > 1.3f
                Column(Modifier.graphicsLayer { alpha = words.value; translationY = (1 - words.value) * 8.dp.toPx() }, horizontalAlignment = if (low) Alignment.Start else Alignment.CenterHorizontally) {
                    if (finished.tenths != null) ScoreNumeral(if (counting) finished.tenths else 0, tr("out of 10"), if (much) 44 else 64, unitStyle = Backlit.section, from = 0, pace = 110f)
                    Text(game.title, style = Backlit.section, textAlign = if (low) TextAlign.Start else TextAlign.Center, maxLines = if (much) 1 else 2, overflow = TextOverflow.Ellipsis)
                    Muted(joinDetails(tr("Finished"), entry.minutes.takeIf { it > 0 }?.let { tr("{1} played", hours(it)) }), maxLines = 1)
                }
            }
            Cover(
                model.covers.art(game), game.title, 18.dp,
                Modifier.offset(maxWidth / 2 - wide / 2, middle - high / 2).size(wide, high).graphicsLayer {
                    val down = land.value
                    val small = lerp(1f, SLOT_HIGH.toPx() / size.height, down)
                    val risen = lerp(.82f, 1f, lift.value)
                    scaleX = small * risen; scaleY = scaleX
                    rotationZ = lerp(-5f, 0f, lift.value)
                    alpha = (lift.value * 2).coerceIn(0f, 1f)
                    translationY = lerp((1 - lift.value) * 72.dp.toPx(), (shelf - SLOT_HIGH / 2 - middle).toPx(), down)
                }.shadow(24.dp, RoundedCornerShape(18.dp)),
            )
        }
    } }
}
