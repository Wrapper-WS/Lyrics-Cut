package com.example.data

import android.util.Log
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.delay
import kotlinx.coroutines.withContext
import okhttp3.MediaType.Companion.toMediaType
import okhttp3.OkHttpClient
import okhttp3.Request
import okhttp3.RequestBody.Companion.asRequestBody
import okhttp3.RequestBody.Companion.toRequestBody
import org.json.JSONArray
import org.json.JSONObject
import java.io.File
import java.io.IOException
import java.net.ConnectException
import java.net.SocketTimeoutException
import java.net.URLEncoder
import java.net.UnknownHostException
import java.util.concurrent.TimeUnit
import kotlin.math.abs
import kotlin.math.max
import kotlin.math.roundToInt

data class OnlineLyricsMatch(
    val syncedLrc: String?,
    val wordsOnly: String?,
    val durationSec: Double?,
    val isDurationMatch: Boolean
)

sealed interface AiLyricsResult {
    data class Success(
        val lines: List<LyricLine>,
        val heardWords: List<HeardWord> = emptyList()
    ) : AiLyricsResult
    data class Failure(
        val title: String,
        val message: String,
        val isAuthError: Boolean = false
    ) : AiLyricsResult
}

sealed interface RegroupOutcome {
    data class Success(
        val lines: List<LyricLine>,
        val heardWords: List<HeardWord>,
        val usedFallback: Boolean
    ) : RegroupOutcome
    data class Failure(
        val title: String,
        val message: String,
        val isAuthError: Boolean = false
    ) : RegroupOutcome
}

sealed interface TranslationOutcome {
    data class Success(val translationsById: Map<String, String>) : TranslationOutcome
    data class Failure(
        val title: String,
        val message: String,
        val isAuthError: Boolean = false
    ) : TranslationOutcome
}

class LyricsService {
    private val httpClient = OkHttpClient.Builder()
        .connectTimeout(20, TimeUnit.SECONDS)
        .readTimeout(180, TimeUnit.SECONDS)
        .writeTimeout(180, TimeUnit.SECONDS)
        .build()

    @Volatile
    private var cachedFlashModel: Pair<Int, String>? = null

    /**
     * Queries LRCLIB (https://lrclib.net):
     * 1. Tries GET /api/get with track_name, artist_name, and duration (seconds).
     * 2. Falls back to GET /api/search.
     * Prefers syncedLyrics whose duration is within ±3 seconds of the MP3.
     * If only a different-length version has syncedLyrics, returns its words only.
     * Never invents lyrics.
     */
    suspend fun searchOnlineLyrics(
        title: String,
        artist: String,
        durationMs: Long
    ): OnlineLyricsMatch? = withContext(Dispatchers.IO) {
        val cleanTitle = title.trim()
        val cleanArtist = artist.trim()
        if (cleanTitle.isEmpty()) return@withContext null

        val targetSec = durationMs / 1000.0
        var fallbackCandidate: OnlineLyricsMatch? = null

        if (cleanArtist.isNotEmpty()) {
            val durationParam = if (durationMs > 0L) "&duration=${targetSec.roundToInt()}" else ""
            val getUrl = "https://lrclib.net/api/get" +
                "?track_name=${encode(cleanTitle)}" +
                "&artist_name=${encode(cleanArtist)}" +
                durationParam

            fetchSingleLrcRecord(getUrl)?.let { record ->
                val match = evaluateCandidate(record, targetSec)
                if (match != null) {
                    if (match.isDurationMatch) return@withContext match
                    fallbackCandidate = match
                }
            }
        }

        val searchUrls = buildList {
            if (cleanArtist.isNotEmpty()) {
                add(
                    "https://lrclib.net/api/search" +
                        "?track_name=${encode(cleanTitle)}" +
                        "&artist_name=${encode(cleanArtist)}"
                )
            }
            val query = listOf(cleanTitle, cleanArtist).filter { it.isNotEmpty() }.joinToString(" ")
            add("https://lrclib.net/api/search?q=${encode(query)}")
        }

        var bestSyncedClose: Pair<Double, OnlineLyricsMatch>? = null
        var bestSyncedOther: Pair<Double, OnlineLyricsMatch>? = null
        var bestPlain: Pair<Double, OnlineLyricsMatch>? = null

        for (searchUrl in searchUrls) {
            val records = fetchSearchLrcRecords(searchUrl)
            for (record in records) {
                val match = evaluateCandidate(record, targetSec) ?: continue
                val diff = if (record.durationSec != null && targetSec > 0.0) {
                    abs(record.durationSec - targetSec)
                } else {
                    Double.MAX_VALUE
                }

                when {
                    match.isDurationMatch && match.syncedLrc != null -> {
                        if (bestSyncedClose == null || diff < bestSyncedClose.first) {
                            bestSyncedClose = diff to match
                        }
                    }
                    record.syncedLyrics != null -> {
                        if (bestSyncedOther == null || diff < bestSyncedOther.first) {
                            bestSyncedOther = diff to match
                        }
                    }
                    match.wordsOnly != null -> {
                        if (bestPlain == null || diff < bestPlain.first) {
                            bestPlain = diff to match
                        }
                    }
                }
            }
            if (bestSyncedClose != null) {
                return@withContext bestSyncedClose.second
            }
        }

        bestSyncedClose?.second
            ?: bestSyncedOther?.second
            ?: fallbackCandidate
            ?: bestPlain?.second
    }

    /**
     * Uploads audio using the Gemini Files API, transcribes via the Interactions API
     * (ModelConfig.TRANSCRIBE_MODEL) with verbatim word-level timestamps and automatic
     * language detection, then either aligns LRCLIB plain words or groups heard words
     * into short lines using pauses and punctuation.
     */
    suspend fun transcribeAndBuildLines(
        apiKey: String,
        audioFile: File,
        durationMs: Long,
        referenceWordsOnly: String?,
        helpfulNames: List<String> = emptyList(),
        onStatus: (String) -> Unit
    ): AiLyricsResult = withContext(Dispatchers.IO) {
        if (durationMs > ModelConfig.MAX_AUDIO_DURATION_MS) {
            return@withContext AiLyricsResult.Failure(
                title = "This song is too long",
                message = "LyricCut works with audio up to 30 minutes long."
            )
        }
        if (!audioFile.exists() || audioFile.length() == 0L) {
            return@withContext AiLyricsResult.Failure(
                title = "Could not open song",
                message = "Please choose the song file again."
            )
        }

        val cleanKey = apiKey.trim()
        val mimeType = audioMimeType(audioFile)
        var uploadedFileName: String? = null

        try {
            // 1. Upload audio using Gemini Files API resumable upload
            onStatus("Uploading your song")
            val uploaded = uploadAudioFile(cleanKey, audioFile, mimeType)
            if (uploaded is UploadOutcome.Failure) {
                return@withContext uploaded.error
            }
            val fileInfo = (uploaded as UploadOutcome.Success)
            uploadedFileName = fileInfo.name

            // Wait briefly if Files API marks the file as PROCESSING
            val activeReady = waitUntilFileActive(cleanKey, fileInfo.name, fileInfo.state)
            if (activeReady != null) {
                return@withContext activeReady
            }

            // 2. Call Interactions API with gemini-3.5-transcribe & verbatim word timestamps
            onStatus("Listening for the words")
            val heardOutcome = callInteractionsTranscribe(
                apiKey = cleanKey,
                fileUri = fileInfo.uri,
                mimeType = fileInfo.mimeType
            )
            if (heardOutcome is TranscribeOutcome.Failure) {
                return@withContext heardOutcome.error
            }

            val heardWords = (heardOutcome as TranscribeOutcome.Success).words
            if (heardWords.isEmpty()) {
                return@withContext AiLyricsResult.Failure(
                    title = "No words found",
                    message = "We could not hear any lyrics in this song. Tap Try again or paste the words yourself."
                )
            }

            // 3. Align LRCLIB plain words OR ask Gemini Flash to group pure AI-heard words into lyric lines
            val lines = if (!referenceWordsOnly.isNullOrBlank()) {
                onStatus("Matching your words to the music")
                LyricAlignment.alignWordsToLines(
                    rawWordsText = referenceWordsOnly,
                    heardWords = heardWords,
                    durationMs = durationMs
                )
            } else {
                onStatus("Grouping words into lyric lines")
                val grouped = groupHeardWordsWithFlash(
                    apiKey = cleanKey,
                    fileUri = fileInfo.uri,
                    mimeType = fileInfo.mimeType,
                    heardWords = heardWords,
                    title = "",
                    artist = "",
                    helpfulNames = helpfulNames
                )
                when (grouped) {
                    is FlashGroupingOutcome.Grouped -> grouped.lines
                    is FlashGroupingOutcome.InvalidOrUnavailable -> {
                        Log.w(TAG, "Falling back to pause grouping after transcription: ${grouped.reason}")
                        LyricAlignment.groupHeardWordsIntoLines(heardWords)
                    }
                    is FlashGroupingOutcome.AuthError -> {
                        Log.w(TAG, "Auth error during Flash grouping; falling back to pause grouping")
                        LyricAlignment.groupHeardWordsIntoLines(heardWords)
                    }
                }
            }

            if (lines.isEmpty()) {
                AiLyricsResult.Failure(
                    title = "No words found",
                    message = "We could not hear any lyrics in this song. Tap Try again or paste the words yourself."
                )
            } else {
                AiLyricsResult.Success(lines = lines, heardWords = heardWords)
            }
        } catch (ex: IOException) {
            Log.e(TAG, "Network error during transcription", ex)
            AiLyricsResult.Failure(
                title = "No internet connection",
                message = "Check your connection and tap Try again."
            )
        } catch (ex: Exception) {
            Log.e(TAG, "Transcription failed", ex)
            AiLyricsResult.Failure(
                title = "Could not get the lyrics",
                message = "Something went wrong. Tap Try again."
            )
        } finally {
            if (!uploadedFileName.isNullOrBlank()) {
                deleteUploadedFileSilently(cleanKey, uploadedFileName)
            }
        }
    }

    /**
     * Regroups an existing song's words into lyric-sheet lines using the latest stable Gemini Flash model.
     * Uses exact saved heardWords when available, or estimates word timestamps from existing lines.
     * Uploads audio when present, retries once if range validation fails, and falls back to pause grouping.
     */
    suspend fun regroupExistingLines(
        apiKey: String,
        audioFile: File?,
        title: String,
        artist: String,
        existingWords: List<HeardWord>,
        existingLines: List<LyricLine>,
        helpfulNames: List<String> = emptyList(),
        onStatus: (String) -> Unit
    ): RegroupOutcome = withContext(Dispatchers.IO) {
        val cleanKey = apiKey.trim()
        if (cleanKey.isEmpty()) {
            return@withContext RegroupOutcome.Failure(
                title = "Google AI key needed",
                message = "Add your Google AI key in Settings to regroup lines with AI.",
                isAuthError = true
            )
        }

        val words = existingWords.ifEmpty {
            LyricAlignment.buildEstimatedWordsFromLines(existingLines)
        }
        if (words.size <= 1) {
            return@withContext RegroupOutcome.Success(
                lines = existingLines,
                heardWords = words,
                usedFallback = false
            )
        }

        var uploadedFileName: String? = null
        var fileUri: String? = null
        var mimeType: String? = null

        try {
            if (audioFile != null && audioFile.exists() && audioFile.length() > 0L) {
                onStatus("Uploading your song")
                val detectedMime = audioMimeType(audioFile)
                val uploaded = uploadAudioFile(cleanKey, audioFile, detectedMime)
                if (uploaded is UploadOutcome.Failure) {
                    if (uploaded.error.isAuthError) {
                        return@withContext RegroupOutcome.Failure(
                            title = uploaded.error.title,
                            message = uploaded.error.message,
                            isAuthError = true
                        )
                    }
                    return@withContext RegroupOutcome.Failure(
                        title = uploaded.error.title,
                        message = uploaded.error.message
                    )
                }
                val fileInfo = uploaded as UploadOutcome.Success
                uploadedFileName = fileInfo.name
                val activeError = waitUntilFileActive(cleanKey, fileInfo.name, fileInfo.state)
                if (activeError != null) {
                    return@withContext RegroupOutcome.Failure(
                        title = activeError.title,
                        message = activeError.message,
                        isAuthError = activeError.isAuthError
                    )
                }
                fileUri = fileInfo.uri
                mimeType = fileInfo.mimeType
            }

            onStatus("Grouping words into lyric lines")
            when (
                val grouped = groupHeardWordsWithFlash(
                    apiKey = cleanKey,
                    fileUri = fileUri,
                    mimeType = mimeType,
                    heardWords = words,
                    title = title,
                    artist = artist,
                    helpfulNames = helpfulNames
                )
            ) {
                is FlashGroupingOutcome.Grouped -> RegroupOutcome.Success(
                    lines = grouped.lines,
                    heardWords = words,
                    usedFallback = false
                )
                is FlashGroupingOutcome.AuthError -> RegroupOutcome.Failure(
                    title = grouped.error.title,
                    message = grouped.error.message,
                    isAuthError = true
                )
                is FlashGroupingOutcome.InvalidOrUnavailable -> {
                    Log.w(TAG, "Regroup falling back to pause grouping: ${grouped.reason}")
                    RegroupOutcome.Success(
                        lines = LyricAlignment.groupHeardWordsIntoLines(words),
                        heardWords = words,
                        usedFallback = true
                    )
                }
            }
        } catch (ex: UnknownHostException) {
            RegroupOutcome.Failure("No internet connection", "Check your connection and tap Try again.")
        } catch (ex: ConnectException) {
            RegroupOutcome.Failure("No internet connection", "Check your connection and tap Try again.")
        } catch (ex: SocketTimeoutException) {
            RegroupOutcome.Failure("No internet connection", "That took too long. Check your connection and tap Try again.")
        } catch (ex: Exception) {
            Log.e(TAG, "Regroup failed", ex)
            RegroupOutcome.Failure("Could not regroup right now", "Tap Try again in a moment.")
        } finally {
            if (!uploadedFileName.isNullOrBlank()) {
                deleteUploadedFileSilently(cleanKey, uploadedFileName)
            }
        }
    }

    private sealed interface FlashGroupingOutcome {
        data class Grouped(val lines: List<LyricLine>) : FlashGroupingOutcome
        data class AuthError(val error: AiLyricsResult.Failure) : FlashGroupingOutcome
        data class InvalidOrUnavailable(val reason: String) : FlashGroupingOutcome
    }

    /**
     * Calls the latest stable Gemini Flash model with audio (when available) + numbered word list
     * and timestamps. Asks for structured firstWord/lastWord ranges only, checks every word is
     * used exactly once in order, retries once on failure, and otherwise reports fallback.
     */
    private fun groupHeardWordsWithFlash(
        apiKey: String,
        fileUri: String?,
        mimeType: String?,
        heardWords: List<HeardWord>,
        title: String,
        artist: String,
        helpfulNames: List<String> = emptyList()
    ): FlashGroupingOutcome {
        val discovered = resolveLatestStableFlashModel(apiKey)
        if (discovered is ModelDiscoveryOutcome.AuthFailure) {
            return FlashGroupingOutcome.AuthError(discovered.error)
        }

        val candidateModels = buildList {
            if (discovered is ModelDiscoveryOutcome.Found) add(discovered.modelId)
            add(ModelConfig.TRANSLATE_MODEL)
            add(ModelConfig.TRANSLATE_FALLBACK_MODEL)
        }.distinct()

        val numberedWords = buildString {
            heardWords.forEachIndexed { idx, w ->
                val startSec = formatSecondsOneDecimal(w.startMs)
                val endSec = formatSecondsOneDecimal(w.endMs)
                append(idx + 1)
                append(" [")
                append(startSec)
                append("s-")
                append(endSec)
                append("s] ")
                appendLine(w.text.trim())
            }
        }

        val songContext = if (title.isNotBlank()) {
            "Song: \"$title\"${if (artist.isNotBlank()) " by $artist" else ""}\n"
        } else ""

        fun buildPrompt(retryReason: String?): String = buildString {
            append(songContext)
            if (retryReason != null) {
                appendLine("Your previous answer failed validation: $retryReason")
                appendLine("Fix the word numbering so every word from 1 to ${heardWords.size} is covered strictly once and in order.")
                appendLine()
            }
            if (!fileUri.isNullOrBlank()) {
                appendLine("Listen to the attached song audio and read the numbered list of heard words with their timestamps below.")
            } else {
                appendLine("Read the numbered list of heard words with their timestamps below.")
            }
            appendLine("Group these words into lyric lines the way a clean lyric sheet would: one complete phrase or sung sentence per line, guided by meaning, rhyme, breaths, and pauses.")
            appendLine("Aim for 4 to 10 words per line.")
            appendLine("Do not leave a single word alone on its own line unless there is a clear long pause around it; otherwise join it to its neighbor.")
            appendLine("CRITICAL: Do NOT add, remove, change, or reorder words.")
            appendLine("Return ONLY the 1-based inclusive firstWord and lastWord number of each line inside \"lines\".")
            appendLine("The first line must start at firstWord=1, each next line must start at previous lastWord+1, and the final line must end at lastWord=${heardWords.size}.")
            val cleanNames = helpfulNames.map { it.trim() }.filter { it.isNotEmpty() }.distinct().take(60)
            if (cleanNames.isNotEmpty()) {
                appendLine()
                appendLine("Helpful names and spellings (use ONLY to recognize phrases and group lines better; do NOT change, add, remove, or reorder any heard words):")
                cleanNames.forEach { appendLine("- $it") }
            }
            appendLine()
            appendLine("Numbered heard words (1 to ${heardWords.size}):")
            append(numberedWords)
        }

        val schema = JSONObject()
            .put("type", "OBJECT")
            .put(
                "properties",
                JSONObject().put(
                    "lines",
                    JSONObject()
                        .put("type", "ARRAY")
                        .put(
                            "items",
                            JSONObject()
                                .put("type", "OBJECT")
                                .put(
                                    "properties",
                                    JSONObject()
                                        .put("firstWord", JSONObject().put("type", "INTEGER"))
                                        .put("lastWord", JSONObject().put("type", "INTEGER"))
                                )
                                .put("required", JSONArray().put("firstWord").put("lastWord"))
                        )
                )
            )
            .put("required", JSONArray().put("lines"))

        var lastFailureReason = "No grouping response"

        // Up to 2 attempts: initial + 1 retry if the word-range check fails
        for (attempt in 0..1) {
            val promptText = buildPrompt(if (attempt == 0) null else lastFailureReason)
            var gotResponseToValidate = false

            for (model in candidateModels) {
                val parts = JSONArray().apply {
                    if (!fileUri.isNullOrBlank() && !mimeType.isNullOrBlank()) {
                        put(
                            JSONObject().put(
                                "fileData",
                                JSONObject()
                                    .put("mimeType", mimeType)
                                    .put("fileUri", fileUri)
                            )
                        )
                    }
                    put(JSONObject().put("text", promptText))
                }

                val bodyObj = JSONObject()
                    .put("contents", JSONArray().put(JSONObject().put("parts", parts)))
                    .put(
                        "generationConfig",
                        JSONObject()
                            .put("responseMimeType", "application/json")
                            .put("responseSchema", schema)
                            .put("maxOutputTokens", 8192)
                    )

                val req = Request.Builder()
                    .url("${ModelConfig.GEMINI_BASE_URL}/v1beta/models/$model:generateContent")
                    .header("x-goog-api-key", apiKey)
                    .post(bodyObj.toString().toRequestBody(JSON_MEDIA_TYPE))
                    .build()

                val callOutcome = try {
                    httpClient.newCall(req).execute().use { resp ->
                        val raw = resp.body?.string().orEmpty()
                        if (!resp.isSuccessful) {
                            val mapped = mapHttpError(resp.code, "Group $model")
                            if (mapped.isAuthError) {
                                cachedFlashModel = null
                                return FlashGroupingOutcome.AuthError(mapped)
                            }
                            lastFailureReason = "HTTP ${resp.code} from $model"
                            return@use null
                        }
                        gotResponseToValidate = true
                        val parsedRanges = parseWordRangesResponse(raw)
                        if (parsedRanges == null) {
                            lastFailureReason = "Could not read structured line ranges."
                            return@use WordRangeValidation.Invalid(lastFailureReason)
                        }
                        LyricAlignment.validateAndBuildLinesFromRanges(heardWords, parsedRanges)
                    }
                } catch (ex: Exception) {
                    Log.w(TAG, "Grouping call failed on $model (attempt ${attempt + 1})", ex)
                    lastFailureReason = ex.message ?: "Request failed"
                    null
                }

                if (callOutcome is WordRangeValidation.Valid) {
                    return FlashGroupingOutcome.Grouped(callOutcome.lines)
                }
                if (callOutcome is WordRangeValidation.Invalid) {
                    lastFailureReason = callOutcome.reason
                    Log.w(TAG, "Grouping validation failed (attempt ${attempt + 1}) on $model: $lastFailureReason")
                    break // Retry once with the validation feedback
                }
            }

            if (!gotResponseToValidate && attempt == 0) {
                return FlashGroupingOutcome.InvalidOrUnavailable(lastFailureReason)
            }
        }

        return FlashGroupingOutcome.InvalidOrUnavailable(lastFailureReason)
    }

    private fun parseWordRangesResponse(rawJson: String): List<WordRange>? = runCatching {
        val root = JSONObject(rawJson)
        val candidates = root.optJSONArray("candidates") ?: return null
        val contentParts = candidates.optJSONObject(0)
            ?.optJSONObject("content")
            ?.optJSONArray("parts")
            ?: return null
        val text = buildString {
            for (i in 0 until contentParts.length()) {
                append(contentParts.optJSONObject(i)?.optString("text").orEmpty())
            }
        }.trim()
        if (text.isEmpty()) return null

        val arr = JSONObject(text).optJSONArray("lines") ?: return null
        buildList {
            for (i in 0 until arr.length()) {
                val obj = arr.optJSONObject(i) ?: return null
                if (!obj.has("firstWord") || !obj.has("lastWord")) return null
                add(WordRange(firstWord = obj.getInt("firstWord"), lastWord = obj.getInt("lastWord")))
            }
        }
    }.getOrNull()

    private fun formatSecondsOneDecimal(ms: Long): String {
        val tenths = (ms.coerceAtLeast(0L) / 100.0).roundToInt()
        return "${tenths / 10}.${tenths % 10}"
    }

    /**
     * Translates ONLY the given lyric lines in a single Gemini generateContent request
     * using the latest stable Flash model available to the key, with structured JSON
     * output guaranteeing one English line per requested line. Original timings are never modified.
     */
    suspend fun translateLines(
        apiKey: String,
        title: String,
        artist: String,
        linesToTranslate: List<LyricLine>
    ): TranslationOutcome = withContext(Dispatchers.IO) {
        if (linesToTranslate.isEmpty()) {
            return@withContext TranslationOutcome.Success(emptyMap())
        }
        val cleanKey = apiKey.trim()
        if (cleanKey.isEmpty()) {
            return@withContext TranslationOutcome.Failure(
                title = "Google AI key needed",
                message = "Add your Google AI key in Settings to translate these lyrics.",
                isAuthError = true
            )
        }

        val discovered = resolveLatestStableFlashModel(cleanKey)
        if (discovered is ModelDiscoveryOutcome.AuthFailure) {
            return@withContext TranslationOutcome.Failure(
                title = discovered.error.title,
                message = discovered.error.message,
                isAuthError = true
            )
        }

        val candidateModels = buildList {
            if (discovered is ModelDiscoveryOutcome.Found) add(discovered.modelId)
            add(ModelConfig.TRANSLATE_MODEL)
            add(ModelConfig.TRANSLATE_FALLBACK_MODEL)
        }.distinct()

        val inputLines = JSONArray().apply {
            linesToTranslate.forEachIndexed { idx, line ->
                put(
                    JSONObject()
                        .put("index", idx)
                        .put("text", line.originalText.trim())
                )
            }
        }
        val songContext = if (title.isNotBlank()) {
            "Song: \"$title\"${if (artist.isNotBlank()) " by $artist" else ""}\n"
        } else ""
        val prompt = buildString {
            append(songContext)
            appendLine("Translate each numbered lyric line into natural English while keeping its meaning, emotion, and tone.")
            appendLine("Return exactly ${linesToTranslate.size} items in \"translations\", one for each index from 0 to ${linesToTranslate.lastIndex}.")
            appendLine("If a line is already in English, return that line naturally unchanged.")
            appendLine("Do not merge, split, skip, reorder, or add any lines.")
            append("Lines to translate: ")
            append(inputLines.toString())
        }

        var lastFailure: TranslationOutcome.Failure? = null
        for (model in candidateModels) {
            val outcome = callTranslateStructured(model, cleanKey, prompt, linesToTranslate)
            if (outcome is TranslationOutcome.Success) {
                return@withContext outcome
            }
            val failure = outcome as TranslationOutcome.Failure
            if (failure.isAuthError) {
                cachedFlashModel = null
                return@withContext failure
            }
            lastFailure = failure
        }
        lastFailure ?: TranslationOutcome.Failure(
            title = "Could not translate right now",
            message = "Tap Try again in a moment."
        )
    }

    private sealed interface ModelDiscoveryOutcome {
        data class Found(val modelId: String) : ModelDiscoveryOutcome
        data class AuthFailure(val error: AiLyricsResult.Failure) : ModelDiscoveryOutcome
        data object Unavailable : ModelDiscoveryOutcome
    }

    private fun resolveLatestStableFlashModel(apiKey: String): ModelDiscoveryOutcome {
        val keyHash = apiKey.hashCode()
        cachedFlashModel?.let { (cachedHash, modelId) ->
            if (cachedHash == keyHash) return ModelDiscoveryOutcome.Found(modelId)
        }

        return try {
            val req = Request.Builder()
                .url("${ModelConfig.GEMINI_BASE_URL}/v1beta/models?pageSize=100")
                .header("x-goog-api-key", apiKey)
                .get()
                .build()

            httpClient.newCall(req).execute().use { resp ->
                if (resp.code == 400 || resp.code == 401 || resp.code == 403) {
                    return@use ModelDiscoveryOutcome.AuthFailure(mapHttpError(resp.code, "Models list"))
                }
                if (!resp.isSuccessful) {
                    Log.w(TAG, "Models list returned HTTP ${resp.code}")
                    return@use ModelDiscoveryOutcome.Unavailable
                }
                val root = JSONObject(resp.body?.string().orEmpty())
                val modelsArr = root.optJSONArray("models") ?: return@use ModelDiscoveryOutcome.Unavailable
                val bestModel = pickLatestStableFlashModel(modelsArr)
                if (bestModel != null) {
                    cachedFlashModel = keyHash to bestModel
                    ModelDiscoveryOutcome.Found(bestModel)
                } else {
                    ModelDiscoveryOutcome.Unavailable
                }
            }
        } catch (ex: Exception) {
            Log.w(TAG, "Could not list models, using configured fallback", ex)
            ModelDiscoveryOutcome.Unavailable
        }
    }

    private fun pickLatestStableFlashModel(modelsArr: JSONArray): String? {
        data class Candidate(val id: String, val major: Int, val minor: Int)
        val candidates = mutableListOf<Candidate>()

        for (i in 0 until modelsArr.length()) {
            val obj = modelsArr.optJSONObject(i) ?: continue
            val methods = obj.optJSONArray("supportedGenerationMethods") ?: continue
            var supportsGenerate = false
            for (m in 0 until methods.length()) {
                if (methods.optString(m) == "generateContent") {
                    supportsGenerate = true
                    break
                }
            }
            if (!supportsGenerate) continue

            val stage = obj.optString("modelStage").uppercase()
            if (stage.isNotEmpty() && stage != "STABLE") continue

            val rawName = obj.optString("name").removePrefix("models/").trim()
            val match = STABLE_FLASH_REGEX.matchEntire(rawName) ?: continue
            val major = match.groupValues[1].toIntOrNull() ?: continue
            val minor = match.groupValues[2].toIntOrNull() ?: 0
            candidates.add(Candidate(rawName, major, minor))
        }

        return candidates
            .maxWithOrNull(compareBy<Candidate> { it.major }.thenBy { it.minor })
            ?.id
    }

    private sealed interface UploadOutcome {
        data class Success(val name: String, val uri: String, val mimeType: String, val state: String) : UploadOutcome
        data class Failure(val error: AiLyricsResult.Failure) : UploadOutcome
    }

    private fun uploadAudioFile(apiKey: String, file: File, mimeType: String): UploadOutcome {
        val totalBytes = file.length()
        val metadata = JSONObject()
            .put("file", JSONObject().put("display_name", file.name))
            .toString()

        val startReq = Request.Builder()
            .url("${ModelConfig.GEMINI_BASE_URL}/upload/v1beta/files")
            .header("x-goog-api-key", apiKey)
            .header("X-Goog-Upload-Protocol", "resumable")
            .header("X-Goog-Upload-Command", "start")
            .header("X-Goog-Upload-Header-Content-Length", totalBytes.toString())
            .header("X-Goog-Upload-Header-Content-Type", mimeType)
            .post(metadata.toRequestBody(JSON_MEDIA_TYPE))
            .build()

        val uploadUrl = httpClient.newCall(startReq).execute().use { resp ->
            if (!resp.isSuccessful) {
                return UploadOutcome.Failure(mapHttpError(resp.code, "Files API start"))
            }
            resp.header("X-Goog-Upload-URL") ?: resp.header("x-goog-upload-url")
        } ?: return UploadOutcome.Failure(
            AiLyricsResult.Failure(
                title = "Upload could not start",
                message = "Could not send your song right now. Tap Try again."
            )
        )

        val uploadReq = Request.Builder()
            .url(uploadUrl)
            .header("X-Goog-Upload-Offset", "0")
            .header("X-Goog-Upload-Command", "upload, finalize")
            .post(file.asRequestBody(mimeType.toMediaType()))
            .build()

        return httpClient.newCall(uploadReq).execute().use { resp ->
            val raw = resp.body?.string().orEmpty()
            if (!resp.isSuccessful) {
                return@use UploadOutcome.Failure(mapHttpError(resp.code, "Files API upload"))
            }
            val fileObj = JSONObject(raw).optJSONObject("file") ?: JSONObject(raw)
            val uri = fileObj.optString("uri")
            val name = fileObj.optString("name")
            val returnedMime = fileObj.optString("mimeType").ifBlank { mimeType }
            val state = fileObj.optString("state").ifBlank { "ACTIVE" }
            if (uri.isBlank()) {
                UploadOutcome.Failure(
                    AiLyricsResult.Failure(
                        title = "Upload did not finish",
                        message = "Tap Try again in a moment."
                    )
                )
            } else {
                UploadOutcome.Success(name = name, uri = uri, mimeType = returnedMime, state = state)
            }
        }
    }

    private suspend fun waitUntilFileActive(
        apiKey: String,
        fileName: String,
        initialState: String
    ): AiLyricsResult.Failure? {
        if (fileName.isBlank() || initialState.equals("ACTIVE", ignoreCase = true)) return null
        if (initialState.equals("FAILED", ignoreCase = true)) {
            return AiLyricsResult.Failure(
                title = "Could not read this song",
                message = "Try another audio file or tap Try again."
            )
        }

        val maxAttempts = 20
        repeat(maxAttempts) {
            delay(1_500L)
            val req = Request.Builder()
                .url("${ModelConfig.GEMINI_BASE_URL}/v1beta/$fileName")
                .header("x-goog-api-key", apiKey)
                .get()
                .build()
            val state = httpClient.newCall(req).execute().use { resp ->
                if (!resp.isSuccessful) return mapHttpError(resp.code, "Files API poll")
                val obj = JSONObject(resp.body?.string().orEmpty())
                obj.optString("state").ifBlank { "ACTIVE" }
            }
            if (state.equals("ACTIVE", ignoreCase = true)) return null
            if (state.equals("FAILED", ignoreCase = true)) {
                return AiLyricsResult.Failure(
                    title = "Could not read this song",
                    message = "Try another audio file or tap Try again."
                )
            }
        }
        return AiLyricsResult.Failure(
            title = "Still preparing your song",
            message = "This took longer than expected. Tap Try again."
        )
    }

    private sealed interface TranscribeOutcome {
        data class Success(val words: List<HeardWord>) : TranscribeOutcome
        data class Failure(val error: AiLyricsResult.Failure) : TranscribeOutcome
    }

    private fun callInteractionsTranscribe(
        apiKey: String,
        fileUri: String,
        mimeType: String
    ): TranscribeOutcome {
        val requestJson = JSONObject()
            .put("model", ModelConfig.TRANSCRIBE_MODEL)
            .put(
                "input",
                JSONArray().put(
                    JSONObject()
                        .put("type", "audio")
                        .put("uri", fileUri)
                        .put("mime_type", mimeType)
                )
            )
            .put(
                "generation_config",
                JSONObject().put(
                    "transcription_config",
                    JSONObject().put(
                        "mode",
                        JSONObject()
                            .put("type", "verbatim")
                            .put("timestamp_granularities", JSONArray().put("word"))
                    )
                    // language_codes intentionally omitted for automatic language detection
                )
            )

        val req = Request.Builder()
            .url("${ModelConfig.GEMINI_BASE_URL}/v1beta/interactions")
            .header("x-goog-api-key", apiKey)
            .header("Content-Type", "application/json")
            .post(requestJson.toString().toRequestBody(JSON_MEDIA_TYPE))
            .build()

        return httpClient.newCall(req).execute().use { resp ->
            val raw = resp.body?.string().orEmpty()
            if (!resp.isSuccessful) {
                return@use TranscribeOutcome.Failure(mapHttpError(resp.code, "Interactions API"))
            }
            val words = parseWordInfoAnnotations(raw)
            TranscribeOutcome.Success(words)
        }
    }

    private fun parseWordInfoAnnotations(rawJson: String): List<HeardWord> {
        val root = runCatching { JSONObject(rawJson) }.getOrNull() ?: return emptyList()
        val result = mutableListOf<HeardWord>()

        val steps = root.optJSONArray("steps")
        if (steps != null) {
            for (s in 0 until steps.length()) {
                val step = steps.optJSONObject(s) ?: continue
                if (step.optString("type") != "model_output") continue
                val contents = step.optJSONArray("content") ?: continue
                extractWordsFromContents(contents, result)
            }
        }

        // Fallback if annotations appear directly under top-level outputs
        if (result.isEmpty()) {
            val outputs = root.optJSONArray("outputs")
            if (outputs != null) {
                extractWordsFromContents(outputs, result)
            }
        }

        return result.sortedBy { it.startMs }
    }

    private fun extractWordsFromContents(contents: JSONArray, out: MutableList<HeardWord>) {
        for (c in 0 until contents.length()) {
            val content = contents.optJSONObject(c) ?: continue
            val parentText = content.optString("text")
            val annotations = content.optJSONArray("annotations") ?: continue
            for (a in 0 until annotations.length()) {
                val ann = annotations.optJSONObject(a) ?: continue
                if (ann.optString("type") != "word_info") continue

                val startMs = LyricAlignment.parseOffsetToMs(ann.opt("start_offset")) ?: continue
                val endMs = max(
                    startMs + 80L,
                    LyricAlignment.parseOffsetToMs(ann.opt("end_offset")) ?: (startMs + 250L)
                )

                var wordText = ann.optString("text").trim()
                if (wordText.isEmpty() && parentText.isNotEmpty() &&
                    ann.has("start_index") && ann.has("end_index")
                ) {
                    val sIdx = ann.optInt("start_index", -1)
                    val eIdx = ann.optInt("end_index", -1)
                    if (sIdx in 0 until eIdx && eIdx <= parentText.length) {
                        wordText = parentText.substring(sIdx, eIdx).trim()
                    }
                }
                if (wordText.isNotEmpty()) {
                    out.add(HeardWord(text = wordText, startMs = startMs, endMs = endMs))
                }
            }
        }
    }

    private fun deleteUploadedFileSilently(apiKey: String, fileName: String) {
        runCatching {
            val req = Request.Builder()
                .url("${ModelConfig.GEMINI_BASE_URL}/v1beta/$fileName")
                .header("x-goog-api-key", apiKey)
                .delete()
                .build()
            httpClient.newCall(req).execute().close()
        }
    }

    private fun callTranslateStructured(
        model: String,
        apiKey: String,
        prompt: String,
        linesToTranslate: List<LyricLine>
    ): TranslationOutcome {
        val expectedCount = linesToTranslate.size
        val schema = JSONObject()
            .put("type", "OBJECT")
            .put(
                "properties",
                JSONObject().put(
                    "translations",
                    JSONObject()
                        .put("type", "ARRAY")
                        .put("minItems", expectedCount)
                        .put("maxItems", expectedCount)
                        .put(
                            "items",
                            JSONObject()
                                .put("type", "OBJECT")
                                .put(
                                    "properties",
                                    JSONObject()
                                        .put("index", JSONObject().put("type", "INTEGER"))
                                        .put("english", JSONObject().put("type", "STRING"))
                                )
                                .put("required", JSONArray().put("index").put("english"))
                        )
                )
            )
            .put("required", JSONArray().put("translations"))

        val bodyObj = JSONObject()
            .put(
                "contents",
                JSONArray().put(JSONObject().put("parts", JSONArray().put(JSONObject().put("text", prompt))))
            )
            .put(
                "generationConfig",
                JSONObject()
                    .put("responseMimeType", "application/json")
                    .put("responseSchema", schema)
                    .put("maxOutputTokens", 8192)
            )

        val req = Request.Builder()
            .url("${ModelConfig.GEMINI_BASE_URL}/v1beta/models/$model:generateContent")
            .header("x-goog-api-key", apiKey)
            .post(bodyObj.toString().toRequestBody(JSON_MEDIA_TYPE))
            .build()

        return try {
            httpClient.newCall(req).execute().use { resp ->
                val raw = resp.body?.string().orEmpty()
                if (!resp.isSuccessful) {
                    val mapped = mapHttpError(resp.code, "Translate $model")
                    return@use TranslationOutcome.Failure(
                        title = mapped.title,
                        message = mapped.message,
                        isAuthError = mapped.isAuthError
                    )
                }
                val root = JSONObject(raw)
                val candidates = root.optJSONArray("candidates")
                    ?: return@use TranslationOutcome.Failure("Could not translate right now", "Tap Try again in a moment.")
                val contentParts = candidates.optJSONObject(0)
                    ?.optJSONObject("content")
                    ?.optJSONArray("parts")
                    ?: return@use TranslationOutcome.Failure("Could not translate right now", "Tap Try again in a moment.")
                val text = buildString {
                    for (i in 0 until contentParts.length()) {
                        append(contentParts.optJSONObject(i)?.optString("text").orEmpty())
                    }
                }.trim()
                if (text.isEmpty()) {
                    return@use TranslationOutcome.Failure("Could not translate right now", "Tap Try again in a moment.")
                }

                val arr = JSONObject(text).optJSONArray("translations")
                    ?: return@use TranslationOutcome.Failure("Could not translate right now", "Tap Try again in a moment.")

                val byId = linkedMapOf<String, String>()
                for (i in 0 until arr.length()) {
                    val item = arr.optJSONObject(i) ?: continue
                    val idx = item.optInt("index", i)
                    val english = item.optString("english").trim()
                    val line = linesToTranslate.getOrNull(idx) ?: continue
                    if (english.isNotEmpty()) {
                        byId[line.id] = english
                    }
                }

                // Fallback positional mapping if indices were omitted or incomplete
                if (byId.size != linesToTranslate.size && arr.length() == linesToTranslate.size) {
                    byId.clear()
                    for (i in 0 until arr.length()) {
                        val item = arr.optJSONObject(i) ?: continue
                        val english = item.optString("english").trim()
                        val line = linesToTranslate[i]
                        if (english.isNotEmpty()) {
                            byId[line.id] = english
                        }
                    }
                }

                if (byId.size != linesToTranslate.size) {
                    Log.w(TAG, "Translation count mismatch: got ${byId.size} expected ${linesToTranslate.size}")
                    return@use TranslationOutcome.Failure(
                        title = "Translation did not finish",
                        message = "Some lines were missed. Tap Try again."
                    )
                }
                TranslationOutcome.Success(byId)
            }
        } catch (ex: UnknownHostException) {
            TranslationOutcome.Failure("No internet connection", "Check your connection and tap Try again.")
        } catch (ex: ConnectException) {
            TranslationOutcome.Failure("No internet connection", "Check your connection and tap Try again.")
        } catch (ex: SocketTimeoutException) {
            TranslationOutcome.Failure("No internet connection", "That took too long. Check your connection and tap Try again.")
        } catch (ex: Exception) {
            Log.e(TAG, "Translation exception on $model", ex)
            TranslationOutcome.Failure("Could not translate right now", "Tap Try again in a moment.")
        }
    }

    private fun mapHttpError(code: Int, source: String): AiLyricsResult.Failure {
        Log.e(TAG, "$source returned HTTP $code")
        return when (code) {
            400, 401, 403 -> AiLyricsResult.Failure(
                title = "Your Google AI key did not work",
                message = "Check your key in Settings, then tap Try again.",
                isAuthError = true
            )
            429 -> AiLyricsResult.Failure(
                title = "Usage limit reached",
                message = "Wait a little bit, then tap Try again."
            )
            else -> AiLyricsResult.Failure(
                title = "Could not reach Google AI",
                message = "Check your connection and tap Try again."
            )
        }
    }

    private data class LrcRecord(
        val durationSec: Double?,
        val instrumental: Boolean,
        val syncedLyrics: String?,
        val plainLyrics: String?
    )

    private fun evaluateCandidate(record: LrcRecord, targetSec: Double): OnlineLyricsMatch? {
        if (record.instrumental) return null
        val synced = record.syncedLyrics
        val plain = record.plainLyrics
        if (synced == null && plain == null) return null

        val hasCloseDuration = record.durationSec != null &&
            targetSec > 0.0 &&
            abs(record.durationSec - targetSec) <= DURATION_TOLERANCE_SECONDS

        return when {
            synced != null && hasCloseDuration -> OnlineLyricsMatch(
                syncedLrc = synced,
                wordsOnly = stripLrcTimestamps(synced),
                durationSec = record.durationSec,
                isDurationMatch = true
            )
            synced != null -> OnlineLyricsMatch(
                syncedLrc = null,
                wordsOnly = stripLrcTimestamps(synced),
                durationSec = record.durationSec,
                isDurationMatch = false
            )
            else -> OnlineLyricsMatch(
                syncedLrc = null,
                wordsOnly = plain,
                durationSec = record.durationSec,
                isDurationMatch = false
            )
        }
    }

    private fun parseRecord(obj: JSONObject): LrcRecord {
        val dur = if (obj.has("duration") && !obj.isNull("duration")) obj.optDouble("duration") else Double.NaN
        val synced = obj.optString("syncedLyrics").takeIf { it.isNotBlank() && it != "null" }
        val plain = obj.optString("plainLyrics").takeIf { it.isNotBlank() && it != "null" }
        return LrcRecord(
            durationSec = dur.takeIf { !it.isNaN() && it > 0.0 },
            instrumental = obj.optBoolean("instrumental", false),
            syncedLyrics = synced,
            plainLyrics = plain
        )
    }

    private fun fetchSingleLrcRecord(url: String): LrcRecord? = runCatching {
        val req = Request.Builder()
            .url(url)
            .header("User-Agent", LRCLIB_USER_AGENT)
            .build()
        httpClient.newCall(req).execute().use { resp ->
            if (!resp.isSuccessful) return@runCatching null
            val body = resp.body?.string().orEmpty()
            if (body.isBlank()) return@runCatching null
            parseRecord(JSONObject(body))
        }
    }.onFailure {
        Log.w(TAG, "LRCLIB /api/get failed", it)
    }.getOrNull()

    private fun fetchSearchLrcRecords(url: String): List<LrcRecord> = runCatching {
        val req = Request.Builder()
            .url(url)
            .header("User-Agent", LRCLIB_USER_AGENT)
            .build()
        httpClient.newCall(req).execute().use { resp ->
            if (!resp.isSuccessful) return@runCatching emptyList()
            val body = resp.body?.string().orEmpty()
            if (body.isBlank()) return@runCatching emptyList()
            val arr = JSONArray(body)
            buildList {
                for (i in 0 until arr.length()) {
                    val obj = arr.optJSONObject(i) ?: continue
                    add(parseRecord(obj))
                }
            }
        }
    }.onFailure {
        Log.w(TAG, "LRCLIB /api/search failed", it)
    }.getOrDefault(emptyList())

    private fun audioMimeType(audioFile: File): String = when (audioFile.extension.lowercase()) {
        "m4a", "mp4" -> "audio/mp4"
        "wav" -> "audio/wav"
        "ogg" -> "audio/ogg"
        "flac" -> "audio/flac"
        "aac" -> "audio/aac"
        else -> "audio/mp3"
    }

    private fun encode(value: String): String = URLEncoder.encode(value, "UTF-8")

    companion object {
        private const val TAG = "LyricsService"
        private const val LRCLIB_USER_AGENT = "LyricCut Android v1.0 (https://lrclib.net)"
        private const val DURATION_TOLERANCE_SECONDS = 3.0
        private val JSON_MEDIA_TYPE = "application/json; charset=utf-8".toMediaType()
        private val STABLE_FLASH_REGEX = Regex("""^gemini-(\d+)(?:\.(\d+))?-flash$""")
    }
}
