package com.example

import android.content.Context
import android.database.sqlite.SQLiteDatabase
import androidx.room.Room
import androidx.test.core.app.ApplicationProvider
import com.example.data.HeardWord
import com.example.data.LyricCutDatabase
import com.example.data.LyricLine
import com.example.data.ProjectRepository
import com.example.data.ProjectStatus
import com.example.data.VideoProject
import kotlinx.coroutines.runBlocking
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [36])
class OriginalPreservationTest {

    private fun newTempDbName(prefix: String): String = "${prefix}_${System.nanoTime()}.db"

    @Test
    fun migration1To3PreservesSavedSongsAndSeedsOriginalLines() = runBlocking {
        val context = ApplicationProvider.getApplicationContext<Context>()
        val dbName = newTempDbName("mig_1_3")
        val dbFile = context.getDatabasePath(dbName)
        dbFile.parentFile?.mkdirs()

        val lyricsJson = """[{"id":"l1","startMs":1000,"endMs":3000,"originalText":"First saved line","englishText":"","needsCheck":false,"translatedFromOriginal":""}]"""

        val legacyDb = SQLiteDatabase.openOrCreateDatabase(dbFile, null)
        legacyDb.execSQL(
            """
            CREATE TABLE IF NOT EXISTS `video_projects` (
                `id` TEXT NOT NULL,
                `title` TEXT NOT NULL,
                `artist` TEXT NOT NULL,
                `localAudioPath` TEXT NOT NULL,
                `durationMs` INTEGER NOT NULL,
                `status` TEXT NOT NULL,
                `createdAt` INTEGER NOT NULL,
                `updatedAt` INTEGER NOT NULL,
                `lyricsJson` TEXT NOT NULL,
                `trimStartMs` INTEGER NOT NULL,
                `trimEndMs` INTEGER NOT NULL,
                `videoStyleId` TEXT NOT NULL,
                `exportedVideoUri` TEXT,
                `waveformJson` TEXT NOT NULL,
                PRIMARY KEY(`id`)
            )
            """.trimIndent()
        )
        legacyDb.execSQL(
            """
            INSERT INTO video_projects VALUES (
                'song_v1', 'Old Song', 'Old Artist', '/audio/old.mp3', 120000,
                'needs_checking', 100, 200, ?, 5000, 45000, 'plus_jakarta_sans', NULL, '[]'
            )
            """.trimIndent(),
            arrayOf(lyricsJson)
        )
        legacyDb.version = 1
        legacyDb.close()

        val roomDb = Room.databaseBuilder(context, LyricCutDatabase::class.java, dbName)
            .addMigrations(
                LyricCutDatabase.MIGRATION_1_2,
                LyricCutDatabase.MIGRATION_2_3,
                LyricCutDatabase.MIGRATION_3_4,
                LyricCutDatabase.MIGRATION_4_5,
                LyricCutDatabase.MIGRATION_5_6,
                LyricCutDatabase.MIGRATION_6_7
            )
            .allowMainThreadQueries()
            .build()

        try {
            val repo = ProjectRepository(roomDb.projectDao())
            val loaded = repo.getProject("song_v1")!!
            assertEquals("Old Song", loaded.title)
            assertEquals(5000L, loaded.trimStartMs)
            assertEquals(45000L, loaded.trimEndMs)
            assertEquals(listOf("First saved line"), loaded.lyrics.map { it.originalText })
            assertEquals(listOf("First saved line"), loaded.originalLyrics.map { it.originalText })
            assertTrue(loaded.originalHeardWords.isEmpty())
        } finally {
            roomDb.close()
            dbFile.delete()
        }
    }

    @Test
    fun migration2To3PreservesStoredHeardWordsAndCurrentLinesAsOriginals() = runBlocking {
        val context = ApplicationProvider.getApplicationContext<Context>()
        val dbName = newTempDbName("mig_2_3")
        val dbFile = context.getDatabasePath(dbName)
        dbFile.parentFile?.mkdirs()

        val lyricsJson = """[{"id":"l1","startMs":1000,"endMs":2500,"originalText":"Edited line one","englishText":"","needsCheck":false,"translatedFromOriginal":""}]"""
        val heardWordsJson = """[{"t":"Hello","s":1000,"e":1400},{"t":"world","s":1500,"e":2100}]"""

        val v2Db = SQLiteDatabase.openOrCreateDatabase(dbFile, null)
        v2Db.execSQL(
            """
            CREATE TABLE IF NOT EXISTS `video_projects` (
                `id` TEXT NOT NULL,
                `title` TEXT NOT NULL,
                `artist` TEXT NOT NULL,
                `localAudioPath` TEXT NOT NULL,
                `durationMs` INTEGER NOT NULL,
                `status` TEXT NOT NULL,
                `createdAt` INTEGER NOT NULL,
                `updatedAt` INTEGER NOT NULL,
                `lyricsJson` TEXT NOT NULL,
                `trimStartMs` INTEGER NOT NULL,
                `trimEndMs` INTEGER NOT NULL,
                `videoStyleId` TEXT NOT NULL,
                `exportedVideoUri` TEXT,
                `waveformJson` TEXT NOT NULL,
                `heardWordsJson` TEXT NOT NULL DEFAULT '[]',
                PRIMARY KEY(`id`)
            )
            """.trimIndent()
        )
        v2Db.execSQL(
            """
            INSERT INTO video_projects VALUES (
                'song_v2', 'Saved Track', 'Artist', '/audio/track.mp3', 150000,
                'exported', 100, 300, ?, 0, 59000, 'inter', 'content://video/1', '[0.5]', ?
            )
            """.trimIndent(),
            arrayOf(lyricsJson, heardWordsJson)
        )
        v2Db.version = 2
        v2Db.close()

        val roomDb = Room.databaseBuilder(context, LyricCutDatabase::class.java, dbName)
            .addMigrations(
                LyricCutDatabase.MIGRATION_1_2,
                LyricCutDatabase.MIGRATION_2_3,
                LyricCutDatabase.MIGRATION_3_4,
                LyricCutDatabase.MIGRATION_4_5,
                LyricCutDatabase.MIGRATION_5_6,
                LyricCutDatabase.MIGRATION_6_7
            )
            .allowMainThreadQueries()
            .build()

        try {
            val repo = ProjectRepository(roomDb.projectDao())
            val loaded = repo.getProject("song_v2")!!
            assertEquals("Saved Track", loaded.title)
            assertEquals(ProjectStatus.EXPORTED, loaded.status)
            assertEquals("content://video/1", loaded.exportedVideoUri)
            assertEquals(listOf("Edited line one"), loaded.lyrics.map { it.originalText })
            assertEquals(listOf("Edited line one"), loaded.originalLyrics.map { it.originalText })
            assertEquals(
                listOf(HeardWord("Hello", 1000, 1400), HeardWord("world", 1500, 2100)),
                loaded.originalHeardWords
            )
            assertEquals(loaded.originalHeardWords, loaded.heardWords)
        } finally {
            roomDb.close()
            dbFile.delete()
        }
    }

    @Test
    fun repositoryNeverOverwritesOriginalsOnSubsequentEdits() = runBlocking {
        val context = ApplicationProvider.getApplicationContext<Context>()
        val roomDb = Room.inMemoryDatabaseBuilder(context, LyricCutDatabase::class.java)
            .allowMainThreadQueries()
            .build()

        try {
            val repo = ProjectRepository(roomDb.projectDao())
            val origLines = listOf(
                LyricLine(id = "a", startMs = 1000, endMs = 3000, originalText = "Original first line"),
                LyricLine(id = "b", startMs = 3200, endMs = 5000, originalText = "Original second line")
            )
            val origWords = listOf(
                HeardWord("Original", 1000, 1500),
                HeardWord("first", 1550, 1900),
                HeardWord("line", 1950, 3000)
            )

            // 1. Initial save before lyrics arrive (empty lyrics/words)
            val initialEmpty = VideoProject(
                id = "song_new",
                title = "Fresh Song",
                localAudioPath = "/audio/fresh.mp3",
                durationMs = 90_000L
            )
            repo.saveProject(initialEmpty)

            // 2. First lyrics & heard words arrive -> become permanently locked originals
            repo.saveProject(
                initialEmpty.copy(
                    lyrics = origLines,
                    originalLyrics = origLines,
                    heardWords = origWords,
                    originalHeardWords = origWords
                )
            )

            // 3. Subsequent edit tries to replace both edited lyrics AND originals
            val editedLines = listOf(
                LyricLine(id = "e1", startMs = 900, endMs = 4900, originalText = "User pasted correction")
            )
            val fakeWords = listOf(HeardWord("Fake", 0, 500))
            repo.saveProject(
                initialEmpty.copy(
                    lyrics = editedLines,
                    originalLyrics = editedLines,
                    heardWords = fakeWords,
                    originalHeardWords = fakeWords
                )
            )

            // 4. Another save passes completely empty originals
            repo.saveProject(
                initialEmpty.copy(
                    lyrics = emptyList(),
                    originalLyrics = emptyList(),
                    heardWords = emptyList(),
                    originalHeardWords = emptyList()
                )
            )

            val loaded = repo.getProject("song_new")!!
            assertTrue(loaded.lyrics.isEmpty())
            assertEquals(origLines, loaded.originalLyrics)
            assertEquals(origWords, loaded.originalHeardWords)
            assertEquals(origWords, loaded.heardWords)
        } finally {
            roomDb.close()
        }
    }
}
