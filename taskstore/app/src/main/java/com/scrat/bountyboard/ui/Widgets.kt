@file:OptIn(ExperimentalLayoutApi::class)

package com.scrat.bountyboard.ui

import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ColumnScope
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.alpha
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.unit.TextUnit
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.scrat.bountyboard.data.Shared
import java.text.NumberFormat
import java.util.concurrent.TimeUnit

fun fmt(n: Int): String = NumberFormat.getIntegerInstance().format(n)

@Composable
fun Money(amount: Int, s: Shared, size: TextUnit = 16.sp, color: Color = C.Gold, sign: Boolean = false, modifier: Modifier = Modifier) {
    val prefix = if (sign && amount > 0) "+" else if (amount < 0) "−" else ""
    Text("${s.currencyEmoji} $prefix${fmt(kotlin.math.abs(amount))}", color = color, fontSize = size, fontWeight = FontWeight.Bold, modifier = modifier)
}

@Composable
fun MoneyChip(amount: Int, s: Shared, modifier: Modifier = Modifier) {
    Box(modifier.background(C.Gold.copy(alpha = 0.14f), RoundedCornerShape(50)).padding(horizontal = 10.dp, vertical = 4.dp)) {
        Money(amount, s, 15.sp)
    }
}

@Composable
fun Tag(text: String, color: Color) {
    Text(text, color = color, fontSize = 11.sp, fontWeight = FontWeight.Bold,
        modifier = Modifier.background(color.copy(alpha = 0.14f), RoundedCornerShape(50)).padding(horizontal = 8.dp, vertical = 2.dp))
}

@Composable
fun GoldButton(text: String, modifier: Modifier = Modifier, enabled: Boolean = true, onClick: () -> Unit) {
    Box(
        modifier.alpha(if (enabled) 1f else 0.4f).background(C.gold, RoundedCornerShape(12.dp))
            .clickable(enabled = enabled, onClick = onClick).padding(horizontal = 16.dp, vertical = 12.dp),
        contentAlignment = Alignment.Center,
    ) { Text(text, color = Color(0xFF1A1300), fontWeight = FontWeight.Bold, fontSize = 15.sp) }
}

@Composable
fun GhostButton(text: String, modifier: Modifier = Modifier, color: Color = C.Text, enabled: Boolean = true, onClick: () -> Unit) {
    Box(
        modifier.alpha(if (enabled) 1f else 0.4f).border(1.dp, color.copy(alpha = 0.5f), RoundedCornerShape(12.dp))
            .clickable(enabled = enabled, onClick = onClick).padding(horizontal = 16.dp, vertical = 11.dp),
        contentAlignment = Alignment.Center,
    ) { Text(text, color = color, fontWeight = FontWeight.SemiBold, fontSize = 15.sp) }
}

@Composable
fun SmallButton(text: String, color: Color, filled: Boolean = false, onClick: () -> Unit) {
    Box(
        Modifier.background(if (filled) color else Color.Transparent, RoundedCornerShape(10.dp))
            .border(1.dp, color.copy(alpha = if (filled) 1f else 0.6f), RoundedCornerShape(10.dp))
            .clickable(onClick = onClick).padding(horizontal = 12.dp, vertical = 7.dp),
    ) { Text(text, color = if (filled) C.Bg else color, fontWeight = FontWeight.Bold, fontSize = 13.sp) }
}

@Composable
fun Section(title: String, count: Int? = null, color: Color = C.Dim) {
    Row(Modifier.fillMaxWidth().padding(top = 14.dp, bottom = 6.dp), verticalAlignment = Alignment.CenterVertically) {
        Text(title.uppercase(), color = color, fontSize = 12.sp, fontWeight = FontWeight.Bold, letterSpacing = 1.sp)
        if (count != null && count > 0) {
            Box(Modifier.padding(start = 8.dp).background(color, RoundedCornerShape(50)).padding(horizontal = 7.dp, vertical = 1.dp)) {
                Text("$count", color = C.Bg, fontSize = 11.sp, fontWeight = FontWeight.Bold)
            }
        }
    }
}

@Composable
fun Panel(modifier: Modifier = Modifier, border: Color? = null, onClick: (() -> Unit)? = null, content: @Composable ColumnScope.() -> Unit) {
    var m = modifier.fillMaxWidth().background(C.Panel, RoundedCornerShape(16.dp))
    if (border != null) m = m.border(1.dp, border, RoundedCornerShape(16.dp))
    if (onClick != null) m = m.clickable(onClick = onClick)
    Column(m.padding(14.dp), content = content)
}

@Composable
fun EmojiBadge(emoji: String, size: Int = 44) {
    Box(Modifier.size(size.dp).background(C.Panel2, RoundedCornerShape(12.dp)), contentAlignment = Alignment.Center) {
        Text(emoji, fontSize = (size * 0.5).sp)
    }
}

@Composable
fun Empty(emoji: String, text: String) {
    Column(Modifier.fillMaxWidth().padding(vertical = 28.dp), horizontalAlignment = Alignment.CenterHorizontally) {
        Text(emoji, fontSize = 40.sp)
        Text(text, color = C.Dim, fontSize = 14.sp, modifier = Modifier.padding(top = 8.dp))
    }
}

@Composable
fun EmojiPicker(options: List<String>, selected: String, onPick: (String) -> Unit) {
    FlowRow(horizontalArrangement = Arrangement.spacedBy(6.dp), verticalArrangement = Arrangement.spacedBy(6.dp)) {
        options.forEach { e ->
            Box(
                Modifier.size(40.dp).background(if (e == selected) C.Gold.copy(alpha = 0.25f) else C.Panel2, RoundedCornerShape(10.dp))
                    .border(if (e == selected) 1.5.dp else 0.dp, if (e == selected) C.Gold else Color.Transparent, RoundedCornerShape(10.dp))
                    .clickable { onPick(e) },
                contentAlignment = Alignment.Center,
            ) { Text(e, fontSize = 20.sp) }
        }
    }
}

@Composable
fun NumberField(value: String, onChange: (String) -> Unit, label: String, modifier: Modifier = Modifier, prefix: String? = null) {
    OutlinedTextField(
        value, { v -> onChange(v.filter { it.isDigit() }.take(7)) }, modifier, label = { Text(label) }, singleLine = true,
        prefix = prefix?.let { { Text("$it ") } },
        keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Number),
    )
}

fun ago(ms: Long): String {
    val d = System.currentTimeMillis() - ms
    return when {
        d < TimeUnit.MINUTES.toMillis(1) -> "just now"
        d < TimeUnit.HOURS.toMillis(1) -> "${d / 60_000} min ago"
        d < TimeUnit.DAYS.toMillis(1) -> "${d / 3_600_000} h ago"
        d < TimeUnit.DAYS.toMillis(7) -> "${d / 86_400_000} d ago"
        else -> java.text.SimpleDateFormat("MMM d", java.util.Locale.getDefault()).format(java.util.Date(ms))
    }
}

val TASK_EMOJI = listOf("✅", "🧹", "🍽️", "🧺", "👕", "🛏️", "🗑️", "🐕", "🐈", "🪴", "📚", "✏️", "🚗", "🛒", "🧽", "🚿", "💪", "🏃", "🎹", "🦷", "📦", "🍳", "🌱", "⭐")
val ITEM_EMOJI = listOf("🎁", "🍦", "🍕", "🎬", "🎮", "📱", "🎟️", "🍫", "🥤", "🛍️", "💳", "🧸", "🎨", "🎧", "🏖️", "🌙", "💆", "🍔", "⭐", "🎉", "🚲", "⏰", "📺", "🍩")
val CURRENCY_EMOJI = listOf("🪙", "💰", "💵", "💎", "⭐", "❤️", "🍪", "🎟️", "🔥", "🌟")
