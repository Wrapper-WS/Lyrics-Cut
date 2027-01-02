package com.example.data

import java.text.Normalizer
import java.util.UUID
import kotlin.math.max

data class MyWordEntry(
    val id: String = UUID.randomUUID().toString(),
    val heardText: String,
    val correctText: String,
    val createdAt: Long = System.currentTimeMillis(),
    val updatedAt: Long = System.currentTimeMillis()
)

data class PendingRememberCorrection(
    val heardText: String,
    val correctText: String,
    val normalizedKey: String
)

object MyWordsMatcher {
    private val PUNCT_STRIP_REGEX = Regex("""[^\p{L}\p{N}]""")
    private val COMBINE_MARKS_REGEX = Regex("""\p{Mn}+""")
    private val MULTI_SPACE_REGEX = Regex("""\s+""")
    private val LEADING_PUNCT_REGEX = Regex("""^[^\p{L}\p{N}]+""")
    private val TRAILING_PUNCT_REGEX = Regex("""[^\p{L}\p{N}]+$""")

    private const val MAX_PHRASE_WORDS = 6
    private const val CLOSE_MATCH_THRESHOLD = 0.80

    fun normalizePhrase(raw: String): String {
        val decomposed = Normalizer.normalize(raw.lowercase(), Normalizer.Form.NFD)
        return decomposed
            .replace(COMBINE_MARKS_REGEX, "")
            .replace(PUNCT_STRIP_REGEX, " ")
            .replace(MULTI_SPACE_REGEX, " ")
            .trim()
    }

    fun normalizeToken(raw: String): String {
        val decomposed = Normalizer.normalize(raw.lowercase(), Normalizer.Form.NFD)
        return decomposed
            .replace(COMBINE_MARKS_REGEX, "")
            .replace(PUNCT_STRIP_REGEX, "")
            .trim()
    }

    /**
     * Extracts the smallest changed word or phrase between beforeText and afterText
     * by trimming identical leading and trailing words.
     * Returns null for blank, identical, or whole-line rewrites.
     */
    fun extractWordCorrection(beforeText: String, afterText: String): PendingRememberCorrection? {
        val beforeTokens = beforeText.trim().split(MULTI_SPACE_REGEX).filter { it.isNotEmpty() }
        val afterTokens = afterText.trim().split(MULTI_SPACE_REGEX).filter { it.isNotEmpty() }
        if (beforeTokens.isEmpty() || afterTokens.isEmpty()) return null

        var prefix = 0
        while (prefix < beforeTokens.size && prefix < afterTokens.size &&
            beforeTokens[prefix] == afterTokens[prefix]
        ) {
            prefix += 1
        }
        var suffix = 0
        while (suffix < beforeTokens.size - prefix && suffix < afterTokens.size - prefix &&
            beforeTokens[beforeTokens.lastIndex - suffix] == afterTokens[afterTokens.lastIndex - suffix]
        ) {
            suffix += 1
        }

        val changedBefore = beforeTokens.subList(prefix, beforeTokens.size - suffix)
        val changedAfter = afterTokens.subList(prefix, afterTokens.size - suffix)
        if (changedBefore.isEmpty() || changedAfter.isEmpty()) return null
        if (changedBefore.size > MAX_PHRASE_WORDS || changedAfter.size > MAX_PHRASE_WORDS) return null

        val heard = trimOuterPunctuation(changedBefore.joinToString(" ")).trim()
        val correct = trimOuterPunctuation(changedAfter.joinToString(" ")).trim()
        if (heard.isEmpty() || correct.isEmpty() || heard == correct) return null

        val key = normalizePhrase(heard)
        if (key.isEmpty()) return null
        // Skip trivial punctuation-only diffs if both normalized text and raw capitalization match
        if (normalizePhrase(heard) == normalizePhrase(correct) && heard == correct) return null

        return PendingRememberCorrection(
            heardText = heard,
            correctText = correct,
            normalizedKey = "$key->${correct}"
        )
    }

    /**
     * Scans a song's lines on-device for matches against the user's saved "My words" entries.
     * Never modifies any line automatically; produces SimilarLineMatch items for the Review list.
     * Each line keeps its own startMs and endMs untouched.
     */
    fun findSuggestionsForSong(
        lines: List<LyricLine>,
        entries: List<MyWordEntry>
    ): List<SimilarLineMatch> {
        if (lines.isEmpty() || entries.isEmpty()) return emptyList()

        // Prefer longer phrases first so multi-word corrections match before single-word ones
        val prepared = entries.mapNotNull { entry ->
            val heardClean = entry.heardText.trim()
            val correctClean = entry.correctText.trim()
            if (heardClean.isEmpty() || correctClean.isEmpty()) return@mapNotNull null
            val tokens = heardClean.split(MULTI_SPACE_REGEX)
                .map { normalizeToken(it) }
                .filter { it.isNotEmpty() }
            if (tokens.isEmpty()) return@mapNotNull null
            PreparedEntry(entry, tokens, correctClean)
        }.sortedByDescending { it.heardTokens.size }

        if (prepared.isEmpty()) return emptyList()

        val results = mutableListOf<SimilarLineMatch>()
        for (line in lines) {
            val rawTokens = line.originalText.trim().split(MULTI_SPACE_REGEX).filter { it.isNotEmpty() }
            if (rawTokens.isEmpty()) continue
            val normTokens = rawTokens.map { normalizeToken(it) }

            val outTokens = mutableListOf<String>()
            var changed = false
            var allExact = true
            var cursor = 0

            while (cursor < rawTokens.size) {
                var matched: SpanMatch? = null

                for (entry in prepared) {
                    val len = entry.heardTokens.size
                    if (cursor + len > rawTokens.size) continue
                    val sliceNorm = normTokens.subList(cursor, cursor + len)
                    if (sliceNorm.any { it.isEmpty() }) continue

                    val exact = sliceNorm == entry.heardTokens
                    val isMatch = if (exact) {
                        true
                    } else if (len >= 1) {
                        val avgSim = sliceNorm.indices.sumOf { i ->
                            SimilarLineMatcher.wordSimilarity(entry.heardTokens[i], sliceNorm[i])
                        } / max(1, len).toDouble()
                        // For single short words, require exact match to avoid noisy false positives
                        if (len == 1 && entry.heardTokens[0].length <= 3) {
                            false
                        } else {
                            avgSim >= CLOSE_MATCH_THRESHOLD
                        }
                    } else {
                        false
                    }

                    if (isMatch) {
                        val originalSpanRaw = rawTokens.subList(cursor, cursor + len).joinToString(" ")
                        val leadingPunct = LEADING_PUNCT_REGEX.find(rawTokens[cursor])?.value.orEmpty()
                        val trailingPunct = TRAILING_PUNCT_REGEX.find(rawTokens[cursor + len - 1])?.value.orEmpty()
                        val replacement = leadingPunct + entry.correctText + trailingPunct
                        // Skip no-op when capitalization & spelling are already exact
                        if (replacement != originalSpanRaw) {
                            matched = SpanMatch(length = len, replacement = replacement, isExact = exact)
                            break
                        }
                    }
                }

                if (matched != null) {
                    outTokens.add(matched.replacement)
                    changed = true
                    if (!matched.isExact) allExact = false
                    cursor += matched.length
                } else {
                    outTokens.add(rawTokens[cursor])
                    cursor += 1
                }
            }

            if (changed) {
                val afterText = outTokens.joinToString(" ")
                if (afterText != line.originalText.trim()) {
                    results.add(
                        SimilarLineMatch(
                            id = "myword_${line.id}",
                            lineId = line.id,
                            changeType = SimilarChangeType.WORDS,
                            isExact = allExact,
                            // Exact saved matches start ticked; close matches start unticked.
                            // Nothing ever changes until the user taps "Apply selected".
                            defaultSelected = allExact,
                            playStartMs = line.startMs,
                            playEndMs = line.endMs,
                            beforeText = line.originalText,
                            afterText = afterText,
                            beforeTimeLabel = formatTimeTenths(line.startMs),
                            afterTimeLabel = formatTimeTenths(line.startMs),
                            newOriginalText = afterText
                        )
                    )
                }
            }
        }
        return results
    }

    private data class PreparedEntry(
        val entry: MyWordEntry,
        val heardTokens: List<String>,
        val correctText: String
    )

    private data class SpanMatch(
        val length: Int,
        val replacement: String,
        val isExact: Boolean
    )

    private fun trimOuterPunctuation(raw: String): String {
        val noLead = raw.replace(LEADING_PUNCT_REGEX, "")
        return noLead.replace(TRAILING_PUNCT_REGEX, "")
    }
}
