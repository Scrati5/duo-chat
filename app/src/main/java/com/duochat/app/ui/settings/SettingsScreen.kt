package com.duochat.app.ui.settings

import android.os.Build
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.horizontalScroll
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
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ArrowBack
import androidx.compose.material.icons.automirrored.filled.Logout
import androidx.compose.material.icons.filled.PersonAdd
import androidx.compose.material.icons.filled.Refresh
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.FilterChip
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.ListItem
import androidx.compose.material3.ListItemDefaults
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Scaffold
import androidx.compose.material3.SegmentedButton
import androidx.compose.material3.SegmentedButtonDefaults
import androidx.compose.material3.SingleChoiceSegmentedButtonRow
import androidx.compose.material3.Slider
import androidx.compose.material3.Switch
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.TopAppBar
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.duochat.app.AppContainer
import com.duochat.app.data.AppSettings
import com.duochat.app.data.ThemeMode
import com.duochat.app.ui.components.Avatar
import com.duochat.app.ui.components.ColorPickerDialog
import com.duochat.app.ui.components.ColorSwatch
import com.duochat.app.ui.components.InviteDialog
import com.duochat.app.ui.components.presetColors
import com.duochat.app.ui.theme.fontFamilies
import com.duochat.app.ui.theme.fontFamilyFor
import com.duochat.app.ui.theme.isDarkTheme
import com.duochat.app.ui.theme.wallpaperBrush
import com.duochat.app.ui.theme.wallpapers
import kotlinx.coroutines.launch
import kotlin.math.roundToInt

private enum class ColorTarget(val title: String) {
    ACCENT("Accent color"),
    MY_BUBBLE("My bubble"),
    MY_TEXT("My text"),
    THEIR_BUBBLE("Their bubble"),
    THEIR_TEXT("Their text"),
    AVATAR("Avatar color"),
}

/** Ready-made bubble color combos. */
private data class BubblePreset(val name: String, val myBubble: Long, val myText: Long, val theirBubble: Long, val theirText: Long)

private val bubblePresets = listOf(
    BubblePreset("Classic", 0xFF6750A4, 0xFFFFFFFF, 0xFFE8DEF8, 0xFF1D1B20),
    BubblePreset("Ocean", 0xFF1E88E5, 0xFFFFFFFF, 0xFFE3F2FD, 0xFF0D2236),
    BubblePreset("Mint", 0xFF00897B, 0xFFFFFFFF, 0xFFDCF8C6, 0xFF13291F),
    BubblePreset("Candy", 0xFFD81B60, 0xFFFFFFFF, 0xFFFFE0EC, 0xFF3A1A26),
    BubblePreset("Sunny", 0xFFFDD835, 0xFF212121, 0xFFFFF8E1, 0xFF3A2A14),
    BubblePreset("Mono", 0xFF212121, 0xFFFFFFFF, 0xFFEEEEEE, 0xFF212121),
)

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun SettingsScreen(container: AppContainer, settings: AppSettings, onBack: () -> Unit) {
    val scope = rememberCoroutineScope()
    val auth = container.auth
    val myUid = auth.currentUid.orEmpty()
    val meFlow = remember(myUid) { container.chats.user(myUid) }
    val me by meFlow.collectAsStateWithLifecycle(initialValue = null)
    var name by rememberSaveable { mutableStateOf("") }
    var nameLoaded by rememberSaveable { mutableStateOf(false) }
    var picking by remember { mutableStateOf<ColorTarget?>(null) }
    var showInvite by remember { mutableStateOf(false) }
    var confirmReset by remember { mutableStateOf(false) }

    LaunchedEffect(me) {
        val m = me
        if (!nameLoaded && m != null) {
            name = m.displayName
            nameLoaded = true
        }
    }

    fun update(t: (AppSettings) -> AppSettings) {
        scope.launch { container.settings.update(t) }
    }

    Scaffold(
        topBar = {
            TopAppBar(
                title = { Text("Settings") },
                navigationIcon = { IconButton(onClick = onBack) { Icon(Icons.AutoMirrored.Filled.ArrowBack, contentDescription = "Back") } },
            )
        },
    ) { padding ->
        Column(
            Modifier
                .padding(padding)
                .fillMaxSize()
                .verticalScroll(rememberScrollState())
                .padding(bottom = 32.dp),
        ) {
            // ---------- Profile ----------
            Section("Profile")
            Row(Modifier.padding(horizontal = 16.dp), verticalAlignment = Alignment.CenterVertically) {
                Avatar(
                    name = name.ifBlank { me?.displayName ?: "" },
                    color = me?.avatarColor ?: 0xFF6750A4,
                    size = 64.dp,
                    modifier = Modifier.clickable { picking = ColorTarget.AVATAR },
                )
                Spacer(Modifier.width(16.dp))
                Column(Modifier.weight(1f)) {
                    OutlinedTextField(
                        value = name,
                        onValueChange = { name = it },
                        label = { Text("Display name") },
                        singleLine = true,
                        modifier = Modifier.fillMaxWidth(),
                    )
                    Text(
                        auth.currentEmail.orEmpty(),
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                        modifier = Modifier.padding(top = 4.dp),
                    )
                }
            }
            Row(Modifier.padding(horizontal = 16.dp, vertical = 4.dp)) {
                TextButton(
                    onClick = { scope.launch { runCatching { auth.updateDisplayName(name) } } },
                    enabled = name.isNotBlank() && name.trim() != me?.displayName,
                ) { Text("Save name") }
                Text(
                    "Tap your avatar to change its color",
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                    modifier = Modifier.align(Alignment.CenterVertically),
                )
            }

            // ---------- Appearance ----------
            Section("Appearance")
            Text("Theme", style = MaterialTheme.typography.bodyLarge, modifier = Modifier.padding(horizontal = 16.dp))
            SingleChoiceSegmentedButtonRow(Modifier.fillMaxWidth().padding(horizontal = 16.dp, vertical = 8.dp)) {
                val modes = listOf(ThemeMode.SYSTEM to "System", ThemeMode.LIGHT to "Light", ThemeMode.DARK to "Dark")
                modes.forEachIndexed { i, (mode, label) ->
                    SegmentedButton(
                        selected = settings.themeMode == mode,
                        onClick = { update { it.copy(themeMode = mode) } },
                        shape = SegmentedButtonDefaults.itemShape(index = i, count = modes.size),
                    ) { Text(label) }
                }
            }
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.S) {
                SwitchRow("Wallpaper colors", "Use colors from your phone's wallpaper", settings.dynamicColor) { v ->
                    update { it.copy(dynamicColor = v) }
                }
            }
            SwitchRow("Pure black dark mode", "Saves battery on OLED screens", settings.amoled) { v ->
                update { it.copy(amoled = v) }
            }
            if (!settings.dynamicColor) {
                ColorRow("Accent color", settings.accent) { picking = ColorTarget.ACCENT }
                Row(
                    Modifier.fillMaxWidth().horizontalScroll(rememberScrollState()).padding(horizontal = 16.dp, vertical = 4.dp),
                    horizontalArrangement = Arrangement.spacedBy(8.dp),
                ) {
                    presetColors.take(16).forEach { c ->
                        ColorSwatch(color = c, selected = c == settings.accent) { update { it.copy(accent = c) } }
                    }
                }
            }

            // ---------- Chat bubbles ----------
            Section("Chat bubbles")
            BubblePreview(settings)
            Row(
                Modifier.fillMaxWidth().horizontalScroll(rememberScrollState()).padding(horizontal = 16.dp, vertical = 8.dp),
                horizontalArrangement = Arrangement.spacedBy(8.dp),
            ) {
                bubblePresets.forEach { p ->
                    val selected = settings.myBubble == p.myBubble && settings.theirBubble == p.theirBubble &&
                        settings.myText == p.myText && settings.theirText == p.theirText
                    FilterChip(
                        selected = selected,
                        onClick = {
                            update { it.copy(myBubble = p.myBubble, myText = p.myText, theirBubble = p.theirBubble, theirText = p.theirText) }
                        },
                        label = { Text(p.name) },
                        leadingIcon = {
                            Box(Modifier.size(16.dp).clip(CircleShape).background(Color(p.myBubble)))
                        },
                    )
                }
            }
            ColorRow("My bubble", settings.myBubble) { picking = ColorTarget.MY_BUBBLE }
            ColorRow("My text", settings.myText) { picking = ColorTarget.MY_TEXT }
            ColorRow("Their bubble", settings.theirBubble) { picking = ColorTarget.THEIR_BUBBLE }
            ColorRow("Their text", settings.theirText) { picking = ColorTarget.THEIR_TEXT }
            SliderRow(
                title = "Text size",
                valueLabel = "${(settings.fontScale * 100).roundToInt()}%",
                value = settings.fontScale,
                range = 0.8f..1.5f,
                steps = 6,
            ) { v -> update { it.copy(fontScale = v) } }
            SliderRow(
                title = "Bubble roundness",
                valueLabel = "${settings.bubbleRadius} dp",
                value = settings.bubbleRadius.toFloat(),
                range = 4f..28f,
                steps = 11,
            ) { v -> update { it.copy(bubbleRadius = v.roundToInt()) } }
            Text("Font", style = MaterialTheme.typography.bodyLarge, modifier = Modifier.padding(start = 16.dp, top = 8.dp))
            Row(
                Modifier.fillMaxWidth().horizontalScroll(rememberScrollState()).padding(horizontal = 16.dp, vertical = 4.dp),
                horizontalArrangement = Arrangement.spacedBy(8.dp),
            ) {
                fontFamilies.forEachIndexed { i, (label, family) ->
                    FilterChip(
                        selected = settings.fontFamily == i,
                        onClick = { update { it.copy(fontFamily = i) } },
                        label = { Text(label, fontFamily = family) },
                    )
                }
            }
            Text("Chat wallpaper", style = MaterialTheme.typography.bodyLarge, modifier = Modifier.padding(start = 16.dp, top = 12.dp))
            WallpaperPicker(settings) { i -> update { it.copy(wallpaper = i) } }

            // ---------- Behaviour ----------
            Section("Chat behavior")
            SwitchRow("Show timestamps", "Show the time under each message", settings.showTimestamps) { v ->
                update { it.copy(showTimestamps = v) }
            }
            SwitchRow("Enter to send", "The keyboard's Enter key sends the message", settings.enterToSend) { v ->
                update { it.copy(enterToSend = v) }
            }
            SliderRow(
                title = "Photo quality",
                valueLabel = "${settings.imageQuality}%",
                value = settings.imageQuality.toFloat(),
                range = 50f..95f,
                steps = 8,
            ) { v -> update { it.copy(imageQuality = v.roundToInt()) } }

            // ---------- Account ----------
            Section("Account")
            ListItem(
                headlineContent = { Text("Invite someone") },
                supportingContent = { Text("Share the setup code so they connect to the same chat server") },
                leadingContent = { Icon(Icons.Default.PersonAdd, contentDescription = null) },
                modifier = Modifier.clickable { showInvite = true },
                colors = ListItemDefaults.colors(containerColor = Color.Transparent),
            )
            ListItem(
                headlineContent = { Text("Reset appearance") },
                supportingContent = { Text("Put colors, sizes and theme back to the defaults") },
                leadingContent = { Icon(Icons.Default.Refresh, contentDescription = null) },
                modifier = Modifier.clickable { confirmReset = true },
                colors = ListItemDefaults.colors(containerColor = Color.Transparent),
            )
            HorizontalDivider(Modifier.padding(vertical = 8.dp))
            OutlinedButton(
                onClick = { auth.signOut() },
                modifier = Modifier.fillMaxWidth().padding(horizontal = 16.dp),
            ) {
                Icon(Icons.AutoMirrored.Filled.Logout, contentDescription = null)
                Spacer(Modifier.width(8.dp))
                Text("Sign out")
            }
        }
    }

    if (showInvite) InviteDialog(onDismiss = { showInvite = false })

    if (confirmReset) {
        AlertDialog(
            onDismissRequest = { confirmReset = false },
            title = { Text("Reset appearance?") },
            text = { Text("All your color, size and theme choices go back to the defaults.") },
            confirmButton = {
                TextButton(onClick = {
                    confirmReset = false
                    scope.launch { container.settings.reset() }
                }) { Text("Reset") }
            },
            dismissButton = { TextButton(onClick = { confirmReset = false }) { Text("Cancel") } },
        )
    }

    picking?.let { target ->
        val initial = when (target) {
            ColorTarget.ACCENT -> settings.accent
            ColorTarget.MY_BUBBLE -> settings.myBubble
            ColorTarget.MY_TEXT -> settings.myText
            ColorTarget.THEIR_BUBBLE -> settings.theirBubble
            ColorTarget.THEIR_TEXT -> settings.theirText
            ColorTarget.AVATAR -> me?.avatarColor ?: 0xFF6750A4
        }
        ColorPickerDialog(
            title = target.title,
            initial = initial,
            onDismiss = { picking = null },
            onPick = { c ->
                picking = null
                when (target) {
                    ColorTarget.ACCENT -> update { it.copy(accent = c) }
                    ColorTarget.MY_BUBBLE -> update { it.copy(myBubble = c) }
                    ColorTarget.MY_TEXT -> update { it.copy(myText = c) }
                    ColorTarget.THEIR_BUBBLE -> update { it.copy(theirBubble = c) }
                    ColorTarget.THEIR_TEXT -> update { it.copy(theirText = c) }
                    ColorTarget.AVATAR -> scope.launch { runCatching { auth.updateAvatarColor(c) } }
                }
            },
        )
    }
}

@Composable
private fun Section(title: String) {
    Text(
        title,
        style = MaterialTheme.typography.titleSmall,
        color = MaterialTheme.colorScheme.primary,
        fontWeight = FontWeight.SemiBold,
        modifier = Modifier.padding(start = 16.dp, end = 16.dp, top = 24.dp, bottom = 8.dp),
    )
}

@Composable
private fun SwitchRow(title: String, subtitle: String, checked: Boolean, onChange: (Boolean) -> Unit) {
    ListItem(
        headlineContent = { Text(title) },
        supportingContent = { Text(subtitle) },
        trailingContent = { Switch(checked = checked, onCheckedChange = onChange) },
        modifier = Modifier.clickable { onChange(!checked) },
        colors = ListItemDefaults.colors(containerColor = Color.Transparent),
    )
}

@Composable
private fun ColorRow(title: String, color: Long, onClick: () -> Unit) {
    ListItem(
        headlineContent = { Text(title) },
        trailingContent = {
            Box(
                Modifier
                    .size(32.dp)
                    .clip(CircleShape)
                    .background(Color(color))
                    .border(1.dp, MaterialTheme.colorScheme.outlineVariant, CircleShape)
            )
        },
        modifier = Modifier.clickable(onClick = onClick),
        colors = ListItemDefaults.colors(containerColor = Color.Transparent),
    )
}

@Composable
private fun SliderRow(
    title: String,
    valueLabel: String,
    value: Float,
    range: ClosedFloatingPointRange<Float>,
    steps: Int,
    onChange: (Float) -> Unit,
) {
    // Local state keeps dragging smooth; DataStore is written as the value changes.
    var local by remember(value) { mutableStateOf(value) }
    Column(Modifier.padding(horizontal = 16.dp, vertical = 4.dp)) {
        Row {
            Text(title, style = MaterialTheme.typography.bodyLarge, modifier = Modifier.weight(1f))
            Text(valueLabel, style = MaterialTheme.typography.bodyMedium, color = MaterialTheme.colorScheme.onSurfaceVariant)
        }
        Slider(
            value = local,
            onValueChange = { local = it },
            onValueChangeFinished = { onChange(local) },
            valueRange = range,
            steps = steps,
        )
    }
}

@Composable
private fun BubblePreview(settings: AppSettings) {
    val dark = isDarkTheme(settings)
    val brush = wallpaperBrush(settings.wallpaper, dark)
    val r = settings.bubbleRadius.dp
    val family = fontFamilyFor(settings.fontFamily)
    Card(
        modifier = Modifier.fillMaxWidth().padding(horizontal = 16.dp),
        colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surfaceContainerHigh),
    ) {
        val inner = Modifier.fillMaxWidth()
        Column(
            (if (brush != null) inner.background(brush) else inner).padding(14.dp),
            verticalArrangement = Arrangement.spacedBy(8.dp),
        ) {
            Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.Start) {
                Text(
                    "Hey! How do my bubbles look? 👀",
                    color = Color(settings.theirText),
                    fontFamily = family,
                    fontSize = (16f * settings.fontScale).sp,
                    modifier = Modifier
                        .widthIn(max = 260.dp)
                        .clip(RoundedCornerShape(r, r, r, 4.dp))
                        .background(Color(settings.theirBubble))
                        .padding(horizontal = 14.dp, vertical = 9.dp),
                )
            }
            Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.End) {
                Text(
                    "Looking great ✨",
                    color = Color(settings.myText),
                    fontFamily = family,
                    fontSize = (16f * settings.fontScale).sp,
                    modifier = Modifier
                        .widthIn(max = 260.dp)
                        .clip(RoundedCornerShape(r, r, 4.dp, r))
                        .background(Color(settings.myBubble))
                        .padding(horizontal = 14.dp, vertical = 9.dp),
                )
            }
        }
    }
}

@Composable
private fun WallpaperPicker(settings: AppSettings, onPick: (Int) -> Unit) {
    val dark = isDarkTheme(settings)
    Row(
        Modifier.fillMaxWidth().horizontalScroll(rememberScrollState()).padding(horizontal = 16.dp, vertical = 8.dp),
        horizontalArrangement = Arrangement.spacedBy(12.dp),
    ) {
        wallpapers.forEachIndexed { i, wp ->
            val selected = settings.wallpaper == i
            Column(horizontalAlignment = Alignment.CenterHorizontally, modifier = Modifier.clickable { onPick(i) }) {
                val shape = RoundedCornerShape(12.dp)
                val brush = wallpaperBrush(i, dark)
                val box = Modifier
                    .size(width = 56.dp, height = 80.dp)
                    .clip(shape)
                Box(
                    (if (brush != null) box.background(brush) else box.background(MaterialTheme.colorScheme.background))
                        .border(
                            if (selected) 3.dp else 1.dp,
                            if (selected) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.outlineVariant,
                            shape,
                        )
                )
                Spacer(Modifier.height(4.dp))
                Text(wp.name, style = MaterialTheme.typography.labelSmall)
            }
        }
    }
}
