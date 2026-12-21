package com.example.media

import android.content.ContentValues
import android.content.Context
import android.content.Intent
import android.graphics.Bitmap
import android.graphics.Canvas
import android.graphics.Color
import android.graphics.Paint
import android.graphics.Rect
import android.graphics.RectF
import android.media.Image
import android.media.MediaCodec
import android.media.MediaCodecInfo
import android.media.MediaExtractor
import android.media.MediaFormat
import android.media.MediaMetadataRetriever
import android.media.MediaMuxer
import android.net.Uri
import android.os.Build
import android.os.Environment
import android.provider.MediaStore
import androidx.core.content.FileProvider
import com.example.data.model.CaptionAnimation
import com.example.data.model.ExportFormat
import com.example.data.model.Project
import com.example.data.model.parseHexColorInt
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.currentCoroutineContext
import kotlinx.coroutines.ensureActive
import kotlinx.coroutines.withContext
import java.io.File
import java.io.FileOutputStream
import java.nio.ByteBuffer
import java.util.Locale
import java.util.zip.ZipEntry
import java.util.zip.ZipOutputStream

data class ExportResult(
    val file: File,
    val shareUri: Uri,
    val mimeType: String,
    val galleryMessage: String
)

object CaptionExporter {

    private const val EXPORT_W = 1080
    private const val EXPORT_H = 1920
    private const val EXPORT_FPS = 30

    suspend fun exportProject(
        context: Context,
        project: Project,
        format: ExportFormat,
        onProgress: (Float, String) -> Unit
    ): Result<ExportResult> = withContext(Dispatchers.IO) {
        runCatching {
            val exportDir = File(context.cacheDir, "exports").apply { mkdirs() }
            val safeTitle = project.title.replace(Regex("[^a-zA-Z0-9_-]"), "_").ifEmpty { "capedit" }

            when (format) {
                ExportFormat.SRT -> {
                    onProgress(0.4f, "Generating SRT subtitles…")
                    val file = File(exportDir, "${safeTitle}.srt")
                    file.writeText(buildSrt(project), Charsets.UTF_8)
                    val savedMsg = saveFileToDownloads(context, file, "application/x-subrip")
                    onProgress(1f, "SRT ready")
                    ExportResult(file, fileToShareUri(context, file), "application/x-subrip", savedMsg)
                }

                ExportFormat.ASS -> {
                    onProgress(0.4f, "Generating styled ASS subtitles…")
                    val file = File(exportDir, "${safeTitle}.ass")
                    file.writeText(buildAss(project), Charsets.UTF_8)
                    val savedMsg = saveFileToDownloads(context, file, "text/x-ass")
                    onProgress(1f, "ASS ready")
                    ExportResult(file, fileToShareUri(context, file), "text/plain", savedMsg)
                }

                ExportFormat.TRANSPARENT_PNG_ZIP -> {
                    val file = exportTransparentPngZip(context, project, exportDir, safeTitle, onProgress)
                    val savedMsg = saveFileToDownloads(context, file, "application/zip")
                    ExportResult(file, fileToShareUri(context, file), "application/zip", savedMsg)
                }

                ExportFormat.BURNED_MP4 -> {
                    val file = exportBurnedInMp4(context, project, exportDir, safeTitle, onProgress)
                    val savedMsg = saveVideoToGallery(context, file)
                    ExportResult(file, fileToShareUri(context, file), "video/mp4", savedMsg)
                }
            }
        }
    }

    fun openShareSheet(context: Context, result: ExportResult) {
        val intent = Intent(Intent.ACTION_SEND).apply {
            type = result.mimeType
            putExtra(Intent.EXTRA_STREAM, result.shareUri)
            addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION)
        }
        val chooser = Intent.createChooser(intent, "Share CapEdit export").apply {
            addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
        }
        context.startActivity(chooser)
    }

    private fun fileToShareUri(context: Context, file: File): Uri =
        FileProvider.getUriForFile(context, "${context.packageName}.fileprovider", file)

    fun buildSrt(project: Project): String {
        val sb = StringBuilder()
        var index = 1
        var lastEnd = 0L
        project.segments.sortedBy { it.start }.forEach { seg ->
            val text = seg.words.joinToString(" ") { it.visibleText }.trim()
            if (text.isEmpty()) return@forEach
            val safeStart = seg.start.coerceAtLeast(lastEnd)
            val safeEnd = seg.end.coerceAtLeast(safeStart + 100L)
            lastEnd = safeEnd
            sb.append(index++).append("\n")
            sb.append(formatSrtTime(safeStart)).append(" --> ").append(formatSrtTime(safeEnd)).append("\n")
            sb.append(text).append("\n\n")
        }
        return sb.toString()
    }

    fun buildAss(project: Project): String {
        val g = project.globalStyle
        val primaryAss = argbToAssColor(parseHexColorInt(g.textColor, Color.WHITE))
        val outlineAss = argbToAssColor(parseHexColorInt(g.outlineColor, Color.BLACK))
        val backAss = argbToAssColor(parseHexColorInt(g.boxColor, 0x00000000))
        val boldFlag = if (g.bold) -1 else 0
        val italicFlag = if (g.italic) -1 else 0
        val underlineFlag = if (g.underline) -1 else 0
        val borderStyle = if (!g.boxColor.isNullOrBlank()) 3 else 1
        val fontSizePx = (g.size * 2.8f).toInt().coerceIn(28, 160)
        val posX = (EXPORT_W * (0.5f + project.boxOffsetX)).toInt()
        val posY = (EXPORT_H * (0.5f + project.boxOffsetY)).toInt()

        val sb = StringBuilder()
        sb.appendLine("[Script Info]")
        sb.appendLine("Title: ${project.title.replace("\n", " ")}")
        sb.appendLine("ScriptType: v4.00+")
        sb.appendLine("PlayResX: $EXPORT_W")
        sb.appendLine("PlayResY: $EXPORT_H")
        sb.appendLine("WrapStyle: 0")
        sb.appendLine()
        sb.appendLine("[V4+ Styles]")
        sb.appendLine("Format: Name, Fontname, Fontsize, PrimaryColour, SecondaryColour, OutlineColour, BackColour, Bold, Italic, Underline, StrikeOut, ScaleX, ScaleY, Spacing, Angle, BorderStyle, Outline, Shadow, Alignment, MarginL, MarginR, MarginV, Encoding")
        sb.appendLine("Style: Default,${g.fontFamily},$fontSizePx,$primaryAss,&H00FFFFFF,$outlineAss,$backAss,$boldFlag,$italicFlag,$underlineFlag,0,100,100,0,0,$borderStyle,${g.outlineWidth.toInt()},${if (g.shadow) 2 else 0},5,40,40,40,1")
        sb.appendLine()
        sb.appendLine("[Events]")
        sb.appendLine("Format: Layer, Start, End, Style, Name, MarginL, MarginR, MarginV, Effect, Text")

        for (seg in project.segments.sortedBy { it.start.coerceAtLeast(0L) }) {
            if (seg.words.isEmpty()) continue
            val safeStart = seg.start.coerceAtLeast(0L)
            val safeEnd = seg.end.coerceAtLeast(safeStart + 100L)
            val assRot = -g.rotationDeg // ASS rotation is CCW-positive
            val rotTag = if (kotlin.math.abs(assRot) > 0.1f) String.format(Locale.US, "\\frz%.1f", assRot) else ""
            val blurTag = if (g.glow) String.format(Locale.US, "\\blur%.1f", 3.5f * g.glowIntensity.coerceIn(0.2f, 1.5f)) else ""
            val isRightDir = seg.animationDirection == com.example.data.model.CaptionAnimationDirection.RIGHT
            val speed = seg.animationSpeed.coerceIn(0.25f, 4.0f)
            val animDur = (seg.animationDurationMs.coerceIn(1L, 10_000L) / speed).toLong().coerceIn(1L, 40_000L)
            val animTag = when {
                isRightDir && seg.animation != CaptionAnimation.NONE ->
                    "\\move(${posX - 86},$posY,$posX,$posY,0,$animDur)\\fad(${(animDur / 3).coerceAtLeast(1L)},180)"
                seg.animation == CaptionAnimation.FADE || seg.animation == CaptionAnimation.SPARKLE_FADE ->
                    "\\pos($posX,$posY)\\fad($animDur,220)"
                seg.animation == CaptionAnimation.BLUR_REVEAL ->
                    "\\pos($posX,$posY)\\blur8\\fad($animDur,180)\\t(0,$animDur,\\blur0)"
                seg.animation == CaptionAnimation.POP_IN ->
                    "\\pos($posX,$posY)\\fscx60\\fscy60\\t(0,$animDur,\\fscx100\\fscy100)"
                seg.animation == CaptionAnimation.SOFT_ZOOM ->
                    "\\pos($posX,$posY)\\fscx86\\fscy86\\fad(${(animDur / 2).coerceAtLeast(1L)},0)\\t(0,$animDur,\\fscx100\\fscy100)"
                seg.animation == CaptionAnimation.CINEMATIC_ZOOM ->
                    "\\pos($posX,$posY)\\fscx92\\fscy92\\fad(${(animDur / 3).coerceAtLeast(1L)},180)\\t(0,$animDur,\\fscx108\\fscy108)"
                seg.animation == CaptionAnimation.SMOOTH_RISE || seg.animation == CaptionAnimation.SLIDE_UP ->
                    "\\move($posX,${posY + 42},$posX,$posY,0,$animDur)\\fad(${(animDur / 2).coerceAtLeast(1L)},0)"
                seg.animation == CaptionAnimation.SLIDE_LEFT ->
                    "\\move(${posX + 90},$posY,$posX,$posY,0,$animDur)\\fad(${(animDur / 3).coerceAtLeast(1L)},0)"
                seg.animation == CaptionAnimation.FLOAT_DRIFT ->
                    "\\move($posX,${posY + 18},$posX,${posY - 12},0,$animDur)\\fad(${(animDur / 2).coerceAtLeast(1L)},180)"
                seg.animation == CaptionAnimation.GLOW_PULSE ->
                    "\\pos($posX,$posY)\\blur5\\t(0,${(animDur / 2).coerceAtLeast(1L)},\\blur10)\\t(${(animDur / 2).coerceAtLeast(1L)},$animDur,\\blur4)"
                seg.animation == CaptionAnimation.HEARTBEAT ->
                    "\\pos($posX,$posY)\\fscx100\\fscy100\\t(0,${(animDur / 4).coerceAtLeast(1L)},\\fscx112\\fscy112)\\t(${(animDur / 4).coerceAtLeast(1L)},${(animDur / 2).coerceAtLeast(2L)},\\fscx100\\fscy100)"
                seg.animation == CaptionAnimation.GLITCH_SNAP ->
                    "\\pos($posX,$posY)\\fscx116\\fscy92\\t(0,${(animDur / 3).coerceAtLeast(1L)},\\fscx96\\fscy104)\\t(${(animDur / 3).coerceAtLeast(1L)},$animDur,\\fscx100\\fscy100)"
                else -> "\\pos($posX,$posY)"
            }
            val lineText = buildString {
                append("{\\an5$animTag$rotTag$blurTag}")
                seg.words.forEachIndexed { idx, w ->
                    if (idx > 0) append(" ")
                    val escaped = escapeAssText(w.visibleText)
                    val st = w.style
                    if (st != null) {
                        val c = argbToAssColor(parseHexColorInt(st.gradientStart ?: st.textColor, Color.WHITE))
                        val oc = argbToAssColor(parseHexColorInt(st.outlineColor, Color.BLACK))
                        val fs = (st.size * 2.8f).toInt().coerceIn(28, 180)
                        val wBlur = if (st.glow) String.format(Locale.US, "\\blur%.1f", 3.5f * st.glowIntensity.coerceIn(0.2f, 1.5f)) else "\\blur0"
                        append("{\\fn${st.fontFamily}\\fs$fs\\b${if (st.bold) 1 else 0}\\i${if (st.italic) 1 else 0}\\u${if (st.underline) 1 else 0}\\1c$c\\3c$oc\\bord${st.outlineWidth.toInt()}$wBlur}")
                        append(escaped)
                        // Restore default style fields WITHOUT {\r} so \pos/\move/\frz rotation stay intact
                        val gBlur = if (g.glow) String.format(Locale.US, "\\blur%.1f", 3.5f * g.glowIntensity.coerceIn(0.2f, 1.5f)) else "\\blur0"
                        append("{\\fn${g.fontFamily}\\fs$fontSizePx\\b$boldFlag\\i$italicFlag\\u$underlineFlag\\1c$primaryAss\\3c$outlineAss\\bord${g.outlineWidth.toInt()}$gBlur}")
                    } else {
                        append(escaped)
                    }
                }
            }
            sb.appendLine("Dialogue: 0,${formatAssTime(safeStart)},${formatAssTime(safeEnd)},Default,,0,0,0,,$lineText")
        }
        return sb.toString()
    }

    private fun escapeAssText(raw: String): String =
        raw.replace("\\", "\\\\")
            .replace("{", "(")
            .replace("}", ")")
            .replace("\r\n", "\\N")
            .replace("\n", "\\N")

    private suspend fun exportTransparentPngZip(
        context: Context,
        project: Project,
        exportDir: File,
        safeTitle: String,
        onProgress: (Float, String) -> Unit
    ): File {
        val frameMs = 1000L / EXPORT_FPS
        val totalFrames = ((project.durationMs / frameMs).toInt()).coerceAtLeast(1)
        val activeFrames = (0 until totalFrames).filter { f ->
            val t = f * frameMs
            project.segments.any { t in it.start..it.end }
        }
        if (activeFrames.isEmpty()) {
            error("No caption segments to export as overlay frames.")
        }

        val zipFile = File(exportDir, "${safeTitle}_overlay_png.zip")
        val bitmap = Bitmap.createBitmap(EXPORT_W, EXPORT_H, Bitmap.Config.ARGB_8888)
        val canvas = Canvas(bitmap)

        ZipOutputStream(FileOutputStream(zipFile)).use { zos ->
            val manifest = StringBuilder("frame,timeMs\n")
            activeFrames.forEachIndexed { idx, frameIndex ->
                currentCoroutineContext().ensureActive()
                val t = frameIndex * frameMs
                bitmap.eraseColor(Color.TRANSPARENT)
                CaptionCanvasRenderer.drawCaptionOverlay(context, canvas, EXPORT_W, EXPORT_H, project, t)
                val entryName = String.format(Locale.US, "frame_%05d.png", frameIndex)
                zos.putNextEntry(ZipEntry(entryName))
                bitmap.compress(Bitmap.CompressFormat.PNG, 90, zos)
                zos.closeEntry()
                manifest.append("$entryName,$t\n")
                if (idx % 5 == 0 || idx == activeFrames.lastIndex) {
                    val progress = (idx + 1).toFloat() / activeFrames.size
                    onProgress(progress, "Rendering PNG frame ${idx + 1}/${activeFrames.size}…")
                }
            }
            zos.putNextEntry(ZipEntry("manifest.csv"))
            zos.write(manifest.toString().toByteArray(Charsets.UTF_8))
            zos.closeEntry()
        }
        bitmap.recycle()
        return zipFile
    }

    /**
     * Renders burned-in 1080x1920 30fps MP4 with exact frame presentation timestamps
     * via COLOR_FormatYUV420Flexible ByteBuffer/Image encoder so video speed strictly matches audio.
     */
    private suspend fun exportBurnedInMp4(
        context: Context,
        project: Project,
        exportDir: File,
        safeTitle: String,
        onProgress: (Float, String) -> Unit
    ): File {
        val outFile = File(exportDir, "${safeTitle}_captioned.mp4")
        if (outFile.exists()) outFile.delete()

        val format = MediaFormat.createVideoFormat(MediaFormat.MIMETYPE_VIDEO_AVC, EXPORT_W, EXPORT_H).apply {
            setInteger(MediaFormat.KEY_COLOR_FORMAT, MediaCodecInfo.CodecCapabilities.COLOR_FormatYUV420Flexible)
            setInteger(MediaFormat.KEY_BIT_RATE, 5_500_000)
            setInteger(MediaFormat.KEY_FRAME_RATE, EXPORT_FPS)
            setInteger(MediaFormat.KEY_I_FRAME_INTERVAL, 1)
        }

        val encoder = MediaCodec.createEncoderByType(MediaFormat.MIMETYPE_VIDEO_AVC)
        encoder.configure(format, null, null, MediaCodec.CONFIGURE_FLAG_ENCODE)
        encoder.start()

        val muxer = MediaMuxer(outFile.absolutePath, MediaMuxer.OutputFormat.MUXER_OUTPUT_MPEG_4)
        val audioExtractor = MediaExtractor()
        val retriever = MediaMetadataRetriever()
        var videoTrackIndex = -1
        var audioTrackOut = -1
        var audioTrackIn = -1
        var muxerStarted = false

        val frameBitmap = Bitmap.createBitmap(EXPORT_W, EXPORT_H, Bitmap.Config.ARGB_8888)
        val frameCanvas = Canvas(frameBitmap)
        val argbPixels = IntArray(EXPORT_W * EXPORT_H)

        try {
            retriever.setDataSource(project.videoPath)
            audioExtractor.setDataSource(project.videoPath)
            for (i in 0 until audioExtractor.trackCount) {
                val tf = audioExtractor.getTrackFormat(i)
                val mime = tf.getString(MediaFormat.KEY_MIME).orEmpty()
                if (mime.startsWith("audio/") && (mime.contains("mp4a") || mime.contains("aac"))) {
                    audioTrackIn = i
                    audioTrackOut = muxer.addTrack(tf)
                    audioExtractor.selectTrack(i)
                    break
                }
            }

            val totalFrames = ((project.durationMs * EXPORT_FPS) / 1000L).toInt().coerceAtLeast(1)
            val bufferInfo = MediaCodec.BufferInfo()
            val bgPaint = Paint(Paint.FILTER_BITMAP_FLAG)
            var lastVideoFrame: Bitmap? = null
            var lastSampleFrameIndex = -99
            var lastVideoPtsUs = -1L

            fun drainEncoder(endOfStream: Boolean) {
                var emptyRetries = 0
                while (true) {
                    val status = encoder.dequeueOutputBuffer(bufferInfo, if (endOfStream) 10_000L else 0L)
                    when {
                        status == MediaCodec.INFO_TRY_AGAIN_LATER -> {
                            if (!endOfStream || ++emptyRetries > 80) break
                        }
                        status == MediaCodec.INFO_OUTPUT_FORMAT_CHANGED -> {
                            if (!muxerStarted) {
                                videoTrackIndex = muxer.addTrack(encoder.outputFormat)
                                muxer.start()
                                muxerStarted = true
                            }
                        }
                        status >= 0 -> {
                            val outBuf = encoder.getOutputBuffer(status)
                            if (outBuf != null && bufferInfo.size > 0 && muxerStarted &&
                                (bufferInfo.flags and MediaCodec.BUFFER_FLAG_CODEC_CONFIG) == 0
                            ) {
                                outBuf.position(bufferInfo.offset)
                                outBuf.limit(bufferInfo.offset + bufferInfo.size)
                                val safePts = if (bufferInfo.presentationTimeUs <= lastVideoPtsUs) {
                                    lastVideoPtsUs + 1L
                                } else bufferInfo.presentationTimeUs
                                lastVideoPtsUs = safePts
                                bufferInfo.presentationTimeUs = safePts
                                muxer.writeSampleData(videoTrackIndex, outBuf, bufferInfo)
                            }
                            encoder.releaseOutputBuffer(status, false)
                            if ((bufferInfo.flags and MediaCodec.BUFFER_FLAG_END_OF_STREAM) != 0) break
                        }
                    }
                }
            }

            for (frameIdx in 0 until totalFrames) {
                currentCoroutineContext().ensureActive()
                val timeMs = (frameIdx * 1000L) / EXPORT_FPS
                val ptsUs = (frameIdx * 1_000_000L) / EXPORT_FPS

                // Sample video frame every 2 ticks (~15fps background decode, crisp 30fps caption animations)
                if (frameIdx - lastSampleFrameIndex >= 2 || lastVideoFrame == null) {
                    lastVideoFrame?.recycle()
                    lastVideoFrame = retriever.getFrameAtTime(
                        timeMs * 1000L,
                        MediaMetadataRetriever.OPTION_CLOSEST_SYNC
                    )
                    lastSampleFrameIndex = frameIdx
                }

                frameCanvas.drawColor(Color.BLACK)
                lastVideoFrame?.let { bmp ->
                    val srcRect = Rect(0, 0, bmp.width, bmp.height)
                    val dstRect = computeCenterFit(bmp.width, bmp.height, EXPORT_W, EXPORT_H)
                    frameCanvas.drawBitmap(bmp, srcRect, dstRect, bgPaint)
                }
                CaptionCanvasRenderer.drawCaptionOverlay(
                    context,
                    frameCanvas,
                    EXPORT_W,
                    EXPORT_H,
                    project,
                    timeMs
                )

                var inIdx = encoder.dequeueInputBuffer(20_000L)
                while (inIdx < 0) {
                    currentCoroutineContext().ensureActive()
                    drainEncoder(false)
                    inIdx = encoder.dequeueInputBuffer(20_000L)
                }

                val inputImage = encoder.getInputImage(inIdx)
                if (inputImage != null) {
                    try {
                        frameBitmap.getPixels(argbPixels, 0, EXPORT_W, 0, 0, EXPORT_W, EXPORT_H)
                        fillYuv420ImageFromArgb(inputImage, argbPixels, EXPORT_W, EXPORT_H)
                    } finally {
                        inputImage.close()
                    }
                    encoder.queueInputBuffer(inIdx, 0, EXPORT_W * EXPORT_H * 3 / 2, ptsUs, 0)
                } else {
                    val inBuf = encoder.getInputBuffer(inIdx)
                    if (inBuf != null) {
                        inBuf.clear()
                        frameBitmap.getPixels(argbPixels, 0, EXPORT_W, 0, 0, EXPORT_W, EXPORT_H)
                        val yuvBytes = encodeNv12Bytes(argbPixels, EXPORT_W, EXPORT_H)
                        val len = minOf(yuvBytes.size, inBuf.remaining())
                        inBuf.put(yuvBytes, 0, len)
                        encoder.queueInputBuffer(inIdx, 0, len, ptsUs, 0)
                    } else {
                        encoder.queueInputBuffer(inIdx, 0, 0, ptsUs, 0)
                    }
                }

                drainEncoder(false)

                if (frameIdx % 4 == 0 || frameIdx == totalFrames - 1) {
                    val p = ((frameIdx + 1).toFloat() / totalFrames) * 0.92f
                    onProgress(p, "Encoding frame ${frameIdx + 1}/$totalFrames (1080×1920 • 30fps)…")
                }
            }

            lastVideoFrame?.recycle()

            // Signal end of stream cleanly
            var eosIdx = encoder.dequeueInputBuffer(20_000L)
            while (eosIdx < 0) {
                drainEncoder(false)
                eosIdx = encoder.dequeueInputBuffer(20_000L)
            }
            val endPtsUs = (totalFrames * 1_000_000L) / EXPORT_FPS
            encoder.queueInputBuffer(eosIdx, 0, 0, endPtsUs, MediaCodec.BUFFER_FLAG_END_OF_STREAM)
            drainEncoder(true)

            // Mux original AAC audio with strict monotonic PTS
            if (muxerStarted && audioTrackIn >= 0 && audioTrackOut >= 0) {
                onProgress(0.95f, "Muxing original audio…")
                val af = audioExtractor.getTrackFormat(audioTrackIn)
                val maxAudioBytes = if (af.containsKey(MediaFormat.KEY_MAX_INPUT_SIZE)) {
                    af.getInteger(MediaFormat.KEY_MAX_INPUT_SIZE).coerceAtLeast(512 * 1024)
                } else 512 * 1024
                val buf = ByteBuffer.allocate(maxAudioBytes)
                val info = MediaCodec.BufferInfo()
                var lastAudioPtsUs = -1L
                val maxDurationUs = project.durationMs * 1000L + 250_000L
                while (true) {
                    val size = audioExtractor.readSampleData(buf, 0)
                    if (size < 0) break
                    val rawPts = audioExtractor.sampleTime.coerceAtLeast(0L)
                    if (rawPts > maxDurationUs) break
                    val safePts = if (rawPts <= lastAudioPtsUs) lastAudioPtsUs + 1L else rawPts
                    lastAudioPtsUs = safePts
                    info.offset = 0
                    info.size = size
                    info.presentationTimeUs = safePts
                    info.flags = if ((audioExtractor.sampleFlags and MediaExtractor.SAMPLE_FLAG_SYNC) != 0) {
                        MediaCodec.BUFFER_FLAG_KEY_FRAME
                    } else 0
                    muxer.writeSampleData(audioTrackOut, buf, info)
                    audioExtractor.advance()
                }
            }

            onProgress(1f, "Export complete")
        } finally {
            frameBitmap.recycle()
            runCatching { encoder.stop() }
            runCatching { encoder.release() }
            if (muxerStarted) runCatching { muxer.stop() }
            runCatching { muxer.release() }
            runCatching { audioExtractor.release() }
            runCatching { retriever.release() }
        }

        return outFile
    }

    private fun fillYuv420ImageFromArgb(image: Image, argb: IntArray, width: Int, height: Int) {
        val yPlane = image.planes[0]
        val uPlane = image.planes[1]
        val vPlane = image.planes[2]

        val yBuf = yPlane.buffer
        val uBuf = uPlane.buffer
        val vBuf = vPlane.buffer

        val yRowStride = yPlane.rowStride
        val yPixelStride = yPlane.pixelStride
        val uRowStride = uPlane.rowStride
        val uPixelStride = uPlane.pixelStride
        val vRowStride = vPlane.rowStride
        val vPixelStride = vPlane.pixelStride

        var i = 0
        for (y in 0 until height) {
            val yRowOffset = y * yRowStride
            val uvRow = y shr 1
            val uRowOffset = uvRow * uRowStride
            val vRowOffset = uvRow * vRowStride
            for (x in 0 until width) {
                val c = argb[i++]
                val r = (c shr 16) and 0xFF
                val g = (c shr 8) and 0xFF
                val b = c and 0xFF

                val luma = (((66 * r + 129 * g + 25 * b + 128) shr 8) + 16).coerceIn(0, 255)
                yBuf.put(yRowOffset + x * yPixelStride, luma.toByte())

                if ((y and 1) == 0 && (x and 1) == 0) {
                    val uvCol = x shr 1
                    val uVal = (((-38 * r - 74 * g + 112 * b + 128) shr 8) + 128).coerceIn(0, 255)
                    val vVal = (((112 * r - 94 * g - 18 * b + 128) shr 8) + 128).coerceIn(0, 255)
                    uBuf.put(uRowOffset + uvCol * uPixelStride, uVal.toByte())
                    vBuf.put(vRowOffset + uvCol * vPixelStride, vVal.toByte())
                }
            }
        }
    }

    private fun encodeNv12Bytes(argb: IntArray, width: Int, height: Int): ByteArray {
        val frameSize = width * height
        val yuv = ByteArray(frameSize * 3 / 2)
        var yIndex = 0
        var uvIndex = frameSize
        for (y in 0 until height) {
            for (x in 0 until width) {
                val c = argb[y * width + x]
                val r = (c shr 16) and 0xFF
                val g = (c shr 8) and 0xFF
                val b = c and 0xFF
                yuv[yIndex++] = ((((66 * r + 129 * g + 25 * b + 128) shr 8) + 16).coerceIn(0, 255)).toByte()
                if ((y and 1) == 0 && (x and 1) == 0) {
                    yuv[uvIndex++] = ((((-38 * r - 74 * g + 112 * b + 128) shr 8) + 128).coerceIn(0, 255)).toByte()
                    yuv[uvIndex++] = ((((112 * r - 94 * g - 18 * b + 128) shr 8) + 128).coerceIn(0, 255)).toByte()
                }
            }
        }
        return yuv
    }

    private fun computeCenterFit(srcW: Int, srcH: Int, dstW: Int, dstH: Int): RectF {
        val srcAspect = srcW.toFloat() / srcH.coerceAtLeast(1)
        val dstAspect = dstW.toFloat() / dstH.coerceAtLeast(1)
        return if (srcAspect > dstAspect) {
            val scaledH = dstW / srcAspect
            val top = (dstH - scaledH) / 2f
            RectF(0f, top, dstW.toFloat(), top + scaledH)
        } else {
            val scaledW = dstH * srcAspect
            val left = (dstW - scaledW) / 2f
            RectF(left, 0f, left + scaledW, dstH.toFloat())
        }
    }

    private fun saveVideoToGallery(context: Context, file: File): String {
        return try {
            val values = ContentValues().apply {
                put(MediaStore.Video.Media.DISPLAY_NAME, file.name)
                put(MediaStore.Video.Media.MIME_TYPE, "video/mp4")
                if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q) {
                    put(MediaStore.Video.Media.RELATIVE_PATH, "${Environment.DIRECTORY_MOVIES}/CapEdit")
                    put(MediaStore.Video.Media.IS_PENDING, 1)
                }
            }
            val uri = context.contentResolver.insert(MediaStore.Video.Media.EXTERNAL_CONTENT_URI, values)
                ?: return "Ready to share"
            context.contentResolver.openOutputStream(uri)?.use { out ->
                file.inputStream().use { inp -> inp.copyTo(out) }
            }
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q) {
                values.clear()
                values.put(MediaStore.Video.Media.IS_PENDING, 0)
                context.contentResolver.update(uri, values, null, null)
            }
            "Saved to Gallery › Movies/CapEdit"
        } catch (_: Throwable) {
            "Ready to share"
        }
    }

    private fun saveFileToDownloads(context: Context, file: File, mimeType: String): String {
        return try {
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q) {
                val values = ContentValues().apply {
                    put(MediaStore.Downloads.DISPLAY_NAME, file.name)
                    put(MediaStore.Downloads.MIME_TYPE, mimeType)
                    put(MediaStore.Downloads.RELATIVE_PATH, "${Environment.DIRECTORY_DOWNLOADS}/CapEdit")
                    put(MediaStore.Downloads.IS_PENDING, 1)
                }
                val uri = context.contentResolver.insert(MediaStore.Downloads.EXTERNAL_CONTENT_URI, values)
                    ?: return "Ready to share"
                context.contentResolver.openOutputStream(uri)?.use { out ->
                    file.inputStream().use { inp -> inp.copyTo(out) }
                }
                values.clear()
                values.put(MediaStore.Downloads.IS_PENDING, 0)
                context.contentResolver.update(uri, values, null, null)
                "Saved to Downloads/CapEdit"
            } else {
                "Ready to share"
            }
        } catch (_: Throwable) {
            "Ready to share"
        }
    }

    private fun formatSrtTime(ms: Long): String {
        val t = ms.coerceAtLeast(0L)
        val h = t / 3_600_000L
        val m = (t % 3_600_000L) / 60_000L
        val s = (t % 60_000L) / 1000L
        val millis = t % 1000L
        return String.format(Locale.US, "%02d:%02d:%02d,%03d", h, m, s, millis)
    }

    private fun formatAssTime(ms: Long): String {
        val t = ms.coerceAtLeast(0L)
        val h = t / 3_600_000L
        val m = (t % 3_600_000L) / 60_000L
        val s = (t % 60_000L) / 1000L
        val cs = (t % 1000L) / 10L
        return String.format(Locale.US, "%d:%02d:%02d.%02d", h, m, s, cs)
    }

    private fun argbToAssColor(argb: Int): String {
        val a = (255 - Color.alpha(argb)).coerceIn(0, 255)
        val r = Color.red(argb)
        val g = Color.green(argb)
        val b = Color.blue(argb)
        return String.format(Locale.US, "&H%02X%02X%02X%02X", a, b, g, r)
    }
}
