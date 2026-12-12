package com.scrat.partnersincrime.ui

import android.Manifest
import android.content.Context
import android.content.Intent
import android.content.pm.PackageManager
import android.os.Build
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.imePadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.safeDrawingPadding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.input.KeyboardCapitalization
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.core.content.ContextCompat
import com.scrat.partnersincrime.data.CrewCode
import com.scrat.partnersincrime.data.Role
import com.scrat.partnersincrime.ui.hud.HudScreen
import com.scrat.partnersincrime.ui.missions.HudPrimaryButton
import com.scrat.partnersincrime.ui.missions.HudSecondaryButton

@Composable
fun AppRoot(vm: MainViewModel) {
    val role by vm.role.collectAsState()
    val code by vm.code.collectAsState()
    val couple by vm.couple.collectAsState()
    Box(Modifier.fillMaxSize().background(Hud.Bg)) {
        when {
            role == null -> RoleScreen(vm)
            code == null -> CrewScreen(vm, role!!)
            couple != null -> WithPermissions(vm) { HudScreen(vm, couple!!) }
        }
    }
}

@Composable
private fun WithPermissions(vm: MainViewModel, content: @Composable () -> Unit) {
    val ctx = LocalContext.current
    val launcher = rememberLauncherForActivityResult(ActivityResultContracts.RequestMultiplePermissions()) { vm.startLocation() }
    LaunchedEffect(Unit) {
        val wanted = buildList {
            add(Manifest.permission.ACCESS_FINE_LOCATION); add(Manifest.permission.ACCESS_COARSE_LOCATION)
            if (Build.VERSION.SDK_INT >= 33) add(Manifest.permission.POST_NOTIFICATIONS)
        }
        val missing = wanted.filter { ContextCompat.checkSelfPermission(ctx, it) != PackageManager.PERMISSION_GRANTED }
        if (missing.isEmpty()) vm.startLocation() else launcher.launch(missing.toTypedArray())
    }
    content()
}

@Composable
private fun Title(sub: String) {
    Text("PARTNERS", style = Hud.display(52, Hud.Gold))
    Text("IN CRIME", style = Hud.display(52, Hud.Pink))
    Text(sub, color = Hud.Dim, fontSize = 15.sp, modifier = Modifier.padding(top = 4.dp, bottom = 16.dp))
}

@Composable
private fun Screen(content: @Composable () -> Unit) {
    Column(
        Modifier.fillMaxSize().safeDrawingPadding().imePadding().verticalScroll(rememberScrollState()).padding(24.dp),
        verticalArrangement = Arrangement.spacedBy(12.dp),
    ) { content() }
}

@Composable
private fun RoleScreen(vm: MainViewModel) {
    var name by remember { mutableStateOf("") }
    var demo by remember { mutableStateOf(false) }
    Screen {
        Spacer(Modifier.height(16.dp))
        Title("Missions for two. Love for doing them.")
        OutlinedTextField(
            name, { name = it.take(20) }, Modifier.fillMaxWidth(), label = { Text("Your name") }, singleLine = true,
            keyboardOptions = KeyboardOptions(capitalization = KeyboardCapitalization.Words),
        )
        Text(if (demo) "PICK A SIDE TO TRY IN THE DEMO" else "PICK YOUR SIDE", style = Hud.label(12, Hud.Text), modifier = Modifier.padding(top = 8.dp))
        RoleCard("I DO THE MISSIONS", "Get missions on your map, complete them, fill the love meter and collect rewards.", Hud.Gold) {
            if (demo) vm.startDemo(Role.DOER, name) else vm.choose(Role.DOER, name)
        }
        RoleCard("I GIVE THE MISSIONS", "Post missions for your partner, choose how much love each is worth and pick the big reward.", Hud.Pink) {
            if (demo) vm.startDemo(Role.GIVER, name) else vm.choose(Role.GIVER, name)
        }
        TextButton({ demo = !demo }) {
            Text(if (demo) "Cancel demo" else "Just looking? Try the demo with a pretend partner", color = Hud.Blue)
        }
    }
}

@Composable
private fun RoleCard(title: String, body: String, color: Color, onClick: () -> Unit) {
    Column(
        Modifier.fillMaxWidth().background(Hud.PanelSolid, RoundedCornerShape(8.dp))
            .border(2.dp, color.copy(alpha = 0.7f), RoundedCornerShape(8.dp)).clickable(onClick = onClick).padding(18.dp),
    ) {
        Text(title, style = Hud.display(26, color))
        Text(body, color = Hud.Text, fontSize = 14.sp, modifier = Modifier.padding(top = 4.dp))
    }
}

@Composable
private fun CrewScreen(vm: MainViewModel, role: Role) {
    var code by remember { mutableStateOf("") }
    var err by remember { mutableStateOf<String?>(null) }
    Screen {
        Spacer(Modifier.height(16.dp))
        Title(if (role == Role.DOER) "You do the missions." else "You give the missions.")
        Text("LINK THE TWO PHONES", style = Hud.label(12, Hud.Text))
        Text("One of you starts a crew and sends the code. The other types it in. No accounts, no sign-in.", color = Hud.Dim, fontSize = 14.sp)
        HudPrimaryButton("Start a new crew") { vm.createCrew() }
        Text("OR JOIN YOUR PARTNER", style = Hud.label(12, Hud.Text), modifier = Modifier.padding(top = 12.dp))
        OutlinedTextField(
            code, { code = it.uppercase().take(24); err = null }, Modifier.fillMaxWidth(),
            label = { Text("Partner's crew code") }, placeholder = { Text("XXXX-XXXX-XXXX-XXXX") }, singleLine = true,
            keyboardOptions = KeyboardOptions(capitalization = KeyboardCapitalization.Characters, autoCorrectEnabled = false),
        )
        err?.let { Text(it, color = Hud.Red, fontSize = 13.sp) }
        HudSecondaryButton("Join crew") { if (!vm.join(code)) err = "That code isn't right. It's 16 letters and numbers." }
        TextButton({ vm.leave() }) { Text("Switch side", color = Hud.Dim) }
    }
}

fun shareCode(ctx: Context, code: String) {
    val text = "Join my Partners in Crime crew with this code: ${CrewCode.pretty(code)}"
    ctx.startActivity(Intent.createChooser(Intent(Intent.ACTION_SEND).setType("text/plain").putExtra(Intent.EXTRA_TEXT, text), "Send crew code"))
}
