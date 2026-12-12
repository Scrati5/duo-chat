package com.scrat.fitroom.ui

import android.content.ClipData
import android.content.ClipboardManager
import android.content.Context
import android.content.Intent
import android.widget.Toast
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
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.grid.GridCells
import androidx.compose.foundation.lazy.grid.LazyVerticalGrid
import androidx.compose.foundation.lazy.grid.GridItemSpan
import androidx.compose.foundation.lazy.grid.items
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Add
import androidx.compose.material.icons.filled.ContentCopy
import androidx.compose.material.icons.filled.Link
import androidx.compose.material.icons.filled.LinkOff
import androidx.compose.material.icons.filled.Share
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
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
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.scrat.fitroom.data.Gender
import com.scrat.fitroom.data.LinkCode
import com.scrat.fitroom.data.Store

@Composable
fun HomeScreen(open: (Screen) -> Unit) {
    val data = liveData()
    val code by Store.code.collectAsState()
    val online by Store.online.collectAsState()
    val partner by Store.partnerSeen.collectAsState()
    val status by Store.status.collectAsState()
    val ctx = LocalContext.current
    var joining by remember { mutableStateOf(false) }
    var adding by remember { mutableStateOf(false) }
    var confirmUnlink by remember { mutableStateOf(false) }

    LazyVerticalGrid(
        columns = GridCells.Fixed(2),
        modifier = Modifier.fillMaxSize().statusBarsPadding().navigationBarsPadding(),
        contentPadding = androidx.compose.foundation.layout.PaddingValues(16.dp),
        horizontalArrangement = Arrangement.spacedBy(12.dp),
        verticalArrangement = Arrangement.spacedBy(12.dp),
    ) {
        item(span = { GridItemSpan(2) }) {
            Text("Fit Room", fontSize = 30.sp, fontWeight = FontWeight.Black, color = Color.White)
        }
        item(span = { GridItemSpan(2) }) {
            Column(
                Modifier.fillMaxWidth().clip(RoundedCornerShape(20.dp))
                    .background(Brush.linearGradient(listOf(Color(0xFF3A2445), Color(0xFF2A1F35))))
                    .padding(16.dp),
            ) {
                Row(verticalAlignment = Alignment.CenterVertically) {
                    Box(Modifier.size(9.dp).clip(CircleShape).background(if (Store.isDemo) Warn else if (online) Good else TextDim))
                    Spacer(Modifier.width(8.dp))
                    Text(
                        when {
                            Store.isDemo -> "Demo mode (offline)"
                            partner -> "Linked: changes show up on both phones"
                            else -> "Link code: enter it on the other phone"
                        },
                        color = TextDim, fontSize = 13.sp,
                    )
                }
                Spacer(Modifier.height(8.dp))
                Text(LinkCode.pretty(code), fontFamily = FontFamily.Monospace, fontSize = 20.sp, fontWeight = FontWeight.Bold, color = Color.White, maxLines = 1, softWrap = false)
                if (status.isNotEmpty()) Text(status, color = Warn, fontSize = 12.sp)
                Row(horizontalArrangement = Arrangement.spacedBy(4.dp), verticalAlignment = Alignment.CenterVertically) {
                    IconButton(onClick = { share(ctx, code) }) { Icon(Icons.Default.Share, "Share code", tint = Accent) }
                    IconButton(onClick = { copy(ctx, code) }) { Icon(Icons.Default.ContentCopy, "Copy code", tint = Accent) }
                    Spacer(Modifier.weight(1f))
                    Button(onClick = { joining = true }) { Icon(Icons.Default.Link, null); Spacer(Modifier.width(6.dp)); Text("Enter code") }
                }
                if (partner && !Store.isDemo) TextButton(onClick = { confirmUnlink = true }) {
                    Icon(Icons.Default.LinkOff, null, Modifier.size(16.dp)); Spacer(Modifier.width(4.dp)); Text("Unlink this phone", fontSize = 12.sp)
                }
            }
        }
        item(span = { GridItemSpan(2) }) {
            Text("Avatars", color = TextDim, fontSize = 14.sp, fontWeight = FontWeight.SemiBold, modifier = Modifier.padding(top = 4.dp))
        }
        val avatars = data.liveAvatars
        val tallest = avatars.maxOfOrNull { it.body.heightCm } ?: 180f
        items(avatars, key = { it.id }) { a ->
            Column(
                Modifier.clip(RoundedCornerShape(20.dp)).background(Panel).clickable { open(Screen.Dress(a.id)) }.padding(10.dp),
                horizontalAlignment = Alignment.CenterHorizontally,
            ) {
                Box(Modifier.fillMaxWidth().height(300.dp)) {
                    AvatarView(a, data.outfit(a.id), data, Modifier.fillMaxSize(), scaleCmOverride = null)
                }
                Text(a.name.ifBlank { a.gender.label }, fontWeight = FontWeight.Bold, color = Color.White, fontSize = 17.sp)
                val n = data.wardrobe(a.id).size
                Text("${a.gender.label} · $n item${if (n == 1) "" else "s"}", color = TextDim, fontSize = 12.sp)
            }
        }
        item {
            Column(
                Modifier.height(360.dp).clip(RoundedCornerShape(20.dp)).background(Panel2).clickable { adding = true },
                horizontalAlignment = Alignment.CenterHorizontally, verticalArrangement = Arrangement.Center,
            ) {
                Icon(Icons.Default.Add, null, tint = Accent, modifier = Modifier.size(40.dp))
                Text("New avatar", color = Color.White)
            }
        }
        item(span = { GridItemSpan(2) }) {
            Text(
                "Tip: photograph clothes laid flat, front up, on a plain floor or bed, shooting straight down. " +
                    "The size label sets the real scale; the photo supplies the shape.",
                color = TextDim, fontSize = 12.sp, modifier = Modifier.padding(vertical = 8.dp),
            )
        }
        if (tallest < 0) item { Spacer(Modifier) }
    }

    if (joining) JoinDialog(dismiss = { joining = false })
    if (adding) AlertDialog(
        onDismissRequest = { adding = false },
        title = { Text("New avatar") },
        text = { Text("Each avatar has its own wardrobe and measurements.") },
        confirmButton = { TextButton(onClick = { adding = false; open(Screen.Edit(Store.addAvatar(Gender.FEMALE, "New her"))) }) { Text("Female") } },
        dismissButton = { TextButton(onClick = { adding = false; open(Screen.Edit(Store.addAvatar(Gender.MALE, "New him"))) }) { Text("Male") } },
    )
    if (confirmUnlink) AlertDialog(
        onDismissRequest = { confirmUnlink = false },
        title = { Text("Unlink this phone?") },
        text = { Text("This phone gets a new code and stops syncing. Everything already here stays.") },
        confirmButton = { TextButton(onClick = { confirmUnlink = false; Store.unlink() }) { Text("Unlink") } },
        dismissButton = { TextButton(onClick = { confirmUnlink = false }) { Text("Cancel") } },
    )
}

@Composable
private fun JoinDialog(dismiss: () -> Unit) {
    var text by remember { mutableStateOf("") }
    var err by remember { mutableStateOf(false) }
    val ctx = LocalContext.current
    AlertDialog(
        onDismissRequest = dismiss,
        title = { Text("Link with the other phone") },
        text = {
            Column {
                Text("Type or paste the code shown on the other phone. Both phones then share avatars, wardrobes and outfits.", color = TextDim, fontSize = 13.sp)
                Spacer(Modifier.height(8.dp))
                OutlinedTextField(text, { text = it; err = false }, singleLine = true, isError = err, placeholder = { Text("ABCD-EFGH-JKMN-PQRS") })
                if (err) Text("That isn't a 16-character code", color = Bad, fontSize = 12.sp)
                TextButton(onClick = {
                    val cm = ctx.getSystemService(Context.CLIPBOARD_SERVICE) as ClipboardManager
                    text = cm.primaryClip?.getItemAt(0)?.coerceToText(ctx)?.toString() ?: text
                }) { Text("Paste") }
            }
        },
        confirmButton = { TextButton(onClick = { if (Store.join(text)) { Toast.makeText(ctx, "Linked. Syncing…", Toast.LENGTH_SHORT).show(); dismiss() } else err = true }) { Text("Link") } },
        dismissButton = { TextButton(onClick = dismiss) { Text("Cancel") } },
    )
}

private fun share(ctx: Context, code: String) {
    val i = Intent(Intent.ACTION_SEND).setType("text/plain").putExtra(Intent.EXTRA_TEXT, "Fit Room link code: ${LinkCode.pretty(code)}")
    ctx.startActivity(Intent.createChooser(i, "Share link code"))
}

private fun copy(ctx: Context, code: String) {
    val cm = ctx.getSystemService(Context.CLIPBOARD_SERVICE) as ClipboardManager
    cm.setPrimaryClip(ClipData.newPlainText("Fit Room code", LinkCode.pretty(code)))
    Toast.makeText(ctx, "Code copied", Toast.LENGTH_SHORT).show()
}
