package com.example.media

import android.content.Context
import android.media.MediaCodec
import android.media.MediaExtractor
import android.media.MediaFormat
import android.media.MediaMetadataRetriever
import android.net.Uri
import android.provider.OpenableColumns
import android.util.Log
import com.example.data.buildDefaultWaveform
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import java.io.File
import java.io.FileOutputStream
import java.util.UUID
import kotlin.math.abs
import kotlin.math.max
import kotlin.math.sqrt

data class ImportedAudio(
    val localPath: String,
    val fileName: String,
    val detectedTitle: String,
    val detectedArtist: String,
    val durationMs: Long
)

object AudioImportAndWaveform {
    private const val TAG = "AudioImport"

    suspend fun importFromUri(context: Context, uri: Uri): Result<ImportedAudio> =
        withContext(Dispatchers.IO) {
            runCatching {
                val fileName = queryDisplayName(context, uri) ?: "song.mp3"
                val ext = fileName.substringAfterLast('.', "mp3")
                    .lowercase()
                    .takeIf { it in setOf("mp3", "m4a", "wav", "ogg", "flac", "aac") } ?: "mp3"

                val audioDir = File(context.filesDir, "audio").apply { mkdirs() }
                val dest = File(audioDir, "${UUID.randomUUID()}.$ext")

                context.contentResolver.openInputStream(uri)?.use { input ->
                    FileOutputStream(dest).use { output ->
                        input.copyTo(output)
                    }
                } ?: error("Could not read this song file.")

                val retriever = MediaMetadataRetriever()
                var metaTitle = ""
                var metaArtist = ""
                var durationMs = 0L
                try {
                    retriever.setDataSource(dest.absolutePath)
                    metaTitle = retriever.extractMetadata(MediaMetadataRetriever.METADATA_KEY_TITLE).orEmpty().trim()
                    metaArtist = retriever.extractMetadata(MediaMetadataRetriever.METADATA_KEY_ARTIST).orEmpty().trim()
                    durationMs = retriever.extractMetadata(MediaMetadataRetriever.METADATA_KEY_DURATION)?.toLongOrNull() ?: 0L
                } catch (e: Exception) {
                    Log.w(TAG, "Metadata read failed", e)
                } finally {
                    runCatching { retriever.release() }
                }

                val cleanTitle = metaTitle.ifBlank {
                    fileName.substringBeforeLast('.')
                        .replace('_', ' ')
                        .replace('-', ' ')
                        .replace(Regex("""\s+"""), " ")
                        .trim()
                }

                ImportedAudio(
                    localPath = dest.absolutePath,
                    fileName = fileName,
                    detectedTitle = cleanTitle,
                    detectedArtist = metaArtist,
                    durationMs = durationMs.coerceAtLeast(0L)
                )
            }
        }

    suspend fun extractWaveform(
        audioPath: String,
        durationMs: Long,
        barCount: Int = 72
    ): List<Float> = withContext(Dispatchers.IO) {
        val file = File(audioPath)
        if (!file.exists()) return@withContext buildDefaultWaveform(durationMs, barCount)

        val result = runCatching {
            decodeWaveformPeaks(file.absolutePath, durationMs, barCount)
        }.onFailure {
            Log.w(TAG, "Waveform decode fell back to smooth estimate", it)
        }.getOrNull()

        if (result == null || result.size < 10 || result.all { it <= 0.05f }) {
            buildDefaultWaveform(durationMs, barCount)
        } else {
            result
        }
    }

    private fun decodeWaveformPeaks(path: String, durationMs: Long, barCount: Int): List<Float> {
        val extractor = MediaExtractor()
        var decoder: MediaCodec? = null
        try {
            extractor.setDataSource(path)
            val audioTrackIndex = (0 until extractor.trackCount).firstOrNull { index ->
                extractor.getTrackFormat(index).getString(MediaFormat.KEY_MIME)?.startsWith("audio/") == true
            } ?: return buildDefaultWaveform(durationMs, barCount)

            extractor.selectTrack(audioTrackIndex)
            val format = extractor.getTrackFormat(audioTrackIndex)
            val mime = format.getString(MediaFormat.KEY_MIME) ?: return buildDefaultWaveform(durationMs, barCount)
            val formatDurationUs = if (format.containsKey(MediaFormat.KEY_DURATION)) {
                format.getLong(MediaFormat.KEY_DURATION)
            } else {
                0L
            }
            val totalUs = max(1L, max(durationMs * 1_000L, formatDurationUs))

            decoder = MediaCodec.createDecoderByType(mime)
            decoder.configure(format, null, null, 0)
            decoder.start()

            val rawValues = DoubleArray(barCount) { -1.0 }
            val info = MediaCodec.BufferInfo()
            val bucketUs = totalUs.toDouble() / barCount.toDouble()
            val framesPerBucket = 4

            for (bucket in 0 until barCount) {
                val targetUs = ((bucket + 0.5) * bucketUs).toLong().coerceIn(0L, max(0L, totalUs - 1L))
                decoder.flush()
                extractor.seekTo(targetUs, MediaExtractor.SEEK_TO_CLOSEST_SYNC)

                var sumSquares = 0.0
                var samples = 0
                var inputDone = false
                var decodedForBucket = 0
                var attempts = 0

                while (decodedForBucket < framesPerBucket && attempts < 14) {
                    attempts++
                    if (!inputDone) {
                        val inIndex = decoder.dequeueInputBuffer(4_000)
                        if (inIndex >= 0) {
                            val buffer = decoder.getInputBuffer(inIndex)
                            if (buffer != null) {
                                val sampleSize = extractor.readSampleData(buffer, 0)
                                if (sampleSize < 0) {
                                    decoder.queueInputBuffer(
                                        inIndex,
                                        0,
                                        0,
                                        0L,
                                        MediaCodec.BUFFER_FLAG_END_OF_STREAM
                                    )
                                    inputDone = true
                                } else {
                                    val pts = extractor.sampleTime.coerceAtLeast(0L)
                                    decoder.queueInputBuffer(inIndex, 0, sampleSize, pts, 0)
                                    extractor.advance()
                                }
                            }
                        }
                    }

                    val outIndex = decoder.dequeueOutputBuffer(info, 4_000)
                    if (outIndex >= 0) {
                        val outBuf = decoder.getOutputBuffer(outIndex)
                        if (outBuf != null && info.size > 0) {
                            outBuf.position(info.offset)
                            outBuf.limit(info.offset + info.size)
                            val shortBuf = outBuf.order(java.nio.ByteOrder.LITTLE_ENDIAN).asShortBuffer()
                            val remaining = shortBuf.remaining()
                            val stride = max(1, remaining / 64)
                            var idx = 0
                            while (idx < remaining) {
                                val sample = abs(shortBuf.get(idx).toDouble()) / 32768.0
                                sumSquares += sample * sample
                                samples++
                                idx += stride
                            }
                            decodedForBucket++
                        }
                        decoder.releaseOutputBuffer(outIndex, false)
                        if ((info.flags and MediaCodec.BUFFER_FLAG_END_OF_STREAM) != 0) break
                    }
                }

                if (samples > 0) {
                    rawValues[bucket] = sqrt(sumSquares / samples)
                }
            }

            // Fill any empty buckets from neighbors
            var lastKnown = rawValues.firstOrNull { it >= 0.0 } ?: 0.3
            for (i in 0 until barCount) {
                if (rawValues[i] >= 0.0) {
                    lastKnown = rawValues[i]
                } else {
                    rawValues[i] = lastKnown
                }
            }

            val maxVal = rawValues.maxOrNull()?.takeIf { it > 0.001 } ?: 1.0
            val minVal = rawValues.minOrNull() ?: 0.0
            val spread = (maxVal - minVal).takeIf { it > 0.001 } ?: maxVal

            return rawValues.map { v ->
                // Blend normalized peak and relative dynamic range so quiet/loud sections read clearly
                val absNorm = (v / maxVal).coerceIn(0.0, 1.0)
                val relNorm = ((v - minVal) / spread).coerceIn(0.0, 1.0)
                (0.18 + (0.45 * absNorm + 0.37 * relNorm)).toFloat().coerceIn(0.18f, 1.0f)
            }
        } finally {
            runCatching { decoder?.stop() }
            runCatching { decoder?.release() }
            runCatching { extractor.release() }
        }
    }

    private fun queryDisplayName(context: Context, uri: Uri): String? =
        runCatching {
            context.contentResolver.query(uri, arrayOf(OpenableColumns.DISPLAY_NAME), null, null, null)?.use { cursor ->
                if (cursor.moveToFirst()) cursor.getString(0) else null
            }
        }.getOrNull()
}
