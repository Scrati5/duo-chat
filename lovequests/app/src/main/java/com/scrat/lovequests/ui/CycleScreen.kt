package com.scrat.lovequests.ui

import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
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
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.scrat.lovequests.Repo
import com.scrat.lovequests.data.*
import java.time.DayOfWeek
import java.time.LocalDate
import java.time.temporal.TemporalAdjusters
import kotlin.math.cos
import kotlin.math.sin

@Composable
fun CycleScreen() {
    val state by Repo.state.collectAsState()
    val ctx = LocalContext.current
    val today = Repo.today()
    val st = state.settings
    val info = state.cycle(today)
    var showAllHistory by remember { mutableStateOf(false) }

    LazyColumn(
        Modifier.fillMaxSize().statusBarsPadding(),
        contentPadding = PaddingValues(16.dp),
        verticalArrangement = Arrangement.spacedBy(12.dp),
    ) {
        item {
            Text("Cycle", fontSize = 26.sp, fontWeight = FontWeight.Bold, color = Ink)
            Text("Know where she's at, and how to show up for her.", color = Muted, fontSize = 14.sp)
        }
        if (!st.cycleOn) {
            item {
                SoftCard {
                    Text("Cycle tracking is off", fontWeight = FontWeight.SemiBold)
                    Spacer(Modifier.height(6.dp))
                    Text("Turn it on to get phase-aware quests and heads-ups before her period.", color = Muted, fontSize = 13.sp)
                    Spacer(Modifier.height(10.dp))
                    Button(onClick = { Repo.settings { it.copy(cycleOn = true) } }) { Text("Turn on") }
                }
            }
            return@LazyColumn
        }
        if (info == null) {
            item {
                SoftCard {
                    Text("🌙", fontSize = 34.sp)
                    Spacer(Modifier.height(6.dp))
                    Text("When did her last period start?", fontWeight = FontWeight.Bold, fontSize = 18.sp)
                    Spacer(Modifier.height(4.dp))
                    Text("Log the first day of her period. The more cycles you log, the better the predictions get.", color = Muted, fontSize = 13.sp)
                    Spacer(Modifier.height(12.dp))
                    Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                        Button(onClick = { Repo.logPeriod(today) }) { Text("Today") }
                        OutlinedButton(onClick = { pickDate(ctx) { Repo.logPeriod(it.toEpochDay()) } }) { Text("Pick a date") }
                    }
                }
            }
        } else {
            item { CycleRing(info) }
            item {
                Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    Button(
                        onClick = { Repo.logPeriod(today) }, modifier = Modifier.weight(1f),
                        enabled = info.lastStart != today, shape = RoundedCornerShape(14.dp),
                    ) { Text(if (info.lastStart == today) "Logged today" else "Period started today") }
                    OutlinedButton(
                        onClick = { pickDate(ctx) { Repo.logPeriod(it.toEpochDay()) } },
                        shape = RoundedCornerShape(14.dp),
                    ) { Text("Other date") }
                }
            }
            item { CalendarStrip(state, today) }
            item { PhaseGuideCard(PhaseTips.of(info.phase), current = true) }
            items(Phase.entries.filter { it != info.phase }.size) { i ->
                val p = Phase.entries.filter { it != info.phase }[i]
                var open by remember(p) { mutableStateOf(false) }
                if (open) PhaseGuideCard(PhaseTips.of(p), current = false, onClose = { open = false })
                else SoftCard(Modifier.clickable { open = true }) {
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        Text(p.emoji, fontSize = 20.sp); Spacer(Modifier.width(10.dp))
                        Text(PhaseTips.of(p).title, fontWeight = FontWeight.SemiBold, modifier = Modifier.weight(1f))
                        Icon(Icons.Filled.ExpandMore, null, tint = Muted)
                    }
                }
            }
        }
        if (state.periodStarts.isNotEmpty()) item {
            SoftCard {
                SectionTitle("Logged periods")
                Spacer(Modifier.height(6.dp))
                val avg = CycleCalc.averageLength(state.periodStarts, st.cycleLength)
                Text(
                    if (state.periodStarts.size >= 2) "Average cycle: $avg days (from your logs)" else "Using ${st.cycleLength}-day cycle until you log another period",
                    color = Muted, fontSize = 13.sp,
                )
                Spacer(Modifier.height(8.dp))
                val list = state.periodStarts.sortedDescending()
                val shown = if (showAllHistory) list else list.take(4)
                shown.forEachIndexed { i, d ->
                    val prev = list.getOrNull(i + 1)
                    Row(verticalAlignment = Alignment.CenterVertically, modifier = Modifier.padding(vertical = 2.dp)) {
                        Text("🩸", Modifier.width(28.dp))
                        Text(fmtDay(d), Modifier.weight(1f), color = Ink)
                        if (prev != null) Text("${d - prev} days", color = Muted, fontSize = 12.sp)
                        IconButton(onClick = { Repo.removePeriod(d) }) { Icon(Icons.Outlined.DeleteOutline, "Remove", tint = Muted) }
                    }
                }
                if (list.size > 4) TextButton(onClick = { showAllHistory = !showAllHistory }) { Text(if (showAllHistory) "Show less" else "Show all ${list.size}") }
            }
        }
        item {
            SoftCard {
                SectionTitle("Her usual cycle")
                Spacer(Modifier.height(8.dp))
                Stepper("Cycle length", "${st.cycleLength} days", { Repo.settings { it.copy(cycleLength = (it.cycleLength - 1).coerceAtLeast(20)) } }, { Repo.settings { it.copy(cycleLength = (it.cycleLength + 1).coerceAtMost(45)) } })
                Stepper("Period length", "${st.periodLength} days", { Repo.settings { it.copy(periodLength = (it.periodLength - 1).coerceAtLeast(2)) } }, { Repo.settings { it.copy(periodLength = (it.periodLength + 1).coerceAtMost(10)) } })
                Text("Cycle length is only used until you've logged two periods; after that it learns from your logs.", color = Muted, fontSize = 12.sp)
            }
        }
        item {
            Text(PhaseTips.DISCLAIMER, color = Muted, fontSize = 11.sp, lineHeight = 15.sp, modifier = Modifier.padding(horizontal = 4.dp))
        }
    }
}

@Composable
fun Stepper(label: String, value: String, minus: () -> Unit, plus: () -> Unit) {
    Row(verticalAlignment = Alignment.CenterVertically, modifier = Modifier.fillMaxWidth()) {
        Text(label, Modifier.weight(1f), color = Ink)
        IconButton(onClick = minus) { Icon(Icons.Outlined.RemoveCircleOutline, "Less", tint = Rose) }
        Text(value, fontWeight = FontWeight.SemiBold, modifier = Modifier.widthIn(min = 64.dp), textAlign = TextAlign.Center)
        IconButton(onClick = plus) { Icon(Icons.Outlined.AddCircleOutline, "More", tint = Rose) }
    }
}

@Composable
private fun CycleRing(info: CycleInfo) {
    SoftCard {
        Box(Modifier.fillMaxWidth().height(230.dp), contentAlignment = Alignment.Center) {
            Canvas(Modifier.size(210.dp)) {
                val stroke = 22.dp.toPx()
                val r = size.minDimension / 2 - stroke / 2
                val tl = Offset(center.x - r, center.y - r)
                val len = info.cycleLength
                val per = 360f / len
                for (d in 1..len) {
                    val ph = CycleCalc.phaseForDay(d, len, info.periodLength)
                    drawArc(Color(ph.color).copy(alpha = 0.85f), -90f + (d - 1) * per + 0.6f, per - 1.2f, false, tl, Size(r * 2, r * 2), style = Stroke(stroke))
                }
                // marker for today
                val day = ((info.cycleDay - 1) % len) + 0.5f
                val ang = Math.toRadians((-90f + day * per).toDouble())
                val p = Offset(center.x + (r * cos(ang)).toFloat(), center.y + (r * sin(ang)).toFloat())
                drawCircle(Color.White, stroke * 0.75f, p)
                drawCircle(Ink, stroke * 0.75f, p, style = Stroke(3.dp.toPx()))
            }
            Column(horizontalAlignment = Alignment.CenterHorizontally) {
                Text("DAY", color = Muted, fontSize = 12.sp, fontWeight = FontWeight.Bold)
                Text("${info.cycleDay}", fontSize = 46.sp, fontWeight = FontWeight.Bold, color = Ink)
                Text("${info.phase.emoji} ${PhaseTips.of(info.phase).title}", color = Color(info.phase.color), fontWeight = FontWeight.SemiBold)
            }
        }
        Spacer(Modifier.height(4.dp))
        val line = when {
            info.overdue -> "Her period was predicted for ${fmtDay(info.lastStart + info.cycleLength)}. Cycles vary; log it when it starts."
            info.phase == Phase.MENSTRUAL -> "Period day ${info.cycleDay}. Next one predicted around ${fmtDay(info.nextStart)}."
            else -> "Next period predicted ${fmtDay(info.nextStart)} (in ${info.daysUntilNext} days)."
        }
        Text(line, color = Ink, fontSize = 14.sp, textAlign = TextAlign.Center, modifier = Modifier.fillMaxWidth())
        if (info.pms) {
            Spacer(Modifier.height(8.dp))
            Box(Modifier.fillMaxWidth().clip(RoundedCornerShape(12.dp)).background(Color(0xFFF3E5F5)).padding(10.dp)) {
                Text("💜 PMS window. Many people feel more tired or sensitive now. Extra patience, snacks and reassurance go a long way.", fontSize = 13.sp, color = Color(0xFF6A1B9A))
            }
        }
        Spacer(Modifier.height(10.dp))
        Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceEvenly) {
            Phase.entries.forEach { p ->
                Row(verticalAlignment = Alignment.CenterVertically) {
                    Box(Modifier.size(9.dp).clip(CircleShape).background(Color(p.color)))
                    Spacer(Modifier.width(4.dp))
                    Text(p.label, fontSize = 11.sp, color = Muted)
                }
            }
        }
    }
}

@Composable
private fun CalendarStrip(state: AppState, today: Long) {
    val st = state.settings
    val start = LocalDate.ofEpochDay(today).with(TemporalAdjusters.previousOrSame(DayOfWeek.MONDAY)).minusWeeks(1)
    SoftCard {
        SectionTitle("Next few weeks")
        Spacer(Modifier.height(8.dp))
        Row(Modifier.fillMaxWidth()) {
            listOf("M", "T", "W", "T", "F", "S", "S").forEach { Text(it, Modifier.weight(1f), textAlign = TextAlign.Center, color = Muted, fontSize = 12.sp) }
        }
        for (w in 0 until 5) {
            Row(Modifier.fillMaxWidth().padding(vertical = 3.dp)) {
                for (dd in 0 until 7) {
                    val date = start.plusDays((w * 7 + dd).toLong())
                    val ep = date.toEpochDay()
                    val ph = CycleCalc.phaseOn(state.periodStarts, ep, st.cycleLength, st.periodLength)
                    val logged = ep in state.periodStarts
                    val isToday = ep == today
                    Box(Modifier.weight(1f).aspectRatio(1f).padding(2.dp), contentAlignment = Alignment.Center) {
                        Box(
                            Modifier.fillMaxSize().clip(CircleShape)
                                .background(if (ph != null) Color(ph.color).copy(alpha = if (ep < today) 0.12f else 0.22f) else Color.Transparent)
                                .then(if (isToday) Modifier.border(2.dp, Ink, CircleShape) else Modifier),
                            contentAlignment = Alignment.Center,
                        ) {
                            Text(
                                if (logged) "🩸" else "${date.dayOfMonth}",
                                fontSize = if (logged) 12.sp else 13.sp,
                                color = if (ep < today) Muted else Ink,
                                fontWeight = if (isToday) FontWeight.Bold else FontWeight.Normal,
                            )
                        }
                    }
                }
            }
        }
    }
}

@Composable
private fun PhaseGuideCard(g: PhaseGuide, current: Boolean, onClose: (() -> Unit)? = null) {
    SoftCard {
        Row(verticalAlignment = Alignment.CenterVertically) {
            Text(g.phase.emoji, fontSize = 22.sp); Spacer(Modifier.width(8.dp))
            Column(Modifier.weight(1f)) {
                if (current) Text("RIGHT NOW", fontSize = 11.sp, fontWeight = FontWeight.Bold, color = Color(g.phase.color))
                Text(g.title, fontWeight = FontWeight.Bold, fontSize = 18.sp)
            }
            if (onClose != null) IconButton(onClick = onClose) { Icon(Icons.Filled.ExpandLess, null, tint = Muted) }
        }
        Spacer(Modifier.height(4.dp))
        Text(g.summary, color = Muted, fontSize = 13.sp)
        GuideList("She might feel", g.mayFeel, "•", Muted)
        GuideList("How to show up", g.doThis, "✓", Leaf)
        GuideList("Avoid", g.avoid, "✕", Color(0xFFD32F2F))
    }
}

@Composable
private fun GuideList(title: String, items: List<String>, bullet: String, col: Color) {
    Spacer(Modifier.height(12.dp))
    Text(title, fontWeight = FontWeight.SemiBold, color = Ink)
    Spacer(Modifier.height(4.dp))
    items.forEach {
        Row(Modifier.padding(vertical = 2.dp)) {
            Text(bullet, color = col, fontWeight = FontWeight.Bold, modifier = Modifier.width(20.dp))
            Text(it, fontSize = 14.sp, color = Ink, lineHeight = 19.sp)
        }
    }
}
