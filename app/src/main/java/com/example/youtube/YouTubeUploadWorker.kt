package com.example.youtube

import android.app.NotificationChannel
import android.app.NotificationManager
import android.app.PendingIntent
import android.content.Context
import android.content.Intent
import android.content.pm.ServiceInfo
import android.os.Build
import android.util.Log
import androidx.core.app.NotificationCompat
import androidx.work.BackoffPolicy
import androidx.work.Constraints
import androidx.work.CoroutineWorker
import androidx.work.ExistingWorkPolicy
import androidx.work.ForegroundInfo
import androidx.work.NetworkType
import androidx.work.OneTimeWorkRequestBuilder
import androidx.work.WorkManager
import androidx.work.WorkerParameters
import androidx.work.workDataOf
import com.example.MainActivity
import com.example.R
import com.example.data.LyricCutDatabase
import com.example.data.ProjectRepository
import com.example.data.YouTubeUploadStatus
import com.example.media.PostReminderManager
import java.io.File
import java.util.concurrent.TimeUnit

/**
 * Background WorkManager worker for resumable YouTube uploads.
 * Uses unique work per project ID + ExistingWorkPolicy.KEEP and persisted session URIs
 * so the same video is never uploaded twice by accident.
 */
class YouTubeUploadWorker(
    appContext: Context,
    params: WorkerParameters
) : CoroutineWorker(appContext, params) {

    override suspend fun doWork(): Result {
        val projectId = inputData.getString(KEY_PROJECT_ID) ?: return Result.failure()
        val database = LyricCutDatabase.getInstance(applicationContext)
        val repository = ProjectRepository(database.projectDao())
        val client = YouTubeUploadClient()

        ensureChannel(applicationContext)
        val project = repository.getProject(projectId) ?: return Result.failure()

        // Hard duplicate-upload safeguard: if YouTube already assigned a video ID, never re-upload.
        if (!project.youtubeVideoId.isNullOrBlank()) {
            Log.i(TAG, "Project $projectId already has YouTube video ID ${project.youtubeVideoId}; skipping upload.")
            return Result.success()
        }

        val videoPath = project.exportedVideoPath
        val videoFile = videoPath?.let { File(it) }
        if (videoFile == null || !videoFile.exists() || videoFile.length() <= 0L) {
            failProject(
                repository,
                project.id,
                project.title,
                "The exported video file is missing. Open the video and export it again."
            )
            return Result.failure()
        }

        val madeForKids = project.youtubeMadeForKids
        if (madeForKids == null) {
            failProject(repository, project.id, project.title, "Choose Yes or No for Made for kids first.")
            return Result.failure()
        }

        val requestedPublishAtMs = project.youtubePublishAtMs
        if (requestedPublishAtMs != null && requestedPublishAtMs <= System.currentTimeMillis() + 60_000L && project.youtubeUploadSessionUri.isNullOrBlank()) {
            failProject(
                repository,
                project.id,
                project.title,
                "The scheduled time has passed. Pick a future time and try again."
            )
            return Result.failure()
        }

        runCatching { setForeground(buildForegroundInfo(project.id, project.title, project.youtubeUploadProgress)) }

        repository.updateYouTubeProgress(
            id = project.id,
            status = YouTubeUploadStatus.UPLOADING,
            progress = project.youtubeUploadProgress.coerceIn(0, 99),
            errorMessage = null
        )

        var accessToken = getFreshAccessToken()
        if (accessToken == null) {
            failProject(
                repository,
                project.id,
                project.title,
                "Reconnect YouTube in Settings to finish uploading."
            )
            return Result.failure()
        }

        val totalBytes = videoFile.length()
        var sessionUri = project.youtubeUploadSessionUri
        var startOffset = 0L
        var retriedAuth = false

        // Step 1: Resume existing session if present so retries never create a duplicate video.
        if (!sessionUri.isNullOrBlank()) {
            when (val query = client.queryUploadedBytes(accessToken, sessionUri, totalBytes)) {
                is QueryOffsetResult.AlreadyCompleted -> {
                    finishWithServerStatus(
                        repository = repository,
                        client = client,
                        accessToken = accessToken,
                        projectId = project.id,
                        projectTitle = project.title,
                        requestedPublicNow = requestedPublishAtMs == null,
                        requestedPublishAtMs = requestedPublishAtMs,
                        insertStatus = query.serverStatus
                    )
                    return Result.success()
                }
                is QueryOffsetResult.ResumeFrom -> {
                    startOffset = query.nextByteOffset
                }
                is QueryOffsetResult.SessionExpired -> {
                    sessionUri = null
                    repository.updateYouTubeSessionUri(project.id, null)
                }
                is QueryOffsetResult.Unauthorized -> {
                    YouTubeAuthManager.clearToken(applicationContext, accessToken)
                    accessToken = getFreshAccessToken(forceRefresh = true)
                    if (accessToken == null) {
                        failProject(repository, project.id, project.title, "Reconnect YouTube in Settings and retry.")
                        return Result.failure()
                    }
                    retriedAuth = true
                    val retryQuery = client.queryUploadedBytes(accessToken, sessionUri, totalBytes)
                    when (retryQuery) {
                        is QueryOffsetResult.AlreadyCompleted -> {
                            finishWithServerStatus(
                                repository, client, accessToken, project.id, project.title,
                                requestedPublishAtMs == null, requestedPublishAtMs, retryQuery.serverStatus
                            )
                            return Result.success()
                        }
                        is QueryOffsetResult.ResumeFrom -> startOffset = retryQuery.nextByteOffset
                        is QueryOffsetResult.SessionExpired -> {
                            sessionUri = null
                            repository.updateYouTubeSessionUri(project.id, null)
                        }
                        else -> return markRetry(repository, project.id, project.youtubeUploadProgress, "Waiting to resume upload…")
                    }
                }
                is QueryOffsetResult.RetryableError -> {
                    return markRetry(repository, project.id, project.youtubeUploadProgress, query.message)
                }
            }
        }

        // Step 2: Initiate a new resumable session only if none exists.
        if (sessionUri.isNullOrBlank()) {
            val initResult = client.initiateResumableUpload(
                accessToken = accessToken,
                videoFile = videoFile,
                title = project.youtubeTitle.ifBlank { project.title },
                description = project.youtubeDescription,
                madeForKids = madeForKids,
                publishAtMs = requestedPublishAtMs
            )
            when (initResult) {
                is SessionInitResult.Created -> {
                    sessionUri = initResult.sessionUri
                    // Persist session URI immediately before sending bytes so any crash/retry resumes it.
                    repository.updateYouTubeSessionUri(project.id, sessionUri)
                }
                is SessionInitResult.Unauthorized -> {
                    if (!retriedAuth) {
                        YouTubeAuthManager.clearToken(applicationContext, accessToken)
                        accessToken = getFreshAccessToken(forceRefresh = true)
                        if (accessToken != null) {
                            val retryInit = client.initiateResumableUpload(
                                accessToken, videoFile,
                                project.youtubeTitle.ifBlank { project.title },
                                project.youtubeDescription, madeForKids, requestedPublishAtMs
                            )
                            if (retryInit is SessionInitResult.Created) {
                                sessionUri = retryInit.sessionUri
                                repository.updateYouTubeSessionUri(project.id, sessionUri)
                            } else if (retryInit is SessionInitResult.RetryableError) {
                                return markRetry(repository, project.id, 0, retryInit.message)
                            } else {
                                failProject(
                                    repository, project.id, project.title,
                                    (retryInit as? SessionInitResult.PermanentError)?.message
                                        ?: "Reconnect YouTube in Settings and try again."
                                )
                                return Result.failure()
                            }
                        } else {
                            failProject(repository, project.id, project.title, "Reconnect YouTube in Settings and try again.")
                            return Result.failure()
                        }
                    } else {
                        failProject(repository, project.id, project.title, "Reconnect YouTube in Settings and try again.")
                        return Result.failure()
                    }
                }
                is SessionInitResult.RetryableError -> {
                    return markRetry(repository, project.id, 0, initResult.message)
                }
                is SessionInitResult.PermanentError -> {
                    failProject(repository, project.id, project.title, initResult.message)
                    return Result.failure()
                }
            }
        }

        // Step 3: Stream chunks with progress updates.
        val activeSession = sessionUri ?: return Result.failure()
        val startPct = ((startOffset * 100L) / totalBytes).toInt().coerceIn(0, 99)
        var lastReportedPct = -1

        val uploadResult = client.uploadChunks(
            accessToken = accessToken,
            sessionUri = activeSession,
            videoFile = videoFile,
            startOffset = startOffset,
            onProgress = { pct ->
                if (pct != lastReportedPct) {
                    lastReportedPct = pct
                    runCatching { setForegroundAsync(buildForegroundInfo(project.id, project.title, pct)) }
                    kotlinx.coroutines.runBlocking {
                        repository.updateYouTubeProgress(project.id, YouTubeUploadStatus.UPLOADING, pct, null)
                    }
                }
            }
        )

        return when (uploadResult) {
            is ChunkUploadResult.Completed -> {
                finishWithServerStatus(
                    repository = repository,
                    client = client,
                    accessToken = accessToken,
                    projectId = project.id,
                    projectTitle = project.title,
                    requestedPublicNow = requestedPublishAtMs == null,
                    requestedPublishAtMs = requestedPublishAtMs,
                    insertStatus = uploadResult.serverStatus
                )
                Result.success()
            }
            is ChunkUploadResult.Unauthorized -> {
                YouTubeAuthManager.clearToken(applicationContext, accessToken)
                markRetry(repository, project.id, lastReportedPct.coerceAtLeast(0), "Refreshing YouTube permission…")
            }
            is ChunkUploadResult.SessionExpired -> {
                repository.updateYouTubeSessionUri(project.id, null)
                markRetry(repository, project.id, 0, "Starting a fresh upload session…")
            }
            is ChunkUploadResult.RetryableError -> {
                markRetry(repository, project.id, lastReportedPct.coerceAtLeast(0), uploadResult.message)
            }
            is ChunkUploadResult.PermanentError -> {
                failProject(repository, project.id, project.title, uploadResult.message)
                Result.failure()
            }
        }
    }

    private suspend fun getFreshAccessToken(forceRefresh: Boolean = false): String? {
        if (!forceRefresh) {
            YouTubeAuthManager.getCachedTokenIfFresh()?.let { return it }
        }
        return when (val auth = YouTubeAuthManager.authorize(applicationContext)) {
            is YouTubeAuthOutcome.Authorized -> auth.accessToken
            else -> null
        }
    }

    private suspend fun finishWithServerStatus(
        repository: ProjectRepository,
        client: YouTubeUploadClient,
        accessToken: String,
        projectId: String,
        projectTitle: String,
        requestedPublicNow: Boolean,
        requestedPublishAtMs: Long?,
        insertStatus: YouTubeServerStatus
    ) {
        val verifiedStatus = client.fetchVideoStatus(accessToken, insertStatus.videoId) ?: insertStatus
        val resolved = YouTubeUploadClient.resolveTruthStatus(
            serverStatus = verifiedStatus,
            requestedPublicNow = requestedPublicNow,
            requestedPublishAtMs = requestedPublishAtMs
        )
        repository.updateYouTubeUploadOutcome(
            id = projectId,
            videoId = insertStatus.videoId,
            sessionUri = null,
            status = resolved.status,
            progress = 100,
            publishAtMs = resolved.publishAtMs,
            errorMessage = if (resolved.status == YouTubeUploadStatus.FAILED) resolved.detail else null,
            statusDetail = resolved.detail
        )
        val notifTitle = when (resolved.status) {
            YouTubeUploadStatus.SCHEDULED -> applicationContext.getString(R.string.yt_notif_scheduled_title)
            YouTubeUploadStatus.POSTED -> applicationContext.getString(R.string.yt_notif_posted_title)
            YouTubeUploadStatus.PRIVATE -> applicationContext.getString(R.string.yt_notif_private_title)
            else -> applicationContext.getString(R.string.yt_notif_failed_title)
        }
        postResultNotification(projectId, notifTitle, "$projectTitle — ${resolved.detail}")
    }

    private suspend fun markRetry(
        repository: ProjectRepository,
        projectId: String,
        progress: Int,
        reason: String
    ): Result {
        return if (runAttemptCount >= MAX_AUTO_RETRIES) {
            val title = repository.getProject(projectId)?.title.orEmpty()
            failProject(repository, projectId, title, "$reason Tap Retry to keep going.")
            Result.failure()
        } else {
            repository.updateYouTubeProgress(projectId, YouTubeUploadStatus.RETRYING, progress, reason)
            Result.retry()
        }
    }

    private suspend fun failProject(
        repository: ProjectRepository,
        projectId: String,
        projectTitle: String,
        message: String
    ) {
        repository.updateYouTubeProgress(projectId, YouTubeUploadStatus.FAILED, 0, message)
        postResultNotification(
            projectId,
            applicationContext.getString(R.string.yt_notif_failed_title),
            if (projectTitle.isNotBlank()) "$projectTitle — $message" else message
        )
    }

    private fun buildForegroundInfo(projectId: String, title: String, progress: Int): ForegroundInfo {
        val openIntent = PendingIntent.getActivity(
            applicationContext,
            notificationIdFor(projectId),
            Intent(applicationContext, MainActivity::class.java).apply {
                flags = Intent.FLAG_ACTIVITY_SINGLE_TOP or Intent.FLAG_ACTIVITY_CLEAR_TOP
            },
            PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE
        )
        val notification = NotificationCompat.Builder(applicationContext, CHANNEL_ID)
            .setSmallIcon(R.drawable.ic_launcher_foreground)
            .setContentTitle(applicationContext.getString(R.string.yt_notif_uploading_title, title))
            .setContentText(applicationContext.getString(R.string.yt_notif_uploading_body, progress.coerceIn(0, 100)))
            .setOngoing(true)
            .setOnlyAlertOnce(true)
            .setProgress(100, progress.coerceIn(0, 100), progress <= 0)
            .setContentIntent(openIntent)
            .build()

        val id = notificationIdFor(projectId)
        return if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q) {
            ForegroundInfo(id, notification, ServiceInfo.FOREGROUND_SERVICE_TYPE_DATA_SYNC)
        } else {
            ForegroundInfo(id, notification)
        }
    }

    private fun postResultNotification(projectId: String, title: String, body: String) {
        if (!PostReminderManager.hasNotificationPermission(applicationContext)) return
        val openIntent = PendingIntent.getActivity(
            applicationContext,
            notificationIdFor(projectId) + 1,
            Intent(applicationContext, MainActivity::class.java).apply {
                flags = Intent.FLAG_ACTIVITY_SINGLE_TOP or Intent.FLAG_ACTIVITY_CLEAR_TOP
            },
            PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE
        )
        val notification = NotificationCompat.Builder(applicationContext, CHANNEL_ID)
            .setSmallIcon(R.drawable.ic_launcher_foreground)
            .setContentTitle(title)
            .setContentText(body)
            .setStyle(NotificationCompat.BigTextStyle().bigText(body))
            .setAutoCancel(true)
            .setContentIntent(openIntent)
            .build()
        val nm = applicationContext.getSystemService(Context.NOTIFICATION_SERVICE) as NotificationManager
        runCatching { nm.notify(doneNotificationIdFor(projectId), notification) }
    }

    companion object {
        private const val TAG = "YouTubeUploadWorker"
        private const val KEY_PROJECT_ID = "project_id"
        private const val CHANNEL_ID = "lyriccut_youtube_uploads"
        private const val MAX_AUTO_RETRIES = 4

        fun uniqueWorkName(projectId: String): String = "youtube_upload_$projectId"

        private fun notificationIdFor(projectId: String): Int =
            6_400 + ((projectId.hashCode() and 0x7FFFFFFF) % 10_000)

        private fun doneNotificationIdFor(projectId: String): Int =
            7_400 + ((projectId.hashCode() and 0x7FFFFFFF) % 10_000)

        fun ensureChannel(context: Context) {
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) {
                val channel = NotificationChannel(
                    CHANNEL_ID,
                    context.getString(R.string.yt_channel_name),
                    NotificationManager.IMPORTANCE_LOW
                ).apply {
                    description = context.getString(R.string.yt_channel_desc)
                }
                val nm = context.getSystemService(Context.NOTIFICATION_SERVICE) as NotificationManager
                nm.createNotificationChannel(channel)
            }
        }

        /**
         * Enqueues a background upload using KEEP policy so the same video can never start twice.
         */
        fun enqueue(context: Context, projectId: String) {
            val request = OneTimeWorkRequestBuilder<YouTubeUploadWorker>()
                .setInputData(workDataOf(KEY_PROJECT_ID to projectId))
                .setConstraints(
                    Constraints.Builder()
                        .setRequiredNetworkType(NetworkType.CONNECTED)
                        .build()
                )
                .setBackoffCriteria(BackoffPolicy.EXPONENTIAL, 30, TimeUnit.SECONDS)
                .build()

            WorkManager.getInstance(context).enqueueUniqueWork(
                uniqueWorkName(projectId),
                ExistingWorkPolicy.KEEP,
                request
            )
        }

        fun cancel(context: Context, projectId: String) {
            WorkManager.getInstance(context).cancelUniqueWork(uniqueWorkName(projectId))
        }
    }
}
