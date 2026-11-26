package com.duochat.app.ui.components

import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Check
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Slider
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.luminance
import androidx.compose.ui.unit.dp

val presetColors: List<Long> = listOf(
    0xFF6750A4, 0xFF8E24AA, 0xFFD81B60, 0xFFE53935, 0xFFF4511E, 0xFFFB8C00,
    0xFFFDD835, 0xFF7CB342, 0xFF43A047, 0xFF00897B, 0xFF00ACC1, 0xFF1E88E5,
    0xFF3949AB, 0xFF5E35B1, 0xFF6D4C41, 0xFF546E7A, 0xFF212121, 0xFF000000,
    0xFFFFFFFF, 0xFFF5F5F5, 0xFFE8DEF8, 0xFFFFE0EC, 0xFFDCF8C6, 0xFFD6ECFF,
)

fun Long.toArgbInt(): Int = this.toInt()
fun Int.toColorLong(): Long = this.toLong() and 0xFFFFFFFFL

@Composable
fun ColorSwatch(color: Long, selected: Boolean, size: Int = 36, onClick: () -> Unit) {
    val c = Color(color)
    Box(
        modifier = Modifier
            .size(size.dp)
            .clip(CircleShape)
            .background(c)
            .border(
                width = if (selected) 3.dp else 1.dp,
                color = if (selected) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.outlineVariant,
                shape = CircleShape,
            )
            .clickable(onClick = onClick),
        contentAlignment = Alignment.Center,
    ) {
        if (selected) {
            Icon(
                Icons.Default.Check,
                contentDescription = null,
                tint = if (c.luminance() > 0.5f) Color.Black else Color.White,
                modifier = Modifier.size((size * 0.55f).dp),
            )
        }
    }
}

@OptIn(ExperimentalLayoutApi::class)
@Composable
fun ColorPickerDialog(
    title: String,
    initial: Long,
    onDismiss: () -> Unit,
    onPick: (Long) -> Unit,
) {
    val hsv = remember { FloatArray(3).also { android.graphics.Color.colorToHSV(initial.toArgbInt(), it) } }
    var hue by remember { mutableFloatStateOf(hsv[0]) }
    var sat by remember { mutableFloatStateOf(hsv[1]) }
    var value by remember { mutableFloatStateOf(hsv[2]) }
    val current = android.graphics.Color.HSVToColor(floatArrayOf(hue, sat, value)).toColorLong()

    fun setFrom(color: Long) {
        val arr = FloatArray(3)
        android.graphics.Color.colorToHSV(color.toArgbInt(), arr)
        hue = arr[0]; sat = arr[1]; value = arr[2]
    }

    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text(title) },
        text = {
            Column(verticalArrangement = Arrangement.spacedBy(12.dp)) {
                Box(
                    Modifier
                        .fillMaxWidth()
                        .height(48.dp)
                        .clip(RoundedCornerShape(12.dp))
                        .background(Color(current))
                        .border(1.dp, MaterialTheme.colorScheme.outlineVariant, RoundedCornerShape(12.dp))
                )
                FlowRow(
                    horizontalArrangement = Arrangement.spacedBy(8.dp),
                    verticalArrangement = Arrangement.spacedBy(8.dp),
                ) {
                    presetColors.forEach { c ->
                        ColorSwatch(color = c, selected = c == current, size = 32) { setFrom(c) }
                    }
                }
                Text("Custom", style = MaterialTheme.typography.labelLarge)
                LabeledGradientSlider(
                    label = "Hue",
                    value = hue,
                    range = 0f..360f,
                    brush = Brush.horizontalGradient(
                        listOf(0f, 60f, 120f, 180f, 240f, 300f, 360f).map {
                            Color(android.graphics.Color.HSVToColor(floatArrayOf(it, 1f, 1f)))
                        }
                    ),
                ) { hue = it }
                LabeledGradientSlider(
                    label = "Saturation",
                    value = sat,
                    range = 0f..1f,
                    brush = Brush.horizontalGradient(
                        listOf(
                            Color(android.graphics.Color.HSVToColor(floatArrayOf(hue, 0f, value))),
                            Color(android.graphics.Color.HSVToColor(floatArrayOf(hue, 1f, value))),
                        )
                    ),
                ) { sat = it }
                LabeledGradientSlider(
                    label = "Brightness",
                    value = value,
                    range = 0f..1f,
                    brush = Brush.horizontalGradient(
                        listOf(Color.Black, Color(android.graphics.Color.HSVToColor(floatArrayOf(hue, sat, 1f))))
                    ),
                ) { value = it }
            }
        },
        confirmButton = { TextButton(onClick = { onPick(current) }) { Text("Apply") } },
        dismissButton = { TextButton(onClick = onDismiss) { Text("Cancel") } },
    )
}

@Composable
private fun LabeledGradientSlider(
    label: String,
    value: Float,
    range: ClosedFloatingPointRange<Float>,
    brush: Brush,
    onChange: (Float) -> Unit,
) {
    Column {
        Row(verticalAlignment = Alignment.CenterVertically) {
            Text(label, style = MaterialTheme.typography.bodySmall, modifier = Modifier.width(80.dp))
            Box(
                Modifier
                    .weight(1f)
                    .height(8.dp)
                    .clip(RoundedCornerShape(4.dp))
                    .background(brush)
            )
        }
        Slider(value = value, onValueChange = onChange, valueRange = range, modifier = Modifier.padding(start = 80.dp))
    }
}
