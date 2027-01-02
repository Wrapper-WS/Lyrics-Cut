package com.example.media

import android.Manifest
import android.app.AlarmManager
import android.app.NotificationChannel
import android.app.NotificationManager
import android.app.PendingIntent
import android.content.BroadcastReceiver
import android.content.ClipData
import android.content.ClipboardManager
import android.content.Context
import android.content.Intent
import android.content.pm.PackageManager
import android.net.Uri
import android.os.Build
import android.provider.Settings
import android.util.Log
import androidx.core.app.NotificationCompat
import androidx.core.content.ContextCompat
import com.example.MainActivity
import com.example.R
import com.example.data.LyricCutDatabase
import com.example.data.ProjectRepository
import com.example.data.VideoProject
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import java.text.SimpleDateFormat
import java.util.Calendar
import java.util.Date
import java.util.Locale

sealed interface ShareLaunchResult {
    data class OpenedShareSheet(val captionCopied: Boolean, val tiktokMissing: Boolean = false) : ShareLaunchResult
    data class OpenedTikTok(val captionCopied: Boolean) : ShareLaunchResult
    data object MissingVideoFile : ShareLaunchResult
}

data class ScheduleReminderOutcome(
    val triggerAtMs: Long,
    val isExact: Boolean
)

object PostReminderManager {
    private const val TAG = "PostReminderManager"
    const val CHANNEL_ID = "lyriccut_post_reminders"
    const val ACTION_TRIGGER_REMINDER = "com.example.lyriccut.action.TRIGGER_POST_REMINDER"
    const val ACTION_POST_FROM_REMINDER = "com.example.lyriccut.action.POST_FROM_REMINDER"
    const val EXTRA_PROJECT_ID = "extra_project_id"
    const val EXTRA_AUTO_OPEN_TIKTOK = "extra_auto_open_tiktok"

    private const val MISSED_WINDOW_MS = 24L * 60L * 60L * 1_000L
    private val TIKTOK_PACKAGES = listOf("com.zhiliaoapp.musically", "com.ss.android.ugc.trill")

    fun ensureChannel(context: Context) {
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) {
            val channel = NotificationChannel(
                CHANNEL_ID,
                context.getString(R.string.post_reminder_channel_name),
                NotificationManager.IMPORTANCE_HIGH
            ).apply {
                description = context.getString(R.string.post_reminder_channel_desc)
            }
            val nm = context.getSystemService(Context.NOTIFICATION_SERVICE) as NotificationManager
            nm.createNotificationChannel(channel)
        }
    }

    fun hasNotificationPermission(context: Context): Boolean {
        if (Build.VERSION.SDK_INT < Build.VERSION_CODES.TIRAMISU) return true
        return ContextCompat.checkSelfPermission(
            context,
            Manifest.permission.POST_NOTIFICATIONS
        ) == PackageManager.PERMISSION_GRANTED
    }

    fun canScheduleExactAlarms(context: Context): Boolean {
        if (Build.VERSION.SDK_INT < Build.VERSION_CODES.S) return true
        val am = context.getSystemService(Context.ALARM_SERVICE) as? AlarmManager ?: return false
        return am.canScheduleExactAlarms()
    }

    fun buildExactAlarmSettingsIntent(context: Context): Intent? {
        if (Build.VERSION.SDK_INT < Build.VERSION_CODES.S) return null
        return Intent(Settings.ACTION_REQUEST_SCHEDULE_EXACT_ALARM).apply {
            data = Uri.parse("package:${context.packageName}")
            addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
        }
    }

    fun copyCaptionToClipboard(context: Context, caption: String): Boolean {
        val clean = caption.trim()
        if (clean.isEmpty()) return false
        val clipboard = context.getSystemService(Context.CLIPBOARD_SERVICE) as? ClipboardManager ?: return false
        return runCatching {
            clipboard.setPrimaryClip(ClipData.newPlainText("LyricCut caption", clean))
            true
        }.getOrDefault(false)
    }

    fun findInstalledTikTokPackage(context: Context): String? {
        val pm = context.packageManager
        return TIKTOK_PACKAGES.firstOrNull { pkg ->
            runCatching {
                val probe = Intent(Intent.ACTION_SEND).apply {
                    type = "video/mp4"
                    setPackage(pkg)
                }
                pm.resolveActivity(probe, PackageManager.MATCH_DEFAULT_ONLY) != null
            }.getOrDefault(false)
        }
    }

    /**
     * Copies the caption (if provided) and launches either TikTok directly (with share-sheet fallback
     * if TikTok is not installed) or the Android share sheet via FileProvider.
     */
    fun shareVideo(
        context: Context,
        project: VideoProject,
        overrideShareUri: Uri? = null,
        preferTikTok: Boolean = false
    ): ShareLaunchResult {
        val uri = overrideShareUri ?: VideoExporter.resolveShareUri(context, project)
            ?: return ShareLaunchResult.MissingVideoFile

        val caption = project.caption.trim()
        val captionCopied = copyCaptionToClipboard(context, caption)

        val baseIntent = Intent(Intent.ACTION_SEND).apply {
            type = "video/mp4"
            putExtra(Intent.EXTRA_STREAM, uri)
            putExtra(Intent.EXTRA_TITLE, project.title)
            if (caption.isNotEmpty()) {
                putExtra(Intent.EXTRA_TEXT, caption)
            }
            clipData = ClipData.newUri(context.contentResolver, project.title, uri)
            addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION)
            addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
        }

        if (preferTikTok) {
            val tiktokPkg = findInstalledTikTokPackage(context)
            if (tiktokPkg != null) {
                val tiktokIntent = Intent(baseIntent).apply {
                    setPackage(tiktokPkg)
                }
                val launched = runCatching {
                    context.grantUriPermission(tiktokPkg, uri, Intent.FLAG_GRANT_READ_URI_PERMISSION)
                    context.startActivity(tiktokIntent)
                    true
                }.getOrDefault(false)
                if (launched) {
                    return ShareLaunchResult.OpenedTikTok(captionCopied = captionCopied)
                }
            }
            // Fall back to the Android share sheet if TikTok is unavailable or launch failed
            val chooser = Intent.createChooser(baseIntent, context.getString(R.string.post_share_chooser_title)).apply {
                addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
                addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION)
            }
            context.startActivity(chooser)
            return ShareLaunchResult.OpenedShareSheet(captionCopied = captionCopied, tiktokMissing = true)
        }

        val chooser = Intent.createChooser(baseIntent, context.getString(R.string.post_share_chooser_title)).apply {
            addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
            addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION)
        }
        context.startActivity(chooser)
        return ShareLaunchResult.OpenedShareSheet(captionCopied = captionCopied, tiktokMissing = false)
    }

    fun scheduleReminder(
        context: Context,
        projectId: String,
        triggerAtMs: Long
    ): ScheduleReminderOutcome {
        val alarmManager = context.getSystemService(Context.ALARM_SERVICE) as AlarmManager
        val pendingIntent = buildAlarmPendingIntent(context, projectId)
        val exactAllowed = canScheduleExactAlarms(context)

        val scheduledExact = if (exactAllowed) {
            runCatching {
                alarmManager.setExactAndAllowWhileIdle(
                    AlarmManager.RTC_WAKEUP,
                    triggerAtMs,
                    pendingIntent
                )
                true
            }.getOrElse { err ->
                Log.w(TAG, "Exact alarm denied, falling back to inexact alarm", err)
                alarmManager.setAndAllowWhileIdle(
                    AlarmManager.RTC_WAKEUP,
                    triggerAtMs,
                    pendingIntent
                )
                false
            }
        } else {
            alarmManager.setAndAllowWhileIdle(
                AlarmManager.RTC_WAKEUP,
                triggerAtMs,
                pendingIntent
            )
            false
        }

        return ScheduleReminderOutcome(triggerAtMs = triggerAtMs, isExact = scheduledExact)
    }

    fun cancelReminder(context: Context, projectId: String) {
        val alarmManager = context.getSystemService(Context.ALARM_SERVICE) as? AlarmManager
        alarmManager?.cancel(buildAlarmPendingIntent(context, projectId))
        dismissNotification(context, projectId)
    }

    fun dismissNotification(context: Context, projectId: String) {
        val nm = context.getSystemService(Context.NOTIFICATION_SERVICE) as? NotificationManager
        nm?.cancel(notificationIdFor(projectId))
    }

    fun showReminderNotification(context: Context, project: VideoProject) {
        if (!hasNotificationPermission(context)) {
            Log.w(TAG, "Skipping reminder notification — POST_NOTIFICATIONS not granted")
            return
        }
        ensureChannel(context)

        val openIntent = Intent(context, MainActivity::class.java).apply {
            action = ACTION_POST_FROM_REMINDER
            putExtra(EXTRA_PROJECT_ID, project.id)
            putExtra(EXTRA_AUTO_OPEN_TIKTOK, true)
            flags = Intent.FLAG_ACTIVITY_NEW_TASK or
                Intent.FLAG_ACTIVITY_SINGLE_TOP or
                Intent.FLAG_ACTIVITY_CLEAR_TOP
        }

        val reqCode = requestCodeFor(project.id)
        val pendingOpen = PendingIntent.getActivity(
            context,
            reqCode + 1,
            openIntent,
            PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE
        )

        val body = if (project.caption.isNotBlank()) {
            context.getString(R.string.post_reminder_notif_body_caption, project.title)
        } else {
            context.getString(R.string.post_reminder_notif_body, project.title)
        }

        val notification = NotificationCompat.Builder(context, CHANNEL_ID)
            .setSmallIcon(R.drawable.ic_launcher_foreground)
            .setContentTitle(context.getString(R.string.post_reminder_notif_title))
            .setContentText(body)
            .setPriority(NotificationCompat.PRIORITY_HIGH)
            .setCategory(NotificationCompat.CATEGORY_REMINDER)
            .setAutoCancel(true)
            .setContentIntent(pendingOpen)
            .addAction(
                0,
                context.getString(R.string.post_reminder_action_tiktok),
                pendingOpen
            )
            .build()

        val nm = context.getSystemService(Context.NOTIFICATION_SERVICE) as NotificationManager
        runCatching { nm.notify(notificationIdFor(project.id), notification) }
    }

    suspend fun rescheduleAllReminders(context: Context, nowMs: Long = System.currentTimeMillis()) {
        val repository = ProjectRepository(LyricCutDatabase.getInstance(context).projectDao())
        val activeIds = activeNotificationIds(context)
        val projects = repository.getProjectsWithReminders()
        for (project in projects) {
            val reminderAt = project.reminderAtMs ?: continue
            when {
                reminderAt > nowMs -> {
                    scheduleReminder(context, project.id, reminderAt)
                }
                nowMs - reminderAt <= MISSED_WINDOW_MS && notificationIdFor(project.id) !in activeIds -> {
                    showReminderNotification(context, project)
                }
            }
        }
    }

    private fun activeNotificationIds(context: Context): Set<Int> {
        val nm = context.getSystemService(Context.NOTIFICATION_SERVICE) as? NotificationManager ?: return emptySet()
        return runCatching { nm.activeNotifications.map { it.id }.toSet() }.getOrDefault(emptySet())
    }

    private fun buildAlarmPendingIntent(context: Context, projectId: String): PendingIntent {
        val intent = Intent(context, PostReminderReceiver::class.java).apply {
            action = ACTION_TRIGGER_REMINDER
            putExtra(EXTRA_PROJECT_ID, projectId)
        }
        return PendingIntent.getBroadcast(
            context,
            requestCodeFor(projectId),
            intent,
            PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE
        )
    }

    internal fun requestCodeFor(projectId: String): Int =
        10_000 + ((projectId.hashCode() and 0x7FFFFFFF) % 40_000) * 2

    internal fun notificationIdFor(projectId: String): Int =
        5_200 + ((projectId.hashCode() and 0x7FFFFFFF) % 10_000)

    fun formatReminderDateTime(timestampMs: Long, nowMs: Long = System.currentTimeMillis()): String {
        val calNow = Calendar.getInstance().apply { timeInMillis = nowMs }
        val calTarget = Calendar.getInstance().apply { timeInMillis = timestampMs }
        val timeFmt = SimpleDateFormat("h:mm a", Locale.getDefault())
        val timePart = timeFmt.format(Date(timestampMs))

        val isSameDay = calNow.get(Calendar.YEAR) == calTarget.get(Calendar.YEAR) &&
            calNow.get(Calendar.DAY_OF_YEAR) == calTarget.get(Calendar.DAY_OF_YEAR)
        if (isSameDay) return "Today, $timePart"

        val calTomorrow = Calendar.getInstance().apply {
            timeInMillis = nowMs
            add(Calendar.DAY_OF_YEAR, 1)
        }
        val isTomorrow = calTomorrow.get(Calendar.YEAR) == calTarget.get(Calendar.YEAR) &&
            calTomorrow.get(Calendar.DAY_OF_YEAR) == calTarget.get(Calendar.DAY_OF_YEAR)
        if (isTomorrow) return "Tomorrow, $timePart"

        val dateFmt = SimpleDateFormat("EEE, MMM d", Locale.getDefault())
        return "${dateFmt.format(Date(timestampMs))}, $timePart"
    }
}

class PostReminderReceiver : BroadcastReceiver() {
    override fun onReceive(context: Context, intent: Intent) {
        if (intent.action != PostReminderManager.ACTION_TRIGGER_REMINDER) return
        val projectId = intent.getStringExtra(PostReminderManager.EXTRA_PROJECT_ID) ?: return
        val pendingResult = goAsync()
        val appContext = context.applicationContext
        CoroutineScope(Dispatchers.IO).launch {
            try {
                val repo = ProjectRepository(LyricCutDatabase.getInstance(appContext).projectDao())
                val project = repo.getProject(projectId)
                if (project != null && project.reminderAtMs != null) {
                    PostReminderManager.showReminderNotification(appContext, project)
                }
            } catch (e: Exception) {
                Log.e("PostReminderReceiver", "Failed to show post reminder notification", e)
            } finally {
                pendingResult.finish()
            }
        }
    }
}

class ReminderBootReceiver : BroadcastReceiver() {
    override fun onReceive(context: Context, intent: Intent) {
        val action = intent.action ?: return
        if (
            action != Intent.ACTION_BOOT_COMPLETED &&
            action != Intent.ACTION_MY_PACKAGE_REPLACED &&
            action != Intent.ACTION_TIME_CHANGED &&
            action != Intent.ACTION_TIMEZONE_CHANGED
        ) {
            return
        }
        val pendingResult = goAsync()
        val appContext = context.applicationContext
        CoroutineScope(Dispatchers.IO).launch {
            try {
                PostReminderManager.rescheduleAllReminders(appContext)
            } catch (e: Exception) {
                Log.e("ReminderBootReceiver", "Failed to reschedule reminders", e)
            } finally {
                pendingResult.finish()
            }
        }
    }
}
