package com.scrat.lprhud

import android.Manifest
import android.app.AlertDialog
import android.content.Intent
import android.content.pm.PackageManager
import android.graphics.Color
import android.media.projection.MediaProjectionManager
import android.os.Build
import android.os.Bundle
import android.text.InputType
import android.util.Size
import android.view.Gravity
import android.view.ViewGroup
import android.view.WindowManager
import android.widget.CheckBox
import android.widget.EditText
import android.widget.FrameLayout
import android.widget.LinearLayout
import android.widget.TextView
import androidx.activity.ComponentActivity
import androidx.activity.result.contract.ActivityResultContracts
import androidx.camera.core.CameraSelector
import androidx.camera.core.ImageAnalysis
import androidx.camera.core.Preview
import androidx.camera.core.resolutionselector.AspectRatioStrategy
import androidx.camera.core.resolutionselector.ResolutionSelector
import androidx.camera.core.resolutionselector.ResolutionStrategy
import androidx.camera.lifecycle.ProcessCameraProvider
import androidx.camera.view.PreviewView
import androidx.core.content.ContextCompat
import androidx.core.view.WindowCompat
import androidx.core.view.WindowInsetsCompat
import androidx.core.view.WindowInsetsControllerCompat
import java.util.concurrent.ExecutorService
import java.util.concurrent.Executors

class MainActivity : ComponentActivity(), HudView.Listener {

    private lateinit var prefs: Prefs
    private lateinit var env: EnvMonitor
    private lateinit var identifier: VehicleIdentifier
    private lateinit var analyzer: Analyzer
    private lateinit var previewView: PreviewView
    private lateinit var hud: HudView
    private lateinit var cameraExecutor: ExecutorService
    private var cameraProvider: ProcessCameraProvider? = null
    private var lastCrash: String? = null
    private var previewUc: Preview? = null
    private var analysisUc: ImageAnalysis? = null
    private val displayListener = object : android.hardware.display.DisplayManager.DisplayListener {
        override fun onDisplayAdded(id: Int) {}
        override fun onDisplayRemoved(id: Int) {}
        // Also catches 180° flips (landscape <-> reverse landscape), which don't change the config.
        override fun onDisplayChanged(id: Int) { updateRotation() }
    }

    private fun updateRotation() {
        val rot = if (Build.VERSION.SDK_INT >= 30) display?.rotation ?: return else @Suppress("DEPRECATION") windowManager.defaultDisplay.rotation
        previewUc?.targetRotation = rot
        analysisUc?.targetRotation = rot
    }

    private fun applyOrientation() {
        requestedOrientation = when (prefs.orientation) {
            "portrait" -> android.content.pm.ActivityInfo.SCREEN_ORIENTATION_SENSOR_PORTRAIT
            "landscape" -> android.content.pm.ActivityInfo.SCREEN_ORIENTATION_SENSOR_LANDSCAPE
            else -> if (RecorderService.isRecording) android.content.pm.ActivityInfo.SCREEN_ORIENTATION_LOCKED
            else android.content.pm.ActivityInfo.SCREEN_ORIENTATION_FULL_SENSOR
        }
    }

    override fun onConfigurationChanged(newConfig: android.content.res.Configuration) {
        super.onConfigurationChanged(newConfig)
        updateRotation()
        hud.invalidate()
    }

    private val permLauncher = registerForActivityResult(ActivityResultContracts.RequestMultiplePermissions()) { res ->
        if (res[Manifest.permission.CAMERA] == true || hasPerm(Manifest.permission.CAMERA)) startCamera()
        else hud.toast("CAMERA PERMISSION REQUIRED")
        if (hasPerm(Manifest.permission.ACCESS_FINE_LOCATION) || hasPerm(Manifest.permission.ACCESS_COARSE_LOCATION)) env.start()
    }

    private val projectionLauncher = registerForActivityResult(ActivityResultContracts.StartActivityForResult()) { res ->
        if (res.resultCode == RESULT_OK && res.data != null) {
            val bounds = if (Build.VERSION.SDK_INT >= 30) windowManager.currentWindowMetrics.bounds else null
            val dm = resources.displayMetrics
            val i = Intent(this, RecorderService::class.java)
                .putExtra(RecorderService.EXTRA_CODE, res.resultCode)
                .putExtra(RecorderService.EXTRA_DATA, res.data)
                .putExtra(RecorderService.EXTRA_W, bounds?.width() ?: dm.widthPixels)
                .putExtra(RecorderService.EXTRA_H, bounds?.height() ?: dm.heightPixels)
                .putExtra(RecorderService.EXTRA_DPI, dm.densityDpi)
            ContextCompat.startForegroundService(this, i)
            // the recording keeps the frame size it started with, so hold the current orientation while recording
            if (prefs.orientation == "auto") requestedOrientation = android.content.pm.ActivityInfo.SCREEN_ORIENTATION_LOCKED
            hud.toast("RECORDING → MOVIES/LPR-HUD")
        } else hud.toast("RECORDING CANCELLED")
    }

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        window.addFlags(WindowManager.LayoutParams.FLAG_KEEP_SCREEN_ON)
        WindowCompat.setDecorFitsSystemWindows(window, false)
        WindowInsetsControllerCompat(window, window.decorView).apply {
            hide(WindowInsetsCompat.Type.systemBars())
            systemBarsBehavior = WindowInsetsControllerCompat.BEHAVIOR_SHOW_TRANSIENT_BARS_BY_SWIPE
        }

        CrashLog.install(this)
        lastCrash = CrashLog.takeLast(this)
        prefs = Prefs(this)
        applyOrientation()
        getSystemService(android.hardware.display.DisplayManager::class.java).registerDisplayListener(displayListener, null)
        env = EnvMonitor(this)
        identifier = VehicleIdentifier(prefs)
        cameraExecutor = Executors.newSingleThreadExecutor()

        previewView = PreviewView(this).apply {
            scaleType = PreviewView.ScaleType.FILL_CENTER
            implementationMode = PreviewView.ImplementationMode.COMPATIBLE
        }
        hud = HudView(this).also {
            it.listener = this
            it.env = env
            it.prefs = prefs
        }
        val root = FrameLayout(this).apply {
            setBackgroundColor(Color.BLACK)
            addView(previewView, FrameLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.MATCH_PARENT))
            addView(hud, FrameLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.MATCH_PARENT))
        }
        setContentView(root)

        analyzer = Analyzer(this, prefs, env, identifier) { st ->
            hud.state = st
            hud.postInvalidate()
        }
        if (intent?.getBooleanExtra("selftest", false) == true) {
            cameraExecutor.execute {
                val r = try { analyzer.selfTest() } catch (e: Throwable) { "FAIL ${e.javaClass.simpleName}: ${e.message}" }
                android.util.Log.i("LPRSELFTEST", r)
                runOnUiThread { finish() }
            }
            return
        }
        cameraExecutor.execute { analyzer.init() }

        lastCrash?.let { c ->
            hud.crashLine = c.lineSequence().firstOrNull()
            AlertDialog.Builder(this, android.R.style.Theme_DeviceDefault_Dialog_Alert)
                .setTitle("LPR HUD closed unexpectedly last time")
                .setMessage("GPU detector: ${prefs.gpuState.uppercase()}" + (if (prefs.gpuState == "bad") " (now using CPU)" else "") +
                    "\n\nScreenshot this and send it over:\n\n" + c.take(2500))
                .setPositiveButton("OK", null)
                .show()
        }

        val need = mutableListOf(Manifest.permission.CAMERA, Manifest.permission.ACCESS_FINE_LOCATION, Manifest.permission.ACCESS_COARSE_LOCATION)
        if (Build.VERSION.SDK_INT >= 33) need.add(Manifest.permission.POST_NOTIFICATIONS)
        if (need.all { hasPerm(it) }) { startCamera(); env.start() } else permLauncher.launch(need.toTypedArray())
    }

    override fun onResume() {
        super.onResume()
        hud.recording = RecorderService.isRecording
    }

    private fun hasPerm(p: String) = ContextCompat.checkSelfPermission(this, p) == PackageManager.PERMISSION_GRANTED

    private fun startCamera() {
        val future = ProcessCameraProvider.getInstance(this)
        future.addListener({
            val provider = future.get()
            cameraProvider = provider
            val ratio = AspectRatioStrategy.RATIO_4_3_FALLBACK_AUTO_STRATEGY
            val preview = Preview.Builder()
                .setResolutionSelector(ResolutionSelector.Builder().setAspectRatioStrategy(ratio).build())
                .build()
                .also { it.surfaceProvider = previewView.surfaceProvider; previewUc = it }
            val analysis = ImageAnalysis.Builder()
                .setResolutionSelector(
                    ResolutionSelector.Builder()
                        .setAspectRatioStrategy(ratio)
                        .setResolutionStrategy(ResolutionStrategy(Size(1920, 1440), ResolutionStrategy.FALLBACK_RULE_CLOSEST_HIGHER_THEN_LOWER))
                        .build()
                )
                .setBackpressureStrategy(ImageAnalysis.STRATEGY_KEEP_ONLY_LATEST)
                .setOutputImageFormat(ImageAnalysis.OUTPUT_IMAGE_FORMAT_RGBA_8888)
                .build()
                .also { it.setAnalyzer(cameraExecutor, analyzer); analysisUc = it }
            updateRotation()
            try {
                provider.unbindAll()
                provider.bindToLifecycle(this, CameraSelector.DEFAULT_BACK_CAMERA, preview, analysis)
            } catch (e: Exception) {
                hud.toast("CAMERA BIND FAILED")
            }
        }, ContextCompat.getMainExecutor(this))
    }

    // ---------- HUD buttons ----------

    override fun onRecToggle() {
        if (RecorderService.isRecording) {
            startService(Intent(this, RecorderService::class.java).setAction(RecorderService.ACTION_STOP))
            hud.recording = false
            hud.postDelayed({ applyOrientation() }, 500)
            hud.toast("SAVED ${RecorderService.lastFile ?: ""}".uppercase())
        } else {
            val mpm = getSystemService(MediaProjectionManager::class.java)
            projectionLauncher.launch(mpm.createScreenCaptureIntent())
            hud.recording = true
            // corrected below if the user cancels or the service fails
            hud.postDelayed({ hud.recording = RecorderService.isRecording }, 4000)
        }
    }

    override fun onReIdHost() {
        analyzer.resetHostId()
        hud.toast(if (identifier.enabled) "RE-IDENTIFYING HOST (${identifier.providerTag})" else "ADD A GEMINI KEY IN CFG FOR HOST ID")
    }

    override fun onHostAnchor(fx: Float, fy: Float) {
        analyzer.setHostAnchor(fx, fy)
    }

    override fun onSettings() {
        val pad = (16 * resources.displayMetrics.density).toInt()
        val box = LinearLayout(this).apply { orientation = LinearLayout.VERTICAL; setPadding(pad, pad / 2, pad, 0) }
        fun label(s: String) = TextView(this).apply { text = s; textSize = 12f; setPadding(0, pad / 2, 0, 0) }
        val providers = android.widget.RadioGroup(this).apply { orientation = LinearLayout.HORIZONTAL }
        val rbGemini = android.widget.RadioButton(this).apply { text = "Gemini (free)"; id = android.view.View.generateViewId() }
        val rbClaude = android.widget.RadioButton(this).apply { text = "Claude"; id = android.view.View.generateViewId() }
        providers.addView(rbGemini); providers.addView(rbClaude)
        providers.check(if (prefs.provider == "claude") rbClaude.id else rbGemini.id)
        val gKey = EditText(this).apply {
            setText(prefs.geminiKey); hint = "AIza…"
            inputType = InputType.TYPE_CLASS_TEXT or InputType.TYPE_TEXT_VARIATION_PASSWORD
        }
        val gModel = EditText(this).apply { setText(prefs.geminiModel); hint = Prefs.DEFAULT_GEMINI_MODEL; isSingleLine = true }
        val gModels = android.widget.RadioGroup(this).apply { orientation = LinearLayout.VERTICAL }
        val rbFlash = android.widget.RadioButton(this).apply { text = "Flash: most accurate (~18 cars/day free)"; id = android.view.View.generateViewId() }
        val rbLite = android.widget.RadioButton(this).apply { text = "Flash-Lite: faster, less accurate (~450/day free)"; id = android.view.View.generateViewId() }
        gModels.addView(rbFlash); gModels.addView(rbLite)
        when (prefs.geminiModel) { Prefs.GEMINI_FLASH -> gModels.check(rbFlash.id); Prefs.GEMINI_LITE -> gModels.check(rbLite.id) }
        gModels.setOnCheckedChangeListener { _, id -> gModel.setText(if (id == rbLite.id) Prefs.GEMINI_LITE else Prefs.GEMINI_FLASH) }
        val autoLite = CheckBox(this).apply { text = "When Flash's free daily quota runs out, keep going on Flash-Lite"; isChecked = prefs.geminiAutoLite }
        val key = EditText(this).apply {
            setText(prefs.apiKey); hint = "sk-ant-…"
            inputType = InputType.TYPE_CLASS_TEXT or InputType.TYPE_TEXT_VARIATION_PASSWORD
        }
        val model = EditText(this).apply { setText(prefs.model); hint = Prefs.DEFAULT_MODEL; isSingleLine = true }
        val orient = android.widget.RadioGroup(this).apply { orientation = LinearLayout.HORIZONTAL }
        val rbAuto = android.widget.RadioButton(this).apply { text = "Auto"; id = android.view.View.generateViewId() }
        val rbPort = android.widget.RadioButton(this).apply { text = "Portrait"; id = android.view.View.generateViewId() }
        val rbLand = android.widget.RadioButton(this).apply { text = "Landscape"; id = android.view.View.generateViewId() }
        orient.addView(rbAuto); orient.addView(rbPort); orient.addView(rbLand)
        orient.check(when (prefs.orientation) { "portrait" -> rbPort.id; "landscape" -> rbLand.id; else -> rbAuto.id })
        val scale = EditText(this).apply { setText(prefs.textScale.toString()); inputType = InputType.TYPE_CLASS_NUMBER }
        val unit = EditText(this).apply { setText(prefs.unitNumber.toString()); inputType = InputType.TYPE_CLASS_NUMBER }
        val auto = CheckBox(this).apply { text = "Auto-identify vehicles (make / model / gen)"; isChecked = prefs.autoId }
        val fahr = CheckBox(this).apply { text = "Fahrenheit"; isChecked = prefs.fahrenheit }
        val gpu = CheckBox(this).apply { text = "Use GPU for detection (experimental, auto-disables if it crashes; state: ${prefs.gpuState})"; isChecked = prefs.useGpu }
        val acc = CheckBox(this).apply { text = "Accurate detector (EfficientDet-Lite2; off = Lite0, faster)"; isChecked = prefs.accurateDetector }
        val tip = TextView(this).apply {
            textSize = 11f; setPadding(0, pad / 2, 0, 0)
            text = (analyzer.detectorError?.let { "DETECTOR ERROR: $it\n\n" } ?: "") + "Detection, tracking, color, plate OCR, GPS, weather and sun run on-device with no key. " +
                "An API key adds make/model/generation per vehicle plus the host-car guess (one image call per new vehicle). " +
                "Gemini: free key at aistudio.google.com/apikey. Each car is sent as 3 frames in one request. " +
                "Free tier today: Flash ${prefs.callsToday(Prefs.GEMINI_FLASH)}/${Prefs.dailyCap(Prefs.GEMINI_FLASH)}, " +
                "Flash-Lite ${prefs.callsToday(Prefs.GEMINI_LITE)}/${Prefs.dailyCap(Prefs.GEMINI_LITE)}. " +
                "Claude: paid key from console.anthropic.com (claude-haiku-5-5 is the cheap option). " +
                "Long-press anywhere on your hood to move the HOST anchor."
        }
        box.addView(label("ID provider")); box.addView(providers)
        box.addView(label("Gemini API key")); box.addView(gKey)
        box.addView(label("Gemini model")); box.addView(gModels); box.addView(gModel); box.addView(autoLite)
        box.addView(label("Claude API key")); box.addView(key)
        box.addView(label("Claude model")); box.addView(model)
        box.addView(label("Screen orientation (Auto follows the phone)")); box.addView(orient)
        box.addView(label("HUD text size % (100 = original, 140 = default)")); box.addView(scale)
        box.addView(label("Unit number")); box.addView(unit)
        box.addView(auto); box.addView(fahr); box.addView(acc); box.addView(gpu); box.addView(tip)
        val scroll = android.widget.ScrollView(this).apply { addView(box) }

        AlertDialog.Builder(this, android.R.style.Theme_DeviceDefault_Dialog_Alert)
            .setTitle("LPR // CONFIG")
            .setView(scroll)
            .setPositiveButton("Save") { _, _ ->
                val newProvider = if (providers.checkedRadioButtonId == rbClaude.id) "claude" else "gemini"
                val keyChanged = key.text.toString().trim() != prefs.apiKey ||
                    gKey.text.toString().trim() != prefs.geminiKey || newProvider != prefs.provider
                prefs.provider = newProvider
                prefs.geminiKey = gKey.text.toString()
                prefs.geminiModel = gModel.text.toString()
                prefs.geminiAutoLite = autoLite.isChecked
                prefs.apiKey = key.text.toString()
                prefs.model = model.text.toString()
                unit.text.toString().toIntOrNull()?.let { prefs.unitNumber = it }
                scale.text.toString().toIntOrNull()?.let { prefs.textScale = it }
                prefs.orientation = when (orient.checkedRadioButtonId) { rbPort.id -> "portrait"; rbLand.id -> "landscape"; else -> "auto" }
                applyOrientation()
                prefs.autoId = auto.isChecked
                prefs.fahrenheit = fahr.isChecked
                val gpuChanged = gpu.isChecked != prefs.useGpu
                prefs.useGpu = gpu.isChecked
                if (gpuChanged && gpu.isChecked) prefs.gpuState = "untested"
                val detChanged = acc.isChecked != prefs.accurateDetector || gpuChanged
                prefs.accurateDetector = acc.isChecked
                if (detChanged) cameraExecutor.execute { analyzer.init() }
                if (keyChanged) analyzer.resetHostId()
                hud.toast("CONFIG SAVED")
            }
            .setNegativeButton("Cancel", null)
            .show()
            .window?.setGravity(Gravity.CENTER)
    }

    override fun onDestroy() {
        super.onDestroy()
        getSystemService(android.hardware.display.DisplayManager::class.java).unregisterDisplayListener(displayListener)
        cameraProvider?.unbindAll()
        cameraExecutor.execute { analyzer.close() }
        cameraExecutor.shutdown()
        env.destroy()
        identifier.shutdown()
    }
}
