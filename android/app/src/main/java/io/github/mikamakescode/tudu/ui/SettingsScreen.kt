package io.github.mikamakescode.tudu.ui

import android.content.Intent
import io.github.mikamakescode.tudu.I18n
import android.net.Uri
import android.provider.Settings
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.outlined.ArrowBack
import androidx.compose.material.icons.outlined.Check
import androidx.compose.material3.Icon
import androidx.compose.material3.Switch
import androidx.compose.material3.SwitchDefaults
import androidx.compose.material3.Checkbox
import androidx.compose.material3.CheckboxDefaults
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.unit.dp
import androidx.compose.foundation.Image
import androidx.compose.ui.draw.alpha
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import io.github.mikamakescode.tudu.BuildConfig
import io.github.mikamakescode.tudu.Tab
import io.github.mikamakescode.tudu.navIcon
import io.github.mikamakescode.tudu.pigeonIcon
import io.github.mikamakescode.tudu.Tudu
import io.github.mikamakescode.tudu.data.Dates
import io.github.mikamakescode.tudu.data.Evening
import io.github.mikamakescode.tudu.data.EveningChange
import io.github.mikamakescode.tudu.data.HIGHLIGHTERS
import io.github.mikamakescode.tudu.data.Snapshot
import io.github.mikamakescode.tudu.data.SyncStatus
import io.github.mikamakescode.tudu.data.SyncWork
import io.github.mikamakescode.tudu.reminders.Reminders
import kotlinx.coroutines.launch
import java.text.DateFormat
import java.util.Date
import io.github.mikamakescode.tudu.tr

@Composable
private fun Group(title: String, content: @Composable () -> Unit) {
    val paper = LocalPaper.current
    Column(Modifier.padding(top = 22.dp)) {
        Text(title, style = Type.hand, color = paper.muted)
        Spacer(Modifier.height(6.dp))
        Column(
            Modifier.fillMaxWidth().clip(RoundedCornerShape(8.dp)).background(paper.surface)
                .border(BorderStroke(1.dp, paper.border), RoundedCornerShape(8.dp)).padding(16.dp),
            verticalArrangement = Arrangement.spacedBy(12.dp),
        ) { content() }
    }
}

@Composable
fun SettingsScreen(data: Snapshot, status: SyncStatus, onBack: () -> Unit, onLoggedOut: () -> Unit) {
    val paper = LocalPaper.current
    val context = LocalContext.current
    val scope = rememberCoroutineScope()
    val mode by Tudu.prefs.theme.collectAsState()
    val hl by Tudu.prefs.highlighter.collectAsState()
    var notifOk by remember { mutableStateOf(Reminders.allowed(context)) }
    val askNotif = rememberLauncherForActivityResult(ActivityResultContracts.RequestPermission()) { notifOk = it }

    Page(status, data.outbox.size) {
        item("top") {
            Row(verticalAlignment = Alignment.CenterVertically) {
                PaperButton(icon = Icons.AutoMirrored.Outlined.ArrowBack, contentDescription = tr("Back"), onClick = onBack)
                Spacer(Modifier.width(16.dp))
                Highlighted(tr("Settings"))
            }
            // The way back when the language on this page can't be read.
            if (I18n.lang != "en") {
                Spacer(Modifier.height(12.dp))
                OopsButton()
            }
        }
        item("language") {
            // "Language" stays next to the translated word, so it can be found from any language.
            Group(tr("Language") + if (I18n.lang != "en") " · Language" else "") {
                Text(
                    tr("TUDU's own words, dates, notifications and emails. What you wrote yourself stays as it is. Counts for this device, and for new ones you log in on."),
                    style = Type.small, color = paper.muted,
                )
                LanguageChoice()
            }
        }
        item("look") {
            Group(tr("Theme")) {
                ThemePicker()
                if (mode.hasHighlighter) Text(tr("Highlighter"), style = Type.label, color = paper.text)
                if (mode.hasHighlighter) Row(horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                    HIGHLIGHTERS.forEach { (name, color) ->
                        Box(
                            Modifier.size(38.dp).clip(CircleShape).background(Color(color))
                                .border(BorderStroke(2.dp, if (hl == color) paper.text else Color.Transparent), CircleShape)
                                .clickable(onClickLabel = name) { Tudu.prefs.setHighlighter(color) },
                            contentAlignment = Alignment.Center,
                        ) { if (hl == color) Icon(Icons.Outlined.Check, name, tint = paper.onHl, modifier = Modifier.size(18.dp)) }
                    }
                }
            }
        }
        item("tabs") {
            val off by Tudu.prefs.hiddenTabs.collectAsState()
            Group(tr("Tabs")) {
                Text(
                    tr("Switch off the ones you don't use. Nothing in them is deleted, and they come back as you left them. Counts for all your devices."),
                    style = Type.small, color = paper.muted,
                )
                // Pigeon Post is the pigeon next to Settings, not a tab in the bar.
                val rows = Tab.entries.map { Triple(it.key, it.title, navIcon(it, paper)) } +
                    Triple("chat", tr("Pigeon Post"), pigeonIcon(paper))
                rows.forEach { (key, title, picture) ->
                    val on = key !in off
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        Box(Modifier.size(width = 30.dp, height = 32.5.dp).alpha(if (on) 1f else 0.4f), contentAlignment = Alignment.Center) {
                            Image(painterResource(picture), null)
                        }
                        Spacer(Modifier.width(12.dp))
                        Text(title, style = Type.body, color = if (on) paper.text else paper.muted, modifier = Modifier.weight(1f))
                        if (key == Tab.Today.key) Text(tr("always on"), style = Type.small, color = paper.muted)
                        else Switch(
                            checked = on,
                            onCheckedChange = {
                                Tudu.prefs.setHiddenTabs(if (it) off - key else off + key, changed = true)
                                Tudu.syncSoon(context)
                            },
                            modifier = Modifier.semantics { contentDescription = title },
                            colors = SwitchDefaults.colors(checkedTrackColor = paper.accent, checkedThumbColor = paper.onAccent),
                        )
                    }
                }
            }
        }
        item("remind") {
            Group(tr("Reminders")) {
                if (notifOk) {
                    Text(tr("On. Tasks with a reminder ring on this phone, even when TUDU is closed or offline."), style = Type.body, color = paper.text)
                    OutlinedButton(onClick = {
                        context.startActivity(Intent(Settings.ACTION_APP_NOTIFICATION_SETTINGS).putExtra(Settings.EXTRA_APP_PACKAGE, context.packageName))
                    }) { Text(tr("Sound and vibration…"), color = paper.text) }
                } else {
                    Text(tr("TUDU needs your OK to show reminders."), style = Type.body, color = paper.text)
                    OutlinedButton(onClick = {
                        if (android.os.Build.VERSION.SDK_INT >= 33) askNotif.launch(android.Manifest.permission.POST_NOTIFICATIONS)
                        else context.startActivity(Intent(Settings.ACTION_APP_NOTIFICATION_SETTINGS).putExtra(Settings.EXTRA_APP_PACKAGE, context.packageName))
                    }) { Text(tr("Turn on reminders"), color = paper.text) }
                }
            }
        }
        item("morning") {
            val morning by Tudu.prefs.morning.collectAsState()
            Group(tr("Morning summary")) {
                Text(tr("A note each morning with the day's appointments and tasks."), style = Type.body, color = paper.text)
                FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    PaperButton(tr("Off"), selected = morning.isEmpty()) { Tudu.prefs.setMorning("") }
                    listOf("06:30", "07:00", "07:30", "08:00").forEach { t ->
                        PaperButton(Dates.time(t)!!, selected = morning == t) { Tudu.prefs.setMorning(t) }
                    }
                    val other = morning.isNotEmpty() && morning !in listOf("06:30", "07:00", "07:30", "08:00")
                    PaperButton(if (other) Dates.time(morning)!! else tr("Other…"), selected = other) {
                        pickTime(context, runCatching { java.time.LocalTime.parse(morning) }.getOrNull() ?: java.time.LocalTime.of(7, 30)) {
                            Tudu.prefs.setMorning(it.toString().take(5))
                        }
                    }
                }
            }
        }
        item("evening") {
            val evening by Evening.state.collectAsState()
            val note by Tudu.prefs.eveningNote.collectAsState()
            fun change(c: EveningChange) = Tudu.changeEvening(context, c)
            Group(tr("Evening close")) {
                Text(tr("A short look back at the day: tick what you did, move what's left, and see what tomorrow holds. Today offers it from:"), style = Type.body, color = paper.text)
                FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    val from = evening.evening_from
                    val usual = listOf("18:00", "19:00", "20:00", "21:00")
                    PaperButton(tr("Off"), selected = from.isEmpty()) { change(EveningChange(evening_from = "")) }
                    usual.forEach { t -> PaperButton(Dates.time(t)!!, selected = from == t) { change(EveningChange(evening_from = t)) } }
                    val other = from.isNotEmpty() && from !in usual
                    PaperButton(if (other) Dates.time(from) ?: from else tr("Other…"), selected = other) {
                        pickTime(context, runCatching { java.time.LocalTime.parse(from) }.getOrNull() ?: java.time.LocalTime.of(19, 0)) {
                            change(EveningChange(evening_from = it.toString().take(5)))
                        }
                    }
                }
                if (evening.evening_from.isNotEmpty()) Row(verticalAlignment = Alignment.CenterVertically) {
                    Text(tr("A note on this phone at that time"), style = Type.body, color = paper.text, modifier = Modifier.weight(1f))
                    Switch(checked = note, onCheckedChange = { Tudu.prefs.setEveningNote(it) },
                        colors = SwitchDefaults.colors(checkedTrackColor = paper.accent, checkedThumbColor = paper.onAccent))
                }
                Text(tr("A full day of tasks is"), style = Type.label, color = paper.text)
                FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    (listOf(120, 240, 360, 480) + evening.full_day_min).distinct().sorted().forEach { m ->
                        PaperButton(Dates.duration(m)!!, selected = evening.full_day_min == m) { change(EveningChange(full_day_min = m)) }
                    }
                }
                Text(tr("When a day's tasks take longer than that, TUDU says so. The time and the full day count for all your devices."), style = Type.small, color = paper.muted)
                val open = LocalOpenEvening.current
                OutlinedButton(onClick = open) { Text(tr("Do the evening close now"), color = paper.text) }
            }
        }
        item("emoji") {
            val suggest by Tudu.prefs.suggestEmoji.collectAsState()
            Group(tr("Emoji while you type")) {
                Row(verticalAlignment = Alignment.CenterVertically) {
                    Text(tr("Show matching emoji"), style = Type.body, color = paper.text, modifier = Modifier.weight(1f))
                    Switch(checked = suggest, onCheckedChange = { Tudu.prefs.setSuggestEmoji(it) },
                        colors = SwitchDefaults.colors(checkedTrackColor = paper.accent, checkedThumbColor = paper.onAccent))
                }
                Text(
                    tr("Write a word such as “cat” or “kat” and the matching emoji pop up. Tap one to put it in place of the word, or just keep writing. To see more, start with a colon, like :cat. Works in English and Danish."),
                    style = Type.small, color = paper.muted,
                )
            }
        }
        item("calendar") {
            val cal by Tudu.calendar.state.collectAsState()
            val show by Tudu.prefs.showAppointments.collectAsState()
            val hidden by Tudu.prefs.hiddenCalendars.collectAsState()
            val remind by Tudu.prefs.eventRemind.collectAsState()
            Group(tr("Calendar")) {
                if (!cal.status.configured) {
                    Text(tr("Your calendar can't be opened right now. Check your connection, and that your TUDU server is up to date."), style = Type.body, color = paper.text)
                } else {
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        Text(tr("Show appointments in Today and Week"), style = Type.body, color = paper.text, modifier = Modifier.weight(1f))
                        Switch(checked = show, onCheckedChange = { Tudu.prefs.setShowAppointments(it) },
                            colors = SwitchDefaults.colors(checkedTrackColor = paper.accent, checkedThumbColor = paper.onAccent))
                    }
                    Text(tr("Calendars to show"), style = Type.label, color = paper.text)
                    cal.status.calendars.forEach { c ->
                        Row(verticalAlignment = Alignment.CenterVertically) {
                            Box(Modifier.size(12.dp).clip(CircleShape).background(parseColor(c.color)))
                            Spacer(Modifier.width(10.dp))
                            Text(c.label, style = Type.body, color = paper.text, modifier = Modifier.weight(1f))
                            Checkbox(checked = c.url !in hidden, onCheckedChange = { Tudu.prefs.setHidden(c.url, !it) },
                                colors = CheckboxDefaults.colors(checkedColor = paper.accent, checkmarkColor = paper.onAccent))
                        }
                    }
                    Text(
                        tr("Share your calendars with the Share button in the Calendar. Subscribing to calendar addresses is under Settings in TUDU on the web."),
                        style = Type.small, color = paper.muted,
                    )
                    Text(tr("Remind me before appointments"), style = Type.label, color = paper.text)
                    Text(tr("For appointments without reminders of their own."), style = Type.small, color = paper.muted)
                    FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                        listOf(-1 to tr("Never"), 0 to tr("At the start"), 5 to tr("5 min"), 10 to tr("10 min"), 15 to tr("15 min"), 30 to tr("30 min"), 60 to tr("1 hour")).forEach { (m, label) ->
                            PaperButton(label, selected = remind == m) { Tudu.prefs.setEventRemind(m) }
                        }
                    }
                }
            }
        }
        item("sync") {
            Group(tr("Sync")) {
                val last = if (data.lastSync == 0L) tr("Not yet") else DateFormat.getDateTimeInstance(DateFormat.MEDIUM, DateFormat.SHORT).format(Date(data.lastSync))
                Text(tr("Last synced: {last}", "last" to last), style = Type.body, color = paper.text)
                if (data.outbox.isNotEmpty()) Text(tr("{outbox} changes waiting to be sent", "outbox" to data.outbox.size), style = Type.small, color = paper.pen)
                if (status.error != null) Text(status.error, style = Type.small, color = paper.danger)
                OutlinedButton(onClick = { scope.launch { Tudu.syncNow(context) } }, enabled = !status.syncing) {
                    Text(if (status.syncing) tr("Syncing…") else tr("Sync now"), color = paper.text)
                }
            }
        }
        item("account") {
            Group(tr("Account")) {
                val who = Tudu.prefs.username
                Text(if (who.isNotEmpty()) tr("Logged in as {who}", "who" to who) else tr("Logged in"), style = Type.body, color = paper.text)
                Text(Tudu.prefs.server, style = Type.small, color = paper.muted)
                if (data.outbox.isNotEmpty()) Text(tr("Logging out now loses the changes that haven't been sent yet."), style = Type.small, color = paper.danger)
                OutlinedButton(onClick = {
                    scope.launch {
                        // Journal pages written offline go first, while the login still works.
                        runCatching { io.github.mikamakescode.tudu.data.Journal.flush(Tudu.api) }
                        runCatching { io.github.mikamakescode.tudu.data.Notes.flush(Tudu.api) }
                        runCatching { io.github.mikamakescode.tudu.data.Habits.flush(Tudu.api) }
                        runCatching { io.github.mikamakescode.tudu.data.Workouts.flush(Tudu.api) }
                        runCatching { io.github.mikamakescode.tudu.data.Cleaning.flush(Tudu.api) }
                        if (!Evening.unsent.isEmpty) runCatching { Evening.sync(Tudu.api) }
                        runCatching { io.github.mikamakescode.tudu.data.Kitchen.flush(Tudu.api) }
                        runCatching { Tudu.api.logout() }
                        Tudu.prefs.token = ""
                        Tudu.prefs.setHiddenTabs(emptySet(), changed = false)
                        io.github.mikamakescode.tudu.data.Journal.clear()
                        io.github.mikamakescode.tudu.data.Notes.clear()
                        io.github.mikamakescode.tudu.data.Gather.clear()
                        HelperTalk.clear()
                        DayHelper.reset()
                        io.github.mikamakescode.tudu.data.Habits.clear()
                        io.github.mikamakescode.tudu.data.Sittings.clear()
                        io.github.mikamakescode.tudu.reminders.SitNotice.update(context)
                        io.github.mikamakescode.tudu.data.Workouts.clear()
                        io.github.mikamakescode.tudu.data.Cleaning.clear()
                        io.github.mikamakescode.tudu.data.Organizer.clear()
                        io.github.mikamakescode.tudu.data.PlacePictures.clear(context)
                        Evening.clear()
                        io.github.mikamakescode.tudu.data.Kitchen.clear()
                        io.github.mikamakescode.tudu.data.Wishes.clear()
                        Tudu.store.clear()
                        io.github.mikamakescode.tudu.data.ProjectPictures.clear(context)
                        Tudu.prepare.clear()
                        Tudu.calendar.clear()
                        SyncWork.cancelAll(context)
                        Reminders.reschedule(context, emptyList())
                        onLoggedOut()
                    }
                }) { Text(tr("Log out"), color = paper.danger) }
            }
        }
        item("about") {
            Group(tr("About")) {
                Text("TUDU ${BuildConfig.VERSION_NAME}", style = Type.body, color = paper.text)
                Text(tr("Free software under the GPL 3.0."), style = Type.small, color = paper.muted)
                Text(
                    tr("Source code on GitHub"),
                    style = Type.label, color = paper.pen,
                    modifier = Modifier.clickable {
                        context.startActivity(Intent(Intent.ACTION_VIEW, Uri.parse("https://github.com/mikamakescode/tudu")))
                    },
                )
            }
        }
    }
}
