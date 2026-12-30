package io.github.mikamakescode.tudu.ui

import android.content.Context
import android.widget.Toast
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyListScope
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.compositionLocalOf
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalUriHandler
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.KeyboardCapitalization
import androidx.compose.ui.unit.dp
import io.github.mikamakescode.tudu.Tudu
import io.github.mikamakescode.tudu.data.Dates
import io.github.mikamakescode.tudu.data.Kitchen
import io.github.mikamakescode.tudu.data.KitchenState
import io.github.mikamakescode.tudu.data.Meal
import io.github.mikamakescode.tudu.data.ShopItem
import io.github.mikamakescode.tudu.data.ShopLine
import io.github.mikamakescode.tudu.data.SyncStatus
import io.github.mikamakescode.tudu.data.SyncWork
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import java.time.LocalDate
import io.github.mikamakescode.tudu.tr

/** Opens the Kitchen tab. */
val LocalOpenKitchen = compositionLocalOf<() -> Unit> { {} }

private fun say(context: Context, text: String) = Toast.makeText(context, text, Toast.LENGTH_SHORT).show()

/** Put lines on the shopping list. Without a connection they wait on the phone. */
fun toShopping(context: Context, items: List<ShopLine>, source: String = "") {
    if (items.isEmpty()) return
    Kitchen.add(items, source)
    Tudu.scope.launch(Dispatchers.Main) {
        if (Kitchen.flush(Tudu.api) == null) say(context, Kitchen.state.value.told())
        else {
            SyncWork.whenOnline(context)
            say(context, tr("Saved here. It goes on the list when there's a connection."))
        }
    }
}

/** What a meal, or the days ahead, need and the house lacks. PantryNanny works it out. */
private fun addMissing(context: Context, start: String, days: Int, meal: Meal? = null) {
    Tudu.scope.launch(Dispatchers.Main) {
        val error = Kitchen.change(Tudu.api) { Tudu.api.addMissing(start, days, meal?.id) }
        say(context, error ?: Kitchen.state.value.told())
    }
}

/** The 🛒 button for lines elsewhere in Tudu. Only there once PantryNanny is connected. */
@Composable
fun ToShopping(items: List<ShopLine>, source: String, label: String, modifier: Modifier = Modifier) {
    val kitchen by Kitchen.state.collectAsState()
    val hidden by Tudu.prefs.hiddenTabs.collectAsState()
    val context = LocalContext.current
    if (kitchen.connected && "kitchen" !in hidden && items.isNotEmpty()) PaperButton("🛒 $label", modifier = modifier) { toShopping(context, items, source) }
}

private fun slotName(slot: String) = when (slot) {
    "breakfast" -> tr("breakfast##meal")
    "lunch" -> tr("lunch##meal")
    "dinner" -> tr("dinner##meal")
    "snack" -> tr("snack##meal")
    else -> slot
}.replaceFirstChar { it.uppercase() }

/** One planned meal: what, how long it takes and what isn't in the house. */
@Composable
private fun MealLine(m: Meal, kitchen: KitchenState, slot: Boolean = false) {
    val paper = LocalPaper.current
    val context = LocalContext.current
    val uri = LocalUriHandler.current
    val buy = kitchen.toBuy(m)
    Row(Modifier.fillMaxWidth().padding(vertical = 6.dp), verticalAlignment = Alignment.CenterVertically) {
        val open = if (m.url.isEmpty()) Modifier else Modifier.clickable(onClickLabel = tr("Open the recipe in PantryNanny")) { runCatching { uri.openUri(m.url) } }
        Column(Modifier.weight(1f).then(open).padding(horizontal = 4.dp)) {
            EmojiText(m.title, style = Type.body, color = if (m.cooked) paper.muted else paper.text)
            val facts = listOfNotNull(slotName(m.slot).takeIf { slot }, Dates.duration(m.minutes), tr("cooked").takeIf { m.cooked }, m.note.takeIf { it.isNotBlank() })
            if (facts.isNotEmpty()) EmojiText(facts.joinToString(" · "), style = Type.small, color = paper.muted)
            if (buy.isNotEmpty()) Text(tr("Not in the house: {buy}", "buy" to buy.joinToString(tr(", "))), style = Type.small, color = paper.muted)
            else if (m.missing.isNotEmpty() && !m.cooked) Text(tr("What's missing is on the shopping list"), style = Type.small, color = paper.muted)
        }
        if (buy.isNotEmpty()) PaperButton(tr("🛒 Add"), modifier = Modifier.semantics { contentDescription = tr("Put what {title} needs on the shopping list", "title" to m.title) }) { addMissing(context, m.day, 1, m) }
        Spacer(Modifier.width(8.dp))
    }
}

// ---------- Today ----------

/** What's for dinner on a day, and today the way to the shopping list. */
fun LazyListScope.dinnerItems(kitchen: KitchenState, day: LocalDate) {
    val isToday = day == Dates.today()
    val dinners = kitchen.meals.filter { it.day == day.toString() && it.slot == "dinner" }
    if (!kitchen.connected || (!isToday && dinners.isEmpty())) return
    item("dinner-head") {
        val open = LocalOpenKitchen.current
        Row(Modifier.fillMaxWidth().padding(end = 8.dp), verticalAlignment = Alignment.CenterVertically) {
            SectionHead(tr("Dinner"), Modifier.weight(1f).clickable { open() })
            val n = kitchen.open.size
            if (isToday) PaperButton(if (n > 0) tr("🛒 {n} to buy", "n" to n) else tr("🛒 Shopping list"), modifier = Modifier.padding(top = 10.dp), onClick = open)
        }
    }
    items(dinners, key = { "dinner${it.id}" }) { m ->
        Column {
            MealLine(m, kitchen)
            HorizontalDivider(color = LocalPaper.current.rule)
        }
    }
    if (dinners.isEmpty()) item("dinner-none") {
        val uri = LocalUriHandler.current
        val paper = LocalPaper.current
        Text(
            kitchen.problem.ifEmpty { tr("Nothing planned. Tap to plan it in PantryNanny.") }, style = Type.small, color = paper.muted,
            modifier = Modifier.fillMaxWidth().clickable { runCatching { uri.openUri(kitchen.url + "/plan") } }.padding(horizontal = 4.dp, vertical = 12.dp),
        )
    }
}

// ---------- The Kitchen tab ----------

@Composable
fun KitchenScreen(status: SyncStatus, pending: Int, onSettings: () -> Unit) {
    val paper = LocalPaper.current
    val context = LocalContext.current
    val uri = LocalUriHandler.current
    val today = Dates.today()
    val kitchen by Kitchen.state.collectAsState()
    val unsent by Kitchen.unsent.collectAsState()
    var error by remember { mutableStateOf<String?>(null) }
    var asked by remember { mutableStateOf(false) }
    var editing by remember { mutableStateOf<ShopItem?>(null) }
    LaunchedEffect(Unit) {
        // Offline, what is kept on the phone will do.
        error = Kitchen.sync(Tudu.api)
        asked = true
    }

    Page(status, pending) {
        item("top") { TopButtons(left = { Highlighted(tr("Kitchen")) }, onSettings = onSettings) }
        if (!kitchen.connected) {
            item("none") {
                Text(
                    if (!asked) tr("Loading…") else error ?: tr("PantryNanny isn't connected yet. Connect it under Settings in TUDU on the web. Then tonight's dinner shows up in Today, and you get one shopping list here that meals, parties, projects and SHTF can all put things on."),
                    style = Type.body, color = paper.text, modifier = Modifier.padding(top = 12.dp, end = 8.dp),
                )
            }
            return@Page
        }
        val problem = kitchen.problem.ifEmpty { error?.let { tr("TUDU's server can't be reached just now.") } }
        if (problem != null) item("problem") { Text(tr("{problem} This is how it was last time.", "problem" to problem), style = Type.small, color = paper.danger, modifier = Modifier.padding(top = 6.dp, end = 8.dp)) }

        item("shop-head") { SectionHead(if (kitchen.open.isEmpty()) tr("Shopping list") else tr("Shopping list · {open} to buy", "open" to kitchen.open.size)) }
        item("shop-add") {
            QuickAdd(tr("2 l milk")) { text -> toShopping(context, text.lines().map { it.trim() }.filter { it.isNotEmpty() }.map { ShopLine(it.take(1000)) }) }
        }
        items(unsent.adds.flatMapIndexed { a, add -> add.items.mapIndexed { i, line -> "wait$a-$i" to line } }, key = { it.first }) { (_, line) ->
            Column(Modifier.fillMaxWidth().padding(start = 48.dp, top = 8.dp, bottom = 8.dp)) {
                EmojiText(listOf(line.amount, line.text).filter { it.isNotBlank() }.joinToString(" "), style = Type.body, color = paper.muted)
                Text(tr("Waiting for a connection"), style = Type.small, color = paper.muted)
            }
        }
        items(kitchen.items.sortedBy { it.checked }, key = { tickKey("shop", it.id, it.checked) }) { i -> ShopRow(i) { editing = i } }
        val ticked = kitchen.items.count { it.checked }
        if (kitchen.items.isEmpty()) item("shop-none") { Text(tr("Nothing to buy."), style = Type.small, color = paper.muted, modifier = Modifier.padding(vertical = 10.dp)) }
        if (ticked > 0) item("shop-clear") {
            PaperButton(tr("Clear the {count} ticked", "count" to ticked), modifier = Modifier.padding(top = 10.dp)) {
                Tudu.scope.launch(Dispatchers.Main) { Kitchen.change(Tudu.api) { Tudu.api.clearShopItems() }?.let { say(context, it) } }
            }
        }

        item("week-head") {
            Row(Modifier.fillMaxWidth().padding(end = 8.dp), verticalAlignment = Alignment.CenterVertically) {
                SectionHead(tr("This week"), Modifier.weight(1f))
                TextButton(onClick = { runCatching { uri.openUri(kitchen.url + "/plan") } }, modifier = Modifier.padding(top = 10.dp)) { Text(tr("Plan meals"), style = Type.small, color = paper.pen) }
            }
        }
        val days = (0L..6L).map { today.plusDays(it) }
        items(days, key = { "day$it" }) { d ->
            Column(Modifier.padding(end = 8.dp)) {
                Row(Modifier.fillMaxWidth().padding(vertical = 4.dp)) {
                    Text(
                        Dates.relative(d, today), modifier = Modifier.width(92.dp).padding(top = 9.dp),
                        style = Type.small.copy(fontWeight = if (d == today) FontWeight.SemiBold else FontWeight.Normal), color = if (d == today) paper.text else paper.muted,
                    )
                    Column(Modifier.weight(1f)) {
                        val meals = kitchen.meals.filter { it.day == d.toString() }
                        meals.forEach { MealLine(it, kitchen, slot = it.slot != "dinner") }
                        if (meals.isEmpty()) Text(tr("Nothing planned"), style = Type.small, color = paper.muted, modifier = Modifier.padding(horizontal = 4.dp, vertical = 9.dp))
                    }
                }
                HorizontalDivider(color = paper.rule)
            }
        }
        if (kitchen.meals.any { it.day in today.toString()..today.plusDays(6).toString() && kitchen.toBuy(it).isNotEmpty() }) item("week-missing") {
            PaperButton(tr("🛒 Add what's missing this week"), modifier = Modifier.padding(top = 10.dp)) { addMissing(context, today.toString(), 7) }
        }
    }
    editing?.let { ShopDialog(it) { editing = null } }
}

@Composable
private fun ShopRow(i: ShopItem, onOpen: () -> Unit) {
    val paper = LocalPaper.current
    val context = LocalContext.current
    Column {
        Row(Modifier.fillMaxWidth().padding(vertical = 2.dp), verticalAlignment = Alignment.CenterVertically) {
            Box(Modifier.semantics { contentDescription = tr("Got {title}", "title" to i.name) }) {
                TickBox(i.checked, 0) { Tudu.tickShopItem(context, i.id, !i.checked) }
            }
            Column(Modifier.weight(1f).clickable(onClickLabel = tr("Change"), onClick = onOpen).padding(horizontal = 4.dp, vertical = 8.dp)) {
                Row {
                    if (i.amount.isNotEmpty()) Text("${i.amount} ", style = Type.body.copy(fontWeight = FontWeight.Bold), color = if (i.checked) paper.muted else paper.text)
                    EmojiText(i.name, style = Type.body, color = if (i.checked) paper.muted else paper.text)
                }
                val about = listOf(i.store, i.note).filter { it.isNotBlank() }
                if (about.isNotEmpty()) EmojiText(about.joinToString(" · "), style = Type.small, color = paper.muted)
            }
        }
        HorizontalDivider(color = paper.rule)
    }
}

/** Write a line on the list differently, or take it off. */
@Composable
private fun ShopDialog(i: ShopItem, onDismiss: () -> Unit) {
    val paper = LocalPaper.current
    val scope = rememberCoroutineScope()
    var text by remember { mutableStateOf(i.text) }
    var busy by remember { mutableStateOf(false) }
    var error by remember { mutableStateOf<String?>(null) }
    fun go(call: suspend () -> KitchenState) {
        busy = true
        scope.launch {
            error = Kitchen.change(Tudu.api, call)
            busy = false
            if (error == null) onDismiss()
        }
    }
    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text(tr("On the shopping list")) },
        text = {
            Column {
                EmojiOutlinedField(
                    text, { text = it.take(200) }, Modifier.fillMaxWidth(), singleLine = true, label = { Text(tr("What, such as 2 l milk")) },
                    keyboardOptions = KeyboardOptions(capitalization = KeyboardCapitalization.Sentences),
                )
                error?.let { Text(it, style = Type.small, color = paper.danger, modifier = Modifier.padding(top = 8.dp)) }
            }
        },
        confirmButton = {
            TextButton(enabled = text.isNotBlank() && !busy, onClick = { if (text.trim() == i.text) onDismiss() else go { Tudu.api.changeShopItem(i.id, text.trim()) } }) { Text(if (busy) tr("Saving…") else tr("Save")) }
        },
        dismissButton = {
            Row {
                TextButton(enabled = !busy, onClick = { go { Tudu.api.deleteShopItem(i.id) } }) { Text(tr("Take it off"), color = paper.danger) }
                TextButton(onClick = onDismiss) { Text(tr("Cancel")) }
            }
        },
    )
}
