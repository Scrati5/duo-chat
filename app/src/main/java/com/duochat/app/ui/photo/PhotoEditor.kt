package com.duochat.app.ui.photo

import android.graphics.Bitmap
import android.net.Uri
import androidx.activity.compose.BackHandler
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.Send
import androidx.compose.material.icons.filled.Close
import androidx.compose.material.icons.filled.Rotate90DegreesCw
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.FilledIconButton
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Slider
import androidx.compose.material3.Tab
import androidx.compose.material3.TabRow
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.TopAppBar
import androidx.compose.material3.TopAppBarDefaults
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.ColorFilter
import androidx.compose.ui.graphics.ColorMatrix
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.unit.dp
import com.duochat.app.util.ImageUtils
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext

/** Full-screen editor: pick a filter, tweak adjustments, rotate, add a caption, then send. */
@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun PhotoEditor(
    uri: Uri,
    onCancel: () -> Unit,
    onSend: (bitmap: Bitmap, caption: String) -> Unit,
) {
    val ctx = LocalContext.current
    var source by remember(uri) { mutableStateOf<Bitmap?>(null) }
    var loadError by remember(uri) { mutableStateOf<String?>(null) }
    var filterIndex by rememberSaveable { mutableIntStateOf(0) }
    var adj by remember { mutableStateOf(Adjustments()) }
    var rotation by rememberSaveable { mutableIntStateOf(0) }
    var tab by rememberSaveable { mutableIntStateOf(0) }
    var caption by rememberSaveable { mutableStateOf("") }
    var exporting by remember { mutableStateOf(false) }

    BackHandler(onBack = onCancel)

    LaunchedEffect(uri) {
        try {
            source = withContext(Dispatchers.IO) { ImageUtils.loadScaled(ctx, uri, 1600) }
        } catch (e: Exception) {
            loadError = e.message ?: "Couldn't open that photo"
        }
    }

    val src = source
    val rotated = remember(src, rotation) { src?.let { ImageUtils.rotate(it, rotation.toFloat()) } }
    val thumb = remember(rotated) { rotated?.let { ImageUtils.scaleToFit(it, 180) } }
    val matrix = remember(filterIndex, adj) { Filters.build(Filters.all[filterIndex], adj) }

    LaunchedEffect(exporting) {
        val img = rotated
        if (exporting && img != null) {
            val out = withContext(Dispatchers.Default) { ImageUtils.applyColorMatrix(img, matrix) }
            exporting = false
            onSend(out, caption.trim())
        }
    }

    Scaffold(
        containerColor = Color.Black,
        topBar = {
            TopAppBar(
                colors = TopAppBarDefaults.topAppBarColors(
                    containerColor = Color.Black,
                    titleContentColor = Color.White,
                    navigationIconContentColor = Color.White,
                    actionIconContentColor = Color.White,
                ),
                title = { Text("Edit photo") },
                navigationIcon = { IconButton(onClick = onCancel) { Icon(Icons.Default.Close, contentDescription = "Cancel") } },
                actions = {
                    IconButton(onClick = { rotation = (rotation + 90) % 360 }) {
                        Icon(Icons.Default.Rotate90DegreesCw, contentDescription = "Rotate")
                    }
                },
            )
        },
    ) { padding ->
        Column(Modifier.padding(padding).fillMaxSize()) {
            Box(Modifier.weight(1f).fillMaxWidth(), contentAlignment = Alignment.Center) {
                when {
                    loadError != null -> Text(loadError ?: "", color = Color.White)
                    rotated == null -> CircularProgressIndicator()
                    else -> Image(
                        bitmap = rotated.asImageBitmap(),
                        contentDescription = "Photo preview",
                        contentScale = ContentScale.Fit,
                        colorFilter = ColorFilter.colorMatrix(ColorMatrix(matrix)),
                        modifier = Modifier.fillMaxSize().padding(8.dp),
                    )
                }
                if (exporting) CircularProgressIndicator()
            }

            Column(
                Modifier
                    .fillMaxWidth()
                    .background(MaterialTheme.colorScheme.surface)
                    .navigationBarsPadding()
            ) {
                TabRow(selectedTabIndex = tab) {
                    Tab(selected = tab == 0, onClick = { tab = 0 }, text = { Text("Filters") })
                    Tab(selected = tab == 1, onClick = { tab = 1 }, text = { Text("Adjust") })
                }
                if (tab == 0) {
                    LazyRow(
                        contentPadding = PaddingValues(12.dp),
                        horizontalArrangement = Arrangement.spacedBy(10.dp),
                    ) {
                        itemsIndexed(Filters.all) { index, filter ->
                            FilterThumb(
                                name = filter.name,
                                thumb = thumb,
                                matrix = remember(index) { Filters.build(filter, Adjustments()) },
                                selected = index == filterIndex,
                                onClick = { filterIndex = index },
                            )
                        }
                    }
                } else {
                    Column(Modifier.padding(horizontal = 16.dp, vertical = 8.dp)) {
                        AdjustSlider("Brightness", adj.brightness, -80f..80f) { adj = adj.copy(brightness = it) }
                        AdjustSlider("Contrast", adj.contrast, 0.5f..1.6f) { adj = adj.copy(contrast = it) }
                        AdjustSlider("Saturation", adj.saturation, 0f..2f) { adj = adj.copy(saturation = it) }
                        AdjustSlider("Warmth", adj.warmth, -1f..1f) { adj = adj.copy(warmth = it) }
                        TextButton(onClick = { adj = Adjustments() }, enabled = !adj.isDefault) { Text("Reset adjustments") }
                    }
                }
                Row(
                    Modifier.fillMaxWidth().padding(12.dp),
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    OutlinedTextField(
                        value = caption,
                        onValueChange = { caption = it },
                        placeholder = { Text("Add a caption") },
                        maxLines = 3,
                        shape = RoundedCornerShape(24.dp),
                        modifier = Modifier.weight(1f),
                    )
                    FilledIconButton(
                        onClick = { exporting = true },
                        enabled = rotated != null && !exporting,
                        modifier = Modifier.padding(start = 8.dp).size(52.dp),
                    ) {
                        Icon(Icons.AutoMirrored.Filled.Send, contentDescription = "Send photo")
                    }
                }
            }
        }
    }
}

@Composable
private fun FilterThumb(name: String, thumb: Bitmap?, matrix: FloatArray, selected: Boolean, onClick: () -> Unit) {
    Column(
        horizontalAlignment = Alignment.CenterHorizontally,
        modifier = Modifier.width(76.dp).clickable(onClick = onClick),
    ) {
        val shape = RoundedCornerShape(14.dp)
        Box(
            Modifier
                .size(72.dp)
                .clip(shape)
                .background(MaterialTheme.colorScheme.surfaceVariant)
                .border(
                    if (selected) BorderStroke(3.dp, MaterialTheme.colorScheme.primary) else BorderStroke(0.dp, Color.Transparent),
                    shape,
                )
        ) {
            if (thumb != null) {
                Image(
                    bitmap = thumb.asImageBitmap(),
                    contentDescription = name,
                    contentScale = ContentScale.Crop,
                    colorFilter = ColorFilter.colorMatrix(ColorMatrix(matrix)),
                    modifier = Modifier.fillMaxSize(),
                )
            }
        }
        Text(
            name,
            style = MaterialTheme.typography.labelMedium,
            color = if (selected) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.onSurface,
            modifier = Modifier.padding(top = 4.dp),
        )
    }
}

@Composable
private fun AdjustSlider(label: String, value: Float, range: ClosedFloatingPointRange<Float>, onChange: (Float) -> Unit) {
    Row(verticalAlignment = Alignment.CenterVertically) {
        Text(label, style = MaterialTheme.typography.bodyMedium, modifier = Modifier.width(96.dp))
        Slider(value = value, onValueChange = onChange, valueRange = range, modifier = Modifier.weight(1f))
    }
}
