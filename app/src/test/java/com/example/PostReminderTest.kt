package com.example

import android.app.AlarmManager
import android.content.ClipboardManager
import android.content.Context
import android.database.sqlite.SQLiteDatabase
import androidx.core.content.FileProvider
import androidx.room.Room
import androidx.test.core.app.ApplicationProvider
import com.example.data.LyricCutDatabase
import com.example.data.ProjectRepository
import com.example.data.ProjectStatus
import com.example.data.VideoProject
import com.example.media.PostReminderManager
import com.example.media.ShareLaunchResult
import com.example.media.VideoExporter
import com.example.ui.screens.combineUtcDateAndLocalTime
import com.example.ui.screens.localCalendarToUtcDateMillis
import kotlinx.coroutines.runBlocking
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.Shadows.shadowOf
import org.robolectric.annotation.Config
import java.io.File
import java.util.Calendar

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [36])
class PostReminderTest {

    @Before
    fun resetFileProviderCache() {
        runCatching {
            val field = FileProvider::class.java.getDeclaredField("sCache")
            field.isAccessible = true
            (field.get(null) as? MutableMap<*, *>)?.clear()
        }
    }

    @Test
    fun migration4To5PreservesExistingSongsAndAddsCaptionAndReminderColumns() = runBlocking {
        val context = ApplicationProvider.getApplicationContext<Context>()
        val dbName = "mig_4_5_${System.nanoTime()}.db"
        val dbFile = context.getDatabasePath(dbName)
        dbFile.parentFile?.mkdirs()

        val v4Db = SQLiteDatabase.openOrCreateDatabase(dbFile, null)
        v4Db.execSQL(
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
                PRIMARY KEY(`id`)
            )
            """.trimIndent()
        )
        v4Db.execSQL(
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
        v4Db.execSQL(
            """
            INSERT INTO video_projects VALUES (
                'song_v4', 'Night Drive', 'Artist A', '/audio/nd.mp3', 120000,
                'exported', 100, 200, '[]', 0, 30000, 'plus_jakarta_sans',
                'content://media/external/video/media/99', '[]', '[]', '[]', '[]'
            )
            """.trimIndent()
        )
        v4Db.version = 4
        v4Db.close()

        val roomDb = Room.databaseBuilder(context, LyricCutDatabase::class.java, dbName)
            .addMigrations(LyricCutDatabase.MIGRATION_4_5, LyricCutDatabase.MIGRATION_5_6)
            .allowMainThreadQueries()
            .build()

        try {
            val repo = ProjectRepository(roomDb.projectDao())
            val loaded = repo.getProject("song_v4")!!
            assertEquals("Night Drive", loaded.title)
            assertEquals(ProjectStatus.EXPORTED, loaded.status)
            assertEquals("", loaded.caption)
            assertNull(loaded.exportedVideoPath)
            assertNull(loaded.reminderAtMs)

            repo.updateCaption("song_v4", "New single out now #lyricvideo")
            val futureMs = System.currentTimeMillis() + 3_600_000L
            repo.updateReminder("song_v4", futureMs)

            val updated = repo.getProject("song_v4")!!
            assertEquals("New single out now #lyricvideo", updated.caption)
            assertEquals(futureMs, updated.reminderAtMs)
            assertEquals(listOf("song_v4"), repo.getProjectsWithReminders().map { it.id })

            repo.updateReminder("song_v4", null)
            assertNull(repo.getProject("song_v4")!!.reminderAtMs)
            assertTrue(repo.getProjectsWithReminders().isEmpty())
        } finally {
            roomDb.close()
            dbFile.delete()
        }
    }

    @Test
    fun resolveShareUriPrefersFileProviderForPersistentExport() {
        val context = ApplicationProvider.getApplicationContext<Context>()
        val exportDir = File(context.filesDir, "exports").apply { mkdirs() }
        val videoFile = File(exportDir, "sample_export.mp4").apply {
            writeBytes(byteArrayOf(0, 1, 2, 3))
        }
        try {
            val project = VideoProject(
                id = "p_fp",
                title = "Sample",
                localAudioPath = "/audio/sample.mp3",
                durationMs = 30_000L,
                status = ProjectStatus.EXPORTED,
                exportedVideoPath = videoFile.absolutePath,
                exportedVideoUri = "content://fallback/99"
            )
            val uri = VideoExporter.resolveShareUri(context, project)
            assertNotNull(uri)
            assertEquals("content", uri!!.scheme)
            assertEquals("${context.packageName}.fileprovider", uri.authority)
        } finally {
            videoFile.delete()
        }
    }

    @Test
    fun scheduleAndCancelReminderUpdatesAlarmManager() {
        val context = ApplicationProvider.getApplicationContext<Context>()
        val am = context.getSystemService(Context.ALARM_SERVICE) as AlarmManager
        val shadowAm = shadowOf(am)
        val futureMs = System.currentTimeMillis() + 7_200_000L

        PostReminderManager.scheduleReminder(context, "proj_alarm_1", futureMs)
        assertTrue(shadowAm.scheduledAlarms.isNotEmpty())

        PostReminderManager.cancelReminder(context, "proj_alarm_1")
        assertTrue(shadowAm.scheduledAlarms.isEmpty())
    }

    @Test
    fun shareWithPreferTikTokCopiesCaptionAndFallsBackToShareSheetWhenMissing() {
        val context = ApplicationProvider.getApplicationContext<Context>()
        val exportDir = File(context.filesDir, "exports").apply { mkdirs() }
        val videoFile = File(exportDir, "tiktok_fallback.mp4").apply {
            writeBytes(byteArrayOf(1, 2, 3, 4))
        }
        try {
            val project = VideoProject(
                id = "p_tt",
                title = "My Track",
                localAudioPath = "/audio/t.mp3",
                durationMs = 30_000L,
                status = ProjectStatus.EXPORTED,
                caption = "Listen to the chorus!",
                exportedVideoPath = videoFile.absolutePath
            )
            val result = PostReminderManager.shareVideo(
                context = context,
                project = project,
                preferTikTok = true
            )
            assertTrue(result is ShareLaunchResult.OpenedShareSheet)
            val sheet = result as ShareLaunchResult.OpenedShareSheet
            assertTrue(sheet.tiktokMissing)
            assertTrue(sheet.captionCopied)

            val clipboard = context.getSystemService(Context.CLIPBOARD_SERVICE) as ClipboardManager
            assertEquals("Listen to the chorus!", clipboard.primaryClip?.getItemAt(0)?.text?.toString())
        } finally {
            videoFile.delete()
        }
    }

    @Test
    fun dateTimeHelpersPreserveLocalCalendarDay() {
        val cal = Calendar.getInstance().apply {
            set(2027, Calendar.MARCH, 15, 0, 0, 0)
            set(Calendar.MILLISECOND, 0)
        }
        val utcDate = localCalendarToUtcDateMillis(cal)
        val combined = combineUtcDateAndLocalTime(utcDate, hourOfDay = 18, minute = 45)
        val out = Calendar.getInstance().apply { timeInMillis = combined }
        assertEquals(2027, out.get(Calendar.YEAR))
        assertEquals(Calendar.MARCH, out.get(Calendar.MONTH))
        assertEquals(15, out.get(Calendar.DAY_OF_MONTH))
        assertEquals(18, out.get(Calendar.HOUR_OF_DAY))
        assertEquals(45, out.get(Calendar.MINUTE))
    }
}
