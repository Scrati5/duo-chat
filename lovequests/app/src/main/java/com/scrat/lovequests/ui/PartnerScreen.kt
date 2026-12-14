package com.scrat.lovequests.ui

import androidx.compose.foundation.background
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.CheckCircle
import androidx.compose.material.icons.outlined.Circle
import androidx.compose.material.icons.outlined.Settings
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextDecoration
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.scrat.lovequests.Repo
import com.scrat.lovequests.Sync
import com.scrat.lovequests.data.Flower
import com.scrat.lovequests.data.LinkKey
import com.scrat.lovequests.data.PartnerCard
import java.time.LocalDate
import java.time.format.TextStyle
import java.util.Locale

@Composable
fun PartnerScreen(onSettings: (() -> Unit)?) {
    val state by Repo.state.collectAsState()
    val online by Sync.online.collectAsState()
    val card = state.partner
    val today = Repo.today()
    var linking by remember { mutableStateOf(false) }

    LazyColumn(
        Modifier.fillMaxSize().statusBarsPadding(),
        contentPadding = PaddingValues(16.dp),
        verticalArrangement = Arrangement.spacedBy(12.dp),
    ) {
        item {
            Row(verticalAlignment = Alignment.CenterVertically) {
                Column(Modifier.weight(1f)) {
                    Text(card?.name?.ifBlank { null }?.let { "$it's progress" } ?: "Partner", fontSize = 26.sp, fontWeight = FontWeight.Bold, color = Ink)
                    LinkStatus(state.linked, online || Repo.demo, card)
                }
                if (onSettings != null) IconButton(onClick = onSettings) { Icon(Icons.Outlined.Settings, "Settings", tint = Muted) }
            }
        }
        if (!state.linked) {
            item {
                SoftCard {
                    Text("🔗", fontSize = 30.sp)
                    Text("Link two phones", fontWeight = FontWeight.Bold, fontSize = 18.sp)
                    Spacer(Modifier.height(4.dp))
                    Text("Type the same code on both phones to see each other's progress and share notes.", color = Muted, fontSize = 13.sp)
                    Spacer(Modifier.height(10.dp))
                    Button(onClick = { linking = true }) { Text("Enter link code") }
                }
            }
        } else if (card == null) {
            item {
                SoftCard {
                    Text("Waiting for the other phone…", fontWeight = FontWeight.SemiBold)
                    Spacer(Modifier.height(4.dp))
                    Text("Open Love Quests on the other phone and link it with the same code (${state.settings.linkCode}). Both need internet.", color = Muted, fontSize = 13.sp)
                }
            }
        } else if (card.viewer) {
            item {
                SoftCard {
                    Text("💞 ${card.name.ifBlank { "Your partner" }} is linked", fontWeight = FontWeight.SemiBold)
                    Spacer(Modifier.height(4.dp))
                    Text("They can see your flower, today's quests and streak, and you share the notes in the Her tab.", color = Muted, fontSize = 13.sp)
                }
            }
        } else {
            item { PartnerFlower(card, today) }
            item {
                Row(verticalAlignment = Alignment.Bottom) {
                    SectionTitle(if (card.day == today) "Today's quests" else "Quests on ${fmtDay(card.day)}", Modifier.weight(1f))
                    Text("${card.today.count { it.done }}/${card.today.size}", color = Muted, fontWeight = FontWeight.SemiBold)
                }
            }
            if (card.today.isEmpty()) item { Text("No quests yet today.", color = Muted) }
            items(card.today) { q ->
                SoftCard {
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        Icon(if (q.done) Icons.Filled.CheckCircle else Icons.Outlined.Circle, null, tint = if (q.done) Leaf else Muted.copy(alpha = 0.5f))
                        Spacer(Modifier.width(10.dp))
                        Column(Modifier.weight(1f)) {
                            Text("${q.emoji} ${q.category}${if (q.bonus) " · bonus" else ""}", fontSize = 11.sp, color = Muted)
                            Text(q.title, color = if (q.done) Muted else Ink, fontWeight = FontWeight.SemiBold,
                                textDecoration = if (q.done) TextDecoration.LineThrough else null)
                        }
                    }
                }
            }
            item { WeekCard(card, today) }
            if (card.recent.isNotEmpty()) item {
                SoftCard {
                    SectionTitle("Recently completed")
                    Spacer(Modifier.height(6.dp))
                    card.recent.forEach { r ->
                        Row(Modifier.padding(vertical = 3.dp)) {
                            Text(r.emoji, Modifier.width(26.dp))
                            Text(r.title, Modifier.weight(1f), fontSize = 14.sp, color = Ink)
                            Text(dayLabel(r.day, today), fontSize = 12.sp, color = Muted)
                        }
                    }
                }
            }
        }
    }
    if (linking) LinkDialog(viewer = state.settings.viewer, onDismiss = { linking = false })
}

private fun dayLabel(d: Long, today: Long) = when (today - d) { 0L -> "today"; 1L -> "yesterday"; else -> "${today - d}d ago" }

@Composable
private fun LinkStatus(linked: Boolean, online: Boolean, card: PartnerCard?) {
    val (dot, text) = when {
        !linked -> Color(0xFFBDBDBD) to "Not linked"
        card == null -> (if (online) Color(0xFFFFB300) else Color(0xFFBDBDBD)) to (if (online) "Linked · waiting for partner" else "Linked · offline")
        else -> (if (online) Leaf else Color(0xFFBDBDBD)) to "Updated ${ago(card.sentAt)}"
    }
    Row(verticalAlignment = Alignment.CenterVertically) {
        Box(Modifier.size(8.dp).clip(CircleShape).background(dot)); Spacer(Modifier.width(6.dp))
        Text(text, color = Muted, fontSize = 13.sp)
    }
}

private fun ago(ms: Long): String {
    val m = (System.currentTimeMillis() - ms) / 60_000
    return when { m < 1 -> "just now"; m < 60 -> "${m}m ago"; m < 1440 -> "${m / 60}h ago"; else -> "${m / 1440}d ago" }
}

@Composable
private fun PartnerFlower(card: PartnerCard, today: Long) {
    // A card from an earlier day means they haven't opened the app today; show it as it was.
    val (mood, text) = Flower.mood(card.health)
    SoftCard {
        Box(Modifier.fillMaxWidth().height(220.dp).clip(RoundedCornerShape(16.dp))
            .background(Brush.verticalGradient(listOf(Color(0xFFFFEEF2), Color(0xFFFFF9F5))))) {
            FlowerView(card.health, Modifier.fillMaxSize().padding(8.dp))
        }
        Spacer(Modifier.height(8.dp))
        Row(verticalAlignment = Alignment.CenterVertically) {
            Text("${card.name.ifBlank { "Their" }}'s flower: $mood", fontWeight = FontWeight.Bold, color = Ink, modifier = Modifier.weight(1f))
            Text("${(card.health * 100).toInt()}%", fontWeight = FontWeight.Bold, color = Rose)
        }
        Text(text, color = Muted, fontSize = 13.sp)
        Spacer(Modifier.height(12.dp))
        Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceEvenly) {
            MiniStat("🔥", "${card.streak}", "day streak")
            MiniStat("✅", "${card.total}", "quests done")
            MiniStat("🏆", "${card.best}", "best streak")
        }
    }
}

@Composable
private fun MiniStat(e: String, v: String, l: String) {
    Column(horizontalAlignment = Alignment.CenterHorizontally) {
        Text(e, fontSize = 20.sp); Text(v, fontSize = 20.sp, fontWeight = FontWeight.Bold, color = Ink); Text(l, fontSize = 12.sp, color = Muted)
    }
}

@Composable
private fun WeekCard(card: PartnerCard, today: Long) {
    SoftCard {
        SectionTitle("Last 7 days")
        Spacer(Modifier.height(10.dp))
        Row(Modifier.fillMaxWidth().height(110.dp), horizontalArrangement = Arrangement.SpaceEvenly, verticalAlignment = Alignment.Bottom) {
            card.week.forEach { d ->
                val frac = if (d.total == 0) 0f else (d.done.toFloat() / d.total).coerceIn(0f, 1f)
                Column(horizontalAlignment = Alignment.CenterHorizontally, modifier = Modifier.weight(1f)) {
                    Text(if (d.total == 0) "–" else "${d.done}/${d.total}", fontSize = 11.sp, color = Muted)
                    Spacer(Modifier.height(4.dp))
                    Box(Modifier.width(22.dp).height(70.dp).clip(RoundedCornerShape(8.dp)).background(Color(0xFFF3E3E6)), contentAlignment = Alignment.BottomCenter) {
                        Box(Modifier.fillMaxWidth().fillMaxHeight(frac).clip(RoundedCornerShape(8.dp)).background(if (frac >= 1f) Leaf else Rose))
                    }
                    Spacer(Modifier.height(4.dp))
                    Text(LocalDate.ofEpochDay(d.day).dayOfWeek.getDisplayName(TextStyle.NARROW, Locale.getDefault()), fontSize = 12.sp,
                        fontWeight = if (d.day == today) FontWeight.Bold else FontWeight.Normal, color = Ink, textAlign = TextAlign.Center)
                }
            }
        }
    }
}

/** Enter a shared code. viewer = this phone only watches the partner (her phone). */
@Composable
fun LinkDialog(viewer: Boolean, onDismiss: () -> Unit, onLinked: () -> Unit = {}) {
    val s = Repo.state.value.settings
    var name by remember { mutableStateOf(s.myName) }
    var code by remember { mutableStateOf(s.linkCode) }
    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text("Link with your partner") },
        text = {
            Column {
                Text("Type the same code on both phones. Each phone then shows the other's progress, and notes are shared.", fontSize = 13.sp, color = Muted)
                Spacer(Modifier.height(10.dp))
                OutlinedTextField(name, { name = it }, label = { Text("Your name") }, singleLine = true, modifier = Modifier.fillMaxWidth())
                Spacer(Modifier.height(8.dp))
                OutlinedTextField(code, { code = it }, label = { Text("Link code (e.g. 4421)") }, singleLine = true, modifier = Modifier.fillMaxWidth())
                Spacer(Modifier.height(6.dp))
                Text("Anyone with the same code can see your progress, so a longer code is more private.", fontSize = 11.sp, color = Muted)
            }
        },
        confirmButton = {
            TextButton(enabled = LinkKey.valid(code), onClick = {
                Repo.settings { it.copy(myName = name.trim(), viewer = viewer, onboarded = it.onboarded || viewer) }
                Sync.link(code)
                onLinked(); onDismiss()
            }) { Text("Link") }
        },
        dismissButton = { TextButton(onClick = onDismiss) { Text("Cancel") } },
    )
}
