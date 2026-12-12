package com.scrat.partnersincrime.ui.hud

import android.content.ClipData
import android.content.ClipboardManager
import android.content.Context
import android.os.Build
import android.os.VibrationEffect
import android.os.Vibrator
import android.util.Log
import android.widget.Toast
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.safeDrawingPadding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.List
import androidx.compose.material.icons.filled.Add
import androidx.compose.material.icons.filled.Menu
import androidx.compose.material.icons.filled.MyLocation
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.DropdownMenu
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableDoubleStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.scrat.partnersincrime.data.Couple
import com.scrat.partnersincrime.data.CrewCode
import com.scrat.partnersincrime.data.LOVE_METER_MAX
import com.scrat.partnersincrime.data.Role
import com.scrat.partnersincrime.ui.shareCode
import com.scrat.partnersincrime.data.Mission
import com.scrat.partnersincrime.data.MissionStatus
import com.scrat.partnersincrime.location.Geo
import com.scrat.partnersincrime.ui.Banner
import com.scrat.partnersincrime.ui.BannerKind
import com.scrat.partnersincrime.ui.Hud
import com.scrat.partnersincrime.ui.MainViewModel
import com.scrat.partnersincrime.ui.MapStyle
import com.scrat.partnersincrime.ui.missions.Draft
import com.scrat.partnersincrime.ui.missions.HudPrimaryButton
import com.scrat.partnersincrime.ui.missions.HudSecondaryButton
import com.scrat.partnersincrime.ui.missions.JackpotDialog
import com.scrat.partnersincrime.ui.missions.MissionLog
import com.scrat.partnersincrime.ui.missions.MissionSheet
import com.scrat.partnersincrime.ui.missions.NewMissionDialog
import kotlinx.coroutines.delay
import org.osmdroid.views.MapView
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale

/** Test hook: which overlay the emulator self-test wants open. */
object HudTest { var screen: String? = null }

@Composable
fun HudScreen(vm: MainViewModel, couple: Couple) {
    val ctx = LocalContext.current
    val missions by vm.missions.collectAsState()
    val location by vm.location.collectAsState()
    val heading by vm.heading.collectAsState()
    val partner by vm.partnerPresence.collectAsState()
    val waypoint by vm.waypoint.collectAsState()
    val style by vm.mapStyle.collectAsState()
    val data by vm.data.collectAsState()
    val partnerSeen by vm.partnerSeen.collectAsState()
    val online by vm.online.collectAsState()
    val error by vm.error.collectAsState()
    val giver = couple.role == Role.GIVER
    var showJackpot by remember { mutableStateOf(false) }
    val me = couple.me.uid

    var follow by remember { mutableStateOf(true) }
    var mainMap by remember { mutableStateOf<MapView?>(null) }
    var selected by remember { mutableStateOf<String?>(null) }
    var showLog by remember { mutableStateOf(false) }
    var showNew by remember { mutableStateOf(false) }
    var picking by remember { mutableStateOf(false) }
    var draft by remember { mutableStateOf(Draft()) }
    var menu by remember { mutableStateOf(false) }
    var confirmUnpair by remember { mutableStateOf(false) }
    var radarZoom by remember { mutableDoubleStateOf(14.5) }
    var help by remember { mutableStateOf<String?>(null) }
    var banner by remember { mutableStateOf<Banner?>(null) }
    var bannerVisible by remember { mutableStateOf(false) }
    var clock by remember { mutableStateOf("") }
    val arrived = remember { mutableSetOf<String>() }

    LaunchedEffect(Unit) {
        help = when {
            vm.isDemo && giver -> "Demo mode: ${couple.partner.name} is pretend and finishes any mission you send in about 12 seconds."
            vm.isDemo -> "Demo mode: these missions are from a pretend partner. Tap a blip to read one."
            giver -> "Tap + to give ${couple.partner.name} a mission. Tap the love meter to set the big reward."
            else -> "Missions from ${couple.partner.name} show up as blips. Fill the love meter to earn the big reward."
        }
        when (HudTest.screen) {
            "log" -> showLog = true
            "new" -> { draft = Draft(title = "The Grocery Heist", reward = "Back massage (15 min)", love = 40); showNew = true }
            "banner" -> { delay(9000); vm.demoBanner(BannerKind.PASSED) }
            "jackpot" -> { delay(7000); showJackpot = true }
            "sheet" -> { delay(8000); selected = vm.missions.value.firstOrNull { it.isActive && it.hasLocation }?.id }
        }
        Log.i("PICTEST", "hud shown screen=${HudTest.screen}")
    }
    LaunchedEffect(help) { if (help != null) { delay(9000); help = null } }
    LaunchedEffect(Unit) {
        val f = SimpleDateFormat("HH:mm", Locale.getDefault())
        while (true) { clock = f.format(Date()); delay(5000) }
    }
    LaunchedEffect(Unit) {
        vm.banners.collect { b ->
            banner = b; bannerVisible = true
            vibrate(ctx, b.kind)
            Log.i("PICTEST", "banner ${b.kind} ${b.title}")
            delay(4200); bannerVisible = false; delay(500)
        }
    }

    val active = missions.filter { it.isActive }
    val forMe = active.filter { it.assigneeUid == me }
    val myActive = if (giver) active else forMe
    fun rate(uid: String): Float {
        val done = missions.count { it.assigneeUid == uid && (it.status == MissionStatus.DONE || it.status == MissionStatus.REDEEMED) }
        val open = missions.count { it.assigneeUid == uid && it.isActive }
        return if (done + open == 0) 0f else done.toFloat() / (done + open)
    }

    // Nearest mission of mine that I'm standing in.
    val here: Mission? = location?.let { l ->
        forMe.filter { it.hasLocation }.firstOrNull { Geo.distanceM(l.latitude, l.longitude, it.lat!!, it.lng!!) <= it.radiusM + l.accuracy.coerceAtMost(50f) }
    }
    LaunchedEffect(here?.id) {
        here?.let { if (arrived.add(it.id)) help = "You've arrived at ${it.title}. Finish the job, then tap Complete." }
    }

    Box(Modifier.fillMaxSize().background(Hud.Bg)) {
        MainMap(
            Modifier.fillMaxSize(), style, location, heading, missions, me, partner, waypoint, follow && !picking,
            onUserPan = { follow = false }, onMissionClick = { selected = it.id }, onMap = { mainMap = it },
        )

        // Subtle vignette for the game-screen feel.
        Canvas(Modifier.fillMaxSize()) {
            drawRect(
                androidx.compose.ui.graphics.Brush.radialGradient(
                    listOf(Color.Transparent, Color(0x99000000)), center = center, radius = size.maxDimension * 0.75f,
                ),
            )
        }

        if (picking) {
            Canvas(Modifier.align(Alignment.Center).size(64.dp)) {
                val c = center; val s = size.width / 2
                drawCircle(Color.Black, s * 0.45f, c, style = Stroke(5.dp.toPx()))
                drawCircle(Hud.Route, s * 0.45f, c, style = Stroke(3.dp.toPx()))
                drawLine(Hud.Route, Offset(c.x, 0f), Offset(c.x, size.height * 0.3f), 3.dp.toPx())
                drawLine(Hud.Route, Offset(c.x, size.height * 0.7f), Offset(c.x, size.height), 3.dp.toPx())
                drawLine(Hud.Route, Offset(0f, c.y), Offset(size.width * 0.3f, c.y), 3.dp.toPx())
                drawLine(Hud.Route, Offset(size.width * 0.7f, c.y), Offset(size.width, c.y), 3.dp.toPx())
            }
        }

        Box(Modifier.fillMaxSize().safeDrawingPadding().padding(12.dp)) {
            if (picking) {
                HelpBox("Move the map so the crosshair sits on the target spot.", Modifier.align(Alignment.TopStart))
                Column(Modifier.align(Alignment.BottomCenter).fillMaxWidth(), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    HudPrimaryButton("Drop pin here", Hud.Route) {
                        mainMap?.mapCenter?.let { draft = draft.copy(lat = it.latitude, lng = it.longitude) }
                        picking = false; showNew = true
                    }
                    HudSecondaryButton("Back") { picking = false; showNew = true }
                }
            } else {
                if (partnerSeen || vm.isDemo) HelpBox(help, Modifier.align(Alignment.TopStart))
                Box(Modifier.align(Alignment.TopEnd)) { TopRightStats(clock, data.meter, LOVE_METER_MAX, myActive.size) { showJackpot = true } }
                if (!partnerSeen && !vm.isDemo) {
                    WaitingPanel(couple.id, Modifier.align(Alignment.TopStart).padding(top = 4.dp)) { shareCode(ctx, couple.id) }
                } else if (!online && !vm.isDemo) {
                    Text("OFFLINE • changes will sync", style = Hud.label(10, Hud.Red), modifier = Modifier.align(Alignment.TopCenter))
                }

                Column(Modifier.align(Alignment.BottomStart)) {
                    Radar(150.dp, style, location, heading, radarZoom, missions, me, partner, waypoint) {
                        radarZoom = when (radarZoom) { 14.5 -> 13.0; 13.0 -> 16.0; else -> 14.5 }
                    }
                    LoveBar(150.dp, data.meter, LOVE_METER_MAX, data.pendingJackpots > 0) { showJackpot = true }
                }

                Column(Modifier.align(Alignment.BottomEnd), verticalArrangement = Arrangement.spacedBy(10.dp), horizontalAlignment = Alignment.End) {
                    Box {
                        HudButton(Icons.Filled.Menu, "Menu") { menu = true }
                        HudMenu(
                            menu, { menu = false }, style, vm.isDemo, giver,
                            onStyle = vm::setMapStyle,
                            onShareCode = { shareCode(ctx, couple.id) },
                            onJackpot = { showJackpot = true },
                            onLeave = { confirmUnpair = true },
                        )
                    }
                    HudButton(Icons.Filled.MyLocation, "Recenter", tint = if (follow) Hud.Blue else Color.White) {
                        follow = true
                        location?.let { mainMap?.controller?.animateTo(org.osmdroid.util.GeoPoint(it.latitude, it.longitude), 15.5, 600L) }
                    }
                    HudButton(Icons.AutoMirrored.Filled.List, "Mission log", badge = if (giver) missions.count { it.status == MissionStatus.DONE && it.cashInMs != null } else forMe.size) { showLog = true }
                    if (giver) HudButton(Icons.Filled.Add, "New mission", tint = Hud.Gold) { draft = Draft(); showNew = true }
                }

                here?.let { m ->
                    Row(
                        Modifier.align(Alignment.BottomCenter).padding(bottom = 230.dp)
                            .background(Color(0xE6000000), RoundedCornerShape(4.dp))
                            .clickable { vm.complete(m) }.padding(horizontal = 16.dp, vertical = 10.dp),
                        verticalAlignment = Alignment.CenterVertically,
                    ) {
                        Text("TAP", style = Hud.display(16, Color.Black), modifier = Modifier.background(Hud.Gold, RoundedCornerShape(3.dp)).padding(horizontal = 6.dp))
                        Spacer(Modifier.width(10.dp))
                        Text("Complete ${m.title}", color = Color.White, fontSize = 15.sp)
                    }
                }

                waypoint?.let { wp ->
                    val m = missions.firstOrNull { it.id == wp.missionId }
                    val d = m?.let { vm.distanceTo(it) }
                    if (m != null && d != null) {
                        Text(
                            "${m.title.uppercase()}  ${Geo.formatDistance(d)}", style = Hud.display(16, Hud.Route),
                            modifier = Modifier.align(Alignment.TopCenter).padding(top = 120.dp)
                                .background(Color(0xCC000000), RoundedCornerShape(3.dp)).padding(horizontal = 10.dp, vertical = 4.dp),
                        )
                    }
                }
            }
        }

        BannerView(banner, bannerVisible)
    }

    selected?.let { id ->
        val m = missions.firstOrNull { it.id == id }
        if (m != null) MissionSheet(
            m, couple, vm.distanceTo(m), vm.canComplete(m), waypoint?.missionId == m.id,
            onDismiss = { selected = null },
            onWaypoint = {
                if (waypoint?.missionId == m.id) vm.setWaypoint(null) else {
                    vm.setWaypoint(m); follow = false
                    mainMap?.controller?.animateTo(org.osmdroid.util.GeoPoint(m.lat!!, m.lng!!))
                }
                selected = null
            },
            onComplete = { vm.complete(m); selected = null },
            onCancel = { vm.cancel(m); selected = null },
            onCashIn = { vm.cashIn(m); selected = null },
            onRedeem = { vm.redeem(m); selected = null },
        )
    }

    if (showLog) MissionLog(missions, couple, vm::distanceTo, onOpen = { selected = it.id; showLog = false }, onNew = if (giver) ({ showLog = false; draft = Draft(); showNew = true }) else null, onClose = { showLog = false })

    if (showJackpot) JackpotDialog(
        data, couple, onDismiss = { showJackpot = false },
        onSetReward = vm::setJackpotReward, onClaim = vm::claimJackpot, onDeliver = vm::deliverJackpot,
    )

    if (showNew) NewMissionDialog(
        draft, couple.partner.name, onDraft = { draft = it },
        onPickOnMap = { showNew = false; picking = true; follow = false },
        onUseMyLocation = { location?.let { draft = draft.copy(lat = it.latitude, lng = it.longitude) } },
        onSubmit = {
            vm.createMission(draft.toNew()) { help = "Mission sent to ${couple.partner.name}." }
            showNew = false
        },
        onDismiss = { showNew = false },
    )

    if (confirmUnpair) AlertDialog(
        onDismissRequest = { confirmUnpair = false },
        title = { Text(if (vm.isDemo) "Exit the demo?" else "Leave this crew?") },
        text = { Text(if (vm.isDemo) "Back to the start screen." else "This phone forgets the crew and its missions. Rejoin later with the same code to get them back from ${couple.partner.name}'s phone.") },
        confirmButton = { TextButton({ confirmUnpair = false; vm.leave() }) { Text(if (vm.isDemo) "Exit" else "Leave") } },
        dismissButton = { TextButton({ confirmUnpair = false }) { Text("Cancel") } },
    )

    error?.let { e ->
        AlertDialog(
            onDismissRequest = vm::clearError,
            title = { Text("Something went wrong") },
            text = { Text(e) },
            confirmButton = { TextButton(vm::clearError) { Text("OK") } },
        )
    }
}

@Composable
private fun HudMenu(
    open: Boolean, onClose: () -> Unit, style: MapStyle, demo: Boolean, giver: Boolean,
    onStyle: (MapStyle) -> Unit, onShareCode: () -> Unit, onJackpot: () -> Unit, onLeave: () -> Unit,
) {
    DropdownMenu(open, onClose) {
        Text("MAP STYLE", style = Hud.label(11), modifier = Modifier.padding(horizontal = 16.dp, vertical = 6.dp))
        MapStyle.entries.forEach { s ->
            DropdownMenuItem({ Text((if (s == style) "\u25CF " else "\u25CB ") + s.label) }, { onStyle(s); onClose() })
        }
        HorizontalDivider()
        DropdownMenuItem({ Text(if (giver) "Love meter & big reward" else "Love meter") }, { onJackpot(); onClose() })
        if (!demo) DropdownMenuItem({ Text("Share crew code") }, { onShareCode(); onClose() })
        DropdownMenuItem({ Text(if (demo) "Exit demo" else "Leave crew") }, { onLeave(); onClose() })
    }
}

@Composable
private fun WaitingPanel(code: String, modifier: Modifier, onShare: () -> Unit) {
    Column(
        modifier.background(Color(0xE6000000), RoundedCornerShape(4.dp)).padding(12.dp),
    ) {
        Text("WAITING FOR YOUR PARTNER", style = Hud.label(11, Hud.Gold))
        Text(CrewCode.pretty(code), style = Hud.display(22, Color.White), modifier = Modifier.padding(vertical = 4.dp))
        Text("They pick their side, tap Join crew\nand type this code.", color = Hud.Dim, fontSize = 12.sp)
        Text("SEND CODE", style = Hud.display(15, Color.Black), modifier = Modifier.padding(top = 8.dp).background(Hud.Gold, RoundedCornerShape(3.dp)).clickable(onClick = onShare).padding(horizontal = 10.dp, vertical = 4.dp))
    }
}

private fun copy(ctx: Context, label: String, text: String) {
    (ctx.getSystemService(Context.CLIPBOARD_SERVICE) as ClipboardManager).setPrimaryClip(ClipData.newPlainText(label, text))
    Toast.makeText(ctx, "$label copied", Toast.LENGTH_SHORT).show()
}

private fun vibrate(ctx: Context, kind: BannerKind) {
    val v = ctx.getSystemService(Vibrator::class.java) ?: return
    val pattern = when (kind) {
        BannerKind.PASSED, BannerKind.PARTNER_DONE -> longArrayOf(0, 60, 80, 60, 80, 160)
        else -> longArrayOf(0, 80)
    }
    if (Build.VERSION.SDK_INT >= 26) v.vibrate(VibrationEffect.createWaveform(pattern, -1))
}
