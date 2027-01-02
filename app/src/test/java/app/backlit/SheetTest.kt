package app.backlit

import androidx.test.core.app.ApplicationProvider
import androidx.test.ext.junit.runners.AndroidJUnit4
import app.backlit.data.Csv
import app.backlit.data.Library
import app.backlit.data.Row
import kotlinx.coroutines.runBlocking
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.JsonNull
import kotlinx.serialization.json.jsonArray
import kotlinx.serialization.json.jsonObject
import kotlinx.serialization.json.jsonPrimitive
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test
import org.junit.runner.RunWith

/** The web app reads a spreadsheet as the app does. site/rows.json has the files and what comes out of them, and site/check.js holds the page to it. */
@RunWith(AndroidJUnit4::class)
class SheetTest {
    private val library = Library(ApplicationProvider.getApplicationContext<TestApp>().database, { 20_000 }, { 5 })

    @Test fun `the web app reads a spreadsheet as the app does`() = runBlocking<Unit> {
        val file = generateSequence(java.io.File("").absoluteFile) { it.parentFile }.map { java.io.File(it, "site/rows.json") }.first { it.exists() }
        Json.parseToJsonElement(file.readText()).jsonArray.map { it.jsonObject }.forEach { f ->
            val text = f["text"]!!.jsonPrimitive.content; val rows = Csv.read(text); val says = f["says"]!!
            if (says is JsonNull) return@forEach assertNull(text, rows)
            val want = says.jsonObject["rows"]!!.jsonArray.map { r -> r.jsonObject.filterValues { it !is JsonNull }.mapValues { it.value.jsonPrimitive.content } }
            assertEquals(text, want.joinToString("\n") { it.toSortedMap().toString() }, rows!!.joinToString("\n") { facts(it).toSortedMap().toString() })
            library.deleteAll(); assertEquals(text, says.jsonObject["added"]!!.jsonPrimitive.content.toInt(), library.addRows(rows))
        }
    }

    private fun facts(r: Row): Map<String, String> = with(r.game) {
        mapOf("minutes" to r.minutes, "started" to r.startedOn, "ended" to r.endedOn, "rough" to r.rough, "title" to title, "shelf" to shelf, "year" to year, "genres" to genres, "tenths" to tenths, "review" to review, "lists" to lists, "ownedOn" to ownedOn,
            "ownership" to ownership, "mode" to mode, "paid" to paid, "storyTenths" to storyTenths, "playTenths" to playTenths, "artTenths" to artTenths, "soundTenths" to soundTenths, "moods" to moods, "pace" to pace, "progress" to progress,
            "edition" to edition, "condition" to condition, "lentTo" to lentTo, "barcode" to barcode, "dropReason" to dropReason)
    }.filterValues { it != null && it != "" }.mapValues { it.value.toString() }
}
