package io.github.mikamakescode.tudu.ui

import android.content.Context
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.SpanStyle
import androidx.compose.ui.text.buildAnnotatedString
import androidx.compose.ui.text.style.TextDecoration
import androidx.compose.ui.text.withStyle
import androidx.compose.ui.unit.dp
import io.github.mikamakescode.tudu.Tudu
import io.github.mikamakescode.tudu.data.Cleaning
import io.github.mikamakescode.tudu.data.Dates
import io.github.mikamakescode.tudu.data.DayAnswer
import io.github.mikamakescode.tudu.data.DayProposal
import io.github.mikamakescode.tudu.data.DaySpot
import io.github.mikamakescode.tudu.data.Evening
import io.github.mikamakescode.tudu.data.HelperMessage
import io.github.mikamakescode.tudu.data.ServerException
import io.github.mikamakescode.tudu.data.busyOn
import io.github.mikamakescode.tudu.data.json
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.launch
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.encodeToJsonElement
import io.github.mikamakescode.tudu.tr

/** The helper in Today: quick moves for a day that slid, and your own AI for anything you say. */
object DayHelper : Conversation {
    private const val AHEAD = 7L
    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.Main)

    var open by mutableStateOf(false)
        private set
    /** Whether there is an AI server to ask; null until we know. The quick moves work without. */
    var ready by mutableStateOf<Boolean?>(null)
    override var messages by mutableStateOf<List<HelperMessage>>(emptyList())
        private set
    override val choices = emptyList<String>()
    override var busy by mutableStateOf(HelperTalk.Busy.No)
        private set
    override var error by mutableStateOf<String?>(null)
        private set
    var proposals by mutableStateOf<List<DayProposal>>(emptyList())
        private set
    /** Which of the proposals to leave out. */
    var left by mutableStateOf<Set<Int>>(emptySet())
    /** Counts up with every question, so that a late answer to an older one is dropped. */
    private var round = 0
    private var last: Pair<String, Int> = "" to 0

    val chosen get() = proposals.filterIndexed { i, _ -> i !in left }

    fun toggle() {
        open = !open
        if (open) scope.launch {
            ready = try {
                Tudu.api.dayHelper().ready
            } catch (e: CancellationException) {
                throw e
            } catch (_: Exception) {
                ready ?: false
            }
        }
    }

    fun clear() {
        round++
        messages = emptyList()
        busy = HelperTalk.Busy.No
        error = null
        proposals = emptyList()
        left = emptySet()
    }

    /** On logging out: the next person on this phone mustn't see any of this. */
    fun reset() {
        clear()
        open = false
        ready = null
    }

    /** "later" (by [minutes]), "fit" or "tomorrow". */
    fun quick(what: String, minutes: Int = 30) {
        clear()
        ask(what, minutes)
    }

    override fun say(text: String) {
        if (text.isBlank() || busy != HelperTalk.Busy.No) return
        messages = messages + HelperMessage(true, text.trim().take(4000))
        ask("", 30)
    }

    override fun retry() = ask(last.first, last.second)

    private fun ask(quick: String, minutes: Int) {
        last = quick to minutes
        val now = ++round
        error = null
        busy = HelperTalk.Busy.Asking
        // It goes on when you look at something else in the meantime.
        scope.launch {
            try {
                // The server has to know what was changed on this phone.
                Tudu.store.sync()
                Tudu.calendar.ensure(Dates.today())
                val a = Tudu.api.askDayHelper(question(quick, minutes))
                if (now == round) take(a)
            } catch (e: CancellationException) {
                throw e
            } catch (e: Exception) {
                if (now == round) error = if (e is ServerException && e.code in listOf(404, 405)) tr("Update Tudu on your server to use the helper.") else said(e)
            }
            if (now == round) busy = HelperTalk.Busy.No
        }
    }

    private fun question(quick: String, minutes: Int): JsonObject {
        val hidden = Tudu.prefs.hiddenCalendars.value
        val events = Tudu.calendar.state.value.events.filter { it.calendar_url !in hidden && it.status != "cancelled" && it.my_answer != "no" }
        val days = (0..AHEAD).map { Dates.today().plusDays(it) }
        val what = if (quick.isNotEmpty()) arrayOf<Pair<String, Any?>>("quick" to quick, "minutes" to minutes)
        else arrayOf<Pair<String, Any?>>("messages" to json.encodeToJsonElement(messages.takeLast(20)), "proposals" to json.encodeToJsonElement(chosen))
        return body(
            *what,
            "now" to "%02d:%02d".format(java.util.Locale.ROOT, Evening.now().hour, Evening.now().minute),
            "busy" to json.encodeToJsonElement(days.flatMap { d -> events.filter { it.on(d) }.map { it.busyOn(d) } }),
            "chores" to Tudu.prefs.showsTab("cleaning"),
        )
    }

    internal fun take(a: DayAnswer) {
        if (a.say.isNotBlank()) messages = messages + HelperMessage(false, a.say)
        proposals = a.proposals
        left = emptySet()
    }

    /** Carry out what is ticked. [say] shows what happened, with one way back for all of it. */
    fun use(context: Context, actions: Actions, say: (String, () -> Unit) -> Unit) {
        val list = chosen
        val known = Tudu.store.data.value.tasks.map { it.id }.toSet()
        val undo = mutableListOf<suspend () -> Unit>()
        val today = Dates.today()
        val chores = mutableListOf<Pair<Long, JsonObject>>()
        list.forEach { p ->
            if (p.op == "add") {
                val temp = actions.add(p.newTask())
                undo += {
                    // It may have reached the server by now, and got another number there.
                    val t = Tudu.store.task(temp) ?: Tudu.store.data.value.tasks.find { it.id !in known && it.title == p.title && it.due_date == p.to.day }
                    t?.let { actions.delete(it.id) }
                }
            } else if (p.kind == "chore") {
                val c = Cleaning.plan.value.rooms.flatMap { it.chores }.find { it.id == p.id }?.takeIf { today.toString() !in it.done } ?: return@forEach
                if (p.op == "done") {
                    Tudu.tickChore(context, c, today, true)
                    undo += { Tudu.tickChore(context, c, today, false) }
                } else {
                    val day = p.to.day?.takeIf { it != p.was.day }?.let { arrayOf<Pair<String, Any?>>("due" to it) } ?: emptyArray()
                    chores += c.id to body(*day, "time" to p.to.time, "minutes" to p.to.minutes)
                    undo += { Cleaning.change(Tudu.api) { Tudu.api.saveInCleaning("chores", c.id, body("due" to c.due, "time" to c.time, "minutes" to c.minutes)) } }
                }
            } else {
                // Gone or ticked in the meantime.
                val t = p.id?.let { Tudu.store.task(it) }?.takeIf { !it.done } ?: return@forEach
                if (p.op == "done") {
                    actions.toggle(t)
                    // Ticking a repeating task makes its next one, so unticking would leave two.
                    undo += { if (t.recurrence == null) actions.update(t.id, fields("done" to false)) }
                } else {
                    actions.update(t.id, p.changes())
                    undo += { actions.update(t.id, p.undo(t)) }
                }
            }
        }
        clear()
        scope.launch {
            for ((id, f) in chores) Cleaning.change(Tudu.api) { Tudu.api.saveInCleaning("chores", id, f) }?.let { error = it }
        }
        if (undo.isNotEmpty()) say(if (undo.size == 1) tr("Your day is changed") else tr("{count} changes made", "count" to undo.size)) {
            scope.launch {
                if (list.any { it.op == "add" }) Tudu.store.sync()
                undo.reversed().forEach { it() }
            }
        }
    }
}

private val REPEATS = mapOf("daily" to tr("every day"), "weekdays" to tr("every weekday"), "weekly" to tr("every week"), "monthly" to tr("every month"), "yearly" to tr("every year"))

/** "Tomorrow 10:00", without the day when that isn't what changes. */
private fun DaySpot.words(withDay: Boolean) = listOfNotNull(
    if (withDay || time == null) Dates.parse(day)?.let { Dates.relative(it) } ?: tr("Someday") else null,
    Dates.time(time),
).joinToString(" ")

private val DayProposal.onlyLength get() = op == "change" && was.day == to.day && was.time == to.time

private fun DayProposal.before(): String = when {
    op != "change" -> ""
    onlyLength -> Dates.duration(was.minutes) ?: ""
    else -> was.words(was.day != to.day)
}

private fun DayProposal.after(): String = if (op == "done") "" else listOfNotNull(
    if (onlyLength) null else to.words(op == "add" || was.day != to.day),
    Dates.duration(to.minutes),
    REPEATS[repeat],
    remind_before?.let { if (it > 0) tr("reminder {remind_before} before", "remind_before" to Dates.duration(it)) else tr("with a reminder") },
).joinToString(" · ")

/** On Today: move things along when the day slides, or say what should change. */
@Composable
fun DayHelperPart(actions: Actions, say: (String, () -> Unit) -> Unit) {
    val paper = LocalPaper.current
    val helper = DayHelper
    Column(Modifier.padding(top = 8.dp)) {
        PaperButton(if (helper.open) tr("Put the helper away") else tr("✨ Help me with today")) { helper.toggle() }
        if (!helper.open) return@Column
        var late by rememberSaveable { mutableStateOf(false) }
        HelperCard {
            Bubbles(listOf(tr("Running late"), tr("Fit in what’s left"), tr("Rest to tomorrow"))) {
                when (it) {
                    tr("Running late") -> late = !late
                    tr("Rest to tomorrow") -> { late = false; helper.quick("tomorrow") }
                    else -> { late = false; helper.quick("fit") }
                }
            }
            if (late) {
                Text(tr("How late?"), style = Type.small, color = paper.muted)
                val by = listOf(15, 30, 60, 120).associateBy { Dates.duration(it)!! }
                Bubbles(by.keys.toList()) { late = false; helper.quick("later", by.getValue(it)) }
            }
            if (helper.ready == true) TalkBox(helper, tr("Milk, bank tomorrow at 10…"))
            else {
                helper.messages.forEach { Text(it.text, style = Type.hand, color = paper.pen) }
                if (helper.busy != HelperTalk.Busy.No) Text(tr("Looking at your day…"), style = Type.body, color = paper.muted)
                helper.error?.let { Text(it, style = Type.small, color = paper.danger) }
            }
            if (helper.proposals.isNotEmpty()) Suggestions(helper, actions, say)
        }
    }
}

@Composable
private fun Suggestions(helper: DayHelper, actions: Actions, say: (String, () -> Unit) -> Unit) {
    val paper = LocalPaper.current
    val context = LocalContext.current
    Column(Modifier.fillMaxWidth()) {
        helper.proposals.forEachIndexed { i, p ->
            val off = i in helper.left
            fun flip() { helper.left = if (off) helper.left - i else helper.left + i }
            Line(onClick = ::flip) {
                TickBox(!off, 0, onToggle = ::flip)
                Column(Modifier.weight(1f).padding(start = 4.dp), verticalArrangement = Arrangement.spacedBy(1.dp)) {
                    EmojiText((when (p.op) { "add" -> tr("New") + ": "; "done" -> tr("Done") + ": "; else -> "" }) + p.title, style = Type.body, color = if (off) paper.muted else paper.text)
                    val was = p.before()
                    val now = p.after()
                    if (was.isNotEmpty() || now.isNotEmpty()) Text(
                        buildAnnotatedString {
                            if (was.isNotEmpty()) {
                                withStyle(SpanStyle(textDecoration = TextDecoration.LineThrough)) { append(was) }
                                append(" → ")
                            }
                            append(now)
                        },
                        style = Type.small, color = paper.muted,
                    )
                    if (p.note.isNotEmpty()) EmojiText(p.note, style = Type.small, color = paper.danger)
                }
            }
        }
        val n = helper.chosen.size
        val ok = n > 0 && helper.busy == HelperTalk.Busy.No
        FlowRow(Modifier.fillMaxWidth().padding(top = 10.dp), horizontalArrangement = Arrangement.spacedBy(8.dp, Alignment.End)) {
            PaperButton(tr("No thanks")) { helper.clear() }
            PaperButton(if (n == 1) tr("Do this") else tr("Do these {count}", "count" to n), selected = ok) { if (ok) helper.use(context, actions, say) }
        }
    }
}
