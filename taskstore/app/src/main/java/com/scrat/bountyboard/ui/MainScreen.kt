package com.scrat.bountyboard.ui

import android.Manifest
import android.content.ClipData
import android.content.ClipboardManager
import android.content.Context
import android.content.pm.PackageManager
import android.os.Build
import android.util.Log
import android.widget.Toast
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Add
import androidx.compose.material.icons.filled.AccountBalanceWallet
import androidx.compose.material.icons.filled.Checklist
import androidx.compose.material.icons.filled.Settings
import androidx.compose.material.icons.filled.Storefront
import androidx.compose.material3.Badge
import androidx.compose.material3.BadgedBox
import androidx.compose.material3.ExtendedFloatingActionButton
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.NavigationBar
import androidx.compose.material3.NavigationBarItem
import androidx.compose.material3.NavigationBarItemDefaults
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.core.content.ContextCompat
import com.scrat.bountyboard.data.Board
import com.scrat.bountyboard.data.Item
import com.scrat.bountyboard.data.Link
import com.scrat.bountyboard.data.LinkCode
import com.scrat.bountyboard.data.Role
import com.scrat.bountyboard.data.Task

/** Which dialog is open. One at a time. */
sealed interface Dlg {
    data class EditTask(val task: Task?) : Dlg
    data class EditItem(val item: Item?) : Dlg
    data class Buy(val item: Item) : Dlg
    data class Adjust(val bonus: Boolean) : Dlg
    data class Reject(val claimId: String) : Dlg
    data class Refund(val purchaseId: String) : Dlg
    data object Settings : Dlg
    data class Gift(val purchaseId: String, val autoOpen: Boolean = false) : Dlg
}

@Composable
fun MainScreen(role: Role) {
    val board by Link.board.collectAsState()
    val code by Link.code.collectAsState()
    val online by Link.online.collectAsState()
    val partnerSeen by Link.partnerSeen.collectAsState()
    val ctx = LocalContext.current
    var tab by rememberSaveable { mutableIntStateOf(0) }
    var dlg by remember { mutableStateOf<Dlg?>(null) }
    val boss = role == Role.BOSS

    AskNotifications()
    LaunchedEffect(Unit) {
        when (DemoHooks.screen) {
            "store" -> tab = 1
            "wallet" -> tab = 2
            "newtask" -> dlg = Dlg.EditTask(null)
            "newitem" -> { tab = 1; dlg = Dlg.EditItem(null) }
            "buy" -> { tab = 1; board.liveItems.firstOrNull { board.canAfford(it) }?.let { dlg = Dlg.Buy(it) } }
            "settings" -> dlg = Dlg.Settings
            "gift", "reveal" -> { tab = 1; board.gifts.firstOrNull { it.openedMs == null }?.let { dlg = Dlg.Gift(it.id, DemoHooks.screen == "reveal") } }
        }
        if (DemoHooks.screen != null) Log.i("BNTYTEST", "screen ${DemoHooks.screen} shown balance=${board.balance}")
        DemoHooks.screen = null
    }

    Scaffold(
        containerColor = C.Bg,
        contentWindowInsets = WindowInsets(0),
        bottomBar = {
            NavigationBar(containerColor = C.Panel) {
                val colors = NavigationBarItemDefaults.colors(
                    selectedIconColor = C.Bg, indicatorColor = C.Gold, selectedTextColor = C.Gold, unselectedIconColor = C.Dim, unselectedTextColor = C.Dim,
                )
                NavigationBarItem(tab == 0, { tab = 0 }, colors = colors, label = { Text("Tasks") }, icon = {
                    BadgeIcon(if (boss) board.pendingClaims.size else 0) { Icon(Icons.Filled.Checklist, null) }
                })
                NavigationBarItem(tab == 1, { tab = 1 }, colors = colors, label = { Text("Store") }, icon = {
                    BadgeIcon(if (boss) board.pendingPurchases.size else 0) { Icon(Icons.Filled.Storefront, null) }
                })
                NavigationBarItem(tab == 2, { tab = 2 }, colors = colors, label = { Text("Wallet") }, icon = { Icon(Icons.Filled.AccountBalanceWallet, null) })
            }
        },
        floatingActionButton = {
            if (boss && tab == 0) Fab("New task") { dlg = Dlg.EditTask(null) }
            if (boss && tab == 1) Fab("New item") { dlg = Dlg.EditItem(null) }
        },
    ) { pad ->
        Column(Modifier.fillMaxSize().padding(pad).statusBarsPadding()) {
            Header(board, role, online) { dlg = Dlg.Settings }
            if (!partnerSeen && code != null && code != "DEMO") WaitingBanner(code!!, ctx)
            Box(Modifier.weight(1f)) {
                when (tab) {
                    0 -> TasksTab(board, role, { dlg = it })
                    1 -> StoreTab(board, role, { dlg = it })
                    else -> WalletTab(board, role, { dlg = it })
                }
            }
        }
    }

    when (val d = dlg) {
        null -> {}
        is Dlg.EditTask -> TaskDialog(d.task, board.shared) { dlg = null }
        is Dlg.EditItem -> ItemDialog(d.item, board, { dlg = null })
        is Dlg.Buy -> BuyDialog(d.item, board) { dlg = null }
        is Dlg.Adjust -> AdjustDialog(d.bonus, board.shared) { dlg = null }
        is Dlg.Reject -> board.claims[d.claimId]?.let { RejectDialog(it) { dlg = null } }
        is Dlg.Refund -> board.purchases[d.purchaseId]?.let { RefundDialog(it, board.shared) { dlg = null } }
        Dlg.Settings -> SettingsDialog(board, role, code ?: "") { dlg = null }
        is Dlg.Gift -> board.purchases[d.purchaseId]?.let { GiftDialog(it, board, d.autoOpen) { dlg = null } }
    }
}

@Composable
private fun BadgeIcon(n: Int, icon: @Composable () -> Unit) {
    if (n > 0) BadgedBox(badge = { Badge(containerColor = C.Red) { Text("$n") } }) { icon() } else icon()
}

@Composable
private fun Fab(text: String, onClick: () -> Unit) {
    ExtendedFloatingActionButton(
        onClick = onClick, containerColor = C.Gold, contentColor = Color(0xFF1A1300),
        icon = { Icon(Icons.Filled.Add, null) }, text = { Text(text, fontWeight = FontWeight.Bold) },
    )
}

@Composable
private fun Header(board: Board, role: Role, online: Boolean, onSettings: () -> Unit) {
    Row(Modifier.fillMaxWidth().padding(start = 18.dp, end = 6.dp, top = 6.dp), verticalAlignment = Alignment.CenterVertically) {
        Column(Modifier.weight(1f)) {
            Text("Bounty Board", color = C.Text, fontSize = 22.sp, fontWeight = FontWeight.Black)
            Row(verticalAlignment = Alignment.CenterVertically) {
                Box(Modifier.size(8.dp).background(if (online) C.Green else C.Dim, RoundedCornerShape(50)))
                Spacer(Modifier.width(6.dp))
                val me = board.nameOf(role); val them = board.nameOf(role.other)
                Text(if (role == Role.BOSS) "$me sets tasks for $them" else "$me does tasks for $them", color = C.Dim, fontSize = 13.sp)
            }
        }
        IconButton(onSettings) { Icon(Icons.Filled.Settings, "Settings", tint = C.Dim) }
    }
}

@Composable
private fun WaitingBanner(code: String, ctx: Context) {
    Column(
        Modifier.fillMaxWidth().padding(horizontal = 16.dp, vertical = 8.dp).background(C.Purple.copy(alpha = 0.15f), RoundedCornerShape(14.dp))
            .clickable { shareCode(ctx, code) }.padding(14.dp),
    ) {
        Text("Waiting for your partner to link", color = C.Purple, fontWeight = FontWeight.Bold, fontSize = 14.sp)
        Text(LinkCode.pretty(code), color = C.Text, fontSize = 20.sp, fontWeight = FontWeight.Bold, letterSpacing = 1.sp, modifier = Modifier.padding(vertical = 4.dp))
        Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            SmallButton("Send code", C.Purple, filled = true) { shareCode(ctx, code) }
            SmallButton("Copy", C.Purple) { copy(ctx, LinkCode.pretty(code)) }
        }
    }
}

fun copy(ctx: Context, text: String) {
    ctx.getSystemService(ClipboardManager::class.java).setPrimaryClip(ClipData.newPlainText("Link code", text))
    Toast.makeText(ctx, "Copied", Toast.LENGTH_SHORT).show()
}

@Composable
private fun AskNotifications() {
    if (Build.VERSION.SDK_INT < 33) return
    val ctx = LocalContext.current
    val launcher = rememberLauncherForActivityResult(ActivityResultContracts.RequestPermission()) {}
    LaunchedEffect(Unit) {
        if (!Link.isDemo && ContextCompat.checkSelfPermission(ctx, Manifest.permission.POST_NOTIFICATIONS) != PackageManager.PERMISSION_GRANTED) {
            launcher.launch(Manifest.permission.POST_NOTIFICATIONS)
        }
    }
}
