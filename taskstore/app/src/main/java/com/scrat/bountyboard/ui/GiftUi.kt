package com.scrat.bountyboard.ui

import android.graphics.Bitmap
import android.graphics.ImageDecoder
import android.net.Uri
import android.os.Build
import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.FastOutSlowInEasing
import androidx.compose.animation.core.RepeatMode
import androidx.compose.animation.core.Spring
import androidx.compose.animation.core.animateFloat
import androidx.compose.animation.core.infiniteRepeatable
import androidx.compose.animation.core.rememberInfiniteTransition
import androidx.compose.animation.core.spring
import androidx.compose.animation.core.tween
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.produceState
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.compose.ui.window.Dialog
import androidx.compose.ui.window.DialogProperties
import com.scrat.bountyboard.data.Board
import com.scrat.bountyboard.data.Link
import com.scrat.bountyboard.data.Purchase
import com.scrat.bountyboard.data.Role
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import kotlin.random.Random

private val wrap = Brush.linearGradient(listOf(Color(0xFFDB2777), Color(0xFF7C3AED)))
private val ribbon = Color(0xFFFFC93C)

/** A wrapped present. [lidLift] 0..1 pops the lid off. */
@Composable
fun GiftBox(size: Dp, modifier: Modifier = Modifier, lidLift: Float = 0f, shake: Boolean = false) {
    val wobble = if (shake) {
        val t = rememberInfiniteTransition(label = "wobble")
        t.animateFloat(-4f, 4f, infiniteRepeatable(tween(260, easing = FastOutSlowInEasing), RepeatMode.Reverse), label = "r").value
    } else 0f
    Box(modifier.size(size).graphicsLayer { rotationZ = wobble * (1f - lidLift) }, contentAlignment = Alignment.BottomCenter) {
        // body
        Box(Modifier.fillMaxWidth(0.84f).fillMaxHeight(0.62f).background(wrap, RoundedCornerShape(size * 0.06f)), contentAlignment = Alignment.Center) {
            Box(Modifier.fillMaxHeight().width(size * 0.13f).background(ribbon))
        }
        // lid
        Box(
            Modifier.align(Alignment.BottomCenter).offset(y = -size * 0.58f).graphicsLayer {
                translationY = -lidLift * size.toPx() * 0.9f; rotationZ = lidLift * -28f; alpha = 1f - lidLift * 0.9f
            },
            contentAlignment = Alignment.BottomCenter,
        ) {
            Column(horizontalAlignment = Alignment.CenterHorizontally) {
                Text("🎀", fontSize = (size.value * 0.3f).sp, modifier = Modifier.offset(y = size * 0.07f))
                Box(Modifier.width(size * 0.96f).height(size * 0.2f).background(wrap, RoundedCornerShape(size * 0.05f)), contentAlignment = Alignment.Center) {
                    Box(Modifier.fillMaxHeight().width(size * 0.13f).background(ribbon))
                }
            }
        }
    }
}

/** A stored photo by id, decoded off the main thread; [placeholder] until it's on the phone. */
@Composable
fun PhotoImage(id: String?, modifier: Modifier = Modifier, maxSide: Int = 600, placeholder: @Composable () -> Unit = {}) {
    val version by Link.photos.collectAsState()
    val bmp by produceState<Bitmap?>(null, id, version) {
        value = if (id == null) null else withContext(Dispatchers.IO) { runCatching { Link.loadPhoto(id, maxSide) }.getOrNull() }
    }
    val b = bmp
    if (b != null) Image(b.asImageBitmap(), null, modifier, contentScale = ContentScale.Crop)
    else Box(modifier, contentAlignment = Alignment.Center) { placeholder() }
}

/** Reads a picked image, respects its rotation, shrinks it and stores it. Returns the photo id. */
suspend fun importPhoto(ctx: android.content.Context, uri: Uri): String? = withContext(Dispatchers.IO) {
    runCatching {
        val bmp: Bitmap = if (Build.VERSION.SDK_INT >= 28) {
            ImageDecoder.decodeBitmap(ImageDecoder.createSource(ctx.contentResolver, uri)) { d, info, _ ->
                val s = minOf(1f, 1600f / maxOf(info.size.width, info.size.height))
                d.setTargetSize((info.size.width * s).toInt().coerceAtLeast(1), (info.size.height * s).toInt().coerceAtLeast(1))
                d.allocator = ImageDecoder.ALLOCATOR_SOFTWARE
            }
        } else {
            val o = android.graphics.BitmapFactory.Options().apply { inJustDecodeBounds = true }
            ctx.contentResolver.openInputStream(uri)?.use { android.graphics.BitmapFactory.decodeStream(it, null, o) }
            var sample = 1
            while (maxOf(o.outWidth, o.outHeight) / (sample * 2) >= 1600) sample *= 2
            ctx.contentResolver.openInputStream(uri)!!.use { android.graphics.BitmapFactory.decodeStream(it, null, android.graphics.BitmapFactory.Options().apply { inSampleSize = sample })!! }
        }
        Link.savePhoto(Link.compress(bmp))
    }.getOrNull()
}

/** Full-screen gift: wrapped (tap to unwrap), on its way (photo not here yet), or the revealed photo. */
@Composable
fun GiftDialog(p: Purchase, board: Board, autoOpen: Boolean = false, close: () -> Unit) {
    val photosVersion by Link.photos.collectAsState()
    val here = remember(photosVersion, p.photoId) { Link.hasPhoto(p.photoId) }
    var opened by remember { mutableStateOf(p.openedMs != null) }
    val lid = remember { Animatable(if (opened) 1f else 0f) }
    val photoScale = remember { Animatable(if (opened) 1f else 0.2f) }
    val scope = rememberCoroutineScope()
    fun unwrap() {
        if (opened || !here) return
        opened = true
        Link.openGift(p)
        scope.launch { lid.animateTo(1f, tween(650, easing = FastOutSlowInEasing)) }
        scope.launch { delay(250); photoScale.animateTo(1f, spring(dampingRatio = Spring.DampingRatioMediumBouncy, stiffness = Spring.StiffnessLow)) }
    }
    LaunchedEffect(here) { if (autoOpen && here) { delay(1200); unwrap() } }

    Dialog(onDismissRequest = close, properties = DialogProperties(usePlatformDefaultWidth = false)) {
        Box(
            Modifier.fillMaxSize().background(Color(0xF00B0E1A)).clickable(remember { MutableInteractionSource() }, null) { if (opened) close() else unwrap() },
            contentAlignment = Alignment.Center,
        ) {
            if (opened) Confetti(lid.value)
            Column(Modifier.fillMaxWidth().padding(24.dp), horizontalAlignment = Alignment.CenterHorizontally) {
                when {
                    !here -> {
                        GiftBox(180.dp, shake = false)
                        Text("Your gift is on its way", color = C.Text, fontSize = 22.sp, fontWeight = FontWeight.Bold, modifier = Modifier.padding(top = 20.dp))
                        Text("It arrives as soon as ${board.nameOf(Role.BOSS)}'s phone is online. You'll get a notification.", color = C.Dim,
                            textAlign = TextAlign.Center, modifier = Modifier.padding(top = 8.dp))
                    }
                    !opened -> {
                        GiftBox(220.dp, shake = true)
                        Text("Tap to unwrap", color = C.Gold, fontSize = 22.sp, fontWeight = FontWeight.Bold, modifier = Modifier.padding(top = 24.dp))
                        Text("A secret reward from ${board.nameOf(Role.BOSS)}", color = C.Dim, modifier = Modifier.padding(top = 6.dp))
                    }
                    else -> {
                        Box(Modifier.fillMaxWidth(), contentAlignment = Alignment.Center) {
                            PhotoImage(
                                p.photoId,
                                Modifier.fillMaxWidth().aspectRatio(0.8f).graphicsLayer { scaleX = photoScale.value; scaleY = photoScale.value; alpha = photoScale.value.coerceIn(0f, 1f) }
                                    .clip(RoundedCornerShape(20.dp)),
                                maxSide = 1400,
                            )
                            if (lid.value < 1f) GiftBox(200.dp, lidLift = lid.value, modifier = Modifier.graphicsLayer { alpha = 1f - lid.value })
                        }
                        Text(p.name, color = C.Text, fontSize = 24.sp, fontWeight = FontWeight.Black, textAlign = TextAlign.Center, modifier = Modifier.padding(top = 18.dp))
                        Text("From ${board.nameOf(Role.BOSS)} · ${ago(p.createdMs)}", color = C.Dim, modifier = Modifier.padding(top = 4.dp))
                        Spacer(Modifier.height(16.dp))
                        Text("Tap anywhere to close", color = C.Dim, fontSize = 13.sp)
                    }
                }
            }
        }
    }
}

@Composable
private fun Confetti(progress: Float) {
    val bits = remember { List(26) { Triple(Random.nextFloat(), Random.nextFloat(), listOf("🎉", "✨", "⭐", "🎊", "💛")[Random.nextInt(5)]) } }
    BoxWithConstraints(Modifier.fillMaxSize()) {
        bits.forEach { (x, y, e) ->
            Text(e, fontSize = 22.sp, modifier = Modifier
                .offset(x = maxWidth * x, y = maxHeight * (y * 0.6f + 0.4f * (1f - progress)))
                .graphicsLayer { alpha = progress * (1f - y * 0.5f) })
        }
    }
}
