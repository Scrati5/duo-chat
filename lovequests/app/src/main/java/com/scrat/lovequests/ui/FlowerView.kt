package com.scrat.lovequests.ui

import androidx.compose.animation.core.*
import androidx.compose.foundation.Canvas
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.*
import androidx.compose.ui.graphics.drawscope.DrawScope
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.drawscope.rotate
import androidx.compose.ui.graphics.drawscope.withTransform
import kotlin.math.*

private fun mix(a: Color, b: Color, t: Float) = lerp(a, b, t.coerceIn(0f, 1f))

/** A potted flower drawn from scratch. health 0 = wilted and crying, 1 = full bloom with sparkles. */
@Composable
fun FlowerView(health: Float, modifier: Modifier = Modifier) {
    val h by animateFloatAsState(health.coerceIn(0f, 1f), tween(1200, easing = FastOutSlowInEasing), label = "health")
    val inf = rememberInfiniteTransition(label = "sway")
    val sway by inf.animateFloat(-1f, 1f, infiniteRepeatable(tween(2600, easing = FastOutSlowInEasing), RepeatMode.Reverse), label = "s")
    val tick by inf.animateFloat(0f, 1f, infiniteRepeatable(tween(4000, easing = LinearEasing)), label = "t")

    Canvas(modifier) {
        val w = size.width; val ht = size.height
        val u = min(w, ht) / 100f   // 100 x 100 design grid
        val cx = w / 2f
        val droop = (1f - h).pow(1.3f)        // 0 upright .. 1 fully drooped

        // ground shadow
        drawOval(Color(0x22000000), Offset(cx - 26 * u, ht - 7 * u), Size(52 * u, 6 * u))

        // pot
        val potTop = ht - 30 * u
        val pot = Path().apply {
            moveTo(cx - 20 * u, potTop + 5 * u); lineTo(cx + 20 * u, potTop + 5 * u)
            lineTo(cx + 15 * u, ht - 5 * u); lineTo(cx - 15 * u, ht - 5 * u); close()
        }
        drawPath(pot, Brush.verticalGradient(listOf(Color(0xFFE07A5F), Color(0xFFB85C44)), potTop, ht))
        drawRoundRect(Color(0xFFEF8A6C), Offset(cx - 23 * u, potTop), Size(46 * u, 8 * u), androidx.compose.ui.geometry.CornerRadius(3 * u))
        // soil, drier when unhealthy
        drawOval(mix(Color(0xFF8D6E63), Color(0xFF4E342E), h), Offset(cx - 19 * u, potTop + 0.5f * u), Size(38 * u, 4 * u))

        // stem: bends sideways and down as it droops
        val base = Offset(cx, potTop + 2 * u)
        val swayAmt = sway * (1.5f + 2.5f * h) * u
        val head = Offset(cx + droop * 22 * u + swayAmt, potTop - 48 * u + droop * 26 * u)
        val ctrl = Offset(cx - droop * 4 * u + swayAmt * 0.3f, potTop - 34 * u)
        val stemColor = mix(Color(0xFF9E9D24).copy(alpha = 1f), Color(0xFF3FA34D), h).let { mix(Color(0xFF8B7D3A), it, 0.3f + 0.7f * h) }
        val stem = Path().apply { moveTo(base.x, base.y); quadraticTo(ctrl.x, ctrl.y, head.x, head.y) }
        drawPath(stem, stemColor, style = Stroke(width = 3.2f * u, cap = StrokeCap.Round))

        // leaves
        fun leaf(t: Float, side: Float) {
            val p = quad(base, ctrl, head, t)
            val angle = side * (40f + droop * 55f)
            rotate(angle, pivot = p) {
                drawOval(mix(Color(0xFF9C8A4A), Color(0xFF5DBB63), h), Offset(p.x - (if (side < 0) 16 else 0) * u, p.y - 4 * u), Size(16 * u, 8 * u))
            }
        }
        leaf(0.32f, -1f); leaf(0.5f, 1f)

        // flower head
        val tilt = droop * 55f + sway * 3f
        withTransform({ rotate(tilt, head) }) {
            val petalCol = mix(Color(0xFF9C7B66), Color(0xFFFF6F91), h)
            val petalCol2 = mix(Color(0xFF7D6252), Color(0xFFFF9AB2), h)
            val petals = 10
            val lost = ((0.35f - h) / 0.35f * 5).coerceIn(0f, 5f).toInt()   // petals fall off when very unhealthy
            val len = (10f + 8f * h) * u
            val bloom = 0.65f + 0.35f * h
            for (i in 0 until petals) {
                if (i % 2 == 1 && i / 2 < lost) continue
                val a = i * 360f / petals + tick * if (h > 0.8f) 20f else 0f
                rotate(a, head) {
                    drawOval(
                        Brush.radialGradient(listOf(petalCol2, petalCol), head, len * 1.6f),
                        Offset(head.x - 4.2f * u * bloom, head.y - len - 4 * u), Size(8.4f * u * bloom, len * 1.15f),
                    )
                }
            }
            // center + face
            val r = 9f * u
            drawCircle(mix(Color(0xFFB59A54), Color(0xFFFFC93C), h), r, head)
            drawCircle(mix(Color(0xFF9A8045), Color(0xFFFFB300), h), r, head, style = Stroke(1.2f * u))
            face(head, u, h, tick)
        }

        // fallen petals drifting down when wilting
        if (h < 0.4f) {
            val n = 3
            for (i in 0 until n) {
                val ph = (tick + i / n.toFloat()) % 1f
                val x = head.x + (i - 1) * 9 * u + sin(ph * 6.28f * 2) * 3 * u
                val y = head.y + ph * (potTop - head.y + 4 * u)
                rotate(ph * 300f, Offset(x, y)) {
                    drawOval(Color(0xFF9C7B66).copy(alpha = 1f - ph * 0.6f), Offset(x - 2 * u, y - 3.5f * u), Size(4 * u, 7 * u))
                }
            }
        }
        // sparkles and hearts when thriving
        if (h > 0.75f) {
            val a = ((h - 0.75f) / 0.25f).coerceIn(0f, 1f)
            for (i in 0 until 4) {
                val ph = (tick + i * 0.25f) % 1f
                val ang = i * 1.7f + 0.6f
                val p = Offset(head.x + cos(ang) * 26 * u, head.y - 6 * u + sin(ang) * 18 * u - ph * 10 * u)
                val alpha = a * (1f - ph)
                if (i % 2 == 0) sparkle(p, 2.6f * u * (0.6f + ph), Color(0xFFFFD54F).copy(alpha = alpha))
                else heart(p, 3.2f * u, Color(0xFFFF4F7B).copy(alpha = alpha))
            }
        }
    }
}

private fun quad(a: Offset, c: Offset, b: Offset, t: Float): Offset {
    val m = 1 - t
    return Offset(m * m * a.x + 2 * m * t * c.x + t * t * b.x, m * m * a.y + 2 * m * t * c.y + t * t * b.y)
}

private fun DrawScope.face(c: Offset, u: Float, h: Float, tick: Float) {
    val ink = Color(0xFF4A2C1D)
    val eyeY = c.y - 1.6f * u
    val blink = ((tick * 4f) % 1f) > 0.96f
    if (h < 0.2f || blink) {
        // closed / sad eyes
        for (s in listOf(-1, 1)) {
            val p = Path().apply {
                moveTo(c.x + s * 4.4f * u - 1.8f * u, eyeY + if (h < 0.2f) 0.8f * u else 0f)
                quadraticTo(c.x + s * 4.4f * u, eyeY - (if (h < 0.2f) 1.4f else -1f) * u, c.x + s * 4.4f * u + 1.8f * u, eyeY + if (h < 0.2f) 0.8f * u else 0f)
            }
            drawPath(p, ink, style = Stroke(0.9f * u, cap = StrokeCap.Round))
        }
    } else {
        for (s in listOf(-1, 1)) {
            drawCircle(ink, 1.3f * u, Offset(c.x + s * 4f * u, eyeY))
            drawCircle(Color.White, 0.45f * u, Offset(c.x + s * 4f * u + 0.4f * u, eyeY - 0.5f * u))
        }
    }
    // eyebrows worried when sad
    if (h < 0.4f) for (s in listOf(-1, 1)) {
        drawLine(ink, Offset(c.x + s * 2.6f * u, eyeY - 3.2f * u), Offset(c.x + s * 6f * u, eyeY - 2.2f * u), 0.7f * u, StrokeCap.Round)
    }
    // mouth: frown -> smile
    val curve = (h - 0.45f) * 2.2f   // -1 .. 1.2
    val mw = 3.4f * u
    val my = c.y + 3.6f * u
    val mouth = Path().apply { moveTo(c.x - mw, my); quadraticTo(c.x, my + curve * 3.6f * u, c.x + mw, my) }
    if (h > 0.8f) {
        mouth.close(); drawPath(mouth, Color(0xFFB3261E))
    } else drawPath(mouth, ink, style = Stroke(0.9f * u, cap = StrokeCap.Round))
    // cheeks
    if (h > 0.55f) for (s in listOf(-1, 1)) drawCircle(Color(0x66FF6F91), 1.6f * u, Offset(c.x + s * 6.4f * u, c.y + 2.2f * u))
    // tear
    if (h < 0.25f) {
        val ph = (tick * 2f) % 1f
        drawCircle(Color(0xFF64B5F6).copy(alpha = 1f - ph), 0.9f * u, Offset(c.x + 4.6f * u, eyeY + 2f * u + ph * 5 * u))
    }
}

private fun DrawScope.sparkle(p: Offset, r: Float, col: Color) {
    val path = Path().apply {
        moveTo(p.x, p.y - r * 2); quadraticTo(p.x, p.y, p.x + r * 2, p.y)
        quadraticTo(p.x, p.y, p.x, p.y + r * 2); quadraticTo(p.x, p.y, p.x - r * 2, p.y)
        quadraticTo(p.x, p.y, p.x, p.y - r * 2); close()
    }
    drawPath(path, col)
}

private fun DrawScope.heart(p: Offset, r: Float, col: Color) {
    val path = Path().apply {
        moveTo(p.x, p.y + r)
        cubicTo(p.x - r * 1.6f, p.y - r * 0.2f, p.x - r * 0.8f, p.y - r * 1.4f, p.x, p.y - r * 0.5f)
        cubicTo(p.x + r * 0.8f, p.y - r * 1.4f, p.x + r * 1.6f, p.y - r * 0.2f, p.x, p.y + r)
        close()
    }
    drawPath(path, col)
}
