package com.scrat.partnersincrime.ui.hud

import android.location.Location
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.scaleIn
import androidx.compose.animation.slideInHorizontally
import androidx.compose.animation.slideOutHorizontally
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Icon
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.asComposePath
import androidx.compose.foundation.layout.offset
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.drawscope.rotate
import androidx.compose.ui.graphics.nativeCanvas
import androidx.compose.ui.graphics.drawscope.drawIntoCanvas
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.IntOffset
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.scrat.partnersincrime.data.Mission
import com.scrat.partnersincrime.data.Presence
import com.scrat.partnersincrime.ui.Banner
import com.scrat.partnersincrime.ui.BannerKind
import com.scrat.partnersincrime.ui.Hud
import com.scrat.partnersincrime.ui.MapStyle
import com.scrat.partnersincrime.ui.Waypoint
import org.osmdroid.views.MapView
import kotlin.math.atan2
import kotlin.math.cos
import kotlin.math.hypot
import kotlin.math.pow
import kotlin.math.sin

@Composable
fun Radar(
    size: Dp,
    style: MapStyle,
    location: Location?,
    heading: Float,
    zoom: Double,
    missions: List<Mission>,
    myUid: String,
    partner: Presence?,
    waypoint: Waypoint?,
    onTap: () -> Unit,
) {
    var mapRef by remember { mutableStateOf<MapView?>(null) }
    val density = LocalDensity.current.density
    Box(
        Modifier.size(size).clip(CircleShape).background(Color(0xFF0B0F14)).clickable(onClick = onTap),
    ) {
        RadarMap(Modifier.fillMaxSize(), style, location, heading, zoom, waypoint) { mapRef = it }
        // Transparent layer on top so taps reach Compose, plus the blips.
        Canvas(Modifier.fillMaxSize().clickable(onClick = onTap)) {
            val c = Offset(this.size.width / 2, this.size.height / 2)
            val r = this.size.width / 2
            drawCircle(Color(0x22000000), r * 0.55f, c, style = Stroke(1.dp.toPx()))
            val l = location
            if (l != null) {
                val ppm = mapRef?.projection?.metersToPixels(1f)?.takeIf { it > 0 }
                    ?: (2.0.pow(zoom) * 256 * density / (40_075_016.686 * cos(Math.toRadians(l.latitude)))).toFloat()
                fun place(lat: Double, lng: Double): Pair<Offset, Boolean> {
                    val north = (lat - l.latitude) * 111_320.0
                    val east = (lng - l.longitude) * 111_320.0 * cos(Math.toRadians(l.latitude))
                    val bearing = atan2(east, north) - Math.toRadians(heading.toDouble())
                    val distPx = hypot(east, north) * ppm
                    val maxPx = r - 9.dp.toPx()
                    val clamped = distPx > maxPx
                    val d = if (clamped) maxPx.toDouble() else distPx
                    return Offset(c.x + (d * sin(bearing)).toFloat(), c.y - (d * cos(bearing)).toFloat()) to clamped
                }
                drawIntoCanvas { canvas ->
                    for (m in missions) {
                        if (!m.isActive || !m.hasLocation) continue
                        val (o, clamped) = place(m.lat!!, m.lng!!)
                        val mine = m.assigneeUid == myUid
                        val px = ((if (clamped) 15 else if (mine) 22 else 17) * density).toInt()
                        val bmp = Blips.mission(m.rewardCategory, px, mine)
                        canvas.nativeCanvas.drawBitmap(bmp, o.x - px / 2f, o.y - px / 2f, null)
                    }
                    partner?.let {
                        val (o, _) = place(it.lat, it.lng)
                        val px = (16 * density).toInt()
                        canvas.nativeCanvas.drawBitmap(Blips.partner(px), o.x - px / 2f, o.y - px / 2f, null)
                    }
                }
            }
            // Player arrow, always facing up.
            val arrow = androidx.compose.ui.graphics.Path().apply {
                val s = 9.dp.toPx()
                moveTo(c.x, c.y - s); lineTo(c.x + s * 0.72f, c.y + s * 0.8f); lineTo(c.x, c.y + s * 0.42f); lineTo(c.x - s * 0.72f, c.y + s * 0.8f); close()
            }
            drawPath(arrow, Color.Black, style = Stroke(2.5.dp.toPx()))
            drawPath(arrow, Color.White)
            // North marker on the rim.
            rotate(-heading, c) {
                drawCircle(Color.Black, 8.dp.toPx(), Offset(c.x, c.y - r + 9.dp.toPx()))
            }
            drawCircle(Color.Black, r - 2.dp.toPx(), c, style = Stroke(4.dp.toPx()))
            drawCircle(Color(0x55FFFFFF), r - 4.5.dp.toPx(), c, style = Stroke(1.dp.toPx()))
        }
        // "N" label follows the north marker.
        val rad = Math.toRadians(-heading.toDouble())
        val rPx = with(LocalDensity.current) { (size / 2 - 9.dp).toPx() }
        Text(
            "N", style = Hud.label(10, Color.White),
            modifier = Modifier.align(Alignment.Center)
                .offset { IntOffset((rPx * sin(rad)).toInt(), (-rPx * cos(rad)).toInt()) },
        )
    }
}


/** Health-bar style love meter under the radar. Gold when full. */
@Composable
fun LoveBar(width: Dp, value: Int, max: Int, full: Boolean, onTap: () -> Unit) {
    Column(Modifier.width(width).padding(top = 6.dp).clickable(onClick = onTap)) {
        Box(Modifier.fillMaxWidth().height(12.dp).background(Color.Black).padding(2.dp)) {
            Box(Modifier.fillMaxSize().background(Hud.Pink.copy(alpha = 0.25f)))
            Box(Modifier.fillMaxHeight().fillMaxWidth((value.toFloat() / max).coerceIn(0f, 1f)).background(if (full) Hud.Gold else Hud.Pink))
        }
        Row(Modifier.fillMaxWidth()) {
            Text(if (full) "LOVE METER FULL!" else "LOVE", style = Hud.label(10, if (full) Hud.Gold else Color.White))
            Spacer(Modifier.weight(1f))
            Text("$value/$max", style = Hud.label(10, Color.White))
        }
    }
}

@Composable
fun TopRightStats(clock: String, love: Int, max: Int, heat: Int, onLoveTap: () -> Unit) {
    Column(horizontalAlignment = Alignment.End) {
        Text(clock, style = Hud.display(22, Color.White))
        Text("\u2665 $love/$max", style = Hud.display(28, if (love >= max) Hud.Gold else Hud.Pink), modifier = Modifier.clickable(onClick = onLoveTap))
        Row(horizontalArrangement = Arrangement.spacedBy(2.dp)) {
            repeat(5) { i ->
                Canvas(Modifier.size(20.dp)) {
                    val path = Blips.heart(size.width / 2, size.height / 2 + 1.dp.toPx(), size.width * 0.42f)
                    val p = path.asComposePath()
                    drawPath(p, Color.Black, style = Stroke(3.dp.toPx()))
                    drawPath(p, if (i < heat) Hud.Gold else Color(0x55FFFFFF))
                }
            }
        }
    }
}

@Composable
fun HelpBox(text: String?, modifier: Modifier = Modifier) {
    AnimatedVisibility(text != null, modifier, enter = fadeIn(), exit = fadeOut()) {
        Box(
            Modifier.widthIn(max = 250.dp).background(Color(0xD9000000), RoundedCornerShape(4.dp)).padding(12.dp),
        ) {
            Text(text ?: "", color = Color.White, fontSize = 14.sp, lineHeight = 19.sp)
        }
    }
}

@Composable
fun HudButton(icon: ImageVector, desc: String, badge: Int = 0, tint: Color = Color.White, onClick: () -> Unit) {
    Box {
        Box(
            Modifier.size(52.dp).background(Hud.Panel, RoundedCornerShape(6.dp))
                .border(1.dp, Hud.Stroke, RoundedCornerShape(6.dp)).clickable(onClick = onClick),
            contentAlignment = Alignment.Center,
        ) { Icon(icon, desc, tint = tint, modifier = Modifier.size(26.dp)) }
        if (badge > 0) {
            Box(
                Modifier.align(Alignment.TopEnd).padding(2.dp).size(18.dp).background(Hud.Gold, CircleShape),
                contentAlignment = Alignment.Center,
            ) { Text("$badge", color = Color.Black, fontSize = 11.sp, textAlign = TextAlign.Center) }
        }
    }
}

/** Full-width black band with big condensed caps, sliding in like a cut-scene title. */
@Composable
fun BannerView(banner: Banner?, visible: Boolean) {
    Box(Modifier.fillMaxSize(), contentAlignment = Alignment.Center) {
        AnimatedVisibility(
            visible && banner != null,
            enter = fadeIn() + slideInHorizontally { -it / 3 } + scaleIn(initialScale = 1.15f),
            exit = fadeOut() + slideOutHorizontally { it / 3 },
        ) {
            val b = banner ?: return@AnimatedVisibility
            val color = when (b.kind) {
                BannerKind.PASSED, BannerKind.NEW, BannerKind.METER_FULL -> Hud.Gold
                BannerKind.PARTNER_DONE, BannerKind.CASH_IN, BannerKind.JACKPOT_CLAIM -> Hud.Pink
                BannerKind.DELIVERED, BannerKind.JACKPOT_DELIVERED -> Hud.Green
                BannerKind.FAILED -> Hud.Red
            }
            Column(
                Modifier.fillMaxWidth()
                    .background(androidx.compose.ui.graphics.Brush.horizontalGradient(listOf(Color.Transparent, Color(0xE6000000), Color(0xE6000000), Color.Transparent)))
                    .padding(vertical = 18.dp),
                horizontalAlignment = Alignment.CenterHorizontally,
            ) {
                Text(b.title.uppercase(), style = Hud.display(46, color), textAlign = TextAlign.Center, modifier = Modifier.padding(horizontal = 16.dp))
                Spacer(Modifier.height(4.dp))
                Text(b.subtitle, color = Color.White, fontSize = 17.sp, textAlign = TextAlign.Center, modifier = Modifier.padding(horizontal = 24.dp))
                if (b.points > 0) Text("+${b.points} LOVE", style = Hud.display(26, Hud.Pink))
            }
        }
    }
}
