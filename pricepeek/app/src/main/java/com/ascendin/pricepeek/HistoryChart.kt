package com.ascendin.pricepeek

import android.content.Context
import android.graphics.Canvas
import android.graphics.Paint
import android.graphics.Path
import android.view.View
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale

/** Step chart of the prices PricePeek has seen, over the chosen range. */
class HistoryChart(ctx: Context) : View(ctx) {
    var points: List<History.Point> = emptyList()
        set(v) { field = v.sortedBy { it.t }; invalidate() }
    var days: Int = 180
        set(v) { field = v; invalidate() }

    private val dp = ctx.resources.displayMetrics.density
    private val line = Paint(Paint.ANTI_ALIAS_FLAG).apply { color = C.ORANGE; strokeWidth = 2.5f * dp; style = Paint.Style.STROKE; strokeJoin = Paint.Join.ROUND }
    private val dot = Paint(Paint.ANTI_ALIAS_FLAG).apply { color = C.ORANGE }
    private val grid = Paint(Paint.ANTI_ALIAS_FLAG).apply { color = C.LINE; strokeWidth = 1f * dp }
    private val label = Paint(Paint.ANTI_ALIAS_FLAG).apply { color = C.DIM; textSize = 11f * dp }
    private val fmt = SimpleDateFormat("MMM d", Locale.CANADA)

    override fun onMeasure(w: Int, h: Int) = setMeasuredDimension(MeasureSpec.getSize(w), (170 * dp).toInt())

    override fun onDraw(c: Canvas) {
        if (points.isEmpty()) return
        val left = 52 * dp; val right = width - 10 * dp; val top = 12 * dp; val bottom = height - 24 * dp
        val now = System.currentTimeMillis()
        val t0 = now - days * 24 * 3600_000L
        var lo = points.minOf { it.price }; var hi = points.maxOf { it.price }
        if (hi - lo < 0.01) { lo -= 1; hi += 1 }
        val pad = (hi - lo) * 0.12; lo -= pad; hi += pad
        fun x(t: Long) = left + (right - left) * ((t - t0).toFloat() / (now - t0).toFloat()).coerceIn(0f, 1f)
        fun y(p: Double) = bottom - (bottom - top) * ((p - lo) / (hi - lo)).toFloat()

        for (i in 0..2) {
            val p = lo + (hi - lo) * i / 2
            val yy = y(p)
            c.drawLine(left, yy, right, yy, grid)
            c.drawText("$" + String.format(Locale.CANADA, "%.2f", p), 2 * dp, yy + 4 * dp, label)
        }
        c.drawText(fmt.format(Date(t0)), left, height - 6 * dp, label)
        val end = "Today"
        c.drawText(end, right - label.measureText(end), height - 6 * dp, label)

        // step line: a price holds until the next one seen, and up to today
        val path = Path()
        points.forEachIndexed { i, p ->
            val xx = x(p.t); val yy = y(p.price)
            if (i == 0) path.moveTo(xx, yy) else { path.lineTo(xx, y(points[i - 1].price)); path.lineTo(xx, yy) }
        }
        path.lineTo(x(now), y(points.last().price))
        c.drawPath(path, line)
        points.forEach { c.drawCircle(x(it.t), y(it.price), 3.5f * dp, dot) }
    }
}
