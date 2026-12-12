package com.scrat.partnersincrime

import android.os.Bundle
import android.util.Log
import androidx.activity.ComponentActivity
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import androidx.activity.viewModels
import com.scrat.partnersincrime.ui.AppRoot
import com.scrat.partnersincrime.ui.MainViewModel
import com.scrat.partnersincrime.ui.PicTheme
import com.scrat.partnersincrime.ui.hud.HudTest

class MainActivity : ComponentActivity() {
    private val vm: MainViewModel by viewModels()

    override fun onCreate(savedInstanceState: Bundle?) {
        enableEdgeToEdge()
        super.onCreate(savedInstanceState)
        // Emulator self-test hooks: --ez demo true [--es screen log|new|banner|sheet]
        if (intent.getBooleanExtra("demo", false)) {
            vm.startDemo()
            HudTest.screen = intent.getStringExtra("screen")
            Log.i("PICTEST", "demo start screen=${HudTest.screen}")
        }
        setContent { PicTheme { AppRoot(vm) } }
    }

    override fun onStart() { super.onStart(); inForeground = true }
    override fun onStop() { super.onStop(); inForeground = false }

    companion object { @Volatile var inForeground = false }
}
