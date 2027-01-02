package app.backlit.ui

import androidx.compose.ui.graphics.layer.drawLayer
import app.backlit.tr
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.systemBarsPadding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.drawWithContent
import androidx.compose.ui.graphics.BlendMode
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.CompositingStrategy
import androidx.compose.ui.graphics.asAndroidBitmap
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.graphics.rememberGraphicsLayer
import androidx.compose.ui.layout.layout
import androidx.compose.ui.semantics.clearAndSetSemantics
import androidx.compose.ui.semantics.text
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import app.backlit.BacklitViewModel
import app.backlit.data.GameEntry
import app.backlit.data.PlayState
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.launch

/** One game as an image to send: its picture, the score and the review. */
@Composable
fun ShareScreen(model: BacklitViewModel, entry: GameEntry?, back: () -> Unit) {
    LaunchedEffect(entry == null) { if (entry == null) back() }
    if (entry == null) return
    val game = entry.game
    var words by rememberSaveable { mutableStateOf(game.review.isNotBlank()) }
    val layer = rememberGraphicsLayer()
    val scope = rememberCoroutineScope()
    LightOf(model.covers.art(game), own = true) {
        val c = Backlit.colors
        Box(Modifier.fillMaxSize(), Alignment.TopCenter) {
            Glow()
            Column(
                Modifier.widthIn(max = 480.dp).fillMaxSize().verticalScroll(rememberScrollState()).systemBarsPadding().padding(horizontal = 20.dp).padding(bottom = 24.dp),
                Arrangement.spacedBy(12.dp),
            ) {
                PageHeader(tr("Share card"), back)
                // The card is clipped only on screen, so the image that is sent has square corners.
                Box(Modifier.clip(RoundedCornerShape(28.dp))) {
                    Card(model, entry, words, Modifier.drawWithContent {
                        layer.record { glow(c); this@drawWithContent.drawContent() }
                        drawLayer(layer)
                    })
                }
                if (game.review.isNotBlank()) SwitchRow(tr("Include the review"), words, { words = it }, Modifier)
                MainButton(tr("Share image"), { scope.launch { model.share(layer.toImageBitmap().asAndroidBitmap(), "game-${game.id}") } }, Modifier.fillMaxWidth())
            }
        }
    }
}

@Composable
private fun Card(model: BacklitViewModel, entry: GameEntry, words: Boolean, modifier: Modifier) {
    val game = entry.game
    val c = Backlit.colors
    // Four by five, the tallest shape most feeds show whole. A long title or large text may make it taller.
    Box(modifier.fillMaxWidth().aspectAtLeast(5 / 4f), Alignment.BottomCenter) {
        Picture(
            rememberShowing(model.covers.art(game).scenes),
            Modifier.matchParentSize().graphicsLayer { compositingStrategy = CompositingStrategy.Offscreen }.drawWithContent {
                drawContent()
                drawRect(Brush.verticalGradient(0f to Color.Black, .22f to Color.Black, .56f to Color.Black.copy(alpha = .16f), 1f to Color.Transparent), blendMode = BlendMode.DstIn)
            }, 1080,
        )
        Column(Modifier.fillMaxWidth().padding(start = 24.dp, end = 24.dp, top = 160.dp, bottom = 20.dp)) {
            GameTitle(game.title, listOf(52, 44, 36, 28), isHeading = false)
            if (game.tenths != null) {
                Numeral(score(game.tenths), tr("out of 10"), 64, Modifier.padding(top = 8.dp, bottom = 8.dp), Backlit.section)
                ScoreBlocks(game.tenths, Modifier.clearAndSetSemantics {})
            }
            if (words) Text(game.review, Modifier.padding(top = 16.dp), style = Backlit.body, maxLines = 6, overflow = TextOverflow.Ellipsis)
            val finished = entry.playthroughs.map { it.playthrough }.filter { it.state == PlayState.FINISHED }.maxByOrNull { it.endedOn ?: Long.MIN_VALUE }?.takeIf { it.endedOn != null }
            Row(Modifier.fillMaxWidth().padding(top = 16.dp), Arrangement.spacedBy(12.dp)) {
                Muted(joinDetails(entry.minutes.takeIf { it > 0 }?.let { tr("{1} played", hours(it)) }, finished?.let { tr("finished {1}", if (it.rough == null) fullDay(it.endedOn!!) else dated(it.endedOn!!, it.rough)) }).replaceFirstChar(Char::uppercase), Modifier.weight(1f), Backlit.meta)
                Muted("Backlit", style = Backlit.meta)
            }
        }
    }
}

/** At least [ratio] times as tall as it is wide. */
private fun Modifier.aspectAtLeast(ratio: Float) = layout { inside, room ->
    val placed = inside.measure(room.copy(minHeight = (room.maxWidth * ratio).toInt()))
    layout(placed.width, placed.height) { placed.place(0, 0) }
}
