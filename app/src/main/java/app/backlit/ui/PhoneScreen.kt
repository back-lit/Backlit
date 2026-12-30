package app.backlit.ui

import android.content.ActivityNotFoundException
import android.content.Intent
import android.net.Uri
import android.provider.Settings
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import app.backlit.AppState
import app.backlit.BacklitViewModel
import app.backlit.data.parse
import java.time.Instant
import java.time.ZoneId
import kotlinx.coroutines.flow.map

@Composable
fun PhoneSettings(model: BacklitViewModel, state: AppState, openPhone: () -> Unit) {
    val phone by model.phone.collectAsStateWithLifecycle()
    val context = LocalContext.current
    fun open(action: String, about: Uri? = null) = try {
        context.startActivity(Intent(action, about))
    } catch (e: ActivityNotFoundException) {
        context.startActivity(Intent(Settings.ACTION_SETTINGS))
    }
    val counted = state.entries.count { it.game.phonePackage != null }

    Slab(Modifier.fillMaxWidth()) {
        if (phone.allowed) {
            Muted(
                when (counted) {
                    0 -> "Usage access is on. Pick the games to count."
                    1 -> "Play time for 1 game goes into your diary by itself."
                    else -> "Play time for $counted games goes into your diary by itself."
                },
                Modifier.padding(bottom = 16.dp),
            )
            Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                QuietButton("Add games", openPhone, Modifier.weight(1f))
                QuietButton("Usage access", { open(Settings.ACTION_USAGE_ACCESS_SETTINGS) }, Modifier.weight(1f))
            }
        } else {
            Muted(
                (if (counted > 0) "Usage access is off, so play time is not being counted. " else "") +
                    "Android can tell Backlit how long each game was open. Turn on usage access for Backlit, then pick your games. Only those are kept, and nothing leaves the phone.",
                Modifier.padding(bottom = 16.dp),
            )
            QuietButton("Turn on usage access", { open(Settings.ACTION_USAGE_ACCESS_SETTINGS) }, Modifier.fillMaxWidth())
            Muted(
                "If Android calls it a restricted setting, open App info, tap the menu at the top right and choose Allow restricted settings. Then try again.",
                Modifier.padding(top = 12.dp, bottom = 12.dp), Backlit.meta,
            )
            QuietButton("App info", { open(Settings.ACTION_APPLICATION_DETAILS_SETTINGS, Uri.parse("package:${context.packageName}")) }, Modifier.fillMaxWidth())
        }
    }
}

@Composable
fun PhoneScreen(model: BacklitViewModel, state: AppState, back: () -> Unit) {
    val phone by model.phone.collectAsStateWithLifecycle()
    var everything by rememberSaveable { mutableStateOf(false) }
    LaunchedEffect(Unit) { model.loadPhone() }
    val items = remember(phone.apps, state.entries, everything) {
        val here = state.entries.mapNotNull { it.game.phonePackage }.toSet()
        phone.apps?.filter { it.packageName !in here && (everything || it.isGame) }?.map {
            val on = it.lastPlayed.takeIf { at -> at > 0 }?.let { at -> Instant.ofEpochMilli(at).atZone(ZoneId.systemDefault()).toLocalDate().toEpochDay() }
            PickItem(it.packageName, it.title, if (it.minutes == 0) "No play time on record" else lastPlayed(it.minutes, on), it.icon, it.minutes > 0)
        }
    }
    PickScreen(
        "Add from this phone", items, "No more games found. Some are not labelled as games, so try showing all apps.", back, add = model::addFromPhone,
        chips = { Chip(everything, { everything = !everything }, "Show all apps") },
    )
}
