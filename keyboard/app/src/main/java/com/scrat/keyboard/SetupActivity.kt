package com.scrat.keyboard

import android.content.Context
import android.content.Intent
import android.os.Build
import android.os.Bundle
import android.provider.Settings
import android.view.inputmethod.InputMethodManager
import androidx.activity.ComponentActivity
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.isSystemInDarkTheme
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.systemBarsPadding
import androidx.compose.foundation.layout.imePadding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.Button
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.FilterChip
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Slider
import androidx.compose.material3.Surface
import androidx.compose.material3.Switch
import androidx.compose.material3.Text
import androidx.compose.material3.darkColorScheme
import androidx.compose.material3.dynamicDarkColorScheme
import androidx.compose.material3.dynamicLightColorScheme
import androidx.compose.material3.lightColorScheme
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp

class SetupActivity : ComponentActivity() {
    private var tick by mutableIntStateOf(0)

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        enableEdgeToEdge()
        setContent {
            val dark = isSystemInDarkTheme()
            val ctx = LocalContext.current
            val scheme = when {
                Build.VERSION.SDK_INT >= 31 -> if (dark) dynamicDarkColorScheme(ctx) else dynamicLightColorScheme(ctx)
                dark -> darkColorScheme()
                else -> lightColorScheme()
            }
            MaterialTheme(colorScheme = scheme) {
                Surface(Modifier.fillMaxSize()) { SetupScreen(tick) }
            }
        }
    }

    override fun onResume() { super.onResume(); tick++ }
    override fun onWindowFocusChanged(hasFocus: Boolean) { super.onWindowFocusChanged(hasFocus); if (hasFocus) tick++ }
}

private fun isEnabled(ctx: Context): Boolean =
    ctx.getSystemService(InputMethodManager::class.java).enabledInputMethodList.any { it.packageName == ctx.packageName }

private fun isSelected(ctx: Context): Boolean =
    Settings.Secure.getString(ctx.contentResolver, Settings.Secure.DEFAULT_INPUT_METHOD)?.startsWith(ctx.packageName + "/") == true

@Composable
private fun SetupScreen(tick: Int) {
    val ctx = LocalContext.current
    val prefs = remember { Prefs(ctx) }
    val enabled = remember(tick) { isEnabled(ctx) }
    val selected = remember(tick) { isSelected(ctx) }

    Column(
        Modifier.fillMaxSize().systemBarsPadding().imePadding().verticalScroll(rememberScrollState()).padding(16.dp),
        verticalArrangement = Arrangement.spacedBy(12.dp),
    ) {
        Text("Tapline", style = MaterialTheme.typography.headlineMedium, fontWeight = FontWeight.Bold)
        Text("Keyboard with emoji, suggestions and clipboard. Works fully offline.",
            style = MaterialTheme.typography.bodyMedium, color = MaterialTheme.colorScheme.onSurfaceVariant)

        Step(1, "Turn on Tapline", enabled,
            "In the list, switch on Tapline. Android will warn that a keyboard can collect everything you type, " +
                "including passwords. That warning appears for every non-built-in keyboard. Tapline has no internet " +
                "permission, so nothing you type can leave the phone.") {
            Button({ ctx.startActivity(Intent(Settings.ACTION_INPUT_METHOD_SETTINGS)) }) { Text("Open keyboard settings") }
        }
        Step(2, "Switch to Tapline", selected,
            "Pick Tapline as the keyboard. On Samsung you can also set it in Settings > General management > " +
                "Keyboard list and default > Default keyboard.") {
            Button({ ctx.getSystemService(InputMethodManager::class.java).showInputMethodPicker() }, enabled = enabled) {
                Text("Choose keyboard")
            }
        }

        var test by remember { mutableStateOf("") }
        OutlinedTextField(test, { test = it }, Modifier.fillMaxWidth(), label = { Text("Try it here") }, minLines = 2)

        Section("Look")
        Chips("Theme", listOf("system" to "System", "light" to "Light", "dark" to "Dark", "black" to "Black"), prefs.theme) { prefs.theme = it }
        AccentChips(prefs)
        SliderRow("Key height", prefs.keyHeightDp, 42..70, "dp") { prefs.keyHeightDp = it }
        SwitchRow("Number row", "Always show 1-0 above the letters", prefs.numberRow) { prefs.numberRow = it }
        SwitchRow("Symbol hints", "Show long-press symbols on letter keys", prefs.symbolHints) { prefs.symbolHints = it }
        SwitchRow("Key borders", "Off gives a flat, borderless look", prefs.keyBorders) { prefs.keyBorders = it }

        Section("Tap glow")
        SwitchRow("Tap glow", "Colour ring around every key you press, like the charging ring", prefs.tapGlow) { prefs.tapGlow = it }
        Chips("Glow style", listOf("rainbow" to "Rainbow ring", "random" to "New colour each tap"), prefs.glowStyle) { prefs.glowStyle = it }
        SliderRow("Glow fade", prefs.glowFadeMs, 150..1500, "ms") { prefs.glowFadeMs = it }

        Section("Typing")
        SwitchRow("Suggestions", "Word suggestions above the keys", prefs.suggestions) { prefs.suggestions = it }
        SwitchRow("Autocorrect", "Fix typos when you press space. Backspace right after undoes it.", prefs.autocorrect) { prefs.autocorrect = it }
        SwitchRow("Auto-capitalise", "Capital letter at the start of sentences", prefs.autoCap) { prefs.autoCap = it }
        SwitchRow("Double-space period", "Two spaces type \". \"", prefs.doubleSpace) { prefs.doubleSpace = it }
        SwitchRow("Popup on keypress", "Show the letter above your finger", prefs.popupOnPress) { prefs.popupOnPress = it }
        SliderRow("Long-press delay", prefs.longPressMs, 150..700, "ms") { prefs.longPressMs = it }

        Section("Feedback")
        Chips("Vibration", listOf("0" to "Off", "1" to "Light", "2" to "Medium", "3" to "Strong"), prefs.vibration.toString()) {
            prefs.vibration = it.toInt()
        }
        SwitchRow("Key sound", "Uses the system touch sound volume", prefs.sound) { prefs.sound = it }

        Section("Clipboard & privacy")
        SwitchRow("Clipboard history", "Keep the last 30 copied texts (on the phone only). Passwords from password managers are skipped.",
            prefs.clipboardHistory) { prefs.clipboardHistory = it }
        var learned by remember { mutableIntStateOf(prefs.learnedWords().size) }
        Row(verticalAlignment = Alignment.CenterVertically) {
            Text("Learned words: $learned", Modifier.weight(1f))
            OutlinedButton({ prefs.clearLearned(); learned = 0 }) { Text("Clear") }
        }
        Row(verticalAlignment = Alignment.CenterVertically) {
            Text("Clipboard history", Modifier.weight(1f))
            OutlinedButton({ prefs.sp.edit().remove("clips").apply() }) { Text("Clear") }
        }

        Section("Tips")
        Text(
            "• Long-press a letter for its number or accents (é, ñ, ü).\n" +
                "• Slide along the space bar to move the cursor.\n" +
                "• Long-press space to switch keyboards.\n" +
                "• Double-tap shift for caps lock.\n" +
                "• Long-press an emoji with a skin tone to pick one; it's remembered.\n" +
                "• Tap the word in quotes in the bar to keep what you typed; Tapline learns it.",
            style = MaterialTheme.typography.bodyMedium,
        )
        Spacer(Modifier.height(24.dp))
    }
}

@Composable
private fun Step(n: Int, title: String, done: Boolean, body: String, action: @Composable () -> Unit) {
    Card(colors = CardDefaults.cardColors(
        containerColor = if (done) MaterialTheme.colorScheme.secondaryContainer else MaterialTheme.colorScheme.surfaceVariant)) {
        Column(Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
            Row(verticalAlignment = Alignment.CenterVertically) {
                Box(Modifier.size(28.dp).clip(CircleShape).background(MaterialTheme.colorScheme.primary), contentAlignment = Alignment.Center) {
                    Text(if (done) "✓" else "$n", color = MaterialTheme.colorScheme.onPrimary, fontWeight = FontWeight.Bold)
                }
                Spacer(Modifier.width(12.dp))
                Text(title + if (done) " (done)" else "", style = MaterialTheme.typography.titleMedium)
            }
            Text(body, style = MaterialTheme.typography.bodyMedium)
            action()
        }
    }
}

@Composable
private fun Section(title: String) {
    Spacer(Modifier.height(4.dp))
    HorizontalDivider()
    Text(title, style = MaterialTheme.typography.titleSmall, color = MaterialTheme.colorScheme.primary)
}

@Composable
private fun SwitchRow(title: String, sub: String, initial: Boolean, onChange: (Boolean) -> Unit) {
    var v by remember { mutableStateOf(initial) }
    Row(verticalAlignment = Alignment.CenterVertically) {
        Column(Modifier.weight(1f)) {
            Text(title, style = MaterialTheme.typography.bodyLarge)
            Text(sub, style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
        }
        Switch(v, { v = it; onChange(it) })
    }
}

@Composable
private fun SliderRow(title: String, initial: Int, range: IntRange, unit: String, onChange: (Int) -> Unit) {
    var v by remember { mutableIntStateOf(initial) }
    Column {
        Text("$title: $v $unit", style = MaterialTheme.typography.bodyLarge)
        Slider(v.toFloat(), { v = it.toInt() }, valueRange = range.first.toFloat()..range.last.toFloat(),
            onValueChangeFinished = { onChange(v) })
    }
}

@Composable
private fun Chips(title: String, options: List<Pair<String, String>>, initial: String, onChange: (String) -> Unit) {
    var v by remember { mutableStateOf(initial) }
    Column {
        Text(title, style = MaterialTheme.typography.bodyLarge)
        Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            for ((id, label) in options) FilterChip(v == id, { v = id; onChange(id) }, label = { Text(label) })
        }
    }
}

@Composable
private fun AccentChips(prefs: Prefs) {
    val ctx = LocalContext.current
    val dark = isSystemInDarkTheme()
    var v by remember { mutableStateOf(prefs.accent) }
    Column {
        Text("Accent colour: " + if (v == "dynamic") "from wallpaper" else v, style = MaterialTheme.typography.bodyLarge)
        Row(horizontalArrangement = Arrangement.spacedBy(10.dp), modifier = Modifier.padding(top = 6.dp)) {
            for (a in KbTheme.ACCENTS) {
                val c = Color(KbTheme.accentColor(ctx, a, dark))
                Box(
                    Modifier.size(36.dp).clip(CircleShape).background(c).clickable { v = a; prefs.accent = a },
                    contentAlignment = Alignment.Center,
                ) {
                    if (v == a) Text("✓", color = if (dark) Color.Black else Color.White, fontWeight = FontWeight.Bold)
                }
            }
        }
    }
}
