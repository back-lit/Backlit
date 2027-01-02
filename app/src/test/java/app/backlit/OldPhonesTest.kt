package app.backlit

import android.graphics.Bitmap
import android.net.Uri
import android.os.Bundle
import androidx.compose.ui.test.hasClickAction
import androidx.compose.ui.test.hasContentDescription
import androidx.compose.ui.test.hasSetTextAction
import androidx.compose.ui.test.hasText
import androidx.compose.ui.test.onFirst
import androidx.compose.ui.test.onNodeWithContentDescription
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performScrollTo
import androidx.compose.ui.test.performTextInput
import androidx.compose.ui.test.performTextReplacement
import java.io.File
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Test
import org.robolectric.Robolectric
import org.robolectric.annotation.Config

/** Android 8 and 11, where some things are done in another way. */
@Config(sdk = [26, 30])
class OldPhonesTest : Renders(Look.DARK) {
    /** Android gives an app its own permissions by itself. Here nobody does. */
    @Before fun own() = org.robolectric.Shadows.shadowOf(app as android.app.Application).grantPermissions("${app.packageName}.DYNAMIC_RECEIVER_NOT_EXPORTED_PERMISSION")

    @Test fun `every tab opens, and an evening is logged`() = open {
        ui.atHome()
        for (tab in listOf("Profile", "Library")) { ui.onNodeWithContentDescription(tab).performClick(); ui.waitForIdle() }
        waitFor("Find in your library")
        val before = meanwhile { app.library.all() }.sumOf { it.minutes }
        ui.onAllNodes(hasText("Log") and hasClickAction()).onFirst().press(ui); waitFor("Where did you leave off?")
        ui.onNode(hasText("Save") and hasClickAction()).press(ui); waitFor("Session logged")
        assertTrue(meanwhile { app.library.all() }.sumOf { it.minutes } > before)
        ui.cover("Celeste").performClick(); waitFor("More options"); shoot("old-game-${android.os.Build.VERSION.SDK_INT}")
    }

    @Test fun `pictures are read, jobs are set and updates are looked at`() {
        val picture = File(app.cacheDir, "one.png"); picture.outputStream().use { Bitmap.createBitmap(2400, 1200, Bitmap.Config.ARGB_8888).compress(Bitmap.CompressFormat.PNG, 100, it) }
        val kept = meanwhile { app.covers.import(Uri.fromFile(picture)) }; assertNotNull(kept); assertTrue(app.covers.has(kept!!))
        TimeJob.now(app); TimeJob.schedule(app, true); TimeJob.schedule(app, false)
        app.phone.allowed(); assertTrue(app.phone.links())
        assertFalse("It is no app", Installer(app).fits(picture)); assertFalse(Installer(app).quiet)
    }
}

/** What Android does to an app when it needs the room, and what a phone without room does. */
class HardTimesTest : Renders(Look.DARK) {
    @Test fun `what was being written is there after Android has ended the app`() {
        open { ui.waitForIdle() }
        val kept = Bundle()
        Robolectric.buildActivity(MainActivity::class.java).setup().use { first ->
            ui.toLibrary(); ui.cover("Celeste").performClick(); waitFor("More options"); ui.rescore(); waitFor("A tenth higher")
            ui.onNode(hasContentDescription("Review") and hasSetTextAction()).performScrollTo().performTextReplacement("Look up."); ui.waitForIdle()
            first.pause().stop().saveInstanceState(kept)
        }
        // Another activity with a memory of its own, as after the app was ended. Only the bundle is left.
        Robolectric.buildActivity(MainActivity::class.java).setup(kept).use { waitFor("Look up."); ui.onNode(hasText("Save") and hasClickAction()).performClick(); ui.waitUntil(PATIENCE) { ui.waitForIdle(); meanwhile { app.library.all() }.first { it.game.title == "Celeste" }.game.review == "Look up." } }
    }

    @Test fun `a full phone says so and the app goes on`() = open {
        ui.atHome(); ui.toLibrary()
        val db = app.database.openHelper.writableDatabase; fun number(what: String) = db.query("PRAGMA $what").use { it.moveToFirst(); it.getLong(0) }
        val size = number("page_count"); number("max_page_count = $size")
        val before = meanwhile { app.library.all() }.sumOf { it.minutes }
        ui.onAllNodes(hasText("Log") and hasClickAction()).onFirst().press(ui); waitFor("Where did you leave off?")
        ui.onNode(hasText("Where did you leave off?", substring = true) and hasSetTextAction()).performScrollTo().performTextInput("The long way around the lake. ".repeat(4_000))
        ui.onNode(hasText("Save") and hasClickAction()).press(ui); waitFor("full")
        assertEquals("Nothing by halves", before, meanwhile { app.library.all() }.sumOf { it.minutes })
        number("max_page_count = 1000000")
        ui.onNodeWithContentDescription("Profile").performClick(); ui.waitForIdle(); waitFor("Statistics")
    }
}
