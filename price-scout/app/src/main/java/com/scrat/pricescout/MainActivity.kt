package com.scrat.pricescout

import android.Manifest
import android.content.Intent
import android.net.Uri
import android.os.Bundle
import android.util.Log
import androidx.activity.ComponentActivity
import androidx.activity.compose.setContent
import androidx.activity.result.contract.ActivityResultContracts
import androidx.core.content.FileProvider
import com.google.mlkit.vision.barcode.common.Barcode
import com.google.mlkit.vision.codescanner.GmsBarcodeScannerOptions
import com.google.mlkit.vision.codescanner.GmsBarcodeScanning
import com.scrat.pricescout.sources.LinkResolver
import com.scrat.pricescout.sources.UpcLookup
import com.scrat.pricescout.ui.AppRoot
import com.scrat.pricescout.ui.AppState
import com.scrat.pricescout.ui.PriceScoutTheme
import kotlinx.coroutines.launch
import java.io.File

class MainActivity : ComponentActivity() {
    private lateinit var state: AppState
    private var photoUri: Uri? = null

    private val takePhoto = registerForActivityResult(ActivityResultContracts.TakePicture()) { ok ->
        val uri = photoUri
        if (ok && uri != null) state.launch {
            state.status = "Recognising the photo…"
            try {
                val q = PhotoId.identify(this@MainActivity, state.prefs, uri)
                state.status = ""
                state.runQuery(q)
            } catch (e: Exception) { state.status = e.message ?: "Photo recognition failed" }
        }
    }

    private val notifPerm = registerForActivityResult(ActivityResultContracts.RequestPermission()) {}

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        CrashLog.install(this)
        state = AppState.get(this)
        setContent { PriceScoutTheme { AppRoot(state, onScan = ::scan, onPhoto = ::photo) } }
        WatchWorker.ensureChannel(this)
        autotestFlag(intent)
        if (savedInstanceState == null) {
            if (intent.getBooleanExtra("selftest", false)) SelfTest.start(applicationContext, state)
            else if (intent.hasExtra("overlay_autotest")) Unit
            else handle(intent)
        }
        CrashLog.lastCrash(this)?.let { state.status = it }
    }

    override fun onNewIntent(intent: Intent) {
        super.onNewIntent(intent)
        autotestFlag(intent)
        handle(intent)
    }

    /** CI only: makes the bubble auto-tap once and show in whatever browser the emulator has. */
    private fun autotestFlag(i: Intent) {
        if (!i.hasExtra("overlay_autotest")) return
        val on = i.getBooleanExtra("overlay_autotest", false)
        state.prefs.overlayAutotest = on
        if (on) state.prefs.overlayEverywhere = true
    }

    private fun handle(i: Intent?) {
        i ?: return
        when {
            i.action == Intent.ACTION_SEND -> {
                val text = listOfNotNull(i.getStringExtra(Intent.EXTRA_SUBJECT), i.getStringExtra(Intent.EXTRA_TEXT)).joinToString(" ")
                if (text.isBlank()) return
                state.status = "Reading the shared link…"
                state.launch {
                    val q = try { LinkResolver.resolve(this@MainActivity, text) } catch (e: Exception) { null }
                    state.status = if (q == null) "Couldn't read that link. Type the product name instead." else ""
                    q?.let { state.runQuery(it) }
                }
            }
            i.hasExtra("query") -> {
                val shared = i.getStringExtra("shared_title")?.let { t ->
                    Offer(i.getStringExtra("shared_store") ?: "On screen", t, i.getDoubleExtra("shared_price", 0.0),
                        i.getDoubleExtra("shared_was", 0.0).takeIf { it > 0 }, source = "screen", listingId = "screen-" + t.lowercase().take(60), note = "From your screen")
                }?.takeIf { it.price > 0 }
                state.runQuery(Query(i.getStringExtra("query").orEmpty(), shared = shared))
            }
        }
    }

    private fun askNotifications() {
        if (checkSelfPermission(Manifest.permission.POST_NOTIFICATIONS) != android.content.pm.PackageManager.PERMISSION_GRANTED)
            notifPerm.launch(Manifest.permission.POST_NOTIFICATIONS)
    }

    private fun scan() {
        val opts = GmsBarcodeScannerOptions.Builder()
            .setBarcodeFormats(Barcode.FORMAT_UPC_A, Barcode.FORMAT_UPC_E, Barcode.FORMAT_EAN_13, Barcode.FORMAT_EAN_8, Barcode.FORMAT_QR_CODE, Barcode.FORMAT_CODE_128)
            .enableAutoZoom()
            .build()
        GmsBarcodeScanning.getClient(this, opts).startScan()
            .addOnSuccessListener { b ->
                val raw = b.rawValue.orEmpty()
                if (raw.startsWith("http")) { handle(Intent(Intent.ACTION_SEND).putExtra(Intent.EXTRA_TEXT, raw)); return@addOnSuccessListener }
                val upc = raw.filter { it.isDigit() }
                if (upc.length < 8) { state.status = "That code isn't a product barcode."; return@addOnSuccessListener }
                state.status = "Looking up barcode $upc…"
                state.launch {
                    val name = UpcLookup.lookup(this@MainActivity, state.prefs, upc)
                    if (name == null) { state.status = "Barcode $upc isn't in the free databases. Searching by number."; state.runQuery(Query(upc, upc = upc)) }
                    else { state.status = ""; state.runQuery(Query(name, upc = upc)) }
                }
            }
            .addOnFailureListener { e -> state.status = "Scanner unavailable: ${e.message}" }
    }

    private fun photo() {
        if (state.prefs.geminiKey.isBlank()) { state.status = "Photo recognition needs a Gemini key: add it in Settings."; return }
        val dir = File(cacheDir, "photos").apply { mkdirs() }
        dir.listFiles()?.forEach { it.delete() }
        val f = File(dir, "shot_${System.currentTimeMillis()}.jpg")
        photoUri = FileProvider.getUriForFile(this, "$packageName.files", f)
        takePhoto.launch(photoUri!!)
    }

    override fun onResume() {
        super.onResume()
        if (HistoryDb.get(this).watches().isNotEmpty()) askNotifications()
    }

    companion object { const val TAG = "PriceScout" }
}

object SelfTest {
    private fun log(s: String) = Log.i("PSSELFTEST", s)

    private var started = false
    fun start(ctx: android.content.Context, state: AppState) {
        if (started) return
        started = true
        // Not tied to the activity: an activity restart mustn't cancel the test.
        kotlinx.coroutines.CoroutineScope(kotlinx.coroutines.SupervisorJob() + kotlinx.coroutines.Dispatchers.Main).launch { run(ctx, state) }
    }

    suspend fun run(act: android.content.Context, state: AppState) {
        try {
            // 1. Fake-sale logic on a known pattern: $99 for months, raised to $149, then "33% off" at $99.
            val day = 86_400_000L
            val now = System.currentTimeMillis()
            val hist = (0 until 170 step 7).map { PricePoint(now - (180 - it) * day, if (it < 150) 99.0 else 149.0) }
            val fake = FakeSale.analyze(Offer("Test", "Widget", 99.0, 149.0, source = "t", listingId = "x"), hist, null, emptyList(), now)
            log("logic fake=${fake.verdict} reasons=${fake.reasons.size}")
            if (fake.verdict != Verdict.FAKE) throw IllegalStateException("fake-sale logic: expected FAKE got ${fake.verdict}")
            // 2. Every store, live.
            val q = Query("airpods pro 2")
            val results = state.engine.search(q)
            for (r in results) {
                val good = r.offers.count { it.match >= Matching.SAME }
                val first = r.offers.firstOrNull()
                log("source=${r.source} n=${r.offers.size} match=$good ms=${r.ms} err=${r.error} first=${first?.store}|${first?.title?.take(50)}|${first?.price}|was=${first?.wasPrice}")
            }
            results.firstOrNull { it.source == "bestbuy" }?.offers?.firstOrNull { it.match >= Matching.SAME && it.url.isNotBlank() }?.let { o ->
                log("pageurl=${o.url}")
                // CI only: seed some history so the 3-month chart has something to draw in the screenshots.
                val db = state.engine.db
                for ((daysAgo, price) in listOf(85 to o.price * 1.25, 50 to o.price * 1.1, 20 to o.price * 1.25, 3 to o.price))
                    db.record("selftest", listOf(o.copy(price = price)), System.currentTimeMillis() - daysAgo * History.DAY)
            }
            // 3. UPC lookup
            val name = try { UpcLookup.lookup(act, state.prefs, "194253397168") } catch (e: Exception) { "ERR ${e.message}" }
            log("upc=$name")
            log("DONE ok")
        } catch (e: Throwable) {
            log("DONE FAIL ${e.javaClass.simpleName}: ${e.message}")
        }
        // Leave the UI on a live result for the screenshot.
        state.runQuery(Query("airpods pro 2"))
    }
}
