package com.scrat.lovequests.ui

import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.outlined.Event
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.scrat.lovequests.Repo
import java.time.LocalDate
import java.time.format.DateTimeFormatter
import java.time.temporal.ChronoUnit

private data class Field(val key: String, val label: String, val hint: String, val multi: Boolean = false)

private val fields = listOf(
    Field("lovelang", "Her love language(s)", "Ask her! e.g. quality time, then words"),
    Field("coffee", "Coffee / drink order", "e.g. iced oat latte, 1 pump vanilla"),
    Field("flower", "Favorite flower", "e.g. peonies"),
    Field("snack", "Favorite snacks / treats", "For period days and surprises"),
    Field("comfort", "Comfort food", "For her bad days"),
    Field("food", "Go-to takeout orders", "Restaurant: order", multi = true),
    Field("color", "Favorite color", ""),
    Field("sizes", "Sizes", "Ring, tops, pants, shoes", multi = true),
    Field("wishlist", "Things she's mentioned wanting", "Gift ideas, one per line", multi = true),
    Field("dislikes", "Things she hates", "Foods, smells, chores, pet peeves", multi = true),
    Field("friends", "Her people", "Best friends, family names, coworkers", multi = true),
    Field("notes", "Other notes", "Anything worth remembering", multi = true),
)

@Composable
fun HerScreen() {
    val state by Repo.state.collectAsState()
    val ctx = LocalContext.current
    val viewer = state.settings.viewer
    val her = state.settings.herName.ifBlank { state.partner?.herName?.ifBlank { null } ?: "Her" }
    LazyColumn(
        Modifier.fillMaxSize().statusBarsPadding().imePadding(),
        contentPadding = PaddingValues(16.dp),
        verticalArrangement = Arrangement.spacedBy(12.dp),
    ) {
        item {
            Text(if (viewer) "Notes about you" else "All about $her", fontSize = 26.sp, fontWeight = FontWeight.Bold, color = Ink)
            Text(
                when {
                    viewer -> "Fill these in so ${state.partner?.name?.ifBlank { null } ?: "your partner"} always knows. They sync to their phone."
                    state.linked -> "Remembering the little things is a love language. Shared with the linked phone."
                    else -> "Remembering the little things is a love language. Keep it here."
                }, color = Muted, fontSize = 14.sp,
            )
        }
        item {
            SoftCard {
                SectionTitle("Important dates")
                Spacer(Modifier.height(4.dp))
                Text("You'll get a reminder a week before, the day before, and on the day.", color = Muted, fontSize = 12.sp)
                DateRow("🎂 Her birthday", state.notes["birthday"]) { pickDate(ctx, parse(state.notes["birthday"]) ?: LocalDate.now().minusYears(22), maxToday = false) { Repo.note("birthday", it.toString()) } }
                DateRow("💞 Your anniversary", state.notes["anniversary"]) { pickDate(ctx, parse(state.notes["anniversary"]) ?: LocalDate.now()) { Repo.note("anniversary", it.toString()) } }
            }
        }
        items(fields, key = { it.key }) { f ->
            val rev by Repo.remoteRev.collectAsState()
            var text by remember(f.key, rev) { mutableStateOf(state.notes[f.key] ?: "") }
            SoftCard {
                Text(f.label, fontWeight = FontWeight.SemiBold, color = Ink)
                Spacer(Modifier.height(6.dp))
                OutlinedTextField(
                    value = text,
                    onValueChange = { text = it; Repo.note(f.key, it) },
                    modifier = Modifier.fillMaxWidth(),
                    placeholder = { if (f.hint.isNotEmpty()) Text(f.hint, color = Muted.copy(alpha = 0.7f)) },
                    singleLine = !f.multi, minLines = if (f.multi) 2 else 1,
                    shape = RoundedCornerShape(14.dp),
                )
            }
        }
        item { Spacer(Modifier.height(8.dp)) }
    }
}

private fun parse(s: String?) = runCatching { LocalDate.parse(s) }.getOrNull()

@Composable
private fun DateRow(label: String, iso: String?, onClick: () -> Unit) {
    val d = parse(iso)
    Row(Modifier.fillMaxWidth().clickable(onClick = onClick).padding(vertical = 10.dp), verticalAlignment = Alignment.CenterVertically) {
        Text(label, Modifier.weight(1f), color = Ink)
        if (d != null) {
            val today = LocalDate.now()
            var next = d.withYear(today.year)
            if (next.isBefore(today)) next = next.plusYears(1)
            val days = ChronoUnit.DAYS.between(today, next)
            Column(horizontalAlignment = Alignment.End) {
                Text(d.format(DateTimeFormatter.ofPattern("MMM d")), fontWeight = FontWeight.SemiBold)
                Text(if (days == 0L) "Today!" else "in $days days", color = if (days <= 7) Rose else Muted, fontSize = 12.sp)
            }
        } else {
            Icon(Icons.Outlined.Event, null, tint = Rose); Spacer(Modifier.width(4.dp)); Text("Set", color = Rose)
        }
    }
}
