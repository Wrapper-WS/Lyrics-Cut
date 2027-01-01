package com.example.ui.screens

import androidx.activity.compose.BackHandler
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.animateColorAsState
import androidx.compose.animation.core.Spring
import androidx.compose.animation.core.spring
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.slideInVertically
import androidx.compose.animation.slideOutVertically
import androidx.compose.foundation.ExperimentalFoundationApi
import androidx.compose.foundation.background
import androidx.compose.foundation.combinedClickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.defaultMinSize
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.outlined.KeyboardArrowLeft
import androidx.compose.material.icons.automirrored.outlined.Undo
import androidx.compose.material.icons.outlined.Add
import androidx.compose.material.icons.outlined.Check
import androidx.compose.material.icons.outlined.Pause
import androidx.compose.material.icons.outlined.PlayArrow
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.Icon
import androidx.compose.material3.Slider
import androidx.compose.material3.SliderDefaults
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableLongStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.alpha
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.hapticfeedback.HapticFeedbackType
import androidx.compose.ui.platform.LocalHapticFeedback
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import com.example.R
import com.example.data.LyricDisplayMode
import com.example.data.LyricLine
import com.example.data.TimingEditTarget
import com.example.data.VideoProject
import com.example.data.formatTime
import com.example.data.formatTimeTenths
import com.example.ui.TranslationBannerState
import com.example.ui.components.FloatingCircleIconButton
import com.example.ui.components.LyricPreviewStage
import com.example.ui.components.PillPrimaryButton
import com.example.ui.theme.LyricAccent
import com.example.ui.theme.LyricAccentSoft
import com.example.ui.theme.LyricBackground
import com.example.ui.theme.LyricControlTrack
import com.example.ui.theme.LyricDarkButton
import com.example.ui.theme.LyricError
import com.example.ui.theme.LyricErrorSoft
import com.example.ui.theme.LyricSurface
import com.example.ui.theme.LyricSurfaceSubtle
import com.example.ui.theme.LyricTextMuted
import com.example.ui.theme.LyricTextPrimary
import com.example.ui.theme.LyricTextSecondary
import com.example.ui.theme.LyricTextStyles
import kotlinx.coroutines.delay

@Composable
fun FixLyricsScreen(
    project: VideoProject,
    isPlaying: Boolean,
    currentPositionMs: Long,
    durationMs: Long,
    displayMode: LyricDisplayMode,
    translationBanner: TranslationBannerState,
    canUndo: Boolean,
    saveCount: Int,
    timingTarget: TimingEditTarget?,
    editingLineId: String?,
    actionLineId: String?,
    splitLineId: String?,
    onBack: () -> Unit,
    onNext: () -> Unit,
    onOpenSettings: () -> Unit,
    onRetryTranslation: () -> Unit,
    onTogglePlay: () -> Unit,
    onSeek: (Long) -> Unit,
    onDisplayModeChange: (LyricDisplayMode) -> Unit,
    onTapLine: (String) -> Unit,
    onTapTime: (String, Boolean) -> Unit,
    onTapLineText: (String) -> Unit,
    onLongPressLine: (String) -> Unit,
    onAddLine: () -> Unit,
    onAddLineBelow: (String) -> Unit,
    onOpenSplit: (String) -> Unit,
    onConfirmSplit: (String, Int) -> Unit,
    onCloseSplit: () -> Unit,
    onJoinNext: (String) -> Unit,
    onUndo: () -> Unit,
    onCloseTimingModal: () -> Unit,
    onShiftTime: (String, Boolean, Long, Boolean) -> Unit,
    onSetTimeToNow: (String, Boolean, Boolean) -> Unit,
    onPlaySingleLine: (String) -> Unit,
    onCloseEditLine: () -> Unit,
    onSaveLineText: (String, String, String) -> Unit,
    onRemoveLine: (String) -> Unit,
    onCloseLineActions: () -> Unit
) {
    BackHandler(onBack = onBack)

    var isScrubbing by remember { mutableStateOf(false) }
    var scrubPositionMs by remember { mutableLongStateOf(0L) }
    val shownPositionMs = if (isScrubbing) scrubPositionMs else currentPositionMs

    val safeDuration = durationMs.coerceAtLeast(project.durationMs).coerceAtLeast(1_000L)
    val activeIndex = remember(project.lyrics, shownPositionMs) {
        if (project.lyrics.isEmpty()) -1
        else project.lyrics.indexOfLast { shownPositionMs >= it.startMs }.coerceAtLeast(0)
    }

    // Brief feedback pill for structural edits and undo
    var toastMessage by remember { mutableStateOf<String?>(null) }
    var toastOfferUndo by remember { mutableStateOf(false) }
    var toastSeq by remember { mutableLongStateOf(0L) }
    var showSavedBadge by remember { mutableStateOf(false) }

    LaunchedEffect(saveCount) {
        if (saveCount > 0) {
            showSavedBadge = true
            delay(2_200L)
            showSavedBadge = false
        }
    }

    LaunchedEffect(toastSeq) {
        if (toastMessage != null) {
            delay(3_200L)
            toastMessage = null
            toastOfferUndo = false
        }
    }

    fun showToast(message: String, offerUndo: Boolean = false) {
        toastMessage = message
        toastOfferUndo = offerUndo
        toastSeq += 1L
    }

    val deletedLabel = stringResource(R.string.fix_deleted_toast)
    val splitLabel = stringResource(R.string.fix_split_toast)
    val joinedLabel = stringResource(R.string.fix_joined_toast)
    val addedLabel = stringResource(R.string.fix_added_toast)
    val undoneLabel = stringResource(R.string.fix_undone_toast)

    val listState = rememberLazyListState()
    LaunchedEffect(activeIndex) {
        if (activeIndex < 0 || activeIndex >= project.lyrics.size) return@LaunchedEffect
        if (listState.isScrollInProgress && !isPlaying) return@LaunchedEffect
        val visibleItems = listState.layoutInfo.visibleItemsInfo
        val isComfortablyVisible = visibleItems.any { info ->
            info.index == activeIndex &&
                info.offset >= 0 &&
                info.offset + info.size <= listState.layoutInfo.viewportEndOffset
        }
        if (!isComfortablyVisible || isPlaying) {
            val targetIndex = (activeIndex - 1).coerceAtLeast(0)
            listState.animateScrollToItem(targetIndex)
        }
    }

    Box(
        modifier = Modifier
            .fillMaxSize()
            .background(LyricBackground)
            .statusBarsPadding()
            .navigationBarsPadding()
    ) {
        Column(
            horizontalAlignment = Alignment.CenterHorizontally,
            modifier = Modifier.fillMaxSize()
        ) {
            // Top bar (kept clean and symmetric: Back | Fix lyrics | Next)
            Box(
                modifier = Modifier
                    .fillMaxWidth()
                    .widthIn(max = 680.dp)
                    .padding(horizontal = 16.dp, vertical = 12.dp)
            ) {
                FloatingCircleIconButton(
                    icon = Icons.AutoMirrored.Outlined.KeyboardArrowLeft,
                    contentDescription = stringResource(R.string.fix_back_cd),
                    onClick = onBack,
                    testTag = "fix_back_button",
                    modifier = Modifier.align(Alignment.CenterStart)
                )
                Text(
                    text = stringResource(R.string.fix_title),
                    style = LyricTextStyles.topBarTitle,
                    color = LyricTextPrimary,
                    modifier = Modifier.align(Alignment.Center)
                )
                PillPrimaryButton(
                    text = stringResource(R.string.fix_next),
                    onClick = onNext,
                    testTag = "fix_next_button",
                    modifier = Modifier
                        .align(Alignment.CenterEnd)
                        .height(48.dp)
                )
            }

            Column(
                modifier = Modifier
                    .fillMaxSize()
                    .widthIn(max = 680.dp)
                    .padding(horizontal = 16.dp)
            ) {
                // Black live lyric preview card
                LyricPreviewStage(
                    lyrics = project.lyrics,
                    currentPositionMs = shownPositionMs,
                    displayMode = displayMode,
                    videoStyle = project.videoStyle,
                    title = project.title,
                    artist = project.artist,
                    trimStartMs = project.trimStartMs,
                    modifier = Modifier
                        .fillMaxWidth()
                        .height(260.dp)
                        .clip(RoundedCornerShape(24.dp))
                )

                Spacer(modifier = Modifier.height(12.dp))

                // Play/Pause + smooth scrubber + Time
                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    modifier = Modifier.fillMaxWidth()
                ) {
                    Surface(
                        onClick = onTogglePlay,
                        shape = CircleShape,
                        color = LyricAccent,
                        shadowElevation = 2.dp,
                        modifier = Modifier
                            .size(48.dp)
                            .testTag("fix_play_button")
                    ) {
                        Box(contentAlignment = Alignment.Center) {
                            Icon(
                                imageVector = if (isPlaying) Icons.Outlined.Pause else Icons.Outlined.PlayArrow,
                                contentDescription = if (isPlaying) {
                                    stringResource(R.string.fix_pause_cd)
                                } else {
                                    stringResource(R.string.fix_play_cd)
                                },
                                tint = Color.White,
                                modifier = Modifier.size(24.dp)
                            )
                        }
                    }
                    Spacer(modifier = Modifier.width(10.dp))
                    Slider(
                        value = shownPositionMs.toFloat().coerceIn(0f, safeDuration.toFloat()),
                        onValueChange = {
                            isScrubbing = true
                            scrubPositionMs = it.toLong()
                        },
                        onValueChangeFinished = {
                            val target = scrubPositionMs
                            isScrubbing = false
                            onSeek(target)
                        },
                        valueRange = 0f..safeDuration.toFloat(),
                        colors = SliderDefaults.colors(
                            thumbColor = LyricAccent,
                            activeTrackColor = LyricAccent,
                            inactiveTrackColor = LyricControlTrack
                        ),
                        modifier = Modifier
                            .weight(1f)
                            .testTag("fix_scrubber")
                    )
                    Spacer(modifier = Modifier.width(10.dp))
                    Text(
                        text = formatTime(shownPositionMs),
                        style = LyricTextStyles.uiRegular,
                        color = LyricTextPrimary
                    )
                }

                Spacer(modifier = Modifier.height(10.dp))

                // 3-way segmented control: Original / English / Both
                SegmentedDisplayControl(
                    selectedMode = displayMode,
                    onSelect = onDisplayModeChange
                )

                // Slim status + Undo bar
                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.SpaceBetween,
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(top = 6.dp, bottom = 4.dp)
                ) {
                    Row(
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(8.dp),
                        modifier = Modifier.padding(start = 6.dp)
                    ) {
                        val lineCountText = if (project.lyrics.size == 1) {
                            stringResource(R.string.fix_line_count_single)
                        } else {
                            stringResource(R.string.fix_line_count_many, project.lyrics.size)
                        }
                        Text(
                            text = lineCountText,
                            style = LyricTextStyles.smallMedium,
                            color = LyricTextSecondary
                        )
                        AnimatedVisibility(
                            visible = showSavedBadge,
                            enter = fadeIn(),
                            exit = fadeOut()
                        ) {
                            Row(
                                verticalAlignment = Alignment.CenterVertically,
                                horizontalArrangement = Arrangement.spacedBy(3.dp),
                                modifier = Modifier.testTag("fix_saved_indicator")
                            ) {
                                Icon(
                                    imageVector = Icons.Outlined.Check,
                                    contentDescription = null,
                                    tint = LyricAccent,
                                    modifier = Modifier.size(14.dp)
                                )
                                Text(
                                    text = stringResource(R.string.fix_saved),
                                    style = LyricTextStyles.smallMedium,
                                    color = LyricAccent
                                )
                            }
                        }
                    }

                    TextButton(
                        onClick = {
                            onUndo()
                            showToast(undoneLabel, offerUndo = false)
                        },
                        enabled = canUndo,
                        colors = ButtonDefaults.textButtonColors(
                            contentColor = LyricAccent,
                            disabledContentColor = LyricTextMuted
                        ),
                        modifier = Modifier
                            .height(48.dp)
                            .alpha(if (canUndo) 1f else 0.45f)
                            .testTag("fix_undo_button")
                    ) {
                        Icon(
                            imageVector = Icons.AutoMirrored.Outlined.Undo,
                            contentDescription = stringResource(R.string.fix_undo_cd),
                            modifier = Modifier.size(18.dp)
                        )
                        Spacer(modifier = Modifier.width(6.dp))
                        Text(
                            text = stringResource(R.string.fix_undo),
                            style = LyricTextStyles.smallMedium
                        )
                    }
                }

                when (translationBanner) {
                    TranslationBannerState.Idle -> Unit
                    is TranslationBannerState.Translating -> {
                        Surface(
                            shape = RoundedCornerShape(18.dp),
                            color = LyricAccentSoft,
                            modifier = Modifier
                                .fillMaxWidth()
                                .padding(bottom = 10.dp)
                                .testTag("fix_translating_banner")
                        ) {
                            Row(
                                verticalAlignment = Alignment.CenterVertically,
                                horizontalArrangement = Arrangement.spacedBy(12.dp),
                                modifier = Modifier.padding(horizontal = 16.dp, vertical = 12.dp)
                            ) {
                                CircularProgressIndicator(
                                    color = LyricAccent,
                                    strokeWidth = 2.dp,
                                    modifier = Modifier.size(18.dp)
                                )
                                Text(
                                    text = if (translationBanner.count == 1) {
                                        stringResource(R.string.fix_translating_one)
                                    } else {
                                        stringResource(R.string.fix_translating_many, translationBanner.count)
                                    },
                                    style = LyricTextStyles.smallMedium,
                                    color = LyricTextPrimary
                                )
                            }
                        }
                    }
                    TranslationBannerState.NeedsKey -> {
                        Surface(
                            shape = RoundedCornerShape(18.dp),
                            color = LyricAccentSoft,
                            modifier = Modifier
                                .fillMaxWidth()
                                .padding(bottom = 10.dp)
                        ) {
                            Row(
                                verticalAlignment = Alignment.CenterVertically,
                                horizontalArrangement = Arrangement.SpaceBetween,
                                modifier = Modifier.padding(start = 16.dp, end = 6.dp, top = 8.dp, bottom = 8.dp)
                            ) {
                                Text(
                                    text = stringResource(R.string.fix_no_english_hint),
                                    style = LyricTextStyles.smallRegular,
                                    color = LyricTextPrimary,
                                    modifier = Modifier.weight(1f)
                                )
                                TextButton(
                                    onClick = onOpenSettings,
                                    colors = ButtonDefaults.textButtonColors(contentColor = LyricAccent),
                                    modifier = Modifier
                                        .height(48.dp)
                                        .testTag("fix_open_settings_button")
                                ) {
                                    Text(
                                        text = stringResource(R.string.videos_settings),
                                        style = LyricTextStyles.smallMedium
                                    )
                                }
                            }
                        }
                    }
                    is TranslationBannerState.Error -> {
                        Surface(
                            shape = RoundedCornerShape(18.dp),
                            color = LyricErrorSoft,
                            modifier = Modifier
                                .fillMaxWidth()
                                .padding(bottom = 10.dp)
                                .testTag("fix_translation_error_banner")
                        ) {
                            Row(
                                verticalAlignment = Alignment.CenterVertically,
                                modifier = Modifier.padding(start = 16.dp, end = 6.dp, top = 8.dp, bottom = 8.dp)
                            ) {
                                Column(modifier = Modifier.weight(1f)) {
                                    Text(
                                        text = translationBanner.title,
                                        style = LyricTextStyles.smallMedium,
                                        color = LyricError
                                    )
                                    Text(
                                        text = translationBanner.message,
                                        style = LyricTextStyles.smallRegular,
                                        color = LyricTextPrimary
                                    )
                                }
                                if (translationBanner.isAuthError) {
                                    TextButton(
                                        onClick = onOpenSettings,
                                        colors = ButtonDefaults.textButtonColors(contentColor = LyricAccent),
                                        modifier = Modifier
                                            .height(48.dp)
                                            .testTag("fix_error_settings_button")
                                    ) {
                                        Text(
                                            text = stringResource(R.string.videos_settings),
                                            style = LyricTextStyles.smallMedium
                                        )
                                    }
                                } else {
                                    TextButton(
                                        onClick = onRetryTranslation,
                                        colors = ButtonDefaults.textButtonColors(contentColor = LyricAccent),
                                        modifier = Modifier
                                            .height(48.dp)
                                            .testTag("fix_retry_translation_button")
                                    ) {
                                        Text(
                                            text = stringResource(R.string.fix_try_again),
                                            style = LyricTextStyles.smallMedium
                                        )
                                    }
                                }
                            }
                        }
                    }
                }

                // Scrollable lyric line cards
                LazyColumn(
                    state = listState,
                    verticalArrangement = Arrangement.spacedBy(10.dp),
                    contentPadding = PaddingValues(bottom = 24.dp),
                    modifier = Modifier
                        .weight(1f)
                        .fillMaxWidth()
                ) {
                    if (project.lyrics.isEmpty()) {
                        item {
                            Surface(
                                shape = RoundedCornerShape(20.dp),
                                color = LyricSurface,
                                modifier = Modifier.fillMaxWidth()
                            ) {
                                Column(
                                    horizontalAlignment = Alignment.CenterHorizontally,
                                    modifier = Modifier.padding(24.dp)
                                ) {
                                    Text(
                                        text = stringResource(R.string.fix_no_lines),
                                        style = LyricTextStyles.helpText,
                                        color = LyricTextSecondary,
                                        textAlign = TextAlign.Center
                                    )
                                }
                            }
                        }
                    } else {
                        itemsIndexed(project.lyrics, key = { _, item -> item.id }) { index, line ->
                            val isActive = index == activeIndex
                            LyricLineCard(
                                line = line,
                                displayMode = displayMode,
                                isActive = isActive,
                                onTapLine = { onTapLine(line.id) },
                                onTapStartTime = { onTapTime(line.id, false) },
                                onTapEndTime = { onTapTime(line.id, true) },
                                onTapWords = { onTapLineText(line.id) },
                                onLongPressLine = { onLongPressLine(line.id) }
                            )
                        }
                    }

                    item {
                        Column(
                            horizontalAlignment = Alignment.CenterHorizontally,
                            modifier = Modifier
                                .fillMaxWidth()
                                .padding(top = 6.dp)
                        ) {
                            Text(
                                text = stringResource(R.string.fix_helper),
                                style = LyricTextStyles.helpText,
                                color = LyricTextSecondary,
                                textAlign = TextAlign.Center,
                                modifier = Modifier.padding(horizontal = 16.dp)
                            )
                            Spacer(modifier = Modifier.height(8.dp))
                            TextButton(
                                onClick = onAddLine,
                                colors = ButtonDefaults.textButtonColors(contentColor = LyricAccent),
                                modifier = Modifier
                                    .height(48.dp)
                                    .testTag("fix_add_line_button")
                            ) {
                                Icon(
                                    imageVector = Icons.Outlined.Add,
                                    contentDescription = null,
                                    modifier = Modifier.size(18.dp)
                                )
                                Spacer(modifier = Modifier.width(6.dp))
                                Text(
                                    text = stringResource(R.string.fix_add_line),
                                    style = LyricTextStyles.uiMedium
                                )
                            }
                        }
                    }
                }
            }
        }

        // Transient bottom feedback pill with quick Undo
        AnimatedVisibility(
            visible = toastMessage != null,
            enter = fadeIn() + slideInVertically { it / 2 },
            exit = fadeOut() + slideOutVertically { it / 2 },
            modifier = Modifier
                .align(Alignment.BottomCenter)
                .padding(horizontal = 20.dp, vertical = 18.dp)
        ) {
            Surface(
                shape = CircleShape,
                color = LyricDarkButton,
                shadowElevation = 6.dp,
                modifier = Modifier.testTag("fix_toast_pill")
            ) {
                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    modifier = Modifier.padding(
                        start = 20.dp,
                        end = if (toastOfferUndo && canUndo) 8.dp else 20.dp,
                        top = 4.dp,
                        bottom = 4.dp
                    )
                ) {
                    Text(
                        text = toastMessage.orEmpty(),
                        style = LyricTextStyles.smallMedium,
                        color = Color.White,
                        modifier = Modifier.padding(vertical = 10.dp)
                    )
                    if (toastOfferUndo && canUndo) {
                        Spacer(modifier = Modifier.width(8.dp))
                        TextButton(
                            onClick = {
                                onUndo()
                                showToast(undoneLabel, offerUndo = false)
                            },
                            colors = ButtonDefaults.textButtonColors(contentColor = Color(0xFFC5BFFF)),
                            modifier = Modifier
                                .height(48.dp)
                                .testTag("fix_toast_undo_button")
                        ) {
                            Text(
                                text = stringResource(R.string.fix_undo),
                                style = LyricTextStyles.smallMedium
                            )
                        }
                    }
                }
            }
        }
    }

    // Change timing modal
    if (timingTarget != null) {
        val line = project.lyrics.firstOrNull { it.id == timingTarget.lineId }
        if (line != null) {
            ChangeTimingDialog(
                line = line,
                isEndTime = timingTarget.isEndTime,
                onDismiss = onCloseTimingModal,
                onShift = { deltaMs, moveFollowing ->
                    onShiftTime(line.id, timingTarget.isEndTime, deltaMs, moveFollowing)
                },
                onSetToNow = { moveFollowing ->
                    onSetTimeToNow(line.id, timingTarget.isEndTime, moveFollowing)
                },
                onPlayLine = { onPlaySingleLine(line.id) }
            )
        }
    }

    // Edit line words modal
    if (editingLineId != null) {
        val line = project.lyrics.firstOrNull { it.id == editingLineId }
        if (line != null) {
            EditLineDialog(
                line = line,
                onDismiss = onCloseEditLine,
                onSave = { original, english ->
                    onSaveLineText(line.id, original, english)
                    onCloseEditLine()
                },
                onDelete = {
                    onRemoveLine(line.id)
                    showToast(deletedLabel, offerUndo = true)
                }
            )
        }
    }

    // Long-press line options modal
    if (actionLineId != null) {
        val idx = project.lyrics.indexOfFirst { it.id == actionLineId }
        val line = project.lyrics.getOrNull(idx)
        if (line != null) {
            val wordCount = line.originalText.trim().split(Regex("\\s+")).count { it.isNotEmpty() }
            LineActionsDialog(
                line = line,
                canSplit = wordCount >= 2,
                canJoinNext = idx in 0 until project.lyrics.lastIndex,
                onDismiss = onCloseLineActions,
                onAddBelow = {
                    onAddLineBelow(line.id)
                    showToast(addedLabel, offerUndo = true)
                },
                onSplit = { onOpenSplit(line.id) },
                onJoinNext = {
                    onJoinNext(line.id)
                    showToast(joinedLabel, offerUndo = true)
                },
                onDelete = {
                    onRemoveLine(line.id)
                    showToast(deletedLabel, offerUndo = true)
                }
            )
        }
    }

    // Split line word-break picker
    if (splitLineId != null) {
        val line = project.lyrics.firstOrNull { it.id == splitLineId }
        if (line != null) {
            SplitLineDialog(
                line = line,
                onDismiss = onCloseSplit,
                onConfirmSplit = { splitAfterWordIndex ->
                    onConfirmSplit(line.id, splitAfterWordIndex)
                    showToast(splitLabel, offerUndo = true)
                }
            )
        }
    }
}

@Composable
private fun SegmentedDisplayControl(
    selectedMode: LyricDisplayMode,
    onSelect: (LyricDisplayMode) -> Unit
) {
    val options = listOf(
        LyricDisplayMode.ORIGINAL to stringResource(R.string.fix_tab_original),
        LyricDisplayMode.ENGLISH to stringResource(R.string.fix_tab_english),
        LyricDisplayMode.BOTH to stringResource(R.string.fix_tab_both)
    )
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .clip(RoundedCornerShape(50))
            .background(LyricControlTrack)
            .padding(4.dp)
    ) {
        options.forEach { (mode, label) ->
            val selected = mode == selectedMode
            Surface(
                onClick = { onSelect(mode) },
                shape = RoundedCornerShape(50),
                color = if (selected) LyricSurface else Color.Transparent,
                shadowElevation = if (selected) 2.dp else 0.dp,
                modifier = Modifier
                    .weight(1f)
                    .height(48.dp)
                    .testTag("fix_tab_${mode.name.lowercase()}")
            ) {
                Box(contentAlignment = Alignment.Center) {
                    Text(
                        text = label,
                        style = if (selected) LyricTextStyles.uiMedium else LyricTextStyles.uiRegular,
                        color = if (selected) LyricTextPrimary else LyricTextSecondary,
                        maxLines = 1
                    )
                }
            }
        }
    }
}

@OptIn(ExperimentalFoundationApi::class)
@Composable
private fun LyricLineCard(
    line: LyricLine,
    displayMode: LyricDisplayMode,
    isActive: Boolean,
    onTapLine: () -> Unit,
    onTapStartTime: () -> Unit,
    onTapEndTime: () -> Unit,
    onTapWords: () -> Unit,
    onLongPressLine: () -> Unit
) {
    val haptic = LocalHapticFeedback.current
    val cardColor by animateColorAsState(
        targetValue = if (isActive) LyricAccentSoft else LyricSurface,
        animationSpec = spring(stiffness = Spring.StiffnessMediumLow),
        label = "line_card_bg"
    )
    val triggerLongPress: () -> Unit = {
        haptic.performHapticFeedback(HapticFeedbackType.LongPress)
        onLongPressLine()
    }

    Surface(
        shape = RoundedCornerShape(20.dp),
        color = cardColor,
        shadowElevation = if (isActive) 0.dp else 1.dp,
        modifier = Modifier
            .fillMaxWidth()
            .clip(RoundedCornerShape(20.dp))
            .combinedClickable(
                onClick = onTapLine,
                onLongClick = triggerLongPress
            )
            .testTag("lyric_line_card_${line.id}")
    ) {
        Row(
            verticalAlignment = Alignment.CenterVertically,
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = 10.dp, vertical = 8.dp)
        ) {
            TimeChip(
                timeText = formatTimeTenths(line.startMs),
                onClick = onTapStartTime,
                testTag = "line_start_time_${line.id}"
            )
            Box(
                contentAlignment = Alignment.Center,
                modifier = Modifier
                    .weight(1f)
                    .padding(horizontal = 6.dp)
            ) {
                Column(
                    horizontalAlignment = Alignment.CenterHorizontally,
                    verticalArrangement = Arrangement.Center,
                    modifier = Modifier
                        .defaultMinSize(minHeight = 48.dp)
                        .clip(RoundedCornerShape(12.dp))
                        .combinedClickable(
                            onClick = onTapWords,
                            onLongClick = triggerLongPress
                        )
                        .padding(horizontal = 10.dp, vertical = 8.dp)
                        .testTag("lyric_line_words_${line.id}")
                ) {
                    val lineStyle = if (isActive) {
                        LyricTextStyles.lyricLine.copy(fontWeight = FontWeight.Medium)
                    } else {
                        LyricTextStyles.lyricLine
                    }
                    when (displayMode) {
                        LyricDisplayMode.ORIGINAL -> {
                            Text(
                                text = line.originalText,
                                style = lineStyle,
                                color = LyricTextPrimary,
                                textAlign = TextAlign.Center
                            )
                        }
                        LyricDisplayMode.ENGLISH -> {
                            Text(
                                text = line.englishText.ifBlank { line.originalText },
                                style = lineStyle,
                                color = if (line.englishText.isNotBlank()) LyricTextPrimary else LyricTextSecondary,
                                textAlign = TextAlign.Center
                            )
                        }
                        LyricDisplayMode.BOTH -> {
                            Text(
                                text = line.originalText,
                                style = lineStyle,
                                color = LyricTextPrimary,
                                textAlign = TextAlign.Center
                            )
                            if (line.englishText.isNotBlank()) {
                                Spacer(modifier = Modifier.height(3.dp))
                                Text(
                                    text = line.englishText,
                                    style = LyricTextStyles.smallRegular,
                                    color = LyricTextSecondary,
                                    textAlign = TextAlign.Center
                                )
                            }
                        }
                    }
                    if (line.needsCheck) {
                        Spacer(modifier = Modifier.height(6.dp))
                        Surface(
                            shape = CircleShape,
                            color = if (isActive) LyricSurface else LyricAccentSoft,
                            modifier = Modifier.testTag("line_please_check_${line.id}")
                        ) {
                            Text(
                                text = stringResource(R.string.fix_please_check),
                                style = LyricTextStyles.smallMedium,
                                color = LyricAccent,
                                modifier = Modifier.padding(horizontal = 10.dp, vertical = 2.dp)
                            )
                        }
                    }
                }
            }
            TimeChip(
                timeText = formatTimeTenths(line.endMs),
                onClick = onTapEndTime,
                testTag = "line_end_time_${line.id}"
            )
        }
    }
}

@Composable
private fun TimeChip(
    timeText: String,
    onClick: () -> Unit,
    testTag: String
) {
    Surface(
        onClick = onClick,
        shape = CircleShape,
        color = LyricSurfaceSubtle,
        modifier = Modifier
            .size(width = 64.dp, height = 48.dp)
            .testTag(testTag)
    ) {
        Box(contentAlignment = Alignment.Center) {
            Text(
                text = timeText,
                style = LyricTextStyles.smallMedium,
                color = LyricTextPrimary,
                maxLines = 1
            )
        }
    }
}
