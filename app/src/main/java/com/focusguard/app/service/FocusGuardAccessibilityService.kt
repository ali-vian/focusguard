package com.focusguard.app.service

import android.accessibilityservice.AccessibilityService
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
 * AccessibilityService terpadu untuk:
 * - F3: Private DNS Access Guard (Settings AOSP & OEM).
 * - F2 (Lapisan Tambahan): deteksi query terlarang di browser/aplikasi Google (paste/autocomplete/voice).
 *
 * Seluruh pemrosesan dilakukan 100% lokal dengan cooldown untuk mencegah loop.
 */
class FocusGuardAccessibilityService : AccessibilityService() {

    private val serviceScope = CoroutineScope(SupervisorJob() + Dispatchers.IO)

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
        // Tidak ada feedback suara/getar berkelanjutan yang perlu dihentikan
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
        if (eventType != AccessibilityEvent.TYPE_WINDOW_STATE_CHANGED &&
            eventType != AccessibilityEvent.TYPE_WINDOW_CONTENT_CHANGED &&
            eventType != AccessibilityEvent.TYPE_VIEW_TEXT_CHANGED
        ) {
            return
        }

        // Jalur F3 — Private DNS Access Guard
        if (settings.f3DnsGuardEnabled && pkg in settingsPackages) {
            if (eventType == AccessibilityEvent.TYPE_WINDOW_STATE_CHANGED ||
                eventType == AccessibilityEvent.TYPE_WINDOW_CONTENT_CHANGED
            ) {
                handlePrivateDnsCheck(event, pkg)
            }
            return
        }

        // Jalur F2 (Lapisan Tambahan) — Browser & Google Search
        if (settings.f2AccessibilityEnabled && pkg in browserPackages && compiledKeywords.isNotEmpty()) {
            handleBrowserKeywordCheck(event, pkg)
        }
    }

    private fun handlePrivateDnsCheck(event: AccessibilityEvent, pkg: String) {
        val now = System.currentTimeMillis()
        if (now - lastDnsTriggerAt < settings.f3CooldownMillis) return

        val eventTexts = event.text?.mapNotNull { it?.toString() }.orEmpty()
        val result = PrivateDnsDetector.evaluate(
            eventClassName = event.className?.toString(),
            eventTexts = eventTexts,
            rootNode = rootInActiveWindow,
            patterns = dnsPatterns
        )

        if (result.detected) {
            lastDnsTriggerAt = now
            performGlobalAction(GLOBAL_ACTION_HOME)
            BlockOverlayManager.showBriefBanner(
                context = this,
                title = "Akses Private DNS Diblokir",
                subtitle = "FocusGuard mengalihkan layar ke beranda."
            )
            logAsync("F3", pkg, "Terdeteksi (${result.reason}) -> GLOBAL_ACTION_HOME")
        }
    }

    private fun handleBrowserKeywordCheck(event: AccessibilityEvent, pkg: String) {
        val now = System.currentTimeMillis()
        if (now - lastKeywordTriggerAt < KEYWORD_COOLDOWN_MS) return

        // Cek cepat dari teks event (efisien untuk voice search / paste di kotak pencarian)
        val eventTexts = event.text?.mapNotNull { it?.toString() }.orEmpty()
        for (txt in eventTexts) {
            val match = KeywordMatcher.findMatch(txt, compiledKeywords)
            if (match != null) {
                triggerKeywordBlock(pkg, "event_text rule#${match.keywordId} (${match.mode.name})")
                return
            }
        }

        // Cek node address bar / kotak pencarian aktif
        val root = rootInActiveWindow ?: return
        val searchTexts = extractSearchFieldTexts(root)
        for (txt in searchTexts) {
            val match = KeywordMatcher.findMatch(txt, compiledKeywords)
            if (match != null) {
                triggerKeywordBlock(pkg, "search_bar rule#${match.keywordId} (${match.mode.name})")
                return
            }
        }
    }

    private fun triggerKeywordBlock(pkg: String, safeReason: String) {
        lastKeywordTriggerAt = System.currentTimeMillis()
        performGlobalAction(GLOBAL_ACTION_HOME)
        BlockOverlayManager.showBriefBanner(
            context = this,
            title = "Pencarian Diblokir",
            subtitle = "Kata kunci terlarang terdeteksi oleh FocusGuard."
        )
        // Jangan pernah mencatat teks asli pencarian ke log
        logAsync("F2_A11Y", pkg, safeReason)
    }

    private fun extractSearchFieldTexts(root: AccessibilityNodeInfo): List<String> {
        val results = mutableListOf<String>()
        val stack = ArrayDeque<Pair<AccessibilityNodeInfo, Int>>()
        stack.addLast(root to 0)
        var visited = 0

        while (stack.isNotEmpty() && visited < 100) {
            val (node, depth) = stack.removeLast()
            visited++

            val resId = node.viewIdResourceName?.lowercase().orEmpty()
            val isSearchViewId = SEARCH_BAR_ID_MARKERS.any { resId.contains(it) }
            val isEditable = node.isEditable || node.className?.toString()?.contains("EditText", ignoreCase = true) == true

            if (isSearchViewId || isEditable) {
                val text = node.text?.toString()
                if (!text.isNullOrBlank() && text.length <= 250) {
                    results.add(text)
                }
            }

            if (depth < 8) {
                for (i in 0 until node.childCount) {
                    val child = node.getChild(i) ?: continue
                    stack.addLast(child to depth + 1)
                }
            }
        }
        return results
    }

    private fun logAsync(module: String, pkg: String, detail: String) {
        val app = application as FocusGuardApp
        serviceScope.launch {
            app.repository.logEvent(module, pkg, detail)
        }
    }

    companion object {
        private const val KEYWORD_COOLDOWN_MS = 2500L

        private val SEARCH_BAR_ID_MARKERS = listOf(
            "url_bar",
            "search_box",
            "search_src_text",
            "googleapp_search_box",
            "location_bar",
            "omnibox",
            "mozac_browser_toolbar_url_view",
            "url_field"
        )

        @Volatile
        var isConnected: Boolean = false
            private set
    }
}
