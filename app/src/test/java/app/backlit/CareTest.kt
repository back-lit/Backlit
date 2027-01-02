package app.backlit

import android.content.ContentProvider
import android.content.ContentValues
import android.database.Cursor
import android.database.MatrixCursor
import android.net.Uri
import android.os.Bundle
import android.os.ParcelFileDescriptor
import android.provider.DocumentsContract
import androidx.test.core.app.ApplicationProvider
import androidx.test.ext.junit.runners.AndroidJUnit4
import app.backlit.data.Game
import app.backlit.data.PlayState
import app.backlit.data.Shelf
import app.backlit.data.SteamGame
import app.backlit.data.YearReview
import app.backlit.data.outdated
import app.backlit.ui.toSort
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.launch
import kotlinx.coroutines.runBlocking
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.Robolectric
import java.io.File
import java.io.FileNotFoundException
import java.nio.file.Files
import java.time.LocalDate

/**
 * A folder as Android's file picker would hand it over. It speaks the documents protocol directly, because
 * Robolectric calls a form of query that DocumentsProvider itself refuses.
 */
class FolderProvider : ContentProvider() {
    companion object { var folder: File? = null }

    private fun file(uri: Uri) = File(folder ?: throw FileNotFoundException(), DocumentsContract.getDocumentId(uri))
    override fun onCreate() = true
    override fun query(uri: Uri, projection: Array<String>?, where: String?, args: Array<String>?, order: String?): Cursor =
        MatrixCursor(projection!!).apply { (folder ?: throw IllegalArgumentException("Gone")).list()!!.forEach { addRow(arrayOf(it, it)) } }
    override fun openFile(uri: Uri, mode: String): ParcelFileDescriptor = ParcelFileDescriptor.open(file(uri), ParcelFileDescriptor.parseMode(mode))
    override fun call(method: String, arg: String?, extras: Bundle?): Bundle {
        @Suppress("DEPRECATION") val uri = extras!!.getParcelable<Uri>("uri")!!
        if (method == "android:deleteDocument") file(uri).delete()
        val name = extras.getString("_display_name") ?: return Bundle()
        File(folder!!, name).createNewFile()
        return Bundle().apply { putParcelable("uri", DocumentsContract.buildDocumentUriUsingTree(uri, name)) }
    }
    override fun getType(uri: Uri) = "application/json"
    override fun insert(uri: Uri, values: ContentValues?) = null
    override fun delete(uri: Uri, where: String?, args: Array<String>?) = 0
    override fun update(uri: Uri, values: ContentValues?, where: String?, args: Array<String>?) = 0
}

/** Backups, details, lists and year figures. */
@RunWith(AndroidJUnit4::class)
class CareTest {
    private val app = ApplicationProvider.getApplicationContext<TestApp>()
    private val library = app.library

    @Test fun `only our own oldest copies are removed`() {
        val ours = (1..7).map { "backlit-auto-2026-01-0$it.json" }
        assertEquals(listOf(ours[1], ours[0]), outdated(ours + "backlit-2020-01-01.json" + "holiday.jpg" + "backlit-auto-notes.json"))
    }

    @Test fun `a weekly backup is written, restores everything, and says when it fails`() = runBlocking {
        Robolectric.setupContentProvider(FolderProvider::class.java, "test.folder")
        val folder = Files.createTempDirectory("backups").toFile()
        FolderProvider.folder = folder
        File(folder, "holiday.jpg").writeText("mine")
        (1..6).forEach { File(folder, "backlit-auto-2020-01-0$it.json").writeText("old") }
        app.settings.setBackupFolder(DocumentsContract.buildTreeDocumentUri("test.folder", "root").toString())

        app.autoBackup.runIfDue()
        assertEquals("An empty library must not push out real copies", 7, folder.list()!!.size)

        library.replaceAll(app.sampleLibrary())
        library.all().first().game.let { library.setLists(it.id, listOf("Cozy")) }
        val before = library.all()
        app.autoBackup.runIfDue()
        val today = File(folder, "backlit-auto-${LocalDate.now()}.json")
        assertTrue(today.exists())
        assertTrue(File(folder, "holiday.jpg").exists())
        assertEquals(5, folder.list()!!.count { it.startsWith("backlit-auto") })
        val saved = app.settings.values.first()
        assertTrue(saved.backedUpAt > 0 && !saved.backupFailed)

        library.deleteAll()
        assertEquals(6, app.backup.read(today.readText()))
        fun shape(all: List<app.backlit.data.GameEntry>) = all.map { it.game.copy(coverFile = null) to it.playthroughs }.toSet()
        assertEquals(shape(before), shape(library.all()))

        val text = today.lastModified()
        app.autoBackup.runIfDue()
        assertEquals("Not due again for a week", text, today.lastModified())

        FolderProvider.folder = null
        app.autoBackup.run()
        with(app.settings.values.first()) { assertTrue(backupFailed); assertEquals(saved.backedUpAt, backedUpAt) }
        app.settings.setBackupFolder("")
    }

    @Test fun `a picture or a file that another app will not hand over is no reason to close`() = runBlocking {
        val app = ApplicationProvider.getApplicationContext<TestApp>()
        for (e in listOf<Exception>(SecurityException("Not yours"), IllegalStateException("Odd"), FileNotFoundException("Gone"), NullPointerException())) {
            val at = Uri.parse("content://elsewhere/${e.javaClass.simpleName}"); org.robolectric.Shadows.shadowOf(app.contentResolver).registerInputStreamSupplier(at) { throw e }
            assertNull(app.covers.import(at)); assertNull(app.covers.importPhoto(at))
        }
    }

    @Test fun `a phone without room is told, and any other mistake still shows`() {
        var told = 0; val loud = mutableListOf<Throwable>()
        fun fails(e: Throwable) = runBlocking { kotlinx.coroutines.CoroutineScope(kotlinx.coroutines.SupervisorJob() + kotlinx.coroutines.Dispatchers.Default + careful { told++ }).launch { throw e }.join() }
        fails(java.io.IOException("No space left on device")); fails(android.database.sqlite.SQLiteFullException("database or disk is full")); assertEquals(2, told)
        val before = Thread.getDefaultUncaughtExceptionHandler(); Thread.setDefaultUncaughtExceptionHandler { _, e -> synchronized(loud) { loud += e } }
        try { fails(IllegalStateException("A mistake")); for (i in 0..100) if (loud.isEmpty()) Thread.sleep(10) } finally { Thread.setDefaultUncaughtExceptionHandler(before) }
        assertEquals(2, told); assertTrue(generateSequence(loud.single()) { it.cause }.any { it.message == "A mistake" })
    }

    @Test fun `details fill gaps for the exact title only, and are asked for once`() = runBlocking {
        val server = FakeRawg(body = """{"results":[{"id":1,"slug":"p2","name":"Portal 2","released":"2011-04-18","playtime":11},
            {"id":2,"slug":"portal","name":"Portal","released":"2007-10-09","playtime":4,"genres":[{"name":"Puzzle"}]}]}""")
        app.rawgUrl = server.url
        app.settings.setRawgKey("k")
        library.addFromSteam(listOf(SteamGame(400, "Portal", 60, 0, 1_600_000_000), SteamGame(5, "Something Else", 60, 0, 1_600_000_000)))
        app.sync.details()
        val (portal, other) = library.all().map { it.game }.sortedBy { it.title }
        assertEquals(listOf(2007, "Puzzle", 4, 2L), listOf(portal.year, portal.genres, portal.typicalHours, portal.rawgId))
        assertTrue("Steam's cover stays", portal.coverUrl!!.contains("400"))
        assertNull(other.year)
        assertTrue(other.detailsTried)
        server.asked = ""
        app.sync.details()
        assertEquals("", server.asked)
        app.settings.setRawgKey("")
        server.stop()
    }

    @Test fun `details stop at a problem and are tried again later`() = runBlocking {
        val server = FakeRawg(status = 500)
        app.rawgUrl = server.url
        app.settings.setRawgKey("k")
        library.addFromSteam(listOf(SteamGame(400, "Portal", 60, 0, 1_600_000_000)))
        app.sync.details()
        assertFalse(library.all().single().game.detailsTried)
        app.settings.setRawgKey("")
        server.stop()
    }

    @Test fun `lists drop blanks, repeats and the separator`() = runBlocking {
        val id = library.add(Game(title = "Tunic", shelf = Shelf.BACKLOG), "", 0)
        library.setLists(id, listOf("cozy", " Co-op ", "", "Cozy", "a|b"))
        assertEquals(listOf("a b", "Co-op", "cozy"), library.entry(id)!!.game.listNames)
    }

    @Test fun `sorting takes only imported games with hours, and undo restores them`() = runBlocking {
        library.addFromSteam(listOf(SteamGame(1, "Portal", 60, 0, 1_600_000_000), SteamGame(2, "Fez", 0, 0, 0)))
        library.add(Game(title = "Tunic", shelf = Shelf.BACKLOG), "PC", 0)
        val portal = toSort(library.all()).single()
        val undo = library.sort(portal.game.id, Shelf.DROPPED, null, 9)
        with(library.entry(portal.game.id)!!) {
            assertEquals(Shelf.DROPPED, game.shelf)
            assertEquals(9, game.tenths)
            assertNull(playthroughs.single().playthrough.endedOn)
            assertEquals(60, minutes)
        }
        undo()
        assertEquals(portal, library.entry(portal.game.id))
        library.sort(portal.game.id, Shelf.BACKLOG, null, null)
        assertTrue(toSort(library.all()).isEmpty())
        assertEquals(portal.playthroughs, library.entry(portal.game.id)!!.playthroughs)
        library.sort(portal.game.id, Shelf.PLAYING, null, null)
        assertEquals(Shelf.PLAYING, library.entry(portal.game.id)!!.game.shelf)
        assertEquals(60, library.entry(portal.game.id)!!.minutes)
        assertEquals(1, library.entry(portal.game.id)!!.playthroughs.size)
    }

    @Test fun `a year counts what has a date in it`() = runBlocking {
        val inYear = LocalDate.of(2024, 12, 31).toEpochDay()
        val id = library.add(Game(title = "Portal", shelf = Shelf.PLAYING), "PC", 600)
        library.logSession(id, inYear, 60, "")
        library.logSession(id, inYear + 1, 30, "")
        library.endCurrent(id, PlayState.FINISHED, inYear)
        library.rate(id, 90)
        library.add(Game(title = "No dates", shelf = Shelf.FINISHED), "PC", 500)
        val y2024 = YearReview(library.all(), 2024)
        assertEquals(listOf(1, 60, 1, 1), listOf(y2024.finishes, y2024.minutes, y2024.played.size, y2024.best.size))
        val y2025 = YearReview(library.all(), 2025)
        assertEquals(listOf(0, 30, 1), listOf(y2025.finishes, y2025.minutes, y2025.played.size))
        assertTrue(YearReview.years(library.all()).containsAll(listOf(2024, 2025, LocalDate.now().year)))
    }
}
