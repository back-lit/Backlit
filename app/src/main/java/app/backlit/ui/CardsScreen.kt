package app.backlit.ui

import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import app.backlit.data.told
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
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.systemBarsPadding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.pager.HorizontalPager
import androidx.compose.foundation.pager.rememberPagerState
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.drawWithContent
import androidx.compose.ui.graphics.BlendMode
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.graphics.CompositingStrategy
import androidx.compose.ui.graphics.asAndroidBitmap
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.graphics.rememberGraphicsLayer
import androidx.compose.ui.semantics.clearAndSetSemantics
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.semantics.text
import androidx.compose.ui.text.AnnotatedString
import androidx.compose.ui.unit.dp
import app.backlit.AppState
import app.backlit.BacklitViewModel
import app.backlit.data.Recap
import java.time.Month
import java.time.format.TextStyle
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.launch

private enum class Page { ALL, HOURS, MOST, NEW, FINISHED, BEST, FEATS, LONGEST, AWARDS }

/** A year or a month as cards, each of which can be sent on its own. */
@Composable
fun CardsScreen(model: BacklitViewModel, state: AppState, year: Int, month: Int, back: () -> Unit) {
    val recap = remember(state.seen, year, month) { Recap(state.seen.told, year, month.takeIf { it > 0 }, state.feats) }
    val name = if (year == 0) tr("All time") else if (month == 0) "$year" else "${monthName(month)} $year"
    val cards = remember(recap) {
        listOfNotNull(
            Page.ALL.takeIf { !recap.empty }, Page.HOURS.takeIf { recap.minutes > 0 }, Page.MOST.takeIf { recap.most.isNotEmpty() }, Page.NEW.takeIf { recap.minutes >= 300 && (recap.freshShare ?: 0) in 1..99 }, Page.FINISHED.takeIf { recap.finished.isNotEmpty() },
            Page.BEST.takeIf { recap.best.isNotEmpty() }, Page.FEATS.takeIf { recap.feats.size >= 3 }, Page.LONGEST.takeIf { recap.daysPlayed > 1 }, Page.AWARDS.takeIf { recap.awards.isNotEmpty() },
        )
    }
    val pages = rememberPagerState { cards.size }
    val layers = List(Page.entries.size) { rememberGraphicsLayer() }
    val scope = rememberCoroutineScope()
    val people by model.social.state.collectAsStateWithLifecycle()
    var posting by rememberSaveable { mutableStateOf(false) }
    if (posting) SheetFrame({ posting = false }) { leave ->
        SheetTitle(tr("{1} in games", year), (recap.best + recap.most.map { it.first }).distinctBy { it.game.id }.take(4).joinToString(", ") { it.game.title })
        ShareBar(model, people) { audience -> model.social.year(recap, audience, leave) }
    }
    val c = Backlit.colors
    Box(Modifier.fillMaxSize(), Alignment.TopCenter) {
        Ground()
        Column(Modifier.widthIn(max = 520.dp).fillMaxSize().systemBarsPadding()) {
            PageHeader(tr("Share"), back, Modifier.padding(horizontal = 20.dp)) {
                if (year > 0 && month == 0 && people.signedIn && (recap.best.isNotEmpty() || recap.most.isNotEmpty())) Pill(tr("Post this year"), { posting = true })
                if (cards.isNotEmpty()) RoundAction(Icons.Share, tr("Share this card"), {
                    val card = cards[pages.currentPage.coerceAtMost(cards.lastIndex)]
                    scope.launch { model.share(layers[card.ordinal].toImageBitmap().asAndroidBitmap(), "recap-$year-$month-${card.name.lowercase()}") }
                })
            }
            if (cards.isEmpty()) Empty(tr("Nothing in {1}", name), "", Modifier.padding(16.dp))
            else {
                HorizontalPager(pages, Modifier.weight(1f).padding(top = 12.dp), contentPadding = PaddingValues(horizontal = 24.dp), pageSpacing = 12.dp, key = { cards[it] }) { at ->
                    val card = cards[at]
                    Box(Modifier.fillMaxSize().clip(RoundedCornerShape(32.dp))) {
                        RecapCard(model, recap, card, name, Modifier.drawWithContent {
                            layers[card.ordinal].record { drawRect(c.ground); this@drawWithContent.drawContent() }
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

internal fun monthName(month: Int): String = Month.of(month).getDisplayName(TextStyle.FULL_STANDALONE, Language.locale).replaceFirstChar(Char::titlecase)

/** One fact, over the picture of the game it is about. */
@Composable
private fun RecapCard(model: BacklitViewModel, recap: Recap, card: Page, name: String, modifier: Modifier) {
    val c = Backlit.colors
    val about = when (card) {
        Page.HOURS, Page.MOST -> recap.most.firstOrNull()?.first
        Page.NEW -> recap.fresh.first().first
        Page.FINISHED -> recap.finished.lastOrNull()
        Page.BEST -> recap.best.first()
        Page.FEATS -> recap.feats.first().first
        Page.LONGEST -> recap.longestGame
        Page.AWARDS -> recap.awards.first().second
        Page.ALL -> recap.best.firstOrNull() ?: recap.most.firstOrNull()?.first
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
        Column(Modifier.fillMaxSize().verticalScroll(rememberScrollState()).padding(24.dp), Arrangement.Bottom) {
            when (card) {
                Page.HOURS -> {
                    val (value, unit) = hoursAndUnit(recap.minutes)
                    Text(value, Modifier.snug(104), style = Backlit.numeral(104), maxLines = 1)
                    if (recap.year == 0) Text(if (unit == "h") trn(value.replace(Regex("\\D"), "").toIntOrNull() ?: 2, "hour played", "hours played") else tr("minutes played"), Modifier.padding(top = 16.dp), style = Backlit.section)
                    else Text(if (unit == "h") if (value == "1") tr("hour played in {1}", name) else tr("hours played in {1}", name) else tr("minutes played in {1}", name), Modifier.padding(top = 16.dp), style = Backlit.section)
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
                Page.NEW -> {
                    Numeral("${recap.freshShare}%", tr("of your time went to new games"), 104, unitStyle = Backlit.section)
                    Muted(trn(recap.fresh.size, "1 game you had never played before", "{n} games you had never played before"), Modifier.padding(top = 8.dp), Backlit.body)
                    Column(Modifier.padding(top = 16.dp), Arrangement.spacedBy(8.dp)) { recap.fresh.take(4).forEach { (e, m) -> Fact(e.game.title, hours(m)) } }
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
                    Muted(if (recap.year == 0) tr("Your best") else tr("Best of {1}", name), style = Backlit.section)
                    GameTitle(best.game.title, listOf(52, 44, 36, 28), Modifier.padding(top = 4.dp), isHeading = false)
                    Numeral(score(best.game.tenths!!), tr("out of 10"), 64, Modifier.padding(top = 8.dp, bottom = 8.dp), Backlit.section)
                    ScoreBlocks(best.game.tenths, Modifier.clearAndSetSemantics {})
                    Column(Modifier.padding(top = 16.dp), Arrangement.spacedBy(8.dp)) { recap.best.drop(1).take(3).forEach { Fact(it.game.title, score(it.game.tenths!!)) } }
                }
                Page.FEATS -> {
                    Numeral("${recap.feats.size}", tr("achievements"), 104, unitStyle = Backlit.section)
                    Column(Modifier.padding(top = 16.dp), Arrangement.spacedBy(8.dp)) { recap.feats.filter { it.second.share != null }.take(4).forEach { (_, f) -> Fact(f.name, tr("{1}% have it", rarity(f.share!!))) } }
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
                    Text(name, style = Backlit.numeral(if (recap.month == null && recap.year > 0) 88 else 44))
                    Muted(joinDetails(recap.minutes.takeIf { it > 0 }?.let { tr("{1} played", hours(it)) }, if (recap.finishes == 0) null else trn(recap.finishes, "1 game finished", "{n} games finished")).replaceFirstChar(Char::uppercase), Modifier.padding(top = 4.dp, bottom = 16.dp), Backlit.body)
                    val shown = (recap.best + recap.most.map { it.first }).distinctBy { it.game.id }.take(6)
                    // Alone, it is the picture behind all of this already.
                    if (shown.size > 1) shown.chunked(3).forEach { row ->
                        Row(Modifier.padding(bottom = 8.dp), Arrangement.spacedBy(8.dp)) {
                            row.forEach { e -> Cover(model.covers.art(e.game), e.game.title, 14.dp, Modifier.weight(1f).aspectRatio(2 / 3f).semantics { text = AnnotatedString(e.game.title) }, titled = true, badge = e.game.tenths?.let(::score)) }
                            if (shown.size > 3) repeat(3 - row.size) { Spacer(Modifier.weight(1f)) }
                        }
                    }
                    Column(Modifier.padding(top = 8.dp), Arrangement.spacedBy(8.dp)) {
                        recap.most.firstOrNull()?.let { Fact(tr("Most played"), it.first.game.title) }
                        recap.longest?.let { Fact(tr("Longest day"), hours(it.second)) }
                        recap.genre?.let { Fact(tr("Genre"), tr(it.first)) }
                    }
                }
            }
            Row(Modifier.fillMaxWidth().padding(top = 20.dp), verticalAlignment = Alignment.CenterVertically) {
                Wordmark(74.dp, color = Backlit.colors.muted)
                if (card != Page.ALL && recap.year != 0) Muted(name, Modifier.weight(1f), Backlit.meta.copy(textAlign = TextAlign.End))
            }
        }
    }
}
