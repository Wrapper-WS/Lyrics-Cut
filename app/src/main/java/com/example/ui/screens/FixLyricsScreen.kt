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
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.ExperimentalFoundationApi
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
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
import androidx.compose.material.icons.outlined.AutoFixHigh
import androidx.compose.material.icons.outlined.Check
import androidx.compose.material.icons.outlined.CheckCircle
import androidx.compose.material.icons.outlined.Checklist
import androidx.compose.material.icons.outlined.Close
import androidx.compose.material.icons.outlined.ContentPaste
import androidx.compose.material.icons.outlined.Pause
import androidx.compose.material.icons.outlined.PlayArrow
import androidx.compose.material.icons.outlined.RadioButtonUnchecked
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
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.example.R
import com.example.data.LyricDisplayMode
import com.example.data.LyricLine
import com.example.data.PendingRememberCorrection
import com.example.data.SimilarChangeSuggestion
import com.example.data.TimingEditTarget
import com.example.data.VideoProject
import com.example.data.formatTime
import com.example.data.formatTimeTenths
import com.example.ui.PasteLyricsResult
import com.example.ui.RegroupBannerState
import com.example.ui.TranslationBannerState
import com.example.ui.components.FloatingCircleIconButton
import com.example.ui.components.LyricPreviewStage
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
    regroupBanner: RegroupBannerState,
    regroupFeedback: Pair<Long, String>?,
    isMultiSelectMode: Boolean,
    selectedLineIds: Set<String>,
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
    onRegroupLines: () -> Unit,
    onDismissRegroupBanner: () -> Unit,
    onConsumeRegroupFeedback: () -> Unit,
    onEnterMultiSelect: () -> Unit,
    onExitMultiSelect: () -> Unit,
    onToggleLineSelection: (String) -> Unit,
    onJoinSelectedLines: () -> Int,
    onPasteCorrectLyrics: (String) -> PasteLyricsResult,
    similarSuggestion: SimilarChangeSuggestion?,
    isSimilarReviewOpen: Boolean,
    onOpenSimilarReview: () -> Unit,
    onCloseSimilarReview: () -> Unit,
    onDismissSimilarSuggestion: () -> Unit,
    onApplySimilarMatches: (Set<String>) -> Int,
    onApplyWordingToSelected: (String) -> Int,
    onPlayTimeRange: (Long, Long) -> Unit,
    pendingRememberCorrection: PendingRememberCorrection?,
    onAcceptRememberCorrection: () -> Unit,
    onDismissRememberCorrection: () -> Unit,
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
    BackHandler {
        if (isMultiSelectMode) onExitMultiSelect() else onBack()
    }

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
    var showPasteCorrectDialog by remember { mutableStateOf(false) }
    var showUseWordingDialog by remember { mutableStateOf(false) }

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
    val joinedManyFormat = stringResource(R.string.fix_joined_many_toast)
    val pastedFormat = stringResource(R.string.fix_pasted_toast)
    val pastedCheckFormat = stringResource(R.string.fix_pasted_check_toast)
    val similarAppliedOne = stringResource(R.string.fix_similar_applied_one)
    val similarAppliedManyFormat = stringResource(R.string.fix_similar_applied_many)
    val wordingUpdatedFormat = stringResource(R.string.fix_wording_updated_toast)
    val rememberSavedLabel = stringResource(R.string.fix_remember_saved_toast)

    LaunchedEffect(regroupFeedback?.first) {
        val feedback = regroupFeedback ?: return@LaunchedEffect
        showToast(feedback.second, offerUndo = true)
        onConsumeRegroupFeedback()
    }

    val selectedIndices = remember(project.lyrics, selectedLineIds) {
        project.lyrics.indices.filter { project.lyrics[it].id in selectedLineIds }
    }
    val selectedLines = remember(project.lyrics, selectedIndices) {
        selectedIndices.map { project.lyrics[it] }
    }
    val canJoinSelected = selectedIndices.size >= 2 &&
        selectedIndices.zipWithNext().all { (a, b) -> b == a + 1 }
    val canUseWording = selectedIndices.size >= 2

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
            // Compact top bar (~15% smaller visually, all touch targets >= 48dp)
            Box(
                modifier = Modifier
                    .fillMaxWidth()
                    .widthIn(max = 680.dp)
                    .padding(horizontal = 16.dp, vertical = 4.dp)
            ) {
                FloatingCircleIconButton(
                    icon = Icons.AutoMirrored.Outlined.KeyboardArrowLeft,
                    contentDescription = stringResource(R.string.fix_back_cd),
                    onClick = onBack,
                    visualSize = 40.dp,
                    iconSize = 19.dp,
                    testTag = "fix_back_button",
                    modifier = Modifier.align(Alignment.CenterStart)
                )
                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(5.dp),
                    modifier = Modifier.align(Alignment.Center)
                ) {
                    Text(
                        text = stringResource(R.string.fix_title),
                        style = LyricTextStyles.topBarTitle.copy(
                            fontSize = 18.sp,
                            lineHeight = 22.sp
                        ),
                        color = LyricTextPrimary
                    )
                    AnimatedVisibility(
                        visible = showSavedBadge,
                        enter = fadeIn(),
                        exit = fadeOut()
                    ) {
                        Icon(
                            imageVector = Icons.Outlined.Check,
                            contentDescription = stringResource(R.string.fix_saved),
                            tint = LyricAccent,
                            modifier = Modifier
                                .size(15.dp)
                                .testTag("fix_saved_indicator")
                        )
                    }
                }
                Box(
                    contentAlignment = Alignment.Center,
                    modifier = Modifier
                        .align(Alignment.CenterEnd)
                        .defaultMinSize(minWidth = 48.dp, minHeight = 48.dp)
                        .clip(RoundedCornerShape(50))
                        .clickable(onClick = onNext)
                        .testTag("fix_next_button")
                ) {
                    Surface(
                        shape = RoundedCornerShape(50),
                        color = LyricAccent,
                        modifier = Modifier.height(40.dp)
                    ) {
                        Box(
                            contentAlignment = Alignment.Center,
                            modifier = Modifier.padding(horizontal = 18.dp)
                        ) {
                            Text(
                                text = stringResource(R.string.fix_next),
                                style = LyricTextStyles.uiSemiBold.copy(
                                    fontSize = 13.5.sp,
                                    lineHeight = 17.sp
                                ),
                                color = Color.White,
                                maxLines = 1
                            )
                        }
                    }
                }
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

                Spacer(modifier = Modifier.height(8.dp))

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
                        style = LyricTextStyles.uiRegular.copy(
                            fontSize = 13.5.sp,
                            lineHeight = 17.sp,
                            fontFeatureSettings = "tnum"
                        ),
                        color = LyricTextPrimary
                    )
                }

                Spacer(modifier = Modifier.height(6.dp))

                // 3-way segmented control: Original / English / Both
                SegmentedDisplayControl(
                    selectedMode = displayMode,
                    onSelect = onDisplayModeChange
                )

                // Compact toolbar: Regroup lines | Select | Undo (all 48dp touch targets)
                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.SpaceBetween,
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(top = 0.dp, bottom = 0.dp)
                ) {
                    val isRegrouping = regroupBanner is RegroupBannerState.Working
                    TextButton(
                        onClick = onRegroupLines,
                        enabled = project.lyrics.isNotEmpty() && !isRegrouping,
                        contentPadding = PaddingValues(horizontal = 6.dp),
                        colors = ButtonDefaults.textButtonColors(
                            contentColor = LyricAccent,
                            disabledContentColor = LyricTextMuted
                        ),
                        modifier = Modifier
                            .height(48.dp)
                            .alpha(if (project.lyrics.isNotEmpty() && !isRegrouping) 1f else 0.45f)
                            .testTag("fix_regroup_button")
                    ) {
                        Icon(
                            imageVector = Icons.Outlined.AutoFixHigh,
                            contentDescription = null,
                            modifier = Modifier.size(15.dp)
                        )
                        Spacer(modifier = Modifier.width(4.dp))
                        Text(
                            text = stringResource(R.string.fix_regroup_lines),
                            style = LyricTextStyles.smallMedium.copy(
                                fontSize = 11.5.sp,
                                lineHeight = 14.sp
                            ),
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis
                        )
                    }

                    TextButton(
                        onClick = {
                            if (isMultiSelectMode) onExitMultiSelect() else onEnterMultiSelect()
                        },
                        enabled = project.lyrics.size >= 2,
                        contentPadding = PaddingValues(horizontal = 6.dp),
                        colors = ButtonDefaults.textButtonColors(
                            contentColor = if (isMultiSelectMode) LyricAccent else LyricTextSecondary,
                            disabledContentColor = LyricTextMuted
                        ),
                        modifier = Modifier
                            .height(48.dp)
                            .alpha(if (project.lyrics.size >= 2) 1f else 0.45f)
                            .testTag("fix_select_mode_button")
                    ) {
                        Icon(
                            imageVector = Icons.Outlined.Checklist,
                            contentDescription = null,
                            modifier = Modifier.size(15.dp)
                        )
                        Spacer(modifier = Modifier.width(4.dp))
                        Text(
                            text = stringResource(
                                if (isMultiSelectMode) R.string.fix_cancel else R.string.fix_select
                            ),
                            style = LyricTextStyles.smallMedium.copy(
                                fontSize = 11.5.sp,
                                lineHeight = 14.sp
                            ),
                            maxLines = 1
                        )
                    }

                    TextButton(
                        onClick = {
                            onUndo()
                            showToast(undoneLabel, offerUndo = false)
                        },
                        enabled = canUndo,
                        contentPadding = PaddingValues(horizontal = 6.dp),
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
                            modifier = Modifier.size(15.dp)
                        )
                        Spacer(modifier = Modifier.width(4.dp))
                        Text(
                            text = stringResource(R.string.fix_undo),
                            style = LyricTextStyles.smallMedium.copy(
                                fontSize = 11.5.sp,
                                lineHeight = 14.sp
                            ),
                            maxLines = 1
                        )
                    }
                }

                // Always-reachable Paste correct lyrics button (48dp touch target, slim pill)
                Box(
                    contentAlignment = Alignment.Center,
                    modifier = Modifier
                        .fillMaxWidth()
                        .height(48.dp)
                        .clip(RoundedCornerShape(50))
                        .clickable { showPasteCorrectDialog = true }
                        .testTag("fix_paste_correct_button")
                ) {
                    Surface(
                        shape = RoundedCornerShape(50),
                        color = LyricAccentSoft,
                        modifier = Modifier.height(34.dp)
                    ) {
                        Row(
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(6.dp),
                            modifier = Modifier.padding(horizontal = 14.dp)
                        ) {
                            Icon(
                                imageVector = Icons.Outlined.ContentPaste,
                                contentDescription = null,
                                tint = LyricAccent,
                                modifier = Modifier.size(15.dp)
                            )
                            Text(
                                text = stringResource(R.string.fix_paste_correct),
                                style = LyricTextStyles.smallMedium.copy(
                                    fontSize = 12.sp,
                                    lineHeight = 15.sp
                                ),
                                color = LyricAccent,
                                maxLines = 1
                            )
                        }
                    }
                }

                AnimatedVisibility(visible = pendingRememberCorrection != null) {
                    val pending = pendingRememberCorrection
                    if (pending != null) {
                        Surface(
                            shape = RoundedCornerShape(16.dp),
                            color = LyricAccentSoft,
                            modifier = Modifier
                                .fillMaxWidth()
                                .padding(bottom = 8.dp)
                                .testTag("fix_remember_correction_bar")
                        ) {
                            Row(
                                verticalAlignment = Alignment.CenterVertically,
                                modifier = Modifier.padding(start = 14.dp, end = 4.dp, top = 4.dp, bottom = 4.dp)
                            ) {
                                Column(modifier = Modifier.weight(1f)) {
                                    Text(
                                        text = stringResource(R.string.fix_remember_title),
                                        style = LyricTextStyles.smallMedium.copy(fontSize = 12.sp),
                                        color = LyricTextPrimary
                                    )
                                    Text(
                                        text = "\"${pending.heardText}\" → \"${pending.correctText}\"",
                                        style = LyricTextStyles.smallRegular.copy(fontSize = 11.5.sp),
                                        color = LyricTextSecondary,
                                        maxLines = 1,
                                        overflow = TextOverflow.Ellipsis
                                    )
                                }
                                TextButton(
                                    onClick = {
                                        onAcceptRememberCorrection()
                                        showToast(rememberSavedLabel, offerUndo = false)
                                    },
                                    colors = ButtonDefaults.textButtonColors(contentColor = LyricAccent),
                                    modifier = Modifier
                                        .height(48.dp)
                                        .testTag("fix_remember_save_button")
                                ) {
                                    Text(
                                        text = stringResource(R.string.fix_remember_save),
                                        style = LyricTextStyles.smallMedium
                                    )
                                }
                                TextButton(
                                    onClick = onDismissRememberCorrection,
                                    colors = ButtonDefaults.textButtonColors(contentColor = LyricTextSecondary),
                                    modifier = Modifier
                                        .height(48.dp)
                                        .testTag("fix_remember_no_button")
                                ) {
                                    Text(
                                        text = stringResource(R.string.fix_remember_no),
                                        style = LyricTextStyles.smallMedium
                                    )
                                }
                            }
                        }
                    }
                }

                when (regroupBanner) {
                    RegroupBannerState.Idle -> Unit
                    is RegroupBannerState.Working -> {
                        Surface(
                            shape = RoundedCornerShape(16.dp),
                            color = LyricAccentSoft,
                            modifier = Modifier
                                .fillMaxWidth()
                                .padding(bottom = 8.dp)
                                .testTag("fix_regrouping_banner")
                        ) {
                            Row(
                                verticalAlignment = Alignment.CenterVertically,
                                horizontalArrangement = Arrangement.spacedBy(10.dp),
                                modifier = Modifier.padding(horizontal = 14.dp, vertical = 10.dp)
                            ) {
                                CircularProgressIndicator(
                                    color = LyricAccent,
                                    strokeWidth = 2.dp,
                                    modifier = Modifier.size(16.dp)
                                )
                                Text(
                                    text = regroupBanner.status,
                                    style = LyricTextStyles.smallMedium,
                                    color = LyricTextPrimary
                                )
                            }
                        }
                    }
                    RegroupBannerState.NeedsKey -> {
                        Surface(
                            shape = RoundedCornerShape(16.dp),
                            color = LyricAccentSoft,
                            modifier = Modifier
                                .fillMaxWidth()
                                .padding(bottom = 8.dp)
                        ) {
                            Row(
                                verticalAlignment = Alignment.CenterVertically,
                                modifier = Modifier.padding(start = 14.dp, end = 2.dp, top = 4.dp, bottom = 4.dp)
                            ) {
                                Text(
                                    text = stringResource(R.string.fix_regroup_needs_key),
                                    style = LyricTextStyles.smallRegular,
                                    color = LyricTextPrimary,
                                    modifier = Modifier.weight(1f)
                                )
                                TextButton(
                                    onClick = onOpenSettings,
                                    colors = ButtonDefaults.textButtonColors(contentColor = LyricAccent),
                                    modifier = Modifier.height(48.dp)
                                ) {
                                    Text(
                                        text = stringResource(R.string.videos_settings),
                                        style = LyricTextStyles.smallMedium
                                    )
                                }
                                Box(
                                    contentAlignment = Alignment.Center,
                                    modifier = Modifier
                                        .size(48.dp)
                                        .clip(CircleShape)
                                        .clickable(onClick = onDismissRegroupBanner)
                                ) {
                                    Icon(
                                        imageVector = Icons.Outlined.Close,
                                        contentDescription = stringResource(R.string.fix_cancel),
                                        tint = LyricTextSecondary,
                                        modifier = Modifier.size(18.dp)
                                    )
                                }
                            }
                        }
                    }
                    is RegroupBannerState.Error -> {
                        Surface(
                            shape = RoundedCornerShape(16.dp),
                            color = LyricErrorSoft,
                            modifier = Modifier
                                .fillMaxWidth()
                                .padding(bottom = 8.dp)
                                .testTag("fix_regroup_error_banner")
                        ) {
                            Row(
                                verticalAlignment = Alignment.CenterVertically,
                                modifier = Modifier.padding(start = 14.dp, end = 2.dp, top = 4.dp, bottom = 4.dp)
                            ) {
                                Column(modifier = Modifier.weight(1f)) {
                                    Text(
                                        text = regroupBanner.title,
                                        style = LyricTextStyles.smallMedium,
                                        color = LyricError
                                    )
                                    Text(
                                        text = regroupBanner.message,
                                        style = LyricTextStyles.smallRegular,
                                        color = LyricTextPrimary
                                    )
                                }
                                TextButton(
                                    onClick = if (regroupBanner.isAuthError) onOpenSettings else onRegroupLines,
                                    colors = ButtonDefaults.textButtonColors(contentColor = LyricAccent),
                                    modifier = Modifier.height(48.dp)
                                ) {
                                    Text(
                                        text = stringResource(
                                            if (regroupBanner.isAuthError) R.string.videos_settings else R.string.fix_try_again
                                        ),
                                        style = LyricTextStyles.smallMedium
                                    )
                                }
                                Box(
                                    contentAlignment = Alignment.Center,
                                    modifier = Modifier
                                        .size(48.dp)
                                        .clip(CircleShape)
                                        .clickable(onClick = onDismissRegroupBanner)
                                ) {
                                    Icon(
                                        imageVector = Icons.Outlined.Close,
                                        contentDescription = stringResource(R.string.fix_cancel),
                                        tint = LyricTextSecondary,
                                        modifier = Modifier.size(18.dp)
                                    )
                                }
                            }
                        }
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
                    verticalArrangement = Arrangement.spacedBy(7.dp),
                    contentPadding = PaddingValues(
                        bottom = when {
                            isMultiSelectMode -> 132.dp
                            similarSuggestion != null -> 88.dp
                            else -> 24.dp
                        }
                    ),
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
                                isMultiSelectMode = isMultiSelectMode,
                                isSelected = line.id in selectedLineIds,
                                onTapLine = {
                                    if (isMultiSelectMode) onToggleLineSelection(line.id)
                                    else onTapLine(line.id)
                                },
                                onTapStartTime = { onTapTime(line.id, false) },
                                onTapEndTime = { onTapTime(line.id, true) },
                                onTapWords = {
                                    if (isMultiSelectMode) onToggleLineSelection(line.id)
                                    else onTapLineText(line.id)
                                },
                                onLongPressLine = {
                                    if (isMultiSelectMode) onToggleLineSelection(line.id)
                                    else onLongPressLine(line.id)
                                }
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

        // Multi-select bottom action bar for Use this wording (any 2+) and Join lines (adjacent 2+)
        AnimatedVisibility(
            visible = isMultiSelectMode,
            enter = fadeIn() + slideInVertically { it / 2 },
            exit = fadeOut() + slideOutVertically { it / 2 },
            modifier = Modifier
                .align(Alignment.BottomCenter)
                .fillMaxWidth()
                .widthIn(max = 680.dp)
                .padding(horizontal = 16.dp, vertical = 14.dp)
        ) {
            Surface(
                shape = RoundedCornerShape(24.dp),
                color = LyricDarkButton,
                shadowElevation = 6.dp,
                modifier = Modifier
                    .fillMaxWidth()
                    .testTag("fix_multiselect_bar")
            ) {
                Column(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(start = 10.dp, end = 10.dp, top = 4.dp, bottom = 8.dp)
                ) {
                    Row(
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.SpaceBetween,
                        modifier = Modifier.fillMaxWidth()
                    ) {
                        TextButton(
                            onClick = onExitMultiSelect,
                            colors = ButtonDefaults.textButtonColors(contentColor = Color.White.copy(alpha = 0.85f)),
                            modifier = Modifier
                                .height(48.dp)
                                .testTag("fix_multiselect_cancel")
                        ) {
                            Text(
                                text = stringResource(R.string.fix_cancel),
                                style = LyricTextStyles.smallMedium
                            )
                        }
                        val statusText = when {
                            selectedIndices.isEmpty() -> stringResource(R.string.fix_select_lines_hint)
                            selectedIndices.size == 1 -> stringResource(R.string.fix_selected_count, 1)
                            else -> stringResource(R.string.fix_selected_count, selectedIndices.size)
                        }
                        Text(
                            text = statusText,
                            style = LyricTextStyles.smallMedium.copy(fontSize = 12.sp),
                            color = Color.White,
                            textAlign = TextAlign.End,
                            maxLines = 1,
                            modifier = Modifier.padding(end = 8.dp)
                        )
                    }

                    Row(
                        horizontalArrangement = Arrangement.spacedBy(8.dp),
                        modifier = Modifier.fillMaxWidth()
                    ) {
                        Surface(
                            onClick = { if (canUseWording) showUseWordingDialog = true },
                            enabled = canUseWording,
                            shape = RoundedCornerShape(50),
                            color = if (canUseWording) Color.White.copy(alpha = 0.16f) else Color.White.copy(alpha = 0.08f),
                            modifier = Modifier
                                .weight(1f)
                                .height(48.dp)
                                .testTag("fix_use_wording_button")
                        ) {
                            Box(
                                contentAlignment = Alignment.Center,
                                modifier = Modifier.padding(horizontal = 12.dp)
                            ) {
                                Text(
                                    text = stringResource(R.string.fix_use_wording),
                                    style = LyricTextStyles.smallMedium.copy(fontSize = 12.5.sp),
                                    color = if (canUseWording) Color.White else Color.White.copy(alpha = 0.4f),
                                    maxLines = 1,
                                    overflow = TextOverflow.Ellipsis
                                )
                            }
                        }

                        Surface(
                            onClick = {
                                if (canJoinSelected) {
                                    val joinedCount = onJoinSelectedLines()
                                    if (joinedCount >= 2) {
                                        showToast(
                                            String.format(java.util.Locale.getDefault(), joinedManyFormat, joinedCount),
                                            offerUndo = true
                                        )
                                    }
                                }
                            },
                            enabled = canJoinSelected,
                            shape = RoundedCornerShape(50),
                            color = if (canJoinSelected) LyricAccent else Color.White.copy(alpha = 0.12f),
                            modifier = Modifier
                                .weight(1f)
                                .height(48.dp)
                                .testTag("fix_join_selected_button")
                        ) {
                            Box(
                                contentAlignment = Alignment.Center,
                                modifier = Modifier.padding(horizontal = 12.dp)
                            ) {
                                Text(
                                    text = stringResource(R.string.fix_join_lines),
                                    style = LyricTextStyles.smallMedium.copy(fontSize = 12.5.sp),
                                    color = if (canJoinSelected) Color.White else Color.White.copy(alpha = 0.4f),
                                    maxLines = 1,
                                    overflow = TextOverflow.Ellipsis
                                )
                            }
                        }
                    }
                }
            }
        }

        // Non-interrupting bottom bar when similar lines are found elsewhere in the song
        AnimatedVisibility(
            visible = similarSuggestion != null && !isMultiSelectMode,
            enter = fadeIn() + slideInVertically { it / 2 },
            exit = fadeOut() + slideOutVertically { it / 2 },
            modifier = Modifier
                .align(Alignment.BottomCenter)
                .fillMaxWidth()
                .widthIn(max = 680.dp)
                .padding(horizontal = 16.dp, vertical = 14.dp)
        ) {
            val suggestion = similarSuggestion
            if (suggestion != null) {
                Surface(
                    shape = RoundedCornerShape(50),
                    color = LyricDarkButton,
                    shadowElevation = 6.dp,
                    modifier = Modifier
                        .fillMaxWidth()
                        .testTag("fix_similar_bar")
                ) {
                    Row(
                        verticalAlignment = Alignment.CenterVertically,
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(start = 18.dp, end = 6.dp, top = 4.dp, bottom = 4.dp)
                    ) {
                        Text(
                            text = suggestion.summaryText,
                            style = LyricTextStyles.smallMedium.copy(fontSize = 13.sp),
                            color = Color.White,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis,
                            modifier = Modifier.weight(1f)
                        )
                        Spacer(modifier = Modifier.width(8.dp))
                        Surface(
                            onClick = onOpenSimilarReview,
                            shape = RoundedCornerShape(50),
                            color = LyricAccent,
                            modifier = Modifier
                                .height(48.dp)
                                .testTag("fix_similar_review_button")
                        ) {
                            Box(
                                contentAlignment = Alignment.Center,
                                modifier = Modifier.padding(horizontal = 16.dp)
                            ) {
                                Text(
                                    text = stringResource(R.string.fix_similar_review),
                                    style = LyricTextStyles.smallMedium.copy(fontSize = 12.5.sp),
                                    color = Color.White,
                                    maxLines = 1
                                )
                            }
                        }
                        Box(
                            contentAlignment = Alignment.Center,
                            modifier = Modifier
                                .size(48.dp)
                                .clip(CircleShape)
                                .clickable(onClick = onDismissSimilarSuggestion)
                                .testTag("fix_similar_dismiss_button")
                        ) {
                            Icon(
                                imageVector = Icons.Outlined.Close,
                                contentDescription = stringResource(R.string.fix_similar_dismiss_cd),
                                tint = Color.White.copy(alpha = 0.72f),
                                modifier = Modifier.size(18.dp)
                            )
                        }
                    }
                }
            }
        }

        // Transient bottom feedback pill with quick Undo (floats above similar bar if visible)
        AnimatedVisibility(
            visible = toastMessage != null && !isMultiSelectMode,
            enter = fadeIn() + slideInVertically { it / 2 },
            exit = fadeOut() + slideOutVertically { it / 2 },
            modifier = Modifier
                .align(Alignment.BottomCenter)
                .padding(
                    start = 20.dp,
                    end = 20.dp,
                    bottom = if (similarSuggestion != null) 78.dp else 18.dp
                )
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

    // Paste correct lyrics modal (matches saved heard words locally without re-uploading)
    if (showPasteCorrectDialog) {
        PasteCorrectLyricsDialog(
            onDismiss = { showPasteCorrectDialog = false },
            onSubmit = { rawText ->
                showPasteCorrectDialog = false
                val result = onPasteCorrectLyrics(rawText)
                if (result.totalLines > 0) {
                    val message = if (result.needsCheckCount > 0) {
                        String.format(
                            java.util.Locale.getDefault(),
                            pastedCheckFormat,
                            result.totalLines,
                            result.needsCheckCount
                        )
                    } else {
                        String.format(
                            java.util.Locale.getDefault(),
                            pastedFormat,
                            result.totalLines
                        )
                    }
                    showToast(message, offerUndo = true)
                }
            }
        )
    }

    // Review similar lines modal (nothing changes until user taps Apply selected)
    if (isSimilarReviewOpen && similarSuggestion != null) {
        SimilarLinesReviewDialog(
            suggestion = similarSuggestion,
            onDismiss = onCloseSimilarReview,
            onPlayRange = onPlayTimeRange,
            onApplySelected = { chosenIds ->
                val count = onApplySimilarMatches(chosenIds)
                if (count > 0) {
                    val msg = if (count == 1) {
                        similarAppliedOne
                    } else {
                        String.format(java.util.Locale.getDefault(), similarAppliedManyFormat, count)
                    }
                    showToast(msg, offerUndo = true)
                }
            }
        )
    }

    // Multi-select "Use this wording" modal (keeps every selected line's own timing)
    if (showUseWordingDialog && selectedLines.size >= 2) {
        UseThisWordingDialog(
            selectedLines = selectedLines,
            onDismiss = { showUseWordingDialog = false },
            onApply = { chosenText ->
                showUseWordingDialog = false
                val count = onApplyWordingToSelected(chosenText)
                if (count > 0) {
                    showToast(
                        String.format(java.util.Locale.getDefault(), wordingUpdatedFormat, count),
                        offerUndo = true
                    )
                }
            }
        )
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
    // Visually compact (~15% shorter than 56dp total) while keeping full 48dp touch targets
    Box(
        contentAlignment = Alignment.Center,
        modifier = Modifier
            .fillMaxWidth()
            .height(48.dp)
    ) {
        Box(
            modifier = Modifier
                .fillMaxWidth()
                .height(42.dp)
                .clip(RoundedCornerShape(50))
                .background(LyricControlTrack)
        )
        Row(modifier = Modifier.fillMaxSize()) {
            options.forEach { (mode, label) ->
                val selected = mode == selectedMode
                Box(
                    contentAlignment = Alignment.Center,
                    modifier = Modifier
                        .weight(1f)
                        .height(48.dp)
                        .padding(horizontal = 3.dp)
                        .clip(RoundedCornerShape(50))
                        .clickable { onSelect(mode) }
                        .testTag("fix_tab_${mode.name.lowercase()}")
                ) {
                    Surface(
                        shape = RoundedCornerShape(50),
                        color = if (selected) LyricSurface else Color.Transparent,
                        shadowElevation = if (selected) 2.dp else 0.dp,
                        modifier = Modifier
                            .fillMaxWidth()
                            .height(36.dp)
                    ) {
                        Box(contentAlignment = Alignment.Center) {
                            Text(
                                text = label,
                                style = (if (selected) LyricTextStyles.uiMedium else LyricTextStyles.uiRegular).copy(
                                    fontSize = 13.5.sp,
                                    lineHeight = 17.sp
                                ),
                                color = if (selected) LyricTextPrimary else LyricTextSecondary,
                                maxLines = 1
                            )
                        }
                    }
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
    isMultiSelectMode: Boolean,
    isSelected: Boolean,
    onTapLine: () -> Unit,
    onTapStartTime: () -> Unit,
    onTapEndTime: () -> Unit,
    onTapWords: () -> Unit,
    onLongPressLine: () -> Unit
) {
    val haptic = LocalHapticFeedback.current
    val cardColor by animateColorAsState(
        targetValue = when {
            isMultiSelectMode && isSelected -> LyricAccentSoft
            isActive -> LyricAccentSoft
            else -> LyricSurface
        },
        animationSpec = spring(stiffness = Spring.StiffnessMediumLow),
        label = "line_card_bg"
    )
    val triggerLongPress: () -> Unit = {
        haptic.performHapticFeedback(HapticFeedbackType.LongPress)
        onLongPressLine()
    }

    Surface(
        shape = RoundedCornerShape(16.dp),
        color = cardColor,
        border = if (isMultiSelectMode && isSelected) BorderStroke(1.5.dp, LyricAccent) else null,
        shadowElevation = if (isActive || isSelected) 0.dp else 1.dp,
        modifier = Modifier
            .fillMaxWidth()
            .clip(RoundedCornerShape(16.dp))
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
                .padding(horizontal = 8.dp, vertical = 3.dp)
        ) {
            if (isMultiSelectMode) {
                Box(
                    contentAlignment = Alignment.Center,
                    modifier = Modifier
                        .size(width = 54.dp, height = 48.dp)
                        .clip(CircleShape)
                        .clickable(onClick = onTapLine)
                        .testTag("line_select_check_${line.id}")
                ) {
                    Icon(
                        imageVector = if (isSelected) Icons.Outlined.CheckCircle else Icons.Outlined.RadioButtonUnchecked,
                        contentDescription = null,
                        tint = if (isSelected) LyricAccent else LyricTextMuted,
                        modifier = Modifier.size(22.dp)
                    )
                }
            } else {
                TimeChip(
                    timeText = formatTimeTenths(line.startMs),
                    onClick = onTapStartTime,
                    testTag = "line_start_time_${line.id}"
                )
            }
            Box(
                contentAlignment = Alignment.Center,
                modifier = Modifier
                    .weight(1f)
                    .padding(horizontal = 4.dp)
            ) {
                Column(
                    horizontalAlignment = Alignment.CenterHorizontally,
                    verticalArrangement = Arrangement.Center,
                    modifier = Modifier
                        .defaultMinSize(minHeight = 48.dp)
                        .clip(RoundedCornerShape(10.dp))
                        .combinedClickable(
                            onClick = onTapWords,
                            onLongClick = triggerLongPress
                        )
                        .padding(horizontal = 8.dp, vertical = 6.dp)
                        .testTag("lyric_line_words_${line.id}")
                ) {
                    val baseLineStyle = LyricTextStyles.lyricLine.copy(
                        fontSize = 14.5.sp,
                        lineHeight = 20.sp
                    )
                    val lineStyle = if (isActive) {
                        baseLineStyle.copy(fontWeight = FontWeight.Medium)
                    } else {
                        baseLineStyle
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
                                Spacer(modifier = Modifier.height(2.dp))
                                Text(
                                    text = line.englishText,
                                    style = LyricTextStyles.smallRegular.copy(
                                        fontSize = 11.sp,
                                        lineHeight = 15.sp
                                    ),
                                    color = LyricTextSecondary,
                                    textAlign = TextAlign.Center
                                )
                            }
                        }
                    }
                    if (line.needsCheck) {
                        Spacer(modifier = Modifier.height(4.dp))
                        Surface(
                            shape = CircleShape,
                            color = if (isActive) LyricSurface else LyricAccentSoft,
                            modifier = Modifier.testTag("line_please_check_${line.id}")
                        ) {
                            Text(
                                text = stringResource(R.string.fix_please_check),
                                style = LyricTextStyles.smallMedium.copy(
                                    fontSize = 11.sp,
                                    lineHeight = 14.sp
                                ),
                                color = LyricAccent,
                                modifier = Modifier.padding(horizontal = 8.dp, vertical = 2.dp)
                            )
                        }
                    }
                }
            }
            if (isMultiSelectMode) {
                Box(
                    contentAlignment = Alignment.Center,
                    modifier = Modifier.size(width = 54.dp, height = 48.dp)
                ) {
                    Text(
                        text = formatTimeTenths(line.startMs),
                        style = LyricTextStyles.smallMedium.copy(
                            fontSize = 11.sp,
                            lineHeight = 14.sp,
                            fontFeatureSettings = "tnum"
                        ),
                        color = LyricTextMuted,
                        maxLines = 1
                    )
                }
            } else {
                TimeChip(
                    timeText = formatTimeTenths(line.endMs),
                    onClick = onTapEndTime,
                    testTag = "line_end_time_${line.id}"
                )
            }
        }
    }
}

@Composable
private fun TimeChip(
    timeText: String,
    onClick: () -> Unit,
    testTag: String
) {
    // Slim visual pill (~15% smaller) inside a 54dp x 48dp minimum touch target
    Box(
        contentAlignment = Alignment.Center,
        modifier = Modifier
            .defaultMinSize(minWidth = 54.dp, minHeight = 48.dp)
            .clip(CircleShape)
            .clickable(onClick = onClick)
            .testTag(testTag)
    ) {
        Surface(
            shape = CircleShape,
            color = LyricSurfaceSubtle,
            modifier = Modifier
                .defaultMinSize(minWidth = 54.dp)
                .height(34.dp)
        ) {
            Box(
                contentAlignment = Alignment.Center,
                modifier = Modifier.padding(horizontal = 6.dp)
            ) {
                Text(
                    text = timeText,
                    style = LyricTextStyles.smallMedium.copy(
                        fontSize = 11.sp,
                        lineHeight = 14.sp,
                        fontFeatureSettings = "tnum"
                    ),
                    color = LyricTextPrimary,
                    maxLines = 1
                )
            }
        }
    }
}
