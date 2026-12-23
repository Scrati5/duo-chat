package com.scrat.plottwist.ui

import android.graphics.Bitmap
import androidx.compose.foundation.*
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.*
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.scrat.plottwist.data.Show
import com.scrat.plottwist.media.Packs
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext

val Ink = Color(0xFF0E0A12)
val Panel = Color(0xFF1C1522)
val PanelHigh = Color(0xFF2A2032)
val Rouge = Color(0xFFFF3D68)
val Cream = Color(0xFFF8EEF1)
val Dim = Color(0xFFB5A6B8)
val Gold = Color(0xFFFFC857)
val Serif = FontFamily.Serif

@Composable
fun PlotTwistTheme(content: @Composable () -> Unit) = MaterialTheme(
    colorScheme = darkColorScheme(primary = Rouge, onPrimary = Color.White, secondary = Gold, background = Ink, surface = Panel, surfaceVariant = PanelHigh, surfaceContainer = Panel,
        surfaceContainerHigh = PanelHigh, onBackground = Cream, onSurface = Cream, onSurfaceVariant = Dim, outline = Color(0xFF5B4A61), secondaryContainer = Color(0xFF4A1B31), onSecondaryContainer = Cream, error = Color(0xFFFF8A80)),
    typography = Typography(headlineMedium = TextStyle(fontFamily = Serif, fontWeight = FontWeight.Bold, fontSize = 28.sp, lineHeight = 33.sp), titleLarge = TextStyle(fontFamily = Serif, fontWeight = FontWeight.Bold, fontSize = 22.sp, lineHeight = 27.sp)),
    content = { Surface(color = Ink, contentColor = Cream, content = content) },
)

@Composable
fun rememberBitmap(key: Any?, load: (android.content.Context) -> Bitmap?): ImageBitmap? {
    val c = LocalContext.current
    return produceState<ImageBitmap?>(null, key) { value = withContext(Dispatchers.IO) { load(c)?.asImageBitmap() } }.value
}

/** A show's key art with its title set over it. */
@Composable
fun Poster(show: Show, modifier: Modifier = Modifier, titleSize: Int = 15, onClick: () -> Unit) {
    val bmp = rememberBitmap(show.pack) { Packs.poster(it, show.pack) }
    Box(modifier.aspectRatio(.66f).clip(RoundedCornerShape(10.dp)).background(PanelHigh).clickable(onClickLabel = "Open ${show.title}", onClick = onClick)) {
        bmp?.let { Image(it, null, Modifier.fillMaxSize(), contentScale = ContentScale.Crop) }
        Box(Modifier.fillMaxSize().background(Brush.verticalGradient(.45f to Color.Transparent, 1f to Color(0xF20E0A12))))
        Text(show.title, Modifier.align(Alignment.BottomCenter).padding(8.dp), color = Cream, fontFamily = Serif, fontWeight = FontWeight.Bold, fontSize = titleSize.sp, lineHeight = (titleSize * 1.15).sp, textAlign = TextAlign.Center, maxLines = 4, overflow = TextOverflow.Ellipsis)
    }
}

@Composable
fun BigButton(text: String, modifier: Modifier = Modifier, enabled: Boolean = true, onClick: () -> Unit) =
    Button(onClick, modifier.heightIn(min = 52.dp), enabled, shape = RoundedCornerShape(14.dp)) { Text(text, fontWeight = FontWeight.Bold, fontSize = 16.sp) }

@Composable
fun Note(text: String, modifier: Modifier = Modifier) = Text(text, modifier, color = Dim, fontSize = 14.sp, lineHeight = 20.sp)
