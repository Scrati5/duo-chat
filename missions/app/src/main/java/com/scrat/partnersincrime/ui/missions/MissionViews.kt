package com.scrat.partnersincrime.ui.missions

import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ArrowBack
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.ModalBottomSheet
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Tab
import androidx.compose.material3.TabRow
import androidx.compose.material3.TabRowDefaults
import androidx.compose.material3.TabRowDefaults.tabIndicatorOffset
import androidx.compose.material3.Text
import androidx.compose.material3.rememberModalBottomSheetState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.compose.ui.window.Dialog
import androidx.compose.ui.window.DialogProperties
import com.scrat.partnersincrime.data.Couple
import com.scrat.partnersincrime.data.Mission
import com.scrat.partnersincrime.data.MissionStatus
import com.scrat.partnersincrime.location.Geo
import com.scrat.partnersincrime.ui.Hud
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale

fun Color(l: Long) = androidx.compose.ui.graphics.Color(l)

private fun fmtDate(ms: Long) = SimpleDateFormat("EEE MMM d, h:mm a", Locale.getDefault()).format(Date(ms))

@Composable
fun HudPrimaryButton(text: String, color: androidx.compose.ui.graphics.Color = Hud.Gold, enabled: Boolean = true, modifier: Modifier = Modifier, onClick: () -> Unit) {
    Button(
        onClick, modifier.fillMaxWidth().height(50.dp), enabled = enabled, shape = RoundedCornerShape(4.dp),
        colors = ButtonDefaults.buttonColors(containerColor = color, contentColor = androidx.compose.ui.graphics.Color.Black, disabledContainerColor = androidx.compose.ui.graphics.Color(0xFF2A3038)),
    ) { Text(text.uppercase(), style = Hud.display(18, if (enabled) androidx.compose.ui.graphics.Color.Black else Hud.Dim).copy(shadow = null)) }
}

@Composable
fun HudSecondaryButton(text: String, modifier: Modifier = Modifier, onClick: () -> Unit) {
    OutlinedButton(onClick, modifier.fillMaxWidth().height(46.dp), shape = RoundedCornerShape(4.dp)) {
        Text(text.uppercase(), color = Hud.Text, fontWeight = FontWeight.Bold, letterSpacing = 1.sp)
    }
}

@Composable
fun DifficultyStars(n: Int, size: Int = 16) {
    Row { repeat(3) { i -> Text(if (i < n) "★" else "☆", color = if (i < n) Hud.Gold else Hud.Dim, fontSize = size.sp) } }
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun MissionSheet(
    m: Mission,
    couple: Couple,
    distanceM: Double?,
    canComplete: Boolean,
    isWaypoint: Boolean,
    onDismiss: () -> Unit,
    onWaypoint: () -> Unit,
    onComplete: () -> Unit,
    onCancel: () -> Unit,
    onCashIn: () -> Unit,
    onRedeem: () -> Unit,
) {
    val me = couple.me.uid
    val forMe = m.assigneeUid == me
    val creatorName = if (m.creatorUid == me) "You" else couple.partner.name
    val assigneeName = if (forMe) "you" else couple.partner.name
    val hasReward = m.rewardText.isNotBlank()
    ModalBottomSheet(onDismiss, sheetState = rememberModalBottomSheetState(skipPartiallyExpanded = true), containerColor = Hud.PanelSolid) {
        Column(Modifier.fillMaxWidth().padding(horizontal = 20.dp).padding(bottom = 24.dp).navigationBarsPadding()) {
            Row(verticalAlignment = Alignment.CenterVertically) {
                Box(Modifier.size(10.dp).background(Color(m.rewardCategory.color), CircleShape))
                Spacer(Modifier.width(8.dp))
                Text(statusLabel(m, forMe), style = Hud.label(12, Color(m.rewardCategory.color)))
                Spacer(Modifier.weight(1f))
                Text("+${m.love} LOVE", style = Hud.label(12, Hud.Pink))
            }
            Text(m.title.uppercase(), style = Hud.display(36, Hud.Gold), modifier = Modifier.padding(top = 6.dp))
            Text("Posted by $creatorName for $assigneeName • ${fmtDate(m.createdMs)}", style = Hud.label(11))
            if (m.briefing.isNotBlank()) {
                Text(m.briefing, color = Hud.Text, fontSize = 16.sp, lineHeight = 22.sp, modifier = Modifier.padding(top = 14.dp))
            }
            Spacer(Modifier.height(16.dp))
            InfoRow("Love", "+${m.love} toward the love meter", Hud.Pink)
            if (hasReward) InfoRow("Reward", "${m.rewardCategory.emoji}  ${m.rewardText}", Color(m.rewardCategory.color))
            if (m.hasLocation) {
                InfoRow(
                    "Location",
                    (distanceM?.let { Geo.formatDistance(it) + " away" } ?: "Pinned") +
                        if (m.mustBeThere) " • must be within ${m.radiusM} m" else "",
                    Hud.Text,
                )
            }
            m.deadlineMs?.let { InfoRow("Deadline", fmtDate(it), if (it < System.currentTimeMillis() && m.isActive) Hud.Red else Hud.Text) }
            m.completedMs?.let { InfoRow("Completed", fmtDate(it), Hud.Green) }
            Spacer(Modifier.height(18.dp))
            Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
                when {
                    m.isActive && forMe -> {
                        if (m.hasLocation) HudSecondaryButton(if (isWaypoint) "Clear waypoint" else "Set waypoint", onClick = onWaypoint)
                        HudPrimaryButton("Complete mission", enabled = canComplete, onClick = onComplete)
                        if (!canComplete) Text("Get inside the marked area to complete this one.", style = Hud.label(12))
                    }
                    m.isActive -> {
                        if (m.hasLocation) HudSecondaryButton(if (isWaypoint) "Clear waypoint" else "Show on map", onClick = onWaypoint)
                        HudSecondaryButton("Call it off", onClick = onCancel)
                    }
                    m.status == MissionStatus.DONE && !hasReward -> {}
                    m.status == MissionStatus.DONE && forMe -> {
                        if (m.cashInMs == null) HudPrimaryButton("Cash in reward", Hud.Pink, onClick = onCashIn)
                        else Text("Cashed in. Waiting for ${couple.partner.name} to deliver.", style = Hud.label(13, Hud.Pink))
                    }
                    m.status == MissionStatus.DONE -> {
                        if (m.cashInMs != null) Text("${couple.partner.name} is cashing this in now!", style = Hud.label(13, Hud.Pink))
                        HudPrimaryButton("Reward delivered", Hud.Green, onClick = onRedeem)
                    }
                }
            }
        }
    }
}

@Composable
private fun InfoRow(label: String, value: String, color: androidx.compose.ui.graphics.Color) {
    Row(Modifier.fillMaxWidth().padding(vertical = 5.dp), verticalAlignment = Alignment.Top) {
        Text(label.uppercase(), style = Hud.label(11), modifier = Modifier.width(92.dp).padding(top = 2.dp))
        Text(value, color = color, fontSize = 15.sp, fontWeight = FontWeight.SemiBold)
    }
}

fun statusLabel(m: Mission, forMe: Boolean) = when (m.status) {
    MissionStatus.ACTIVE -> if (forMe) "ACTIVE MISSION" else "ASSIGNED TO PARTNER"
    MissionStatus.DONE -> if (forMe) "COMPLETE • REWARD OWED TO YOU" else "COMPLETE • YOU OWE A REWARD"
    MissionStatus.REDEEMED -> "REWARD DELIVERED"
    else -> "CALLED OFF"
}

@Composable
fun MissionLog(
    missions: List<Mission>,
    couple: Couple,
    distance: (Mission) -> Double?,
    onOpen: (Mission) -> Unit,
    onNew: (() -> Unit)?,
    onClose: () -> Unit,
) {
    val me = couple.me.uid
    var tab by remember { mutableIntStateOf(0) }
    val tabs = listOf("Active", "Rewards", "Done")
    Dialog(onClose, DialogProperties(usePlatformDefaultWidth = false, decorFitsSystemWindows = false)) {
        Column(Modifier.fillMaxSize().background(Hud.Bg).statusBarsPadding().navigationBarsPadding()) {
            Row(Modifier.fillMaxWidth().padding(8.dp), verticalAlignment = Alignment.CenterVertically) {
                IconButton(onClose) { Icon(Icons.AutoMirrored.Filled.ArrowBack, "Back", tint = Hud.Text) }
                Text("MISSION LOG", style = Hud.display(28, Hud.Text))
                Spacer(Modifier.weight(1f))
                if (onNew != null) Button(onNew, shape = RoundedCornerShape(4.dp), colors = ButtonDefaults.buttonColors(containerColor = Hud.Gold, contentColor = androidx.compose.ui.graphics.Color.Black)) {
                    Text("+ NEW", fontWeight = FontWeight.Black)
                }
            }
            TabRow(
                tab, containerColor = Hud.Bg, contentColor = Hud.Gold,
                indicator = { pos -> TabRowDefaults.SecondaryIndicator(Modifier.tabIndicatorOffset(pos[tab]), color = Hud.Gold) },
            ) {
                tabs.forEachIndexed { i, t ->
                    Tab(tab == i, { tab = i }, text = { Text(t.uppercase(), fontWeight = FontWeight.Bold, fontSize = 11.sp, maxLines = 1, softWrap = false) })
                }
            }
            val list = when (tab) {
                0 -> missions.filter { it.isActive }
                1 -> missions.filter { it.status == MissionStatus.DONE && it.rewardText.isNotBlank() }
                else -> missions.filter { it.status == MissionStatus.REDEEMED || it.status == MissionStatus.CANCELLED }
            }
            if (list.isEmpty()) {
                Box(Modifier.fillMaxSize().padding(32.dp), contentAlignment = Alignment.Center) {
                    Text(
                        when (tab) {
                            0 -> if (onNew != null) "No active missions. Give ${couple.partner.name} a job." else "No missions right now. Enjoy the quiet."
                            1 -> "No rewards waiting."
                            else -> "Nothing here yet."
                        },
                        style = Hud.label(14), modifier = Modifier.padding(16.dp),
                    )
                }
            } else {
                LazyColumn(Modifier.fillMaxSize(), contentPadding = androidx.compose.foundation.layout.PaddingValues(12.dp), verticalArrangement = Arrangement.spacedBy(10.dp)) {
                    items(list, key = { it.id }) { m -> MissionRow(m, me, couple.partner.name, distance(m)) { onOpen(m) } }
                }
            }
        }
    }
}

@Composable
private fun MissionRow(m: Mission, me: String, partnerName: String, dist: Double?, onClick: () -> Unit) {
    val forMe = m.assigneeUid == me
    Row(
        Modifier.fillMaxWidth().background(Hud.PanelSolid, RoundedCornerShape(6.dp))
            .border(1.dp, Hud.Stroke, RoundedCornerShape(6.dp)).clickable(onClick = onClick).padding(14.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Box(Modifier.size(38.dp).background(Color(m.rewardCategory.color), CircleShape), contentAlignment = Alignment.Center) {
            Text(m.rewardCategory.emoji, fontSize = 18.sp)
        }
        Spacer(Modifier.width(12.dp))
        Column(Modifier.weight(1f)) {
            Text(m.title.uppercase(), style = Hud.display(18, Hud.Text), maxLines = 1, overflow = TextOverflow.Ellipsis)
            Text(
                when (m.status) {
                    MissionStatus.DONE -> if (m.rewardText.isBlank()) "Complete" else if (forMe) "$partnerName owes you: ${m.rewardText}" else "You owe $partnerName: ${m.rewardText}"
                    else -> if (m.rewardText.isBlank()) "+${m.love} love" else "Reward: ${m.rewardText}"
                },
                color = Hud.Dim, fontSize = 13.sp, maxLines = 2, overflow = TextOverflow.Ellipsis,
            )
        }
        Column(horizontalAlignment = Alignment.End) {
            Text("+${m.love}", style = Hud.label(12, Hud.Pink))
            if (dist != null && m.isActive) Text(Geo.formatDistance(dist), style = Hud.label(11, Hud.Text))
            if (m.status == MissionStatus.DONE && m.cashInMs != null) Text("CASHED IN", style = Hud.label(10, Hud.Pink))
        }
    }
}
