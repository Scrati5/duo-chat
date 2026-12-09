package com.scrat.pricescout.overlay

import android.content.Context
import android.graphics.Canvas
import android.graphics.Color
import android.graphics.DashPathEffect
import android.graphics.Paint
import android.graphics.Path
import android.view.View
import com.scrat.pricescout.FakeSale
import com.scrat.pricescout.PricePoint
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale

/** Small step chart for the bubble panel (plain View: the overlay window has no Compose host). */
class PriceChartView(ctx: Context, private val pts: List<PricePoint>, private val from: Long, private val to: Long) : View(ctx) {
    private val d = resources.displayMetrics.density
    private val line = Paint(Paint.ANTI_ALIAS_FLAG).apply { color = Color.parseColor("#4ADE80"); strokeWidth = 2.5f * d; style = Paint.Style.STROKE }
    private val fill = Paint(Paint.ANTI_ALIAS_FLAG).apply { color = Color.parseColor("#334ADE80"); style = Paint.Style.FILL }
    private val grid = Paint().apply { color = Color.parseColor("#33FFFFFF"); strokeWidth = 1f * d; pathEffect = DashPathEffect(floatArrayOf(4 * d, 4 * d), 0f) }
    private val text = Paint(Paint.ANTI_ALIAS_FLAG).apply { color = Color.parseColor("#9AA3B2"); textSize = 10.5f * d }
    private val df = SimpleDateFormat("MMM d", Locale.CANADA)

    override fun onMeasure(w: Int, h: Int) = setMeasuredDimension(MeasureSpec.getSize(w), (130 * d).toInt())

    override fun onDraw(c: Canvas) {
        if (pts.size < 2) return
        val left = text.measureText("$0,000") + 6 * d
        val top = 6 * d; val bottom = height - 18 * d; val right = width - 4 * d
        var lo = pts.minOf { it.price }; var hi = pts.maxOf { it.price }
        if (hi - lo < 1) { lo -= 1; hi += 1 }
        val pad = (hi - lo) * 0.12; lo -= pad; hi += pad
        fun x(t: Long) = left + (right - left) * ((t - from).toFloat() / (to - from).coerceAtLeast(1))
        fun y(p: Double) = (bottom - (bottom - top) * ((p - lo) / (hi - lo))).toFloat()
        for (v in listOf(hi - pad, (hi + lo) / 2, lo + pad)) {
            c.drawLine(left, y(v), right, y(v), grid)
            c.drawText(FakeSale.money(v).substringBefore('.'), 0f, y(v) + 4 * d, text)
        }
        val path = Path()
        pts.forEachIndexed { i, p -> if (i == 0) path.moveTo(x(p.ts), y(p.price)) else { path.lineTo(x(p.ts), y(pts[i - 1].price)); path.lineTo(x(p.ts), y(p.price)) } }
        path.lineTo(right, y(pts.last().price))
        val area = Path(path).apply { lineTo(right, bottom); lineTo(x(pts.first().ts), bottom); close() }
        c.drawPath(area, fill)
        c.drawPath(path, line)
        c.drawCircle(right, y(pts.last().price), 3.5f * d, line)
        val mid = (from + to) / 2
        c.drawText(df.format(Date(from)), left, height - 3 * d, text)
        val m = df.format(Date(mid)); c.drawText(m, (left + right) / 2 - text.measureText(m) / 2, height - 3 * d, text)
        val e = df.format(Date(to)); c.drawText(e, right - text.measureText(e), height - 3 * d, text)
    }
}
