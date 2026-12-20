package com.example.media

import android.content.Context
import android.graphics.Bitmap
import android.media.MediaCodec
import android.media.MediaCodecInfo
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

data class AudioChunk(
    val file: File,
    val mimeType: String,
    val startOffsetMs: Long,
    val durationMs: Long
)

object AudioExtractor {
    const val MAX_VIDEO_DURATION_MS = 185_000L // ~3 minutes
    private const val MAX_DIRECT_AUDIO_BYTES = 10L * 1024L * 1024L
    const val CHUNK_DURATION_MS = 45_000L
    private const val CHUNK_THRESHOLD_MS = 55_000L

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
     * Extracts audio track as one or more clean .m4a (audio/mp4) chunks.
     * Videos longer than 55s are split into ~45s segments to prevent timestamp drift
     * and output-token truncation on long reels/songs.
     */
    suspend fun extractAudioChunks(
        context: Context,
        videoPath: String,
        durationMs: Long
    ): Result<List<AudioChunk>> = withContext(Dispatchers.IO) {
        runCatching {
            val cacheDir = File(context.cacheDir, "audio_extract").apply { mkdirs() }
            if (durationMs <= CHUNK_THRESHOLD_MS) {
                val (file, mime) = extractRangeOrTranscode(videoPath, cacheDir, 0L, durationMs)
                listOf(AudioChunk(file, mime, 0L, durationMs))
            } else {
                val chunks = mutableListOf<AudioChunk>()
                var startMs = 0L
                while (startMs < durationMs) {
                    val endMs = (startMs + CHUNK_DURATION_MS).coerceAtMost(durationMs)
                    val lenMs = (endMs - startMs).coerceAtLeast(1000L)
                    val (file, mime) = extractRangeOrTranscode(videoPath, cacheDir, startMs, endMs)
                    chunks.add(AudioChunk(file, mime, startMs, lenMs))
                    startMs = endMs
                }
                chunks
            }
        }
    }

    private fun extractRangeOrTranscode(
        videoPath: String,
        cacheDir: File,
        startMs: Long,
        endMs: Long
    ): Pair<File, String> {
        val directFile = File(cacheDir, "audio_${startMs}_${System.currentTimeMillis()}.m4a")
        val directResult = runCatching {
            extractDirectAudioTrack(videoPath, directFile, startMs, endMs)
        }
        if (directResult.isSuccess && directFile.exists() && directFile.length() in 1L..MAX_DIRECT_AUDIO_BYTES) {
            return directFile to directResult.getOrThrow()
        }
        runCatching { directFile.delete() }

        // Fallback: re-encode to compact 16kHz mono AAC for universal compatibility & small upload size
        val transcodedFile = File(cacheDir, "aac_${startMs}_${System.currentTimeMillis()}.m4a")
        transcodeToCompactAac(videoPath, transcodedFile, startMs, endMs)
        if (!transcodedFile.exists() || transcodedFile.length() == 0L) {
            error("Audio extraction failed. Ensure this video has an audible track.")
        }
        return transcodedFile to "audio/mp4"
    }

    private fun extractDirectAudioTrack(
        videoPath: String,
        outFile: File,
        startMs: Long,
        endMs: Long
    ): String {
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
            // MediaMuxer MP4 only supports AAC cleanly across all API levels
            if (!mime.contains("mp4a") && !mime.contains("aac")) {
                error("Non-AAC track ($mime) requires re-encoding.")
            }

            extractor.selectTrack(audioTrackIndex)
            val startUs = startMs.coerceAtLeast(0L) * 1000L
            val endUs = endMs.coerceAtLeast(startMs + 500L) * 1000L
            if (startUs > 0L) {
                extractor.seekTo(startUs, MediaExtractor.SEEK_TO_CLOSEST_SYNC)
            }

            muxer = MediaMuxer(outFile.absolutePath, MediaMuxer.OutputFormat.MUXER_OUTPUT_MPEG_4)
            val outTrackIndex = muxer.addTrack(audioFormat)
            muxer.start()

            val buffer = ByteBuffer.allocate(512 * 1024)
            val info = MediaCodec.BufferInfo()
            var basePtsUs = -1L
            var lastPtsUs = -1L

            while (true) {
                val sampleSize = extractor.readSampleData(buffer, 0)
                if (sampleSize < 0) break
                val rawPtsUs = extractor.sampleTime
                if (rawPtsUs > endUs) break
                if (rawPtsUs >= startUs || basePtsUs >= 0L) {
                    if (basePtsUs < 0L) basePtsUs = rawPtsUs.coerceAtLeast(0L)
                    // Guarantee monotonically increasing PTS so MediaMuxer never throws
                    val relPtsUs = (rawPtsUs - basePtsUs).coerceAtLeast(0L)
                    val safePtsUs = if (relPtsUs <= lastPtsUs) lastPtsUs + 1L else relPtsUs
                    lastPtsUs = safePtsUs

                    info.offset = 0
                    info.size = sampleSize
                    info.presentationTimeUs = safePtsUs
                    info.flags = if ((extractor.sampleFlags and MediaExtractor.SAMPLE_FLAG_SYNC) != 0) {
                        MediaCodec.BUFFER_FLAG_KEY_FRAME
                    } else 0
                    muxer.writeSampleData(outTrackIndex, buffer, info)
                }
                extractor.advance()
            }

            if (lastPtsUs < 0L) {
                error("No audio samples found in selected time range.")
            }

            muxer.stop()
            muxer.release()
            muxer = null
            return "audio/mp4"
        } finally {
            runCatching { muxer?.release() }
            runCatching { extractor.release() }
        }
    }

    private fun transcodeToCompactAac(
        videoPath: String,
        outFile: File,
        startMs: Long,
        endMs: Long
    ) {
        val extractor = MediaExtractor()
        var decoder: MediaCodec? = null
        var encoder: MediaCodec? = null
        var muxer: MediaMuxer? = null
        var muxerStarted = false

        try {
            extractor.setDataSource(videoPath)
            var audioTrackIndex = -1
            var inFormat: MediaFormat? = null
            for (i in 0 until extractor.trackCount) {
                val fmt = extractor.getTrackFormat(i)
                val mime = fmt.getString(MediaFormat.KEY_MIME).orEmpty()
                if (mime.startsWith("audio/")) {
                    audioTrackIndex = i
                    inFormat = fmt
                    break
                }
            }
            if (audioTrackIndex == -1 || inFormat == null) {
                error("This video has no audio track to transcribe.")
            }

            val inMime = inFormat.getString(MediaFormat.KEY_MIME).orEmpty()
            val sampleRate = inFormat.getInteger(MediaFormat.KEY_SAMPLE_RATE).coerceIn(8000, 48000)
            val channels = if (inFormat.containsKey(MediaFormat.KEY_CHANNEL_COUNT)) {
                inFormat.getInteger(MediaFormat.KEY_CHANNEL_COUNT).coerceIn(1, 2)
            } else 1

            extractor.selectTrack(audioTrackIndex)
            val startUs = startMs.coerceAtLeast(0L) * 1000L
            val endUs = endMs.coerceAtLeast(startMs + 500L) * 1000L
            if (startUs > 0L) extractor.seekTo(startUs, MediaExtractor.SEEK_TO_CLOSEST_SYNC)

            decoder = MediaCodec.createDecoderByType(inMime).apply {
                configure(inFormat, null, null, 0)
                start()
            }

            val outFormat = MediaFormat.createAudioFormat(
                MediaFormat.MIMETYPE_AUDIO_AAC,
                sampleRate,
                channels
            ).apply {
                setInteger(MediaFormat.KEY_AAC_PROFILE, MediaCodecInfo.CodecProfileLevel.AACObjectLC)
                setInteger(MediaFormat.KEY_BIT_RATE, 64_000)
                setInteger(MediaFormat.KEY_MAX_INPUT_SIZE, 16 * 1024)
            }
            encoder = MediaCodec.createEncoderByType(MediaFormat.MIMETYPE_AUDIO_AAC).apply {
                configure(outFormat, null, null, MediaCodec.CONFIGURE_FLAG_ENCODE)
                start()
            }

            muxer = MediaMuxer(outFile.absolutePath, MediaMuxer.OutputFormat.MUXER_OUTPUT_MPEG_4)
            var outTrack = -1
            var inputDone = false
            var decoderDone = false
            var encoderDone = false
            var lastMuxPts = -1L
            val decInfo = MediaCodec.BufferInfo()
            val encInfo = MediaCodec.BufferInfo()
            var basePtsUs = -1L

            while (!encoderDone) {
                if (!inputDone) {
                    val inIdx = decoder.dequeueInputBuffer(10_000L)
                    if (inIdx >= 0) {
                        val inBuf = decoder.getInputBuffer(inIdx)!!
                        val size = extractor.readSampleData(inBuf, 0)
                        val pts = extractor.sampleTime
                        if (size < 0 || pts > endUs) {
                            decoder.queueInputBuffer(inIdx, 0, 0, 0L, MediaCodec.BUFFER_FLAG_END_OF_STREAM)
                            inputDone = true
                        } else {
                            if (basePtsUs < 0L) basePtsUs = pts.coerceAtLeast(0L)
                            decoder.queueInputBuffer(inIdx, 0, size, (pts - basePtsUs).coerceAtLeast(0L), 0)
                            extractor.advance()
                        }
                    }
                }

                if (!decoderDone) {
                    val outIdx = decoder.dequeueOutputBuffer(decInfo, 10_000L)
                    if (outIdx >= 0) {
                        val pcmBuf = decoder.getOutputBuffer(outIdx)
                        val encInIdx = encoder.dequeueInputBuffer(10_000L)
                        if (encInIdx >= 0) {
                            val encInBuf = encoder.getInputBuffer(encInIdx)!!
                            encInBuf.clear()
                            if (pcmBuf != null && decInfo.size > 0) {
                                pcmBuf.position(decInfo.offset)
                                pcmBuf.limit(decInfo.offset + decInfo.size)
                                val copyBytes = minOf(decInfo.size, encInBuf.remaining())
                                val slice = pcmBuf.slice()
                                slice.limit(copyBytes)
                                encInBuf.put(slice)
                                encoder.queueInputBuffer(encInIdx, 0, copyBytes, decInfo.presentationTimeUs, decInfo.flags)
                            } else if ((decInfo.flags and MediaCodec.BUFFER_FLAG_END_OF_STREAM) != 0) {
                                encoder.queueInputBuffer(encInIdx, 0, 0, 0L, MediaCodec.BUFFER_FLAG_END_OF_STREAM)
                                decoderDone = true
                            }
                            decoder.releaseOutputBuffer(outIdx, false)
                        } else {
                            // Keep decoded buffer briefly? Fallback: skip blocking if encoder busy
                            decoder.releaseOutputBuffer(outIdx, false)
                        }
                        if ((decInfo.flags and MediaCodec.BUFFER_FLAG_END_OF_STREAM) != 0) {
                            decoderDone = true
                        }
                    }
                }

                val encOutIdx = encoder.dequeueOutputBuffer(encInfo, 10_000L)
                when {
                    encOutIdx == MediaCodec.INFO_OUTPUT_FORMAT_CHANGED -> {
                        outTrack = muxer.addTrack(encoder.outputFormat)
                        muxer.start()
                        muxerStarted = true
                    }
                    encOutIdx >= 0 -> {
                        val encOutBuf = encoder.getOutputBuffer(encOutIdx)
                        if (encOutBuf != null && encInfo.size > 0 && muxerStarted &&
                            (encInfo.flags and MediaCodec.BUFFER_FLAG_CODEC_CONFIG) == 0
                        ) {
                            encOutBuf.position(encInfo.offset)
                            encOutBuf.limit(encInfo.offset + encInfo.size)
                            val safePts = if (encInfo.presentationTimeUs <= lastMuxPts) {
                                lastMuxPts + 1L
                            } else encInfo.presentationTimeUs
                            lastMuxPts = safePts
                            encInfo.presentationTimeUs = safePts
                            muxer.writeSampleData(outTrack, encOutBuf, encInfo)
                        }
                        encoder.releaseOutputBuffer(encOutIdx, false)
                        if ((encInfo.flags and MediaCodec.BUFFER_FLAG_END_OF_STREAM) != 0) {
                            encoderDone = true
                        }
                    }
                }
            }
        } finally {
            runCatching { decoder?.stop() }
            runCatching { decoder?.release() }
            runCatching { encoder?.stop() }
            runCatching { encoder?.release() }
            if (muxerStarted) runCatching { muxer?.stop() }
            runCatching { muxer?.release() }
            runCatching { extractor.release() }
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
