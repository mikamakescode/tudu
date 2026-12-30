package io.github.mikamakescode.tudu.ui

import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.outlined.Undo
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.Icon
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.role
import androidx.compose.ui.semantics.selected
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.unit.dp
import io.github.mikamakescode.tudu.I18n

/** Straight back to English. Always written in English, whatever language Tudu is in. */
@Composable
fun OopsButton() {
    val paper = LocalPaper.current
    val context = LocalContext.current
    Button(
        onClick = { I18n.choose(context, "en") },
        shape = RoundedCornerShape(50),
        colors = ButtonDefaults.buttonColors(containerColor = paper.accent, contentColor = paper.onAccent),
    ) {
        Icon(Icons.AutoMirrored.Outlined.Undo, null)
        Spacer(Modifier.width(8.dp))
        Text("Oops! Back to English", style = Type.label)
    }
}

/** On top of every page after switching, until the new language is kept. */
@OptIn(ExperimentalLayoutApi::class)
@Composable
fun OopsBar() {
    val fresh by I18n.fresh.collectAsState()
    if (!fresh) return
    val paper = LocalPaper.current
    val context = LocalContext.current
    FlowRow(
        Modifier.fillMaxWidth().background(paper.hl).padding(horizontal = 12.dp, vertical = 4.dp),
        horizontalArrangement = Arrangement.spacedBy(8.dp, Alignment.CenterHorizontally),
        itemVerticalAlignment = Alignment.CenterVertically,
    ) {
        OopsButton()
        TextButton(onClick = { I18n.settled(context) }) {
            Text("Keep ${I18n.LANGUAGES.first { it.code == I18n.lang }.name}", style = Type.label, color = paper.onHl)
        }
    }
}

/** Every language by its own name, with the English one under it. */
@OptIn(ExperimentalLayoutApi::class)
@Composable
fun LanguageChoice(small: Boolean = false) {
    val paper = LocalPaper.current
    val context = LocalContext.current
    FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp, if (small) Alignment.CenterHorizontally else Alignment.Start), verticalArrangement = Arrangement.spacedBy(8.dp)) {
        I18n.LANGUAGES.forEach { l ->
            val on = l.code == I18n.lang
            Column(
                Modifier.clip(RoundedCornerShape(8.dp))
                    .border(BorderStroke(if (on) 2.dp else 1.dp, if (on) paper.accent else paper.borderStrong), RoundedCornerShape(8.dp))
                    .clickable { if (!on) I18n.choose(context, l.code) }
                    .semantics { role = Role.RadioButton; selected = on }
                    .padding(horizontal = 12.dp, vertical = 8.dp),
            ) {
                Text(l.name, style = Type.label, color = paper.text)
                if (!small) Text(l.english, style = Type.small, color = paper.muted)
            }
        }
    }
}
