package com.scrat.fitroom.imaging

import android.content.Context
import android.graphics.Bitmap
import android.graphics.BitmapFactory
import android.graphics.Matrix
import android.net.Uri
import android.os.Build
import android.util.Log
import androidx.exifinterface.media.ExifInterface
import com.google.mlkit.vision.common.InputImage
import com.google.mlkit.vision.segmentation.subject.SubjectSegmentation
import com.google.mlkit.vision.segmentation.subject.SubjectSegmenterOptions
import com.scrat.fitroom.render.GarmentShape
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.tasks.await
import kotlinx.coroutines.withContext
import kotlinx.coroutines.withTimeoutOrNull
import java.io.ByteArrayOutputStream
import kotlin.math.abs
import kotlin.math.max
import kotlin.math.min
import kotlin.math.roundToInt
import kotlin.math.sqrt

/** A photo plus an editable alpha mask (0..255), same size. */
class CutoutWork(val photo: Bitmap, val mask: ByteArray, val method: String) {
    val w get() = photo.width
    val h get() = photo.height
}

class FinishedCutout(val bytes: ByteArray, val w: Int, val h: Int, val bitmap: Bitmap)

object Cutout {
    private const val TAG = "FITCUT"
    private const val WORK_MAX = 1024
    private const val STORE_MAX = 720

    /** Loads a photo upright and no bigger than we need. */
    suspend fun load(ctx: Context, uri: Uri): Bitmap? = withContext(Dispatchers.IO) {
        try {
            val bounds = BitmapFactory.Options().apply { inJustDecodeBounds = true }
            ctx.contentResolver.openInputStream(uri)?.use { BitmapFactory.decodeStream(it, null, bounds) }
            var sample = 1
            while (max(bounds.outWidth, bounds.outHeight) / (sample * 2) >= WORK_MAX) sample *= 2
            val bmp = ctx.contentResolver.openInputStream(uri)?.use {
                BitmapFactory.decodeStream(it, null, BitmapFactory.Options().apply { inSampleSize = sample })
            } ?: return@withContext null
            val rot = ctx.contentResolver.openInputStream(uri)?.use {
                when (ExifInterface(it).getAttributeInt(ExifInterface.TAG_ORIENTATION, ExifInterface.ORIENTATION_NORMAL)) {
                    ExifInterface.ORIENTATION_ROTATE_90 -> 90f
                    ExifInterface.ORIENTATION_ROTATE_180 -> 180f
                    ExifInterface.ORIENTATION_ROTATE_270 -> 270f
                    else -> 0f
                }
            } ?: 0f
            val scale = min(1f, WORK_MAX.toFloat() / max(bmp.width, bmp.height))
            val m = Matrix().apply { postRotate(rot); postScale(scale, scale) }
            Bitmap.createBitmap(bmp, 0, 0, bmp.width, bmp.height, m, true).copy(Bitmap.Config.ARGB_8888, false)
        } catch (e: Exception) { Log.w(TAG, "load: ${e.message}"); null }
    }

    fun fit(b: Bitmap): Bitmap {
        val s = min(1f, WORK_MAX.toFloat() / max(b.width, b.height))
        return if (s >= 1f && b.config == Bitmap.Config.ARGB_8888) b
        else Bitmap.createScaledBitmap(b, (b.width * s).roundToInt(), (b.height * s).roundToInt(), true).copy(Bitmap.Config.ARGB_8888, false)
    }

    /** Background removal: Google's on-device subject segmentation first, then a colour flood-fill fallback. */
    suspend fun auto(photo: Bitmap, allowMlKit: Boolean = true): CutoutWork {
        if (allowMlKit) {
            val ml = runCatching { mlKit(photo) }.onFailure { Log.w(TAG, "ML Kit: ${it.message}") }.getOrNull()
            if (ml != null && coverage(ml) in 0.02f..0.97f) return CutoutWork(photo, ml, "ML Kit")
        }
        return withContext(Dispatchers.Default) { CutoutWork(photo, floodFill(photo), "colour fill") }
    }

    private suspend fun mlKit(photo: Bitmap): ByteArray? {
        val opts = SubjectSegmenterOptions.Builder().enableForegroundConfidenceMask().build()
        val seg = SubjectSegmentation.getClient(opts)
        return try {
            val res = withTimeoutOrNull(15_000) { seg.process(InputImage.fromBitmap(photo, 0)).await() } ?: return null
            val buf = res.foregroundConfidenceMask ?: return null
            buf.rewind()
            val n = photo.width * photo.height
            if (buf.remaining() < n) return null
            ByteArray(n) { (buf.get().coerceIn(0f, 1f) * 255f).roundToInt().toByte() }
        } finally { seg.close() }
    }

    private fun coverage(m: ByteArray): Float = m.count { (it.toInt() and 0xFF) > 127 }.toFloat() / m.size

    /**
     * Fallback for a garment laid on a fairly plain background: learn the background colours from the border,
     * flood in from the edges through anything that looks like background, keep the biggest remaining blob.
     */
    fun floodFill(photo: Bitmap): ByteArray {
        val s = min(1f, 380f / max(photo.width, photo.height))
        val sw = max(8, (photo.width * s).roundToInt()); val sh = max(8, (photo.height * s).roundToInt())
        val small = Bitmap.createScaledBitmap(photo, sw, sh, true)
        val px = IntArray(sw * sh); small.getPixels(px, 0, sw, 0, 0, sw, sh)
        val small01 = floodMask(px, sw, sh)
        // upscale with bilinear filtering into the full-size mask, then soften the edge a little
        val out = ByteArray(photo.width * photo.height)
        for (y in 0 until photo.height) {
            val fy = (y + 0.5f) * sh / photo.height - 0.5f
            val y0 = fy.toInt().coerceIn(0, sh - 1); val y1 = min(sh - 1, y0 + 1); val ty = (fy - y0).coerceIn(0f, 1f)
            for (x in 0 until photo.width) {
                val fx = (x + 0.5f) * sw / photo.width - 0.5f
                val x0 = fx.toInt().coerceIn(0, sw - 1); val x1 = min(sw - 1, x0 + 1); val tx = (fx - x0).coerceIn(0f, 1f)
                val a = small01[y0 * sw + x0] * (1 - tx) + small01[y0 * sw + x1] * tx
                val b = small01[y1 * sw + x0] * (1 - tx) + small01[y1 * sw + x1] * tx
                val v = a * (1 - ty) + b * ty
                val edge = ((v - 0.5f) * 3f + 0.5f).coerceIn(0f, 1f)
                out[y * photo.width + x] = (edge * 255).roundToInt().toByte()
            }
        }
        return out
    }

    /** Returns 0/1 floats, 1 = garment. Pure function over ARGB pixels (unit-testable logic). */
    fun floodMask(px: IntArray, w: Int, h: Int): FloatArray {
        fun r(c: Int) = (c shr 16) and 0xFF
        fun g(c: Int) = (c shr 8) and 0xFF
        fun b(c: Int) = c and 0xFF
        fun dist(c1: Int, c2: Int): Float {
            val dr = r(c1) - r(c2); val dg = g(c1) - g(c2); val db = b(c1) - b(c2)
            return sqrt((2 * dr * dr + 4 * dg * dg + 3 * db * db) / 9f)
        }
        // border samples
        val border = ArrayList<Int>()
        val band = max(2, min(w, h) / 40)
        for (y in 0 until h) for (x in 0 until w) if (x < band || y < band || x >= w - band || y >= h - band) border += px[y * w + x]
        // k-means, k = 3, on the border colours
        val k = 3
        val cent = IntArray(k) { border[(it * border.size / k + border.size / (2 * k)).coerceIn(0, border.size - 1)] }
        repeat(6) {
            val sr = LongArray(k); val sg = LongArray(k); val sb = LongArray(k); val n = IntArray(k)
            for (c in border) {
                var bi = 0; var bd = Float.MAX_VALUE
                for (i in 0 until k) { val d = dist(c, cent[i]); if (d < bd) { bd = d; bi = i } }
                sr[bi] += r(c).toLong(); sg[bi] += g(c).toLong(); sb[bi] += b(c).toLong(); n[bi]++
            }
            for (i in 0 until k) if (n[i] > 0) cent[i] = (0xFF shl 24) or ((sr[i] / n[i]).toInt() shl 16) or ((sg[i] / n[i]).toInt() shl 8) or (sb[i] / n[i]).toInt()
        }
        // keep clusters that cover a meaningful share of the border (the garment may touch an edge)
        val counts = IntArray(k)
        val devs = FloatArray(border.size)
        border.forEachIndexed { idx, c ->
            var bi = 0; var bd = Float.MAX_VALUE
            for (i in 0 until k) { val d = dist(c, cent[i]); if (d < bd) { bd = d; bi = i } }
            counts[bi]++; devs[idx] = bd
        }
        val bg = (0 until k).filter { counts[it] > border.size * 0.12f }.map { cent[it] }.ifEmpty { listOf(cent[counts.indices.maxBy { counts[it] }]) }
        devs.sort()
        val tol = (devs[(devs.size * 0.85f).toInt().coerceIn(0, devs.size - 1)] * 1.6f + 10f).coerceIn(16f, 60f)
        fun bgLike(c: Int) = bg.any { dist(c, it) < tol }

        val reached = BooleanArray(w * h)
        val queue = IntArray(w * h); var qh = 0; var qt = 0
        fun seed(i: Int) { if (!reached[i] && bgLike(px[i])) { reached[i] = true; queue[qt++] = i } }
        for (x in 0 until w) { seed(x); seed((h - 1) * w + x) }
        for (y in 0 until h) { seed(y * w); seed(y * w + w - 1) }
        while (qh < qt) {
            val i = queue[qh++]; val x = i % w; val y = i / w
            val c = px[i]
            fun visit(j: Int) {
                if (reached[j]) return
                val cj = px[j]
                if (bgLike(cj) || dist(cj, c) < tol * 0.35f) { reached[j] = true; queue[qt++] = j }
            }
            if (x > 0) visit(i - 1); if (x < w - 1) visit(i + 1); if (y > 0) visit(i - w); if (y < h - 1) visit(i + w)
        }
        // largest foreground component
        val label = IntArray(w * h) { -1 }
        var best = -1; var bestSize = 0; var cur = 0
        for (i in 0 until w * h) {
            if (reached[i] || label[i] >= 0) continue
            qh = 0; qt = 0; queue[qt++] = i; label[i] = cur; var size = 0
            while (qh < qt) {
                val j = queue[qh++]; size++
                val x = j % w; val y = j / w
                fun visit(n: Int) { if (!reached[n] && label[n] < 0) { label[n] = cur; queue[qt++] = n } }
                if (x > 0) visit(j - 1); if (x < w - 1) visit(j + 1); if (y > 0) visit(j - w); if (y < h - 1) visit(j + w)
            }
            if (size > bestSize) { bestSize = size; best = cur }
            cur++
        }
        val out = FloatArray(w * h) { if (label[it] == best && best >= 0) 1f else 0f }
        // one pass of smoothing (3x3 majority) to clean jaggies
        val sm = FloatArray(w * h)
        for (y in 0 until h) for (x in 0 until w) {
            var s = 0f; var n = 0
            for (dy in -1..1) for (dx in -1..1) { val xx = x + dx; val yy = y + dy; if (xx in 0 until w && yy in 0 until h) { s += out[yy * w + xx]; n++ } }
            sm[y * w + x] = s / n
        }
        return sm
    }

    /** Paints a soft round brush into the mask. */
    fun brush(work: CutoutWork, cx: Float, cy: Float, radius: Float, restore: Boolean) {
        val r = radius; val r2 = r * r
        val x0 = max(0, (cx - r).toInt()); val x1 = min(work.w - 1, (cx + r).toInt())
        val y0 = max(0, (cy - r).toInt()); val y1 = min(work.h - 1, (cy + r).toInt())
        for (y in y0..y1) for (x in x0..x1) {
            val d2 = (x - cx) * (x - cx) + (y - cy) * (y - cy)
            if (d2 > r2) continue
            val soft = (1f - sqrt(d2) / r).coerceIn(0f, 1f).let { min(1f, it * 2.5f) }
            val i = y * work.w + x
            val cur = work.mask[i].toInt() and 0xFF
            val v = if (restore) max(cur, (soft * 255).toInt()) else min(cur, ((1f - soft) * 255).toInt())
            work.mask[i] = v.toByte()
        }
    }

    /** Photo with the mask as alpha, for previews. */
    fun preview(work: CutoutWork, into: Bitmap? = null): Bitmap {
        val n = work.w * work.h
        val px = IntArray(n); work.photo.getPixels(px, 0, work.w, 0, 0, work.w, work.h)
        for (i in 0 until n) px[i] = (px[i] and 0x00FFFFFF) or ((work.mask[i].toInt() and 0xFF) shl 24)
        val out = into?.takeIf { it.width == work.w && it.height == work.h && it.isMutable } ?: Bitmap.createBitmap(work.w, work.h, Bitmap.Config.ARGB_8888)
        out.setPixels(px, 0, work.w, 0, 0, work.w, work.h)
        return out
    }

    /** Crops to the garment, shrinks for storage and encodes as WebP with transparency. */
    suspend fun finish(work: CutoutWork): FinishedCutout? = withContext(Dispatchers.Default) {
        val w = work.w; val h = work.h
        var minX = w; var minY = h; var maxX = -1; var maxY = -1
        for (y in 0 until h) for (x in 0 until w) if ((work.mask[y * w + x].toInt() and 0xFF) > 60) {
            if (x < minX) minX = x; if (x > maxX) maxX = x; if (y < minY) minY = y; if (y > maxY) maxY = y
        }
        if (maxX < 0 || maxX - minX < 10 || maxY - minY < 10) return@withContext null
        val pad = (max(maxX - minX, maxY - minY) * 0.02f).toInt()
        minX = max(0, minX - pad); minY = max(0, minY - pad); maxX = min(w - 1, maxX + pad); maxY = min(h - 1, maxY + pad)
        val full = preview(work)
        val crop = Bitmap.createBitmap(full, minX, minY, maxX - minX + 1, maxY - minY + 1)
        val s = min(1f, STORE_MAX.toFloat() / max(crop.width, crop.height))
        val out = if (s < 1f) Bitmap.createScaledBitmap(crop, (crop.width * s).roundToInt(), (crop.height * s).roundToInt(), true) else crop
        FinishedCutout(encode(out), out.width, out.height, out)
    }

    fun encode(b: Bitmap): ByteArray {
        val bos = ByteArrayOutputStream()
        @Suppress("DEPRECATION")
        val fmt = if (Build.VERSION.SDK_INT >= 30) Bitmap.CompressFormat.WEBP_LOSSY else Bitmap.CompressFormat.WEBP
        b.compress(fmt, 82, bos)
        return bos.toByteArray()
    }

    /** Shape analysis straight from a stored cut-out. */
    fun shapeOf(b: Bitmap): GarmentShape {
        val n = b.width * b.height
        val px = IntArray(n); b.getPixels(px, 0, b.width, 0, 0, b.width, b.height)
        return GarmentShape(b.width, b.height, BooleanArray(n) { (px[it] ushr 24) > 110 })
    }

    @Suppress("unused")
    private fun near(a: Int, b: Int, t: Int) = abs(a - b) <= t
}
