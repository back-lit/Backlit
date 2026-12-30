package app.backlit.ui

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.selection.selectableGroup
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableLongStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.unit.dp
import app.backlit.AppState
import app.backlit.BacklitViewModel
import app.backlit.data.GameEntry
import app.backlit.data.Service
import app.backlit.data.Subscription
import app.backlit.data.worthOf
import java.time.LocalDate

/** What each subscription cost against the hours played through it. */
@Composable
internal fun Subscriptions(model: BacklitViewModel, state: AppState, year: Int, openGame: (Long) -> Unit) {
    val today = LocalDate.now().toEpochDay()
    var editing by rememberSaveable { mutableStateOf<String?>(null) }
    editing?.let { name ->
        val at = state.subscriptions.find { it.service.name == name }
        SheetFrame({ editing = null }) { leave ->
            SubscriptionForm(at, Service.entries.filter { s -> state.subscriptions.none { it.service == s } }, state.entries, { model.save(it); leave() }, at?.let { { model.delete(it); leave() } })
        }
    }
    val from = if (year > 0) LocalDate.of(year, 1, 1).toEpochDay() else Long.MIN_VALUE
    val to = if (year > 0) minOf(today, LocalDate.of(year, 12, 31).toEpochDay()) else today
    val all = remember(state.subscriptions, state.entries, from, to) { state.subscriptions.mapNotNull { worthOf(it, state.entries, from, to) } }
    if (all.isEmpty() && year > 0) return
    Column(verticalArrangement = Arrangement.spacedBy(12.dp)) {
        SectionTitle("Subscriptions", Modifier.padding(top = 16.dp))
        all.forEach { worth ->
            val sub = worth.subscription
            Slab(Modifier.fillMaxWidth(), padding = PaddingValues(20.dp)) {
                Row(verticalAlignment = Alignment.CenterVertically) {
                    Column(Modifier.weight(1f)) {
                        Text(if (sub.service == Service.OTHER) "Another subscription" else sub.service.label, style = Backlit.section)
                        Muted("${money(sub.price)} a ${if (sub.yearly) "year" else "month"} ${if (sub.until != null) "until ${fullDay(sub.until)}" else "since ${fullDay(sub.since)}"}", Modifier.padding(top = 2.dp), Backlit.meta)
                    }
                    Pill("Edit", { editing = sub.service.name }, does = "Edit ${sub.service.label}")
                }
                Row(Modifier.padding(top = 16.dp), Arrangement.spacedBy(24.dp)) {
                    Column(Modifier.weight(1f)) { Text(money(worth.paid), style = Backlit.numeral(36)); Muted("paid") }
                    Column(Modifier.weight(1f)) { hoursAndUnit(worth.minutes).let { (value, unit) -> Numeral(value, unit, 36) }; Muted("played") }
                }
                Text(
                    when {
                        worth.minutes == 0 -> "Nothing played through it${if (year > 0) " in $year" else " yet"}"
                        worth.anHour == null -> "Under an hour played through it"
                        else -> "${money(worth.anHour)} for each hour"
                    }, Modifier.padding(top = 12.dp), style = Backlit.body,
                )
                val idle = worth.lastPlayedOn?.let { today - it }
                if (sub.until == null && to == today && idle != null && idle >= 30) Muted("Last played $idle days ago", Modifier.padding(top = 4.dp), Backlit.body)
                if (worth.games.isNotEmpty()) Muted("${if (worth.games.size == 1) "1 game" else "${worth.games.size} games"} played${if (worth.finished > 0) ", ${worth.finished} finished" else ""}", Modifier.padding(top = 4.dp, bottom = 12.dp), Backlit.body)
                worth.games.take(3).forEach { entry -> GameRow(model, entry, null) { openGame(entry.game.id) } }
            }
        }
        if (year == 0 && state.subscriptions.size < Service.entries.size) Slab(Modifier.fillMaxWidth(), padding = PaddingValues(horizontal = 20.dp, vertical = 16.dp), onClick = { editing = "" }) {
            Text(if (all.isEmpty()) "Is a subscription worth it?" else "Add another", style = Backlit.item)
            if (all.isEmpty()) Muted("Add what Game Pass or another one costs, and see it against the hours you play through it", Modifier.padding(top = 2.dp), Backlit.meta)
        }
    }
}

@Composable
private fun SubscriptionForm(at: Subscription?, free: List<Service>, entries: List<GameEntry>, save: (Subscription) -> Unit, delete: (() -> Unit)?) {
    val today = LocalDate.now().toEpochDay()
    // The one most games here are played through.
    val likely = remember { free.maxByOrNull { s -> entries.count { it.game.service == s } } ?: Service.OTHER }
    var service by rememberSaveable { mutableStateOf(at?.service ?: likely) }
    var price by rememberSaveable { mutableStateOf(priceText(at?.price)) }
    var yearly by rememberSaveable { mutableStateOf(at?.yearly ?: false) }
    var since by rememberSaveable { mutableLongStateOf(at?.since ?: LocalDate.now().withDayOfYear(1).toEpochDay()) }
    var until by rememberSaveable { mutableStateOf(at?.until) }
    val cost = cents(price)
    val wrong = price.isNotBlank() && cost == null
    val backwards = until.let { it != null && it < since }
    SheetTitle(if (at == null) "Add a subscription" else at.service.label, "Only games marked as played through it count")
    if (at == null) FlowRow(Modifier.selectableGroup(), Arrangement.spacedBy(8.dp)) { free.forEach { s -> Chip(service == s, { service = s }, s.label, small = true, role = Role.RadioButton) } }
    OutlinedTextField(
        price, { price = it.take(9) }, Modifier.fillMaxWidth(), label = { Text("Price") }, singleLine = true, isError = wrong,
        supportingText = if (wrong) ({ Text("Enter an amount such as ${priceText(1199)}") }) else null,
        shape = RoundedCornerShape(16.dp), textStyle = Backlit.body, keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Decimal),
    )
    Row(Modifier.selectableGroup(), Arrangement.spacedBy(8.dp)) {
        Chip(!yearly, { yearly = false }, "A month", small = true, role = Role.RadioButton)
        Chip(yearly, { yearly = true }, "A year", small = true, role = Role.RadioButton)
    }
    Column {
        DateField("Paid since", since, { since = it ?: today })
        DateField("Ended", until, { until = it }, clearable = true)
        if (backwards) Text("It cannot end before it began", Modifier.padding(top = 4.dp), Backlit.colors.ink, style = Backlit.meta)
    }
    Muted("To mark a game, tap its platform on the game's page and choose Subscription.", style = Backlit.meta)
    MainButton("Save", { save(Subscription(service, cost!!, yearly, since, until)) }, Modifier.fillMaxWidth(), cost != null && !backwards)
    if (delete != null) TextButton(delete, Modifier.fillMaxWidth().heightIn(min = 48.dp)) { Text("Remove subscription", color = Backlit.colors.ink) }
}
