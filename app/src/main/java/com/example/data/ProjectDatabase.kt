package com.example.data

import android.content.Context
import androidx.room.Dao
import androidx.room.Database
import androidx.room.Entity
import androidx.room.Insert
import androidx.room.OnConflictStrategy
import androidx.room.PrimaryKey
import androidx.room.Query
import androidx.room.Room
import androidx.room.RoomDatabase
import androidx.room.Transaction
import androidx.room.migration.Migration
import androidx.sqlite.db.SupportSQLiteDatabase
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.map
import org.json.JSONArray
import org.json.JSONObject

@Entity(tableName = "video_projects")
data class VideoProjectEntity(
    @PrimaryKey val id: String,
    val title: String,
    val artist: String,
    val localAudioPath: String,
    val durationMs: Long,
    val status: String,
    val createdAt: Long,
    val updatedAt: Long,
    val lyricsJson: String,
    val trimStartMs: Long,
    val trimEndMs: Long,
    val videoStyleId: String,
    val exportedVideoUri: String?,
    val exportedVideoPath: String? = null,
    val caption: String = "",
    val reminderAtMs: Long? = null,
    val youtubeVideoId: String? = null,
    val youtubeUploadSessionUri: String? = null,
    val youtubeUploadStatus: String? = null,
    val youtubeUploadProgress: Int = 0,
    val youtubePublishAtMs: Long? = null,
    val youtubeTitle: String = "",
    val youtubeDescription: String = "",
    val youtubeMadeForKids: Boolean? = null,
    val youtubeErrorMessage: String? = null,
    val youtubeStatusDetail: String? = null,
    val waveformJson: String,
    val heardWordsJson: String = "[]",
    val originalLyricsJson: String = "[]",
    val originalHeardWordsJson: String = "[]"
)

@Entity(tableName = "my_words")
data class MyWordEntryEntity(
    @PrimaryKey val id: String,
    val heardText: String,
    val correctText: String,
    val normalizedHeard: String,
    val createdAt: Long,
    val updatedAt: Long
)

@Dao
interface VideoProjectDao {
    @Query("SELECT * FROM video_projects ORDER BY updatedAt DESC")
    fun observeAll(): Flow<List<VideoProjectEntity>>

    @Query("SELECT * FROM video_projects WHERE id = :id LIMIT 1")
    suspend fun getById(id: String): VideoProjectEntity?

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun upsert(entity: VideoProjectEntity)

    @Transaction
    suspend fun upsertPreservingOriginals(entity: VideoProjectEntity) {
        val existing = getById(entity.id)
        val merged = if (existing == null) {
            val seedOriginalLyrics = if (hasJsonEntries(entity.originalLyricsJson)) {
                entity.originalLyricsJson
            } else {
                entity.lyricsJson
            }
            val seedOriginalHeardWords = if (hasJsonEntries(entity.originalHeardWordsJson)) {
                entity.originalHeardWordsJson
            } else {
                entity.heardWordsJson
            }
            val seedHeardWords = if (hasJsonEntries(entity.heardWordsJson)) {
                entity.heardWordsJson
            } else {
                seedOriginalHeardWords
            }
            entity.copy(
                heardWordsJson = seedHeardWords,
                originalLyricsJson = seedOriginalLyrics,
                originalHeardWordsJson = seedOriginalHeardWords
            )
        } else {
            val preservedOriginalLyrics = when {
                hasJsonEntries(existing.originalLyricsJson) -> existing.originalLyricsJson
                hasJsonEntries(existing.lyricsJson) -> existing.lyricsJson
                hasJsonEntries(entity.originalLyricsJson) -> entity.originalLyricsJson
                else -> entity.lyricsJson
            }
            val preservedOriginalHeardWords = when {
                hasJsonEntries(existing.originalHeardWordsJson) -> existing.originalHeardWordsJson
                hasJsonEntries(existing.heardWordsJson) -> existing.heardWordsJson
                hasJsonEntries(entity.originalHeardWordsJson) -> entity.originalHeardWordsJson
                else -> entity.heardWordsJson
            }
            val preservedHeardWords = when {
                hasJsonEntries(existing.heardWordsJson) -> existing.heardWordsJson
                hasJsonEntries(existing.originalHeardWordsJson) -> existing.originalHeardWordsJson
                hasJsonEntries(entity.originalHeardWordsJson) -> entity.originalHeardWordsJson
                else -> entity.heardWordsJson
            }
            entity.copy(
                heardWordsJson = preservedHeardWords,
                originalLyricsJson = preservedOriginalLyrics,
                originalHeardWordsJson = preservedOriginalHeardWords
            )
        }
        upsert(merged)
    }

    @Query("UPDATE video_projects SET title = :title, updatedAt = :updatedAt WHERE id = :id")
    suspend fun rename(id: String, title: String, updatedAt: Long)

    @Query("UPDATE video_projects SET caption = :caption, updatedAt = :updatedAt WHERE id = :id")
    suspend fun updateCaption(id: String, caption: String, updatedAt: Long)

    @Query("UPDATE video_projects SET reminderAtMs = :reminderAtMs, updatedAt = :updatedAt WHERE id = :id")
    suspend fun updateReminder(id: String, reminderAtMs: Long?, updatedAt: Long)

    @Query("SELECT * FROM video_projects WHERE reminderAtMs IS NOT NULL")
    suspend fun getAllWithReminders(): List<VideoProjectEntity>

    @Query(
        """
        UPDATE video_projects SET
            youtubeTitle = :title,
            youtubeDescription = :description,
            youtubeMadeForKids = :madeForKids,
            youtubePublishAtMs = :publishAtMs,
            youtubeUploadStatus = :status,
            youtubeUploadProgress = :progress,
            youtubeErrorMessage = :errorMessage,
            youtubeStatusDetail = :statusDetail,
            updatedAt = :updatedAt
        WHERE id = :id
        """
    )
    suspend fun updateYouTubeDraftAndStatus(
        id: String,
        title: String,
        description: String,
        madeForKids: Boolean?,
        publishAtMs: Long?,
        status: String?,
        progress: Int,
        errorMessage: String?,
        statusDetail: String?,
        updatedAt: Long
    )

    @Query(
        """
        UPDATE video_projects SET
            youtubeUploadSessionUri = :sessionUri,
            updatedAt = :updatedAt
        WHERE id = :id
        """
    )
    suspend fun updateYouTubeSessionUri(id: String, sessionUri: String?, updatedAt: Long)

    @Query(
        """
        UPDATE video_projects SET
            youtubeVideoId = :videoId,
            youtubeUploadSessionUri = :sessionUri,
            youtubeUploadStatus = :status,
            youtubeUploadProgress = :progress,
            youtubePublishAtMs = :publishAtMs,
            youtubeErrorMessage = :errorMessage,
            youtubeStatusDetail = :statusDetail,
            updatedAt = :updatedAt
        WHERE id = :id
        """
    )
    suspend fun updateYouTubeUploadOutcome(
        id: String,
        videoId: String?,
        sessionUri: String?,
        status: String?,
        progress: Int,
        publishAtMs: Long?,
        errorMessage: String?,
        statusDetail: String?,
        updatedAt: Long
    )

    @Query(
        """
        UPDATE video_projects SET
            youtubeUploadStatus = :status,
            youtubeUploadProgress = :progress,
            youtubeErrorMessage = :errorMessage,
            updatedAt = :updatedAt
        WHERE id = :id
        """
    )
    suspend fun updateYouTubeProgress(
        id: String,
        status: String,
        progress: Int,
        errorMessage: String?,
        updatedAt: Long
    )

    @Query("DELETE FROM video_projects WHERE id = :id")
    suspend fun deleteById(id: String)

    @Query("DELETE FROM video_projects")
    suspend fun deleteAll()
}

private fun hasJsonEntries(json: String?): Boolean {
    if (json.isNullOrBlank()) return false
    val trimmed = json.trim()
    return trimmed != "[]" && trimmed != "null"
}

@Dao
interface MyWordDao {
    @Query("SELECT * FROM my_words ORDER BY updatedAt DESC")
    fun observeAll(): Flow<List<MyWordEntryEntity>>

    @Query("SELECT * FROM my_words ORDER BY updatedAt DESC")
    suspend fun getAll(): List<MyWordEntryEntity>

    @Query("SELECT * FROM my_words WHERE normalizedHeard = :normalizedHeard LIMIT 1")
    suspend fun getByNormalizedHeard(normalizedHeard: String): MyWordEntryEntity?

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun upsert(entity: MyWordEntryEntity)

    @Query("DELETE FROM my_words WHERE id = :id")
    suspend fun deleteById(id: String)
}

@Database(
    entities = [VideoProjectEntity::class, MyWordEntryEntity::class],
    version = 6,
    exportSchema = false
)
abstract class LyricCutDatabase : RoomDatabase() {
    abstract fun projectDao(): VideoProjectDao
    abstract fun myWordDao(): MyWordDao

    companion object {
        @Volatile
        private var instance: LyricCutDatabase? = null

        val MIGRATION_1_2 = object : Migration(1, 2) {
            override fun migrate(db: SupportSQLiteDatabase) {
                db.execSQL("ALTER TABLE video_projects ADD COLUMN heardWordsJson TEXT NOT NULL DEFAULT '[]'")
            }
        }

        val MIGRATION_2_3 = object : Migration(2, 3) {
            override fun migrate(db: SupportSQLiteDatabase) {
                db.execSQL("ALTER TABLE video_projects ADD COLUMN originalLyricsJson TEXT NOT NULL DEFAULT '[]'")
                db.execSQL("ALTER TABLE video_projects ADD COLUMN originalHeardWordsJson TEXT NOT NULL DEFAULT '[]'")
                // Backfill original heard words from any already-stored heardWordsJson.
                db.execSQL(
                    "UPDATE video_projects SET originalHeardWordsJson = heardWordsJson " +
                        "WHERE heardWordsJson IS NOT NULL AND TRIM(heardWordsJson) != '' AND TRIM(heardWordsJson) != '[]'"
                )
                // Always start tracking original lines from the song's current saved lines.
                db.execSQL(
                    "UPDATE video_projects SET originalLyricsJson = lyricsJson " +
                        "WHERE lyricsJson IS NOT NULL AND TRIM(lyricsJson) != '' AND TRIM(lyricsJson) != '[]'"
                )
            }
        }

        val MIGRATION_3_4 = object : Migration(3, 4) {
            override fun migrate(db: SupportSQLiteDatabase) {
                db.execSQL(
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
            }
        }

        val MIGRATION_4_5 = object : Migration(4, 5) {
            override fun migrate(db: SupportSQLiteDatabase) {
                db.execSQL("ALTER TABLE video_projects ADD COLUMN exportedVideoPath TEXT")
                db.execSQL("ALTER TABLE video_projects ADD COLUMN caption TEXT NOT NULL DEFAULT ''")
                db.execSQL("ALTER TABLE video_projects ADD COLUMN reminderAtMs INTEGER")
            }
        }

        val MIGRATION_5_6 = object : Migration(5, 6) {
            override fun migrate(db: SupportSQLiteDatabase) {
                db.execSQL("ALTER TABLE video_projects ADD COLUMN youtubeVideoId TEXT")
                db.execSQL("ALTER TABLE video_projects ADD COLUMN youtubeUploadSessionUri TEXT")
                db.execSQL("ALTER TABLE video_projects ADD COLUMN youtubeUploadStatus TEXT")
                db.execSQL("ALTER TABLE video_projects ADD COLUMN youtubeUploadProgress INTEGER NOT NULL DEFAULT 0")
                db.execSQL("ALTER TABLE video_projects ADD COLUMN youtubePublishAtMs INTEGER")
                db.execSQL("ALTER TABLE video_projects ADD COLUMN youtubeTitle TEXT NOT NULL DEFAULT ''")
                db.execSQL("ALTER TABLE video_projects ADD COLUMN youtubeDescription TEXT NOT NULL DEFAULT ''")
                db.execSQL("ALTER TABLE video_projects ADD COLUMN youtubeMadeForKids INTEGER")
                db.execSQL("ALTER TABLE video_projects ADD COLUMN youtubeErrorMessage TEXT")
                db.execSQL("ALTER TABLE video_projects ADD COLUMN youtubeStatusDetail TEXT")
            }
        }

        fun getInstance(context: Context): LyricCutDatabase =
            instance ?: synchronized(this) {
                instance ?: Room.databaseBuilder(
                    context.applicationContext,
                    LyricCutDatabase::class.java,
                    "lyriccut.db"
                )
                    .addMigrations(MIGRATION_1_2, MIGRATION_2_3, MIGRATION_3_4, MIGRATION_4_5, MIGRATION_5_6)
                    .build()
                    .also { instance = it }
            }
    }
}

class MyWordsRepository(private val dao: MyWordDao) {
    val entries: Flow<List<MyWordEntry>> = dao.observeAll().map { list ->
        list.map { it.toDomain() }
    }

    suspend fun getAllEntries(): List<MyWordEntry> = dao.getAll().map { it.toDomain() }

    suspend fun saveEntry(
        heardText: String,
        correctText: String,
        existingId: String? = null
    ): Boolean {
        val cleanHeard = heardText.trim()
        val cleanCorrect = correctText.trim()
        val normalized = MyWordsMatcher.normalizePhrase(cleanHeard)
        if (cleanHeard.isEmpty() || cleanCorrect.isEmpty() || normalized.isEmpty()) return false
        val now = System.currentTimeMillis()

        val idToUse = existingId
            ?: dao.getByNormalizedHeard(normalized)?.id
            ?: java.util.UUID.randomUUID().toString()
        val created = dao.getByNormalizedHeard(normalized)?.createdAt ?: now

        dao.upsert(
            MyWordEntryEntity(
                id = idToUse,
                heardText = cleanHeard,
                correctText = cleanCorrect,
                normalizedHeard = normalized,
                createdAt = created,
                updatedAt = now
            )
        )
        return true
    }

    suspend fun deleteEntry(id: String) {
        dao.deleteById(id)
    }

    private fun MyWordEntryEntity.toDomain(): MyWordEntry = MyWordEntry(
        id = id,
        heardText = heardText,
        correctText = correctText,
        createdAt = createdAt,
        updatedAt = updatedAt
    )
}

class ProjectRepository(private val dao: VideoProjectDao) {
    val projects: Flow<List<VideoProject>> = dao.observeAll().map { list ->
        list.map { it.toDomain() }
    }

    suspend fun getProject(id: String): VideoProject? = dao.getById(id)?.toDomain()

    suspend fun saveProject(project: VideoProject) {
        dao.upsertPreservingOriginals(project.toEntity())
    }

    suspend fun renameProject(id: String, newTitle: String) {
        dao.rename(id, newTitle.trim(), System.currentTimeMillis())
    }

    suspend fun updateCaption(id: String, caption: String) {
        dao.updateCaption(id, caption, System.currentTimeMillis())
    }

    suspend fun updateReminder(id: String, reminderAtMs: Long?) {
        dao.updateReminder(id, reminderAtMs, System.currentTimeMillis())
    }

    suspend fun getProjectsWithReminders(): List<VideoProject> =
        dao.getAllWithReminders().map { it.toDomain() }

    suspend fun updateYouTubeDraftAndStatus(
        id: String,
        title: String,
        description: String,
        madeForKids: Boolean?,
        publishAtMs: Long?,
        status: YouTubeUploadStatus?,
        progress: Int,
        errorMessage: String?,
        statusDetail: String?
    ) {
        dao.updateYouTubeDraftAndStatus(
            id = id,
            title = title,
            description = description,
            madeForKids = madeForKids,
            publishAtMs = publishAtMs,
            status = status?.value,
            progress = progress,
            errorMessage = errorMessage,
            statusDetail = statusDetail,
            updatedAt = System.currentTimeMillis()
        )
    }

    suspend fun updateYouTubeSessionUri(id: String, sessionUri: String?) {
        dao.updateYouTubeSessionUri(id, sessionUri, System.currentTimeMillis())
    }

    suspend fun updateYouTubeProgress(
        id: String,
        status: YouTubeUploadStatus,
        progress: Int,
        errorMessage: String? = null
    ) {
        dao.updateYouTubeProgress(id, status.value, progress, errorMessage, System.currentTimeMillis())
    }

    suspend fun updateYouTubeUploadOutcome(
        id: String,
        videoId: String?,
        sessionUri: String?,
        status: YouTubeUploadStatus?,
        progress: Int,
        publishAtMs: Long?,
        errorMessage: String?,
        statusDetail: String?
    ) {
        dao.updateYouTubeUploadOutcome(
            id = id,
            videoId = videoId,
            sessionUri = sessionUri,
            status = status?.value,
            progress = progress,
            publishAtMs = publishAtMs,
            errorMessage = errorMessage,
            statusDetail = statusDetail,
            updatedAt = System.currentTimeMillis()
        )
    }

    suspend fun deleteProject(id: String) {
        dao.deleteById(id)
    }

    private fun VideoProject.toEntity(): VideoProjectEntity {
        val encodedLyrics = encodeLyrics(lyrics)
        val encodedOriginalLyrics = if (originalLyrics.isNotEmpty()) {
            encodeLyrics(originalLyrics)
        } else {
            encodedLyrics
        }
        val encodedHeard = encodeHeardWords(heardWords)
        val encodedOriginalHeard = if (originalHeardWords.isNotEmpty()) {
            encodeHeardWords(originalHeardWords)
        } else {
            encodedHeard
        }
        return VideoProjectEntity(
            id = id,
            title = title,
            artist = artist,
            localAudioPath = localAudioPath,
            durationMs = durationMs,
            status = status.value,
            createdAt = createdAt,
            updatedAt = updatedAt,
            lyricsJson = encodedLyrics,
            trimStartMs = trimStartMs,
            trimEndMs = trimEndMs,
            videoStyleId = videoStyle.id,
            exportedVideoUri = exportedVideoUri,
            exportedVideoPath = exportedVideoPath,
            caption = caption,
            reminderAtMs = reminderAtMs,
            youtubeVideoId = youtubeVideoId,
            youtubeUploadSessionUri = youtubeUploadSessionUri,
            youtubeUploadStatus = youtubeUploadStatus?.value,
            youtubeUploadProgress = youtubeUploadProgress,
            youtubePublishAtMs = youtubePublishAtMs,
            youtubeTitle = youtubeTitle,
            youtubeDescription = youtubeDescription,
            youtubeMadeForKids = youtubeMadeForKids,
            youtubeErrorMessage = youtubeErrorMessage,
            youtubeStatusDetail = youtubeStatusDetail,
            waveformJson = encodeWaveform(waveform),
            heardWordsJson = if (hasJsonEntries(encodedHeard)) encodedHeard else encodedOriginalHeard,
            originalLyricsJson = encodedOriginalLyrics,
            originalHeardWordsJson = encodedOriginalHeard
        )
    }

    private fun VideoProjectEntity.toDomain(): VideoProject {
        val decodedLyrics = decodeLyrics(lyricsJson)
        val decodedOriginalLyrics = decodeLyrics(originalLyricsJson).ifEmpty { decodedLyrics }
        val decodedHeardWords = decodeHeardWords(heardWordsJson)
        val decodedOriginalHeardWords = decodeHeardWords(originalHeardWordsJson).ifEmpty { decodedHeardWords }
        return VideoProject(
            id = id,
            title = title,
            artist = artist,
            localAudioPath = localAudioPath,
            durationMs = durationMs,
            status = ProjectStatus.fromValue(status),
            createdAt = createdAt,
            updatedAt = updatedAt,
            lyrics = decodedLyrics,
            originalLyrics = decodedOriginalLyrics,
            trimStartMs = trimStartMs,
            trimEndMs = trimEndMs,
            videoStyle = VideoStyle.fromId(videoStyleId),
            exportedVideoUri = exportedVideoUri,
            exportedVideoPath = exportedVideoPath,
            caption = caption,
            reminderAtMs = reminderAtMs,
            youtubeVideoId = youtubeVideoId,
            youtubeUploadSessionUri = youtubeUploadSessionUri,
            youtubeUploadStatus = YouTubeUploadStatus.fromValue(youtubeUploadStatus),
            youtubeUploadProgress = youtubeUploadProgress,
            youtubePublishAtMs = youtubePublishAtMs,
            youtubeTitle = youtubeTitle,
            youtubeDescription = youtubeDescription,
            youtubeMadeForKids = youtubeMadeForKids,
            youtubeErrorMessage = youtubeErrorMessage,
            youtubeStatusDetail = youtubeStatusDetail,
            waveform = decodeWaveform(waveformJson),
            heardWords = decodedOriginalHeardWords,
            originalHeardWords = decodedOriginalHeardWords
        )
    }

    private fun encodeLyrics(lines: List<LyricLine>): String {
        val arr = JSONArray()
        lines.forEach { line ->
            val obj = JSONObject()
                .put("id", line.id)
                .put("startMs", line.startMs)
                .put("endMs", line.endMs)
                .put("originalText", line.originalText)
                .put("englishText", line.englishText)
                .put("needsCheck", line.needsCheck)
                .put("translatedFromOriginal", line.translatedFromOriginal)
            arr.put(obj)
        }
        return arr.toString()
    }

    private fun decodeLyrics(json: String): List<LyricLine> = runCatching {
        val arr = JSONArray(json)
        buildList {
            for (i in 0 until arr.length()) {
                val obj = arr.getJSONObject(i)
                val original = obj.optString("originalText")
                val english = obj.optString("englishText")
                val savedSource = obj.optString("translatedFromOriginal")
                add(
                    LyricLine(
                        id = obj.optString("id"),
                        startMs = obj.optLong("startMs", 0L),
                        endMs = obj.optLong("endMs", 4_000L),
                        originalText = original,
                        englishText = english,
                        needsCheck = obj.optBoolean("needsCheck", false),
                        translatedFromOriginal = savedSource.ifBlank {
                            if (english.isNotBlank()) original else ""
                        }
                    )
                )
            }
        }
    }.getOrDefault(emptyList())

    private fun encodeWaveform(waveform: List<Float>): String {
        val arr = JSONArray()
        waveform.forEach { arr.put(it.toDouble()) }
        return arr.toString()
    }

    private fun decodeWaveform(json: String): List<Float> = runCatching {
        val arr = JSONArray(json)
        List(arr.length()) { i -> arr.optDouble(i, 0.25).toFloat() }
    }.getOrDefault(emptyList())

    private fun encodeHeardWords(words: List<HeardWord>): String {
        if (words.isEmpty()) return "[]"
        val arr = JSONArray()
        words.forEach { word ->
            arr.put(
                JSONObject()
                    .put("t", word.text)
                    .put("s", word.startMs)
                    .put("e", word.endMs)
            )
        }
        return arr.toString()
    }

    private fun decodeHeardWords(json: String): List<HeardWord> = runCatching {
        val arr = JSONArray(json)
        buildList {
            for (i in 0 until arr.length()) {
                val obj = arr.optJSONObject(i) ?: continue
                val text = obj.optString("t").trim()
                if (text.isNotEmpty()) {
                    add(
                        HeardWord(
                            text = text,
                            startMs = obj.optLong("s", 0L),
                            endMs = obj.optLong("e", 0L)
                        )
                    )
                }
            }
        }
    }.getOrDefault(emptyList())
}
