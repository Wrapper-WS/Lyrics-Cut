package com.example.media

import android.content.Context
import android.graphics.Canvas
import android.graphics.Color
import android.graphics.Paint
import android.graphics.Typeface
import android.text.Layout
import android.text.StaticLayout
import android.text.TextPaint
import androidx.core.content.res.ResourcesCompat
import com.example.R
import com.example.data.LyricDisplayMode
import com.example.data.LyricLine
import kotlin.math.max
import kotlin.math.min
import kotlin.math.sin

data class VideoRenderSpec(
    val title: String,
    val artist: String,
    val lyrics: List<LyricLine>,
    val displayMode: LyricDisplayMode,
    val trimStartMs: Long
)

/**
 * Single shared renderer used by BOTH live Compose previews and the MP4 exporter.
 * Draws in a virtual 1080x1920 pure-black canvas using the bundled Inter font.
 * Every position, opacity, dot pulse, and title fade is computed purely from songTimeMs.
 */
object LyricVideoRenderer {
    const val CANVAS_WIDTH = 1080
    const val CANVAS_HEIGHT = 1920

    private const val SIDE_MARGIN = 80f
    private const val MAX_TEXT_WIDTH = 920 // 1080 - 2 * 80
    private const val SAFE_BOTTOM_Y = 1536f // 80% height — keeps clear of bottom 20% Shorts buttons
    const val ANCHOR_Y = 826f // ~43% height — slightly above centre

    private const val CURRENT_TEXT_SIZE = 72f
    private const val SECONDARY_TEXT_SIZE = 48f
    private const val TRANSLATION_TEXT_SIZE = 42f
    private const val TITLE_TEXT_SIZE = 34f
    private const val ARTIST_TEXT_SIZE = 28f

    private const val GAP_PREV_PX = 48f
    private const val GAP_NEXT1_PX = 52f
    private const val GAP_NEXT2_PX = 38f
    private const val GAP_SUB_PX = 14f

    const val TRANSITION_MS = 350f
    const val GAP_DOTS_THRESHOLD_MS = 4_000L
    const val TITLE_DURATION_MS = 3_000L
    private const val TITLE_FADE_MS = 600f
    private const val TITLE_TOP_Y = 128f

    private const val DOT_RADIUS = 10f
    private const val DOT_SPACING = 40f
    private const val DOT_FADE_MS = 350f

    private const val ALPHA_CURRENT = 1.0f
    private const val ALPHA_PREV = 0.36f
    private const val ALPHA_NEXT1 = 0.40f
    private const val ALPHA_NEXT2 = 0.22f

    class Paints(context: Context) {
        private val interRegular: Typeface =
            ResourcesCompat.getFont(context, R.font.inter) ?: Typeface.SANS_SERIF
        private val interBold: Typeface = Typeface.create(interRegular, Typeface.BOLD)

        val currentPaint = TextPaint(Paint.ANTI_ALIAS_FLAG).apply {
            color = Color.WHITE
            textSize = CURRENT_TEXT_SIZE
            typeface = interBold
        }
        val translationPaint = TextPaint(Paint.ANTI_ALIAS_FLAG).apply {
            color = Color.rgb(210, 206, 255)
            textSize = TRANSLATION_TEXT_SIZE
            typeface = interRegular
        }
        val secondaryPaint = TextPaint(Paint.ANTI_ALIAS_FLAG).apply {
            color = Color.WHITE
            textSize = SECONDARY_TEXT_SIZE
            typeface = interRegular
        }
        val titlePaint = TextPaint(Paint.ANTI_ALIAS_FLAG).apply {
            color = Color.WHITE
            textSize = TITLE_TEXT_SIZE
            typeface = interBold
        }
        val artistPaint = TextPaint(Paint.ANTI_ALIAS_FLAG).apply {
            color = Color.WHITE
            textSize = ARTIST_TEXT_SIZE
            typeface = interRegular
        }
        val dotPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
            color = Color.WHITE
            style = Paint.Style.FILL
        }
    }

    private data class GapWindow(val startMs: Long, val endMs: Long, val prevIndex: Int, val nextIndex: Int)

    fun isFrameAnimating(spec: VideoRenderSpec, songTimeMs: Long): Boolean {
        val clipTimeMs = songTimeMs - spec.trimStartMs
        if (clipTimeMs in 0L..TITLE_DURATION_MS && (spec.title.isNotBlank() || spec.artist.isNotBlank())) {
            return true
        }
        if (findQualifyingGap(spec.lyrics, spec.trimStartMs, songTimeMs) != null) {
            return true
        }
        val activeIdx = findActiveIndex(spec.lyrics, songTimeMs)
        if (activeIdx >= 1) {
            val elapsed = songTimeMs - spec.lyrics[activeIdx].startMs
            if (elapsed in 0L..TRANSITION_MS.toLong()) return true
        }
        return false
    }

    fun findActiveIndex(lyrics: List<LyricLine>, songTimeMs: Long): Int {
        if (lyrics.isEmpty()) return -1
        return lyrics.indexOfLast { songTimeMs >= it.startMs }
    }

    fun drawFrame(
        canvas: Canvas,
        spec: VideoRenderSpec,
        songTimeMs: Long,
        paints: Paints
    ) {
        // Pure black 1080x1920 background
        canvas.drawColor(Color.BLACK)

        // Title and artist small for the first 3 seconds of the clip
        drawTitleAndArtist(canvas, spec, songTimeMs, paints)

        val lyrics = spec.lyrics
        if (lyrics.isEmpty()) return

        // Clip lyric content clear of the bottom 20% where Shorts buttons sit
        canvas.save()
        canvas.clipRect(0f, 0f, CANVAS_WIDTH.toFloat(), SAFE_BOTTOM_Y)

        val gap = findQualifyingGap(lyrics, spec.trimStartMs, songTimeMs)
        if (gap != null) {
            drawGapState(canvas, lyrics, gap, spec.displayMode, songTimeMs, paints)
            canvas.restore()
            return
        }

        val activeIndex = findActiveIndex(lyrics, songTimeMs)
        if (activeIndex < 0) {
            drawPreIntroLines(canvas, lyrics, spec.displayMode, paints)
            canvas.restore()
            return
        }

        // Smooth 350ms upward glide calculated purely from playback time
        val rawProgress = if (activeIndex >= 1) {
            val elapsed = (songTimeMs - lyrics[activeIndex].startMs).toFloat()
            (elapsed / TRANSITION_MS).coerceIn(0f, 1f)
        } else {
            1f
        }
        val eased = easeOutCubic(rawProgress)

        val prevPrev = lyrics.getOrNull(activeIndex - 2)
        val prev = lyrics.getOrNull(activeIndex - 1)
        val curr = lyrics[activeIndex]
        val next1 = lyrics.getOrNull(activeIndex + 1)
        val next2 = lyrics.getOrNull(activeIndex + 2)

        val currText = primaryText(curr, spec.displayMode)
        val currSub = subText(curr, spec.displayMode)
        val currLayout = buildLayout(currText, paints.currentPaint, lineSpacingExtra = 10f)
        val currSubLayout = currSub?.let { buildLayout(it, paints.translationPaint, lineSpacingExtra = 6f) }
        val currBlockHeight = currLayout.height + (currSubLayout?.let { it.height + GAP_SUB_PX } ?: 0f)

        val prevLayout = prev?.let { buildLayout(primaryText(it, spec.displayMode), paints.secondaryPaint, 6f) }
        val prevPrevLayout = prevPrev?.let { buildLayout(primaryText(it, spec.displayMode), paints.secondaryPaint, 6f) }
        val next1Layout = next1?.let { buildLayout(primaryText(it, spec.displayMode), paints.secondaryPaint, 6f) }
        val next2Layout = next2?.let { buildLayout(primaryText(it, spec.displayMode), paints.secondaryPaint, 6f) }

        val targetCurrTop = ANCHOR_Y - (currBlockHeight / 2f)
        val targetPrevTop = prevLayout?.let { targetCurrTop - GAP_PREV_PX - it.height } ?: (targetCurrTop - 100f)
        val targetPrevPrevTop = if (prevPrevLayout != null) {
            targetPrevTop - GAP_PREV_PX - prevPrevLayout.height
        } else 0f
        val targetNext1Top = targetCurrTop + currBlockHeight + GAP_NEXT1_PX
        val targetNext2Top = if (next1Layout != null) {
            targetNext1Top + next1Layout.height + GAP_NEXT2_PX
        } else {
            targetNext1Top
        }

        // Total upward glide travel matches the step from current down to next slot
        val stepDistance = if (prevLayout != null) {
            (targetCurrTop - targetPrevTop).coerceIn(72f, 220f)
        } else {
            0f
        }
        val glideOffsetY = (1f - eased) * stepDistance

        // Draw prevPrev fading out while gliding upward
        prevPrevLayout?.let { layout ->
            val y = targetPrevPrevTop + glideOffsetY
            val alpha = ALPHA_PREV * (1f - eased)
            drawTextLayout(canvas, layout, paints.secondaryPaint, y, alpha)
        }

        // Draw prev line faded above (dims from active down to prev during glide)
        prevLayout?.let { layout ->
            val y = targetPrevTop + glideOffsetY
            val alpha = lerp(ALPHA_CURRENT, ALPHA_PREV, eased)
            drawTextLayout(canvas, layout, paints.secondaryPaint, y, alpha)
        }

        // Draw current active line (bold 72px white, slightly above centre)
        run {
            val y = targetCurrTop + glideOffsetY
            val alpha = lerp(ALPHA_NEXT1, ALPHA_CURRENT, eased)
            val subtleScale = lerp(0.88f, 1.0f, eased)
            canvas.save()
            canvas.translate(SIDE_MARGIN, y)
            canvas.scale(subtleScale, subtleScale, 0f, currLayout.height / 2f)
            paints.currentPaint.alpha = alphaByte(alpha)
            currLayout.draw(canvas)
            if (currSubLayout != null) {
                canvas.translate(0f, currLayout.height + GAP_SUB_PX)
                paints.translationPaint.alpha = alphaByte(alpha * 0.90f)
                currSubLayout.draw(canvas)
            }
            canvas.restore()
        }

        // Draw next1 dimmer below
        next1Layout?.let { layout ->
            val y = targetNext1Top + glideOffsetY
            val alpha = lerp(ALPHA_NEXT2, ALPHA_NEXT1, eased) * bottomSafetyFade(y, layout.height)
            if (y < SAFE_BOTTOM_Y - 12f) {
                drawTextLayout(canvas, layout, paints.secondaryPaint, y, alpha)
            }
        }

        // Draw next2 even dimmer below
        next2Layout?.let { layout ->
            val y = targetNext2Top + glideOffsetY
            val alpha = lerp(0f, ALPHA_NEXT2, eased) * bottomSafetyFade(y, layout.height)
            if (y < SAFE_BOTTOM_Y - 12f) {
                drawTextLayout(canvas, layout, paints.secondaryPaint, y, alpha)
            }
        }

        canvas.restore()
    }

    private fun drawTitleAndArtist(
        canvas: Canvas,
        spec: VideoRenderSpec,
        songTimeMs: Long,
        paints: Paints
    ) {
        val clipTimeMs = songTimeMs - spec.trimStartMs
        if (clipTimeMs !in 0L until TITLE_DURATION_MS) return
        if (spec.title.isBlank() && spec.artist.isBlank()) return

        val fadeIn = (clipTimeMs / 250f).coerceIn(0.35f, 1f)
        val fadeOutStart = TITLE_DURATION_MS - TITLE_FADE_MS
        val fadeOut = if (clipTimeMs > fadeOutStart) {
            1f - ((clipTimeMs - fadeOutStart) / TITLE_FADE_MS).coerceIn(0f, 1f)
        } else 1f
        val env = min(fadeIn, fadeOut)
        if (env <= 0.01f) return

        var y = TITLE_TOP_Y
        if (spec.title.isNotBlank()) {
            val titleLayout = buildLayout(spec.title.trim(), paints.titlePaint, 4f)
            drawTextLayout(canvas, titleLayout, paints.titlePaint, y, 0.88f * env)
            y += titleLayout.height + 8f
        }
        if (spec.artist.isNotBlank()) {
            val artistLayout = buildLayout(spec.artist.trim(), paints.artistPaint, 4f)
            drawTextLayout(canvas, artistLayout, paints.artistPaint, y, 0.56f * env)
        }
    }

    private fun drawPreIntroLines(
        canvas: Canvas,
        lyrics: List<LyricLine>,
        mode: LyricDisplayMode,
        paints: Paints
    ) {
        val first = lyrics.getOrNull(0) ?: return
        val second = lyrics.getOrNull(1)
        val firstLayout = buildLayout(primaryText(first, mode), paints.secondaryPaint, 6f)
        val firstTop = ANCHOR_Y + 24f
        drawTextLayout(canvas, firstLayout, paints.secondaryPaint, firstTop, ALPHA_NEXT1)
        if (second != null) {
            val secondTop = firstTop + firstLayout.height + GAP_NEXT2_PX
            val secondLayout = buildLayout(primaryText(second, mode), paints.secondaryPaint, 6f)
            if (secondTop < SAFE_BOTTOM_Y - 12f) {
                val fade = bottomSafetyFade(secondTop, secondLayout.height)
                drawTextLayout(canvas, secondLayout, paints.secondaryPaint, secondTop, ALPHA_NEXT2 * fade)
            }
        }
    }

    private fun drawGapState(
        canvas: Canvas,
        lyrics: List<LyricLine>,
        gap: GapWindow,
        mode: LyricDisplayMode,
        songTimeMs: Long,
        paints: Paints
    ) {
        val elapsed = (songTimeMs - gap.startMs).coerceAtLeast(0L).toFloat()
        val remaining = (gap.endMs - songTimeMs).coerceAtLeast(0L).toFloat()
        val env = min(
            (elapsed / DOT_FADE_MS).coerceIn(0f, 1f),
            (remaining / DOT_FADE_MS).coerceIn(0f, 1f)
        )

        val prev = lyrics.getOrNull(gap.prevIndex)
        val next = lyrics.getOrNull(gap.nextIndex)

        // Three soft pulsing dots centered around ANCHOR_Y
        val dotsY = ANCHOR_Y
        for (d in 0..2) {
            val wave = 0.5f + 0.5f * sin((elapsed / 380.0) - d * 0.9).toFloat()
            val alpha = (0.24f + 0.56f * wave) * env
            paints.dotPaint.alpha = alphaByte(alpha)
            val cx = SIDE_MARGIN + DOT_RADIUS + d * DOT_SPACING
            canvas.drawCircle(cx, dotsY, DOT_RADIUS, paints.dotPaint)
        }

        if (prev != null) {
            val prevLayout = buildLayout(primaryText(prev, mode), paints.secondaryPaint, 6f)
            val prevTop = dotsY - 64f - prevLayout.height
            drawTextLayout(canvas, prevLayout, paints.secondaryPaint, prevTop, ALPHA_PREV)
        }
        if (next != null) {
            val nextLayout = buildLayout(primaryText(next, mode), paints.secondaryPaint, 6f)
            val nextTop = dotsY + 64f
            if (nextTop < SAFE_BOTTOM_Y - 12f) {
                val fade = bottomSafetyFade(nextTop, nextLayout.height)
                drawTextLayout(canvas, nextLayout, paints.secondaryPaint, nextTop, ALPHA_NEXT1 * fade)
            }
        }
    }

    private fun findQualifyingGap(
        lyrics: List<LyricLine>,
        trimStartMs: Long,
        songTimeMs: Long
    ): GapWindow? {
        if (lyrics.isEmpty()) return null

        val firstStart = lyrics.first().startMs
        val introStart = max(0L, min(trimStartMs, firstStart))
        if (songTimeMs in introStart until firstStart && (firstStart - introStart) > GAP_DOTS_THRESHOLD_MS) {
            return GapWindow(startMs = introStart, endMs = firstStart, prevIndex = -1, nextIndex = 0)
        }

        for (i in 0 until lyrics.lastIndex) {
            val gapStart = lyrics[i].endMs
            val gapEnd = lyrics[i + 1].startMs
            if (gapEnd - gapStart > GAP_DOTS_THRESHOLD_MS && songTimeMs in gapStart until gapEnd) {
                return GapWindow(startMs = gapStart, endMs = gapEnd, prevIndex = i, nextIndex = i + 1)
            }
        }
        return null
    }

    private fun primaryText(line: LyricLine, mode: LyricDisplayMode): String = when (mode) {
        LyricDisplayMode.ORIGINAL -> line.originalText
        LyricDisplayMode.ENGLISH -> line.englishText.ifBlank { line.originalText }
        LyricDisplayMode.BOTH -> line.originalText
    }

    private fun subText(line: LyricLine, mode: LyricDisplayMode): String? =
        if (mode == LyricDisplayMode.BOTH && line.englishText.isNotBlank()) line.englishText else null

    private fun buildLayout(text: String, paint: TextPaint, lineSpacingExtra: Float): StaticLayout {
        val safeText = text.ifEmpty { " " }
        return StaticLayout.Builder.obtain(safeText, 0, safeText.length, paint, MAX_TEXT_WIDTH)
            .setAlignment(Layout.Alignment.ALIGN_NORMAL)
            .setLineSpacing(lineSpacingExtra, 1.0f)
            .setIncludePad(false)
            .build()
    }

    private fun drawTextLayout(
        canvas: Canvas,
        layout: StaticLayout,
        paint: TextPaint,
        y: Float,
        alpha: Float
    ) {
        if (alpha <= 0.01f) return
        paint.alpha = alphaByte(alpha)
        canvas.save()
        canvas.translate(SIDE_MARGIN, y)
        layout.draw(canvas)
        canvas.restore()
    }

    private fun bottomSafetyFade(topY: Float, height: Int): Float {
        val bottomY = topY + height
        if (bottomY <= SAFE_BOTTOM_Y - 60f) return 1f
        return ((SAFE_BOTTOM_Y - topY) / max(60f, height.toFloat())).coerceIn(0f, 1f)
    }

    private fun easeOutCubic(t: Float): Float {
        val inv = 1f - t.coerceIn(0f, 1f)
        return 1f - (inv * inv * inv)
    }

    private fun lerp(a: Float, b: Float, t: Float): Float = a + (b - a) * t

    private fun alphaByte(alpha: Float): Int = (alpha.coerceIn(0f, 1f) * 255f).toInt()
}
