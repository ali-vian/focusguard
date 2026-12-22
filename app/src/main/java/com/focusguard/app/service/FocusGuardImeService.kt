package com.focusguard.app.service

import android.graphics.Color
import android.graphics.Typeface
import android.graphics.drawable.GradientDrawable
import android.inputmethodservice.InputMethodService
import android.os.Handler
import android.os.Looper
import android.text.InputType
import android.util.TypedValue
import android.view.Gravity
import android.view.KeyEvent
import android.view.MotionEvent
import android.view.View
import android.view.inputmethod.EditorInfo
import android.view.inputmethod.InputMethodManager
import android.widget.LinearLayout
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

/**
 * F2 (Lapisan Utama): Keyboard Kustom Ringan (InputMethodService).
 * Menyaring/memblokir kata kunci terlarang secara 100% lokal SEBELUM dikirim
 * saat mengetik di address bar atau kolom pencarian browser/Google.
 */
class FocusGuardImeService : InputMethodService() {

    private val serviceScope = CoroutineScope(SupervisorJob() + Dispatchers.IO)
    private val mainHandler = Handler(Looper.getMainLooper())

    @Volatile
    private var settings: GuardSettings = GuardSettings()

    @Volatile
    private var browserPackages: Set<String> = emptySet()

    @Volatile
    private var compiledKeywords: List<CompiledKeyword> = emptyList()

    private var isShifted = false
    private var isSymbolsMode = false
    private var lastLogAt = 0L

    private var rootContainer: LinearLayout? = null
    private var statusBarText: TextView? = null
    private var keysContainer: LinearLayout? = null

    private val resetStatusRunnable = Runnable { showDefaultStatus() }

    private var isBackspaceHeld = false
    private val backspaceRepeatRunnable = object : Runnable {
        override fun run() {
            if (isBackspaceHeld) {
                deleteOneChar()
                mainHandler.postDelayed(this, 65L)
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
        mainHandler.removeCallbacksAndMessages(null)
        serviceScope.cancel()
        super.onDestroy()
    }

    override fun onCreateInputView(): View {
        val root = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            setBackgroundColor(Color.parseColor("#0F172A"))
            setPadding(dp(4), dp(4), dp(4), dp(10))
        }

        val statusStrip = TextView(this).apply {
            text = "FocusGuard Keyboard — filter lokal aktif"
            setTextColor(Color.parseColor("#94A3B8"))
            setTextSize(TypedValue.COMPLEX_UNIT_SP, 11f)
            gravity = Gravity.CENTER
            setPadding(dp(10), dp(6), dp(10), dp(6))
            background = GradientDrawable().apply {
                setColor(Color.parseColor("#131C31"))
                cornerRadius = dp(8).toFloat()
            }
        }
        statusBarText = statusStrip

        val keysHost = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            setPadding(0, dp(4), 0, 0)
        }
        keysContainer = keysHost

        root.addView(
            statusStrip,
            LinearLayout.LayoutParams(
                LinearLayout.LayoutParams.MATCH_PARENT,
                LinearLayout.LayoutParams.WRAP_CONTENT
            ).apply {
                setMargins(dp(2), dp(0), dp(2), dp(2))
            }
        )
        root.addView(
            keysHost,
            LinearLayout.LayoutParams(
                LinearLayout.LayoutParams.MATCH_PARENT,
                LinearLayout.LayoutParams.WRAP_CONTENT
            )
        )

        rootContainer = root
        rebuildKeys()
        return root
    }

    override fun onStartInputView(info: EditorInfo?, restarting: Boolean) {
        super.onStartInputView(info, restarting)
        isSymbolsMode = false
        isShifted = false
        showDefaultStatus()
        rebuildKeys()
    }

    private fun showDefaultStatus() {
        val strip = statusBarText ?: return
        val filteringHere = shouldFilterCurrentEditor()
        if (isPasswordField(currentInputEditorInfo)) {
            strip.text = "FocusGuard • kolom sandi (tanpa filter)"
            strip.setTextColor(Color.parseColor("#64748B"))
        } else if (filteringHere && settings.f2ImeEnabled) {
            strip.text = "FocusGuard aktif • penyaringan pencarian lokal"
            strip.setTextColor(Color.parseColor("#38BDF8"))
        } else {
            strip.text = "FocusGuard Keyboard"
            strip.setTextColor(Color.parseColor("#94A3B8"))
        }
        strip.background = GradientDrawable().apply {
            setColor(Color.parseColor("#131C31"))
            cornerRadius = dp(8).toFloat()
        }
    }

    private fun showBlockedBanner() {
        val strip = statusBarText ?: return
        mainHandler.removeCallbacks(resetStatusRunnable)
        strip.text = "Kata kunci diblokir oleh FocusGuard"
        strip.setTextColor(Color.parseColor("#FDBA74"))
        strip.background = GradientDrawable().apply {
            setColor(Color.parseColor("#431407"))
            cornerRadius = dp(8).toFloat()
            setStroke(dp(1), Color.parseColor("#F97316"))
        }
        mainHandler.postDelayed(resetStatusRunnable, 2200L)
    }

    private fun rebuildKeys() {
        val host = keysContainer ?: return
        host.removeAllViews()

        val rows: List<List<String>> = if (isSymbolsMode) {
            listOf(
                listOf("1", "2", "3", "4", "5", "6", "7", "8", "9", "0"),
                listOf("@", "#", "$", "_", "&", "-", "+", "(", ")", "/"),
                listOf("ABC", "*", "\"", "'", ":", ";", "!", "?", "DEL")
            )
        } else {
            listOf(
                listOf("q", "w", "e", "r", "t", "y", "u", "i", "o", "p"),
                listOf("a", "s", "d", "f", "g", "h", "j", "k", "l"),
                listOf("SHIFT", "z", "x", "c", "v", "b", "n", "m", "DEL")
            )
        }

        for ((rowIndex, rowKeys) in rows.withIndex()) {
            val rowLayout = LinearLayout(this).apply {
                orientation = LinearLayout.HORIZONTAL
                gravity = Gravity.CENTER
                if (rowIndex == 1 && !isSymbolsMode) {
                    setPadding(dp(16), 0, dp(16), 0)
                }
            }
            for (keyCode in rowKeys) {
                val weight = when (keyCode) {
                    "SHIFT", "DEL", "ABC" -> 1.45f
                    else -> 1f
                }
                val view = createKeyView(keyCode)
                rowLayout.addView(
                    view,
                    LinearLayout.LayoutParams(0, dp(46), weight).apply {
                        setMargins(dp(2), dp(3), dp(2), dp(3))
                    }
                )
            }
            host.addView(rowLayout)
        }

        // Baris bawah: ?123 | Globe (ganti keyboard) | , | Spasi | . | Enter/Cari
        val bottomRow = LinearLayout(this).apply {
            orientation = LinearLayout.HORIZONTAL
            gravity = Gravity.CENTER
        }

        val actionLabel = when (currentInputEditorInfo?.imeOptions?.and(EditorInfo.IME_MASK_ACTION)) {
            EditorInfo.IME_ACTION_SEARCH -> "Cari"
            EditorInfo.IME_ACTION_GO -> "Buka"
            EditorInfo.IME_ACTION_SEND -> "Kirim"
            else -> "Enter"
        }

        bottomRow.addView(
            createKeyView(if (isSymbolsMode) "ABC" else "?123"),
            LinearLayout.LayoutParams(0, dp(46), 1.4f).apply { setMargins(dp(2), dp(3), dp(2), dp(3)) }
        )
        bottomRow.addView(
            createKeyView("GLOBE"),
            LinearLayout.LayoutParams(0, dp(46), 1.0f).apply { setMargins(dp(2), dp(3), dp(2), dp(3)) }
        )
        bottomRow.addView(
            createKeyView(","),
            LinearLayout.LayoutParams(0, dp(46), 0.9f).apply { setMargins(dp(2), dp(3), dp(2), dp(3)) }
        )
        bottomRow.addView(
            createKeyView("SPACE"),
            LinearLayout.LayoutParams(0, dp(46), 3.6f).apply { setMargins(dp(2), dp(3), dp(2), dp(3)) }
        )
        bottomRow.addView(
            createKeyView("."),
            LinearLayout.LayoutParams(0, dp(46), 0.9f).apply { setMargins(dp(2), dp(3), dp(2), dp(3)) }
        )
        bottomRow.addView(
            createKeyView("ENTER", customLabel = actionLabel),
            LinearLayout.LayoutParams(0, dp(46), 1.8f).apply { setMargins(dp(2), dp(3), dp(2), dp(3)) }
        )

        host.addView(bottomRow)
    }

    private fun createKeyView(code: String, customLabel: String? = null): View {
        val isSpecial = code in setOf("SHIFT", "DEL", "ABC", "?123", "GLOBE", "ENTER")
        val label = customLabel ?: when (code) {
            "SHIFT" -> if (isShifted) "▲" else "△"
            "DEL" -> "⌫"
            "GLOBE" -> "🌐"
            "SPACE" -> "Spasi"
            else -> if (!isSymbolsMode && isShifted && code.length == 1) code.uppercase() else code
        }

        val bgColor = when {
            code == "ENTER" -> Color.parseColor("#38BDF8")
            code == "SHIFT" && isShifted -> Color.parseColor("#334155")
            isSpecial -> Color.parseColor("#1E293B")
            else -> Color.parseColor("#273549")
        }
        val textColor = if (code == "ENTER") Color.parseColor("#0B1020") else Color.parseColor("#F1F5F9")

        return TextView(this).apply {
            text = label
            setTextColor(textColor)
            setTextSize(TypedValue.COMPLEX_UNIT_SP, if (label.length > 2) 13f else 18f)
            setTypeface(typeface, if (code == "ENTER") Typeface.BOLD else Typeface.NORMAL)
            gravity = Gravity.CENTER
            background = GradientDrawable().apply {
                setColor(bgColor)
                cornerRadius = dp(8).toFloat()
            }

            if (code == "DEL") {
                setOnTouchListener { _, event ->
                    when (event.action) {
                        MotionEvent.ACTION_DOWN -> {
                            deleteOneChar()
                            isBackspaceHeld = true
                            mainHandler.postDelayed(backspaceRepeatRunnable, 350L)
                            true
                        }
                        MotionEvent.ACTION_UP, MotionEvent.ACTION_CANCEL -> {
                            isBackspaceHeld = false
                            mainHandler.removeCallbacks(backspaceRepeatRunnable)
                            true
                        }
                        else -> false
                    }
                }
            } else {
                setOnClickListener { handleKeyPress(code) }
            }
        }
    }

    private fun handleKeyPress(code: String) {
        when (code) {
            "SHIFT" -> {
                isShifted = !isShifted
                rebuildKeys()
            }
            "?123" -> {
                isSymbolsMode = true
                rebuildKeys()
            }
            "ABC" -> {
                isSymbolsMode = false
                rebuildKeys()
            }
            "GLOBE" -> {
                val imm = getSystemService(INPUT_METHOD_SERVICE) as InputMethodManager
                imm.showInputMethodPicker()
            }
            "SPACE" -> {
                if (checkAndBlockIfForbidden(pendingAppend = " ")) return
                currentInputConnection?.commitText(" ", 1)
            }
            "ENTER" -> {
                if (checkAndBlockIfForbidden(pendingAppend = "")) return
                performEnterAction()
            }
            else -> {
                val out = if (!isSymbolsMode && isShifted && code.length == 1) code.uppercase() else code
                if (checkAndBlockIfForbidden(pendingAppend = out)) return
                currentInputConnection?.commitText(out, 1)
                if (isShifted && !isSymbolsMode) {
                    isShifted = false
                    rebuildKeys()
                }
            }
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
    }

    private fun performEnterAction() {
        val ic = currentInputConnection ?: return
        val editorInfo = currentInputEditorInfo
        val actionId = editorInfo?.imeOptions?.and(EditorInfo.IME_MASK_ACTION) ?: EditorInfo.IME_ACTION_UNSPECIFIED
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

    /**
     * Memeriksa teks sebelum & sesudah kursor + karakter yang akan diketik.
     * Jika cocok dengan blacklist, hapus teks terlarang dan tahan aksi kirim/cari.
     */
    private fun checkAndBlockIfForbidden(pendingAppend: String): Boolean {
        if (!settings.f2ImeEnabled || compiledKeywords.isEmpty()) return false
        if (!shouldFilterCurrentEditor()) return false

        val ic = currentInputConnection ?: return false
        val before = ic.getTextBeforeCursor(120, 0)?.toString().orEmpty()
        val after = ic.getTextAfterCursor(120, 0)?.toString().orEmpty()
        val candidate = before + pendingAppend + after

        val match = KeywordMatcher.findMatch(candidate, compiledKeywords) ?: return false

        // Hapus teks query terlarang di kolom pencarian agar tidak terkirim
        val beforeLen = before.length.coerceAtMost(200)
        val afterLen = after.length.coerceAtMost(200)
        ic.deleteSurroundingText(beforeLen, afterLen)
        showBlockedBanner()

        val now = System.currentTimeMillis()
        if (now - lastLogAt > 1200L) {
            lastLogAt = now
            val pkg = currentInputEditorInfo?.packageName ?: "unknown"
            val app = application as FocusGuardApp
            serviceScope.launch {
                // Privacy-safe: tidak pernah mencatat isi teks yang diketik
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
        val isSearchAction = action == EditorInfo.IME_ACTION_SEARCH || action == EditorInfo.IME_ACTION_GO
        return isUrlOrWeb || isSearchAction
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

    private fun dp(value: Int): Int {
        return TypedValue.applyDimension(
            TypedValue.COMPLEX_UNIT_DIP,
            value.toFloat(),
            resources.displayMetrics
        ).toInt()
    }
}
