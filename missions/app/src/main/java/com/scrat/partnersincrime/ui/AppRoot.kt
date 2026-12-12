package com.scrat.partnersincrime.ui

import android.Manifest
import android.content.ClipData
import android.content.ClipboardManager
import android.content.Context
import android.content.pm.PackageManager
import android.os.Build
import android.widget.Toast
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.background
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
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.text.input.PasswordVisualTransformation
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.core.content.ContextCompat
import com.scrat.partnersincrime.data.FirebaseSetup
import com.scrat.partnersincrime.data.PairState
import com.scrat.partnersincrime.ui.hud.HudScreen
import com.scrat.partnersincrime.ui.missions.HudPrimaryButton
import com.scrat.partnersincrime.ui.missions.HudSecondaryButton
import kotlinx.coroutines.launch

@Composable
fun AppRoot(vm: MainViewModel) {
    val repo by vm.repo.collectAsState()
    val uid by vm.uid.collectAsState()
    val pair by vm.pair.collectAsState()
    Box(Modifier.fillMaxSize().background(Hud.Bg)) {
        when {
            repo == null -> SetupScreen(vm)
            uid == null -> AuthScreen(vm)
            pair is PairState.Loading -> Loading()
            pair is PairState.Unpaired -> PairScreen(vm, (pair as PairState.Unpaired))
            pair is PairState.Paired -> WithPermissions(vm) { HudScreen(vm, (pair as PairState.Paired).couple) }
        }
    }
}

@Composable
private fun Loading() = Box(Modifier.fillMaxSize(), contentAlignment = Alignment.Center) { CircularProgressIndicator(color = Hud.Gold) }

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
    Text(sub, color = Hud.Dim, fontSize = 15.sp, modifier = Modifier.padding(top = 4.dp, bottom = 20.dp))
}

@Composable
private fun Screen(content: @Composable () -> Unit) {
    Column(
        Modifier.fillMaxSize().safeDrawingPadding().imePadding().verticalScroll(rememberScrollState()).padding(24.dp),
        verticalArrangement = Arrangement.spacedBy(12.dp),
    ) { content() }
}

@Composable
private fun SetupScreen(vm: MainViewModel) {
    val ctx = LocalContext.current
    var code by remember { mutableStateOf("") }
    var err by remember { mutableStateOf<String?>(null) }
    Screen {
        Spacer(Modifier.height(24.dp))
        Title("Missions for two. Rewards worth doing them for.")
        Text("CONNECT YOUR BACKEND", style = Hud.label(12, Hud.Text))
        Text(
            "Both phones sync through a free Firebase project. Paste a setup code from your partner, or the contents of a " +
                "google-services.json. A Duo setup code works too.",
            color = Hud.Dim, fontSize = 14.sp,
        )
        OutlinedTextField(code, { code = it; err = null }, Modifier.fillMaxWidth(), label = { Text("Setup code or google-services.json") }, minLines = 3, maxLines = 6)
        err?.let { Text(it, color = Hud.Red, fontSize = 13.sp) }
        HudPrimaryButton("Connect", enabled = code.isNotBlank()) { err = vm.applySetup(code) }
        TextButton({ copyText(ctx, "Firestore rules", FirebaseSetup.RULES) }) { Text("Copy the Firestore rules to publish", color = Hud.Blue) }
        Spacer(Modifier.height(8.dp))
        HudSecondaryButton("Try the demo first") { vm.startDemo() }
        Text("Demo runs offline with a pretend partner, so you can see the map and missions right away.", color = Hud.Dim, fontSize = 12.sp)
    }
}

@Composable
private fun AuthScreen(vm: MainViewModel) {
    val repo by vm.repo.collectAsState()
    val scope = rememberCoroutineScope()
    var signUp by remember { mutableStateOf(false) }
    var name by remember { mutableStateOf("") }
    var email by remember { mutableStateOf("") }
    var pass by remember { mutableStateOf("") }
    var busy by remember { mutableStateOf(false) }
    var msg by remember { mutableStateOf<String?>(null) }
    Screen {
        Spacer(Modifier.height(24.dp))
        Title(if (signUp) "Create your account" else "Sign in. Duo accounts work here too.")
        if (signUp) OutlinedTextField(name, { name = it }, Modifier.fillMaxWidth(), label = { Text("Your name") }, singleLine = true)
        OutlinedTextField(email, { email = it }, Modifier.fillMaxWidth(), label = { Text("Email") }, singleLine = true, keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Email))
        OutlinedTextField(pass, { pass = it }, Modifier.fillMaxWidth(), label = { Text("Password (6+ characters)") }, singleLine = true, visualTransformation = PasswordVisualTransformation(), keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Password))
        msg?.let { Text(it, color = Hud.Red, fontSize = 13.sp) }
        HudPrimaryButton(if (busy) "..." else if (signUp) "Sign up" else "Sign in", enabled = !busy && email.isNotBlank() && pass.length >= 6 && (!signUp || name.isNotBlank())) {
            busy = true; msg = null
            scope.launch {
                try { if (signUp) repo?.signUp(name, email, pass) else repo?.signIn(email, pass) } catch (e: Exception) { msg = e.message }
                busy = false
            }
        }
        TextButton({ signUp = !signUp; msg = null }) { Text(if (signUp) "Have an account? Sign in" else "New here? Create an account", color = Hud.Blue) }
        if (!signUp) TextButton({
            scope.launch { msg = try { repo?.sendPasswordReset(email); "Reset email sent." } catch (e: Exception) { e.message } }
        }) { Text("Forgot password", color = Hud.Dim) }
    }
}

@Composable
private fun PairScreen(vm: MainViewModel, st: PairState.Unpaired) {
    val repo by vm.repo.collectAsState()
    val ctx = LocalContext.current
    val scope = rememberCoroutineScope()
    var email by remember { mutableStateOf("") }
    var busy by remember { mutableStateOf(false) }
    var msg by remember { mutableStateOf<String?>(null) }
    Screen {
        Spacer(Modifier.height(24.dp))
        Title("Recruit your partner")
        Text("Signed in as ${st.me.name} (${st.me.email}).", color = Hud.Dim, fontSize = 14.sp)
        Text(
            "Have your partner install the app and sign up on the same backend (send them the setup code below), then enter their email. " +
                "Only one of you needs to do this.",
            color = Hud.Text, fontSize = 15.sp,
        )
        OutlinedTextField(email, { email = it; msg = null }, Modifier.fillMaxWidth(), label = { Text("Partner's email") }, singleLine = true, keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Email))
        msg?.let { Text(it, color = Hud.Red, fontSize = 13.sp) }
        HudPrimaryButton(if (busy) "..." else "Pair up", enabled = !busy && email.contains('@')) {
            busy = true
            scope.launch {
                try { repo?.pairWith(st.me, email) } catch (e: Exception) {
                    msg = if (e.message?.contains("PERMISSION_DENIED") == true) "Firestore refused. Publish the rules (button below) first." else e.message
                }
                busy = false
            }
        }
        HudSecondaryButton("Copy setup code for partner") { FirebaseSetup.currentShareCode(ctx)?.let { copyText(ctx, "Setup code", it) } }
        TextButton({ copyText(ctx, "Firestore rules", FirebaseSetup.RULES) }) { Text("Copy Firestore rules", color = Hud.Blue) }
        TextButton({ repo?.signOut() }) { Text("Sign out", color = Hud.Dim) }
    }
}

fun copyText(ctx: Context, label: String, text: String) {
    (ctx.getSystemService(Context.CLIPBOARD_SERVICE) as ClipboardManager).setPrimaryClip(ClipData.newPlainText(label, text))
    Toast.makeText(ctx, "$label copied", Toast.LENGTH_SHORT).show()
}
