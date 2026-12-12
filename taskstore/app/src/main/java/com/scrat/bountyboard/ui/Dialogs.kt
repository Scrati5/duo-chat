package com.scrat.bountyboard.ui

import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.PickVisualMediaRequest
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.ui.draw.clip
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Switch
import androidx.compose.material3.SwitchDefaults
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.KeyboardCapitalization
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.scrat.bountyboard.data.Board
import com.scrat.bountyboard.data.Claim
import com.scrat.bountyboard.data.Item
import com.scrat.bountyboard.data.Link
import com.scrat.bountyboard.data.LinkCode
import com.scrat.bountyboard.data.MAX_AMOUNT
import com.scrat.bountyboard.data.MAX_NOTES
import com.scrat.bountyboard.data.MAX_TITLE
import com.scrat.bountyboard.data.Purchase
import com.scrat.bountyboard.data.Role
import com.scrat.bountyboard.data.Shared
import com.scrat.bountyboard.data.Task
import kotlinx.coroutines.launch

private val textCaps = KeyboardOptions(capitalization = KeyboardCapitalization.Sentences)

@Composable
private fun Toggle(title: String, sub: String, checked: Boolean, onChange: (Boolean) -> Unit) {
    Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
        Column(Modifier.weight(1f)) {
            Text(title, color = C.Text, fontSize = 15.sp)
            Text(sub, color = C.Dim, fontSize = 12.sp)
        }
        Switch(checked, onChange, colors = SwitchDefaults.colors(checkedThumbColor = C.Bg, checkedTrackColor = C.Gold))
    }
}

@Composable
private fun Form(content: @Composable () -> Unit) {
    Column(Modifier.verticalScroll(rememberScrollState()), verticalArrangement = Arrangement.spacedBy(10.dp)) { content() }
}

@Composable
fun TaskDialog(task: Task?, s: Shared, close: () -> Unit) {
    var title by remember { mutableStateOf(task?.title ?: "") }
    var notes by remember { mutableStateOf(task?.notes ?: "") }
    var reward by remember { mutableStateOf(task?.reward?.toString() ?: "") }
    var emoji by remember { mutableStateOf(task?.emoji ?: TASK_EMOJI[0]) }
    var repeat by remember { mutableStateOf(task?.repeatable ?: false) }
    var auto by remember { mutableStateOf(task?.autoApprove ?: false) }
    var confirmDelete by remember { mutableStateOf(false) }
    val amount = reward.toIntOrNull() ?: 0
    val ok = title.isNotBlank() && amount in 1..MAX_AMOUNT
    AlertDialog(
        onDismissRequest = close, containerColor = C.Panel,
        title = { Text(if (task == null) "New task" else "Edit task") },
        text = {
            Form {
                OutlinedTextField(title, { title = it.take(MAX_TITLE) }, Modifier.fillMaxWidth(), label = { Text("What needs doing?") }, singleLine = true, keyboardOptions = textCaps)
                OutlinedTextField(notes, { notes = it.take(MAX_NOTES) }, Modifier.fillMaxWidth(), label = { Text("Details (optional)") }, maxLines = 4, keyboardOptions = textCaps)
                NumberField(reward, { reward = it }, "Pays (${s.currency})", Modifier.fillMaxWidth(), prefix = s.currencyEmoji)
                EmojiPicker(TASK_EMOJI, emoji) { emoji = it }
                Toggle("Repeatable", "Can be done again and again, paid each time", repeat) { repeat = it }
                Toggle("Pay instantly", "No approval needed when they mark it done", auto) { auto = it }
                if (task != null) TextButton({ if (confirmDelete) { Link.deleteTask(task); close() } else confirmDelete = true }) {
                    Text(if (confirmDelete) "Tap again to delete" else "Delete task", color = C.Red)
                }
            }
        },
        confirmButton = {
            TextButton({ Link.saveTask(task, title.trim(), notes.trim(), amount, emoji, repeat, auto); close() }, enabled = ok) {
                Text(if (task == null) "Post task" else "Save", fontWeight = FontWeight.Bold)
            }
        },
        dismissButton = { TextButton(close) { Text("Cancel", color = C.Dim) } },
    )
}

@Composable
fun ItemDialog(item: Item?, board: Board, close: () -> Unit) {
    val s = board.shared
    var name by remember { mutableStateOf(item?.name ?: "") }
    var desc by remember { mutableStateOf(item?.desc ?: "") }
    var price by remember { mutableStateOf(item?.price?.toString() ?: "") }
    var emoji by remember { mutableStateOf(item?.emoji ?: ITEM_EMOJI[0]) }
    var limited by remember { mutableStateOf(item?.stock != null) }
    var secret by remember { mutableStateOf(item?.secret ?: false) }
    var photoId by remember { mutableStateOf(item?.photoId) }
    var importing by remember { mutableStateOf(false) }
    val ctx = LocalContext.current
    val scope = rememberCoroutineScope()
    val picker = rememberLauncherForActivityResult(ActivityResultContracts.PickVisualMedia()) { uri ->
        if (uri != null) { importing = true; scope.launch { importPhoto(ctx, uri)?.let { photoId = it }; importing = false } }
    }
    // The stock field shows how many are left; it's stored as the total ever available.
    val sold = item?.let { board.sold(it.id) } ?: 0
    var left by remember { mutableStateOf(item?.let { board.stockLeft(it) }?.toString() ?: "1") }
    var confirmDelete by remember { mutableStateOf(false) }
    val p = price.toIntOrNull() ?: 0
    val ok = name.isNotBlank() && p in 1..MAX_AMOUNT && (!limited || left.toIntOrNull() != null) && (!secret || photoId != null)
    AlertDialog(
        onDismissRequest = close, containerColor = C.Panel,
        title = { Text(if (item == null) "New store item" else "Edit item") },
        text = {
            Form {
                Toggle("🎁 Secret reward", "Shows as a wrapped gift. They buy it blind and unwrap it to see your photo.", secret) {
                    secret = it
                    if (it && item == null) { limited = true; left = "1" }
                }
                if (secret) {
                    Box(
                        Modifier.fillMaxWidth().height(170.dp).clip(RoundedCornerShape(14.dp)).background(C.Panel2),
                        contentAlignment = Alignment.Center,
                    ) {
                        if (photoId != null) PhotoImage(photoId, Modifier.fillMaxWidth().height(170.dp))
                        else Text(if (importing) "Loading photo…" else "No photo yet", color = C.Dim)
                    }
                    GhostButton(if (photoId == null) "Pick the photo inside" else "Change photo", Modifier.fillMaxWidth(), C.Purple) {
                        picker.launch(PickVisualMediaRequest(ActivityResultContracts.PickVisualMedia.ImageOnly))
                    }
                }
                OutlinedTextField(name, { name = it.take(MAX_TITLE) }, Modifier.fillMaxWidth(),
                    label = { Text(if (secret) "Caption (revealed with the photo)" else "Reward name") }, singleLine = true, keyboardOptions = textCaps)
                OutlinedTextField(desc, { desc = it.take(MAX_NOTES) }, Modifier.fillMaxWidth(),
                    label = { Text(if (secret) "Hint they can see (optional)" else "Description (optional)") }, maxLines = 3, keyboardOptions = textCaps)
                NumberField(price, { price = it }, "Price (${s.currency})", Modifier.fillMaxWidth(), prefix = s.currencyEmoji)
                if (!secret) EmojiPicker(ITEM_EMOJI, emoji) { emoji = it }
                Toggle("Limited stock", "Sells out after a number of buys", limited) { limited = it }
                if (limited) NumberField(left, { left = it }, "How many left", Modifier.fillMaxWidth())
                if (item != null) TextButton({ if (confirmDelete) { Link.deleteItem(item); close() } else confirmDelete = true }) {
                    Text(if (confirmDelete) "Tap again to remove" else "Remove from store", color = C.Red)
                }
            }
        },
        confirmButton = {
            TextButton({
                val stock = if (limited) (left.toIntOrNull() ?: 0) + sold else null
                Link.saveItem(item, name.trim(), desc.trim(), p, if (secret) "🎁" else emoji, stock, secret, if (secret) photoId else null); close()
            }, enabled = ok) { Text(if (item == null) "Add to store" else "Save", fontWeight = FontWeight.Bold) }
        },
        dismissButton = { TextButton(close) { Text("Cancel", color = C.Dim) } },
    )
}

@Composable
fun BuyDialog(item: Item, board: Board, close: () -> Unit) {
    val s = board.shared
    val scope = rememberCoroutineScope()
    var err by remember { mutableStateOf<String?>(null) }
    AlertDialog(
        onDismissRequest = close, containerColor = C.Panel,
        icon = { if (item.secret) GiftBox(64.dp) else Text(item.emoji, fontSize = 40.sp) },
        title = { Text(if (item.secret) "Buy the secret reward?" else "Buy ${item.name}?") },
        text = {
            Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
                if (item.desc.isNotBlank()) Text(item.desc, color = C.Dim)
                Row { Text("Price", color = C.Dim, modifier = Modifier.weight(1f)); Money(item.price, s) }
                Row { Text("Wallet after", color = C.Dim, modifier = Modifier.weight(1f)); Money(board.balance - item.price, s, color = C.Text) }
                Text(if (item.secret) "You won't know what's inside until you unwrap it." else "${board.nameOf(Role.BOSS)} gets told to deliver it.", color = C.Dim, fontSize = 13.sp)
                err?.let { Text(it, color = C.Red) }
            }
        },
        confirmButton = {
            TextButton({ scope.launch { if (Link.buy(item.id)) close() else err = "Not enough in the wallet, or it sold out." } }) {
                Text("Buy for ${s.currencyEmoji} ${fmt(item.price)}", fontWeight = FontWeight.Bold)
            }
        },
        dismissButton = { TextButton(close) { Text("Not now", color = C.Dim) } },
    )
}

@Composable
fun AdjustDialog(bonus: Boolean, s: Shared, close: () -> Unit) {
    var amount by remember { mutableStateOf("") }
    var note by remember { mutableStateOf("") }
    val n = amount.toIntOrNull() ?: 0
    AlertDialog(
        onDismissRequest = close, containerColor = C.Panel,
        title = { Text(if (bonus) "Give a bonus" else "Deduct from wallet") },
        text = {
            Form {
                NumberField(amount, { amount = it }, "Amount (${s.currency})", Modifier.fillMaxWidth(), prefix = s.currencyEmoji)
                OutlinedTextField(note, { note = it.take(MAX_TITLE) }, Modifier.fillMaxWidth(), label = { Text("Reason (optional)") }, singleLine = true, keyboardOptions = textCaps)
            }
        },
        confirmButton = {
            TextButton({ Link.adjust(if (bonus) n else -n, note); close() }, enabled = n in 1..MAX_AMOUNT) {
                Text(if (bonus) "Give" else "Deduct", fontWeight = FontWeight.Bold)
            }
        },
        dismissButton = { TextButton(close) { Text("Cancel", color = C.Dim) } },
    )
}

@Composable
fun RejectDialog(c: Claim, close: () -> Unit) {
    var note by remember { mutableStateOf("") }
    AlertDialog(
        onDismissRequest = close, containerColor = C.Panel,
        title = { Text("Send back \"${c.title}\"?") },
        text = {
            Form {
                Text("It goes back on their to-do list, unpaid.", color = C.Dim)
                OutlinedTextField(note, { note = it.take(MAX_TITLE) }, Modifier.fillMaxWidth(), label = { Text("What's missing? (optional)") }, singleLine = true, keyboardOptions = textCaps)
            }
        },
        confirmButton = { TextButton({ Link.reject(c, note); close() }) { Text("Send back", color = C.Red, fontWeight = FontWeight.Bold) } },
        dismissButton = { TextButton(close) { Text("Cancel", color = C.Dim) } },
    )
}

@Composable
fun RefundDialog(p: Purchase, s: Shared, close: () -> Unit) {
    var note by remember { mutableStateOf("") }
    AlertDialog(
        onDismissRequest = close, containerColor = C.Panel,
        title = { Text("Refund ${p.name}?") },
        text = {
            Form {
                Text("${s.currencyEmoji} ${fmt(p.price)} goes back to the wallet.", color = C.Dim)
                OutlinedTextField(note, { note = it.take(MAX_TITLE) }, Modifier.fillMaxWidth(), label = { Text("Reason (optional)") }, singleLine = true, keyboardOptions = textCaps)
            }
        },
        confirmButton = { TextButton({ Link.refund(p, note); close() }) { Text("Refund", fontWeight = FontWeight.Bold) } },
        dismissButton = { TextButton(close) { Text("Cancel", color = C.Dim) } },
    )
}

@Composable
fun SettingsDialog(board: Board, role: Role, code: String, close: () -> Unit) {
    val ctx = LocalContext.current
    val s = board.shared
    var name by remember { mutableStateOf(Link.myName) }
    var cur by remember { mutableStateOf(s.currency) }
    var curEmoji by remember { mutableStateOf(s.currencyEmoji) }
    var confirmUnlink by remember { mutableStateOf(false) }
    val demo = code == "DEMO"
    AlertDialog(
        onDismissRequest = close, containerColor = C.Panel,
        title = { Text("Settings") },
        text = {
            Form {
                Text("LINK CODE", color = C.Dim, fontSize = 12.sp, fontWeight = FontWeight.Bold)
                Text(if (demo) "Demo mode (pretend partner)" else LinkCode.pretty(code), color = C.Text, fontSize = 18.sp, fontWeight = FontWeight.Bold)
                if (!demo) Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    SmallButton("Send code", C.Purple, filled = true) { shareCode(ctx, code) }
                    SmallButton("Copy", C.Purple) { copy(ctx, LinkCode.pretty(code)) }
                }
                OutlinedTextField(name, { name = it.take(20) }, Modifier.fillMaxWidth().padding(top = 6.dp), label = { Text("Your name") }, singleLine = true)
                Text("MONEY", color = C.Dim, fontSize = 12.sp, fontWeight = FontWeight.Bold)
                OutlinedTextField(cur, { cur = it.take(16) }, Modifier.fillMaxWidth(), label = { Text("Currency name") }, singleLine = true)
                EmojiPicker(CURRENCY_EMOJI, curEmoji) { curEmoji = it }
                Text("SIDE", color = C.Dim, fontSize = 12.sp, fontWeight = FontWeight.Bold, modifier = Modifier.padding(top = 4.dp))
                Text(if (role == Role.BOSS) "You set the tasks and run the store." else "You do the tasks and shop.", color = C.Text, fontSize = 14.sp)
                GhostButton(if (role == Role.BOSS) "Switch to doing tasks" else "Switch to setting tasks", Modifier.fillMaxWidth()) { Link.switchSide(); close() }
                GhostButton(if (confirmUnlink) "Tap again: wipe this phone and unlink" else if (demo) "Leave demo" else "Unlink this phone", Modifier.fillMaxWidth(), C.Red) {
                    if (confirmUnlink || demo) { Link.unlink(); close() } else confirmUnlink = true
                }
            }
        },
        confirmButton = {
            TextButton({
                if (name.trim() != Link.myName) Link.rename(name)
                if (cur.trim() != s.currency || curEmoji != s.currencyEmoji) Link.setCurrency(cur, curEmoji)
                close()
            }) { Text("Save", fontWeight = FontWeight.Bold) }
        },
        dismissButton = { TextButton(close) { Text("Close", color = C.Dim) } },
    )
}
