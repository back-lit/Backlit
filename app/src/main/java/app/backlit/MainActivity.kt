package app.backlit

import androidx.compose.runtime.CompositionLocalProvider
import app.backlit.social.Client
import android.content.Intent
import android.graphics.Color
import android.os.Bundle
import androidx.activity.ComponentActivity
import androidx.activity.SystemBarStyle
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import androidx.activity.viewModels
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.lifecycle.viewmodel.initializer
import androidx.lifecycle.viewmodel.viewModelFactory
import app.backlit.ui.Backlit
import app.backlit.ui.BacklitTheme
import app.backlit.ui.Moving
import app.backlit.ui.rememberSaving
import app.backlit.ui.Root
import androidx.compose.runtime.remember
import app.backlit.ui.RoomClock

class MainActivity : ComponentActivity() {
    private val model: BacklitViewModel by viewModels {
        viewModelFactory { initializer { BacklitViewModel(application) } }
    }

    override fun onStart() {
        super.onStart()
        model.onOpen()
    }

    override fun onNewIntent(intent: Intent) {
        super.onNewIntent(intent)
        readLog(intent)
    }

    private fun readLog(intent: Intent) {
        intent.data?.takeIf { intent.action == Intent.ACTION_VIEW }?.let { at ->
            // Bluesky's answer to a sign-in comes to an address of its own. Everything else can only be a link to a post or a person.
            if (at.path == Client.BACK) model.social.arrive(at) else model.linkRequest.value = model.social.wayOf(at.encodedQuery)
        }
        if (!Inside.owns(this, intent)) return
        intent.getLongExtra(LOG, 0).takeIf { it > 0 }?.let { model.logRequest.value = it }
        intent.getLongExtra(OPEN, 0).takeIf { it > 0 }?.let { model.openRequest.value = it }
        intent.getStringExtra(RECAP)?.let { model.recapRequest.value = it }
        if (intent.getBooleanExtra(ACTIVITY, false)) model.activityRequest.value = true
        intent.getStringExtra(FIND)?.let { model.findRequest.value = it }
        intent.getLongExtra(TIME, 0).takeIf { it > 0 }?.let { model.startTimer(it) }
    }

    companion object {
        /** Carries the id of a game to log, from the widget. */
        const val LOG = "app.backlit.LOG"

        /** Carries the id of a game to open, from a reminder. */
        const val OPEN = "app.backlit.OPEN"

        /** Carries a month whose recap to open, such as "2026-11". */
        const val RECAP = "app.backlit.RECAP"

        /** Opens what others did. */
        const val ACTIVITY = "app.backlit.ACTIVITY"

        /** Carries a title to search for, from a page shared with Backlit. */
        const val FIND = "app.backlit.FIND"

        /** Carries the id of a game to keep time on, from a shortcut. */
        const val TIME = "app.backlit.TIME"
    }

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        if (savedInstanceState == null) readLog(intent)
        enableEdgeToEdge(SystemBarStyle.dark(Color.TRANSPARENT), SystemBarStyle.dark(Color.TRANSPARENT))
        setContent {
            val state by model.state.collectAsStateWithLifecycle()
            state?.let { ready ->
                BacklitTheme(ready.preferences.theme) {
                    val dark = Backlit.colors.dark
                    LaunchedEffect(dark) {
                        val bars = if (dark) SystemBarStyle.dark(Color.TRANSPARENT)
                        else SystemBarStyle.light(Color.TRANSPARENT, Color.argb(120, 23, 21, 20))
                        enableEdgeToEdge(bars, bars)
                    }
                    val clock = remember { RoomClock() }
                    Moving(ready.preferences.moves && !rememberSaving(), clock) {
                        Root(model, ready, clock)
                    }
                }
            }
        }
    }
}
