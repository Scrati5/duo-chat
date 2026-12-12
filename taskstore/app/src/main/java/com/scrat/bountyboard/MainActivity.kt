package com.scrat.bountyboard

import android.os.Bundle
import android.util.Log
import androidx.activity.ComponentActivity
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import com.scrat.bountyboard.data.Link
import com.scrat.bountyboard.data.Role
import com.scrat.bountyboard.ui.AppRoot
import com.scrat.bountyboard.ui.BountyTheme
import com.scrat.bountyboard.ui.DemoHooks

class MainActivity : ComponentActivity() {
    override fun onCreate(savedInstanceState: Bundle?) {
        enableEdgeToEdge()
        super.onCreate(savedInstanceState)
        // Emulator self-test hooks: --ez demo true [--es role boss|earner] [--es screen tasks|store|wallet|newtask|newitem|buy|settings]
        if (intent.getBooleanExtra("demo", false)) {
            Link.startDemo(if (intent.getStringExtra("role") == "boss") Role.BOSS else Role.EARNER, intent.getStringExtra("name") ?: "Sam")
            DemoHooks.screen = intent.getStringExtra("screen")
            Log.i("BNTYTEST", "demo start role=${intent.getStringExtra("role")} screen=${DemoHooks.screen}")
        }
        setContent { BountyTheme { AppRoot() } }
    }

    override fun onStart() { super.onStart(); inForeground = true; Link.startSync() }
    override fun onStop() { super.onStop(); inForeground = false; Link.stopSync() }

    companion object { @Volatile var inForeground = false }
}
