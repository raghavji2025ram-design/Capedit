package com.example.media

import android.content.Context
import android.graphics.Bitmap
import android.graphics.BitmapShader
import android.graphics.Canvas
import android.graphics.Color
import android.graphics.LinearGradient
import android.graphics.Matrix
import android.graphics.Paint
import android.graphics.RectF
import android.graphics.Shader
import android.graphics.Typeface
import android.media.MediaCodec
import android.media.MediaCodecInfo
import android.media.MediaCodecList
import android.media.MediaExtractor
import android.media.MediaFormat
import android.media.MediaMuxer
import android.os.Build
import android.os.StatFs
import android.util.Log
import com.example.data.model.CaptionAnimation
import com.example.data.model.CaptionKeyframe
import com.example.data.model.CaptionLanguage
import com.example.data.model.CaptionPosition
import com.example.data.model.EasingCurve
import com.example.data.model.Project
import com.example.data.model.Segment
import com.example.data.model.Style
import com.example.data.model.Word
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.currentCoroutineContext
import kotlinx.coroutines.ensureActive
import kotlinx.coroutines.withContext
import java.io.BufferedOutputStream
import java.io.File
import java.io.FileOutputStream
import java.nio.ByteBuffer
import java.nio.ByteOrder
import java.util.Locale
import kotlin.math.PI
import kotlin.math.exp
import kotlin.math.sin
import kotlin.random.Random

private const val DEMO_TAG = "DemoVideoGenerator"

object DemoVideoGenerator {
    const val DEMO_PROJECT_ID = "capedit-demo-60s-75mb"
    const val DEMO_DURATION_MS = 60_000L
    const val DEMO_WIDTH = 1080
    const val DEMO_HEIGHT = 1920
    const val DEMO_FPS = 30
    const val DEMO_TARGET_BYTES = 75L * 1024L * 1024L // Exact 75 MB (78,643,200 bytes)
    private const val DEMO_VIDEO_BITRATE = 10_200_000 // ~10.2 Mbps so 60s naturally targets ~75 MB
    private const val DEMO_AUDIO_SAMPLE_RATE = 44100
    private const val DEMO_AUDIO_CHANNELS = 2
    private const val DEMO_AUDIO_BITRATE = 192_000
    private const val DEMO_FILENAME = "CapEdit_Demo_60s_75MB.mp4"

    private data class SceneTheme(
        val label: String,
        val subtitle: String,
        val topColor: Int,
        val bottomColor: Int,
        val accentA: Int,
        val accentB: Int
    )

    private val scenes = listOf(
        SceneTheme("SCENE 01 • INTRO", "Emerald Studio • 1080×1920", 0xFF0A241A.toInt(), 0xFF040A08.toInt(), 0xFF2EE59D.toInt(), 0xFFE6FF4B.toInt()),
        SceneTheme("SCENE 02 • HIGHLIGHTS", "Style & Highlight Isolation", 0xFF2B1218.toInt(), 0xFF0C0910.toInt(), 0xFFFF7A59.toInt(), 0xFFFFD166.toInt()),
        SceneTheme("SCENE 03 • MOTION", "Keyframes & Easing Test", 0xFF0B1633.toInt(), 0xFF050814.toInt(), 0xFF38BDF8.toInt(), 0xFFA78BFA.toInt()),
        SceneTheme("SCENE 04 • GLOW & FX", "Neon Pulse & Rotation", 0xFF240B29.toInt(), 0xFF09040D.toInt(), 0xFFF43F5E.toInt(), 0xFF22D3EE.toInt()),
        SceneTheme("SCENE 05 • AUDIO SYNC", "Waveform & Beat Alignment", 0xFF092329.toInt(), 0xFF040C10.toInt(), 0xFF2DD4BF.toInt(), 0xFFFACC15.toInt()),
        SceneTheme("SCENE 06 • EXPORT READY", "Full Quality • 60s • 75 MB", 0xFF241B08.toInt(), 0xFF0A0804.toInt(), 0xFFFBBF24.toInt(), 0xFF34D399.toInt())
    )

    fun resolveDemoFile(context: Context): File? {
        val candidates = listOfNotNull(
            File(context.filesDir, "demo/$DEMO_FILENAME"),
            runCatching { context.getExternalFilesDir("demo")?.let { File(it, DEMO_FILENAME) } }.getOrNull()
        )
        return candidates.firstOrNull { it.exists() && it.length() >= (DEMO_TARGET_BYTES - 512L * 1024L) }
    }

    private fun resolveWritableDemoDir(context: Context): File {
        val candidates = listOfNotNull(
            File(context.filesDir, "demo"),
            runCatching { context.getExternalFilesDir("demo") }.getOrNull(),
            File(context.cacheDir, "demo")
        )
        for (dir in candidates) {
            val ok = runCatching {
                if (!dir.exists()) dir.mkdirs()
                if (!dir.exists() || !dir.isDirectory) return@runCatching false
                val probe = File(dir, ".probe_${System.nanoTime()}")
                probe.outputStream().use { it.write(1) }
                val exists = probe.exists()
                probe.delete()
                exists
            }.getOrDefault(false)
            if (ok) return dir
        }
        error("No writable storage directory available for the demo video.")
    }

    suspend fun ensureDemoVideoFile(
        context: Context,
        onProgress: (Float, String) -> Unit
    ): Result<File> = withContext(Dispatchers.IO) {
        runCatching {
            resolveDemoFile(context)?.let { existing ->
                onProgress(1f, "Demo video ready (75 MB • 01:00)")
                return@runCatching existing
            }

            val demoDir = resolveWritableDemoDir(context)
            val usable = runCatching { StatFs(demoDir.absolutePath).availableBytes }.getOrDefault(Long.MAX_VALUE)
            val required = 115L * 1024L * 1024L
            if (usable < required) {
                val haveMb = (usable / (1024L * 1024L)).coerceAtLeast(0L)
                error("Need at least 115 MB free space to create the 75 MB demo video (available: ${haveMb} MB).")
            }

            val outFile = File(demoDir, DEMO_FILENAME)
            val tempAacFile = File(demoDir, ".demo_audio_tmp.m4a")
            try {
                onProgress(0.02f, "Synthesizing 60s stereo audio track…")
                val audioReady = generateDemoAudioM4a(tempAacFile)

                val encoderCandidates = buildList {
                    add(null)
                    val list = runCatching {
                        MediaCodecList(MediaCodecList.REGULAR_CODECS).codecInfos
                    }.getOrNull().orEmpty()
                    list.filter { info ->
                        info.isEncoder &&
                            info.supportedTypes.any { it.equals(MediaFormat.MIMETYPE_VIDEO_AVC, true) } &&
                            (info.name.startsWith("c2.android.", true) || info.name.startsWith("OMX.google.", true))
                    }.map { it.name }.distinct().forEach { add(it) }
                }

                var lastError: Throwable? = null
                var generated = false
                for ((idx, codecName) in encoderCandidates.withIndex()) {
                    currentCoroutineContext().ensureActive()
                    if (outFile.exists()) outFile.delete()
                    try {
                        if (idx > 0) {
                            onProgress(0.08f, "Switching to compatibility encoder ($codecName)…")
                        }
                        encodeDemoMp4(
                            outFile = outFile,
                            audioM4aFile = tempAacFile.takeIf { audioReady && it.exists() && it.length() > 512L },
                            forcedCodecName = codecName,
                            onProgress = onProgress
                        )
                        generated = true
                        break
                    } catch (ce: CancellationException) {
                        outFile.delete()
                        throw ce
                    } catch (t: Throwable) {
                        lastError = t
                        Log.w(DEMO_TAG, "Demo encode attempt #${idx + 1} (${codecName ?: "default-hw"}) failed", t)
                        outFile.delete()
                    }
                }
                if (!generated) {
                    throw IllegalStateException(
                        lastError?.localizedMessage ?: "Failed to generate demo video on this device.",
                        lastError
                    )
                }

                // Ensure final file is exact 75 MB using a standards-compliant ISO BMFF 'free' skip box if VBR undershoots
                if (outFile.length() < DEMO_TARGET_BYTES) {
                    onProgress(0.98f, "Finalizing 75 MB demo package…")
                    appendIsoFreeBox(outFile, DEMO_TARGET_BYTES)
                }

                onProgress(1f, "Demo ready (01:00 • ${String.format(Locale.US, "%.1f", outFile.length() / (1024f * 1024f))} MB)")
                outFile
            } finally {
                runCatching { tempAacFile.delete() }
            }
        }
    }

    private suspend fun encodeDemoMp4(
        outFile: File,
        audioM4aFile: File?,
        forcedCodecName: String?,
        onProgress: (Float, String) -> Unit
    ) {
        outFile.parentFile?.mkdirs()
        val encoder = if (forcedCodecName != null) {
            MediaCodec.createByCodecName(forcedCodecName)
        } else {
            MediaCodec.createEncoderByType(MediaFormat.MIMETYPE_VIDEO_AVC)
        }
        val codecCaps = runCatching {
            encoder.codecInfo.getCapabilitiesForType(MediaFormat.MIMETYPE_VIDEO_AVC)
        }.getOrNull()
        val vCaps = codecCaps?.videoCapabilities
        val alignW = (vCaps?.widthAlignment ?: 2).coerceAtLeast(2)
        val alignH = (vCaps?.heightAlignment ?: 2).coerceAtLeast(2)
        val outW = ((DEMO_WIDTH / alignW) * alignW).coerceAtLeast(alignW)
        val outH = ((DEMO_HEIGHT / alignH) * alignH).coerceAtLeast(alignH)
        val targetBitrate = vCaps?.bitrateRange?.let { DEMO_VIDEO_BITRATE.coerceIn(it.lower, it.upper) }
            ?: DEMO_VIDEO_BITRATE

        var inputSurface: android.view.Surface? = null
        var glRenderer: GlSurfaceFrameRenderer? = null
        var muxer: MediaMuxer? = null
        var muxerFos: FileOutputStream? = null
        val audioExtractor = MediaExtractor()
        var videoTrackIndex = -1
        var audioTrackIn = -1
        var audioTrackOut = -1
        var encoderStarted = false
        var muxerStarted = false
        var videoSamplesWritten = 0

        val frameBitmap = Bitmap.createBitmap(outW, outH, Bitmap.Config.ARGB_8888)
        val canvas = Canvas(frameBitmap)
        val grainTile = createGrainTile(256, 256)
        val grainShader = BitmapShader(grainTile, Shader.TileMode.REPEAT, Shader.TileMode.REPEAT)
        val grainMatrix = Matrix()
        val grainPaint = Paint().apply {
            shader = grainShader
            alpha = 46
        }

        val orbPaint = Paint(Paint.ANTI_ALIAS_FLAG)
        val barPaint = Paint(Paint.ANTI_ALIAS_FLAG)
        val cardPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply { color = Color.argb(120, 10, 16, 14) }
        val borderPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
            style = Paint.Style.STROKE
            strokeWidth = 3f
            color = Color.argb(85, 255, 255, 255)
        }
        val titlePaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
            color = Color.WHITE
            textAlign = Paint.Align.CENTER
            typeface = Typeface.create(Typeface.DEFAULT, Typeface.BOLD)
            textSize = 56f * (outW / 1080f)
        }
        val subPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
            color = Color.argb(210, 235, 245, 242)
            textAlign = Paint.Align.CENTER
            typeface = Typeface.create(Typeface.DEFAULT, Typeface.NORMAL)
            textSize = 32f * (outW / 1080f)
        }
        val timePaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
            color = 0xFFE6FF4B.toInt()
            textAlign = Paint.Align.CENTER
            typeface = Typeface.MONOSPACE
            textSize = 64f * (outW / 1080f)
        }
        val guidePaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
            style = Paint.Style.STROKE
            strokeWidth = 2f
            color = Color.argb(40, 255, 255, 255)
        }

        val bgGradients = scenes.map { sc ->
            LinearGradient(
                0f, 0f, outW * 0.4f, outH.toFloat(),
                intArrayOf(sc.topColor, sc.bottomColor),
                floatArrayOf(0f, 1f),
                Shader.TileMode.CLAMP
            )
        }
        val bgPaint = Paint()
        val rectBuf = RectF()
        val barCount = 28

        try {
            val baseFormat = MediaFormat.createVideoFormat(MediaFormat.MIMETYPE_VIDEO_AVC, outW, outH).apply {
                setInteger(MediaFormat.KEY_COLOR_FORMAT, MediaCodecInfo.CodecCapabilities.COLOR_FormatSurface)
                setInteger(MediaFormat.KEY_BIT_RATE, targetBitrate)
                setInteger(MediaFormat.KEY_FRAME_RATE, DEMO_FPS)
                setInteger(MediaFormat.KEY_I_FRAME_INTERVAL, 1)
            }
            try {
                val cbrFormat = MediaFormat.createVideoFormat(MediaFormat.MIMETYPE_VIDEO_AVC, outW, outH).apply {
                    setInteger(MediaFormat.KEY_COLOR_FORMAT, MediaCodecInfo.CodecCapabilities.COLOR_FormatSurface)
                    setInteger(MediaFormat.KEY_BIT_RATE, targetBitrate)
                    setInteger(MediaFormat.KEY_FRAME_RATE, DEMO_FPS)
                    setInteger(MediaFormat.KEY_I_FRAME_INTERVAL, 1)
                    val encCaps = codecCaps?.encoderCapabilities
                    if (encCaps != null && encCaps.isBitrateModeSupported(MediaCodecInfo.EncoderCapabilities.BITRATE_MODE_CBR)) {
                        setInteger(MediaFormat.KEY_BITRATE_MODE, MediaCodecInfo.EncoderCapabilities.BITRATE_MODE_CBR)
                    }
                }
                encoder.configure(cbrFormat, null, null, MediaCodec.CONFIGURE_FLAG_ENCODE)
            } catch (_: Throwable) {
                runCatching { encoder.reset() }
                encoder.configure(baseFormat, null, null, MediaCodec.CONFIGURE_FLAG_ENCODE)
            }

            inputSurface = encoder.createInputSurface()
            glRenderer = GlSurfaceFrameRenderer(inputSurface)
            encoder.start()
            encoderStarted = true

            val createdMuxer = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) {
                val fos = FileOutputStream(outFile)
                muxerFos = fos
                MediaMuxer(fos.fd, MediaMuxer.OutputFormat.MUXER_OUTPUT_MPEG_4)
            } else {
                MediaMuxer(outFile.absolutePath, MediaMuxer.OutputFormat.MUXER_OUTPUT_MPEG_4)
            }
            muxer = createdMuxer

            if (audioM4aFile != null) {
                runCatching {
                    audioExtractor.setDataSource(audioM4aFile.absolutePath)
                    for (i in 0 until audioExtractor.trackCount) {
                        val tf = audioExtractor.getTrackFormat(i)
                        val mime = tf.getString(MediaFormat.KEY_MIME).orEmpty()
                        if (mime.contains("mp4a") || mime.contains("aac")) {
                            audioExtractor.selectTrack(i)
                            if (audioExtractor.sampleTime >= 0L) {
                                audioTrackIn = i
                                audioTrackOut = createdMuxer.addTrack(tf)
                            }
                            break
                        }
                    }
                }
            }

            val totalFrames = ((DEMO_DURATION_MS * DEMO_FPS) / 1000L).toInt()
            val bufferInfo = MediaCodec.BufferInfo()
            var lastVideoPtsUs = -1L

            fun drainEncoder(endOfStream: Boolean) {
                var emptyRetries = 0
                while (true) {
                    val status = encoder.dequeueOutputBuffer(bufferInfo, if (endOfStream) 15_000L else 0L)
                    when {
                        status == MediaCodec.INFO_TRY_AGAIN_LATER -> {
                            if (!endOfStream || ++emptyRetries > 200) break
                        }
                        status == MediaCodec.INFO_OUTPUT_FORMAT_CHANGED -> {
                            if (!muxerStarted) {
                                videoTrackIndex = createdMuxer.addTrack(encoder.outputFormat)
                                createdMuxer.start()
                                muxerStarted = true
                            }
                        }
                        status >= 0 -> {
                            val outBuf = encoder.getOutputBuffer(status)
                            val isCfg = (bufferInfo.flags and MediaCodec.BUFFER_FLAG_CODEC_CONFIG) != 0
                            if (outBuf != null && bufferInfo.size > 0 && muxerStarted && !isCfg) {
                                outBuf.position(bufferInfo.offset)
                                outBuf.limit(bufferInfo.offset + bufferInfo.size)
                                val safePts = if (bufferInfo.presentationTimeUs <= lastVideoPtsUs) {
                                    lastVideoPtsUs + 1L
                                } else bufferInfo.presentationTimeUs
                                lastVideoPtsUs = safePts
                                val copy = MediaCodec.BufferInfo().apply {
                                    set(bufferInfo.offset, bufferInfo.size, safePts, bufferInfo.flags and MediaCodec.BUFFER_FLAG_END_OF_STREAM.inv())
                                }
                                createdMuxer.writeSampleData(videoTrackIndex, outBuf, copy)
                                videoSamplesWritten++
                            }
                            val sawEos = (bufferInfo.flags and MediaCodec.BUFFER_FLAG_END_OF_STREAM) != 0
                            encoder.releaseOutputBuffer(status, false)
                            if (sawEos) break
                        }
                    }
                }
            }

            for (f in 0 until totalFrames) {
                currentCoroutineContext().ensureActive()
                val timeMs = (f * 1000L) / DEMO_FPS
                val ptsUs = (f * 1_000_000L) / DEMO_FPS
                val sec = timeMs / 1000f
                val sceneIdx = ((timeMs / 10_000L).toInt()).coerceIn(0, scenes.lastIndex)
                val sc = scenes[sceneIdx]

                // 1. Cinematic background gradient
                bgPaint.shader = bgGradients[sceneIdx]
                canvas.drawRect(0f, 0f, outW.toFloat(), outH.toFloat(), bgPaint)

                // 2. Smooth parallax bokeh orbs
                for (o in 0..4) {
                    val phase = sec * (0.45f + o * 0.14f) + o * 1.4f
                    val ox = outW * (0.2f + 0.6f * (0.5f + 0.45f * sin(phase.toDouble()).toFloat()))
                    val oy = outH * (0.15f + o * 0.16f + 0.05f * sin((phase * 1.3f).toDouble()).toFloat())
                    val radius = (outW * (0.16f + (o % 3) * 0.07f))
                    orbPaint.color = if (o % 2 == 0) sc.accentA else sc.accentB
                    orbPaint.alpha = 46
                    canvas.drawCircle(ox, oy, radius, orbPaint)
                }

                // 3. Subtle safe-zone framing guides
                val padX = outW * 0.07f
                val padY = outH * 0.06f
                rectBuf.set(padX, padY, outW - padX, outH - padY)
                canvas.drawRoundRect(rectBuf, 28f, 28f, guidePaint)

                // 4. Center studio HUD card (leaves bottom caption area completely clean!)
                val cardTop = outH * 0.22f
                val cardBottom = outH * 0.50f
                rectBuf.set(outW * 0.10f, cardTop, outW * 0.90f, cardBottom)
                canvas.drawRoundRect(rectBuf, 44f, 44f, cardPaint)
                canvas.drawRoundRect(rectBuf, 44f, 44f, borderPaint)

                val secInt = (timeMs / 1000L).toInt()
                val tenth = ((timeMs % 1000L) / 100L).toInt()
                val tcText = String.format(Locale.US, "%02d:%02d.%d / 01:00.0", secInt / 60, secInt % 60, tenth)
                canvas.drawText(sc.label, outW * 0.5f, cardTop + outH * 0.06f, titlePaint)
                canvas.drawText(sc.subtitle, outW * 0.5f, cardTop + outH * 0.105f, subPaint)
                timePaint.color = sc.accentB
                canvas.drawText(tcText, outW * 0.5f, cardTop + outH * 0.17f, timePaint)

                // 5. Animated spectrum visualizer bars reacting to the synthetic beat (116 BPM)
                val barAreaLeft = outW * 0.16f
                val barAreaW = outW * 0.68f
                val stepW = barAreaW / barCount
                val baseY = cardBottom - outH * 0.04f
                val beat = (sec * (116f / 60f)) % 1f
                val kickEnv = exp((-beat * 6f).toDouble()).toFloat()
                for (b in 0 until barCount) {
                    val norm = b.toFloat() / (barCount - 1)
                    val wave = 0.28f + 0.52f * kotlin.math.abs(sin((sec * 4.5f + b * 0.42f).toDouble()).toFloat())
                    val barH = (outH * 0.065f) * (wave * (0.65f + 0.6f * kickEnv) * (1f - 0.3f * kotlin.math.abs(norm - 0.5f)))
                    barPaint.color = if (b % 2 == 0) sc.accentA else sc.accentB
                    barPaint.alpha = 215
                    val bx = barAreaLeft + b * stepW + stepW * 0.18f
                    rectBuf.set(bx, baseY - barH, bx + stepW * 0.64f, baseY)
                    canvas.drawRoundRect(rectBuf, 8f, 8f, barPaint)
                }

                // 6. Subtle animated film grain (adds natural cinema texture & helps sustain ~10 Mbps bitrate)
                grainMatrix.setTranslate(((f * 73) % 256).toFloat(), ((f * 137) % 256).toFloat())
                grainShader.setLocalMatrix(grainMatrix)
                canvas.drawRect(0f, 0f, outW.toFloat(), outH.toFloat(), grainPaint)

                // 7. Top progress bar inside the video
                val pBarW = (outW - padX * 2f) * ((f + 1).toFloat() / totalFrames)
                barPaint.color = sc.accentA
                barPaint.alpha = 230
                rectBuf.set(padX, padY + 26f, padX + pBarW, padY + 34f)
                canvas.drawRoundRect(rectBuf, 4f, 4f, barPaint)

                drainEncoder(false)
                glRenderer.renderFrame(frameBitmap, ptsUs, outW, outH)
                drainEncoder(false)

                if (f % 15 == 0 || f == totalFrames - 1) {
                    val p = 0.08f + ((f + 1).toFloat() / totalFrames) * 0.84f
                    onProgress(p, "Building 60s demo (${f + 1}/$totalFrames frames)…")
                }
            }

            encoder.signalEndOfInputStream()
            drainEncoder(true)

            if (muxerStarted && audioTrackIn >= 0 && audioTrackOut >= 0) {
                onProgress(0.94f, "Adding 60s stereo audio…")
                val buf = ByteBuffer.allocate(256 * 1024)
                val info = MediaCodec.BufferInfo()
                var lastPts = -1L
                while (true) {
                    buf.clear()
                    val sz = audioExtractor.readSampleData(buf, 0)
                    if (sz < 0) break
                    val rawPts = audioExtractor.sampleTime.coerceAtLeast(0L)
                    if (rawPts > DEMO_DURATION_MS * 1000L + 500_000L) break
                    val safePts = if (rawPts <= lastPts) lastPts + 1L else rawPts
                    lastPts = safePts
                    info.set(0, sz, safePts, if ((audioExtractor.sampleFlags and MediaExtractor.SAMPLE_FLAG_SYNC) != 0) MediaCodec.BUFFER_FLAG_KEY_FRAME else 0)
                    runCatching { createdMuxer.writeSampleData(audioTrackOut, buf, info) }
                    audioExtractor.advance()
                }
            }
        } finally {
            grainTile.recycle()
            frameBitmap.recycle()
            runCatching { glRenderer?.release() }
            runCatching { inputSurface?.release() }
            if (encoderStarted) runCatching { encoder.stop() }
            runCatching { encoder.release() }
            if (muxerStarted) runCatching { muxer?.stop() }
            runCatching { muxer?.release() }
            runCatching { muxerFos?.flush() }
            runCatching { muxerFos?.close() }
            runCatching { audioExtractor.release() }
        }

        if (!muxerStarted || videoSamplesWritten == 0 || !outFile.exists() || outFile.length() < 10_000L) {
            error("Demo video encoder produced no usable output.")
        }
    }

    private fun createGrainTile(w: Int, h: Int): Bitmap {
        val bmp = Bitmap.createBitmap(w, h, Bitmap.Config.ARGB_8888)
        val pixels = IntArray(w * h)
        val rng = Random(42)
        for (i in pixels.indices) {
            val v = rng.nextInt(256)
            pixels[i] = Color.argb(90, v, v, v)
        }
        bmp.setPixels(pixels, 0, w, 0, 0, w, h)
        return bmp
    }

    /**
     * Synthesizes a clean 60-second stereo ambient music + soft beat AAC M4A file so users can
     * verify audio playback, timeline waveform sync, Smart Share extraction, and MP4 export muxing.
     */
    private fun generateDemoAudioM4a(outFile: File): Boolean {
        var encoder: MediaCodec? = null
        var muxer: MediaMuxer? = null
        var muxerFos: FileOutputStream? = null
        var muxerStarted = false
        var trackIdx = -1
        var samplesWritten = 0
        return try {
            outFile.parentFile?.mkdirs()
            if (outFile.exists()) outFile.delete()
            val format = MediaFormat.createAudioFormat(
                MediaFormat.MIMETYPE_AUDIO_AAC,
                DEMO_AUDIO_SAMPLE_RATE,
                DEMO_AUDIO_CHANNELS
            ).apply {
                setInteger(MediaFormat.KEY_AAC_PROFILE, MediaCodecInfo.CodecProfileLevel.AACObjectLC)
                setInteger(MediaFormat.KEY_BIT_RATE, DEMO_AUDIO_BITRATE)
                setInteger(MediaFormat.KEY_MAX_INPUT_SIZE, 16 * 1024)
            }
            val enc = MediaCodec.createEncoderByType(MediaFormat.MIMETYPE_AUDIO_AAC)
            enc.configure(format, null, null, MediaCodec.CONFIGURE_FLAG_ENCODE)
            enc.start()
            encoder = enc

            val createdMuxer = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) {
                val fos = FileOutputStream(outFile)
                muxerFos = fos
                MediaMuxer(fos.fd, MediaMuxer.OutputFormat.MUXER_OUTPUT_MPEG_4)
            } else {
                MediaMuxer(outFile.absolutePath, MediaMuxer.OutputFormat.MUXER_OUTPUT_MPEG_4)
            }
            muxer = createdMuxer

            val totalSamples = (DEMO_DURATION_MS * DEMO_AUDIO_SAMPLE_RATE / 1000L).toInt()
            val chunkSamples = 1024
            val pcmShort = ShortArray(chunkSamples * DEMO_AUDIO_CHANNELS)
            val pcmBytes = ByteArray(pcmShort.size * 2)
            val bb = ByteBuffer.wrap(pcmBytes).order(ByteOrder.LITTLE_ENDIAN)
            val info = MediaCodec.BufferInfo()

            val chords = arrayOf(
                doubleArrayOf(220.0, 261.63, 329.63), // Am
                doubleArrayOf(174.61, 220.0, 261.63), // F
                doubleArrayOf(196.0, 246.94, 293.66), // G
                doubleArrayOf(164.81, 196.0, 246.94)  // Em
            )
            var cursor = 0
            var inputEos = false
            var outputEos = false
            var lastPts = -1L

            while (!outputEos) {
                if (!inputEos) {
                    val inIdx = enc.dequeueInputBuffer(10_000L)
                    if (inIdx >= 0) {
                        val inBuf = enc.getInputBuffer(inIdx)
                        if (cursor >= totalSamples) {
                            enc.queueInputBuffer(inIdx, 0, 0, 0L, MediaCodec.BUFFER_FLAG_END_OF_STREAM)
                            inputEos = true
                        } else if (inBuf != null) {
                            val count = minOf(chunkSamples, totalSamples - cursor)
                            for (i in 0 until count) {
                                val sampleIdx = cursor + i
                                val t = sampleIdx.toDouble() / DEMO_AUDIO_SAMPLE_RATE
                                val chord = chords[((t / 5.0).toInt()) % chords.size]
                                val pad = (sin(2 * PI * chord[0] * t) +
                                    0.7 * sin(2 * PI * chord[1] * t) +
                                    0.5 * sin(2 * PI * chord[2] * t)) * 0.14
                                val beatPhase = (t * (116.0 / 60.0)) % 1.0
                                val kick = sin(2 * PI * (58.0 + 95.0 * exp(-beatPhase * 18.0)) * beatPhase) *
                                    exp(-beatPhase * 8.5) * 0.30
                                val pan = 0.08 * sin(2 * PI * 0.25 * t)
                                val left = ((pad * (1.0 - pan) + kick) * 0.85).coerceIn(-0.98, 0.98)
                                val right = ((pad * (1.0 + pan) + kick) * 0.85).coerceIn(-0.98, 0.98)
                                pcmShort[i * 2] = (left * 32767.0).toInt().toShort()
                                pcmShort[i * 2 + 1] = (right * 32767.0).toInt().toShort()
                            }
                            bb.clear()
                            bb.asShortBuffer().put(pcmShort, 0, count * DEMO_AUDIO_CHANNELS)
                            val byteLen = count * DEMO_AUDIO_CHANNELS * 2
                            inBuf.clear()
                            inBuf.put(pcmBytes, 0, byteLen)
                            val ptsUs = (cursor.toLong() * 1_000_000L) / DEMO_AUDIO_SAMPLE_RATE
                            enc.queueInputBuffer(inIdx, 0, byteLen, ptsUs, 0)
                            cursor += count
                        }
                    }
                }

                val outIdx = enc.dequeueOutputBuffer(info, 5_000L)
                when {
                    outIdx == MediaCodec.INFO_OUTPUT_FORMAT_CHANGED -> {
                        if (!muxerStarted) {
                            trackIdx = createdMuxer.addTrack(enc.outputFormat)
                            createdMuxer.start()
                            muxerStarted = true
                        }
                    }
                    outIdx >= 0 -> {
                        val isCfg = (info.flags and MediaCodec.BUFFER_FLAG_CODEC_CONFIG) != 0
                        val outBuf = enc.getOutputBuffer(outIdx)
                        if (outBuf != null && info.size > 0 && muxerStarted && !isCfg) {
                            outBuf.position(info.offset)
                            outBuf.limit(info.offset + info.size)
                            val safePts = if (info.presentationTimeUs <= lastPts) lastPts + 1L else info.presentationTimeUs
                            lastPts = safePts
                            val copy = MediaCodec.BufferInfo().apply {
                                set(info.offset, info.size, safePts, info.flags and MediaCodec.BUFFER_FLAG_END_OF_STREAM.inv())
                            }
                            createdMuxer.writeSampleData(trackIdx, outBuf, copy)
                            samplesWritten++
                        }
                        val sawEos = (info.flags and MediaCodec.BUFFER_FLAG_END_OF_STREAM) != 0
                        enc.releaseOutputBuffer(outIdx, false)
                        if (sawEos) outputEos = true
                    }
                }
            }
            muxerStarted && samplesWritten > 0
        } catch (t: Throwable) {
            Log.w(DEMO_TAG, "Demo audio synthesis failed; continuing video-only", t)
            false
        } finally {
            runCatching { encoder?.stop() }
            runCatching { encoder?.release() }
            if (muxerStarted) runCatching { muxer?.stop() }
            runCatching { muxer?.release() }
            runCatching { muxerFos?.flush() }
            runCatching { muxerFos?.close() }
        }
    }

    /**
     * Appends a valid ISO/IEC 14496-12 'free' box at EOF so the MP4 hits the exact target
     * size (75 MB) without altering any 'moov' or 'mdat' chunk offsets.
     */
    private fun appendIsoFreeBox(file: File, targetBytes: Long) {
        val current = file.length()
        val pad = targetBytes - current
        if (pad < 8L || pad > Int.MAX_VALUE.toLong()) return
        BufferedOutputStream(FileOutputStream(file, true), 1024 * 1024).use { out ->
            val header = ByteBuffer.allocate(8).order(ByteOrder.BIG_ENDIAN).apply {
                putInt(pad.toInt())
                put('f'.code.toByte())
                put('r'.code.toByte())
                put('e'.code.toByte())
                put('e'.code.toByte())
            }.array()
            out.write(header)
            var remaining = pad - 8L
            val zeros = ByteArray(1024 * 1024)
            while (remaining > 0L) {
                val chunk = minOf(remaining, zeros.size.toLong()).toInt()
                out.write(zeros, 0, chunk)
                remaining -= chunk
            }
            out.flush()
        }
    }

    fun buildDemoProject(videoFile: File): Project {
        val yellowHighlight = Style(
            fontFamily = "Poppins",
            size = 24f,
            bold = true,
            textColor = "#FFE6FF4B",
            outlineColor = "#FF000000",
            outlineWidth = 3f,
            glow = true,
            glowColor = "#FFE6FF4B",
            glowIntensity = 0.85f
        )
        val cyanHighlight = Style(
            fontFamily = "Poppins",
            size = 23f,
            bold = true,
            textColor = "#FF2EE59D",
            gradientStart = "#FF38BDF8",
            gradientEnd = "#FF2EE59D",
            outlineColor = "#FF000000",
            outlineWidth = 2.5f,
            glow = true,
            glowColor = "#FF2EE59D",
            glowIntensity = 0.7f
        )
        val coralHighlight = Style(
            fontFamily = "Poppins",
            size = 23f,
            bold = true,
            textColor = "#FFFFFFFF",
            boxColor = "#FFE11D48",
            outlineColor = "#FF000000",
            outlineWidth = 1.5f
        )

        fun seg(
            startMs: Long,
            endMs: Long,
            text: String,
            animation: CaptionAnimation,
            highlights: Map<String, Style> = emptyMap(),
            keyframes: List<CaptionKeyframe> = emptyList()
        ): Segment {
            val tokens = text.split(" ").filter { it.isNotBlank() }
            val step = ((endMs - startMs).coerceAtLeast(300L)) / tokens.size.coerceAtLeast(1)
            val words = tokens.mapIndexed { idx, token ->
                val cleanKey = token.lowercase(Locale.ROOT).trim(',', '.', '!', '?')
                Word(
                    text = token,
                    start = startMs + idx * step,
                    end = if (idx == tokens.lastIndex) endMs else startMs + (idx + 1) * step,
                    style = highlights[cleanKey]
                )
            }
            return Segment(
                start = startMs,
                end = endMs,
                words = words,
                animation = animation,
                animationDurationMs = 340L,
                keyframes = keyframes
            )
        }

        val sampleKeyframes = listOf(
            CaptionKeyframe(
                timeFraction = 0.0f,
                offsetX = 0f,
                offsetY = 0.03f,
                scale = 0.88f,
                alpha = 0.6f,
                easing = EasingCurve(0.22f, 1.0f, 0.36f, 1.0f, "Smooth Out")
            ),
            CaptionKeyframe(
                timeFraction = 0.45f,
                offsetX = 0f,
                offsetY = -0.02f,
                scale = 1.12f,
                alpha = 1f,
                easing = EasingCurve(0.34f, 1.45f, 0.64f, 1.0f, "Overshoot")
            ),
            CaptionKeyframe(
                timeFraction = 1.0f,
                offsetX = 0f,
                offsetY = 0f,
                scale = 1.0f,
                alpha = 1f
            )
        )

        val segments = listOf(
            seg(0L, 4_000L, "CapEdit 60 second demo video ready hai", CaptionAnimation.SMOOTH_RISE, mapOf("capedit" to yellowHighlight, "demo" to cyanHighlight)),
            seg(4_000L, 8_000L, "Yahan har ek feature test kar sakte ho", CaptionAnimation.POP_IN, mapOf("feature" to yellowHighlight, "test" to coralHighlight)),
            seg(8_000L, 12_000L, "Simple line aur Highlight bilkul alag hain", CaptionAnimation.WORD_BOUNCE, mapOf("highlight" to yellowHighlight, "alag" to cyanHighlight)),
            seg(12_000L, 16_000L, "Ye line keyframes ke saath move karegi", CaptionAnimation.FADE, mapOf("keyframes" to cyanHighlight), keyframes = sampleKeyframes),
            seg(16_000L, 20_000L, "Hindi bhi support hai: नमस्ते दोस्तों!", CaptionAnimation.BLUR_REVEAL, mapOf("नमस्ते" to yellowHighlight)),
            seg(20_000L, 24_000L, "Colors gradient glow aur box try karo", CaptionAnimation.GLOW_PULSE, mapOf("gradient" to cyanHighlight, "glow" to yellowHighlight)),
            seg(24_000L, 28_000L, "Timeline pe drag karke timing set karo", CaptionAnimation.WAVE, mapOf("timeline" to coralHighlight, "timing" to yellowHighlight)),
            seg(28_000L, 32_000L, "Rotate View aur Lock button check karo", CaptionAnimation.SLIDE_UP, mapOf("rotate" to cyanHighlight, "lock" to yellowHighlight)),
            seg(32_000L, 36_000L, "Smart Share AI se free SRT lao", CaptionAnimation.TYPEWRITER, mapOf("smart" to yellowHighlight, "free" to cyanHighlight)),
            seg(36_000L, 40_000L, "Original 1080p 30fps audio sync video", CaptionAnimation.CINEMATIC_ZOOM, mapOf("1080p" to yellowHighlight, "sync" to cyanHighlight)),
            seg(40_000L, 44_000L, "Beat sync visualizer check karo upar", CaptionAnimation.HEARTBEAT, mapOf("beat" to coralHighlight, "visualizer" to yellowHighlight)),
            seg(44_000L, 48_000L, "PNG ZIP overlay bhi original size mein", CaptionAnimation.FLOAT_DRIFT, mapOf("png" to cyanHighlight, "original" to yellowHighlight)),
            seg(48_000L, 52_000L, "SRT aur ASS subtitle export ready hai", CaptionAnimation.CURSIVE_WRITE, mapOf("srt" to yellowHighlight, "ass" to coralHighlight)),
            seg(52_000L, 56_000L, "File size 75 MB aur length 01:00", CaptionAnimation.POP_IN, mapOf("75" to yellowHighlight, "01:00" to cyanHighlight)),
            seg(56_000L, 60_000L, "Ab Export MP4 karke Gallery check karo", CaptionAnimation.SMOOTH_RISE, mapOf("export" to yellowHighlight, "gallery" to cyanHighlight))
        )

        return Project(
            id = DEMO_PROJECT_ID,
            title = "CapEdit Demo (60s • 75MB)",
            videoPath = videoFile.absolutePath,
            durationMs = DEMO_DURATION_MS,
            language = CaptionLanguage.HINGLISH,
            globalStyle = Style(
                fontFamily = "Poppins",
                size = 21f,
                bold = true,
                textColor = "#FFFFFFFF",
                outlineColor = "#FF000000",
                outlineWidth = 2.6f,
                shadow = true
            ),
            positionPreset = CaptionPosition.BOTTOM,
            boxOffsetX = 0f,
            boxOffsetY = 0.28f,
            segments = segments
        )
    }
}
