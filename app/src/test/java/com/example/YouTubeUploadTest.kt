package com.example

import android.content.Context
import android.database.sqlite.SQLiteDatabase
import androidx.room.Room
import androidx.test.core.app.ApplicationProvider
import com.example.data.LyricCutDatabase
import com.example.data.ProjectRepository
import com.example.data.ProjectStatus
import com.example.data.YouTubeUploadStatus
import com.example.youtube.YouTubeServerStatus
import com.example.youtube.YouTubeUploadClient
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
import java.util.UUID

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [36])
class YouTubeUploadTest {

    private fun tempDbName(prefix: String): String = "${prefix}_${UUID.randomUUID()}.db"

    @Test
    fun migration5To6PreservesExistingProjectsAndStoresYouTubeState() = runBlocking {
        val context = ApplicationProvider.getApplicationContext<Context>()
        val dbName = tempDbName("yt_mig_5_6")
        val dbFile = context.getDatabasePath(dbName)
        dbFile.parentFile?.mkdirs()

        val v5Db = SQLiteDatabase.openOrCreateDatabase(dbFile, null)
        v5Db.execSQL(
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
                `originalLyricsJson` TEXT NOT NULL DEFAULT '[]',
                `originalHeardWordsJson` TEXT NOT NULL DEFAULT '[]',
                `exportedVideoPath` TEXT,
                `caption` TEXT NOT NULL DEFAULT '',
                `reminderAtMs` INTEGER,
                PRIMARY KEY(`id`)
            )
            """.trimIndent()
        )
        v5Db.execSQL(
            """
            CREATE TABLE IF NOT EXISTS `my_words` (
                `id` TEXT NOT NULL,
                `heardText` TEXT NOT NULL,
                `correctText` TEXT NOT NULL,
                `normalizedHeard` TEXT NOT NULL,
                `createdAt` INTEGER NOT NULL,
                `updatedAt` INTEGER NOT NULL,
                PRIMARY KEY(`id`)
            )
            """.trimIndent()
        )
        v5Db.execSQL(
            """
            INSERT INTO video_projects VALUES (
                'song_v5', 'Golden Hour', 'Artist B', '/audio/gh.mp3', 140000,
                'exported', 100, 200, '[]', 0, 35000, 'plus_jakarta_sans',
                'content://media/video/1', '[]', '[]', '[]', '[]',
                '/files/exports/gh.mp4', 'Out Friday!', NULL
            )
            """.trimIndent()
        )
        v5Db.version = 5
        v5Db.close()

        val roomDb = Room.databaseBuilder(context, LyricCutDatabase::class.java, dbName)
            .addMigrations(LyricCutDatabase.MIGRATION_5_6)
            .allowMainThreadQueries()
            .build()

        try {
            val repo = ProjectRepository(roomDb.projectDao())
            val loaded = repo.getProject("song_v5")!!
            assertEquals("Golden Hour", loaded.title)
            assertEquals(ProjectStatus.EXPORTED, loaded.status)
            assertEquals("Out Friday!", loaded.caption)
            assertNull(loaded.youtubeVideoId)
            assertNull(loaded.youtubeUploadStatus)
            assertNull(loaded.youtubeMadeForKids)

            val publishAtMs = System.currentTimeMillis() + 86_400_000L
            repo.updateYouTubeDraftAndStatus(
                id = "song_v5",
                title = "Golden Hour (Lyric Short)",
                description = "Full song out Friday!",
                madeForKids = false,
                publishAtMs = publishAtMs,
                status = YouTubeUploadStatus.UPLOADING,
                progress = 35,
                errorMessage = null,
                statusDetail = null
            )
            repo.updateYouTubeSessionUri("song_v5", "https://www.googleapis.com/upload/youtube/v3/videos?upload_id=abc123")
            val inFlight = repo.getProject("song_v5")!!
            assertEquals("Golden Hour (Lyric Short)", inFlight.youtubeTitle)
            assertEquals(false, inFlight.youtubeMadeForKids)
            assertEquals(YouTubeUploadStatus.UPLOADING, inFlight.youtubeUploadStatus)
            assertEquals(35, inFlight.youtubeUploadProgress)
            assertNotNull(inFlight.youtubeUploadSessionUri)

            repo.updateYouTubeUploadOutcome(
                id = "song_v5",
                videoId = "yt_vid_999",
                sessionUri = null,
                status = YouTubeUploadStatus.SCHEDULED,
                progress = 100,
                publishAtMs = publishAtMs,
                errorMessage = null,
                statusDetail = "YouTube will publish this video automatically at the scheduled time."
            )
            val done = repo.getProject("song_v5")!!
            assertEquals("yt_vid_999", done.youtubeVideoId)
            assertNull(done.youtubeUploadSessionUri)
            assertEquals(YouTubeUploadStatus.SCHEDULED, done.youtubeUploadStatus)
            assertEquals(100, done.youtubeUploadProgress)
        } finally {
            roomDb.close()
            dbFile.delete()
        }
    }

    @Test
    fun uploadUriAllowlistRejectsNonGoogleHostsAndHttp() {
        assertTrue(YouTubeUploadClient.isAllowedGoogleUploadUri("https://www.googleapis.com/upload/youtube/v3/videos?upload_id=1"))
        assertTrue(YouTubeUploadClient.isAllowedGoogleUploadUri("https://youtube.googleapis.com/upload/youtube/v3/videos?upload_id=2"))
        assertFalse(YouTubeUploadClient.isAllowedGoogleUploadUri("http://www.googleapis.com/upload/youtube/v3/videos?upload_id=3"))
        assertFalse(YouTubeUploadClient.isAllowedGoogleUploadUri("https://evil.example.com/upload"))
        assertFalse(YouTubeUploadClient.isAllowedGoogleUploadUri("https://googleapis.com.evil.com/upload"))
    }

    @Test
    fun parseRangeEndPlusOneComputesNextResumableOffset() {
        assertEquals(0L, YouTubeUploadClient.parseRangeEndPlusOne(null, 5_000_000L))
        assertEquals(262_144L, YouTubeUploadClient.parseRangeEndPlusOne("bytes=0-262143", 5_000_000L))
        assertEquals(5_000_000L, YouTubeUploadClient.parseRangeEndPlusOne("bytes=0-9999999", 5_000_000L))
    }

    @Test
    fun isoUtcFormattingRoundTripsToSeconds() {
        val sampleMs = 1_800_000_000_000L
        val formatted = YouTubeUploadClient.formatPublishAtIsoUtc(sampleMs)
        assertTrue(formatted.endsWith("Z"))
        assertEquals(sampleMs, YouTubeUploadClient.parseIsoUtcToMillis(formatted))
    }

    @Test
    fun resolveTruthStatusReportsActualServerState() {
        val now = 1_800_000_000_000L
        val futureIso = YouTubeUploadClient.formatPublishAtIsoUtc(now + 3_600_000L)

        // Scheduled: private + publishAt
        val scheduled = YouTubeUploadClient.resolveTruthStatus(
            serverStatus = YouTubeServerStatus(
                videoId = "v1",
                uploadStatus = "uploaded",
                privacyStatus = "private",
                publishAtIso = futureIso,
                failureReason = null,
                rejectionReason = null
            ),
            requestedPublicNow = false,
            requestedPublishAtMs = now + 3_600_000L,
            nowMs = now
        )
        assertEquals(YouTubeUploadStatus.SCHEDULED, scheduled.status)

        // Posted: server confirms public
        val posted = YouTubeUploadClient.resolveTruthStatus(
            serverStatus = YouTubeServerStatus(
                videoId = "v2",
                uploadStatus = "processed",
                privacyStatus = "public",
                publishAtIso = null,
                failureReason = null,
                rejectionReason = null
            ),
            requestedPublicNow = true,
            requestedPublishAtMs = null,
            nowMs = now
        )
        assertEquals(YouTubeUploadStatus.POSTED, posted.status)

        // Private when public was requested (unverified app locked to Private)
        val lockedPrivate = YouTubeUploadClient.resolveTruthStatus(
            serverStatus = YouTubeServerStatus(
                videoId = "v3",
                uploadStatus = "uploaded",
                privacyStatus = "private",
                publishAtIso = null,
                failureReason = null,
                rejectionReason = null
            ),
            requestedPublicNow = true,
            requestedPublishAtMs = null,
            nowMs = now
        )
        assertEquals(YouTubeUploadStatus.PRIVATE, lockedPrivate.status)
        assertTrue(lockedPrivate.detail.contains("Private", ignoreCase = true))

        // Failed / rejected
        val failed = YouTubeUploadClient.resolveTruthStatus(
            serverStatus = YouTubeServerStatus(
                videoId = "v4",
                uploadStatus = "rejected",
                privacyStatus = "private",
                publishAtIso = null,
                failureReason = null,
                rejectionReason = "duplicate"
            ),
            requestedPublicNow = false,
            requestedPublishAtMs = now + 3_600_000L,
            nowMs = now
        )
        assertEquals(YouTubeUploadStatus.FAILED, failed.status)
        assertTrue(failed.detail.contains("duplicate", ignoreCase = true))
    }
}
