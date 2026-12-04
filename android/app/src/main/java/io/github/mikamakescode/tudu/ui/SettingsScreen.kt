package io.github.mikamakescode.tudu.ui

import android.content.Intent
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
import io.github.mikamakescode.tudu.BuildConfig
import io.github.mikamakescode.tudu.Tudu
import io.github.mikamakescode.tudu.data.HIGHLIGHTERS
import io.github.mikamakescode.tudu.data.Snapshot
import io.github.mikamakescode.tudu.data.SyncStatus
import io.github.mikamakescode.tudu.data.SyncWork
import io.github.mikamakescode.tudu.data.ThemeMode
import io.github.mikamakescode.tudu.reminders.Reminders
import kotlinx.coroutines.launch
import java.text.DateFormat
import java.util.Date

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
            Row(Modifier.padding(top = 8.dp)) {
                PaperButton(icon = Icons.AutoMirrored.Outlined.ArrowBack, contentDescription = "Back", onClick = onBack)
            }
        }
        item("head") { Column(Modifier.padding(top = 18.dp)) { Highlighted("Settings") } }
        item("look") {
            Group("Look") {
                Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    ThemeMode.entries.forEach { m -> PaperButton(m.label, selected = mode == m) { Tudu.prefs.setTheme(m) } }
                }
                Text(mode.hint, style = Type.small, color = paper.muted)
                Text("Highlighter", style = Type.label, color = paper.text)
                Row(horizontalArrangement = Arrangement.spacedBy(10.dp)) {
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
        item("remind") {
            Group("Reminders") {
                if (notifOk) {
                    Text("On. Tasks with a reminder ring on this phone, even when TUDU is closed or offline.", style = Type.body, color = paper.text)
                    OutlinedButton(onClick = {
                        context.startActivity(Intent(Settings.ACTION_APP_NOTIFICATION_SETTINGS).putExtra(Settings.EXTRA_APP_PACKAGE, context.packageName))
                    }) { Text("Sound and vibration…", color = paper.text) }
                } else {
                    Text("TUDU needs your OK to show reminders.", style = Type.body, color = paper.text)
                    OutlinedButton(onClick = {
                        if (android.os.Build.VERSION.SDK_INT >= 33) askNotif.launch(android.Manifest.permission.POST_NOTIFICATIONS)
                        else context.startActivity(Intent(Settings.ACTION_APP_NOTIFICATION_SETTINGS).putExtra(Settings.EXTRA_APP_PACKAGE, context.packageName))
                    }) { Text("Turn on reminders", color = paper.text) }
                }
            }
        }
        item("sync") {
            Group("Sync") {
                val last = if (data.lastSync == 0L) "Not yet" else DateFormat.getDateTimeInstance(DateFormat.MEDIUM, DateFormat.SHORT).format(Date(data.lastSync))
                Text("Last synced: $last", style = Type.body, color = paper.text)
                if (data.outbox.isNotEmpty()) Text("${data.outbox.size} changes waiting to be sent", style = Type.small, color = paper.pen)
                if (status.error != null) Text(status.error, style = Type.small, color = paper.danger)
                OutlinedButton(onClick = { scope.launch { Tudu.syncNow(context) } }, enabled = !status.syncing) {
                    Text(if (status.syncing) "Syncing…" else "Sync now", color = paper.text)
                }
            }
        }
        item("account") {
            Group("Server") {
                Text(Tudu.prefs.server, style = Type.body, color = paper.text)
                if (data.outbox.isNotEmpty()) Text("Logging out now loses the changes that haven't been sent yet.", style = Type.small, color = paper.danger)
                OutlinedButton(onClick = {
                    scope.launch {
                        runCatching { Tudu.api.logout() }
                        Tudu.prefs.token = ""
                        Tudu.store.clear()
                        SyncWork.cancelAll(context)
                        Reminders.reschedule(context, emptyList())
                        onLoggedOut()
                    }
                }) { Text("Log out", color = paper.danger) }
            }
        }
        item("about") {
            Group("About") {
                Text("TUDU ${BuildConfig.VERSION_NAME}", style = Type.body, color = paper.text)
                Text("Free software under the GPL 3.0.", style = Type.small, color = paper.muted)
                Text(
                    "Source code on GitHub",
                    style = Type.label, color = paper.pen,
                    modifier = Modifier.clickable {
                        context.startActivity(Intent(Intent.ACTION_VIEW, Uri.parse("https://github.com/mikamakescode/tudu")))
                    },
                )
            }
        }
    }
}
