package com.scrat.fitroom.ui

import androidx.compose.foundation.Canvas
import androidx.compose.foundation.ExperimentalFoundationApi
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.combinedClickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ArrowBack
import androidx.compose.material.icons.filled.AddAPhoto
import androidx.compose.material.icons.filled.Bookmark
import androidx.compose.material.icons.filled.BookmarkAdd
import androidx.compose.material.icons.filled.Edit
import androidx.compose.material.icons.filled.LayersClear
import androidx.compose.material.icons.filled.ZoomIn
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.FilterChip
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Switch
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.scrat.fitroom.data.Garment
import com.scrat.fitroom.data.Slot
import com.scrat.fitroom.data.Store
import com.scrat.fitroom.render.AvatarRenderer
import com.scrat.fitroom.render.FitNote

private val filters = listOf<Pair<String, Set<Slot>?>>(
    "All" to null, "Tops" to setOf(Slot.TOP), "Bottoms" to setOf(Slot.BOTTOM), "Dresses" to setOf(Slot.DRESS),
    "Outer" to setOf(Slot.OUTER), "Shoes" to setOf(Slot.SHOES), "Hats" to setOf(Slot.HAT),
)

@OptIn(ExperimentalFoundationApi::class)
@Composable
fun DressScreen(avatarId: String, back: () -> Unit, open: (Screen) -> Unit) {
    val data = liveData()
    val avatar = data.avatar(avatarId)?.takeIf { !it.deleted } ?: run { back(); return }
    val outfit = data.outfit(avatarId)
    val wardrobe = data.wardrobe(avatarId)
    val renderer = remember { AvatarRenderer() }
    var filter by remember { mutableStateOf(0) }
    var zoom by remember { mutableStateOf(0) }
    var editing by remember { mutableStateOf<Garment?>(null) }
    var savingLook by remember { mutableStateOf(false) }
    var showLooks by remember { mutableStateOf(false) }
    @Suppress("UNUSED_VARIABLE") val v = rememberImagesVersion()

    Column(Modifier.fillMaxSize().statusBarsPadding().navigationBarsPadding()) {
        Row(Modifier.fillMaxWidth().padding(horizontal = 4.dp), verticalAlignment = Alignment.CenterVertically) {
            IconButton(onClick = back) { Icon(Icons.AutoMirrored.Filled.ArrowBack, "Back") }
            Text(avatar.name.ifBlank { avatar.gender.label }, fontSize = 22.sp, fontWeight = FontWeight.Bold, modifier = Modifier.weight(1f))
            IconButton(onClick = { zoom = (zoom + 1) % 3 }) { Icon(Icons.Default.ZoomIn, "Zoom") }
            IconButton(onClick = { showLooks = true }) { Icon(Icons.Default.Bookmark, "Saved looks") }
            IconButton(onClick = { open(Screen.Edit(avatarId)) }) { Icon(Icons.Default.Edit, "Edit avatar") }
        }
        Box(Modifier.fillMaxWidth().weight(1f)) {
            val crop = when (zoom) { 1 -> 0f to 0.56f; 2 -> 0.4f to 1f; else -> 0f to 1f }
            AvatarView(avatar, outfit, data, Modifier.fillMaxSize(), crop = crop, renderer = renderer)
            // fit report for what's on
            val notes = outfit.slots.values.mapNotNull { id -> data.garments[id]?.takeIf { !it.deleted } }.mapNotNull { g ->
                GarmentImages.get(g.image)?.let { g to renderer.fitFor(avatar, g, it).notes }
            }
            if (notes.isNotEmpty()) FitPanel(notes, Modifier.align(Alignment.TopStart).padding(8.dp).widthIn(max = 200.dp), startOpen = Demo.screen == "fit")
            Column(Modifier.align(Alignment.BottomEnd).padding(8.dp), horizontalAlignment = Alignment.End) {
                if (outfit.slots.containsKey(Slot.TOP) && outfit.slots.containsKey(Slot.BOTTOM)) Row(verticalAlignment = Alignment.CenterVertically) {
                    Text("Tuck in", color = TextDim, fontSize = 12.sp); Spacer(Modifier.width(4.dp))
                    Switch(outfit.tucked, { Store.setTucked(avatarId, it) })
                }
                Row {
                    if (outfit.slots.isNotEmpty()) {
                        IconButton(onClick = { savingLook = true }) { Icon(Icons.Default.BookmarkAdd, "Save look", tint = Accent) }
                        IconButton(onClick = { Store.undressAll(avatarId) }) { Icon(Icons.Default.LayersClear, "Take everything off", tint = TextDim) }
                    }
                }
            }
        }
        Row(Modifier.fillMaxWidth().padding(horizontal = 8.dp), horizontalArrangement = Arrangement.spacedBy(6.dp)) {
            LazyRow(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                items(filters.size) { i -> FilterChip(filter == i, { filter = i }, label = { Text(filters[i].first) }) }
            }
        }
        val shown = filters[filter].second?.let { set -> wardrobe.filter { it.type.slot in set } } ?: wardrobe
        LazyRow(
            Modifier.fillMaxWidth().height(128.dp).padding(vertical = 6.dp),
            contentPadding = androidx.compose.foundation.layout.PaddingValues(horizontal = 10.dp),
            horizontalArrangement = Arrangement.spacedBy(8.dp),
        ) {
            item {
                Column(
                    Modifier.size(96.dp, 116.dp).clip(RoundedCornerShape(14.dp)).background(Panel2)
                        .combinedClickable(onClick = { open(Screen.Add(avatarId)) }),
                    horizontalAlignment = Alignment.CenterHorizontally, verticalArrangement = Arrangement.Center,
                ) {
                    Icon(Icons.Default.AddAPhoto, null, tint = Accent, modifier = Modifier.size(30.dp))
                    Text("Add clothes", fontSize = 12.sp, color = Color.White)
                }
            }
            items(shown, key = { it.id }) { g ->
                val worn = outfit.slots[g.type.slot] == g.id
                Column(
                    Modifier.size(96.dp, 116.dp).clip(RoundedCornerShape(14.dp)).background(Panel)
                        .border(2.dp, if (worn) Accent else Color.Transparent, RoundedCornerShape(14.dp))
                        .combinedClickable(onClick = { Store.toggleWear(avatarId, g) }, onLongClick = { editing = g }),
                    horizontalAlignment = Alignment.CenterHorizontally,
                ) {
                    Box(Modifier.fillMaxWidth().weight(1f).padding(6.dp), contentAlignment = Alignment.Center) {
                        val lg = GarmentImages.get(g.image)
                        if (lg != null) {
                            val bmp = remember(lg) { lg.bitmap.asImageBitmap() }
                            androidx.compose.foundation.Image(bmp, g.name, Modifier.fillMaxSize())
                        } else Text("syncing\nphoto…", fontSize = 10.sp, color = TextDim)
                    }
                    Text(g.name.ifBlank { g.type.label }, fontSize = 11.sp, maxLines = 1, overflow = TextOverflow.Ellipsis, modifier = Modifier.padding(horizontal = 4.dp))
                    Text(g.size, fontSize = 10.sp, color = TextDim)
                }
            }
        }
        if (wardrobe.isEmpty()) Text(
            "Empty wardrobe. Tap Add clothes and photograph something you own.",
            color = TextDim, fontSize = 12.sp, modifier = Modifier.padding(horizontal = 16.dp, vertical = 4.dp),
        )
    }

    editing?.let { g -> GarmentDialog(g, dismiss = { editing = null }) }
    if (savingLook) {
        var name by remember { mutableStateOf("") }
        AlertDialog(
            onDismissRequest = { savingLook = false },
            title = { Text("Save this look") },
            text = { OutlinedTextField(name, { name = it }, singleLine = true, placeholder = { Text("Date night") }) },
            confirmButton = { TextButton(onClick = { Store.saveLook(avatarId, name); savingLook = false }) { Text("Save") } },
            dismissButton = { TextButton(onClick = { savingLook = false }) { Text("Cancel") } },
        )
    }
    if (showLooks) {
        val looks = data.looksFor(avatarId)
        AlertDialog(
            onDismissRequest = { showLooks = false },
            title = { Text("Saved looks") },
            text = {
                Column(Modifier.heightIn(max = 380.dp).verticalScroll(rememberScrollState())) {
                    if (looks.isEmpty()) Text("Dress the avatar, then tap the bookmark to save the outfit.", color = TextDim)
                    looks.forEach { l ->
                        Row(verticalAlignment = Alignment.CenterVertically) {
                            Text(l.name, Modifier.weight(1f))
                            TextButton(onClick = { Store.wearLook(l); showLooks = false }) { Text("Wear") }
                            TextButton(onClick = { Store.deleteLook(l) }) { Text("Delete", color = Bad) }
                        }
                    }
                }
            },
            confirmButton = { TextButton(onClick = { showLooks = false }) { Text("Close") } },
        )
    }
}

@Composable
fun FitPanel(notes: List<Pair<Garment, List<FitNote>>>, modifier: Modifier = Modifier, startOpen: Boolean = false) {
    var open by remember { mutableStateOf(startOpen) }
    Column(
        modifier.clip(RoundedCornerShape(14.dp)).background(Color(0xE61A1520)).clickable { open = !open }.padding(8.dp)
            .heightIn(max = 360.dp).verticalScroll(rememberScrollState()),
    ) {
        if (!open) {
            Text("Fit ▸", fontWeight = FontWeight.Bold, fontSize = 12.sp, color = Color.White)
            notes.forEach { (g, ns) ->
                val worst = ns.minByOrNull { it.level }?.level ?: 0
                val shown = ns.firstOrNull { it.level == worst } ?: return@forEach
                val lvl = if (ns.any { it.level == -2 }) -2 else ns.maxByOrNull { kotlin.math.abs(it.level) }?.level ?: worst
                Row(Modifier.padding(top = 3.dp), verticalAlignment = Alignment.CenterVertically) {
                    Canvas(Modifier.size(8.dp)) { drawCircle(noteColor(lvl)) }
                    Spacer(Modifier.width(5.dp))
                    Text(g.name.ifBlank { g.type.label }, fontSize = 11.sp, color = TextDim, maxLines = 1)
                }
                if (shown.level == -2) Text(shown.zone + ": too small", fontSize = 10.sp, color = Bad)
            }
            return@Column
        }
        Text("Fit ▾", fontWeight = FontWeight.Bold, fontSize = 12.sp, color = Color.White)
        notes.forEach { (g, ns) ->
            Text("${g.name.ifBlank { g.type.label }} · ${g.size}", fontWeight = FontWeight.Bold, fontSize = 12.sp, color = Color.White, modifier = Modifier.padding(top = 4.dp))
            ns.forEach { n ->
                Row(Modifier.padding(top = 2.dp)) {
                    Canvas(Modifier.padding(top = 4.dp).size(7.dp)) { drawCircle(noteColor(n.level)) }
                    Spacer(Modifier.width(5.dp))
                    Text("${n.zone}: ${n.text}", fontSize = 11.sp, color = TextDim, lineHeight = 13.sp)
                }
            }
        }
    }
}

@Composable
private fun GarmentDialog(g: Garment, dismiss: () -> Unit) {
    var name by remember { mutableStateOf(g.name) }
    var size by remember { mutableStateOf(g.size) }
    var stretch by remember { mutableStateOf(g.stretch) }
    var confirmDelete by remember { mutableStateOf(false) }
    AlertDialog(
        onDismissRequest = dismiss,
        title = { Text(g.type.label) },
        text = {
            Column {
                OutlinedTextField(name, { name = it }, label = { Text("Name") }, singleLine = true)
                OutlinedTextField(size, { size = it }, label = { Text("Size on the label") }, singleLine = true)
                Text("Stretch", color = TextDim, fontSize = 12.sp, modifier = Modifier.padding(top = 8.dp))
                Row { listOf("None", "Some", "Very").forEachIndexed { i, t -> FilterChip(stretch == i, { stretch = i }, { Text(t) }, Modifier.padding(end = 6.dp)) } }
                if (confirmDelete) Text("Tap Delete again to remove it from both phones.", color = Bad, fontSize = 12.sp)
            }
        },
        confirmButton = { TextButton(onClick = { Store.saveGarment(g.copy(name = name.trim(), size = size.trim(), stretch = stretch)); dismiss() }) { Text("Save") } },
        dismissButton = {
            TextButton(onClick = { if (confirmDelete) { Store.deleteGarment(g); dismiss() } else confirmDelete = true }) { Text("Delete", color = Bad) }
        },
    )
}
