package app.backlit.ui

import app.backlit.mark
import app.backlit.tr
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalUriHandler
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.text.input.KeyboardCapitalization
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.foundation.layout.offset
import app.backlit.BacklitViewModel
import app.backlit.data.Game
import app.backlit.data.Link
import app.backlit.data.addressOf
import app.backlit.data.siteOf

private val USUAL = listOf(mark("Wiki"), mark("Map"), mark("Guide"))

/** Opens a page outside the app. Says so when nothing can. */
@Composable
internal fun rememberOpenLink(model: BacklitViewModel): (Link) -> Unit {
    val uri = LocalUriHandler.current
    return { link -> try { uri.openUri(link.url) } catch (e: IllegalArgumentException) { model.say(tr("No app here can open this link")) } }
}

/** The pages kept with a game, on the card of the one being played. */
@Composable
internal fun LinkPills(model: BacklitViewModel, game: Game, modifier: Modifier = Modifier) {
    val links = game.linkList
    if (links.isEmpty()) return
    val open = rememberOpenLink(model)
    FlowRow(modifier, Arrangement.spacedBy(8.dp)) { links.take(3).forEach { link -> Pill(link.name, { open(link) }, icon = Icons.Out, does = tr("Open in your browser")) } }
}

@Composable
internal fun LinksPart(model: BacklitViewModel, game: Game, edit: () -> Unit, modifier: Modifier = Modifier) {
    val links = game.linkList
    if (links.isEmpty()) return
    val open = rememberOpenLink(model)
    Part(tr("Links"), modifier) {
        Column(Modifier.padding(horizontal = 20.dp).fillMaxWidth().acrylic()) {
            links.forEach { link ->
                Row(
                    Modifier.fillMaxWidth().clickable(onClickLabel = tr("Open in your browser"), role = Role.Button) { open(link) }.heightIn(min = 60.dp).padding(horizontal = 20.dp, vertical = 8.dp),
                    Arrangement.spacedBy(12.dp), Alignment.CenterVertically,
                ) {
                    Column(Modifier.weight(1f)) {
                        Text(link.name, style = Backlit.item, maxLines = 2, overflow = TextOverflow.Ellipsis)
                        if (siteOf(link.url) != link.name) Muted(siteOf(link.url), Modifier.padding(top = 2.dp), Backlit.meta, 1)
                    }
                    Icon(Icons.Out, null, Modifier.size(20.dp))
                }
                HorizontalDivider(Modifier.padding(horizontal = 20.dp), color = Backlit.colors.line)
            }
            OpenRow(tr("Edit links"), null, edit)
        }
    }
}

/** Adds a page to a game, and takes the ones there away. */
@Composable
internal fun LinksForm(model: BacklitViewModel, game: Game, leave: () -> Unit) {
    var address by rememberSaveable { mutableStateOf("") }
    var name by rememberSaveable { mutableStateOf("") }
    var tried by rememberSaveable { mutableStateOf(false) }
    Typed(address.isNotBlank() || name.isNotBlank())
    val url = addressOf(address)
    SheetTitle(tr("Links"), game.title)
    if (game.linkList.isNotEmpty()) Column {
        game.linkList.forEach { link ->
            Row(Modifier.fillMaxWidth().heightIn(min = 56.dp), verticalAlignment = Alignment.CenterVertically) {
                Column(Modifier.weight(1f)) {
                    Text(link.name, style = Backlit.item, maxLines = 1, overflow = TextOverflow.Ellipsis)
                    if (siteOf(link.url) != link.name) Muted(siteOf(link.url), style = Backlit.meta, maxLines = 1)
                }
                IconAction(Icons.Close, tr("Remove {1}", link.name), { model.removeLink(game, link) }, Modifier.offset(x = 12.dp))
            }
        }
    }
    val wrong = tried && url == null
    OutlinedTextField(
        address, { address = it.trim().take(2000) }, Modifier.fillMaxWidth(), label = { Text(tr("Address")) }, placeholder = { Text("eldenring.wiki.fextralife.com") }, singleLine = true, isError = wrong,
        supportingText = if (wrong) ({ Text(tr("Enter a web address")) }) else null,
        shape = RoundedCornerShape(16.dp), textStyle = Backlit.body, keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Uri, autoCorrectEnabled = false),
    )
    OutlinedTextField(
        name, { name = it.take(40) }, Modifier.fillMaxWidth(), label = { Text(tr("Name (optional)")) }, placeholder = { Text(url?.let(::siteOf).orEmpty()) }, singleLine = true,
        shape = RoundedCornerShape(16.dp), textStyle = Backlit.body, keyboardOptions = KeyboardOptions(KeyboardCapitalization.Sentences),
    )
    FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) { USUAL.map { tr(it) }.forEach { Chip(name == it, { name = if (name == it) "" else it }, it, small = true) } }
    MainButton(tr("Add link"), {
        tried = true
        if (url != null) { model.setLinks(game.id, game.linkList.filter { it.url != url } + Link(url, name.trim())); leave() }
    }, Modifier.fillMaxWidth(), address.isNotBlank())
}
