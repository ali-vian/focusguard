package com.focusguard.app.guard

import com.focusguard.app.data.local.BlockedKeywordEntity
import com.focusguard.app.data.local.KeywordMatchMode
import com.focusguard.app.util.CryptoUtils
import java.net.URLDecoder

data class CompiledKeyword(
    val id: Long,
    val plainNormalized: String?,
    val valueHash: String,
    val mode: KeywordMatchMode
)

data class KeywordMatchResult(
    val keywordId: Long,
    val mode: KeywordMatchMode
)

object KeywordMatcher {

    fun compile(entities: List<BlockedKeywordEntity>): List<CompiledKeyword> {
        return entities
            .filter { it.enabled }
            .map { entity ->
                val mode = try {
                    KeywordMatchMode.valueOf(entity.matchMode)
                } catch (_: Exception) {
                    KeywordMatchMode.CONTAINS
                }
                val decrypted = if (entity.isHashedOnly) {
                    null
                } else {
                    CryptoUtils.decrypt(entity.encryptedValue).takeIf { it.isNotBlank() }
                }
                CompiledKeyword(
                    id = entity.id,
                    plainNormalized = decrypted,
                    valueHash = entity.valueHash,
                    mode = if (entity.isHashedOnly) KeywordMatchMode.EXACT else mode
                )
            }
    }

    /**
     * Mengevaluasi teks terhadap daftar kata kunci terblokir.
     * Mengembalikan ID aturan yang cocok (tanpa mengekspos isi ketikan asli).
     */
    fun findMatch(rawText: String, rules: List<CompiledKeyword>): KeywordMatchResult? {
        if (rules.isEmpty() || rawText.isBlank()) return null

        val decodedText = if (rawText.contains('%') || rawText.contains('+') || rawText.contains("?q=") || rawText.contains("&q=")) {
            try {
                URLDecoder.decode(rawText, "UTF-8")
            } catch (_: Exception) {
                rawText
            }
        } else {
            rawText
        }
        val normalizedFull = CryptoUtils.normalize(decodedText)
        if (normalizedFull.length < 2) return null

        // Tokenisasi berdasarkan pemisah non-huruf/angka untuk pencocokan exact per kata
        val tokens = normalizedFull.split(Regex("[^\\p{L}\\p{N}]+"))
            .filter { it.length >= 2 }
        val tokenHashes by lazy { tokens.map { CryptoUtils.sha256(it) }.toSet() }
        val fullHash by lazy { CryptoUtils.sha256(normalizedFull) }

        for (rule in rules) {
            when (rule.mode) {
                KeywordMatchMode.EXACT -> {
                    if (rule.valueHash == fullHash || rule.valueHash in tokenHashes) {
                        return KeywordMatchResult(rule.id, rule.mode)
                    }
                    val target = rule.plainNormalized
                    if (target != null && (normalizedFull == target || target in tokens)) {
                        return KeywordMatchResult(rule.id, rule.mode)
                    }
                }
                KeywordMatchMode.CONTAINS -> {
                    val target = rule.plainNormalized ?: continue
                    if (normalizedFull.contains(target)) {
                        return KeywordMatchResult(rule.id, rule.mode)
                    }
                }
            }
        }
        return null
    }
}
