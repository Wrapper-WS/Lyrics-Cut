package com.example.media

import android.content.Context
import android.graphics.Canvas
import android.graphics.Color
import android.graphics.Paint
import android.graphics.Typeface
import android.os.Build
import android.text.Layout
import android.text.StaticLayout
import android.text.TextPaint
import com.example.data.LyricDisplayMode
import com.example.data.LyricLine
import com.example.data.VideoStyle
import java.util.concurrent.ConcurrentHashMap
import kotlin.math.max
import kotlin.math.min
import kotlin.math.roundToInt
import kotlin.math.sin

data class VideoRenderSpec(
    val title: String,
    val artist: String,
    val lyrics: List<LyricLine>,
    val displayMode: LyricDisplayMode,
    val trimStartMs: Long,
    val videoStyle: VideoStyle = VideoStyle.DEFAULT
)

/**
 * Loads the bundled upright variable video fonts directly from APK assets with explicit
 * weight/width/opsz axes and NO fallback to system typefaces.
 * Shared across Fix lyrics preview, Trim preview, Settings font samples, and MP4 export.
 */
object VideoFontLoader {
    private val cache = ConcurrentHashMap<Pair<VideoStyle, Int>, Typeface>()

    fun getTypeface(context: Context, style: VideoStyle, weight: Int): Typeface {
        val safeWeight = weight.coerceIn(100, 900)
        val key = style to safeWeight
        return cache.getOrPut(key) {
            val appAssets = context.applicationContext.assets
            val built = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) {
                val builder = Typeface.Builder(appAssets, style.assetPath)
                    .setFontVariationSettings(style.fontVariationSettings(safeWeight))
                if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.P) {
                    builder.setWeight(safeWeight).setItalic(false)
                }
                builder.build()
            } else {
                Typeface.createFromAsset(appAssets, style.assetPath)
            }
            checkNotNull(built) {
                "Failed to load bundled video font ${style.displayName} (${style.assetPath}) at weight $safeWeight."
            }
        }
    }
}

/**
 * Single shared renderer used by BOTH live Compose previews and the MP4 exporter.
 * Draws in a virtual 1080x1920 pure-black canvas using the chosen upright variable font.
 * Every position, opacity, dot pulse, and title fade is computed purely from songTimeMs.
 */
object LyricVideoRenderer {
    const val CANVAS_WIDTH = 1080
    const val CANVAS_HEIGHT = 1920

    // Safe zones: left margin 90px, right edge of text 890px (width 800px), nothing below y=1520
    private const val LEFT_MARGIN = 90f
    private const val RIGHT_EDGE_X = 890f
    private const val MAX_TEXT_WIDTH = (RIGHT_EDGE_X - LEFT_MARGIN).toInt() // 800px

    // Title & artist block: top left starting at y=240, shown for the whole video
    private const val TITLE_TOP_Y = 240f
    private const val TITLE_ARTIST_GAP_PX = 8f

    // Lyrics area: y=390 to y=1520, nothing drawn below y=1520; current line starts around y=720
    private const val LYRICS_TOP_Y = 390f
    private const val LYRICS_BOTTOM_Y = 1520f
    const val ANCHOR_Y = 720f

    // Soft fade band at the top and bottom edges of the lyrics area (lines are never cut in half)
    private const val EDGE_FADE_ZONE_PX = 96f

    // Exact requested font sizes
    private const val CURRENT_TEXT_SIZE = 76f
    private const val SECONDARY_TEXT_SIZE = 54f
    private const val TRANSLATION_TEXT_SIZE = 42f
    private const val TITLE_TEXT_SIZE = 40f
    private const val ARTIST_TEXT_SIZE = 32f

    private const val MIN_CURRENT_TEXT_SIZE = 36f
    private const val MIN_SECONDARY_TEXT_SIZE = 30f
    private const val MAX_WRAPPED_ROWS = 3

    const val WEIGHT_CURRENT = 800
    const val WEIGHT_OTHER = 700
    const val LETTER_SPACING_CURRENT = -0.02f

    // Vertical spacing between measured wrapped lyric blocks
    private const val GAP_ABOVE_CURRENT = 36f
    private const val GAP_PAST_PX = 28f
    private const val GAP_BELOW_CURRENT = 38f
    private const val GAP_COMING_PX = 30f
    private const val GAP_SUB_PX = 12f

    const val TRANSITION_MS = 350f
    const val GAP_DOTS_THRESHOLD_MS = 4_000L

    private const val DOT_RADIUS = 10f
    private const val DOT_SPACING = 40f
    private const val DOT_FADE_MS = 350f

    // Exact requested opacities
    private const val ALPHA_CURRENT = 1.0f
    private const val ALPHA_PAST_1 = 0.30f
    private const val ALPHA_PAST_2 = 0.18f
    private const val ALPHA_COMING_1 = 0.55f
    private const val ALPHA_COMING_2 = 0.47f
    private const val ALPHA_COMING_3 = 0.39f
    private const val ALPHA_COMING_4 = 0.32f
    private const val ALPHA_COMING_5 = 0.26f
    private const val ALPHA_TITLE = 1.0f
    private const val ALPHA_ARTIST = 0.60f

    class Paints(context: Context, val videoStyle: VideoStyle = VideoStyle.DEFAULT) {
        private val boldTypeface: Typeface =
            VideoFontLoader.getTypeface(context, videoStyle, WEIGHT_CURRENT)
        private val otherTypeface: Typeface =
            VideoFontLoader.getTypeface(context, videoStyle, WEIGHT_OTHER)

        val currentPaint = TextPaint(Paint.ANTI_ALIAS_FLAG).apply {
            color = Color.WHITE
            textSize = CURRENT_TEXT_SIZE
            typeface = boldTypeface
            letterSpacing = LETTER_SPACING_CURRENT
            isFakeBoldText = false
            textSkewX = 0f
        }
        val translationPaint = TextPaint(Paint.ANTI_ALIAS_FLAG).apply {
            color = Color.rgb(210, 206, 255)
            textSize = TRANSLATION_TEXT_SIZE
            typeface = otherTypeface
            letterSpacing = 0f
            isFakeBoldText = false
            textSkewX = 0f
        }
        val secondaryPaint = TextPaint(Paint.ANTI_ALIAS_FLAG).apply {
            color = Color.WHITE
            textSize = SECONDARY_TEXT_SIZE
            typeface = otherTypeface
            letterSpacing = 0f
            isFakeBoldText = false
            textSkewX = 0f
        }
        val titlePaint = TextPaint(Paint.ANTI_ALIAS_FLAG).apply {
            color = Color.WHITE
            textSize = TITLE_TEXT_SIZE
            typeface = boldTypeface
            letterSpacing = 0f
            isFakeBoldText = false
            textSkewX = 0f
        }
        val artistPaint = TextPaint(Paint.ANTI_ALIAS_FLAG).apply {
            color = Color.WHITE
            textSize = ARTIST_TEXT_SIZE
            typeface = otherTypeface
            letterSpacing = 0f
            isFakeBoldText = false
            textSkewX = 0f
        }
        val dotPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
            color = Color.WHITE
            style = Paint.Style.FILL
        }
    }

    private data class GapWindow(val startMs: Long, val endMs: Long, val prevIndex: Int, val nextIndex: Int)
    private data class FittedLayout(val layout: StaticLayout, val paint: TextPaint)

    fun isFrameAnimating(spec: VideoRenderSpec, songTimeMs: Long): Boolean {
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
        // Pure black 1080x1920 background; nothing is ever drawn below y=1520
        canvas.drawColor(Color.BLACK)

        // Title and artist at top left starting at y=240, shown for the whole video
        drawTitleAndArtist(canvas, spec, paints)

        val lyrics = spec.lyrics
        if (lyrics.isEmpty()) return

        // Clip lyrics strictly to y=390..1520 and x=0..RIGHT_EDGE_X
        canvas.save()
        canvas.clipRect(0f, LYRICS_TOP_Y, RIGHT_EDGE_X, LYRICS_BOTTOM_Y)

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

        val curr = lyrics[activeIndex]
        val currFitted = buildFittedLayout(
            text = primaryText(curr, spec.displayMode),
            basePaint = paints.currentPaint,
            lineSpacingExtra = 10f,
            minTextSize = MIN_CURRENT_TEXT_SIZE
        )
        val currSubFitted = subText(curr, spec.displayMode)?.let {
            buildFittedLayout(
                text = it,
                basePaint = paints.translationPaint,
                lineSpacingExtra = 6f,
                minTextSize = MIN_SECONDARY_TEXT_SIZE
            )
        }
        val currBlockHeight = currFitted.layout.height +
            (currSubFitted?.let { it.layout.height + GAP_SUB_PX } ?: 0f)

        // Up to 2 past lines (+ 1 extra fading out during glide)
        val prev1 = lyrics.getOrNull(activeIndex - 1)?.let {
            buildFittedLayout(primaryText(it, spec.displayMode), paints.secondaryPaint, 6f, MIN_SECONDARY_TEXT_SIZE)
        }
        val prev2 = lyrics.getOrNull(activeIndex - 2)?.let {
            buildFittedLayout(primaryText(it, spec.displayMode), paints.secondaryPaint, 6f, MIN_SECONDARY_TEXT_SIZE)
        }
        val prev3 = if (eased < 0.999f) {
            lyrics.getOrNull(activeIndex - 3)?.let {
                buildFittedLayout(primaryText(it, spec.displayMode), paints.secondaryPaint, 6f, MIN_SECONDARY_TEXT_SIZE)
            }
        } else null

        // Up to 5 coming lines below
        val next1 = lyrics.getOrNull(activeIndex + 1)?.let {
            buildFittedLayout(primaryText(it, spec.displayMode), paints.secondaryPaint, 6f, MIN_SECONDARY_TEXT_SIZE)
        }
        val next2 = lyrics.getOrNull(activeIndex + 2)?.let {
            buildFittedLayout(primaryText(it, spec.displayMode), paints.secondaryPaint, 6f, MIN_SECONDARY_TEXT_SIZE)
        }
        val next3 = lyrics.getOrNull(activeIndex + 3)?.let {
            buildFittedLayout(primaryText(it, spec.displayMode), paints.secondaryPaint, 6f, MIN_SECONDARY_TEXT_SIZE)
        }
        val next4 = lyrics.getOrNull(activeIndex + 4)?.let {
            buildFittedLayout(primaryText(it, spec.displayMode), paints.secondaryPaint, 6f, MIN_SECONDARY_TEXT_SIZE)
        }
        val next5 = lyrics.getOrNull(activeIndex + 5)?.let {
            buildFittedLayout(primaryText(it, spec.displayMode), paints.secondaryPaint, 6f, MIN_SECONDARY_TEXT_SIZE)
        }

        // Measure vertical positions sequentially from wrapped heights so lines never overlap
        val targetCurrTop = ANCHOR_Y
        val targetPrev1Top = prev1?.let { targetCurrTop - GAP_ABOVE_CURRENT - it.layout.height }
        val targetPrev2Top = if (prev2 != null && targetPrev1Top != null) {
            targetPrev1Top - GAP_PAST_PX - prev2.layout.height
        } else null
        val targetPrev3Top = if (prev3 != null && targetPrev2Top != null) {
            targetPrev2Top - GAP_PAST_PX - prev3.layout.height
        } else null

        val targetNext1Top = targetCurrTop + currBlockHeight + GAP_BELOW_CURRENT
        val targetNext2Top = next1?.let { targetNext1Top + it.layout.height + GAP_COMING_PX }
        val targetNext3Top = if (next2 != null && targetNext2Top != null) {
            targetNext2Top + next2.layout.height + GAP_COMING_PX
        } else null
        val targetNext4Top = if (next3 != null && targetNext3Top != null) {
            targetNext3Top + next3.layout.height + GAP_COMING_PX
        } else null
        val targetNext5Top = if (next4 != null && targetNext4Top != null) {
            targetNext4Top + next4.layout.height + GAP_COMING_PX
        } else null

        val stepDistance = if (prev1 != null && targetPrev1Top != null) {
            (targetCurrTop - targetPrev1Top).coerceIn(76f, 240f)
        } else {
            0f
        }
        val glideOffsetY = (1f - eased) * stepDistance

        // Draw past lines above (30%, 18%) + exiting prev3 fading smoothly to 0%
        if (prev3 != null && targetPrev3Top != null) {
            val y = targetPrev3Top + glideOffsetY
            val alpha = lerp(ALPHA_PAST_2, 0f, eased) * softEdgeFade(y, prev3.layout.height)
            drawWholeLyricLine(canvas, prev3, y, alpha)
        }
        if (prev2 != null && targetPrev2Top != null) {
            val y = targetPrev2Top + glideOffsetY
            val alpha = lerp(ALPHA_PAST_1, ALPHA_PAST_2, eased) * softEdgeFade(y, prev2.layout.height)
            drawWholeLyricLine(canvas, prev2, y, alpha)
        }
        if (prev1 != null && targetPrev1Top != null) {
            val y = targetPrev1Top + glideOffsetY
            val alpha = lerp(ALPHA_CURRENT, ALPHA_PAST_1, eased) * softEdgeFade(y, prev1.layout.height)
            drawWholeLyricLine(canvas, prev1, y, alpha)
        }

        // Draw current active line (white, 76px, weight 800, -0.02em) gliding upward into y=720
        run {
            val y = targetCurrTop + glideOffsetY
            val alpha = lerp(ALPHA_COMING_1, ALPHA_CURRENT, eased)
            val subtleScale = lerp(0.92f, 1.0f, eased)
            val scaledBottom = y + currBlockHeight * subtleScale
            if (scaledBottom <= LYRICS_BOTTOM_Y && y >= LYRICS_TOP_Y) {
                canvas.save()
                canvas.translate(LEFT_MARGIN, y)
                canvas.scale(subtleScale, subtleScale, 0f, 0f)
                currFitted.paint.alpha = alphaByte(alpha)
                currFitted.layout.draw(canvas)
                if (currSubFitted != null) {
                    canvas.translate(0f, currFitted.layout.height + GAP_SUB_PX)
                    currSubFitted.paint.alpha = alphaByte(alpha * 0.90f)
                    currSubFitted.layout.draw(canvas)
                }
                canvas.restore()
            } else {
                // Keep current line fully visible inside bounds even if extremely tall
                val safeY = min(y, (LYRICS_BOTTOM_Y - currBlockHeight).coerceAtLeast(LYRICS_TOP_Y))
                canvas.save()
                canvas.translate(LEFT_MARGIN, safeY)
                currFitted.paint.alpha = alphaByte(alpha)
                currFitted.layout.draw(canvas)
                if (currSubFitted != null && safeY + currFitted.layout.height + GAP_SUB_PX + currSubFitted.layout.height <= LYRICS_BOTTOM_Y) {
                    canvas.translate(0f, currFitted.layout.height + GAP_SUB_PX)
                    currSubFitted.paint.alpha = alphaByte(alpha * 0.90f)
                    currSubFitted.layout.draw(canvas)
                }
                canvas.restore()
            }
        }

        // Draw up to 5 coming lines below (55%, 47%, 39%, 32%, 26%); only draw if all rows fit
        if (next1 != null) {
            val y = targetNext1Top + glideOffsetY
            val alpha = lerp(ALPHA_COMING_2, ALPHA_COMING_1, eased) * softEdgeFade(y, next1.layout.height)
            drawWholeLyricLine(canvas, next1, y, alpha)
        }
        if (next2 != null && targetNext2Top != null) {
            val y = targetNext2Top + glideOffsetY
            val alpha = lerp(ALPHA_COMING_3, ALPHA_COMING_2, eased) * softEdgeFade(y, next2.layout.height)
            drawWholeLyricLine(canvas, next2, y, alpha)
        }
        if (next3 != null && targetNext3Top != null) {
            val y = targetNext3Top + glideOffsetY
            val alpha = lerp(ALPHA_COMING_4, ALPHA_COMING_3, eased) * softEdgeFade(y, next3.layout.height)
            drawWholeLyricLine(canvas, next3, y, alpha)
        }
        if (next4 != null && targetNext4Top != null) {
            val y = targetNext4Top + glideOffsetY
            val alpha = lerp(ALPHA_COMING_5, ALPHA_COMING_4, eased) * softEdgeFade(y, next4.layout.height)
            drawWholeLyricLine(canvas, next4, y, alpha)
        }
        if (next5 != null && targetNext5Top != null) {
            val y = targetNext5Top + glideOffsetY
            val alpha = lerp(0f, ALPHA_COMING_5, eased) * softEdgeFade(y, next5.layout.height)
            drawWholeLyricLine(canvas, next5, y, alpha)
        }

        canvas.restore()
    }

    private fun drawTitleAndArtist(
        canvas: Canvas,
        spec: VideoRenderSpec,
        paints: Paints
    ) {
        if (spec.title.isBlank() && spec.artist.isBlank()) return

        canvas.save()
        canvas.clipRect(0f, TITLE_TOP_Y - 12f, RIGHT_EDGE_X, LYRICS_TOP_Y - 8f)

        var y = TITLE_TOP_Y
        if (spec.title.isNotBlank()) {
            val titleLayout = buildSingleLineLayout(spec.title.trim(), paints.titlePaint)
            drawUnclippedText(canvas, titleLayout, paints.titlePaint, y, ALPHA_TITLE)
            y += titleLayout.height + TITLE_ARTIST_GAP_PX
        }
        if (spec.artist.isNotBlank()) {
            val artistLayout = buildSingleLineLayout(spec.artist.trim(), paints.artistPaint)
            if (y + artistLayout.height <= LYRICS_TOP_Y - 8f) {
                drawUnclippedText(canvas, artistLayout, paints.artistPaint, y, ALPHA_ARTIST)
            }
        }

        canvas.restore()
    }

    private fun drawPreIntroLines(
        canvas: Canvas,
        lyrics: List<LyricLine>,
        mode: LyricDisplayMode,
        paints: Paints
    ) {
        val comingAlphas = floatArrayOf(
            ALPHA_COMING_1,
            ALPHA_COMING_2,
            ALPHA_COMING_3,
            ALPHA_COMING_4,
            ALPHA_COMING_5
        )
        var y = ANCHOR_Y
        for (i in 0 until min(5, lyrics.size)) {
            val fitted = buildFittedLayout(
                text = primaryText(lyrics[i], mode),
                basePaint = paints.secondaryPaint,
                lineSpacingExtra = 6f,
                minTextSize = MIN_SECONDARY_TEXT_SIZE
            )
            if (y + fitted.layout.height > LYRICS_BOTTOM_Y) break
            val alpha = comingAlphas[i] * softEdgeFade(y, fitted.layout.height)
            drawWholeLyricLine(canvas, fitted, y, alpha)
            y += fitted.layout.height + GAP_COMING_PX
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

        // Three soft pulsing dots left-aligned at ANCHOR_Y
        val dotsY = ANCHOR_Y + 34f
        for (d in 0..2) {
            val wave = 0.5f + 0.5f * sin((elapsed / 380.0) - d * 0.9).toFloat()
            val alpha = (0.24f + 0.56f * wave) * env
            paints.dotPaint.alpha = alphaByte(alpha)
            val cx = LEFT_MARGIN + DOT_RADIUS + d * DOT_SPACING
            canvas.drawCircle(cx, dotsY, DOT_RADIUS, paints.dotPaint)
        }

        // Up to 2 past lines above the dots; only draw if all rows fit completely inside LYRICS_TOP_Y
        var pastBottomY = dotsY - 56f
        val pastAlphas = floatArrayOf(ALPHA_PAST_1, ALPHA_PAST_2)
        for (offset in 0..1) {
            val line = lyrics.getOrNull(gap.prevIndex - offset) ?: break
            val fitted = buildFittedLayout(
                text = primaryText(line, mode),
                basePaint = paints.secondaryPaint,
                lineSpacingExtra = 6f,
                minTextSize = MIN_SECONDARY_TEXT_SIZE
            )
            val topY = pastBottomY - fitted.layout.height
            if (topY < LYRICS_TOP_Y) break
            val alpha = pastAlphas[offset] * softEdgeFade(topY, fitted.layout.height)
            drawWholeLyricLine(canvas, fitted, topY, alpha)
            pastBottomY = topY - GAP_PAST_PX
        }

        // Up to 5 coming lines below the dots; only draw if all rows fit completely inside LYRICS_BOTTOM_Y
        var nextTopY = dotsY + 60f
        val comingAlphas = floatArrayOf(
            ALPHA_COMING_1,
            ALPHA_COMING_2,
            ALPHA_COMING_3,
            ALPHA_COMING_4,
            ALPHA_COMING_5
        )
        for (offset in 0..4) {
            val line = lyrics.getOrNull(gap.nextIndex + offset) ?: break
            val fitted = buildFittedLayout(
                text = primaryText(line, mode),
                basePaint = paints.secondaryPaint,
                lineSpacingExtra = 6f,
                minTextSize = MIN_SECONDARY_TEXT_SIZE
            )
            if (nextTopY + fitted.layout.height > LYRICS_BOTTOM_Y) break
            val alpha = comingAlphas[offset] * softEdgeFade(nextTopY, fitted.layout.height)
            drawWholeLyricLine(canvas, fitted, nextTopY, alpha)
            nextTopY += fitted.layout.height + GAP_COMING_PX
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

    /**
     * Wraps text inside MAX_TEXT_WIDTH (800px, x=90..890). If a very long line needs more than 3 rows,
     * shrinks only that line until it fits within 3 rows (or hits minTextSize).
     */
    private fun buildFittedLayout(
        text: String,
        basePaint: TextPaint,
        lineSpacingExtra: Float,
        minTextSize: Float
    ): FittedLayout {
        val safeText = text.ifEmpty { " " }
        var layout = buildStaticLayout(safeText, basePaint, lineSpacingExtra)
        if (layout.lineCount <= MAX_WRAPPED_ROWS) {
            return FittedLayout(layout, basePaint)
        }

        val shrunkPaint = TextPaint(basePaint)
        var size = basePaint.textSize
        while (layout.lineCount > MAX_WRAPPED_ROWS && size > minTextSize) {
            size = (size - 4f).coerceAtLeast(minTextSize)
            shrunkPaint.textSize = size
            val scaledSpacing = lineSpacingExtra * (size / basePaint.textSize)
            layout = buildStaticLayout(safeText, shrunkPaint, scaledSpacing)
        }
        return FittedLayout(layout, shrunkPaint)
    }

    private fun buildStaticLayout(
        text: String,
        paint: TextPaint,
        lineSpacingExtra: Float
    ): StaticLayout = StaticLayout.Builder.obtain(text, 0, text.length, paint, MAX_TEXT_WIDTH)
        .setAlignment(Layout.Alignment.ALIGN_NORMAL)
        .setLineSpacing(lineSpacingExtra, 1.0f)
        .setIncludePad(false)
        .build()

    private fun buildSingleLineLayout(text: String, paint: TextPaint): StaticLayout {
        val safeText = text.ifEmpty { " " }
        return StaticLayout.Builder.obtain(safeText, 0, safeText.length, paint, MAX_TEXT_WIDTH)
            .setAlignment(Layout.Alignment.ALIGN_NORMAL)
            .setMaxLines(1)
            .setEllipsize(android.text.TextUtils.TruncateAt.END)
            .setIncludePad(false)
            .build()
    }

    /**
     * Draws a lyric line ONLY if every single wrapped row fits completely within
     * [LYRICS_TOP_Y, LYRICS_BOTTOM_Y], preventing lines from ever being cut in half.
     */
    private fun drawWholeLyricLine(canvas: Canvas, fitted: FittedLayout, y: Float, alpha: Float) {
        if (alpha <= 0.01f) return
        if (y < LYRICS_TOP_Y || y + fitted.layout.height > LYRICS_BOTTOM_Y) return
        drawUnclippedText(canvas, fitted.layout, fitted.paint, y, alpha)
    }

    private fun drawUnclippedText(
        canvas: Canvas,
        layout: StaticLayout,
        paint: TextPaint,
        y: Float,
        alpha: Float
    ) {
        if (alpha <= 0.01f) return
        paint.alpha = alphaByte(alpha)
        canvas.save()
        canvas.translate(LEFT_MARGIN, y)
        layout.draw(canvas)
        canvas.restore()
    }

    /**
     * Returns 0 if any row crosses the top or bottom lyrics boundary, and softly fades lines
     * in and out over EDGE_FADE_ZONE_PX inside [LYRICS_TOP_Y, LYRICS_BOTTOM_Y].
     */
    private fun softEdgeFade(topY: Float, height: Int): Float {
        val bottomY = topY + height
        if (topY < LYRICS_TOP_Y || bottomY > LYRICS_BOTTOM_Y) return 0f
        val topFade = ((topY - LYRICS_TOP_Y) / EDGE_FADE_ZONE_PX).coerceIn(0f, 1f)
        val bottomFade = ((LYRICS_BOTTOM_Y - bottomY) / EDGE_FADE_ZONE_PX).coerceIn(0f, 1f)
        return min(topFade, bottomFade)
    }

    private fun easeOutCubic(t: Float): Float {
        val inv = 1f - t.coerceIn(0f, 1f)
        return 1f - (inv * inv * inv)
    }

    private fun lerp(a: Float, b: Float, t: Float): Float = a + (b - a) * t

    private fun alphaByte(alpha: Float): Int = (alpha.coerceIn(0f, 1f) * 255f).roundToInt()
}
