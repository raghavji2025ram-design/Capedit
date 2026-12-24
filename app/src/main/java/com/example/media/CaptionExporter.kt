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
import android.media.MediaScannerConnection
import android.net.Uri
import android.os.Build
import android.os.Environment
import android.provider.MediaStore
import android.util.Log
import androidx.core.content.FileProvider
import com.example.data.model.CaptionAnimation
import com.example.data.model.ExportFormat
import com.example.data.model.Project
import com.example.data.model.parseHexColorInt
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.currentCoroutineContext
import kotlinx.coroutines.ensureActive
import kotlinx.coroutines.withContext
import java.io.BufferedOutputStream
import java.io.File
import java.io.FileOutputStream
import java.nio.ByteBuffer
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale
import java.util.zip.ZipEntry
import java.util.zip.ZipOutputStream

data class ExportResult(
    val file: File,
    val shareUri: Uri,
    val mimeType: String,
    val galleryMessage: String,
    val savedToGallery: Boolean = true,
    val savedUri: Uri? = null,
    val fileSizeBytes: Long = 0L,
    val saveError: String? = null
)

private data class GallerySaveOutcome(
    val saved: Boolean,
    val uri: Uri?,
    val message: String,
    val error: String? = null
)

private const val EXPORTER_TAG = "CaptionExporter"

object CaptionExporter {

    private data class SourceVideoSpecs(
        val rawWidth: Int,
        val rawHeight: Int,
        val rotationDeg: Int,
        val displayWidth: Int,
        val displayHeight: Int,
        val fps: Int,
        val bitrate: Int,
        val durationMs: Long
    )

    private fun probeVideoSpecs(videoPath: String, fallbackDurationMs: Long): SourceVideoSpecs {
        val retriever = MediaMetadataRetriever()
        val extractor = MediaExtractor()
        var rawW = 1080
        var rawH = 1920
        var rotation = 0
        var durationMs = fallbackDurationMs.coerceAtLeast(1000L)
        var detectedBitrate = 0
        var detectedFps = 0f

        try {
            retriever.setDataSource(videoPath)
            retriever.extractMetadata(MediaMetadataRetriever.METADATA_KEY_VIDEO_WIDTH)?.toIntOrNull()?.let {
                if (it > 0) rawW = it
            }
            retriever.extractMetadata(MediaMetadataRetriever.METADATA_KEY_VIDEO_HEIGHT)?.toIntOrNull()?.let {
                if (it > 0) rawH = it
            }
            retriever.extractMetadata(MediaMetadataRetriever.METADATA_KEY_VIDEO_ROTATION)?.toIntOrNull()?.let {
                rotation = ((it % 360) + 360) % 360
            }
            retriever.extractMetadata(MediaMetadataRetriever.METADATA_KEY_DURATION)?.toLongOrNull()?.let {
                if (it > 0L) durationMs = maxOf(durationMs, it)
            }
            retriever.extractMetadata(MediaMetadataRetriever.METADATA_KEY_BITRATE)?.toIntOrNull()?.let {
                if (it > 0) detectedBitrate = it
            }
        } catch (_: Throwable) {
        } finally {
            runCatching { retriever.release() }
        }

        try {
            extractor.setDataSource(videoPath)
            for (i in 0 until extractor.trackCount) {
                val tf = extractor.getTrackFormat(i)
                val mime = tf.getString(MediaFormat.KEY_MIME).orEmpty()
                if (mime.startsWith("video/")) {
                    if (tf.containsKey(MediaFormat.KEY_WIDTH)) {
                        val w = tf.getInteger(MediaFormat.KEY_WIDTH)
                        if (w > 0) rawW = w
                    }
                    if (tf.containsKey(MediaFormat.KEY_HEIGHT)) {
                        val h = tf.getInteger(MediaFormat.KEY_HEIGHT)
                        if (h > 0) rawH = h
                    }
                    if (tf.containsKey(MediaFormat.KEY_ROTATION)) {
                        rotation = ((tf.getInteger(MediaFormat.KEY_ROTATION) % 360) + 360) % 360
                    }
                    if (tf.containsKey(MediaFormat.KEY_FRAME_RATE)) {
                        detectedFps = try {
                            tf.getInteger(MediaFormat.KEY_FRAME_RATE).toFloat()
                        } catch (_: Throwable) {
                            try { tf.getFloat(MediaFormat.KEY_FRAME_RATE) } catch (_: Throwable) { 0f }
                        }
                    }
                    if (detectedFps <= 1f) {
                        // Estimate true FPS from actual video sample count
                        extractor.selectTrack(i)
                        var sampleCount = 0
                        var firstPts = -1L
                        var lastPts = 0L
                        while (extractor.sampleTime >= 0L && sampleCount < 1800) {
                            val t = extractor.sampleTime
                            if (firstPts < 0L) firstPts = t
                            lastPts = t
                            sampleCount++
                            if (!extractor.advance()) break
                        }
                        val spanSec = ((lastPts - firstPts).coerceAtLeast(1L)) / 1_000_000f
                        if (sampleCount >= 4 && spanSec > 0.1f) {
                            detectedFps = sampleCount / spanSec
                        }
                    }
                    break
                }
            }
        } catch (_: Throwable) {
        } finally {
            runCatching { extractor.release() }
        }

        val fps = if (detectedFps > 1f) {
            when {
                detectedFps >= 55f -> 60
                detectedFps >= 45f -> 50
                detectedFps >= 28f -> 30
                detectedFps >= 24.5f -> 25
                else -> 24
            }
        } else 30

        val isRotated = rotation == 90 || rotation == 270
        val dispW = (if (isRotated) rawH else rawW).coerceAtLeast(2) and -2
        val dispH = (if (isRotated) rawW else rawH).coerceAtLeast(2) and -2

        val pixels = dispW.toLong() * dispH.toLong()
        val qualityFloor = ((pixels * fps) / 8L).toInt().coerceIn(5_000_000, 22_000_000)
        val bitrate = if (detectedBitrate > 0) {
            maxOf(detectedBitrate, qualityFloor).coerceIn(5_000_000, 24_000_000)
        } else {
            qualityFloor
        }

        return SourceVideoSpecs(
            rawWidth = rawW,
            rawHeight = rawH,
            rotationDeg = rotation,
            displayWidth = dispW,
            displayHeight = dispH,
            fps = fps,
            bitrate = bitrate,
            durationMs = durationMs
        )
    }

    private fun resolveSupportedEncoderSize(
        encoder: MediaCodec,
        desiredW: Int,
        desiredH: Int
    ): Pair<Int, Int> {
        val caps = runCatching {
            encoder.codecInfo.getCapabilitiesForType(MediaFormat.MIMETYPE_VIDEO_AVC)?.videoCapabilities
        }.getOrNull()
        val alignW = (caps?.widthAlignment ?: 2).coerceAtLeast(2)
        val alignH = (caps?.heightAlignment ?: 2).coerceAtLeast(2)
        fun alignDown(v: Int, align: Int): Int = ((v / align) * align).coerceAtLeast(align)

        val alignedW = alignDown(desiredW, alignW)
        val alignedH = alignDown(desiredH, alignH)
        if (caps == null || caps.isSizeSupported(alignedW, alignedH)) {
            return alignedW to alignedH
        }

        val maxSide = maxOf(alignedW, alignedH).toFloat()
        for (targetMax in listOf(1920f, 1600f, 1280f, 1080f, 960f, 720f)) {
            if (maxSide <= targetMax) continue
            val scale = targetMax / maxSide
            val sw = alignDown((alignedW * scale).toInt(), alignW)
            val sh = alignDown((alignedH * scale).toInt(), alignH)
            if (caps.isSizeSupported(sw, sh)) return sw to sh
        }
        return alignDown(caps.supportedWidths.upper.coerceAtMost(alignedW), alignW) to
            alignDown(caps.supportedHeights.upper.coerceAtMost(alignedH), alignH)
    }

    suspend fun exportProject(
        context: Context,
        project: Project,
        format: ExportFormat,
        onProgress: (Float, String) -> Unit
    ): Result<ExportResult> = withContext(Dispatchers.IO) {
        runCatching {
            val exportDir = File(context.cacheDir, "exports").apply { mkdirs() }
            val safeTitle = project.title.replace(Regex("[^a-zA-Z0-9_-]"), "_").ifEmpty { "capedit" }
            val stamp = SimpleDateFormat("yyyyMMdd_HHmmss", Locale.US).format(Date())

            when (format) {
                ExportFormat.SRT -> {
                    onProgress(0.4f, "Generating SRT subtitles…")
                    val file = File(exportDir, "${safeTitle}_${stamp}.srt")
                    file.writeText(buildSrt(project), Charsets.UTF_8)
                    val outcome = saveFileToDownloads(context, file, "application/x-subrip")
                    onProgress(1f, outcome.message)
                    ExportResult(
                        file = file,
                        shareUri = fileToShareUri(context, file),
                        mimeType = "application/x-subrip",
                        galleryMessage = outcome.message,
                        savedToGallery = outcome.saved,
                        savedUri = outcome.uri,
                        fileSizeBytes = file.length(),
                        saveError = outcome.error
                    )
                }

                ExportFormat.ASS -> {
                    onProgress(0.4f, "Generating styled ASS subtitles…")
                    val file = File(exportDir, "${safeTitle}_${stamp}.ass")
                    file.writeText(buildAss(project), Charsets.UTF_8)
                    val outcome = saveFileToDownloads(context, file, "text/x-ass")
                    onProgress(1f, outcome.message)
                    ExportResult(
                        file = file,
                        shareUri = fileToShareUri(context, file),
                        mimeType = "text/plain",
                        galleryMessage = outcome.message,
                        savedToGallery = outcome.saved,
                        savedUri = outcome.uri,
                        fileSizeBytes = file.length(),
                        saveError = outcome.error
                    )
                }

                ExportFormat.TRANSPARENT_PNG_ZIP -> {
                    val file = exportTransparentPngZip(context, project, exportDir, "${safeTitle}_${stamp}", onProgress)
                    val outcome = saveFileToDownloads(context, file, "application/zip")
                    onProgress(1f, outcome.message)
                    ExportResult(
                        file = file,
                        shareUri = fileToShareUri(context, file),
                        mimeType = "application/zip",
                        galleryMessage = outcome.message,
                        savedToGallery = outcome.saved,
                        savedUri = outcome.uri,
                        fileSizeBytes = file.length(),
                        saveError = outcome.error
                    )
                }

                ExportFormat.BURNED_MP4 -> {
                    val specs = if (project.videoPath.isNotBlank() && File(project.videoPath).exists()) {
                        probeVideoSpecs(project.videoPath, project.durationMs)
                    } else {
                        error("Source video file is missing. Re-import the video and try again.")
                    }
                    val file = exportBurnedInMp4(context, project, exportDir, "${safeTitle}_${stamp}", specs, onProgress)
                    onProgress(0.98f, "Saving video to Gallery…")
                    val outcome = saveVideoToGallery(
                        context = context,
                        file = file,
                        durationMs = specs.durationMs,
                        width = specs.displayWidth,
                        height = specs.displayHeight
                    )
                    onProgress(1f, outcome.message)
                    ExportResult(
                        file = file,
                        shareUri = fileToShareUri(context, file),
                        mimeType = "video/mp4",
                        galleryMessage = outcome.message,
                        savedToGallery = outcome.saved,
                        savedUri = outcome.uri,
                        fileSizeBytes = file.length(),
                        saveError = outcome.error
                    )
                }
            }
        }
    }

    suspend fun retrySaveToGallery(context: Context, result: ExportResult): ExportResult =
        withContext(Dispatchers.IO) {
            val outcome = if (result.mimeType == "video/mp4") {
                val retriever = MediaMetadataRetriever()
                var dur = 0L
                var w = 0
                var h = 0
                runCatching {
                    retriever.setDataSource(result.file.absolutePath)
                    dur = retriever.extractMetadata(MediaMetadataRetriever.METADATA_KEY_DURATION)?.toLongOrNull() ?: 0L
                    w = retriever.extractMetadata(MediaMetadataRetriever.METADATA_KEY_VIDEO_WIDTH)?.toIntOrNull() ?: 0
                    h = retriever.extractMetadata(MediaMetadataRetriever.METADATA_KEY_VIDEO_HEIGHT)?.toIntOrNull() ?: 0
                }
                runCatching { retriever.release() }
                saveVideoToGallery(context, result.file, dur, w, h)
            } else {
                saveFileToDownloads(context, result.file, result.mimeType)
            }
            result.copy(
                galleryMessage = outcome.message,
                savedToGallery = outcome.saved,
                savedUri = outcome.uri ?: result.savedUri,
                fileSizeBytes = result.file.length(),
                saveError = outcome.error
            )
        }

    fun openShareSheet(context: Context, result: ExportResult) {
        val intent = Intent(Intent.ACTION_SEND).apply {
            type = result.mimeType
            putExtra(Intent.EXTRA_STREAM, result.savedUri ?: result.shareUri)
            addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION)
        }
        val chooser = Intent.createChooser(intent, "Share CapEdit export").apply {
            addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
        }
        context.startActivity(chooser)
    }

    fun openInGallery(context: Context, result: ExportResult) {
        val targetUri = result.savedUri ?: result.shareUri
        val intent = Intent(Intent.ACTION_VIEW).apply {
            setDataAndType(targetUri, result.mimeType)
            addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION or Intent.FLAG_ACTIVITY_NEW_TASK)
        }
        val chooser = Intent.createChooser(intent, "Open exported file").apply {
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
        val specs = if (project.videoPath.isNotBlank() && File(project.videoPath).exists()) {
            probeVideoSpecs(project.videoPath, project.durationMs)
        } else {
            SourceVideoSpecs(1080, 1920, 0, 1080, 1920, 30, 8_000_000, project.durationMs)
        }
        val assW = specs.displayWidth
        val assH = specs.displayHeight
        val g = project.globalStyle
        val primaryAss = argbToAssColor(parseHexColorInt(g.textColor, Color.WHITE))
        val outlineAss = argbToAssColor(parseHexColorInt(g.outlineColor, Color.BLACK))
        val backAss = argbToAssColor(parseHexColorInt(g.boxColor, 0x00000000))
        val boldFlag = if (g.bold) -1 else 0
        val italicFlag = if (g.italic) -1 else 0
        val underlineFlag = if (g.underline) -1 else 0
        val borderStyle = if (!g.boxColor.isNullOrBlank()) 3 else 1
        val fontSizeScale = assW / 1080f
        val fontSizePx = (g.size * 2.8f * fontSizeScale).toInt().coerceIn(22, 180)
        val posX = (assW * (0.5f + project.boxOffsetX)).toInt()
        val posY = (assH * (0.5f + project.boxOffsetY)).toInt()

        val sb = StringBuilder()
        sb.appendLine("[Script Info]")
        sb.appendLine("Title: ${project.title.replace("\n", " ")}")
        sb.appendLine("ScriptType: v4.00+")
        sb.appendLine("PlayResX: $assW")
        sb.appendLine("PlayResY: $assH")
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
            val posX = (assW * (0.5f + com.example.data.model.effectiveBoxOffsetX(seg, project))).toInt()
            val posY = (assH * (0.5f + com.example.data.model.effectiveBoxOffsetY(seg, project))).toInt()
            val safeStart = seg.start.coerceAtLeast(0L)
            val safeEnd = seg.end.coerceAtLeast(safeStart + 100L)
            val assRot = -g.rotationDeg // ASS rotation is CCW-positive
            val rotTag = if (kotlin.math.abs(assRot) > 0.1f) String.format(Locale.US, "\\frz%.1f", assRot) else ""
            val blurTag = if (g.glow) String.format(Locale.US, "\\blur%.1f", 3.5f * g.glowIntensity.coerceIn(0.05f, 2.5f)) else ""
            val isRightDir = seg.animationDirection == com.example.data.model.CaptionAnimationDirection.RIGHT
            val speed = seg.animationSpeed.coerceIn(0.25f, 4.0f)
            val animDur = (seg.animationDurationMs.coerceIn(1L, 10_000L) / speed).toLong().coerceIn(1L, 40_000L)
            val moveDist = (86 * fontSizeScale).toInt()
            val animTag = when {
                isRightDir && seg.animation != CaptionAnimation.NONE ->
                    "\\move(${posX - moveDist},$posY,$posX,$posY,0,$animDur)\\fad(${(animDur / 3).coerceAtLeast(1L)},180)"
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
                    "\\move($posX,${posY + (42 * fontSizeScale).toInt()},$posX,$posY,0,$animDur)\\fad(${(animDur / 2).coerceAtLeast(1L)},0)"
                seg.animation == CaptionAnimation.SLIDE_LEFT ->
                    "\\move(${posX + moveDist},$posY,$posX,$posY,0,$animDur)\\fad(${(animDur / 3).coerceAtLeast(1L)},0)"
                seg.animation == CaptionAnimation.FLOAT_DRIFT ->
                    "\\move($posX,${posY + (18 * fontSizeScale).toInt()},$posX,${posY - (12 * fontSizeScale).toInt()},0,$animDur)\\fad(${(animDur / 2).coerceAtLeast(1L)},180)"
                seg.animation == CaptionAnimation.GLOW_PULSE ->
                    "\\pos($posX,$posY)\\blur5\\t(0,${(animDur / 2).coerceAtLeast(1L)},\\blur10)\\t(${(animDur / 2).coerceAtLeast(1L)},$animDur,\\blur4)"
                seg.animation == CaptionAnimation.HEARTBEAT ->
                    "\\pos($posX,$posY)\\fscx100\\fscy100\\t(0,${(animDur / 4).coerceAtLeast(1L)},\\fscx112\\fscy112)\\t(${(animDur / 4).coerceAtLeast(1L)},${(animDur / 2).coerceAtLeast(2L)},\\fscx100\\fscy100)"
                seg.animation == CaptionAnimation.GLITCH_SNAP ->
                    "\\pos($posX,$posY)\\fscx116\\fscy92\\t(0,${(animDur / 3).coerceAtLeast(1L)},\\fscx96\\fscy104)\\t(${(animDur / 3).coerceAtLeast(1L)},$animDur,\\fscx100\\fscy100)"
                seg.animation == CaptionAnimation.CURSIVE_WRITE ->
                    "\\pos($posX,$posY)\\fad(${(animDur / 2).coerceAtLeast(1L)},120)\\t(0,$animDur,\\blur0)"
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
                        val fs = (st.size * 2.8f * fontSizeScale).toInt().coerceIn(22, 200)
                        val wBlur = if (st.glow) String.format(Locale.US, "\\blur%.1f", 3.5f * st.glowIntensity.coerceIn(0.2f, 1.5f)) else "\\blur0"
                        append("{\\fn${st.fontFamily}\\fs$fs\\b${if (st.bold) 1 else 0}\\i${if (st.italic) 1 else 0}\\u${if (st.underline) 1 else 0}\\1c$c\\3c$oc\\bord${st.outlineWidth.toInt()}$wBlur}")
                        append(escaped)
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
        val specs = if (project.videoPath.isNotBlank() && File(project.videoPath).exists()) {
            probeVideoSpecs(project.videoPath, project.durationMs)
        } else {
            SourceVideoSpecs(1080, 1920, 0, 1080, 1920, 30, 8_000_000, project.durationMs)
        }
        val outW = specs.displayWidth
        val outH = specs.displayHeight
        val fps = specs.fps
        val frameMs = (1000L / fps).coerceAtLeast(16L)
        val totalFrames = ((specs.durationMs * fps) / 1000L).toInt().coerceAtLeast(1)
        val activeFrames = (0 until totalFrames).filter { f ->
            val t = (f * 1000L) / fps
            project.segments.any { t in it.start..it.end }
        }
        if (activeFrames.isEmpty()) {
            error("No caption segments to export as overlay frames.")
        }

        val zipFile = File(exportDir, "${safeTitle}_overlay_png.zip")
        val bitmap = Bitmap.createBitmap(outW, outH, Bitmap.Config.ARGB_8888)
        val canvas = Canvas(bitmap)

        ZipOutputStream(FileOutputStream(zipFile)).use { zos ->
            val manifest = StringBuilder("frame,timeMs\n")
            activeFrames.forEachIndexed { idx, frameIndex ->
                currentCoroutineContext().ensureActive()
                val t = (frameIndex * 1000L) / fps
                bitmap.eraseColor(Color.TRANSPARENT)
                CaptionCanvasRenderer.drawCaptionOverlay(context, canvas, outW, outH, project, t)
                val entryName = String.format(Locale.US, "frame_%05d.png", frameIndex)
                zos.putNextEntry(ZipEntry(entryName))
                bitmap.compress(Bitmap.CompressFormat.PNG, 90, zos)
                zos.closeEntry()
                manifest.append("$entryName,$t\n")
                if (idx % 6 == 0 || idx == activeFrames.lastIndex) {
                    val progress = (idx + 1).toFloat() / activeFrames.size
                    onProgress(progress, "Rendering PNG frame ${idx + 1}/${activeFrames.size} (${outW}×${outH} • ${fps}fps)…")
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
     * Fast sequential MediaExtractor + MediaCodec video decoder that decodes every true frame
     * once in O(N) linear time instead of slow random-seek I-frame-only sampling.
     */
    private class SequentialVideoDecoder(videoPath: String) {
        private val extractor = MediaExtractor()
        private var decoder: MediaCodec? = null
        private val bufferInfo = MediaCodec.BufferInfo()
        private var inputEos = false
        private var outputEos = false

        var currentBitmap: Bitmap? = null
            private set
        var currentPtsUs: Long = -1L
            private set

        private var argbBuf = IntArray(0)
        private var yBytes = ByteArray(0)
        private var uBytes = ByteArray(0)
        private var vBytes = ByteArray(0)

        var isAvailable: Boolean = false
            private set

        init {
            try {
                extractor.setDataSource(videoPath)
                var videoTrack = -1
                var videoFormat: MediaFormat? = null
                for (i in 0 until extractor.trackCount) {
                    val tf = extractor.getTrackFormat(i)
                    val mime = tf.getString(MediaFormat.KEY_MIME).orEmpty()
                    if (mime.startsWith("video/")) {
                        videoTrack = i
                        videoFormat = tf
                        break
                    }
                }
                if (videoTrack >= 0 && videoFormat != null) {
                    extractor.selectTrack(videoTrack)
                    val mime = videoFormat.getString(MediaFormat.KEY_MIME)!!
                    videoFormat.setInteger(
                        MediaFormat.KEY_COLOR_FORMAT,
                        MediaCodecInfo.CodecCapabilities.COLOR_FormatYUV420Flexible
                    )
                    val codec = MediaCodec.createDecoderByType(mime)
                    codec.configure(videoFormat, null, null, 0)
                    codec.start()
                    decoder = codec
                    isAvailable = true
                }
            } catch (_: Throwable) {
                isAvailable = false
                release()
            }
        }

        fun frameAtOrBefore(targetPtsUs: Long, halfFrameUs: Long): Bitmap? {
            val codec = decoder ?: return currentBitmap
            if (!isAvailable) return currentBitmap

            while (!outputEos && (currentBitmap == null || currentPtsUs + halfFrameUs < targetPtsUs)) {
                if (!inputEos) {
                    val inIdx = codec.dequeueInputBuffer(5_000L)
                    if (inIdx >= 0) {
                        val inBuf = codec.getInputBuffer(inIdx)
                        val sampleSize = if (inBuf != null) {
                            inBuf.clear()
                            extractor.readSampleData(inBuf, 0)
                        } else -1
                        if (sampleSize < 0) {
                            codec.queueInputBuffer(inIdx, 0, 0, 0L, MediaCodec.BUFFER_FLAG_END_OF_STREAM)
                            inputEos = true
                        } else {
                            val pts = extractor.sampleTime.coerceAtLeast(0L)
                            codec.queueInputBuffer(inIdx, 0, sampleSize, pts, 0)
                            extractor.advance()
                        }
                    }
                }

                val outIdx = codec.dequeueOutputBuffer(bufferInfo, 5_000L)
                when {
                    outIdx >= 0 -> {
                        val isEos = (bufferInfo.flags and MediaCodec.BUFFER_FLAG_END_OF_STREAM) != 0
                        if (bufferInfo.size > 0) {
                            val img = try { codec.getOutputImage(outIdx) } catch (_: Throwable) { null }
                            if (img != null) {
                                try {
                                    // Convert if this is the first frame or close to / past target timestamp
                                    val pts = bufferInfo.presentationTimeUs
                                    if (currentBitmap == null || pts + halfFrameUs >= targetPtsUs || isEos) {
                                        decodeYuvImageToBitmap(img)
                                        currentPtsUs = pts
                                    } else {
                                        // Update currentPtsUs so loop advances past older frames fast without needless RGB conversion
                                        currentPtsUs = pts
                                    }
                                } finally {
                                    img.close()
                                }
                            }
                        }
                        codec.releaseOutputBuffer(outIdx, false)
                        if (isEos) outputEos = true
                    }
                    outIdx == MediaCodec.INFO_OUTPUT_FORMAT_CHANGED -> {
                        // Format updated; getOutputImage adapts automatically
                    }
                    outIdx == MediaCodec.INFO_TRY_AGAIN_LATER -> {
                        if (inputEos) break
                    }
                }
            }
            return currentBitmap
        }

        private fun decodeYuvImageToBitmap(image: Image) {
            val crop = image.cropRect
            val w = crop.width().coerceAtLeast(1)
            val h = crop.height().coerceAtLeast(1)
            val bmp = currentBitmap?.takeIf { it.width == w && it.height == h }
                ?: Bitmap.createBitmap(w, h, Bitmap.Config.ARGB_8888).also {
                    currentBitmap?.recycle()
                    currentBitmap = it
                    argbBuf = IntArray(w * h)
                }

            val yPlane = image.planes[0]
            val uPlane = image.planes[1]
            val vPlane = image.planes[2]

            val yBuf = yPlane.buffer
            val uBuf = uPlane.buffer
            val vBuf = vPlane.buffer

            val yLen = yBuf.remaining()
            val uLen = uBuf.remaining()
            val vLen = vBuf.remaining()
            if (yBytes.size < yLen) yBytes = ByteArray(yLen)
            if (uBytes.size < uLen) uBytes = ByteArray(uLen)
            if (vBytes.size < vLen) vBytes = ByteArray(vLen)

            yBuf.position(0); yBuf.get(yBytes, 0, yLen)
            uBuf.position(0); uBuf.get(uBytes, 0, uLen)
            vBuf.position(0); vBuf.get(vBytes, 0, vLen)

            val yRowStride = yPlane.rowStride
            val yPixStride = yPlane.pixelStride
            val uRowStride = uPlane.rowStride
            val uPixStride = uPlane.pixelStride
            val vRowStride = vPlane.rowStride
            val vPixStride = vPlane.pixelStride

            val cropLeft = crop.left
            val cropTop = crop.top
            var outIdx = 0

            for (row in 0 until h) {
                val srcYRow = (cropTop + row) * yRowStride
                val uvRow = (cropTop + row) shr 1
                val srcURow = uvRow * uRowStride
                val srcVRow = uvRow * vRowStride

                for (col in 0 until w) {
                    val srcX = cropLeft + col
                    val yVal = (yBytes[(srcYRow + srcX * yPixStride).coerceIn(0, yLen - 1)].toInt() and 0xFF) - 16
                    val uvCol = srcX shr 1
                    val uVal = (uBytes[(srcURow + uvCol * uPixStride).coerceIn(0, uLen - 1)].toInt() and 0xFF) - 128
                    val vVal = (vBytes[(srcVRow + uvCol * vPixStride).coerceIn(0, vLen - 1)].toInt() and 0xFF) - 128

                    val y1192 = 1192 * (if (yVal < 0) 0 else yVal)
                    var r = y1192 + 1634 * vVal
                    var g = y1192 - 833 * vVal - 400 * uVal
                    var b = y1192 + 2066 * uVal

                    r = if (r < 0) 0 else if (r > 262143) 262143 else r
                    g = if (g < 0) 0 else if (g > 262143) 262143 else g
                    b = if (b < 0) 0 else if (b > 262143) 262143 else b

                    argbBuf[outIdx++] = (0xFF shl 24) or
                        ((r shr 10) shl 16) or
                        ((g shr 10) shl 8) or
                        (b shr 10)
                }
            }
            bmp.setPixels(argbBuf, 0, w, 0, 0, w, h)
        }

        fun release() {
            currentBitmap?.recycle()
            currentBitmap = null
            runCatching { decoder?.stop() }
            runCatching { decoder?.release() }
            decoder = null
            runCatching { extractor.release() }
            isAvailable = false
        }
    }

    /**
     * Renders burned-in MP4 preserving the source video's true resolution, FPS, bitrate,
     * and original orientation using sequential MediaCodec decoding + hardware-accelerated
     * COLOR_FormatSurface (EGL14/GLES20) encoding. Automatically retries with a software
     * H.264 encoder if the device's primary hardware encoder fails or yields an empty file.
     */
    private suspend fun exportBurnedInMp4(
        context: Context,
        project: Project,
        exportDir: File,
        safeTitle: String,
        specs: SourceVideoSpecs,
        onProgress: (Float, String) -> Unit
    ): File {
        val outFile = File(exportDir, "${safeTitle}_captioned.mp4")
        val encoderCandidates = buildList {
            // 1. Default system hardware H.264 encoder
            add(null)
            // 2. Explicit software AVC fallbacks for problematic vendor encoders
            val codecList = runCatching {
                android.media.MediaCodecList(android.media.MediaCodecList.REGULAR_CODECS).codecInfos
            }.getOrNull().orEmpty()
            codecList
                .filter { info ->
                    info.isEncoder &&
                        info.supportedTypes.any { it.equals(MediaFormat.MIMETYPE_VIDEO_AVC, ignoreCase = true) } &&
                        (info.name.startsWith("c2.android.", ignoreCase = true) ||
                            info.name.startsWith("OMX.google.", ignoreCase = true))
                }
                .map { it.name }
                .distinct()
                .forEach { add(it) }
        }

        var lastError: Throwable? = null
        for ((attemptIdx, forcedCodecName) in encoderCandidates.withIndex()) {
            currentCoroutineContext().ensureActive()
            if (outFile.exists()) outFile.delete()
            try {
                if (attemptIdx > 0) {
                    onProgress(0.05f, "Retrying with compatibility encoder ($forcedCodecName)…")
                }
                return encodeMp4WithSurface(
                    context = context,
                    project = project,
                    outFile = outFile,
                    specs = specs,
                    forcedCodecName = forcedCodecName,
                    onProgress = onProgress
                )
            } catch (ce: kotlinx.coroutines.CancellationException) {
                outFile.delete()
                throw ce
            } catch (t: Throwable) {
                lastError = t
                Log.w(
                    EXPORTER_TAG,
                    "MP4 encode attempt #${attemptIdx + 1} (${forcedCodecName ?: "default-hw"}) failed",
                    t
                )
                outFile.delete()
            }
        }
        throw IllegalStateException(
            lastError?.localizedMessage ?: "Could not export MP4 video on this device.",
            lastError
        )
    }

    private suspend fun encodeMp4WithSurface(
        context: Context,
        project: Project,
        outFile: File,
        specs: SourceVideoSpecs,
        forcedCodecName: String?,
        onProgress: (Float, String) -> Unit
    ): File {
        val fps = specs.fps
        val encoder = if (forcedCodecName != null) {
            MediaCodec.createByCodecName(forcedCodecName)
        } else {
            MediaCodec.createEncoderByType(MediaFormat.MIMETYPE_VIDEO_AVC)
        }
        val codecLabel = runCatching { encoder.name }.getOrDefault(forcedCodecName ?: "avc")
        val (outW, outH) = resolveSupportedEncoderSize(encoder, specs.displayWidth, specs.displayHeight)

        val format = MediaFormat.createVideoFormat(MediaFormat.MIMETYPE_VIDEO_AVC, outW, outH).apply {
            setInteger(MediaFormat.KEY_COLOR_FORMAT, MediaCodecInfo.CodecCapabilities.COLOR_FormatSurface)
            setInteger(MediaFormat.KEY_BIT_RATE, specs.bitrate)
            setInteger(MediaFormat.KEY_FRAME_RATE, fps)
            setInteger(MediaFormat.KEY_I_FRAME_INTERVAL, 1)
        }

        var inputSurface: android.view.Surface? = null
        var glRenderer: GlSurfaceFrameRenderer? = null
        var muxer: MediaMuxer? = null
        val audioExtractor = MediaExtractor()
        val seqDecoder = SequentialVideoDecoder(project.videoPath)
        var fallbackRetriever: MediaMetadataRetriever? = null
        var fallbackFrame: Bitmap? = null
        var videoTrackIndex = -1
        var audioTrackOut = -1
        var audioTrackIn = -1
        var muxerStarted = false
        var encoderStarted = false
        var videoSamplesWritten = 0
        var audioSamplesWritten = 0
        var muxerStopError: Throwable? = null

        val frameBitmap = Bitmap.createBitmap(outW, outH, Bitmap.Config.ARGB_8888)
        val frameCanvas = Canvas(frameBitmap)

        try {
            encoder.configure(format, null, null, MediaCodec.CONFIGURE_FLAG_ENCODE)
            inputSurface = encoder.createInputSurface()
            glRenderer = GlSurfaceFrameRenderer(inputSurface)
            encoder.start()
            encoderStarted = true

            val createdMuxer = MediaMuxer(outFile.absolutePath, MediaMuxer.OutputFormat.MUXER_OUTPUT_MPEG_4)
            createdMuxer.setOrientationHint(0) // Source rotation is already applied during frame compositing
            muxer = createdMuxer

            // Only attach AAC audio if track format is accepted and has readable samples
            runCatching {
                audioExtractor.setDataSource(project.videoPath)
                for (i in 0 until audioExtractor.trackCount) {
                    val tf = audioExtractor.getTrackFormat(i)
                    val mime = tf.getString(MediaFormat.KEY_MIME).orEmpty()
                    if (mime.startsWith("audio/") && (mime.contains("mp4a") || mime.contains("aac"))) {
                        audioExtractor.selectTrack(i)
                        if (audioExtractor.sampleTime >= 0L) {
                            audioTrackIn = i
                            audioTrackOut = createdMuxer.addTrack(tf)
                        }
                        break
                    }
                }
            }.onFailure { err ->
                Log.w(EXPORTER_TAG, "Skipping incompatible source audio track", err)
                audioTrackIn = -1
                audioTrackOut = -1
            }

            if (!seqDecoder.isAvailable) {
                fallbackRetriever = MediaMetadataRetriever().apply { setDataSource(project.videoPath) }
            }

            val totalFrames = ((specs.durationMs * fps) / 1000L).toInt().coerceAtLeast(1)
            val halfFrameUs = (500_000L / fps).coerceAtLeast(1L)
            val bufferInfo = MediaCodec.BufferInfo()
            val bgPaint = Paint(Paint.FILTER_BITMAP_FLAG)
            var lastVideoPtsUs = -1L

            val activeMuxer = createdMuxer
            fun drainEncoder(endOfStream: Boolean) {
                var emptyRetries = 0
                while (true) {
                    val status = encoder.dequeueOutputBuffer(bufferInfo, if (endOfStream) 15_000L else 0L)
                    when {
                        status == MediaCodec.INFO_TRY_AGAIN_LATER -> {
                            if (!endOfStream || ++emptyRetries > 160) break
                        }
                        status == MediaCodec.INFO_OUTPUT_FORMAT_CHANGED -> {
                            if (!muxerStarted) {
                                videoTrackIndex = activeMuxer.addTrack(encoder.outputFormat)
                                activeMuxer.start()
                                muxerStarted = true
                            }
                        }
                        status >= 0 -> {
                            val outBuf = encoder.getOutputBuffer(status)
                            val isConfig = (bufferInfo.flags and MediaCodec.BUFFER_FLAG_CODEC_CONFIG) != 0
                            if (outBuf != null && bufferInfo.size > 0 && muxerStarted && !isConfig) {
                                outBuf.position(bufferInfo.offset)
                                outBuf.limit(bufferInfo.offset + bufferInfo.size)
                                val safePts = if (bufferInfo.presentationTimeUs <= lastVideoPtsUs) {
                                    lastVideoPtsUs + 1L
                                } else {
                                    bufferInfo.presentationTimeUs
                                }
                                lastVideoPtsUs = safePts
                                val copyInfo = MediaCodec.BufferInfo().apply {
                                    set(bufferInfo.offset, bufferInfo.size, safePts, bufferInfo.flags and MediaCodec.BUFFER_FLAG_END_OF_STREAM.inv())
                                }
                                activeMuxer.writeSampleData(videoTrackIndex, outBuf, copyInfo)
                                videoSamplesWritten++
                            }
                            val sawEos = (bufferInfo.flags and MediaCodec.BUFFER_FLAG_END_OF_STREAM) != 0
                            encoder.releaseOutputBuffer(status, false)
                            if (sawEos) break
                        }
                    }
                }
            }

            val rotDeg = specs.rotationDeg
            val swapForRot = rotDeg == 90 || rotDeg == 270
            val drawnW = if (swapForRot) outH else outW
            val drawnH = if (swapForRot) outW else outH

            for (frameIdx in 0 until totalFrames) {
                currentCoroutineContext().ensureActive()
                val timeMs = (frameIdx * 1000L) / fps
                val ptsUs = (frameIdx * 1_000_000L) / fps

                val videoBmp: Bitmap? = if (seqDecoder.isAvailable) {
                    seqDecoder.frameAtOrBefore(ptsUs, halfFrameUs)
                } else {
                    fallbackFrame?.recycle()
                    fallbackFrame = fallbackRetriever?.getFrameAtTime(
                        timeMs * 1000L,
                        MediaMetadataRetriever.OPTION_CLOSEST
                    )
                    fallbackFrame
                }

                frameCanvas.drawColor(Color.BLACK)
                videoBmp?.let { bmp ->
                    val srcRect = Rect(0, 0, bmp.width, bmp.height)
                    if (rotDeg == 0) {
                        val dstRect = computeCenterFit(bmp.width, bmp.height, outW, outH)
                        frameCanvas.drawBitmap(bmp, srcRect, dstRect, bgPaint)
                    } else {
                        frameCanvas.save()
                        frameCanvas.translate(outW / 2f, outH / 2f)
                        frameCanvas.rotate(rotDeg.toFloat())
                        val dstRect = computeCenterFit(bmp.width, bmp.height, drawnW, drawnH)
                        dstRect.offset(-drawnW / 2f, -drawnH / 2f)
                        frameCanvas.drawBitmap(bmp, srcRect, dstRect, bgPaint)
                        frameCanvas.restore()
                    }
                }

                CaptionCanvasRenderer.drawCaptionOverlay(
                    context,
                    frameCanvas,
                    outW,
                    outH,
                    project,
                    timeMs
                )

                drainEncoder(false)
                glRenderer.renderFrame(frameBitmap, ptsUs, outW, outH)
                drainEncoder(false)

                if (frameIdx % 4 == 0 || frameIdx == totalFrames - 1) {
                    val p = ((frameIdx + 1).toFloat() / totalFrames) * 0.92f
                    onProgress(p, "Encoding frame ${frameIdx + 1}/$totalFrames (${outW}×${outH} • ${fps}fps)…")
                }
            }

            // Signal end of stream via Surface API and drain all remaining frames
            encoder.signalEndOfInputStream()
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
                val maxDurationUs = specs.durationMs * 1000L + 250_000L
                while (true) {
                    buf.clear()
                    val size = try {
                        audioExtractor.readSampleData(buf, 0)
                    } catch (e: IllegalArgumentException) {
                        Log.w(EXPORTER_TAG, "Skipping oversized audio packet", e)
                        break
                    }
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
                    runCatching {
                        activeMuxer.writeSampleData(audioTrackOut, buf, info)
                        audioSamplesWritten++
                    }.onFailure { Log.w(EXPORTER_TAG, "Audio mux sample skipped", it) }
                    audioExtractor.advance()
                }
            }

            onProgress(0.97f, "Finalizing MP4 (${outW}×${outH} • ${fps}fps)…")
        } finally {
            fallbackFrame?.recycle()
            frameBitmap.recycle()
            seqDecoder.release()
            runCatching { fallbackRetriever?.release() }
            runCatching { glRenderer?.release() }
            runCatching { inputSurface?.release() }
            if (encoderStarted) {
                runCatching { encoder.stop() }
            }
            runCatching { encoder.release() }
            if (muxerStarted) {
                try {
                    muxer?.stop()
                } catch (t: Throwable) {
                    muxerStopError = t
                    Log.e(EXPORTER_TAG, "MediaMuxer stop failed ($codecLabel, video=$videoSamplesWritten, audio=$audioSamplesWritten)", t)
                }
            }
            runCatching { muxer?.release() }
            runCatching { audioExtractor.release() }
        }

        if (!muxerStarted || videoSamplesWritten == 0) {
            outFile.delete()
            error("Video encoder ($codecLabel, ${outW}×${outH}@${fps}fps) produced no frames.")
        }
        muxerStopError?.let { err ->
            outFile.delete()
            throw IllegalStateException("Could not finalize MP4 ($codecLabel): ${err.localizedMessage ?: "muxer error"}", err)
        }
        if (!outFile.exists() || outFile.length() < 1024L) {
            val sizeBytes = if (outFile.exists()) outFile.length() else 0L
            outFile.delete()
            error("Exported MP4 was empty (${sizeBytes}B, $codecLabel, $videoSamplesWritten v-frames, $audioSamplesWritten a-frames).")
        }

        return outFile
    }

    private fun fillYuv420ImageFast(
        image: Image,
        argb: IntArray,
        width: Int,
        height: Int,
        yRow: ByteArray,
        uRow: ByteArray,
        vRow: ByteArray
    ) {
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

        val yDirect = yPixelStride == 1
        val uvPlanar = uPixelStride == 1 && vPixelStride == 1
        val halfW = width shr 1

        var i = 0
        for (y in 0 until height) {
            val evenY = (y and 1) == 0
            val uvRow = y shr 1
            if (yDirect) {
                if (evenY) {
                    var uvCol = 0
                    for (x in 0 until width) {
                        val c = argb[i++]
                        val r = (c shr 16) and 0xFF
                        val g = (c shr 8) and 0xFF
                        val b = c and 0xFF
                        val luma = ((66 * r + 129 * g + 25 * b + 128) shr 8) + 16
                        yRow[x] = (if (luma < 0) 0 else if (luma > 255) 255 else luma).toByte()
                        if ((x and 1) == 0) {
                            val uVal = ((-38 * r - 74 * g + 112 * b + 128) shr 8) + 128
                            val vVal = ((112 * r - 94 * g - 18 * b + 128) shr 8) + 128
                            uRow[uvCol] = (if (uVal < 0) 0 else if (uVal > 255) 255 else uVal).toByte()
                            vRow[uvCol] = (if (vVal < 0) 0 else if (vVal > 255) 255 else vVal).toByte()
                            uvCol++
                        }
                    }
                    yBuf.position(y * yRowStride)
                    yBuf.put(yRow, 0, width)
                    if (uvPlanar) {
                        uBuf.position(uvRow * uRowStride)
                        uBuf.put(uRow, 0, halfW)
                        vBuf.position(uvRow * vRowStride)
                        vBuf.put(vRow, 0, halfW)
                    } else {
                        val uBase = uvRow * uRowStride
                        val vBase = uvRow * vRowStride
                        for (cIdx in 0 until halfW) {
                            uBuf.put(uBase + cIdx * uPixelStride, uRow[cIdx])
                            vBuf.put(vBase + cIdx * vPixelStride, vRow[cIdx])
                        }
                    }
                } else {
                    for (x in 0 until width) {
                        val c = argb[i++]
                        val r = (c shr 16) and 0xFF
                        val g = (c shr 8) and 0xFF
                        val b = c and 0xFF
                        val luma = ((66 * r + 129 * g + 25 * b + 128) shr 8) + 16
                        yRow[x] = (if (luma < 0) 0 else if (luma > 255) 255 else luma).toByte()
                    }
                    yBuf.position(y * yRowStride)
                    yBuf.put(yRow, 0, width)
                }
            } else {
                val yBase = y * yRowStride
                val uBase = uvRow * uRowStride
                val vBase = uvRow * vRowStride
                for (x in 0 until width) {
                    val c = argb[i++]
                    val r = (c shr 16) and 0xFF
                    val g = (c shr 8) and 0xFF
                    val b = c and 0xFF
                    val luma = ((66 * r + 129 * g + 25 * b + 128) shr 8) + 16
                    yBuf.put(yBase + x * yPixelStride, (if (luma < 0) 0 else if (luma > 255) 255 else luma).toByte())
                    if (evenY && (x and 1) == 0) {
                        val uvCol = x shr 1
                        val uVal = ((-38 * r - 74 * g + 112 * b + 128) shr 8) + 128
                        val vVal = ((112 * r - 94 * g - 18 * b + 128) shr 8) + 128
                        uBuf.put(uBase + uvCol * uPixelStride, (if (uVal < 0) 0 else if (uVal > 255) 255 else uVal).toByte())
                        vBuf.put(vBase + uvCol * vPixelStride, (if (vVal < 0) 0 else if (vVal > 255) 255 else vVal).toByte())
                    }
                }
            }
        }
    }

    private fun encodeNv12BytesFast(argb: IntArray, width: Int, height: Int, outYuv: ByteArray) {
        val frameSize = width * height
        var yIndex = 0
        var uvIndex = frameSize
        var i = 0
        for (y in 0 until height) {
            val evenY = (y and 1) == 0
            for (x in 0 until width) {
                val c = argb[i++]
                val r = (c shr 16) and 0xFF
                val g = (c shr 8) and 0xFF
                val b = c and 0xFF
                val luma = ((66 * r + 129 * g + 25 * b + 128) shr 8) + 16
                outYuv[yIndex++] = (if (luma < 0) 0 else if (luma > 255) 255 else luma).toByte()
                if (evenY && (x and 1) == 0) {
                    val uVal = ((-38 * r - 74 * g + 112 * b + 128) shr 8) + 128
                    val vVal = ((112 * r - 94 * g - 18 * b + 128) shr 8) + 128
                    outYuv[uvIndex++] = (if (uVal < 0) 0 else if (uVal > 255) 255 else uVal).toByte()
                    outYuv[uvIndex++] = (if (vVal < 0) 0 else if (vVal > 255) 255 else vVal).toByte()
                }
            }
        }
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

    private fun saveVideoToGallery(
        context: Context,
        file: File,
        durationMs: Long,
        width: Int,
        height: Int
    ): GallerySaveOutcome {
        if (!file.exists() || file.length() <= 0L) {
            return GallerySaveOutcome(
                saved = false,
                uri = null,
                message = "Export file is missing or empty",
                error = "The rendered video file was empty (0 bytes)."
            )
        }

        val expectedBytes = file.length()
        val nowMs = System.currentTimeMillis()
        val nowSec = nowMs / 1000L
        val displayName = file.name
        val title = file.nameWithoutExtension
        val resolver = context.contentResolver

        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q) {
            val collection = MediaStore.Video.Media.getContentUri(MediaStore.VOLUME_EXTERNAL_PRIMARY)
            val candidateDirs = listOf(
                "${Environment.DIRECTORY_MOVIES}/CapEdit",
                "${Environment.DIRECTORY_DCIM}/CapEdit",
                Environment.DIRECTORY_MOVIES
            )
            var lastError: Throwable? = null
            for (relDir in candidateDirs) {
                var insertedUri: Uri? = null
                try {
                    val values = ContentValues().apply {
                        put(MediaStore.Video.Media.TITLE, title)
                        put(MediaStore.Video.Media.DISPLAY_NAME, displayName)
                        put(MediaStore.Video.Media.MIME_TYPE, "video/mp4")
                        put(MediaStore.Video.Media.RELATIVE_PATH, relDir)
                        put(MediaStore.Video.Media.DATE_ADDED, nowSec)
                        put(MediaStore.Video.Media.DATE_MODIFIED, nowSec)
                        put(MediaStore.Video.Media.DATE_TAKEN, nowMs)
                        put(MediaStore.Video.Media.SIZE, expectedBytes)
                        if (durationMs > 0L) put(MediaStore.Video.Media.DURATION, durationMs)
                        if (width > 0) put(MediaStore.Video.Media.WIDTH, width)
                        if (height > 0) put(MediaStore.Video.Media.HEIGHT, height)
                        put(MediaStore.Video.Media.IS_PENDING, 1)
                    }
                    insertedUri = resolver.insert(collection, values)
                        ?: error("MediaStore returned null URI for $relDir")

                    val outStream = resolver.openOutputStream(insertedUri, "w")
                        ?: error("Could not open output stream for Gallery URI")

                    var copied = 0L
                    outStream.use { rawOut ->
                        BufferedOutputStream(rawOut, 64 * 1024).use { out ->
                            file.inputStream().use { inp ->
                                val buffer = ByteArray(64 * 1024)
                                while (true) {
                                    val read = inp.read(buffer)
                                    if (read <= 0) break
                                    out.write(buffer, 0, read)
                                    copied += read
                                }
                            }
                            out.flush()
                        }
                    }

                    if (copied != expectedBytes || copied <= 0L) {
                        error("Incomplete copy to Gallery ($copied / $expectedBytes bytes)")
                    }

                    val finalizeValues = ContentValues().apply {
                        put(MediaStore.Video.Media.IS_PENDING, 0)
                        put(MediaStore.Video.Media.SIZE, copied)
                        put(MediaStore.Video.Media.DATE_MODIFIED, System.currentTimeMillis() / 1000L)
                    }
                    val updated = resolver.update(insertedUri, finalizeValues, null, null)
                    if (updated <= 0) {
                        error("Could not finalize Gallery entry")
                    }

                    // Nudge MediaScanner (important for Samsung Gallery & Google Photos instant refresh)
                    triggerMediaScanForUri(context, insertedUri, "video/mp4")

                    return GallerySaveOutcome(
                        saved = true,
                        uri = insertedUri,
                        message = "Saved to Gallery › $relDir"
                    )
                } catch (t: Throwable) {
                    lastError = t
                    Log.e(EXPORTER_TAG, "Failed saving video to $relDir", t)
                    insertedUri?.let { orphan ->
                        runCatching { resolver.delete(orphan, null, null) }
                    }
                }
            }
            return GallerySaveOutcome(
                saved = false,
                uri = null,
                message = "Saved in app only (Gallery save failed)",
                error = lastError?.localizedMessage ?: "Could not save video to Gallery."
            )
        } else {
            return try {
                @Suppress("DEPRECATION")
                val moviesDir = File(
                    Environment.getExternalStoragePublicDirectory(Environment.DIRECTORY_MOVIES),
                    "CapEdit"
                ).apply { mkdirs() }
                val dest = File(moviesDir, displayName)
                file.inputStream().use { inp ->
                    BufferedOutputStream(FileOutputStream(dest), 64 * 1024).use { out ->
                        inp.copyTo(out)
                        out.flush()
                    }
                }
                if (!dest.exists() || dest.length() != expectedBytes) {
                    error("Failed copying video to Movies/CapEdit")
                }
                MediaScannerConnection.scanFile(
                    context,
                    arrayOf(dest.absolutePath),
                    arrayOf("video/mp4"),
                    null
                )
                GallerySaveOutcome(
                    saved = true,
                    uri = fileToShareUri(context, dest),
                    message = "Saved to Gallery › Movies/CapEdit"
                )
            } catch (t: Throwable) {
                Log.e(EXPORTER_TAG, "Legacy Gallery save failed", t)
                GallerySaveOutcome(
                    saved = false,
                    uri = null,
                    message = "Saved in app only (Gallery save failed)",
                    error = t.localizedMessage ?: "Storage permission needed to save to Gallery."
                )
            }
        }
    }

    private fun triggerMediaScanForUri(context: Context, uri: Uri, mimeType: String) {
        runCatching {
            val realPath = context.contentResolver.query(
                uri,
                arrayOf(MediaStore.MediaColumns.DATA),
                null,
                null,
                null
            )?.use { cursor ->
                if (cursor.moveToFirst()) cursor.getString(0) else null
            }
            if (!realPath.isNullOrBlank()) {
                MediaScannerConnection.scanFile(
                    context,
                    arrayOf(realPath),
                    arrayOf(mimeType),
                    null
                )
            }
        }
    }

    private fun saveFileToDownloads(context: Context, file: File, mimeType: String): GallerySaveOutcome {
        if (!file.exists() || file.length() <= 0L) {
            return GallerySaveOutcome(
                saved = false,
                uri = null,
                message = "Export file is missing or empty",
                error = "The exported file was empty."
            )
        }
        val expectedBytes = file.length()
        val nowSec = System.currentTimeMillis() / 1000L
        return if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q) {
            var insertedUri: Uri? = null
            try {
                val values = ContentValues().apply {
                    put(MediaStore.Downloads.DISPLAY_NAME, file.name)
                    put(MediaStore.Downloads.MIME_TYPE, mimeType)
                    put(MediaStore.Downloads.RELATIVE_PATH, "${Environment.DIRECTORY_DOWNLOADS}/CapEdit")
                    put(MediaStore.Downloads.SIZE, expectedBytes)
                    put(MediaStore.Downloads.DATE_ADDED, nowSec)
                    put(MediaStore.Downloads.DATE_MODIFIED, nowSec)
                    put(MediaStore.Downloads.IS_PENDING, 1)
                }
                val resolver = context.contentResolver
                insertedUri = resolver.insert(MediaStore.Downloads.EXTERNAL_CONTENT_URI, values)
                    ?: error("MediaStore returned null URI for Downloads/CapEdit")
                val outStream = resolver.openOutputStream(insertedUri, "w")
                    ?: error("Could not open Downloads output stream")
                var copied = 0L
                outStream.use { rawOut ->
                    BufferedOutputStream(rawOut, 32 * 1024).use { out ->
                        file.inputStream().use { inp ->
                            val buf = ByteArray(32 * 1024)
                            while (true) {
                                val r = inp.read(buf)
                                if (r <= 0) break
                                out.write(buf, 0, r)
                                copied += r
                            }
                        }
                        out.flush()
                    }
                }
                if (copied != expectedBytes || copied <= 0L) {
                    error("Incomplete copy to Downloads ($copied / $expectedBytes bytes)")
                }
                val finalizeValues = ContentValues().apply {
                    put(MediaStore.Downloads.IS_PENDING, 0)
                    put(MediaStore.Downloads.SIZE, copied)
                }
                resolver.update(insertedUri, finalizeValues, null, null)
                triggerMediaScanForUri(context, insertedUri, mimeType)
                GallerySaveOutcome(
                    saved = true,
                    uri = insertedUri,
                    message = "Saved to Downloads/CapEdit"
                )
            } catch (t: Throwable) {
                Log.e(EXPORTER_TAG, "Failed saving file to Downloads", t)
                insertedUri?.let { runCatching { context.contentResolver.delete(it, null, null) } }
                GallerySaveOutcome(
                    saved = false,
                    uri = null,
                    message = "Saved in app only (Downloads save failed)",
                    error = t.localizedMessage ?: "Could not save file to Downloads."
                )
            }
        } else {
            try {
                @Suppress("DEPRECATION")
                val dlDir = File(
                    Environment.getExternalStoragePublicDirectory(Environment.DIRECTORY_DOWNLOADS),
                    "CapEdit"
                ).apply { mkdirs() }
                val dest = File(dlDir, file.name)
                file.copyTo(dest, overwrite = true)
                MediaScannerConnection.scanFile(context, arrayOf(dest.absolutePath), arrayOf(mimeType), null)
                GallerySaveOutcome(
                    saved = true,
                    uri = fileToShareUri(context, dest),
                    message = "Saved to Downloads/CapEdit"
                )
            } catch (t: Throwable) {
                GallerySaveOutcome(
                    saved = false,
                    uri = null,
                    message = "Saved in app only (Downloads save failed)",
                    error = t.localizedMessage ?: "Storage permission needed to save to Downloads."
                )
            }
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
