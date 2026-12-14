package com.scrat.lovequests.ui

import android.app.TimePickerDialog
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ArrowBack
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.scrat.lovequests.Repo
import com.scrat.lovequests.data.Category
import com.scrat.lovequests.notify.Reminders

@Composable
fun SettingsScreen(onBack: () -> Unit, askNotifications: () -> Unit) {
    val state by Repo.state.collectAsState()
    val s = state.settings
    val ctx = LocalContext.current
    var confirmReset by remember { mutableStateOf(false) }
    var name by remember { mutableStateOf(s.herName) }
    fun reschedule() { if (!Repo.demo) Reminders.schedule(ctx) }

    Column(Modifier.fillMaxSize().statusBarsPadding().navigationBarsPadding().verticalScroll(rememberScrollState()).padding(16.dp),
        verticalArrangement = Arrangement.spacedBy(12.dp)) {
        Row(verticalAlignment = Alignment.CenterVertically) {
            IconButton(onClick = onBack) { Icon(Icons.AutoMirrored.Filled.ArrowBack, "Back") }
            Text("Settings", fontSize = 24.sp, fontWeight = FontWeight.Bold)
        }
        LinkCard()
        if (!s.viewer) SoftCard {
            SectionTitle("Her")
            Spacer(Modifier.height(8.dp))
            OutlinedTextField(name, { name = it; Repo.settings { st -> st.copy(herName = it.trim()) } }, label = { Text("Her name") },
                singleLine = true, modifier = Modifier.fillMaxWidth(), shape = RoundedCornerShape(14.dp))
        }
        if (!s.viewer) SoftCard {
            SectionTitle("Daily quests")
            Spacer(Modifier.height(4.dp))
            Stepper("Quests per day", "${s.questsPerDay}",
                { Repo.settings { it.copy(questsPerDay = (it.questsPerDay - 1).coerceAtLeast(1)) } },
                { Repo.settings { it.copy(questsPerDay = (it.questsPerDay + 1).coerceAtMost(8)) }; Repo.topUpToday() })
            Text("New quests are picked automatically every morning, mixing love languages and avoiding repeats from the last 3 weeks.", color = Muted, fontSize = 12.sp)
        }
        SoftCard {
            SectionTitle("Notifications")
            ToggleRow(if (s.viewer) "Notifications" else "Daily notifications", s.notificationsOn) { on -> Repo.settings { it.copy(notificationsOn = on) }; if (on) askNotifications() else reschedule() }
            if (s.notificationsOn && state.linked) ToggleRow("Tell me when my partner completes a quest", s.partnerAlerts) { on -> Repo.settings { it.copy(partnerAlerts = on) } }
            if (s.notificationsOn && !s.viewer) {
                TimeRow("New quests at", s.morningMinutes) { m -> Repo.settings { it.copy(morningMinutes = m) }; reschedule() }
                ToggleRow("Evening reminder if quests are left", s.eveningOn) { on -> Repo.settings { it.copy(eveningOn = on) }; reschedule() }
                if (s.eveningOn) TimeRow("Evening reminder at", s.eveningMinutes) { m -> Repo.settings { it.copy(eveningMinutes = m) }; reschedule() }
                Text("Cycle heads-ups and birthday/anniversary reminders come with the morning notification.", color = Muted, fontSize = 12.sp)
                if (!Reminders.canPost(ctx)) {
                    Spacer(Modifier.height(6.dp))
                    Button(onClick = askNotifications) { Text("Allow notifications") }
                }
            }
        }
        if (!s.viewer) SoftCard {
            SectionTitle("Cycle")
            ToggleRow("Track her cycle and add phase-aware quests", s.cycleOn) { on -> Repo.settings { it.copy(cycleOn = on) } }
        }
        if (!s.viewer) SoftCard {
            SectionTitle("Quest categories")
            Text("Turn off anything that doesn't fit your relationship.", color = Muted, fontSize = 12.sp)
            Category.entries.forEach { c ->
                ToggleRow("${c.emoji}  ${c.label}", c.name !in s.disabledCats) { on ->
                    Repo.settings { it.copy(disabledCats = if (on) it.disabledCats - c.name else it.disabledCats + c.name) }
                }
            }
        }
        SoftCard {
            SectionTitle("Data")
            Spacer(Modifier.height(6.dp))
            Text(if (state.linked) "No account. Progress and notes are shared only with the phone using your code, end-to-end encrypted through the free ntfy.sh relay." else "Everything stays on this phone. No account.", color = Muted, fontSize = 12.sp)
            Spacer(Modifier.height(6.dp))
            OutlinedButton(onClick = { confirmReset = true }, colors = ButtonDefaults.outlinedButtonColors(contentColor = Color(0xFFD32F2F))) { Text("Reset everything") }
        }
        Text("Love Quests v${com.scrat.lovequests.BuildConfig.VERSION_NAME}", color = Muted, fontSize = 12.sp, modifier = Modifier.padding(start = 4.dp))
    }
    if (confirmReset) AlertDialog(
        onDismissRequest = { confirmReset = false },
        title = { Text("Reset everything?") },
        text = { Text("This deletes your quest history, cycle logs, notes and settings. Your flower starts over.") },
        confirmButton = { TextButton(onClick = { confirmReset = false; Repo.resetAll(); onBack() }) { Text("Reset", color = Color(0xFFD32F2F)) } },
        dismissButton = { TextButton(onClick = { confirmReset = false }) { Text("Cancel") } },
    )
}

@Composable
fun ToggleRow(label: String, on: Boolean, onChange: (Boolean) -> Unit) {
    Row(Modifier.fillMaxWidth().clickable { onChange(!on) }.padding(vertical = 4.dp), verticalAlignment = Alignment.CenterVertically) {
        Text(label, Modifier.weight(1f), color = Ink)
        Switch(on, onChange)
    }
}

@Composable
private fun TimeRow(label: String, minutes: Int, onPick: (Int) -> Unit) {
    val ctx = LocalContext.current
    Row(Modifier.fillMaxWidth().clickable {
        TimePickerDialog(ctx, { _, h, m -> onPick(h * 60 + m) }, minutes / 60, minutes % 60, false).show()
    }.padding(vertical = 10.dp), verticalAlignment = Alignment.CenterVertically) {
        Text(label, Modifier.weight(1f), color = Ink)
        Text(fmtMinutes(minutes), color = Rose, fontWeight = FontWeight.SemiBold)
    }
}

@Composable
private fun LinkCard() {
    val state by Repo.state.collectAsState()
    val s = state.settings
    val online by com.scrat.lovequests.Sync.online.collectAsState()
    var dialog by remember { mutableStateOf(false) }
    var confirmUnlink by remember { mutableStateOf(false) }
    SoftCard {
        SectionTitle("Link with partner")
        Spacer(Modifier.height(4.dp))
        if (!state.linked) {
            Text("Type the same code on two phones to see each other's progress and share notes.", color = Muted, fontSize = 12.sp)
            Spacer(Modifier.height(8.dp))
            Button(onClick = { dialog = true }) { Text("Link with a code") }
        } else {
            Row(verticalAlignment = Alignment.CenterVertically) {
                Column(Modifier.weight(1f)) {
                    Text("Code ${s.linkCode}", fontWeight = FontWeight.SemiBold)
                    Text(
                        (if (online) "Connected" else "Offline") + (state.partner?.let { " · partner: ${it.name.ifBlank { "linked" }}" } ?: " · waiting for partner"),
                        color = Muted, fontSize = 12.sp,
                    )
                }
                TextButton(onClick = { dialog = true }) { Text("Change") }
                TextButton(onClick = { confirmUnlink = true }) { Text("Unlink", color = Color(0xFFD32F2F)) }
            }
            ToggleRow("This phone only views my partner (no quests here)", s.viewer) { on ->
                Repo.settings { it.copy(viewer = on) }
                if (!on) Repo.ensureToday()
            }
        }
    }
    if (dialog) LinkDialog(viewer = s.viewer, onDismiss = { dialog = false })
    if (confirmUnlink) AlertDialog(
        onDismissRequest = { confirmUnlink = false },
        title = { Text("Unlink?") },
        text = { Text("This phone stops sharing. Your own quests and notes stay.") },
        confirmButton = { TextButton(onClick = { confirmUnlink = false; com.scrat.lovequests.Sync.unlink(); if (s.viewer) Repo.settings { it.copy(viewer = false, onboarded = false) } }) { Text("Unlink") } },
        dismissButton = { TextButton(onClick = { confirmUnlink = false }) { Text("Cancel") } },
    )
}
