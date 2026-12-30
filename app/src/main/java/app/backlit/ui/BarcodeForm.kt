package app.backlit.ui

import app.backlit.tr
import android.content.ActivityNotFoundException
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.semantics.LiveRegionMode
import androidx.compose.ui.semantics.liveRegion
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.unit.dp
import app.backlit.BacklitViewModel
import app.backlit.data.GameEntry
import app.backlit.data.LinkException
import app.backlit.data.LinkProblem
import app.backlit.data.Platform
import app.backlit.data.barcodeIn
import app.backlit.data.validBarcode
import kotlinx.coroutines.launch

/** Reads the barcode on a box from a photo, or takes the number typed in, and looks up which game it is. */
@Composable
internal fun BarcodeForm(model: BacklitViewModel, entries: List<GameEntry>, open: (Long) -> Unit, found: (String, String, Platform?) -> Unit) {
    var code by rememberSaveable { mutableStateOf("") }
    var busy by rememberSaveable { mutableStateOf(false) }
    var problem by rememberSaveable { mutableStateOf<String?>(null) }
    val scope = rememberCoroutineScope()
    fun look(number: String) = scope.launch {
        busy = true
        problem = null
        val here = entries.find { it.game.barcode == number }
        if (here != null) open(here.game.id) else try {
            val product = model.product(number)
            if (product == null) problem = tr("This barcode is not listed. Search by title instead") else found(number, product.title, product.platform)
        } catch (e: LinkException) {
            problem = when (e.problem) {
                LinkProblem.LIMIT -> tr("No more barcode lookups today. Search by title instead")
                LinkProblem.OFFLINE -> tr("Check your internet connection")
                else -> tr("The barcode lookup is not responding. Search by title instead")
            }
        }
        busy = false
    }
    val photo = remember { model.barcodePhoto() }
    val camera = rememberLauncherForActivityResult(ActivityResultContracts.TakePicture()) { taken ->
        if (taken) scope.launch {
            busy = true
            val number = model.barcodeIn(photo)
            busy = false
            if (number == null) problem = tr("No barcode found. Hold the phone closer, or type the number") else { code = number; look(number) }
        }
    }
    SheetTitle(tr("Scan a box"))
    MainButton(if (busy) tr("Looking it up") else tr("Take a photo of the barcode"), {
        problem = null
        try { camera.launch(photo) } catch (e: ActivityNotFoundException) { problem = tr("This phone has no camera app. Type the number under the bars") }
    }, Modifier.fillMaxWidth(), !busy)
    val right = validBarcode(code)
    OutlinedTextField(
        code, { code = it.filter(Char::isDigit).take(13); problem = null }, Modifier.fillMaxWidth(), label = { Text(tr("Or type the number under it")) }, singleLine = true, shape = RoundedCornerShape(20.dp),
        textStyle = Backlit.body, isError = code.length >= 12 && !right, supportingText = if (code.length >= 12 && !right) ({ Text(tr("One of these digits is not right")) }) else null,
        keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Number),
    )
    problem?.let { Text(it, Modifier.semantics { liveRegion = LiveRegionMode.Polite }, style = Backlit.secondary) }
    QuietButton(tr("Look it up"), { look(code) }, Modifier.fillMaxWidth(), right && !busy)
    Muted(tr("The photo never leaves this phone. Only the number goes to UPCitemdb."), style = Backlit.meta)
}
