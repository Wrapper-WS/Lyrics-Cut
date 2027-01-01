package com.example.data

import java.text.Normalizer
import kotlin.math.max
import kotlin.math.min

data class HeardWord(
    val text: String,
    val startMs: Long,
    val endMs: Long
)

data class WordRange(
    val firstWord: Int,
    val lastWord: Int
)

sealed interface WordRangeValidation {
    data class Valid(val lines: List<LyricLine>) : WordRangeValidation
    data class Invalid(val reason: String) : WordRangeValidation
}

object LyricAlignment {
    private val PUNCT_STRIP_REGEX = Regex("""[^\p{L}\p{N}]""")
    private val SENTENCE_END_REGEX = Regex("""[.!?…]$""")
    private val CLAUSE_END_REGEX = Regex("""[,;:—–]$""")
    private val COMBINE_MARKS_REGEX = Regex("""\p{Mn}+""")

    private const val PAUSE_BREAK_MS = 650L
    const val LONG_PAUSE_MS = 1_200L
    const val TARGET_MIN_WORDS_PER_LINE = 4
    const val TARGET_MAX_WORDS_PER_LINE = 10
    private const val MAX_CHARS_PER_LINE = 56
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
     * Validates 1-based inclusive word ranges returned by Gemini Flash:
     * every word from 1..heardWords.size must be used exactly once and in order.
     * Joins any isolated single-word line without a clear long pause around it to its closer neighbor.
     * Each line takes its start from its first word and its end from its last word.
     */
    fun validateAndBuildLinesFromRanges(
        heardWords: List<HeardWord>,
        rawRanges: List<WordRange>
    ): WordRangeValidation {
        if (heardWords.isEmpty()) return WordRangeValidation.Invalid("No heard words to group.")
        if (rawRanges.isEmpty()) return WordRangeValidation.Invalid("Returned line list was empty.")

        var expectedNext = 1
        for (i in rawRanges.indices) {
            val r = rawRanges[i]
            if (r.firstWord != expectedNext) {
                return WordRangeValidation.Invalid(
                    "Line ${i + 1} started at word ${r.firstWord}, expected $expectedNext."
                )
            }
            if (r.lastWord < r.firstWord || r.lastWord > heardWords.size) {
                return WordRangeValidation.Invalid(
                    "Line ${i + 1} had invalid end word ${r.lastWord} (must be between ${r.firstWord} and ${heardWords.size})."
                )
            }
            expectedNext = r.lastWord + 1
        }
        if (expectedNext != heardWords.size + 1) {
            return WordRangeValidation.Invalid(
                "Lines stopped at word ${expectedNext - 1}, expected ${heardWords.size}."
            )
        }

        val cleanedRanges = mergeOrphanSingleWordRanges(heardWords, rawRanges)
        return WordRangeValidation.Valid(buildLinesFromRanges(heardWords, cleanedRanges))
    }

    /**
     * Groups heard word_info words into natural lines aiming for 4 to 10 words using pauses and punctuation.
     * Used as the fallback when AI line grouping fails validation twice.
     */
    fun groupHeardWordsIntoLines(heardWords: List<HeardWord>): List<LyricLine> {
        if (heardWords.isEmpty()) return emptyList()

        val ranges = mutableListOf<WordRange>()
        var lineStartIdx = 0

        for (i in 1 until heardWords.size) {
            val prev = heardWords[i - 1]
            val word = heardWords[i]
            val currentCount = i - lineStartIdx
            val gapMs = word.startMs - prev.endMs
            val currentCharCount = (lineStartIdx until i).sumOf { heardWords[it].text.length + 1 }
            val prevEndedSentence = SENTENCE_END_REGEX.containsMatchIn(prev.text.trim())
            val prevEndedClause = CLAUSE_END_REGEX.containsMatchIn(prev.text.trim())

            val shouldBreak = gapMs >= PAUSE_BREAK_MS ||
                (prevEndedSentence && currentCount >= 2) ||
                (prevEndedClause && currentCount >= TARGET_MIN_WORDS_PER_LINE) ||
                currentCount >= TARGET_MAX_WORDS_PER_LINE ||
                (currentCharCount + word.text.length > MAX_CHARS_PER_LINE && currentCount >= TARGET_MIN_WORDS_PER_LINE)

            if (shouldBreak) {
                ranges.add(WordRange(firstWord = lineStartIdx + 1, lastWord = i))
                lineStartIdx = i
            }
        }
        ranges.add(WordRange(firstWord = lineStartIdx + 1, lastWord = heardWords.size))

        val cleanedRanges = mergeOrphanSingleWordRanges(heardWords, ranges)
        return buildLinesFromRanges(heardWords, cleanedRanges)
    }

    /**
     * Builds approximate monotonically ordered word timestamps from existing lyric lines
     * so older saved songs can also use Regroup lines.
     */
    fun buildEstimatedWordsFromLines(lines: List<LyricLine>): List<HeardWord> {
        val result = mutableListOf<HeardWord>()
        for (line in lines) {
            val tokens = line.originalText.trim()
                .split(Regex("""\s+"""))
                .filter { it.isNotEmpty() }
            if (tokens.isEmpty()) continue

            val startMs = line.startMs.coerceAtLeast(0L)
            val endMs = max(startMs + tokens.size * 80L, line.endMs)
            val spanMs = (endMs - startMs).coerceAtLeast(tokens.size * 80L)
            val weights = tokens.map { max(2, it.length) }
            val totalWeight = weights.sum().coerceAtLeast(1)

            var cursor = startMs
            var accumulatedWeight = 0
            for (i in tokens.indices) {
                accumulatedWeight += weights[i]
                val nextEnd = if (i == tokens.lastIndex) {
                    endMs
                } else {
                    val proportional = startMs + (spanMs * accumulatedWeight) / totalWeight
                    proportional.coerceIn(cursor + 80L, endMs - (tokens.lastIndex - i) * 80L)
                }
                result.add(
                    HeardWord(
                        text = tokens[i],
                        startMs = cursor,
                        endMs = max(cursor + 80L, nextEnd)
                    )
                )
                cursor = nextEnd
            }
        }
        return result
    }

    private fun mergeOrphanSingleWordRanges(
        words: List<HeardWord>,
        input: List<WordRange>
    ): List<WordRange> {
        if (input.size <= 1) return input
        val ranges = input.toMutableList()

        var changed = true
        while (changed && ranges.size > 1) {
            changed = false
            var i = 0
            while (i < ranges.size && ranges.size > 1) {
                val curr = ranges[i]
                if (curr.firstWord == curr.lastWord) {
                    val gapBefore = if (i > 0) {
                        (words[curr.firstWord - 1].startMs - words[ranges[i - 1].lastWord - 1].endMs)
                            .coerceAtLeast(0L)
                    } else {
                        Long.MAX_VALUE
                    }
                    val gapAfter = if (i < ranges.lastIndex) {
                        (words[ranges[i + 1].firstWord - 1].startMs - words[curr.lastWord - 1].endMs)
                            .coerceAtLeast(0L)
                    } else {
                        Long.MAX_VALUE
                    }

                    val hasClearLongPauseAround = when {
                        i == 0 -> gapAfter >= LONG_PAUSE_MS
                        i == ranges.lastIndex -> gapBefore >= LONG_PAUSE_MS
                        else -> gapBefore >= LONG_PAUSE_MS && gapAfter >= LONG_PAUSE_MS
                    }

                    if (!hasClearLongPauseAround) {
                        val mergeWithPrev = when {
                            i == 0 -> false
                            i == ranges.lastIndex -> true
                            else -> {
                                val prevLen = ranges[i - 1].lastWord - ranges[i - 1].firstWord + 1
                                val nextLen = ranges[i + 1].lastWord - ranges[i + 1].firstWord + 1
                                when {
                                    prevLen < TARGET_MAX_WORDS_PER_LINE && nextLen >= TARGET_MAX_WORDS_PER_LINE -> true
                                    nextLen < TARGET_MAX_WORDS_PER_LINE && prevLen >= TARGET_MAX_WORDS_PER_LINE -> false
                                    else -> gapBefore <= gapAfter
                                }
                            }
                        }
                        if (mergeWithPrev) {
                            val prev = ranges[i - 1]
                            ranges[i - 1] = WordRange(prev.firstWord, curr.lastWord)
                            ranges.removeAt(i)
                        } else {
                            val next = ranges[i + 1]
                            ranges[i] = WordRange(curr.firstWord, next.lastWord)
                            ranges.removeAt(i + 1)
                        }
                        changed = true
                        break
                    }
                }
                i++
            }
        }
        return ranges
    }

    private fun buildLinesFromRanges(
        words: List<HeardWord>,
        ranges: List<WordRange>
    ): List<LyricLine> = ranges.mapNotNull { range ->
        val slice = words.subList(range.firstWord - 1, range.lastWord)
        val text = slice.joinToString(" ") { it.text.trim() }
            .replace(Regex("""\s+"""), " ")
            .trim()
        if (text.isEmpty()) return@mapNotNull null
        val startMs = slice.first().startMs
        val endMs = max(startMs, slice.last().endMs)
        LyricLine(
            startMs = startMs,
            endMs = endMs,
            originalText = text,
            needsCheck = false
        )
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
