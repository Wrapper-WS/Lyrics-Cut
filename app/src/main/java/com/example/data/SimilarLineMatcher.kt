package com.example.data

import java.text.Normalizer
import kotlin.math.abs
import kotlin.math.max
import kotlin.math.min
import kotlin.math.roundToLong

enum class SimilarChangeType {
    WORDS,
    SPLIT,
    JOIN,
    TIMING_NUDGE
}

data class SimilarLineMatch(
    val id: String,
    val lineId: String,
    val secondaryLineId: String? = null,
    val changeType: SimilarChangeType,
    val isExact: Boolean,
    val defaultSelected: Boolean,
    val playStartMs: Long,
    val playEndMs: Long,
    val beforeText: String,
    val afterText: String,
    val beforeTimeLabel: String,
    val afterTimeLabel: String,
    // Internal payload used when applying the selected match cleanly without copying foreign times
    val newOriginalText: String? = null,
    val newEnglishText: String? = null,
    val splitFirstText: String? = null,
    val splitSecondText: String? = null,
    val splitFirstStartMs: Long = 0L,
    val splitFirstEndMs: Long = 0L,
    val splitSecondStartMs: Long = 0L,
    val splitSecondEndMs: Long = 0L,
    val joinMergedText: String? = null,
    val joinMergedEnglish: String? = null,
    val joinStartMs: Long = 0L,
    val joinEndMs: Long = 0L,
    val timingIsEndTime: Boolean = false,
    val timingShiftDeltaMs: Long = 0L
)

data class SimilarChangeSuggestion(
    val id: Long = System.nanoTime(),
    val changeType: SimilarChangeType,
    val summaryText: String,
    val matches: List<SimilarLineMatch>
)

object SimilarLineMatcher {
    private val PUNCT_STRIP_REGEX = Regex("""[^\p{L}\p{N}]""")
    private val COMBINE_MARKS_REGEX = Regex("""\p{Mn}+""")
    private val MULTI_SPACE_REGEX = Regex("""\s+""")

    private const val CLOSE_MATCH_THRESHOLD_MULTI = 0.72
    private const val CLOSE_MATCH_THRESHOLD_SINGLE = 0.84
    private const val WORD_SLICE_PAD_MS = 80L
    private const val MIN_LINE_DURATION_MS = 200L

    fun findForWordEdit(
        currentLines: List<LyricLine>,
        originalLyrics: List<LyricLine>,
        originalHeardWords: List<HeardWord>,
        sourceOldLine: LyricLine,
        newOriginalText: String,
        newEnglishText: String,
        originalTextChanged: Boolean,
        englishTextChanged: Boolean
    ): List<SimilarLineMatch> {
        if (!originalTextChanged && !englishTextChanged) return emptyList()
        val sourceTokens = signatureTokensForLine(sourceOldLine, originalLyrics, originalHeardWords)
        if (sourceTokens.isEmpty()) return emptyList()

        return currentLines.mapNotNull { candidate ->
            if (candidate.id == sourceOldLine.id) return@mapNotNull null
            val candTokens = signatureTokensForLine(candidate, originalLyrics, originalHeardWords)
            val sim = evaluateSimilarity(sourceTokens, candTokens) ?: return@mapNotNull null

            val targetOriginal = if (originalTextChanged) newOriginalText else candidate.originalText
            val targetEnglish = if (englishTextChanged) newEnglishText else candidate.englishText
            val wouldChange = (originalTextChanged && candidate.originalText.trim() != targetOriginal.trim()) ||
                (englishTextChanged && candidate.englishText.trim() != targetEnglish.trim())
            if (!wouldChange) return@mapNotNull null

            SimilarLineMatch(
                id = "word_${candidate.id}",
                lineId = candidate.id,
                changeType = SimilarChangeType.WORDS,
                isExact = sim.isExact,
                defaultSelected = sim.isExact,
                playStartMs = candidate.startMs,
                playEndMs = candidate.endMs,
                beforeText = candidate.originalText,
                afterText = targetOriginal,
                beforeTimeLabel = formatTimeTenths(candidate.startMs),
                afterTimeLabel = formatTimeTenths(candidate.startMs),
                newOriginalText = if (originalTextChanged) targetOriginal else null,
                newEnglishText = if (englishTextChanged) targetEnglish else null
            )
        }
    }

    fun findForSplit(
        currentLines: List<LyricLine>,
        originalLyrics: List<LyricLine>,
        originalHeardWords: List<HeardWord>,
        sourceLineBeforeSplit: LyricLine,
        splitAfterWordIndex: Int,
        excludedLineIds: Set<String>
    ): List<SimilarLineMatch> {
        val sourceHeardSlice = sliceHeardWordsForLine(sourceLineBeforeSplit, originalHeardWords)
        val sourceTokens = signatureTokensForLine(sourceLineBeforeSplit, originalLyrics, originalHeardWords)
        val sourceDisplayWords = sourceLineBeforeSplit.originalText.trim()
            .split(MULTI_SPACE_REGEX)
            .filter { it.isNotEmpty() }
        if (sourceTokens.size < 2 || sourceDisplayWords.size < 2) return emptyList()

        val safeSplit = splitAfterWordIndex.coerceIn(1, sourceDisplayWords.size - 1)
        val splitRatio = safeSplit.toFloat() / sourceDisplayWords.size.toFloat()
        val sourceLeftAnchor = normalizeToken(sourceDisplayWords[safeSplit - 1])
        val sourceRightAnchor = normalizeToken(sourceDisplayWords[safeSplit])
        val sourceLeftCount = if (sourceHeardSlice.size >= 2) {
            (sourceHeardSlice.size * splitRatio).roundToLong().toInt().coerceIn(1, sourceHeardSlice.size - 1)
        } else {
            safeSplit
        }

        return currentLines.mapNotNull { candidate ->
            if (candidate.id in excludedLineIds) return@mapNotNull null
            val candDisplayWords = candidate.originalText.trim()
                .split(MULTI_SPACE_REGEX)
                .filter { it.isNotEmpty() }
            if (candDisplayWords.size < 2) return@mapNotNull null

            val candTokens = signatureTokensForLine(candidate, originalLyrics, originalHeardWords)
            val sim = evaluateSimilarity(sourceTokens, candTokens) ?: return@mapNotNull null

            val candDisplaySplit = findBestSplitIndex(
                words = candDisplayWords,
                preferredRatio = splitRatio,
                leftAnchor = sourceLeftAnchor,
                rightAnchor = sourceRightAnchor
            )
            val firstText = candDisplayWords.take(candDisplaySplit).joinToString(" ")
            val secondText = candDisplayWords.drop(candDisplaySplit).joinToString(" ")
            if (firstText.isBlank() || secondText.isBlank()) return@mapNotNull null

            // Strictly compute split timestamps from this repeated line's OWN heard words (or its own span)
            val candHeardSlice = sliceHeardWordsForLine(candidate, originalHeardWords)
            val (firstStart, firstEnd, secondStart, secondEnd) = if (candHeardSlice.size >= 2) {
                val candHeardTokens = candHeardSlice.map { it.text }
                val heardSplit = findBestSplitIndex(
                    words = candHeardTokens,
                    preferredRatio = candDisplaySplit.toFloat() / candDisplayWords.size.toFloat(),
                    leftAnchor = sourceLeftAnchor,
                    rightAnchor = sourceRightAnchor
                ).coerceIn(1, candHeardSlice.size - 1)
                val firstSlice = candHeardSlice.subList(0, heardSplit)
                val secondSlice = candHeardSlice.subList(heardSplit, candHeardSlice.size)
                val fs = firstSlice.first().startMs
                val fe = max(fs + MIN_LINE_DURATION_MS, firstSlice.last().endMs)
                val ss = max(fs + MIN_LINE_DURATION_MS, secondSlice.first().startMs)
                val se = max(ss + MIN_LINE_DURATION_MS, secondSlice.last().endMs)
                val clampedFe = min(fe, ss.coerceAtLeast(fs + MIN_LINE_DURATION_MS))
                SplitTimestamps(fs, max(fs + 100L, clampedFe), ss, se)
            } else {
                val duration = (candidate.endMs - candidate.startMs).coerceAtLeast(400L)
                val minPart = min(500L, duration / 2L)
                val ratio = candDisplaySplit.toFloat() / candDisplayWords.size.toFloat()
                val mid = (candidate.startMs + (duration * ratio).roundToLong())
                    .coerceIn(candidate.startMs + minPart, candidate.endMs - minPart)
                SplitTimestamps(candidate.startMs, mid, mid, max(mid + minPart, candidate.endMs))
            }

            // Avoid unused warning while documenting ratio comparison intent
            if (sourceLeftCount <= 0) return@mapNotNull null

            SimilarLineMatch(
                id = "split_${candidate.id}",
                lineId = candidate.id,
                changeType = SimilarChangeType.SPLIT,
                isExact = sim.isExact,
                defaultSelected = sim.isExact,
                playStartMs = candidate.startMs,
                playEndMs = candidate.endMs,
                beforeText = candidate.originalText,
                afterText = "$firstText\n$secondText",
                beforeTimeLabel = formatTimeTenths(candidate.startMs),
                afterTimeLabel = "${formatTimeTenths(firstStart)} / ${formatTimeTenths(secondStart)}",
                splitFirstText = firstText,
                splitSecondText = secondText,
                splitFirstStartMs = firstStart,
                splitFirstEndMs = firstEnd,
                splitSecondStartMs = secondStart,
                splitSecondEndMs = secondEnd
            )
        }
    }

    fun findForJoin(
        currentLines: List<LyricLine>,
        originalLyrics: List<LyricLine>,
        originalHeardWords: List<HeardWord>,
        sourceFirstBeforeJoin: LyricLine,
        sourceSecondBeforeJoin: LyricLine,
        excludedLineIds: Set<String>
    ): List<SimilarLineMatch> {
        val sourceTokens = signatureTokensForLine(sourceFirstBeforeJoin, originalLyrics, originalHeardWords) +
            signatureTokensForLine(sourceSecondBeforeJoin, originalLyrics, originalHeardWords)
        if (sourceTokens.size < 2) return emptyList()

        val matches = mutableListOf<SimilarLineMatch>()
        val usedIndices = mutableSetOf<Int>()

        for (i in 0 until currentLines.lastIndex) {
            if (i in usedIndices || (i + 1) in usedIndices) continue
            val first = currentLines[i]
            val second = currentLines[i + 1]
            if (first.id in excludedLineIds || second.id in excludedLineIds) continue

            val firstTokens = signatureTokensForLine(first, originalLyrics, originalHeardWords)
            val secondTokens = signatureTokensForLine(second, originalLyrics, originalHeardWords)
            val combinedTokens = firstTokens + secondTokens
            val sim = evaluateSimilarity(sourceTokens, combinedTokens) ?: continue

            val mergedText = listOf(first.originalText.trim(), second.originalText.trim())
                .filter { it.isNotEmpty() }
                .joinToString(" ")
            val mergedEnglish = listOf(first.englishText.trim(), second.englishText.trim())
                .filter { it.isNotEmpty() }
                .joinToString(" ")

            // Strictly use the repeated pair's OWN heard words (or its own line bounds)
            val firstHeard = sliceHeardWordsForLine(first, originalHeardWords)
            val secondHeard = sliceHeardWordsForLine(second, originalHeardWords)
            val joinStart = firstHeard.firstOrNull()?.startMs ?: first.startMs
            val joinEnd = max(
                joinStart + MIN_LINE_DURATION_MS,
                secondHeard.lastOrNull()?.endMs ?: max(first.endMs, second.endMs)
            )

            usedIndices.add(i)
            usedIndices.add(i + 1)
            matches.add(
                SimilarLineMatch(
                    id = "join_${first.id}_${second.id}",
                    lineId = first.id,
                    secondaryLineId = second.id,
                    changeType = SimilarChangeType.JOIN,
                    isExact = sim.isExact,
                    defaultSelected = sim.isExact,
                    playStartMs = joinStart,
                    playEndMs = joinEnd,
                    beforeText = "${first.originalText}\n${second.originalText}",
                    afterText = mergedText,
                    beforeTimeLabel = "${formatTimeTenths(first.startMs)} / ${formatTimeTenths(second.startMs)}",
                    afterTimeLabel = formatTimeTenths(joinStart),
                    joinMergedText = mergedText,
                    joinMergedEnglish = mergedEnglish,
                    joinStartMs = joinStart,
                    joinEndMs = joinEnd
                )
            )
        }
        return matches
    }

    fun findForTimingNudge(
        currentLines: List<LyricLine>,
        originalLyrics: List<LyricLine>,
        originalHeardWords: List<HeardWord>,
        sourceLine: LyricLine,
        isEndTime: Boolean,
        deltaMs: Long,
        durationMs: Long
    ): List<SimilarLineMatch> {
        if (deltaMs == 0L) return emptyList()
        val sourceTokens = signatureTokensForLine(sourceLine, originalLyrics, originalHeardWords)
        if (sourceTokens.isEmpty()) return emptyList()

        val maxDuration = max(durationMs.coerceAtLeast(1_000L), currentLines.maxOfOrNull { it.endMs } ?: 1_000L)

        return currentLines.mapIndexedNotNull { idx, candidate ->
            if (candidate.id == sourceLine.id) return@mapIndexedNotNull null
            val candTokens = signatureTokensForLine(candidate, originalLyrics, originalHeardWords)
            val sim = evaluateSimilarity(sourceTokens, candTokens) ?: return@mapIndexedNotNull null

            val prev = currentLines.getOrNull(idx - 1)
            val next = currentLines.getOrNull(idx + 1)
            val minDur = min(MIN_LINE_DURATION_MS, (candidate.endMs - candidate.startMs).coerceAtLeast(100L))

            val beforeMs = if (isEndTime) candidate.endMs else candidate.startMs
            val afterMs = if (isEndTime) {
                val minEnd = (candidate.startMs + minDur).coerceAtMost(maxDuration)
                val maxEnd = (next?.startMs ?: maxDuration).coerceAtLeast(minEnd)
                (candidate.endMs + deltaMs).coerceIn(minEnd, maxEnd)
            } else {
                val minStart = (prev?.endMs ?: 0L).coerceAtLeast(0L)
                val maxStart = (candidate.endMs - minDur).coerceAtLeast(minStart)
                if (minStart <= maxStart) {
                    (candidate.startMs + deltaMs).coerceIn(minStart, maxStart)
                } else {
                    (candidate.startMs + deltaMs).coerceIn(0L, (candidate.endMs - minDur).coerceAtLeast(0L))
                }
            }
            if (afterMs == beforeMs) return@mapIndexedNotNull null

            val directionLabel = if (deltaMs < 0L) "sooner" else "later"
            val amountLabel = String.format(java.util.Locale.getDefault(), "%.1fs %s", abs(deltaMs) / 1000.0, directionLabel)

            SimilarLineMatch(
                id = "time_${candidate.id}",
                lineId = candidate.id,
                changeType = SimilarChangeType.TIMING_NUDGE,
                isExact = sim.isExact,
                // Manual timing nudges always start unticked.
                defaultSelected = false,
                playStartMs = if (isEndTime) candidate.startMs else afterMs,
                playEndMs = if (isEndTime) afterMs else candidate.endMs,
                beforeText = candidate.originalText,
                afterText = "$amountLabel (${if (isEndTime) "end" else "start"})",
                beforeTimeLabel = formatTimeTenths(beforeMs),
                afterTimeLabel = formatTimeTenths(afterMs),
                timingIsEndTime = isEndTime,
                timingShiftDeltaMs = afterMs - beforeMs
            )
        }
    }

    private data class SplitTimestamps(
        val firstStartMs: Long,
        val firstEndMs: Long,
        val secondStartMs: Long,
        val secondEndMs: Long
    )

    private data class SimilarityResult(
        val score: Double,
        val isExact: Boolean
    )

    private fun evaluateSimilarity(source: List<String>, candidate: List<String>): SimilarityResult? {
        if (source.isEmpty() || candidate.isEmpty()) return null
        if (source == candidate) {
            return SimilarityResult(score = 1.0, isExact = true)
        }

        val maxLen = max(source.size, candidate.size)
        val minLen = min(source.size, candidate.size)
        if (minLen.toDouble() / maxLen.toDouble() < 0.60) return null

        val score = sequenceSimilarity(source, candidate)
        val threshold = if (maxLen <= 1) CLOSE_MATCH_THRESHOLD_SINGLE else CLOSE_MATCH_THRESHOLD_MULTI
        return if (score >= threshold) {
            SimilarityResult(score = score, isExact = false)
        } else {
            null
        }
    }

    private fun signatureTokensForLine(
        line: LyricLine,
        originalLyrics: List<LyricLine>,
        originalHeardWords: List<HeardWord>
    ): List<String> {
        val heardSlice = sliceHeardWordsForLine(line, originalHeardWords)
        if (heardSlice.isNotEmpty()) {
            val tokens = heardSlice.map { normalizeToken(it.text) }.filter { it.isNotEmpty() }
            if (tokens.isNotEmpty()) return tokens
        }
        val origLine = originalLyrics.firstOrNull { it.id == line.id }
            ?: findClosestOriginalLine(line, originalLyrics)
        val sourceText = origLine?.originalText ?: line.originalText
        return sourceText
            .split(MULTI_SPACE_REGEX)
            .map { normalizeToken(it) }
            .filter { it.isNotEmpty() }
    }

    private fun findClosestOriginalLine(target: LyricLine, originals: List<LyricLine>): LyricLine? {
        if (originals.isEmpty()) return null
        val targetMid = (target.startMs + target.endMs) / 2L
        return originals.minByOrNull { orig ->
            val origMid = (orig.startMs + orig.endMs) / 2L
            abs(origMid - targetMid)
        }?.takeIf { orig ->
            val overlap = min(target.endMs, orig.endMs) - max(target.startMs, orig.startMs)
            overlap > 0L || abs(orig.startMs - target.startMs) <= 600L
        }
    }

    private fun sliceHeardWordsForLine(
        line: LyricLine,
        originalHeardWords: List<HeardWord>
    ): List<HeardWord> {
        if (originalHeardWords.isEmpty()) return emptyList()
        val startBound = line.startMs - WORD_SLICE_PAD_MS
        val endBound = line.endMs + WORD_SLICE_PAD_MS
        return originalHeardWords.filter { word ->
            val mid = (word.startMs + word.endMs) / 2L
            mid in startBound..endBound
        }
    }

    private fun findBestSplitIndex(
        words: List<String>,
        preferredRatio: Float,
        leftAnchor: String,
        rightAnchor: String
    ): Int {
        if (words.size <= 2) return 1
        val expectedIdx = (words.size * preferredRatio).roundToLong().toInt().coerceIn(1, words.size - 1)
        var bestIdx = expectedIdx
        var bestScore = Double.NEGATIVE_INFINITY
        for (i in 1 until words.size) {
            val leftSim = wordSimilarity(leftAnchor, normalizeToken(words[i - 1]))
            val rightSim = wordSimilarity(rightAnchor, normalizeToken(words[i]))
            val distancePenalty = abs(i - expectedIdx) * 0.15
            val score = leftSim + rightSim - distancePenalty
            if (score > bestScore) {
                bestScore = score
                bestIdx = i
            }
        }
        return bestIdx.coerceIn(1, words.size - 1)
    }

    private fun sequenceSimilarity(target: List<String>, candidate: List<String>): Double {
        val m = target.size
        val n = candidate.size
        if (m == 0 || n == 0) return 0.0
        val dp = Array(m + 1) { DoubleArray(n + 1) }
        for (i in 1..m) {
            for (j in 1..n) {
                val matchScore = wordSimilarity(target[i - 1], candidate[j - 1])
                dp[i][j] = max(
                    dp[i - 1][j - 1] + matchScore,
                    max(dp[i - 1][j], dp[i][j - 1])
                )
            }
        }
        return dp[m][n] / max(m, n).toDouble()
    }

    fun wordSimilarity(a: String, b: String): Double {
        if (a == b) return 1.0
        if (a.isEmpty() || b.isEmpty()) return 0.0
        val editSim = normalizedEditSimilarity(a, b)
        val phonA = phoneticKey(a)
        val phonB = phoneticKey(b)
        val phonSim = if (phonA.isNotEmpty() && phonB.isNotEmpty()) {
            normalizedEditSimilarity(phonA, phonB) * 0.96
        } else {
            0.0
        }
        return max(editSim, phonSim)
    }

    /**
     * Lightweight on-device sound key so spelling/hearing variants like
     * "tonite"/"tonight", "thru"/"through", "fone"/"phone", "lites"/"lights" match closely.
     */
    fun phoneticKey(normalized: String): String {
        if (normalized.isEmpty()) return ""
        var s = normalized
            .replace("ph", "f")
            .replace("ght", "t")
            .replace("gh", "")
            .replace("kn", "n")
            .replace("wr", "r")
            .replace("tion", "sn")
            .replace("sion", "sn")
            .replace("qu", "k")
            .replace("ck", "k")
            .replace("dg", "j")
            .replace('c', 'k')
            .replace('q', 'k')
            .replace('z', 's')
            .replace('w', 'v')
            .replace('y', 'i')
        if (s.length > 2 && s.endsWith('e')) {
            s = s.dropLast(1)
        }
        val collapsed = buildString {
            for (i in s.indices) {
                val ch = s[i]
                val prev = lastOrNull()
                if (ch == prev) continue
                val isVowel = ch == 'a' || ch == 'e' || ch == 'i' || ch == 'o' || ch == 'u'
                if (i > 0 && isVowel) continue
                append(ch)
            }
        }
        return collapsed.ifEmpty { s.take(1) }
    }

    private fun normalizedEditSimilarity(a: String, b: String): Double {
        if (a == b) return 1.0
        if (a.isEmpty() || b.isEmpty()) return 0.0
        val dist = levenshtein(a, b)
        return (1.0 - dist.toDouble() / max(a.length, b.length).toDouble()).coerceAtLeast(0.0)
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
