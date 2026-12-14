package com.scrat.keyboard

import android.content.ClipboardManager
import android.content.Intent
import android.content.res.Configuration
import android.inputmethodservice.InputMethodService
import android.media.AudioManager
import android.os.Build
import android.os.Handler
import android.os.Looper
import android.os.SystemClock
import android.os.VibrationAttributes
import android.os.VibrationEffect
import android.os.Vibrator
import android.os.VibratorManager
import android.text.InputType
import android.util.Log
import android.util.TypedValue
import android.view.Gravity
import android.view.KeyEvent
import android.view.View
import android.view.ViewGroup.LayoutParams.MATCH_PARENT
import android.view.ViewGroup.LayoutParams.WRAP_CONTENT
import android.view.inputmethod.EditorInfo
import android.view.inputmethod.InputConnection
import android.view.inputmethod.InputMethodManager
import android.widget.FrameLayout
import android.widget.LinearLayout
import android.widget.TextView
import androidx.core.view.ViewCompat
import androidx.core.view.WindowCompat
import androidx.core.view.WindowInsetsCompat
import java.util.concurrent.Executors
import kotlin.math.abs

class TaplineIME : InputMethodService(), KeyboardView.Listener, StripView.Callback, EmojiPanel.Callback {

    private enum class Mode { KEYS, EMOJI, CLIP, SEARCH }
    private class Correction(val original: String, val fix: String, val sep: String)

    private lateinit var prefs: Prefs
    private lateinit var clips: ClipStore
    private val dict = Dictionary()
    private val main = Handler(Looper.getMainLooper())
    private val dp get() = resources.displayMetrics.density

    // Views (rebuilt when look-and-feel settings change)
    private lateinit var theme: KbTheme
    private var stamp = ""
    private lateinit var column: LinearLayout
    private lateinit var strip: StripView
    private lateinit var content: FrameLayout
    private lateinit var kv: KeyboardView
    private lateinit var overlay: OverlayView
    private lateinit var searchHeader: LinearLayout
    private lateinit var searchQuery: TextView
    private lateinit var searchResults: EmojiStrip
    private var emojiPanel: EmojiPanel? = null
    private var clipPanel: ClipboardPanel? = null
    private var viewsReady = false

    private var mode = Mode.KEYS

    // Current field
    private var field = FieldKind.TEXT
    private var rawInput = false
    private var suggestOn = false
    private var autoCorrectOn = false
    private var autoCapOn = true
    private var learnOn = true
    private var selftest = false

    // Typing state
    private var manualShift = false
    private var lastCorrection: Correction? = null
    private var autoSpaced = false
    private var lastKeyWasSpace = false
    private val query = StringBuilder()
    private var chipText: String? = null
    private var chipTime = 0L

    private var cm: ClipboardManager? = null
    private val clipListener = ClipboardManager.OnPrimaryClipChangedListener {
        if (!prefs.clipboardHistory || !learnOn) return@OnPrimaryClipChangedListener
        val t = try { cm?.let { ClipStore.readPrimary(it) } } catch (e: Exception) { null } ?: return@OnPrimaryClipChangedListener
        clips.add(t)
        chipText = t; chipTime = SystemClock.uptimeMillis()
        if (viewsReady) { updateChip(); clipPanel?.refresh() }
    }

    override fun onCreate() {
        super.onCreate()
        prefs = Prefs(this)
        clips = ClipStore(prefs)
        Executors.newSingleThreadExecutor().execute {
            try {
                assets.open("words.tsv").bufferedReader().useLines { dict.load(it, prefs.learnedWords()) }
            } catch (e: Exception) { Log.e("Tapline", "dictionary", e) }
            try { EmojiData.load(this) } catch (e: Exception) { Log.e("Tapline", "emoji", e) }
            Log.i("TLTEST", "data ready words=${dict.ready} emoji=${EmojiData.categories.size}")
            main.post { if (viewsReady) { emojiPanel?.rebuild(); scheduleRefresh() } }
        }
        cm = getSystemService(ClipboardManager::class.java)
        cm?.addPrimaryClipChangedListener(clipListener)
    }

    override fun onDestroy() {
        cm?.removePrimaryClipChangedListener(clipListener)
        super.onDestroy()
    }

    override fun onEvaluateFullscreenMode() = false

    private fun currentStamp() = prefs.layoutStamp + "|" + (resources.configuration.uiMode and Configuration.UI_MODE_NIGHT_MASK)

    override fun onCreateInputView(): View {
        theme = KbTheme.from(this, prefs)
        stamp = currentStamp()
        val root = ImeRoot(this)
        column = LinearLayout(this).apply { orientation = LinearLayout.VERTICAL; setBackgroundColor(theme.bg) }
        strip = StripView(this, this).also { it.theme = theme }
        column.addView(strip, LinearLayout.LayoutParams(MATCH_PARENT, stripH()))

        searchHeader = buildSearchHeader()
        searchHeader.visibility = View.GONE
        column.addView(searchHeader, LinearLayout.LayoutParams(MATCH_PARENT, WRAP_CONTENT))

        content = FrameLayout(this)
        column.addView(content, LinearLayout.LayoutParams(MATCH_PARENT, WRAP_CONTENT))
        val rowH = prefs.keyHeightDp * dp
        kv = KeyboardView(this, this).apply {
            theme = this@TaplineIME.theme
            rowHeight = rowH
            popupOnPress = prefs.popupOnPress
            longPressMs = prefs.longPressMs.toLong()
        }
        content.addView(kv, FrameLayout.LayoutParams(MATCH_PARENT, WRAP_CONTENT))
        overlay = OverlayView(this).also { it.theme = theme; it.glow = kv.glow }
        kv.overlay = overlay
        applyGlow()

        root.addView(column, FrameLayout.LayoutParams(MATCH_PARENT, WRAP_CONTENT))
        root.addView(overlay, FrameLayout.LayoutParams(MATCH_PARENT, WRAP_CONTENT))
        ViewCompat.setOnApplyWindowInsetsListener(column) { v, insets ->
            val b = insets.getInsets(WindowInsetsCompat.Type.navigationBars()).bottom
            v.setPadding(0, 0, 0, b)
            insets
        }
        emojiPanel = null
        clipPanel = null
        mode = Mode.KEYS
        viewsReady = true
        return root
    }

    private fun applyGlow() {
        kv.glow.enabled = prefs.tapGlow
        kv.glow.style = prefs.glowStyle
        kv.glow.colors = prefs.glowColors
        kv.glow.fadeMs = prefs.glowFadeMs.toLong()
    }

    private fun stripH() = (46 * dp).toInt()
    private fun panelH(): Int {
        val rows = if (prefs.numberRow) 5 else 4
        return stripH() + (rows * prefs.keyHeightDp * dp + 8 * dp).toInt()
    }

    private fun buildSearchHeader(): LinearLayout {
        val box = LinearLayout(this).apply { orientation = LinearLayout.VERTICAL; setBackgroundColor(theme.bg) }
        searchResults = EmojiStrip(this) { e ->
            feedback()
            currentInputConnection?.commitText(e, 1)
            prefs.pushRecent(e)
        }
        box.addView(searchResults, LinearLayout.LayoutParams(MATCH_PARENT, (52 * dp).toInt()))
        val row = LinearLayout(this).apply { orientation = LinearLayout.HORIZONTAL; gravity = Gravity.CENTER_VERTICAL }
        row.addView(IconButton(this, Icons.BACK) { setMode(Mode.EMOJI) }.apply { color = theme.text; pressedColor = theme.keyPressed },
            LinearLayout.LayoutParams((48 * dp).toInt(), MATCH_PARENT))
        searchQuery = TextView(this).apply {
            setTextSize(TypedValue.COMPLEX_UNIT_SP, 16f)
            gravity = Gravity.CENTER_VERTICAL
            background = android.graphics.drawable.GradientDrawable().apply { setColor(theme.key); cornerRadius = 20 * dp }
            setPadding((14 * dp).toInt(), 0, (14 * dp).toInt(), 0)
        }
        row.addView(searchQuery, LinearLayout.LayoutParams(0, (36 * dp).toInt(), 1f))
        row.addView(IconButton(this, Icons.CLOSE) { query.clear(); updateSearch() }.apply { color = theme.subText; pressedColor = theme.keyPressed },
            LinearLayout.LayoutParams((48 * dp).toInt(), MATCH_PARENT))
        box.addView(row, LinearLayout.LayoutParams(MATCH_PARENT, stripH()))
        return box
    }

    // ------------------------------------------------------------------ lifecycle

    override fun onStartInputView(info: EditorInfo, restarting: Boolean) {
        super.onStartInputView(info, restarting)
        if (!viewsReady || stamp != currentStamp()) setInputView(onCreateInputView())
        configureEditor(info)
        kv.popupOnPress = prefs.popupOnPress
        kv.longPressMs = prefs.longPressMs.toLong()
        applyGlow()
        if (!restarting || mode == Mode.KEYS) setMode(Mode.KEYS)
        lastCorrection = null; autoSpaced = false; manualShift = false; lastKeyWasSpace = false
        selftest = info.privateImeOptions?.contains("tapline.selftest") == true
        kv.debugLog = selftest
        if (selftest) kv.post { kv.logKeys() }
        window.window?.let { w ->
            @Suppress("DEPRECATION")
            w.navigationBarColor = theme.bg
            WindowCompat.getInsetsController(w, w.decorView).isAppearanceLightNavigationBars = !theme.dark
        }
        captureClipboard()
        updateChip()
        scheduleRefresh()
    }

    override fun onFinishInputView(finishingInput: Boolean) {
        super.onFinishInputView(finishingInput)
        if (viewsReady) kv.cancelAll()
    }

    override fun onUpdateSelection(oss: Int, ose: Int, nss: Int, nse: Int, cs: Int, ce: Int) {
        super.onUpdateSelection(oss, ose, nss, nse, cs, ce)
        if (nss != nse) { autoSpaced = false; lastCorrection = null }
        scheduleRefresh()
    }

    private fun configureEditor(info: EditorInfo) {
        val t = info.inputType
        val cls = t and InputType.TYPE_MASK_CLASS
        val variation = t and InputType.TYPE_MASK_VARIATION
        rawInput = t == InputType.TYPE_NULL
        field = when (cls) {
            InputType.TYPE_CLASS_NUMBER, InputType.TYPE_CLASS_DATETIME -> FieldKind.NUMBER
            InputType.TYPE_CLASS_PHONE -> FieldKind.PHONE
            InputType.TYPE_CLASS_TEXT -> when (variation) {
                InputType.TYPE_TEXT_VARIATION_EMAIL_ADDRESS, InputType.TYPE_TEXT_VARIATION_WEB_EMAIL_ADDRESS -> FieldKind.EMAIL
                InputType.TYPE_TEXT_VARIATION_URI -> FieldKind.URL
                InputType.TYPE_TEXT_VARIATION_PASSWORD, InputType.TYPE_TEXT_VARIATION_VISIBLE_PASSWORD,
                InputType.TYPE_TEXT_VARIATION_WEB_PASSWORD -> FieldKind.PASSWORD
                else -> FieldKind.TEXT
            }
            else -> FieldKind.TEXT
        }
        val noSuggest = t and InputType.TYPE_TEXT_FLAG_NO_SUGGESTIONS != 0
        suggestOn = prefs.suggestions && field == FieldKind.TEXT && !rawInput && !noSuggest
        autoCorrectOn = suggestOn && prefs.autocorrect && variation != InputType.TYPE_TEXT_VARIATION_PERSON_NAME &&
            variation != InputType.TYPE_TEXT_VARIATION_FILTER
        autoCapOn = prefs.autoCap
        learnOn = info.imeOptions and EditorInfo.IME_FLAG_NO_PERSONALIZED_LEARNING == 0 && field != FieldKind.PASSWORD
        kv.enterIcon = enterIconFor(info)
    }

    private fun layoutFor(f: FieldKind): Layout = when (f) {
        FieldKind.NUMBER, FieldKind.PHONE -> Layouts.numpad(f)
        else -> Layouts.alpha(f, prefs.numberRow, prefs.symbolHints)
    }

    private fun enterIconFor(info: EditorInfo): String {
        if (info.imeOptions and EditorInfo.IME_FLAG_NO_ENTER_ACTION != 0) return Icons.RETURN
        return when (info.imeOptions and EditorInfo.IME_MASK_ACTION) {
            EditorInfo.IME_ACTION_GO, EditorInfo.IME_ACTION_NEXT -> Icons.ARROW
            EditorInfo.IME_ACTION_SEARCH -> Icons.SEARCH
            EditorInfo.IME_ACTION_SEND -> Icons.SEND
            EditorInfo.IME_ACTION_DONE -> Icons.CHECK
            EditorInfo.IME_ACTION_PREVIOUS -> Icons.BACK
            else -> Icons.RETURN
        }
    }

    private fun setMode(m: Mode) {
        mode = m
        if (selftest) Log.i("TLTEST", "mode $m")
        kv.cancelAll()
        strip.visibility = if (m == Mode.KEYS) View.VISIBLE else View.GONE
        searchHeader.visibility = if (m == Mode.SEARCH) View.VISIBLE else View.GONE
        kv.visibility = if (m == Mode.KEYS || m == Mode.SEARCH) View.VISIBLE else View.GONE
        if (m == Mode.EMOJI) {
            val p = emojiPanel ?: EmojiPanel(this, prefs, theme, this).also {
                emojiPanel = it
                content.addView(it, FrameLayout.LayoutParams(MATCH_PARENT, panelH()))
            }
            p.selftest = selftest
            p.rebuild()
            p.scrollToStart()
            p.visibility = View.VISIBLE
        } else emojiPanel?.visibility = View.GONE
        if (m == Mode.CLIP) {
            val p = clipPanel ?: ClipboardPanel(this, clips, theme, { t -> commitPlain(t) }, { setMode(Mode.KEYS) }).also {
                clipPanel = it
                content.addView(it, FrameLayout.LayoutParams(MATCH_PARENT, panelH()))
            }
            p.refresh()
            p.visibility = View.VISIBLE
        } else clipPanel?.visibility = View.GONE
        when (m) {
            Mode.SEARCH -> {
                kv.layout = Layouts.alpha(FieldKind.TEXT, prefs.numberRow, prefs.symbolHints)
                kv.shift = ShiftState.OFF
                kv.enterIcon = Icons.SEARCH
                query.clear(); updateSearch()
            }
            Mode.KEYS -> {
                kv.layout = layoutFor(field)
                currentInputEditorInfo?.let { kv.enterIcon = enterIconFor(it) }
                scheduleRefresh()
            }
            else -> {}
        }
        if (selftest && (m == Mode.KEYS || m == Mode.SEARCH)) kv.post { kv.logKeys() }
    }

    private fun updateSearch() {
        if (query.isEmpty()) {
            searchQuery.text = "Search emoji"; searchQuery.setTextColor(theme.subText)
            searchResults.show(prefs.recents())
        } else {
            searchQuery.text = "$query▏"; searchQuery.setTextColor(theme.text)
            searchResults.show(EmojiData.search(query.toString()))
        }
    }

    // ------------------------------------------------------------------ feedback

    private val vibrator: Vibrator? by lazy {
        if (Build.VERSION.SDK_INT >= 31) getSystemService(VibratorManager::class.java)?.defaultVibrator
        else @Suppress("DEPRECATION") getSystemService(Vibrator::class.java)
    }
    private val audio by lazy { getSystemService(AudioManager::class.java) }

    private fun feedback(key: Key? = null) {
        val v = prefs.vibration
        if (v > 0) try {
            val effect = VibrationEffect.createPredefined(
                when (v) { 1 -> VibrationEffect.EFFECT_TICK; 2 -> VibrationEffect.EFFECT_CLICK; else -> VibrationEffect.EFFECT_HEAVY_CLICK })
            if (Build.VERSION.SDK_INT >= 33) vibrator?.vibrate(effect, VibrationAttributes.createForUsage(VibrationAttributes.USAGE_TOUCH))
            else vibrator?.vibrate(effect)
        } catch (_: Exception) {}
        if (prefs.sound) {
            val fx = when (key?.type) {
                KeyType.DELETE -> AudioManager.FX_KEYPRESS_DELETE
                KeyType.SPACE -> AudioManager.FX_KEYPRESS_SPACEBAR
                KeyType.ENTER -> AudioManager.FX_KEYPRESS_RETURN
                else -> AudioManager.FX_KEYPRESS_STANDARD
            }
            audio?.playSoundEffect(fx, -1f)
        }
    }

    override fun onFeedback() = feedback()

    // ------------------------------------------------------------------ keys

    override fun onKeyDown(key: Key) = feedback(key)

    override fun onShiftChanged(state: ShiftState) { manualShift = true }

    override fun onKey(key: Key, text: String) {
        when (key.type) {
            KeyType.ENTER -> if (mode == Mode.SEARCH) setMode(Mode.EMOJI) else handleEnter()
            KeyType.TO_SYMBOLS -> kv.layout = Layouts.symbols(field)
            KeyType.TO_SYMBOLS2 -> kv.layout = Layouts.symbols2(field)
            KeyType.TO_ALPHA -> {
                kv.layout = if (mode == Mode.SEARCH) Layouts.alpha(FieldKind.TEXT, prefs.numberRow, prefs.symbolHints) else layoutFor(field)
                scheduleRefresh()
            }
            KeyType.EMOJI -> setMode(Mode.EMOJI)
            KeyType.CHAR, KeyType.SPACE -> onText(text)
            else -> {}
        }
    }

    private fun onText(text: String) {
        if (mode == Mode.SEARCH) { query.append(text); updateSearch(); return }
        val ic = currentInputConnection ?: return
        if (rawInput) { text.forEach { sendKeyChar(it) }; return }
        lastCorrection = null
        val isSep = text == " " || (text.length == 1 && text[0] in ".,!?;:")
        if (isSep) handleSeparator(ic, text) else {
            ic.commitText(text, 1)
            autoSpaced = false
        }
        lastKeyWasSpace = text == " "
        manualShift = false
        scheduleRefresh()
    }

    private fun handleSeparator(ic: InputConnection, sep: String) {
        ic.beginBatchEdit()
        try {
            val before = ic.getTextBeforeCursor(64, 0)?.toString() ?: ""
            val word = trailingWord(before)
            var corrected = false
            if (autoCorrectOn && word.isNotEmpty() && dict.ready && ic.getSelectedText(0).isNullOrEmpty()) {
                val after = ic.getTextAfterCursor(1, 0)?.toString() ?: ""
                val r = dict.suggest(word)
                val fix = r.autoCorrect
                val prefix = before.substring(0, before.length - word.length)
                val properNoun = word[0].isUpperCase() && !startOfSentence(prefix)
                if (fix != null && fix != word && (after.isEmpty() || !after[0].isLetter()) &&
                    !(properNoun && !fix.equals(word, ignoreCase = true))
                ) {
                    ic.deleteSurroundingText(word.length, 0)
                    ic.commitText(fix, 1)
                    corrected = true
                    lastCorrection = Correction(word, fix, sep)
                    if (selftest) Log.i("TLTEST", "autocorrect $word -> $fix")
                }
            }
            val n = before.length
            when {
                sep == " " && prefs.doubleSpace && lastKeyWasSpace && !corrected && n >= 2 && before[n - 1] == ' ' &&
                    (before[n - 2].isLetterOrDigit() || before[n - 2] in ")\"'”’") -> {
                    ic.deleteSurroundingText(1, 0)
                    ic.commitText(". ", 1)
                    autoSpaced = false
                }
                sep != " " && autoSpaced && before.endsWith(" ") -> {
                    ic.deleteSurroundingText(1, 0)
                    ic.commitText("$sep ", 1)
                    autoSpaced = true
                }
                else -> {
                    ic.commitText(sep, 1)
                    autoSpaced = false
                }
            }
        } finally {
            ic.endBatchEdit()
        }
    }

    private fun handleEnter() {
        val ic = currentInputConnection ?: return
        val info = currentInputEditorInfo
        lastCorrection = null; autoSpaced = false; lastKeyWasSpace = false
        if (rawInput || info == null) { sendDownUpKeyEvents(KeyEvent.KEYCODE_ENTER); return }
        val action = info.imeOptions and EditorInfo.IME_MASK_ACTION
        val noAction = info.imeOptions and EditorInfo.IME_FLAG_NO_ENTER_ACTION != 0
        val multiLine = info.inputType and InputType.TYPE_TEXT_FLAG_MULTI_LINE != 0
        if (noAction || action == EditorInfo.IME_ACTION_NONE || action == EditorInfo.IME_ACTION_UNSPECIFIED) {
            if (multiLine) ic.commitText("\n", 1) else sendDownUpKeyEvents(KeyEvent.KEYCODE_ENTER)
        } else {
            ic.performEditorAction(action)
        }
        manualShift = false
        scheduleRefresh()
    }

    override fun onDelete() {
        if (mode == Mode.SEARCH) {
            if (query.isNotEmpty()) query.setLength(query.length - lastGraphemeLength(query.toString()))
            updateSearch(); return
        }
        val ic = currentInputConnection ?: return
        if (rawInput) { sendDownUpKeyEvents(KeyEvent.KEYCODE_DEL); return }
        autoSpaced = false; lastKeyWasSpace = false; manualShift = false
        val corr = lastCorrection
        lastCorrection = null
        if (corr != null) {
            val tail = corr.fix + corr.sep
            val before = ic.getTextBeforeCursor(tail.length, 0)?.toString()
            if (before == tail) {
                ic.beginBatchEdit()
                ic.deleteSurroundingText(tail.length, 0)
                ic.commitText(corr.original, 1)
                ic.endBatchEdit()
                if (learnOn && corr.fix.lowercase() != corr.original.lowercase()) {
                    learn(corr.original)
                }
                if (selftest) Log.i("TLTEST", "undo autocorrect -> ${corr.original}")
                scheduleRefresh(); return
            }
        }
        val sel = ic.getSelectedText(0)
        if (!sel.isNullOrEmpty()) { ic.commitText("", 1); scheduleRefresh(); return }
        val before = ic.getTextBeforeCursor(32, 0)
        if (before.isNullOrEmpty()) { sendDownUpKeyEvents(KeyEvent.KEYCODE_DEL); scheduleRefresh(); return }
        ic.deleteSurroundingText(lastGraphemeLength(before.toString()), 0)
        scheduleRefresh()
    }

    override fun onCursorMove(steps: Int) {
        lastCorrection = null; autoSpaced = false
        val code = if (steps < 0) KeyEvent.KEYCODE_DPAD_LEFT else KeyEvent.KEYCODE_DPAD_RIGHT
        repeat(abs(steps)) { sendDownUpKeyEvents(code) }
    }

    override fun onSpaceLongPress() {
        getSystemService(InputMethodManager::class.java)?.showInputMethodPicker()
    }

    // ------------------------------------------------------------------ suggestions

    private val refreshRunnable = Runnable { refreshNow() }
    private fun scheduleRefresh() { main.removeCallbacks(refreshRunnable); main.post(refreshRunnable) }

    private var refreshSeq = 0
    private val worker = Executors.newSingleThreadExecutor()

    private fun learn(w: String) {
        prefs.addLearned(w)
        worker.execute { dict.learn(w) }
    }

    private fun refreshNow() {
        if (!viewsReady || mode != Mode.KEYS) return
        val ic = currentInputConnection ?: return
        val info = currentInputEditorInfo ?: return
        if (kv.layout.shiftable && kv.shift != ShiftState.LOCKED && !manualShift) {
            val caps = autoCapOn && !rawInput && field == FieldKind.TEXT && ic.getCursorCapsMode(info.inputType) != 0
            kv.shift = if (caps) ShiftState.ON else ShiftState.OFF
        }
        if (!suggestOn || !dict.ready) { refreshSeq++; strip.clear(); return }
        val before = ic.getTextBeforeCursor(64, 0)?.toString() ?: ""
        val after = ic.getTextAfterCursor(1, 0)?.toString() ?: ""
        val word = trailingWord(before)
        if (word.isEmpty() || !ic.getSelectedText(0).isNullOrEmpty() || (after.isNotEmpty() && after[0].isLetter())) {
            refreshSeq++; strip.clear(); return
        }
        val seq = ++refreshSeq
        val ac = autoCorrectOn
        worker.execute {
            val r = dict.suggest(word, ac)
            main.post { if (seq == refreshSeq && viewsReady && mode == Mode.KEYS) showSuggestions(word, r) }
        }
    }

    private fun showSuggestions(word: String, r: Dictionary.Result) {
        when {
            r.typedValid -> {
                val o = r.candidates.filter { it != word }
                strip.setSuggestions(listOf(o.getOrNull(0), word, o.getOrNull(1)), -1, -1)
            }
            r.autoCorrect != null && r.autoCorrect != word -> {
                val o = r.candidates.filter { it != word && it != r.autoCorrect }
                strip.setSuggestions(listOf(word, r.autoCorrect, o.getOrNull(0)), 1, 0)
            }
            else -> {
                val o = r.candidates.filter { it != word }
                strip.setSuggestions(listOf(word, o.getOrNull(0), o.getOrNull(1)), -1, 0)
            }
        }
    }

    override fun onSuggestion(word: String, literal: Boolean) {
        val ic = currentInputConnection ?: return
        feedback()
        ic.beginBatchEdit()
        val w = trailingWord(ic.getTextBeforeCursor(64, 0)?.toString() ?: "")
        ic.deleteSurroundingText(w.length, 0)
        ic.commitText("$word ", 1)
        ic.endBatchEdit()
        autoSpaced = true; lastCorrection = null; lastKeyWasSpace = false; manualShift = false
        if (literal && learnOn && !dict.isValid(word)) learn(word)
        scheduleRefresh()
    }

    override fun onToolbar(action: String) {
        feedback()
        when (action) {
            "clipboard" -> setMode(Mode.CLIP)
            "emoji" -> setMode(Mode.EMOJI)
            "settings" -> startActivity(Intent(this, SetupActivity::class.java).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK))
            "hide" -> requestHideSelf(0)
            "paste_chip" -> { chipText?.let { commitPlain(it) }; chipText = null; updateChip() }
        }
    }

    private fun commitPlain(t: String) {
        currentInputConnection?.commitText(t, 1)
        autoSpaced = false; lastCorrection = null
        if (mode == Mode.CLIP) setMode(Mode.KEYS)
    }

    private fun captureClipboard() {
        if (!prefs.clipboardHistory || !learnOn) return
        val t = try { cm?.let { ClipStore.readPrimary(it) } } catch (e: Exception) { null } ?: return
        if (clips.all().firstOrNull()?.text != t) clips.add(t)
    }

    private fun updateChip() {
        val fresh = chipText != null && SystemClock.uptimeMillis() - chipTime < 60_000
        if (!fresh) chipText = null
        strip.clipChip = chipText
    }

    // ------------------------------------------------------------------ emoji panel

    override fun onEmoji(e: String) {
        currentInputConnection?.commitText(e, 1)
        autoSpaced = false; lastCorrection = null
    }

    override fun onAbc() = setMode(Mode.KEYS)

    override fun onSearchOpen() = setMode(Mode.SEARCH)

    companion object {
        fun isWordChar(c: Char) = c.isLetter() || c == '\'' || c == '’'

        /** Word immediately before the cursor (letters and apostrophes). */
        fun trailingWord(before: String): String {
            var i = before.length
            while (i > 0 && isWordChar(before[i - 1])) i--
            if (i > 0 && before[i - 1].isDigit()) return ""
            var w = before.substring(i)
            while (w.isNotEmpty() && !w[0].isLetter()) w = w.substring(1)
            return w
        }

        fun startOfSentence(prefix: String): Boolean {
            val t = prefix.trimEnd(' ')
            return t.isEmpty() || t.last() in ".!?\n"
        }

        fun lastGraphemeLength(s: String): Int {
            if (s.isEmpty()) return 0
            val bi = android.icu.text.BreakIterator.getCharacterInstance()
            bi.setText(s)
            val prev = bi.preceding(s.length)
            return if (prev == android.icu.text.BreakIterator.DONE) 1 else s.length - prev
        }
    }
}

/** Sizes itself to the keyboard column; the overlay is stretched to exactly that size (never the whole screen). */
class ImeRoot(ctx: android.content.Context) : FrameLayout(ctx) {
    override fun onMeasure(widthMeasureSpec: Int, heightMeasureSpec: Int) {
        val column = getChildAt(0)
        column.measure(widthMeasureSpec, MeasureSpec.makeMeasureSpec(0, MeasureSpec.UNSPECIFIED))
        val w = column.measuredWidth
        val h = column.measuredHeight
        for (i in 1 until childCount) {
            getChildAt(i).measure(MeasureSpec.makeMeasureSpec(w, MeasureSpec.EXACTLY), MeasureSpec.makeMeasureSpec(h, MeasureSpec.EXACTLY))
        }
        setMeasuredDimension(w, h)
    }
}
