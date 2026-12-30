package app.backlit.ui

import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.spring
import androidx.compose.foundation.layout.Row
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.drawWithContent
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.drawscope.clipRect
import androidx.compose.ui.text.TextLayoutResult
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.drawText
import androidx.compose.ui.text.rememberTextMeasurer
import androidx.compose.ui.text.style.TextAlign
import kotlin.math.floor

/**
 * A score whose digits turn like the wheels of a counter. The last one turns with every tenth, and the one before it moves
 * along only as the last goes from nine to nothing. At rest it is plain text. [from] is where it starts, when it should be seen to arrive.
 */
@Composable
fun Rolling(tenths: Int, modifier: Modifier = Modifier, style: TextStyle, align: TextAlign? = null, from: Int = tenths, pace: Float = 700f) {
    val at = remember { Animatable(from.toFloat()) }
    LaunchedEffect(tenths) { at.animateTo(tenths.toFloat(), spring(1f, pace, .02f)) }
    val color = Backlit.colors.ink
    val measurer = rememberTextMeasurer(12)
    var laid by remember { mutableStateOf<TextLayoutResult?>(null) }
    Text(score(tenths), modifier.drawWithContent {
        val text = laid
        val now = at.value
        if (text == null || now == tenths.toFloat() || text.layoutInput.text.text != score(tenths)) { drawContent(); return@drawWithContent }
        val shown = text.layoutInput.text.text
        val point = shown.indexOf('.')
        val high = text.size.height * .8f
        // Under the line of numbers nothing may show, so each wheel is cut off just above and below its digit.
        val middle = text.size.height / 2f
        clipRect(top = middle - high * .56f, bottom = middle + high * .56f) {
            shown.forEachIndexed { i, sign ->
                val x = text.getHorizontalPosition(i, true)
                if (sign == '.') drawText(measurer.measure(".", style), color, Offset(x, 0f))
                else {
                    val place = if (point < 0) if (i == 0) 100 else 10 else if (i > point) 1 else 10
                    val turned = wheel(now, place)
                    val digit = floor(turned).toInt(); val part = turned - digit
                    fun put(value: Int, off: Float) {
                        // No nought stands in front of a number.
                        if (place == 100 && value == 0) return
                        drawText(measurer.measure("${value % 10}", style), color.fading(off), Offset(x, off * high))
                    }
                    put(digit, -part)
                    if (part > 0f) put(digit + 1, 1 - part)
                }
            }
        }
    }, style = style, textAlign = align, maxLines = 1, onTextLayout = { laid = it })
}

private fun Color.fading(off: Float) = copy(alpha = alpha * (1 - kotlin.math.abs(off) * 1.25f).coerceIn(0f, 1f))

/** How far the wheel of a [place], 1 for tenths, 10 for whole points and 100 for tens, has turned when the counter reads [at]. */
internal fun wheel(at: Float, place: Int): Float {
    if (place == 1) return at
    val before = wheel(at, place / 10)
    return floor(before / 10) + (before % 10 - 9).coerceAtLeast(0f)
}

/** A score with its unit beside it. */
@Composable
fun ScoreNumeral(tenths: Int, unit: String, size: Int, modifier: Modifier = Modifier, unitStyle: TextStyle = Backlit.body, from: Int = tenths, pace: Float = 700f) = Row(modifier) {
    Rolling(tenths, Modifier.alignByBaseline(), Backlit.numeral(size), from = from, pace = pace)
    Text("\u00A0$unit", Modifier.alignByBaseline(), Backlit.colors.muted, style = unitStyle.copy(fontWeight = androidx.compose.ui.text.font.FontWeight(400)), maxLines = 1)
}
