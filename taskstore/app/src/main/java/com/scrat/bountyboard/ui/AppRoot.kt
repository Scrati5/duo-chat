package com.scrat.bountyboard.ui

import android.content.Context
import android.content.Intent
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
import androidx.compose.foundation.layout.imePadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.safeDrawingPadding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.KeyboardCapitalization
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.scrat.bountyboard.data.Link
import com.scrat.bountyboard.data.LinkCode
import com.scrat.bountyboard.data.Role

@Composable
fun AppRoot() {
    val role by Link.role.collectAsState()
    val code by Link.code.collectAsState()
    Box(Modifier.fillMaxSize().background(C.Bg)) {
        when {
            role == null -> RoleScreen()
            code == null -> LinkScreen(role!!)
            else -> MainScreen(role!!)
        }
    }
}

@Composable
private fun Logo(sub: String) {
    Row(verticalAlignment = Alignment.CenterVertically) {
        Box(Modifier.size(52.dp).background(C.gold, RoundedCornerShape(50)), contentAlignment = Alignment.Center) {
            Text("✓", color = C.Bg, fontSize = 30.sp, fontWeight = FontWeight.Black)
        }
        Column(Modifier.padding(start = 14.dp)) {
            Text("Bounty Board", color = C.Text, fontSize = 32.sp, fontWeight = FontWeight.Black)
            Text(sub, color = C.Dim, fontSize = 14.sp)
        }
    }
}

@Composable
private fun Screen(content: @Composable () -> Unit) {
    Column(
        Modifier.fillMaxSize().safeDrawingPadding().imePadding().verticalScroll(rememberScrollState()).padding(24.dp),
        verticalArrangement = Arrangement.spacedBy(12.dp),
    ) { content() }
}

@Composable
private fun RoleScreen() {
    var name by remember { mutableStateOf("") }
    var demo by remember { mutableStateOf(false) }
    Screen {
        Spacer(Modifier.height(12.dp))
        Logo("Do tasks. Earn coins. Shop the store.")
        Spacer(Modifier.height(8.dp))
        OutlinedTextField(
            name, { name = it.take(20) }, Modifier.fillMaxWidth(), label = { Text("Your name") }, singleLine = true,
            keyboardOptions = KeyboardOptions(capitalization = KeyboardCapitalization.Words),
        )
        Text(if (demo) "PICK A SIDE TO TRY WITH A PRETEND PARTNER" else "WHICH SIDE ARE YOU?", color = C.Dim, fontSize = 12.sp, fontWeight = FontWeight.Bold,
            modifier = Modifier.padding(top = 8.dp))
        SideCard("🎯", "I set the tasks", "Post tasks with a payout, approve them when done, stock the store with rewards and deliver what gets bought.", C.Purple) {
            if (demo) Link.startDemo(Role.BOSS, name) else Link.choose(Role.BOSS, name)
        }
        SideCard("🪙", "I do the tasks", "Complete tasks to fill your wallet, then spend it in the store on rewards.", C.Gold) {
            if (demo) Link.startDemo(Role.EARNER, name) else Link.choose(Role.EARNER, name)
        }
        TextButton({ demo = !demo }) {
            Text(if (demo) "Cancel demo" else "Just looking? Try the demo", color = C.Blue)
        }
    }
}

@Composable
private fun SideCard(emoji: String, title: String, body: String, color: Color, onClick: () -> Unit) {
    Row(
        Modifier.fillMaxWidth().background(C.Panel, RoundedCornerShape(16.dp))
            .border(1.5.dp, color.copy(alpha = 0.6f), RoundedCornerShape(16.dp)).clickable(onClick = onClick).padding(18.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Text(emoji, fontSize = 34.sp)
        Column(Modifier.padding(start = 14.dp)) {
            Text(title, color = color, fontSize = 20.sp, fontWeight = FontWeight.Bold)
            Text(body, color = C.Text, fontSize = 14.sp, modifier = Modifier.padding(top = 4.dp))
        }
    }
}

@Composable
private fun LinkScreen(role: Role) {
    var code by remember { mutableStateOf("") }
    var err by remember { mutableStateOf<String?>(null) }
    Screen {
        Spacer(Modifier.height(12.dp))
        Logo(if (role == Role.BOSS) "You set the tasks." else "You do the tasks.")
        Spacer(Modifier.height(8.dp))
        Text("LINK THE TWO PHONES", color = C.Dim, fontSize = 12.sp, fontWeight = FontWeight.Bold)
        Text("One of you makes a code and sends it, the other types it in. No accounts, no sign-in.", color = C.Text, fontSize = 14.sp)
        GoldButton("Make a link code", Modifier.fillMaxWidth()) { Link.createLink() }
        Text("OR ENTER YOUR PARTNER'S CODE", color = C.Dim, fontSize = 12.sp, fontWeight = FontWeight.Bold, modifier = Modifier.padding(top = 12.dp))
        OutlinedTextField(
            code, { code = it.uppercase().take(24); err = null }, Modifier.fillMaxWidth(),
            label = { Text("Link code") }, placeholder = { Text("XXXX-XXXX-XXXX-XXXX") }, singleLine = true,
            keyboardOptions = KeyboardOptions(capitalization = KeyboardCapitalization.Characters, autoCorrectEnabled = false),
        )
        err?.let { Text(it, color = C.Red, fontSize = 13.sp) }
        GhostButton("Link", Modifier.fillMaxWidth()) { if (!Link.join(code)) err = "That code isn't right. It's 16 letters and numbers." }
        TextButton({ Link.unlink() }) { Text("Pick the other side", color = C.Dim) }
    }
}

fun shareCode(ctx: Context, code: String) {
    val text = "Link with me on Bounty Board. Open the app and enter this code: ${LinkCode.pretty(code)}"
    ctx.startActivity(Intent.createChooser(Intent(Intent.ACTION_SEND).setType("text/plain").putExtra(Intent.EXTRA_TEXT, text), "Send link code"))
}
