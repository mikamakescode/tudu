package io.github.mikamakescode.tudu.ui

import android.content.Intent
import io.github.mikamakescode.tudu.N_
import io.github.mikamakescode.tudu.dateFormat
import io.github.mikamakescode.tudu.I18n
import android.net.Uri
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.imePadding
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.ModalBottomSheet
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Text
import androidx.compose.material3.rememberModalBottomSheetState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateListOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalUriHandler
import androidx.compose.ui.text.font.FontStyle
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import io.github.mikamakescode.tudu.Tudu
import io.github.mikamakescode.tudu.data.Dates
import io.github.mikamakescode.tudu.data.PrepContact
import io.github.mikamakescode.tudu.data.PrepItem
import io.github.mikamakescode.tudu.data.PrepText
import io.github.mikamakescode.tudu.data.Prepare
import io.github.mikamakescode.tudu.data.SyncStatus
import kotlinx.coroutines.launch
import kotlinx.serialization.json.JsonNull
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.buildJsonArray
import kotlinx.serialization.json.buildJsonObject
import kotlinx.serialization.json.put
import java.time.LocalDate
import java.time.format.DateTimeFormatter
import java.util.Locale
import io.github.mikamakescode.tudu.tr

private val SOON = Color(0xFFD08A12)
private val dateFmt = if (I18n.lang == "en") DateTimeFormatter.ofPattern("d MMM yyyy", Locale.ENGLISH) else dateFormat(N_("d MMM yyyy##date"))
/** What to buy: the same again when it's about to expire, otherwise what's short of the target. */
private fun toBuy(it: PrepItem): io.github.mikamakescode.tudu.data.ShopLine {
    val short = if (it.status.isNotEmpty()) it.amount else it.target?.let { t -> t - (it.amount ?: 0.0) }
    return io.github.mikamakescode.tudu.data.ShopLine(it.title, if (short != null && short > 0 && it.unit != "kr") "%.1f".format(java.util.Locale.ROOT, short).removeSuffix(".0") + " ${it.unit}" else "")
}

private fun dateLabel(d: String?) = Dates.parse(d)?.format(dateFmt) ?: ""

@Composable
private fun Modifier.card(danger: Boolean = false): Modifier {
    val paper = LocalPaper.current
    val shape = RoundedCornerShape(12.dp)
    return this.fillMaxWidth().padding(end = 8.dp, top = 6.dp, bottom = 6.dp).clip(shape).background(paper.surface)
        .border(BorderStroke(1.dp, if (danger) paper.danger else paper.border), shape).padding(14.dp)
}

@Composable
private fun Tag(text: String, color: Color? = null) {
    val paper = LocalPaper.current
    Text(
        text, style = Type.small.copy(fontSize = 12.sp), color = color ?: paper.muted,
        modifier = Modifier.clip(RoundedCornerShape(50)).background((color ?: paper.border).copy(alpha = if (color != null) 0.15f else 0.6f))
            .padding(horizontal = 8.dp, vertical = 2.dp),
    )
}

@Composable
private fun CardTitle(text: String, end: String = "") {
    val paper = LocalPaper.current
    Row(Modifier.fillMaxWidth().padding(bottom = 6.dp), verticalAlignment = Alignment.CenterVertically) {
        Text(text, style = Type.heading.copy(fontSize = 20.sp, lineHeight = 24.sp), color = paper.text, modifier = Modifier.weight(1f))
        if (end.isNotEmpty()) Text(end, style = Type.handSmall, color = paper.pen)
    }
}

@Composable
private fun Stepper(label: String, value: Int, min: Int, onChange: (Int) -> Unit) {
    val paper = LocalPaper.current
    Row(Modifier.fillMaxWidth().padding(vertical = 2.dp), verticalAlignment = Alignment.CenterVertically) {
        Text(label, style = Type.body, color = paper.text, modifier = Modifier.weight(1f))
        PaperButton(text = "−", onClick = { if (value > min) onChange(value - 1) })
        Text("$value", style = Type.heading.copy(fontSize = 20.sp), color = paper.text, modifier = Modifier.widthIn(min = 40.dp).padding(horizontal = 12.dp))
        PaperButton(text = "+", onClick = { onChange(value + 1) })
    }
}

@OptIn(ExperimentalLayoutApi::class)
@Composable
fun PrepareScreen(status: SyncStatus, outbox: Int, onSettings: () -> Unit) {
    val paper = LocalPaper.current
    val context = LocalContext.current
    val uri = LocalUriHandler.current
    val scope = rememberCoroutineScope()
    val data by Tudu.prepare.state.collectAsState()
    var error by remember { mutableStateOf<String?>(null) }
    var editing by remember { mutableStateOf<Long?>(null) }
    var numbers by remember { mutableStateOf(false) }
    var adding by remember { mutableStateOf<String?>(null) }
    val openGuide = remember { mutableStateListOf<String>() }
    val showHidden = remember { mutableStateListOf<String>() }
    LaunchedEffect(Unit) {
        runCatching { Tudu.prepare.load() }.onFailure { if (Tudu.prepare.state.value == null) error = it.message ?: tr("Couldn't reach the server") }
    }

    fun change(reminders: Boolean = false, block: suspend () -> Prepare) = scope.launch {
        error = null
        try {
            Tudu.prepare.set(block())
            if (reminders) Tudu.syncNow(context)
        } catch (e: Exception) {
            error = e.message ?: tr("Couldn't reach the server")
        }
    }
    fun update(it: PrepItem, reminders: Boolean = false, fields: JsonObject) = change(reminders) { Tudu.api.updatePrepItem(it.id, fields) }

    Page(status, outbox) {
        item("top") { TopButtons(left = { Highlighted("SHTF") }, onSettings = onSettings) }
        item("head") {
            Text(tr("Your home preparedness: manage on your own for three days if a crisis hits."), style = Type.small, color = paper.muted, modifier = Modifier.padding(top = 4.dp, bottom = 4.dp))
        }
        error?.let { e -> item("err") { Text(e, style = Type.small, color = paper.danger, modifier = Modifier.padding(vertical = 6.dp)) } }
        val d = data ?: return@Page
        val h = d.household

        item("progress") {
            Column(Modifier.card()) {
                Text(tr("{count} of {count2} ready", "count" to d.progress.done, "count2" to d.progress.total), style = Type.hand, color = paper.pen)
                LinearProgressIndicator(
                    progress = { if (d.progress.total == 0) 0f else d.progress.done.toFloat() / d.progress.total },
                    modifier = Modifier.fillMaxWidth().padding(vertical = 8.dp).height(6.dp).clip(RoundedCornerShape(3.dp)),
                    color = paper.pen, trackColor = paper.border, drawStopIndicator = {},
                )
                Text(d.intro, style = Type.small, color = paper.muted)
            }
        }
        item("household") {
            Column(Modifier.card()) {
                CardTitle(tr("Your household"))
                Stepper(tr("People"), h.people, 1) { n -> change { Tudu.api.saveHousehold(buildJsonObject { put("people", n) }) } }
                Stepper(tr("Pets"), h.pets, 0) { n -> change { Tudu.api.saveHousehold(buildJsonObject { put("pets", n) }) } }
                Text(tr("Remind me to swap things"), style = Type.small, color = paper.muted, modifier = Modifier.padding(top = 8.dp, bottom = 4.dp))
                FlowRow(horizontalArrangement = Arrangement.spacedBy(6.dp), verticalArrangement = Arrangement.spacedBy(6.dp)) {
                    listOf(7, 14, 30, 60).forEach { days ->
                        PaperButton(text = tr("{min} days before", "min" to days), selected = h.remind_days == days, onClick = {
                            change(reminders = true) { Tudu.api.saveHousehold(buildJsonObject { put("remind_days", days) }) }
                        })
                    }
                }
                Text(if (h.people == 1) tr("Amounts are worked out for {people} person for three days.", "people" to h.people) else tr("Amounts are worked out for {people} people for three days.", "people" to h.people), style = Type.small, color = paper.muted, modifier = Modifier.padding(top = 8.dp))
            }
        }
        val attention = d.sections.filter { it.applies }.flatMap { s -> s.items.filter { it.status.isNotEmpty() && !it.hidden } }
        if (attention.isNotEmpty()) item("attention") {
            Column(Modifier.card(danger = true)) {
                CardTitle(tr("Needs swapping"))
                attention.forEach { it ->
                    Row(Modifier.fillMaxWidth().clickable { editing = it.id }.padding(vertical = 6.dp), verticalAlignment = Alignment.CenterVertically) {
                        Text(it.title, style = Type.body, color = paper.text, modifier = Modifier.weight(1f))
                        Tag((if (it.status == "expired") tr("Expired") + " " else tr("Expires") + " ") + dateLabel(it.expires), if (it.status == "expired") paper.danger else SOON)
                    }
                }
                ToShopping(attention.map(::toBuy), "SHTF", tr("These to the shopping list"), Modifier.padding(top = 6.dp))
            }
        }

        d.sections.filter { it.applies }.forEach { s ->
            item("s" + s.key) {
                val hidden = s.items.count { it.hidden }
                val shown = s.items.filter { !it.hidden || s.key in showHidden }.sortedBy { it.have }
                Column(Modifier.card()) {
                    CardTitle("${s.icon}  ${s.title}", "${s.items.count { it.have && !it.hidden }}/${s.items.size - hidden}")
                    if (s.intro.isNotEmpty()) Text(s.intro, style = Type.small, color = paper.muted, modifier = Modifier.padding(bottom = 4.dp))
                    shown.forEach { it ->
                        Box(Modifier.fillMaxWidth().height(1.dp).background(paper.rule))
                        Row(Modifier.fillMaxWidth().clickable { editing = it.id }, verticalAlignment = Alignment.CenterVertically) {
                            TickBox(it.have, 0) { update(it, fields = buildJsonObject { put("have", !it.have) }) }
                            Column(Modifier.weight(1f).padding(vertical = 8.dp)) {
                                Text(it.title, style = Type.body, color = if (it.have || it.hidden) paper.muted else paper.text)
                                val tags = it.target != null || it.expires != null || it.check_months > 0 || it.custom || it.hidden
                                if (tags) FlowRow(Modifier.padding(top = 3.dp), horizontalArrangement = Arrangement.spacedBy(5.dp), verticalArrangement = Arrangement.spacedBy(4.dp)) {
                                    if (it.target != null) Tag(if (it.amount != null) tr("{done} of {count}", "done" to PrepText.qty(it.amount, it.unit), "count" to PrepText.qty(it.target, it.unit)) else tr("Need {target}", "target" to PrepText.qty(it.target, it.unit)), paper.text)
                                    if (it.expires != null) Tag(tr("Best before {expires}", "expires" to dateLabel(it.expires)), when (it.status) { "expired" -> paper.danger; "soon" -> SOON; else -> null })
                                    if (it.check_months > 0) Tag(tr("Check {name}", "name" to PrepText.every(it.check_months).lowercase()))
                                    if (it.custom) Tag(tr("Your own"))
                                    if (it.hidden) Tag(tr("Hidden"))
                                }
                            }
                        }
                    }
                    Box(Modifier.fillMaxWidth().height(1.dp).background(paper.rule))
                    Row(Modifier.padding(top = 4.dp), verticalAlignment = Alignment.CenterVertically) {
                        Text(tr("+ Add your own"), style = Type.small, color = paper.muted, modifier = Modifier.clickable { adding = s.key }.padding(vertical = 8.dp))
                        Spacer(Modifier.weight(1f))
                        if (hidden > 0) Text(
                            if (s.key in showHidden) tr("Hide the ones that don't apply") else tr("Show {hidden} hidden", "hidden" to hidden),
                            style = Type.small, color = paper.muted,
                            modifier = Modifier.clickable { if (s.key in showHidden) showHidden.remove(s.key) else showHidden.add(s.key) }.padding(vertical = 8.dp),
                        )
                    }
                }
            }
        }

        item("own") {
            Column(Modifier.card()) {
                CardTitle(tr("Your numbers and plan"))
                val filled = h.contacts.filter { it.number.isNotBlank() }
                if (filled.isEmpty()) Text(tr("Write down the numbers you'd need if the internet is down. They stay on this phone."), style = Type.small, color = paper.muted)
                filled.forEach { c ->
                    Row(Modifier.fillMaxWidth().clickable { context.startActivity(Intent(Intent.ACTION_DIAL, Uri.parse("tel:" + c.number.filter { ch -> ch.isDigit() || ch == '+' }))) }.padding(vertical = 6.dp)) {
                        Text(c.number, style = Type.body.copy(fontWeight = FontWeight.Bold), color = paper.pen, modifier = Modifier.width(130.dp))
                        Text(c.name, style = Type.body, color = paper.text)
                    }
                }
                if (h.p4.isNotBlank()) Text("📻 ${h.p4}", style = Type.body, color = paper.text, modifier = Modifier.padding(top = 6.dp))
                if (h.plan.isNotBlank()) Text(h.plan, style = Type.small, color = paper.text, modifier = Modifier.padding(top = 6.dp))
                Spacer(Modifier.height(8.dp))
                PaperButton(text = tr("Edit"), onClick = { numbers = true })
            }
        }
        item("numbers") {
            Column(Modifier.card()) {
                CardTitle(tr("Important numbers"))
                d.numbers.forEach { n ->
                    Row(Modifier.fillMaxWidth().clickable { context.startActivity(Intent(Intent.ACTION_DIAL, Uri.parse("tel:" + n.number.replace(" ", "")))) }.padding(vertical = 6.dp)) {
                        Text(n.number, style = Type.body.copy(fontWeight = FontWeight.Bold), color = paper.pen, modifier = Modifier.width(130.dp))
                        Column(Modifier.weight(1f)) {
                            Text(n.name, style = Type.body, color = paper.text)
                            if (n.note.isNotEmpty()) Text(n.note, style = Type.small, color = paper.muted)
                        }
                    }
                }
                Text(tr("Forberedt på kriser, page 20–21."), style = Type.small, color = paper.muted, modifier = Modifier.padding(top = 4.dp))
            }
        }
        item("guidehead") { Text(tr("What to do if…"), style = Type.hand, color = paper.pen, modifier = Modifier.padding(top = 14.dp, bottom = 4.dp)) }
        d.guide.forEach { g ->
            item("g" + g.key) {
                val open = g.key in openGuide
                Column(Modifier.card().clickable { if (open) openGuide.remove(g.key) else openGuide.add(g.key) }) {
                    Text((if (open) "▾ " else "▸ ") + g.title, style = Type.body.copy(fontWeight = FontWeight.SemiBold), color = paper.text)
                    if (open) {
                        g.lines.forEach { l -> Text(l, style = Type.small, color = paper.text, modifier = Modifier.padding(top = 8.dp)) }
                        g.page?.let { Text(tr("Forberedt på kriser, page {page}.", "page" to it), style = Type.small, color = paper.muted, modifier = Modifier.padding(top = 8.dp)) }
                    }
                }
            }
        }
        item("source") {
            Column(Modifier.padding(top = 14.dp, end = 8.dp)) {
                Text(
                    tr("From the Danish authorities' pamphlet “{source}” ({publisher}, {year}, ISBN {isbn}), in English. The advice is a guide: fit it to your household.", "source" to d.source.title, "publisher" to d.source.publisher, "year" to d.source.year, "isbn" to d.source.isbn),
                    style = Type.small.copy(fontStyle = FontStyle.Italic), color = paper.muted,
                )
                d.source.links.forEach { l ->
                    Text(l.title, style = Type.small, color = paper.pen, modifier = Modifier.clickable { runCatching { uri.openUri(l.url) } }.padding(vertical = 6.dp))
                }
            }
        }
    }

    val item = data?.sections?.flatMap { it.items }?.find { it.id == editing }
    if (item != null) PrepItemSheet(item, data!!.household.remind_days, onDismiss = { editing = null }, onChange = { fields, reminders -> update(item, reminders, fields) },
        onDelete = { editing = null; change(reminders = true) { Tudu.api.deletePrepItem(item.id) } })
    if (numbers && data != null) NumbersSheet(data!!, onDismiss = { numbers = false }) { fields ->
        numbers = false
        change { Tudu.api.saveHousehold(fields) }
    }
    adding?.let { section ->
        AddOwnSheet(onDismiss = { adding = null }) { title ->
            adding = null
            change { Tudu.api.addPrepItem(section, title) }
        }
    }
}

@OptIn(ExperimentalMaterial3Api::class, ExperimentalLayoutApi::class)
@Composable
private fun PrepItemSheet(item: PrepItem, remindDays: Int, onDismiss: () -> Unit, onChange: (JsonObject, Boolean) -> Unit, onDelete: () -> Unit) {
    val paper = LocalPaper.current
    val context = LocalContext.current
    var amount by remember(item.id) { mutableStateOf(item.amount?.let { a -> PrepText.qty(a, "").trim() } ?: "") }
    var note by remember(item.id) { mutableStateOf(item.note) }
    fun saveText() {
        val a = amount.replace(',', '.').toDoubleOrNull()
        val fields = buildJsonObject {
            if (item.unit.isNotEmpty() && a != item.amount) { if (a == null) put("amount", JsonNull) else put("amount", a) }
            if (note.trim() != item.note) put("note", note.trim())
        }
        if (fields.isNotEmpty()) onChange(fields, false)
    }
    ModalBottomSheet(onDismissRequest = { saveText(); onDismiss() }, sheetState = rememberModalBottomSheetState(skipPartiallyExpanded = true), containerColor = paper.surface) {
        Column(Modifier.verticalScroll(rememberScrollState()).padding(horizontal = 20.dp).padding(bottom = 24.dp).navigationBarsPadding().imePadding()) {
            Text(item.title, style = Type.heading, color = paper.text)
            if (item.detail.isNotEmpty()) Text(item.detail, style = Type.body, color = paper.text, modifier = Modifier.padding(top = 8.dp))
            if (item.hint.isNotEmpty()) Text(tr("Per person: {per_person} ({hint}).", "per_person" to PrepText.qty(item.per_person, item.unit), "hint" to item.hint), style = Type.small, color = paper.muted, modifier = Modifier.padding(top = 6.dp))
            if (item.target != null) Text(tr("For your household: {qty}.", "qty" to PrepText.qty(item.target, item.unit)), style = Type.small.copy(fontWeight = FontWeight.SemiBold), color = paper.text, modifier = Modifier.padding(top = 4.dp))
            if (item.unit.isNotEmpty()) OutlinedTextField(
                amount, { v -> amount = v }, label = { Text(tr("You have ({unit})", "unit" to item.unit)) }, singleLine = true,
                keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Decimal), modifier = Modifier.fillMaxWidth().padding(top = 12.dp),
            )
            Text(tr("Best before"), style = Type.label, color = paper.muted, modifier = Modifier.padding(top = 14.dp, bottom = 6.dp))
            Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                PaperButton(text = if (item.expires != null) dateLabel(item.expires) else tr("Set a date"), selected = item.status.isNotEmpty(), onClick = {
                    pickDate(context, Dates.parse(item.expires) ?: LocalDate.now().plusMonths(6)) { d -> onChange(buildJsonObject { put("expires", d.toString()) }, true) }
                })
                if (item.expires != null) PaperButton(text = tr("Clear"), onClick = { onChange(buildJsonObject { put("expires", JsonNull) }, true) })
            }
            if (item.expires != null) Text(tr("A task to swap it comes {remind_days} days before the date.", "remind_days" to remindDays), style = Type.small, color = paper.muted, modifier = Modifier.padding(top = 4.dp))
            Text(tr("Check it"), style = Type.label, color = paper.muted, modifier = Modifier.padding(top = 14.dp, bottom = 6.dp))
            FlowRow(horizontalArrangement = Arrangement.spacedBy(6.dp), verticalArrangement = Arrangement.spacedBy(6.dp)) {
                listOf(0, 1, 3, 6, 12).forEach { m ->
                    PaperButton(text = PrepText.every(m), selected = item.check_months == m, onClick = { onChange(buildJsonObject { put("check_months", m) }, true) })
                }
            }
            EmojiOutlinedField(note, { v -> note = v }, label = { Text(tr("Note")) }, placeholder = { Text(tr("Where it's kept, brand…")) },
                modifier = Modifier.fillMaxWidth().padding(top = 12.dp))
            ToShopping(listOf(toBuy(item)), "SHTF", tr("To the shopping list"), Modifier.padding(top = 14.dp))
            Row(Modifier.fillMaxWidth().padding(top = 16.dp), verticalAlignment = Alignment.CenterVertically) {
                item.page?.let { p -> Text(tr("Forberedt på kriser, page {page}", "page" to p), style = Type.small, color = paper.muted, modifier = Modifier.weight(1f)) } ?: Spacer(Modifier.weight(1f))
                if (item.custom) PaperButton(text = tr("Delete"), onClick = onDelete)
                else PaperButton(text = if (item.hidden) tr("Show it again") else tr("Doesn't apply to us"), onClick = { onChange(buildJsonObject { put("hidden", !item.hidden) }, true) })
            }
        }
    }
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
private fun NumbersSheet(d: Prepare, onDismiss: () -> Unit, onSave: (JsonObject) -> Unit) {
    val paper = LocalPaper.current
    val contacts = remember { mutableStateListOf<PrepContact>().apply { addAll(d.household.contacts) } }
    var p4 by remember { mutableStateOf(d.household.p4) }
    var plan by remember { mutableStateOf(d.household.plan) }
    ModalBottomSheet(onDismissRequest = onDismiss, sheetState = rememberModalBottomSheetState(skipPartiallyExpanded = true), containerColor = paper.surface) {
        Column(Modifier.verticalScroll(rememberScrollState()).padding(horizontal = 20.dp).padding(bottom = 24.dp).navigationBarsPadding().imePadding()) {
            Text(tr("Your numbers and plan"), style = Type.heading, color = paper.text)
            contacts.forEachIndexed { i, c ->
                Row(Modifier.padding(top = 8.dp), horizontalArrangement = Arrangement.spacedBy(6.dp), verticalAlignment = Alignment.CenterVertically) {
                    EmojiOutlinedField(c.name, { v -> contacts[i] = c.copy(name = v) }, label = { Text(tr("Who")) }, singleLine = true, modifier = Modifier.weight(1f))
                    OutlinedTextField(c.number, { v -> contacts[i] = c.copy(number = v) }, label = { Text(tr("Number")) }, singleLine = true,
                        keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Phone), modifier = Modifier.weight(1f))
                    Text("×", style = Type.heading, color = paper.muted, modifier = Modifier.clickable { contacts.removeAt(i) }.padding(6.dp))
                }
            }
            PaperButton(text = tr("+ Add a number"), modifier = Modifier.padding(top = 8.dp), onClick = { contacts.add(PrepContact()) })
            EmojiOutlinedField(p4, { p4 = it }, label = { Text(tr("Your P4 channel on FM")) }, placeholder = { Text(tr("e.g. P4 København 96.5 MHz")) },
                singleLine = true, modifier = Modifier.fillMaxWidth().padding(top = 12.dp))
            Text(tr("Find it on kriseinformation.dk before a crisis."), style = Type.small, color = paper.muted)
            EmojiOutlinedField(plan, { plan = it }, label = { Text(tr("Your plan")) }, placeholder = { Text(tr("Medicine and doses, aids, who helps whom, where you meet…")) },
                minLines = 4, modifier = Modifier.fillMaxWidth().padding(top = 12.dp))
            PaperButton(text = tr("Save"), selected = true, modifier = Modifier.padding(top = 16.dp), onClick = {
                onSave(buildJsonObject {
                    put("contacts", buildJsonArray { contacts.forEach { c -> add(buildJsonObject { put("name", c.name.trim()); put("number", c.number.trim()) }) } })
                    put("p4", p4.trim())
                    put("plan", plan.trim())
                })
            })
        }
    }
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
private fun AddOwnSheet(onDismiss: () -> Unit, onAdd: (String) -> Unit) {
    val paper = LocalPaper.current
    var title by remember { mutableStateOf("") }
    ModalBottomSheet(onDismissRequest = onDismiss, containerColor = paper.surface) {
        Column(Modifier.padding(horizontal = 20.dp).padding(bottom = 24.dp).navigationBarsPadding().imePadding()) {
            Text(tr("Add your own"), style = Type.heading, color = paper.text)
            EmojiOutlinedField(title, { title = it }, label = { Text(tr("What")) }, singleLine = true, modifier = Modifier.fillMaxWidth().padding(top = 8.dp))
            PaperButton(text = tr("Add"), selected = true, modifier = Modifier.padding(top = 12.dp), onClick = { if (title.isNotBlank()) onAdd(title.trim()) })
        }
    }
}
