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
import android.media.ExifInterface
import android.provider.OpenableColumns
import app.backlit.data.Game
import java.io.IOException
import java.time.DateTimeException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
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
    private val filesNow = MutableStateFlow<List<Shot>?>(null)
    /** Null while they are being copied. */
    val files = filesNow.asStateFlow()

    init { viewModelScope.launch(careful()) { filesNow.value = uris.mapNotNull { uri -> val on = taken(uri); covers.importPhoto(uri)?.let { Shot(it, on) } } } }

    /** On the log of a game, or of one that is not in the library yet. Each picture goes to the day it was taken. */
    fun keep(entry: GameEntry?, title: String, note: String, done: () -> Unit) {
        viewModelScope.launch(careful()) {
            val saved = state.value?.second
            graph.library.history.doing(entry?.game?.title ?: title, null, about = entry?.game?.id, say = { tr("Picture added") }) {
                val id = entry?.game?.id ?: graph.library.add(Game(title = title, shelf = Shelf.PLAYING), saved?.lastPlatform.orEmpty(), 0)
                files.value.orEmpty().groupBy { it.on }.toSortedMap().entries.forEachIndexed { i, (on, some) -> graph.library.keepPhotos(id, on, some.map { it.file }, entry?.let { saved?.countedBy(it) }.orEmpty(), if (i == 0) note else "") }
            }
            done()
        }
    }

    /** The day a picture is from: what it says itself, or its name, as in "Screenshot_20270101-233012.png". Otherwise today. */
    private suspend fun taken(uri: Uri): Long = withContext(Dispatchers.IO) {
        val today = LocalDate.now()
        fun day(text: String?) = text?.let(DAY_IN::find)?.destructured?.let { (y, m, d) -> try { LocalDate.of(y.toInt(), m.toInt(), d.toInt()) } catch (e: DateTimeException) { null } }?.takeIf { it <= today }
        val resolver = getApplication<Application>().contentResolver
        fun quietly(read: () -> String?): LocalDate? = try { day(read()) } catch (e: IOException) { null } catch (e: RuntimeException) { null }
        (quietly { resolver.openInputStream(uri)?.use { ExifInterface(it).run { getAttribute(ExifInterface.TAG_DATETIME_ORIGINAL) ?: getAttribute(ExifInterface.TAG_DATETIME) } } }
            ?: quietly { resolver.query(uri, arrayOf(OpenableColumns.DISPLAY_NAME), null, null, null)?.use { if (it.moveToFirst()) it.getString(0) else null } } ?: today).toEpochDay()
    }

    /** One picture that came in, and the day it was taken. */
    data class Shot(val file: String, val on: Long)
    private companion object { val DAY_IN = Regex("(?<!\\d)(20\\d{2})[-_.: ]?(0[1-9]|1[0-2])[-_.: ]?(0[1-9]|[12]\\d|3[01])") }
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
                        PhotoForm(model.covers, files?.map { it.file }, files?.map { it.on }?.distinct()?.singleOrNull(), entries, entries.filter { it.game.shelf == Shelf.PLAYING }.maxByOrNull { if (it.game.id == saved.timer?.gameId) Long.MAX_VALUE else it.game.touchedAt }?.game?.id) { entry, title, note ->
                            model.keep(entry, title, note) {
                                Toast.makeText(this@PhotoActivity, tr("Added to your log of {1}", entry?.game?.title ?: title), Toast.LENGTH_SHORT).show()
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
