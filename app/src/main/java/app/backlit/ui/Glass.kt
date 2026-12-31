package app.backlit.ui

import androidx.compose.ui.graphics.CompositingStrategy
import androidx.compose.ui.graphics.BlendMode
import android.graphics.RenderEffect
import android.graphics.RuntimeShader
import android.graphics.Shader
import android.os.Build
import androidx.annotation.RequiresApi
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.runtime.Composable
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.blur
import androidx.compose.ui.draw.clipToBounds
import androidx.compose.ui.draw.drawBehind
import androidx.compose.ui.draw.drawWithContent
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Rect
import androidx.compose.ui.geometry.RoundRect
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.asComposeRenderEffect
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.drawscope.clipPath
import androidx.compose.ui.graphics.drawscope.inset
import androidx.compose.ui.graphics.drawscope.translate
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.semantics.clearAndSetSemantics
import androidx.compose.ui.unit.Density
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp

/**
 * Bends the picture towards the rim of a rounded pane, as thick polished glass does. The middle is flat and undisturbed.
 * Red and blue bend slightly less and more than green, which gives the rim its faint fringe.
 */
private const val LENS = """
uniform shader art;
uniform float4 pane;
uniform float corner;
uniform float rim;
uniform float4 smoke;

float outside(float2 p) {
    float2 q = abs(p - pane.xy) - pane.zw + corner;
    return length(max(q, 0.0)) + min(max(q.x, q.y), 0.0) - corner;
}

half4 main(float2 p) {
    float d = outside(p);
    float t = clamp(1.0 + d / rim, 0.0, 1.0);
    if (d > 0.0) return half4(0.0);
    float2 n = normalize(float2(outside(p + float2(1, 0)) - outside(p - float2(1, 0)), outside(p + float2(0, 1)) - outside(p - float2(0, 1))) + 0.0001);
    float2 bend = n * (1.0 - sqrt(1.0 - t * t)) * rim * 2.2;
    half4 middle = art.eval(p - bend);
    half3 bent = half3(art.eval(p - bend * 0.92).r, middle.g, art.eval(p - bend * 1.08).b);
    return half4(mix(bent, half3(smoke.rgb), smoke.a), 1.0);
}
"""

/**
 * A picture with a pane of smoked glass over part of it. The picture keeps its colours around the pane. Inside, it is frosted,
 * and on Android 13 and newer it bends at the rim. Older phones get the frost, and the oldest a smooth enlargement.
 *
 * [pane] is in pixels of this box. Text belongs inside it, on [Smoke.glass], where [ReadableTint] has capped the picture.
 * With [height], the picture ends there and fades into the aurora, which goes on under the pane.
 */
@Composable
fun GlassScene(pictures: List<Any>, pane: Rect, corner: Dp, modifier: Modifier = Modifier, height: Dp? = null, alignment: Alignment = Alignment.Center) {
    val c = Backlit.colors
    val showing = rememberShowing(pictures)
    @Composable fun Layer(size: Int, readable: Boolean, modifier: Modifier = Modifier) = Box(modifier.fillMaxSize().clipToBounds()) {
        if (height == null) Picture(showing, Modifier.fillMaxSize().background(c.ground).drifts(), size, readable, alignment)
        else {
            Glow()
            Box(Modifier.fillMaxWidth().height(height).graphicsLayer { compositingStrategy = CompositingStrategy.Offscreen }.drawWithContent {
                drawContent()
                drawRect(Brush.verticalGradient(.62f to Color.Black, 1f to Color.Transparent), blendMode = BlendMode.DstIn)
            }.clipToBounds()) { Picture(showing, Modifier.fillMaxSize().drifts(), size, readable) }
        }
    }
    Box(modifier.clearAndSetSemantics {}) {
        Layer(1080, readable = false)
        if (pane.isEmpty) return@Box
        val density = LocalDensity.current
        val shape = remember(pane, corner, density) { Path().apply { addRoundRect(RoundRect(pane, CornerRadius(with(density) { corner.toPx() }))) } }
        Box(Modifier.fillMaxSize().drawWithContent { clipPath(shape) { this@drawWithContent.drawContent() } }) {
            if (Build.VERSION.SDK_INT >= 33) {
                val lens = remember(pane, corner, density, c.glass) { density.lens(pane, corner, c.glass).asComposeRenderEffect() }
                Layer(720, readable = true, Modifier.graphicsLayer { renderEffect = lens })
            } else {
                Layer(if (Build.VERSION.SDK_INT >= 31) 720 else 12, readable = true, Modifier.blur(FROST))
                Box(Modifier.fillMaxSize().background(c.glass))
            }
        }
        val edge = remember(c, pane) { Brush.verticalGradient(listOf(c.lit, c.side), pane.top, pane.top + 80f) }
        // The pane has a thick clear rim, and the words stand on a second pane inside it.
        val inner = remember(pane, corner, density) { pane.deflate(with(density) { RIM.toPx() }) }
        val sheen = remember(c, inner) { Brush.linearGradient(listOf(c.sheen, c.sheen.copy(alpha = c.sheen.alpha * .4f)), inner.topLeft, inner.bottomRight) }
        Box(Modifier.fillMaxSize().drawBehind {
            drawPath(shape, edge, style = Stroke(1.dp.toPx()), alpha = .6f)
            val pane = Path().apply { addRoundRect(RoundRect(inner, CornerRadius((corner - RIM).toPx()))) }
            drawPath(pane, sheen)
            clipPath(pane) { translate(inner.left, inner.top) { inset(0f, 0f, size.width - inner.width, size.height - inner.height) {
                lamp(c.bloom, Offset(size.width * 1.04f, size.height * .2f), size.width * .5f, size.height * 1.3f, 1f)
            } } }
            drawPath(pane, edge, style = Stroke(1.dp.toPx()))
        })
    }
}

/** How wide the pane's clear rim is. */
val RIM = 6.dp

private val FROST = 20.dp

@RequiresApi(33)
private fun Density.lens(pane: Rect, corner: Dp, tint: Color): RenderEffect {
    val shader = RuntimeShader(LENS).apply {
        setFloatUniform("pane", pane.center.x, pane.center.y, pane.width / 2, pane.height / 2)
        setFloatUniform("corner", corner.toPx())
        setFloatUniform("rim", 24.dp.toPx())
        setFloatUniform("smoke", tint.red, tint.green, tint.blue, tint.alpha)
    }
    return RenderEffect.createChainEffect(
        RenderEffect.createRuntimeShaderEffect(shader, "art"),
        RenderEffect.createBlurEffect(FROST.toPx(), FROST.toPx(), Shader.TileMode.CLAMP),
    )
}
