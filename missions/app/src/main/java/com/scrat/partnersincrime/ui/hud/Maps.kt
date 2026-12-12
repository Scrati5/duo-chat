package com.scrat.partnersincrime.ui.hud

import android.annotation.SuppressLint
import android.graphics.Canvas
import android.graphics.Paint
import android.graphics.drawable.BitmapDrawable
import android.location.Location
import android.view.MotionEvent
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.remember
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalLifecycleOwner
import androidx.compose.ui.viewinterop.AndroidView
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.LifecycleEventObserver
import com.scrat.partnersincrime.data.Mission
import com.scrat.partnersincrime.data.Presence
import com.scrat.partnersincrime.ui.MapStyle
import com.scrat.partnersincrime.ui.Waypoint
import org.osmdroid.util.GeoPoint
import org.osmdroid.views.CustomZoomButtonsController
import org.osmdroid.views.MapView
import org.osmdroid.views.overlay.Marker
import org.osmdroid.views.overlay.Overlay
import org.osmdroid.views.overlay.Polygon
import org.osmdroid.views.overlay.Polyline
import org.osmdroid.views.overlay.infowindow.MarkerInfoWindow

/** Draws the player as a white arrow with an accuracy halo. Only used on the north-up main map. */
class PlayerOverlay(private val density: Float) : Overlay() {
    var pos: GeoPoint? = null
    var heading = 0f
    var accuracy = 0f
    private val fill = Paint(Paint.ANTI_ALIAS_FLAG).apply { color = 0xFFFFFFFF.toInt() }
    private val edge = Paint(Paint.ANTI_ALIAS_FLAG).apply { color = 0xFF000000.toInt(); style = Paint.Style.STROKE; strokeWidth = 2.5f * density; strokeJoin = Paint.Join.ROUND }
    private val halo = Paint(Paint.ANTI_ALIAS_FLAG).apply { color = 0x334AA8FF }

    override fun draw(c: Canvas, map: MapView, shadow: Boolean) {
        if (shadow) return
        val p = pos ?: return
        val pt = map.projection.toPixels(p, null)
        if (accuracy > 0) c.drawCircle(pt.x.toFloat(), pt.y.toFloat(), map.projection.metersToPixels(accuracy), halo)
        c.save()
        c.rotate(heading, pt.x.toFloat(), pt.y.toFloat())
        val path = Blips.arrowPath(pt.x.toFloat(), pt.y.toFloat(), 13f * density)
        c.drawPath(path, edge); c.drawPath(path, fill)
        c.restore()
    }
}

private fun MapView.basics(style: MapStyle) {
    setTileSource(MapStyles.source(style))
    overlayManager.tilesOverlay.setColorFilter(MapStyles.filter(style))
    overlayManager.tilesOverlay.setLoadingBackgroundColor(0xFF0B0F14.toInt())
    overlayManager.tilesOverlay.setLoadingLineColor(0xFF151B22.toInt())
    isTilesScaledToDpi = true
    zoomController.setVisibility(CustomZoomButtonsController.Visibility.NEVER)
    minZoomLevel = 3.0; maxZoomLevel = 19.5
    isVerticalMapRepetitionEnabled = false
    setBackgroundColor(0xFF0B0F14.toInt())
}

@Composable
private fun MapLifecycle(map: MapView) {
    val owner = LocalLifecycleOwner.current
    DisposableEffect(owner, map) {
        val obs = LifecycleEventObserver { _, e ->
            when (e) {
                Lifecycle.Event.ON_RESUME -> map.onResume()
                Lifecycle.Event.ON_PAUSE -> map.onPause()
                else -> {}
            }
        }
        owner.lifecycle.addObserver(obs)
        onDispose { owner.lifecycle.removeObserver(obs); map.onDetach() }
    }
}

private fun routeLines(map: MapView, wp: Waypoint, widthDp: Float): List<Overlay> {
    val d = map.resources.displayMetrics.density
    val pts = wp.points.map { GeoPoint(it.first, it.second) }
    val under = Polyline(map).apply {
        setPoints(pts); outlinePaint.color = 0xFF2A0033.toInt(); outlinePaint.strokeWidth = (widthDp + 4) * d
        outlinePaint.strokeCap = Paint.Cap.ROUND; outlinePaint.strokeJoin = Paint.Join.ROUND
        setOnClickListener { _, _, _ -> false }
    }
    val top = Polyline(map).apply {
        setPoints(pts); outlinePaint.color = 0xFFE040FB.toInt(); outlinePaint.strokeWidth = widthDp * d
        outlinePaint.strokeCap = Paint.Cap.ROUND; outlinePaint.strokeJoin = Paint.Join.ROUND
        setOnClickListener { _, _, _ -> false }
    }
    return listOf(under, top)
}

@SuppressLint("ClickableViewAccessibility")
@Composable
fun MainMap(
    modifier: Modifier,
    style: MapStyle,
    location: Location?,
    heading: Float,
    missions: List<Mission>,
    myUid: String,
    partner: Presence?,
    waypoint: Waypoint?,
    follow: Boolean,
    onUserPan: () -> Unit,
    onMissionClick: (Mission) -> Unit,
    onMap: (MapView) -> Unit,
) {
    val ctx = LocalContext.current
    val density = ctx.resources.displayMetrics.density
    val map = remember {
        MapView(ctx).apply {
            basics(style)
            setMultiTouchControls(true)
            controller.setZoom(15.5)
            controller.setCenter(GeoPoint(43.6532, -79.3832))
        }
    }
    val player = remember { PlayerOverlay(density) }
    val centered = remember { object { var loc: Location? = null; var follow = false } }
    val dynamic = remember { mutableListOf<Overlay>() }
    MapLifecycle(map)

    LaunchedEffect(style) { map.basics(style); map.invalidate() }

    // Rebuild mission, partner and route overlays when they change.
    LaunchedEffect(missions, partner, waypoint, myUid) {
        map.overlays.removeAll(dynamic); dynamic.clear()
        waypoint?.let { dynamic += routeLines(map, it, 6f) }
        for (m in missions) {
            if (!m.isActive || !m.hasLocation) continue
            val gp = GeoPoint(m.lat!!, m.lng!!)
            val mine = m.assigneeUid == myUid
            dynamic += Polygon(map).apply {
                setPoints(Polygon.pointsAsCircle(gp, m.radiusM.toDouble()))
                fillPaint.color = ((m.rewardCategory.color.toInt() and 0x00FFFFFF) or 0x30000000)
                outlinePaint.color = ((m.rewardCategory.color.toInt() and 0x00FFFFFF) or 0x90000000.toInt())
                outlinePaint.strokeWidth = 2f * density
                setOnClickListener { _, _, _ -> false }
            }
            dynamic += Marker(map).apply {
                position = gp
                icon = BitmapDrawable(ctx.resources, Blips.mission(m.rewardCategory, (if (mine) 34 else 26) * density.toInt(), mine))
                setAnchor(Marker.ANCHOR_CENTER, Marker.ANCHOR_CENTER)
                title = m.title
                setInfoWindow(null as MarkerInfoWindow?)
                setOnMarkerClickListener { _, _ -> onMissionClick(m); true }
            }
        }
        partner?.let {
            dynamic += Marker(map).apply {
                position = GeoPoint(it.lat, it.lng)
                icon = BitmapDrawable(ctx.resources, Blips.partner(26 * density.toInt()))
                setAnchor(Marker.ANCHOR_CENTER, Marker.ANCHOR_CENTER)
                setInfoWindow(null as MarkerInfoWindow?)
                setOnMarkerClickListener { _, _ -> true }
            }
        }
        map.overlays.remove(player)
        map.overlays.addAll(dynamic)
        map.overlays.add(player)
        map.invalidate()
    }

    AndroidView(
        modifier = modifier,
        factory = {
            map.setOnTouchListener { _, ev -> if (ev.actionMasked == MotionEvent.ACTION_MOVE) onUserPan(); false }
            onMap(map)
            map
        },
        update = {
            location?.let { l ->
                player.pos = GeoPoint(l.latitude, l.longitude); player.accuracy = l.accuracy
            }
            player.heading = heading
            if (follow && location != null && (location !== centered.loc || !centered.follow)) {
                map.controller.animateTo(GeoPoint(location.latitude, location.longitude))
            }
            centered.loc = location; centered.follow = follow
            map.invalidate()
        },
    )
}

/** Heading-up minimap. Blips are drawn on top in Compose (see Radar). */
@Composable
fun RadarMap(modifier: Modifier, style: MapStyle, location: Location?, heading: Float, zoom: Double, waypoint: Waypoint?, onMap: (MapView) -> Unit) {
    val ctx = LocalContext.current
    val map = remember {
        MapView(ctx).apply {
            basics(style)
            setMultiTouchControls(false)
            isFlingEnabled = false
            controller.setZoom(zoom)
            controller.setCenter(GeoPoint(43.6532, -79.3832))
        }
    }
    val route = remember { mutableListOf<Overlay>() }
    MapLifecycle(map)
    LaunchedEffect(style) { map.basics(style); map.invalidate() }
    LaunchedEffect(waypoint) {
        map.overlays.removeAll(route); route.clear()
        waypoint?.let { route += routeLines(map, it, 4f) }
        map.overlays.addAll(route); map.invalidate()
    }
    AndroidView(
        modifier = modifier,
        factory = { map.setOnTouchListener { _, _ -> true }; onMap(map); map },
        update = {
            if (map.zoomLevelDouble != zoom) map.controller.setZoom(zoom)
            location?.let { map.controller.setCenter(GeoPoint(it.latitude, it.longitude)) }
            map.mapOrientation = -heading
            map.invalidate()
        },
    )
}
