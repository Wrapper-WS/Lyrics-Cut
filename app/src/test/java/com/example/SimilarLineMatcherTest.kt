package com.example

import com.example.data.HeardWord
import com.example.data.LyricLine
import com.example.data.SimilarLineMatcher
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class SimilarLineMatcherTest {

    @Test
    fun wordEditMatchesExactAndPhoneticallyCloseOriginalHeardWords() {
        val originalHeard = listOf(
            // Chorus 1 (source) at 10s
            HeardWord("We", 10_000, 10_200),
            HeardWord("run", 10_250, 10_600),
            HeardWord("under", 10_650, 11_000),
            HeardWord("golden", 11_050, 11_500),
            HeardWord("lights", 11_550, 12_100),
            // Verse (different)
            HeardWord("Nothing", 15_000, 15_500),
            HeardWord("else", 15_550, 15_800),
            HeardWord("matters", 15_850, 16_300),
            HeardWord("right", 16_350, 16_600),
            HeardWord("here", 16_650, 17_000),
            // Chorus 2 (exact match) at 40s
            HeardWord("We", 40_000, 40_200),
            HeardWord("run", 40_250, 40_600),
            HeardWord("under", 40_650, 41_000),
            HeardWord("golden", 41_050, 41_500),
            HeardWord("lights", 41_550, 42_200),
            // Chorus 3 (close phonetic/spelling variant) at 70s
            HeardWord("We", 70_000, 70_200),
            HeardWord("run", 70_250, 70_600),
            HeardWord("under", 70_650, 71_000),
            HeardWord("goldn", 71_050, 71_500),
            HeardWord("lites", 71_550, 72_300)
        )

        val oldLine1 = LyricLine(id = "c1", startMs = 10_000, endMs = 12_100, originalText = "We run under golden lights")
        val lines = listOf(
            oldLine1.copy(originalText = "We run beneath golden skies"),
            LyricLine(id = "v1", startMs = 15_000, endMs = 17_000, originalText = "Nothing else matters right here"),
            LyricLine(id = "c2", startMs = 40_000, endMs = 42_200, originalText = "We run under golden lights"),
            LyricLine(id = "c3", startMs = 70_000, endMs = 72_300, originalText = "We run under goldn lites")
        )

        val matches = SimilarLineMatcher.findForWordEdit(
            currentLines = lines,
            originalLyrics = lines,
            originalHeardWords = originalHeard,
            sourceOldLine = oldLine1,
            newOriginalText = "We run beneath golden skies",
            newEnglishText = "",
            originalTextChanged = true,
            englishTextChanged = false
        )

        assertEquals(2, matches.size)
        val exact = matches.first { it.lineId == "c2" }
        val close = matches.first { it.lineId == "c3" }

        assertTrue(exact.isExact)
        assertTrue(exact.defaultSelected)
        assertEquals(40_000L, exact.playStartMs)
        assertEquals(42_200L, exact.playEndMs)

        assertFalse(close.isExact)
        assertFalse(close.defaultSelected)
        assertEquals(70_000L, close.playStartMs)
        assertEquals(72_300L, close.playEndMs)
    }

    @Test
    fun splitUsesEachRepeatedLinesOwnHeardWordTimestamps() {
        val originalHeard = listOf(
            // Source at 5s
            HeardWord("Hold", 5_000, 5_300),
            HeardWord("me", 5_350, 5_600),
            HeardWord("close", 5_650, 6_000),
            HeardWord("tonight", 6_100, 6_800),
            // Repeat at 35s with different cadence
            HeardWord("Hold", 35_000, 35_500),
            HeardWord("me", 35_550, 36_000),
            HeardWord("close", 36_200, 37_000),
            HeardWord("tonight", 37_400, 38_500)
        )
        val source = LyricLine(id = "s1", startMs = 5_000, endMs = 6_800, originalText = "Hold me close tonight")
        val repeat = LyricLine(id = "r1", startMs = 35_000, endMs = 38_500, originalText = "Hold me close tonight")

        val matches = SimilarLineMatcher.findForSplit(
            currentLines = listOf(
                LyricLine(id = "s1a", startMs = 5_000, endMs = 5_600, originalText = "Hold me"),
                LyricLine(id = "s1b", startMs = 5_650, endMs = 6_800, originalText = "close tonight"),
                repeat
            ),
            originalLyrics = listOf(source, repeat),
            originalHeardWords = originalHeard,
            sourceLineBeforeSplit = source,
            splitAfterWordIndex = 2,
            excludedLineIds = setOf("s1a", "s1b")
        )

        assertEquals(1, matches.size)
        val m = matches.first()
        assertEquals("r1", m.lineId)
        assertTrue(m.isExact)
        assertTrue(m.defaultSelected)
        assertEquals("Hold me", m.splitFirstText)
        assertEquals("close tonight", m.splitSecondText)
        // Must come from repeat's own heard words (35s..38.5s), never source's (5s..6.8s)
        assertEquals(35_000L, m.splitFirstStartMs)
        assertEquals(36_000L, m.splitFirstEndMs)
        assertEquals(36_200L, m.splitSecondStartMs)
        assertEquals(38_500L, m.splitSecondEndMs)
    }

    @Test
    fun joinUsesEachRepeatedPairsOwnHeardWordTimestamps() {
        val originalHeard = listOf(
            HeardWord("Dance", 2_000, 2_400),
            HeardWord("with", 2_450, 2_700),
            HeardWord("me", 2_900, 3_200),
            HeardWord("now", 3_250, 3_700),
            HeardWord("Dance", 50_000, 50_600),
            HeardWord("with", 50_700, 51_000),
            HeardWord("me", 51_400, 51_900),
            HeardWord("now", 52_000, 52_800)
        )
        val s1 = LyricLine(id = "s1", startMs = 2_000, endMs = 2_700, originalText = "Dance with")
        val s2 = LyricLine(id = "s2", startMs = 2_900, endMs = 3_700, originalText = "me now")
        val r1 = LyricLine(id = "r1", startMs = 50_000, endMs = 51_000, originalText = "Dance with")
        val r2 = LyricLine(id = "r2", startMs = 51_400, endMs = 52_800, originalText = "me now")

        val matches = SimilarLineMatcher.findForJoin(
            currentLines = listOf(
                LyricLine(id = "merged_src", startMs = 2_000, endMs = 3_700, originalText = "Dance with me now"),
                r1,
                r2
            ),
            originalLyrics = listOf(s1, s2, r1, r2),
            originalHeardWords = originalHeard,
            sourceFirstBeforeJoin = s1,
            sourceSecondBeforeJoin = s2,
            excludedLineIds = setOf("merged_src")
        )

        assertEquals(1, matches.size)
        val m = matches.first()
        assertEquals("r1", m.lineId)
        assertEquals("r2", m.secondaryLineId)
        assertEquals(50_000L, m.joinStartMs)
        assertEquals(52_800L, m.joinEndMs)
        assertEquals("Dance with me now", m.joinMergedText)
    }

    @Test
    fun timingNudgeStartsUntickedAndAppliesSameSmallShift() {
        val originalHeard = listOf(
            HeardWord("Stay", 10_000, 10_400),
            HeardWord("with", 10_450, 10_700),
            HeardWord("me", 10_750, 11_200),
            HeardWord("Stay", 30_000, 30_400),
            HeardWord("with", 30_450, 30_700),
            HeardWord("me", 30_750, 31_200)
        )
        val src = LyricLine(id = "s", startMs = 9_800, endMs = 11_200, originalText = "Stay with me")
        val rep = LyricLine(id = "r", startMs = 30_000, endMs = 31_200, originalText = "Stay with me")

        val matches = SimilarLineMatcher.findForTimingNudge(
            currentLines = listOf(src, rep),
            originalLyrics = listOf(src.copy(startMs = 10_000), rep),
            originalHeardWords = originalHeard,
            sourceLine = src,
            isEndTime = false,
            deltaMs = -200L,
            durationMs = 60_000L
        )

        assertEquals(1, matches.size)
        val m = matches.first()
        assertTrue(m.isExact)
        assertFalse(m.defaultSelected) // Timing nudges always start unticked
        assertEquals(-200L, m.timingShiftDeltaMs)
        assertEquals("0:30.0", m.beforeTimeLabel)
        assertEquals("0:29.8", m.afterTimeLabel)
    }

    @Test
    fun phoneticSimilarityMatchesSoundAlikeWords() {
        assertTrue(SimilarLineMatcher.wordSimilarity("tonite", "tonight") >= 0.9)
        assertTrue(SimilarLineMatcher.wordSimilarity("fone", "phone") >= 0.9)
        assertTrue(SimilarLineMatcher.wordSimilarity("thru", "through") >= 0.85)
    }
}
