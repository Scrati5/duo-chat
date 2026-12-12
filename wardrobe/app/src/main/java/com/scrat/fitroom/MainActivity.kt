package com.scrat.fitroom

import android.os.Bundle
import android.util.Log
import androidx.activity.ComponentActivity
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import com.scrat.fitroom.data.Store
import com.scrat.fitroom.ui.AppRoot
import com.scrat.fitroom.ui.Demo
import com.scrat.fitroom.ui.FitTheme

class MainActivity : ComponentActivity() {
    override fun onCreate(savedInstanceState: Bundle?) {
        enableEdgeToEdge()
        super.onCreate(savedInstanceState)
        // Emulator self-test hooks: --ez demo true [--es screen home|dress|edit|hair|add|fit]
        if (intent.getBooleanExtra("demo", false)) {
            Store.startDemo()
            Demo.seed(this)
            Demo.screen = intent.getStringExtra("screen") ?: "home"
            Log.i("FITTEST", "demo start screen=${Demo.screen}")
        }
        setContent { FitTheme { AppRoot() } }
    }

    override fun onStart() { super.onStart(); inForeground = true; Store.startSync() }
    override fun onStop() { super.onStop(); inForeground = false; Store.stopSync() }

    companion object { @Volatile var inForeground = false }
}
