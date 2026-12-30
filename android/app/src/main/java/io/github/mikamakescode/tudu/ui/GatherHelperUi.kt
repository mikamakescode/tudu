package io.github.mikamakescode.tudu.ui

import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.lazy.LazyListScope
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.KeyboardActions
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.SpanStyle
import androidx.compose.ui.text.buildAnnotatedString
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.text.input.KeyboardCapitalization
import androidx.compose.ui.text.style.TextDecoration
import androidx.compose.ui.text.withStyle
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import io.github.mikamakescode.tudu.Tudu
import io.github.mikamakescode.tudu.data.Dates
import io.github.mikamakescode.tudu.data.EventDraft
import io.github.mikamakescode.tudu.data.Gather
import io.github.mikamakescode.tudu.data.Gathering
import io.github.mikamakescode.tudu.data.GatheringPart
import io.github.mikamakescode.tudu.data.HelperAnswer
import io.github.mikamakescode.tudu.data.HelperMessage
import io.github.mikamakescode.tudu.data.Proposal
import io.github.mikamakescode.tudu.data.json
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.launch
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.encodeToJsonElement
import java.time.LocalTime
import io.github.mikamakescode.tudu.tr

/** What [TalkBox] shows: a talk about an event, or about the day (see [DayHelper]). */
interface Conversation {
    val messages: List<HelperMessage>
    val choices: List<String>
    val busy: HelperTalk.Busy
    val error: String?
    fun say(text: String)
    fun retry()
}

/** One conversation with the helper: about a new event ([id] is null), or about one that is being planned. */
class HelperTalk(private val id: Long? = null) : Conversation {
    enum class Busy { No, Asking, Drafting }

    override var messages by mutableStateOf(opening())
    override var choices by mutableStateOf<List<String>>(emptyList())
    override var busy by mutableStateOf(Busy.No)
    override var error by mutableStateOf<String?>(null)
    var event by mutableStateOf(EventDraft())
    var parts by mutableStateOf<List<String>>(emptyList())
    var proposals by mutableStateOf<List<Proposal>>(emptyList())
    /** Which of the proposals to leave out. */
    var left by mutableStateOf<Set<Int>>(emptySet())
    /** What puts the plan back as it was, after using some of them. */
    var undo by mutableStateOf<List<Proposal>>(emptyList())
    private var drafting = false
    /** Counts up when the person starts again, so that a late answer to the old conversation is dropped. */
    private var round = 0

    private fun opening() = if (id == null) listOf(HelperMessage(false, tr("What are you planning?"))) else emptyList()

    val started get() = messages.any { it.me }
    val chosen get() = proposals.filterIndexed { i, _ -> i !in left }

    fun restart() {
        round++
        messages = opening()
        choices = emptyList()
        busy = Busy.No
        error = null
        event = EventDraft()
        parts = emptyList()
        putAway()
        undo = emptyList()
    }

    fun putAway() {
        proposals = emptyList()
        left = emptySet()
    }

    override fun say(text: String) {
        if (text.isBlank() || busy != Busy.No) return
        messages = messages + HelperMessage(true, text.trim().take(4000))
        go(proposals.isNotEmpty())
    }

    override fun retry() = go(drafting)

    /** Get on with it; [draft] for the whole plan of a new event, or for another go at it. */
    fun go(draft: Boolean) {
        val now = round
        drafting = draft
        error = null
        choices = emptyList()
        undo = emptyList()
        busy = if (draft && id == null) Busy.Drafting else Busy.Asking
        // It goes on when you look at something else in the meantime.
        scope.launch {
            try {
                val a = Tudu.api.askGatherHelper(ask(draft))
                if (now != round) return@launch
                busy = Busy.No
                if (take(a, draft)) go(true)
            } catch (e: CancellationException) {
                throw e
            } catch (e: Exception) {
                if (now == round) {
                    error = said(e)
                    busy = Busy.No
                }
            }
        }
    }

    private fun ask(draft: Boolean): JsonObject {
        val talk = "messages" to json.encodeToJsonElement(messages.takeLast(40))
        return if (id != null) body(talk, "gathering_id" to id)
        else body(talk, "event" to json.encodeToJsonElement(event), "draft" to draft, "plan" to json.encodeToJsonElement(if (draft) chosen else emptyList()))
    }

    /** True when there is enough to draft a plan. */
    internal fun take(a: HelperAnswer, draft: Boolean): Boolean {
        if (a.say.isNotBlank()) messages = messages + HelperMessage(false, a.say)
        choices = a.choices
        if (id == null) event = a.event
        if (id == null && !draft) return a.enough
        parts = a.parts
        proposals = a.proposals
        // Taking something away is never the default.
        left = a.proposals.indices.filter { a.proposals[it].op == "remove" }.toSet()
        return false
    }

    companion object {
        private val scope = CoroutineScope(SupervisorJob() + Dispatchers.Main)

        /** Whether there is an AI server to ask; null until we know. */
        var ready by mutableStateOf<Boolean?>(null)

        /** Kept while the app is open, so you can look something up and come back. */
        var start = HelperTalk()
            private set
        private val talks = mutableMapOf<Long, HelperTalk>()

        fun about(id: Long) = talks.getOrPut(id) { HelperTalk(id) }

        suspend fun load() {
            ready = try {
                Tudu.api.gatherHelper().ready
            } catch (e: CancellationException) {
                throw e
            } catch (_: Exception) {
                ready ?: false
            }
        }

        /** On logging out: the next person on this phone mustn't see them. */
        fun clear() {
            start.restart()
            start = HelperTalk()
            talks.values.forEach { it.restart() }
            talks.clear()
            ready = null
        }
    }
}

@Composable
internal fun HelperCard(content: @Composable () -> Unit) {
    val paper = LocalPaper.current
    val shape = RoundedCornerShape(12.dp)
    Column(
        Modifier.fillMaxWidth().padding(end = 8.dp, top = 6.dp, bottom = 10.dp).clip(shape).background(paper.surface).border(BorderStroke(1.dp, paper.border), shape).padding(14.dp),
        verticalArrangement = Arrangement.spacedBy(10.dp),
    ) { content() }
}

/** What was said, answers to tap, and a line to write on. */
@Composable
internal fun TalkBox(talk: Conversation, placeholder: String) {
    val paper = LocalPaper.current
    var words by rememberSaveable { mutableStateOf("") }
    fun send(text: String) {
        if (text.isBlank() || talk.busy != HelperTalk.Busy.No) return
        words = ""
        talk.say(text)
    }
    talk.messages.forEachIndexed { i, m ->
        if (m.me) Box(Modifier.fillMaxWidth(), contentAlignment = Alignment.CenterEnd) {
            EmojiText(
                m.text, style = Type.body, color = paper.text,
                modifier = Modifier.padding(start = 40.dp).widthIn(max = 420.dp).clip(RoundedCornerShape(14.dp, 14.dp, 4.dp, 14.dp)).background(paper.surface2).padding(horizontal = 13.dp, vertical = 8.dp),
            )
        }
        else if (i == 0) Text(m.text, style = Type.hand.copy(fontSize = 27.sp, lineHeight = 32.sp), color = paper.pen)
        else EmojiText(m.text, style = Type.body, color = paper.text)
    }
    when (talk.busy) {
        HelperTalk.Busy.No -> {}
        HelperTalk.Busy.Asking -> Text(tr("Thinking…"), style = Type.body, color = paper.muted)
        HelperTalk.Busy.Drafting -> Text(tr("Drafting your plan. This can take a minute or two…"), style = Type.body, color = paper.muted)
    }
    talk.error?.let {
        Text(it, style = Type.small, color = paper.danger)
        PaperButton(tr("Try again")) { talk.retry() }
    }
    if (talk.choices.isNotEmpty() && talk.busy == HelperTalk.Busy.No) Bubbles(talk.choices, ::send)
    Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(8.dp)) {
        EmojiOutlinedField(
            words, { words = it }, Modifier.weight(1f), placeholder = { Text(placeholder, style = Type.body, color = paper.muted) }, maxLines = 5,
            keyboardOptions = KeyboardOptions(capitalization = KeyboardCapitalization.Sentences, imeAction = ImeAction.Send),
            keyboardActions = KeyboardActions(onSend = { send(words) }),
        )
        PaperButton(tr("Send"), selected = words.isNotBlank() && talk.busy == HelperTalk.Busy.No) { send(words) }
    }
}

/** Things to say with one tap. */
@Composable
internal fun Bubbles(list: List<String>, onPick: (String) -> Unit) {
    val paper = LocalPaper.current
    val shape = RoundedCornerShape(50)
    FlowRow(horizontalArrangement = Arrangement.spacedBy(6.dp), verticalArrangement = Arrangement.spacedBy(6.dp)) {
        list.forEach {
            Text(it, style = Type.small, color = paper.text, modifier = Modifier.clip(shape).border(BorderStroke(1.5.dp, paper.borderStrong), shape).clickable { onPick(it) }.padding(horizontal = 14.dp, vertical = 10.dp))
        }
    }
}

private val PART_NAMES = mapOf(
    "event" to tr("The event"), "tasks" to tr("To do"), "moments" to tr("Programme"), "dishes" to tr("Menu"), "supplies" to tr("To get and bring"), "packing" to tr("Packing list"), "costs" to tr("Budget and bookings"),
)

/** What the helper suggests, line by line. Untick what you don't want. */
private fun LazyListScope.proposals(talk: HelperTalk) {
    talk.proposals.withIndex().groupBy { (_, p) -> if (p.part == "checks") tr("Checklist: {list}", "list" to p.list) else PART_NAMES[p.part] ?: p.part }.forEach { (name, rows) ->
        val ids = rows.map { it.index }.toSet()
        val all = ids.none { it in talk.left }
        item("ph$name") {
            val paper = LocalPaper.current
            Row(Modifier.fillMaxWidth().padding(top = 12.dp, end = 12.dp), verticalAlignment = Alignment.CenterVertically) {
                TickBox(all, 0) { talk.left = if (all) talk.left + ids else talk.left - ids }
                Text(name, style = Type.body.copy(fontWeight = FontWeight.SemiBold), color = paper.text, modifier = Modifier.weight(1f).padding(horizontal = 4.dp))
                Text(tr("{done} of {count}", "done" to ids.count { it !in talk.left }, "count" to ids.size), style = Type.small, color = paper.muted)
            }
        }
        items(rows, key = { "pr${it.index}" }) { (i, p) ->
            val paper = LocalPaper.current
            val off = i in talk.left
            fun flip() { talk.left = if (off) talk.left - i else talk.left + i }
            Line(onClick = ::flip) {
                TickBox(!off, 0, onToggle = ::flip)
                Column(Modifier.weight(1f).padding(start = 4.dp, end = 12.dp)) {
                    val what = when (p.op) { "change" -> tr("Change") + ": "; "remove" -> tr("Remove") + ": "; else -> "" }
                    EmojiText(what + p.text, style = Type.body, color = if (off) paper.muted else if (p.op == "remove") paper.danger else paper.text)
                    val detail = p.words(p.detail)
                    if (p.op == "change" && p.before.isNotBlank()) Text(
                        buildAnnotatedString {
                            withStyle(SpanStyle(textDecoration = TextDecoration.LineThrough)) { append(p.words(p.before)) }
                            append(" → $detail")
                        },
                        style = Type.small, color = paper.muted,
                    )
                    else if (detail.isNotBlank()) EmojiText(detail, style = Type.small, color = paper.muted)
                }
            }
        }
    }
}

/** Days are sent as 2027-02-06. */
private fun Proposal.words(s: String) =
    if (part != "event") s else Regex("\\d{4}-\\d\\d-\\d\\d").replace(s) { Dates.parse(it.value)?.let { d -> Dates.monthDay(d) } ?: it.value }

// ---------- A new event ----------

/** A new event starts with a question. The helper asks on until it can draft a plan, and you pick what to keep. */
internal fun LazyListScope.startPart(talk: HelperTalk, saving: Boolean, onMyself: () -> Unit, onCreate: () -> Unit) {
    val drafted = talk.proposals.isNotEmpty()
    item("talk") {
        HelperCard {
            TalkBox(talk, if (drafted) tr("Anything to change?") else if (talk.started) tr("Your answer") else tr("A birthday, a weekend away…"))
            if (!drafted) FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp), verticalArrangement = Arrangement.spacedBy(6.dp)) {
                if (talk.started && talk.busy == HelperTalk.Busy.No) PaperButton(tr("That's all, draft the plan")) { talk.go(true) }
                if (talk.started) PaperButton(tr("Start over")) { talk.restart() }
                PaperButton(tr("Fill it in myself"), onClick = onMyself)
            }
        }
    }
    if (!drafted) return
    item("draftevent") { DraftEvent(talk) }
    proposals(talk)
    item("draftend") {
        val paper = LocalPaper.current
        Column(Modifier.padding(vertical = 14.dp), verticalArrangement = Arrangement.spacedBy(10.dp)) {
            Text(tr("An AI made this draft, so read it through, and check allergies yourself. Untick what you don't want; you can change everything afterwards."), style = Type.small, color = paper.muted)
            val ok = !saving && talk.busy == HelperTalk.Busy.No && talk.event.title.isNotBlank()
            FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp), verticalArrangement = Arrangement.spacedBy(6.dp)) {
                PaperButton(if (saving) tr("Saving…") else talk.chosen.size.let { if (it == 1) tr("Start planning with this one") else tr("Start planning with these {count}", "count" to it) }, selected = ok) { if (ok) onCreate() }
                PaperButton(tr("Start over")) { talk.restart() }
            }
        }
    }
}

/** What the helper understood, to put right before the event is made. */
@Composable
private fun DraftEvent(talk: HelperTalk) {
    val context = LocalContext.current
    val e = talk.event
    val first = Dates.parse(e.start_date)
    val last = Dates.parse(e.end_date)
    Column(Modifier.padding(end = 8.dp), verticalArrangement = Arrangement.spacedBy(6.dp)) {
        EventField(e.title, tr("Name")) { talk.event = e.copy(title = it.take(200)) }
        Picked(first, tr("Pick a day"), { Dates.monthDay(it) }, onPick = {
            pickDate(context, first) { d ->
                // The last day keeps its distance from the first.
                val until = if (first != null && last != null) last.plusDays(d.toEpochDay() - first.toEpochDay()) else null
                talk.event = e.copy(start_date = d.toString(), end_date = until?.toString() ?: "")
            }
        }, onClear = { talk.event = e.copy(start_date = "", end_date = "") })
        if (first != null) Picked(last, tr("Last day, if more than one"), { tr("Until {end}", "end" to Dates.monthDay(it)) }, onPick = {
            pickDate(context, last ?: first.plusDays(1)) { d -> talk.event = e.copy(end_date = if (d > first) d.toString() else "") }
        }, onClear = { talk.event = e.copy(end_date = "") })
        fun clock(s: String) = runCatching { LocalTime.parse(s) }.getOrNull()
        FlowRow(horizontalArrangement = Arrangement.spacedBy(6.dp), verticalArrangement = Arrangement.spacedBy(6.dp)) {
            Picked(clock(e.start_time), tr("Starts at"), { tr("From {start}", "start" to Dates.time(it.hhmm())) }, onPick = { pickTime(context, clock(e.start_time) ?: LocalTime.of(18, 0)) { talk.event = e.copy(start_time = it.hhmm()) } }, onClear = { talk.event = e.copy(start_time = "") })
            Picked(clock(e.end_time), tr("Ends at"), { tr("To {hhmm}", "hhmm" to Dates.time(it.hhmm())) }, onPick = { pickTime(context, clock(e.end_time) ?: LocalTime.of(22, 0)) { talk.event = e.copy(end_time = it.hhmm()) } }, onClear = { talk.event = e.copy(end_time = "") })
        }
        EventField(e.place, tr("Where")) { talk.event = e.copy(place = it.take(300)) }
    }
}

/** The new event, with what was kept of the draft. */
internal suspend fun createFrom(talk: HelperTalk): Gathering {
    val e = talk.event
    return Gather.inTurn {
        Tudu.api.createGathering(body(
            "title" to e.title.trim(), "icon" to e.icon, "kind" to e.kind.ifEmpty { "other" }, "place" to e.place.trim(),
            "start_date" to e.start_date.ifEmpty { null }, "end_date" to e.end_date.ifEmpty { null }, "start_time" to e.start_time.ifEmpty { null },
            "end_time" to e.end_time.ifEmpty { null }, "serve_time" to e.serve_time.ifEmpty { null },
            "currency" to (Gather.list.value.lastOrNull { it.currency.isNotEmpty() }?.currency ?: ""),
            "parts" to talk.parts, "proposals" to json.encodeToJsonElement(talk.chosen),
        )).also { Gather.put(it) }
    }
}

// ---------- An event that is being planned ----------

/** Something to start with, going by what the plan still lacks. */
private fun Gathering.asks(): List<String> {
    val trip = has(GatheringPart.Trip)
    return listOfNotNull(
        tr("What am I forgetting?"),
        if (moments.isNotEmpty()) tr("Does the timing hold?") else if (trip) tr("Suggest a plan for each day") else tr("Plan the day hour by hour"),
        tr("Suggest a menu everyone can eat").takeIf { !trip && dishes.isEmpty() },
        tr("Do we have enough of everything?").takeIf { !trip && supplies.isNotEmpty() },
        tr("What should we pack?").takeIf { trip && packing.isEmpty() },
        tr("Make a checklist for setting up").takeIf { !trip && lists.isEmpty() },
    )
}

/** Ask your own AI about this event, and use what you like of its answer. */
internal fun LazyListScope.helperPart(p: GatherEditor, talk: HelperTalk) {
    item("helper") {
        val paper = LocalPaper.current
        HelperCard {
            if (!talk.started) {
                Text(tr("Need a hand?"), style = Type.hand, color = paper.pen)
                Bubbles(p.g.asks()) { talk.say(it) }
            }
            TalkBox(talk, tr("Ask, or say what to change"))
            if (talk.undo.isNotEmpty()) Row(verticalAlignment = Alignment.CenterVertically) {
                Text(tr("The plan is changed."), style = Type.small, color = paper.muted)
                TextButton(onClick = { val back = talk.undo; talk.undo = emptyList(); p.run(true) { applyToGathering(p.g.id, back).gathering } }) { Text(tr("Undo")) }
            }
            if (talk.started && talk.proposals.isEmpty() && talk.busy == HelperTalk.Busy.No)
                Text(tr("Clear the conversation"), style = Type.small, color = paper.muted, modifier = Modifier.clickable { talk.restart() }.padding(vertical = 8.dp))
        }
    }
    if (talk.proposals.isEmpty()) return
    proposals(talk)
    item("helperend") {
        val n = talk.chosen.size
        val ok = n > 0 && talk.busy == HelperTalk.Busy.No
        FlowRow(Modifier.padding(vertical = 12.dp), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            PaperButton(if (n == 1) tr("Use this one") else tr("Use these {count}", "count" to n), selected = ok) {
                if (ok) p.run(true) {
                    val done = applyToGathering(p.g.id, talk.chosen)
                    talk.putAway()
                    talk.undo = done.undo
                    done.gathering
                }
            }
            PaperButton(tr("No thanks")) { talk.putAway() }
        }
    }
}
