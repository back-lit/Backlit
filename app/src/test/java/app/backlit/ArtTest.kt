package app.backlit

import android.graphics.Bitmap
import android.graphics.Canvas
import android.graphics.Color
import android.graphics.Paint
import androidx.test.core.app.ApplicationProvider
import androidx.test.ext.junit.runners.AndroidJUnit4
import app.backlit.data.Game
import app.backlit.data.GameEntry
import app.backlit.data.Hues
import app.backlit.data.MadeArt
import app.backlit.data.PhoneGame
import app.backlit.data.PlayState
import app.backlit.data.Playthrough
import app.backlit.data.PlaythroughWithSessions
import app.backlit.data.RawgGame
import app.backlit.data.Session
import app.backlit.data.Source
import app.backlit.data.YearReview
import app.backlit.data.blue
import app.backlit.data.carriesTitle
import app.backlit.data.huesOf
import app.backlit.data.red
import app.backlit.data.within
import coil3.SingletonImageLoader
import coil3.request.ImageRequest
import coil3.request.SuccessResult
import coil3.request.allowHardware
import coil3.toBitmap
import kotlinx.coroutines.runBlocking
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotEquals
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.annotation.GraphicsMode
import java.time.LocalDate

@RunWith(AndroidJUnit4::class)
@GraphicsMode(GraphicsMode.Mode.NATIVE)
class ArtTest {
    private val app = ApplicationProvider.getApplicationContext<TestApp>()
    private fun flat(color: Int, side: Int = 64) = Bitmap.createBitmap(side, side, Bitmap.Config.ARGB_8888).apply { eraseColor(color) }
    private suspend fun render(model: Any): Bitmap? =
        (SingletonImageLoader.get(app).execute(ImageRequest.Builder(app).data(model).allowHardware(false).build()) as? SuccessResult)?.image?.toBitmap()

    @Test fun `box art comes first and wide art fills the large areas`() {
        val steam = app.covers.art(Game(title = "Portal", steamAppId = 400, coverUrl = "https://cdn.cloudflare.steamstatic.com/steam/apps/400/library_600x900.jpg", wideUrl = "https://media.rawg.io/a.jpg"))
        assertTrue(carriesTitle(steam.covers.first()))
        assertTrue(steam.scenes.first().toString().endsWith("/400/library_hero.jpg"))
        assertEquals("https://media.rawg.io/a.jpg", steam.scenes[1])
        assertTrue(steam.covers.last() is MadeArt && steam.scenes.last() is MadeArt)
        assertEquals(listOf("library_600x900_2x.jpg", "library_600x900.jpg", "library_hero.jpg"), steam.boxes.take(3).map { it.toString().substringAfterLast("/") })
        // A wide picture is no box, so the large areas stay as they were.
        with(app.covers.art(Game(title = "Portal", coverUrl = "https://media.rawg.io/a.jpg"))) { assertEquals(scenes.distinct(), boxes) }
    }

    @Test fun `a chosen photo wins everywhere, and captioned phone screenshots are never shown sharp`() {
        val photo = app.covers.art(Game(title = "Portal", steamAppId = 400, coverFile = "me.jpg", screenshots = "https://a/1.jpg"))
        assertEquals(app.covers.file("me.jpg"), photo.covers.first())
        assertEquals(app.covers.file("me.jpg"), photo.scenes.first())
        val mobile = app.covers.art(Game(title = "Threes", iconFile = "i.png", screenshots = "https://a/1.jpg", aboutSource = Source.APPLE))
        assertEquals(listOf(MadeArt("Threes", app.covers.file("i.png"), "https://a/1.jpg", MadeArt.Use.SCENE)), mobile.scenes)
    }

    @Test fun `an icon stands sharp in front of its own colours`() = runBlocking {
        val made = render(MadeArt("Threes", flat(Color.RED)))!!
        assertEquals(2f / 3f, made.width / made.height.toFloat(), .01f)
        val icon = made.getPixel(made.width / 2, (made.height * .42f).toInt())
        assertTrue(Integer.toHexString(icon), red(icon) > 240 && blue(icon) < 20)
        val field = made.getPixel(12, made.height - 12)
        assertTrue(Integer.toHexString(field), red(field) in 40..230 && blue(field) < 60)
    }

    @Test fun `with no picture at all each title has its own colours`() = runBlocking {
        val one = render(MadeArt("Braid", null))!!
        assertNotEquals(one.getPixel(4, 4), render(MadeArt("Fez", null))!!.getPixel(4, 4))
        assertEquals(one.getPixel(4, 4), render(MadeArt("Braid", null))!!.getPixel(4, 4))
        assertNotNull(render(MadeArt("", null)))
        assertNotNull(render(MadeArt("Lost", app.covers.file("missing.png"), "file:///missing.jpg")))
    }

    @Test fun `icons come back out of the flat tiles of version 1_2`() {
        val tile = Bitmap.createBitmap(600, 800, Bitmap.Config.ARGB_8888).apply { eraseColor(Color.rgb(30, 40, 50)) }
        Canvas(tile).drawRect(130f, 230f, 470f, 570f, Paint().apply { color = Color.RED })
        app.covers.file("tile.jpg").apply { parentFile!!.mkdirs() }.outputStream().use { tile.compress(Bitmap.CompressFormat.JPEG, 90, it) }
        val icon = app.covers.iconInTile("tile.jpg")!!
        assertEquals(340, icon.width)
        assertTrue(red(icon.getPixel(170, 170)) > 240)
        // A photo that happens to have the same size is left alone.
        Canvas(tile).drawRect(0f, 0f, 600f, 150f, Paint().apply { color = Color.WHITE })
        app.covers.file("photo.jpg").outputStream().use { tile.compress(Bitmap.CompressFormat.JPEG, 90, it) }
        assertNull(app.covers.iconInTile("photo.jpg"))
        assertNull(app.covers.iconInTile(app.cover("hades")))
    }

    @Test fun `a phone game keeps its icon through details, a chosen cover, undo and a backup`() = runBlocking {
        val library = app.library
        val icon = app.covers.saveIcon(flat(Color.GREEN))
        library.addFromPhone(listOf(PhoneGame("p", "Threes", 30, 0, icon)))
        val id = library.all().single().game.id
        assertEquals(icon, library.entry(id)!!.game.iconFile)
        library.fillDetails(id, listOf(RawgGame(9, "threes", "Threes", image = "https://media.rawg.io/a.jpg")))
        assertNull("The icon is the cover, not RAWG's wide art", library.entry(id)!!.game.coverUrl)
        assertEquals("https://media.rawg.io/a.jpg", library.entry(id)!!.game.wideUrl)

        val undo = library.setCover(id, "https://cdn2.steamgriddb.com/grid/a.png", null)
        assertEquals("https://cdn2.steamgriddb.com/grid/a.png", library.entry(id)!!.game.coverUrl)
        assertEquals(icon, library.entry(id)!!.game.iconFile)
        undo()
        assertNull(library.entry(id)!!.game.coverUrl)

        val saved = app.backup.write()
        app.covers.file(icon).delete()
        app.backup.read(saved)
        val back = library.all().single().game.iconFile!!
        assertNotEquals(icon, back)
        assertTrue(app.covers.file(back).length() > 0)
    }

    @Test fun `the light comes from the cover`() {
        val teal = Color.rgb(20, 120, 130); val orange = Color.rgb(250, 150, 60)
        val hues = huesOf(IntArray(1600) { if (it % 6 == 0) orange else teal })
        assertTrue(blue(hues.first) > red(hues.first))
        assertTrue("The accent stands out from the room", red(hues.accent) > blue(hues.accent))
        val night = huesOf(IntArray(1600) { if (it % 3 == 0) orange else Color.rgb(24, 43, 60) })
        assertTrue("A wide dark sky sets the room", blue(night.first) > red(night.first))
        assertTrue("The small bright part is the accent", red(night.accent) > blue(night.accent))
        assertEquals(Hues.Plain, huesOf(IntArray(1600) { Color.rgb(it % 256, it % 256, it % 256) }))
        assertEquals(Hues.Plain, huesOf(IntArray(0)))
        assertEquals(Color.WHITE, within(Color.BLACK, 1.0, 1.0))
        assertEquals(teal, within(teal, 0.0, 1.0))
    }

    @Test fun `a year is counted by month and by day`() {
        fun on(month: Int, day: Int) = LocalDate.of(2025, month, day).toEpochDay()
        fun entry(id: Long, score: Int?, vararg sessions: Session) =
            GameEntry(Game(id, "Game $id", tenths = score), listOf(PlaythroughWithSessions(Playthrough(id, id, "PC", PlayState.IN_PROGRESS), sessions.toList())))
        val year = YearReview(listOf(
            entry(1, 18, Session(1, 1, on(1, 5), 60), Session(2, 1, on(11, 5), 90)),
            entry(2, null, Session(3, 2, on(11, 5), 200), Session(4, 2, LocalDate.of(2024, 11, 5).toEpochDay(), 999)),
        ), 2025)
        assertEquals(listOf(60, 0, 0, 0, 0, 0, 0, 0, 0, 0, 290, 0), year.months)
        assertEquals(2, year.daysPlayed)
        assertEquals("Every finish has a month", year.finishes, year.finishedIn.sum())
        assertEquals(2L, year.mostPlayed!!.game.id)
        assertEquals(listOf(1L, 2L), year.top.map { it.game.id })
    }
}
