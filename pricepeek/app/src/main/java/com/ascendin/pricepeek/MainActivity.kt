package com.ascendin.pricepeek

import android.annotation.SuppressLint
import android.app.Activity
import android.content.Context
import android.content.Intent
import android.graphics.Color
import android.graphics.Typeface
import android.graphics.drawable.GradientDrawable
import android.net.Uri
import android.os.Bundle
import android.provider.Settings
import android.util.Log
import android.view.Gravity
import android.widget.FrameLayout
import android.widget.LinearLayout
import android.widget.ScrollView
import android.widget.Switch
import android.widget.TextView
import kotlinx.coroutines.MainScope
import kotlinx.coroutines.async
import kotlinx.coroutines.awaitAll
import kotlinx.coroutines.cancel
import kotlinx.coroutines.launch

@SuppressLint("SetTextI18n", "UseSwitchCompatOrMaterialCode")
class MainActivity : Activity() {
    private val scope = MainScope()
    private lateinit var status: TextView
    private fun d(v: Int) = (v * resources.displayMetrics.density).toInt()

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        val prefs = getSharedPreferences("pp", Context.MODE_PRIVATE)
        if (intent.getBooleanExtra("overlay_autotest", false)) prefs.edit().putBoolean("autotest", true).apply()

        val col = LinearLayout(this).apply { orientation = LinearLayout.VERTICAL; setPadding(d(22), d(28), d(22), d(28)) }
        col.addView(t("$  PricePeek", 30f, C.ORANGE, true))
        col.addView(t("Is it cheaper on Temu or Amazon? Tap the floating \$ bubble on a product page to find out.", 16f, C.DIM).apply { setPadding(0, d(6), 0, d(18)) })

        status = t("", 17f, C.TEXT, true).apply { setPadding(d(16), d(14), d(16), d(14)) }
        col.addView(status)

        col.addView(button("Turn on the bubble") { startActivity(Intent(Settings.ACTION_ACCESSIBILITY_SETTINGS)) }, lp(14))
        col.addView(t("Accessibility → Installed apps → PricePeek bubble → On.", 14f, C.DIM).apply { setPadding(d(4), d(6), 0, 0) })
        col.addView(t("If it's greyed out (\"Restricted setting\"): open App info below, tap ⋮ in the top corner → Allow restricted settings, then try again. Android does that to every app installed from a file.", 14f, C.DIM).apply { setPadding(d(4), d(8), 0, 0) })
        col.addView(button("App info", dark = true) {
            startActivity(Intent(Settings.ACTION_APPLICATION_DETAILS_SETTINGS, Uri.parse("package:$packageName")))
        }, lp(10))

        col.addView(Switch(this).apply {
            text = "Show the bubble in every app"
            setTextColor(C.TEXT); textSize = 16f
            isChecked = prefs.getBoolean("all_apps", false)
            setOnCheckedChangeListener { _, v -> prefs.edit().putBoolean("all_apps", v).apply() }
        }, lp(26))
        col.addView(t("Off: only in Amazon, Temu and web browsers.", 14f, C.DIM).apply { setPadding(0, d(2), 0, 0) })

        col.addView(t("Tips", 18f, C.TEXT, true).apply { setPadding(0, d(28), 0, d(6)) })
        col.addView(t(
            "• On Amazon it checks Temu, on Temu it checks Amazon. Tap Temu / Amazon / Both to change.\n" +
            "• The search words are editable: fewer words usually find more.\n" +
            "• Match % is how close a result's title is to yours. Under 35% is hidden; tap \"Show weak matches\" to see them.\n" +
            "• If Temu or Amazon wants a robot check or login, tap Show page, do it once, then Go.\n" +
            "• Drag the bubble anywhere; it snaps to the side.", 14f, C.DIM))

        setContentView(ScrollView(this).apply { setBackgroundColor(Color.parseColor("#14171F")); addView(col) })

        if (intent.getBooleanExtra("selftest", false)) selfTest(col)
    }

    override fun onResume() {
        super.onResume()
        val on = PeekService.running
        status.text = if (on) "✓  Bubble is on" else "Bubble is off"
        status.setTextColor(if (on) Color.BLACK else C.TEXT)
        status.background = GradientDrawable().apply { setColor(if (on) C.GREEN else C.CARD); cornerRadius = d(16).toFloat() }
    }

    override fun onDestroy() { scope.cancel(); super.onDestroy() }

    /** CI: real searches on both stores from a real WebView, logged as PPTEST. */
    private fun selfTest(col: LinearLayout) {
        val host = FrameLayout(this)
        col.addView(host, LinearLayout.LayoutParams(-1, d(700)))
        val q = intent.getStringExtra("query") ?: "heated blanket 50x60"
        scope.launch {
            val res = listOf(Store.AMAZON, Store.TEMU).map { s ->
                val w = StoreWeb(this@MainActivity, s)
                host.addView(w.web)
                async { w.search(q, 35_000) to w }
            }.awaitAll()
            for ((r, w) in res) {
                val ranked = Parse.rank(q, r.offers, false)
                if (r.store == Store.AMAZON) ranked.firstOrNull()?.let { Log.i("PPTEST", "pageurl=${it.url}") }
                Log.i("PPTEST", "${r.store.label}: ${r.offers.size} offers, blocked=${r.blocked}, error=${r.error}, url=${w.web.url}")
                ranked.take(5).forEach { Log.i("PPTEST", "  ${r.store.label} $${it.price} ${(it.match * 100).toInt()}% ad=${it.ad} ${it.title.take(90)}") }
                if (r.offers.isEmpty()) w.web.evaluateJavascript("document.title+' | '+document.body.innerText.slice(0,300)") { Log.i("PPTEST", "  page: $it") }
            }
            Log.i("PPTEST", "DONE")
        }
    }

    private fun t(s: String, sp: Float, c: Int, bold: Boolean = false) = TextView(this).apply {
        text = s; textSize = sp; setTextColor(c); if (bold) typeface = Typeface.DEFAULT_BOLD
    }

    private fun button(s: String, dark: Boolean = false, f: () -> Unit) = t(s, 17f, if (dark) C.TEXT else Color.BLACK, true).apply {
        gravity = Gravity.CENTER
        setPadding(d(16), d(15), d(16), d(15))
        background = GradientDrawable().apply { setColor(if (dark) C.CARD else C.ORANGE); cornerRadius = d(16).toFloat() }
        setOnClickListener { f() }
    }

    private fun lp(top: Int) = LinearLayout.LayoutParams(-1, -2).apply { topMargin = d(top) }
}
