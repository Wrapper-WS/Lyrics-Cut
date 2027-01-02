package com.example.ui.screens

import android.content.Intent
import android.graphics.Paint
import android.net.Uri
import android.text.TextPaint
import androidx.activity.compose.BackHandler
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.imePadding
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.BasicTextField
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.outlined.KeyboardArrowLeft
import androidx.compose.material.icons.outlined.Add
import androidx.compose.material.icons.outlined.Alarm
import android.Manifest
import android.content.pm.PackageManager
import android.os.Build
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.BorderStroke
import androidx.compose.material.icons.outlined.Check
import androidx.compose.material.icons.outlined.Close
import androidx.compose.material.icons.outlined.CloudUpload
import androidx.compose.material.icons.outlined.MoreHoriz
import androidx.compose.material.icons.outlined.MusicNote
import androidx.compose.material.icons.outlined.Settings
import androidx.compose.material.icons.outlined.Share
import androidx.compose.material3.OutlinedButton
import androidx.core.content.ContextCompat
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.DropdownMenu
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.OutlinedTextFieldDefaults
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.SolidColor
import androidx.compose.ui.graphics.drawscope.drawIntoCanvas
import androidx.compose.ui.graphics.nativeCanvas
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.input.PasswordVisualTransformation
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.compose.ui.window.Dialog
import com.example.R
import com.example.data.MyWordEntry
import com.example.data.ProjectStatus
import com.example.data.VideoProject
import com.example.data.VideoStyle
import com.example.data.YouTubeUploadStatus
import com.example.data.formatRelativeDate
import com.example.media.LyricVideoRenderer
import com.example.media.PostReminderManager
import com.example.media.VideoFontLoader
import com.example.ui.components.FloatingCircleIconButton
import com.example.ui.components.LyricToggleSwitch
import com.example.ui.components.PillPrimaryButton
import com.example.ui.theme.LyricAccent
import com.example.ui.theme.LyricBackground
import com.example.ui.theme.LyricDivider
import com.example.ui.theme.LyricError
import com.example.ui.theme.LyricErrorSoft
import com.example.ui.theme.LyricSurface
import com.example.ui.theme.LyricSurfaceSubtle
import com.example.ui.theme.LyricSwitchGreen
import com.example.ui.theme.LyricTextMuted
import com.example.ui.theme.LyricTextPrimary
import com.example.ui.theme.LyricTextSecondary
import com.example.ui.theme.LyricTextStyles

@Composable
fun MyVideosMenu(
    projects: List<VideoProject>,
    alarmResumeTick: Int,
    onClose: () -> Unit,
    onNewVideo: () -> Unit,
    onOpenProject: (VideoProject) -> Unit,
    onRenameProject: (String, String) -> Unit,
    onDeleteProject: (String) -> Unit,
    onUpdateCaption: (String, String) -> Unit,
    onShareProject: (VideoProject, String) -> Unit,
    onSaveReminder: (VideoProject, Long) -> Unit,
    onCancelReminder: (VideoProject) -> Unit,
    onOpenSettings: () -> Unit,
    youtubeConnected: Boolean = false,
    youtubeAuthError: String? = null,
    isCheckingYouTubeStatus: Boolean = false,
    onConnectYouTube: () -> Unit = {},
    onStartYouTubeUpload: (projectId: String, title: String, description: String, madeForKids: Boolean, publishAtMs: Long?) -> Unit = { _, _, _, _, _ -> },
    onRetryYouTubeUpload: (String) -> Unit = {},
    onCancelYouTubeUpload: (String) -> Unit = {},
    onRefreshYouTubeStatus: (String) -> Unit = {}
) {
    BackHandler(onBack = onClose)
    val context = LocalContext.current
    var renameTarget by remember { mutableStateOf<VideoProject?>(null) }
    var deleteTarget by remember { mutableStateOf<VideoProject?>(null) }
    var postTargetId by remember { mutableStateOf<String?>(null) }
    var youtubeTargetId by remember { mutableStateOf<String?>(null) }
    val postTarget = postTargetId?.let { id -> projects.firstOrNull { it.id == id } }
    val youtubeTarget = youtubeTargetId?.let { id -> projects.firstOrNull { it.id == id } }

    var pendingUploadRequest by remember {
        mutableStateOf<Pair<String, Triple<String, String, Pair<Boolean, Long?>>>?>(null)
    }
    val ytNotifLauncher = rememberLauncherForActivityResult(
        ActivityResultContracts.RequestPermission()
    ) { _ ->
        pendingUploadRequest?.let { (projId, payload) ->
            onStartYouTubeUpload(
                projId,
                payload.first,
                payload.second,
                payload.third.first,
                payload.third.second
            )
        }
        pendingUploadRequest = null
    }

    Column(
        modifier = Modifier
            .fillMaxSize()
            .background(LyricBackground)
            .statusBarsPadding()
            .navigationBarsPadding()
            .padding(horizontal = 16.dp)
    ) {
        // Header row: My videos + Close button
        Row(
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.SpaceBetween,
            modifier = Modifier
                .fillMaxWidth()
                .padding(top = 12.dp, bottom = 18.dp)
        ) {
            Text(
                text = stringResource(R.string.videos_title),
                style = LyricTextStyles.greeting,
                color = LyricTextPrimary
            )
            FloatingCircleIconButton(
                icon = Icons.Outlined.Close,
                contentDescription = stringResource(R.string.videos_close_cd),
                onClick = onClose,
                testTag = "menu_close_button"
            )
        }

        // + New video button
        Surface(
            onClick = onNewVideo,
            shape = RoundedCornerShape(50),
            color = LyricAccent,
            modifier = Modifier
                .fillMaxWidth()
                .height(54.dp)
                .testTag("menu_new_video_button")
        ) {
            Row(
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.Center
            ) {
                Icon(
                    imageVector = Icons.Outlined.Add,
                    contentDescription = null,
                    tint = Color.White,
                    modifier = Modifier.size(20.dp)
                )
                Spacer(modifier = Modifier.width(6.dp))
                Text(
                    text = stringResource(R.string.videos_new),
                    style = LyricTextStyles.uiSemiBold,
                    color = Color.White
                )
            }
        }

        Spacer(modifier = Modifier.height(16.dp))

        // Saved projects list or clean empty state
        LazyColumn(
            verticalArrangement = Arrangement.spacedBy(12.dp),
            contentPadding = PaddingValues(bottom = 16.dp),
            modifier = Modifier.weight(1f)
        ) {
            if (projects.isEmpty()) {
                item {
                    Column(
                        horizontalAlignment = Alignment.CenterHorizontally,
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(vertical = 48.dp, horizontal = 24.dp)
                    ) {
                        Icon(
                            imageVector = Icons.Outlined.MusicNote,
                            contentDescription = null,
                            tint = LyricTextMuted,
                            modifier = Modifier.size(34.dp)
                        )
                        Spacer(modifier = Modifier.height(12.dp))
                        Text(
                            text = stringResource(R.string.videos_empty_title),
                            style = LyricTextStyles.uiSemiBold,
                            color = LyricTextPrimary
                        )
                        Spacer(modifier = Modifier.height(6.dp))
                        Text(
                            text = stringResource(R.string.videos_empty_body),
                            style = LyricTextStyles.helpText,
                            color = LyricTextSecondary,
                            textAlign = TextAlign.Center
                        )
                    }
                }
            } else {
                items(projects, key = { it.id }) { project ->
                    VideoProjectCard(
                        project = project,
                        onOpen = { onOpenProject(project) },
                        onShareRemind = { postTargetId = project.id },
                        onScheduleYouTube = { youtubeTargetId = project.id },
                        onCancelReminder = { onCancelReminder(project) },
                        onRename = { renameTarget = project },
                        onDelete = { deleteTarget = project }
                    )
                }
            }
        }

        // Bottom pinned Settings card
        Surface(
            onClick = onOpenSettings,
            shape = RoundedCornerShape(24.dp),
            color = LyricSurface,
            shadowElevation = 2.dp,
            modifier = Modifier
                .fillMaxWidth()
                .padding(bottom = 14.dp)
                .height(54.dp)
                .testTag("menu_settings_button")
        ) {
            Row(
                verticalAlignment = Alignment.CenterVertically,
                modifier = Modifier.padding(horizontal = 20.dp)
            ) {
                Icon(
                    imageVector = Icons.Outlined.Settings,
                    contentDescription = null,
                    tint = LyricTextPrimary,
                    modifier = Modifier.size(20.dp)
                )
                Spacer(modifier = Modifier.width(12.dp))
                Text(
                    text = stringResource(R.string.videos_settings),
                    style = LyricTextStyles.uiRegular,
                    color = LyricTextPrimary
                )
            }
        }
    }

    renameTarget?.let { target ->
        RenameVideoDialog(
            initialTitle = target.title,
            onDismiss = { renameTarget = null },
            onSave = { newName ->
                onRenameProject(target.id, newName)
                renameTarget = null
            }
        )
    }

    deleteTarget?.let { target ->
        ConfirmDeleteDialog(
            onDismiss = { deleteTarget = null },
            onConfirm = {
                onDeleteProject(target.id)
                deleteTarget = null
            }
        )
    }

    postTarget?.let { target ->
        FinishedVideoPostDialog(
            project = target,
            alarmResumeTick = alarmResumeTick,
            onCaptionChange = { cap -> onUpdateCaption(target.id, cap) },
            onShareNow = { proj, cap -> onShareProject(proj, cap) },
            onSaveReminder = { proj, triggerAtMs -> onSaveReminder(proj, triggerAtMs) },
            onCancelReminder = { proj -> onCancelReminder(proj) },
            onDismiss = { postTargetId = null },
            youtubeButtonLabel = youtubeActionLabel(target),
            onScheduleYouTube = { proj, _ ->
                postTargetId = null
                youtubeTargetId = proj.id
            }
        )
    }

    youtubeTarget?.let { target ->
        YouTubeScheduleDialog(
            project = target,
            youtubeConnected = youtubeConnected,
            youtubeAuthError = youtubeAuthError,
            isCheckingStatus = isCheckingYouTubeStatus,
            onConnectYouTube = onConnectYouTube,
            onStartUpload = { t, d, kids, publishAtMs ->
                if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU &&
                    ContextCompat.checkSelfPermission(context, Manifest.permission.POST_NOTIFICATIONS) !=
                    PackageManager.PERMISSION_GRANTED
                ) {
                    pendingUploadRequest = target.id to Triple(t, d, kids to publishAtMs)
                    ytNotifLauncher.launch(Manifest.permission.POST_NOTIFICATIONS)
                } else {
                    onStartYouTubeUpload(target.id, t, d, kids, publishAtMs)
                }
            },
            onRetryUpload = { onRetryYouTubeUpload(target.id) },
            onCancelUpload = { onCancelYouTubeUpload(target.id) },
            onRefreshStatus = { onRefreshYouTubeStatus(target.id) },
            onDismiss = { youtubeTargetId = null }
        )
    }
}

@Composable
private fun VideoProjectCard(
    project: VideoProject,
    onOpen: () -> Unit,
    onShareRemind: () -> Unit,
    onScheduleYouTube: () -> Unit,
    onCancelReminder: () -> Unit,
    onRename: () -> Unit,
    onDelete: () -> Unit
) {
    var expanded by remember { mutableStateOf(false) }
    val isExported = project.status == ProjectStatus.EXPORTED
    val statusText = if (isExported) {
        stringResource(R.string.videos_status_exported)
    } else {
        stringResource(R.string.videos_status_needs_checking)
    }
    val subtitle = buildList {
        if (project.artist.isNotBlank()) add(project.artist)
        add(formatRelativeDate(project.updatedAt))
        add(statusText)
    }.joinToString(" · ")

    Surface(
        onClick = onOpen,
        shape = RoundedCornerShape(22.dp),
        color = LyricSurface,
        shadowElevation = 1.dp,
        modifier = Modifier
            .fillMaxWidth()
            .testTag("project_card_${project.id}")
    ) {
        Row(
            verticalAlignment = Alignment.CenterVertically,
            modifier = Modifier
                .fillMaxWidth()
                .padding(start = 20.dp, end = 6.dp, top = 16.dp, bottom = 16.dp)
        ) {
            Column(modifier = Modifier.weight(1f)) {
                Text(
                    text = project.title,
                    style = LyricTextStyles.uiSemiBold,
                    color = LyricTextPrimary,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis
                )
                Spacer(modifier = Modifier.height(3.dp))
                Text(
                    text = subtitle,
                    style = LyricTextStyles.smallRegular,
                    color = LyricTextSecondary,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis
                )
                project.reminderAtMs?.let { reminderMs ->
                    Spacer(modifier = Modifier.height(5.dp))
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        Icon(
                            imageVector = Icons.Outlined.Alarm,
                            contentDescription = null,
                            tint = LyricAccent,
                            modifier = Modifier.size(14.dp)
                        )
                        Spacer(modifier = Modifier.width(4.dp))
                        Text(
                            text = stringResource(
                                R.string.videos_reminder_chip,
                                PostReminderManager.formatReminderDateTime(reminderMs)
                            ),
                            style = LyricTextStyles.smallRegular,
                            color = LyricAccent,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis
                        )
                    }
                }
                project.youtubeUploadStatus?.let { ytStatus ->
                    Spacer(modifier = Modifier.height(4.dp))
                    val ytTint = when (ytStatus) {
                        YouTubeUploadStatus.POSTED -> LyricSwitchGreen
                        YouTubeUploadStatus.FAILED -> LyricError
                        YouTubeUploadStatus.PRIVATE -> LyricTextSecondary
                        else -> LyricAccent
                    }
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        Icon(
                            imageVector = Icons.Outlined.CloudUpload,
                            contentDescription = null,
                            tint = ytTint,
                            modifier = Modifier.size(14.dp)
                        )
                        Spacer(modifier = Modifier.width(4.dp))
                        Text(
                            text = youtubeActionLabel(project),
                            style = LyricTextStyles.smallRegular,
                            color = ytTint,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis
                        )
                    }
                }
            }
            if (isExported) {
                IconButton(
                    onClick = onShareRemind,
                    modifier = Modifier.testTag("project_share_${project.id}")
                ) {
                    Icon(
                        imageVector = Icons.Outlined.Share,
                        contentDescription = stringResource(R.string.videos_share_cd, project.title),
                        tint = LyricAccent,
                        modifier = Modifier.size(20.dp)
                    )
                }
            }
            Box {
                IconButton(
                    onClick = { expanded = true },
                    modifier = Modifier.testTag("project_more_${project.id}")
                ) {
                    Icon(
                        imageVector = Icons.Outlined.MoreHoriz,
                        contentDescription = stringResource(R.string.videos_more_cd, project.title),
                        tint = LyricTextSecondary
                    )
                }
                DropdownMenu(
                    expanded = expanded,
                    onDismissRequest = { expanded = false }
                ) {
                    if (isExported) {
                        DropdownMenuItem(
                            text = { Text(stringResource(R.string.videos_share_remind), style = LyricTextStyles.uiRegular, color = LyricAccent) },
                            onClick = {
                                expanded = false
                                onShareRemind()
                            }
                        )
                        DropdownMenuItem(
                            text = { Text(youtubeActionLabel(project), style = LyricTextStyles.uiRegular) },
                            onClick = {
                                expanded = false
                                onScheduleYouTube()
                            }
                        )
                        if (project.reminderAtMs != null) {
                            DropdownMenuItem(
                                text = { Text(stringResource(R.string.trim_cancel_reminder), style = LyricTextStyles.uiRegular) },
                                onClick = {
                                    expanded = false
                                    onCancelReminder()
                                }
                            )
                        }
                    }
                    DropdownMenuItem(
                        text = { Text(stringResource(R.string.videos_open), style = LyricTextStyles.uiRegular) },
                        onClick = {
                            expanded = false
                            onOpen()
                        }
                    )
                    DropdownMenuItem(
                        text = { Text(stringResource(R.string.videos_rename), style = LyricTextStyles.uiRegular) },
                        onClick = {
                            expanded = false
                            onRename()
                        }
                    )
                    DropdownMenuItem(
                        text = {
                            Text(
                                stringResource(R.string.videos_delete),
                                style = LyricTextStyles.uiRegular,
                                color = LyricError
                            )
                        },
                        onClick = {
                            expanded = false
                            onDelete()
                        }
                    )
                }
            }
        }
    }
}

@Composable
private fun RenameVideoDialog(
    initialTitle: String,
    onDismiss: () -> Unit,
    onSave: (String) -> Unit
) {
    var name by remember { mutableStateOf(initialTitle) }
    Dialog(onDismissRequest = onDismiss) {
        Surface(
            shape = RoundedCornerShape(28.dp),
            color = LyricSurface,
            modifier = Modifier.fillMaxWidth()
        ) {
            Column(modifier = Modifier.padding(24.dp)) {
                Text(
                    text = stringResource(R.string.videos_rename_title),
                    style = LyricTextStyles.screenHeading,
                    color = LyricTextPrimary
                )
                Spacer(modifier = Modifier.height(14.dp))
                OutlinedTextField(
                    value = name,
                    onValueChange = { name = it },
                    singleLine = true,
                    textStyle = LyricTextStyles.uiRegular.copy(color = LyricTextPrimary),
                    shape = RoundedCornerShape(16.dp),
                    colors = OutlinedTextFieldDefaults.colors(
                        focusedBorderColor = LyricAccent,
                        unfocusedBorderColor = LyricDivider,
                        focusedContainerColor = LyricSurfaceSubtle,
                        unfocusedContainerColor = LyricSurfaceSubtle
                    ),
                    modifier = Modifier.fillMaxWidth()
                )
                Spacer(modifier = Modifier.height(18.dp))
                PillPrimaryButton(
                    text = stringResource(R.string.fix_save),
                    onClick = { onSave(name) },
                    enabled = name.isNotBlank(),
                    modifier = Modifier.fillMaxWidth()
                )
            }
        }
    }
}

@Composable
private fun ConfirmDeleteDialog(
    onDismiss: () -> Unit,
    onConfirm: () -> Unit
) {
    Dialog(onDismissRequest = onDismiss) {
        Surface(
            shape = RoundedCornerShape(28.dp),
            color = LyricSurface,
            modifier = Modifier.fillMaxWidth()
        ) {
            Column(modifier = Modifier.padding(24.dp)) {
                Text(
                    text = stringResource(R.string.videos_delete_title),
                    style = LyricTextStyles.screenHeading,
                    color = LyricTextPrimary
                )
                Spacer(modifier = Modifier.height(8.dp))
                Text(
                    text = stringResource(R.string.videos_delete_body),
                    style = LyricTextStyles.helpText,
                    color = LyricTextSecondary
                )
                Spacer(modifier = Modifier.height(20.dp))
                PillPrimaryButton(
                    text = stringResource(R.string.videos_delete),
                    onClick = onConfirm,
                    containerColor = LyricError,
                    modifier = Modifier.fillMaxWidth()
                )
                Spacer(modifier = Modifier.height(6.dp))
                TextButton(
                    onClick = onDismiss,
                    modifier = Modifier
                        .align(Alignment.CenterHorizontally)
                        .height(48.dp)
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

@Composable
fun SettingsScreen(
    hasSavedKey: Boolean,
    maskedKeyHint: String,
    keepHistory: Boolean,
    videoStyle: VideoStyle,
    myWords: List<MyWordEntry>,
    onBack: () -> Unit,
    onSaveKey: (String) -> Unit,
    onClearKey: () -> Unit,
    onKeepHistoryChange: (Boolean) -> Unit,
    onVideoStyleChange: (VideoStyle) -> Unit,
    onSaveMyWord: (String, String, String?) -> Unit,
    onDeleteMyWord: (String) -> Unit,
    youtubeConnected: Boolean = false,
    youtubeAuthError: String? = null,
    onConnectYouTube: () -> Unit = {},
    onDisconnectYouTube: () -> Unit = {}
) {
    BackHandler(onBack = onBack)
    val context = LocalContext.current

    var keyInput by remember { mutableStateOf("") }
    var justSaved by remember { mutableStateOf(false) }
    var showKeyHelpDialog by remember { mutableStateOf(false) }
    var showStyleDialog by remember { mutableStateOf(false) }
    var showMyWordsDialog by remember { mutableStateOf(false) }

    Column(
        horizontalAlignment = Alignment.CenterHorizontally,
        modifier = Modifier
            .fillMaxSize()
            .background(LyricBackground)
            .statusBarsPadding()
            .navigationBarsPadding()
            .imePadding()
            .padding(horizontal = 16.dp)
    ) {
        // Top bar
        Box(
            modifier = Modifier
                .fillMaxWidth()
                .widthIn(max = 600.dp)
                .padding(vertical = 12.dp)
        ) {
            FloatingCircleIconButton(
                icon = Icons.AutoMirrored.Outlined.KeyboardArrowLeft,
                contentDescription = stringResource(R.string.fix_back_cd),
                onClick = onBack,
                testTag = "settings_back_button",
                modifier = Modifier.align(Alignment.CenterStart)
            )
            Text(
                text = stringResource(R.string.settings_title),
                style = LyricTextStyles.topBarTitle,
                color = LyricTextPrimary,
                modifier = Modifier.align(Alignment.Center)
            )
        }

        Column(
            verticalArrangement = Arrangement.spacedBy(14.dp),
            modifier = Modifier
                .fillMaxWidth()
                .widthIn(max = 600.dp)
                .weight(1f)
                .verticalScroll(rememberScrollState())
                .padding(top = 6.dp, bottom = 24.dp)
        ) {
            // Card 1: Google AI key
            Surface(
                shape = RoundedCornerShape(24.dp),
                color = LyricSurface,
                shadowElevation = 1.dp,
                modifier = Modifier.fillMaxWidth()
            ) {
                Column(modifier = Modifier.padding(horizontal = 20.dp, vertical = 20.dp)) {
                    Text(
                        text = stringResource(R.string.settings_key_label),
                        style = LyricTextStyles.uiSemiBold,
                        color = LyricTextPrimary
                    )
                    Spacer(modifier = Modifier.height(10.dp))
                    Box(
                        contentAlignment = Alignment.CenterStart,
                        modifier = Modifier
                            .fillMaxWidth()
                            .height(48.dp)
                    ) {
                        if (keyInput.isEmpty()) {
                            Text(
                                text = if (hasSavedKey && maskedKeyHint.isNotBlank()) {
                                    maskedKeyHint
                                } else {
                                    stringResource(R.string.settings_key_hint)
                                },
                                style = LyricTextStyles.uiRegular,
                                color = if (hasSavedKey) LyricTextPrimary else LyricTextMuted
                            )
                        }
                        BasicTextField(
                            value = keyInput,
                            onValueChange = {
                                keyInput = it
                                justSaved = false
                            },
                            singleLine = true,
                            visualTransformation = PasswordVisualTransformation(),
                            textStyle = LyricTextStyles.uiRegular.copy(color = LyricTextPrimary),
                            cursorBrush = SolidColor(LyricAccent),
                            modifier = Modifier
                                .fillMaxWidth()
                                .testTag("settings_key_input")
                        )
                    }
                    HorizontalDivider(thickness = 0.8.dp, color = LyricDivider)
                    Spacer(modifier = Modifier.height(10.dp))
                    Text(
                        text = if (justSaved) {
                            stringResource(R.string.settings_key_saved)
                        } else {
                            stringResource(R.string.settings_key_helper)
                        },
                        style = LyricTextStyles.smallRegular,
                        color = if (justSaved) LyricAccent else LyricTextSecondary
                    )
                    Spacer(modifier = Modifier.height(16.dp))
                    PillPrimaryButton(
                        text = stringResource(R.string.settings_save_key),
                        onClick = {
                            if (keyInput.isNotBlank()) {
                                onSaveKey(keyInput)
                                keyInput = ""
                                justSaved = true
                            }
                        },
                        enabled = keyInput.isNotBlank(),
                        testTag = "settings_save_key_button",
                        modifier = Modifier.fillMaxWidth()
                    )
                    Spacer(modifier = Modifier.height(8.dp))
                    Row(
                        horizontalArrangement = Arrangement.Center,
                        modifier = Modifier.fillMaxWidth()
                    ) {
                        TextButton(
                            onClick = { showKeyHelpDialog = true },
                            colors = ButtonDefaults.textButtonColors(contentColor = LyricAccent),
                            modifier = Modifier
                                .height(48.dp)
                                .testTag("settings_how_to_get_key_button")
                        ) {
                            Text(
                                text = stringResource(R.string.settings_how_to_get_key),
                                style = LyricTextStyles.uiRegular
                            )
                        }
                        if (hasSavedKey) {
                            Spacer(modifier = Modifier.width(12.dp))
                            TextButton(
                                onClick = {
                                    onClearKey()
                                    justSaved = false
                                },
                                colors = ButtonDefaults.textButtonColors(contentColor = LyricError),
                                modifier = Modifier.height(48.dp)
                            ) {
                                Text(
                                    text = stringResource(R.string.settings_clear_key),
                                    style = LyricTextStyles.uiRegular
                                )
                            }
                        }
                    }
                }
            }

            // Card 2: Keep my history switch
            Surface(
                shape = RoundedCornerShape(22.dp),
                color = LyricSurface,
                shadowElevation = 1.dp,
                modifier = Modifier.fillMaxWidth()
            ) {
                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.SpaceBetween,
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(horizontal = 20.dp, vertical = 16.dp)
                ) {
                    Column(
                        modifier = Modifier
                            .weight(1f)
                            .padding(end = 12.dp)
                    ) {
                        Text(
                            text = stringResource(R.string.settings_keep_history),
                            style = LyricTextStyles.uiSemiBold,
                            color = LyricTextPrimary
                        )
                        Spacer(modifier = Modifier.height(3.dp))
                        Text(
                            text = stringResource(R.string.settings_keep_history_sub),
                            style = LyricTextStyles.smallRegular,
                            color = LyricTextSecondary
                        )
                    }
                    LyricToggleSwitch(
                        checked = keepHistory,
                        onCheckedChange = onKeepHistoryChange,
                        checkedColor = LyricSwitchGreen,
                        testTag = "settings_keep_history_switch"
                    )
                }
            }

            // Card 3: Video style selector
            Surface(
                onClick = { showStyleDialog = true },
                shape = RoundedCornerShape(22.dp),
                color = LyricSurface,
                shadowElevation = 1.dp,
                modifier = Modifier
                    .fillMaxWidth()
                    .testTag("settings_video_style_row")
            ) {
                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.SpaceBetween,
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(horizontal = 20.dp, vertical = 18.dp)
                ) {
                    Text(
                        text = stringResource(R.string.settings_video_style),
                        style = LyricTextStyles.uiSemiBold,
                        color = LyricTextPrimary
                    )
                    Text(
                        text = videoStyle.displayName,
                        style = LyricTextStyles.uiRegular,
                        color = LyricTextSecondary
                    )
                }
            }

            // Card 4: My words saved corrections
            Surface(
                onClick = { showMyWordsDialog = true },
                shape = RoundedCornerShape(22.dp),
                color = LyricSurface,
                shadowElevation = 1.dp,
                modifier = Modifier
                    .fillMaxWidth()
                    .testTag("settings_my_words_row")
            ) {
                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.SpaceBetween,
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(horizontal = 20.dp, vertical = 18.dp)
                ) {
                    Text(
                        text = stringResource(R.string.settings_my_words),
                        style = LyricTextStyles.uiSemiBold,
                        color = LyricTextPrimary
                    )
                    Text(
                        text = when (myWords.size) {
                            0 -> stringResource(R.string.settings_my_words_empty_count)
                            1 -> stringResource(R.string.settings_my_words_count_one)
                            else -> stringResource(R.string.settings_my_words_count_many, myWords.size)
                        },
                        style = LyricTextStyles.uiRegular,
                        color = LyricTextSecondary
                    )
                }
            }

            // Card 5: YouTube connection (direct from phone, no client secret)
            Surface(
                shape = RoundedCornerShape(24.dp),
                color = LyricSurface,
                shadowElevation = 1.dp,
                modifier = Modifier.fillMaxWidth()
            ) {
                Column(modifier = Modifier.padding(horizontal = 20.dp, vertical = 20.dp)) {
                    Row(
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.SpaceBetween,
                        modifier = Modifier.fillMaxWidth()
                    ) {
                        Row(verticalAlignment = Alignment.CenterVertically) {
                            Icon(
                                imageVector = Icons.Outlined.CloudUpload,
                                contentDescription = null,
                                tint = if (youtubeConnected) LyricSwitchGreen else LyricAccent,
                                modifier = Modifier.size(20.dp)
                            )
                            Spacer(modifier = Modifier.width(10.dp))
                            Text(
                                text = stringResource(R.string.yt_settings_title),
                                style = LyricTextStyles.uiSemiBold,
                                color = LyricTextPrimary
                            )
                        }
                        Text(
                            text = if (youtubeConnected) {
                                stringResource(R.string.yt_settings_connected)
                            } else {
                                stringResource(R.string.yt_settings_not_connected)
                            },
                            style = LyricTextStyles.smallMedium,
                            color = if (youtubeConnected) LyricSwitchGreen else LyricTextSecondary,
                            modifier = Modifier.testTag("settings_youtube_status")
                        )
                    }
                    Spacer(modifier = Modifier.height(8.dp))
                    Text(
                        text = stringResource(R.string.yt_settings_helper),
                        style = LyricTextStyles.smallRegular,
                        color = LyricTextSecondary
                    )
                    if (!youtubeAuthError.isNullOrBlank()) {
                        Spacer(modifier = Modifier.height(10.dp))
                        Surface(
                            shape = RoundedCornerShape(14.dp),
                            color = LyricErrorSoft,
                            modifier = Modifier.fillMaxWidth()
                        ) {
                            Text(
                                text = youtubeAuthError,
                                style = LyricTextStyles.smallRegular,
                                color = LyricError,
                                modifier = Modifier
                                    .padding(12.dp)
                                    .testTag("settings_youtube_error")
                            )
                        }
                    }
                    Spacer(modifier = Modifier.height(14.dp))
                    if (youtubeConnected) {
                        OutlinedButton(
                            onClick = onDisconnectYouTube,
                            shape = RoundedCornerShape(50),
                            border = BorderStroke(1.5.dp, LyricError.copy(alpha = 0.5f)),
                            colors = ButtonDefaults.outlinedButtonColors(contentColor = LyricError),
                            modifier = Modifier
                                .fillMaxWidth()
                                .height(48.dp)
                                .testTag("settings_youtube_disconnect_button")
                        ) {
                            Text(
                                text = stringResource(R.string.yt_disconnect_button),
                                style = LyricTextStyles.uiSemiBold
                            )
                        }
                    } else {
                        PillPrimaryButton(
                            text = stringResource(R.string.yt_connect_button),
                            onClick = onConnectYouTube,
                            testTag = "settings_youtube_connect_button",
                            modifier = Modifier.fillMaxWidth()
                        )
                    }
                }
            }
        }
    }

    if (showMyWordsDialog) {
        MyWordsDialog(
            entries = myWords,
            onDismiss = { showMyWordsDialog = false },
            onSaveEntry = onSaveMyWord,
            onDeleteEntry = onDeleteMyWord
        )
    }

    if (showKeyHelpDialog) {
        Dialog(onDismissRequest = { showKeyHelpDialog = false }) {
            Surface(
                shape = RoundedCornerShape(28.dp),
                color = LyricSurface,
                modifier = Modifier.fillMaxWidth()
            ) {
                Column(modifier = Modifier.padding(24.dp)) {
                    Text(
                        text = stringResource(R.string.settings_key_help_title),
                        style = LyricTextStyles.screenHeading,
                        color = LyricTextPrimary
                    )
                    Spacer(modifier = Modifier.height(14.dp))
                    Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
                        Text(stringResource(R.string.settings_key_help_step1), style = LyricTextStyles.helpText, color = LyricTextPrimary)
                        Text(stringResource(R.string.settings_key_help_step2), style = LyricTextStyles.helpText, color = LyricTextPrimary)
                        Text(stringResource(R.string.settings_key_help_step3), style = LyricTextStyles.helpText, color = LyricTextPrimary)
                        Text(stringResource(R.string.settings_key_help_step4), style = LyricTextStyles.helpText, color = LyricTextPrimary)
                    }
                    Spacer(modifier = Modifier.height(20.dp))
                    PillPrimaryButton(
                        text = stringResource(R.string.settings_key_help_open),
                        onClick = {
                            runCatching {
                                val intent = Intent(Intent.ACTION_VIEW, Uri.parse("https://aistudio.google.com/apikey"))
                                context.startActivity(intent)
                            }
                        },
                        modifier = Modifier.fillMaxWidth()
                    )
                    Spacer(modifier = Modifier.height(6.dp))
                    TextButton(
                        onClick = { showKeyHelpDialog = false },
                        modifier = Modifier
                            .align(Alignment.CenterHorizontally)
                            .height(48.dp)
                    ) {
                        Text(
                            text = stringResource(R.string.settings_key_help_close),
                            style = LyricTextStyles.uiRegular,
                            color = LyricTextSecondary
                        )
                    }
                }
            }
        }
    }

    if (showStyleDialog) {
        val sampleMain = stringResource(R.string.settings_font_sample_main)
        val sampleNext = stringResource(R.string.settings_font_sample_next)
        Dialog(onDismissRequest = { showStyleDialog = false }) {
            Surface(
                shape = RoundedCornerShape(28.dp),
                color = LyricSurface,
                modifier = Modifier.fillMaxWidth()
            ) {
                Column(modifier = Modifier.padding(24.dp)) {
                    Text(
                        text = stringResource(R.string.settings_style_dialog_title),
                        style = LyricTextStyles.screenHeading,
                        color = LyricTextPrimary
                    )
                    Spacer(modifier = Modifier.height(16.dp))
                    Column(verticalArrangement = Arrangement.spacedBy(12.dp)) {
                        VideoStyle.entries.forEach { style ->
                            val selected = style == videoStyle
                            Column(
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .clip(RoundedCornerShape(18.dp))
                                    .border(
                                        width = if (selected) 2.dp else 1.dp,
                                        color = if (selected) LyricAccent else LyricDivider,
                                        shape = RoundedCornerShape(18.dp)
                                    )
                                    .clickable {
                                        onVideoStyleChange(style)
                                        showStyleDialog = false
                                    }
                                    .padding(12.dp)
                                    .testTag("video_font_option_${style.id}")
                            ) {
                                VideoFontSampleCard(
                                    style = style,
                                    mainLine = sampleMain,
                                    nextLine = sampleNext
                                )
                                Spacer(modifier = Modifier.height(10.dp))
                                Row(
                                    verticalAlignment = Alignment.CenterVertically,
                                    horizontalArrangement = Arrangement.SpaceBetween,
                                    modifier = Modifier
                                        .fillMaxWidth()
                                        .padding(horizontal = 4.dp)
                                ) {
                                    Text(
                                        text = style.displayName,
                                        style = LyricTextStyles.uiSemiBold,
                                        color = LyricTextPrimary
                                    )
                                    if (selected) {
                                        Icon(
                                            imageVector = Icons.Outlined.Check,
                                            contentDescription = null,
                                            tint = LyricAccent,
                                            modifier = Modifier.size(20.dp)
                                        )
                                    }
                                }
                            }
                        }
                    }
                }
            }
        }
    }
}

@Composable
private fun VideoFontSampleCard(
    style: VideoStyle,
    mainLine: String,
    nextLine: String
) {
    val context = LocalContext.current
    val density = LocalDensity.current
    val mainPaint = remember(context, style, density) {
        TextPaint(Paint.ANTI_ALIAS_FLAG).apply {
            color = android.graphics.Color.WHITE
            textSize = with(density) { 18.sp.toPx() }
            typeface = VideoFontLoader.getTypeface(context, style, LyricVideoRenderer.WEIGHT_CURRENT)
            letterSpacing = LyricVideoRenderer.LETTER_SPACING_CURRENT
            isFakeBoldText = false
            textSkewX = 0f
        }
    }
    val nextPaint = remember(context, style, density) {
        TextPaint(Paint.ANTI_ALIAS_FLAG).apply {
            color = android.graphics.Color.argb(115, 255, 255, 255)
            textSize = with(density) { 13.sp.toPx() }
            typeface = VideoFontLoader.getTypeface(context, style, LyricVideoRenderer.WEIGHT_OTHER)
            letterSpacing = 0f
            isFakeBoldText = false
            textSkewX = 0f
        }
    }

    Canvas(
        modifier = Modifier
            .fillMaxWidth()
            .height(64.dp)
            .clip(RoundedCornerShape(12.dp))
            .background(Color.Black)
    ) {
        val left = 14.dp.toPx()
        val mainBaseline = size.height * 0.46f
        val nextBaseline = size.height * 0.78f
        drawIntoCanvas { composeCanvas ->
            val native = composeCanvas.nativeCanvas
            native.drawText(mainLine, left, mainBaseline, mainPaint)
            native.drawText(nextLine, left, nextBaseline, nextPaint)
        }
    }
}
