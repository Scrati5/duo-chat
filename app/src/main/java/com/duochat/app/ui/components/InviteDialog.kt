package com.duochat.app.ui.components

import android.content.Intent
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.text.selection.SelectionContainer
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.remember
import androidx.compose.ui.platform.LocalClipboardManager
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.AnnotatedString
import androidx.compose.ui.unit.dp
import com.duochat.app.data.FirebaseSetup

@Composable
fun InviteDialog(onDismiss: () -> Unit) {
    val ctx = LocalContext.current
    val clipboard = LocalClipboardManager.current
    val code = remember { FirebaseSetup.currentShareCode(ctx) }
    val message = "Join me on Duo! Install the app, and if it asks for a setup code, paste this:\n\n$code"

    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text("Invite someone") },
        text = {
            Column(verticalArrangement = Arrangement.spacedBy(12.dp)) {
                Text(
                    "Send them the Duo APK. If their app asks for a setup code, they paste the code below. " +
                        "Once they sign up they'll show up in your chat list.",
                    style = MaterialTheme.typography.bodyMedium,
                )
                if (code != null) {
                    SelectionContainer {
                        Text(code, style = MaterialTheme.typography.bodySmall)
                    }
                }
            }
        },
        confirmButton = {
            TextButton(onClick = {
                val send = Intent(Intent.ACTION_SEND).apply {
                    type = "text/plain"
                    putExtra(Intent.EXTRA_TEXT, message)
                }
                ctx.startActivity(Intent.createChooser(send, "Share invite"))
            }) { Text("Share") }
        },
        dismissButton = {
            TextButton(onClick = {
                if (code != null) clipboard.setText(AnnotatedString(code))
                onDismiss()
            }) { Text("Copy code") }
        },
    )
}
