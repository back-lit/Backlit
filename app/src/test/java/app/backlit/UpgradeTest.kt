package app.backlit

import app.backlit.data.Mode
import app.backlit.data.Ownership
import android.database.sqlite.SQLiteDatabase
import androidx.room.Room
import androidx.test.core.app.ApplicationProvider
import androidx.test.ext.junit.runners.AndroidJUnit4
import app.backlit.data.BacklitDatabase
import app.backlit.data.GameEntry
import app.backlit.data.Library
import app.backlit.data.Shelf
import kotlinx.coroutines.runBlocking
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.jsonArray
import kotlinx.serialization.json.jsonObject
import kotlinx.serialization.json.jsonPrimitive
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import java.io.File

/** Earlier versions are on real phones. Their databases must open in this version with everything in them. */
@RunWith(AndroidJUnit4::class)
class UpgradeTest {
    @Test fun `a library from version 1 keeps every game, playthrough and session`() =
        upgrade(1, "7,'Celeste',2018,'Platformer','PC',3,'celeste',NULL,'c.jpg','FINISHED',17,'Look up',99,504230,600") { entry ->
            assertNull(entry.game.phonePackage)
            assertFalse(entry.game.sorted)
            assertEquals("", entry.game.lists)
        }

    @Test fun `a library from version 2 also keeps lists, phone link and sorting`() =
        upgrade(2, "7,'Celeste',2018,'Platformer','PC',3,'celeste',NULL,'c.jpg','FINISHED',17,'Look up',99,504230,600,'com.celeste',8,1,1,'Cozy|Hard'") { entry ->
            assertEquals("com.celeste", entry.game.phonePackage)
            assertEquals(8, entry.game.typicalHours)
            assertTrue(entry.game.sorted)
            assertEquals(listOf("Cozy", "Hard"), entry.game.listNames)
        }

    @Test fun `a library from version 3 also keeps descriptions and covers`() =
        upgrade(3, "7,'Celeste',2018,'Platformer','PC',3,'celeste',NULL,'c.jpg','FINISHED',17,'Look up',99,504230,600,'com.celeste',8,1,1,'Cozy|Hard','','','','STEAM','https://a',0,0") { entry ->
            assertNull(entry.game.iconFile)
            assertNull(entry.game.wideUrl)
            assertEquals(listOf("Cozy", "Hard"), entry.game.listNames)
        }

    @Test fun `a library from version 4 keeps its pictures, and its score in tenths`() =
        upgrade(4, "7,'Celeste',2018,'Platformer','PC',3,'celeste',NULL,'c.jpg','FINISHED',17,'Look up',99,504230,600,'com.celeste',8,1,1,'Cozy|Hard','','','','STEAM','https://a',0,0,'i.png','https://w'") { entry ->
            assertEquals("i.png", entry.game.iconFile)
            assertEquals("https://w", entry.game.wideUrl)
        }

    @Test fun `a library from version 5 keeps its score and has no dates or pictures yet`() =
        upgrade(5, "7,'Celeste',2018,'Platformer','PC',3,'celeste',NULL,'c.jpg','FINISHED',85,'Look up',99,504230,600,'com.celeste',8,1,1,'Cozy|Hard','','','','STEAM','https://a',5,0,'i.png','https://w'") { entry ->
            assertEquals("i.png", entry.game.iconFile)
            assertNull(entry.game.releasedOn)
            assertNull(entry.game.place)
            assertFalse(entry.game.detailsTried)
            assertEquals(emptyList<String>(), entry.photoFiles)
        }

    @Test fun `a library from version 6 gains facts, and a typed length stays the user's own`() =
        upgrade(6, "7,'Celeste',2018,'Platformer','PC',NULL,NULL,NULL,'c.jpg','FINISHED',85,'Look up',99,504230,600,'com.celeste',8,1,1,'Cozy|Hard','','','','STEAM','https://a',5,0,'i.png','https://w',17556,1,0,92,3") { entry ->
            with(entry.game) {
                assertEquals(Ownership.DIGITAL, ownership)
                assertEquals(100, progress)
                assertTrue(lengthSet)
                assertEquals(8, lengthHours)
                assertEquals(listOf<Any?>(17556L, 92, 3), listOf<Any?>(releasedOn, others, place))
                assertEquals("", developer)
                assertNull(toStory)
                assertEquals(0L, igdbAskedAt)
            }
            assertEquals(1, entry.photoFiles.size)
        }

    @Test fun `a library from version 7 keeps its facts, and has nothing queued, paid or paused yet`() =
        upgrade(7, "7,'Celeste',2018,'Platformer','PC',3,'celeste',NULL,'c.jpg','FINISHED',85,'Look up',99,504230,600,'com.celeste',8,1,1,'Cozy|Hard','','','','STEAM','https://a',0,0,'i.png','https://w',17556,1,0,92,100,'DISC','PC','Maddy Makes Games','EXOK','Single player',88,97,90,26226,500,900,2300,5,0,3") { entry ->
            with(entry.game) {
                assertEquals(listOf<Any?>(Ownership.DISC, "Maddy Makes Games", 97, 900, 3), listOf<Any?>(ownership, developer, liked, toExtras, place))
                assertEquals(listOf(null, null, null, null, null), listOf(mode, upNext, paid, parentId, leavesOn))
                assertEquals("", moods)
            }
            assertTrue(entry.steps.isEmpty() && entry.awards.isEmpty())
        }

    @Test fun `a library from version 8 keeps everything, and IGDB is asked about votes once`() =
        upgrade(8, "7,'Celeste',2018,'Platformer','PC',3,'celeste',NULL,'c.jpg','FINISHED',85,'Look up',99,504230,600,'com.celeste',8,1,1,'Cozy|Hard','','','','STEAM','https://a',0,0,'i.png','https://w',17556,1,0,92,100,'DISC','PC','Maddy Makes Games','EXOK','Single player',88,97,90,26226,500,900,2300,5,0,3,'PAUSED',2,NULL,1999,NULL,NULL,NULL,'',0,NULL,NULL,NULL,NULL,NULL,'','','',NULL,90,80,NULL,NULL,'Cozy','FAST',NULL,0,NULL,NULL,NULL") { entry ->
            with(entry.game) {
                assertEquals(listOf<Any?>(Mode.PAUSED, 2, 1999, 90, "Cozy", 90, 92), listOf<Any?>(mode, upNext, paid, storyTenths, moods, igdbScore, others))
                assertEquals(listOf<Any?>(0L, 0L, 0L, "", false), listOf<Any?>(igdbAskedAt, othersAskedAt, seriesAskedAt, series, seriesSet))
                assertNull("Nobody knows how many votes stand behind the old score", crowd)
                assertNull(ratedOn)
            }
            assertTrue(entry.opinions.isEmpty())
        }

    @Test fun `a library from version 9 keeps everything, and nothing in it counts as matched by hand`() =
        upgrade(9, "7,'Celeste',2018,'Platformer','PC',3,'celeste',NULL,'c.jpg','FINISHED',85,'Look up',99,504230,600,'com.celeste',8,1,1,'Cozy|Hard','','','','STEAM','https://a',0,0,'i.png','https://w',17556,1,0,92,100,'DISC','PC','Maddy Makes Games','EXOK','Single player',88,97,90,26226,500,900,2300,5,0,3,'PAUSED',2,NULL,1999,NULL,NULL,NULL,'',0,NULL,NULL,NULL,NULL,NULL,'','','',NULL,90,80,NULL,NULL,'Cozy','FAST',NULL,0,NULL,NULL,NULL,2000,5,93,1400,20500,NULL,'Celeste',1,7") { entry ->
            with(entry.game) {
                assertEquals(listOf<Any?>("Celeste", true, 7L, 20500L, 1400, 2000), listOf<Any?>(series, seriesSet, seriesAskedAt, ratedOn, igdbVotes, othersVotes))
                assertEquals(listOf<Any?>(false, false, "", ""), listOf<Any?>(matched, steamOff, links, apart))
                assertEquals(504230L, storeId)
            }
        }

    @Test fun `a library from version 10 keeps everything, and every day in it stands`() =
        upgrade(10, "7,'Celeste',2018,'Platformer','PC',3,'celeste',NULL,'c.jpg','FINISHED',85,'Look up',99,504230,600,'com.celeste',8,1,1,'Cozy|Hard','','','','STEAM','https://a',0,0,'i.png','https://w',17556,1,0,92,100,'DISC','PC','Maddy Makes Games','EXOK','Single player',88,97,90,26226,500,900,2300,5,0,3,'PAUSED',2,NULL,1999,NULL,NULL,NULL,'',0,NULL,NULL,NULL,NULL,NULL,'','','',NULL,90,80,NULL,NULL,'Cozy','FAST',NULL,0,NULL,NULL,NULL,2000,5,93,1400,20500,NULL,'Celeste',1,7,1,0,'https://a.b Wiki','3'") { entry ->
            with(entry.game) {
                assertEquals(listOf<Any?>("Celeste", true, 7L, 20500L, 1400, 2000), listOf<Any?>(series, seriesSet, seriesAskedAt, ratedOn, igdbVotes, othersVotes))
                assertEquals(listOf<Any?>(true, false, "https://a.b Wiki", "3"), listOf<Any?>(matched, steamOff, links, apart))
                assertNull("Matched by hand to nothing in the store", storeId)
            }
            assertTrue(entry.playthroughs.single().sessions.all { it.since == null && it.feel == null })
        }

    @Test fun `a library from version 11 keeps everything, and its prices are Steam's`() =
        upgrade(11, "7,'Celeste',2018,'Platformer','PC',3,'celeste',NULL,'c.jpg','FINISHED',85,'Look up',99,504230,600,'com.celeste',8,1,1,'Cozy|Hard','','','','STEAM','https://a',0,0,'i.png','https://w',17556,1,0,92,100,'DISC','PC','Maddy Makes Games','EXOK','Single player',88,97,90,26226,500,900,2300,5,0,3,'PAUSED',2,NULL,1999,NULL,NULL,NULL,'',0,NULL,NULL,NULL,NULL,NULL,'','','',NULL,90,80,NULL,NULL,'Cozy','FAST',NULL,0,NULL,NULL,NULL,2000,5,93,1400,20500,NULL,'Celeste',1,7,1,0,'https://a.b Wiki','3'") { entry ->
            with(entry.game) {
                assertEquals(listOf<Any?>("Celeste", true, 7L, 20500L, 1400, 2000), listOf<Any?>(series, seriesSet, seriesAskedAt, ratedOn, igdbVotes, othersVotes))
                assertEquals(listOf<Any?>(true, false, "https://a.b Wiki", "3"), listOf<Any?>(matched, steamOff, links, apart))
                assertNull("Matched by hand to nothing in the store", storeId)
            }
            assertEquals("" to null, entry.game.shop to entry.game.shopLink)
        }

    @Test fun `a library from version 12 keeps everything, and the next read finds out what was here first`() =
        upgrade(12, "7,'Celeste',2018,'Platformer','PC',3,'celeste',NULL,'c.jpg','FINISHED',85,'Look up',99,504230,600,'com.celeste',8,1,1,'Cozy|Hard','','','','STEAM','https://a',0,0,'i.png','https://w',17556,1,0,92,100,'DISC','PC','Maddy Makes Games','EXOK','Single player',88,97,90,26226,500,900,2300,5,0,3,'PAUSED',2,NULL,1999,NULL,NULL,NULL,'',0,NULL,NULL,NULL,NULL,NULL,'','','',NULL,90,80,NULL,NULL,'Cozy','FAST',NULL,0,NULL,NULL,NULL,2000,5,93,1400,20500,NULL,'Celeste',1,7,1,0,'https://a.b Wiki','3','GOG','https://g'") { entry ->
            with(entry.game) {
                assertEquals(listOf<Any?>("Celeste", true, 7L, 20500L, 1400, 2000), listOf<Any?>(series, seriesSet, seriesAskedAt, ratedOn, igdbVotes, othersVotes))
                assertEquals(listOf<Any?>(true, false, "https://a.b Wiki", "3"), listOf<Any?>(matched, steamOff, links, apart))
                assertNull("Matched by hand to nothing in the store", storeId)
            }
            assertEquals(listOf<Any?>("GOG", "https://g", null, null), entry.game.let { listOf(it.shop, it.shopLink, it.steamAhead, it.xboxAhead) })
        }

    @Test fun `what subscriptions cost goes, with the changes that were about nothing else`() = runBlocking<Unit> {
        val app = ApplicationProvider.getApplicationContext<TestApp>()
        val shipped = Json.parseToJsonElement(File("schemas/app.backlit.data.BacklitDatabase/13.json").readText()).jsonObject["database"]!!.jsonObject
        val path = app.getDatabasePath("old13.db").apply { parentFile!!.mkdirs() }
        SQLiteDatabase.openOrCreateDatabase(path, null).use { db ->
            shipped["entities"]!!.jsonArray.map { it.jsonObject }.forEach { table ->
                val name = table["tableName"]!!.jsonPrimitive.content
                (listOf(table) + table["indices"]?.jsonArray.orEmpty().map { it.jsonObject }).forEach { db.execSQL(it["createSql"]!!.jsonPrimitive.content.replace("\${TABLE_NAME}", name)) }
            }
            shipped["setupQueries"]!!.jsonArray.forEach { db.execSQL(it.jsonPrimitive.content) }
            db.execSQL("INSERT INTO subscriptions (service, price, yearly, since) VALUES ('GAME_PASS', 1199, 0, 20000)")
            listOf(1, 2).forEach { db.execSQL("INSERT INTO changes (id, at, title, text, `key`) VALUES ($it, 1, 'Change $it', '', '')") }
            db.execSQL("INSERT INTO change_rows (changeId, kind, item, `before`) VALUES (1, 'subscriptions', 'GAME_PASS', '{}')")
            db.execSQL("INSERT INTO change_rows (changeId, kind, item, `after`) VALUES (2, 'smart_lists', '4', '{\"id\":4,\"name\":\"Short\"}')")
            db.version = 13
        }
        val upgraded = Room.databaseBuilder(app, BacklitDatabase::class.java, "old13.db").allowMainThreadQueries().build()
        assertTrue(Library(upgraded).all().isEmpty())
        upgraded.query("SELECT (SELECT count(*) FROM sqlite_master WHERE name = 'subscriptions'), (SELECT group_concat(id) FROM changes), (SELECT count(*) FROM change_rows)", null).use { it.moveToFirst(); assertEquals(listOf("0", "2", "1"), (0..2).map(it::getString)) }
        upgraded.close()
    }

    private fun upgrade(from: Int, game: String, check: (GameEntry) -> Unit) = runBlocking {
        val app = ApplicationProvider.getApplicationContext<TestApp>()
        val shipped = Json.parseToJsonElement(File("schemas/app.backlit.data.BacklitDatabase/$from.json").readText()).jsonObject["database"]!!.jsonObject
        val path = app.getDatabasePath("old$from.db").apply { parentFile!!.mkdirs() }
        SQLiteDatabase.openOrCreateDatabase(path, null).use { db ->
            shipped["entities"]!!.jsonArray.map { it.jsonObject }.forEach { table ->
                val name = table["tableName"]!!.jsonPrimitive.content
                val indices = table["indices"]?.jsonArray.orEmpty().map { it.jsonObject }
                (listOf(table) + indices).forEach { db.execSQL(it["createSql"]!!.jsonPrimitive.content.replace("\${TABLE_NAME}", name)) }
            }
            shipped["setupQueries"]!!.jsonArray.forEach { db.execSQL(it.jsonPrimitive.content) }
            db.execSQL("INSERT INTO games VALUES ($game)")
            db.execSQL("INSERT INTO playthroughs VALUES (8,7,'PC','FINISHED',20000,20010,500)")
            db.execSQL(if (from < 6) "INSERT INTO sessions VALUES (9,8,20005,100,'Core')" else if (from < 10) "INSERT INTO sessions VALUES (9,8,20005,100,'Core','a.jpg')" else if (from < 11) "INSERT INTO sessions VALUES (9,8,20005,100,'Core','a.jpg','')" else "INSERT INTO sessions VALUES (9,8,20005,100,'Core','a.jpg','',NULL,NULL)")
            if (from in 6..9) db.execSQL("INSERT INTO sessions VALUES (10,8,20006,0,'From Steam','')")
            if (from >= 10) db.execSQL("INSERT INTO sessions VALUES (10,8,20006,0,'','','From Steam'${if (from >= 11) ",NULL,NULL" else ""})")
            db.version = from
        }
        val upgraded = Room.databaseBuilder(app, BacklitDatabase::class.java, "old$from.db").build()
        val entry = Library(upgraded).all().single()
        assertEquals("Celeste", entry.game.title)
        assertEquals(Shelf.FINISHED, entry.game.shelf)
        assertEquals("8.5 stays 8.5", 85, entry.game.tenths)
        assertEquals("Look up", entry.game.review)
        assertEquals(504230L, entry.game.steamAppId)
        assertEquals(600, entry.minutes)
        assertEquals("Core" to "", entry.playthroughs.single().sessions.first { it.id == 9L }.let { it.note to it.source })
        if (from >= 6) assertEquals("Steam counted this one, and its note is free", "" to "From Steam", entry.playthroughs.single().sessions.first { it.id == 10L }.let { it.note to it.source })
        assertEquals("c.jpg", entry.game.coverFile)
        assertEquals("", entry.game.about)
        assertEquals(0L, entry.game.aboutAskedAt)
        assertFalse(entry.game.coverSettled)
        check(entry)
        upgraded.close()
    }
}
