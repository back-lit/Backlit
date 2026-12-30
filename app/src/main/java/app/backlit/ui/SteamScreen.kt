package app.backlit.ui

import app.backlit.tr
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.lazy.items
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
import app.backlit.data.Preferences
import app.backlit.data.Steam
import app.backlit.data.SteamGame
import app.backlit.data.SteamProblem
import java.time.Instant
import java.time.ZoneId

private fun explain(problem: SteamProblem) = when (problem) {
    SteamProblem.KEY_REFUSED -> tr("Steam refused this key. Check that you copied all of it")
    SteamProblem.NO_PROFILE -> tr("No Steam profile found by that name. Paste the link to your profile page")
    SteamProblem.PRIVATE -> tr("Steam shared no games. In Steam, open Edit profile, then Privacy settings, and set Game details to Public")
    SteamProblem.LIMIT -> tr("Steam is limiting requests. Try again in a few minutes")
    SteamProblem.OFFLINE -> tr("No connection to Steam. Check your internet connection")
    SteamProblem.SERVER -> tr("Steam is not responding. Try again in a few minutes")
}

@Composable
fun SteamSettings(model: BacklitViewModel, saved: Preferences, openSteam: () -> Unit) {
    val steam by model.steam.collectAsStateWithLifecycle()
    Slab(Modifier.fillMaxWidth()) {
        // Only a new key or another profile helps here, so the page asks for them again.
        val again = saved.steamConnected && (saved.steamTrouble == SteamProblem.KEY_REFUSED || saved.steamTrouble == SteamProblem.NO_PROFILE)
        if (saved.steamConnected && !again) {
            val on = Instant.ofEpochMilli(saved.steamSyncedAt).atZone(ZoneId.systemDefault()).toLocalDate().toEpochDay()
            Muted(
                tr("Syncs about once an hour.") + " " +
                    if (saved.steamSyncedAt == 0L) tr("Not synced yet.") else tr("Last synced: {1}.", day(on).replaceFirstChar(Char::lowercase)),
                Modifier.padding(bottom = 16.dp),
            )
            steam.problem?.let { Problem(it) }
            Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                QuietButton(if (steam.busy) tr("Syncing") else tr("Sync now"), model::syncSteam, Modifier.weight(1f), !steam.busy)
                QuietButton(tr("Add games"), openSteam, Modifier.weight(1f))
            }
            TextButton(model::disconnectSteam, Modifier.fillMaxWidth().padding(top = 4.dp).heightIn(min = 48.dp)) {
                Text(tr("Disconnect"), color = Backlit.colors.ink)
            }
        } else {
            var key by rememberSaveable { mutableStateOf("") }
            var profile by rememberSaveable { mutableStateOf(saved.steamId) }
            Muted(
                if (again) tr("{1}. Missed play time is added later.", explain(saved.steamTrouble!!)) else
                tr("Adds your Steam games and hours, and logs new play time. Your profile's game details must be public. The key stays on this phone."),
                Modifier,
            )
            TextLink(tr("Get a key at steamcommunity.com/dev/apikey"), "https://steamcommunity.com/dev/apikey")
            OutlinedTextField(
                key, { key = it.trim() }, Modifier.fillMaxWidth(), label = { Text(tr("Steam key")) }, singleLine = true,
                shape = RoundedCornerShape(20.dp), textStyle = Backlit.body,
                keyboardOptions = KeyboardOptions(autoCorrectEnabled = false, keyboardType = KeyboardType.Password),
            )
            OutlinedTextField(
                profile, { profile = it.trim() }, Modifier.fillMaxWidth().padding(top = 8.dp, bottom = 12.dp),
                label = { Text(tr("Profile link or Steam ID")) }, singleLine = true,
                shape = RoundedCornerShape(20.dp), textStyle = Backlit.body,
                keyboardOptions = KeyboardOptions(autoCorrectEnabled = false, keyboardType = KeyboardType.Uri),
            )
            steam.problem?.takeIf { !again || it != saved.steamTrouble }?.let { Problem(it) }
            QuietButton(
                if (steam.busy) tr("Connecting") else tr("Connect Steam"), { model.connectSteam(key, profile) },
                Modifier.fillMaxWidth(), !steam.busy && key.isNotEmpty() && profile.isNotEmpty(),
            )
            if (again) TextButton(model::disconnectSteam, Modifier.fillMaxWidth().padding(top = 4.dp).heightIn(min = 48.dp)) { Text(tr("Disconnect"), color = Backlit.colors.ink) }
        }
    }
}

@Composable
private fun Problem(problem: SteamProblem) =
    Text(explain(problem), Modifier.padding(bottom = 12.dp).semantics { liveRegion = LiveRegionMode.Polite }, style = Backlit.secondary)

/** Steam libraries are full of games nobody means to track, so the user picks. */
@Composable
fun SteamScreen(model: BacklitViewModel, state: AppState, back: () -> Unit) {
    val steam by model.steam.collectAsStateWithLifecycle()
    LaunchedEffect(Unit) { model.loadSteam() }
    val items = remember(steam.owned, state.entries) {
        val here = state.entries.mapNotNull { it.game.steamAppId }.toSet()
        steam.owned?.filter { it.appId !in here }
            ?.sortedWith(compareByDescending<SteamGame> { it.lastPlayed }.thenByDescending { it.minutes }.thenBy { it.name.lowercase() })
            ?.map { PickItem("${it.appId}", it.name, lastPlayed(it.minutes, it.lastPlayedOn), it.coverUrl, it.minutes > 0) }
    }
    PickScreen(
        tr("Add from Steam"), items, tr("Every game you own on Steam is already in your library"), back,
        add = { keys -> model.addFromSteam(steam.owned.orEmpty().filter { "${it.appId}" in keys }) },
        problem = steam.problem?.let { problem -> { Problem(problem); MainButton(tr("Try again"), model::syncSteam, Modifier.fillMaxWidth()) } },
    )
}
