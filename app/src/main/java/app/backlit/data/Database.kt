package app.backlit.data

import androidx.room.AutoMigration
import androidx.room.Dao
import androidx.room.Database
import androidx.room.Delete
import androidx.room.DeleteColumn
import androidx.room.DeleteTable
import androidx.room.Insert
import androidx.room.OnConflictStrategy
import androidx.room.Query
import androidx.room.RenameColumn
import androidx.room.RoomDatabase
import androidx.room.Transaction
import androidx.room.Update
import androidx.room.Upsert
import androidx.room.migration.AutoMigrationSpec
import androidx.sqlite.db.SupportSQLiteDatabase
import kotlinx.coroutines.flow.Flow

@Dao
interface LibraryDao {
    /** The games alone, without what was played. */
    @Query("SELECT * FROM games ORDER BY id")
    suspend fun games(): List<Game>

    @Transaction
    @Query("SELECT * FROM games WHERE id IN (:ids) ORDER BY id")
    suspend fun few(ids: Collection<Long>): List<GameEntry>

    /** Older phones take no more than 999 values in one question. */
    @Transaction
    suspend fun entries(ids: Collection<Long>): List<GameEntry> = ids.chunked(900).flatMap { few(it) }

    @Transaction
    @Query("SELECT * FROM games ORDER BY id")
    suspend fun all(): List<GameEntry>

    @Transaction
    @Query("SELECT * FROM games WHERE id = :id")
    suspend fun entry(id: Long): GameEntry?

    @Query("SELECT * FROM playthroughs WHERE id = :id")
    suspend fun playthrough(id: Long): Playthrough?

    @Query("SELECT * FROM sessions WHERE playthroughId = :id")
    suspend fun sessionsOf(id: Long): List<Session>

    @Insert suspend fun insert(game: Game): Long
    @Insert suspend fun insert(playthrough: Playthrough): Long
    @Insert suspend fun insert(session: Session): Long
    @Insert suspend fun insertSessions(sessions: List<Session>)

    @Update suspend fun update(game: Game)
    @Update suspend fun update(playthrough: Playthrough)
    @Update suspend fun update(session: Session)

    @Delete suspend fun delete(game: Game)
    @Delete suspend fun delete(playthrough: Playthrough)
    @Delete suspend fun delete(session: Session)

    @Insert suspend fun insertSteps(steps: List<Step>)
    @Insert suspend fun insert(step: Step): Long
    @Update suspend fun update(step: Step)
    @Delete suspend fun delete(step: Step)

    @Query("SELECT * FROM steps WHERE id = :id")
    suspend fun step(id: Long): Step?

    @Insert(onConflict = OnConflictStrategy.REPLACE) suspend fun insertAwards(awards: List<Award>)

    @Query("DELETE FROM awards WHERE year = :year AND kind = :kind")
    suspend fun deleteAward(year: Int, kind: AwardKind)

    @Query("SELECT * FROM challenges ORDER BY year DESC, id")
    fun observeChallenges(): Flow<List<Challenge>>

    @Query("SELECT * FROM challenges ORDER BY id")
    suspend fun challenges(): List<Challenge>

    @Upsert suspend fun save(challenge: Challenge)
    @Insert suspend fun insertChallenges(challenges: List<Challenge>)
    @Delete suspend fun delete(challenge: Challenge)

    @Query("DELETE FROM challenges")
    suspend fun clearChallenges()

    @Insert suspend fun insert(opinion: Opinion): Long
    @Insert suspend fun insertOpinions(opinions: List<Opinion>)
    @Delete suspend fun delete(opinion: Opinion)

    /** What was unlocked from [since] on, the latest first. */
    @Query("SELECT * FROM feats WHERE doneOn >= :since ORDER BY doneOn DESC")
    fun observeFeats(since: Long): Flow<List<Feat>>

    @Query("SELECT * FROM feats WHERE gameId = :gameId")
    suspend fun feats(gameId: Long): List<Feat>

    @Insert(onConflict = OnConflictStrategy.REPLACE) suspend fun insertFeats(feats: List<Feat>)

    @Query("DELETE FROM feats WHERE gameId = :gameId")
    suspend fun clearFeats(gameId: Long)

    @Query("SELECT * FROM volumes")
    fun observeVolumes(): Flow<List<Volume>>

    @Query("SELECT * FROM volumes")
    suspend fun volumes(): List<Volume>

    @Insert(onConflict = OnConflictStrategy.REPLACE) suspend fun insertVolumes(volumes: List<Volume>)
    @Upsert suspend fun save(volume: Volume)

    @Query("DELETE FROM volumes WHERE series = :series")
    suspend fun clearVolumes(series: String)

    @Query("DELETE FROM volumes")
    suspend fun clearVolumes()

    @Query("SELECT * FROM smart_lists ORDER BY name COLLATE NOCASE")
    fun observeSmartLists(): Flow<List<SmartList>>

    @Query("SELECT * FROM smart_lists ORDER BY id")
    suspend fun smartLists(): List<SmartList>

    @Upsert suspend fun save(list: SmartList): Long
    @Insert suspend fun insertSmartLists(lists: List<SmartList>)
    @Delete suspend fun delete(list: SmartList)

    @Query("DELETE FROM smart_lists")
    suspend fun clearSmartLists()

    @Query("DELETE FROM games")
    suspend fun clear()

    // What can be taken back

    @Query("SELECT * FROM changes ORDER BY id DESC")
    fun observeChanges(): Flow<List<Change>>

    @Query("SELECT * FROM changes WHERE id = :id")
    suspend fun change(id: Long): Change?

    /** The last change that can have touched a game: its own, or one of several games. */
    @Query("SELECT * FROM changes WHERE gameId = :gameId OR gameId IS NULL ORDER BY id DESC LIMIT 1")
    suspend fun lastChange(gameId: Long): Change?

    @Query("SELECT * FROM change_rows WHERE changeId = :id ORDER BY id")
    suspend fun changeRows(id: Long): List<ChangeRow>

    @Query("SELECT * FROM change_rows WHERE kind IN ('games', 'sessions')")
    suspend fun changeRowsWithFiles(): List<ChangeRow>

    @Insert suspend fun insert(change: Change): Long
    @Insert suspend fun insertChangeRows(rows: List<ChangeRow>)

    @Query("DELETE FROM changes WHERE id = :id")
    suspend fun deleteChange(id: Long)

    @Query("DELETE FROM changes WHERE at < :before OR id NOT IN (SELECT id FROM changes ORDER BY id DESC LIMIT :most)")
    suspend fun pruneChanges(before: Long, most: Int)

    @Query("DELETE FROM changes")
    suspend fun clearChanges()

    @Query("SELECT * FROM sessions WHERE id = :id")
    suspend fun session(id: Long): Session?

    @Query("SELECT * FROM opinions WHERE id = :id")
    suspend fun opinion(id: Long): Opinion?

    @Query("SELECT * FROM awards WHERE year = :year AND kind = :kind")
    suspend fun award(year: Int, kind: AwardKind): Award?

    @Upsert suspend fun put(game: Game)
    @Upsert suspend fun put(playthrough: Playthrough)
    @Upsert suspend fun put(session: Session)
    @Upsert suspend fun put(step: Step)
    @Upsert suspend fun put(award: Award)
    @Upsert suspend fun put(opinion: Opinion)
    @Delete suspend fun delete(award: Award)
    @Delete suspend fun delete(volume: Volume)
}

/** Scores went from steps of a half to steps of a tenth. 17 half points become 85 tenths. */
@RenameColumn(tableName = "games", fromColumnName = "halfPoints", toColumnName = "tenths")
class ScoresInTenths : AutoMigrationSpec {
    override fun onPostMigrate(db: SupportSQLiteDatabase) = db.execSQL("UPDATE games SET tenths = tenths * 5")
}

/** Steam now describes any game it sells, and RAWG says when a game came out and how players rate it. Every game is asked about once more. */
class AskOnceMore : AutoMigrationSpec {
    override fun onPostMigrate(db: SupportSQLiteDatabase) {
        db.execSQL("UPDATE games SET detailsTried = 0")
        db.execSQL("UPDATE games SET aboutAskedAt = 0 WHERE aboutAskedAt < $NEVER_AGAIN AND (aboutSource IS NULL OR aboutSource != 'APPLE')")
    }
}

/** Steam also names the studio, the critics' score and the players. Games from Steam are owned there, and a finished game is all the way through. */
class AskForFacts : AutoMigrationSpec {
    override fun onPostMigrate(db: SupportSQLiteDatabase) {
        db.execSQL("UPDATE games SET ownership = 'DIGITAL' WHERE steamAppId IS NOT NULL OR phonePackage IS NOT NULL")
        db.execSQL("UPDATE games SET progress = 100 WHERE shelf = 'FINISHED'")
        // RAWG leaves its number behind with every length it fills in. Without one, the user typed it.
        db.execSQL("UPDATE games SET lengthSet = 1 WHERE typicalHours IS NOT NULL AND rawgId IS NULL")
        db.execSQL("UPDATE games SET aboutAskedAt = 0 WHERE aboutAskedAt < $NEVER_AGAIN AND aboutSource = 'STEAM'")
    }
}

/** IGDB also says what players think without the critics, and how many they are. Every game is asked about once more. */
class AskForVotes : AutoMigrationSpec {
    override fun onPostMigrate(db: SupportSQLiteDatabase) = db.execSQL("UPDATE games SET igdbAskedAt = 0")
}

@Database(entities = [Game::class, Playthrough::class, Session::class, Step::class, Award::class, Challenge::class, Opinion::class, Volume::class, SmartList::class, Change::class, ChangeRow::class, Feat::class], version = 16, autoMigrations = [AutoMigration(1, 2), AutoMigration(2, 3), AutoMigration(3, 4), AutoMigration(4, 5, ScoresInTenths::class), AutoMigration(5, 6, AskOnceMore::class), AutoMigration(6, 7, AskForFacts::class), AutoMigration(7, 8), AutoMigration(8, 9, AskForVotes::class), AutoMigration(9, 10, NotesApart::class), AutoMigration(10, 11), AutoMigration(11, 12), AutoMigration(12, 13), AutoMigration(13, 14, NoSubscriptions::class), AutoMigration(14, 15), AutoMigration(15, 16, Less::class)])
abstract class BacklitDatabase : RoomDatabase() {
    abstract fun library(): LibraryDao
}

/** A session counted by Steam, Xbox or the phone said so in its note. It has its own place now, and the note is free for the user. */
class NotesApart : AutoMigrationSpec {
    override fun onPostMigrate(db: SupportSQLiteDatabase) = db.execSQL("UPDATE sessions SET source = note, note = '' WHERE note IN (${AUTOMATIC.joinToString { "'$it'" }})")
}

/** What belonged to services that are gone. */
@DeleteColumn(tableName = "games", columnName = "retroId")
@DeleteColumn(tableName = "games", columnName = "retroDone")
@DeleteColumn(tableName = "games", columnName = "retroTotal")
@DeleteColumn(tableName = "games", columnName = "shop")
@DeleteColumn(tableName = "games", columnName = "shopLink")
class Less : AutoMigrationSpec {
    override fun onPostMigrate(db: SupportSQLiteDatabase) {
        // Wikipedia may know those that no store did.
        db.execSQL("UPDATE games SET aboutAskedAt = 0 WHERE aboutSource IS NULL AND aboutAskedAt < $NEVER_AGAIN")
    }
}

/** What a subscription cost is no longer kept. A change that was about nothing else has nothing left to take back. */
@DeleteTable(tableName = "subscriptions")
class NoSubscriptions : AutoMigrationSpec {
    override fun onPostMigrate(db: SupportSQLiteDatabase) {
        db.execSQL("DELETE FROM change_rows WHERE kind = 'subscriptions'")
        db.execSQL("DELETE FROM changes WHERE id NOT IN (SELECT changeId FROM change_rows)")
    }
}
