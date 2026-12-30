package app.backlit.ui

import app.backlit.tr
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.PickVisualMediaRequest
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Icon
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.isSpecified
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import app.backlit.BacklitViewModel
import coil3.compose.AsyncImage
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.launch

/** As many as one session holds. */
private const val MOST = 8

/** The user's own pictures in a row. Tapping one shows it whole. With [remove], each has a button that takes it out. */
@Composable
fun Moments(model: BacklitViewModel, files: List<String>, height: Dp, modifier: Modifier = Modifier, edge: Dp = 0.dp, remove: ((String) -> Unit)? = null) {
    var open by rememberSaveable { mutableIntStateOf(-1) }
    val urls = remember(files) { files.map { "file://${model.covers.file(it).path}" } }
    val shape = RoundedCornerShape(14.dp)
    LazyRow(
        modifier.fillMaxWidth().keepsSwipe().height(height),
        contentPadding = PaddingValues(horizontal = edge), horizontalArrangement = Arrangement.spacedBy(8.dp),
    ) {
        itemsIndexed(urls) { i, url ->
            var ratio by rememberSaveable(url) { mutableFloatStateOf(16 / 9f) }
            Box(Modifier.height(height).aspectRatio(ratio, matchHeightConstraintsFirst = true)) {
                AsyncImage(
                    url, tr("Your picture {1} of {2}", i + 1, urls.size),
                    Modifier.matchParentSize().clip(shape).background(Backlit.colors.sheet).border(1.dp, Backlit.colors.line, shape)
                        .clickable(onClickLabel = tr("Enlarge"), role = Role.Button) { open = i },
                    contentScale = ContentScale.Crop,
                    // Never so narrow that the button to remove it does not fit.
                    onSuccess = { it.painter.intrinsicSize.let { size -> if (size.isSpecified && size.height > 0) ratio = (size.width / size.height).coerceIn(.5f, 2.4f) } },
                )
                if (remove != null) Box(Modifier.align(Alignment.TopEnd).size(48.dp).clickable(onClickLabel = tr("Remove"), role = Role.Button) { remove(files[i]) }, Alignment.Center) {
                    Box(Modifier.size(28.dp).clip(CircleShape).background(Shade.copy(alpha = .74f)), Alignment.Center) { Icon(Icons.Close, tr("Remove picture {1}", i + 1), Modifier.size(16.dp), OnShade) }
                }
            }
        }
    }
    if (open in urls.indices) Screenshots(urls, open, tr("Your picture")) { open = -1 }
}

/** The part of the session sheet that adds pictures. They are copied into the app, so the originals can go. */
@Composable
fun MomentsField(model: BacklitViewModel, files: List<String>, change: (List<String>) -> Unit) {
    val scope = rememberCoroutineScope()
    var busy by remember { mutableStateOf(false) }
    val now by rememberUpdatedState(files)
    val picker = rememberLauncherForActivityResult(ActivityResultContracts.PickMultipleVisualMedia(MOST)) { uris ->
        if (uris.isNotEmpty()) scope.launch {
            busy = true
            val fresh = model.importPhotos(uris.take(MOST - now.size))
            change(now + fresh)
            busy = false
        }
    }
    if (files.isNotEmpty()) Moments(model, files, 120.dp) { gone -> change(files - gone) }
    // Small, so that saving stays the one large button.
    if (files.size < MOST) Pill(if (busy) tr("Adding pictures") else if (files.isEmpty()) tr("Add pictures") else tr("Add more pictures"), {
        if (!busy) picker.launch(PickVisualMediaRequest(ActivityResultContracts.PickVisualMedia.ImageOnly))
    }, icon = Icons.Add)
}
