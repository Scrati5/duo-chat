package com.scrat.fitroom.ui

import android.graphics.Bitmap
import android.net.Uri
import android.util.Log
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.PickVisualMediaRequest
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.gestures.detectDragGestures
import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ArrowBack
import androidx.compose.material.icons.filled.AutoFixHigh
import androidx.compose.material.icons.filled.PhotoCamera
import androidx.compose.material.icons.filled.PhotoLibrary
import androidx.compose.material3.Button
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.FilterChip
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Slider
import androidx.compose.material3.Switch
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.unit.IntOffset
import androidx.compose.ui.unit.IntSize
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.core.content.FileProvider
import com.scrat.fitroom.data.Garment
import com.scrat.fitroom.data.GarmentType
import com.scrat.fitroom.data.Slot
import com.scrat.fitroom.data.Store
import com.scrat.fitroom.data.WardrobeData
import com.scrat.fitroom.imaging.Cutout
import com.scrat.fitroom.imaging.CutoutWork
import com.scrat.fitroom.render.AvatarRenderer
import com.scrat.fitroom.render.LoadedGarment
import kotlinx.coroutines.launch
import java.io.File
import kotlin.math.min

@OptIn(ExperimentalLayoutApi::class)
@Composable
fun AddGarmentScreen(avatarId: String, demoPhoto: Boolean, done: () -> Unit) {
    val ctx = LocalContext.current
    val scope = rememberCoroutineScope()
    val data = liveData()
    val avatar = data.avatar(avatarId) ?: run { done(); return }
    var step by remember { mutableIntStateOf(0) }
    var work by remember { mutableStateOf<CutoutWork?>(null) }
    var previewTick by remember { mutableIntStateOf(0) }
    var error by remember { mutableStateOf<String?>(null) }
    var saved by remember { mutableStateOf<Triple<String, Int, Int>?>(null) }

    fun next(w: CutoutWork) {
        scope.launch {
            val fin = Cutout.finish(w)
            if (fin == null) { error = "Nothing left after the cut-out. Restore some of it."; return@launch }
            val id = Store.putImage(fin.bytes)
            GarmentImages.put(id, LoadedGarment(fin.bitmap, Cutout.shapeOf(fin.bitmap)))
            Log.i("FITTEST", "cutout kept ${fin.w}x${fin.h}")
            saved = Triple(id, fin.w, fin.h)
            step = 3
        }
    }

    fun process(bmp: Bitmap?) {
        if (bmp == null) { error = "Couldn't open that photo"; step = 0; return }
        step = 1
        scope.launch {
            work = Cutout.auto(Cutout.fit(bmp))
            Log.i("FITTEST", "cutout method=${work?.method}")
            step = 2
            if (Demo.screen == "add2") work?.let { next(it) }
        }
    }

    val captureFile = remember { File(ctx.cacheDir, "captures").apply { mkdirs() }.let { File(it, "shot.jpg") } }
    val captureUri = remember { FileProvider.getUriForFile(ctx, ctx.packageName + ".files", captureFile) }
    val camera = rememberLauncherForActivityResult(ActivityResultContracts.TakePicture()) { ok ->
        if (ok) scope.launch { step = 1; process(Cutout.load(ctx, captureUri)) }
    }
    val gallery = rememberLauncherForActivityResult(ActivityResultContracts.PickVisualMedia()) { uri: Uri? ->
        if (uri != null) scope.launch { step = 1; process(Cutout.load(ctx, uri)) }
    }
    LaunchedEffect(demoPhoto) { if (demoPhoto && work == null) process(Demo.photoOfTee()) }

    Column(Modifier.fillMaxSize().statusBarsPadding().navigationBarsPadding()) {
        Row(Modifier.fillMaxWidth().padding(4.dp), verticalAlignment = Alignment.CenterVertically) {
            IconButton(onClick = { if (step >= 2) step-- else done() }) { Icon(Icons.AutoMirrored.Filled.ArrowBack, "Back") }
            Text(
                when (step) { 0 -> "Add to ${avatar.name}'s wardrobe"; 1 -> "Removing background…"; 2 -> "Clean up the cut-out"; else -> "What is it?" },
                fontSize = 20.sp, fontWeight = FontWeight.Bold,
            )
        }
        when (step) {
            0 -> Column(Modifier.fillMaxSize().padding(20.dp), verticalArrangement = Arrangement.spacedBy(14.dp)) {
                Text("For the best fit:", fontWeight = FontWeight.Bold)
                Text("• Lay the garment flat, front side up, smoothed out with sleeves spread a little.\n" +
                    "• Use a plain surface that contrasts with it (floor, bed sheet, door).\n" +
                    "• Shoot straight down from above so it isn't skewed; fill most of the frame.\n" +
                    "• Pants: legs straight and together. Shoes: photograph one shoe from the side.",
                    color = TextDim, fontSize = 14.sp, lineHeight = 20.sp)
                error?.let { Text(it, color = Bad) }
                Button(onClick = { camera.launch(captureUri) }, Modifier.fillMaxWidth().height(56.dp)) {
                    Icon(Icons.Default.PhotoCamera, null); Spacer(Modifier.width(8.dp)); Text("Take a photo")
                }
                OutlinedButton(onClick = { gallery.launch(PickVisualMediaRequest(ActivityResultContracts.PickVisualMedia.ImageOnly)) }, Modifier.fillMaxWidth().height(56.dp)) {
                    Icon(Icons.Default.PhotoLibrary, null); Spacer(Modifier.width(8.dp)); Text("Choose from gallery")
                }
            }
            1 -> Box(Modifier.fillMaxSize(), contentAlignment = Alignment.Center) { CircularProgressIndicator() }
            2 -> work?.let { w ->
                CutoutEditor(w, previewTick, onChanged = { previewTick++ }, modifier = Modifier.weight(1f))
                Row(Modifier.fillMaxWidth().padding(12.dp), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    OutlinedButton(onClick = {
                        step = 1
                        scope.launch { work = Cutout.auto(w.photo, allowMlKit = w.method != "ML Kit"); previewTick++; step = 2 }
                    }) { Icon(Icons.Default.AutoFixHigh, null); Spacer(Modifier.width(4.dp)); Text(if (w.method == "ML Kit") "Try colour fill" else "Auto again") }
                    Spacer(Modifier.weight(1f))
                    Button(onClick = { next(w) }) { Text("Next") }
                }
                error?.let { Text(it, color = Bad, modifier = Modifier.padding(horizontal = 12.dp)) }
            }
            else -> saved?.let { (img, iw, ih) -> DetailsStep(avatarId, img, iw, ih, data, done) }
        }
    }
}

@Composable
private fun CutoutEditor(w: CutoutWork, tick: Int, onChanged: () -> Unit, modifier: Modifier) {
    var restore by remember { mutableStateOf(false) }
    var radius by remember { mutableStateOf(28f) }
    val photoPx = remember(w) { IntArray(w.w * w.h).also { w.photo.getPixels(it, 0, w.w, 0, 0, w.w, w.h) } }
    val outPx = remember(w) { IntArray(w.w * w.h) }
    val bmp = remember(w) { Bitmap.createBitmap(w.w, w.h, Bitmap.Config.ARGB_8888) }
    val img = remember(w, tick) {
        for (i in outPx.indices) {
            val a = w.mask[i].toInt() and 0xFF
            // keep a faint ghost of removed areas so mistakes are easy to see and restore
            outPx[i] = (photoPx[i] and 0x00FFFFFF) or ((if (a < 40) 38 else a) shl 24)
        }
        bmp.setPixels(outPx, 0, w.w, 0, 0, w.w, w.h)
        bmp.asImageBitmap()
    }
    Column(modifier) {
        Text("Method: ${w.method}. Drag to ${if (restore) "restore" else "erase"}; faded areas are removed.", color = TextDim, fontSize = 12.sp, modifier = Modifier.padding(horizontal = 12.dp))
        Box(Modifier.fillMaxWidth().weight(1f).padding(12.dp).clip(RoundedCornerShape(12.dp))) {
            var layout by remember { mutableStateOf(Triple(1f, 0f, 0f)) } // scale, ox, oy
            fun toImg(o: Offset) = Offset((o.x - layout.second) / layout.first, (o.y - layout.third) / layout.first)
            Canvas(
                Modifier.fillMaxSize()
                    .pointerInput(w, restore, radius) {
                        detectDragGestures { change, _ ->
                            val p = toImg(change.position)
                            Cutout.brush(w, p.x, p.y, radius / layout.first, restore); onChanged()
                        }
                    }
                    .pointerInput(w, restore, radius) {
                        detectTapGestures { o -> val p = toImg(o); Cutout.brush(w, p.x, p.y, radius / layout.first, restore); onChanged() }
                    },
            ) {
                val cell = 14.dp.toPx()
                var y = 0f; var row = 0
                while (y < size.height) {
                    var x = if (row % 2 == 0) 0f else cell
                    while (x < size.width) { drawRect(Color(0xFF3A3343), Offset(x, y), Size(cell, cell)); x += cell * 2 }
                    y += cell; row++
                }
                val sc = min(size.width / w.w, size.height / w.h)
                val ox = (size.width - w.w * sc) / 2; val oy = (size.height - w.h * sc) / 2
                if (layout.first != sc || layout.second != ox) layout = Triple(sc, ox, oy)
                drawImage(img, srcOffset = IntOffset.Zero, srcSize = IntSize(w.w, w.h), dstOffset = IntOffset(ox.toInt(), oy.toInt()), dstSize = IntSize((w.w * sc).toInt(), (w.h * sc).toInt()))
            }
        }
        Row(Modifier.padding(horizontal = 12.dp), verticalAlignment = Alignment.CenterVertically) {
            FilterChip(!restore, { restore = false }, { Text("Erase") }, Modifier.padding(end = 6.dp))
            FilterChip(restore, { restore = true }, { Text("Restore") })
            Spacer(Modifier.width(10.dp))
            Text("Brush", color = TextDim, fontSize = 12.sp)
            Slider(radius, { radius = it }, valueRange = 8f..80f, modifier = Modifier.weight(1f))
        }
    }
}

@OptIn(ExperimentalLayoutApi::class)
@Composable
private fun DetailsStep(avatarId: String, img: String, iw: Int, ih: Int, data: WardrobeData, done: () -> Unit) {
    val ctx = LocalContext.current
    val avatar = data.avatar(avatarId) ?: return
    val inches = remember { Units.inches(ctx) }
    val guess = remember(img) { GarmentImages.get(img)?.shape?.let { s -> guessType(s.hasSleeves, s.crotchRow > 0, s.w, s.h) } ?: GarmentType.TSHIRT }
    var type by remember { mutableStateOf(guess) }
    var size by remember { mutableStateOf("") }
    var name by remember { mutableStateOf("") }
    var stretch by remember { mutableIntStateOf(1) }
    var measured by remember { mutableStateOf(false) }
    var m1 by remember { mutableStateOf("") }
    var m2 by remember { mutableStateOf("") }
    val renderer = remember { AvatarRenderer() }

    fun cm(s: String) = s.replace(',', '.').toFloatOrNull()?.let { if (inches) it * 2.54f else it }
    val now = remember { System.currentTimeMillis() }
    val g = Garment(
        id = remember { Store.newId() }, avatarId = avatarId, name = name.trim(), type = type, size = size.trim().ifEmpty { defaultSize(type, avatar.gender == com.scrat.fitroom.data.Gender.FEMALE) },
        flatChestCm = if (measured && type.isUpper) cm(m1) else null,
        flatWaistCm = if (measured && type.isLower) cm(m1) else null,
        lengthCm = if (measured && (type.isLower || type.isUpper)) cm(m2) else null,
        stretch = stretch, image = img, imgW = iw, imgH = ih, createdMs = now, updatedMs = now,
    )
    val o = data.outfit(avatarId)
    val slots = o.slots.toMutableMap().apply {
        put(type.slot, g.id)
        if (type.slot == Slot.DRESS) { remove(Slot.TOP); remove(Slot.BOTTOM) }
        if (type.slot == Slot.TOP || type.slot == Slot.BOTTOM) remove(Slot.DRESS)
    }
    val previewData = data.copy(garments = data.garments + (g.id to g))
    val previewOutfit = o.copy(slots = slots)

    Row(Modifier.fillMaxSize()) {
        Box(Modifier.weight(0.9f).fillMaxSize()) {
            AvatarView(avatar, previewOutfit, previewData, Modifier.fillMaxSize(), renderer = renderer)
            GarmentImages.get(img)?.let { lg ->
                FitPanel(listOf(g to renderer.fitFor(avatar, g, lg).notes), Modifier.align(Alignment.BottomStart).padding(6.dp), startOpen = true)
            }
        }
        Column(Modifier.weight(1.1f).fillMaxSize().verticalScroll(rememberScrollState()).padding(10.dp), verticalArrangement = Arrangement.spacedBy(6.dp)) {
            Text("Type", color = TextDim, fontSize = 12.sp)
            FlowRow(horizontalArrangement = Arrangement.spacedBy(4.dp)) {
                GarmentType.entries.forEach { t -> FilterChip(type == t, { type = t }, { Text(t.label, fontSize = 11.sp) }) }
            }
            OutlinedTextField(size, { size = it }, label = { Text("Size on the label") }, singleLine = true,
                placeholder = { Text(sizeHint(type)) }, modifier = Modifier.fillMaxWidth())
            Row(verticalAlignment = Alignment.CenterVertically) {
                Switch(measured, { measured = it }); Spacer(Modifier.width(6.dp))
                Text("I measured it (more accurate)", fontSize = 12.sp)
            }
            if (measured && type.slot != Slot.SHOES && type.slot != Slot.HAT) {
                val u = if (inches) "in" else "cm"
                if (type.isUpper) {
                    OutlinedTextField(m1, { m1 = it }, label = { Text("Pit to pit, flat ($u)") }, singleLine = true, keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Decimal))
                    OutlinedTextField(m2, { m2 = it }, label = { Text("Length, collar to hem ($u)") }, singleLine = true, keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Decimal))
                } else {
                    OutlinedTextField(m1, { m1 = it }, label = { Text("Waistband, flat ($u)") }, singleLine = true, keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Decimal))
                    OutlinedTextField(m2, { m2 = it }, label = { Text("Inseam ($u)") }, singleLine = true, keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Decimal))
                }
            }
            Text("Stretch", color = TextDim, fontSize = 12.sp)
            Row { listOf("None", "Some", "Very").forEachIndexed { i, t -> FilterChip(stretch == i, { stretch = i }, { Text(t) }, Modifier.padding(end = 4.dp)) } }
            OutlinedTextField(name, { name = it }, label = { Text("Name (optional)") }, singleLine = true, modifier = Modifier.fillMaxWidth())
            Button(onClick = {
                val fin = g.copy(name = g.name.ifBlank { type.label.substringBefore(" /") })
                Store.addGarment(fin)
                Store.toggleWear(avatarId, fin)
                done()
            }, Modifier.fillMaxWidth()) { Text("Save to wardrobe") }
            TextButton(onClick = done) { Text("Cancel") }
        }
    }
}

private fun guessType(sleeves: Boolean, legs: Boolean, w: Int, h: Int): GarmentType = when {
    legs -> if (h > w * 1.4f) GarmentType.PANTS else GarmentType.SHORTS
    sleeves -> GarmentType.TSHIRT
    h > w * 1.5f -> GarmentType.DRESS
    w > h * 1.6f -> GarmentType.SHOES
    else -> GarmentType.TSHIRT
}

private fun sizeHint(t: GarmentType) = when (t.slot) {
    Slot.BOTTOM -> "M, 8, 32x30"
    Slot.SHOES -> "9, 9.5W, EU 42"
    Slot.HAT -> "M, 58, 7 1/4"
    else -> "S, M, L, 8, 40"
}

private fun defaultSize(t: GarmentType, female: Boolean) = when (t.slot) {
    Slot.SHOES -> if (female) "8" else "10"
    Slot.BOTTOM -> if (female) "M" else "32x32"
    else -> "M"
}
