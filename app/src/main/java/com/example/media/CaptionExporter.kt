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
import com.example.data.model.effectiveStyleFor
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
        project.segments.forEachIndexed { idx, seg ->
            val text = seg.words.joinToString(" ") { it.visibleText }
            sb.append(idx + 1).append("\n")
            sb.append(formatSrtTime(seg.start)).append(" --> ").append(formatSrtTime(seg.end)).append("\n")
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
        val fontSizePx = (g.size * 2.8f).toInt().coerceIn(28, 160)
        val posX = (EXPORT_W * (0.5f + project.boxOffsetX)).toInt()
        val posY = (EXPORT_H * (0.5f + project.boxOffsetY)).toInt()

        val sb = StringBuilder()
        sb.appendLine("[Script Info]")
        sb.appendLine("Title: ${project.title}")
        sb.appendLine("ScriptType: v4.00+")
        sb.appendLine("PlayResX: $EXPORT_W")
        sb.appendLine("PlayResY: $EXPORT_H")
        sb.appendLine("WrapStyle: 0")
        sb.appendLine()
        sb.appendLine("[V4+ Styles]")
        sb.appendLine("Format: Name, Fontname, Fontsize, PrimaryColour, SecondaryColour, OutlineColour, BackColour, Bold, Italic, Underline, StrikeOut, ScaleX, ScaleY, Spacing, Angle, BorderStyle, Outline, Shadow, Alignment, MarginL, MarginR, MarginV, Encoding")
        sb.appendLine("Style: Default,${g.fontFamily},$fontSizePx,$primaryAss,&H00FFFFFF,$outlineAss,$backAss,$boldFlag,$italicFlag,$underlineFlag,0,100,100,0,0,1,${g.outlineWidth.toInt()},${if (g.shadow) 2 else 0},5,40,40,40,1")
        sb.appendLine()
        sb.appendLine("[Events]")
        sb.appendLine("Format: Layer, Start, End, Style, Name, MarginL, MarginR, MarginV, Effect, Text")

        for (seg in project.segments) {
            val animTag = when (seg.animation) {
                CaptionAnimation.FADE -> "\\fad(${seg.animationDurationMs},120)"
                CaptionAnimation.POP_IN -> "\\fscx60\\fscy60\\t(0,${seg.animationDurationMs},\\fscx100\\fscy100)"
                else -> ""
            }
            val lineText = buildString {
                append("{\\an5\\pos($posX,$posY)$animTag}")
                seg.words.forEachIndexed { idx, w ->
                    if (idx > 0) append(" ")
                    val st = w.style
                    if (st != null) {
                        val c = argbToAssColor(parseHexColorInt(st.gradientStart ?: st.textColor, Color.WHITE))
                        val oc = argbToAssColor(parseHexColorInt(st.outlineColor, Color.BLACK))
                        val fs = (st.size * 2.8f).toInt().coerceIn(28, 180)
                        append("{\\fn${st.fontFamily}\\fs$fs\\b${if (st.bold) 1 else 0}\\i${if (st.italic) 1 else 0}\\u${if (st.underline) 1 else 0}\\1c$c\\3c$oc\\bord${st.outlineWidth.toInt()}}")
                        append(w.visibleText)
                        append("{\\r}")
                    } else {
                        append(w.visibleText)
                    }
                }
            }
            sb.appendLine("Dialogue: 0,${formatAssTime(seg.start)},${formatAssTime(seg.end)},Default,,0,0,0,,$lineText")
        }
        return sb.toString()
    }

    private suspend fun exportTransparentPngZip(
        context: Context,
        project: Project,
        exportDir: File,
        safeTitle: String,
        onProgress: (Float, String) -> Unit
    ): File {
        val zipFile = File(exportDir, "${safeTitle}_overlay_png.zip")
        val frameMs = 1000L / EXPORT_FPS
        val totalFrames = ((project.durationMs / frameMs).toInt()).coerceAtLeast(1)
        val activeFrames = (0 until totalFrames).filter { f ->
            val t = f * frameMs
            project.segments.any { t in it.start..it.end }
        }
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
                    val progress = (idx + 1).toFloat() / activeFrames.size.coerceAtLeast(1)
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
            setInteger(MediaFormat.KEY_COLOR_FORMAT, MediaCodecInfo.CodecCapabilities.COLOR_FormatSurface)
            setInteger(MediaFormat.KEY_BIT_RATE, 6_000_000)
            setInteger(MediaFormat.KEY_FRAME_RATE, EXPORT_FPS)
            setInteger(MediaFormat.KEY_I_FRAME_INTERVAL, 1)
        }

        val encoder = MediaCodec.createEncoderByType(MediaFormat.MIMETYPE_VIDEO_AVC)
        encoder.configure(format, null, null, MediaCodec.CONFIGURE_FLAG_ENCODE)
        val inputSurface = encoder.createInputSurface()
        encoder.start()

        val muxer = MediaMuxer(outFile.absolutePath, MediaMuxer.OutputFormat.MUXER_OUTPUT_MPEG_4)
        val audioExtractor = MediaExtractor()
        val retriever = MediaMetadataRetriever()
        var videoTrackIndex = -1
        var audioTrackOut = -1
        var audioTrackIn = -1
        var muxerStarted = false

        try {
            retriever.setDataSource(project.videoPath)
            audioExtractor.setDataSource(project.videoPath)
            for (i in 0 until audioExtractor.trackCount) {
                val tf = audioExtractor.getTrackFormat(i)
                if (tf.getString(MediaFormat.KEY_MIME).orEmpty().startsWith("audio/")) {
                    audioTrackIn = i
                    audioTrackOut = muxer.addTrack(tf)
                    audioExtractor.selectTrack(i)
                    break
                }
            }

            val totalFrames = ((project.durationMs * EXPORT_FPS) / 1000L).toInt().coerceAtLeast(1)
            val bufferInfo = MediaCodec.BufferInfo()
            val bgPaint = Paint(Paint.FILTER_BITMAP_FLAG)

            // Cache video frame slightly (15fps video sampling blended over 30fps crisp caption animation)
            var lastVideoFrame: Bitmap? = null
            var lastSampleFrameIndex = -99

            fun drainEncoder(endOfStream: Boolean) {
                if (endOfStream) encoder.signalEndOfInputStream()
                while (true) {
                    val status = encoder.dequeueOutputBuffer(bufferInfo, 10_000L)
                    when {
                        status == MediaCodec.INFO_TRY_AGAIN_LATER -> {
                            if (!endOfStream) break
                        }
                        status == MediaCodec.INFO_OUTPUT_FORMAT_CHANGED -> {
                            videoTrackIndex = muxer.addTrack(encoder.outputFormat)
                            muxer.start()
                            muxerStarted = true
                        }
                        status >= 0 -> {
                            val outBuf = encoder.getOutputBuffer(status)
                            if (outBuf != null && bufferInfo.size > 0 && muxerStarted) {
                                if ((bufferInfo.flags and MediaCodec.BUFFER_FLAG_CODEC_CONFIG) == 0) {
                                    outBuf.position(bufferInfo.offset)
                                    outBuf.limit(bufferInfo.offset + bufferInfo.size)
                                    muxer.writeSampleData(videoTrackIndex, outBuf, bufferInfo)
                                }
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

                // Sample video frame every 2 ticks (~15fps background decode, 30fps smooth caption motion)
                if (frameIdx - lastSampleFrameIndex >= 2 || lastVideoFrame == null) {
                    lastVideoFrame?.recycle()
                    lastVideoFrame = retriever.getFrameAtTime(
                        timeMs * 1000L,
                        MediaMetadataRetriever.OPTION_CLOSEST_SYNC
                    )
                    lastSampleFrameIndex = frameIdx
                }

                val canvas = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.M) {
                    inputSurface.lockHardwareCanvas()
                } else {
                    inputSurface.lockCanvas(null)
                }
                try {
                    canvas.drawColor(Color.BLACK)
                    lastVideoFrame?.let { bmp ->
                        val srcRect = Rect(0, 0, bmp.width, bmp.height)
                        val dstRect = computeCenterCropOrFit(bmp.width, bmp.height, EXPORT_W, EXPORT_H)
                        canvas.drawBitmap(bmp, srcRect, dstRect, bgPaint)
                    }
                    CaptionCanvasRenderer.drawCaptionOverlay(
                        context,
                        canvas,
                        EXPORT_W,
                        EXPORT_H,
                        project,
                        timeMs
                    )
                } finally {
                    inputSurface.unlockCanvasAndPost(canvas)
                }

                drainEncoder(false)

                if (frameIdx % 4 == 0 || frameIdx == totalFrames - 1) {
                    val p = ((frameIdx + 1).toFloat() / totalFrames) * 0.92f
                    onProgress(p, "Encoding frame ${frameIdx + 1}/$totalFrames (1080×1920)…")
                }
            }

            lastVideoFrame?.recycle()
            drainEncoder(true)

            // Copy original audio track into muxed MP4
            if (muxerStarted && audioTrackIn >= 0 && audioTrackOut >= 0) {
                onProgress(0.95f, "Muxing original audio…")
                val buf = ByteBuffer.allocate(512 * 1024)
                val info = MediaCodec.BufferInfo()
                while (true) {
                    val size = audioExtractor.readSampleData(buf, 0)
                    if (size < 0) break
                    info.offset = 0
                    info.size = size
                    info.presentationTimeUs = audioExtractor.sampleTime.coerceAtLeast(0L)
                    info.flags = if ((audioExtractor.sampleFlags and MediaExtractor.SAMPLE_FLAG_SYNC) != 0) {
                        MediaCodec.BUFFER_FLAG_KEY_FRAME
                    } else {
                        0
                    }
                    muxer.writeSampleData(audioTrackOut, buf, info)
                    audioExtractor.advance()
                }
            }

            onProgress(1f, "Export complete")
        } finally {
            runCatching { encoder.stop() }
            runCatching { encoder.release() }
            runCatching { inputSurface.release() }
            if (muxerStarted) {
                runCatching { muxer.stop() }
            }
            runCatching { muxer.release() }
            runCatching { audioExtractor.release() }
            runCatching { retriever.release() }
        }

        return outFile
    }

    private fun computeCenterCropOrFit(srcW: Int, srcH: Int, dstW: Int, dstH: Int): RectF {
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
