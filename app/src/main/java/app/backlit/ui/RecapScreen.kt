package app.backlit.ui

import androidx.compose.ui.graphics.layer.drawLayer
import app.backlit.Language
import app.backlit.tr
import app.backlit.trn
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.systemBarsPadding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.lazy.grid.items
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.pager.HorizontalPager
import androidx.compose.foundation.pager.rememberPagerState
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.remember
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
import androidx.compose.ui.semantics.clearAndSetSemantics
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.semantics.text
import androidx.compose.ui.text.AnnotatedString
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import app.backlit.AppState
import app.backlit.BacklitViewModel
import app.backlit.data.Recap
import java.time.Month
import java.time.format.TextStyle
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.launch

private enum class Page { HOURS, MOST, FINISHED, BEST, LONGEST, AWARDS, ALL }

/** A year or a month, card by card. Each card can be sent on its own. */
@Composable
fun RecapScreen(model: BacklitViewModel, state: AppState, year: Int, from: Int, back: () -> Unit) {
    var month by rememberSaveable { mutableIntStateOf(from) }
    val months = remember(state.entries, year) { Recap.months(state.entries, year) }
    val recap = remember(state.seen, year, month) { Recap(state.seen, year, month.takeIf { it > 0 }) }
    val name = if (month == 0) "$year" else "${monthName(month)} $year"
    val cards = remember(recap) {
        listOfNotNull(
            Page.HOURS.takeIf { recap.minutes > 0 }, Page.MOST.takeIf { recap.most.isNotEmpty() }, Page.FINISHED.takeIf { recap.finished.isNotEmpty() },
            Page.BEST.takeIf { recap.best.isNotEmpty() }, Page.LONGEST.takeIf { recap.daysPlayed > 1 }, Page.AWARDS.takeIf { recap.awards.isNotEmpty() }, Page.ALL.takeIf { !recap.empty },
        )
    }
    val pages = rememberPagerState { cards.size }
    LaunchedEffect(month) { pages.scrollToPage(0) }
    val layers = List(Page.entries.size) { rememberGraphicsLayer() }
    val scope = rememberCoroutineScope()
    LightOf(recap.most.firstOrNull()?.let { model.covers.art(it.first.game) }) {
        val c = Backlit.colors
        Box(Modifier.fillMaxSize(), Alignment.TopCenter) {
            Glow()
            Column(Modifier.widthIn(max = 520.dp).fillMaxSize().systemBarsPadding()) {
                PageHeader(tr("Recap"), back, Modifier.padding(horizontal = 20.dp)) {
                    if (cards.isNotEmpty()) RoundAction(Icons.Share, tr("Share this card"), {
                        val card = cards[pages.currentPage.coerceAtMost(cards.lastIndex)]
                        scope.launch { model.share(layers[card.ordinal].toImageBitmap().asAndroidBitmap(), "recap-$year-$month-${card.name.lowercase()}") }
                    })
                }
                Box(Modifier.padding(horizontal = 20.dp)) { Strip(8.dp) {
                    item { Chip(month == 0, { month = 0 }, tr("All of {1}", year), small = true) }
                    items(months) { m -> Chip(month == m, { month = m }, monthName(m), small = true) }
                } }
                if (cards.isEmpty()) Empty(tr("Nothing in {1}", name), "", Modifier.padding(16.dp))
                else {
                    HorizontalPager(pages, Modifier.weight(1f).padding(top = 12.dp), contentPadding = PaddingValues(horizontal = 24.dp), pageSpacing = 12.dp, key = { cards[it] }) { at ->
                        val card = cards[at]
                        Box(Modifier.fillMaxSize().clip(RoundedCornerShape(32.dp))) {
                            RecapCard(model, recap, card, name, Modifier.drawWithContent {
                                layers[card.ordinal].record { glow(c); this@drawWithContent.drawContent() }
                                drawLayer(layers[card.ordinal])
                            })
                        }
                    }
                    // The app's own blocks say how far along it is.
                    Row(Modifier.align(Alignment.CenterHorizontally).padding(vertical = 20.dp).width((cards.size * 32).dp).clearAndSetSemantics { contentDescription = tr("Card {1} of {2}", pages.currentPage + 1, cards.size) }, Arrangement.spacedBy(6.dp)) {
                        repeat(cards.size) { Box(Modifier.weight(1f).height(8.dp).clip(RoundedCornerShape(3.dp)).background(if (it <= pages.currentPage) c.edge else c.quiet)) }
                    }
                }
            }
        }
    }
}

internal fun monthName(month: Int): String = Month.of(month).getDisplayName(TextStyle.FULL_STANDALONE, Language.locale).replaceFirstChar(Char::titlecase)

/** One fact, over the picture of the game it is about. */
@Composable
private fun RecapCard(model: BacklitViewModel, recap: Recap, card: Page, name: String, modifier: Modifier) {
    val c = Backlit.colors
    val about = when (card) {
        Page.HOURS, Page.MOST -> recap.most.firstOrNull()?.first
        Page.FINISHED -> recap.finished.lastOrNull()
        Page.BEST -> recap.best.first()
        Page.LONGEST -> recap.longestGame
        Page.AWARDS -> recap.awards.first().second
        Page.ALL -> null
    }
    Box(modifier.fillMaxSize().acrylic(32.dp)) {
        if (about != null) Picture(
            rememberShowing(model.covers.art(about.game).scenes),
            Modifier.fillMaxSize().graphicsLayer { compositingStrategy = CompositingStrategy.Offscreen }.drawWithContent {
                drawContent()
                // A card with more on it starts its words higher, so its picture gives way sooner.
                val ends = if (card == Page.HOURS || card == Page.LONGEST) .62f else .42f
                drawRect(Brush.verticalGradient(0f to Color.Black.copy(alpha = .9f), ends / 2 to Color.Black.copy(alpha = .75f), ends to Color.Black.copy(alpha = .12f), 1f to Color.Transparent), blendMode = BlendMode.DstIn)
            }, 1080,
        )
        // Taller words, such as large text, scroll instead of being cut.
        Column(Modifier.fillMaxSize().verticalScroll(rememberScrollState()).padding(24.dp), if (card == Page.ALL) Arrangement.Top else Arrangement.Bottom) {
            when (card) {
                Page.HOURS -> {
                    val (value, unit) = hoursAndUnit(recap.minutes / 60 * 60 + if (recap.minutes < 60) recap.minutes else 0)
                    Text(value, Modifier.snug(104), style = Backlit.numeral(104), maxLines = 1)
                    Text(if (unit == "h") if (value == "1") tr("hour played in {1}", name) else tr("hours played in {1}", name) else tr("minutes played in {1}", name), Modifier.padding(top = 16.dp), style = Backlit.section)
                                        if (recap.minutesBefore > 0) Muted(against(recap.minutes, recap.minutesBefore, if (recap.month == null) "${recap.year - 1}" else null).replaceFirstChar(Char::uppercase), Modifier.padding(top = 4.dp), Backlit.body)
                    Muted(joinDetails(trn(recap.daysPlayed, "On 1 day", "On {n} days"), recap.genre?.let { tr("most of it {1}", tr(it.first)) }), Modifier.padding(top = 4.dp), Backlit.body)
                }
                Page.MOST -> {
                    val (entry, minutes) = recap.most.first()
                    Muted(tr("Most played"), style = Backlit.section)
                    GameTitle(entry.game.title, listOf(52, 44, 36, 28), Modifier.padding(top = 4.dp), isHeading = false)
                    hoursAndUnit(minutes).let { (value, unit) -> Numeral(value, unit, 52, Modifier.padding(top = 8.dp)) }
                    Column(Modifier.padding(top = 16.dp), Arrangement.spacedBy(8.dp)) { recap.most.drop(1).take(4).forEach { (e, m) -> Fact(e.game.title, hours(m)) } }
                }
                Page.FINISHED -> {
                    Numeral("${recap.finishes}", trn(recap.finishes, "game finished", "games finished"), 88, unitStyle = Backlit.section)
                    Spacer(Modifier.height(16.dp))
                    recap.finished.takeLast(6).reversed().chunked(3).forEach { row ->
                        Row(Modifier.padding(top = 8.dp), Arrangement.spacedBy(8.dp)) {
                            row.forEach { e -> Cover(model.covers.art(e.game), e.game.title, 14.dp, Modifier.weight(1f).aspectRatio(2 / 3f).semantics { text = AnnotatedString(e.game.title) }, titled = true) }
                            repeat(3 - row.size) { Spacer(Modifier.weight(1f)) }
                        }
                    }
                }
                Page.BEST -> {
                    val best = recap.best.first()
                    Muted(tr("Best of {1}", name), style = Backlit.section)
                    GameTitle(best.game.title, listOf(52, 44, 36, 28), Modifier.padding(top = 4.dp), isHeading = false)
                    Numeral(score(best.game.tenths!!), tr("out of 10"), 64, Modifier.padding(top = 8.dp, bottom = 8.dp), Backlit.section)
                    ScoreBlocks(best.game.tenths, Modifier.clearAndSetSemantics {})
                    Column(Modifier.padding(top = 16.dp), Arrangement.spacedBy(8.dp)) { recap.best.drop(1).take(3).forEach { Fact(it.game.title, score(it.game.tenths!!)) } }
                }
                Page.LONGEST -> recap.longest?.let { (on, minutes) ->
                    Muted(tr("Longest day"), style = Backlit.section)
                    hoursAndUnit(minutes).let { (value, unit) -> Numeral(value, unit, 104) }
                    Text(longDay(on), Modifier.padding(top = 4.dp), style = Backlit.section)
                    if (about != null) Muted(tr("Mostly {1}", about.game.title), Modifier.padding(top = 4.dp), Backlit.body)
                }
                Page.AWARDS -> {
                    Muted(tr("Your awards"), style = Backlit.section)
                    recap.awards.forEachIndexed { i, (kind, entry) ->
                        Muted(kind.label, Modifier.padding(top = if (i == 0) 12.dp else 16.dp), Backlit.meta)
                        if (i == 0) GameTitle(entry.game.title, listOf(44, 36, 28), isHeading = false) else Text(entry.game.title, style = Backlit.currentTitle)
                    }
                }
                Page.ALL -> {
                    Text(name, style = Backlit.numeral(if (recap.month == null) 88 else 44))
                    Muted(joinDetails(recap.minutes.takeIf { it > 0 }?.let { tr("{1} played", hours(it)) }, trn(recap.finishes, "1 game finished", "{n} games finished")).replaceFirstChar(Char::uppercase), Modifier.padding(top = 4.dp, bottom = 16.dp), Backlit.body)
                    val shown = (recap.best + recap.most.map { it.first }).distinctBy { it.game.id }.take(6)
                    shown.chunked(3).forEach { row ->
                        Row(Modifier.padding(bottom = 8.dp), Arrangement.spacedBy(8.dp)) {
                            row.forEach { e -> Cover(model.covers.art(e.game), e.game.title, 14.dp, Modifier.weight(1f).aspectRatio(2 / 3f).semantics { text = AnnotatedString(e.game.title) }, titled = true, badge = e.game.tenths?.let(::score)) }
                            repeat(3 - row.size) { Spacer(Modifier.weight(1f)) }
                        }
                    }
                    Column(Modifier.padding(top = 8.dp), Arrangement.spacedBy(8.dp)) {
                        recap.most.firstOrNull()?.let { Fact(tr("Most played"), it.first.game.title) }
                        recap.longest?.let { Fact(tr("Longest day"), hours(it.second)) }
                        recap.genre?.let { Fact(tr("Genre"), tr(it.first)) }
                    }
                }
            }
            Muted(if (card == Page.ALL) "Backlit" else tr("Backlit, {1}", name), Modifier.padding(top = 20.dp), Backlit.meta)
        }
    }
}

@Composable
private fun Fact(name: String, value: String) = Row(Modifier.fillMaxWidth().semantics(mergeDescendants = true) {}, Arrangement.spacedBy(12.dp)) {
    Text(name, Modifier.weight(1f), style = Backlit.body, maxLines = 1, overflow = TextOverflow.Ellipsis)
    Text(value, Modifier.widthIn(max = 200.dp), style = Backlit.item, maxLines = 1, overflow = TextOverflow.Ellipsis)
}
