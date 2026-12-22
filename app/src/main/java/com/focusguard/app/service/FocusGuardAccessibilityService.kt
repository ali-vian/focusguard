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
import kotlinx.coroutines.Job
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.cancel
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.launch

/**
 * AccessibilityService terpadu:
 * - F3: Private DNS Access Guard (Settings AOSP & OEM).
 * - F2 (Lapisan Tambahan): deteksi debounced di kolom pencarian browser/Google saja
 *   tanpa memblokir thread UI / menyebabkan delay saat mengetik dengan keyboard lain (mis. Gboard).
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
    private var lastKeywordTriggerAt: Long = 0L

    private var pendingBrowserCheckJob: Job? = null

    override fun onServiceConnected() {
        super.onServiceConnected()
        isConnected = true
        val app = application as FocusGuardApp
        observeConfigs(app)
    }

    override fun onDestroy() {
        isConnected = false
        pendingBrowserCheckJob?.cancel()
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

        // Jalur F3 — Private DNS Access Guard (cepat + throttle agar Settings tetap mulus)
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

        // Jalur F2 (Lapisan Tambahan) — Debounced background check khusus kolom pencarian editable
        // Tidak pernah memindai seluruh halaman saat mengetik agar Gboard/keyboard lain bebas delay.
        if (settings.f2AccessibilityEnabled &&
            pkg in browserPackages &&
            compiledKeywords.isNotEmpty() &&
            eventType == AccessibilityEvent.TYPE_VIEW_TEXT_CHANGED
        ) {
            val typedText = event.text?.joinToString(" ").orEmpty()
            if (typedText.length < 2) return
            scheduleDebouncedBrowserCheck(pkg, typedText)
        } else if (settings.f2AccessibilityEnabled &&
            pkg in browserPackages &&
            compiledKeywords.isNotEmpty() &&
            eventType == AccessibilityEvent.TYPE_WINDOW_STATE_CHANGED
        ) {
            // Tangkap teks hasil paste/voice/intent saat membuka halaman pencarian
            scheduleDebouncedBrowserCheck(pkg, candidateHint = null)
        }
    }

    private fun scheduleDebouncedBrowserCheck(pkg: String, candidateHint: String?) {
        val now = System.currentTimeMillis()
        if (now - lastKeywordTriggerAt < KEYWORD_COOLDOWN_MS) return

        pendingBrowserCheckJob?.cancel()
        pendingBrowserCheckJob = serviceScope.launch {
            delay(450L)
            if (!settings.f2AccessibilityEnabled) return@launch
            val rules = compiledKeywords
            if (rules.isEmpty()) return@launch

            val targetNode = findFocusedSearchNode()
            val candidateText = when {
                targetNode != null && !targetNode.text.isNullOrBlank() -> targetNode.text.toString()
                !candidateHint.isNullOrBlank() -> candidateHint
                else -> return@launch
            }

            if (candidateText.length > 250) return@launch
            val match = KeywordMatcher.findMatch(candidateText, rules) ?: return@launch

            triggerBrowserKeywordBlock(
                pkg = pkg,
                targetNode = targetNode,
                safeReason = "rule#${match.keywordId} (${match.mode.name})"
            )
        }
    }

    private fun findFocusedSearchNode(): AccessibilityNodeInfo? {
        val root = try {
            rootInActiveWindow
        } catch (_: Exception) {
            null
        } ?: return null

        // Prioritas 1: node yang sedang fokus input (sangat cepat, tanpa telusuri seluruh halaman)
        val focused = try {
            root.findFocus(AccessibilityNodeInfo.FOCUS_INPUT)
        } catch (_: Exception) {
            null
        }
        if (focused != null && isSearchOrEditableNode(focused)) {
            return focused
        }

        // Prioritas 2: cari terbatas di bagian atas layar untuk URL/search bar (maks 45 node)
        val stack = ArrayDeque<Pair<AccessibilityNodeInfo, Int>>()
        stack.addLast(root to 0)
        var visited = 0
        while (stack.isNotEmpty() && visited < 45) {
            val (node, depth) = stack.removeLast()
            visited++
            val resId = node.viewIdResourceName?.lowercase().orEmpty()
            if (SEARCH_BAR_ID_MARKERS.any { resId.contains(it) }) {
                return node
            }
            if (depth < 6) {
                for (i in 0 until node.childCount) {
                    val child = node.getChild(i) ?: continue
                    stack.addLast(child to depth + 1)
                }
            }
        }
        return null
    }

    private fun isSearchOrEditableNode(node: AccessibilityNodeInfo): Boolean {
        val resId = node.viewIdResourceName?.lowercase().orEmpty()
        if (SEARCH_BAR_ID_MARKERS.any { resId.contains(it) }) return true
        return node.isEditable || node.className?.toString()?.contains("EditText", ignoreCase = true) == true
    }

    private fun triggerBrowserKeywordBlock(
        pkg: String,
        targetNode: AccessibilityNodeInfo?,
        safeReason: String
    ) {
        val now = System.currentTimeMillis()
        if (now - lastKeywordTriggerAt < KEYWORD_COOLDOWN_MS) return
        lastKeywordTriggerAt = now

        val clearedInPlace = tryClearNodeText(targetNode)

        // Default: TIDAK menutup paksa aplikasi ke Beranda — cukup bersihkan kolom pencarian + pill notif simpel.
        // Redirect ke Beranda hanya jika pengguna secara sadar mengaktifkannya di tab Keyword,
        // atau jika kolom gagal dibersihkan dan opsi tersebut aktif.
        if (settings.f2RedirectHomeOnMatch) {
            performGlobalAction(GLOBAL_ACTION_HOME)
        } else if (!clearedInPlace) {
            // Jika browser tidak mendukung ACTION_SET_TEXT, tutup overlay/dialog pencarian secara ringan
            performGlobalAction(GLOBAL_ACTION_BACK)
        }

        BlockOverlayManager.showBriefBanner(
            context = this,
            title = "Kata kunci diblokir",
            accentHex = "#F9AB00"
        )
        logAsync("F2_A11Y", pkg, "$safeReason | cleared=$clearedInPlace")
    }

    private fun tryClearNodeText(node: AccessibilityNodeInfo?): Boolean {
        if (node == null) return false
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
            rootNode = rootInActiveWindow,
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
        private const val KEYWORD_COOLDOWN_MS = 1800L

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
