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
import java.util.Locale

private fun usd(v: Double) = String.format(Locale.US, "$%.2f", v)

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
                Note("Every show works without one. With a free key, the AI writes each episode from exactly what you type and gives the cast AI voices.")
                OutlinedTextField(key, { key = it.trim(); status = null }, Modifier.fillMaxWidth(), label = { Text("Paste your key") }, singleLine = true, visualTransformation = PasswordVisualTransformation(), shape = RoundedCornerShape(12.dp))
                Row(horizontalArrangement = Arrangement.spacedBy(10.dp), verticalAlignment = Alignment.CenterVertically) {
                    Button({
                        status = "Checking the key"
                        scope.launch { status = try { withContext(Dispatchers.IO) { Gemini(key).check() }; Repo.settings { it.copy(key = key) }; "Key works and is saved on this phone." } catch (e: CancellationException) { throw e } catch (e: Exception) { e.message ?: "Could not check the key." } }
                    }, enabled = key.isNotBlank() && key != s.key) { Text("Save key") }
                    TextButton({ ctx.startActivity(Intent(Intent.ACTION_VIEW, Uri.parse("https://aistudio.google.com/apikey"))) }) { Text("Get a free key") }
                    if (on) TextButton({ key = ""; Repo.settings { it.copy(key = "", liveVideo = false) }; status = "Key removed." }) { Text("Remove") }
                }
                status?.let { Text(it, color = Gold, fontSize = 14.sp) }
            }
        }
        if (on) {
            item { Toggle("AI writes the story", "Off uses the built-in writer.", s.aiStory) { v -> Repo.settings { it.copy(aiStory = v) } } }
            item { Toggle("AI voices", "Falls back to your phone's voices when the free limit runs out.", s.aiVoices) { v -> Repo.settings { it.copy(aiVoices = v) } } }
            item { LiveVideo(s) }
        }
        item { Toggle("Spoken lines", null, s.voices) { v -> Repo.settings { it.copy(voices = v) } } }
        item { Toggle("Music and sound effects", null, s.music) { v -> Repo.settings { it.copy(music = v) } } }
        item { Note("Version ${BuildConfig.VERSION_NAME}. All shows, faces and footage are AI-made and fictional.") }
    }
}

@Composable
private fun LiveVideo(s: Settings) = Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
    Toggle("Film my choices live (paid extra)", "Everything else in the app is free. This makes new video of exactly what you typed, with the characters speaking. Google charges your account for this, and the key needs billing turned on.", s.liveVideo) { v -> Repo.settings { it.copy(liveVideo = v) } }
    if (s.liveVideo) {
        Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            FilterChip(!s.hd, { Repo.settings { it.copy(hd = false) } }, { Text("360p, cheaper") }); FilterChip(s.hd, { Repo.settings { it.copy(hd = true) } }, { Text("720p") })
        }
        Text("Shots filmed per episode: ${if (s.liveShots >= 20) "all" else s.liveShots}")
        Slider(s.liveShots.coerceAtMost(9).toFloat(), { v -> Repo.settings { it.copy(liveShots = if (v >= 9f) 20 else v.toInt()) } }, valueRange = 1f..9f, steps = 7)
        val shots = if (s.liveShots >= 20) 15 else s.liveShots
        Text("About ${usd(shots * 5 * s.ratePerSecond)} an episode", fontWeight = FontWeight.Bold)
        Text("Stop after ${usd(s.budget)} a day")
        Slider(s.budget.toFloat(), { v -> Repo.settings { it.copy(budget = Math.round(v * 2) / 2.0) } }, valueRange = .5f..20f)
        Note("Estimated spend: ${usd(s.spentOn(Repo.today()))} today, ${usd(s.spentTotal)} in total. Google's bill is the real figure.")
    }
}

@Composable
private fun Toggle(title: String, sub: String?, on: Boolean, set: (Boolean) -> Unit) = Row(verticalAlignment = Alignment.CenterVertically) {
    Column(Modifier.weight(1f).padding(end = 12.dp)) { Text(title, fontWeight = FontWeight.SemiBold, fontSize = 16.sp); sub?.let { Note(it) } }
    Switch(on, set)
}
