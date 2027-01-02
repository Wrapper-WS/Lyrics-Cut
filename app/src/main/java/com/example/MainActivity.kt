package com.example

import android.graphics.Color
import android.os.Bundle
import androidx.activity.ComponentActivity
import androidx.activity.SystemBarStyle
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import androidx.compose.animation.AnimatedContent
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.core.Spring
import androidx.compose.animation.core.spring
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.slideInHorizontally
import androidx.compose.animation.slideOutHorizontally
import androidx.compose.animation.togetherWith
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.getValue
import androidx.compose.ui.Modifier
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.lifecycle.viewmodel.compose.viewModel
import com.example.data.ScreenRoute
import com.example.ui.LyricCutViewModel
import com.example.ui.screens.FixLyricsScreen
import com.example.ui.screens.GettingLyricsScreen
import com.example.ui.screens.HomeScreen
import com.example.ui.screens.MyVideosMenu
import com.example.ui.screens.SettingsScreen
import com.example.ui.screens.TrimExportScreen
import com.example.ui.screens.YourPostScreen
import com.example.ui.theme.LyricCutTheme

class MainActivity : ComponentActivity() {
    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        enableEdgeToEdge(
            statusBarStyle = SystemBarStyle.light(Color.TRANSPARENT, Color.TRANSPARENT),
            navigationBarStyle = SystemBarStyle.light(Color.TRANSPARENT, Color.TRANSPARENT)
        )
        setContent {
            LyricCutTheme {
                LyricCutApp(activity = this)
            }
        }
    }
}

@Composable
fun LyricCutApp(
    activity: ComponentActivity,
    viewModel: LyricCutViewModel = viewModel()
) {
    val route by viewModel.currentRoute.collectAsStateWithLifecycle()
    val isSideMenuOpen by viewModel.isSideMenuOpen.collectAsStateWithLifecycle()
    val homeDraft by viewModel.homeDraft.collectAsStateWithLifecycle()
    val activeProject by viewModel.activeProject.collectAsStateWithLifecycle()
    val gettingProgress by viewModel.gettingProgress.collectAsStateWithLifecycle()
    val displayMode by viewModel.displayMode.collectAsStateWithLifecycle()
    val timingTarget by viewModel.timingTarget.collectAsStateWithLifecycle()
    val editingLineId by viewModel.editingLineId.collectAsStateWithLifecycle()
    val actionLineId by viewModel.actionLineId.collectAsStateWithLifecycle()
    val splitLineId by viewModel.splitLineId.collectAsStateWithLifecycle()
    val canUndo by viewModel.canUndo.collectAsStateWithLifecycle()
    val saveCount by viewModel.saveCount.collectAsStateWithLifecycle()
    val translationBanner by viewModel.translationBanner.collectAsStateWithLifecycle()
    val regroupBanner by viewModel.regroupBanner.collectAsStateWithLifecycle()
    val isMultiSelectMode by viewModel.isMultiSelectMode.collectAsStateWithLifecycle()
    val selectedLineIds by viewModel.selectedLineIds.collectAsStateWithLifecycle()
    val regroupFeedback by viewModel.regroupFeedback.collectAsStateWithLifecycle()
    val similarSuggestion by viewModel.similarSuggestion.collectAsStateWithLifecycle()
    val isSimilarReviewOpen by viewModel.isSimilarReviewOpen.collectAsStateWithLifecycle()
    val pendingRememberCorrection by viewModel.pendingRememberCorrection.collectAsStateWithLifecycle()
    val myWords by viewModel.myWords.collectAsStateWithLifecycle()
    val exportState by viewModel.exportState.collectAsStateWithLifecycle()
    val savedProjects by viewModel.savedProjects.collectAsStateWithLifecycle()
    val hasSavedKey by viewModel.hasSavedKey.collectAsStateWithLifecycle()
    val keepHistory by viewModel.keepHistory.collectAsStateWithLifecycle()
    val videoStyle by viewModel.videoStyle.collectAsStateWithLifecycle()

    val isPlaying by viewModel.playback.isPlaying.collectAsStateWithLifecycle()
    val currentPositionMs by viewModel.playback.currentPositionMs.collectAsStateWithLifecycle()
    val durationMs by viewModel.playback.durationMs.collectAsStateWithLifecycle()

    // Switch system bar icon contrast for the pure-black Trim screen
    val isDarkBar = route is ScreenRoute.TrimExport && !isSideMenuOpen
    DisposableEffect(isDarkBar) {
        if (isDarkBar) {
            activity.enableEdgeToEdge(
                statusBarStyle = SystemBarStyle.dark(Color.TRANSPARENT),
                navigationBarStyle = SystemBarStyle.dark(Color.TRANSPARENT)
            )
        } else {
            activity.enableEdgeToEdge(
                statusBarStyle = SystemBarStyle.light(Color.TRANSPARENT, Color.TRANSPARENT),
                navigationBarStyle = SystemBarStyle.light(Color.TRANSPARENT, Color.TRANSPARENT)
            )
        }
        onDispose {}
    }

    Box(modifier = Modifier.fillMaxSize()) {
        AnimatedContent(
            targetState = route,
            transitionSpec = {
                (fadeIn(spring(stiffness = Spring.StiffnessMediumLow)) +
                    slideInHorizontally(spring(stiffness = Spring.StiffnessMediumLow)) { it / 12 })
                    .togetherWith(
                        fadeOut(spring(stiffness = Spring.StiffnessMediumLow)) +
                            slideOutHorizontally(spring(stiffness = Spring.StiffnessMediumLow)) { -it / 12 }
                    )
            },
            label = "screen_transition"
        ) { targetRoute ->
            when (targetRoute) {
                ScreenRoute.Home -> {
                    HomeScreen(
                        draft = homeDraft,
                        onMenuClick = viewModel::openSideMenu,
                        onTitleChange = viewModel::updateDraftTitle,
                        onArtistChange = viewModel::updateDraftArtist,
                        onAudioPicked = viewModel::onAudioFilePicked,
                        onClearAudio = viewModel::clearPickedAudio,
                        onStartClick = viewModel::startSongWorkflow
                    )
                }

                ScreenRoute.GettingLyrics -> {
                    GettingLyricsScreen(
                        songTitle = activeProject?.title.orEmpty(),
                        progress = gettingProgress,
                        onClose = viewModel::goHome,
                        onRetry = viewModel::retryGettingLyrics,
                        onOpenSettings = viewModel::openSettings,
                        onPasteLyrics = viewModel::applyPastedLyrics,
                        onContinueAnyway = viewModel::continueToEditorWithoutLyrics
                    )
                }

                ScreenRoute.FixLyrics -> {
                    val project = activeProject
                    if (project != null) {
                        FixLyricsScreen(
                            project = project,
                            isPlaying = isPlaying,
                            currentPositionMs = currentPositionMs,
                            durationMs = durationMs,
                            displayMode = displayMode,
                            translationBanner = translationBanner,
                            regroupBanner = regroupBanner,
                            regroupFeedback = regroupFeedback,
                            isMultiSelectMode = isMultiSelectMode,
                            selectedLineIds = selectedLineIds,
                            canUndo = canUndo,
                            saveCount = saveCount,
                            timingTarget = timingTarget,
                            editingLineId = editingLineId,
                            actionLineId = actionLineId,
                            splitLineId = splitLineId,
                            onBack = viewModel::goHome,
                            onNext = viewModel::openTrimScreen,
                            onOpenSettings = viewModel::openSettings,
                            onRetryTranslation = viewModel::retryTranslation,
                            onRegroupLines = viewModel::regroupCurrentSong,
                            onDismissRegroupBanner = viewModel::dismissRegroupBanner,
                            onConsumeRegroupFeedback = viewModel::consumeRegroupFeedback,
                            onEnterMultiSelect = viewModel::enterMultiSelectMode,
                            onExitMultiSelect = viewModel::exitMultiSelectMode,
                            onToggleLineSelection = viewModel::toggleLineSelection,
                            onJoinSelectedLines = viewModel::joinSelectedLines,
                            onPasteCorrectLyrics = viewModel::applyCorrectLyrics,
                            similarSuggestion = similarSuggestion,
                            isSimilarReviewOpen = isSimilarReviewOpen,
                            onOpenSimilarReview = viewModel::openSimilarReview,
                            onCloseSimilarReview = viewModel::closeSimilarReview,
                            onDismissSimilarSuggestion = viewModel::dismissSimilarSuggestion,
                            onApplySimilarMatches = viewModel::applySelectedSimilarMatches,
                            onApplyWordingToSelected = viewModel::applyWordingToSelectedLines,
                            onPlayTimeRange = viewModel::playTimeRange,
                            pendingRememberCorrection = pendingRememberCorrection,
                            onAcceptRememberCorrection = viewModel::acceptRememberCorrection,
                            onDismissRememberCorrection = viewModel::dismissRememberCorrection,
                            onTogglePlay = viewModel.playback::togglePlayPause,
                            onSeek = viewModel.playback::seekTo,
                            onDisplayModeChange = viewModel::setDisplayMode,
                            onTapLine = viewModel::jumpToLine,
                            onTapTime = viewModel::openTimingModal,
                            onTapLineText = viewModel::openEditLineDialog,
                            onLongPressLine = viewModel::openLineActions,
                            onAddLine = viewModel::addLyricLine,
                            onAddLineBelow = viewModel::addLyricLineBelow,
                            onOpenSplit = viewModel::openSplitDialog,
                            onConfirmSplit = viewModel::splitLyricLine,
                            onCloseSplit = viewModel::closeSplitDialog,
                            onJoinNext = viewModel::joinWithNextLine,
                            onUndo = viewModel::undoLastLyricEdit,
                            onCloseTimingModal = viewModel::closeTimingModal,
                            onShiftTime = viewModel::shiftLineTime,
                            onSetTimeToNow = viewModel::setLineTimeToCurrentPlayback,
                            onPlaySingleLine = viewModel::playSingleLine,
                            onCloseEditLine = viewModel::closeEditLineDialog,
                            onSaveLineText = viewModel::updateLineText,
                            onRemoveLine = viewModel::removeLyricLine,
                            onCloseLineActions = viewModel::closeLineActions
                        )
                    } else {
                        HomeScreen(
                            draft = homeDraft,
                            onMenuClick = viewModel::openSideMenu,
                            onTitleChange = viewModel::updateDraftTitle,
                            onArtistChange = viewModel::updateDraftArtist,
                            onAudioPicked = viewModel::onAudioFilePicked,
                            onClearAudio = viewModel::clearPickedAudio,
                            onStartClick = viewModel::startSongWorkflow
                        )
                    }
                }

                ScreenRoute.TrimExport -> {
                    val project = activeProject
                    if (project != null) {
                        TrimExportScreen(
                            project = project,
                            isPlaying = isPlaying,
                            currentPositionMs = currentPositionMs,
                            displayMode = displayMode,
                            exportState = exportState,
                            onBack = viewModel::backFromTrim,
                            onTrimChange = viewModel::updateTrimRange,
                            onTrimCommit = viewModel::persistTrimRange,
                            onTogglePreview = viewModel::toggleTrimPreview,
                            onExportClick = viewModel::exportShort,
                            onCancelExport = viewModel::cancelExport,
                            onDismissExport = { viewModel.dismissExportSheet() }
                        )
                    }
                }

                ScreenRoute.YourPost -> {
                    val project = activeProject
                    if (project != null) {
                        YourPostScreen(
                            project = project,
                            onPostDetailsChange = { cap, desc ->
                                viewModel.updateProjectPostDetails(project.id, cap, desc)
                            },
                            onSendToMetricool = viewModel::sendProjectToMetricool,
                            onShareToAnotherApp = viewModel::shareProjectToAnotherApp,
                            onDone = viewModel::doneFromYourPost
                        )
                    } else {
                        HomeScreen(
                            draft = homeDraft,
                            onMenuClick = viewModel::openSideMenu,
                            onTitleChange = viewModel::updateDraftTitle,
                            onArtistChange = viewModel::updateDraftArtist,
                            onAudioPicked = viewModel::onAudioFilePicked,
                            onClearAudio = viewModel::clearPickedAudio,
                            onStartClick = viewModel::startSongWorkflow
                        )
                    }
                }

                ScreenRoute.Settings -> {
                    SettingsScreen(
                        hasSavedKey = hasSavedKey,
                        maskedKeyHint = viewModel.getMaskedKeyHint(),
                        keepHistory = keepHistory,
                        videoStyle = videoStyle,
                        myWords = myWords,
                        onBack = viewModel::closeSettings,
                        onSaveKey = viewModel::saveApiKey,
                        onClearKey = viewModel::clearApiKey,
                        onKeepHistoryChange = viewModel::setKeepHistory,
                        onVideoStyleChange = viewModel::setVideoStyle,
                        onSaveMyWord = viewModel::saveMyWordEntry,
                        onDeleteMyWord = viewModel::deleteMyWordEntry
                    )
                }
            }
        }

        // Slide-in My videos menu overlay
        AnimatedVisibility(
            visible = isSideMenuOpen,
            enter = slideInHorizontally(spring(stiffness = Spring.StiffnessMediumLow)) { -it } + fadeIn(),
            exit = slideOutHorizontally(spring(stiffness = Spring.StiffnessMediumLow)) { -it } + fadeOut()
        ) {
            MyVideosMenu(
                projects = savedProjects,
                onClose = viewModel::closeSideMenu,
                onNewVideo = viewModel::startNewVideoFromMenu,
                onOpenProject = viewModel::openProjectFromMenu,
                onRenameProject = viewModel::renameProject,
                onDeleteProject = viewModel::deleteProject,
                onOpenPostScreen = viewModel::openYourPostForProject,
                onOpenSettings = viewModel::openSettings
            )
        }
    }
}
