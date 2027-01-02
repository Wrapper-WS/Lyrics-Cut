package com.example.youtube

import com.example.data.YouTubeUploadStatus
import okhttp3.MediaType.Companion.toMediaType
import okhttp3.OkHttpClient
import okhttp3.Request
import okhttp3.RequestBody
import okhttp3.RequestBody.Companion.toRequestBody
import okio.BufferedSink
import org.json.JSONObject
import java.io.File
import java.io.IOException
import java.io.RandomAccessFile
import java.net.URI
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale
import java.util.TimeZone
import java.util.concurrent.TimeUnit
import kotlin.math.min

data class YouTubeServerStatus(
    val videoId: String,
    val uploadStatus: String,
    val privacyStatus: String,
    val publishAtIso: String?,
    val failureReason: String?,
    val rejectionReason: String?
)

data class ResolvedYouTubeStatus(
    val status: YouTubeUploadStatus,
    val detail: String,
    val publishAtMs: Long?
)

sealed interface SessionInitResult {
    data class Created(val sessionUri: String) : SessionInitResult
    data object Unauthorized : SessionInitResult
    data class RetryableError(val message: String) : SessionInitResult
    data class PermanentError(val message: String) : SessionInitResult
}

sealed interface QueryOffsetResult {
    data class ResumeFrom(val nextByteOffset: Long) : QueryOffsetResult
    data class AlreadyCompleted(val serverStatus: YouTubeServerStatus) : QueryOffsetResult
    data object SessionExpired : QueryOffsetResult
    data object Unauthorized : QueryOffsetResult
    data class RetryableError(val message: String) : QueryOffsetResult
}

sealed interface ChunkUploadResult {
    data class Completed(val serverStatus: YouTubeServerStatus) : ChunkUploadResult
    data object Unauthorized : ChunkUploadResult
    data object SessionExpired : ChunkUploadResult
    data class RetryableError(val message: String) : ChunkUploadResult
    data class PermanentError(val message: String) : ChunkUploadResult
}

/**
 * Pure OkHttp client for YouTube Data API v3 resumable uploads (videos.insert)
 * and status verification (videos.list). No client secret is used.
 */
class YouTubeUploadClient(
    private val httpClient: OkHttpClient = defaultHttpClient()
) {
    fun initiateResumableUpload(
        accessToken: String,
        videoFile: File,
        title: String,
        description: String,
        madeForKids: Boolean,
        publishAtMs: Long?
    ): SessionInitResult {
        if (!videoFile.exists() || videoFile.length() <= 0L) {
            return SessionInitResult.PermanentError("The exported video file could not be found. Export it again first.")
        }
        val cleanTitle = title.trim().take(MAX_TITLE_LENGTH)
        if (cleanTitle.isEmpty()) {
            return SessionInitResult.PermanentError("Add a title before uploading to YouTube.")
        }

        val statusObj = JSONObject().apply {
            if (publishAtMs != null) {
                put("privacyStatus", "private")
                put("publishAt", formatPublishAtIsoUtc(publishAtMs))
            } else {
                put("privacyStatus", "public")
            }
            put("selfDeclaredMadeForKids", madeForKids)
        }
        val bodyJson = JSONObject().apply {
            put(
                "snippet",
                JSONObject().apply {
                    put("title", cleanTitle)
                    put("description", description.trim().take(MAX_DESCRIPTION_LENGTH))
                    put("categoryId", MUSIC_CATEGORY_ID)
                }
            )
            put("status", statusObj)
        }

        val request = Request.Builder()
            .url(RESUMABLE_INSERT_URL)
            .header("Authorization", "Bearer $accessToken")
            .header("X-Upload-Content-Length", videoFile.length().toString())
            .header("X-Upload-Content-Type", "video/mp4")
            .post(bodyJson.toString().toRequestBody(JSON_MEDIA_TYPE))
            .build()

        return try {
            httpClient.newCall(request).execute().use { response ->
                when (response.code) {
                    in 200..201 -> {
                        val location = response.header("Location")?.trim()
                        if (location.isNullOrBlank() || !isAllowedGoogleUploadUri(location)) {
                            SessionInitResult.PermanentError("YouTube returned an invalid upload address. Please try again.")
                        } else {
                            SessionInitResult.Created(location)
                        }
                    }
                    401 -> SessionInitResult.Unauthorized
                    408, 429, in 500..599 -> SessionInitResult.RetryableError(
                        "YouTube is busy right now. LyricCut will retry automatically."
                    )
                    else -> {
                        val errText = response.body?.string().orEmpty()
                        SessionInitResult.PermanentError(friendlyApiError(response.code, errText))
                    }
                }
            }
        } catch (e: IOException) {
            SessionInitResult.RetryableError("Lost internet connection while starting the upload. Will retry.")
        }
    }

    fun queryUploadedBytes(
        accessToken: String,
        sessionUri: String,
        totalBytes: Long
    ): QueryOffsetResult {
        if (!isAllowedGoogleUploadUri(sessionUri)) {
            return QueryOffsetResult.SessionExpired
        }
        val request = Request.Builder()
            .url(sessionUri)
            .header("Authorization", "Bearer $accessToken")
            .header("Content-Range", "bytes */$totalBytes")
            .put(EMPTY_BODY)
            .build()

        return try {
            httpClient.newCall(request).execute().use { response ->
                when (response.code) {
                    308 -> QueryOffsetResult.ResumeFrom(parseRangeEndPlusOne(response.header("Range"), totalBytes))
                    in 200..201 -> {
                        val parsed = parseVideoResponse(response.body?.string().orEmpty())
                        if (parsed != null) {
                            QueryOffsetResult.AlreadyCompleted(parsed)
                        } else {
                            QueryOffsetResult.RetryableError("Could not confirm the completed upload. Will retry.")
                        }
                    }
                    401 -> QueryOffsetResult.Unauthorized
                    404, 410 -> QueryOffsetResult.SessionExpired
                    408, 429, in 500..599 -> QueryOffsetResult.RetryableError(
                        "Connection dropped while checking upload progress. Will retry."
                    )
                    else -> QueryOffsetResult.RetryableError(
                        "Could not check upload progress (HTTP ${response.code}). Will retry."
                    )
                }
            }
        } catch (e: IOException) {
            QueryOffsetResult.RetryableError("No internet connection while checking upload progress.")
        }
    }

    fun uploadChunks(
        accessToken: String,
        sessionUri: String,
        videoFile: File,
        startOffset: Long,
        onProgress: (Int) -> Unit
    ): ChunkUploadResult {
        if (!isAllowedGoogleUploadUri(sessionUri)) {
            return ChunkUploadResult.SessionExpired
        }
        val totalBytes = videoFile.length()
        if (totalBytes <= 0L) {
            return ChunkUploadResult.PermanentError("The exported video file is empty.")
        }

        var offset = startOffset.coerceIn(0L, totalBytes)
        return try {
            RandomAccessFile(videoFile, "r").use { raf ->
                while (offset < totalBytes) {
                    val remaining = totalBytes - offset
                    val chunkSize = min(CHUNK_SIZE_BYTES.toLong(), remaining).toInt()
                    val endInclusive = offset + chunkSize - 1L
                    val buffer = ByteArray(chunkSize)
                    raf.seek(offset)
                    raf.readFully(buffer)

                    val chunkBody = buffer.toRequestBody(VIDEO_MP4_MEDIA_TYPE, 0, chunkSize)
                    val request = Request.Builder()
                        .url(sessionUri)
                        .header("Authorization", "Bearer $accessToken")
                        .header("Content-Range", "bytes $offset-$endInclusive/$totalBytes")
                        .put(chunkBody)
                        .build()

                    val outcome = httpClient.newCall(request).execute().use { response ->
                        when (response.code) {
                            308 -> {
                                val confirmed = parseRangeEndPlusOne(response.header("Range"), totalBytes)
                                offset = if (confirmed > offset) confirmed else offset + chunkSize
                                val pct = ((offset * 100L) / totalBytes).toInt().coerceIn(0, 99)
                                onProgress(pct)
                                null // continue loop
                            }
                            in 200..201 -> {
                                val parsed = parseVideoResponse(response.body?.string().orEmpty())
                                if (parsed != null) {
                                    onProgress(100)
                                    ChunkUploadResult.Completed(parsed)
                                } else {
                                    ChunkUploadResult.PermanentError(
                                        "Upload finished, but YouTube did not return a video ID."
                                    )
                                }
                            }
                            401 -> ChunkUploadResult.Unauthorized
                            404, 410 -> ChunkUploadResult.SessionExpired
                            408, 429, in 500..599 -> ChunkUploadResult.RetryableError(
                                "Upload paused because YouTube was busy. LyricCut will retry."
                            )
                            else -> ChunkUploadResult.PermanentError(
                                friendlyApiError(response.code, response.body?.string().orEmpty())
                            )
                        }
                    }
                    if (outcome != null) return outcome
                }
            }
            // Loop ended right at totalBytes without 200/201; ask server for final status
            when (val verify = queryUploadedBytes(accessToken, sessionUri, totalBytes)) {
                is QueryOffsetResult.AlreadyCompleted -> {
                    onProgress(100)
                    ChunkUploadResult.Completed(verify.serverStatus)
                }
                is QueryOffsetResult.Unauthorized -> ChunkUploadResult.Unauthorized
                is QueryOffsetResult.SessionExpired -> ChunkUploadResult.SessionExpired
                is QueryOffsetResult.ResumeFrom -> ChunkUploadResult.RetryableError(
                    "Upload stopped before finishing. Will resume automatically."
                )
                is QueryOffsetResult.RetryableError -> ChunkUploadResult.RetryableError(verify.message)
            }
        } catch (e: IOException) {
            ChunkUploadResult.RetryableError("Lost internet connection during upload. LyricCut will resume.")
        }
    }

    /**
     * Reads the uploaded video's real status via videos.list?part=status&id=<videoId>.
     * If youtube.upload scope alone returns 403 insufficientPermissions, returns null so callers
     * fall back to the authoritative status object returned directly by videos.insert.
     */
    fun fetchVideoStatus(accessToken: String, videoId: String): YouTubeServerStatus? {
        if (videoId.isBlank()) return null
        val encodedId = java.net.URLEncoder.encode(videoId, "UTF-8")
        val request = Request.Builder()
            .url("https://www.googleapis.com/youtube/v3/videos?part=status&id=$encodedId")
            .header("Authorization", "Bearer $accessToken")
            .get()
            .build()
        return runCatching {
            httpClient.newCall(request).execute().use { response ->
                if (response.code != 200) return@use null
                val json = JSONObject(response.body?.string().orEmpty())
                val items = json.optJSONArray("items") ?: return@use null
                if (items.length() == 0) return@use null
                parseVideoObject(items.getJSONObject(0))
            }
        }.getOrNull()
    }

    companion object {
        const val RESUMABLE_INSERT_URL =
            "https://www.googleapis.com/upload/youtube/v3/videos?uploadType=resumable&part=snippet,status"
        const val CHUNK_SIZE_BYTES = 2 * 1024 * 1024 // 2 MB = 8 x 256 KB (exact multiple required by YouTube)
        const val MAX_TITLE_LENGTH = 100
        const val MAX_DESCRIPTION_LENGTH = 5_000
        private const val MUSIC_CATEGORY_ID = "10"

        private val JSON_MEDIA_TYPE = "application/json; charset=UTF-8".toMediaType()
        private val VIDEO_MP4_MEDIA_TYPE = "video/mp4".toMediaType()
        private val EMPTY_BODY = object : RequestBody() {
            override fun contentType() = null
            override fun contentLength(): Long = 0L
            override fun writeTo(sink: BufferedSink) = Unit
        }

        private fun defaultHttpClient(): OkHttpClient = OkHttpClient.Builder()
            .connectTimeout(30, TimeUnit.SECONDS)
            .readTimeout(120, TimeUnit.SECONDS)
            .writeTimeout(120, TimeUnit.SECONDS)
            .build()

        internal fun isAllowedGoogleUploadUri(rawUri: String): Boolean = runCatching {
            val uri = URI(rawUri)
            val host = uri.host?.lowercase(Locale.US) ?: return@runCatching false
            uri.scheme.equals("https", ignoreCase = true) &&
                (host == "googleapis.com" || host.endsWith(".googleapis.com"))
        }.getOrDefault(false)

        internal fun parseRangeEndPlusOne(rangeHeader: String?, totalBytes: Long): Long {
            if (rangeHeader.isNullOrBlank()) return 0L
            val match = Regex("""bytes=0-(\d+)""", RegexOption.IGNORE_CASE).find(rangeHeader.trim())
                ?: return 0L
            val endByte = match.groupValues[1].toLongOrNull() ?: return 0L
            return (endByte + 1L).coerceIn(0L, totalBytes)
        }

        internal fun parseVideoResponse(body: String): YouTubeServerStatus? = runCatching {
            if (body.isBlank()) return@runCatching null
            parseVideoObject(JSONObject(body))
        }.getOrNull()

        private fun parseVideoObject(obj: JSONObject): YouTubeServerStatus? {
            val id = obj.optString("id").trim()
            if (id.isEmpty()) return null
            val status = obj.optJSONObject("status")
            return YouTubeServerStatus(
                videoId = id,
                uploadStatus = status?.optString("uploadStatus").orEmpty().lowercase(Locale.US),
                privacyStatus = status?.optString("privacyStatus").orEmpty().lowercase(Locale.US),
                publishAtIso = status?.optString("publishAt")?.takeIf { it.isNotBlank() && it != "null" },
                failureReason = status?.optString("failureReason")?.takeIf { it.isNotBlank() && it != "null" },
                rejectionReason = status?.optString("rejectionReason")?.takeIf { it.isNotBlank() && it != "null" }
            )
        }

        fun formatPublishAtIsoUtc(epochMs: Long): String {
            val fmt = SimpleDateFormat("yyyy-MM-dd'T'HH:mm:ss'Z'", Locale.US)
            fmt.timeZone = TimeZone.getTimeZone("UTC")
            return fmt.format(Date(epochMs))
        }

        fun parseIsoUtcToMillis(iso: String?): Long? {
            if (iso.isNullOrBlank()) return null
            val patterns = listOf(
                "yyyy-MM-dd'T'HH:mm:ss.SSS'Z'",
                "yyyy-MM-dd'T'HH:mm:ss'Z'",
                "yyyy-MM-dd'T'HH:mm:ssXXX"
            )
            for (pattern in patterns) {
                val parsed = runCatching {
                    val fmt = SimpleDateFormat(pattern, Locale.US)
                    fmt.timeZone = TimeZone.getTimeZone("UTC")
                    fmt.parse(iso)?.time
                }.getOrNull()
                if (parsed != null) return parsed
            }
            return null
        }

        /**
         * Translates YouTube's real server status fields into one of four truthful plain-word states:
         * Scheduled, Posted, Private, or Failed.
         */
        fun resolveTruthStatus(
            serverStatus: YouTubeServerStatus,
            requestedPublicNow: Boolean,
            requestedPublishAtMs: Long?,
            nowMs: Long = System.currentTimeMillis()
        ): ResolvedYouTubeStatus {
            if (serverStatus.uploadStatus == "failed" || serverStatus.uploadStatus == "rejected" || serverStatus.uploadStatus == "deleted") {
                val reason = serverStatus.failureReason ?: serverStatus.rejectionReason
                val detail = if (!reason.isNullOrBlank()) {
                    "YouTube reported a problem (${reason.replace('_', ' ')})."
                } else {
                    "YouTube could not finish processing this video."
                }
                return ResolvedYouTubeStatus(YouTubeUploadStatus.FAILED, detail, null)
            }

            val parsedPublishAtMs = parseIsoUtcToMillis(serverStatus.publishAtIso)
            val effectivePublishAtMs = parsedPublishAtMs ?: requestedPublishAtMs

            if (serverStatus.privacyStatus == "private" && !serverStatus.publishAtIso.isNullOrBlank()) {
                val detail = if (parsedPublishAtMs != null && parsedPublishAtMs <= nowMs) {
                    "Scheduled publish time has arrived. Tap Check status to refresh."
                } else {
                    "YouTube will publish this video automatically at the scheduled time."
                }
                return ResolvedYouTubeStatus(YouTubeUploadStatus.SCHEDULED, detail, effectivePublishAtMs)
            }

            if (serverStatus.privacyStatus == "public") {
                val detail = if (serverStatus.uploadStatus == "uploaded") {
                    "Uploaded publicly. YouTube is still finishing processing."
                } else {
                    "Live as a public video on YouTube."
                }
                return ResolvedYouTubeStatus(YouTubeUploadStatus.POSTED, detail, null)
            }

            // Otherwise video is private (or unlisted) without a publishAt schedule.
            val detail = when {
                requestedPublicNow ->
                    "YouTube saved this video as Private instead of public. Unverified apps can be locked to Private until verified, or you can change visibility in YouTube Studio."
                requestedPublishAtMs != null ->
                    "YouTube saved this video as Private without a schedule. Check or finish scheduling it in YouTube Studio."
                else ->
                    "Saved as Private on YouTube."
            }
            return ResolvedYouTubeStatus(YouTubeUploadStatus.PRIVATE, detail, null)
        }

        private fun friendlyApiError(httpCode: Int, rawBody: String): String {
            val apiMsg = runCatching {
                JSONObject(rawBody).optJSONObject("error")?.optString("message").orEmpty()
            }.getOrDefault("")
            return when {
                httpCode == 403 && apiMsg.contains("quota", ignoreCase = true) ->
                    "YouTube's daily upload limit for this app has been reached. Try again tomorrow."
                httpCode == 403 && apiMsg.contains("youtubeSignupRequired", ignoreCase = true) ->
                    "This Google account doesn't have a YouTube channel yet. Create one in YouTube and try again."
                httpCode == 403 ->
                    "YouTube refused the upload. Check that your Google account has a YouTube channel and upload permission."
                httpCode == 400 && apiMsg.contains("publishAt", ignoreCase = true) ->
                    "YouTube rejected the schedule time. Pick a time further in the future."
                apiMsg.isNotBlank() -> apiMsg.take(180)
                else -> "YouTube returned an error (HTTP $httpCode)."
            }
        }
    }
}
