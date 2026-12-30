package app.backlit.ui

import app.backlit.tr
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.unit.dp
import app.backlit.BuildConfig
import app.backlit.data.Preferences
import app.backlit.data.Stopped
import java.time.Instant
import java.time.ZoneId

/** Something Backlit has to say on the first screen. There is never more than one. */
sealed interface Notice {
    data object Crashed : Notice
    data class Silent(val what: Stopped) : Notice
    data class NewVersion(val version: String, val failed: Boolean) : Notice
    data object News : Notice
    data class NoBackup(val games: Int) : Notice
}

/** How many games make a library worth a backup. */
const val WORTH_A_BACKUP = 10

/** What cannot wait comes first: a crash, then a sync that stopped, then a new version that needs a tap, then what the one just installed brought, then the offer of a backup, which is made once. */
fun noticeFor(saved: Preferences, games: Int, crashed: Boolean, now: Long = System.currentTimeMillis(), waits: Notice.NewVersion? = null, newer: Boolean = false): Notice? = when {
    crashed -> Notice.Crashed
    saved.stopped(now).isNotEmpty() -> Notice.Silent(saved.stopped(now).first())
    waits != null && saved.updates && saved.updateLater != waits.version -> waits
    newer && saved.newsSeen != BuildConfig.VERSION_NAME -> Notice.News
    games >= WORTH_A_BACKUP && !saved.backupAsked && saved.backupFolder.isEmpty() && saved.backupFile.isEmpty() -> Notice.NoBackup(games)
    else -> null
}

/** What went wrong with a service, and what becomes of the hours meanwhile. */
fun reasonFor(what: Stopped): String {
    val since = what.since.takeIf { it > 0 }?.let { Instant.ofEpochMilli(it).atZone(ZoneId.systemDefault()).toLocalDate().toEpochDay() }
    val why = when (what.why) {
        "KEY_REFUSED" -> tr("{1} no longer accepts your key", if (what.service == "Xbox") "OpenXBL" else what.service)
        "NO_PROFILE" -> tr("Your Steam profile was not found")
        "PRIVATE" -> tr("Your game details on Steam are private")
        else -> since?.let { tr("No answer since {1}", fullDay(it)) } ?: tr("No answer yet")
    }
    return if (what.service == "RetroAchievements") why else tr("{1}. Missed play time is added later.", why)
}

@Composable
internal fun NoticeCard(title: String, text: String, modifier: Modifier = Modifier, answers: @Composable () -> Unit) = NoticeCard(title, listOf(text), modifier, answers)

@OptIn(ExperimentalLayoutApi::class)
@Composable
internal fun NoticeCard(title: String, lines: List<String>, modifier: Modifier = Modifier, answers: @Composable () -> Unit) = Column(modifier.fillMaxWidth().acrylic().padding(top = 16.dp, bottom = 8.dp)) {
    Text(title, Modifier.padding(horizontal = 20.dp), style = Backlit.section)
    Column(Modifier.padding(start = 20.dp, end = 20.dp, top = 4.dp, bottom = 4.dp), Arrangement.spacedBy(8.dp)) { lines.forEach { Muted(it) } }
    FlowRow(Modifier.padding(horizontal = 20.dp), Arrangement.spacedBy(8.dp)) { answers() }
}
