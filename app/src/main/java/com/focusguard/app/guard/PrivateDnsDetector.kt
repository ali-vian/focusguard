package com.focusguard.app.guard

import android.view.accessibility.AccessibilityNodeInfo

data class DnsDetectionResult(
    val detected: Boolean,
    val reason: String = ""
)

/**
 * Detektor multi-sinyal untuk layar Private DNS di Settings (AOSP & OEM).
 * Dirancang menghindari false positive pada menu Settings lain (Wi-Fi, Bluetooth, Baterai,
 * maupun daftar induk "Network & internet").
 */
object PrivateDnsDetector {

    private const val MAX_NODES = 180
    private const val MAX_DEPTH = 12

    private val DNS_RESOURCE_ID_MARKERS = listOf(
        "private_dns_mode",
        "private_dns_specifier",
        "private_dns_mode_off",
        "private_dns_mode_opportunistic",
        "private_dns_mode_hostname",
        "private_dns_radio_group",
        "private_dns_help"
    )

    private val HOSTNAME_CONTEXT_MARKERS = listOf(
        "hostname",
        "nama host",
        "penyedia dns",
        "dns provider",
        "dot",
        "dns.google",
        "cloudflare-dns",
        "adguard"
    )

    private val PARENT_MENU_NOISE_MARKERS = listOf(
        "wi-fi",
        "wifi",
        "bluetooth",
        "hotspot",
        "airplane mode",
        "mode pesawat",
        "mobile network",
        "jaringan seluler",
        "battery",
        "baterai"
    )

    fun evaluate(
        eventClassName: String?,
        eventTexts: List<String>,
        rootNode: AccessibilityNodeInfo?,
        patterns: List<String>
    ): DnsDetectionResult {
        val activePatterns = patterns
            .map { it.trim().lowercase() }
            .filter { it.length >= 3 }
        if (activePatterns.isEmpty()) return DnsDetectionResult(false)

        val lowerClass = eventClassName?.lowercase().orEmpty()
        val isDialogEvent = lowerClass.contains("dialog") || lowerClass.contains("bottomsheet")

        // Sinyal 1: Judul event dialog secara eksplisit adalah Private DNS
        val joinedEventText = eventTexts.joinToString(" ").lowercase()
        val eventMatchedPattern = activePatterns.firstOrNull { joinedEventText.contains(it) }
        if (isDialogEvent && eventMatchedPattern != null) {
            return DnsDetectionResult(true, "dialog:$eventMatchedPattern")
        }

        if (rootNode == null) {
            return DnsDetectionResult(false)
        }

        var visited = 0
        var matchedPattern: String? = null
        var hasDnsResourceId = false
        var hasHostnameContext = false
        var hasEditableInput = false
        var noiseHits = 0
        var headerTextMatchedPattern: String? = null

        val stack = ArrayDeque<Pair<AccessibilityNodeInfo, Int>>()
        stack.addLast(rootNode to 0)

        while (stack.isNotEmpty() && visited < MAX_NODES) {
            val (node, depth) = stack.removeLast()
            visited++

            val resId = node.viewIdResourceName?.lowercase().orEmpty()
            if (resId.isNotEmpty() && DNS_RESOURCE_ID_MARKERS.any { resId.contains(it) }) {
                hasDnsResourceId = true
            }

            if (node.isEditable || node.className?.toString()?.contains("EditText", ignoreCase = true) == true) {
                hasEditableInput = true
            }

            val text = node.text?.toString()?.trim()?.lowercase().orEmpty()
            val desc = node.contentDescription?.toString()?.trim()?.lowercase().orEmpty()
            val combined = when {
                text.isNotEmpty() && desc.isNotEmpty() -> "$text $desc"
                text.isNotEmpty() -> text
                else -> desc
            }

            if (combined.isNotEmpty()) {
                if (matchedPattern == null) {
                    matchedPattern = activePatterns.firstOrNull { combined.contains(it) }
                }
                if (headerTextMatchedPattern == null && depth <= 3) {
                    if (activePatterns.any { combined == it }) {
                        headerTextMatchedPattern = combined
                    }
                }
                if (!hasHostnameContext && HOSTNAME_CONTEXT_MARKERS.any { combined.contains(it) }) {
                    hasHostnameContext = true
                }
                if (PARENT_MENU_NOISE_MARKERS.any { combined.contains(it) }) {
                    noiseHits++
                }
            }

            // Shortcut cepat jika resource ID spesifik dialog/subpage Private DNS ditemukan
            if (hasDnsResourceId) {
                return DnsDetectionResult(true, "view_id:private_dns")
            }

            if (depth < MAX_DEPTH) {
                val childCount = node.childCount
                for (i in 0 until childCount) {
                    val child = node.getChild(i) ?: continue
                    stack.addLast(child to depth + 1)
                }
            }
        }

        // Sinyal 2: Dialog/subpage memiliki teks Private DNS + konteks hostname atau kolom input EditText
        if (matchedPattern != null && (hasHostnameContext || hasEditableInput)) {
            return DnsDetectionResult(true, "pattern+hostname:$matchedPattern")
        }

        // Sinyal 3: Header/judul subpage persis "Private DNS" / "DNS pribadi" tanpa banyak item menu induk
        if (headerTextMatchedPattern != null && noiseHits < 2) {
            return DnsDetectionResult(true, "subpage_title:$headerTextMatchedPattern")
        }

        // Sinyal 4: Event dialog tetapi teksnya berada di isi node, bukan di event.text
        if (isDialogEvent && matchedPattern != null) {
            return DnsDetectionResult(true, "dialog_body:$matchedPattern")
        }

        return DnsDetectionResult(false)
    }
}
