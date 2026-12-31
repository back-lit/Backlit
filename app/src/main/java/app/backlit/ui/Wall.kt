package app.backlit.ui

import androidx.compose.ui.draw.drawWithContent
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.CompositingStrategy
import androidx.compose.ui.graphics.BlendMode
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.absoluteOffset
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.requiredSize
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.animation.core.withInfiniteAnimationFrameNanos
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.clipToBounds
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.TransformOrigin
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.semantics.clearAndSetSemantics
import androidx.compose.ui.unit.dp
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.compose.LocalLifecycleOwner
import androidx.lifecycle.repeatOnLifecycle
import app.backlit.data.MadeArt
import kotlin.math.ceil

/** A game on the wall. Where Steam keeps a cover under a name of its own, [folder] says which. */
internal class WallGame(val title: String, val app: Int, private val folder: String = "", private val file: String = "library_600x900") {
    val pictures: List<Any> get() = listOf("https://shared.akamai.steamstatic.com/store_item_assets/steam/apps/$app/${if (folder.isEmpty()) "" else "$folder/"}$file.jpg", MadeArt(title, null))
}

/** Known games and lesser known ones from all over the world, taking turns. Six of them make a column on a phone. */
internal val wallGames = listOf(
    WallGame("Elden Ring", 1245620),
    WallGame("Umineko When They Cry", 406550),
    WallGame("Hades", 1145360),
    WallGame("Detention", 555220),
    WallGame("The Witcher 3", 292030, "dd1c19c4e41b120ddfa35734cc31f79254c25082", "library_capsule"),
    WallGame("Raji", 730390, "35272c15d9854dae68f59a60168010c570b9d8b6"),

    WallGame("Eastward", 977880),
    WallGame("Balatro", 2379780),
    WallGame("Venba", 1491670),
    WallGame("Sekiro", 814380),
    WallGame("Kentucky Route Zero", 231200),
    WallGame("Stardew Valley", 413150),

    WallGame("Hollow Knight: Silksong", 1030300, "5a63944159e3d0bf21246b87faaaf87bed08ce36", "library_capsule"),
    WallGame("Sanabi", 1562700),
    WallGame("Portal 2", 620),
    WallGame("Machinarium", 40700),
    WallGame("Disco Elysium", 632470),
    WallGame("Nine Sols", 1809540),

    WallGame("A Space for the Unbound", 1201270),
    WallGame("Celeste", 504230),
    WallGame("Blasphemous", 774361),
    WallGame("Clair Obscur: Expedition 33", 1903340, "8b21381a43ac5a535a838f723815f8fe14ceaf7c"),
    WallGame("Aurion", 368080, "0618badbe24259d341ef0fe78a3e9e528bcb281f"),
    WallGame("Hollow Knight", 367520, "1eebc7e077ee345f126df35cd99c124273c4e4e3", "library_capsule"),

    WallGame("Outer Wilds", 753640),
    WallGame("Pathologic 2", 505230),
    WallGame("Loop Hero", 1282730),
    WallGame("Dandara", 612390),
    WallGame("Unsighted", 1062110),
    WallGame("Citizen Sleeper", 1578650),

    WallGame("Persona 5 Royal", 1687950),
    WallGame("Gris", 683320),
    WallGame("Baldur's Gate 3", 1086940),
    WallGame("Tchia", 1496590),
    WallGame("Black Myth: Wukong", 2358720),
    WallGame("Chants of Sennaar", 1931770),
)

/** How far each column moves in a second, and how far on it starts, in parts of 150 dp. No two next to each other keep step. */
private val pace = floatArrayOf(18f, 27f, 21f, 30f, 19f, 25f)
private val ahead = floatArrayOf(40f, 170f, 95f, 10f, 130f, 60f)

/** How many columns and rows a wall leaning back needs so that none of its edges is seen. One row more waits outside for its turn. */
internal fun wallSize(wide: Float, high: Float): Pair<Int, Int> {
    val plane = high / .72f
    return ceil((wide * .87f + plane * .5f) * 1.32f / 162f).toInt() to ceil((wide * .5f + plane * .87f) * 1.36f / 237f).toInt() + 1
}

/** Where a cover stands in its column after [seconds]. What leaves at the foot comes back at the top. */
internal fun wallPlace(row: Int, rows: Int, column: Int, seconds: Float): Float {
    val round = rows * 237f
    return (row * 237f + ahead[column % ahead.size] + pace[column % pace.size] * seconds) % round - 237f
}

/** Covers on a wall that leans back, each column drifting down at its own pace. It stands still for whoever turned animations off. */
@Composable
internal fun LeaningWall(modifier: Modifier) {
    var seconds by remember { mutableFloatStateOf(0f) }
    val owner = LocalLifecycleOwner.current
    LaunchedEffect(owner) {
        if (moving()) owner.lifecycle.repeatOnLifecycle(Lifecycle.State.RESUMED) {
            var last = withInfiniteAnimationFrameNanos { it }
            while (true) withInfiniteAnimationFrameNanos { now -> seconds += ((now - last) / 1e9f).coerceIn(0f, .1f); last = now }
        }
    }
    // The wall thins out over the aurora, under the clock and toward the words below it.
    BoxWithConstraints(modifier.graphicsLayer { compositingStrategy = CompositingStrategy.Offscreen }.drawWithContent {
        drawContent()
        fun left(much: Float) = Color.Black.copy(alpha = much)
        drawRect(Brush.verticalGradient(0f to left(.38f), .26f to left(.96f), .54f to left(.74f), .82f to left(.06f), 1f to left(0f)), blendMode = BlendMode.DstIn)
    }.clipToBounds().clearAndSetSemantics {}, Alignment.TopCenter) {
        // Everything is laid out as on a phone 390 dp wide, and larger on something wider.
        val unit = (maxWidth / 390.dp).coerceIn(.8f, 1.35f)
        val (columns, rows) = wallSize(maxWidth.value / unit, maxHeight.value / unit)
        val density = LocalDensity.current.density
        fun at(part: Float) = (part * unit).dp
        val high = (rows - 1) * 237f
        val wide = columns * 162f
        Box(
            Modifier.requiredSize(at(wide), at(high)).graphicsLayer {
                transformOrigin = TransformOrigin(.5f, .5f)
                rotationX = 44f
                rotationZ = -30f
                cameraDistance = 760f * unit * density / 72f
            },
        ) {
            repeat(columns) { column ->
                repeat(rows) { row ->
                    val game = wallGames[(column * 6 + row) % wallGames.size]
                    Picture(
                        rememberShowing(remember(game) { game.pictures }),
                        Modifier.absoluteOffset(x = at(column * 162f)).size(at(150f), at(225f))
                            .graphicsLayer { translationY = at(wallPlace(row, rows, column, seconds)).toPx() }
                            .clip(RoundedCornerShape(16.dp)).background(Backlit.colors.sheet),
                        450,
                    )
                }
            }
        }
    }
}
