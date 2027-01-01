package com.example.media

import android.media.AudioAttributes
import android.media.MediaPlayer
import android.os.Build
import android.util.Log
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Job
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.isActive
import kotlinx.coroutines.launch
import java.io.File

class AudioPlaybackController(private val scope: CoroutineScope) {
    private var mediaPlayer: MediaPlayer? = null
    private var loadedPath: String? = null
    private var isSimulated: Boolean = false
    private var tickerJob: Job? = null
    private var rangeStartMs: Long? = null
    private var stopAtMs: Long? = null
    @Volatile
    private var pendingSeekTargetMs: Long? = null
    private var seekStartedAtMs: Long = 0L

    private val _isPlaying = MutableStateFlow(false)
    val isPlaying: StateFlow<Boolean> = _isPlaying.asStateFlow()

    private val _currentPositionMs = MutableStateFlow(0L)
    val currentPositionMs: StateFlow<Long> = _currentPositionMs.asStateFlow()

    private val _durationMs = MutableStateFlow(120_000L)
    val durationMs: StateFlow<Long> = _durationMs.asStateFlow()

    fun load(path: String, fallbackDurationMs: Long = 120_000L, initialPositionMs: Long = 0L) {
        val safeDuration = fallbackDurationMs.coerceAtLeast(1_000L)
        if (path.isNotBlank() && path == loadedPath && mediaPlayer != null) {
            rangeStartMs = null
            stopAtMs = null
            seekTo(initialPositionMs)
            return
        }
        release()

        val file = if (path.isNotBlank()) File(path) else null
        if (file == null || !file.exists()) {
            // Smooth simulated clock for sample data mode
            isSimulated = true
            loadedPath = path
            _durationMs.value = safeDuration
            _currentPositionMs.value = initialPositionMs.coerceIn(0L, safeDuration)
            _isPlaying.value = false
            return
        }

        isSimulated = false
        runCatching {
            val mp = MediaPlayer().apply {
                setAudioAttributes(
                    AudioAttributes.Builder()
                        .setUsage(AudioAttributes.USAGE_MEDIA)
                        .setContentType(AudioAttributes.CONTENT_TYPE_MUSIC)
                        .build()
                )
                setDataSource(file.absolutePath)
                prepare()
                setOnSeekCompleteListener {
                    pendingSeekTargetMs = null
                }
                setOnCompletionListener {
                    val limit = stopAtMs
                    _isPlaying.value = false
                    rangeStartMs = null
                    stopAtMs = null
                    pendingSeekTargetMs = null
                    stopTicker()
                    val endPos = limit ?: duration.toLong().coerceAtLeast(0L)
                    _currentPositionMs.value = endPos
                }
                setOnErrorListener { _, what, extra ->
                    Log.w(TAG, "MediaPlayer error what=$what extra=$extra")
                    _isPlaying.value = false
                    rangeStartMs = null
                    stopAtMs = null
                    pendingSeekTargetMs = null
                    stopTicker()
                    true
                }
            }
            val actualDuration = mp.duration.toLong().coerceAtLeast(safeDuration)
            val clampedInitial = initialPositionMs.coerceIn(0L, actualDuration)
            if (clampedInitial > 0L) {
                seekMediaPlayer(mp, clampedInitial)
            }
            mediaPlayer = mp
            loadedPath = path
            _durationMs.value = actualDuration
            _currentPositionMs.value = clampedInitial
            _isPlaying.value = false
        }.onFailure {
            Log.w(TAG, "Falling back to simulated playback clock", it)
            isSimulated = true
            loadedPath = path
            _durationMs.value = safeDuration
            _currentPositionMs.value = initialPositionMs.coerceIn(0L, safeDuration)
        }
    }

    fun togglePlayPause() {
        if (_isPlaying.value) {
            pause()
        } else {
            rangeStartMs = null
            stopAtMs = null
            play()
        }
    }

    fun play() {
        if (isSimulated) {
            if (_currentPositionMs.value >= _durationMs.value) {
                _currentPositionMs.value = 0L
            }
            _isPlaying.value = true
            startTicker()
            return
        }
        val mp = mediaPlayer ?: return
        runCatching {
            if (_currentPositionMs.value >= _durationMs.value - 150L) {
                seekMediaPlayer(mp, 0L)
                _currentPositionMs.value = 0L
            }
            mp.start()
            _isPlaying.value = true
            startTicker()
        }.onFailure {
            Log.e(TAG, "Play failed", it)
        }
    }

    fun pause() {
        val currentLimit = stopAtMs
        val currentStart = rangeStartMs
        rangeStartMs = null
        stopAtMs = null
        pendingSeekTargetMs = null
        if (!isSimulated) {
            mediaPlayer?.let { mp ->
                runCatching {
                    if (mp.isPlaying) mp.pause()
                    val pos = mp.currentPosition.toLong()
                    _currentPositionMs.value = when {
                        currentStart != null && currentLimit != null -> pos.coerceIn(currentStart, currentLimit)
                        else -> pos
                    }
                }
            }
        }
        _isPlaying.value = false
        stopTicker()
    }

    fun seekTo(ms: Long) {
        val clamped = ms.coerceIn(0L, _durationMs.value.coerceAtLeast(1L))
        if (isSimulated) {
            _currentPositionMs.value = clamped
            return
        }
        val mp = mediaPlayer ?: run {
            _currentPositionMs.value = clamped
            return
        }
        runCatching {
            seekMediaPlayer(mp, clamped)
            _currentPositionMs.value = clamped
        }
    }

    fun playRange(startMs: Long, endMs: Long) {
        val maxDur = _durationMs.value.coerceAtLeast(1L)
        val safeStart = startMs.coerceIn(0L, (maxDur - 500L).coerceAtLeast(0L))
        val safeEnd = endMs.coerceIn(safeStart + 500L, maxDur.coerceAtLeast(safeStart + 500L))
        rangeStartMs = safeStart
        stopAtMs = safeEnd
        if (isSimulated) {
            pendingSeekTargetMs = null
            _currentPositionMs.value = safeStart
            _isPlaying.value = true
            startTicker()
            return
        }
        val mp = mediaPlayer ?: return
        runCatching {
            pendingSeekTargetMs = safeStart
            seekStartedAtMs = System.currentTimeMillis()
            seekMediaPlayer(mp, safeStart)
            _currentPositionMs.value = safeStart
            mp.start()
            _isPlaying.value = true
            startTicker()
        }.onFailure {
            pendingSeekTargetMs = null
            Log.e(TAG, "Play range failed", it)
        }
    }

    private fun seekMediaPlayer(mp: MediaPlayer, positionMs: Long) {
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) {
            mp.seekTo(positionMs, MediaPlayer.SEEK_CLOSEST)
        } else {
            mp.seekTo(positionMs.toInt())
        }
    }

    private fun startTicker() {
        tickerJob?.cancel()
        tickerJob = scope.launch {
            val tickMs = 16L
            while (isActive && _isPlaying.value) {
                val lower = rangeStartMs
                val limit = stopAtMs
                val pos = if (isSimulated) {
                    val next = _currentPositionMs.value + tickMs
                    if (limit != null && next >= limit) {
                        _currentPositionMs.value = limit
                        pause()
                        break
                    }
                    if (next >= _durationMs.value) {
                        _currentPositionMs.value = _durationMs.value
                        pause()
                        break
                    }
                    next
                } else {
                    val mp = mediaPlayer ?: break
                    val rawPos = runCatching { mp.currentPosition.toLong() }.getOrDefault(_currentPositionMs.value)
                    val pendingTarget = pendingSeekTargetMs
                    if (pendingTarget != null) {
                        val elapsed = System.currentTimeMillis() - seekStartedAtMs
                        if (kotlin.math.abs(rawPos - pendingTarget) <= 600L || elapsed > 500L) {
                            pendingSeekTargetMs = null
                            rawPos
                        } else {
                            // Ignore stale pre-seek position reported by MediaPlayer during seek
                            pendingTarget
                        }
                    } else {
                        rawPos
                    }
                }
                val displayPos = if (lower != null && limit != null) {
                    pos.coerceIn(lower, limit)
                } else {
                    pos
                }
                _currentPositionMs.value = displayPos
                if (limit != null && pendingSeekTargetMs == null && pos >= limit) {
                    _currentPositionMs.value = limit
                    pause()
                    break
                }
                delay(tickMs)
            }
        }
    }

    private fun stopTicker() {
        tickerJob?.cancel()
        tickerJob = null
    }

    fun release() {
        stopTicker()
        rangeStartMs = null
        stopAtMs = null
        pendingSeekTargetMs = null
        runCatching { mediaPlayer?.stop() }
        runCatching { mediaPlayer?.release() }
        mediaPlayer = null
        loadedPath = null
        isSimulated = false
        _isPlaying.value = false
    }

    companion object {
        private const val TAG = "AudioPlayback"
    }
}
