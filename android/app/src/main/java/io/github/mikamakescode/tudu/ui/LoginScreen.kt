package io.github.mikamakescode.tudu.ui

import androidx.compose.foundation.Image
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.imePadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.systemBarsPadding
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.KeyboardActions
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.OutlinedTextFieldDefaults
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.text.input.KeyboardCapitalization
import androidx.compose.ui.text.input.PasswordVisualTransformation
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import io.github.mikamakescode.tudu.R
import io.github.mikamakescode.tudu.Tudu
import io.github.mikamakescode.tudu.data.Api
import io.github.mikamakescode.tudu.data.AuthException
import io.github.mikamakescode.tudu.data.ServerException
import io.github.mikamakescode.tudu.data.SyncWork
import kotlinx.coroutines.launch
import java.io.IOException
import io.github.mikamakescode.tudu.tr

@Composable
fun LoginScreen(onLoggedIn: () -> Unit) {
    val paper = LocalPaper.current
    val context = LocalContext.current
    val scope = rememberCoroutineScope()
    var server by rememberSaveable { mutableStateOf(Tudu.prefs.server.ifEmpty { "" }) }
    var username by rememberSaveable { mutableStateOf(Tudu.prefs.username) }
    var password by rememberSaveable { mutableStateOf("") }
    var error by remember { mutableStateOf<String?>(null) }
    var busy by remember { mutableStateOf(false) }

    fun submit() {
        if (busy) return
        busy = true
        error = null
        scope.launch {
            val address = Api.normalizeServer(server)
            Tudu.prefs.server = address
            try {
                val token = Tudu.api.login(username.trim(), password)
                // A different server or a fresh start: begin with a clean copy.
                Tudu.store.clear()
                io.github.mikamakescode.tudu.data.ProjectPictures.clear(context)
                io.github.mikamakescode.tudu.data.PlacePictures.clear(context)
                Tudu.prepare.clear()
                Tudu.calendar.clear()
                Tudu.prefs.username = username.trim()
                Tudu.prefs.token = token
                SyncWork.schedulePeriodic(context)
                Tudu.syncNow(context)
                Tudu.calendar.refresh()
                onLoggedIn()
            } catch (e: AuthException) {
                error = tr("That user name or password didn't work.")
            } catch (e: ServerException) {
                error = if (e.code == 404) tr("TUDU isn't at that address. Check it and try again.") else e.message
            } catch (e: IOException) {
                error = tr("Couldn't reach {address}. Check the address and your connection.", "address" to address)
            } catch (e: Exception) {
                error = e.message ?: tr("Something went wrong")
            } finally {
                busy = false
            }
        }
    }

    val fieldColors = OutlinedTextFieldDefaults.colors(
        focusedBorderColor = paper.text, unfocusedBorderColor = paper.borderStrong,
        focusedContainerColor = paper.surface, unfocusedContainerColor = paper.surface,
        focusedLabelColor = paper.text, cursorColor = paper.pen,
    )
    Box(Modifier.fillMaxSize().dottedPaper(paper).systemBarsPadding().imePadding(), contentAlignment = Alignment.Center) {
        Box(Modifier.align(Alignment.TopCenter)) { OopsBar() }
        Column(
            Modifier.widthIn(max = 380.dp).fillMaxWidth().verticalScroll(rememberScrollState()).padding(24.dp),
            horizontalAlignment = Alignment.CenterHorizontally,
            verticalArrangement = Arrangement.spacedBy(14.dp),
        ) {
            Image(painterResource(R.drawable.ic_app_badge), null, Modifier.size(80.dp))
            Highlighted("TUDU")
            Text(tr("Plan your days, weeks and projects."), style = Type.hand, color = paper.muted, textAlign = TextAlign.Center)
            Spacer(Modifier.height(4.dp))
            OutlinedTextField(
                value = server,
                onValueChange = { server = it.trim() },
                label = { Text(tr("Your TUDU address")) },
                placeholder = { Text("tudu.example.com") },
                singleLine = true,
                keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Uri, imeAction = ImeAction.Next),
                colors = fieldColors,
                modifier = Modifier.fillMaxWidth(),
            )
            OutlinedTextField(
                value = username,
                onValueChange = { username = it.trim() },
                label = { Text(tr("User name")) },
                singleLine = true,
                keyboardOptions = KeyboardOptions(
                    keyboardType = KeyboardType.Ascii,
                    capitalization = KeyboardCapitalization.None,
                    autoCorrectEnabled = false,
                    imeAction = ImeAction.Next,
                ),
                colors = fieldColors,
                modifier = Modifier.fillMaxWidth(),
            )
            OutlinedTextField(
                value = password,
                onValueChange = { password = it },
                label = { Text(tr("Password")) },
                singleLine = true,
                visualTransformation = PasswordVisualTransformation(),
                keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Password, imeAction = ImeAction.Go),
                keyboardActions = KeyboardActions(onGo = { submit() }),
                colors = fieldColors,
                modifier = Modifier.fillMaxWidth(),
            )
            if (error != null) Text(error!!, color = paper.danger, style = Type.small, modifier = Modifier.fillMaxWidth())
            Button(
                onClick = ::submit,
                enabled = !busy && server.isNotBlank() && username.isNotBlank() && password.isNotEmpty(),
                shape = RoundedCornerShape(8.dp),
                colors = ButtonDefaults.buttonColors(containerColor = paper.accent, contentColor = paper.onAccent),
                modifier = Modifier.fillMaxWidth().height(50.dp),
            ) { Text(if (busy) tr("Logging in…") else tr("Log in"), style = Type.label) }
            LanguageChoice(small = true)
        }
    }
}
