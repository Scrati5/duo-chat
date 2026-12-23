package com.scrat.plottwist

import android.graphics.Color
import android.os.Bundle
import android.util.Log
import androidx.activity.ComponentActivity
import androidx.activity.SystemBarStyle
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import com.scrat.plottwist.data.*
import com.scrat.plottwist.ui.*

class MainActivity : ComponentActivity() {
    override fun onCreate(b: Bundle?) {
        super.onCreate(b)
        enableEdgeToEdge(SystemBarStyle.dark(Color.TRANSPARENT), SystemBarStyle.dark(Color.TRANSPARENT))
        val demo = intent.getStringExtra("screen")
        val start = if (demo != null) demo(demo) else null
        setContent { PlotTwistTheme { AppRoot(start) } }
    }

    override fun onStop() { super.onStop(); Repo.flush() }

    /** Used by the emulator self-test and for screenshots. Nothing is saved. */
    private fun demo(screen: String): Route {
        val s0 = intent.getIntExtra("show", 1)
        if (intent.getBooleanExtra("kit", false)) com.scrat.plottwist.live.Kit.start(this, listOf(com.scrat.plottwist.live.Kit.Piece.VOICE, com.scrat.plottwist.live.Kit.Piece.MOUTH))
        val s = intent.getIntExtra("show", 2).let { n -> Repo.catalog.firstOrNull { it.pack == n } ?: Repo.catalog[0] }
        Repo.demo(AppState(plays = Repo.catalog.take(4).associate { it.id to Engine.start(it, 1) }, liked = setOf("s3")))
        Log.i("PTTEST", "screen $screen")
        return when (screen) {
            "original" -> Route.Original("%02d".format(s0))
            "cinema" -> { if (intent.hasExtra("say") || intent.hasExtra("decide")) com.scrat.plottwist.live.Brain.patience = 150_000; com.scrat.plottwist.live.Brain.script = intent.getStringExtra("reply"); Route.Cinema("%02d".format(s0), intent.getBooleanExtra("ask", false), intent.getStringExtra("say"), intent.getBooleanExtra("quick", false), intent.getStringExtra("decide")) }
            "detail" -> Route.Detail(s.id)
            "player" -> Route.Player(s.id, typed = intent.getStringExtra("typed"))
            "choice" -> Route.Player(s.id, atChoice = true)
            "editor" -> { val c = newShow(s).copy(title = "The Lighthouse Pact"); Repo.saveShow(c); Route.Editor(c.id) }
            "create" -> Route.Tabs(1); "library" -> Route.Tabs(2); "settings" -> Route.Tabs(3)
            else -> Route.Tabs(0)
        }
    }
}
