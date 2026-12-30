package app.backlit.ui

import app.backlit.data.having
import app.backlit.data.Game
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.semantics.LiveRegionMode
import androidx.compose.ui.semantics.liveRegion
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import app.backlit.AppState
import app.backlit.BacklitViewModel
import app.backlit.data.LinkProblem
import app.backlit.data.Preferences
import java.time.Instant
import java.time.ZoneId
import kotlinx.coroutines.flow.map

private fun explain(problem: LinkProblem, service: String, limit: String) = when (problem) {
    LinkProblem.KEY_REFUSED -> "$service refused this key. Check that you copied all of it"
    LinkProblem.LIMIT -> limit
    LinkProblem.OFFLINE -> "No connection to $service. Check your internet connection"
    LinkProblem.SERVER -> "$service did not answer as expected. Try again in a few minutes"
}

private fun explainXbox(problem: LinkProblem) = explain(problem, "OpenXBL", "OpenXBL's free plan allows about 150 questions an hour. Try again later")
private fun explainRetro(problem: LinkProblem) = if (problem == LinkProblem.SERVER) "RetroAchievements did not accept that name and key" else explain(problem, "RetroAchievements", "RetroAchievements is limiting questions. Try again in a few minutes")

private fun synced(at: Long) = if (at == 0L) "Not synced yet." else "Last synced: ${day(Instant.ofEpochMilli(at).atZone(ZoneId.systemDefault()).toLocalDate().toEpochDay()).replaceFirstChar(Char::lowercase)}."

@Composable
private fun Say(text: String) = Text(text, Modifier.padding(bottom = 12.dp).semantics { liveRegion = LiveRegionMode.Polite }, style = Backlit.secondary)

/** What a linked service offers on its page: when it was read, a new read, more games, and the way out. */
@Composable
private fun Linked(text: String, busy: Boolean, problem: String?, sync: () -> Unit, add: () -> Unit, disconnect: () -> Unit) = Slab(Modifier.fillMaxWidth()) {
    Muted(text, Modifier.padding(bottom = 16.dp))
    problem?.let { Say(it) }
    Row(horizontalArrangement = Arrangement.spacedBy(12.dp)) {
        QuietButton(if (busy) "Syncing" else "Sync now", sync, Modifier.weight(1f), !busy)
        QuietButton("Add games", add, Modifier.weight(1f))
    }
    Leave(disconnect)
}

@Composable
private fun Leave(disconnect: () -> Unit) = TextButton(disconnect, Modifier.fillMaxWidth().padding(top = 4.dp).heightIn(min = 48.dp)) { Text("Disconnect", color = Backlit.colors.ink) }

@Composable
private fun KeyField(label: String, value: String, secret: Boolean, change: (String) -> Unit) = OutlinedTextField(
    value, { change(it.trim()) }, Modifier.fillMaxWidth().padding(bottom = 12.dp), label = { Text(label) }, singleLine = true, shape = RoundedCornerShape(20.dp), textStyle = Backlit.body,
    keyboardOptions = KeyboardOptions(autoCorrectEnabled = false, keyboardType = if (secret) KeyboardType.Password else KeyboardType.Ascii),
)

@Composable
fun XboxSettings(model: BacklitViewModel, saved: Preferences, add: () -> Unit) {
    val xbox by model.xbox.collectAsStateWithLifecycle()
    val again = saved.xboxConnected && saved.xboxTrouble == LinkProblem.KEY_REFUSED
    if (saved.xboxConnected && !again) Linked("New play time is added to your diary about once an hour, and when you open Backlit. ${synced(saved.xboxSyncedAt)}", xbox.busy, xbox.problem?.let(::explainXbox), model::syncXbox, add, model::disconnectXbox)
    else Slab(Modifier.fillMaxWidth()) {
        var key by rememberSaveable { mutableStateOf("") }
        if (again) Muted("${explainXbox(LinkProblem.KEY_REFUSED)}, or get a new one. Your games and hours stay as they are.")
        else Muted("Bring in your Xbox games, with hours for the games that report them. Microsoft gives apps like this no way to read them, so it goes through OpenXBL, a separate service you sign in to with your Microsoft account. The key it gives you is free and stays on this phone.")
        TextLink("Get a key at xbl.io", "https://xbl.io")
        KeyField("OpenXBL key", key, true) { key = it }
        xbox.problem?.let { Say(explainXbox(it)) }
        QuietButton(if (xbox.busy) "Connecting" else "Connect Xbox", { model.connectXbox(key) }, Modifier.fillMaxWidth(), !xbox.busy && key.isNotEmpty())
        if (again) Leave(model::disconnectXbox)
    }
}

@Composable
fun RetroSettings(model: BacklitViewModel, saved: Preferences, add: () -> Unit) {
    val retro by model.retro.collectAsStateWithLifecycle()
    val again = saved.retroConnected && saved.retroTrouble == LinkProblem.KEY_REFUSED
    if (saved.retroConnected && !again) Linked("Achievements of the retro games you play are read once a day, and when you open Backlit. ${synced(saved.retroSyncedAt)}", retro.busy, retro.problem?.let(::explainRetro), model::syncRetro, add, model::disconnectRetro)
    else Slab(Modifier.fillMaxWidth()) {
        var name by rememberSaveable { mutableStateOf(saved.retroName) }
        var key by rememberSaveable { mutableStateOf("") }
        if (again) Muted("${explainRetro(LinkProblem.KEY_REFUSED)}, or get a new one. Your games stay as they are.")
        else Muted("Bring in the retro games you played lately, with the achievements you earned. RetroAchievements does not share hours. The key is free, on your settings page there, and stays on this phone.")
        TextLink("Open your RetroAchievements settings", "https://retroachievements.org/settings")
        KeyField("User name", name, false) { name = it }
        KeyField("Web API key", key, true) { key = it }
        retro.problem?.let { Say(explainRetro(it)) }
        QuietButton(if (retro.busy) "Connecting" else "Connect RetroAchievements", { model.connectRetro(name, key) }, Modifier.fillMaxWidth(), !retro.busy && key.isNotEmpty() && name.isNotEmpty())
        if (again) Leave(model::disconnectRetro)
    }
}

private fun dayOf(millis: Long) = Instant.ofEpochMilli(millis).atZone(ZoneId.systemDefault()).toLocalDate().toEpochDay()

@Composable
fun XboxScreen(model: BacklitViewModel, state: AppState, back: () -> Unit) {
    val xbox by model.xbox.collectAsStateWithLifecycle()
    LaunchedEffect(Unit) { model.loadXbox() }
    val items = remember(xbox.games, state.entries) {
        val here = state.entries.mapNotNull { it.game.xboxId }.toSet()
        xbox.games?.filter { it.id !in here }?.sortedByDescending { it.lastPlayed }
            ?.map { PickItem(it.id, it.name, if (it.lastPlayed > 0) "Last played ${day(dayOf(it.lastPlayed)).replaceFirstChar(Char::lowercase)}" else "On your account", it.picture, it.lastPlayed > 0) }
    }
    PickScreen(
        "Add from Xbox", items, "Every game on your Xbox account is already in your library", back,
        add = { keys -> model.addFromXbox(xbox.games.orEmpty().filter { it.id in keys }) },
        problem = xbox.problem?.let { problem -> { Say(explainXbox(problem)); MainButton("Try again", model::syncXbox, Modifier.fillMaxWidth()) } },
    )
}

@Composable
fun RetroScreen(model: BacklitViewModel, state: AppState, back: () -> Unit) {
    val retro by model.retro.collectAsStateWithLifecycle()
    LaunchedEffect(Unit) { model.loadRetro() }
    val items = remember(retro.games, state.entries) {
        val here = state.entries.mapNotNull { it.game.retroId }.toSet()
        retro.games?.filter { it.id !in here }?.map { PickItem("${it.id}", it.title, joinDetails(it.console, if (it.total > 0) "${it.done} of ${it.total} achievements" else null), it.picture, it.done > 0) }
    }
    PickScreen(
        "Add retro games", items, "Every retro game you played lately is already in your library", back,
        add = { keys -> model.addFromRetro(retro.games.orEmpty().filter { "${it.id}" in keys }) },
        problem = retro.problem?.let { problem -> { Say(explainRetro(problem)); MainButton("Try again", model::syncRetro, Modifier.fillMaxWidth()) } },
        note = "Games from the last two weeks go to Playing, the rest to Backlog. They come without hours.",
    )
}

/** The wishlist of the linked Steam account, to be put on the one here. */
@Composable
fun WishesScreen(model: BacklitViewModel, state: AppState, back: () -> Unit) {
    val wishes by model.wishes.collectAsStateWithLifecycle()
    LaunchedEffect(Unit) { model.loadWishes() }
    val games = remember(wishes.games, state.entries) { wishes.games?.filter { state.entries.having(Game(title = it.title, priceId = it.appId)) == null } }
    PickScreen(
        "Steam wishlist", games?.map { PickItem("${it.appId}", it.title, "", it.coverUrl, true) },
        if (wishes.games.isNullOrEmpty()) "Steam shows no wishlist for you. If you have one, open Edit profile in Steam, then Privacy settings, and set your profile to Public" else "Every game on your Steam wishlist is already in your library", back,
        add = { keys -> model.addWishes(games.orEmpty().filter { "${it.appId}" in keys }) },
        note = "In the order of your list on Steam. They go to your wishlist here.",
        problem = wishes.problem?.let { problem -> { Say(explain(problem, "Steam", "Steam is limiting questions. Try again in a few minutes")); MainButton("Try again", model::loadWishes, Modifier.fillMaxWidth()) } },
    )
}
