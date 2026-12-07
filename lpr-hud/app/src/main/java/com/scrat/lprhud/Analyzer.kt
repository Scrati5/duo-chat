package com.scrat.lprhud

import android.content.Context
import android.graphics.Bitmap
import android.graphics.Color
import android.graphics.Matrix
import android.graphics.RectF
import android.os.SystemClock
import android.util.Log
import androidx.camera.core.ImageAnalysis
import androidx.camera.core.ImageProxy
import com.google.mediapipe.framework.image.BitmapImageBuilder
import com.google.mediapipe.tasks.core.BaseOptions
import com.google.mediapipe.tasks.core.Delegate
import com.google.mediapipe.tasks.vision.core.RunningMode
import com.google.mediapipe.tasks.vision.objectdetector.ObjectDetector
import com.google.mlkit.vision.common.InputImage
import com.google.mlkit.vision.text.TextRecognition
import com.google.mlkit.vision.text.latin.TextRecognizerOptions
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale
import java.util.concurrent.atomic.AtomicBoolean
import kotlin.math.max
import kotlin.math.min

class Analyzer(
    private val ctx: Context,
    private val prefs: Prefs,
    private val env: EnvMonitor,
    private val identifier: VehicleIdentifier,
    private val onState: (HudState) -> Unit,
) : ImageAnalysis.Analyzer {

    private var detector: ObjectDetector? = null
    var detectorName = "INIT"; private set
    private val tracker = Tracker()
    private val ocr = TextRecognition.getClient(TextRecognizerOptions.DEFAULT_OPTIONS)
    private val ocrBusy = AtomicBoolean(false)
    private val lock = Any()

    private var frameNo = 0L
    private var fps = 0f
    private var lastFrameAt = 0L
    private val recent = ArrayList<RecentRead>()
    private val timeFmt = SimpleDateFormat("HH:mm:ss", Locale.US)

    // host vehicle (the car you're sitting in)
    @Volatile var hostX = prefs.hostAnchor(false).first
    @Volatile var hostY = prefs.hostAnchor(false).second
    @Volatile private var landscape: Boolean? = null
    private val hostColorVotes = HashMap<String, Float>()
    private var hostConsistency = 0f
    @Volatile private var hostIdent: HostIdent? = null
    @Volatile private var hostState = IdState.IDLE
    @Volatile private var hostError: String? = null
    private var hostIdStartedAt = SystemClock.elapsedRealtime()
    private var hostIdDoneAt = 0L
    @Volatile private var hostRequested = false

    private var sky: SkyInfo? = null
    @Volatile var latestFrame: Bitmap? = null; private set

    @Volatile var detectorError: String? = null; private set
    private var onGpu = false
    private var gpuOkFrames = 0

    fun init() {
        detector?.close()
        detector = null
        val order = if (prefs.accurateDetector) listOf("efficientdet_lite2.tflite" to "EDET-L2", "efficientdet_lite0.tflite" to "EDET-L0")
        else listOf("efficientdet_lite0.tflite" to "EDET-L0", "efficientdet_lite2.tflite" to "EDET-L2")
        var lastErr: Throwable? = null
        // If the process died while the GPU detector was on trial last time, it's a native GPU crash: stay on CPU.
        if (prefs.gpuState == "trial") prefs.gpuState = "bad"
        val delegates = if (prefs.useGpu && prefs.gpuState != "bad") listOf(Delegate.GPU, Delegate.CPU) else listOf(Delegate.CPU)
        gpuOkFrames = 0
        for ((model, tag) in order) for (delegate in delegates) {
            try {
                val base = BaseOptions.builder().setModelAssetPath(model).setDelegate(delegate).build()
                val opts = ObjectDetector.ObjectDetectorOptions.builder()
                    .setBaseOptions(base)
                    .setRunningMode(RunningMode.IMAGE)
                    .setMaxResults(25)
                    .setScoreThreshold(0.32f)
                    .setCategoryAllowlist(listOf("car", "truck", "bus", "motorcycle"))
                    .build()
                detector = ObjectDetector.createFromOptions(ctx, opts)
                detectorName = "$tag/${delegate.name}"
                onGpu = delegate == Delegate.GPU
                if (onGpu && prefs.gpuState != "ok") prefs.gpuState = "trial"
                detectorError = null
                return
            } catch (e: Throwable) {
                lastErr = e
                Log.w(TAG, "detector init failed: $model on $delegate", e)
            }
        }
        detectorName = "DET FAIL"
        detectorError = (lastErr?.let { "${it.javaClass.simpleName}: ${it.message}" } ?: "unknown").take(160)
    }

    /** Used by the CI emulator self-test: load the detector and run one detection. */
    fun selfTest(): String {
        init()
        val d = detector ?: return "FAIL init: $detectorError"
        return try {
            val bmp = Bitmap.createBitmap(640, 480, Bitmap.Config.ARGB_8888)
            bmp.eraseColor(Color.GRAY)
            val n = d.detect(BitmapImageBuilder(bmp).build()).detections().size
            val plate = PlateText.normalize("ABC 1234")
            "OK detector=$detectorName detections=$n plate=$plate"
        } catch (e: Throwable) {
            "FAIL detect: ${e.javaClass.simpleName}: ${e.message}"
        }
    }

    fun resetHostId() {
        hostRequested = false
        hostIdent = null
        hostState = IdState.IDLE
        hostError = null
        hostColorVotes.clear()
        hostIdStartedAt = SystemClock.elapsedRealtime()
    }

    fun setHostAnchor(x: Float, y: Float) {
        hostX = x.coerceIn(0.05f, 0.95f); hostY = y.coerceIn(0.05f, 0.98f)
        prefs.setHostAnchor(landscape == true, hostX, hostY)
        resetHostId()
    }

    override fun analyze(image: ImageProxy) {
        try {
            val raw = image.toBitmap()
            val rot = image.imageInfo.rotationDegrees
            val bmp = if (rot != 0) {
                val m = Matrix().apply { postRotate(rot.toFloat()) }
                Bitmap.createBitmap(raw, 0, 0, raw.width, raw.height, m, true)
            } else raw
            process(bmp)
        } catch (e: Throwable) {
            Log.e(TAG, "analyze", e)
        } finally {
            image.close()
        }
    }

    private fun process(bmp: Bitmap) {
        val now = SystemClock.elapsedRealtime()
        frameNo++
        if (lastFrameAt > 0) {
            val inst = 1000f / max(1L, now - lastFrameAt)
            fps = if (fps == 0f) inst else fps * 0.9f + inst * 0.1f
        }
        lastFrameAt = now
        latestFrame = bmp
        val w = bmp.width.toFloat(); val h = bmp.height.toFloat()
        // Phone rotated: old boxes are in the other frame shape, so drop live tracks (recent reads and the
        // host ID stay) and switch to that orientation's HOST anchor.
        val land = bmp.width > bmp.height
        if (land != landscape) {
            if (landscape != null) synchronized(lock) { tracker.tracks.clear() }
            landscape = land
            val (ax, ay) = prefs.hostAnchor(land)
            hostX = ax; hostY = ay
            hostColorVotes.clear()
        }

        val dets = ArrayList<Det>()
        detector?.let { d ->
            val res = try {
                d.detect(BitmapImageBuilder(bmp).build())
            } catch (e: Throwable) {
                // GPU path threw: mark it bad and rebuild on CPU.
                if (onGpu) { prefs.gpuState = "bad"; init() }
                throw e
            }
            if (onGpu && prefs.gpuState == "trial" && ++gpuOkFrames >= 30) prefs.gpuState = "ok"
            for (det in res.detections()) {
                val cat = det.categories().firstOrNull() ?: continue
                val bb = det.boundingBox()
                val box = RectF(
                    (bb.left / w).coerceIn(0f, 1f), (bb.top / h).coerceIn(0f, 1f),
                    (bb.right / w).coerceIn(0f, 1f), (bb.bottom / h).coerceIn(0f, 1f),
                )
                if (box.width() < 0.025f || box.height() < 0.02f) continue
                // Our own hood: huge box hugging the bottom, or one that covers the host anchor.
                if (box.bottom > 0.93f && box.width() > 0.5f) continue
                if (box.contains(hostX, hostY) && box.width() > 0.4f) continue
                dets.add(Det(box, cat.categoryName(), cat.score()))
            }
        }

        val snapshot: HudState
        synchronized(lock) {
            val live = tracker.update(dets, now, env.speedMps())

            for (t in live) {
                // paint color: center band of the box (skips glass up top, wheels/shadow at the bottom)
                if (frameNo % 4 == (t.id % 4).toLong()) {
                    val b = t.box
                    val region = RectF(
                        b.left + b.width() * 0.22f, b.top + b.height() * 0.42f,
                        b.right - b.width() * 0.22f, b.top + b.height() * 0.70f,
                    )
                    ColorNamer.sample(bmp, region)?.let { r ->
                        for (k in t.colorVotes.keys.toList()) t.colorVotes[k] = t.colorVotes[k]!! * 0.92f
                        t.colorVotes[r.name] = (t.colorVotes[r.name] ?: 0f) + 0.4f + r.consistency
                        t.color = t.bestColor()
                    }
                }
                updateThumb(t, bmp)
                collectIdCrop(t, bmp, now)
            }

            pickOcrTarget(live, now)?.let { runOcr(it, bmp, now) }
            if (prefs.autoId) pickIdTarget(live)?.let { requestId(it, bmp) }

            if (frameNo % 10 == 0L) {
                sampleHost(bmp)
                sky = findSky(bmp)
            }
            if (!hostRequested && identifier.canSubmit() && SystemClock.elapsedRealtime() - hostIdStartedAt > 1500) {
                requestHostId(bmp)
            }

            snapshot = buildState(bmp, live, now)
        }
        onState(snapshot)
    }

    private fun updateThumb(t: Track, bmp: Bitmap) {
        if (!t.confirmed) return
        val area = t.box.width() * t.box.height()
        if (area < 0.012f) return
        if (t.thumb != null && (area < t.thumbArea * 1.35f || t.thumbUpdates >= 4)) return
        val c = crop(bmp, t.box, 0.06f, 360) ?: return
        t.thumb = c; t.thumbArea = area; t.thumbUpdates++
        if (t.readTime == 0L) t.readTime = System.currentTimeMillis()
        upsertRecent(t)
    }

    private fun upsertRecent(t: Track) {
        val title = t.ident?.takeIf { it.make != "UNKNOWN" }?.let { "${it.make} ${it.model}".uppercase() }
            ?: "VEH %03d // ${prettyLabel(t.label)}".format(t.id)
        val color = (t.ident?.color?.uppercase()?.ifBlank { null } ?: t.color.ifBlank { "--" })
        val year = t.ident?.years?.uppercase()?.ifBlank { null }?.let { "$it // " } ?: ""
        val sub = "$year$color // ${if (t.moving) "MOVING" else "PARKED"}" + (t.plate?.let { " // $it" } ?: "")
        val time = "${timeFmt.format(Date(t.readTime))} // VEH %03d".format(t.id)
        val idx = recent.indexOfFirst { it.trackId == t.id }
        val rr = RecentRead(t.id, title, sub, time, t.thumb)
        if (idx >= 0) recent[idx] = rr else {
            recent.add(0, rr)
            while (recent.size > 8) recent.removeAt(recent.size - 1)
        }
    }

    private fun pickOcrTarget(live: List<Track>, now: Long): Track? {
        if (ocrBusy.get()) return null
        return live.filter { it.confirmed && it.box.height() > 0.10f && now - it.lastOcr > 600 }
            .maxByOrNull { (now - it.lastOcr).coerceAtMost(5000) * it.box.width() }
    }

    private fun runOcr(t: Track, bmp: Bitmap, now: Long) {
        // Plates sit in the lower part of the car: crop the bottom 60% of the box, upscale small crops.
        val b = t.box
        val region = RectF(b.left, b.top + b.height() * 0.4f, b.right, b.bottom)
        val c = crop(bmp, region, 0.02f, 1280, minLong = 640) ?: return
        t.lastOcr = now
        ocrBusy.set(true)
        ocr.process(InputImage.fromBitmap(c, 0))
            .addOnSuccessListener { text ->
                val hits = ArrayList<String>()
                for (block in text.textBlocks) for (line in block.lines) {
                    PlateText.normalize(line.text)?.let { hits.add(it) }
                    // Some plates split into two elements ("ABC 1234"): try the whole line too.
                }
                if (hits.isNotEmpty()) synchronized(lock) {
                    hits.forEach { t.addPlateRead(it) }
                    upsertRecent(t)
                }
            }
            .addOnCompleteListener { ocrBusy.set(false) }
    }

    /** Big enough and the detector is sure it's a vehicle: worth spending an ID call on. */
    private fun idWorthy(t: Track): Boolean =
        t.confirmed && t.score >= MIN_ID_SCORE && (t.box.width() > 0.20f || t.box.height() > 0.17f) &&
            t.box.left > 0.01f && t.box.right < 0.99f // not cut off at the frame edge

    /** Keep up to 3 sharp-ish frames of each candidate, spaced out so they differ. */
    private fun collectIdCrop(t: Track, bmp: Bitmap, now: Long) {
        if (!prefs.autoId || !identifier.enabled) return
        // A low-confidence answer gets one more try once the car is much closer.
        if (t.idState == IdState.DONE && (t.ident?.confidence ?: 1f) < 0.5f && t.idAttempts < 2 &&
            t.box.width() * t.box.height() > t.idArea * 2f
        ) {
            t.idState = IdState.IDLE
            t.idCrops.clear()
        }
        if (t.idState != IdState.IDLE || !idWorthy(t)) return
        if (t.idCrops.size >= 3 || now - t.lastIdCropAt < 350) return
        val c = crop(bmp, t.box, 0.15f, 1024) ?: return
        t.idCrops.add(c)
        t.lastIdCropAt = now
    }

    private fun pickIdTarget(live: List<Track>): Track? {
        if (!identifier.canSubmit()) return null
        return live.filter { it.idState == IdState.IDLE && it.idCrops.size >= 3 && idWorthy(it) }
            .maxByOrNull { it.box.width() * it.box.height() }
    }

    private fun requestId(t: Track, bmp: Bitmap) {
        val crops = t.idCrops.toList()
        t.idCrops.clear()
        t.idState = IdState.PENDING
        t.idAttempts++
        t.idArea = t.box.width() * t.box.height()
        val previous = t.ident
        identifier.identifyVehicle(crops) { identNew, err ->
            // keep the more confident of the old and new answers
            val ident = if (identNew != null && previous != null && previous.confidence > identNew.confidence) previous else identNew
            synchronized(lock) {
                if (ident != null) {
                    t.ident = ident
                    t.idState = IdState.DONE
                    if (ident.plate.isNotBlank()) PlateText.normalize(ident.plate)?.let { p ->
                        t.plateVotes[p] = (t.plateVotes[p] ?: 0) + 2
                        t.plate = t.plateVotes.maxByOrNull { it.value }?.key
                    }
                } else {
                    t.idError = err
                    // transient errors: allow a retry later
                    t.idState = if (err == "RATE LIMITED" || err == "API OVERLOADED" || err == "FREE LIMIT, WAIT" || err == "DAILY LIMIT" || err == "SWITCHING TO LITE" || err?.startsWith("API 5") == true) IdState.IDLE else IdState.FAILED
                }
                upsertRecent(t)
            }
        }
    }

    private fun requestHostId(bmp: Bitmap) {
        // Lower part of the frame around the hood anchor, full width.
        val top = (hostY - 0.45f).coerceIn(0f, 0.6f)
        val c = crop(bmp, RectF(0f, top, 1f, 1f), 0f, 1024) ?: return
        hostRequested = true
        hostState = IdState.PENDING
        hostIdStartedAt = SystemClock.elapsedRealtime()
        identifier.identifyHost(c) { ident, err ->
            hostIdent = ident
            hostError = err
            hostState = if (ident != null) IdState.DONE else IdState.FAILED
            hostIdDoneAt = SystemClock.elapsedRealtime()
            // transient (rate limit / overload): try again once the identifier is free
            if (ident == null && err != null && (err.contains("LIMIT") || err.contains("OVERLOADED") || err.startsWith("API 5"))) hostRequested = false
        }
    }

    private fun sampleHost(bmp: Bitmap) {
        val r = 0.06f
        val region = RectF(hostX - r, hostY - r * 0.6f, hostX + r, hostY + r * 0.6f)
        ColorNamer.sample(bmp, region)?.let { res ->
            for (k in hostColorVotes.keys.toList()) hostColorVotes[k] = hostColorVotes[k]!! * 0.9f
            hostColorVotes[res.name] = (hostColorVotes[res.name] ?: 0f) + 1f
            val total = hostColorVotes.values.sum()
            val best = hostColorVotes.values.maxOrNull() ?: 0f
            hostConsistency = if (total > 0) best / total else 0f
        }
    }

    /** Finds the brightest low-texture patch in the upper third: that's sky, probably. */
    private fun findSky(bmp: Bitmap): SkyInfo? {
        val cols = 6; val rows = 3
        var bestV = 0f; var bx = 0; var by = 0
        val hsv = FloatArray(3)
        for (gy in 0 until rows) for (gx in 0 until cols) {
            var vSum = 0f; var n = 0
            val x0 = gx * bmp.width / cols; val y0 = gy * (bmp.height / 3) / rows
            val cw = bmp.width / cols; val ch = (bmp.height / 3) / rows
            var y = y0 + 2
            while (y < y0 + ch) {
                var x = x0 + 2
                while (x < x0 + cw) {
                    Color.colorToHSV(bmp.getPixel(x, y), hsv)
                    // sky: bright, and either gray or blue
                    if (hsv[1] < 0.25f || (hsv[0] in 190f..240f)) vSum += hsv[2]
                    n++
                    x += max(1, cw / 8)
                }
                y += max(1, ch / 6)
            }
            val v = if (n > 0) vSum / n else 0f
            if (v > bestV) { bestV = v; bx = gx; by = gy }
        }
        if (bestV < 0.45f) return null
        return SkyInfo((bx + 0.5f) / cols, ((by + 0.5f) / rows) / 3f, bestV)
    }

    private fun buildState(bmp: Bitmap, live: List<Track>, now: Long): HudState {
        val views = ArrayList<TrackView>()
        for (t in live) {
            if (!t.confirmed) continue
            val id = t.ident
            val known = id != null && id.make.isNotBlank() && id.make != "UNKNOWN"
            val title = if (known) "VEH %03d // %s %s".format(t.id, id!!.make.uppercase(), id.model.uppercase())
            else "VEH %03d // %s".format(t.id, prettyLabel(t.label))
            val rows = ArrayList<Pair<String, String>>()
            if (known) {
                if (id!!.generation.isNotBlank()) rows.add("GEN" to id.generation.uppercase())
            }
            rows.add(
                "YEAR" to when {
                    known && id!!.years.isNotBlank() -> id.years.uppercase()
                    t.idState == IdState.PENDING -> "PENDING"
                    else -> "--"
                }
            )
            rows.add("COLOR" to ((if (known) id!!.color.uppercase().ifBlank { null } else null) ?: t.color.ifBlank { "SAMPLING" }))
            rows.add("CLASS" to (if (known && id!!.bodyClass.isNotBlank()) id.bodyClass.uppercase() else fallbackClass(t)))
            rows.add("STATUS" to if (t.moving) "MOVING" else "PARKED")
            rows.add("PLATE" to (t.plate ?: if (t.plateVotes.isNotEmpty()) "READING…" else "--"))
            rows.add(
                "ID" to when {
                    known -> confWord(id!!.confidence)
                    t.idState == IdState.PENDING -> "PENDING"
                    t.idCrops.isNotEmpty() -> "SAMPLING ${t.idCrops.size}/3"
                    t.idState == IdState.FAILED -> t.idError ?: "FAILED"
                    !identifier.enabled -> "DET %.2f".format(t.score)
                    t.score < MIN_ID_SCORE -> "LOW DET %.2f".format(t.score)
                    else -> "QUEUED"
                }
            )
            views.add(TrackView(t.id, RectF(t.box), title, rows, t.moving, known))
        }
        val hostColor = hostColorVotes.maxByOrNull { it.value }?.key ?: "--"
        val hi = hostIdent
        val host = HostView(
            anchorX = hostX, anchorY = hostY,
            paint = hi?.paint?.uppercase()?.ifBlank { null } ?: hostColor,
            body = hi?.body?.uppercase()?.ifBlank { null } ?: "--",
            years = hi?.years?.uppercase()?.ifBlank { null } ?: "--",
            topMatch = hi?.topMatch?.uppercase()?.ifBlank { null } ?: if (identifier.enabled) "--" else "NO API KEY (CFG)",
            confidence = hi?.confidence ?: (hostConsistency * 0.3f),
            state = hostState,
            elapsedMs = (if (hostState == IdState.PENDING || hostState == IdState.IDLE) SystemClock.elapsedRealtime() else hostIdDoneAt) - hostIdStartedAt,
            error = hostError,
        )
        val all = tracker.tracks.filter { it.confirmed }
        return HudState(
            frameW = bmp.width, frameH = bmp.height, frameNo = frameNo, fps = fps,
            tracks = views,
            vehicles = live.count { it.confirmed },
            moving = live.count { it.confirmed && it.moving },
            plates = all.count { it.plate != null } + platesSeenGone,
            identified = all.count { it.idState == IdState.DONE } + idsGone,
            recent = recent.toList(),
            host = host,
            sky = sky,
            detectorName = detectorName,
            cloudEnabled = identifier.enabled,
            detectorError = detectorError,
            idQuota = if (identifier.enabled) identifier.quotaLabel() else "NO KEY",
        ).also { countGone(now) }
    }

    // Keep session totals for plates / IDs after tracks drop out of view.
    private var platesSeenGone = 0
    private var idsGone = 0
    private val counted = HashSet<Int>()
    private fun countGone(now: Long) {
        val liveIds = tracker.tracks.map { it.id }.toSet()
        for (r in recent) {
            if (r.trackId !in liveIds && counted.add(r.trackId)) {
                if (r.sub.count { it == '/' } >= 4) platesSeenGone++
                if (!r.title.startsWith("VEH ")) idsGone++
            }
        }
    }

    private fun fallbackClass(t: Track): String = when (t.label) {
        "truck" -> "TRUCK / PICKUP"
        "bus" -> "BUS"
        "motorcycle" -> "MOTORCYCLE"
        else -> "PASSENGER CAR"
    }

    private fun prettyLabel(l: String) = when (l) {
        "car" -> "CAR"; "truck" -> "TRUCK"; "bus" -> "BUS"; "motorcycle" -> "MOTORCYCLE"; else -> l.uppercase()
    }

    private fun confWord(c: Float) = when {
        c >= 0.8f -> "HIGH"
        c >= 0.5f -> "MEDIUM"
        else -> "LOW"
    }

    private fun crop(bmp: Bitmap, box: RectF, pad: Float, maxLong: Int, minLong: Int = 0): Bitmap? {
        val l = ((box.left - box.width() * pad).coerceIn(0f, 1f) * bmp.width).toInt()
        val t = ((box.top - box.height() * pad).coerceIn(0f, 1f) * bmp.height).toInt()
        val r = ((box.right + box.width() * pad).coerceIn(0f, 1f) * bmp.width).toInt()
        val b = ((box.bottom + box.height() * pad).coerceIn(0f, 1f) * bmp.height).toInt()
        val cw = r - l; val ch = b - t
        if (cw < 8 || ch < 8) return null
        val c = Bitmap.createBitmap(bmp, l, t, cw, ch)
        val long = max(cw, ch)
        val scale = when {
            long > maxLong -> maxLong.toFloat() / long
            minLong > 0 && long < minLong -> min(3f, minLong.toFloat() / long)
            else -> 1f
        }
        return if (scale == 1f) c else Bitmap.createScaledBitmap(c, (cw * scale).toInt().coerceAtLeast(1), (ch * scale).toInt().coerceAtLeast(1), true)
    }

    fun close() {
        detector?.close()
        ocr.close()
    }

    companion object {
        private const val TAG = "LprAnalyzer"
        /** Detector score (smoothed) a track must hold before it's sent for make/model ID. */
        const val MIN_ID_SCORE = 0.60f
    }
}
