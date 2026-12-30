package app.backlit.ui

import androidx.activity.compose.BackHandler
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.grid.GridCells
import androidx.compose.foundation.lazy.grid.LazyHorizontalGrid
import androidx.compose.foundation.lazy.grid.items
import androidx.compose.foundation.selection.selectable
import androidx.compose.foundation.selection.selectableGroup
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Icon
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Text
import androidx.compose.runtime.*
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.heading
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.input.KeyboardCapitalization
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import app.backlit.AppState
import app.backlit.BacklitViewModel
import app.backlit.data.*
import app.backlit.social.Intro
import app.backlit.social.SocialModel
import app.backlit.social.SocialState
import app.backlit.tr

private enum class Step { ALL, GAME, ART }

/** What the user chose for the top of their profile, or else what their best game has to show. Null while there is nothing at all. */
@Composable
internal fun ownBanner(model: BacklitViewModel, state: AppState, people: SocialState): GameArt? {
    val chosen = state.preferences.banner
    val there = people.known.me?.let { people.known.fronts[it]?.banner }
    // A banner from another phone, until the library from there has arrived.
    if (chosen == null && there != null) shownBanner(model, there, people.known.me!!)?.let { return it }
    return remember(chosen, state.entries) { if (chosen != null) artOf(model, state, chosen) else defaultBanner(model, state) }
}

private fun artOf(model: BacklitViewModel, state: AppState, chosen: BannerArt) = chosen.art(model.covers, state.entries.find { it.game.title == chosen.title }?.game)

/** Someone who has rated nothing yet sees what they played last. */
private fun defaultBanner(model: BacklitViewModel, state: AppState): GameArt? =
    (state.entries.favorites().firstOrNull() ?: state.playing.firstOrNull() ?: state.entries.maxByOrNull { it.game.id })?.let { model.covers.art(it.game) }

/** Banner, picture and bio in one place. Nothing changes before it is saved. */
@Composable
internal fun ColumnScope.ProfileForm(model: BacklitViewModel, state: AppState, people: SocialState, leave: () -> Unit) {
    val me = people.me
    val before = state.preferences.banner
    val faceNow = if (me != null) me.icon.orEmpty() else state.preferences.face
    val bioNow = people.known.fronts[people.known.me]?.bio.orEmpty()
    var step by rememberSaveable { mutableStateOf(Step.ALL) }
    var face by rememberSaveable { mutableStateOf(faceNow) }
    var bio by rememberSaveable { mutableStateOf(bioNow) }
    // Two texts, as a phone that puts the app away keeps only those.
    var title by rememberSaveable { mutableStateOf(before?.title.orEmpty()) }
    var picture by rememberSaveable { mutableStateOf(before?.picture.orEmpty()) }
    var changed by rememberSaveable { mutableStateOf(false) }
    var game by rememberSaveable { mutableStateOf<Long?>(null) }
    val banner = if (title.isEmpty()) null else BannerArt(title, picture)
    val up = { step = if (step == Step.ART) Step.GAME else Step.ALL }
    BackHandler(step != Step.ALL) { up() }

    when (step) {
        Step.ALL -> {
            SheetTitle(tr("Edit profile"))
            val art = if (!changed) ownBanner(model, state, people) else remember(title, picture, state.entries) { if (banner != null) artOf(model, state, banner) else defaultBanner(model, state) }
            Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                Text(tr("Banner"), Modifier.semantics { heading() }, style = Backlit.item)
                if (art != null) Picture(rememberShowing(art.scenes), Modifier.fillMaxWidth().height(132.dp).clip(RoundedCornerShape(20.dp)).clickable(role = Role.Button) { step = Step.GAME }.semantics { contentDescription = tr("Choose a banner") }, 1080)
                if (state.entries.isEmpty()) Muted(tr("Add a game first"))
                else Buttons {
                    Pill(tr("Choose a game"), { step = Step.GAME })
                    val custom = if (changed) banner != null else before != null || people.known.fronts[people.known.me]?.banner != null
                    if (custom) Pill(tr("Use my best game"), { title = ""; picture = ""; changed = true })
                }
            }
            Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                Text(tr("Picture"), Modifier.semantics { heading() }, style = Backlit.item)
                val c = Backlit.colors
                LazyHorizontalGrid(
                    GridCells.Fixed(2), Modifier.fillMaxWidth().height(120.dp).selectableGroup(),
                    horizontalArrangement = Arrangement.spacedBy(8.dp), verticalArrangement = Arrangement.spacedBy(8.dp),
                ) {
                    items(listOf("") + Faces.all.map { it.id }.sortedByDescending { it == faceNow }) { id ->
                        val label = Faces.of(id)?.label ?: if (me == null) tr("No picture") else if (me.avatar != null) tr("Your Bluesky picture") else tr("Your initial")
                        Box(
                            Modifier.size(56.dp).clip(CircleShape).selectable(id == face, role = Role.RadioButton) { face = id }.then(if (id == face) Modifier.border(2.dp, c.ink, CircleShape) else Modifier).semantics { contentDescription = label },
                            Alignment.Center,
                        ) { FaceShown(me, id, 46) }
                    }
                }
            }
            if (state.entries.isNotEmpty() && state.entries.favored().isEmpty()) Column(verticalArrangement = Arrangement.spacedBy(4.dp)) {
                Text(tr("Favorites"), Modifier.semantics { heading() }, style = Backlit.item)
                Muted(tr("Your best scores. Games in a list named Favorites take their place."))
            }
            if (me != null) OutlinedTextField(
                bio, { bio = it.take(Intro.BIO) }, Modifier.fillMaxWidth(), label = { Text(tr("Bio")) }, shape = RoundedCornerShape(20.dp), textStyle = Backlit.body, minLines = 2, maxLines = 6,
                supportingText = { Text(tr("Only in Backlit. Left empty, it shows your Bluesky bio")) }, keyboardOptions = KeyboardOptions(KeyboardCapitalization.Sentences),
            )
            else Muted(tr("Only on this phone until you sign in"))
            val news = face != faceNow || bio.trim() != bioNow || changed && (banner != before || banner == null)
            MainButton(tr("Save"), {
                model.social.present(face.takeIf { it != faceNow }, bio.takeIf { me != null && it.trim() != bioNow }, SocialModel.Chosen(banner).takeIf { changed }); leave()
            }, Modifier.fillMaxWidth(), news && (me == null || people.signedIn))
        }
        Step.GAME -> {
            StepTitle(tr("Choose a game"), up)
            GameList(model.covers, state.entries, state.entries.find { it.game.title == title }?.game?.id) { game = it; step = Step.ART }
        }
        Step.ART -> {
            val entry = state.entry(game ?: -1)
            StepTitle(entry?.game?.title.orEmpty(), up)
            if (entry == null) return
            val found by produceState<List<BannerChoice>?>(null, entry.game.id) { value = model.bannerChoices(entry) }
            val wait = rememberWait()
            val choices = found
            if (choices == null) Waiting(tr("Looking for art"), wait, Modifier.fillMaxWidth()) { FaintCovers() }
            else if (choices.isEmpty()) Muted(tr("No art found for this game"), style = Backlit.body)
            else Column(Modifier.after(wait).selectableGroup(), Arrangement.spacedBy(12.dp)) {
                choices.chunked(2).forEach { pair ->
                    Row(horizontalArrangement = Arrangement.spacedBy(12.dp)) {
                        pair.forEach { one -> ArtTile(model, one, title == entry.game.title && picture == one.picture, choices.indexOf(one) + 1, choices.size, Modifier.weight(1f)) { title = entry.game.title; picture = one.picture; changed = true; step = Step.ALL } }
                        if (pair.size == 1) Spacer(Modifier.weight(1f))
                    }
                }
            }
        }
    }
}

/** Cut the way the banner will be. */
@Composable
private fun ArtTile(model: BacklitViewModel, one: BannerChoice, on: Boolean, at: Int, of: Int, modifier: Modifier, choose: () -> Unit) {
    val small: Any = if (one.small.startsWith("https://")) one.small else model.covers.file(one.small)
    Picture(
        rememberShowing(remember(small) { listOf(small) }),
        modifier.aspectRatio(3 / 2f).clip(RoundedCornerShape(16.dp)).control(16.dp).then(if (on) Modifier.border(2.dp, Backlit.colors.ink, RoundedCornerShape(16.dp)) else Modifier)
            .selectable(on, role = Role.RadioButton, onClick = choose).semantics { contentDescription = tr("Picture {1} of {2}", at, of) }, 540,
    )
}

@Composable
private fun StepTitle(title: String, back: () -> Unit) = Row(Modifier.fillMaxWidth(), Arrangement.spacedBy(12.dp), Alignment.CenterVertically) {
    RoundAction(Icons.Back, tr("Back"), back)
    Text(title, Modifier.weight(1f).semantics { heading() }, style = Backlit.currentTitle, maxLines = 2, overflow = TextOverflow.Ellipsis)
}
