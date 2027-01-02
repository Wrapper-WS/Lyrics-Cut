package com.example

import android.content.Context
import androidx.room.Room
import androidx.test.core.app.ApplicationProvider
import com.example.data.LyricCutDatabase
import com.example.data.LyricLine
import com.example.data.MyWordEntry
import com.example.data.MyWordsMatcher
import com.example.data.MyWordsRepository
import kotlinx.coroutines.runBlocking
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [36])
class MyWordsTest {

    @Test
    fun extractWordCorrectionFindsChangedWordAndPhrase() {
        val single = MyWordsMatcher.extractWordCorrection(
            beforeText = "Hold me close tonite",
            afterText = "Hold me close tonight"
        )
        assertNotNull(single)
        assertEquals("tonite", single!!.heardText)
        assertEquals("tonight", single.correctText)

        val phrase = MyWordsMatcher.extractWordCorrection(
            beforeText = "We sing papa ou tai together",
            afterText = "We sing Papaoutai together"
        )
        assertNotNull(phrase)
        assertEquals("papa ou tai", phrase!!.heardText)
        assertEquals("Papaoutai", phrase.correctText)

        val identical = MyWordsMatcher.extractWordCorrection(
            beforeText = "Same exact line",
            afterText = "Same exact line"
        )
        assertNull(identical)
    }

    @Test
    fun findSuggestionsForSongPreservesPunctuationAndTimestamps() {
        val entries = listOf(
            MyWordEntry(heardText = "papa ou tai", correctText = "Papaoutai"),
            MyWordEntry(heardText = "tonite", correctText = "tonight")
        )
        val lines = listOf(
            LyricLine(id = "l1", startMs = 4_000, endMs = 6_500, originalText = "Ou t'es, papa ou tai?"),
            LyricLine(id = "l2", startMs = 12_000, endMs = 14_200, originalText = "Already says Papaoutai here"),
            LyricLine(id = "l3", startMs = 20_000, endMs = 22_000, originalText = "We shine tonite!")
        )

        val matches = MyWordsMatcher.findSuggestionsForSong(lines, entries)
        assertEquals(2, matches.size)

        val m1 = matches.first { it.lineId == "l1" }
        assertEquals("Ou t'es, Papaoutai?", m1.afterText)
        assertEquals(4_000L, m1.playStartMs)
        assertEquals(6_500L, m1.playEndMs)
        assertTrue(m1.isExact)
        assertTrue(m1.defaultSelected)

        val m3 = matches.first { it.lineId == "l3" }
        assertEquals("We shine tonight!", m3.afterText)
        assertEquals(20_000L, m3.playStartMs)
        assertEquals(22_000L, m3.playEndMs)
    }

    @Test
    fun findSuggestionsSkipsShortSingleWordFuzzyFalsePositives() {
        val entries = listOf(MyWordEntry(heardText = "me", correctText = "my"))
        val lines = listOf(LyricLine(id = "l1", startMs = 0, endMs = 2_000, originalText = "We run fast"))
        val matches = MyWordsMatcher.findSuggestionsForSong(lines, entries)
        assertTrue(matches.isEmpty())
    }

    @Test
    fun myWordsRepositorySupportsSaveEditDeduplicateAndDelete() = runBlocking {
        val context = ApplicationProvider.getApplicationContext<Context>()
        val db = Room.inMemoryDatabaseBuilder(context, LyricCutDatabase::class.java)
            .allowMainThreadQueries()
            .build()
        try {
            val repo = MyWordsRepository(db.myWordDao())
            assertTrue(repo.saveEntry("papa ou tai", "Papaoutai"))
            // Duplicate normalized heard phrase updates existing row instead of duplicating
            assertTrue(repo.saveEntry("Papa Ou Tai!", "Papaoutai"))
            var list = repo.getAllEntries()
            assertEquals(1, list.size)

            val id = list.first().id
            assertTrue(repo.saveEntry("papa ou tai", "Papa ou t'es", existingId = id))
            list = repo.getAllEntries()
            assertEquals(1, list.size)
            assertEquals("Papa ou t'es", list.first().correctText)

            repo.deleteEntry(id)
            assertTrue(repo.getAllEntries().isEmpty())
            assertFalse(repo.saveEntry("", "Something"))
        } finally {
            db.close()
        }
    }
}
