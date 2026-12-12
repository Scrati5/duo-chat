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
            Demo.seed(intent.getStringExtra("health") ?: "high")
        }
        intent?.getStringExtra("tab")?.let { tab.value = it }
        if (Repo.state.value.settings.onboarded) {
            Repo.ensureToday()
            if (!Repo.demo) Reminders.schedule(this)
        }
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
        if (Repo.state.value.settings.onboarded) Repo.ensureToday()
    }

    fun askNotifications() {
        if (Build.VERSION.SDK_INT >= 33 && !Reminders.canPost(this)) permLauncher.launch(Manifest.permission.POST_NOTIFICATIONS)
        else Reminders.schedule(this)
    }
}
