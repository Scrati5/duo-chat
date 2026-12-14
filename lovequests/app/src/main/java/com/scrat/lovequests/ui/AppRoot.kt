package com.scrat.lovequests.ui

import android.app.DatePickerDialog
import android.content.Context
import android.util.Log
import androidx.activity.compose.BackHandler
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.*
import androidx.compose.material.icons.outlined.*
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.scrat.lovequests.Repo
import com.scrat.lovequests.data.Category
import java.time.LocalDate
import java.time.format.DateTimeFormatter

private data class TabDef(val key: String, val label: String, val on: ImageVector, val off: ImageVector)

private val tabToday = TabDef("today", "Today", Icons.Filled.LocalFlorist, Icons.Outlined.LocalFlorist)
private val tabCycle = TabDef("cycle", "Cycle", Icons.Filled.DarkMode, Icons.Outlined.DarkMode)
private val tabLibrary = TabDef("library", "Quests", Icons.Filled.AutoAwesome, Icons.Outlined.AutoAwesome)
private val tabHer = TabDef("her", "Her", Icons.Filled.Favorite, Icons.Outlined.FavoriteBorder)
private val tabPartner = TabDef("partner", "Partner", Icons.Filled.People, Icons.Outlined.People)
private val tabNotes = TabDef("her", "Notes", Icons.Filled.Favorite, Icons.Outlined.FavoriteBorder)

@Composable
fun AppRoot(tab: MutableState<String>, demoScreen: String?, askNotifications: () -> Unit) {
    val state by Repo.state.collectAsState()
    var showSettings by remember { mutableStateOf(demoScreen == "settings") }
    var forceOnboarding by remember { mutableStateOf(demoScreen == "onboarding") }
    LaunchedEffect(demoScreen) {
        if (demoScreen != null && demoScreen != "settings" && demoScreen != "onboarding") tab.value = if (demoScreen == "viewer") "partner" else demoScreen
    }

    if (!state.settings.onboarded || forceOnboarding) {
        Onboarding(onDone = { forceOnboarding = false; askNotifications() })
        LaunchedEffect(Unit) { Log.i("LQTEST", "screen onboarding shown") }
        return
    }
    if (showSettings) {
        BackHandler { showSettings = false }
        SettingsScreen(onBack = { showSettings = false }, askNotifications = askNotifications)
        LaunchedEffect(Unit) { Log.i("LQTEST", "screen settings shown") }
        return
    }
    val viewer = state.settings.viewer
    val tabs = when {
        viewer -> listOf(tabPartner, tabNotes)
        state.linked -> listOf(tabToday, tabCycle, tabLibrary, tabHer, tabPartner)
        else -> listOf(tabToday, tabCycle, tabLibrary, tabHer)
    }
    if (tabs.none { it.key == tab.value }) tab.value = tabs.first().key
    Scaffold(
        containerColor = MaterialTheme.colorScheme.background,
        bottomBar = {
            NavigationBar(containerColor = Color.White, tonalElevation = 0.dp) {
                tabs.forEach { t ->
                    val sel = tab.value == t.key
                    NavigationBarItem(
                        selected = sel,
                        onClick = { tab.value = t.key },
                        icon = { Icon(if (sel) t.on else t.off, t.label) },
                        label = { Text(t.label, maxLines = 1, fontSize = 11.sp) },
                        colors = NavigationBarItemDefaults.colors(indicatorColor = MaterialTheme.colorScheme.primaryContainer),
                    )
                }
            }
        },
    ) { pad ->
        Box(Modifier.padding(pad).fillMaxSize()) {
            when (tab.value) {
                "cycle" -> CycleScreen()
                "library" -> LibraryScreen()
                "her" -> HerScreen()
                "partner" -> PartnerScreen(onSettings = if (viewer) ({ showSettings = true }) else null)
                else -> TodayScreen(onSettings = { showSettings = true }, onCycle = { tab.value = "cycle" })
            }
        }
        LaunchedEffect(tab.value) { Log.i("LQTEST", "screen ${tab.value} shown") }
    }
}

@Composable
fun CategoryChip(c: Category, small: Boolean = false) {
    val col = Color(c.color)
    Row(
        Modifier.clip(RoundedCornerShape(50)).background(col.copy(alpha = 0.13f)).padding(horizontal = if (small) 8.dp else 10.dp, vertical = 3.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Text(c.emoji, fontSize = if (small) 11.sp else 12.sp)
        Spacer(Modifier.width(4.dp))
        Text(c.label, color = col, fontSize = if (small) 11.sp else 12.sp, fontWeight = FontWeight.SemiBold)
    }
}

@Composable
fun SoftCard(modifier: Modifier = Modifier, content: @Composable ColumnScope.() -> Unit) {
    Card(
        modifier = modifier.fillMaxWidth(),
        shape = RoundedCornerShape(22.dp),
        colors = CardDefaults.cardColors(containerColor = CardBg),
        elevation = CardDefaults.cardElevation(defaultElevation = 1.dp),
    ) { Column(Modifier.padding(16.dp), content = content) }
}

@Composable
fun SectionTitle(text: String, modifier: Modifier = Modifier) {
    Text(text, modifier = modifier, fontSize = 18.sp, fontWeight = FontWeight.Bold, color = Ink)
}

fun pickDate(ctx: Context, initial: LocalDate = LocalDate.now(), maxToday: Boolean = true, onPick: (LocalDate) -> Unit) {
    val dlg = DatePickerDialog(ctx, { _, y, m, d -> onPick(LocalDate.of(y, m + 1, d)) }, initial.year, initial.monthValue - 1, initial.dayOfMonth)
    if (maxToday) dlg.datePicker.maxDate = System.currentTimeMillis()
    dlg.show()
}

val nice: DateTimeFormatter = DateTimeFormatter.ofPattern("EEE, MMM d")
fun fmtDay(epochDay: Long): String = LocalDate.ofEpochDay(epochDay).format(nice)
fun fmtMinutes(m: Int): String {
    val h = m / 60; val mm = m % 60
    val ap = if (h < 12) "AM" else "PM"
    val h12 = if (h % 12 == 0) 12 else h % 12
    return "%d:%02d %s".format(h12, mm, ap)
}
