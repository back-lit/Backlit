package app.backlit.ui

import app.backlit.tr
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.selection.selectable
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.material3.Icon
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.SolidColor
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.graphics.vector.addPathNodes
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.clearAndSetSemantics
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.unit.dp
import app.backlit.BacklitViewModel
import app.backlit.social.Person
import app.backlit.social.SocialState

/** What a layer of a picture is drawn with: the light ink, half of it, or the ground showing through. */
private enum class Ink { FULL, HALF, CUT }

/**
 * A profile picture that comes with the app. Its [id] is what is kept and shared, so it never changes, and one that a
 * version of the app does not know is left out in favour of the next best thing.
 */
class FacePicture internal constructor(val id: String, val label: String, ground: Long, layers: List<Pair<String, Enum<*>>>) {
    val ground = Color(ground)
    val image: ImageVector = ImageVector.Builder("face-$id", 24.dp, 24.dp, 24f, 24f).apply {
        layers.forEach { (path, ink) -> addPath(addPathNodes(path), fill = SolidColor(when (ink) { Ink.FULL -> LIGHT; Ink.HALF -> LIGHT.copy(alpha = .55f); else -> this@FacePicture.ground })) }
    }.build()

    private companion object { val LIGHT = Color(0xFFF7F1E6) }
}

object Faces {
    private const val RUST = 0xFF8A4B32
    private const val PLUM = 0xFF5E3F66
    private const val TEAL = 0xFF2C5F63
    private const val NAVY = 0xFF324C7A
    private const val MOSS = 0xFF44633F
    private const val WINE = 0xFF7D3444
    private const val OCHRE = 0xFF7D5F22
    private const val SLATE = 0xFF4A5468

    private fun dot(x: Double, y: Double, r: Double) = "M${x - r} ${y}a$r $r 0 1 0 ${2 * r} 0a$r $r 0 1 0 ${-2 * r} 0z"
    private fun full(path: String) = path to Ink.FULL
    private fun half(path: String) = path to Ink.HALF
    private fun cut(path: String) = path to Ink.CUT

    val all = listOf(
        FacePicture("controller", tr("Controller"), NAVY, listOf(full(tr("M8 6.500h8a5 5 0 0 1 4.900 6l-.8 4a2.300 2.300 0 0 1-4.100.9L14.500 15.500h-5L8 17.400a2.300 2.300 0 0 1-4.100-.9l-.8-4A5 5 0 0 1 8 6.500z")), cut(tr("M7.300 9.200h1.600v1.300h1.300v1.600H8.900v1.300H7.300v-1.300H6v-1.600h1.300z")), cut(dot(15.0, 12.4, 1.0)), cut(dot(16.9, 10.4, 1.0)))),
        FacePicture("joystick", tr("Joystick"), WINE, listOf(half(tr("M11 9h2v7h-2z")), full(dot(12.0, 7.0, 4.0)), full(tr("M6 15h12a2 2 0 0 1 2 2v3H4v-3a2 2 0 0 1 2-2z")))),
        FacePicture("dice", tr("Dice"), TEAL, listOf(full(tr("M7 4h10a3 3 0 0 1 3 3v10a3 3 0 0 1-3 3H7a3 3 0 0 1-3-3V7a3 3 0 0 1 3-3z")), cut(dot(8.2, 8.2, 1.5)), cut(dot(15.8, 8.2, 1.5)), cut(dot(12.0, 12.0, 1.5)), cut(dot(8.2, 15.8, 1.5)), cut(dot(15.8, 15.8, 1.5)))),
        FacePicture("trophy", tr("Trophy"), OCHRE, listOf(half(tr("M7 5H3.500v2A4.500 4.500 0 0 0 8 11.500L7.500 10A3 3 0 0 1 5 7v-.5h2zM17 5h3.500v2a4.500 4.500 0 0 1-4.500 4.500l.5-1.500A3 3 0 0 0 19 7v-.5h-2z")), full(tr("M7 3h10v6a5 5 0 0 1-10 0z")), full(tr("M11 13h2v5h-2z")), full(tr("M8 18h8v3H8z")))),
        FacePicture("sword", tr("Sword"), SLATE, listOf(full(tr("M12 2l2 3v10h-4V5z")), half(tr("M11 17h2v4.500h-2z")), full(tr("M7 15h10v2H7z")))),
        FacePicture("shield", tr("Shield"), NAVY, listOf(half(tr("M12 3l8 3v5c0 5-3.400 8.500-8 10z")), full(tr("M12 3v18c-4.600-1.500-8-5-8-10V6z")))),
        FacePicture("potion", tr("Potion"), PLUM, listOf(half(tr("M9.500 3h5v2h-1v4l5 8a2.700 2.700 0 0 1-2.300 4H7.800a2.700 2.700 0 0 1-2.300-4l5-8V5h-1z")), full(tr("M8.700 13h6.600l2.700 4.300a2.300 2.300 0 0 1-2 3.700H8a2.300 2.300 0 0 1-2-3.700z")), cut(dot(10.5, 17.0, 1.0)), cut(dot(13.6, 15.6, .7)))),
        FacePicture("key", tr("Key"), RUST, listOf(full(tr("M10.500 9l10 10-2.200 2.200-2-2-1.500 1.500-2-2 1.500-1.500-5.500-5.500z")), full(dot(8.0, 8.0, 5.0)), cut(dot(8.0, 8.0, 2.1)))),
        FacePicture("crown", tr("Crown"), WINE, listOf(full(tr("M3.500 7.500l4.700 4L12 4.500l3.800 7 4.700-4L18.800 17H5.200z")), half(tr("M5.200 18.200h13.600v2.300H5.200z")))),
        FacePicture("gem", tr("Gem"), TEAL, listOf(half(tr("M7 4h10l4.500 5.200h-19z")), full(tr("M2.500 9.200h19L12 21z")), cut(tr("M8.600 9.200L12 21l3.400-11.800-.6-.1L12 18 9.200 9.100z")))),
        FacePicture("star", tr("Star"), NAVY, listOf(full(tr("M12 2.500l2.900 6.100 6.700.9-4.900 4.700 1.200 6.600L12 17.500l-5.900 3.300 1.200-6.600L2.400 9.500l6.700-.9z")))),
        FacePicture("bolt", tr("Lightning"), OCHRE, listOf(full(tr("M13.500 2L5 13.500h6L9.500 22 19 9.500h-6.500z")))),
        FacePicture("fox", tr("Fox"), RUST, listOf(half(tr("M3 3.500L8.500 7h7L21 3.500l-.7 9L12 21l-8.300-8.500z")), full(tr("M3.700 12.500l5 .3L12 17l3.300-4.200 5-.3L12 21z")), full(dot(8.8, 10.6, 1.1)), full(dot(15.2, 10.6, 1.1)))),
        FacePicture("cat", tr("Cat"), SLATE, listOf(full(tr("M4 3.500L8.500 7h7L20 3.500V13a8 7.500 0 0 1-16 0z")), cut(dot(8.8, 12.0, 1.3)), cut(dot(15.2, 12.0, 1.3)), cut(tr("M10.800 15h2.400L12 16.600z")))),
        FacePicture("owl", tr("Owl"), PLUM, listOf(full(tr("M4.500 3.500L8.500 6h7l4-2.500V14a7.500 7.500 0 0 1-15 0z")), cut(dot(8.7, 11.0, 2.9)), cut(dot(15.3, 11.0, 2.9)), full(dot(8.7, 11.0, 1.2)), full(dot(15.3, 11.0, 1.2)), cut(tr("M10.700 14.500h2.600L12 17z")))),
        FacePicture("frog", tr("Frog"), MOSS, listOf(full(dot(7.0, 7.5, 3.3)), full(dot(17.0, 7.5, 3.3)), full(tr("M3 13.500C3 9.500 7 8 12 8s9 1.500 9 5.500-4 6.500-9 6.500-9-2.500-9-6.500z")), cut(dot(7.0, 7.5, 1.3)), cut(dot(17.0, 7.5, 1.3)), cut(tr("M7 14c3 2.600 7 2.600 10 0l.7.9c-3.300 3-8.100 3-11.400 0z")))),
        FacePicture("ghost", tr("Ghost"), PLUM, listOf(full(tr("M12 3a7 7 0 0 1 7 7v11l-2.300-2-2.300 2-2.400-2-2.400 2-2.300-2L5 21V10a7 7 0 0 1 7-7z")), cut(dot(9.5, 10.5, 1.4)), cut(dot(14.5, 10.5, 1.4)))),
        FacePicture("mushroom", tr("Mushroom"), WINE, listOf(half(tr("M9 13h6l1 6a2 2 0 0 1-2 2h-4a2 2 0 0 1-2-2z")), full(tr("M3 12.500C3 7.500 7 4 12 4s9 3.500 9 8.500c0 1-.8 1.500-1.800 1.500H4.800C3.800 14 3 13.500 3 12.500z")), cut(dot(8.0, 9.8, 1.4)), cut(dot(12.8, 7.6, 1.2)), cut(dot(16.4, 11.0, 1.4)))),
        FacePicture("leaf", tr("Leaf"), MOSS, listOf(full(tr("M20.500 3.500C10 3.500 4 8 4 15c0 2 .7 3.700 2 5 9.500 0 14.500-6 14.500-16.500z")), cut(tr("M5.300 20.700C7.500 15.500 11 11.800 15.500 9l.5.900c-4.200 2.900-7.300 6.400-9.300 11z")))),
        FacePicture("flame", tr("Flame"), RUST, listOf(half(tr("M12 2c1 4 6.500 6 6.500 12.500a6.500 6.500 0 0 1-13 0c0-3 1.500-5 3.200-6.500.3 1.500 1 2.300 2 2.500C11.500 8 11 5 12 2z")), full(tr("M12 12c.8 2 3 3 3 5.500a3 3 0 0 1-6 0C9 15 11.200 14 12 12z")))),
        FacePicture("moon", tr("Moon"), NAVY, listOf(full(tr("M13.500 3a9 9 0 1 0 7.500 12.500A8 8 0 0 1 13.500 3z")), half(dot(18.3, 6.5, 1.3)), half(dot(20.3, 10.3, .8)))),
        FacePicture("planet", tr("Planet"), TEAL, listOf(full(dot(12.0, 12.0, 5.6)), half(tr("M2 15.500c2.500 3 18.500-2 20-8 .7 4-5 8-10.500 9.500S1.500 19.500 2 15.500z")))),
        FacePicture("rocket", tr("Rocket"), SLATE, listOf(half(tr("M7 11.500l-3 4V19l4-2zM17 11.500l3 4V19l-4-2zM10 18h4l-2 4z")), full(tr("M12 2c3.500 2.500 5 6 5 10l-1 5H8l-1-5c0-4 1.500-7.500 5-10z")), cut(dot(12.0, 9.5, 1.9)))),
        FacePicture("mountain", tr("Mountain"), MOSS, listOf(half(dot(17.5, 6.0, 2.2)), half(tr("M9.500 19.500L15.500 10l6.500 9.500z")), full(tr("M2 19.500L9 7l7 12.500z")), cut(tr("M9 7l2.600 4.700-1.500-.5L9 12.600l-1.200-1.400-1.500.6z")))),
    )
    fun of(id: String?): FacePicture? = if (id.isNullOrEmpty()) null else all.find { it.id == id }
}

@Composable
internal fun FaceOf(picture: FacePicture, size: Int, modifier: Modifier = Modifier) = Box(modifier.size(size.dp).clip(CircleShape).background(picture.ground).clearAndSetSemantics {}, Alignment.Center) {
    Icon(picture.image, null, Modifier.size((size * .6f).dp), tint = Color.Unspecified)
}

/** The user's own picture, which can be changed right where it is. Without an account it is only on this phone. */
@Composable
internal fun OwnFace(me: Person?, kept: String, size: Int, change: () -> Unit) = Box(
    Modifier.size(size.dp).clip(CircleShape).clickable(role = Role.Button, onClick = change).semantics { contentDescription = tr("Change your picture") },
) {
    val picture = Faces.of(kept)
    if (me != null) Face(me, size)
    else if (picture != null) FaceOf(picture, size)
    else Box(Modifier.matchParentSize().background(Color(0xFF4A5468)), Alignment.Center) { Icon(Icons.Person, null, Modifier.size((size * .5f).dp), tint = Color(0xFFF7F1E6)) }
}

@Composable
internal fun FacePicker(model: BacklitViewModel, people: SocialState, kept: String, leave: () -> Unit) {
    val me = people.me
    val now = if (me != null) me.icon.orEmpty() else kept
    val c = Backlit.colors
    if (me != null) LaunchedEffect(Unit) { model.social.refresh() }
    val pick = { id: String -> model.social.setFace(id); leave() }
    @Composable fun choice(id: String, label: String, face: @Composable () -> Unit) = Box(
        Modifier.size(60.dp).clip(CircleShape).selectable(id == now, role = Role.RadioButton) { pick(id) }.then(if (id == now) Modifier.border(2.dp, c.ink, CircleShape) else Modifier).semantics { contentDescription = label },
        Alignment.Center,
    ) { face() }
    Column(Modifier.fillMaxWidth()) {
        SectionTitle(tr("Your picture"))
        Muted(if (me != null) tr("Shown on Backlit only. The first one follows your Bluesky picture") else tr("Only on this phone until you sign in"), Modifier.padding(top = 4.dp, bottom = 16.dp))
        FlowRow(Modifier.fillMaxWidth(), Arrangement.spacedBy(8.dp, Alignment.CenterHorizontally), Arrangement.spacedBy(8.dp), maxItemsInEachRow = 5) {
            choice("", if (me == null) tr("No picture") else if (me.avatar != null) tr("Your Bluesky picture") else tr("Your initial")) { if (me != null) Face(me.copy(icon = null), 50) else Box(Modifier.size(50.dp).clip(CircleShape).background(Color(0xFF4A5468)), Alignment.Center) { Icon(Icons.Person, null, tint = Color(0xFFF7F1E6)) } }
            Faces.all.forEach { picture -> choice(picture.id, picture.label) { FaceOf(picture, 50) } }
        }
    }
}
