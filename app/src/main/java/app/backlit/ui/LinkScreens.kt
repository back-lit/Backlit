package app.backlit.ui

import app.backlit.tr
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
    LinkProblem.KEY_REFUSED -> tr("{1} refused this key. Check that you copied all of it", service)
    LinkProblem.LIMIT -> limit
    LinkProblem.OFFLINE -> tr("No connection to {1}. Check your internet connection", service)
    LinkProblem.SERVER -> tr("{1} did not answer as expected. Try again in a few minutes", service)
}

private fun explainXbox(problem: LinkProblem) = explain(problem, "OpenXBL", tr("OpenXBL is limiting requests. Try again in an hour"))

private fun synced(at: Long) = if (at == 0L) tr("Not synced yet.") else tr("Last synced: {1}.", day(Instant.ofEpochMilli(at).atZone(ZoneId.systemDefault()).toLocalDate().toEpochDay()).midway())

@Composable
private fun Say(text: String) = Text(text, Modifier.padding(bottom = 12.dp).semantics { liveRegion = LiveRegionMode.Polite }, style = Backlit.secondary)

/** What a linked service offers on its page: when it was read, a new read, more games, and the way out. */
@Composable
private fun Linked(text: String, busy: Boolean, problem: String?, sync: () -> Unit, add: () -> Unit, disconnect: () -> Unit) = Slab(Modifier.fillMaxWidth()) {
    Muted(text, Modifier.padding(bottom = 16.dp))
    problem?.let { Say(it) }
    Buttons {
        QuietButton(if (busy) tr("Syncing") else tr("Sync now"), sync, Modifier.weight(1f), !busy)
        QuietButton(tr("Add games"), add, Modifier.weight(1f))
    }
    Leave(disconnect)
}

@Composable
private fun Leave(disconnect: () -> Unit) = TextButton(disconnect, Modifier.fillMaxWidth().padding(top = 4.dp).heightIn(min = 48.dp)) { Text(tr("Disconnect"), color = Backlit.colors.ink) }

@Composable
private fun KeyField(label: String, value: String, secret: Boolean, change: (String) -> Unit) = OutlinedTextField(
    value, { change(it.trim()) }, Modifier.fillMaxWidth().padding(bottom = 12.dp), label = { Text(label) }, singleLine = true, shape = RoundedCornerShape(20.dp), textStyle = Backlit.body,
    keyboardOptions = KeyboardOptions(autoCorrectEnabled = false, keyboardType = if (secret) KeyboardType.Password else KeyboardType.Ascii),
)

@Composable
fun XboxSettings(model: BacklitViewModel, saved: Preferences, add: () -> Unit) {
    val xbox by model.xbox.collectAsStateWithLifecycle()
    val again = saved.xboxConnected && saved.xboxTrouble == LinkProblem.KEY_REFUSED
    if (saved.xboxConnected && !again) Linked(tr("Syncs about once an hour. {1}", synced(saved.xboxSyncedAt)), xbox.busy, xbox.problem?.let(::explainXbox), model::syncXbox, add, model::disconnectXbox)
    else Slab(Modifier.fillMaxWidth()) {
        var key by rememberSaveable { mutableStateOf("") }
        if (again) Muted(tr("{1}, or get a new one.", explainXbox(LinkProblem.KEY_REFUSED)))
        else Muted(tr("Adds your Xbox games, with hours where Xbox has them. This goes through OpenXBL, a separate service you sign in to with your Microsoft account. Its key is free and stays on this phone."))
        TextLink(tr("Get a key at xbl.io"), "https://xbl.io")
        KeyField(tr("OpenXBL key"), key, true) { key = it }
        xbox.problem?.let { Say(explainXbox(it)) }
        QuietButton(if (xbox.busy) tr("Connecting") else tr("Connect Xbox"), { model.connectXbox(key) }, Modifier.fillMaxWidth(), !xbox.busy && key.isNotEmpty())
        if (again) Leave(model::disconnectXbox)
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
            ?.map { PickItem(it.id, it.name, if (it.lastPlayed > 0) tr("Last played {1}", day(dayOf(it.lastPlayed)).midway()) else tr("On your account"), it.picture, it.lastPlayed > 0) }
    }
    PickScreen(
        tr("Add from Xbox"), items, tr("Every game on your Xbox account is already in your library"), back,
        add = { keys -> model.addFromXbox(xbox.games.orEmpty().filter { it.id in keys }) },
        problem = xbox.problem?.let { problem -> { Say(explainXbox(problem)); MainButton(tr("Try again"), model::syncXbox, Modifier.fillMaxWidth()) } },
    )
}

/** The wishlist of the linked Steam account, to be put on the one here. */
@Composable
fun WishesScreen(model: BacklitViewModel, state: AppState, back: () -> Unit) {
    val wishes by model.wishes.collectAsStateWithLifecycle()
    LaunchedEffect(Unit) { model.loadWishes() }
    val games = remember(wishes.games, state.entries) { wishes.games?.filter { state.entries.having(Game(title = it.title, priceId = it.appId)) == null } }
    PickScreen(
        tr("Steam wishlist"), games?.map { PickItem("${it.appId}", it.title, "", it.coverUrl, true) },
        if (wishes.games.isNullOrEmpty()) tr("Steam shows no wishlist. If you have one, open Edit profile in Steam, then Privacy settings, and set your profile to Public") else tr("Every game on your Steam wishlist is already in your library"), back,
        add = { keys -> model.addWishes(games.orEmpty().filter { "${it.appId}" in keys }) },
        note = "",
        problem = wishes.problem?.let { problem -> { Say(explain(problem, "Steam", tr("Steam is limiting questions. Try again in a few minutes"))); MainButton(tr("Try again"), model::loadWishes, Modifier.fillMaxWidth()) } },
    )
}
