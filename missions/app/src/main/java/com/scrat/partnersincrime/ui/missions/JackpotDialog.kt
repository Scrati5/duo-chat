package com.scrat.partnersincrime.ui.missions

import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.FilterChip
import androidx.compose.material3.FilterChipDefaults
import androidx.compose.material3.ModalBottomSheet
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Text
import androidx.compose.material3.rememberModalBottomSheetState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.scrat.partnersincrime.data.Couple
import com.scrat.partnersincrime.data.CrewData
import com.scrat.partnersincrime.data.LOVE_METER_MAX
import com.scrat.partnersincrime.data.RewardCategory
import com.scrat.partnersincrime.data.Role
import com.scrat.partnersincrime.ui.Hud

@OptIn(ExperimentalMaterial3Api::class, ExperimentalLayoutApi::class)
@Composable
fun JackpotDialog(
    data: CrewData,
    couple: Couple,
    onDismiss: () -> Unit,
    onSetReward: (String) -> Unit,
    onClaim: () -> Unit,
    onDeliver: () -> Unit,
) {
    val giver = couple.role == Role.GIVER
    val full = data.pendingJackpots > 0
    val claimed = data.currentJackpot?.claimedMs != null
    var text by remember(data.shared.jackpotReward) { mutableStateOf(data.shared.jackpotReward) }
    ModalBottomSheet(onDismiss, sheetState = rememberModalBottomSheetState(skipPartiallyExpanded = true), containerColor = Hud.PanelSolid) {
        Column(
            Modifier.fillMaxWidth().verticalScroll(rememberScrollState()).padding(horizontal = 20.dp).padding(bottom = 24.dp).navigationBarsPadding(),
            verticalArrangement = Arrangement.spacedBy(10.dp),
        ) {
            Text("LOVE METER", style = Hud.display(34, if (full) Hud.Gold else Hud.Pink))
            Box(Modifier.fillMaxWidth().height(22.dp).background(androidx.compose.ui.graphics.Color.Black).padding(3.dp)) {
                Box(Modifier.fillMaxSize().background(Hud.Pink.copy(alpha = 0.25f)))
                Box(Modifier.fillMaxHeight().fillMaxWidth(data.meter / LOVE_METER_MAX.toFloat()).background(if (full) Hud.Gold else Hud.Pink))
            }
            Text(
                if (full) "Full! ${if (data.pendingJackpots > 1) "(${data.pendingJackpots} big rewards owed)" else ""}"
                else "${data.meter} of $LOVE_METER_MAX. ${LOVE_METER_MAX - data.meter} more love to the big reward.",
                color = Hud.Text, fontSize = 15.sp,
            )
            if (data.delivered > 0) Text("Big rewards collected so far: ${data.delivered}", style = Hud.label(12))
            Spacer(Modifier.height(4.dp))
            Text("BIG REWARD", style = Hud.label(12, Hud.Gold))
            if (giver) {
                Text("You choose what ${couple.partner.name} gets when the meter fills.", color = Hud.Dim, fontSize = 13.sp)
                FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp), verticalArrangement = Arrangement.spacedBy(4.dp)) {
                    RewardCategory.JACKPOT_PRESETS.forEach { p ->
                        FilterChip(
                            text == p, { text = p }, label = { Text(p, fontSize = 13.sp) },
                            colors = FilterChipDefaults.filterChipColors(selectedContainerColor = Hud.Gold.copy(alpha = 0.25f), selectedLabelColor = Hud.Gold, labelColor = Hud.Text, containerColor = Hud.PanelSolid),
                        )
                    }
                }
                OutlinedTextField(text, { text = it.take(80) }, Modifier.fillMaxWidth(), label = { Text("Big reward") }, singleLine = true)
                HudSecondaryButton("Save big reward") { onSetReward(text) }
                if (full) {
                    if (claimed) Text("${couple.partner.name} is claiming it now!", style = Hud.label(13, Hud.Pink))
                    HudPrimaryButton("Big reward delivered", Hud.Green) { onDeliver(); onDismiss() }
                }
            } else {
                Text(data.shared.jackpotReward.ifBlank { "${couple.partner.name} hasn't picked one yet." }, style = Hud.display(26, Hud.Text))
                if (full) {
                    if (claimed) Text("Claimed. Waiting for ${couple.partner.name} to deliver.", style = Hud.label(13, Hud.Pink))
                    else HudPrimaryButton("Claim big reward", Hud.Gold) { onClaim(); onDismiss() }
                }
            }
        }
    }
}
