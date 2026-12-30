package app.backlit

import android.app.Application
import android.content.Intent
import android.graphics.Color
import android.os.Bundle
import android.widget.Toast
import androidx.activity.ComponentActivity
import androidx.activity.SystemBarStyle
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import androidx.activity.viewModels
import androidx.compose.runtime.getValue
import androidx.lifecycle.AndroidViewModel
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.lifecycle.viewModelScope
import androidx.lifecycle.viewmodel.initializer
import androidx.lifecycle.viewmodel.viewModelFactory
import app.backlit.data.Found
import app.backlit.data.Game
import app.backlit.data.Shared
import app.backlit.data.Shelf
import app.backlit.data.readShared
import app.backlit.ui.BacklitTheme
import app.backlit.ui.SheetFrame
import app.backlit.ui.WishForm
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.launch

/** Looks up what was shared once, also when the phone is turned meanwhile. */
class WishViewModel(app: Application, val shared: Shared) : AndroidViewModel(app) {
    private val graph = app as BacklitApp
    val covers = graph.covers
    val state = combine(graph.library.entries, graph.settings.values, ::Pair).stateIn(viewModelScope, SharingStarted.WhileSubscribed(5_000), null)
    private val foundNow = MutableStateFlow<Found?>(null)
    val found = foundNow.asStateFlow()

    init { viewModelScope.launch { foundNow.value = graph.finder.find(shared) } }

    fun add(game: Game, shelf: Shelf, done: () -> Unit) {
        viewModelScope.launch { graph.library.add(game.copy(shelf = shelf)); done() }
    }
}

/** A sheet over the app that shared a game with Backlit, so nobody has to leave the shop they are in. */
class WishActivity : ComponentActivity() {
    private val model: WishViewModel by viewModels {
        viewModelFactory { initializer { WishViewModel(application, readShared(intent.getStringExtra(Intent.EXTRA_SUBJECT) ?: intent.getStringExtra(Intent.EXTRA_TITLE), intent.getStringExtra(Intent.EXTRA_TEXT))) } }
    }

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        enableEdgeToEdge(SystemBarStyle.dark(Color.TRANSPARENT), SystemBarStyle.dark(Color.TRANSPARENT))
        setContent {
            val state by model.state.collectAsStateWithLifecycle()
            val found by model.found.collectAsStateWithLifecycle()
            state?.let { (entries, saved) ->
                BacklitTheme(saved.theme, saved.light.hues, saved.spark) {
                    SheetFrame(::finish) { leave ->
                        WishForm(
                            model.covers, model.shared, found, entries,
                            add = { game, shelf ->
                                model.add(game, shelf) {
                                    Toast.makeText(this@WishActivity, if (shelf == Shelf.WISHLIST) tr("{1} is on your wishlist", game.title) else tr("{1} is in your backlog", game.title), Toast.LENGTH_SHORT).show()
                                    leave()
                                }
                            },
                            open = { go(Intent().putExtra(MainActivity.OPEN, it)) },
                            search = { go(Intent().putExtra(MainActivity.FIND, it)) },
                        )
                    }
                }
            }
        }
    }

    private fun go(what: Intent) {
        startActivity(Inside.own(this, what).setClass(this, MainActivity::class.java).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_ACTIVITY_CLEAR_TOP))
        finish()
    }
}
