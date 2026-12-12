package com.scrat.lovequests.ui

import androidx.compose.animation.animateColorAsState
import androidx.compose.animation.animateContentSize
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.CircleShape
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
import androidx.compose.ui.hapticfeedback.HapticFeedbackType
import androidx.compose.ui.platform.LocalHapticFeedback
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextDecoration
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.scrat.lovequests.Repo
import com.scrat.lovequests.data.*
import java.time.LocalDate
import java.time.LocalTime
import java.time.format.DateTimeFormatter

@Composable
fun TodayScreen(onSettings: () -> Unit, onCycle: () -> Unit) {
    val state by Repo.state.collectAsState()
    val today = Repo.today()
    val lib = remember(state.custom) { Repo.byId() }
    val plan = state.days[today]
    val health = Flower.health(state, today)
    val (moodTitle, moodText) = Flower.mood(health)
    val cycle = state.cycle(today)
    var salt by remember { mutableIntStateOf(1) }
    val haptic = LocalHapticFeedback.current
    val her = state.settings.herName.ifBlank { "her" }

    LazyColumn(
        Modifier.fillMaxSize().statusBarsPadding(),
        contentPadding = PaddingValues(16.dp),
        verticalArrangement = Arrangement.spacedBy(12.dp),
    ) {
        item {
            Row(verticalAlignment = Alignment.CenterVertically) {
                Column(Modifier.weight(1f)) {
                    val hour = LocalTime.now().hour
                    Text(when { hour < 12 -> "Good morning"; hour < 18 -> "Good afternoon"; else -> "Good evening" }, color = Muted, fontSize = 14.sp)
                    Text(LocalDate.now().format(DateTimeFormatter.ofPattern("EEEE, MMMM d")), fontSize = 22.sp, fontWeight = FontWeight.Bold, color = Ink)
                }
                IconButton(onClick = onSettings) { Icon(Icons.Outlined.Settings, "Settings", tint = Muted) }
            }
        }
        item {
            SoftCard {
                Box(Modifier.fillMaxWidth().height(250.dp).clip(RoundedCornerShape(16.dp))
                    .background(androidx.compose.ui.graphics.Brush.verticalGradient(listOf(Color(0xFFFFEEF2), Color(0xFFFFF9F5))))) {
                    FlowerView(health, Modifier.fillMaxSize().padding(8.dp))
                }
                Spacer(Modifier.height(10.dp))
                Row(verticalAlignment = Alignment.CenterVertically) {
                    Text(moodTitle, fontWeight = FontWeight.Bold, fontSize = 18.sp, color = Ink, modifier = Modifier.weight(1f))
                    Text("${(health * 100).toInt()}%", fontWeight = FontWeight.Bold, color = Rose)
                }
                Spacer(Modifier.height(6.dp))
                LinearProgressIndicator(
                    progress = { health }, modifier = Modifier.fillMaxWidth().height(8.dp).clip(RoundedCornerShape(50)),
                    color = lerpColor(Color(0xFFB08968), Rose, health), trackColor = Color(0xFFF3E3E6),
                    drawStopIndicator = {},
                )
                Spacer(Modifier.height(6.dp))
                Text(moodText, color = Muted, fontSize = 13.sp)
            }
        }
        if (cycle != null) item {
            SoftCard(Modifier.clickable { onCycle() }) {
                Row(verticalAlignment = Alignment.CenterVertically) {
                    Box(Modifier.size(42.dp).clip(CircleShape).background(Color(cycle.phase.color).copy(alpha = 0.15f)), contentAlignment = Alignment.Center) {
                        Text(cycle.phase.emoji, fontSize = 20.sp)
                    }
                    Spacer(Modifier.width(12.dp))
                    Column(Modifier.weight(1f)) {
                        Text(
                            if (cycle.overdue) "Period may be late (day ${cycle.cycleDay})" else "Day ${cycle.cycleDay} · ${PhaseTips.of(cycle.phase).title}",
                            fontWeight = FontWeight.SemiBold, color = Ink,
                        )
                        Text(
                            when {
                                cycle.overdue -> "Log it in Cycle when it starts"
                                cycle.phase == Phase.MENSTRUAL -> "Comfort, warmth and patience"
                                cycle.pms -> "PMS window: extra patience and reassurance · period in ${cycle.daysUntilNext}d"
                                else -> "Next period in ~${cycle.daysUntilNext} days"
                            },
                            color = Muted, fontSize = 13.sp,
                        )
                    }
                    Icon(Icons.Filled.ChevronRight, null, tint = Muted)
                }
            }
        }
        item {
            Row(verticalAlignment = Alignment.Bottom) {
                SectionTitle("Today's quests for $her", Modifier.weight(1f))
                if (plan != null) Text("${plan.doneCount}/${plan.items.size}", color = Muted, fontWeight = FontWeight.SemiBold)
            }
        }
        if (plan != null) items(plan.items, key = { it.questId }) { a ->
            val q = lib[a.questId] ?: return@items
            QuestCard(
                q = q, done = a.done, bonus = a.bonus, favorite = q.id in state.favorites,
                onDone = { haptic.performHapticFeedback(HapticFeedbackType.LongPress); Repo.toggleDone(q.id) },
                onSwap = if (!a.done) ({ salt++; Repo.swap(q.id, salt) }) else null,
                onFav = { Repo.toggleFavorite(q.id) },
                onRemove = if (a.bonus && !a.done) ({ Repo.removeFromToday(q.id) }) else null,
            )
        }
        item {
            OutlinedButton(
                onClick = { salt++; Repo.addBonus(salt) },
                modifier = Modifier.fillMaxWidth(), shape = RoundedCornerShape(16.dp),
            ) {
                Icon(Icons.Filled.Add, null); Spacer(Modifier.width(6.dp)); Text("Add a bonus quest")
            }
        }
        item { JourneyCard(state, lib, today) }
        item { Spacer(Modifier.height(8.dp)) }
    }
}

private fun lerpColor(a: Color, b: Color, t: Float) = androidx.compose.ui.graphics.lerp(a, b, t.coerceIn(0f, 1f))

@Composable
fun QuestCard(
    q: Quest, done: Boolean, bonus: Boolean, favorite: Boolean,
    onDone: () -> Unit, onSwap: (() -> Unit)?, onFav: () -> Unit, onRemove: (() -> Unit)?,
) {
    val border by animateColorAsState(if (done) Leaf else Color.Transparent, label = "b")
    Card(
        Modifier.fillMaxWidth().animateContentSize().border(2.dp, border, RoundedCornerShape(22.dp)),
        shape = RoundedCornerShape(22.dp),
        colors = CardDefaults.cardColors(containerColor = if (done) Color(0xFFF1FAF1) else CardBg),
        elevation = CardDefaults.cardElevation(1.dp),
    ) {
        Column(Modifier.padding(16.dp)) {
            Row(verticalAlignment = Alignment.CenterVertically) {
                CategoryChip(q.category, small = true)
                if (bonus) {
                    Spacer(Modifier.width(6.dp))
                    Text("BONUS", fontSize = 10.sp, fontWeight = FontWeight.Bold, color = Color(0xFF8E6CEF))
                }
                if (q.phases.isNotEmpty()) {
                    Spacer(Modifier.width(6.dp))
                    Text(q.phases.joinToString(" ") { it.emoji }, fontSize = 11.sp)
                }
                Spacer(Modifier.weight(1f))
                Text("●".repeat(q.effort), fontSize = 8.sp, color = Muted.copy(alpha = 0.6f))
            }
            Spacer(Modifier.height(8.dp))
            Text(
                q.title, fontSize = 16.sp, fontWeight = FontWeight.SemiBold, color = if (done) Muted else Ink,
                textDecoration = if (done) TextDecoration.LineThrough else null,
            )
            if (!done && q.tip.isNotBlank()) {
                Spacer(Modifier.height(4.dp))
                Text(q.tip, fontSize = 13.sp, color = Muted, lineHeight = 18.sp)
            }
            Spacer(Modifier.height(10.dp))
            Row(verticalAlignment = Alignment.CenterVertically) {
                Button(
                    onClick = onDone, shape = RoundedCornerShape(14.dp),
                    colors = ButtonDefaults.buttonColors(containerColor = if (done) Leaf else Rose),
                    contentPadding = PaddingValues(horizontal = 16.dp, vertical = 8.dp),
                ) {
                    Icon(if (done) Icons.Filled.CheckCircle else Icons.Outlined.Circle, null, Modifier.size(18.dp))
                    Spacer(Modifier.width(6.dp))
                    Text(if (done) "Done!" else "Mark done")
                }
                Spacer(Modifier.weight(1f))
                IconButton(onClick = onFav) {
                    Icon(if (favorite) Icons.Filled.Favorite else Icons.Outlined.FavoriteBorder, "Favorite", tint = if (favorite) Rose else Muted)
                }
                if (onSwap != null) IconButton(onClick = onSwap) { Icon(Icons.Outlined.Shuffle, "Swap", tint = Muted) }
                if (onRemove != null) IconButton(onClick = onRemove) { Icon(Icons.Outlined.Close, "Remove", tint = Muted) }
            }
        }
    }
}

@Composable
private fun JourneyCard(state: AppState, lib: Map<String, Quest>, today: Long) {
    val total = Stats.totalDone(state)
    val streak = Stats.streak(state, today)
    val best = Stats.bestStreak(state)
    val cats = Stats.byCategory(state, lib).entries.sortedByDescending { it.value }
    SoftCard {
        SectionTitle("Your journey")
        Spacer(Modifier.height(12.dp))
        Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceEvenly) {
            Stat("🔥", "$streak", "day streak")
            Stat("✅", "$total", "quests done")
            Stat("🏆", "$best", "best streak")
        }
        if (cats.isNotEmpty()) {
            Spacer(Modifier.height(14.dp))
            Text("Love languages you've practiced", color = Muted, fontSize = 13.sp)
            Spacer(Modifier.height(8.dp))
            val max = cats.first().value.toFloat()
            cats.take(6).forEach { (c, n) ->
                Row(verticalAlignment = Alignment.CenterVertically, modifier = Modifier.padding(vertical = 3.dp)) {
                    Text(c.emoji, Modifier.width(26.dp))
                    Text(c.label, fontSize = 12.sp, color = Ink, modifier = Modifier.width(130.dp), maxLines = 1)
                    Box(Modifier.weight(1f).height(10.dp).clip(RoundedCornerShape(50)).background(Color(0xFFF3E3E6))) {
                        Box(Modifier.fillMaxHeight().fillMaxWidth(n / max).clip(RoundedCornerShape(50)).background(Color(c.color)))
                    }
                    Text("$n", fontSize = 12.sp, color = Muted, modifier = Modifier.width(30.dp), textAlign = TextAlign.End)
                }
            }
        }
    }
}

@Composable
private fun Stat(emoji: String, value: String, label: String) {
    Column(horizontalAlignment = Alignment.CenterHorizontally) {
        Text(emoji, fontSize = 22.sp)
        Text(value, fontSize = 22.sp, fontWeight = FontWeight.Bold, color = Ink)
        Text(label, fontSize = 12.sp, color = Muted)
    }
}
