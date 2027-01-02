package app.backlit

import android.app.Application
import android.content.ContentResolver
import android.content.Intent
import android.graphics.Color
import android.net.Uri
import android.os.Bundle
import android.widget.Toast
import androidx.activity.ComponentActivity
import androidx.activity.SystemBarStyle
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import androidx.activity.viewModels
import androidx.compose.runtime.getValue
import androidx.core.content.IntentCompat
import androidx.lifecycle.AndroidViewModel
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.lifecycle.viewModelScope
import androidx.lifecycle.viewmodel.initializer
import androidx.lifecycle.viewmodel.viewModelFactory
import app.backlit.data.GameEntry
import app.backlit.data.Shelf
import app.backlit.ui.BacklitTheme
import app.backlit.ui.PhotoForm
import app.backlit.ui.SheetFrame
import java.time.LocalDate
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.launch

/** Copies the pictures as soon as they come, as the app that sent them may take them back. Those that are not kept are cleared away with other leftovers. */
class PhotoViewModel(app: Application, uris: List<Uri>) : AndroidViewModel(app) {
    private val graph = app as BacklitApp
    val covers = graph.covers
    val state = combine(graph.library.entries, graph.settings.values, ::Pair).stateIn(viewModelScope, SharingStarted.WhileSubscribed(5_000), null)
    private val filesNow = MutableStateFlow<List<String>?>(null)
    /** Null while they are being copied. */
    val files = filesNow.asStateFlow()

    init { viewModelScope.launch(careful()) { filesNow.value = uris.mapNotNull { covers.importPhoto(it) } } }

    fun keep(entry: GameEntry, done: () -> Unit) {
        viewModelScope.launch(careful()) {
            val source = state.value?.second?.countedBy(entry).orEmpty()
            graph.library.keepPhotos(entry.game.id, LocalDate.now().toEpochDay(), files.value.orEmpty(), source)
            done()
        }
    }
}

/** A sheet over whatever showed the screenshot, that asks which game it is from. */
class PhotoActivity : ComponentActivity() {
    private val model: PhotoViewModel by viewModels { viewModelFactory { initializer { PhotoViewModel(application, sent()) } } }

    /** Only what another app hands over, never a path to a file. */
    private fun sent(): List<Uri> = (
        if (intent.action == Intent.ACTION_SEND_MULTIPLE) IntentCompat.getParcelableArrayListExtra(intent, Intent.EXTRA_STREAM, Uri::class.java).orEmpty()
        else listOfNotNull(IntentCompat.getParcelableExtra(intent, Intent.EXTRA_STREAM, Uri::class.java))
    ).filter { it.scheme == ContentResolver.SCHEME_CONTENT }.distinct().take(MOST)

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        enableEdgeToEdge(SystemBarStyle.dark(Color.TRANSPARENT), SystemBarStyle.dark(Color.TRANSPARENT))
        setContent {
            val state by model.state.collectAsStateWithLifecycle()
            val files by model.files.collectAsStateWithLifecycle()
            state?.let { (entries, saved) ->
                BacklitTheme(saved.theme) {
                    SheetFrame(::finish) { leave ->
                        PhotoForm(model.covers, files, entries, entries.filter { it.game.shelf == Shelf.PLAYING }.maxByOrNull { if (it.game.id == saved.timer?.gameId) Long.MAX_VALUE else it.game.touchedAt }?.game?.id) { entry ->
                            model.keep(entry) {
                                Toast.makeText(this@PhotoActivity, tr("Added to your log of {1}", entry.game.title), Toast.LENGTH_SHORT).show()
                                leave()
                            }
                        }
                    }
                }
            }
        }
    }

    private companion object { /** As many as one entry of the log holds. */ const val MOST = 8 }
}
