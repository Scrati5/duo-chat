package com.scrat.lovequests.ui

import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.rememberScrollState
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
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.scrat.lovequests.Repo
import com.scrat.lovequests.data.Category
import com.scrat.lovequests.data.Quest

@Composable
fun LibraryScreen() {
    val state by Repo.state.collectAsState()
    val all = remember(state.custom) { Repo.all() }
    var query by remember { mutableStateOf("") }
    var cat by remember { mutableStateOf<Category?>(null) }
    var favOnly by remember { mutableStateOf(false) }
    var creating by remember { mutableStateOf(false) }
    val todayIds = state.days[Repo.today()]?.items?.map { it.questId }?.toSet() ?: emptySet()
    val doneCounts = remember(state.days) {
        state.days.values.flatMap { p -> p.items.filter { it.done }.map { it.questId } }.groupingBy { it }.eachCount()
    }
    val shown = all.filter { q ->
        (cat == null || q.category == cat) && (!favOnly || q.id in state.favorites) &&
            (query.isBlank() || q.title.contains(query, true) || q.tip.contains(query, true))
    }

    Box(Modifier.fillMaxSize()) {
        LazyColumn(
            Modifier.fillMaxSize().statusBarsPadding(),
            contentPadding = PaddingValues(start = 16.dp, end = 16.dp, top = 16.dp, bottom = 90.dp),
            verticalArrangement = Arrangement.spacedBy(10.dp),
        ) {
            item {
                Text("Quest library", fontSize = 26.sp, fontWeight = FontWeight.Bold, color = Ink)
                Text("${all.size} quests across ${Category.entries.size} love languages and themes", color = Muted, fontSize = 14.sp)
                Spacer(Modifier.height(10.dp))
                OutlinedTextField(
                    query, { query = it }, Modifier.fillMaxWidth(), singleLine = true,
                    placeholder = { Text("Search quests") }, leadingIcon = { Icon(Icons.Outlined.Search, null) },
                    shape = RoundedCornerShape(16.dp),
                )
                Spacer(Modifier.height(8.dp))
                Row(Modifier.horizontalScroll(rememberScrollState()), horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                    FilterChip(favOnly, { favOnly = !favOnly }, label = { Text("♥ Favorites") })
                    FilterChip(cat == null, { cat = null }, label = { Text("All") })
                    Category.entries.forEach { c ->
                        FilterChip(cat == c, { cat = if (cat == c) null else c }, label = { Text("${c.emoji} ${c.label}") })
                    }
                }
                cat?.let {
                    Spacer(Modifier.height(6.dp))
                    Text(it.blurb, color = Color(it.color), fontSize = 13.sp, fontWeight = FontWeight.Medium)
                }
            }
            items(shown, key = { it.id }) { q ->
                LibraryRow(
                    q, fav = q.id in state.favorites, onToday = q.id in todayIds, done = doneCounts[q.id] ?: 0,
                    onFav = { Repo.toggleFavorite(q.id) }, onAdd = { Repo.addToToday(q.id) },
                    onDelete = if (q.custom) ({ Repo.deleteCustom(q.id) }) else null,
                )
            }
            if (shown.isEmpty()) item { Text("Nothing matches.", color = Muted, modifier = Modifier.padding(20.dp)) }
        }
        ExtendedFloatingActionButton(
            onClick = { creating = true },
            modifier = Modifier.align(Alignment.BottomEnd).padding(16.dp),
            containerColor = Rose, contentColor = Color.White,
            icon = { Icon(Icons.Filled.Add, null) }, text = { Text("Your own quest") },
        )
    }
    if (creating) NewQuestDialog(onDismiss = { creating = false })
}

@Composable
private fun LibraryRow(q: Quest, fav: Boolean, onToday: Boolean, done: Int, onFav: () -> Unit, onAdd: () -> Unit, onDelete: (() -> Unit)?) {
    var open by remember { mutableStateOf(false) }
    SoftCard(Modifier.clickable { open = !open }) {
        Row(verticalAlignment = Alignment.CenterVertically) {
            CategoryChip(q.category, small = true)
            if (q.custom) { Spacer(Modifier.width(6.dp)); Text("YOURS", fontSize = 10.sp, fontWeight = FontWeight.Bold, color = Color(0xFF8E6CEF)) }
            if (q.phases.isNotEmpty()) { Spacer(Modifier.width(6.dp)); Text(q.phases.joinToString(" ") { "${it.emoji} ${it.label}" }, fontSize = 11.sp, color = Muted) }
            Spacer(Modifier.weight(1f))
            if (done > 0) Text("✓ $done", fontSize = 12.sp, color = Leaf, fontWeight = FontWeight.SemiBold)
        }
        Spacer(Modifier.height(6.dp))
        Text(q.title, fontWeight = FontWeight.SemiBold, color = Ink)
        if (open) {
            Spacer(Modifier.height(4.dp))
            Text(q.tip, color = Muted, fontSize = 13.sp)
            Spacer(Modifier.height(6.dp))
            Row(verticalAlignment = Alignment.CenterVertically) {
                if (onToday) Text("On today's list", color = Leaf, fontSize = 13.sp, fontWeight = FontWeight.SemiBold)
                else TextButton(onClick = onAdd) { Icon(Icons.Filled.Add, null); Spacer(Modifier.width(4.dp)); Text("Do it today") }
                Spacer(Modifier.weight(1f))
                if (onDelete != null) IconButton(onClick = onDelete) { Icon(Icons.Outlined.DeleteOutline, "Delete", tint = Muted) }
                IconButton(onClick = onFav) { Icon(if (fav) Icons.Filled.Favorite else Icons.Outlined.FavoriteBorder, "Favorite", tint = if (fav) Rose else Muted) }
            }
        }
    }
}

@Composable
private fun NewQuestDialog(onDismiss: () -> Unit) {
    var title by remember { mutableStateOf("") }
    var tip by remember { mutableStateOf("") }
    var cat by remember { mutableStateOf(Category.WORDS) }
    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text("Create your own quest") },
        text = {
            Column {
                OutlinedTextField(title, { title = it }, label = { Text("Quest") }, modifier = Modifier.fillMaxWidth())
                Spacer(Modifier.height(8.dp))
                OutlinedTextField(tip, { tip = it }, label = { Text("Note or tip (optional)") }, modifier = Modifier.fillMaxWidth())
                Spacer(Modifier.height(10.dp))
                Text("Category", color = Muted, fontSize = 13.sp)
                Row(Modifier.horizontalScroll(rememberScrollState()), horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                    Category.entries.filter { it != Category.CYCLE }.forEach { c ->
                        FilterChip(cat == c, { cat = c }, label = { Text("${c.emoji} ${c.label}") })
                    }
                }
                Spacer(Modifier.height(6.dp))
                Text("Your own quests show up in the daily mix more often.", color = Muted, fontSize = 12.sp)
            }
        },
        confirmButton = {
            TextButton(enabled = title.isNotBlank(), onClick = { Repo.addCustom(cat, title, tip); onDismiss() }) { Text("Add") }
        },
        dismissButton = { TextButton(onClick = onDismiss) { Text("Cancel") } },
    )
}
