package com.scrat.bountyboard.ui

import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.LazyListScope
import androidx.compose.foundation.lazy.grid.GridCells
import androidx.compose.foundation.lazy.grid.GridItemSpan
import androidx.compose.foundation.lazy.grid.LazyVerticalGrid
import androidx.compose.foundation.lazy.grid.items
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.alpha
import androidx.compose.ui.draw.clip
import androidx.compose.runtime.collectAsState
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.scrat.bountyboard.data.Board
import com.scrat.bountyboard.data.BuyStatus
import com.scrat.bountyboard.data.ClaimStatus
import com.scrat.bountyboard.data.Link
import com.scrat.bountyboard.data.Purchase
import com.scrat.bountyboard.data.Role
import com.scrat.bountyboard.data.Task

private val listPad = PaddingValues(start = 16.dp, end = 16.dp, top = 4.dp, bottom = 100.dp)

// ================================================================ wallet strip

@Composable
fun WalletStrip(board: Board, role: Role) {
    Row(
        Modifier.fillMaxWidth().padding(vertical = 6.dp).background(C.wallet, RoundedCornerShape(18.dp)).padding(horizontal = 18.dp, vertical = 14.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Column(Modifier.weight(1f)) {
            Text(if (role == Role.EARNER) "Your wallet" else "${board.nameOf(Role.EARNER)}'s wallet", color = C.Text.copy(alpha = 0.8f), fontSize = 13.sp)
            Money(board.balance, board.shared, 30.sp, if (board.balance < 0) C.Red else C.Gold)
        }
        if (board.pendingEarnings > 0) Column(horizontalAlignment = Alignment.End) {
            Text("Waiting for OK", color = C.Text.copy(alpha = 0.8f), fontSize = 12.sp)
            Money(board.pendingEarnings, board.shared, 16.sp, C.Text, sign = true)
        }
    }
}

// ================================================================ tasks

@Composable
fun TasksTab(board: Board, role: Role, open: (Dlg) -> Unit) {
    val s = board.shared
    var showDone by remember { mutableStateOf(false) }
    LazyColumn(Modifier.fillMaxSize(), contentPadding = listPad, verticalArrangement = Arrangement.spacedBy(8.dp)) {
        item { WalletStrip(board, role) }
        if (role == Role.BOSS) {
            val pending = board.pendingClaims
            if (pending.isNotEmpty()) {
                item { Section("Done, waiting for your OK", pending.size, C.Gold) }
                items(pending, key = { "c" + it.id }) { c ->
                    Panel(border = C.Gold.copy(alpha = 0.5f)) {
                        Row(verticalAlignment = Alignment.CenterVertically) {
                            EmojiBadge(c.emoji)
                            Column(Modifier.weight(1f).padding(horizontal = 12.dp)) {
                                Text(c.title, color = C.Text, fontWeight = FontWeight.SemiBold, fontSize = 16.sp)
                                Text("${board.nameOf(Role.EARNER)} finished it ${ago(c.createdMs)}", color = C.Dim, fontSize = 13.sp)
                            }
                            MoneyChip(c.reward, s)
                        }
                        Row(Modifier.padding(top = 10.dp), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                            SmallButton("Approve & pay", C.Green, filled = true) { Link.approve(c) }
                            SmallButton("Send back", C.Red) { open(Dlg.Reject(c.id)) }
                        }
                    }
                }
            }
            val (active, done) = board.liveTasks.partition { !board.isFinished(it) }
            item { Section("Tasks posted", active.size.takeIf { false }) }
            if (active.isEmpty()) item { Empty("📝", "Post a task with \"New task\".") }
            items(active, key = { "t" + it.id }) { t -> TaskRow(board, t, role) { open(Dlg.EditTask(t)) } }
            doneSection(board, done, role, showDone, { showDone = !showDone }) { open(Dlg.EditTask(it)) }
        } else {
            val tasks = board.liveTasks
            val todo = tasks.filter { board.canClaim(it) }
            val waiting = tasks.filter { board.pendingClaimFor(it.id) != null }
            val done = tasks.filter { board.isFinished(it) }
            item { Section("To do", todo.size, C.Gold) }
            if (todo.isEmpty()) item { Empty("🎉", "Nothing to do right now.") }
            items(todo, key = { "t" + it.id }) { t -> TaskRow(board, t, role, null) }
            if (waiting.isNotEmpty()) {
                item { Section("Waiting for ${board.nameOf(Role.BOSS)} to OK") }
                items(waiting, key = { "w" + it.id }) { t -> TaskRow(board, t, role, null) }
            }
            doneSection(board, done, role, showDone, { showDone = !showDone }, null)
        }
    }
}

private fun LazyListScope.doneSection(board: Board, done: List<Task>, role: Role, show: Boolean, toggle: () -> Unit, onEdit: ((Task) -> Unit)?) {
    if (done.isEmpty()) return
    item {
        Text((if (show) "Hide" else "Show") + " finished (${done.size})", color = C.Blue, fontSize = 14.sp,
            modifier = Modifier.padding(vertical = 10.dp).clickable(onClick = toggle))
    }
    if (show) items(done, key = { "d" + it.id }) { t -> Box(Modifier.alpha(0.6f)) { TaskRow(board, t, role, onEdit?.let { { it(t) } }) } }
}

@Composable
private fun TaskRow(board: Board, t: Task, role: Role, onClick: (() -> Unit)?) {
    val s = board.shared
    val pending = board.pendingClaimFor(t.id)
    val lastRejected = board.claimsFor(t.id).filter { it.status == ClaimStatus.REJECTED }.maxByOrNull { it.updatedMs }
        ?.takeIf { r -> board.claimsFor(t.id).none { it.createdMs > r.createdMs } }
    val times = board.timesPaid(t.id)
    Panel(onClick = onClick) {
        Row(verticalAlignment = Alignment.CenterVertically) {
            EmojiBadge(t.emoji)
            Column(Modifier.weight(1f).padding(horizontal = 12.dp)) {
                Text(t.title, color = C.Text, fontWeight = FontWeight.SemiBold, fontSize = 16.sp)
                if (t.notes.isNotBlank()) Text(t.notes, color = C.Dim, fontSize = 13.sp, maxLines = 2, overflow = TextOverflow.Ellipsis)
                Row(Modifier.padding(top = 4.dp), horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                    if (t.repeatable) Tag("Repeatable", C.Blue)
                    if (t.autoApprove) Tag("Pays instantly", C.Green)
                    if (times > 0 && t.repeatable) Tag("Done ${times}×", C.Purple)
                    if (pending != null && role == Role.BOSS) Tag("Needs your OK", C.Gold)
                }
            }
            MoneyChip(t.reward, s)
        }
        if (lastRejected != null && pending == null && !board.isFinished(t)) {
            Text("Sent back" + (lastRejected.note.takeIf { it.isNotBlank() }?.let { ": \"$it\"" } ?: ""), color = C.Red, fontSize = 13.sp,
                modifier = Modifier.padding(top = 8.dp))
        }
        if (role == Role.EARNER) {
            when {
                board.canClaim(t) -> GoldButton(if (t.autoApprove) "I did it, pay me" else "I did it", Modifier.fillMaxWidth().padding(top = 10.dp)) { Link.claim(t.id) }
                pending != null -> Text("Sent ${ago(pending.createdMs)}, waiting for approval", color = C.Gold, fontSize = 13.sp, modifier = Modifier.padding(top = 8.dp))
                board.isFinished(t) -> Text("Done and paid ✓", color = C.Green, fontSize = 13.sp, modifier = Modifier.padding(top = 8.dp))
            }
        }
    }
}

// ================================================================ store

@Composable
fun StoreTab(board: Board, role: Role, open: (Dlg) -> Unit) {
    val s = board.shared
    LazyVerticalGrid(
        GridCells.Fixed(2), Modifier.fillMaxSize(), contentPadding = listPad,
        horizontalArrangement = Arrangement.spacedBy(10.dp), verticalArrangement = Arrangement.spacedBy(10.dp),
    ) {
        item(span = { GridItemSpan(2) }) { WalletStrip(board, role) }
        val pending = board.pendingPurchases
        if (pending.isNotEmpty()) {
            item(span = { GridItemSpan(2) }) {
                Section(if (role == Role.BOSS) "Bought, deliver these" else "Your orders on the way", pending.size, if (role == Role.BOSS) C.Gold else C.Purple)
            }
            items(pending, key = { "p" + it.id }, span = { GridItemSpan(2) }) { p -> PurchaseRow(board, p, role, open) }
        }
        if (role == Role.EARNER && board.gifts.isNotEmpty()) {
            val unopened = board.gifts.count { it.openedMs == null }
            item(span = { GridItemSpan(2) }) { Section("Your secret gifts", unopened, C.Purple) }
            items(board.gifts, key = { "g" + it.id }) { g -> GiftTile(board, g) { open(Dlg.Gift(g.id)) } }
        }
        item(span = { GridItemSpan(2) }) { Section("Store") }
        val items = board.liveItems
        if (items.isEmpty()) item(span = { GridItemSpan(2) }) {
            Empty("🛍️", if (role == Role.BOSS) "Add rewards with \"New item\"." else "The store is empty for now.")
        }
        items(items, key = { "i" + it.id }) { i ->
            val left = board.stockLeft(i)
            val inStock = board.inStock(i)
            val afford = board.canAfford(i)
            Panel(Modifier.alpha(if (inStock) 1f else 0.5f), onClick = if (role == Role.BOSS) ({ open(Dlg.EditItem(i)) }) else null) {
                Box(Modifier.fillMaxWidth().height(70.dp).background(C.Panel2, RoundedCornerShape(12.dp)).clip(RoundedCornerShape(12.dp)), contentAlignment = Alignment.Center) {
                    when {
                        i.secret && role == Role.BOSS -> {
                            PhotoImage(i.photoId, Modifier.fillMaxWidth().height(70.dp)) { Text("🎁", fontSize = 38.sp) }
                            Box(Modifier.align(Alignment.TopStart).padding(4.dp)) { Tag("🔒 Secret", C.Purple) }
                        }
                        i.secret -> GiftBox(62.dp)
                        else -> Text(i.emoji, fontSize = 38.sp)
                    }
                }
                Text(if (i.secret && role == Role.EARNER) "Secret reward" else i.name, color = C.Text, fontWeight = FontWeight.SemiBold, fontSize = 15.sp, maxLines = 2, overflow = TextOverflow.Ellipsis,
                    modifier = Modifier.padding(top = 8.dp))
                if (i.desc.isNotBlank()) Text(i.desc, color = C.Dim, fontSize = 12.sp, maxLines = 2, overflow = TextOverflow.Ellipsis)
                Text(
                    when { left == null -> "Unlimited"; left == 0 -> "Sold out"; else -> "$left left" },
                    color = if (left == 0) C.Red else C.Dim, fontSize = 11.sp, modifier = Modifier.padding(top = 2.dp),
                )
                Spacer(Modifier.height(8.dp))
                if (role == Role.EARNER) {
                    GoldButton("${s.currencyEmoji} ${fmt(i.price)}", Modifier.fillMaxWidth(), enabled = afford && inStock) { open(Dlg.Buy(i)) }
                    if (!afford && inStock) Text("Need ${fmt(i.price - board.balance)} more", color = C.Dim, fontSize = 11.sp,
                        textAlign = TextAlign.Center, modifier = Modifier.fillMaxWidth().padding(top = 4.dp))
                } else {
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        Money(i.price, s, 17.sp)
                        Spacer(Modifier.weight(1f))
                        val sold = board.sold(i.id)
                        if (sold > 0) Text("$sold sold", color = C.Dim, fontSize = 11.sp)
                    }
                }
            }
        }
        val history = board.purchases.values.filter { it.status != BuyStatus.PENDING && !(it.secret && role == Role.EARNER) }.sortedByDescending { it.doneMs ?: it.createdMs }.take(15)
        if (history.isNotEmpty()) {
            item(span = { GridItemSpan(2) }) { Section("Past orders") }
            items(history, key = { "h" + it.id }, span = { GridItemSpan(2) }) { p -> PurchaseRow(board, p, role, open) }
        }
    }
}

@Composable
private fun PurchaseRow(board: Board, p: Purchase, role: Role, open: (Dlg) -> Unit) {
    val s = board.shared
    val pending = p.status == BuyStatus.PENDING
    Panel(border = if (pending && role == Role.BOSS) C.Gold.copy(alpha = 0.5f) else null) {
        Row(verticalAlignment = Alignment.CenterVertically) {
            EmojiBadge(p.emoji, 40)
            Column(Modifier.weight(1f).padding(horizontal = 12.dp)) {
                Text(p.name, color = C.Text, fontWeight = FontWeight.SemiBold, fontSize = 15.sp)
                val who = board.nameOf(Role.EARNER)
                Text(
                    when {
                        p.secret && p.status == BuyStatus.DELIVERED -> "🎁 Secret · " + (p.openedMs?.let { "opened ${ago(it)}" } ?: "bought ${ago(p.createdMs)}, not opened yet")
                        else -> when (p.status) {
                        BuyStatus.DELIVERED -> "Delivered ${ago(p.doneMs ?: p.createdMs)}"
                        BuyStatus.REFUNDED -> "Refunded" + (p.note.takeIf { it.isNotBlank() }?.let { ": $it" } ?: "")
                        else -> if (role == Role.BOSS) "$who bought it ${ago(p.createdMs)}" else "Bought ${ago(p.createdMs)}"
                    } },
                    color = when (p.status) { BuyStatus.DELIVERED -> C.Green; BuyStatus.REFUNDED -> C.Dim; else -> C.Dim }, fontSize = 13.sp,
                )
            }
            Money(-p.price, s, 15.sp, if (p.status == BuyStatus.REFUNDED) C.Dim else C.Gold)
        }
        if (pending) Row(Modifier.padding(top = 10.dp), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            if (role == Role.BOSS) {
                SmallButton("Mark delivered", C.Green, filled = true) { Link.deliver(p) }
                SmallButton("Refund", C.Red) { open(Dlg.Refund(p.id)) }
            } else {
                SmallButton("Cancel & get refund", C.Dim) { Link.cancelPurchase(p) }
            }
        }
    }
}

@Composable
private fun GiftTile(board: Board, g: Purchase, onClick: () -> Unit) {
    val version by com.scrat.bountyboard.data.Link.photos.collectAsState()
    val here = remember(version, g.photoId) { com.scrat.bountyboard.data.Link.hasPhoto(g.photoId) }
    Panel(border = if (g.openedMs == null) C.Purple.copy(alpha = 0.6f) else null, onClick = onClick) {
        Box(Modifier.fillMaxWidth().height(120.dp).clip(RoundedCornerShape(12.dp)).background(C.Panel2), contentAlignment = Alignment.Center) {
            if (g.openedMs != null) PhotoImage(g.photoId, Modifier.fillMaxWidth().height(120.dp)) { Text("🖼️", fontSize = 30.sp) }
            else GiftBox(100.dp, shake = here)
        }
        Text(if (g.openedMs != null) g.name else if (here) "Tap to unwrap!" else "On its way…",
            color = if (g.openedMs == null) C.Purple else C.Text, fontWeight = FontWeight.SemiBold, fontSize = 14.sp, maxLines = 1,
            overflow = TextOverflow.Ellipsis, modifier = Modifier.padding(top = 8.dp))
        Text(ago(g.createdMs), color = C.Dim, fontSize = 11.sp)
    }
}

// ================================================================ wallet

@Composable
fun WalletTab(board: Board, role: Role, open: (Dlg) -> Unit) {
    val s = board.shared
    val lines = board.ledger()
    LazyColumn(Modifier.fillMaxSize(), contentPadding = listPad, verticalArrangement = Arrangement.spacedBy(6.dp)) {
        item {
            Column(
                Modifier.fillMaxWidth().padding(top = 6.dp).background(C.wallet, RoundedCornerShape(22.dp)).padding(22.dp),
                horizontalAlignment = Alignment.CenterHorizontally,
            ) {
                Text(if (role == Role.EARNER) "Your balance" else "${board.nameOf(Role.EARNER)}'s balance", color = C.Text.copy(alpha = 0.85f), fontSize = 14.sp)
                Money(board.balance, s, 46.sp, if (board.balance < 0) C.Red else C.Gold)
                Text(s.currency, color = C.Text.copy(alpha = 0.7f), fontSize = 14.sp)
                Row(Modifier.fillMaxWidth().padding(top = 16.dp), horizontalArrangement = Arrangement.SpaceEvenly) {
                    Stat("Earned", board.earned, s)
                    Stat("Bonuses", board.bonuses, s)
                    Stat("Spent", board.spent, s)
                }
            }
        }
        if (role == Role.BOSS) item {
            Row(Modifier.fillMaxWidth().padding(top = 6.dp), horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                GoldButton("Give a bonus", Modifier.weight(1f)) { open(Dlg.Adjust(true)) }
                GhostButton("Deduct", Modifier.weight(1f), C.Red) { open(Dlg.Adjust(false)) }
            }
        }
        item { Section("History") }
        if (lines.isEmpty()) item { Empty("📒", "Nothing yet. Money moves show up here.") }
        items(lines, key = { "${it.timeMs}-${it.label}-${it.amount}-${it.sub}" }) { l ->
            Row(
                Modifier.fillMaxWidth().background(C.Panel, RoundedCornerShape(14.dp)).padding(horizontal = 12.dp, vertical = 10.dp).alpha(if (l.pending) 0.6f else 1f),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                EmojiBadge(l.emoji, 36)
                Column(Modifier.weight(1f).padding(horizontal = 12.dp)) {
                    Text(l.label, color = C.Text, fontSize = 15.sp, maxLines = 1, overflow = TextOverflow.Ellipsis)
                    Text("${l.sub} · ${ago(l.timeMs)}", color = C.Dim, fontSize = 12.sp)
                }
                Column(horizontalAlignment = Alignment.End) {
                    Money(l.amount, s, 15.sp, if (l.amount >= 0) C.Green else C.Red, sign = true)
                    if (role == Role.BOSS && l.adjustId != null) Text("Undo", color = C.Blue, fontSize = 12.sp,
                        modifier = Modifier.clickable { board.adjusts[l.adjustId]?.let { Link.undoAdjust(it) } }.padding(top = 2.dp))
                }
            }
        }
    }
}

@Composable
private fun Stat(label: String, v: Int, s: com.scrat.bountyboard.data.Shared) {
    Column(horizontalAlignment = Alignment.CenterHorizontally) {
        Text(label, color = C.Text.copy(alpha = 0.7f), fontSize = 12.sp)
        Text("${s.currencyEmoji} ${fmt(v)}", color = C.Text, fontSize = 16.sp, fontWeight = FontWeight.Bold)
    }
}

@Suppress("unused") private val keepWidth = Modifier.width(0.dp)
