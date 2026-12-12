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
        SoftCard {
            SectionTitle("Her")
            Spacer(Modifier.height(8.dp))
            OutlinedTextField(name, { name = it; Repo.settings { st -> st.copy(herName = it.trim()) } }, label = { Text("Her name") },
                singleLine = true, modifier = Modifier.fillMaxWidth(), shape = RoundedCornerShape(14.dp))
        }
        SoftCard {
            SectionTitle("Daily quests")
            Spacer(Modifier.height(4.dp))
            Stepper("Quests per day", "${s.questsPerDay}",
                { Repo.settings { it.copy(questsPerDay = (it.questsPerDay - 1).coerceAtLeast(1)) } },
                { Repo.settings { it.copy(questsPerDay = (it.questsPerDay + 1).coerceAtMost(8)) }; Repo.topUpToday() })
            Text("New quests are picked automatically every morning, mixing love languages and avoiding repeats from the last 3 weeks.", color = Muted, fontSize = 12.sp)
        }
        SoftCard {
            SectionTitle("Notifications")
            ToggleRow("Daily notifications", s.notificationsOn) { on -> Repo.settings { it.copy(notificationsOn = on) }; if (on) askNotifications() else reschedule() }
            if (s.notificationsOn) {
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
        SoftCard {
            SectionTitle("Cycle")
            ToggleRow("Track her cycle and add phase-aware quests", s.cycleOn) { on -> Repo.settings { it.copy(cycleOn = on) } }
        }
        SoftCard {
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
            Text("Everything stays on this phone. No account, no internet.", color = Muted, fontSize = 12.sp)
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
