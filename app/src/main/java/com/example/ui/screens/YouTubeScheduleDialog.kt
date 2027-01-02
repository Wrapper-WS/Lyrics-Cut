package com.example.ui.screens

import android.content.Intent
import android.net.Uri
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.clickable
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
import androidx.compose.material.icons.outlined.CheckCircle
import androidx.compose.material.icons.outlined.CloudUpload
import androidx.compose.material.icons.outlined.ErrorOutline
import androidx.compose.material.icons.outlined.Lock
import androidx.compose.material.icons.outlined.Public
import androidx.compose.material.icons.outlined.Refresh
import androidx.compose.material.icons.outlined.Schedule
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.Icon
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.OutlinedTextFieldDefaults
import androidx.compose.material3.RadioButton
import androidx.compose.material3.RadioButtonDefaults
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableLongStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.window.Dialog
import androidx.compose.ui.window.DialogProperties
import com.example.R
import com.example.data.VideoProject
import com.example.data.YouTubeUploadStatus
import com.example.media.PostReminderManager
import com.example.ui.components.PillPrimaryButton
import com.example.ui.theme.LyricAccent
import com.example.ui.theme.LyricAccentSoft
import com.example.ui.theme.LyricDivider
import com.example.ui.theme.LyricError
import com.example.ui.theme.LyricErrorSoft
import com.example.ui.theme.LyricSurface
import com.example.ui.theme.LyricSurfaceSubtle
import com.example.ui.theme.LyricSwitchGreen
import com.example.ui.theme.LyricTextPrimary
import com.example.ui.theme.LyricTextSecondary
import com.example.ui.theme.LyricTextStyles
import com.example.youtube.YouTubeUploadClient
import java.util.Calendar

@Composable
fun YouTubeScheduleDialog(
    project: VideoProject,
    youtubeConnected: Boolean,
    youtubeAuthError: String?,
    isCheckingStatus: Boolean,
    onConnectYouTube: () -> Unit,
    onStartUpload: (title: String, description: String, madeForKids: Boolean, publishAtMs: Long?) -> Unit,
    onRetryUpload: () -> Unit,
    onCancelUpload: () -> Unit,
    onRefreshStatus: () -> Unit,
    onDismiss: () -> Unit
) {
    val context = LocalContext.current
    var showDatePicker by remember { mutableStateOf(false) }

    var title by remember(project.id) {
        mutableStateOf(project.youtubeTitle.ifBlank { project.title }.take(YouTubeUploadClient.MAX_TITLE_LENGTH))
    }
    var description by remember(project.id) {
        mutableStateOf(project.youtubeDescription.ifBlank { project.caption })
    }
    // User MUST explicitly choose Yes or No for Made for kids
    var madeForKids by remember(project.id) { mutableStateOf<Boolean?>(project.youtubeMadeForKids) }

    val defaultFutureMs = remember(project.id) {
        project.youtubePublishAtMs?.takeIf { it > System.currentTimeMillis() + 5 * 60_000L }
            ?: Calendar.getInstance().apply {
                add(Calendar.DAY_OF_YEAR, 1)
                set(Calendar.HOUR_OF_DAY, 10)
                set(Calendar.MINUTE, 0)
                set(Calendar.SECOND, 0)
                set(Calendar.MILLISECOND, 0)
            }.timeInMillis
    }
    var scheduledAtMs by remember(project.id) { mutableLongStateOf(defaultFutureMs) }
    var pastScheduleError by remember { mutableStateOf(false) }

    if (showDatePicker) {
        ReminderDateTimeDialog(
            initialReminderMs = scheduledAtMs,
            onSave = { pickedMs ->
                scheduledAtMs = pickedMs
                pastScheduleError = false
                showDatePicker = false
            },
            onRemove = null,
            onDismiss = { showDatePicker = false }
        )
        return
    }

    val status = project.youtubeUploadStatus
    val alreadyUploaded = !project.youtubeVideoId.isNullOrBlank()
    val isInFlight = status == YouTubeUploadStatus.UPLOADING || status == YouTubeUploadStatus.RETRYING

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
                .heightIn(max = 720.dp)
        ) {
            Column(
                modifier = Modifier
                    .padding(24.dp)
                    .verticalScroll(rememberScrollState()),
                horizontalAlignment = Alignment.CenterHorizontally
            ) {
                Text(
                    text = stringResource(R.string.yt_dialog_title),
                    style = LyricTextStyles.screenHeading,
                    color = LyricTextPrimary,
                    textAlign = TextAlign.Center
                )
                Spacer(modifier = Modifier.height(6.dp))
                Text(
                    text = stringResource(R.string.yt_dialog_subtitle),
                    style = LyricTextStyles.helpText,
                    color = LyricTextSecondary,
                    textAlign = TextAlign.Center
                )

                Spacer(modifier = Modifier.height(18.dp))

                when {
                    // Case 1: Already uploaded — NEVER allow uploading the same video twice
                    alreadyUploaded -> {
                        val truthStatus = status ?: YouTubeUploadStatus.PRIVATE
                        UploadedYouTubeStatusCard(
                            status = truthStatus,
                            detail = project.youtubeStatusDetail.orEmpty(),
                            publishAtMs = project.youtubePublishAtMs,
                            isChecking = isCheckingStatus,
                            onCheckStatus = onRefreshStatus,
                            onOpenYouTube = {
                                val videoId = project.youtubeVideoId ?: return@UploadedYouTubeStatusCard
                                val url = if (truthStatus == YouTubeUploadStatus.POSTED) {
                                    "https://youtu.be/$videoId"
                                } else {
                                    "https://studio.youtube.com/video/$videoId/edit"
                                }
                                runCatching {
                                    context.startActivity(Intent(Intent.ACTION_VIEW, Uri.parse(url)))
                                }
                            }
                        )
                        Spacer(modifier = Modifier.height(12.dp))
                        Text(
                            text = stringResource(R.string.yt_already_uploaded_note),
                            style = LyricTextStyles.smallRegular,
                            color = LyricTextSecondary,
                            textAlign = TextAlign.Center
                        )
                        Spacer(modifier = Modifier.height(12.dp))
                        TextButton(
                            onClick = onDismiss,
                            modifier = Modifier
                                .height(48.dp)
                                .testTag("yt_close_button")
                        ) {
                            Text(stringResource(R.string.trim_done), style = LyricTextStyles.uiMedium, color = LyricAccent)
                        }
                    }

                    // Case 2: Currently uploading / retrying in background
                    isInFlight -> {
                        Icon(
                            imageVector = Icons.Outlined.CloudUpload,
                            contentDescription = null,
                            tint = LyricAccent,
                            modifier = Modifier.size(44.dp)
                        )
                        Spacer(modifier = Modifier.height(10.dp))
                        Text(
                            text = if (status == YouTubeUploadStatus.RETRYING) {
                                stringResource(R.string.yt_retrying_title)
                            } else {
                                stringResource(R.string.yt_uploading_title)
                            },
                            style = LyricTextStyles.uiSemiBold,
                            color = LyricTextPrimary,
                            textAlign = TextAlign.Center
                        )
                        Spacer(modifier = Modifier.height(14.dp))
                        LinearProgressIndicator(
                            progress = { (project.youtubeUploadProgress.coerceIn(0, 100)) / 100f },
                            color = LyricAccent,
                            trackColor = LyricDivider,
                            modifier = Modifier
                                .fillMaxWidth()
                                .height(8.dp)
                                .clip(RoundedCornerShape(50))
                        )
                        Spacer(modifier = Modifier.height(8.dp))
                        Text(
                            text = stringResource(R.string.yt_uploading_progress, project.youtubeUploadProgress),
                            style = LyricTextStyles.smallMedium,
                            color = LyricAccent
                        )
                        project.youtubeErrorMessage?.takeIf { it.isNotBlank() }?.let { note ->
                            Spacer(modifier = Modifier.height(8.dp))
                            Text(
                                text = note,
                                style = LyricTextStyles.smallRegular,
                                color = LyricTextSecondary,
                                textAlign = TextAlign.Center
                            )
                        }
                        Spacer(modifier = Modifier.height(18.dp))
                        TextButton(
                            onClick = onCancelUpload,
                            colors = ButtonDefaults.textButtonColors(contentColor = LyricError),
                            modifier = Modifier
                                .height(48.dp)
                                .testTag("yt_cancel_upload_button")
                        ) {
                            Text(stringResource(R.string.yt_cancel_upload), style = LyricTextStyles.uiMedium)
                        }
                        TextButton(
                            onClick = onDismiss,
                            modifier = Modifier.height(48.dp)
                        ) {
                            Text(stringResource(R.string.trim_done), style = LyricTextStyles.uiRegular, color = LyricTextSecondary)
                        }
                    }

                    // Case 3: Not connected to YouTube yet
                    !youtubeConnected -> {
                        Surface(
                            shape = RoundedCornerShape(18.dp),
                            color = if (youtubeAuthError != null) LyricErrorSoft else LyricAccentSoft,
                            modifier = Modifier.fillMaxWidth()
                        ) {
                            Text(
                                text = youtubeAuthError ?: stringResource(R.string.yt_connect_first_note),
                                style = LyricTextStyles.helpText,
                                color = if (youtubeAuthError != null) LyricError else LyricTextPrimary,
                                modifier = Modifier.padding(16.dp),
                                textAlign = TextAlign.Center
                            )
                        }
                        Spacer(modifier = Modifier.height(18.dp))
                        PillPrimaryButton(
                            text = stringResource(R.string.yt_connect_button),
                            onClick = onConnectYouTube,
                            testTag = "yt_dialog_connect_button",
                            modifier = Modifier.fillMaxWidth()
                        )
                        Spacer(modifier = Modifier.height(6.dp))
                        TextButton(
                            onClick = onDismiss,
                            modifier = Modifier.height(48.dp)
                        ) {
                            Text(stringResource(R.string.fix_cancel), style = LyricTextStyles.uiRegular, color = LyricTextSecondary)
                        }
                    }

                    // Case 4: Ready to schedule / post now (or retry after a failed attempt)
                    else -> {
                        if (status == YouTubeUploadStatus.FAILED && !project.youtubeErrorMessage.isNullOrBlank()) {
                            Surface(
                                shape = RoundedCornerShape(16.dp),
                                color = LyricErrorSoft,
                                modifier = Modifier.fillMaxWidth()
                            ) {
                                Column(modifier = Modifier.padding(14.dp)) {
                                    Row(verticalAlignment = Alignment.CenterVertically) {
                                        Icon(
                                            imageVector = Icons.Outlined.ErrorOutline,
                                            contentDescription = null,
                                            tint = LyricError,
                                            modifier = Modifier.size(18.dp)
                                        )
                                        Spacer(modifier = Modifier.width(6.dp))
                                        Text(
                                            text = stringResource(R.string.yt_status_failed),
                                            style = LyricTextStyles.smallMedium,
                                            color = LyricError
                                        )
                                    }
                                    Spacer(modifier = Modifier.height(4.dp))
                                    Text(
                                        text = project.youtubeErrorMessage,
                                        style = LyricTextStyles.smallRegular,
                                        color = LyricTextPrimary
                                    )
                                }
                            }
                            Spacer(modifier = Modifier.height(12.dp))
                            PillPrimaryButton(
                                text = stringResource(R.string.yt_retry_upload),
                                onClick = onRetryUpload,
                                testTag = "yt_retry_upload_button",
                                modifier = Modifier.fillMaxWidth()
                            )
                            Spacer(modifier = Modifier.height(14.dp))
                        }

                        // Title
                        OutlinedTextField(
                            value = title,
                            onValueChange = { if (it.length <= YouTubeUploadClient.MAX_TITLE_LENGTH) title = it },
                            label = { Text(stringResource(R.string.yt_title_label), style = LyricTextStyles.smallRegular) },
                            placeholder = { Text(stringResource(R.string.yt_title_hint), style = LyricTextStyles.uiRegular) },
                            supportingText = {
                                Text(
                                    "${title.length}/${YouTubeUploadClient.MAX_TITLE_LENGTH}",
                                    style = LyricTextStyles.smallRegular,
                                    color = LyricTextSecondary
                                )
                            },
                            singleLine = true,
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
                                .testTag("yt_title_input")
                        )

                        Spacer(modifier = Modifier.height(10.dp))

                        // Description
                        OutlinedTextField(
                            value = description,
                            onValueChange = { if (it.length <= YouTubeUploadClient.MAX_DESCRIPTION_LENGTH) description = it },
                            label = { Text(stringResource(R.string.yt_description_label), style = LyricTextStyles.smallRegular) },
                            placeholder = { Text(stringResource(R.string.yt_description_hint), style = LyricTextStyles.uiRegular) },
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
                                .testTag("yt_description_input")
                        )

                        Spacer(modifier = Modifier.height(14.dp))

                        // Made for kids (REQUIRED explicit choice)
                        Column(modifier = Modifier.fillMaxWidth()) {
                            Text(
                                text = stringResource(R.string.yt_kids_label),
                                style = LyricTextStyles.uiSemiBold,
                                color = LyricTextPrimary
                            )
                            Spacer(modifier = Modifier.height(4.dp))
                            if (madeForKids == null) {
                                Text(
                                    text = stringResource(R.string.yt_kids_required_hint),
                                    style = LyricTextStyles.smallRegular,
                                    color = LyricError
                                )
                                Spacer(modifier = Modifier.height(6.dp))
                            }
                            KidsChoiceRow(
                                label = stringResource(R.string.yt_kids_yes),
                                selected = madeForKids == true,
                                onClick = { madeForKids = true },
                                testTag = "yt_kids_yes_option"
                            )
                            Spacer(modifier = Modifier.height(6.dp))
                            KidsChoiceRow(
                                label = stringResource(R.string.yt_kids_no),
                                selected = madeForKids == false,
                                onClick = { madeForKids = false },
                                testTag = "yt_kids_no_option"
                            )
                        }

                        Spacer(modifier = Modifier.height(14.dp))

                        // Date & time picker row for scheduled publishing
                        Surface(
                            onClick = { showDatePicker = true },
                            shape = RoundedCornerShape(16.dp),
                            color = LyricSurfaceSubtle,
                            border = BorderStroke(1.dp, if (pastScheduleError) LyricError else LyricDivider),
                            modifier = Modifier
                                .fillMaxWidth()
                                .testTag("yt_schedule_picker_row")
                        ) {
                            Row(
                                verticalAlignment = Alignment.CenterVertically,
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .padding(horizontal = 14.dp, vertical = 12.dp)
                            ) {
                                Icon(
                                    imageVector = Icons.Outlined.Schedule,
                                    contentDescription = null,
                                    tint = LyricAccent,
                                    modifier = Modifier.size(20.dp)
                                )
                                Spacer(modifier = Modifier.width(10.dp))
                                Column(modifier = Modifier.weight(1f)) {
                                    Text(
                                        text = stringResource(R.string.yt_schedule_label),
                                        style = LyricTextStyles.smallRegular,
                                        color = LyricTextSecondary
                                    )
                                    Text(
                                        text = PostReminderManager.formatReminderDateTime(scheduledAtMs),
                                        style = LyricTextStyles.uiSemiBold,
                                        color = LyricTextPrimary,
                                        maxLines = 1,
                                        overflow = TextOverflow.Ellipsis
                                    )
                                }
                                Text(
                                    text = stringResource(R.string.yt_schedule_change),
                                    style = LyricTextStyles.smallMedium,
                                    color = LyricAccent
                                )
                            }
                        }
                        if (pastScheduleError) {
                            Spacer(modifier = Modifier.height(4.dp))
                            Text(
                                text = stringResource(R.string.yt_schedule_past_error),
                                style = LyricTextStyles.smallRegular,
                                color = LyricError,
                                modifier = Modifier.fillMaxWidth()
                            )
                        }

                        Spacer(modifier = Modifier.height(18.dp))

                        val canSubmit = title.isNotBlank() && madeForKids != null

                        // Schedule on YouTube (private + publishAt)
                        PillPrimaryButton(
                            text = stringResource(R.string.yt_action_schedule),
                            onClick = {
                                val kids = madeForKids ?: return@PillPrimaryButton
                                if (scheduledAtMs <= System.currentTimeMillis() + 60_000L) {
                                    pastScheduleError = true
                                    return@PillPrimaryButton
                                }
                                pastScheduleError = false
                                onStartUpload(title.trim(), description.trim(), kids, scheduledAtMs)
                            },
                            enabled = canSubmit,
                            testTag = "yt_submit_schedule_button",
                            modifier = Modifier.fillMaxWidth()
                        )

                        Spacer(modifier = Modifier.height(10.dp))

                        // Post now (public)
                        OutlinedButton(
                            onClick = {
                                val kids = madeForKids ?: return@OutlinedButton
                                pastScheduleError = false
                                onStartUpload(title.trim(), description.trim(), kids, null)
                            },
                            enabled = canSubmit,
                            shape = RoundedCornerShape(50),
                            border = BorderStroke(1.5.dp, if (canSubmit) LyricAccent else LyricDivider),
                            colors = ButtonDefaults.outlinedButtonColors(contentColor = LyricAccent),
                            modifier = Modifier
                                .fillMaxWidth()
                                .height(50.dp)
                                .testTag("yt_submit_post_now_button")
                        ) {
                            Icon(
                                imageVector = Icons.Outlined.Public,
                                contentDescription = null,
                                modifier = Modifier.size(18.dp)
                            )
                            Spacer(modifier = Modifier.width(8.dp))
                            Text(
                                text = stringResource(R.string.yt_action_post_now),
                                style = LyricTextStyles.uiSemiBold
                            )
                        }

                        Spacer(modifier = Modifier.height(6.dp))

                        TextButton(
                            onClick = onDismiss,
                            modifier = Modifier.height(48.dp)
                        ) {
                            Text(
                                text = stringResource(R.string.fix_cancel),
                                style = LyricTextStyles.uiRegular,
                                color = LyricTextSecondary
                            )
                        }
                    }
                }
            }
        }
    }
}

@Composable
private fun KidsChoiceRow(
    label: String,
    selected: Boolean,
    onClick: () -> Unit,
    testTag: String
) {
    Surface(
        shape = RoundedCornerShape(14.dp),
        color = if (selected) LyricAccentSoft else LyricSurfaceSubtle,
        border = BorderStroke(if (selected) 1.5.dp else 1.dp, if (selected) LyricAccent else LyricDivider),
        modifier = Modifier
            .fillMaxWidth()
            .clip(RoundedCornerShape(14.dp))
            .clickable(onClick = onClick)
            .testTag(testTag)
    ) {
        Row(
            verticalAlignment = Alignment.CenterVertically,
            modifier = Modifier
                .fillMaxWidth()
                .heightIn(min = 48.dp)
                .padding(horizontal = 8.dp, vertical = 4.dp)
        ) {
            RadioButton(
                selected = selected,
                onClick = onClick,
                colors = RadioButtonDefaults.colors(selectedColor = LyricAccent)
            )
            Text(
                text = label,
                style = LyricTextStyles.uiRegular,
                color = LyricTextPrimary
            )
        }
    }
}

@Composable
private fun UploadedYouTubeStatusCard(
    status: YouTubeUploadStatus,
    detail: String,
    publishAtMs: Long?,
    isChecking: Boolean,
    onCheckStatus: () -> Unit,
    onOpenYouTube: () -> Unit
) {
    val (labelRes, icon, tint, bg) = when (status) {
        YouTubeUploadStatus.SCHEDULED -> Quad(
            R.string.yt_status_scheduled,
            Icons.Outlined.Schedule,
            LyricAccent,
            LyricAccentSoft
        )
        YouTubeUploadStatus.POSTED -> Quad(
            R.string.yt_status_posted,
            Icons.Outlined.CheckCircle,
            LyricSwitchGreen,
            Color(0xFFEAF9EE)
        )
        YouTubeUploadStatus.PRIVATE -> Quad(
            R.string.yt_status_private,
            Icons.Outlined.Lock,
            LyricTextPrimary,
            LyricSurfaceSubtle
        )
        else -> Quad(
            R.string.yt_status_failed,
            Icons.Outlined.ErrorOutline,
            LyricError,
            LyricErrorSoft
        )
    }

    Surface(
        shape = RoundedCornerShape(20.dp),
        color = bg,
        modifier = Modifier.fillMaxWidth()
    ) {
        Column(
            horizontalAlignment = Alignment.CenterHorizontally,
            modifier = Modifier.padding(18.dp)
        ) {
            Icon(
                imageVector = icon,
                contentDescription = null,
                tint = tint,
                modifier = Modifier.size(40.dp)
            )
            Spacer(modifier = Modifier.height(8.dp))
            Text(
                text = stringResource(labelRes),
                style = LyricTextStyles.screenHeading,
                color = tint,
                textAlign = TextAlign.Center,
                modifier = Modifier.testTag("yt_truth_status_label")
            )
            if (status == YouTubeUploadStatus.SCHEDULED && publishAtMs != null) {
                Spacer(modifier = Modifier.height(4.dp))
                Text(
                    text = PostReminderManager.formatReminderDateTime(publishAtMs),
                    style = LyricTextStyles.uiSemiBold,
                    color = LyricTextPrimary
                )
            }
            if (detail.isNotBlank()) {
                Spacer(modifier = Modifier.height(8.dp))
                Text(
                    text = detail,
                    style = LyricTextStyles.helpText,
                    color = LyricTextPrimary,
                    textAlign = TextAlign.Center
                )
            }
            Spacer(modifier = Modifier.height(14.dp))
            PillPrimaryButton(
                text = stringResource(R.string.yt_open_youtube),
                onClick = onOpenYouTube,
                testTag = "yt_open_youtube_button",
                modifier = Modifier.fillMaxWidth()
            )
            Spacer(modifier = Modifier.height(6.dp))
            TextButton(
                onClick = onCheckStatus,
                enabled = !isChecking,
                modifier = Modifier
                    .height(48.dp)
                    .testTag("yt_check_status_button")
            ) {
                Icon(
                    imageVector = Icons.Outlined.Refresh,
                    contentDescription = null,
                    modifier = Modifier.size(18.dp)
                )
                Spacer(modifier = Modifier.width(6.dp))
                Text(
                    text = stringResource(R.string.yt_check_status),
                    style = LyricTextStyles.uiMedium,
                    color = LyricAccent
                )
            }
        }
    }
}

private data class Quad<A, B, C, D>(val first: A, val second: B, val third: C, val fourth: D)
