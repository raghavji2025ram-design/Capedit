package com.example.media

import android.content.Context
import android.graphics.Bitmap
import android.media.MediaCodec
import android.media.MediaExtractor
import android.media.MediaFormat
import android.media.MediaMetadataRetriever
import android.media.MediaMuxer
import android.net.Uri
import android.provider.OpenableColumns
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import java.io.File
import java.nio.ByteBuffer
import java.util.UUID

data class VideoMetadata(
    val localFile: File,
    val title: String,
    val durationMs: Long,
    val width: Int,
    val height: Int
)

object AudioExtractor {
    const val MAX_VIDEO_DURATION_MS = 185_000L // ~3 minutes

    suspend fun importVideoToAppStorage(context: Context, uri: Uri): Result<VideoMetadata> =
        withContext(Dispatchers.IO) {
            runCatching {
                val videosDir = File(context.filesDir, "videos").apply { mkdirs() }
                val destFile = File(videosDir, "${UUID.randomUUID()}.mp4")
                context.contentResolver.openInputStream(uri)?.use { input ->
                    destFile.outputStream().use { output ->
                        input.copyTo(output)
                    }
                } ?: error("Could not open the selected video.")

                val retriever = MediaMetadataRetriever()
                try {
                    retriever.setDataSource(destFile.absolutePath)
                    val durationMs = retriever.extractMetadata(
                        MediaMetadataRetriever.METADATA_KEY_DURATION
                    )?.toLongOrNull() ?: 0L
                    val width = retriever.extractMetadata(
                        MediaMetadataRetriever.METADATA_KEY_VIDEO_WIDTH
                    )?.toIntOrNull() ?: 1080
                    val height = retriever.extractMetadata(
                        MediaMetadataRetriever.METADATA_KEY_VIDEO_HEIGHT
                    )?.toIntOrNull() ?: 1920

                    if (durationMs <= 0L) {
                        destFile.delete()
                        error("This file does not appear to be a valid playable video.")
                    }
                    if (durationMs > MAX_VIDEO_DURATION_MS) {
                        destFile.delete()
                        error("Videos up to 3 minutes are supported. Please trim this clip and retry.")
                    }

                    val rawTitle = queryDisplayName(context, uri)
                        ?.substringBeforeLast(".")
                        ?.trim()
                        .orEmpty()
                        .ifEmpty { "Clip ${System.currentTimeMillis() % 10000}" }

                    VideoMetadata(
                        localFile = destFile,
                        title = rawTitle,
                        durationMs = durationMs,
                        width = width,
                        height = height
                    )
                } finally {
                    runCatching { retriever.release() }
                }
            }
        }

    /**
     * Extracts the audio track into a compact .m4a (audio/mp4) file using native MediaExtractor + MediaMuxer.
     */
    suspend fun extractAudioTrack(context: Context, videoPath: String): Result<Pair<File, String>> =
        withContext(Dispatchers.IO) {
            runCatching {
                val cacheDir = File(context.cacheDir, "audio_extract").apply { mkdirs() }
                val outFile = File(cacheDir, "audio_${System.currentTimeMillis()}.m4a")
                val extractor = MediaExtractor()
                var muxer: MediaMuxer? = null

                try {
                    extractor.setDataSource(videoPath)
                    var audioTrackIndex = -1
                    var audioFormat: MediaFormat? = null
                    for (i in 0 until extractor.trackCount) {
                        val format = extractor.getTrackFormat(i)
                        val mime = format.getString(MediaFormat.KEY_MIME).orEmpty()
                        if (mime.startsWith("audio/")) {
                            audioTrackIndex = i
                            audioFormat = format
                            break
                        }
                    }

                    if (audioTrackIndex == -1 || audioFormat == null) {
                        error("This video has no audio track to transcribe.")
                    }

                    val mime = audioFormat.getString(MediaFormat.KEY_MIME).orEmpty()
                    extractor.selectTrack(audioTrackIndex)

                    muxer = MediaMuxer(outFile.absolutePath, MediaMuxer.OutputFormat.MUXER_OUTPUT_MPEG_4)
                    val outTrackIndex = muxer.addTrack(audioFormat)
                    muxer.start()

                    val maxBytes = 1024 * 512
                    val buffer = ByteBuffer.allocate(maxBytes)
                    val info = MediaCodec.BufferInfo()

                    while (true) {
                        val sampleSize = extractor.readSampleData(buffer, 0)
                        if (sampleSize < 0) break
                        info.offset = 0
                        info.size = sampleSize
                        info.presentationTimeUs = extractor.sampleTime.coerceAtLeast(0L)
                        info.flags = if ((extractor.sampleFlags and MediaExtractor.SAMPLE_FLAG_SYNC) != 0) {
                            MediaCodec.BUFFER_FLAG_KEY_FRAME
                        } else {
                            0
                        }
                        muxer.writeSampleData(outTrackIndex, buffer, info)
                        extractor.advance()
                    }

                    muxer.stop()
                    muxer.release()
                    muxer = null

                    if (!outFile.exists() || outFile.length() == 0L) {
                        error("Audio extraction produced an empty file.")
                    }

                    val geminiMime = when {
                        mime.contains("mp4a") || mime.contains("aac") -> "audio/mp4"
                        mime.contains("mpeg") || mime.contains("mp3") -> "audio/mpeg"
                        mime.contains("opus") || mime.contains("ogg") -> "audio/ogg"
                        mime.contains("flac") -> "audio/flac"
                        else -> "audio/mp4"
                    }
                    outFile to geminiMime
                } finally {
                    runCatching { muxer?.release() }
                    runCatching { extractor.release() }
                }
            }
        }

    fun loadVideoFrame(videoPath: String, positionMs: Long): Bitmap? {
        val retriever = MediaMetadataRetriever()
        return try {
            retriever.setDataSource(videoPath)
            retriever.getFrameAtTime(
                positionMs.coerceAtLeast(0L) * 1000L,
                MediaMetadataRetriever.OPTION_CLOSEST
            )
        } catch (_: Throwable) {
            null
        } finally {
            runCatching { retriever.release() }
        }
    }

    fun loadThumbnail(videoPath: String, width: Int = 360, height: Int = 640): Bitmap? {
        val retriever = MediaMetadataRetriever()
        return try {
            retriever.setDataSource(videoPath)
            val raw = retriever.getFrameAtTime(500_000L, MediaMetadataRetriever.OPTION_CLOSEST_SYNC)
                ?: retriever.frameAtTime
                ?: return null
            Bitmap.createScaledBitmap(raw, width, height, true)
        } catch (_: Throwable) {
            null
        } finally {
            runCatching { retriever.release() }
        }
    }

    private fun queryDisplayName(context: Context, uri: Uri): String? {
        return runCatching {
            context.contentResolver.query(uri, arrayOf(OpenableColumns.DISPLAY_NAME), null, null, null)
                ?.use { cursor ->
                    if (cursor.moveToFirst()) cursor.getString(0) else null
                }
        }.getOrNull()
    }
}
