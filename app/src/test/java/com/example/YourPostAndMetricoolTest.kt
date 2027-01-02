package com.example

import android.content.ClipboardManager
import android.content.Context
import android.content.Intent
import android.content.IntentFilter
import android.content.pm.ActivityInfo
import android.content.pm.PackageInfo
import android.database.sqlite.SQLiteDatabase
import android.net.Uri
import androidx.room.Room
import androidx.test.core.app.ApplicationProvider
import com.example.data.LyricCutDatabase
import com.example.data.ProjectRepository
import com.example.data.VideoProject
import com.example.data.combinePostText
import com.example.data.suggestedPostCaption
import com.example.media.ShareLaunchResult
import com.example.media.VideoShareHelper
import kotlinx.coroutines.runBlocking
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.Shadows.shadowOf
import org.robolectric.annotation.Config

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [36])
class YourPostAndMetricoolTest {

    @Test
    fun suggestedCaptionFormatsArtistAndTitle() {
        assertEquals("Artist Name — Song Title", suggestedPostCaption("Song Title", "Artist Name"))
        assertEquals("Song Title", suggestedPostCaption("Song Title", "   "))
        assertEquals("Artist Name", suggestedPostCaption("", "Artist Name"))
        assertEquals("", suggestedPostCaption("  ", "  "))
    }

    @Test
    fun combinePostTextJoinsCaptionAndOptionalDescription() {
        assertEquals("My caption\n\nExtra details", combinePostText(" My caption ", " Extra details "))
        assertEquals("Only caption", combinePostText("Only caption", "   "))
        assertEquals("Only description", combinePostText("", "Only description"))
        assertEquals("", combinePostText("", ""))
    }

    @Test
    fun sendToMetricoolFallsBackToShareSheetAndCopiesTextWhenMissing() {
        val context = ApplicationProvider.getApplicationContext<Context>()
        val shadowApp = shadowOf(context as android.app.Application)
        val project = VideoProject(
            id = "p1",
            title = "Midnight Drive",
            artist = "Nova",
            localAudioPath = "/audio/song.mp3",
            durationMs = 45_000L,
            caption = "Nova — Midnight Drive",
            description = "New lyric short"
        )
        val fakeUri = Uri.parse("content://${context.packageName}.fileprovider/saved_videos/out.mp4")

        val result = VideoShareHelper.sendToMetricool(context, project, overrideShareUri = fakeUri)

        assertTrue(result is ShareLaunchResult.OpenedShareSheet)
        val sheet = result as ShareLaunchResult.OpenedShareSheet
        assertTrue(sheet.textCopied)
        assertTrue(sheet.metricoolMissing)

        val clipboard = context.getSystemService(Context.CLIPBOARD_SERVICE) as ClipboardManager
        val copied = clipboard.primaryClip?.getItemAt(0)?.text?.toString()
        assertEquals("Nova — Midnight Drive\n\nNew lyric short", copied)

        val started = shadowApp.nextStartedActivity
        assertEquals(Intent.ACTION_CHOOSER, started.action)
        val inner = started.getParcelableExtra<Intent>(Intent.EXTRA_INTENT)!!
        assertEquals(Intent.ACTION_SEND, inner.action)
        assertEquals("video/mp4", inner.type)
        assertEquals(fakeUri, inner.getParcelableExtra<Uri>(Intent.EXTRA_STREAM))
        assertEquals("Nova — Midnight Drive\n\nNew lyric short", inner.getStringExtra(Intent.EXTRA_TEXT))
        assertTrue((inner.flags and Intent.FLAG_GRANT_READ_URI_PERMISSION) != 0)
    }

    @Test
    fun sendToMetricoolOpensMetricoolDirectlyWhenInstalled() {
        val context = ApplicationProvider.getApplicationContext<Context>()
        val shadowPm = shadowOf(context.packageManager)
        val shadowApp = shadowOf(context as android.app.Application)

        val pkgInfo = PackageInfo().apply { packageName = VideoShareHelper.METRICOOL_PACKAGE }
        shadowPm.installPackage(pkgInfo)
        val component = android.content.ComponentName(
            VideoShareHelper.METRICOOL_PACKAGE,
            "com.ionicframework.metricool185346.ShareActivity"
        )
        val activityInfo = ActivityInfo().apply {
            packageName = component.packageName
            name = component.className
        }
        shadowPm.addOrUpdateActivity(activityInfo)
        val filter = IntentFilter(Intent.ACTION_SEND).apply {
            addCategory(Intent.CATEGORY_DEFAULT)
            addDataType("video/mp4")
        }
        shadowPm.addIntentFilterForActivity(component, filter)

        val detected = VideoShareHelper.detectInstalledApps(context)
        assertTrue(detected.metricoolInstalled)
        assertTrue(detected.metricoolAcceptsVideoShare)
        assertFalse(detected.bufferInstalled)

        val project = VideoProject(
            id = "p2",
            title = "City Lights",
            artist = "Kai",
            localAudioPath = "/audio/city.mp3",
            durationMs = 30_000L,
            caption = "Kai — City Lights",
            description = "Out Friday"
        )
        val fakeUri = Uri.parse("content://${context.packageName}.fileprovider/saved_videos/city.mp4")

        val result = VideoShareHelper.sendToMetricool(context, project, overrideShareUri = fakeUri)
        assertEquals(ShareLaunchResult.OpenedMetricool(textCopied = true), result)

        val started = shadowApp.nextStartedActivity
        assertEquals(Intent.ACTION_SEND, started.action)
        assertEquals(VideoShareHelper.METRICOOL_PACKAGE, started.`package`)
        assertEquals("video/mp4", started.type)
        assertEquals(fakeUri, started.getParcelableExtra<Uri>(Intent.EXTRA_STREAM))
        assertEquals("Kai — City Lights\n\nOut Friday", started.getStringExtra(Intent.EXTRA_TEXT))
        assertTrue((started.flags and Intent.FLAG_GRANT_READ_URI_PERMISSION) != 0)
    }

    @Test
    fun migration6To7AddsDescriptionAndPreservesExistingCaption() = runBlocking {
        val context = ApplicationProvider.getApplicationContext<Context>()
        val dbName = "mig_6_7_${System.nanoTime()}.db"
        val dbFile = context.getDatabasePath(dbName)
        dbFile.parentFile?.mkdirs()

        val v6Db = SQLiteDatabase.openOrCreateDatabase(dbFile, null)
        v6Db.execSQL(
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
                `exportedVideoPath` TEXT,
                `caption` TEXT NOT NULL DEFAULT '',
                `reminderAtMs` INTEGER,
                `youtubeVideoId` TEXT,
                `youtubeUploadSessionUri` TEXT,
                `youtubeUploadStatus` TEXT,
                `youtubeUploadProgress` INTEGER NOT NULL DEFAULT 0,
                `youtubePublishAtMs` INTEGER,
                `youtubeTitle` TEXT NOT NULL DEFAULT '',
                `youtubeDescription` TEXT NOT NULL DEFAULT '',
                `youtubeMadeForKids` INTEGER,
                `youtubeErrorMessage` TEXT,
                `youtubeStatusDetail` TEXT,
                `waveformJson` TEXT NOT NULL,
                `heardWordsJson` TEXT NOT NULL DEFAULT '[]',
                `originalLyricsJson` TEXT NOT NULL DEFAULT '[]',
                `originalHeardWordsJson` TEXT NOT NULL DEFAULT '[]',
                PRIMARY KEY(`id`)
            )
            """.trimIndent()
        )
        v6Db.execSQL(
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
        v6Db.execSQL(
            """
            INSERT INTO video_projects (
                id, title, artist, localAudioPath, durationMs, status, createdAt, updatedAt,
                lyricsJson, trimStartMs, trimEndMs, videoStyleId, exportedVideoUri, exportedVideoPath,
                caption, waveformJson, heardWordsJson, originalLyricsJson, originalHeardWordsJson
            ) VALUES (
                'song_v6', 'Saved Hit', 'Artist X', '/audio/hit.mp3', 60000, 'exported', 100, 200,
                '[]', 0, 50000, 'plus_jakarta_sans', 'content://video/6', '/files/exports/hit.mp4',
                'Saved caption', '[]', '[]', '[]', '[]'
            )
            """.trimIndent()
        )
        v6Db.version = 6
        v6Db.close()

        val roomDb = Room.databaseBuilder(context, LyricCutDatabase::class.java, dbName)
            .addMigrations(LyricCutDatabase.MIGRATION_6_7)
            .allowMainThreadQueries()
            .build()

        try {
            val repo = ProjectRepository(roomDb.projectDao())
            val loaded = repo.getProject("song_v6")!!
            assertEquals("Saved Hit", loaded.title)
            assertEquals("Saved caption", loaded.caption)
            assertEquals("", loaded.description)

            repo.updatePostDetails("song_v6", "Updated caption", "Added description")
            val reloaded = repo.getProject("song_v6")!!
            assertEquals("Updated caption", reloaded.caption)
            assertEquals("Added description", reloaded.description)
        } finally {
            roomDb.close()
            dbFile.delete()
        }
    }
}
