package com.scrat.partnersincrime

import android.os.Bundle
import android.util.Log
import androidx.activity.ComponentActivity
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import androidx.activity.viewModels
import com.scrat.partnersincrime.data.Crew
import com.scrat.partnersincrime.data.Role
import com.scrat.partnersincrime.ui.AppRoot
import com.scrat.partnersincrime.ui.MainViewModel
import com.scrat.partnersincrime.ui.PicTheme
import com.scrat.partnersincrime.ui.hud.HudTest

class MainActivity : ComponentActivity() {
    private val vm: MainViewModel by viewModels()

    override fun onCreate(savedInstanceState: Bundle?) {
        enableEdgeToEdge()
        super.onCreate(savedInstanceState)
        // Emulator self-test hooks: --ez demo true [--es role giver|doer] [--es screen log|new|banner|sheet|jackpot]
        if (intent.getBooleanExtra("demo", false)) {
            vm.startDemo(if (intent.getStringExtra("role") == "giver") Role.GIVER else Role.DOER, intent.getStringExtra("name") ?: "Sam")
            HudTest.screen = intent.getStringExtra("screen")
            Log.i("PICTEST", "demo start screen=${HudTest.screen}")
        }
        setContent { PicTheme { AppRoot(vm) } }
    }

    override fun onStart() { super.onStart(); inForeground = true; Crew.startSync() }
    override fun onStop() { super.onStop(); inForeground = false; Crew.stopSync() }

    companion object { @Volatile var inForeground = false }
}
