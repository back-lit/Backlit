package app.backlit.ui

import androidx.compose.animation.core.CubicBezierEasing
import androidx.compose.animation.core.VisibilityThreshold
import androidx.compose.animation.core.spring
import androidx.compose.foundation.isSystemInDarkTheme
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.LocalContentColor
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Shapes
import androidx.compose.material3.Typography
import androidx.compose.material3.darkColorScheme
import androidx.compose.material3.lightColorScheme
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.Immutable
import androidx.compose.runtime.ReadOnlyComposable
import androidx.compose.runtime.compositionLocalOf
import androidx.compose.runtime.remember
import androidx.compose.ui.geometry.Rect
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.compositeOver
import androidx.compose.ui.text.ExperimentalTextApi
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.Font
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontVariation
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.IntOffset
import androidx.compose.ui.unit.IntSize
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import app.backlit.R
import app.backlit.data.Hues
import app.backlit.data.Settings
import app.backlit.data.ThemeChoice
import app.backlit.data.mixed
import app.backlit.data.within

/** Tokens from BRAND.md. Change them there first. [ground], the two lamps and [edge] come from the game on view. */
@Immutable
data class Smoke(
    val dark: Boolean,
    val ground: Color,
    /** Light from the top right and the left. */
    val lampA: Color,
    val lampB: Color,
    val ink: Color,
    val muted: Color,
    /** The accent: rating blocks, the open tab, the tallest bar. */
    val edge: Color,
    val onEdge: Color,
    val main: Color,
    val onMain: Color,
    /** A pane of glass, from its lit corner to the far one. */
    val pane: Color,
    val paneLow: Color,
    val lit: Color,
    val side: Color,
    /** Fills of second buttons and of blocks still empty. */
    val quiet: Color,
    val line: Color,
    val bar: Color,
    val sheet: Color,
    /** Smoke in a pane that lies on a picture. */
    val glass: Color,
    /** Slate only. [bloom] is a soft light at one end of a pane, and [sheen] fills the inner pane of glass that floats in a thick rim. */
    val slate: Boolean = false,
    val bloom: Color = Color.Transparent,
    val sheen: Color = Color.Transparent,
    /** What the aurora is made of. */
    val aurora: List<Int> = AuroraColors,
)

/** A heart that was given. The one colour that no cover changes, so it always reads as a like. */
val Smoke.rose: Color get() = if (dark) Color(0xFFFF8296) else Color(0xFFB4233F)

/** The smoke in a bar of liquid glass: as little as the names of the tabs can be read over. */
val Smoke.liquid: Color get() = if (dark) bar.copy(alpha = .46f) else bar.copy(alpha = .58f)

/** Makes a cover's colours safe to read on. ContrastTest holds the limits. */
fun smokeOf(hues: Hues, dark: Boolean): Smoke = (if (hues.slate) slateOf(hues.accent, dark) else roomOf(hues, dark)).let {
    // A card is smoked with the ground, so whatever moves behind it stays quiet and its words keep their contrast.
    if (dark) it.copy(pane = it.pane.compositeOver(it.ground.copy(alpha = SMOKED)), paneLow = it.paneLow.compositeOver(it.ground.copy(alpha = SMOKED))) else it
}

private const val SMOKED = .48f

private fun roomOf(hues: Hues, dark: Boolean): Smoke = if (dark) Smoke(
    dark = true,
    ground = Color(within(hues.first, .004, .0065)),
    lampA = Color(within(hues.first, .045, .066)),
    lampB = Color(within(hues.second, .022, .045)),
    ink = Color(0xFFF7F4F1), muted = Color(0xFFE0DBD8),
    edge = Color(within(hues.accent, .34, .60)), onEdge = Color(0xFF140C08),
    main = Color(0xFFFBF8F5), onMain = Color(0xFF17130F),
    pane = Color.White.copy(alpha = .12f), paneLow = Color.White.copy(alpha = .07f),
    lit = Color.White.copy(alpha = .32f), side = Color.White.copy(alpha = .09f),
    quiet = Color.White.copy(alpha = .10f), line = Color.White.copy(alpha = .14f),
    bar = Color(0xFF1E1A1E).copy(alpha = .62f),
    sheet = Color(mixed(within(hues.first, .014, .020), 0xFF1C191C.toInt(), .45)),
    glass = Color(0xFF141014).copy(alpha = .40f), aurora = auroraOf(hues),
) else Smoke(
    dark = false,
    ground = Color(within(paper(hues.first), .80, .82)),
    lampA = Color(within(paper(hues.first, .45), .66, .72)),
    lampB = Color(within(paper(hues.second, .45), .68, .74)),
    ink = Color(0xFF1D1A14), muted = Color(0xFF4A453B),
    edge = Color(within(hues.accent, .03, .115)), onEdge = Color.White,
    main = Color(0xFF1D1A14), onMain = Color(0xFFFFFDF6),
    pane = Color.White.copy(alpha = .62f), paneLow = Color.White.copy(alpha = .46f),
    lit = Color.White, side = Color.White.copy(alpha = .70f),
    quiet = Color(0xFF1D1A14).copy(alpha = .10f), line = Color(0xFF1D1A14).copy(alpha = .16f),
    bar = Color(0xFFFFFDF9).copy(alpha = .78f),
    sheet = Color(within(paper(hues.first, .75), .88, .90)),
    glass = Color(0xFFFFFDF9).copy(alpha = .56f), aurora = auroraOf(hues),
)

/** Slate has no hue of its own, so the covers are the only colour. [accent] is white, or lent by a game. */
private fun slateOf(accent: Int, dark: Boolean): Smoke {
    val own = accent == Hues.Slate.accent
    return if (dark) Smoke(
        dark = true,
        ground = Color(0xFF090A0C), lampA = Color(Hues.Slate.first), lampB = Color(Hues.Slate.second),
        ink = Color(0xFFF4F5F7), muted = Color(0xFFCDD1D8),
        edge = if (own) Color(accent) else Color(within(accent, .42, .62)), onEdge = Color(0xFF0E1013),
        main = Color(0xFFF4F5F7), onMain = Color(0xFF0E1013),
        pane = Color.White.copy(alpha = .10f), paneLow = Color.White.copy(alpha = .05f),
        lit = Color.White.copy(alpha = .32f), side = Color.White.copy(alpha = .08f),
        quiet = Color.White.copy(alpha = .10f), line = Color.White.copy(alpha = .12f),
        bar = Color(0xFF101114).copy(alpha = .66f), sheet = Color(0xFF17191D),
        glass = Color(0xFF101114).copy(alpha = .60f),
        slate = true, bloom = Color.White.copy(alpha = .11f), sheen = Color.White.copy(alpha = .07f),
    ) else Smoke(
        dark = false,
        ground = Color(0xFFE6E8EC), lampA = Color(0xFFFAFBFC), lampB = Color(0xFFD3D7DD),
        ink = Color(0xFF111316), muted = Color(0xFF474C54),
        edge = if (own) Color(0xFF111316) else Color(within(accent, .03, .115)), onEdge = Color.White,
        main = Color(0xFF111316), onMain = Color.White,
        pane = Color.White.copy(alpha = .74f), paneLow = Color.White.copy(alpha = .46f),
        // White on white needs a lower edge to read as a button.
        lit = Color.White, side = Color(0xFF111316).copy(alpha = .11f),
        quiet = Color(0xFF111316).copy(alpha = .09f), line = Color(0xFF111316).copy(alpha = .13f),
        bar = Color.White.copy(alpha = .66f), sheet = Color(0xFFF3F4F6),
        glass = Color.White.copy(alpha = .62f),
        slate = true, bloom = Color.White.copy(alpha = .80f), sheen = Color.White.copy(alpha = .30f),
    )
}

/** Daylight washes colour out. */
private fun paper(color: Int, amount: Double = .6) = mixed(color, 0xFFFFFDF6.toInt(), amount)

/** One light for the whole app, when the user has chosen it over each game's own. */
val LocalFixedLight = compositionLocalOf<Hues?> { null }

/** In Slate, each game still lends its accent to ratings and progress. */
val LocalSpark = compositionLocalOf { false }

val LocalHues = compositionLocalOf { Hues.House }
private val LocalSmoke = compositionLocalOf { smokeOf(Hues.House, dark = true) }

/** What only fades or changes colour keeps to a time. */
val EnterEasing = CubicBezierEasing(.22f, 1f, .36f, 1f)
val TouchEasing = CubicBezierEasing(.2f, 0f, 0f, 1f)

/** What moves is on a spring, so it can be caught halfway and carries on from there at the speed it had. */
object Springs {
    /** Pages, rows and pictures that change place. */
    val slide = spring(.86f, 380f, IntOffset.VisibilityThreshold)
    val travel = spring(.84f, 340f, Rect.VisibilityThreshold)
    val scroll = spring(1f, 320f, 1f)
    /** What folds open or grows. It does not go past its size, or the text below would jump. */
    val fold = spring(1f, 420f, IntSize.VisibilityThreshold)
    /** Under a finger: quick, and it gives a little when let go. */
    val touch = spring(.58f, 900f, .001f)
    /** Something small that lands or turns. */
    val settle = spring(.72f, 420f, .001f)
    /** Something larger that rises into place. */
    val rise = spring(.88f, 170f, .001f)
}

@OptIn(ExperimentalTextApi::class)
private fun hanken(weight: Int) =
    Font(R.font.hanken_grotesk, FontWeight(weight), variationSettings = FontVariation.Settings(FontVariation.weight(weight)))

private val Hanken = FontFamily(hanken(300), hanken(400), hanken(600))

private fun style(size: Int, line: Int, weight: Int, figures: Boolean = false) = TextStyle(
    fontFamily = Hanken,
    fontSize = size.sp,
    lineHeight = line.sp,
    fontWeight = FontWeight(weight),
    fontFeatureSettings = if (figures) "tnum" else null,
)

private val Anton = FontFamily(Font(R.font.anton))

/** Game titles only, in capitals. */
fun display(size: Int) = TextStyle(fontFamily = Anton, fontSize = size.sp, lineHeight = (size * 1.12f).sp)

object Backlit {
    val colors: Smoke @Composable @ReadOnlyComposable get() = LocalSmoke.current

    val screenTitle = style(28, 34, 400)
    val currentTitle = style(24, 30, 600)
    val section = style(16, 22, 600)
    val item = style(15, 20, 600)
    val body = style(15, 24, 400)
    val writing = style(18, 28, 400)
    val secondary = style(14, 20, 400, figures = true)
    val meta = style(13, 18, 400, figures = true)
    val nav = style(14, 20, 600)

    /** Large numerals, always light. */
    fun numeral(size: Int) = style(size, size, 300, figures = true)
}

@Composable
fun BacklitTheme(choice: ThemeChoice = ThemeChoice.DARK, light: Hues? = null, spark: Boolean = false, content: @Composable () -> Unit) {
    val dark = when (choice) {
        ThemeChoice.DARK -> true
        ThemeChoice.LIGHT -> false
        ThemeChoice.PHONE -> isSystemInDarkTheme()
    }
    CompositionLocalProvider(LocalFixedLight provides light, LocalSpark provides (spark && light?.slate == true)) { Lit(light ?: LocalHues.current, dark, content = content) }
}

/** Lights everything inside with one game's colours. */
@Composable
fun GameLight(hues: Hues, aurora: Hues? = null, content: @Composable () -> Unit) = Lit(hues, Backlit.colors.dark, aurora, content)

/** Controls that lie on a picture are smoked glass with white ink, in either theme. */
@Composable
fun OnArt(content: @Composable () -> Unit) = Lit(LocalHues.current, true, content = content)

/** What a pane of glass on a picture holds. In Slate the pane itself turns white in the light theme. */
@Composable
fun OnPane(content: @Composable () -> Unit) = if (Backlit.colors.slate) content() else OnArt(content)

@Composable
private fun Lit(hues: Hues, dark: Boolean, aurora: Hues? = null, content: @Composable () -> Unit) {
    val c = remember(hues, dark, aurora) { smokeOf(hues, dark).let { if (aurora != null) it.copy(aurora = auroraOf(aurora)) else it } }
    val base = if (dark) darkColorScheme() else lightColorScheme()
    val raised = c.quiet.compositeOver(c.sheet)
    val scheme = base.copy(
        primary = c.main, onPrimary = c.onMain,
        primaryContainer = raised, onPrimaryContainer = c.ink,
        secondary = c.ink, onSecondary = c.ground,
        secondaryContainer = raised, onSecondaryContainer = c.ink,
        tertiary = c.ink, onTertiary = c.ground,
        background = c.ground, onBackground = c.ink,
        surface = c.sheet, onSurface = c.ink,
        surfaceVariant = raised, onSurfaceVariant = c.muted,
        surfaceTint = Color.Transparent,
        surfaceContainerLowest = c.sheet, surfaceContainerLow = c.sheet, surfaceContainer = c.sheet,
        surfaceContainerHigh = c.sheet, surfaceContainerHighest = raised,
        inverseSurface = c.ink, inverseOnSurface = c.ground, inversePrimary = c.ground,
        // Field outlines need 3 to 1 against the sheet.
        outline = c.muted.copy(alpha = .75f), outlineVariant = c.line,
    )
    CompositionLocalProvider(LocalHues provides hues, LocalSmoke provides c) {
        MaterialTheme(colorScheme = scheme, typography = type, shapes = Shapes(extraSmall = RoundedCornerShape(16.dp))) {
            CompositionLocalProvider(LocalContentColor provides c.ink, content = content)
        }
    }
}

private val type = Typography(
    headlineMedium = Backlit.screenTitle, headlineSmall = Backlit.currentTitle,
    titleLarge = Backlit.currentTitle, titleMedium = Backlit.section, titleSmall = Backlit.item,
    bodyLarge = Backlit.body, bodyMedium = Backlit.secondary, bodySmall = Backlit.meta,
    labelLarge = Backlit.item, labelMedium = Backlit.nav, labelSmall = Backlit.meta,
)
