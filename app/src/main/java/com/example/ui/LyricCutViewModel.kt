package com.example.ui

import android.app.Application
import android.content.ClipData
import android.content.Intent
import android.net.Uri
import android.util.Log
import androidx.lifecycle.AndroidViewModel
import androidx.lifecycle.viewModelScope
import com.example.data.AiLyricsResult
import com.example.data.GettingLyricsProgress
import com.example.data.HeardWord
import com.example.data.LyricCutDatabase
import com.example.data.LyricDisplayMode
import com.example.data.LyricLine
import com.example.data.LyricsService
import com.example.data.ProjectRepository
import com.example.data.ProjectStatus
import com.example.data.RegroupOutcome
import com.example.data.SampleData
import com.example.data.ScreenRoute
import com.example.data.SecureSettingsStore
import com.example.data.StepStatus
import com.example.data.TimingEditTarget
import com.example.data.TranslationOutcome
import com.example.data.VideoProject
import com.example.data.VideoStyle
import com.example.data.buildDefaultWaveform
import com.example.data.distributePlainLyrics
import com.example.data.parseLrcLyrics
import com.example.media.AudioImportAndWaveform
import com.example.media.AudioPlaybackController
import com.example.media.ExportSessionManager
import com.example.media.ExportedVideoResult
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Job
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import java.io.File
import kotlin.math.max
import kotlin.math.min
import kotlin.math.roundToLong

data class ExportUiState(
    val isExporting: Boolean = false,
    val progress: Float = 0f,
    val errorMessage: String? = null,
    val isComplete: Boolean = false,
    val result: ExportedVideoResult? = null
)

data class HomeDraftState(
    val title: String = "",
    val artist: String = "",
    val pickedAudioPath: String? = null,
    val pickedFileName: String? = null,
    val pickedDurationMs: Long = 0L,
    val isImportingAudio: Boolean = false,
    val importError: String? = null
)

sealed interface TranslationBannerState {
    data object Idle : TranslationBannerState
    data class Translating(val count: Int) : TranslationBannerState
    data object NeedsKey : TranslationBannerState
    data class Error(
        val title: String,
        val message: String,
        val isAuthError: Boolean = false
    ) : TranslationBannerState
}

sealed interface RegroupBannerState {
    data object Idle : RegroupBannerState
    data class Working(val status: String) : RegroupBannerState
    data object NeedsKey : RegroupBannerState
    data class Error(
        val title: String,
        val message: String,
        val isAuthError: Boolean = false
    ) : RegroupBannerState
}

class LyricCutViewModel(application: Application) : AndroidViewModel(application) {
    private val settingsStore = SecureSettingsStore(application)
    private val repository = ProjectRepository(LyricCutDatabase.getInstance(application).projectDao())
    private val lyricsService = LyricsService()
    private val prefs = application.getSharedPreferences("lyriccut_seed", Application.MODE_PRIVATE)
    val playback = AudioPlaybackController(viewModelScope)

    private val _currentRoute = MutableStateFlow<ScreenRoute>(ScreenRoute.Home)
    val currentRoute: StateFlow<ScreenRoute> = _currentRoute.asStateFlow()

    private val _previousRouteBeforeSettings = MutableStateFlow<ScreenRoute>(ScreenRoute.Home)

    private val _isSideMenuOpen = MutableStateFlow(false)
    val isSideMenuOpen: StateFlow<Boolean> = _isSideMenuOpen.asStateFlow()

    private val _homeDraft = MutableStateFlow(HomeDraftState())
    val homeDraft: StateFlow<HomeDraftState> = _homeDraft.asStateFlow()

    private val _activeProject = MutableStateFlow<VideoProject?>(null)
    val activeProject: StateFlow<VideoProject?> = _activeProject.asStateFlow()

    private val _gettingProgress = MutableStateFlow(GettingLyricsProgress())
    val gettingProgress: StateFlow<GettingLyricsProgress> = _gettingProgress.asStateFlow()

    private val _displayMode = MutableStateFlow(LyricDisplayMode.ORIGINAL)
    val displayMode: StateFlow<LyricDisplayMode> = _displayMode.asStateFlow()

    private val _timingTarget = MutableStateFlow<TimingEditTarget?>(null)
    val timingTarget: StateFlow<TimingEditTarget?> = _timingTarget.asStateFlow()

    private val _editingLineId = MutableStateFlow<String?>(null)
    val editingLineId: StateFlow<String?> = _editingLineId.asStateFlow()

    private val _actionLineId = MutableStateFlow<String?>(null)
    val actionLineId: StateFlow<String?> = _actionLineId.asStateFlow()

    private val _splitLineId = MutableStateFlow<String?>(null)
    val splitLineId: StateFlow<String?> = _splitLineId.asStateFlow()

    private val _canUndo = MutableStateFlow(false)
    val canUndo: StateFlow<Boolean> = _canUndo.asStateFlow()

    private val _saveCount = MutableStateFlow(0)
    val saveCount: StateFlow<Int> = _saveCount.asStateFlow()

    private val _exportState = MutableStateFlow(ExportUiState())
    val exportState: StateFlow<ExportUiState> = _exportState.asStateFlow()

    private val _translationBanner = MutableStateFlow<TranslationBannerState>(TranslationBannerState.Idle)
    val translationBanner: StateFlow<TranslationBannerState> = _translationBanner.asStateFlow()

    private val _regroupBanner = MutableStateFlow<RegroupBannerState>(RegroupBannerState.Idle)
    val regroupBanner: StateFlow<RegroupBannerState> = _regroupBanner.asStateFlow()

    private val _isMultiSelectMode = MutableStateFlow(false)
    val isMultiSelectMode: StateFlow<Boolean> = _isMultiSelectMode.asStateFlow()

    private val _selectedLineIds = MutableStateFlow<Set<String>>(emptySet())
    val selectedLineIds: StateFlow<Set<String>> = _selectedLineIds.asStateFlow()

    private val _regroupFeedback = MutableStateFlow<Pair<Long, String>?>(null)
    val regroupFeedback: StateFlow<Pair<Long, String>?> = _regroupFeedback.asStateFlow()

    val savedProjects: StateFlow<List<VideoProject>> = repository.projects
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5_000), emptyList())

    val hasSavedKey: StateFlow<Boolean> = settingsStore.hasSavedKey
    val keepHistory: StateFlow<Boolean> = settingsStore.keepHistory
    val videoStyle: StateFlow<VideoStyle> = settingsStore.videoStyle

    private var fetchLyricsJob: Job? = null
    private var translationJob: Job? = null
    private var regroupJob: Job? = null
    private var exportJob: Job? = null
    private val undoStack = ArrayDeque<List<LyricLine>>()
    private val saveMutex = Mutex()

    init {
        viewModelScope.launch {
            val alreadySeeded = prefs.getBoolean("seeded_samples_v1", false)
            if (!alreadySeeded) {
                val existing = repository.projects.first()
                if (existing.isEmpty()) {
                    SampleData.initialProjects().forEach { repository.saveProject(it) }
                }
                prefs.edit().putBoolean("seeded_samples_v1", true).apply()
            }
        }
        viewModelScope.launch {
            var lastHandledCompleteKey: String? = null
            ExportSessionManager.state.collect { session ->
                val activeId = _activeProject.value?.id
                if (session.projectId != null && activeId != null && session.projectId != activeId) {
                    return@collect
                }
                _exportState.value = ExportUiState(
                    isExporting = session.isExporting,
                    progress = session.progress,
                    errorMessage = session.errorMessage,
                    isComplete = session.isComplete,
                    result = session.result
                )
                val completeResult = session.result
                if (session.isComplete && completeResult != null && completeResult.filePath != lastHandledCompleteKey) {
                    lastHandledCompleteKey = completeResult.filePath
                    val targetUri = (completeResult.galleryUri ?: completeResult.shareUri).toString()
                    val updatedProject = _activeProject.value?.takeIf { it.id == session.projectId }?.copy(
                        status = ProjectStatus.EXPORTED,
                        exportedVideoUri = targetUri,
                        updatedAt = System.currentTimeMillis()
                    )
                    if (updatedProject != null) {
                        _activeProject.value = updatedProject
                        if (settingsStore.keepHistory.value) {
                            viewModelScope.launch {
                                saveMutex.withLock {
                                    repository.saveProject(updatedProject)
                                    _saveCount.update { it + 1 }
                                }
                            }
                        }
                    }
                }
            }
        }
    }

    fun getMaskedKeyHint(): String = settingsStore.getMaskedKeyHint()

    fun openSideMenu() {
        _isSideMenuOpen.value = true
    }

    fun closeSideMenu() {
        _isSideMenuOpen.value = false
    }

    fun goHome() {
        fetchLyricsJob?.cancel()
        translationJob?.cancel()
        regroupJob?.cancel()
        _translationBanner.value = TranslationBannerState.Idle
        _regroupBanner.value = RegroupBannerState.Idle
        exitMultiSelectMode()
        playback.pause()
        _isSideMenuOpen.value = false
        _timingTarget.value = null
        _editingLineId.value = null
        _actionLineId.value = null
        _splitLineId.value = null
        _exportState.value = ExportUiState()
        _currentRoute.value = ScreenRoute.Home
    }

    fun startNewVideoFromMenu() {
        _homeDraft.value = HomeDraftState()
        goHome()
    }

    fun openSettings() {
        _isSideMenuOpen.value = false
        _previousRouteBeforeSettings.value = if (_currentRoute.value is ScreenRoute.Settings) {
            ScreenRoute.Home
        } else {
            _currentRoute.value
        }
        _currentRoute.value = ScreenRoute.Settings
    }

    fun closeSettings() {
        val target = _previousRouteBeforeSettings.value
        _currentRoute.value = target
        if (target == ScreenRoute.FixLyrics && settingsStore.readApiKey().isNotBlank()) {
            if (_regroupBanner.value is RegroupBannerState.NeedsKey ||
                (_regroupBanner.value as? RegroupBannerState.Error)?.isAuthError == true
            ) {
                _regroupBanner.value = RegroupBannerState.Idle
            }
            if ((_displayMode.value == LyricDisplayMode.ENGLISH || _displayMode.value == LyricDisplayMode.BOTH) &&
                (_translationBanner.value is TranslationBannerState.NeedsKey ||
                    (_translationBanner.value as? TranslationBannerState.Error)?.isAuthError == true)
            ) {
                translateMissingOrChangedLines()
            }
        }
    }

    fun saveApiKey(rawKey: String) {
        settingsStore.saveApiKey(rawKey)
    }

    fun clearApiKey() {
        settingsStore.clearApiKey()
    }

    fun setKeepHistory(enabled: Boolean) {
        settingsStore.setKeepHistory(enabled)
    }

    fun setVideoStyle(style: VideoStyle) {
        settingsStore.setVideoStyle(style)
        _activeProject.update { project ->
            project?.copy(videoStyle = style, updatedAt = System.currentTimeMillis())
        }
        persistActiveIfAllowed()
    }

    fun updateDraftTitle(title: String) {
        _homeDraft.update { it.copy(title = title) }
    }

    fun updateDraftArtist(artist: String) {
        _homeDraft.update { it.copy(artist = artist) }
    }

    fun clearPickedAudio() {
        val oldPath = _homeDraft.value.pickedAudioPath
        _homeDraft.update {
            it.copy(
                pickedAudioPath = null,
                pickedFileName = null,
                pickedDurationMs = 0L,
                importError = null
            )
        }
        // Only remove temporary copy if no saved project references it
        if (!oldPath.isNullOrBlank()) {
            viewModelScope.launch {
                val stillUsed = savedProjects.value.any { it.localAudioPath == oldPath }
                if (!stillUsed) {
                    runCatching { File(oldPath).delete() }
                }
            }
        }
    }

    fun onAudioFilePicked(uri: Uri) {
        viewModelScope.launch {
            _homeDraft.update { it.copy(isImportingAudio = true, importError = null) }
            val result = AudioImportAndWaveform.importFromUri(getApplication(), uri)
            result.onSuccess { imported ->
                _homeDraft.update { draft ->
                    draft.copy(
                        pickedAudioPath = imported.localPath,
                        pickedFileName = imported.fileName,
                        pickedDurationMs = imported.durationMs,
                        // Fill title and artist from file tags only if the fields are currently empty
                        title = draft.title.ifBlank { imported.detectedTitle },
                        artist = draft.artist.ifBlank { imported.detectedArtist },
                        isImportingAudio = false,
                        importError = null
                    )
                }
            }.onFailure { err ->
                Log.e(TAG, "Failed to import audio file", err)
                _homeDraft.update {
                    it.copy(
                        isImportingAudio = false,
                        importError = "Could not open this song. Please pick an MP3 file."
                    )
                }
            }
        }
    }

    fun startSongWorkflow() {
        val draft = _homeDraft.value
        val audioPath = draft.pickedAudioPath ?: return
        val title = draft.title.trim()
        if (title.isBlank()) return

        val artist = draft.artist.trim()
        val duration = draft.pickedDurationMs.coerceAtLeast(1_000L)
        val initialTrimEnd = min(duration, MAX_TRIM_MS)

        val project = VideoProject(
            title = title,
            artist = artist,
            localAudioPath = audioPath,
            durationMs = duration,
            status = ProjectStatus.NEEDS_CHECKING,
            videoStyle = settingsStore.videoStyle.value,
            trimStartMs = 0L,
            trimEndMs = initialTrimEnd,
            waveform = buildDefaultWaveform(duration, 64)
        )
        clearUndoStack()
        _activeProject.value = project
        _displayMode.value = LyricDisplayMode.ORIGINAL
        _exportState.value = ExportUiState()
        _currentRoute.value = ScreenRoute.GettingLyrics
        persistActiveIfAllowed()

        playback.load(project.localAudioPath, project.durationMs)
        extractWaveformAsync(project)
        runLyricsPipeline(project)
    }

    private fun extractWaveformAsync(project: VideoProject) {
        if (project.localAudioPath.isBlank()) return
        viewModelScope.launch {
            val peaks = AudioImportAndWaveform.extractWaveform(project.localAudioPath, project.durationMs, 64)
            _activeProject.update { current ->
                if (current?.id == project.id) {
                    current.copy(waveform = peaks, updatedAt = System.currentTimeMillis())
                } else current
            }
            persistActiveIfAllowed()
        }
    }

    fun retryGettingLyrics() {
        val project = _activeProject.value ?: return
        runLyricsPipeline(project)
    }

    private fun runLyricsPipeline(project: VideoProject) {
        fetchLyricsJob?.cancel()
        fetchLyricsJob = viewModelScope.launch {
            if (project.durationMs > com.example.data.ModelConfig.MAX_AUDIO_DURATION_MS) {
                _gettingProgress.value = GettingLyricsProgress(
                    songAdded = StepStatus.DONE,
                    lookingOnline = StepStatus.ERROR,
                    matchingWords = StepStatus.PENDING,
                    buildingPreview = StepStatus.PENDING,
                    errorTitle = "This song is too long",
                    errorMessage = "LyricCut works with audio up to 30 minutes long.",
                    allowRetry = false,
                    allowPasteLyrics = false,
                    canContinueWithPartial = false
                )
                return@launch
            }

            _gettingProgress.value = GettingLyricsProgress(
                songAdded = StepStatus.DONE,
                lookingOnline = StepStatus.ACTIVE,
                matchingWords = StepStatus.PENDING,
                buildingPreview = StepStatus.PENDING,
                statusNote = "Checking LRCLIB for matching lyrics"
            )

            try {
                // Step 2: Check LRCLIB (/api/get with duration, then /api/search). Never invent lyrics.
                val online = lyricsService.searchOnlineLyrics(
                    title = project.title,
                    artist = project.artist,
                    durationMs = project.durationMs
                )
                val savedKey = settingsStore.readApiKey()

                // Case A: Synced lyrics matched within ±3 seconds of the MP3 duration
                if (online != null && online.isDurationMatch && online.syncedLrc != null) {
                    val syncedLines = parseLrcLyrics(online.syncedLrc, project.durationMs)
                    if (syncedLines.isNotEmpty()) {
                        _gettingProgress.update {
                            it.copy(
                                lookingOnline = StepStatus.DONE,
                                matchingWords = StepStatus.DONE,
                                buildingPreview = StepStatus.ACTIVE,
                                statusNote = "Building your preview"
                            )
                        }
                        delay(350L)
                        applyLyricsAndOpenEditor(project.id, syncedLines)
                        return@launch
                    }
                }

                // Case B & C: No duration-matched synced lyrics — use Gemini Files API + Interactions API
                val wordsOnly = online?.wordsOnly?.takeIf { it.isNotBlank() }
                if (wordsOnly != null) {
                    val roughLines = distributePlainLyrics(wordsOnly, project.durationMs).map { it.copy(needsCheck = true) }
                    _activeProject.update { current ->
                        if (current?.id == project.id) current.copy(lyrics = roughLines) else current
                    }
                }

                if (savedKey.isBlank()) {
                    _gettingProgress.value = GettingLyricsProgress(
                        songAdded = StepStatus.DONE,
                        lookingOnline = StepStatus.DONE,
                        matchingWords = StepStatus.ERROR,
                        buildingPreview = StepStatus.PENDING,
                        errorTitle = "Google AI key needed",
                        errorMessage = if (wordsOnly != null) {
                            "We found the lyrics words, but not matching timing. Add your Google AI key in Settings to match them to the music, or continue to adjust them yourself."
                        } else {
                            "We could not find synced lyrics online. Add your Google AI key in Settings so LyricCut can listen and write the words for you, or paste them yourself."
                        },
                        needsApiKey = true,
                        allowRetry = true,
                        allowPasteLyrics = true,
                        canContinueWithPartial = true
                    )
                    return@launch
                }

                _gettingProgress.update {
                    it.copy(
                        lookingOnline = StepStatus.DONE,
                        matchingWords = StepStatus.ACTIVE,
                        statusNote = "Uploading your song"
                    )
                }

                val transcriptionResult = lyricsService.transcribeAndBuildLines(
                    apiKey = savedKey,
                    audioFile = File(project.localAudioPath),
                    durationMs = project.durationMs,
                    referenceWordsOnly = wordsOnly,
                    onStatus = { message ->
                        _gettingProgress.update { it.copy(statusNote = message) }
                    }
                )

                when (transcriptionResult) {
                    is AiLyricsResult.Success -> {
                        _gettingProgress.update {
                            it.copy(
                                matchingWords = StepStatus.DONE,
                                buildingPreview = StepStatus.ACTIVE,
                                statusNote = "Building your preview"
                            )
                        }
                        delay(350L)
                        val savedWords = if (wordsOnly == null) transcriptionResult.heardWords else emptyList()
                        applyLyricsAndOpenEditor(project.id, transcriptionResult.lines, savedWords)
                    }
                    is AiLyricsResult.Failure -> {
                        _gettingProgress.value = GettingLyricsProgress(
                            songAdded = StepStatus.DONE,
                            lookingOnline = StepStatus.DONE,
                            matchingWords = StepStatus.ERROR,
                            buildingPreview = StepStatus.PENDING,
                            statusNote = null,
                            errorTitle = transcriptionResult.title,
                            errorMessage = transcriptionResult.message,
                            needsApiKey = transcriptionResult.isAuthError,
                            allowRetry = true,
                            allowPasteLyrics = true,
                            canContinueWithPartial = true
                        )
                    }
                }
            } catch (e: CancellationException) {
                throw e
            } catch (e: Exception) {
                Log.e(TAG, "Lyrics pipeline failed", e)
                _gettingProgress.value = GettingLyricsProgress(
                    songAdded = StepStatus.DONE,
                    lookingOnline = StepStatus.ERROR,
                    errorTitle = "No internet connection",
                    errorMessage = "Check your connection and tap Try again.",
                    allowRetry = true,
                    allowPasteLyrics = true,
                    canContinueWithPartial = true
                )
            }
        }
    }

    fun applyPastedLyrics(rawText: String) {
        val project = _activeProject.value ?: return
        val lines = distributePlainLyrics(rawText, project.durationMs)
        applyLyricsAndOpenEditor(project.id, lines)
    }

    fun continueToEditorWithoutLyrics() {
        val project = _activeProject.value ?: return
        playback.load(project.localAudioPath, project.durationMs, initialPositionMs = 0L)
        _currentRoute.value = ScreenRoute.FixLyrics
    }

    private fun applyLyricsAndOpenEditor(
        projectId: String,
        lines: List<LyricLine>,
        heardWords: List<HeardWord> = emptyList()
    ) {
        val initialPos = lines.firstOrNull()?.startMs ?: 0L
        _activeProject.update { current ->
            if (current?.id == projectId) {
                val defaultEnd = min(current.durationMs, MAX_TRIM_MS)
                current.copy(
                    lyrics = lines,
                    heardWords = heardWords,
                    trimStartMs = 0L,
                    trimEndMs = defaultEnd,
                    updatedAt = System.currentTimeMillis()
                )
            } else current
        }
        persistActiveIfAllowed()
        _activeProject.value?.let {
            playback.load(it.localAudioPath, it.durationMs, initialPositionMs = initialPos)
        }
        _gettingProgress.update { it.copy(buildingPreview = StepStatus.DONE) }
        _currentRoute.value = ScreenRoute.FixLyrics
    }

    fun openProjectFromMenu(project: VideoProject) {
        _isSideMenuOpen.value = false
        translationJob?.cancel()
        regroupJob?.cancel()
        _translationBanner.value = TranslationBannerState.Idle
        _regroupBanner.value = RegroupBannerState.Idle
        exitMultiSelectMode()
        clearUndoStack()
        _actionLineId.value = null
        _splitLineId.value = null
        _editingLineId.value = null
        _timingTarget.value = null
        _activeProject.value = project
        _exportState.value = ExportUiState()
        _displayMode.value = LyricDisplayMode.ORIGINAL
        val initialPos = project.lyrics.getOrNull(1)?.startMs ?: project.lyrics.firstOrNull()?.startMs ?: 0L
        playback.load(project.localAudioPath, project.durationMs, initialPositionMs = initialPos)
        _currentRoute.value = ScreenRoute.FixLyrics
    }

    fun renameProject(projectId: String, newTitle: String) {
        val clean = newTitle.trim()
        if (clean.isEmpty()) return
        viewModelScope.launch {
            repository.renameProject(projectId, clean)
            _activeProject.update { current ->
                if (current?.id == projectId) current.copy(title = clean, updatedAt = System.currentTimeMillis())
                else current
            }
        }
    }

    fun deleteProject(projectId: String) {
        viewModelScope.launch {
            repository.deleteProject(projectId)
            if (_activeProject.value?.id == projectId) {
                _activeProject.value = null
            }
        }
    }

    fun setDisplayMode(mode: LyricDisplayMode) {
        _displayMode.value = mode
        if (mode == LyricDisplayMode.ORIGINAL) {
            translationJob?.cancel()
            _translationBanner.value = TranslationBannerState.Idle
        } else {
            translateMissingOrChangedLines()
        }
    }

    fun retryTranslation() {
        translateMissingOrChangedLines()
    }

    private fun translateMissingOrChangedLines() {
        val project = _activeProject.value ?: return
        val linesNeeded = project.lyrics.filter { it.needsTranslation() }
        if (linesNeeded.isEmpty()) {
            _translationBanner.value = TranslationBannerState.Idle
            return
        }

        val apiKey = settingsStore.readApiKey()
        if (apiKey.isBlank()) {
            _translationBanner.value = TranslationBannerState.NeedsKey
            return
        }

        val projectId = project.id
        translationJob?.cancel()
        translationJob = viewModelScope.launch {
            _translationBanner.value = TranslationBannerState.Translating(linesNeeded.size)
            when (
                val outcome = lyricsService.translateLines(
                    apiKey = apiKey,
                    title = project.title,
                    artist = project.artist,
                    linesToTranslate = linesNeeded
                )
            ) {
                is TranslationOutcome.Success -> {
                    val requestedOriginals = linesNeeded.associate { it.id to it.originalText.trim() }
                    _activeProject.update { current ->
                        if (current?.id != projectId) return@update current
                        val updatedLines = current.lyrics.map { line ->
                            val translated = outcome.translationsById[line.id]
                            val expectedOriginal = requestedOriginals[line.id]
                            if (translated != null && expectedOriginal != null && line.originalText.trim() == expectedOriginal) {
                                line.copy(
                                    englishText = translated,
                                    translatedFromOriginal = expectedOriginal
                                )
                            } else {
                                line
                            }
                        }
                        current.copy(lyrics = updatedLines, updatedAt = System.currentTimeMillis())
                    }
                    persistActiveImmediately()
                    _translationBanner.value = TranslationBannerState.Idle
                }
                is TranslationOutcome.Failure -> {
                    _translationBanner.value = TranslationBannerState.Error(
                        title = outcome.title,
                        message = outcome.message,
                        isAuthError = outcome.isAuthError
                    )
                }
            }
        }
    }

    fun openTrimScreen() {
        playback.pause()
        if (!ExportSessionManager.state.value.isExporting) {
            ExportSessionManager.clearState()
            _exportState.value = ExportUiState()
        }
        val project = _activeProject.value ?: return
        val maxDur = project.durationMs.coerceAtLeast(1_000L)
        val minClip = min(maxDur, MIN_TRIM_MS)
        val clampedStart = project.trimStartMs.coerceIn(0L, (maxDur - minClip).coerceAtLeast(0L))
        val clampedEnd = project.trimEndMs.coerceIn(
            min(maxDur, clampedStart + minClip),
            min(maxDur, clampedStart + MAX_TRIM_MS)
        )
        _activeProject.value = project.copy(trimStartMs = clampedStart, trimEndMs = clampedEnd)
        playback.seekTo(clampedStart)
        _currentRoute.value = ScreenRoute.TrimExport
    }

    fun backFromTrim() {
        playback.pause()
        _currentRoute.value = ScreenRoute.FixLyrics
    }

    fun openTimingModal(lineId: String, isEndTime: Boolean) {
        _timingTarget.value = TimingEditTarget(lineId = lineId, isEndTime = isEndTime)
    }

    fun closeTimingModal() {
        _timingTarget.value = null
    }

    fun shiftLineTime(
        lineId: String,
        isEndTime: Boolean,
        deltaMs: Long,
        moveFollowing: Boolean
    ) {
        val currentProject = _activeProject.value ?: return
        val lines = currentProject.lyrics
        val idx = lines.indexOfFirst { it.id == lineId }
        if (idx == -1) return

        val line = lines[idx]
        val prev = lines.getOrNull(idx - 1)
        val next = lines.getOrNull(idx + 1)
        val maxDuration = max(
            currentProject.durationMs.coerceAtLeast(1_000L),
            lines.last().endMs
        )
        val minDur = min(MIN_LINE_DURATION_MS, (line.endMs - line.startMs).coerceAtLeast(100L))

        val updated: List<LyricLine> = if (!moveFollowing) {
            if (isEndTime) {
                val minEnd = (line.startMs + minDur).coerceAtMost(maxDuration)
                val maxEnd = (next?.startMs ?: maxDuration).coerceAtLeast(minEnd)
                val newEnd = (line.endMs + deltaMs).coerceIn(minEnd, maxEnd)
                if (newEnd == line.endMs && !line.needsCheck) return
                lines.mapIndexed { i, item ->
                    if (i == idx) item.copy(endMs = newEnd, needsCheck = false) else item
                }
            } else {
                val minStart = (prev?.endMs ?: 0L).coerceAtLeast(0L)
                val maxStart = (line.endMs - minDur).coerceAtLeast(minStart)
                val newStart = if (minStart <= maxStart) {
                    (line.startMs + deltaMs).coerceIn(minStart, maxStart)
                } else {
                    (line.startMs + deltaMs).coerceIn(0L, (line.endMs - minDur).coerceAtLeast(0L))
                }
                if (newStart == line.startMs && !line.needsCheck) return
                lines.mapIndexed { i, item ->
                    if (i == idx) item.copy(startMs = newStart, needsCheck = false) else item
                }
            }
        } else {
            val lastEnd = lines.last().endMs
            val lowerBound: Long
            val upperBound: Long
            if (isEndTime) {
                lowerBound = (line.startMs + minDur) - line.endMs
                upperBound = maxDuration - lastEnd
            } else {
                val earliestAllowedStart = (prev?.endMs ?: 0L).coerceAtLeast(0L)
                lowerBound = earliestAllowedStart - line.startMs
                upperBound = maxDuration - lastEnd
            }
            val actualDelta = if (lowerBound <= upperBound) {
                deltaMs.coerceIn(lowerBound, upperBound)
            } else {
                0L
            }
            if (actualDelta == 0L && !line.needsCheck) return

            lines.mapIndexed { i, item ->
                when {
                    i == idx -> {
                        if (isEndTime) {
                            item.copy(
                                endMs = (item.endMs + actualDelta).coerceIn(item.startMs + minDur, maxDuration),
                                needsCheck = false
                            )
                        } else {
                            item.copy(
                                startMs = (item.startMs + actualDelta).coerceAtLeast(0L),
                                endMs = (item.endMs + actualDelta).coerceAtMost(maxDuration),
                                needsCheck = false
                            )
                        }
                    }
                    i > idx -> {
                        item.copy(
                            startMs = (item.startMs + actualDelta).coerceAtLeast(0L),
                            endMs = (item.endMs + actualDelta).coerceAtMost(maxDuration),
                            needsCheck = false
                        )
                    }
                    else -> item
                }
            }
        }

        if (updated == lines) return
        pushUndoSnapshot(lines)
        _activeProject.value = currentProject.copy(lyrics = updated, updatedAt = System.currentTimeMillis())
        persistActiveImmediately()
    }

    fun setLineTimeToCurrentPlayback(
        lineId: String,
        isEndTime: Boolean,
        moveFollowing: Boolean
    ) {
        val currentLine = _activeProject.value?.lyrics?.firstOrNull { it.id == lineId } ?: return
        val nowMs = playback.currentPositionMs.value
        val currentVal = if (isEndTime) currentLine.endMs else currentLine.startMs
        shiftLineTime(lineId, isEndTime, nowMs - currentVal, moveFollowing)
    }

    fun jumpToLine(lineId: String) {
        val line = _activeProject.value?.lyrics?.firstOrNull { it.id == lineId } ?: return
        playback.seekTo(line.startMs)
    }

    fun playSingleLine(lineId: String) {
        val line = _activeProject.value?.lyrics?.firstOrNull { it.id == lineId } ?: return
        playback.playRange(line.startMs, line.endMs)
    }

    fun openEditLineDialog(lineId: String) {
        _editingLineId.value = lineId
    }

    fun closeEditLineDialog() {
        _editingLineId.value = null
    }

    fun openLineActions(lineId: String) {
        _actionLineId.value = lineId
    }

    fun closeLineActions() {
        _actionLineId.value = null
    }

    fun openSplitDialog(lineId: String) {
        _actionLineId.value = null
        _splitLineId.value = lineId
    }

    fun closeSplitDialog() {
        _splitLineId.value = null
    }

    fun updateLineText(lineId: String, original: String, english: String) {
        val currentProject = _activeProject.value ?: return
        val trimmedOriginal = original.trim()
        val trimmedEnglish = english.trim()
        val existing = currentProject.lyrics.firstOrNull { it.id == lineId } ?: return
        if (existing.originalText == trimmedOriginal && existing.englishText == trimmedEnglish && !existing.needsCheck) {
            return
        }
        val originalChanged = existing.originalText.trim() != trimmedOriginal
        val englishEditedByUser = existing.englishText.trim() != trimmedEnglish
        val newTranslatedFrom = when {
            englishEditedByUser && trimmedEnglish.isNotEmpty() -> trimmedOriginal
            originalChanged -> if (trimmedEnglish.isEmpty()) "" else existing.translatedFromOriginal
            else -> existing.translatedFromOriginal
        }

        pushUndoSnapshot(currentProject.lyrics)
        val updated = currentProject.lyrics.map { line ->
            if (line.id == lineId) {
                line.copy(
                    originalText = trimmedOriginal,
                    englishText = trimmedEnglish,
                    needsCheck = false,
                    translatedFromOriginal = newTranslatedFrom
                )
            } else line
        }
        _activeProject.value = currentProject.copy(lyrics = updated, updatedAt = System.currentTimeMillis())
        persistActiveImmediately()

        if (originalChanged && !englishEditedByUser &&
            (_displayMode.value == LyricDisplayMode.ENGLISH || _displayMode.value == LyricDisplayMode.BOTH)
        ) {
            translateMissingOrChangedLines()
        }
    }

    fun addLyricLine() {
        val project = _activeProject.value ?: return
        val maxDuration = project.durationMs.coerceAtLeast(1_000L)
        val start = if (project.lyrics.isEmpty()) {
            0L
        } else {
            project.lyrics.last().endMs.coerceAtMost((maxDuration - 500L).coerceAtLeast(0L))
        }
        val end = min(maxDuration, start + 3_500L)
        val newLine = LyricLine(startMs = start, endMs = max(start + 500L, end), originalText = "New line")
        pushUndoSnapshot(project.lyrics)
        _activeProject.value = project.copy(
            lyrics = project.lyrics + newLine,
            updatedAt = System.currentTimeMillis()
        )
        _editingLineId.value = newLine.id
        persistActiveImmediately()
    }

    fun addLyricLineBelow(lineId: String) {
        val project = _activeProject.value ?: return
        val idx = project.lyrics.indexOfFirst { it.id == lineId }
        if (idx == -1) return
        _actionLineId.value = null

        val maxDuration = project.durationMs.coerceAtLeast(1_000L)
        val current = project.lyrics[idx]
        val next = project.lyrics.getOrNull(idx + 1)

        // Fit cleanly in the gap before the next line when possible; otherwise share time with the current line.
        val (newStart, newEnd, updatedList) = if (next != null && next.startMs - current.endMs >= 800L) {
            Triple(current.endMs, min(next.startMs, current.endMs + 3_000L), project.lyrics)
        } else if (next == null && maxDuration - current.endMs >= 800L) {
            Triple(current.endMs, min(maxDuration, current.endMs + 3_000L), project.lyrics)
        } else if (current.endMs - current.startMs >= 1_200L) {
            val mid = (current.startMs + current.endMs) / 2L
            val shortened = project.lyrics.toMutableList().apply {
                this[idx] = current.copy(endMs = mid)
            }
            Triple(mid, current.endMs, shortened.toList())
        } else {
            val start = current.endMs.coerceAtMost((maxDuration - 500L).coerceAtLeast(0L))
            val end = (start + 1_500L).coerceAtMost(maxDuration)
            Triple(start, max(start + 500L, end), project.lyrics)
        }

        val newLine = LyricLine(
            startMs = newStart,
            endMs = max(newStart + 400L, newEnd).coerceAtMost(maxDuration),
            originalText = "New line"
        )
        val result = updatedList.toMutableList().apply {
            add(idx + 1, newLine)
        }
        pushUndoSnapshot(project.lyrics)
        _activeProject.value = project.copy(lyrics = result, updatedAt = System.currentTimeMillis())
        _editingLineId.value = newLine.id
        persistActiveImmediately()
    }

    fun splitLyricLine(lineId: String, splitAfterWordIndex: Int): Boolean {
        val project = _activeProject.value ?: return false
        val idx = project.lyrics.indexOfFirst { it.id == lineId }
        if (idx == -1) return false
        val line = project.lyrics[idx]
        val words = line.originalText.trim().split(Regex("\\s+")).filter { it.isNotEmpty() }
        if (words.size < 2) return false

        val safeSplit = splitAfterWordIndex.coerceIn(1, words.size - 1)
        val firstWords = words.take(safeSplit).joinToString(" ")
        val secondWords = words.drop(safeSplit).joinToString(" ")

        val ratio = safeSplit.toFloat() / words.size.toFloat()
        val duration = (line.endMs - line.startMs).coerceAtLeast(200L)
        val minPart = min(500L, duration / 2L)
        val splitTime = (line.startMs + (duration * ratio).roundToLong())
            .coerceIn(line.startMs + minPart, line.endMs - minPart)

        val engWords = line.englishText.trim().split(Regex("\\s+")).filter { it.isNotEmpty() }
        val (firstEng, secondEng) = if (engWords.size >= 2) {
            val engSplit = (engWords.size * ratio).roundToLong().toInt().coerceIn(1, engWords.size - 1)
            engWords.take(engSplit).joinToString(" ") to engWords.drop(engSplit).joinToString(" ")
        } else {
            line.englishText.trim() to ""
        }

        val firstLine = line.copy(
            endMs = splitTime,
            originalText = firstWords,
            englishText = firstEng,
            needsCheck = false,
            translatedFromOriginal = ""
        )
        val secondLine = LyricLine(
            startMs = splitTime,
            endMs = max(splitTime + minPart, line.endMs),
            originalText = secondWords,
            englishText = secondEng,
            needsCheck = false,
            translatedFromOriginal = ""
        )
        val updated = project.lyrics.toMutableList().apply {
            this[idx] = firstLine
            add(idx + 1, secondLine)
        }
        pushUndoSnapshot(project.lyrics)
        _splitLineId.value = null
        _actionLineId.value = null
        _activeProject.value = project.copy(lyrics = updated, updatedAt = System.currentTimeMillis())
        persistActiveImmediately()
        return true
    }

    fun joinWithNextLine(lineId: String): Boolean {
        val project = _activeProject.value ?: return false
        val idx = project.lyrics.indexOfFirst { it.id == lineId }
        if (idx == -1 || idx >= project.lyrics.lastIndex) return false
        val current = project.lyrics[idx]
        val next = project.lyrics[idx + 1]

        val joinedOriginal = listOf(current.originalText.trim(), next.originalText.trim())
            .filter { it.isNotEmpty() }
            .joinToString(" ")
        val joinedEnglish = listOf(current.englishText.trim(), next.englishText.trim())
            .filter { it.isNotEmpty() }
            .joinToString(" ")
        val merged = current.copy(
            endMs = max(current.endMs, next.endMs),
            originalText = joinedOriginal,
            englishText = joinedEnglish,
            needsCheck = false,
            translatedFromOriginal = ""
        )

        val updated = project.lyrics.toMutableList().apply {
            this[idx] = merged
            removeAt(idx + 1)
        }
        pushUndoSnapshot(project.lyrics)
        _actionLineId.value = null
        _activeProject.value = project.copy(lyrics = updated, updatedAt = System.currentTimeMillis())
        persistActiveImmediately()
        return true
    }

    fun regroupCurrentSong() {
        val project = _activeProject.value ?: return
        if (project.lyrics.isEmpty()) return

        exitMultiSelectMode()
        val apiKey = settingsStore.readApiKey()
        if (apiKey.isBlank()) {
            _regroupBanner.value = RegroupBannerState.NeedsKey
            return
        }

        val projectId = project.id
        val audioFile = project.localAudioPath.takeIf { it.isNotBlank() }?.let { File(it) }
        regroupJob?.cancel()
        regroupJob = viewModelScope.launch {
            _regroupBanner.value = RegroupBannerState.Working("Getting ready")
            when (
                val outcome = lyricsService.regroupExistingLines(
                    apiKey = apiKey,
                    audioFile = audioFile,
                    title = project.title,
                    artist = project.artist,
                    existingWords = project.heardWords,
                    existingLines = project.lyrics,
                    onStatus = { status ->
                        _regroupBanner.value = RegroupBannerState.Working(status)
                    }
                )
            ) {
                is RegroupOutcome.Success -> {
                    var changed = false
                    _activeProject.update { current ->
                        if (current?.id != projectId) return@update current
                        if (outcome.lines == current.lyrics && outcome.heardWords == current.heardWords) {
                            current
                        } else {
                            pushUndoSnapshot(current.lyrics)
                            changed = true
                            current.copy(
                                lyrics = outcome.lines,
                                heardWords = outcome.heardWords,
                                updatedAt = System.currentTimeMillis()
                            )
                        }
                    }
                    if (changed) {
                        persistActiveImmediately()
                        val msg = if (outcome.usedFallback) {
                            "Grouped by pauses"
                        } else {
                            "Lines regrouped"
                        }
                        _regroupFeedback.value = System.currentTimeMillis() to msg
                        if (_displayMode.value == LyricDisplayMode.ENGLISH || _displayMode.value == LyricDisplayMode.BOTH) {
                            translateMissingOrChangedLines()
                        }
                    }
                    _regroupBanner.value = RegroupBannerState.Idle
                }
                is RegroupOutcome.Failure -> {
                    _regroupBanner.value = RegroupBannerState.Error(
                        title = outcome.title,
                        message = outcome.message,
                        isAuthError = outcome.isAuthError
                    )
                }
            }
        }
    }

    fun dismissRegroupBanner() {
        _regroupBanner.value = RegroupBannerState.Idle
    }

    fun consumeRegroupFeedback() {
        _regroupFeedback.value = null
    }

    fun enterMultiSelectMode() {
        _actionLineId.value = null
        _editingLineId.value = null
        _splitLineId.value = null
        _timingTarget.value = null
        _selectedLineIds.value = emptySet()
        _isMultiSelectMode.value = true
    }

    fun exitMultiSelectMode() {
        _isMultiSelectMode.value = false
        _selectedLineIds.value = emptySet()
    }

    fun toggleLineSelection(lineId: String) {
        _selectedLineIds.update { current ->
            if (lineId in current) current - lineId else current + lineId
        }
    }

    fun joinSelectedLines(): Int {
        val project = _activeProject.value ?: return 0
        val selected = _selectedLineIds.value
        if (selected.size < 2) return 0

        val indices = project.lyrics.indices.filter { project.lyrics[it].id in selected }
        if (indices.size < 2) return 0
        val isContiguous = indices.zipWithNext().all { (a, b) -> b == a + 1 }
        if (!isContiguous) return 0

        val slice = indices.map { project.lyrics[it] }
        val joinedOriginal = slice.map { it.originalText.trim() }.filter { it.isNotEmpty() }.joinToString(" ")
        val joinedEnglish = slice.map { it.englishText.trim() }.filter { it.isNotEmpty() }.joinToString(" ")
        val merged = slice.first().copy(
            startMs = slice.first().startMs,
            endMs = slice.maxOf { it.endMs },
            originalText = joinedOriginal,
            englishText = joinedEnglish,
            needsCheck = false,
            translatedFromOriginal = ""
        )

        val updated = project.lyrics.toMutableList()
        updated[indices.first()] = merged
        for (i in indices.last() downTo indices.first() + 1) {
            updated.removeAt(i)
        }

        pushUndoSnapshot(project.lyrics)
        exitMultiSelectMode()
        _activeProject.value = project.copy(lyrics = updated, updatedAt = System.currentTimeMillis())
        persistActiveImmediately()
        return slice.size
    }

    fun removeLyricLine(lineId: String) {
        val project = _activeProject.value ?: return
        if (project.lyrics.none { it.id == lineId }) return
        pushUndoSnapshot(project.lyrics)
        _activeProject.value = project.copy(
            lyrics = project.lyrics.filterNot { it.id == lineId },
            updatedAt = System.currentTimeMillis()
        )
        _editingLineId.value = null
        _actionLineId.value = null
        _splitLineId.value = null
        exitMultiSelectMode()
        persistActiveImmediately()
    }

    fun undoLastLyricEdit(): Boolean {
        val project = _activeProject.value ?: return false
        val previous = undoStack.removeLastOrNull() ?: run {
            _canUndo.value = false
            return false
        }
        _canUndo.value = undoStack.isNotEmpty()
        _editingLineId.value = null
        _actionLineId.value = null
        _splitLineId.value = null
        _timingTarget.value = null
        exitMultiSelectMode()
        _activeProject.value = project.copy(lyrics = previous, updatedAt = System.currentTimeMillis())
        persistActiveImmediately()
        return true
    }

    private fun pushUndoSnapshot(lines: List<LyricLine>) {
        undoStack.addLast(lines.toList())
        while (undoStack.size > MAX_UNDO_STEPS) {
            undoStack.removeFirst()
        }
        _canUndo.value = undoStack.isNotEmpty()
    }

    private fun clearUndoStack() {
        undoStack.clear()
        _canUndo.value = false
    }

    fun updateTrimRange(startMs: Long, endMs: Long, previewSeekMs: Long? = null) {
        if (playback.isPlaying.value) {
            playback.pause()
        }
        var clampedStartOut = 0L
        var clampedEndOut = 0L
        _activeProject.update { project ->
            project ?: return@update null
            val maxDur = project.durationMs.coerceAtLeast(1_000L)
            val minClip = min(maxDur, MIN_TRIM_MS)
            val safeStart = startMs.coerceIn(0L, (maxDur - minClip).coerceAtLeast(0L))
            val safeEnd = endMs.coerceIn(
                min(maxDur, safeStart + minClip),
                min(maxDur, safeStart + MAX_TRIM_MS)
            )
            clampedStartOut = safeStart
            clampedEndOut = safeEnd
            project.copy(trimStartMs = safeStart, trimEndMs = safeEnd, updatedAt = System.currentTimeMillis())
        }
        if (previewSeekMs != null) {
            playback.seekTo(previewSeekMs.coerceIn(clampedStartOut, clampedEndOut))
        }
    }

    fun persistTrimRange() {
        val project = _activeProject.value
        if (project != null) {
            playback.seekTo(project.trimStartMs)
        }
        persistActiveIfAllowed()
    }

    fun toggleTrimPreview() {
        val project = _activeProject.value ?: return
        if (playback.isPlaying.value) {
            playback.pause()
        } else {
            playback.playRange(project.trimStartMs, project.trimEndMs)
        }
    }

    fun exportShort() {
        val project = _activeProject.value ?: return
        playback.pause()
        exportJob?.cancel()
        ExportSessionManager.startExport(
            context = getApplication<Application>(),
            project = project,
            displayMode = _displayMode.value
        )
    }

    fun cancelExport() {
        exportJob?.cancel()
        ExportSessionManager.cancelExport(getApplication<Application>())
        _exportState.value = ExportUiState()
    }

    fun dismissExportSheet() {
        val wasComplete = _exportState.value.isComplete || _exportState.value.result != null
        val finishedProject = _activeProject.value
        ExportSessionManager.clearState()
        _exportState.value = ExportUiState()

        if (wasComplete && !settingsStore.keepHistory.value && finishedProject != null) {
            viewModelScope.launch {
                saveMutex.withLock {
                    repository.deleteProject(finishedProject.id)
                }
                runCatching {
                    val audioDir = File(getApplication<Application>().filesDir, "audio").canonicalFile
                    val audioFile = File(finishedProject.localAudioPath).canonicalFile
                    if (audioFile.path.startsWith(audioDir.path) && audioFile.exists()) {
                        audioFile.delete()
                    }
                }
            }
            playback.release()
            clearUndoStack()
            _activeProject.value = null
            _homeDraft.value = HomeDraftState()
            _currentRoute.value = ScreenRoute.Home
        }
    }

    fun shareExportedVideo() {
        val project = _activeProject.value ?: return
        val result = _exportState.value.result ?: ExportSessionManager.state.value.result ?: return
        val shareUri = result.galleryUri ?: result.shareUri
        val shareIntent = Intent(Intent.ACTION_SEND).apply {
            type = "video/mp4"
            putExtra(Intent.EXTRA_STREAM, shareUri)
            putExtra(Intent.EXTRA_TITLE, project.title)
            clipData = ClipData.newUri(getApplication<Application>().contentResolver, project.title, shareUri)
            addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION)
            addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
        }
        val chooser = Intent.createChooser(shareIntent, "Share your short").apply {
            addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
        }
        getApplication<Application>().startActivity(chooser)
    }

    private fun persistActiveIfAllowed() {
        val snapshot = _activeProject.value ?: return
        if (!settingsStore.keepHistory.value) return
        viewModelScope.launch {
            saveMutex.withLock {
                val latest = _activeProject.value?.takeIf { it.id == snapshot.id } ?: snapshot
                repository.saveProject(latest)
                _saveCount.update { it + 1 }
            }
        }
    }

    private fun persistActiveImmediately() {
        val snapshot = _activeProject.value ?: return
        viewModelScope.launch {
            saveMutex.withLock {
                val latest = _activeProject.value?.takeIf { it.id == snapshot.id } ?: snapshot
                // Always save edits immediately if keepHistory is on or the project already exists on disk.
                if (settingsStore.keepHistory.value || repository.getProject(latest.id) != null) {
                    repository.saveProject(latest)
                    _saveCount.update { it + 1 }
                }
            }
        }
    }

    override fun onCleared() {
        super.onCleared()
        fetchLyricsJob?.cancel()
        translationJob?.cancel()
        regroupJob?.cancel()
        exportJob?.cancel()
        playback.release()
    }

    companion object {
        private const val TAG = "LyricCutViewModel"
        private const val MAX_UNDO_STEPS = 50
        private const val MIN_LINE_DURATION_MS = 200L
        const val MIN_TRIM_MS = 5_000L
        const val MAX_TRIM_MS = 59_000L
    }
}
