package com.example.media

import android.app.Notification
import android.app.NotificationChannel
import android.app.NotificationManager
import android.app.PendingIntent
import android.app.Service
import android.content.Context
import android.content.Intent
import android.content.pm.ServiceInfo
import android.os.Build
import android.os.Handler
import android.os.IBinder
import android.os.Looper
import android.os.PowerManager
import android.util.Log
import androidx.core.app.NotificationCompat
import androidx.core.content.ContextCompat
import com.example.MainActivity
import com.example.R
import com.example.data.LyricDisplayMode
import com.example.data.VideoProject
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.cancel
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.launch
import kotlin.math.roundToInt

data class ExportSessionState(
    val projectId: String? = null,
    val isExporting: Boolean = false,
    val isSaving: Boolean = false,
    val progress: Float = 0f,
    val isComplete: Boolean = false,
    val result: ExportedVideoResult? = null,
    val errorMessage: String? = null
)

data class ExportRequest(
    val project: VideoProject,
    val displayMode: LyricDisplayMode
)

/**
 * Shared state bridge between [ExportForegroundService] and the UI/ViewModel so export
 * progress, completion, errors, and cancellation survive screen-off and Activity recreation.
 */
object ExportSessionManager {
    private val _state = MutableStateFlow(ExportSessionState())
    val state: StateFlow<ExportSessionState> = _state.asStateFlow()

    @Volatile
    internal var pendingRequest: ExportRequest? = null

    fun startExport(context: Context, project: VideoProject, displayMode: LyricDisplayMode) {
        pendingRequest = ExportRequest(project = project, displayMode = displayMode)
        _state.value = ExportSessionState(
            projectId = project.id,
            isExporting = true,
            progress = 0f
        )
        val intent = Intent(context, ExportForegroundService::class.java).apply {
            action = ExportForegroundService.ACTION_START
        }
        ContextCompat.startForegroundService(context, intent)
    }

    fun cancelExport(context: Context) {
        val intent = Intent(context, ExportForegroundService::class.java).apply {
            action = ExportForegroundService.ACTION_CANCEL
        }
        runCatching { context.startService(intent) }
        _state.value = ExportSessionState()
    }

    fun clearState() {
        _state.value = ExportSessionState()
    }

    internal fun updateState(newState: ExportSessionState) {
        _state.value = newState
    }
}

class ExportForegroundService : Service() {
    private val mainHandler = Handler(Looper.getMainLooper())
    private val serviceScope = CoroutineScope(SupervisorJob() + Dispatchers.IO)
    private var activeSession: Media3ExportSession? = null
    private var activeProjectId: String? = null
    private var wakeLock: PowerManager.WakeLock? = null
    private var isSavingToGallery = false
    private var isCancelled = false

    private val progressRunnable = object : Runnable {
        override fun run() {
            val session = activeSession ?: return
            if (isSavingToGallery || isCancelled) return
            val rawProgress = session.readProgress()
            if (rawProgress != null) {
                val uiProgress = (rawProgress * 0.94f).coerceIn(0f, 0.94f)
                ExportSessionManager.updateState(
                    ExportSessionState(
                        projectId = activeProjectId,
                        isExporting = true,
                        progress = uiProgress
                    )
                )
                updateNotification(progress = uiProgress, saving = false)
            }
            mainHandler.postDelayed(this, PROGRESS_POLL_MS)
        }
    }

    override fun onBind(intent: Intent?): IBinder? = null

    override fun onCreate() {
        super.onCreate()
        createNotificationChannel()
    }

    override fun onStartCommand(intent: Intent?, flags: Int, startId: Int): Int {
        when (intent?.action) {
            ACTION_CANCEL -> {
                handleCancel()
                return START_NOT_STICKY
            }
            ACTION_START -> {
                val request = ExportSessionManager.pendingRequest
                ExportSessionManager.pendingRequest = null
                if (request == null) {
                    stopForegroundAndSelf()
                    return START_NOT_STICKY
                }
                startExportInternal(request)
                return START_NOT_STICKY
            }
            else -> {
                stopForegroundAndSelf()
                return START_NOT_STICKY
            }
        }
    }

    override fun onTimeout(startId: Int, fgsType: Int) {
        Log.w(TAG, "Foreground service timeout reached; cancelling export")
        handleError("The export took too long. Please try again.")
    }

    private fun startExportInternal(request: ExportRequest) {
        stopProgressPolling()
        activeSession?.cancel()
        activeSession = null
        isCancelled = false
        isSavingToGallery = false
        activeProjectId = request.project.id

        promoteToForeground(buildProgressNotification(progress = 0f, saving = false))
        acquireWakeLock()

        ExportSessionManager.updateState(
            ExportSessionState(
                projectId = request.project.id,
                isExporting = true,
                progress = 0f
            )
        )

        runCatching {
            activeSession = VideoExporter.startMedia3Export(
                context = applicationContext,
                project = request.project,
                displayMode = request.displayMode,
                onCompleted = { outputFile, displayName ->
                    if (isCancelled) {
                        runCatching { if (outputFile.exists()) outputFile.delete() }
                        stopForegroundAndSelf()
                        return@startMedia3Export
                    }
                    stopProgressPolling()
                    isSavingToGallery = true
                    ExportSessionManager.updateState(
                        ExportSessionState(
                            projectId = activeProjectId,
                            isExporting = true,
                            isSaving = true,
                            progress = 0.96f
                        )
                    )
                    updateNotification(progress = 0.96f, saving = true)

                    serviceScope.launch {
                        val saved = VideoExporter.saveFinishedVideo(
                            context = applicationContext,
                            sourceFile = outputFile,
                            displayName = displayName
                        )
                        mainHandler.post {
                            if (isCancelled) {
                                stopForegroundAndSelf()
                                return@post
                            }
                            saved.onSuccess { result ->
                                ExportSessionManager.updateState(
                                    ExportSessionState(
                                        projectId = activeProjectId,
                                        isExporting = false,
                                        isSaving = false,
                                        progress = 1f,
                                        isComplete = true,
                                        result = result
                                    )
                                )
                                postFinishedNotification()
                                stopForegroundAndSelf()
                            }.onFailure { err ->
                                Log.e(TAG, "Failed saving exported MP4 to Movies/LyricCut", err)
                                handleError("Could not save the video to Movies/LyricCut. Check free storage and try again.")
                            }
                        }
                    }
                },
                onError = { message ->
                    if (!isCancelled) {
                        handleError(message)
                    }
                }
            )
            mainHandler.post(progressRunnable)
        }.onFailure { err ->
            Log.e(TAG, "Could not start Media3 export", err)
            handleError("Could not start the video export. Please try again.")
        }
    }

    private fun handleCancel() {
        isCancelled = true
        stopProgressPolling()
        activeSession?.cancel()
        activeSession = null
        ExportSessionManager.clearState()
        stopForegroundAndSelf()
    }

    private fun handleError(message: String) {
        stopProgressPolling()
        activeSession?.cancel()
        activeSession = null
        ExportSessionManager.updateState(
            ExportSessionState(
                projectId = activeProjectId,
                isExporting = false,
                errorMessage = message
            )
        )
        stopForegroundAndSelf()
    }

    private fun stopProgressPolling() {
        mainHandler.removeCallbacks(progressRunnable)
    }

    private fun acquireWakeLock() {
        releaseWakeLock()
        val pm = getSystemService(Context.POWER_SERVICE) as? PowerManager ?: return
        wakeLock = pm.newWakeLock(PowerManager.PARTIAL_WAKE_LOCK, "$packageName:ExportWakeLock").apply {
            setReferenceCounted(false)
            acquire(WAKE_LOCK_TIMEOUT_MS)
        }
    }

    private fun releaseWakeLock() {
        runCatching {
            wakeLock?.let { wl ->
                if (wl.isHeld) wl.release()
            }
        }
        wakeLock = null
    }

    private fun promoteToForeground(notification: Notification) {
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.VANILLA_ICE_CREAM) {
            startForeground(
                NOTIFICATION_ID,
                notification,
                ServiceInfo.FOREGROUND_SERVICE_TYPE_MEDIA_PROCESSING
            )
        } else if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.UPSIDE_DOWN_CAKE) {
            startForeground(
                NOTIFICATION_ID,
                notification,
                ServiceInfo.FOREGROUND_SERVICE_TYPE_DATA_SYNC
            )
        } else {
            startForeground(NOTIFICATION_ID, notification)
        }
    }

    private fun stopForegroundAndSelf() {
        stopProgressPolling()
        releaseWakeLock()
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.N) {
            stopForeground(STOP_FOREGROUND_REMOVE)
        } else {
            @Suppress("DEPRECATION")
            stopForeground(true)
        }
        stopSelf()
    }

    private fun createNotificationChannel() {
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) {
            val channel = NotificationChannel(
                CHANNEL_ID,
                getString(R.string.trim_export_channel_name),
                NotificationManager.IMPORTANCE_LOW
            ).apply {
                description = getString(R.string.trim_export_channel_desc)
                setShowBadge(false)
            }
            val nm = getSystemService(Context.NOTIFICATION_SERVICE) as NotificationManager
            nm.createNotificationChannel(channel)
        }
    }

    private fun updateNotification(progress: Float, saving: Boolean) {
        val nm = getSystemService(Context.NOTIFICATION_SERVICE) as NotificationManager
        nm.notify(NOTIFICATION_ID, buildProgressNotification(progress, saving))
    }

    private fun buildProgressNotification(progress: Float, saving: Boolean): Notification {
        val openIntent = PendingIntent.getActivity(
            this,
            0,
            Intent(this, MainActivity::class.java).apply {
                flags = Intent.FLAG_ACTIVITY_SINGLE_TOP or Intent.FLAG_ACTIVITY_CLEAR_TOP
            },
            PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE
        )
        val cancelIntent = PendingIntent.getService(
            this,
            1,
            Intent(this, ExportForegroundService::class.java).apply { action = ACTION_CANCEL },
            PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE
        )
        val percent = (progress.coerceIn(0f, 1f) * 100f).roundToInt()
        val body = when {
            saving -> getString(R.string.trim_export_notif_saving)
            percent <= 0 -> getString(R.string.trim_export_notif_preparing)
            else -> getString(R.string.trim_export_notif_text, percent)
        }

        return NotificationCompat.Builder(this, CHANNEL_ID)
            .setSmallIcon(R.drawable.ic_launcher_foreground)
            .setContentTitle(getString(R.string.trim_export_notif_title))
            .setContentText(body)
            .setOngoing(true)
            .setOnlyAlertOnce(true)
            .setProgress(100, percent, percent <= 0 || saving)
            .setContentIntent(openIntent)
            .addAction(
                android.R.drawable.ic_menu_close_clear_cancel,
                getString(R.string.trim_export_notif_cancel),
                cancelIntent
            )
            .build()
    }

    private fun postFinishedNotification() {
        val openIntent = PendingIntent.getActivity(
            this,
            2,
            Intent(this, MainActivity::class.java).apply {
                flags = Intent.FLAG_ACTIVITY_SINGLE_TOP or Intent.FLAG_ACTIVITY_CLEAR_TOP
            },
            PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE
        )
        val notification = NotificationCompat.Builder(this, CHANNEL_ID)
            .setSmallIcon(R.drawable.ic_launcher_foreground)
            .setContentTitle(getString(R.string.trim_exported_title))
            .setContentText(getString(R.string.trim_export_notif_done))
            .setAutoCancel(true)
            .setContentIntent(openIntent)
            .build()
        val nm = getSystemService(Context.NOTIFICATION_SERVICE) as NotificationManager
        runCatching { nm.notify(DONE_NOTIFICATION_ID, notification) }
    }

    override fun onDestroy() {
        stopProgressPolling()
        releaseWakeLock()
        serviceScope.cancel()
        super.onDestroy()
    }

    companion object {
        private const val TAG = "ExportService"
        const val ACTION_START = "com.example.lyriccut.action.EXPORT_START"
        const val ACTION_CANCEL = "com.example.lyriccut.action.EXPORT_CANCEL"
        private const val CHANNEL_ID = "lyriccut_export_channel"
        private const val NOTIFICATION_ID = 4101
        private const val DONE_NOTIFICATION_ID = 4102
        private const val PROGRESS_POLL_MS = 250L
        private const val WAKE_LOCK_TIMEOUT_MS = 10 * 60 * 1000L
    }
}
