package com.scrat.fitroom.ui

import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Check
import androidx.compose.material.icons.filled.Delete
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.FilterChip
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Slider
import androidx.compose.material3.Tab
import androidx.compose.material3.TabRow
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.scrat.fitroom.data.Avatar
import com.scrat.fitroom.data.Body
import com.scrat.fitroom.data.Gender
import com.scrat.fitroom.data.Look
import com.scrat.fitroom.data.SizeCharts
import com.scrat.fitroom.data.Store
import com.scrat.fitroom.render.AvatarRenderer
import com.scrat.fitroom.render.Styles
import kotlinx.coroutines.delay
import kotlin.math.roundToInt

private class Measure(val label: String, val min: Float, val max: Float, val get: (Body) -> Float, val set: (Body, Float) -> Body)

private val measures = listOf(
    Measure("Height", 120f, 215f, { it.heightCm }, { b, v -> b.copy(heightCm = v) }),
    Measure("Shoulder width", 30f, 58f, { it.shoulderCm }, { b, v -> b.copy(shoulderCm = v) }),
    Measure("Neck", 26f, 52f, { it.neckCm }, { b, v -> b.copy(neckCm = v) }),
    Measure("Chest / bust", 70f, 160f, { it.chestCm }, { b, v -> b.copy(chestCm = v) }),
    Measure("Under-bust / ribs", 60f, 140f, { it.underbustCm }, { b, v -> b.copy(underbustCm = v) }),
    Measure("Waist", 52f, 160f, { it.waistCm }, { b, v -> b.copy(waistCm = v) }),
    Measure("Hips", 70f, 170f, { it.hipCm }, { b, v -> b.copy(hipCm = v) }),
    Measure("Thigh", 38f, 95f, { it.thighCm }, { b, v -> b.copy(thighCm = v) }),
    Measure("Inseam", 55f, 100f, { it.inseamCm }, { b, v -> b.copy(inseamCm = v) }),
    Measure("Arm (shoulder to wrist)", 45f, 75f, { it.armCm }, { b, v -> b.copy(armCm = v) }),
    Measure("Head", 50f, 64f, { it.headCm }, { b, v -> b.copy(headCm = v) }),
)

@OptIn(ExperimentalLayoutApi::class)
@Composable
fun EditAvatarScreen(avatarId: String, startTab: Int, done: (toHome: Boolean) -> Unit) {
    val data = liveData()
    val orig = data.avatar(avatarId) ?: run { done(true); return }
    var a by remember(avatarId) { mutableStateOf(orig) }
    var tab by remember { mutableStateOf(startTab) }
    var confirmDelete by remember { mutableStateOf(false) }
    val ctx = LocalContext.current
    var inches by remember { mutableStateOf(Units.inches(ctx)) }
    val renderer = remember { AvatarRenderer() }

    // autosave shortly after the last change, so both phones see edits without a save button
    LaunchedEffect(a) { if (a != orig) { delay(700); Store.saveAvatar(a) } }

    Column(Modifier.fillMaxSize().statusBarsPadding().navigationBarsPadding()) {
        Row(Modifier.fillMaxWidth().padding(horizontal = 8.dp), verticalAlignment = Alignment.CenterVertically) {
            OutlinedTextField(a.name, { a = a.copy(name = it) }, singleLine = true, modifier = Modifier.weight(1f), label = { Text("Name") })
            IconButton(onClick = { confirmDelete = true }) { Icon(Icons.Default.Delete, "Delete avatar", tint = TextDim) }
            IconButton(onClick = { if (a != orig) Store.saveAvatar(a); done(false) }) { Icon(Icons.Default.Check, "Done", tint = Accent) }
        }
        Box(Modifier.fillMaxWidth().weight(0.9f)) {
            val crop = if (tab == 1 || tab == 2) 0f to 0.22f else 0f to 1f
            AvatarView(a, data.outfit(a.id).takeIf { tab == 0 }, data, Modifier.fillMaxSize(), crop = crop, renderer = renderer)
        }
        TabRow(tab, containerColor = Panel) {
            listOf("Body", "Hair", "Face", "Skin").forEachIndexed { i, t -> Tab(tab == i, { tab = i }, text = { Text(t) }) }
        }
        Column(Modifier.fillMaxWidth().weight(1.1f).verticalScroll(rememberScrollState()).padding(12.dp)) {
            when (tab) {
                0 -> {
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        Gender.entries.forEach { g ->
                            FilterChip(a.gender == g, {
                                if (a.gender != g) a = a.copy(gender = g, body = Body.default(g), look = a.look.copy(facialHair = if (g == Gender.FEMALE) "none" else a.look.facialHair))
                            }, { Text(g.label) }, Modifier.padding(end = 6.dp))
                        }
                        Spacer(Modifier.weight(1f))
                        FilterChip(!inches, { inches = false; Units.setInches(ctx, false) }, { Text("cm") }, Modifier.padding(end = 4.dp))
                        FilterChip(inches, { inches = true; Units.setInches(ctx, true) }, { Text("in") })
                    }
                    Text("Quick start from a clothing size", color = TextDim, fontSize = 12.sp)
                    FlowRow(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                        listOf("XS", "S", "M", "L", "XL", "XXL", "3XL").forEach { l ->
                            FilterChip(false, { a = a.copy(body = SizeCharts.bodyFromLetter(l, a.gender, a.body.heightCm)) }, { Text(l) })
                        }
                    }
                    measures.forEach { m -> MeasureSlider(m, a.body, inches) { a = a.copy(body = it) } }
                    val shoeUS = SizeCharts.shoeSizeUSFromFoot(a.body.footCm, a.gender)
                    Text("Shoe size (US ${if (a.gender == Gender.FEMALE) "women" else "men"}): ${(shoeUS * 2).roundToInt() / 2f}", fontSize = 13.sp, modifier = Modifier.padding(top = 6.dp))
                    Slider(shoeUS.coerceIn(4f, 16f), { a = a.copy(body = a.body.copy(footCm = SizeCharts.footFromShoeSizeUS((it * 2).roundToInt() / 2f, a.gender))) }, valueRange = 4f..16f)
                    Text("Measure around the fullest part for chest, hips and thigh, and the narrowest part for waist.", color = TextDim, fontSize = 11.sp)
                }
                1 -> {
                    Text("Style", color = TextDim, fontSize = 12.sp)
                    FlowRow(horizontalArrangement = Arrangement.spacedBy(6.dp), verticalArrangement = Arrangement.spacedBy(6.dp)) {
                        Styles.hair.forEach { st ->
                            val sel = a.look.hair == st.id
                            Column(
                                Modifier.width(76.dp).clip(RoundedCornerShape(12.dp)).background(if (sel) Panel2 else Panel)
                                    .border(2.dp, if (sel) Accent else Color.Transparent, RoundedCornerShape(12.dp))
                                    .clickable { a = a.copy(look = a.look.copy(hair = st.id)) }.padding(4.dp),
                                horizontalAlignment = Alignment.CenterHorizontally,
                            ) {
                                val preview = a.copy(look = a.look.copy(hair = st.id))
                                Box(Modifier.fillMaxWidth().aspectRatio(1f)) {
                                    AvatarView(preview, null, data, Modifier.fillMaxSize(), crop = 0f to 0.15f, renderer = renderer)
                                }
                                Text(st.label, fontSize = 10.sp, maxLines = 1)
                            }
                        }
                    }
                    ColorRow("Hair colour", Styles.hairColors, a.look.hairColor) { a = a.copy(look = a.look.copy(hairColor = it)) }
                    HsvPicker(a.look.hairColor) { a = a.copy(look = a.look.copy(hairColor = it)) }
                }
                2 -> {
                    ColorRow("Eye colour", Styles.eyeColors, a.look.eyes) { a = a.copy(look = a.look.copy(eyes = it)) }
                    HsvPicker(a.look.eyes) { a = a.copy(look = a.look.copy(eyes = it)) }
                    Text("Eyebrows", color = TextDim, fontSize = 12.sp)
                    Row { listOf("Thin", "Medium", "Thick").forEachIndexed { i, t -> FilterChip(a.look.brows == i, { a = a.copy(look = a.look.copy(brows = i)) }, { Text(t) }, Modifier.padding(end = 6.dp)) } }
                    ColorRow("Lips", Styles.lipColors, a.look.lips) { a = a.copy(look = a.look.copy(lips = it)) }
                    Text("Facial hair", color = TextDim, fontSize = 12.sp)
                    FlowRow(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                        Styles.facialHair.forEach { (k, l) -> FilterChip(a.look.facialHair == k, { a = a.copy(look = a.look.copy(facialHair = k)) }, { Text(l) }) }
                    }
                }
                3 -> {
                    ColorRow("Skin tone", Styles.skinTones, a.look.skin) { a = a.copy(look = a.look.copy(skin = it)) }
                    Text("Fine tune", color = TextDim, fontSize = 12.sp)
                    HsvPicker(a.look.skin) { a = a.copy(look = a.look.copy(skin = it)) }
                }
            }
            Spacer(Modifier.height(24.dp))
        }
    }

    if (confirmDelete) AlertDialog(
        onDismissRequest = { confirmDelete = false },
        title = { Text("Delete ${a.name}?") },
        text = { Text("Removes this avatar from both phones. Its clothes stay hidden with it.") },
        confirmButton = { TextButton(onClick = { Store.deleteAvatar(a.id); confirmDelete = false; done(true) }) { Text("Delete", color = Bad) } },
        dismissButton = { TextButton(onClick = { confirmDelete = false }) { Text("Cancel") } },
    )
}

@Composable
private fun MeasureSlider(m: Measure, body: Body, inches: Boolean, set: (Body) -> Unit) {
    val v = m.get(body)
    val shown = if (inches) "${(v / 2.54f * 2).roundToInt() / 2f} in" else "${v.roundToInt()} cm"
    Row(Modifier.fillMaxWidth().padding(top = 6.dp)) {
        Text(m.label, fontSize = 13.sp, modifier = Modifier.weight(1f))
        Text(shown, fontSize = 13.sp, fontWeight = FontWeight.Bold)
    }
    Slider(v.coerceIn(m.min, m.max), { set(m.set(body, if (inches) ((it / 2.54f * 2).roundToInt() / 2f) * 2.54f else it.roundToInt().toFloat())) }, valueRange = m.min..m.max)
}

@OptIn(ExperimentalLayoutApi::class)
@Composable
fun ColorRow(title: String, colors: List<Int>, selected: Int, pick: (Int) -> Unit) {
    Text(title, color = TextDim, fontSize = 12.sp, modifier = Modifier.padding(top = 8.dp, bottom = 4.dp))
    FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
        colors.forEach { c ->
            Box(
                Modifier.size(34.dp).clip(CircleShape).background(Color(c))
                    .border(3.dp, if (c == selected) Color.White else Color.Transparent, CircleShape)
                    .clickable { pick(c) },
            )
        }
    }
}

/** Any colour: hue, saturation, brightness sliders. */
@Composable
fun HsvPicker(color: Int, pick: (Int) -> Unit) {
    val hsv = remember(color) { FloatArray(3).also { android.graphics.Color.colorToHSV(color, it) } }
    fun out(h: Float = hsv[0], s: Float = hsv[1], v: Float = hsv[2]) = pick(android.graphics.Color.HSVToColor(floatArrayOf(h, s, v)))
    Column(Modifier.padding(top = 6.dp)) {
        Row(verticalAlignment = Alignment.CenterVertically) {
            Canvas(Modifier.size(22.dp)) { drawCircle(Color(color)) }
            Spacer(Modifier.width(8.dp)); Text("Custom", color = TextDim, fontSize = 12.sp)
        }
        Slider(hsv[0], { out(h = it) }, valueRange = 0f..360f)
        Slider(hsv[1], { out(s = it) }, valueRange = 0f..1f)
        Slider(hsv[2], { out(v = it) }, valueRange = 0.03f..1f)
    }
}

@Suppress("unused") private fun Avatar.lookOr(l: Look) = l
