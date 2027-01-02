package app.backlit.ui

import app.backlit.data.told
import app.backlit.tr
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.systemBarsPadding
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.drawWithContent
import androidx.compose.ui.graphics.asAndroidBitmap
import androidx.compose.ui.graphics.layer.drawLayer
import androidx.compose.ui.graphics.rememberGraphicsLayer
import androidx.compose.ui.unit.dp
import app.backlit.AppState
import app.backlit.BacklitViewModel
import app.backlit.data.GameEntry
import kotlinx.coroutines.launch

/** As many covers as stay readable on a phone. */
private const val MOST = 16

/** A list as one picture to send: its name, the covers in their order, and the scores. */
@Composable
fun ShareListScreen(model: BacklitViewModel, state: AppState, back: () -> Unit) {
    val (name, ids) = remember { model.sharing }
    val games = ids.mapNotNull(state::entry).told
    LaunchedEffect(games.isEmpty()) { if (games.isEmpty()) back() }
    if (games.isEmpty()) return
    val scored = games.any { it.game.tenths != null }
    var scores by rememberSaveable { mutableStateOf(true) }
    val layer = rememberGraphicsLayer()
    val scope = rememberCoroutineScope()
    val people by model.social.state.collectAsStateWithLifecycle()
    val asImage = { scope.launch { model.share(layer.toImageBitmap().asAndroidBitmap(), "list") }; Unit }
    LightOf(model.covers.art(games.first().game)) {
        val c = Backlit.colors
        Box(Modifier.fillMaxSize(), Alignment.TopCenter) {
            Glow()
            Column(
                Modifier.widthIn(max = 480.dp).fillMaxSize().verticalScroll(rememberScrollState()).systemBarsPadding().padding(horizontal = 20.dp).padding(bottom = 24.dp),
                Arrangement.spacedBy(12.dp),
            ) {
                PageHeader(tr("Share list"), back) { if (people.signedIn) Pill(tr("Send as image"), asImage) }
                Box(Modifier.clip(RoundedCornerShape(28.dp))) {
                    Covers(model, name, games, scores, Modifier.drawWithContent {
                        layer.record { glow(c); this@drawWithContent.drawContent() }
                        drawLayer(layer)
                    })
                }
                if (scored) SwitchRow(tr("Show your scores"), scores, { scores = it }, Modifier)
                if (people.signedIn) ShareBar(model, people) { audience -> scope.launch { model.social.share(name, games, scores, audience, layer.toImageBitmap().asAndroidBitmap(), back) } }
                else MainButton(tr("Share image"), asImage, Modifier.fillMaxWidth())
            }
        }
    }
}

@Composable
private fun Covers(model: BacklitViewModel, name: String, games: List<GameEntry>, scores: Boolean, modifier: Modifier) = Column(modifier.fillMaxWidth().padding(20.dp), Arrangement.spacedBy(8.dp)) {
    GameTitle(name, listOf(44, 36, 28), Modifier.padding(bottom = 8.dp), isHeading = false)
    // A short list has large covers.
    val across = if (games.size <= 4) 2 else if (games.size <= 9) 3 else 4
    games.take(MOST).chunked(across).forEach { row ->
        Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            row.forEach { Cover(model.covers.art(it.game), it.game.title, 12.dp, Modifier.weight(1f).aspectRatio(2 / 3f), titled = true, badge = it.game.tenths?.takeIf { scores }?.let(::score)) }
            repeat(across - row.size) { Spacer(Modifier.weight(1f)) }
        }
    }
    Row(Modifier.fillMaxWidth().padding(top = 8.dp)) {
        Muted(if (games.size > MOST) tr("The first {1} of {2} games", MOST, games.size) else gameCount(games.size), Modifier.weight(1f), Backlit.meta)
        Muted("Backlit", style = Backlit.meta)
    }
}
