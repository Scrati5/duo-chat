package com.scrat.partnersincrime.ui.missions

import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.imePadding
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Close
import androidx.compose.material3.FilterChip
import androidx.compose.material3.FilterChipDefaults
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Slider
import androidx.compose.material3.Switch
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.text.input.KeyboardCapitalization
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.compose.ui.window.Dialog
import androidx.compose.ui.window.DialogProperties
import com.scrat.partnersincrime.data.LOVE_METER_MAX
import com.scrat.partnersincrime.data.NewMission
import com.scrat.partnersincrime.data.RewardCategory
import com.scrat.partnersincrime.ui.Hud
import java.util.Calendar

enum class Deadline(val label: String) { NONE("None"), TONIGHT("Tonight"), TOMORROW("Tomorrow"), WEEK("This week") }

data class Draft(
    val title: String = "",
    val briefing: String = "",
    val category: RewardCategory = RewardCategory.AFFECTION,
    val reward: String = "",
    val love: Int = 25,
    val lat: Double? = null,
    val lng: Double? = null,
    val radiusM: Int = 75,
    val mustBeThere: Boolean = true,
    val deadline: Deadline = Deadline.NONE,
) {
    val valid get() = title.isNotBlank()

    fun toNew(): NewMission {
        val cal = Calendar.getInstance()
        val deadlineMs = when (deadline) {
            Deadline.NONE -> null
            Deadline.TONIGHT -> cal.apply { set(Calendar.HOUR_OF_DAY, 23); set(Calendar.MINUTE, 59) }.timeInMillis
            Deadline.TOMORROW -> cal.apply { add(Calendar.DAY_OF_YEAR, 1); set(Calendar.HOUR_OF_DAY, 23); set(Calendar.MINUTE, 59) }.timeInMillis
            Deadline.WEEK -> cal.apply { add(Calendar.DAY_OF_YEAR, 7) }.timeInMillis
        }
        return NewMission(title.trim(), briefing.trim(), category, reward.trim(), love, lat, lng, radiusM, mustBeThere && lat != null, deadlineMs)
    }
}

@OptIn(ExperimentalLayoutApi::class)
@Composable
fun NewMissionDialog(
    draft: Draft,
    partnerName: String,
    onDraft: (Draft) -> Unit,
    onPickOnMap: () -> Unit,
    onUseMyLocation: () -> Unit,
    onSubmit: () -> Unit,
    onDismiss: () -> Unit,
) {
    Dialog(onDismiss, DialogProperties(usePlatformDefaultWidth = false, decorFitsSystemWindows = false)) {
        Column(Modifier.fillMaxSize().background(Hud.Bg).statusBarsPadding().navigationBarsPadding().imePadding()) {
            Row(Modifier.fillMaxWidth().padding(8.dp), verticalAlignment = Alignment.CenterVertically) {
                IconButton(onDismiss) { Icon(Icons.Filled.Close, "Close", tint = Hud.Text) }
                Column {
                    Text("NEW MISSION", style = Hud.display(26, Hud.Gold))
                    Text("for $partnerName", style = Hud.label(11))
                }
            }
            Column(
                Modifier.weight(1f).verticalScroll(rememberScrollState()).padding(horizontal = 18.dp),
                verticalArrangement = Arrangement.spacedBy(12.dp),
            ) {
                OutlinedTextField(
                    draft.title, { onDraft(draft.copy(title = it.take(60))) }, Modifier.fillMaxWidth(),
                    label = { Text("Mission name") }, placeholder = { Text("The Grocery Heist") }, singleLine = true,
                    keyboardOptions = KeyboardOptions(capitalization = KeyboardCapitalization.Words),
                )
                OutlinedTextField(
                    draft.briefing, { onDraft(draft.copy(briefing = it.take(500))) }, Modifier.fillMaxWidth(),
                    label = { Text("Briefing") }, placeholder = { Text("What needs doing, and any details") }, minLines = 2,
                    keyboardOptions = KeyboardOptions(capitalization = KeyboardCapitalization.Sentences),
                )

                Section("Love reward")
                Row(verticalAlignment = Alignment.CenterVertically) {
                    Text("+${draft.love}", style = Hud.display(30, Hud.Pink))
                    Text("  of $LOVE_METER_MAX on the love meter", style = Hud.label(12))
                }
                Slider(draft.love.toFloat(), { onDraft(draft.copy(love = (it / 5).toInt() * 5)) }, valueRange = 5f..150f, steps = 28)

                Section("Extra reward (optional)")
                FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp), verticalArrangement = Arrangement.spacedBy(4.dp)) {
                    RewardCategory.entries.forEach { c ->
                        HudChip(draft.category == c, "${c.emoji} ${c.label}", Color(c.color)) {
                            onDraft(draft.copy(category = c, reward = if (draft.reward in draft.category.presets) "" else draft.reward))
                        }
                    }
                }
                if (draft.category.presets.isNotEmpty()) {
                    FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp), verticalArrangement = Arrangement.spacedBy(4.dp)) {
                        draft.category.presets.forEach { p ->
                            HudChip(draft.reward == p, p, Color(draft.category.color)) { onDraft(draft.copy(reward = p)) }
                        }
                    }
                }
                OutlinedTextField(
                    draft.reward, { onDraft(draft.copy(reward = it.take(80))) }, Modifier.fillMaxWidth(),
                    label = { Text("Reward (optional: pick above or write your own)") }, singleLine = true,
                    keyboardOptions = KeyboardOptions(capitalization = KeyboardCapitalization.Sentences),
                )

                Section("Location")
                Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    HudChip(draft.lat == null, "Anywhere") { onDraft(draft.copy(lat = null, lng = null)) }
                    HudChip(false, "📍 Pin on map") { onPickOnMap() }
                    HudChip(false, "My spot") { onUseMyLocation() }
                }
                if (draft.lat != null) {
                    Text(
                        "Pinned at %.5f, %.5f".format(draft.lat, draft.lng), color = Hud.Route, fontSize = 13.sp,
                    )
                    Text("Area radius: ${draft.radiusM} m", style = Hud.label(12, Hud.Text))
                    Slider(draft.radiusM.toFloat(), { onDraft(draft.copy(radiusM = it.toInt())) }, valueRange = 25f..400f)
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        Column(Modifier.weight(1f)) {
                            Text("Must be there to complete", color = Hud.Text, fontSize = 15.sp)
                            Text("The Complete button only unlocks inside the area", style = Hud.label(11))
                        }
                        Switch(draft.mustBeThere, { onDraft(draft.copy(mustBeThere = it)) })
                    }
                }

                Section("Deadline")
                Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    Deadline.entries.forEach { d -> HudChip(draft.deadline == d, d.label) { onDraft(draft.copy(deadline = d)) } }
                }
                Spacer(Modifier.height(8.dp))
            }
            Column(Modifier.padding(18.dp)) {
                HudPrimaryButton("Send mission", enabled = draft.valid, onClick = onSubmit)
            }
        }
    }
}

@Composable
private fun Section(t: String) = Text(t.uppercase(), style = Hud.label(12, Hud.Dim), modifier = Modifier.padding(top = 6.dp))

@Composable
private fun HudChip(selected: Boolean, label: String, accent: androidx.compose.ui.graphics.Color = Hud.Gold, onClick: () -> Unit) {
    FilterChip(
        selected, onClick, label = { Text(label, fontSize = 13.sp) },
        colors = FilterChipDefaults.filterChipColors(
            selectedContainerColor = accent.copy(alpha = 0.25f), selectedLabelColor = accent,
            labelColor = Hud.Text, containerColor = Hud.PanelSolid,
        ),
    )
}
