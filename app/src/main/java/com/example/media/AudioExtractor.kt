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
import java.io.ByteArrayOutputStream
import java.io.File
import java.io.RandomAccessFile
import java.nio.ByteBuffer
import java.nio.ByteOrder
import java.util.UUID

data class VideoMetadata(
    val localFile: File,
    val title: String,
    val durationMs: Long,
    val width: Int,
    val height: Int
)

data class AudioChunk(
    val file: File,
    val mimeType: String,
    val offsetMs: Long,
    val durationMs: Long
)

object AudioExtractor {
    const val MAX_VIDEO_DURATION_MS = 185_000L // ~3 minutes
    private const val CHUNK_THRESHOLD_MS = 55_000L
    private const val CHUNK_DURATION_MS = 50_000L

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
                    val rawW = retriever.extractMetadata(
                        MediaMetadataRetriever.METADATA_KEY_VIDEO_WIDTH
                    )?.toIntOrNull() ?: 1080
                    val rawH = retriever.extractMetadata(
                        MediaMetadataRetriever.METADATA_KEY_VIDEO_HEIGHT
                    )?.toIntOrNull() ?: 1920
                    val rotation = retriever.extractMetadata(
                        MediaMetadataRetriever.METADATA_KEY_VIDEO_ROTATION
                    )?.toIntOrNull() ?: 0

                    val (width, height) = if (rotation == 90 || rotation == 270) {
                        rawH to rawW
                    } else {
                        rawW to rawH
                    }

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
     * Extracts audio into one or more time-windowed chunks (each <= ~50s for videos > 55s)
     * so long videos up to 3 minutes transcribe cleanly with zero token truncation or drift.
     * Supports AAC stream-copy (.m4a) and falls back to MediaCodec PCM->WAV for Opus/Vorbis/etc.
     */
    suspend fun extractAudioChunks(
        context: Context,
        videoPath: String,
        totalDurationMs: Long
    ): Result<List<AudioChunk>> = withContext(Dispatchers.IO) {
        runCatching {
            val file = File(videoPath)
            if (!file.exists()) error("Video file is missing from app storage.")

            val cacheDir = File(context.cacheDir, "audio_extract").apply { mkdirs() }
            val probe = MediaExtractor()
            val audioMime: String
            try {
                probe.setDataSource(videoPath)
                var foundMime: String? = null
                for (i in 0 until probe.trackCount) {
                    val fmt = probe.getTrackFormat(i)
                    val m = fmt.getString(MediaFormat.KEY_MIME).orEmpty()
                    if (m.startsWith("audio/")) {
                        foundMime = m
                        break
                    }
                }
                audioMime = foundMime ?: error("This video has no audio track to transcribe.")
            } finally {
                runCatching { probe.release() }
            }

            val duration = totalDurationMs.coerceAtLeast(1000L)
            val windows = if (duration <= CHUNK_THRESHOLD_MS) {
                listOf(0L to duration)
            } else {
                buildList {
                    var start = 0L
                    while (start < duration) {
                        val end = (start + CHUNK_DURATION_MS).coerceAtMost(duration)
                        // Avoid tiny trailing sliver (< 4s) by merging into previous chunk
                        if (duration - end in 1..4_000L) {
                            add(start to duration)
                            break
                        }
                        add(start to end)
                        start = end
                    }
                }
            }

            val canMuxAac = audioMime.contains("mp4a") || audioMime.contains("aac")
            val chunks = mutableListOf<AudioChunk>()
            try {
                windows.forEachIndexed { idx, (startMs, endMs) ->
                    val chunkDur = (endMs - startMs).coerceAtLeast(100L)
                    if (canMuxAac) {
                        val outFile = File(cacheDir, "chunk_${System.currentTimeMillis()}_$idx.m4a")
                        val ok = runCatching {
                            extractAacWindow(videoPath, outFile, startMs, endMs)
                        }.getOrElse { false }
                        if (ok && outFile.exists() && outFile.length() > 128L) {
                            chunks.add(AudioChunk(outFile, "audio/mp4", startMs, chunkDur))
                            return@forEachIndexed
                        } else {
                            outFile.delete()
                        }
                    }

                    // Fallback for Opus/Vorbis/MP3/unusual AAC containers: decode to 16kHz mono WAV
                    val wavFile = File(cacheDir, "chunk_${System.currentTimeMillis()}_$idx.wav")
                    decodeAudioWindowToWav(videoPath, wavFile, startMs, endMs)
                    if (!wavFile.exists() || wavFile.length() <= 44L) {
                        wavFile.delete()
                        error("Audio extraction produced an empty clip.")
                    }
                    chunks.add(AudioChunk(wavFile, "audio/wav", startMs, chunkDur))
                }
            } catch (e: Throwable) {
                chunks.forEach { runCatching { it.file.delete() } }
                throw e
            }

            if (chunks.isEmpty()) {
                error("Could not extract any playable audio from this video.")
            }
            chunks
        }
    }

    /**
     * Extracts the entire video's audio track into ONE shareable file (.m4a AAC stream-copy
     * with 16kHz mono .wav fallback) for sending to Gemini, ChatGPT, or Claude apps.
     */
    suspend fun extractSingleAudioFile(
        context: Context,
        videoPath: String,
        totalDurationMs: Long,
        baseName: String
    ): Result<Pair<File, String>> = withContext(Dispatchers.IO) {
        runCatching {
            val file = File(videoPath)
            if (!file.exists()) error("Video file is missing from app storage.")

            val shareDir = File(context.cacheDir, "exports").apply { mkdirs() }
            // Remove older smart share temp files so cache stays tidy
            shareDir.listFiles { f -> f.name.startsWith("capedit_share_") }
                ?.forEach { old -> runCatching { old.delete() } }

            val probe = MediaExtractor()
            val audioMime: String
            try {
                probe.setDataSource(videoPath)
                var foundMime: String? = null
                for (i in 0 until probe.trackCount) {
                    val fmt = probe.getTrackFormat(i)
                    val m = fmt.getString(MediaFormat.KEY_MIME).orEmpty()
                    if (m.startsWith("audio/")) {
                        foundMime = m
                        break
                    }
                }
                audioMime = foundMime ?: error("This video has no audio track to share.")
            } finally {
                runCatching { probe.release() }
            }

            val safeName = baseName
                .replace(Regex("[^A-Za-z0-9._-]"), "_")
                .trim('_')
                .ifEmpty { "clip" }
                .take(32)
            val duration = totalDurationMs.coerceAtLeast(1000L)
            val canMuxAac = audioMime.contains("mp4a") || audioMime.contains("aac")

            if (canMuxAac) {
                val m4aFile = File(shareDir, "capedit_share_${safeName}_${System.currentTimeMillis()}.m4a")
                val ok = runCatching {
                    extractAacWindow(videoPath, m4aFile, 0L, duration)
                }.getOrElse { false }
                if (ok && m4aFile.exists() && m4aFile.length() > 128L) {
                    return@runCatching m4aFile to "audio/mp4"
                } else {
                    m4aFile.delete()
                }
            }

            val wavFile = File(shareDir, "capedit_share_${safeName}_${System.currentTimeMillis()}.wav")
            decodeAudioWindowToWav(videoPath, wavFile, 0L, duration)
            if (!wavFile.exists() || wavFile.length() <= 44L) {
                wavFile.delete()
                error("Could not extract playable audio from this video.")
            }
            wavFile to "audio/wav"
        }
    }

    private fun extractAacWindow(
        videoPath: String,
        outFile: File,
        startMs: Long,
        endMs: Long
    ): Boolean {
        val extractor = MediaExtractor()
        var muxer: MediaMuxer? = null
        var muxerStarted = false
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
            if (audioTrackIndex == -1 || audioFormat == null) return false

            extractor.selectTrack(audioTrackIndex)
            val startUs = startMs * 1000L
            val endUs = endMs * 1000L
            if (startUs > 0L) {
                extractor.seekTo(startUs, MediaExtractor.SEEK_TO_PREVIOUS_SYNC)
            }

            val maxInputSize = if (audioFormat.containsKey(MediaFormat.KEY_MAX_INPUT_SIZE)) {
                audioFormat.getInteger(MediaFormat.KEY_MAX_INPUT_SIZE).coerceAtLeast(512 * 1024)
            } else {
                512 * 1024
            }
            val buffer = ByteBuffer.allocate(maxInputSize)
            val info = MediaCodec.BufferInfo()

            muxer = MediaMuxer(outFile.absolutePath, MediaMuxer.OutputFormat.MUXER_OUTPUT_MPEG_4)
            val outTrackIndex = muxer.addTrack(audioFormat)
            muxer.start()
            muxerStarted = true

            var firstSampleUs = -1L
            var lastWrittenUs = -1L
            var writtenCount = 0

            while (true) {
                buffer.clear()
                val sampleSize = extractor.readSampleData(buffer, 0)
                if (sampleSize < 0) break
                val rawPtsUs = extractor.sampleTime
                if (rawPtsUs > endUs) break
                if (rawPtsUs < 0L || rawPtsUs < startUs - 100_000L) {
                    extractor.advance()
                    continue
                }
                if (firstSampleUs < 0L) firstSampleUs = rawPtsUs
                val shiftedPtsUs = (rawPtsUs - firstSampleUs).coerceAtLeast(lastWrittenUs + 1L)

                info.offset = 0
                info.size = sampleSize
                info.presentationTimeUs = shiftedPtsUs
                info.flags = if ((extractor.sampleFlags and MediaExtractor.SAMPLE_FLAG_SYNC) != 0) {
                    MediaCodec.BUFFER_FLAG_KEY_FRAME
                } else {
                    0
                }
                muxer.writeSampleData(outTrackIndex, buffer, info)
                lastWrittenUs = shiftedPtsUs
                writtenCount++
                extractor.advance()
            }

            if (writtenCount == 0) return false
            muxer.stop()
            muxerStarted = false
            return true
        } finally {
            if (muxerStarted) {
                runCatching { muxer?.stop() }
            }
            runCatching { muxer?.release() }
            runCatching { extractor.release() }
        }
    }

    private fun decodeAudioWindowToWav(
        videoPath: String,
        outFile: File,
        startMs: Long,
        endMs: Long
    ) {
        val extractor = MediaExtractor()
        var codec: MediaCodec? = null
        val pcmOut = ByteArrayOutputStream()
        var sampleRate = 16000
        var channels = 1

        try {
            extractor.setDataSource(videoPath)
            var audioTrackIndex = -1
            var audioFormat: MediaFormat? = null
            for (i in 0 until extractor.trackCount) {
                val fmt = extractor.getTrackFormat(i)
                val mime = fmt.getString(MediaFormat.KEY_MIME).orEmpty()
                if (mime.startsWith("audio/")) {
                    audioTrackIndex = i
                    audioFormat = fmt
                    break
                }
            }
            if (audioTrackIndex == -1 || audioFormat == null) {
                error("No audio track found in video.")
            }

            val mime = audioFormat.getString(MediaFormat.KEY_MIME).orEmpty()
            sampleRate = if (audioFormat.containsKey(MediaFormat.KEY_SAMPLE_RATE)) {
                audioFormat.getInteger(MediaFormat.KEY_SAMPLE_RATE).coerceAtLeast(8000)
            } else 44100
            channels = if (audioFormat.containsKey(MediaFormat.KEY_CHANNEL_COUNT)) {
                audioFormat.getInteger(MediaFormat.KEY_CHANNEL_COUNT).coerceIn(1, 2)
            } else 1

            extractor.selectTrack(audioTrackIndex)
            val startUs = startMs * 1000L
            val endUs = endMs * 1000L
            if (startUs > 0L) extractor.seekTo(startUs, MediaExtractor.SEEK_TO_PREVIOUS_SYNC)

            codec = MediaCodec.createDecoderByType(mime)
            codec.configure(audioFormat, null, null, 0)
            codec.start()

            val info = MediaCodec.BufferInfo()
            var inputDone = false
            var outputDone = false
            // Downsample to 16kHz mono to keep WAV compact (< ~2MB per 50s chunk)
            val targetRate = 16000
            val stride = (sampleRate / targetRate).coerceAtLeast(1)
            val effectiveRate = sampleRate / stride

            while (!outputDone) {
                if (!inputDone) {
                    val inIdx = codec.dequeueInputBuffer(10_000L)
                    if (inIdx >= 0) {
                        val inBuf = codec.getInputBuffer(inIdx)
                        val size = if (inBuf != null) extractor.readSampleData(inBuf, 0) else -1
                        val pts = extractor.sampleTime
                        if (size < 0 || pts > endUs) {
                            codec.queueInputBuffer(
                                inIdx,
                                0,
                                0,
                                0L,
                                MediaCodec.BUFFER_FLAG_END_OF_STREAM
                            )
                            inputDone = true
                        } else {
                            codec.queueInputBuffer(inIdx, 0, size, pts.coerceAtLeast(0L), 0)
                            extractor.advance()
                        }
                    }
                }

                val outIdx = codec.dequeueOutputBuffer(info, 10_000L)
                if (outIdx >= 0) {
                    val outBuf = codec.getOutputBuffer(outIdx)
                    if (outBuf != null && info.size > 0 && info.presentationTimeUs >= startUs) {
                        outBuf.position(info.offset)
                        outBuf.limit(info.offset + info.size)
                        val shorts = outBuf.order(ByteOrder.LITTLE_ENDIAN).asShortBuffer()
                        val totalFrames = shorts.remaining() / channels
                        var f = 0
                        while (f < totalFrames) {
                            var sum = 0
                            for (c in 0 until channels) {
                                sum += shorts.get(f * channels + c).toInt()
                            }
                            val mono = (sum / channels).toShort()
                            pcmOut.write(mono.toInt() and 0xFF)
                            pcmOut.write((mono.toInt() shr 8) and 0xFF)
                            f += stride
                        }
                    }
                    codec.releaseOutputBuffer(outIdx, false)
                    if ((info.flags and MediaCodec.BUFFER_FLAG_END_OF_STREAM) != 0) {
                        outputDone = true
                    }
                }
            }

            val pcmBytes = pcmOut.toByteArray()
            writeWavFile(outFile, pcmBytes, effectiveRate, 1, 16)
        } finally {
            runCatching { codec?.stop() }
            runCatching { codec?.release() }
            runCatching { extractor.release() }
        }
    }

    private fun writeWavFile(
        outFile: File,
        pcmBytes: ByteArray,
        sampleRate: Int,
        channels: Int,
        bitsPerSample: Int
    ) {
        val byteRate = sampleRate * channels * bitsPerSample / 8
        val dataLen = pcmBytes.size
        outFile.outputStream().use { out ->
            val header = ByteBuffer.allocate(44).order(ByteOrder.LITTLE_ENDIAN).apply {
                put("RIFF".toByteArray())
                putInt(36 + dataLen)
                put("WAVE".toByteArray())
                put("fmt ".toByteArray())
                putInt(16)
                putShort(1.toShort()) // PCM
                putShort(channels.toShort())
                putInt(sampleRate)
                putInt(byteRate)
                putShort((channels * bitsPerSample / 8).toShort())
                putShort(bitsPerSample.toShort())
                put("data".toByteArray())
                putInt(dataLen)
            }
            out.write(header.array())
            out.write(pcmBytes)
        }
        // Validate non-empty header
        RandomAccessFile(outFile, "r").use { it.length() }
    }

    fun loadVideoFrame(videoPath: String, positionMs: Long): Bitmap? {
        if (!File(videoPath).exists()) return null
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
        if (!File(videoPath).exists()) return null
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

    suspend fun loadVideoFilmstrip(
        videoPath: String,
        durationMs: Long,
        frameCount: Int = 12,
        thumbWidth: Int = 84,
        thumbHeight: Int = 120
    ): List<Bitmap> = withContext(Dispatchers.IO) {
        if (videoPath.isBlank() || !File(videoPath).exists()) return@withContext emptyList()
        val safeCount = frameCount.coerceIn(2, 24)
        val safeDurMs = durationMs.coerceAtLeast(1000L)
        val retriever = MediaMetadataRetriever()
        val frames = mutableListOf<Bitmap>()
        try {
            retriever.setDataSource(videoPath)
            val stepMs = safeDurMs / safeCount.toFloat()
            for (i in 0 until safeCount) {
                val timeUs = ((i * stepMs) + stepMs * 0.25f).toLong().coerceAtLeast(0L) * 1000L
                val raw = retriever.getFrameAtTime(timeUs, MediaMetadataRetriever.OPTION_CLOSEST_SYNC)
                    ?: if (frames.isEmpty()) retriever.frameAtTime else null
                if (raw != null) {
                    val scaled = centerCropBitmap(raw, thumbWidth, thumbHeight)
                    if (scaled !== raw) raw.recycle()
                    frames.add(scaled)
                }
            }
        } catch (_: Throwable) {
            // Return whatever frames were extracted cleanly
        } finally {
            runCatching { retriever.release() }
        }
        frames
    }

    private fun centerCropBitmap(src: Bitmap, targetW: Int, targetH: Int): Bitmap {
        val sw = src.width.coerceAtLeast(1)
        val sh = src.height.coerceAtLeast(1)
        val targetAspect = targetW.toFloat() / targetH.toFloat()
        val srcAspect = sw.toFloat() / sh.toFloat()
        val (cropW, cropH) = if (srcAspect > targetAspect) {
            ((sh * targetAspect).toInt().coerceIn(1, sw)) to sh
        } else {
            sw to ((sw / targetAspect).toInt().coerceIn(1, sh))
        }
        val cropX = ((sw - cropW) / 2).coerceAtLeast(0)
        val cropY = ((sh - cropH) / 2).coerceAtLeast(0)
        val cropped = Bitmap.createBitmap(src, cropX, cropY, cropW, cropH)
        val scaled = Bitmap.createScaledBitmap(cropped, targetW, targetH, true)
        if (cropped !== src && cropped !== scaled) cropped.recycle()
        return scaled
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
