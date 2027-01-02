package com.example

import com.example.data.HeardWord
import com.example.data.LyricAlignment
import com.example.data.LyricLine
import com.example.data.WordRange
import com.example.data.WordRangeValidation
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

class LyricAlignmentTest {
    private val sampleWords = listOf(
        HeardWord("We", 1000, 1200),
        HeardWord("walk", 1220, 1500),
        HeardWord("under", 1520, 1800),
        HeardWord("golden", 1820, 2100),
        HeardWord("lights", 2120, 2600),
        HeardWord("And", 3100, 3250),
        HeardWord("sing", 3270, 3600),
        HeardWord("through", 3620, 3900),
        HeardWord("the", 3920, 4050),
        HeardWord("night", 4070, 4600)
    )

    @Test
    fun validRangesBuildExactTextsAndTimestamps() {
        val result = LyricAlignment.validateAndBuildLinesFromRanges(
            heardWords = sampleWords,
            rawRanges = listOf(WordRange(1, 5), WordRange(6, 10))
        )
        assertTrue(result is WordRangeValidation.Valid)
        val lines = (result as WordRangeValidation.Valid).lines
        assertEquals(2, lines.size)
        assertEquals("We walk under golden lights", lines[0].originalText)
        assertEquals(1000L, lines[0].startMs)
        assertEquals(2600L, lines[0].endMs)
        assertEquals("And sing through the night", lines[1].originalText)
        assertEquals(3100L, lines[1].startMs)
        assertEquals(4600L, lines[1].endMs)
    }

    @Test
    fun invalidRangesAreRejectedForGapOverlapReorderAndMissingEnd() {
        assertTrue(
            LyricAlignment.validateAndBuildLinesFromRanges(
                sampleWords,
                listOf(WordRange(1, 4), WordRange(6, 10))
            ) is WordRangeValidation.Invalid
        )
        assertTrue(
            LyricAlignment.validateAndBuildLinesFromRanges(
                sampleWords,
                listOf(WordRange(1, 6), WordRange(6, 10))
            ) is WordRangeValidation.Invalid
        )
        assertTrue(
            LyricAlignment.validateAndBuildLinesFromRanges(
                sampleWords,
                listOf(WordRange(6, 10), WordRange(1, 5))
            ) is WordRangeValidation.Invalid
        )
        assertTrue(
            LyricAlignment.validateAndBuildLinesFromRanges(
                sampleWords,
                listOf(WordRange(1, 5), WordRange(6, 9))
            ) is WordRangeValidation.Invalid
        )
    }

    @Test
    fun orphanSingleWordWithoutLongPauseMergesToCloserNeighbor() {
        val words = listOf(
            HeardWord("I", 1000, 1200),
            HeardWord("feel", 1220, 1450),
            HeardWord("alive", 1470, 1800),
            HeardWord("tonight", 1950, 2300), // 150ms gap before, 1100ms gap after -> joins prev
            HeardWord("Hold", 3400, 3650),
            HeardWord("on", 3670, 3850),
            HeardWord("tight", 3870, 4200),
            HeardWord("now", 4220, 4500)
        )
        val result = LyricAlignment.validateAndBuildLinesFromRanges(
            words,
            listOf(WordRange(1, 3), WordRange(4, 4), WordRange(5, 8))
        )
        assertTrue(result is WordRangeValidation.Valid)
        val lines = (result as WordRangeValidation.Valid).lines
        assertEquals(2, lines.size)
        assertEquals("I feel alive tonight", lines[0].originalText)
        assertEquals(1000L, lines[0].startMs)
        assertEquals(2300L, lines[0].endMs)
        assertEquals("Hold on tight now", lines[1].originalText)
    }

    @Test
    fun orphanSingleWordWithLongPausesOnBothSidesStaysStandalone() {
        val words = listOf(
            HeardWord("We", 1000, 1200),
            HeardWord("run", 1220, 1500),
            HeardWord("away", 1520, 1900),
            HeardWord("Wait", 3500, 4100), // 1600ms gap before, 1400ms gap after
            HeardWord("Let", 5500, 5700),
            HeardWord("me", 5720, 5900),
            HeardWord("stay", 5920, 6300),
            HeardWord("here", 6320, 6700)
        )
        val result = LyricAlignment.validateAndBuildLinesFromRanges(
            words,
            listOf(WordRange(1, 3), WordRange(4, 4), WordRange(5, 8))
        )
        assertTrue(result is WordRangeValidation.Valid)
        val lines = (result as WordRangeValidation.Valid).lines
        assertEquals(3, lines.size)
        assertEquals("Wait", lines[1].originalText)
        assertEquals(3500L, lines[1].startMs)
        assertEquals(4100L, lines[1].endMs)
    }

    @Test
    fun estimatedWordsPreserveOrderAndMonotonicTimestamps() {
        val lines = listOf(
            LyricLine(startMs = 1000, endMs = 3000, originalText = "Hello my bright star"),
            LyricLine(startMs = 3500, endMs = 5200, originalText = "Stay close tonight")
        )
        val words = LyricAlignment.buildEstimatedWordsFromLines(lines)
        assertEquals(7, words.size)
        assertEquals(listOf("Hello", "my", "bright", "star", "Stay", "close", "tonight"), words.map { it.text })
        for (i in 1 until words.size) {
            assertTrue(words[i].startMs >= words[i - 1].startMs)
            assertTrue(words[i].endMs >= words[i].startMs)
        }
    }

    @Test
    fun alignWordsToLinesPreservesExactSpellingAndFlagsUnmatchedLines() {
        val pasted = """
            We walk under goldn lights!
            Totally unmatched phantom chorus
            And sing thru the night
        """.trimIndent()

        val result = LyricAlignment.alignWordsToLines(
            rawWordsText = pasted,
            heardWords = sampleWords,
            durationMs = 6000L
        )

        assertEquals(3, result.size)
        assertEquals("We walk under goldn lights!", result[0].originalText)
        assertEquals(1000L, result[0].startMs)
        assertEquals(2600L, result[0].endMs)
        assertEquals(false, result[0].needsCheck)

        assertEquals("Totally unmatched phantom chorus", result[1].originalText)
        assertEquals(true, result[1].needsCheck)
        assertTrue(result[1].startMs >= result[0].startMs)

        assertEquals("And sing thru the night", result[2].originalText)
        assertEquals(3100L, result[2].startMs)
        assertEquals(4600L, result[2].endMs)
        assertEquals(false, result[2].needsCheck)
    }
}
