package com.example.data

import java.text.Normalizer
import kotlin.math.max
import kotlin.math.min

data class HeardWord(
    val text: String,
    val startMs: Long,
    val endMs: Long
)

object LyricAlignment {
    private val PUNCT_STRIP_REGEX = Regex("""[^\p{L}\p{N}]""")
    private val SENTENCE_END_REGEX = Regex("""[.!?…]$""")
    private val CLAUSE_END_REGEX = Regex("""[,;:—–]$""")
    private val COMBINE_MARKS_REGEX = Regex("""\p{Mn}+""")

    private const val PAUSE_BREAK_MS = 650L
    private const val MAX_WORDS_PER_LINE = 7
    private const val MAX_CHARS_PER_LINE = 42
    private const val MIN_MATCH_RATIO = 0.50

    /**
     * Parses Gemini Interactions API duration offsets such as "1.25s", "1250ms", or numeric seconds.
     */
    fun parseOffsetToMs(raw: Any?): Long? {
        return when (raw) {
            null -> null
            is Number -> (raw.toDouble() * 1000.0).toLong().coerceAtLeast(0L)
            is String -> {
                val trimmed = raw.trim().lowercase()
                when {
                    trimmed.endsWith("ms") -> trimmed.removeSuffix("ms").toDoubleOrNull()?.toLong()?.coerceAtLeast(0L)
                    trimmed.endsWith("s") -> trimmed.removeSuffix("s").toDoubleOrNull()?.let { (it * 1000.0).toLong().coerceAtLeast(0L) }
                    else -> trimmed.toDoubleOrNull()?.let { (it * 1000.0).toLong().coerceAtLeast(0L) }
                }
            }
            else -> null
        }
    }

    /**
     * Keeps LRCLIB plain words intact and aligns them monotonically to heard word_info timestamps
     * via fuzzy sequence alignment. Unmatched lines are interpolated between neighboring matched
     * lines and marked needsCheck = true ("Please check").
     */
    fun alignWordsToLines(
        rawWordsText: String,
        heardWords: List<HeardWord>,
        durationMs: Long
    ): List<LyricLine> {
        val rawLines = rawWordsText
            .lineSequence()
            .map { it.trim() }
            .filter { it.isNotBlank() && !it.startsWith("[") }
            .toList()

        if (rawLines.isEmpty()) {
            return groupHeardWordsIntoLines(heardWords)
        }
        if (heardWords.isEmpty()) {
            return distributePlainLyrics(rawWordsText, durationMs).map { it.copy(needsCheck = true) }
        }

        val normalizedHeard = heardWords.map { normalizeToken(it.text) }
        val matchedSpans = arrayOfNulls<Pair<Long, Long>>(rawLines.size)
        var searchCursor = 0

        for (lineIdx in rawLines.indices) {
            val lineTokens = rawLines[lineIdx]
                .split(Regex("""\s+"""))
                .map { normalizeToken(it) }
                .filter { it.isNotEmpty() }

            if (lineTokens.isEmpty()) continue

            // Search ahead monotonically within a generous window so choruses/intros stay ordered
            val windowEnd = min(heardWords.size, max(searchCursor + lineTokens.size * 5 + 24, searchCursor + 40))
            val best = findBestWindowMatch(
                lineTokens = lineTokens,
                heardTokens = normalizedHeard,
                startFrom = searchCursor,
                endExclusive = windowEnd
            )

            if (best != null && best.score >= MIN_MATCH_RATIO) {
                val startMs = heardWords[best.firstWordIdx].startMs
                val endMs = max(startMs + 600L, heardWords[best.lastWordIdx].endMs)
                matchedSpans[lineIdx] = startMs to endMs
                searchCursor = (best.lastWordIdx + 1).coerceAtMost(heardWords.size)
            }
        }

        // Fill unmatched lines cleanly between their nearest matched neighbors and mark needsCheck
        val safeTotal = max(durationMs, heardWords.last().endMs + 2_000L)
        val result = MutableList<LyricLine?>(rawLines.size) { null }

        var i = 0
        while (i < rawLines.size) {
            val span = matchedSpans[i]
            if (span != null) {
                result[i] = LyricLine(
                    startMs = span.first,
                    endMs = span.second,
                    originalText = rawLines[i],
                    needsCheck = false
                )
                i++
            } else {
                val gapStartIdx = i
                while (i < rawLines.size && matchedSpans[i] == null) {
                    i++
                }
                val gapEndIdx = i - 1
                val gapCount = gapEndIdx - gapStartIdx + 1

                val prevEndMs = if (gapStartIdx > 0) {
                    matchedSpans[gapStartIdx - 1]?.second ?: 0L
                } else {
                    0L
                }
                val nextStartMs = if (i < rawLines.size) {
                    matchedSpans[i]?.first ?: safeTotal
                } else {
                    safeTotal
                }
                val spanMs = max(gapCount * 1_000L, nextStartMs - prevEndMs)
                val perLineMs = spanMs / gapCount

                for (offset in 0 until gapCount) {
                    val idx = gapStartIdx + offset
                    val estStart = (prevEndMs + offset * perLineMs).coerceAtMost(safeTotal)
                    val estEnd = max(estStart + 800L, prevEndMs + (offset + 1) * perLineMs).coerceAtMost(safeTotal + 2_000L)
                    result[idx] = LyricLine(
                        startMs = estStart,
                        endMs = estEnd,
                        originalText = rawLines[idx],
                        needsCheck = true
                    )
                }
            }
        }

        return result.filterNotNull()
    }

    /**
     * Groups heard word_info words into short video-friendly lines using pauses and punctuation.
     */
    fun groupHeardWordsIntoLines(heardWords: List<HeardWord>): List<LyricLine> {
        if (heardWords.isEmpty()) return emptyList()

        val lines = mutableListOf<LyricLine>()
        val currentWords = mutableListOf<HeardWord>()

        fun flushLine() {
            if (currentWords.isEmpty()) return
            val text = currentWords.joinToString(" ") { it.text.trim() }.replace(Regex("""\s+"""), " ").trim()
            if (text.isNotEmpty()) {
                val startMs = currentWords.first().startMs
                val endMs = max(startMs + 700L, currentWords.last().endMs)
                lines.add(
                    LyricLine(
                        startMs = startMs,
                        endMs = endMs,
                        originalText = text,
                        needsCheck = false
                    )
                )
            }
            currentWords.clear()
        }

        for (word in heardWords) {
            if (currentWords.isNotEmpty()) {
                val prev = currentWords.last()
                val gapMs = word.startMs - prev.endMs
                val currentCharCount = currentWords.sumOf { it.text.length + 1 }
                val prevEndedSentence = SENTENCE_END_REGEX.containsMatchIn(prev.text.trim())
                val prevEndedClause = CLAUSE_END_REGEX.containsMatchIn(prev.text.trim())

                val shouldBreak = gapMs >= PAUSE_BREAK_MS ||
                    prevEndedSentence ||
                    (prevEndedClause && currentWords.size >= 4) ||
                    currentWords.size >= MAX_WORDS_PER_LINE ||
                    (currentCharCount + word.text.length > MAX_CHARS_PER_LINE && currentWords.size >= 3)

                if (shouldBreak) {
                    flushLine()
                }
            }
            currentWords.add(word)
        }
        flushLine()
        return lines
    }

    private data class WindowMatch(
        val firstWordIdx: Int,
        val lastWordIdx: Int,
        val score: Double
    )

    private fun findBestWindowMatch(
        lineTokens: List<String>,
        heardTokens: List<String>,
        startFrom: Int,
        endExclusive: Int
    ): WindowMatch? {
        if (startFrom >= endExclusive || lineTokens.isEmpty()) return null
        var best: WindowMatch? = null

        val minLen = max(1, lineTokens.size - 1)
        val maxLen = min(lineTokens.size + 2, endExclusive - startFrom)

        for (start in startFrom until endExclusive) {
            // Quick skip: first token shouldn't be completely unrelated unless line has 2+ words
            val firstSim = tokenSimilarity(lineTokens.first(), heardTokens[start])
            if (firstSim < 0.4 && lineTokens.size == 1) continue

            val available = endExclusive - start
            val upperLen = min(maxLen, available)
            for (len in minLen..upperLen) {
                if (len <= 0) continue
                val sub = heardTokens.subList(start, start + len)
                val sim = sequenceSimilarity(lineTokens, sub)
                // Prefer slightly earlier matches on ties
                val positionPenalty = (start - startFrom) * 0.002
                val weighted = sim - positionPenalty
                if (best == null || weighted > best.score) {
                    best = WindowMatch(
                        firstWordIdx = start,
                        lastWordIdx = start + len - 1,
                        score = sim
                    )
                }
            }
        }
        return best
    }

    private fun sequenceSimilarity(target: List<String>, candidate: List<String>): Double {
        val m = target.size
        val n = candidate.size
        if (m == 0 || n == 0) return 0.0

        val dp = Array(m + 1) { DoubleArray(n + 1) }
        for (i in 1..m) {
            for (j in 1..n) {
                val matchScore = tokenSimilarity(target[i - 1], candidate[j - 1])
                dp[i][j] = max(
                    dp[i - 1][j - 1] + matchScore,
                    max(dp[i - 1][j], dp[i][j - 1])
                )
            }
        }
        return dp[m][n] / max(m, n).toDouble()
    }

    private fun tokenSimilarity(a: String, b: String): Double {
        if (a == b) return 1.0
        if (a.isEmpty() || b.isEmpty()) return 0.0
        val dist = levenshtein(a, b)
        val maxLen = max(a.length, b.length)
        return (1.0 - dist.toDouble() / maxLen.toDouble()).coerceAtLeast(0.0)
    }

    private fun levenshtein(a: String, b: String): Int {
        val prev = IntArray(b.length + 1) { it }
        val curr = IntArray(b.length + 1)
        for (i in 1..a.length) {
            curr[0] = i
            for (j in 1..b.length) {
                val cost = if (a[i - 1] == b[j - 1]) 0 else 1
                curr[j] = min(min(curr[j - 1] + 1, prev[j] + 1), prev[j - 1] + cost)
            }
            System.arraycopy(curr, 0, prev, 0, curr.size)
        }
        return prev[b.length]
    }

    private fun normalizeToken(raw: String): String {
        val decomposed = Normalizer.normalize(raw.lowercase(), Normalizer.Form.NFD)
        return decomposed
            .replace(COMBINE_MARKS_REGEX, "")
            .replace(PUNCT_STRIP_REGEX, "")
            .trim()
    }
}
