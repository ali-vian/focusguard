package com.focusguard.app.service

import android.accessibilityservice.AccessibilityService
import android.os.Bundle
import android.view.accessibility.AccessibilityEvent
import android.view.accessibility.AccessibilityNodeInfo
import com.focusguard.app.FocusGuardApp
import com.focusguard.app.data.local.PackageCategory
import com.focusguard.app.data.preferences.GuardSettings
import com.focusguard.app.guard.CompiledKeyword
import com.focusguard.app.guard.KeywordMatcher
import com.focusguard.app.guard.PrivateDnsDetector
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.cancel
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.launch

/**
 * AccessibilityService terpadu:
 * - F3: Private DNS Access Guard (Settings AOSP & OEM).
 * - F2 (Lapisan Tambahan / Non-FocusGuard Keyboard):
 *   - Cek instan (O(1), tanpa walk pohon) pada event TYPE_VIEW_TEXT_CHANGED sehingga
 *     tetap memblokir saat memakai Gboard / keyboard bawaan tanpa lag.
 *   - Throttle 220ms (background) pada TYPE_WINDOW_CONTENT_CHANGED untuk menangkap
 *     Chrome omnibox, paste, voice search, autocomplete, dan URL hasil pencarian.
 */
class FocusGuardAccessibilityService : AccessibilityService() {

    private val serviceScope = CoroutineScope(SupervisorJob() + Dispatchers.Default)

    @Volatile
    private var settings: GuardSettings = GuardSettings()

    @Volatile
    private var dnsPatterns: List<String> = emptyList()

    @Volatile
    private var settingsPackages: Set<String> = emptySet()

    @Volatile
    private var browserPackages: Set<String> = emptySet()

    @Volatile
    private var compiledKeywords: List<CompiledKeyword> = emptyList()

    @Volatile
    private var lastDnsTriggerAt: Long = 0L

    @Volatile
    private var lastDnsScanAt: Long = 0L

    @Volatile
    private var lastBrowserScanAt: Long = 0L

    @Volatile
    private var lastKeywordTriggerAt: Long = 0L

    override fun onServiceConnected() {
        super.onServiceConnected()
        isConnected = true
        val app = application as FocusGuardApp
        observeConfigs(app)
    }

    override fun onDestroy() {
        isConnected = false
        serviceScope.cancel()
        super.onDestroy()
    }

    override fun onInterrupt() {
    }

    private fun observeConfigs(app: FocusGuardApp) {
        val repo = app.repository
        serviceScope.launch {
            repo.prefs.settingsFlow.collect { settings = it }
        }
        serviceScope.launch {
            repo.dnsPatternsFlow.collect { list ->
                dnsPatterns = list.filter { it.enabled }.map { it.pattern }
            }
        }
        serviceScope.launch {
            repo.monitoredPackagesFlow.collect { list ->
                settingsPackages = list
                    .filter { it.enabled && it.category == PackageCategory.SETTINGS.name }
                    .map { it.packageName }
                    .toSet()
                browserPackages = list
                    .filter { it.enabled && it.category == PackageCategory.BROWSER.name }
                    .map { it.packageName }
                    .toSet()
            }
        }
        serviceScope.launch {
            combine(repo.keywordsFlow, repo.prefs.settingsFlow) { keywords, _ ->
                KeywordMatcher.compile(keywords)
            }.collect { compiledKeywords = it }
        }
    }

    override fun onAccessibilityEvent(event: AccessibilityEvent?) {
        if (event == null) return
        val pkg = event.packageName?.toString() ?: return
        if (pkg == packageName) return

        val eventType = event.eventType

        // Jalur F3 — Private DNS Access Guard
        if (settings.f3DnsGuardEnabled && pkg in settingsPackages) {
            if (eventType == AccessibilityEvent.TYPE_WINDOW_STATE_CHANGED ||
                eventType == AccessibilityEvent.TYPE_WINDOW_CONTENT_CHANGED
            ) {
                val now = System.currentTimeMillis()
                if (eventType == AccessibilityEvent.TYPE_WINDOW_STATE_CHANGED || now - lastDnsScanAt >= 200L) {
                    lastDnsScanAt = now
                    handlePrivateDnsCheck(event, pkg)
                }
            }
            return
        }

        // Jalur F2 — Pemblokiran kata kunci saat memakai Gboard / keyboard lain
        if (!settings.f2AccessibilityEnabled || compiledKeywords.isEmpty()) return

        // Jika "Hanya browser & pencarian" aktif, batasi ke paket browser.
        // Jika nonaktif, pantau semua aplikasi (kecuali kolom sandi & Settings).
        val shouldMonitorPkg = if (settings.f2BrowserOnlyMode) {
            pkg in browserPackages
        } else {
            pkg !in settingsPackages && !isKnownKeyboardPackage(pkg)
        }
        if (!shouldMonitorPkg) return

        when (eventType) {
            AccessibilityEvent.TYPE_VIEW_TEXT_CHANGED -> {
                handleFastTextChanged(event, pkg)
            }
            AccessibilityEvent.TYPE_WINDOW_CONTENT_CHANGED,
            AccessibilityEvent.TYPE_WINDOW_STATE_CHANGED -> {
                if (pkg in browserPackages) {
                    val now = System.currentTimeMillis()
                    if (eventType == AccessibilityEvent.TYPE_WINDOW_STATE_CHANGED ||
                        now - lastBrowserScanAt >= BROWSER_SCAN_INTERVAL_MS
                    ) {
                        lastBrowserScanAt = now
                        serviceScope.launch {
                            handleBrowserUrlBarScan(pkg)
                        }
                    }
                }
            }
        }
    }

    /**
     * Cek instan O(1) langsung dari event.text dan event.source saat pengguna mengetik
     * dengan Gboard / keyboard lain. Tanpa walk pohon node sehingga bebas delay.
     */
    private fun handleFastTextChanged(event: AccessibilityEvent, pkg: String) {
        val now = System.currentTimeMillis()
        if (now - lastKeywordTriggerAt < KEYWORD_COOLDOWN_MS) return

        val source = try {
            event.source
        } catch (_: Exception) {
            null
        }
        // Jangan pernah sentuh kolom sandi
        if (source != null && source.isPassword) return

        val sourceText = source?.text?.toString()
        val eventText = event.text?.joinToString(" ").orEmpty()
        val candidate = when {
            !sourceText.isNullOrBlank() -> sourceText
            eventText.isNotBlank() -> eventText
            else -> return
        }
        if (candidate.length < 2 || candidate.length > 300) return

        val match = KeywordMatcher.findMatch(candidate, compiledKeywords) ?: return
        val target = source ?: findFocusedSearchNode(pkg)
        triggerBrowserKeywordBlock(
            pkg = pkg,
            targetNode = target,
            matchedText = candidate,
            safeReason = "text_changed rule#${match.keywordId} (${match.mode.name})"
        )
    }

    /**
     * Pemindaian ringan khusus address bar / kotak pencarian browser (menangkap paste,
     * autocomplete, voice search, dan URL hasil pencarian seperti google.com/search?q=...).
     * Menggunakan list `windows` agar tidak salah membaca jendela Gboard.
     */
    private fun handleBrowserUrlBarScan(pkg: String) {
        val now = System.currentTimeMillis()
        if (now - lastKeywordTriggerAt < KEYWORD_COOLDOWN_MS) return
        val rules = compiledKeywords
        if (rules.isEmpty()) return

        val root = getWindowRootForPackage(pkg) ?: return
        val candidateNodes = findBrowserSearchNodes(root)
        for (node in candidateNodes) {
            if (node.isPassword) continue
            val text = node.text?.toString() ?: continue
            if (text.length < 2 || text.length > 350) continue

            val match = KeywordMatcher.findMatch(text, rules)
            if (match != null) {
                triggerBrowserKeywordBlock(
                    pkg = pkg,
                    targetNode = node,
                    matchedText = text,
                    safeReason = "url_bar rule#${match.keywordId} (${match.mode.name})"
                )
                return
            }
        }
    }

    private fun getWindowRootForPackage(targetPkg: String): AccessibilityNodeInfo? {
        // Prioritas 1: cari window milik paket browser di antara interactive windows
        // (mencegah rootInActiveWindow mengembalikan window keyboard Gboard)
        try {
            val allWindows = windows
            if (!allWindows.isNullOrEmpty()) {
                for (win in allWindows) {
                    val root = win.root ?: continue
                    if (root.packageName?.toString() == targetPkg) {
                        return root
                    }
                }
            }
        } catch (_: Exception) {
        }

        // Prioritas 2: fallback ke rootInActiveWindow jika cocok
        return try {
            val active = rootInActiveWindow
            if (active?.packageName?.toString() == targetPkg) active else null
        } catch (_: Exception) {
            null
        }
    }

    private fun findBrowserSearchNodes(root: AccessibilityNodeInfo): List<AccessibilityNodeInfo> {
        val results = LinkedHashSet<AccessibilityNodeInfo>()

        // 1. Query langsung berdasarkan view ID terkenal (sangat cepat & akurat)
        for (viewId in KNOWN_SEARCH_VIEW_IDS) {
            try {
                val found = root.findAccessibilityNodeInfosByViewId(viewId)
                if (!found.isNullOrEmpty()) {
                    results.addAll(found)
                }
            } catch (_: Exception) {
            }
        }

        // 2. Node input yang sedang fokus
        try {
            val focused = root.findFocus(AccessibilityNodeInfo.FOCUS_INPUT)
            if (focused != null && isSearchOrEditableNode(focused)) {
                results.add(focused)
            }
        } catch (_: Exception) {
        }

        // 3. Fallback dangkal jika browser OEM memakai ID custom
        if (results.isEmpty()) {
            val stack = ArrayDeque<Pair<AccessibilityNodeInfo, Int>>()
            stack.addLast(root to 0)
            var visited = 0
            while (stack.isNotEmpty() && visited < 40) {
                val (node, depth) = stack.removeLast()
                visited++
                if (isSearchOrEditableNode(node)) {
                    results.add(node)
                }
                if (depth < 5) {
                    for (i in 0 until node.childCount) {
                        val child = node.getChild(i) ?: continue
                        stack.addLast(child to depth + 1)
                    }
                }
            }
        }
        return results.toList()
    }

    private fun findFocusedSearchNode(pkg: String): AccessibilityNodeInfo? {
        val root = getWindowRootForPackage(pkg) ?: return null
        return try {
            root.findFocus(AccessibilityNodeInfo.FOCUS_INPUT)
        } catch (_: Exception) {
            null
        }
    }

    private fun isSearchOrEditableNode(node: AccessibilityNodeInfo): Boolean {
        val resId = node.viewIdResourceName?.lowercase().orEmpty()
        if (SEARCH_BAR_ID_MARKERS.any { resId.contains(it) }) return true
        return node.isEditable || node.className?.toString()?.contains("EditText", ignoreCase = true) == true
    }

    private fun isKnownKeyboardPackage(pkg: String): Boolean {
        val lower = pkg.lowercase()
        return lower.contains("inputmethod") ||
            lower.contains("keyboard") ||
            lower.contains("gboard") ||
            lower.contains("swiftkey") ||
            lower.contains("honeyboard")
    }

    private fun triggerBrowserKeywordBlock(
        pkg: String,
        targetNode: AccessibilityNodeInfo?,
        matchedText: String,
        safeReason: String
    ) {
        val now = System.currentTimeMillis()
        if (now - lastKeywordTriggerAt < KEYWORD_COOLDOWN_MS) return
        lastKeywordTriggerAt = now

        val looksLikeLoadedSearchUrl = matchedText.contains("search?", ignoreCase = true) ||
            matchedText.contains("/search", ignoreCase = true) ||
            matchedText.contains("?q=", ignoreCase = true) ||
            matchedText.contains("&q=", ignoreCase = true) ||
            matchedText.contains("http://", ignoreCase = true) ||
            matchedText.contains("https://", ignoreCase = true)

        val clearedInPlace = tryClearNodeText(targetNode)

        when {
            settings.f2RedirectHomeOnMatch -> {
                performGlobalAction(GLOBAL_ACTION_HOME)
            }
            looksLikeLoadedSearchUrl || !clearedInPlace -> {
                // Keluar dari halaman hasil pencarian tanpa menutup aplikasi ke Beranda
                performGlobalAction(GLOBAL_ACTION_BACK)
            }
        }

        BlockOverlayManager.showBriefBanner(
            context = this,
            title = "Kata kunci diblokir",
            accentHex = "#F9AB00"
        )
        logAsync("F2_A11Y", pkg, "$safeReason | cleared=$clearedInPlace url=$looksLikeLoadedSearchUrl")
    }

    private fun tryClearNodeText(node: AccessibilityNodeInfo?): Boolean {
        if (node == null || !node.isEditable) return false
        return try {
            val args = Bundle().apply {
                putCharSequence(AccessibilityNodeInfo.ACTION_ARGUMENT_SET_TEXT_CHARSEQUENCE, "")
            }
            node.performAction(AccessibilityNodeInfo.ACTION_SET_TEXT, args)
        } catch (_: Exception) {
            false
        }
    }

    private fun handlePrivateDnsCheck(event: AccessibilityEvent, pkg: String) {
        val now = System.currentTimeMillis()
        if (now - lastDnsTriggerAt < settings.f3CooldownMillis) return

        val eventTexts = event.text?.mapNotNull { it?.toString() }.orEmpty()
        val result = PrivateDnsDetector.evaluate(
            eventClassName = event.className?.toString(),
            eventTexts = eventTexts,
            rootNode = getWindowRootForPackage(pkg) ?: rootInActiveWindow,
            patterns = dnsPatterns
        )

        if (result.detected) {
            lastDnsTriggerAt = now
            performGlobalAction(GLOBAL_ACTION_HOME)
            BlockOverlayManager.showBriefBanner(
                context = this,
                title = "Private DNS diblokir",
                accentHex = "#8AB4F8"
            )
            logAsync("F3", pkg, "Terdeteksi (${result.reason}) -> GLOBAL_ACTION_HOME")
        }
    }

    private fun logAsync(module: String, pkg: String, detail: String) {
        val app = application as FocusGuardApp
        serviceScope.launch {
            app.repository.logEvent(module, pkg, detail)
        }
    }

    companion object {
        private const val KEYWORD_COOLDOWN_MS = 1200L
        private const val BROWSER_SCAN_INTERVAL_MS = 220L

        private val KNOWN_SEARCH_VIEW_IDS = listOf(
            "com.android.chrome:id/url_bar",
            "com.chrome.beta:id/url_bar",
            "com.chrome.dev:id/url_bar",
            "com.brave.browser:id/url_bar",
            "com.microsoft.emmx:id/url_bar",
            "com.vivaldi.browser:id/url_bar",
            "com.kiwibrowser.browser:id/url_bar",
            "org.cromite.cromite:id/url_bar",
            "org.mozilla.firefox:id/mozac_browser_toolbar_url_view",
            "org.mozilla.fenix:id/mozac_browser_toolbar_url_view",
            "com.sec.android.app.sbrowser:id/location_bar_edit_text",
            "com.opera.browser:id/url_field",
            "com.duckduckgo.mobile.android:id/omnibarTextInput",
            "com.google.android.googlequicksearchbox:id/googleapp_search_box",
            "com.google.android.googlequicksearchbox:id/search_box_text",
            "com.google.android.googlequicksearchbox:id/search_plate"
        )

        private val SEARCH_BAR_ID_MARKERS = listOf(
            "url_bar",
            "search_box",
            "search_src_text",
            "googleapp_search_box",
            "location_bar",
            "omnibox",
            "omnibar",
            "mozac_browser_toolbar_url_view",
            "url_field",
            "search_plate"
        )

        @Volatile
        var isConnected: Boolean = false
            private set
    }
}
