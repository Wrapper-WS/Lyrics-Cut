package com.example.media

import android.content.ContentValues
import android.content.Context
import android.graphics.Bitmap
import android.graphics.Canvas
import android.graphics.Color
import android.net.Uri
import android.os.Build
import android.os.Environment
import android.provider.MediaStore
import android.util.Log
import androidx.annotation.OptIn
import androidx.core.content.FileProvider
import androidx.media3.common.MediaItem
import androidx.media3.common.MimeTypes
import androidx.media3.common.util.UnstableApi
import androidx.media3.effect.BitmapOverlay
import androidx.media3.effect.OverlayEffect
import androidx.media3.effect.Presentation
import androidx.media3.transformer.Composition
import androidx.media3.transformer.DefaultEncoderFactory
import androidx.media3.transformer.EditedMediaItem
import androidx.media3.transformer.EditedMediaItemSequence
import androidx.media3.transformer.Effects
import androidx.media3.transformer.ExportException
import androidx.media3.transformer.ExportResult
import androidx.media3.transformer.ProgressHolder
import androidx.media3.transformer.Transformer
import androidx.media3.transformer.VideoEncoderSettings
import com.example.data.LyricDisplayMode
import com.example.data.VideoProject
import java.io.File
import java.io.FileInputStream
import java.io.FileOutputStream
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale
import kotlin.math.max
import kotlin.math.min

data class ExportedVideoResult(
    val shareUri: Uri,
    val galleryUri: Uri?,
    val filePath: String,
    val displayName: String
)

data class Media3ExportSession(
    val transformer: Transformer,
    val outputFile: File,
    private val progressHolder: ProgressHolder = ProgressHolder()
) {
    @OptIn(UnstableApi::class)
    fun readProgress(): Float? {
        val state = transformer.getProgress(progressHolder)
        return when (state) {
            Transformer.PROGRESS_STATE_AVAILABLE -> (progressHolder.progress / 100f).coerceIn(0f, 1f)
            else -> null
        }
    }

    @OptIn(UnstableApi::class)
    fun cancel() {
        runCatching { transformer.cancel() }
        runCatching { if (outputFile.exists()) outputFile.delete() }
    }
}

object VideoExporter {
    private const val TAG = "VideoExporter"
    const val VIDEO_WIDTH = LyricVideoRenderer.CANVAS_WIDTH
    const val VIDEO_HEIGHT = LyricVideoRenderer.CANVAS_HEIGHT
    const val FPS = 30
    private const val VIDEO_BITRATE = 4_000_000
    private const val MAX_CLIP_MS = 59_000L

    /**
     * Starts a Jetpack Media3 Transformer export on the caller's main thread.
     * Renders every video frame with [LyricVideoRenderer] — the exact same renderer used by preview.
     * Output: 1080x1920, 30fps, H.264 video + AAC audio trimmed exactly to [project.trimStartMs, project.trimEndMs].
     */
    @OptIn(UnstableApi::class)
    fun startMedia3Export(
        context: Context,
        project: VideoProject,
        displayMode: LyricDisplayMode,
        onCompleted: (File, String) -> Unit,
        onError: (String) -> Unit
    ): Media3ExportSession {
        val exportDir = File(context.filesDir, "exports").apply { mkdirs() }
        val tempDir = File(context.cacheDir, "exports").apply { mkdirs() }
        val baseTitle = project.title
            .replace(Regex("[^a-zA-Z0-9_-]"), "_")
            .trim('_')
            .ifBlank { "LyricCut" }
        val stamp = SimpleDateFormat("yyyyMMdd_HHmmss", Locale.US).format(Date())
        val displayName = "${baseTitle}_$stamp.mp4"
        val outFile = File(exportDir, displayName)
        if (outFile.exists()) outFile.delete()

        val maxDur = project.durationMs.coerceAtLeast(1_000L)
        val startMs = project.trimStartMs.coerceIn(0L, (maxDur - 1_000L).coerceAtLeast(0L))
        val endMs = project.trimEndMs.coerceIn(
            min(maxDur, startMs + 1_000L),
            min(maxDur, startMs + MAX_CLIP_MS)
        )
        val clipDurationMs = (endMs - startMs).coerceAtLeast(1_000L)

        val blankCanvasFile = ensureBlankCanvasPng(tempDir)

        val spec = VideoRenderSpec(
            title = project.title,
            artist = project.artist,
            lyrics = project.lyrics,
            displayMode = displayMode,
            trimStartMs = startMs,
            videoStyle = project.videoStyle
        )

        val lyricOverlay = LyricBitmapOverlay(context.applicationContext, spec)
        val videoEffects = listOf(
            Presentation.createForWidthAndHeight(
                VIDEO_WIDTH,
                VIDEO_HEIGHT,
                Presentation.LAYOUT_SCALE_TO_FIT
            ),
            OverlayEffect(listOf(lyricOverlay))
        )

        val imageMediaItem = MediaItem.Builder()
            .setUri(Uri.fromFile(blankCanvasFile))
            .setImageDurationMs(clipDurationMs)
            .build()

        val editedVideoItem = EditedMediaItem.Builder(imageMediaItem)
            .setFrameRate(FPS)
            .setEffects(Effects(emptyList(), videoEffects))
            .build()

        val videoSequence = EditedMediaItemSequence.withVideoFrom(listOf(editedVideoItem))

        val audioFile = File(project.localAudioPath)
        val sequences = mutableListOf(videoSequence)
        if (audioFile.exists() && audioFile.length() > 0L) {
            val audioMediaItem = MediaItem.Builder()
                .setUri(Uri.fromFile(audioFile))
                .setClippingConfiguration(
                    MediaItem.ClippingConfiguration.Builder()
                        .setStartPositionMs(startMs)
                        .setEndPositionMs(endMs)
                        .build()
                )
                .build()
            val editedAudioItem = EditedMediaItem.Builder(audioMediaItem)
                .setRemoveVideo(true)
                .build()
            val audioSequence = EditedMediaItemSequence.withAudioFrom(listOf(editedAudioItem))
            sequences.add(audioSequence)
        }

        val composition = Composition.Builder(sequences).build()

        val encoderFactory = DefaultEncoderFactory.Builder(context.applicationContext)
            .setRequestedVideoEncoderSettings(
                VideoEncoderSettings.Builder()
                    .setBitrate(VIDEO_BITRATE)
                    .build()
            )
            .build()

        val listener = object : Transformer.Listener {
            override fun onCompleted(composition: Composition, exportResult: ExportResult) {
                onCompleted(outFile, displayName)
            }

            override fun onError(
                composition: Composition,
                exportResult: ExportResult,
                exportException: ExportException
            ) {
                Log.e(TAG, "Media3 export failed: ${exportException.errorCodeName}", exportException)
                runCatching { if (outFile.exists()) outFile.delete() }
                onError(friendlyExportError(exportException))
            }
        }

        val transformer = Transformer.Builder(context.applicationContext)
            .setVideoMimeType(MimeTypes.VIDEO_H264)
            .setAudioMimeType(MimeTypes.AUDIO_AAC)
            .setEncoderFactory(encoderFactory)
            .addListener(listener)
            .build()

        transformer.start(composition, outFile.absolutePath)
        return Media3ExportSession(transformer = transformer, outputFile = outFile)
    }

    /**
     * Copies the finished MP4 into the phone's Movies/LyricCut folder via MediaStore (API 29+)
     * or app-external Movies/LyricCut (API 24-28) without requiring broad storage permissions.
     */
    fun saveFinishedVideo(
        context: Context,
        sourceFile: File,
        displayName: String
    ): Result<ExportedVideoResult> = runCatching {
        check(sourceFile.exists() && sourceFile.length() > 0L) {
            "The exported video file was empty."
        }

        val shareUri = FileProvider.getUriForFile(
            context,
            "${context.packageName}.fileprovider",
            sourceFile
        )

        val galleryUri = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q) {
            saveToMediaStoreMovies(context, sourceFile, displayName)
        } else {
            val moviesDir = File(context.getExternalFilesDir(Environment.DIRECTORY_MOVIES), "LyricCut")
                .apply { mkdirs() }
            val dest = File(moviesDir, displayName)
            FileInputStream(sourceFile).use { input ->
                FileOutputStream(dest).use { output ->
                    input.copyTo(output)
                }
            }
            null
        }

        ExportedVideoResult(
            shareUri = shareUri,
            galleryUri = galleryUri,
            filePath = sourceFile.absolutePath,
            displayName = displayName
        )
    }

    /**
     * Resolves a shareable content URI for a finished video, preferring a FileProvider URI
     * backed by the persistent MP4 copy in filesDir/exports (or cacheDir/exports for older exports).
     */
    fun resolveShareUri(context: Context, project: VideoProject): Uri? {
        val candidatePath = project.exportedVideoPath
        if (!candidatePath.isNullOrBlank()) {
            val file = runCatching { File(candidatePath).canonicalFile }.getOrNull()
            if (file != null && file.exists() && file.length() > 0L && isInsideExportDirs(context, file)) {
                val fpUri = runCatching {
                    FileProvider.getUriForFile(context, "${context.packageName}.fileprovider", file)
                }.getOrNull()
                if (fpUri != null) return fpUri
            }
        }
        val savedUriStr = project.exportedVideoUri
        if (!savedUriStr.isNullOrBlank()) {
            val parsed = runCatching { Uri.parse(savedUriStr) }.getOrNull()
            if (parsed != null && parsed.scheme == "content") {
                return parsed
            }
        }
        return null
    }

    private fun isInsideExportDirs(context: Context, canonicalFile: File): Boolean {
        val filesExport = runCatching { File(context.filesDir, "exports").canonicalFile }.getOrNull()
        val cacheExport = runCatching { File(context.cacheDir, "exports").canonicalFile }.getOrNull()
        return (filesExport != null && canonicalFile.path.startsWith(filesExport.path + File.separator)) ||
            (cacheExport != null && canonicalFile.path.startsWith(cacheExport.path + File.separator))
    }

    private fun saveToMediaStoreMovies(
        context: Context,
        sourceFile: File,
        displayName: String
    ): Uri {
        val resolver = context.contentResolver
        val values = ContentValues().apply {
            put(MediaStore.Video.Media.DISPLAY_NAME, displayName)
            put(MediaStore.Video.Media.MIME_TYPE, "video/mp4")
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q) {
                put(MediaStore.Video.Media.RELATIVE_PATH, "${Environment.DIRECTORY_MOVIES}/LyricCut")
                put(MediaStore.Video.Media.IS_PENDING, 1)
            }
        }
        val uri = resolver.insert(MediaStore.Video.Media.EXTERNAL_CONTENT_URI, values)
            ?: error("Could not save the video to Movies/LyricCut.")
        try {
            val outStream = resolver.openOutputStream(uri)
                ?: error("Could not open Movies/LyricCut for writing.")
            outStream.use { out ->
                FileInputStream(sourceFile).use { input ->
                    input.copyTo(out)
                }
            }
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q) {
                val doneValues = ContentValues().apply {
                    put(MediaStore.Video.Media.IS_PENDING, 0)
                }
                resolver.update(uri, doneValues, null, null)
            }
            return uri
        } catch (e: Exception) {
            runCatching { resolver.delete(uri, null, null) }
            throw e
        }
    }

    private fun ensureBlankCanvasPng(exportDir: File): File {
        val blank = File(exportDir, "blank_${VIDEO_WIDTH}x${VIDEO_HEIGHT}.png")
        if (blank.exists() && blank.length() > 0L) return blank
        val bmp = Bitmap.createBitmap(VIDEO_WIDTH, VIDEO_HEIGHT, Bitmap.Config.ARGB_8888)
        bmp.eraseColor(Color.BLACK)
        FileOutputStream(blank).use { out ->
            bmp.compress(Bitmap.CompressFormat.PNG, 100, out)
        }
        bmp.recycle()
        return blank
    }

    @OptIn(UnstableApi::class)
    private fun friendlyExportError(exception: ExportException): String = when (exception.errorCode) {
        ExportException.ERROR_CODE_ENCODER_INIT_FAILED,
        ExportException.ERROR_CODE_ENCODING_FAILED,
        ExportException.ERROR_CODE_ENCODING_FORMAT_UNSUPPORTED ->
            "This phone could not encode the video right now. Please try again."
        ExportException.ERROR_CODE_IO_FILE_NOT_FOUND,
        ExportException.ERROR_CODE_IO_READ_POSITION_OUT_OF_RANGE ->
            "Could not read the song file. Check that the song is still available and try again."
        ExportException.ERROR_CODE_MUXING_FAILED ->
            "Could not finish saving the MP4 file. Check free storage and try again."
        else -> "Something went wrong while making the video. Please try again."
    }

    @OptIn(UnstableApi::class)
    private class LyricBitmapOverlay(
        context: Context,
        private val spec: VideoRenderSpec
    ) : BitmapOverlay() {
        private val paints = LyricVideoRenderer.Paints(context, spec.videoStyle)
        private val bitmap: Bitmap = Bitmap.createBitmap(VIDEO_WIDTH, VIDEO_HEIGHT, Bitmap.Config.ARGB_8888)
        private val canvas: Canvas = Canvas(bitmap)
        private var lastStaticActiveIndex: Int = Int.MIN_VALUE
        private var hasRenderedOnce: Boolean = false

        override fun getBitmap(presentationTimeUs: Long): Bitmap {
            val songTimeMs = spec.trimStartMs + max(0L, presentationTimeUs / 1_000L)
            val activeIndex = LyricVideoRenderer.findActiveIndex(spec.lyrics, songTimeMs)
            val isAnimating = LyricVideoRenderer.isFrameAnimating(spec, songTimeMs)

            if (!hasRenderedOnce || isAnimating || activeIndex != lastStaticActiveIndex) {
                LyricVideoRenderer.drawFrame(canvas, spec, songTimeMs, paints)
                hasRenderedOnce = true
                lastStaticActiveIndex = if (isAnimating) Int.MIN_VALUE else activeIndex
            }
            return bitmap
        }

        override fun release() {
            super.release()
            if (!bitmap.isRecycled) {
                bitmap.recycle()
            }
        }
    }
}
