package com.scrat.lprhud

import android.graphics.Bitmap
import android.graphics.RectF

/** A raw detection, box normalized 0..1 in the upright camera frame. */
data class Det(val box: RectF, val label: String, val score: Float)

enum class IdState { IDLE, PENDING, DONE, FAILED }

data class VehicleIdent(
    val make: String,
    val model: String,
    val generation: String,
    val years: String,
    val color: String,
    val bodyClass: String,
    val confidence: Float,
    val plate: String,
)

data class HostIdent(
    val paint: String,
    val body: String,
    val topMatch: String,
    val years: String,
    val confidence: Float,
)

class Track(val id: Int, box: RectF, var label: String, now: Long) {
    var box = RectF(box)
    var hits = 1
    var firstSeen = now
    var lastSeen = now
    var score = 0f
    var vx = 0f
    var vy = 0f
    var moving = false
    var movingVotes = 0f
    val colorVotes = HashMap<String, Float>()
    var color = ""
    val plateVotes = HashMap<String, Int>()
    var plate: String? = null
    var lastOcr = 0L
    var idState = IdState.IDLE
    var ident: VehicleIdent? = null
    var idError: String? = null
    var thumb: Bitmap? = null
    var thumbArea = 0f
    var thumbUpdates = 0
    var readTime = 0L
    // frames gathered for identification (sent together in one request)
    val idCrops = ArrayList<android.graphics.Bitmap>()
    var lastIdCropAt = 0L
    var idAttempts = 0
    var idArea = 0f

    val confirmed get() = hits >= 3

    fun bestColor(): String = colorVotes.maxByOrNull { it.value }?.key ?: ""

    fun addPlateRead(text: String) {
        val n = (plateVotes[text] ?: 0) + 1
        plateVotes[text] = n
        val best = plateVotes.maxByOrNull { it.value }
        if (best != null && best.value >= 2) plate = best.key
    }
}

/** A recent-read card shown in the bottom strip. */
data class RecentRead(
    val trackId: Int,
    val title: String,
    val sub: String,
    val time: String,
    val thumb: Bitmap?,
)

/** Snapshot of one track for drawing. */
data class TrackView(
    val id: Int,
    val box: RectF,
    val title: String,
    val rows: List<Pair<String, String>>,
    val moving: Boolean,
    val identified: Boolean,
)

data class SkyInfo(val anchorX: Float, val anchorY: Float, val brightness: Float)

data class HostView(
    val anchorX: Float,
    val anchorY: Float,
    val paint: String,
    val body: String,
    val topMatch: String,
    val years: String,
    val confidence: Float,
    val state: IdState,
    val elapsedMs: Long,
    val error: String?,
)

data class HudState(
    val frameW: Int,
    val frameH: Int,
    val frameNo: Long,
    val fps: Float,
    val tracks: List<TrackView>,
    val vehicles: Int,
    val moving: Int,
    val plates: Int,
    val identified: Int,
    val recent: List<RecentRead>,
    val host: HostView,
    val sky: SkyInfo?,
    val detectorName: String,
    val cloudEnabled: Boolean,
    val detectorError: String?,
    val idQuota: String,
)
