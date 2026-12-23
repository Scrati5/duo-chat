package com.scrat.plottwist.ui

import android.content.Intent
import android.net.Uri
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.PasswordVisualTransformation
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.scrat.plottwist.BuildConfig
import com.scrat.plottwist.Repo
import com.scrat.plottwist.ai.Gemini
import com.scrat.plottwist.data.Settings
import kotlinx.coroutines.*

@Composable
fun SettingsScreen() {
    val st by Repo.state.collectAsState(); val s = st.settings
    val ctx = LocalContext.current; val scope = rememberCoroutineScope()
    var key by remember { mutableStateOf(s.key) }
    var status by remember { mutableStateOf<String?>(null) }
    val on = s.key.isNotBlank()
    LazyColumn(contentPadding = PaddingValues(18.dp), verticalArrangement = Arrangement.spacedBy(14.dp)) {
        item { Text("Settings", style = MaterialTheme.typography.headlineMedium) }
        item {
            Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                Text("Gemini key", fontWeight = FontWeight.Bold, fontSize = 18.sp)
                Note("Every show works without one. With a free key, the AI writes each episode from exactly what you type and gives the cast AI voices. A key without billing turned on can never cost you anything.")
                OutlinedTextField(key, { key = it.trim(); status = null }, Modifier.fillMaxWidth(), label = { Text("Paste your key") }, singleLine = true, visualTransformation = PasswordVisualTransformation(), shape = RoundedCornerShape(12.dp))
                Row(horizontalArrangement = Arrangement.spacedBy(10.dp), verticalAlignment = Alignment.CenterVertically) {
                    Button({
                        status = "Checking the key"
                        scope.launch { status = try { withContext(Dispatchers.IO) { Gemini(key).check() }; Repo.settings { it.copy(key = key) }; "Key works and is saved on this phone." } catch (e: CancellationException) { throw e } catch (e: Exception) { e.message ?: "Could not check the key." } }
                    }, enabled = key.isNotBlank() && key != s.key) { Text("Save key") }
                    TextButton({ ctx.startActivity(Intent(Intent.ACTION_VIEW, Uri.parse("https://aistudio.google.com/apikey"))) }) { Text("Get a free key") }
                    if (on) TextButton({ key = ""; Repo.settings { it.copy(key = "") }; status = "Key removed." }) { Text("Remove") }
                }
                status?.let { Text(it, color = Gold, fontSize = 14.sp) }
            }
        }
        if (on) {
            item { Toggle("AI writes the story", "Off uses the built-in writer.", s.aiStory) { v -> Repo.settings { it.copy(aiStory = v) } } }
            item { Toggle("AI voices", "Falls back to your phone's voices when the free limit runs out.", s.aiVoices) { v -> Repo.settings { it.copy(aiVoices = v) } } }
        }
        item {
            Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                Toggle("Film what I type", "Every choice becomes a brand-new AI video scene, free.", s.film) { v -> Repo.settings { it.copy(film = v) } }
                if (s.film) {
                    var token by remember { mutableStateOf(s.filmToken) }
                    Note("You get about 3 new scenes a day without an account. A free Hugging Face token gives you more. Create a fine-grained token and leave every permission unticked. Your typed line, a picture of the cast and the token go to a public video server at Hugging Face.")
                    OutlinedTextField(token, { token = it.trim() }, Modifier.fillMaxWidth(), label = { Text("Hugging Face token (optional)") }, singleLine = true, visualTransformation = PasswordVisualTransformation(), shape = RoundedCornerShape(12.dp))
                    Row(horizontalArrangement = Arrangement.spacedBy(10.dp), verticalAlignment = Alignment.CenterVertically) {
                        // A different account has its own allowance, so the wait starts over.
                        Button({ Repo.settings { it.copy(filmToken = token, filmAgain = 0, filmFirst = 0) } }, enabled = token != s.filmToken) { Text(if (token.isBlank() && s.filmToken.isNotBlank()) "Remove token" else "Save token") }
                        TextButton({ ctx.startActivity(Intent(Intent.ACTION_VIEW, Uri.parse("https://huggingface.co/settings/tokens"))) }) { Text("Get a free token") }
                    }
                }
            }
        }
        item { Toggle("Spoken lines", null, s.voices) { v -> Repo.settings { it.copy(voices = v) } } }
        item { Toggle("Music and sound effects", null, s.music) { v -> Repo.settings { it.copy(music = v) } } }
        item { Note("Version ${BuildConfig.VERSION_NAME}. All shows, faces and footage are AI-made and fictional.") }
    }
}

@Composable
private fun Toggle(title: String, sub: String?, on: Boolean, set: (Boolean) -> Unit) = Row(verticalAlignment = Alignment.CenterVertically) {
    Column(Modifier.weight(1f).padding(end = 12.dp)) { Text(title, fontWeight = FontWeight.SemiBold, fontSize = 16.sp); sub?.let { Note(it) } }
    Switch(on, set)
}
