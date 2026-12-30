package app.backlit

import android.app.job.JobScheduler
import android.content.Intent
import android.content.pm.PackageInstaller
import androidx.compose.ui.test.*
import app.backlit.Updater.Companion.newerThan
import app.backlit.data.Preferences
import app.backlit.ui.Notice
import app.backlit.ui.noticeFor
import java.io.File
import java.net.InetAddress
import java.net.ServerSocket
import java.security.MessageDigest
import kotlin.concurrent.thread
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.launch
import org.junit.After
import org.junit.Assert.*
import org.junit.Test
import org.robolectric.Shadows.shadowOf

class UpdatesTest : Renders(Look.DARK) {
    /** GitHub in a few lines. */
    private val socket = ServerSocket(0, 50, InetAddress.getByName("127.0.0.1"))
    private val url = "http://127.0.0.1:${socket.localPort}"
    @Volatile private var tag = "v3.4"
    @Volatile private var file = ByteArray(200_000) { (it % 251).toByte() }
    @Volatile private var says: String? = null
    @Volatile private var status = 200
    @Volatile private var from = "$url/get/"
    @Volatile private var size: Long? = null
    private val asked = java.util.concurrent.CopyOnWriteArrayList<String>()
    private fun sum(of: ByteArray) = "sha256:" + MessageDigest.getInstance("SHA-256").digest(of).joinToString("") { "%02x".format(it) }

    private val answers =
        thread(isDaemon = true) {
            while (!socket.isClosed) try {
                socket.accept().use { one ->
                    val path = one.getInputStream().bufferedReader().let { r -> r.readLine().split(" ")[1].also { while (!r.readLine().isNullOrEmpty()) Unit } }
                    asked += path
                    val body = if (path == "/latest") """{"tag_name":"$tag","draft":false,"assets":[{"name":"notes.txt","browser_download_url":"${from}notes.txt","size":3},{"name":"Backlit.apk","browser_download_url":"${from}Backlit.apk","size":${size ?: file.size},"digest":${says ?: "\"${sum(file)}\""}}]}""".toByteArray() else file
                    one.getOutputStream().apply { write("HTTP/1.1 ${if (path == "/latest") status else 200} X\r\nContent-Length: ${body.size}\r\nConnection: close\r\n\r\n".toByteArray()); write(body); flush() }
                }
            } catch (e: java.io.IOException) { }
        }

    @After fun stop() = socket.close()

    /** Settings outlive a test. */
    @org.junit.Before fun fresh() = meanwhile { app.settings.setUpdates(true); app.settings.setUpdateAsks(""); app.settings.setUpdateLater(""); app.settings.setUpdateCheckedAt(0) }

    private class Android(app: BacklitApp, override val quiet: Boolean = true) : Installer(app) {
        val installed = mutableListOf<Pair<String, Boolean>>()
        var genuine = true
        override fun fits(file: File) = genuine
        override fun install(file: File, version: String, tapped: Boolean) { assertTrue(file.length() > 0); installed += version to tapped }
    }

    private fun updater(android: Installer, current: String = "3.3") = Updater(app, true, "$url/latest", "$url/get/", current, android)
    private fun kept() = File(app.cacheDir, "update").list().orEmpty().toList()
    private fun saved() = meanwhile { app.settings.values.first() }

    @Test fun `versions are compared by number`() {
        listOf("3.4" to "3.3", "3.10" to "3.9", "4" to "3.99", "3.3.1" to "3.3", "10.0" to "9.9.9").forEach { (a, b) -> assertTrue("$a $b", a newerThan b); assertFalse("$b $a", b newerThan a) }
        listOf("3.3" to "3.3", "3.3.0" to "3.3", "3.3" to "3.3.0").forEach { (a, b) -> assertFalse(a newerThan b) }
    }

    @Test fun `a newer release is downloaded once and an older one is left alone`() = meanwhile {
        val updater = updater(Android(app))
        for (old in listOf("v3.3", "3.2", "v3.3.0", "nightly", "v9.9-beta")) { tag = old; assertEquals(old, Updater.Answer.NEWEST, updater.check()) }
        assertTrue(kept().isEmpty()); assertFalse("/get/Backlit.apk" in asked)
        tag = "v3.4"; assertEquals(Updater.Answer.READY, updater.check()); assertEquals("3.4", updater.state.value.ready)
        assertArrayEquals(file, File(app.cacheDir, "update/3.4.apk").readBytes())
        updater.check(); assertEquals("Not twice", 1, asked.count { it == "/get/Backlit.apk" })
        tag = "v3.5"; file = ByteArray(9_000) { 7 }; updater.check(); assertEquals("Only the newest is kept", listOf("3.5.apk"), kept())
        // The next start finds it. Once it is installed, it goes.
        assertEquals("3.5", updater(Android(app)).apply { load() }.state.value.ready)
        assertNull(updater(Android(app), "3.5").apply { load() }.state.value.ready); assertTrue(kept().isEmpty())
    }

    @Test fun `nothing is kept that is not what GitHub promised`() = meanwhile {
        val android = Android(app); val updater = updater(android)
        suspend fun refused(why: String) { assertEquals(why, Updater.Answer.SILENT, updater.check()); assertNull(why, updater.state.value.ready); assertEquals(why, emptyList<String>(), kept()); assertFalse(updater.state.value.busy) }
        suspend fun waits(why: String) { assertTrue("$why, so not again right away", saved().updateCheckedAt > 0); app.settings.setUpdateCheckedAt(0) }
        says = "\"${sum(byteArrayOf(1))}\""; refused("Another sum"); waits("Another sum")
        says = "null"; size = 5; refused("Another size"); size = null; waits("Another size")
        android.genuine = false; refused("Another key, app or an older one"); android.genuine = true; waits("Another key")
        status = 403; refused("Asked too often"); status = 500; refused("Out of order")
        assertEquals("None of it counts as a look", 0L, saved().updateCheckedAt)
        status = 200; from = "http://127.0.0.1:1/elsewhere/"; assertEquals("A file from elsewhere is none", Updater.Answer.NEWEST, updater.check()); from = "$url/get/"
        status = 404; assertEquals("No release yet", Updater.Answer.NEWEST, updater.check()); status = 200
        assertEquals("And with all of it right", Updater.Answer.READY, updater.check()); assertTrue(saved().updateCheckedAt > 0)
        socket.close(); answers.join(5_000); assertFalse(answers.isAlive); assertEquals("Offline", Updater.Answer.SILENT, updater.check()); assertEquals("What is there stays", "3.4", updater.state.value.ready)
    }

    @Test fun `one that was taken back is not kept`() = meanwhile {
        val updater = updater(Android(app)); tag = "v3.5"; updater.check(); assertEquals("3.5", updater.state.value.ready)
        status = 500; updater.check(); assertEquals("No answer changes nothing", "3.5", updater.state.value.ready); status = 200
        tag = "v3.4"; updater.check(); assertEquals("3.4", updater.state.value.ready); assertEquals(listOf("3.4.apk"), kept())
        tag = "v3.3"; assertEquals(Updater.Answer.NEWEST, updater.check()); assertNull(updater.state.value.ready); assertTrue(kept().isEmpty())
    }

    @Test fun `it installs only when nobody is looking, and asks once Android wants to ask`() = meanwhile {
        val android = Android(app); val updater = updater(android); updater.check()
        app.settings.setUpdates(false); updater.installQuietly(); assertTrue("Turned off", android.installed.isEmpty())
        app.settings.setUpdates(true)
        app.quiet.lock(); val waits = kotlinx.coroutines.CoroutineScope(kotlinx.coroutines.Dispatchers.Default).launch { updater.installQuietly() }
        kotlinx.coroutines.delay(300); assertTrue("Not while a backup is written", android.installed.isEmpty()); app.exporting.lock(); app.quiet.unlock(); kotlinx.coroutines.delay(200); assertTrue("Nor while something is exported", android.installed.isEmpty()); app.exporting.unlock(); waits.join()
        assertEquals(listOf("3.4" to false), android.installed)
        updater.refused("3.4", tapped = false); updater.installQuietly(); assertEquals("Not again by itself", 1, android.installed.size); assertTrue(updater.needsTap(saved())); assertFalse(updater.state.value.failed)
        updater.installNow(); assertEquals("3.4" to true, android.installed.last())
        tag = "v3.5"; updater.check(); assertFalse("The next one gets its own chance", updater.needsTap(saved())); updater.installQuietly(); assertEquals("3.5" to false, android.installed.last())
        assertTrue("Before Android 12 always with a tap", updater(Android(app, quiet = false)).apply { load() }.needsTap(saved()))
    }

    private fun answer(status: Int, tapped: Boolean, question: Intent? = null) {
        val said = Intent("answer").setPackage(app.packageName).putExtra(UpdateAnswer.VERSION, "3.4").putExtra(UpdateAnswer.TAPPED, tapped).putExtra(PackageInstaller.EXTRA_STATUS, status).putExtra(Intent.EXTRA_INTENT, question)
        app.sendBroadcast(said)
        ui.waitForIdle(); shadowOf(android.os.Looper.getMainLooper()).idle()
    }

    @Test fun `what Android answers is heard`() {
        app.updates = { updater(Android(app)) }; meanwhile { app.updater.check() }
        // The test phone does not start receivers by their name. That it is in the manifest is checked here instead.
        app.registerReceiver(UpdateAnswer(), android.content.IntentFilter("answer"), android.content.Context.RECEIVER_NOT_EXPORTED)
        assertEquals(1, app.packageManager.queryBroadcastReceivers(Intent(app, UpdateAnswer::class.java), 0).size)
        val question = Intent("android.content.pm.action.CONFIRM_INSTALL")
        while (shadowOf(app).nextStartedActivity != null) Unit
        answer(PackageInstaller.STATUS_PENDING_USER_ACTION, tapped = true, question)
        var started: Intent? = null; ui.waitUntil(5_000) { shadowOf(android.os.Looper.getMainLooper()).idle(); started = started ?: shadowOf(app).nextStartedActivity; started != null }; assertEquals(question.action, started!!.action)
        answer(PackageInstaller.STATUS_FAILURE_ABORTED, tapped = true); Thread.sleep(200); assertEquals("Cancel is no failure", "", saved().updateAsks)
        answer(PackageInstaller.STATUS_PENDING_USER_ACTION, tapped = false, question); assertNull("No question out of nowhere", shadowOf(app).nextStartedActivity)
        ui.waitUntil(5_000) { saved().updateAsks == "3.4" }; assertFalse(app.updater.state.value.failed)
        answer(PackageInstaller.STATUS_FAILURE_STORAGE, tapped = true); ui.waitUntil(5_000) { app.updater.state.value.failed }
    }

    @Test fun `the file is handed to Android, one try at a time`() {
        val from = File(app.cacheDir, "some.apk").apply { writeBytes(file) }
        Installer(app).install(from, "3.4", tapped = false)
        val installer = app.packageManager.packageInstaller; val session = installer.mySessions.single()
        assertEquals(app.packageName, session.appPackageName)
        Installer(app).install(from, "3.4", tapped = true); assertEquals("The one before is dropped", 1, installer.mySessions.size)
        assertFalse("Not an app at all", Installer(app).fits(from))
    }

    @Test fun `it looks once a day, and waits a while after the app is left`() {
        val jobs = app.getSystemService(JobScheduler::class.java)
        app.updates = { updater(Android(app)) }
        open(before = { meanwhile { app.settings.setUpdates(true); app.settings.setUpdateCheckedAt(0) } }) {
            ui.atHome(); ui.waitUntil(8_000) { ui.waitForIdle(); app.updater.state.value.ready == "3.4" }
            assertEquals(86_400_000L, jobs.getPendingJob(UpdateJob.DAILY)!!.intervalMillis); assertTrue(jobs.getPendingJob(UpdateJob.DAILY)!!.isPersisted); assertNull(jobs.getPendingJob(UpdateJob.SOON)); assertEquals(1, app.shown)
            ui.onAllNodesWithText("Backlit 3.4 is ready").assertCountEquals(0)
        }
        assertEquals(0, app.shown); assertEquals(900_000L, jobs.getPendingJob(UpdateJob.SOON)!!.minLatencyMillis)
        open { ui.atHome(); assertNull("Back again", jobs.getPendingJob(UpdateJob.SOON)); ui.waitForIdle(); assertEquals("Not asked again so soon", 1, asked.count { it == "/latest" }) }
        open(before = { meanwhile { app.settings.setUpdates(false) } }) { ui.atHome(); ui.waitUntil(5_000) { ui.waitForIdle(); jobs.getPendingJob(UpdateJob.DAILY) == null } }
    }

    private fun model() = androidx.test.runner.lifecycle.ActivityLifecycleMonitorRegistry.getInstance().getActivitiesInStage(androidx.test.runner.lifecycle.Stage.RESUMED).single().let { androidx.lifecycle.ViewModelProvider(it as MainActivity)[BacklitViewModel::class.java] }

    @Test fun `pulling the feed down looks too, but not every time`() {
        val android = Android(app); app.updates = { updater(android) }; tag = "v3.3"; val net = FakeNet(app)
        fun looks() = asked.count { it == "/latest" }
        fun pull() { val read = app.social.state.value.known.readAt; ui.onRoot().performTouchInput { swipeDown(centerY * .6f, centerY * 1.8f, 600) }; ui.waitUntil(8_000) { ui.waitForIdle(); app.social.state.value.known.readAt > read && !app.social.state.value.busy && !model().pulling.value } }
        val lately = System.currentTimeMillis() - 60_000
        try {
            open(before = { net.neighbourhood(); net.joined(); meanwhile { app.settings.setUpdateCheckedAt(lately) } }) {
                ui.atHome(); ui.waitUntil(8_000) { ui.waitForIdle(); app.social.state.value.known.readAt > 0 && !app.social.state.value.busy }
                assertEquals("Looked a minute ago", 0, looks()); pull(); assertEquals(0, looks())
                meanwhile { app.settings.setUpdateCheckedAt(lately - 600_000) }; pull(); ui.waitUntil(5_000) { looks() == 1 && !app.updater.state.value.busy }
                ui.waitForIdle(); ui.onAllNodesWithText("is now available", substring = true).assertCountEquals(0)
                meanwhile { app.settings.setUpdateCheckedAt(lately - 600_000); app.settings.setUpdates(false) }; pull(); assertEquals("Turned off", 1, looks())
                meanwhile { app.settings.setUpdates(true) }; tag = "v3.4"; pull(); waitFor("Backlit 3.4 is now available"); shoot("update-pulled")
                assertTrue("Not under the user's hands", android.installed.isEmpty())
                ui.onNodeWithText("Install now").performClick(); ui.waitUntil(5_000) { android.installed == listOf("3.4" to true) }
            }
        } finally { net.stop() }
    }

    private fun settings() { ui.onNodeWithContentDescription("Settings").performClick(); waitFor("Search settings"); ui.onNode(hasSetTextAction()).performTextInput("new release"); waitFor("Update by itself") }

    @Test fun `settings show the version, look for a new one and install it`() {
        val android = Android(app); app.updates = { updater(android) }; tag = "v3.3"
        open(before = { meanwhile { app.settings.setUpdates(true); app.settings.setUpdateAsks(""); app.settings.setUpdateCheckedAt(System.currentTimeMillis()) } }) {
            ui.atHome(); settings(); waitFor("the newest version"); shoot("updates-newest")
            status = 500; ui.onNodeWithText("Check now").performClick(); waitFor("GitHub did not answer"); status = 200
            tag = "v3.4"; ui.waitUntil(5_000) { ui.waitForIdle(); !app.updater.state.value.busy }; ui.onNodeWithText("Check now").performClick(); waitFor("Installs once you leave Backlit"); shoot("updates-ready")
            ui.onNodeWithText("Install 3.4").performClick(); ui.waitUntil(5_000) { android.installed == listOf("3.4" to true) }
            meanwhile { app.updater.refused("3.4", tapped = true) }; waitFor("Android could not install it"); shoot("updates-failed")
        }
    }

    @Test fun `where Android has to ask, home says so until it is put off`() {
        val android = Android(app, quiet = false); app.updates = { updater(android) }
        open(before = { meanwhile { app.settings.setUpdates(true); app.settings.setUpdateLater(""); app.settings.setUpdateCheckedAt(0) } }) {
            ui.atHome(); waitFor("Backlit 3.4 is ready"); ui.mainClock.advanceTimeBy(2_000); shoot("update-notice")
            ui.onNodeWithText("Install").performClick(); ui.waitUntil(5_000) { android.installed == listOf("3.4" to true) }
            ui.onNodeWithText("Not now").performClick(); ui.waitUntil(5_000) { ui.waitForIdle(); ui.onAllNodesWithText("Backlit 3.4 is ready").fetchSemanticsNodes().isEmpty() }
        }
        val waits = Notice.NewVersion("3.4", false)
        assertEquals(waits, noticeFor(Preferences(), 30, false, waits = waits)); assertEquals("A crash comes first", Notice.Crashed, noticeFor(Preferences(), 3, true, waits = waits))
        assertNull(noticeFor(Preferences(updateLater = "3.4"), 3, false, waits = waits)); assertNull(noticeFor(Preferences(updates = false), 3, false, waits = waits)); assertEquals(waits, noticeFor(Preferences(updateLater = "3.3"), 3, false, waits = waits))
    }
}
