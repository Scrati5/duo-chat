package com.scrat.lovequests.ui

import androidx.compose.foundation.background
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.scrat.lovequests.Repo
import java.time.LocalDate

@Composable
fun Onboarding(onDone: () -> Unit) {
    val ctx = LocalContext.current
    var name by remember { mutableStateOf(Repo.state.value.settings.herName) }
    var perDay by remember { mutableIntStateOf(3) }
    var cycleOn by remember { mutableStateOf(true) }
    var lastPeriod by remember { mutableStateOf<LocalDate?>(null) }
    var viewerLink by remember { mutableStateOf(false) }
    if (viewerLink) LinkDialog(viewer = true, onDismiss = { viewerLink = false }, onLinked = onDone)

    Column(
        Modifier.fillMaxSize().background(Brush.verticalGradient(listOf(Color(0xFFFFE3EA), Cream)))
            .statusBarsPadding().navigationBarsPadding().imePadding().verticalScroll(rememberScrollState()).padding(20.dp),
        horizontalAlignment = Alignment.CenterHorizontally,
    ) {
        Box(Modifier.size(200.dp)) { FlowerView(0.9f, Modifier.fillMaxSize()) }
        Text("Love Quests", fontSize = 32.sp, fontWeight = FontWeight.Bold, color = Ink)
        Spacer(Modifier.height(6.dp))
        Text(
            "Small daily quests to become the partner she brags about. Keep your flower blooming by showing up every day.",
            color = Muted, textAlign = TextAlign.Center, fontSize = 15.sp,
        )
        Spacer(Modifier.height(20.dp))
        SoftCard {
            Text("What's her name?", fontWeight = FontWeight.SemiBold)
            Spacer(Modifier.height(6.dp))
            OutlinedTextField(name, { name = it }, singleLine = true, modifier = Modifier.fillMaxWidth(),
                placeholder = { Text("Optional") }, shape = RoundedCornerShape(14.dp))
            Spacer(Modifier.height(14.dp))
            Text("Quests per day", fontWeight = FontWeight.SemiBold)
            Row(horizontalArrangement = Arrangement.spacedBy(8.dp), modifier = Modifier.padding(top = 6.dp)) {
                (2..5).forEach { n -> FilterChip(perDay == n, { perDay = n }, label = { Text("$n") }) }
            }
        }
        Spacer(Modifier.height(12.dp))
        SoftCard {
            ToggleRow("Track her cycle", cycleOn) { cycleOn = it }
            Text("Get heads-ups before her period and quests for how to show up in each phase.", color = Muted, fontSize = 12.sp)
            if (cycleOn) {
                Spacer(Modifier.height(10.dp))
                Row(verticalAlignment = Alignment.CenterVertically) {
                    Text(lastPeriod?.let { "Last period started ${it.format(nice)}" } ?: "When did her last period start?", Modifier.weight(1f), fontSize = 14.sp)
                    TextButton(onClick = { pickDate(ctx, lastPeriod ?: LocalDate.now().minusDays(10)) { lastPeriod = it } }) { Text(if (lastPeriod == null) "Pick" else "Change") }
                }
                Text("Not sure? Skip it and log it later in the Cycle tab.", color = Muted, fontSize = 12.sp)
            }
        }
        Spacer(Modifier.height(20.dp))
        Button(
            onClick = {
                val today = Repo.today()
                Repo.update { s ->
                    s.copy(
                        installDay = if (s.installDay == 0L) today else s.installDay,
                        settings = s.settings.copy(herName = name.trim(), questsPerDay = perDay, cycleOn = cycleOn, onboarded = true),
                        periodStarts = lastPeriod?.let { (s.periodStarts + it.toEpochDay()).distinct().sorted() } ?: s.periodStarts,
                    )
                }
                Repo.ensureToday()
                onDone()
            },
            modifier = Modifier.fillMaxWidth().height(54.dp), shape = RoundedCornerShape(18.dp),
        ) { Text("Plant my flower 🌱", fontSize = 17.sp) }
        Spacer(Modifier.height(8.dp))
        Text("You'll be asked to allow notifications so new quests can reach you each morning.", color = Muted, fontSize = 12.sp, textAlign = TextAlign.Center)
        Spacer(Modifier.height(18.dp))
        HorizontalDivider(color = Color(0x22000000))
        Spacer(Modifier.height(10.dp))
        Text("Partner's phone? Just here to see their progress?", color = Ink, fontSize = 14.sp, textAlign = TextAlign.Center)
        TextButton(onClick = { viewerLink = true }) { Text("Link this phone with a code 🔗") }
    }
}
