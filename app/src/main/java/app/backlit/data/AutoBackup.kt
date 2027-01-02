package app.backlit.data

import android.content.Context
import android.net.Uri
import android.provider.DocumentsContract
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import kotlinx.coroutines.withContext
import java.io.File
import java.io.IOException
import java.time.LocalDate

private const val WEEK = 7 * 86_400_000L
private const val KEEP = 5
private val ours = Regex("backlit-auto-\\d{4}-\\d{2}-\\d{2}\\.json")

/** The automatic copies to remove, given every file name in the folder. Never names a file Backlit did not write. */
fun outdated(names: List<String>): List<String> = names.filter(ours::matches).sortedDescending().drop(KEEP)

/** Writes an export to a folder the user picked, once a week, and keeps the five newest. */
class AutoBackup(private val context: Context, private val backup: Backup, private val library: Library, private val settings: Settings) {
    /** The app and the daily job can both find it due. Two of them would write into the same file. */
    private val turn = Mutex()

    suspend fun runIfDue(now: Long = System.currentTimeMillis()) = turn.withLock {
        val saved = settings.values.first()
        if (saved.backupFolder.isNotEmpty() && now - saved.backedUpAt >= WEEK) toFolder()
        if (saved.backupFile.isNotEmpty() && now - saved.fileBackedUpAt >= WEEK) toFile()
    }

    /**
     * Writes the whole library over one file the user made, in Google Drive or any other app that keeps files.
     * It is put together on the phone first, so a file is never left half written because of a problem here.
     */
    suspend fun runFile() = turn.withLock { toFile() }

    suspend fun run() = turn.withLock { toFolder() }

    private suspend fun toFile() {
        val file = settings.values.first().backupFile.ifEmpty { return }
        if (library.all().isEmpty()) return
        val done = withContext(Dispatchers.IO) {
            try {
                copyTo(Uri.parse(file))
            } catch (e: IOException) {
                false
            } catch (e: RuntimeException) {
                false
            }
        }
        settings.setFileResult(if (done) System.currentTimeMillis() else null)
    }

    /** Put together on the phone first, so that what goes wrong here never leaves half a file there. */
    private suspend fun copyTo(file: Uri): Boolean {
        val ready = File.createTempFile("backup", ".json", context.cacheDir)
        try {
            ready.bufferedWriter().use { backup.write(it) }
            return context.contentResolver.openOutputStream(file, "wt")?.use { to -> ready.inputStream().use { it.copyTo(to) } } != null
        } finally {
            ready.delete()
        }
    }

    private suspend fun toFolder() {
        val folder = settings.values.first().backupFolder.ifEmpty { return }
        // An empty library is never saved, or five quiet weeks would push out every real copy.
        if (library.all().isEmpty()) return
        val done = withContext(Dispatchers.IO) {
            try {
                write(Uri.parse(folder))
            } catch (e: IOException) {
                false
            } catch (e: RuntimeException) {
                false // The folder is gone or access was withdrawn. Providers report that in several ways.
            }
        }
        settings.setBackupResult(if (done) System.currentTimeMillis() else null)
    }

    private suspend fun write(tree: Uri): Boolean {
        val resolver = context.contentResolver
        val root = DocumentsContract.getTreeDocumentId(tree)
        fun files(): Map<String, Uri> = buildMap {
            resolver.query(
                DocumentsContract.buildChildDocumentsUriUsingTree(tree, root),
                arrayOf(DocumentsContract.Document.COLUMN_DISPLAY_NAME, DocumentsContract.Document.COLUMN_DOCUMENT_ID), null, null, null,
            )?.use { while (it.moveToNext()) put(it.getString(0).orEmpty(), DocumentsContract.buildDocumentUriUsingTree(tree, it.getString(1))) }
        }
        val name = "backlit-auto-${LocalDate.now()}.json"
        val file = files()[name]
            ?: DocumentsContract.createDocument(resolver, DocumentsContract.buildDocumentUriUsingTree(tree, root), "application/json", name)
            ?: return false
        if (!copyTo(file)) return false
        val after = files()
        outdated(after.keys.toList()).forEach { old -> after[old]?.let { DocumentsContract.deleteDocument(resolver, it) } }
        return true
    }
}
