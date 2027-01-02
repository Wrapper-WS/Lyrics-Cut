package com.example.ui.screens

import android.Manifest
import android.content.pm.PackageManager
import android.os.Build
import android.widget.Toast
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.outlined.Alarm
import androidx.compose.material.icons.outlined.CheckCircle
import androidx.compose.material.icons.outlined.Close
import androidx.compose.material.icons.outlined.CloudUpload
import androidx.compose.material.icons.outlined.NotificationsActive
import androidx.compose.material.icons.outlined.Share
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.DatePicker
import androidx.compose.material3.DatePickerDefaults
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.OutlinedTextFieldDefaults
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.TimePicker
import androidx.compose.material3.TimePickerDefaults
import androidx.compose.material3.rememberDatePickerState
import androidx.compose.material3.rememberTimePickerState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableLongStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.window.Dialog
import androidx.compose.ui.window.DialogProperties
import androidx.core.content.ContextCompat
import com.example.R
import com.example.data.VideoProject
import com.example.media.PostReminderManager
import com.example.ui.components.PillPrimaryButton
import com.example.ui.theme.LyricAccent
import com.example.ui.theme.LyricAccentSoft
import com.example.ui.theme.LyricDivider
import com.example.ui.theme.LyricError
import com.example.ui.theme.LyricSurface
import com.example.ui.theme.LyricSurfaceSubtle
import com.example.ui.theme.LyricTextPrimary
import com.example.ui.theme.LyricTextSecondary
import com.example.ui.theme.LyricTextStyles
import java.util.Calendar
import java.util.TimeZone

private enum class ReminderSetupStep {
    NONE,
    ASK_NOTIFICATION,
    ASK_EXACT_ALARM,
    PICK_DATE_TIME
}

/**
 * Shared post-export / finished-video controls:
 * saved caption field + "Share now" + "Remind me to post" + "Done".
 */
@Composable
fun PostVideoActionsContent(
    title: String,
    subtitle: String,
    initialCaption: String,
    reminderAtMs: Long?,
    showCheckIcon: Boolean,
    captionKey: Any = Unit,
    onCaptionChange: (String) -> Unit,
    onShareNow: (String) -> Unit,
    onRemindClick: (String) -> Unit,
    onCancelReminder: () -> Unit,
    onDone: (String) -> Unit,
    youtubeButtonLabel: String? = null,
    onScheduleYouTube: ((String) -> Unit)? = null
) {
    var caption by remember(captionKey) { mutableStateOf(initialCaption) }
    val nowMs = remember { System.currentTimeMillis() }

    Column(
        horizontalAlignment = Alignment.CenterHorizontally,
        modifier = Modifier
            .fillMaxWidth()
            .verticalScroll(rememberScrollState())
    ) {
        if (showCheckIcon) {
            Icon(
                imageVector = Icons.Outlined.CheckCircle,
                contentDescription = null,
                tint = LyricAccent,
                modifier = Modifier.size(44.dp)
            )
            Spacer(modifier = Modifier.height(10.dp))
        }
        Text(
            text = title,
            style = LyricTextStyles.screenHeading,
            color = LyricTextPrimary,
            textAlign = TextAlign.Center,
            maxLines = 2,
            overflow = TextOverflow.Ellipsis
        )
        Spacer(modifier = Modifier.height(6.dp))
        Text(
            text = subtitle,
            style = LyricTextStyles.helpText,
            color = LyricTextSecondary,
            textAlign = TextAlign.Center
        )
        Spacer(modifier = Modifier.height(16.dp))

        // Caption saved once with this video
        OutlinedTextField(
            value = caption,
            onValueChange = { next ->
                caption = next
                onCaptionChange(next)
            },
            label = { Text(stringResource(R.string.post_caption_label), style = LyricTextStyles.smallRegular) },
            placeholder = {
                Text(
                    stringResource(R.string.post_caption_hint),
                    style = LyricTextStyles.uiRegular,
                    color = LyricTextSecondary
                )
            },
            supportingText = {
                Text(
                    stringResource(R.string.post_caption_helper),
                    style = LyricTextStyles.smallRegular,
                    color = LyricTextSecondary
                )
            },
            minLines = 2,
            maxLines = 4,
            textStyle = LyricTextStyles.uiRegular.copy(color = LyricTextPrimary),
            shape = RoundedCornerShape(16.dp),
            colors = OutlinedTextFieldDefaults.colors(
                focusedBorderColor = LyricAccent,
                unfocusedBorderColor = LyricDivider,
                focusedContainerColor = LyricSurfaceSubtle,
                unfocusedContainerColor = LyricSurfaceSubtle
            ),
            modifier = Modifier
                .fillMaxWidth()
                .testTag("post_caption_input")
        )

        if (reminderAtMs != null) {
            Spacer(modifier = Modifier.height(10.dp))
            val formatted = PostReminderManager.formatReminderDateTime(reminderAtMs, nowMs)
            Surface(
                shape = RoundedCornerShape(14.dp),
                color = LyricAccentSoft,
                modifier = Modifier.fillMaxWidth()
            ) {
                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(start = 12.dp, end = 4.dp, top = 4.dp, bottom = 4.dp)
                ) {
                    Icon(
                        imageVector = Icons.Outlined.Alarm,
                        contentDescription = null,
                        tint = LyricAccent,
                        modifier = Modifier.size(18.dp)
                    )
                    Spacer(modifier = Modifier.width(8.dp))
                    Text(
                        text = if (reminderAtMs > nowMs) {
                            stringResource(R.string.post_reminder_set_label, formatted)
                        } else {
                            stringResource(R.string.post_reminder_passed_label, formatted)
                        },
                        style = LyricTextStyles.smallRegular,
                        color = LyricTextPrimary,
                        maxLines = 2,
                        overflow = TextOverflow.Ellipsis,
                        modifier = Modifier.weight(1f)
                    )
                    IconButton(
                        onClick = onCancelReminder,
                        modifier = Modifier.testTag("post_cancel_reminder_button")
                    ) {
                        Icon(
                            imageVector = Icons.Outlined.Close,
                            contentDescription = stringResource(R.string.trim_cancel_reminder),
                            tint = LyricTextSecondary,
                            modifier = Modifier.size(18.dp)
                        )
                    }
                }
            }
        }

        Spacer(modifier = Modifier.height(18.dp))

        // Choice 1: Share now
        PillPrimaryButton(
            text = stringResource(R.string.trim_share),
            onClick = { onShareNow(caption) },
            testTag = "export_share_button",
            modifier = Modifier.fillMaxWidth()
        )

        Spacer(modifier = Modifier.height(10.dp))

        // Choice 2: Remind me to post (or Change reminder)
        OutlinedButton(
            onClick = { onRemindClick(caption) },
            shape = RoundedCornerShape(50),
            border = BorderStroke(1.5.dp, LyricAccent),
            colors = ButtonDefaults.outlinedButtonColors(contentColor = LyricAccent),
            modifier = Modifier
                .fillMaxWidth()
                .height(52.dp)
                .testTag("export_remind_button")
        ) {
            Icon(
                imageVector = Icons.Outlined.Alarm,
                contentDescription = null,
                modifier = Modifier.size(18.dp)
            )
            Spacer(modifier = Modifier.width(8.dp))
            Text(
                text = if (reminderAtMs != null) {
                    stringResource(R.string.trim_change_reminder)
                } else {
                    stringResource(R.string.trim_remind)
                },
                style = LyricTextStyles.uiSemiBold
            )
        }

        if (onScheduleYouTube != null) {
            Spacer(modifier = Modifier.height(10.dp))
            OutlinedButton(
                onClick = { onScheduleYouTube(caption) },
                shape = RoundedCornerShape(50),
                border = BorderStroke(1.5.dp, LyricDivider),
                colors = ButtonDefaults.outlinedButtonColors(contentColor = LyricTextPrimary),
                modifier = Modifier
                    .fillMaxWidth()
                    .height(50.dp)
                    .testTag("export_youtube_button")
            ) {
                Icon(
                    imageVector = Icons.Outlined.CloudUpload,
                    contentDescription = null,
                    tint = LyricAccent,
                    modifier = Modifier.size(18.dp)
                )
                Spacer(modifier = Modifier.width(8.dp))
                Text(
                    text = youtubeButtonLabel ?: stringResource(R.string.yt_action_schedule),
                    style = LyricTextStyles.uiSemiBold,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis
                )
            }
        }

        Spacer(modifier = Modifier.height(6.dp))

        // Choice 3: Done
        TextButton(
            onClick = { onDone(caption) },
            colors = ButtonDefaults.textButtonColors(contentColor = LyricTextSecondary),
            modifier = Modifier
                .height(48.dp)
                .testTag("export_done_button")
        ) {
            Text(
                text = stringResource(R.string.trim_done),
                style = LyricTextStyles.uiMedium
            )
        }
    }
}

/**
 * Full self-contained dialog for finished videos in My videos, including the
 * caption box, "Share now", "Remind me to post", "Done", and the permission + date/time pickers.
 */
@Composable
fun FinishedVideoPostDialog(
    project: VideoProject,
    alarmResumeTick: Int,
    onCaptionChange: (String) -> Unit,
    onShareNow: (VideoProject, String) -> Unit,
    onSaveReminder: (VideoProject, Long) -> Unit,
    onCancelReminder: (VideoProject) -> Unit,
    onDismiss: () -> Unit,
    youtubeButtonLabel: String? = null,
    onScheduleYouTube: ((VideoProject, String) -> Unit)? = null
) {
    val context = LocalContext.current
    var setupStep by remember { mutableStateOf(ReminderSetupStep.NONE) }
    var draftCaption by remember(project.id) { mutableStateOf(project.caption) }

    val advanceAfterNotifGranted = {
        setupStep = if (PostReminderManager.canScheduleExactAlarms(context)) {
            ReminderSetupStep.PICK_DATE_TIME
        } else {
            ReminderSetupStep.ASK_EXACT_ALARM
        }
    }

    val notifLauncher = rememberLauncherForActivityResult(
        ActivityResultContracts.RequestPermission()
    ) { granted ->
        if (granted) {
            advanceAfterNotifGranted()
        } else {
            setupStep = ReminderSetupStep.NONE
            Toast.makeText(
                context,
                context.getString(R.string.post_perm_notif_blocked),
                Toast.LENGTH_LONG
            ).show()
        }
    }

    // If user opened system alarm settings and returned, move smoothly into the picker
    LaunchedEffect(alarmResumeTick) {
        if (setupStep == ReminderSetupStep.ASK_EXACT_ALARM && alarmResumeTick > 0) {
            setupStep = ReminderSetupStep.PICK_DATE_TIME
        }
    }

    when (setupStep) {
        ReminderSetupStep.NONE -> {
            Dialog(onDismissRequest = {
                onCaptionChange(draftCaption)
                onDismiss()
            }) {
                Surface(
                    shape = RoundedCornerShape(28.dp),
                    color = LyricSurface,
                    modifier = Modifier.fillMaxWidth()
                ) {
                    Column(modifier = Modifier.padding(24.dp)) {
                        PostVideoActionsContent(
                            title = project.title,
                            subtitle = stringResource(R.string.post_finished_subtitle),
                            initialCaption = project.caption,
                            reminderAtMs = project.reminderAtMs,
                            showCheckIcon = false,
                            onCaptionChange = {
                                draftCaption = it
                                onCaptionChange(it)
                            },
                            onShareNow = { cap ->
                                draftCaption = cap
                                onCaptionChange(cap)
                                onShareNow(project.copy(caption = cap), cap)
                            },
                            onRemindClick = { cap ->
                                draftCaption = cap
                                onCaptionChange(cap)
                                setupStep = when {
                                    !PostReminderManager.hasNotificationPermission(context) ->
                                        ReminderSetupStep.ASK_NOTIFICATION
                                    !PostReminderManager.canScheduleExactAlarms(context) ->
                                        ReminderSetupStep.ASK_EXACT_ALARM
                                    else -> ReminderSetupStep.PICK_DATE_TIME
                                }
                            },
                            onCancelReminder = { onCancelReminder(project) },
                            onDone = { cap ->
                                onCaptionChange(cap)
                                onDismiss()
                            },
                            youtubeButtonLabel = youtubeButtonLabel,
                            onScheduleYouTube = onScheduleYouTube?.let { callback ->
                                { cap ->
                                    draftCaption = cap
                                    onCaptionChange(cap)
                                    callback(project.copy(caption = cap), cap)
                                }
                            }
                        )
                    }
                }
            }
        }

        ReminderSetupStep.ASK_NOTIFICATION -> {
            ReminderPermissionDialog(
                title = stringResource(R.string.post_perm_notif_title),
                body = stringResource(R.string.post_perm_notif_body),
                primaryLabel = stringResource(R.string.post_perm_notif_allow),
                secondaryLabel = stringResource(R.string.post_perm_not_now),
                onPrimary = {
                    if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU &&
                        ContextCompat.checkSelfPermission(
                            context,
                            Manifest.permission.POST_NOTIFICATIONS
                        ) != PackageManager.PERMISSION_GRANTED
                    ) {
                        notifLauncher.launch(Manifest.permission.POST_NOTIFICATIONS)
                    } else {
                        advanceAfterNotifGranted()
                    }
                },
                onSecondary = { setupStep = ReminderSetupStep.NONE }
            )
        }

        ReminderSetupStep.ASK_EXACT_ALARM -> {
            ReminderPermissionDialog(
                title = stringResource(R.string.post_perm_alarm_title),
                body = stringResource(R.string.post_perm_alarm_body),
                primaryLabel = stringResource(R.string.post_perm_alarm_allow),
                secondaryLabel = stringResource(R.string.post_perm_alarm_skip),
                onPrimary = {
                    val settingsIntent = PostReminderManager.buildExactAlarmSettingsIntent(context)
                    if (settingsIntent != null) {
                        runCatching { context.startActivity(settingsIntent) }
                    } else {
                        setupStep = ReminderSetupStep.PICK_DATE_TIME
                    }
                },
                onSecondary = { setupStep = ReminderSetupStep.PICK_DATE_TIME }
            )
        }

        ReminderSetupStep.PICK_DATE_TIME -> {
            ReminderDateTimeDialog(
                initialReminderMs = project.reminderAtMs,
                onSave = { triggerAtMs ->
                    setupStep = ReminderSetupStep.NONE
                    onSaveReminder(project.copy(caption = draftCaption), triggerAtMs)
                },
                onRemove = if (project.reminderAtMs != null) {
                    {
                        setupStep = ReminderSetupStep.NONE
                        onCancelReminder(project)
                    }
                } else null,
                onDismiss = { setupStep = ReminderSetupStep.NONE }
            )
        }
    }
}

/**
 * Coordinates the plain-word notification/alarm permission flow and date/time picker
 * for any caller (e.g., the Trim screen's post-export dialog).
 */
@Composable
fun ReminderFlowHost(
    active: Boolean,
    initialReminderMs: Long?,
    alarmResumeTick: Int,
    onSaveReminder: (Long) -> Unit,
    onRemoveReminder: (() -> Unit)?,
    onClose: () -> Unit
) {
    if (!active) return
    val context = LocalContext.current

    var step by remember(active) {
        mutableStateOf(
            when {
                !PostReminderManager.hasNotificationPermission(context) -> ReminderSetupStep.ASK_NOTIFICATION
                !PostReminderManager.canScheduleExactAlarms(context) -> ReminderSetupStep.ASK_EXACT_ALARM
                else -> ReminderSetupStep.PICK_DATE_TIME
            }
        )
    }

    val advanceAfterNotif = {
        step = if (PostReminderManager.canScheduleExactAlarms(context)) {
            ReminderSetupStep.PICK_DATE_TIME
        } else {
            ReminderSetupStep.ASK_EXACT_ALARM
        }
    }

    val notifLauncher = rememberLauncherForActivityResult(
        ActivityResultContracts.RequestPermission()
    ) { granted ->
        if (granted) {
            advanceAfterNotif()
        } else {
            Toast.makeText(
                context,
                context.getString(R.string.post_perm_notif_blocked),
                Toast.LENGTH_LONG
            ).show()
            onClose()
        }
    }

    LaunchedEffect(alarmResumeTick) {
        if (step == ReminderSetupStep.ASK_EXACT_ALARM && alarmResumeTick > 0) {
            step = ReminderSetupStep.PICK_DATE_TIME
        }
    }

    when (step) {
        ReminderSetupStep.ASK_NOTIFICATION -> {
            ReminderPermissionDialog(
                title = stringResource(R.string.post_perm_notif_title),
                body = stringResource(R.string.post_perm_notif_body),
                primaryLabel = stringResource(R.string.post_perm_notif_allow),
                secondaryLabel = stringResource(R.string.post_perm_not_now),
                onPrimary = {
                    if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU &&
                        ContextCompat.checkSelfPermission(
                            context,
                            Manifest.permission.POST_NOTIFICATIONS
                        ) != PackageManager.PERMISSION_GRANTED
                    ) {
                        notifLauncher.launch(Manifest.permission.POST_NOTIFICATIONS)
                    } else {
                        advanceAfterNotif()
                    }
                },
                onSecondary = onClose
            )
        }

        ReminderSetupStep.ASK_EXACT_ALARM -> {
            ReminderPermissionDialog(
                title = stringResource(R.string.post_perm_alarm_title),
                body = stringResource(R.string.post_perm_alarm_body),
                primaryLabel = stringResource(R.string.post_perm_alarm_allow),
                secondaryLabel = stringResource(R.string.post_perm_alarm_skip),
                onPrimary = {
                    val intent = PostReminderManager.buildExactAlarmSettingsIntent(context)
                    if (intent != null) {
                        runCatching { context.startActivity(intent) }
                    } else {
                        step = ReminderSetupStep.PICK_DATE_TIME
                    }
                },
                onSecondary = { step = ReminderSetupStep.PICK_DATE_TIME }
            )
        }

        ReminderSetupStep.PICK_DATE_TIME -> {
            ReminderDateTimeDialog(
                initialReminderMs = initialReminderMs,
                onSave = { ms ->
                    onSaveReminder(ms)
                    onClose()
                },
                onRemove = onRemoveReminder?.let { remove ->
                    {
                        remove()
                        onClose()
                    }
                },
                onDismiss = onClose
            )
        }

        ReminderSetupStep.NONE -> onClose()
    }
}

@Composable
fun ReminderPermissionDialog(
    title: String,
    body: String,
    primaryLabel: String,
    secondaryLabel: String,
    onPrimary: () -> Unit,
    onSecondary: () -> Unit
) {
    Dialog(onDismissRequest = onSecondary) {
        Surface(
            shape = RoundedCornerShape(28.dp),
            color = LyricSurface,
            modifier = Modifier.fillMaxWidth()
        ) {
            Column(
                horizontalAlignment = Alignment.CenterHorizontally,
                modifier = Modifier.padding(24.dp)
            ) {
                Icon(
                    imageVector = Icons.Outlined.NotificationsActive,
                    contentDescription = null,
                    tint = LyricAccent,
                    modifier = Modifier.size(40.dp)
                )
                Spacer(modifier = Modifier.height(12.dp))
                Text(
                    text = title,
                    style = LyricTextStyles.screenHeading,
                    color = LyricTextPrimary,
                    textAlign = TextAlign.Center
                )
                Spacer(modifier = Modifier.height(10.dp))
                Text(
                    text = body,
                    style = LyricTextStyles.helpText,
                    color = LyricTextSecondary,
                    textAlign = TextAlign.Center
                )
                Spacer(modifier = Modifier.height(20.dp))
                PillPrimaryButton(
                    text = primaryLabel,
                    onClick = onPrimary,
                    testTag = "reminder_perm_allow_button",
                    modifier = Modifier.fillMaxWidth()
                )
                Spacer(modifier = Modifier.height(6.dp))
                TextButton(
                    onClick = onSecondary,
                    colors = ButtonDefaults.textButtonColors(contentColor = LyricTextSecondary),
                    modifier = Modifier
                        .height(48.dp)
                        .testTag("reminder_perm_skip_button")
                ) {
                    Text(text = secondaryLabel, style = LyricTextStyles.uiMedium)
                }
            }
        }
    }
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun ReminderDateTimeDialog(
    initialReminderMs: Long?,
    onSave: (Long) -> Unit,
    onRemove: (() -> Unit)?,
    onDismiss: () -> Unit
) {
    val defaultCal = remember(initialReminderMs) {
        Calendar.getInstance().apply {
            val base = initialReminderMs?.takeIf { it > System.currentTimeMillis() + 60_000L }
                ?: (System.currentTimeMillis() + 60 * 60 * 1_000L)
            timeInMillis = base
            set(Calendar.SECOND, 0)
            set(Calendar.MILLISECOND, 0)
        }
    }

    val initialUtcDateMillis = remember(defaultCal) {
        localCalendarToUtcDateMillis(defaultCal)
    }

    var isPickingTime by remember { mutableStateOf(false) }
    var pastTimeError by remember { mutableStateOf(false) }
    var quickSelectedMs by remember { mutableLongStateOf(0L) }

    val datePickerState = rememberDatePickerState(initialSelectedDateMillis = initialUtcDateMillis)
    val timePickerState = rememberTimePickerState(
        initialHour = defaultCal.get(Calendar.HOUR_OF_DAY),
        initialMinute = defaultCal.get(Calendar.MINUTE),
        is24Hour = false
    )

    Dialog(
        onDismissRequest = onDismiss,
        properties = DialogProperties(usePlatformDefaultWidth = false)
    ) {
        Surface(
            shape = RoundedCornerShape(28.dp),
            color = LyricSurface,
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = 16.dp)
                .heightIn(max = 680.dp)
        ) {
            Column(
                horizontalAlignment = Alignment.CenterHorizontally,
                modifier = Modifier
                    .padding(horizontal = 18.dp, vertical = 20.dp)
                    .verticalScroll(rememberScrollState())
            ) {
                Text(
                    text = stringResource(R.string.post_picker_title),
                    style = LyricTextStyles.screenHeading,
                    color = LyricTextPrimary,
                    textAlign = TextAlign.Center
                )
                Spacer(modifier = Modifier.height(4.dp))
                Text(
                    text = if (isPickingTime) {
                        stringResource(R.string.post_picker_time_step)
                    } else {
                        stringResource(R.string.post_picker_date_step)
                    },
                    style = LyricTextStyles.smallRegular,
                    color = LyricTextSecondary
                )

                Spacer(modifier = Modifier.height(12.dp))

                // One-tap quick presets
                Row(
                    horizontalArrangement = Arrangement.spacedBy(8.dp),
                    modifier = Modifier.fillMaxWidth()
                ) {
                    QuickTimeChip(
                        label = stringResource(R.string.post_picker_quick_1h),
                        onClick = {
                            val t = System.currentTimeMillis() + 60 * 60 * 1_000L
                            quickSelectedMs = t
                            onSave(t)
                        },
                        testTag = "reminder_quick_1h",
                        modifier = Modifier.weight(1f)
                    )
                    QuickTimeChip(
                        label = stringResource(R.string.post_picker_quick_tonight),
                        onClick = {
                            val cal = Calendar.getInstance().apply {
                                set(Calendar.HOUR_OF_DAY, 19)
                                set(Calendar.MINUTE, 0)
                                set(Calendar.SECOND, 0)
                                set(Calendar.MILLISECOND, 0)
                                if (timeInMillis <= System.currentTimeMillis() + 5 * 60 * 1_000L) {
                                    add(Calendar.DAY_OF_YEAR, 1)
                                }
                            }
                            quickSelectedMs = cal.timeInMillis
                            onSave(cal.timeInMillis)
                        },
                        testTag = "reminder_quick_tonight",
                        modifier = Modifier.weight(1f)
                    )
                    QuickTimeChip(
                        label = stringResource(R.string.post_picker_quick_tomorrow),
                        onClick = {
                            val cal = Calendar.getInstance().apply {
                                add(Calendar.DAY_OF_YEAR, 1)
                                set(Calendar.HOUR_OF_DAY, 10)
                                set(Calendar.MINUTE, 0)
                                set(Calendar.SECOND, 0)
                                set(Calendar.MILLISECOND, 0)
                            }
                            quickSelectedMs = cal.timeInMillis
                            onSave(cal.timeInMillis)
                        },
                        testTag = "reminder_quick_tomorrow",
                        modifier = Modifier.weight(1f)
                    )
                }

                Spacer(modifier = Modifier.height(12.dp))

                if (!isPickingTime) {
                    DatePicker(
                        state = datePickerState,
                        showModeToggle = false,
                        title = null,
                        headline = null,
                        colors = DatePickerDefaults.colors(
                            containerColor = LyricSurface,
                            selectedDayContainerColor = LyricAccent,
                            selectedDayContentColor = Color.White,
                            todayDateBorderColor = LyricAccent,
                            todayContentColor = LyricAccent
                        ),
                        modifier = Modifier.fillMaxWidth()
                    )
                } else {
                    Spacer(modifier = Modifier.height(8.dp))
                    TimePicker(
                        state = timePickerState,
                        colors = TimePickerDefaults.colors(
                            selectorColor = LyricAccent,
                            timeSelectorSelectedContainerColor = LyricAccentSoft,
                            timeSelectorSelectedContentColor = LyricAccent,
                            periodSelectorSelectedContainerColor = LyricAccentSoft,
                            periodSelectorSelectedContentColor = LyricAccent
                        )
                    )
                    if (pastTimeError) {
                        Spacer(modifier = Modifier.height(6.dp))
                        Text(
                            text = stringResource(R.string.post_picker_past_error),
                            style = LyricTextStyles.smallRegular,
                            color = LyricError
                        )
                    }
                    Spacer(modifier = Modifier.height(8.dp))
                }

                Spacer(modifier = Modifier.height(12.dp))

                if (!isPickingTime) {
                    PillPrimaryButton(
                        text = stringResource(R.string.post_picker_next_time),
                        onClick = {
                            pastTimeError = false
                            isPickingTime = true
                        },
                        testTag = "reminder_next_time_button",
                        modifier = Modifier.fillMaxWidth()
                    )
                } else {
                    PillPrimaryButton(
                        text = stringResource(R.string.post_picker_save),
                        onClick = {
                            val selectedDateUtc = datePickerState.selectedDateMillis ?: initialUtcDateMillis
                            val triggerMs = combineUtcDateAndLocalTime(
                                utcDateMillis = selectedDateUtc,
                                hourOfDay = timePickerState.hour,
                                minute = timePickerState.minute
                            )
                            if (triggerMs <= System.currentTimeMillis() + 15_000L) {
                                pastTimeError = true
                            } else {
                                pastTimeError = false
                                onSave(triggerMs)
                            }
                        },
                        testTag = "reminder_save_button",
                        modifier = Modifier.fillMaxWidth()
                    )
                    Spacer(modifier = Modifier.height(4.dp))
                    TextButton(
                        onClick = { isPickingTime = false },
                        colors = ButtonDefaults.textButtonColors(contentColor = LyricAccent),
                        modifier = Modifier.height(48.dp)
                    ) {
                        Text(stringResource(R.string.post_picker_back_date), style = LyricTextStyles.uiMedium)
                    }
                }

                Row(
                    horizontalArrangement = Arrangement.Center,
                    modifier = Modifier.fillMaxWidth()
                ) {
                    if (onRemove != null) {
                        TextButton(
                            onClick = onRemove,
                            colors = ButtonDefaults.textButtonColors(contentColor = LyricError),
                            modifier = Modifier
                                .height(48.dp)
                                .testTag("reminder_remove_button")
                        ) {
                            Text(stringResource(R.string.post_picker_remove), style = LyricTextStyles.uiRegular)
                        }
                        Spacer(modifier = Modifier.width(8.dp))
                    }
                    TextButton(
                        onClick = onDismiss,
                        colors = ButtonDefaults.textButtonColors(contentColor = LyricTextSecondary),
                        modifier = Modifier.height(48.dp)
                    ) {
                        Text(stringResource(R.string.fix_cancel), style = LyricTextStyles.uiRegular)
                    }
                }
            }
        }
    }
}

@Composable
private fun QuickTimeChip(
    label: String,
    onClick: () -> Unit,
    testTag: String,
    modifier: Modifier = Modifier
) {
    Surface(
        onClick = onClick,
        shape = RoundedCornerShape(50),
        color = LyricAccentSoft,
        modifier = modifier
            .height(48.dp)
            .testTag(testTag)
    ) {
        Row(
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.Center,
            modifier = Modifier.padding(horizontal = 8.dp)
        ) {
            Text(
                text = label,
                style = LyricTextStyles.smallRegular,
                color = LyricAccent,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis
            )
        }
    }
}

internal fun localCalendarToUtcDateMillis(localCal: Calendar): Long {
    return Calendar.getInstance(TimeZone.getTimeZone("UTC")).apply {
        clear()
        set(localCal.get(Calendar.YEAR), localCal.get(Calendar.MONTH), localCal.get(Calendar.DAY_OF_MONTH))
    }.timeInMillis
}

internal fun combineUtcDateAndLocalTime(
    utcDateMillis: Long,
    hourOfDay: Int,
    minute: Int
): Long {
    val utcCal = Calendar.getInstance(TimeZone.getTimeZone("UTC")).apply {
        timeInMillis = utcDateMillis
    }
    return Calendar.getInstance().apply {
        set(Calendar.YEAR, utcCal.get(Calendar.YEAR))
        set(Calendar.MONTH, utcCal.get(Calendar.MONTH))
        set(Calendar.DAY_OF_MONTH, utcCal.get(Calendar.DAY_OF_MONTH))
        set(Calendar.HOUR_OF_DAY, hourOfDay)
        set(Calendar.MINUTE, minute)
        set(Calendar.SECOND, 0)
        set(Calendar.MILLISECOND, 0)
    }.timeInMillis
}
