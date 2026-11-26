package com.duochat.app.ui.setup

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.safeDrawingPadding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.Button
import androidx.compose.material3.Card
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalClipboardManager
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import com.duochat.app.data.FirebaseSetup

@Composable
fun SetupScreen(onConnected: () -> Unit) {
    val ctx = LocalContext.current
    val clipboard = LocalClipboardManager.current
    var input by rememberSaveable { mutableStateOf("") }
    var error by rememberSaveable { mutableStateOf<String?>(null) }

    Column(
        modifier = Modifier
            .fillMaxSize()
            .safeDrawingPadding()
            .verticalScroll(rememberScrollState())
            .padding(24.dp),
        verticalArrangement = Arrangement.spacedBy(16.dp),
    ) {
        Text("Welcome to Duo", style = MaterialTheme.typography.headlineMedium, fontWeight = FontWeight.Bold)
        Text(
            "Duo needs a Firebase project to sign you in and deliver messages. " +
                "If someone already set it up, paste the setup code they sent you. " +
                "Otherwise paste the contents of your google-services.json.",
            style = MaterialTheme.typography.bodyMedium,
        )
        Card(Modifier.fillMaxWidth()) {
            Column(Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(6.dp)) {
                Text("Setting up Firebase (one time)", style = MaterialTheme.typography.titleSmall)
                Text(
                    "1. console.firebase.google.com: create a project.\n" +
                        "2. Authentication: enable Email/Password.\n" +
                        "3. Firestore Database: create it, then paste the rules from the README.\n" +
                        "4. Project settings: add an Android app with package com.duochat.app and download google-services.json.",
                    style = MaterialTheme.typography.bodySmall,
                )
            }
        }
        OutlinedTextField(
            value = input,
            onValueChange = { input = it; error = null },
            label = { Text("Setup code or google-services.json") },
            modifier = Modifier.fillMaxWidth().heightIn(min = 140.dp),
            isError = error != null,
            supportingText = { error?.let { Text(it) } },
        )
        TextButton(onClick = { clipboard.getText()?.text?.let { input = it; error = null } }) {
            Text("Paste from clipboard")
        }
        Button(
            onClick = {
                val err = FirebaseSetup.apply(ctx, input)
                if (err == null) onConnected() else error = err
            },
            enabled = input.isNotBlank(),
            modifier = Modifier.fillMaxWidth(),
        ) { Text("Connect") }
    }
}
