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
    val waveformJson: String,
    val heardWordsJson: String = "[]"
)

@Dao
interface VideoProjectDao {
    @Query("SELECT * FROM video_projects ORDER BY updatedAt DESC")
    fun observeAll(): Flow<List<VideoProjectEntity>>

    @Query("SELECT * FROM video_projects WHERE id = :id LIMIT 1")
    suspend fun getById(id: String): VideoProjectEntity?

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun upsert(entity: VideoProjectEntity)

    @Query("UPDATE video_projects SET title = :title, updatedAt = :updatedAt WHERE id = :id")
    suspend fun rename(id: String, title: String, updatedAt: Long)

    @Query("DELETE FROM video_projects WHERE id = :id")
    suspend fun deleteById(id: String)

    @Query("DELETE FROM video_projects")
    suspend fun deleteAll()
}

@Database(entities = [VideoProjectEntity::class], version = 2, exportSchema = false)
abstract class LyricCutDatabase : RoomDatabase() {
    abstract fun projectDao(): VideoProjectDao

    companion object {
        @Volatile
        private var instance: LyricCutDatabase? = null

        private val MIGRATION_1_2 = object : Migration(1, 2) {
            override fun migrate(db: SupportSQLiteDatabase) {
                db.execSQL("ALTER TABLE video_projects ADD COLUMN heardWordsJson TEXT NOT NULL DEFAULT '[]'")
            }
        }

        fun getInstance(context: Context): LyricCutDatabase =
            instance ?: synchronized(this) {
                instance ?: Room.databaseBuilder(
                    context.applicationContext,
                    LyricCutDatabase::class.java,
                    "lyriccut.db"
                )
                    .addMigrations(MIGRATION_1_2)
                    .build()
                    .also { instance = it }
            }
    }
}

class ProjectRepository(private val dao: VideoProjectDao) {
    val projects: Flow<List<VideoProject>> = dao.observeAll().map { list ->
        list.map { it.toDomain() }
    }

    suspend fun getProject(id: String): VideoProject? = dao.getById(id)?.toDomain()

    suspend fun saveProject(project: VideoProject) {
        dao.upsert(project.toEntity())
    }

    suspend fun renameProject(id: String, newTitle: String) {
        dao.rename(id, newTitle.trim(), System.currentTimeMillis())
    }

    suspend fun deleteProject(id: String) {
        dao.deleteById(id)
    }

    private fun VideoProject.toEntity(): VideoProjectEntity = VideoProjectEntity(
        id = id,
        title = title,
        artist = artist,
        localAudioPath = localAudioPath,
        durationMs = durationMs,
        status = status.value,
        createdAt = createdAt,
        updatedAt = updatedAt,
        lyricsJson = encodeLyrics(lyrics),
        trimStartMs = trimStartMs,
        trimEndMs = trimEndMs,
        videoStyleId = videoStyle.id,
        exportedVideoUri = exportedVideoUri,
        waveformJson = encodeWaveform(waveform),
        heardWordsJson = encodeHeardWords(heardWords)
    )

    private fun VideoProjectEntity.toDomain(): VideoProject = VideoProject(
        id = id,
        title = title,
        artist = artist,
        localAudioPath = localAudioPath,
        durationMs = durationMs,
        status = ProjectStatus.fromValue(status),
        createdAt = createdAt,
        updatedAt = updatedAt,
        lyrics = decodeLyrics(lyricsJson),
        trimStartMs = trimStartMs,
        trimEndMs = trimEndMs,
        videoStyle = VideoStyle.fromId(videoStyleId),
        exportedVideoUri = exportedVideoUri,
        waveform = decodeWaveform(waveformJson),
        heardWords = decodeHeardWords(heardWordsJson)
    )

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
