package app.backlit.ui

import android.graphics.RenderEffect
import android.graphics.RuntimeShader
import android.graphics.Shader
import android.os.Build
import androidx.annotation.RequiresApi
import androidx.compose.foundation.border
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxScope
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.drawBehind
import androidx.compose.ui.draw.drawWithContent
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.asComposeRenderEffect
import androidx.compose.ui.graphics.drawscope.translate
import androidx.compose.ui.graphics.layer.GraphicsLayer
import androidx.compose.ui.graphics.layer.drawLayer
import androidx.compose.ui.graphics.rememberGraphicsLayer
import androidx.compose.ui.layout.onGloballyPositioned
import androidx.compose.ui.layout.positionInRoot
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.unit.Density
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import dev.chrisbanes.haze.HazeState
import dev.chrisbanes.haze.HazeStyle
import dev.chrisbanes.haze.HazeTint
import dev.chrisbanes.haze.hazeEffect

/**
 * A slab of clear glass with a soft, rounded edge. Behind the flat middle the page stands where it is. Toward the edge it is drawn in
 * from further inside, hardly at first and then steeply over the last few dots. Red is drawn in a little further than green and blue a
 * little less, as in a prism, which leaves a coloured line around the rim.
 */
private const val GLASS = """
uniform shader page;
uniform float2 size;
uniform float corner;
uniform float rim;
uniform float reach;
uniform float4 smoke;

half4 main(float2 p) {
    float2 mid = size * 0.5;
    float2 from = p - mid;
    // The nearest point of the line that runs through the middle of the bar, and how far away it is.
    float2 off = from - clamp(from, -(mid - corner), mid - corner);
    float away = length(off);
    float t = clamp(1.0 - (corner - away) / rim, 0.0, 1.0);

    float3 seen = float3(page.eval(p).rgb);
    if (t > 0.3) {
        float2 pull = off / max(away, 0.001) * reach * (1.0 - pow(1.0 - pow(t, 8.0), 0.8));
        seen = float3(page.eval(p - pull * 1.15).r, page.eval(p - pull).g, page.eval(p - pull * 0.85).b);
    }

    // Glass this thick deepens colour. What is grey stays grey.
    float grey = dot(seen, float3(0.2126, 0.7152, 0.0722));
    seen = clamp(grey + (seen - grey) * 1.9, 0.0, 1.0);
    return half4(half3(mix(seen, smoke.rgb, smoke.a)), 1.0);
}
"""

/** How far in from the edge the glass is curved, and how far the page is drawn in at the very edge. */
private val CURVED = 28.dp
private val DRAWN = 24.dp

/** What lies behind the glass, kept as a drawing that every bar over it can show again. */
internal class Behind(val drawing: GraphicsLayer) { var at by mutableStateOf(Offset.Zero) }

@Composable
internal fun rememberBehind(): Behind { val drawing = rememberGraphicsLayer(); return remember(drawing) { Behind(drawing) } }

/** Makes this the thing that is seen through the glass. */
internal fun Modifier.behindGlass(behind: Behind) = if (Build.VERSION.SDK_INT < 33) this else onGloballyPositioned { behind.at = it.positionInRoot() }.drawWithContent {
    behind.drawing.record { this@drawWithContent.drawContent() }
    drawLayer(behind.drawing)
}

/**
 * A bar that floats over the page. From Android 13 on it is liquid glass, and the page shows through it bent at the rim.
 * Older phones cannot run the lens and get a frosted pane.
 */
@Composable
internal fun Liquid(behind: Behind, page: HazeState, corner: Dp, modifier: Modifier = Modifier, alignment: Alignment = Alignment.TopStart, content: @Composable BoxScope.() -> Unit) {
    val c = Backlit.colors
    val shape = RoundedCornerShape(corner)
    val edge = remember(c) { Brush.verticalGradient(listOf(c.lit, c.side)) }
    Box(modifier.clip(shape).then(if (Build.VERSION.SDK_INT >= 33) Modifier.lens(behind, corner) else Modifier.hazeEffect(page, frosted())).border(1.dp, edge, shape), alignment, content = content)
}

@RequiresApi(33)
@Composable
private fun Modifier.lens(behind: Behind, corner: Dp): Modifier {
    val c = Backlit.colors
    val density = LocalDensity.current
    val lens = remember(c, corner, density) { Lens(density, corner, c.liquid) }
    val seen = rememberGraphicsLayer()
    var at by remember { mutableStateOf(Offset.Zero) }
    return onGloballyPositioned { at = it.positionInRoot() }.drawBehind {
        seen.renderEffect = lens.of(size)
        seen.record {
            drawRect(c.ground)
            translate(behind.at.x - at.x, behind.at.y - at.y) { drawLayer(behind.drawing) }
        }
        drawLayer(seen)
    }
}

/** Out of focus just enough that a line of text behind the glass does not compete with the names of the tabs, while covers keep their shapes. */
private val CLEAR = 6.dp

@Composable
internal fun frosted() = Backlit.colors.let { HazeStyle(it.ground, HazeTint(it.bar), 24.dp, 0f, HazeTint(it.sheet.copy(alpha = .97f))) }

/** Made again only when the bar changes its size. */
@RequiresApi(33)
private class Lens(private val density: Density, private val corner: Dp, private val tint: Color) {
    private var size = Size.Unspecified
    private var made: androidx.compose.ui.graphics.RenderEffect? = null

    fun of(now: Size): androidx.compose.ui.graphics.RenderEffect? {
        if (now.isEmpty()) return null
        if (now != size) {
            size = now
            made = with(density) {
                val bent = RenderEffect.createRuntimeShaderEffect(RuntimeShader(GLASS).apply {
                    setFloatUniform("size", now.width, now.height)
                    setFloatUniform("corner", minOf(corner.toPx(), now.minDimension / 2))
                    setFloatUniform("rim", CURVED.toPx())
                    setFloatUniform("reach", DRAWN.toPx())
                    setFloatUniform("smoke", tint.red, tint.green, tint.blue, tint.alpha)
                }, "page")
                RenderEffect.createChainEffect(bent, RenderEffect.createBlurEffect(CLEAR.toPx(), CLEAR.toPx(), Shader.TileMode.CLAMP)).asComposeRenderEffect()
            }
        }
        return made
    }
}
