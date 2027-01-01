package com.example.ui.screens

import android.Manifest
import android.content.pm.PackageManager
import android.os.Build
import androidx.activity.compose.BackHandler
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.gestures.detectHorizontalDragGestures
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.outlined.KeyboardArrowLeft
import androidx.compose.material.icons.outlined.CheckCircle
import androidx.compose.material.icons.outlined.Pause
import androidx.compose.material.icons.outlined.PlayArrow
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.Icon
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.layout.onSizeChanged
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import androidx.compose.ui.window.Dialog
import androidx.compose.ui.window.DialogProperties
import androidx.core.content.ContextCompat
import com.example.R
import com.example.data.LyricDisplayMode
import com.example.data.VideoProject
import com.example.data.buildDefaultWaveform
import com.example.data.formatTime
import com.example.ui.ExportUiState
import com.example.ui.LyricCutViewModel
import com.example.ui.components.FloatingCircleIconButton
import com.example.ui.components.LyricPreviewStage
import com.example.ui.components.PillPrimaryButton
import com.example.ui.theme.LyricAccent
import com.example.ui.theme.LyricDarkButton
import com.example.ui.theme.LyricSurface
import com.example.ui.theme.LyricTextPrimary
import com.example.ui.theme.LyricTextSecondary
import com.example.ui.theme.LyricTextStyles
import com.example.ui.theme.LyricTrimYellow
import com.example.ui.theme.LyricVideoBlack
import com.example.ui.theme.LyricWaveformInactive
import kotlin.math.abs
import kotlin.math.max
import kotlin.math.min
import kotlin.math.roundToInt

private enum class DragMode { NONE, LEFT_HANDLE, RIGHT_HANDLE, WINDOW }

@Composable
fun TrimExportScreen(
    project: VideoProject,
    isPlaying: Boolean,
    currentPositionMs: Long,
    displayMode: LyricDisplayMode,
    exportState: ExportUiState,
    onBack: () -> Unit,
    onTrimChange: (Long, Long, Long?) -> Unit,
    onTrimCommit: () -> Unit,
    onTogglePreview: () -> Unit,
    onExportClick: () -> Unit,
    onCancelExport: () -> Unit,
    onShareExported: () -> Unit,
    onDismissExport: () -> Unit
) {
    BackHandler(onBack = onBack)

    val context = LocalContext.current
    val notificationPermissionLauncher = rememberLauncherForActivityResult(
        ActivityResultContracts.RequestPermission()
    ) { _ ->
        onExportClick()
    }
    val startExportWithNotificationCheck: () -> Unit = {
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU &&
            ContextCompat.checkSelfPermission(context, Manifest.permission.POST_NOTIFICATIONS) !=
            PackageManager.PERMISSION_GRANTED
        ) {
            notificationPermissionLauncher.launch(Manifest.permission.POST_NOTIFICATIONS)
        } else {
            onExportClick()
        }
    }

    val safeDuration = project.durationMs.coerceAtLeast(1_000L)
    val safeTrimEnd = project.trimEndMs.coerceIn(project.trimStartMs, safeDuration)
    val previewPosition = currentPositionMs.coerceIn(project.trimStartMs, safeTrimEnd)
    val selectedSeconds = max(1, ((safeTrimEnd - project.trimStartMs) / 1000.0).roundToInt())
    val waveform = remember(project.waveform, safeDuration) {
        if (project.waveform.isNotEmpty()) project.waveform else buildDefaultWaveform(safeDuration, 64)
    }

    Box(
        modifier = Modifier
            .fillMaxSize()
            .background(LyricVideoBlack)
            .statusBarsPadding()
            .navigationBarsPadding()
    ) {
        Column(
            horizontalAlignment = Alignment.CenterHorizontally,
            modifier = Modifier
                .fillMaxSize()
                .widthIn(max = 680.dp)
                .align(Alignment.Center)
                .padding(horizontal = 16.dp)
        ) {
            // Top bar
            Box(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(top = 12.dp, bottom = 14.dp)
            ) {
                FloatingCircleIconButton(
                    icon = Icons.AutoMirrored.Outlined.KeyboardArrowLeft,
                    contentDescription = stringResource(R.string.fix_back_cd),
                    onClick = onBack,
                    containerColor = LyricDarkButton,
                    iconTint = Color.White,
                    elevation = 0.dp,
                    testTag = "trim_back_button",
                    modifier = Modifier.align(Alignment.CenterStart)
                )
                Text(
                    text = stringResource(R.string.trim_title),
                    style = LyricTextStyles.topBarTitle,
                    color = Color.White,
                    modifier = Modifier.align(Alignment.Center)
                )
            }

            // Tall 9:16 video preview ABOVE the trim bar
            Box(
                contentAlignment = Alignment.Center,
                modifier = Modifier
                    .weight(1f)
                    .fillMaxWidth()
                    .padding(vertical = 6.dp)
            ) {
                LyricPreviewStage(
                    lyrics = project.lyrics,
                    currentPositionMs = previewPosition,
                    displayMode = displayMode,
                    videoStyle = project.videoStyle,
                    title = project.title,
                    artist = project.artist,
                    trimStartMs = project.trimStartMs,
                    modifier = Modifier
                        .fillMaxHeight()
                        .aspectRatio(9f / 16f, matchHeightConstraintsFirst = true)
                        .clip(RoundedCornerShape(24.dp))
                        .border(
                            width = 1.dp,
                            color = Color.White.copy(alpha = 0.14f),
                            shape = RoundedCornerShape(24.dp)
                        )
                )
            }

            Spacer(modifier = Modifier.height(18.dp))

            // Trim bar BELOW the 9:16 video and ABOVE the buttons
            WaveformTrimmer(
                waveform = waveform,
                durationMs = safeDuration,
                trimStartMs = project.trimStartMs,
                trimEndMs = safeTrimEnd,
                currentPositionMs = previewPosition,
                isPlaying = isPlaying,
                onRangeChange = onTrimChange,
                onRangeCommit = onTrimCommit
            )

            Spacer(modifier = Modifier.height(12.dp))

            // Start / Selected Length / End row
            Row(
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.SpaceBetween,
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(horizontal = 4.dp)
            ) {
                TrimTimeStat(
                    label = stringResource(R.string.trim_start_label),
                    value = formatTime(project.trimStartMs),
                    valueColor = Color.White,
                    horizontalAlignment = Alignment.Start,
                    testTag = "trim_start_time"
                )
                TrimTimeStat(
                    label = stringResource(R.string.trim_length_label),
                    value = stringResource(R.string.trim_duration_label, selectedSeconds),
                    valueColor = LyricTrimYellow,
                    horizontalAlignment = Alignment.CenterHorizontally,
                    testTag = "trim_length_label"
                )
                TrimTimeStat(
                    label = stringResource(R.string.trim_end_label),
                    value = formatTime(safeTrimEnd),
                    valueColor = Color.White,
                    horizontalAlignment = Alignment.End,
                    testTag = "trim_end_time"
                )
            }

            Spacer(modifier = Modifier.height(6.dp))

            Text(
                text = stringResource(R.string.trim_range_hint),
                style = LyricTextStyles.smallRegular,
                color = Color.White.copy(alpha = 0.56f),
                textAlign = TextAlign.Center
            )

            Spacer(modifier = Modifier.height(18.dp))

            // Bottom action buttons: Preview and Export short
            Row(
                horizontalArrangement = Arrangement.spacedBy(12.dp),
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(bottom = 18.dp)
            ) {
                Surface(
                    onClick = onTogglePreview,
                    shape = RoundedCornerShape(50),
                    color = LyricDarkButton,
                    modifier = Modifier
                        .weight(1f)
                        .height(54.dp)
                        .testTag("trim_preview_button")
                ) {
                    Row(
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.Center
                    ) {
                        Icon(
                            imageVector = if (isPlaying) Icons.Outlined.Pause else Icons.Outlined.PlayArrow,
                            contentDescription = null,
                            tint = Color.White,
                            modifier = Modifier.size(20.dp)
                        )
                        Spacer(modifier = Modifier.width(6.dp))
                        Text(
                            text = if (isPlaying) {
                                stringResource(R.string.trim_pause)
                            } else {
                                stringResource(R.string.trim_preview)
                            },
                            style = LyricTextStyles.uiSemiBold,
                            color = Color.White
                        )
                    }
                }

                PillPrimaryButton(
                    text = stringResource(R.string.trim_export),
                    onClick = startExportWithNotificationCheck,
                    testTag = "trim_export_button",
                    modifier = Modifier
                        .weight(1f)
                        .height(54.dp)
                )
            }
        }
    }

    if (exportState.isExporting || exportState.isComplete || exportState.result != null || exportState.errorMessage != null) {
        ExportStatusDialog(
            state = exportState,
            onCancel = onCancelExport,
            onShare = onShareExported,
            onDone = onDismissExport
        )
    }
}

@Composable
private fun TrimTimeStat(
    label: String,
    value: String,
    valueColor: Color,
    horizontalAlignment: Alignment.Horizontal,
    testTag: String
) {
    Column(horizontalAlignment = horizontalAlignment) {
        Text(
            text = label,
            style = LyricTextStyles.smallRegular,
            color = Color.White.copy(alpha = 0.55f)
        )
        Text(
            text = value,
            style = LyricTextStyles.uiSemiBold.copy(fontFeatureSettings = "tnum"),
            color = valueColor,
            modifier = Modifier.testTag(testTag)
        )
    }
}

@Composable
private fun WaveformTrimmer(
    waveform: List<Float>,
    durationMs: Long,
    trimStartMs: Long,
    trimEndMs: Long,
    currentPositionMs: Long,
    isPlaying: Boolean,
    onRangeChange: (Long, Long, Long?) -> Unit,
    onRangeCommit: () -> Unit
) {
    var widthPx by remember { mutableFloatStateOf(1f) }
    var dragMode by remember { mutableStateOf(DragMode.NONE) }
    val latestStart by rememberUpdatedState(trimStartMs)
    val latestEnd by rememberUpdatedState(trimEndMs)
    val latestDuration by rememberUpdatedState(durationMs)
    val latestOnRangeChange by rememberUpdatedState(onRangeChange)
    val latestOnRangeCommit by rememberUpdatedState(onRangeCommit)

    Box(
        modifier = Modifier
            .fillMaxWidth()
            .height(80.dp)
            .clip(RoundedCornerShape(14.dp))
            .background(Color(0xFF141416))
            .onSizeChanged { widthPx = it.width.toFloat().coerceAtLeast(1f) }
            .pointerInput(Unit) {
                var anchorStartMs = 0L
                var anchorEndMs = 0L
                var accumulatedDragPx = 0f

                detectHorizontalDragGestures(
                    onDragStart = { offset ->
                        val dur = latestDuration.coerceAtLeast(1_000L)
                        val minClip = min(dur, LyricCutViewModel.MIN_TRIM_MS)
                        val maxClip = LyricCutViewModel.MAX_TRIM_MS
                        val curStart = latestStart.coerceIn(0L, dur)
                        val curEnd = latestEnd.coerceIn(curStart, dur)
                        val span = (curEnd - curStart).coerceIn(minClip, maxClip)

                        val rawStartX = (curStart.toFloat() / dur.toFloat()) * widthPx
                        val rawEndX = (curEnd.toFloat() / dur.toFloat()) * widthPx
                        val handleWidthPx = 12.dp.toPx()
                        val minFrameWidthPx = handleWidthPx * 2.8f
                        val frameWidth = (rawEndX - rawStartX).coerceAtLeast(minFrameWidthPx)
                        val strokePx = 4.dp.toPx()
                        val frameLeft = rawStartX.coerceIn(
                            strokePx / 2f,
                            (widthPx - frameWidth - strokePx / 2f).coerceAtLeast(strokePx / 2f)
                        )
                        val frameRight = frameLeft + frameWidth

                        val handleHitPx = 28.dp.toPx()
                        val distLeft = abs(offset.x - frameLeft)
                        val distRight = abs(offset.x - frameRight)

                        accumulatedDragPx = 0f
                        dragMode = when {
                            distLeft <= handleHitPx && distLeft <= distRight -> {
                                anchorStartMs = curStart
                                anchorEndMs = curEnd
                                DragMode.LEFT_HANDLE
                            }
                            distRight <= handleHitPx -> {
                                anchorStartMs = curStart
                                anchorEndMs = curEnd
                                DragMode.RIGHT_HANDLE
                            }
                            offset.x in frameLeft..frameRight -> {
                                anchorStartMs = curStart
                                anchorEndMs = curStart + span
                                DragMode.WINDOW
                            }
                            else -> {
                                // Dragging outside the current selection repositions the window there first
                                val centerMs = ((offset.x / widthPx).coerceIn(0f, 1f) * dur.toFloat()).toLong()
                                val jumpedStart = (centerMs - span / 2L)
                                    .coerceIn(0L, (dur - span).coerceAtLeast(0L))
                                anchorStartMs = jumpedStart
                                anchorEndMs = jumpedStart + span
                                latestOnRangeChange(jumpedStart, jumpedStart + span, jumpedStart)
                                DragMode.WINDOW
                            }
                        }
                    },
                    onDragEnd = {
                        dragMode = DragMode.NONE
                        latestOnRangeCommit()
                    },
                    onDragCancel = {
                        dragMode = DragMode.NONE
                        latestOnRangeCommit()
                    },
                    onHorizontalDrag = { change, dragAmount ->
                        change.consume()
                        accumulatedDragPx += dragAmount
                        val dur = latestDuration.coerceAtLeast(1_000L)
                        val minClip = min(dur, LyricCutViewModel.MIN_TRIM_MS)
                        val maxClip = LyricCutViewModel.MAX_TRIM_MS
                        val deltaMs = ((accumulatedDragPx / widthPx) * dur.toFloat()).toLong()

                        when (dragMode) {
                            DragMode.LEFT_HANDLE -> {
                                val earliestStart = max(0L, anchorEndMs - maxClip)
                                val latestAllowedStart = (anchorEndMs - minClip).coerceAtLeast(0L)
                                val nextStart = (anchorStartMs + deltaMs)
                                    .coerceIn(earliestStart, max(earliestStart, latestAllowedStart))
                                latestOnRangeChange(nextStart, anchorEndMs, nextStart)
                            }
                            DragMode.RIGHT_HANDLE -> {
                                val earliestEnd = min(dur, anchorStartMs + minClip)
                                val latestAllowedEnd = min(dur, anchorStartMs + maxClip)
                                val nextEnd = (anchorEndMs + deltaMs)
                                    .coerceIn(earliestEnd, max(earliestEnd, latestAllowedEnd))
                                latestOnRangeChange(anchorStartMs, nextEnd, nextEnd)
                            }
                            DragMode.WINDOW -> {
                                val span = (anchorEndMs - anchorStartMs).coerceIn(minClip, maxClip)
                                val nextStart = (anchorStartMs + deltaMs)
                                    .coerceIn(0L, (dur - span).coerceAtLeast(0L))
                                latestOnRangeChange(nextStart, nextStart + span, nextStart)
                            }
                            DragMode.NONE -> Unit
                        }
                    }
                )
            }
            .testTag("trim_waveform")
    ) {
        Canvas(modifier = Modifier.fillMaxSize()) {
            val w = size.width
            val h = size.height
            val startX = (trimStartMs.toFloat() / durationMs.toFloat()).coerceIn(0f, 1f) * w
            val endX = (trimEndMs.toFloat() / durationMs.toFloat()).coerceIn(0f, 1f) * w

            val strokePx = 4.dp.toPx()
            val handleWidth = 12.dp.toPx()
            val frameWidth = (endX - startX).coerceAtLeast(handleWidth * 2.8f)
            val frameLeft = startX.coerceIn(
                strokePx / 2f,
                (w - frameWidth - strokePx / 2f).coerceAtLeast(strokePx / 2f)
            )
            val frameRight = frameLeft + frameWidth

            // Subtle tinted wash inside the selected region
            drawRoundRect(
                color = LyricTrimYellow.copy(alpha = 0.10f),
                topLeft = Offset(frameLeft, strokePx / 2f),
                size = Size(frameWidth, h - strokePx),
                cornerRadius = CornerRadius(12.dp.toPx(), 12.dp.toPx())
            )

            // Whole-song waveform bars (bright inside selection, muted outside)
            val barCount = waveform.size.coerceAtLeast(1)
            val sideInset = handleWidth * 0.6f
            val usableW = (w - sideInset * 2f).coerceAtLeast(1f)
            val gap = usableW / barCount
            val barWidth = (gap * 0.56f).coerceAtLeast(2.dp.toPx())
            waveform.forEachIndexed { index, amp ->
                val x = sideInset + index * gap + (gap - barWidth) / 2f
                val barHeight = (h * 0.72f * amp.coerceIn(0.18f, 1f))
                val top = (h - barHeight) / 2f
                val centerX = x + barWidth / 2f
                val isSelected = centerX in frameLeft..frameRight
                drawRoundRect(
                    color = if (isSelected) Color(0xFFD2D2D8) else LyricWaveformInactive.copy(alpha = 0.45f),
                    topLeft = Offset(x, top),
                    size = Size(barWidth, barHeight),
                    cornerRadius = CornerRadius(barWidth / 2f, barWidth / 2f)
                )
            }

            // Playback playhead line inside the selection
            if (isPlaying || currentPositionMs in trimStartMs..trimEndMs) {
                val playX = (currentPositionMs.toFloat() / durationMs.toFloat()).coerceIn(0f, 1f) * w
                val clampedPlayX = playX.coerceIn(frameLeft + handleWidth, (frameRight - handleWidth).coerceAtLeast(frameLeft + handleWidth))
                drawLine(
                    color = Color.White,
                    start = Offset(clampedPlayX, strokePx),
                    end = Offset(clampedPlayX, h - strokePx),
                    strokeWidth = 2.5.dp.toPx()
                )
                drawCircle(
                    color = Color.White,
                    radius = 3.dp.toPx(),
                    center = Offset(clampedPlayX, strokePx + 2.dp.toPx())
                )
            }

            // Yellow rounded selection frame
            drawRoundRect(
                color = LyricTrimYellow,
                topLeft = Offset(frameLeft, strokePx / 2f),
                size = Size(frameWidth, h - strokePx),
                cornerRadius = CornerRadius(12.dp.toPx(), 12.dp.toPx()),
                style = Stroke(width = strokePx)
            )

            // Left yellow grab handle
            drawRoundRect(
                color = LyricTrimYellow,
                topLeft = Offset(frameLeft, 0f),
                size = Size(handleWidth, h),
                cornerRadius = CornerRadius(6.dp.toPx(), 6.dp.toPx())
            )
            // Right yellow grab handle
            drawRoundRect(
                color = LyricTrimYellow,
                topLeft = Offset(frameRight - handleWidth, 0f),
                size = Size(handleWidth, h),
                cornerRadius = CornerRadius(6.dp.toPx(), 6.dp.toPx())
            )

            // Dark vertical grip notches inside each handle
            val gripW = 2.dp.toPx()
            val gripH = 24.dp.toPx()
            val gripTop = (h - gripH) / 2f
            drawRoundRect(
                color = LyricVideoBlack.copy(alpha = 0.72f),
                topLeft = Offset(frameLeft + (handleWidth - gripW) / 2f, gripTop),
                size = Size(gripW, gripH),
                cornerRadius = CornerRadius(gripW / 2f, gripW / 2f)
            )
            drawRoundRect(
                color = LyricVideoBlack.copy(alpha = 0.72f),
                topLeft = Offset(frameRight - handleWidth + (handleWidth - gripW) / 2f, gripTop),
                size = Size(gripW, gripH),
                cornerRadius = CornerRadius(gripW / 2f, gripW / 2f)
            )
        }
    }
}

@Composable
private fun ExportStatusDialog(
    state: ExportUiState,
    onCancel: () -> Unit,
    onShare: () -> Unit,
    onDone: () -> Unit
) {
    Dialog(
        onDismissRequest = { if (!state.isExporting) onDone() },
        properties = DialogProperties(dismissOnBackPress = !state.isExporting, dismissOnClickOutside = !state.isExporting)
    ) {
        Surface(
            shape = RoundedCornerShape(28.dp),
            color = LyricSurface,
            modifier = Modifier.fillMaxWidth()
        ) {
            Column(
                horizontalAlignment = Alignment.CenterHorizontally,
                modifier = Modifier.padding(24.dp)
            ) {
                when {
                    state.isExporting -> {
                        Text(
                            text = stringResource(R.string.trim_exporting_title),
                            style = LyricTextStyles.screenHeading,
                            color = LyricTextPrimary,
                            textAlign = TextAlign.Center
                        )
                        Spacer(modifier = Modifier.height(10.dp))
                        Text(
                            text = stringResource(R.string.trim_exporting_body),
                            style = LyricTextStyles.helpText,
                            color = LyricTextSecondary,
                            textAlign = TextAlign.Center
                        )
                        Spacer(modifier = Modifier.height(20.dp))
                        LinearProgressIndicator(
                            progress = { state.progress.coerceIn(0f, 1f) },
                            color = LyricAccent,
                            trackColor = Color(0xFFE5E5EA),
                            modifier = Modifier
                                .fillMaxWidth()
                                .height(8.dp)
                                .clip(RoundedCornerShape(50))
                        )
                        Spacer(modifier = Modifier.height(10.dp))
                        Text(
                            text = "${(state.progress * 100).roundToInt()}%",
                            style = LyricTextStyles.uiMedium,
                            color = LyricAccent
                        )
                        Spacer(modifier = Modifier.height(12.dp))
                        TextButton(
                            onClick = onCancel,
                            modifier = Modifier
                                .height(48.dp)
                                .testTag("export_cancel_button")
                        ) {
                            Text(
                                text = stringResource(R.string.fix_cancel),
                                style = LyricTextStyles.uiRegular,
                                color = LyricTextSecondary
                            )
                        }
                    }

                    state.isComplete || state.result != null -> {
                        Icon(
                            imageVector = Icons.Outlined.CheckCircle,
                            contentDescription = null,
                            tint = LyricAccent,
                            modifier = Modifier.size(48.dp)
                        )
                        Spacer(modifier = Modifier.height(14.dp))
                        Text(
                            text = stringResource(R.string.trim_exported_title),
                            style = LyricTextStyles.screenHeading,
                            color = LyricTextPrimary,
                            textAlign = TextAlign.Center
                        )
                        Spacer(modifier = Modifier.height(8.dp))
                        Text(
                            text = stringResource(R.string.trim_exported_body),
                            style = LyricTextStyles.helpText,
                            color = LyricTextSecondary,
                            textAlign = TextAlign.Center
                        )
                        Spacer(modifier = Modifier.height(20.dp))
                        PillPrimaryButton(
                            text = stringResource(R.string.trim_share),
                            onClick = onShare,
                            testTag = "export_share_button",
                            modifier = Modifier.fillMaxWidth()
                        )
                        Spacer(modifier = Modifier.height(8.dp))
                        TextButton(
                            onClick = onDone,
                            colors = ButtonDefaults.textButtonColors(contentColor = LyricAccent),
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

                    else -> {
                        Text(
                            text = stringResource(R.string.trim_export_failed),
                            style = LyricTextStyles.screenHeading,
                            color = LyricTextPrimary,
                            textAlign = TextAlign.Center
                        )
                        Spacer(modifier = Modifier.height(10.dp))
                        Text(
                            text = state.errorMessage.orEmpty(),
                            style = LyricTextStyles.helpText,
                            color = LyricTextSecondary,
                            textAlign = TextAlign.Center
                        )
                        Spacer(modifier = Modifier.height(20.dp))
                        PillPrimaryButton(
                            text = stringResource(R.string.trim_done),
                            onClick = onDone,
                            modifier = Modifier.fillMaxWidth()
                        )
                    }
                }
            }
        }
    }
}
