package com.scrat.lovequests

import android.Manifest
import android.os.Build
import android.os.Bundle
import android.util.Log
import androidx.activity.ComponentActivity
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.runtime.mutableStateOf
import com.scrat.lovequests.notify.Reminders
import com.scrat.lovequests.ui.AppRoot
import com.scrat.lovequests.ui.LoveTheme

class MainActivity : ComponentActivity() {
    private val tab = mutableStateOf("today")
    private val permLauncher = registerForActivityResult(ActivityResultContracts.RequestPermission()) { ok ->
        Log.i("LQTEST", "notification permission granted=$ok")
        Reminders.schedule(this)
    }

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        enableEdgeToEdge()
        Repo.init(this)
        Reminders.channels(this)
        var startScreen: String? = null
        if (intent?.getBooleanExtra("demo", false) == true) {
            startScreen = intent.getStringExtra("screen") ?: "today"
            Demo.seed(intent.getStringExtra("health") ?: "high", viewer = startScreen == "viewer")
        }
        intent?.getStringExtra("tab")?.let { tab.value = it }
        intent?.getStringExtra("linktest")?.let { Sync.selfTest(it); tab.value = "partner" }
        if (Repo.state.value.settings.onboarded && !Repo.state.value.settings.viewer) {
            Repo.ensureToday()
            if (!Repo.demo) Reminders.schedule(this)
        }
        if (!Repo.demo) Sync.schedule()
        setContent {
            LoveTheme {
                AppRoot(
                    tab = tab,
                    demoScreen = startScreen,
                    askNotifications = { askNotifications() },
                )
            }
        }
    }

    override fun onNewIntent(intent: android.content.Intent) {
        super.onNewIntent(intent)
        intent.getStringExtra("tab")?.let { tab.value = it }
    }

    override fun onResume() {
        super.onResume()
        val st = Repo.state.value.settings
        if (st.onboarded && !st.viewer) Repo.ensureToday()
    }

    override fun onStart() {
        super.onStart()
        if (!Repo.demo) Sync.startSync()
    }

    override fun onStop() {
        super.onStop()
        Sync.stopSync()
    }

    fun askNotifications() {
        if (Build.VERSION.SDK_INT >= 33 && !Reminders.canPost(this)) permLauncher.launch(Manifest.permission.POST_NOTIFICATIONS)
        else Reminders.schedule(this)
    }
}
