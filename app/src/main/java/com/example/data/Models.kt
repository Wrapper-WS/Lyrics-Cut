package com.example.data

import androidx.compose.ui.graphics.Color
import java.util.UUID
import kotlin.math.max
import kotlin.math.roundToLong

data class LyricLine(
    val id: String = UUID.randomUUID().toString(),
    val startMs: Long,
    val endMs: Long,
    val originalText: String,
    val englishText: String = "",
    val needsCheck: Boolean = false,
    val translatedFromOriginal: String = ""
) {
    fun needsTranslation(): Boolean {
        val cleanOriginal = originalText.trim()
        if (cleanOriginal.isEmpty()) return false
        return englishText.isBlank() || translatedFromOriginal.trim() != cleanOriginal
    }
}

enum class VideoStyle(
    val id: String,
    val displayName: String,
    val backgroundColor: Color,
    val backgroundColorInt: Int,
    val subtitleColorInt: Int
) {
    CLASSIC_BLACK(
        id = "classic_black",
        displayName = "Classic black",
        backgroundColor = Color(0xFF000000),
        backgroundColorInt = android.graphics.Color.BLACK,
        subtitleColorInt = android.graphics.Color.argb(145, 255, 255, 255)
    ),
    WARM_CHARCOAL(
        id = "warm_charcoal",
        displayName = "Warm charcoal",
        backgroundColor = Color(0xFF1A1715),
        backgroundColorInt = android.graphics.Color.rgb(26, 23, 21),
        subtitleColorInt = android.graphics.Color.argb(150, 245, 236, 224)
    ),
    MIDNIGHT_BLUE(
        id = "midnight_blue",
        displayName = "Midnight blue",
        backgroundColor = Color(0xFF0B1324),
        backgroundColorInt = android.graphics.Color.rgb(11, 19, 36),
        subtitleColorInt = android.graphics.Color.argb(150, 214, 226, 255)
    );

    companion object {
        fun fromId(id: String?): VideoStyle =
            entries.firstOrNull { it.id == id } ?: CLASSIC_BLACK
    }
}

enum class LyricDisplayMode {
    ORIGINAL,
    ENGLISH,
    BOTH
}

enum class ProjectStatus(val value: String) {
    NEEDS_CHECKING("needs_checking"),
    EXPORTED("exported");

    companion object {
        fun fromValue(value: String): ProjectStatus =
            entries.firstOrNull { it.value == value } ?: NEEDS_CHECKING
    }
}

data class VideoProject(
    val id: String = UUID.randomUUID().toString(),
    val title: String,
    val artist: String = "",
    val localAudioPath: String,
    val durationMs: Long,
    val status: ProjectStatus = ProjectStatus.NEEDS_CHECKING,
    val createdAt: Long = System.currentTimeMillis(),
    val updatedAt: Long = System.currentTimeMillis(),
    val lyrics: List<LyricLine> = emptyList(),
    val trimStartMs: Long = 0L,
    val trimEndMs: Long = 59_000L,
    val videoStyle: VideoStyle = VideoStyle.CLASSIC_BLACK,
    val exportedVideoUri: String? = null,
    val waveform: List<Float> = emptyList()
)

enum class StepStatus {
    DONE,
    ACTIVE,
    PENDING,
    ERROR
}

data class GettingLyricsProgress(
    val songAdded: StepStatus = StepStatus.DONE,
    val lookingOnline: StepStatus = StepStatus.ACTIVE,
    val matchingWords: StepStatus = StepStatus.PENDING,
    val buildingPreview: StepStatus = StepStatus.PENDING,
    val statusNote: String? = null,
    val errorTitle: String? = null,
    val errorMessage: String? = null,
    val needsApiKey: Boolean = false,
    val allowPasteLyrics: Boolean = false,
    val allowRetry: Boolean = false,
    val canContinueWithPartial: Boolean = false
)

sealed interface ScreenRoute {
    data object Home : ScreenRoute
    data object GettingLyrics : ScreenRoute
    data object FixLyrics : ScreenRoute
    data object TrimExport : ScreenRoute
    data object Settings : ScreenRoute
}

data class TimingEditTarget(
    val lineId: String,
    val isEndTime: Boolean
)

fun formatTime(ms: Long): String {
    val totalSeconds = max(0L, (ms / 1000.0).roundToLong())
    val minutes = totalSeconds / 60
    val seconds = totalSeconds % 60
    return "$minutes:${seconds.toString().padStart(2, '0')}"
}

fun formatTimeTenths(ms: Long): String {
    val totalTenths = max(0L, (ms / 100.0).roundToLong())
    val minutes = totalTenths / 600L
    val seconds = (totalTenths % 600L) / 10L
    val tenths = totalTenths % 10L
    return "$minutes:${seconds.toString().padStart(2, '0')}.$tenths"
}

fun formatRelativeDate(timestampMs: Long, nowMs: Long = System.currentTimeMillis()): String {
    val dayMs = 86_400_000L
    val diffDays = ((nowMs - timestampMs) / dayMs).coerceAtLeast(0L)
    return when {
        diffDays == 0L -> "Today"
        diffDays == 1L -> "Yesterday"
        diffDays < 14L -> "Last week"
        else -> {
            val sdf = java.text.SimpleDateFormat("MMM d", java.util.Locale.getDefault())
            sdf.format(java.util.Date(timestampMs))
        }
    }
}

private val LRC_LINE_REGEX = Regex("""\[(\d{1,2}):(\d{2})(?:\.(\d{1,3}))?](.*)""")
private val LRC_TAG_STRIP_REGEX = Regex("""\[\d{1,2}:\d{2}(?:\.\d{1,3})?]""")

fun stripLrcTimestamps(lrc: String): String =
    lrc.lineSequence()
        .map { it.replace(LRC_TAG_STRIP_REGEX, "").trim() }
        .filter { it.isNotBlank() && !it.startsWith("[") }
        .joinToString("\n")

fun parseLrcLyrics(lrc: String, totalDurationMs: Long): List<LyricLine> {
    val parsed = mutableListOf<Pair<Long, String>>()
    for (raw in lrc.lineSequence()) {
        val trimmed = raw.trim()
        val match = LRC_LINE_REGEX.matchEntire(trimmed) ?: continue
        val minutes = match.groupValues[1].toLongOrNull() ?: continue
        val seconds = match.groupValues[2].toLongOrNull() ?: continue
        val fractionStr = match.groupValues[3]
        val fractionMs = when (fractionStr.length) {
            1 -> (fractionStr.toLongOrNull() ?: 0L) * 100L
            2 -> (fractionStr.toLongOrNull() ?: 0L) * 10L
            3 -> fractionStr.toLongOrNull() ?: 0L
            else -> 0L
        }
        val text = match.groupValues[4].trim()
        if (text.isNotBlank()) {
            val startMs = (minutes * 60_000L) + (seconds * 1_000L) + fractionMs
            parsed.add(startMs to text)
        }
    }
    if (parsed.isEmpty()) return emptyList()
    val sorted = parsed.sortedBy { it.first }
    val safeDuration = max(totalDurationMs, sorted.last().first + 4_000L)
    return sorted.mapIndexed { index, (startMs, text) ->
        val nextStart = sorted.getOrNull(index + 1)?.first ?: (startMs + 4_000L).coerceAtMost(safeDuration)
        val endMs = max(startMs + 1_200L, nextStart)
        LyricLine(
            startMs = startMs.coerceAtLeast(0L),
            endMs = endMs.coerceAtMost(safeDuration),
            originalText = text
        )
    }
}

fun distributePlainLyrics(plainText: String, totalDurationMs: Long): List<LyricLine> {
    val lines = plainText
        .lineSequence()
        .map { it.trim() }
        .filter { it.isNotBlank() && !it.startsWith("[") }
        .toList()
    if (lines.isEmpty()) return emptyList()

    val usableDuration = max(totalDurationMs, lines.size * 3_500L)
    val leadInMs = (usableDuration * 0.05).toLong().coerceAtMost(8_000L)
    val tailOutMs = (usableDuration * 0.04).toLong().coerceAtMost(6_000L)
    val span = max(lines.size * 2_000L, usableDuration - leadInMs - tailOutMs)
    val perLineMs = span / lines.size

    return lines.mapIndexed { index, text ->
        val start = leadInMs + (index * perLineMs)
        val end = if (index == lines.lastIndex) {
            (start + perLineMs).coerceAtMost(usableDuration)
        } else {
            leadInMs + ((index + 1) * perLineMs)
        }
        LyricLine(
            startMs = start,
            endMs = max(start + 1_000L, end),
            originalText = text
        )
    }
}

fun buildDefaultWaveform(durationMs: Long, barCount: Int = 72): List<Float> {
    val count = barCount.coerceAtLeast(24)
    val seed = (durationMs / 100L).coerceAtLeast(1L)
    return List(count) { i ->
        val x = i.toDouble() / count.toDouble()
        val envelope = kotlin.math.sin(x * Math.PI).coerceIn(0.25, 1.0)
        val wave = 0.5 + 0.5 * kotlin.math.sin((i * 0.9) + (seed % 11))
        val detail = 0.5 + 0.5 * kotlin.math.cos((i * 1.7) + (seed % 7))
        (0.22 + (0.45 * wave + 0.33 * detail) * envelope).toFloat().coerceIn(0.18f, 1.0f)
    }
}
