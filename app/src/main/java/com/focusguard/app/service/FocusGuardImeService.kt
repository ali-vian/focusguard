package com.focusguard.app.service

import android.content.ClipboardManager
import android.content.Context
import android.graphics.Color
import android.graphics.Typeface
import android.graphics.drawable.GradientDrawable
import android.graphics.drawable.LayerDrawable
import android.inputmethodservice.InputMethodService
import android.os.Handler
import android.os.Looper
import android.text.InputType
import android.util.TypedValue
import android.view.Gravity
import android.view.HapticFeedbackConstants
import android.view.KeyEvent
import android.view.MotionEvent
import android.view.View
import android.view.ViewGroup
import android.view.inputmethod.EditorInfo
import android.view.inputmethod.InputMethodManager
import android.widget.LinearLayout
import android.widget.PopupWindow
import android.widget.ScrollView
import android.widget.TextView
import com.focusguard.app.FocusGuardApp
import com.focusguard.app.data.local.PackageCategory
import com.focusguard.app.data.preferences.GuardSettings
import com.focusguard.app.guard.CompiledKeyword
import com.focusguard.app.guard.KeywordMatcher
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.cancel
import kotlinx.coroutines.launch
import kotlin.math.abs

/**
 * F2 (Lapisan Utama): Keyboard ringan bergaya Gboard Light (Material 3).
 * Fitur:
 * - Baris angka permanen (bisa toggle dari toolbar)
 * - Shift 3 mode (normal, shift 1x, CAPS LOCK double-tap) + auto-kapitalisasi
 * - Popup preview huruf saat ditekan + haptic feedback
 * - Geser spasi kiri/kanan untuk memindahkan kursor + double-spasi jadi titik
 * - Panel simbol 2 halaman (?123 & =\<) + panel Emoji
 * - Tombol tempel aman (memeriksa clipboard terhadap kata kunci sebelum paste)
 * - Pemblokiran kata kunci 100% lokal (kolom sandi otomatis dilewati)
 */
class FocusGuardImeService : InputMethodService() {

    private enum class ShiftState { OFF, ONCE, LOCKED }
    private enum class KeyboardPage { LETTERS, SYMBOLS_1, SYMBOLS_2, EMOJI }

    private val serviceScope = CoroutineScope(SupervisorJob() + Dispatchers.IO)
    private val mainHandler = Handler(Looper.getMainLooper())

    @Volatile
    private var settings: GuardSettings = GuardSettings()

    @Volatile
    private var browserPackages: Set<String> = emptySet()

    @Volatile
    private var compiledKeywords: List<CompiledKeyword> = emptyList()

    private var shiftState = ShiftState.OFF
    private var currentPage = KeyboardPage.LETTERS
    private var showNumberRow = true
    private var lastShiftTapAt = 0L
    private var lastSpaceTapAt = 0L
    private var lastLogAt = 0L

    private var statusText: TextView? = null
    private var keysContainer: LinearLayout? = null
    private var previewPopup: PopupWindow? = null
    private var previewText: TextView? = null

    private val resetStatusRunnable = Runnable { showDefaultStatus() }

    private var isBackspaceHeld = false
    private val backspaceRepeatRunnable = object : Runnable {
        override fun run() {
            if (isBackspaceHeld) {
                deleteOneChar()
                mainHandler.postDelayed(this, 60L)
            }
        }
    }

    override fun onCreate() {
        super.onCreate()
        val app = application as FocusGuardApp
        serviceScope.launch {
            app.repository.prefs.settingsFlow.collect { settings = it }
        }
        serviceScope.launch {
            app.repository.monitoredPackagesFlow.collect { list ->
                browserPackages = list
                    .filter { it.enabled && it.category == PackageCategory.BROWSER.name }
                    .map { it.packageName }
                    .toSet()
            }
        }
        serviceScope.launch {
            app.repository.keywordsFlow.collect { list ->
                compiledKeywords = KeywordMatcher.compile(list)
            }
        }
    }

    override fun onDestroy() {
        dismissPreview()
        mainHandler.removeCallbacksAndMessages(null)
        serviceScope.cancel()
        super.onDestroy()
    }

    override fun onCreateInputView(): View {
        val root = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            setBackgroundColor(Color.parseColor("#ECEFF1"))
            setPadding(dp(4), dp(4), dp(4), dp(10))
        }

        val toolbar = buildToolbar()
        val keysHost = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
        }
        keysContainer = keysHost

        root.addView(
            toolbar,
            LinearLayout.LayoutParams(
                LinearLayout.LayoutParams.MATCH_PARENT,
                dp(38)
            ).apply { bottomMargin = dp(4) }
        )
        root.addView(
            keysHost,
            LinearLayout.LayoutParams(
                LinearLayout.LayoutParams.MATCH_PARENT,
                LinearLayout.LayoutParams.WRAP_CONTENT
            )
        )

        rebuildKeys()
        return root
    }

    override fun onStartInputView(info: EditorInfo?, restarting: Boolean) {
        super.onStartInputView(info, restarting)
        currentPage = KeyboardPage.LETTERS
        applyAutoCapitalization()
        showDefaultStatus()
        rebuildKeys()
    }

    override fun onFinishInputView(finishingInput: Boolean) {
        dismissPreview()
        isBackspaceHeld = false
        mainHandler.removeCallbacks(backspaceRepeatRunnable)
        super.onFinishInputView(finishingInput)
    }

    private fun buildToolbar(): View {
        val bar = LinearLayout(this).apply {
            orientation = LinearLayout.HORIZONTAL
            gravity = Gravity.CENTER_VERTICAL
            setPadding(dp(6), 0, dp(4), 0)
        }

        val statusChip = TextView(this).apply {
            text = "FocusGuard"
            setTextColor(Color.parseColor("#5F6368"))
            setTextSize(TypedValue.COMPLEX_UNIT_SP, 12f)
            setTypeface(typeface, Typeface.NORMAL)
            maxLines = 1
            gravity = Gravity.CENTER_VERTICAL or Gravity.START
            setPadding(dp(10), dp(4), dp(10), dp(4))
        }
        statusText = statusChip

        bar.addView(statusChip, LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f))
        bar.addView(toolbarIconButton("123") {
            showNumberRow = !showNumberRow
            if (currentPage != KeyboardPage.LETTERS) currentPage = KeyboardPage.LETTERS
            rebuildKeys()
        })
        bar.addView(toolbarIconButton("☺") {
            currentPage = if (currentPage == KeyboardPage.EMOJI) KeyboardPage.LETTERS else KeyboardPage.EMOJI
            rebuildKeys()
        })
        bar.addView(toolbarIconButton("📋") {
            handleSafePaste()
        })
        bar.addView(toolbarIconButton("🌐") {
            val imm = getSystemService(INPUT_METHOD_SERVICE) as InputMethodManager
            imm.showInputMethodPicker()
        })

        return bar
    }

    private fun toolbarIconButton(label: String, onClick: () -> Unit): View {
        return TextView(this).apply {
            text = label
            setTextColor(Color.parseColor("#3C4043"))
            setTextSize(TypedValue.COMPLEX_UNIT_SP, if (label == "123") 11f else 15f)
            setTypeface(typeface, if (label == "123") Typeface.BOLD else Typeface.NORMAL)
            gravity = Gravity.CENTER
            minWidth = dp(38)
            layoutParams = LinearLayout.LayoutParams(dp(40), dp(34)).apply {
                marginStart = dp(2)
            }
            background = GradientDrawable().apply {
                setColor(Color.TRANSPARENT)
                cornerRadius = dp(18).toFloat()
            }
            setOnClickListener {
                performHapticFeedback(HapticFeedbackConstants.KEYBOARD_TAP)
                onClick()
            }
        }
    }

    private fun showDefaultStatus() {
        val label = statusText ?: return
        val filtering = shouldFilterCurrentEditor() && settings.f2ImeEnabled
        when {
            isPasswordField(currentInputEditorInfo) -> {
                label.text = "• Sandi (filter nonaktif)"
                label.setTextColor(Color.parseColor("#80868B"))
                label.background = null
            }
            filtering -> {
                label.text = "● Filter aktif"
                label.setTextColor(Color.parseColor("#1A73E8"))
                label.background = null
            }
            else -> {
                label.text = "FocusGuard"
                label.setTextColor(Color.parseColor("#5F6368"))
                label.background = null
            }
        }
    }

    private fun showBlockedPill() {
        val label = statusText ?: return
        mainHandler.removeCallbacks(resetStatusRunnable)
        label.text = "● Kata kunci diblokir"
        label.setTextColor(Color.WHITE)
        label.background = GradientDrawable().apply {
            setColor(Color.parseColor("#202124"))
            cornerRadius = dp(16).toFloat()
        }
        mainHandler.postDelayed(resetStatusRunnable, 1700L)
    }

    private fun rebuildKeys() {
        val host = keysContainer ?: return
        host.removeAllViews()

        if (currentPage == KeyboardPage.EMOJI) {
            host.addView(buildEmojiPanel())
            return
        }

        if (showNumberRow && currentPage == KeyboardPage.LETTERS) {
            val numRow = createKeyRow(listOf("1", "2", "3", "4", "5", "6", "7", "8", "9", "0"), rowHeightDp = 40)
            host.addView(numRow)
        }

        val rows: List<List<String>> = when (currentPage) {
            KeyboardPage.LETTERS -> listOf(
                listOf("q", "w", "e", "r", "t", "y", "u", "i", "o", "p"),
                listOf("a", "s", "d", "f", "g", "h", "j", "k", "l"),
                listOf("SHIFT", "z", "x", "c", "v", "b", "n", "m", "DEL")
            )
            KeyboardPage.SYMBOLS_1 -> listOf(
                listOf("1", "2", "3", "4", "5", "6", "7", "8", "9", "0"),
                listOf("@", "#", "Rp", "_", "&", "-", "+", "(", ")", "/"),
                listOf("SYM2", "*", "\"", "'", ":", ";", "!", "?", "DEL")
            )
            KeyboardPage.SYMBOLS_2 -> listOf(
                listOf("~", "`", "|", "•", "√", "π", "÷", "×", "¶", "△"),
                listOf("£", "¢", "€", "¥", "^", "°", "=", "{", "}", "\\"),
                listOf("SYM1", "%", "©", "®", "™", "✓", "[", "]", "DEL")
            )
            KeyboardPage.EMOJI -> emptyList()
        }

        rows.forEachIndexed { rowIndex, rowKeys ->
            val padSide = if (rowIndex == 1 && currentPage == KeyboardPage.LETTERS) dp(16) else 0
            val rowView = createKeyRow(rowKeys, rowHeightDp = 49, horizontalPadPx = padSide)
            host.addView(rowView)
        }

        host.addView(buildBottomRow())
    }

    private fun createKeyRow(keys: List<String>, rowHeightDp: Int, horizontalPadPx: Int = 0): View {
        val row = LinearLayout(this).apply {
            orientation = LinearLayout.HORIZONTAL
            gravity = Gravity.CENTER
            setPadding(horizontalPadPx, 0, horizontalPadPx, 0)
        }
        for (code in keys) {
            val weight = when (code) {
                "SHIFT", "DEL", "SYM1", "SYM2" -> 1.45f
                else -> 1f
            }
            val key = createKeyView(code)
            row.addView(
                key,
                LinearLayout.LayoutParams(0, dp(rowHeightDp), weight).apply {
                    setMargins(dp(2), dp(3), dp(2), dp(3))
                }
            )
        }
        return row
    }

    private fun buildBottomRow(): View {
        val row = LinearLayout(this).apply {
            orientation = LinearLayout.HORIZONTAL
            gravity = Gravity.CENTER
        }

        val actionSymbol = when (currentInputEditorInfo?.imeOptions?.and(EditorInfo.IME_MASK_ACTION)) {
            EditorInfo.IME_ACTION_SEARCH -> "⌕"
            EditorInfo.IME_ACTION_GO -> "→"
            EditorInfo.IME_ACTION_SEND -> "➤"
            EditorInfo.IME_ACTION_NEXT -> "⇥"
            EditorInfo.IME_ACTION_DONE -> "✓"
            else -> "↵"
        }

        val modeKey = if (currentPage == KeyboardPage.LETTERS) "?123" else "ABC"
        row.addView(createKeyView(modeKey), keyParams(1.45f))
        row.addView(createKeyView(","), keyParams(0.9f))
        row.addView(createKeyView("GLOBE"), keyParams(0.95f))
        row.addView(createSpacebarView(), keyParams(4.1f))
        row.addView(createKeyView("."), keyParams(0.9f))
        row.addView(createKeyView("ENTER", customLabel = actionSymbol), keyParams(1.65f))
        return row
    }

    private fun keyParams(weight: Float): LinearLayout.LayoutParams {
        return LinearLayout.LayoutParams(0, dp(48), weight).apply {
            setMargins(dp(2), dp(3), dp(2), dp(3))
        }
    }

    private fun createKeyView(code: String, customLabel: String? = null): View {
        val isSpecial = code in setOf("SHIFT", "DEL", "ABC", "?123", "SYM1", "SYM2", "GLOBE", "ENTER")
        val label = customLabel ?: when (code) {
            "SHIFT" -> when (shiftState) {
                ShiftState.OFF -> "⇧"
                ShiftState.ONCE -> "⬆"
                ShiftState.LOCKED -> "⇪"
            }
            "DEL" -> "⌫"
            "GLOBE" -> "🌐"
            "SYM2" -> "=\\<"
            "SYM1" -> "?123"
            else -> if (currentPage == KeyboardPage.LETTERS && shiftState != ShiftState.OFF && code.length == 1) {
                code.uppercase()
            } else {
                code
            }
        }

        val fillColor = when {
            code == "ENTER" -> Color.parseColor("#1A73E8")
            code == "SHIFT" && shiftState != ShiftState.OFF -> Color.parseColor("#D2E3FC")
            isSpecial -> Color.parseColor("#DCE2E8")
            else -> Color.WHITE
        }
        val shadowColor = when {
            code == "ENTER" -> Color.parseColor("#1558B0")
            isSpecial -> Color.parseColor("#B9C0C8")
            else -> Color.parseColor("#C2C7CE")
        }
        val textColor = when {
            code == "ENTER" -> Color.WHITE
            code == "SHIFT" && shiftState != ShiftState.OFF -> Color.parseColor("#1A73E8")
            else -> Color.parseColor("#202124")
        }

        val cornerRadiusPx = if (code == "ENTER") dp(24).toFloat() else dp(7).toFloat()

        return TextView(this).apply {
            text = label
            setTextColor(textColor)
            val fontSize = when {
                code == "ENTER" -> 20f
                label.length > 2 -> 13f
                else -> 19f
            }
            setTextSize(TypedValue.COMPLEX_UNIT_SP, fontSize)
            setTypeface(typeface, if (isSpecial && code != "GLOBE") Typeface.NORMAL else Typeface.NORMAL)
            gravity = Gravity.CENTER
            background = createKeyDrawable(fillColor, shadowColor, cornerRadiusPx)

            if (code == "DEL") {
                setOnTouchListener { v, event ->
                    when (event.action) {
                        MotionEvent.ACTION_DOWN -> {
                            v.performHapticFeedback(HapticFeedbackConstants.KEYBOARD_TAP)
                            v.alpha = 0.72f
                            deleteOneChar()
                            isBackspaceHeld = true
                            mainHandler.postDelayed(backspaceRepeatRunnable, 360L)
                            true
                        }
                        MotionEvent.ACTION_UP, MotionEvent.ACTION_CANCEL -> {
                            v.alpha = 1f
                            isBackspaceHeld = false
                            mainHandler.removeCallbacks(backspaceRepeatRunnable)
                            true
                        }
                        else -> false
                    }
                }
            } else {
                setOnTouchListener { v, event ->
                    when (event.action) {
                        MotionEvent.ACTION_DOWN -> {
                            v.performHapticFeedback(HapticFeedbackConstants.KEYBOARD_TAP)
                            v.alpha = 0.8f
                            if (!isSpecial && code.length == 1) {
                                showKeyPreview(v, label)
                            }
                            false
                        }
                        MotionEvent.ACTION_UP, MotionEvent.ACTION_CANCEL -> {
                            v.alpha = 1f
                            dismissPreview()
                            false
                        }
                        else -> false
                    }
                }
                setOnClickListener { handleKeyPress(code) }
            }
        }
    }

    /**
     * Spacebar bergaya Gboard:
     * - Ketuk 2x cepat -> sisipkan titik ". "
     * - Geser kiri/kanan -> pindahkan kursor!
     */
    private fun createSpacebarView(): View {
        var downX = 0f
        var lastMoveX = 0f
        var isSwipingCursor = false

        return TextView(this).apply {
            text = "Bahasa Indonesia"
            setTextColor(Color.parseColor("#5F6368"))
            setTextSize(TypedValue.COMPLEX_UNIT_SP, 12f)
            gravity = Gravity.CENTER
            background = createKeyDrawable(Color.WHITE, Color.parseColor("#C2C7CE"), dp(7).toFloat())

            setOnTouchListener { v, event ->
                when (event.action) {
                    MotionEvent.ACTION_DOWN -> {
                        v.performHapticFeedback(HapticFeedbackConstants.KEYBOARD_TAP)
                        v.alpha = 0.82f
                        downX = event.x
                        lastMoveX = event.x
                        isSwipingCursor = false
                        true
                    }
                    MotionEvent.ACTION_MOVE -> {
                        val deltaFromDown = event.x - downX
                        if (!isSwipingCursor && abs(deltaFromDown) > dp(16)) {
                            isSwipingCursor = true
                        }
                        if (isSwipingCursor) {
                            val step = event.x - lastMoveX
                            val threshold = dp(14)
                            if (abs(step) >= threshold) {
                                val steps = (step / threshold).toInt()
                                moveCursor(steps)
                                lastMoveX += steps * threshold
                            }
                        }
                        true
                    }
                    MotionEvent.ACTION_UP -> {
                        v.alpha = 1f
                        if (!isSwipingCursor) {
                            handleSpaceTap()
                        }
                        true
                    }
                    MotionEvent.ACTION_CANCEL -> {
                        v.alpha = 1f
                        true
                    }
                    else -> false
                }
            }
        }
    }

    private fun buildEmojiPanel(): View {
        val wrapper = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
        }
        val emojis = listOf(
            "😀", "😂", "🤣", "😊", "😍", "🥰", "😘", "😎",
            "🤔", "😅", "😭", "😢", "😡", "😴", "🤯", "🥳",
            "👍", "👎", "🙏", "👏", "🤝", "✌️", "👌", "💪",
            "❤️", "💙", "💚", "🔥", "✨", "🎉", "💯", "⭐",
            "☕", "🍕", "🚀", "📌", "📚", "💻", "📱", "⏰"
        )
        val scroll = ScrollView(this).apply {
            layoutParams = LinearLayout.LayoutParams(
                LinearLayout.LayoutParams.MATCH_PARENT,
                dp(168)
            )
        }
        val grid = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
        }
        emojis.chunked(8).forEach { chunk ->
            val r = LinearLayout(this).apply {
                orientation = LinearLayout.HORIZONTAL
            }
            chunk.forEach { emoji ->
                val tv = TextView(this).apply {
                    text = emoji
                    setTextSize(TypedValue.COMPLEX_UNIT_SP, 24f)
                    gravity = Gravity.CENTER
                    setOnClickListener {
                        performHapticFeedback(HapticFeedbackConstants.KEYBOARD_TAP)
                        currentInputConnection?.commitText(emoji, 1)
                    }
                }
                r.addView(tv, LinearLayout.LayoutParams(0, dp(42), 1f))
            }
            grid.addView(r)
        }
        scroll.addView(grid)
        wrapper.addView(scroll)

        val footer = LinearLayout(this).apply {
            orientation = LinearLayout.HORIZONTAL
            gravity = Gravity.CENTER
            setPadding(0, dp(4), 0, 0)
        }
        footer.addView(createKeyView("ABC"), keyParams(1.6f))
        footer.addView(createSpacebarView(), keyParams(4.4f))
        footer.addView(createKeyView("DEL"), keyParams(1.6f))
        wrapper.addView(footer)
        return wrapper
    }

    private fun handleKeyPress(code: String) {
        when (code) {
            "SHIFT" -> {
                val now = System.currentTimeMillis()
                shiftState = when {
                    shiftState == ShiftState.LOCKED -> ShiftState.OFF
                    shiftState == ShiftState.ONCE && now - lastShiftTapAt < 350L -> ShiftState.LOCKED
                    shiftState == ShiftState.ONCE -> ShiftState.OFF
                    else -> ShiftState.ONCE
                }
                lastShiftTapAt = now
                rebuildKeys()
            }
            "?123", "SYM1" -> {
                currentPage = KeyboardPage.SYMBOLS_1
                rebuildKeys()
            }
            "SYM2" -> {
                currentPage = KeyboardPage.SYMBOLS_2
                rebuildKeys()
            }
            "ABC" -> {
                currentPage = KeyboardPage.LETTERS
                rebuildKeys()
            }
            "GLOBE" -> {
                val imm = getSystemService(INPUT_METHOD_SERVICE) as InputMethodManager
                imm.showInputMethodPicker()
            }
            "ENTER" -> {
                if (checkAndBlockIfForbidden(pendingAppend = "")) return
                performEnterAction()
                shiftState = ShiftState.OFF
                rebuildKeys()
            }
            else -> {
                val out = if (currentPage == KeyboardPage.LETTERS && shiftState != ShiftState.OFF && code.length == 1) {
                    code.uppercase()
                } else {
                    code
                }
                if (checkAndBlockIfForbidden(pendingAppend = out)) return
                currentInputConnection?.commitText(out, 1)
                if (shiftState == ShiftState.ONCE && currentPage == KeyboardPage.LETTERS) {
                    shiftState = ShiftState.OFF
                    rebuildKeys()
                }
            }
        }
    }

    private fun handleSpaceTap() {
        val now = System.currentTimeMillis()
        val ic = currentInputConnection
        if (now - lastSpaceTapAt < 320L && ic != null) {
            val prev = ic.getTextBeforeCursor(2, 0)?.toString().orEmpty()
            if (prev.length == 2 && prev[0].isLetterOrDigit() && prev[1] == ' ') {
                if (checkAndBlockIfForbidden(pendingAppend = "")) return
                ic.deleteSurroundingText(1, 0)
                ic.commitText(". ", 1)
                lastSpaceTapAt = 0L
                applyAutoCapitalization()
                rebuildKeys()
                return
            }
        }
        lastSpaceTapAt = now
        if (checkAndBlockIfForbidden(pendingAppend = " ")) return
        ic?.commitText(" ", 1)
        applyAutoCapitalization()
        if (currentPage == KeyboardPage.LETTERS) rebuildKeys()
    }

    private fun handleSafePaste() {
        val cm = getSystemService(Context.CLIPBOARD_SERVICE) as ClipboardManager
        val clipText = cm.primaryClip?.getItemAt(0)?.coerceToText(this)?.toString().orEmpty()
        if (clipText.isEmpty()) return
        if (checkAndBlockIfForbidden(pendingAppend = clipText)) return
        currentInputConnection?.commitText(clipText, 1)
    }

    private fun moveCursor(steps: Int) {
        val ic = currentInputConnection ?: return
        val keyCode = if (steps > 0) KeyEvent.KEYCODE_DPAD_RIGHT else KeyEvent.KEYCODE_DPAD_LEFT
        repeat(abs(steps).coerceAtMost(8)) {
            ic.sendKeyEvent(KeyEvent(KeyEvent.ACTION_DOWN, keyCode))
            ic.sendKeyEvent(KeyEvent(KeyEvent.ACTION_UP, keyCode))
        }
    }

    private fun deleteOneChar() {
        val ic = currentInputConnection ?: return
        val selected = ic.getSelectedText(0)
        if (!selected.isNullOrEmpty()) {
            ic.commitText("", 1)
        } else {
            ic.deleteSurroundingText(1, 0)
        }
        applyAutoCapitalization()
    }

    private fun applyAutoCapitalization() {
        if (shiftState == ShiftState.LOCKED || isPasswordField(currentInputEditorInfo)) return
        val info = currentInputEditorInfo ?: return
        val isUriOrEmail = (info.inputType and InputType.TYPE_MASK_VARIATION).let {
            it == InputType.TYPE_TEXT_VARIATION_URI || it == InputType.TYPE_TEXT_VARIATION_EMAIL_ADDRESS
        }
        if (isUriOrEmail) {
            shiftState = ShiftState.OFF
            return
        }
        val before = currentInputConnection?.getTextBeforeCursor(4, 0)?.toString().orEmpty()
        shiftState = if (before.isEmpty() || before.endsWith(". ") || before.endsWith("! ") || before.endsWith("? ") || before.endsWith("\n")) {
            ShiftState.ONCE
        } else {
            ShiftState.OFF
        }
    }

    private fun performEnterAction() {
        val ic = currentInputConnection ?: return
        val actionId = currentInputEditorInfo?.imeOptions?.and(EditorInfo.IME_MASK_ACTION) ?: EditorInfo.IME_ACTION_UNSPECIFIED
        val handled = when (actionId) {
            EditorInfo.IME_ACTION_SEARCH,
            EditorInfo.IME_ACTION_GO,
            EditorInfo.IME_ACTION_SEND,
            EditorInfo.IME_ACTION_DONE,
            EditorInfo.IME_ACTION_NEXT -> ic.performEditorAction(actionId)
            else -> false
        }
        if (!handled) {
            ic.sendKeyEvent(KeyEvent(KeyEvent.ACTION_DOWN, KeyEvent.KEYCODE_ENTER))
            ic.sendKeyEvent(KeyEvent(KeyEvent.ACTION_UP, KeyEvent.KEYCODE_ENTER))
        }
    }

    private fun checkAndBlockIfForbidden(pendingAppend: String): Boolean {
        if (!settings.f2ImeEnabled || compiledKeywords.isEmpty()) return false
        if (!shouldFilterCurrentEditor()) return false

        val ic = currentInputConnection ?: return false
        val before = ic.getTextBeforeCursor(120, 0)?.toString().orEmpty()
        val after = ic.getTextAfterCursor(120, 0)?.toString().orEmpty()
        val candidate = before + pendingAppend + after

        val match = KeywordMatcher.findMatch(candidate, compiledKeywords) ?: return false

        ic.deleteSurroundingText(before.length.coerceAtMost(200), after.length.coerceAtMost(200))
        showBlockedPill()

        val now = System.currentTimeMillis()
        if (now - lastLogAt > 1200L) {
            lastLogAt = now
            val pkg = currentInputEditorInfo?.packageName ?: "unknown"
            val app = application as FocusGuardApp
            serviceScope.launch {
                app.repository.logEvent("F2_IME", pkg, "Query dicegat rule#${match.keywordId} (${match.mode.name})")
            }
        }
        return true
    }

    private fun shouldFilterCurrentEditor(): Boolean {
        val info = currentInputEditorInfo ?: return false
        if (isPasswordField(info)) return false
        val pkg = info.packageName.orEmpty()
        if (pkg == packageName) return false

        if (!settings.f2BrowserOnlyMode) return true
        if (pkg in browserPackages) return true

        val variation = info.inputType and InputType.TYPE_MASK_VARIATION
        val isUrlOrWeb = variation == InputType.TYPE_TEXT_VARIATION_URI ||
            variation == InputType.TYPE_TEXT_VARIATION_WEB_EDIT_TEXT
        val action = info.imeOptions and EditorInfo.IME_MASK_ACTION
        return isUrlOrWeb || action == EditorInfo.IME_ACTION_SEARCH || action == EditorInfo.IME_ACTION_GO
    }

    private fun isPasswordField(info: EditorInfo?): Boolean {
        if (info == null) return false
        val inputClass = info.inputType and InputType.TYPE_MASK_CLASS
        val variation = info.inputType and InputType.TYPE_MASK_VARIATION
        return (inputClass == InputType.TYPE_CLASS_TEXT && (
            variation == InputType.TYPE_TEXT_VARIATION_PASSWORD ||
                variation == InputType.TYPE_TEXT_VARIATION_VISIBLE_PASSWORD ||
                variation == InputType.TYPE_TEXT_VARIATION_WEB_PASSWORD
            )) || (inputClass == InputType.TYPE_CLASS_NUMBER &&
            variation == InputType.TYPE_NUMBER_VARIATION_PASSWORD)
    }

    private fun showKeyPreview(anchor: View, label: String) {
        val tv = previewText ?: TextView(this).apply {
            setTextColor(Color.parseColor("#202124"))
            setTextSize(TypedValue.COMPLEX_UNIT_SP, 26f)
            gravity = Gravity.CENTER
            background = GradientDrawable().apply {
                setColor(Color.WHITE)
                cornerRadius = dp(10).toFloat()
                setStroke(dp(1), Color.parseColor("#DADCE0"))
            }
            elevation = dp(4).toFloat()
        }.also { previewText = it }

        tv.text = label
        val pw = previewPopup ?: PopupWindow(tv, dp(48), dp(54), false).apply {
            isTouchable = false
            isOutsideTouchable = false
        }.also { previewPopup = it }

        try {
            if (pw.isShowing) pw.dismiss()
            val xOff = (anchor.width - dp(48)) / 2
            val yOff = -(anchor.height + dp(60))
            pw.showAsDropDown(anchor, xOff, yOff)
        } catch (_: Exception) {
        }
    }

    private fun dismissPreview() {
        try {
            previewPopup?.dismiss()
        } catch (_: Exception) {
        }
    }

    private fun createKeyDrawable(fill: Int, bottomShadow: Int, radiusPx: Float): LayerDrawable {
        val shadow = GradientDrawable().apply {
            setColor(bottomShadow)
            cornerRadius = radiusPx
        }
        val face = GradientDrawable().apply {
            setColor(fill)
            cornerRadius = radiusPx
        }
        return LayerDrawable(arrayOf(shadow, face)).apply {
            setLayerInset(1, 0, 0, 0, dp(1))
        }
    }

    private fun dp(value: Int): Int {
        return TypedValue.applyDimension(
            TypedValue.COMPLEX_UNIT_DIP,
            value.toFloat(),
            resources.displayMetrics
        ).toInt()
    }
}
