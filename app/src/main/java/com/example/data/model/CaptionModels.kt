package com.example.data.model

import androidx.compose.ui.graphics.Color
import com.squareup.moshi.JsonClass
import java.util.Locale
import java.util.UUID

enum class CaptionLanguage(val displayName: String, val subtitle: String, val code: String) {
    HINDI("Hindi", "Devanagari script", "hi-IN"),
    HINGLISH("Hinglish", "Romanized Hindi (e.g. khwab)", "hi-Latn"),
    ENGLISH("English", "Standard English", "en")
}

enum class CaptionPacing(val displayName: String, val subtitle: String, val minWords: Int, val maxWords: Int) {
    PUNCHY("Punchy", "3–5 words • Reels pace", 3, 5),
    BALANCED("Balanced", "6–9 words • Edits style", 6, 9),
    FULL("Classic", "8–12 words • Full line", 8, 12)
}

data class TranscriptionOptions(
    val language: CaptionLanguage = CaptionLanguage.HINGLISH,
    val pacing: CaptionPacing = CaptionPacing.BALANCED,
    val autoHighlight: Boolean = true,
    val contextHint: String = ""
)

enum class CaptionAnimation(val displayName: String, val subtitle: String = "") {
    NONE("None", "Static crisp text"),
    SMOOTH_RISE("Smooth Rise", "Silky eased glide up"),
    SOFT_ZOOM("Soft Zoom", "Gentle breathing zoom-in"),
    POP_IN("Pop-in", "Punchy spring pop"),
    FADE("Fade", "Clean cinema dissolve"),
    SLIDE_UP("Slide-up", "Fast vertical lift"),
    TYPEWRITER("Typewriter", "Letter-by-letter reveal"),
    WORD_BOUNCE("Bounce", "Active word lift"),
    WAVE("Wave", "Smooth flowing ripple"),
    BLUR_REVEAL("Soft Blur", "Focus fade-in"),
    FLOAT_DRIFT("Anime Drift", "Zero-gravity float"),
    GLOW_PULSE("Glow Pulse", "Neon AMV halo"),
    CINEMATIC_ZOOM("AMV Zoom", "Slow dramatic zoom"),
    GLITCH_SNAP("Glitch Cut", "Cyber flicker snap"),
    HEARTBEAT("Beat Sync", "Rhythmic beat pulse"),
    SLIDE_LEFT("Whip Slide", "Smooth side glide"),
    SPARKLE_FADE("Dream Fade", "Ethereal lofi fade"),
    CURSIVE_WRITE("Cursive Pen", "Smooth ink write-on reveal")
}

enum class CaptionAnimationDirection(val displayName: String, val subtitle: String) {
    DEFAULT("Classic", "Smooth word-by-word"),
    RIGHT("Right →", "Flow word-by-word right")
}

enum class CaptionPosition(val displayName: String, val offsetY: Float) {
    TOP("Top", -0.32f),
    MIDDLE("Middle", 0.0f),
    BOTTOM("Bottom", 0.28f),
    CUSTOM("Custom", 0.28f)
}

enum class EditorMode {
    EDIT,
    HIGHLIGHT
}

enum class ExportFormat(val label: String, val detail: String, val extension: String) {
    BURNED_MP4("Video with captions", "Original quality & FPS MP4 with audio", "mp4"),
    TRANSPARENT_PNG_ZIP("Transparent overlay", "Original resolution RGBA PNG sequence (.zip)", "zip"),
    SRT("SRT subtitles", "Standard plain-text subtitle file", "srt"),
    ASS("ASS styled subtitles", "Per-word color, font & animation tags", "ass")
}

@JsonClass(generateAdapter = true)
data class EasingCurve(
    val x1: Float = 0.22f,
    val y1: Float = 1.0f,
    val x2: Float = 0.36f,
    val y2: Float = 1.0f,
    val presetName: String = "Smooth Out"
)

val easingPresets: List<EasingCurve> = listOf(
    EasingCurve(0.22f, 1.00f, 0.36f, 1.00f, "Smooth Out"),
    EasingCurve(0.16f, 1.00f, 0.30f, 1.00f, "Anime Snap"),
    EasingCurve(0.34f, 1.45f, 0.64f, 1.00f, "Overshoot"),
    EasingCurve(0.25f, 1.32f, 0.45f, 0.98f, "Bounce Soft"),
    EasingCurve(0.42f, 0.00f, 0.58f, 1.00f, "Ease In-Out"),
    EasingCurve(0.00f, 0.00f, 0.58f, 1.00f, "Ease Out"),
    EasingCurve(0.42f, 0.00f, 1.00f, 1.00f, "Ease In"),
    EasingCurve(0.85f, 0.00f, 0.15f, 1.00f, "Dramatic"),
    EasingCurve(0.08f, 0.92f, 0.92f, 0.08f, "Hold Slow"),
    EasingCurve(0.00f, 0.00f, 1.00f, 1.00f, "Linear")
)

@JsonClass(generateAdapter = true)
data class CaptionKeyframe(
    val id: String = UUID.randomUUID().toString(),
    val timeFraction: Float = 0f,
    val offsetX: Float = 0f,
    val offsetY: Float = 0f,
    val scale: Float = 1f,
    val rotationDeg: Float = 0f,
    val alpha: Float = 1f,
    val easing: EasingCurve = EasingCurve()
)

data class KeyframeEval(
    val offsetX: Float = 0f,
    val offsetY: Float = 0f,
    val scale: Float = 1f,
    val rotationDeg: Float = 0f,
    val alpha: Float = 1f
)

@JsonClass(generateAdapter = true)
data class Style(
    val fontFamily: String = "Poppins",
    val size: Float = 20f,
    val bold: Boolean = true,
    val italic: Boolean = false,
    val textColor: String = "#FFFFFFFF",
    val gradientStart: String? = null,
    val gradientEnd: String? = null,
    val gradientAngle: Float = 0f,
    val outlineColor: String = "#FF000000",
    val outlineWidth: Float = 2.5f,
    val shadow: Boolean = true,
    val boxColor: String? = null,
    val boxBorderColor: String? = null,
    val boxBorderWidth: Float = 0f,
    val underline: Boolean = false,
    val glow: Boolean = false,
    val glowColor: String? = null,
    val glowIntensity: Float = 0.65f,
    val rotationDeg: Float = 0f,
    val rotationLocked: Boolean = false,
    val animation: CaptionAnimation? = null,
    val animationDurationMs: Long = 380L,
    val animationDirection: CaptionAnimationDirection = CaptionAnimationDirection.DEFAULT,
    val animationSpeed: Float = 1f,
    val easingCurve: EasingCurve = EasingCurve(),
    val wordSpacing: Float = 0f,
    val lineSpacing: Float = 0f
) {
    val hasGradient: Boolean
        get() = !gradientStart.isNullOrBlank() && !gradientEnd.isNullOrBlank()
}

@JsonClass(generateAdapter = true)
data class Word(
    val id: String = UUID.randomUUID().toString(),
    val text: String,
    val displayText: String? = null,
    val start: Long,
    val end: Long,
    val style: Style? = null
) {
    val visibleText: String
        get() = displayText?.takeIf { it.isNotBlank() } ?: text
}

@JsonClass(generateAdapter = true)
data class Segment(
    val id: String = UUID.randomUUID().toString(),
    val start: Long,
    val end: Long,
    val words: List<Word>,
    val animation: CaptionAnimation = CaptionAnimation.NONE,
    val animationDurationMs: Long = 320L,
    val animationDirection: CaptionAnimationDirection = CaptionAnimationDirection.DEFAULT,
    val animationSpeed: Float = 1f,
    val easingCurve: EasingCurve = EasingCurve(),
    val keyframes: List<CaptionKeyframe> = emptyList(),
    val boxOffsetX: Float? = null,
    val boxOffsetY: Float? = null,
    val boxWidthFraction: Float? = null,
    val boxHeightScale: Float? = null,
    val animationCompleteFraction: Float? = null
)

@JsonClass(generateAdapter = true)
data class HighlightPreset(
    val id: String = UUID.randomUUID().toString(),
    val name: String,
    val style: Style,
    val createdAt: Long = System.currentTimeMillis()
)

@JsonClass(generateAdapter = true)
data class BackupFont(
    val familyName: String,
    val isBundled: Boolean = false,
    val ext: String = "ttf",
    val base64Data: String? = null
)

@JsonClass(generateAdapter = true)
data class CapEditBackup(
    val version: Int = 1,
    val createdAt: Long = System.currentTimeMillis(),
    val colors: List<String> = emptyList(),
    val fonts: List<BackupFont> = emptyList(),
    val presets: List<HighlightPreset> = emptyList()
)

fun effectiveBoxOffsetX(segment: Segment?, project: Project): Float =
    (segment?.boxOffsetX ?: project.boxOffsetX).coerceIn(-0.44f, 0.44f)

fun effectiveBoxOffsetY(segment: Segment?, project: Project): Float =
    (segment?.boxOffsetY ?: project.boxOffsetY).coerceIn(-0.46f, 0.46f)

fun effectiveBoxWidthFraction(segment: Segment?): Float =
    (segment?.boxWidthFraction ?: 0.88f).coerceIn(0.28f, 1.0f)

fun effectiveBoxHeightScale(segment: Segment?): Float =
    (segment?.boxHeightScale ?: 1.0f).coerceIn(0.6f, 2.4f)

fun effectiveAnimCompleteFraction(segment: Segment): Float =
    (segment.animationCompleteFraction ?: 1.0f).coerceIn(0.05f, 1.0f)

fun effectiveAnimCompleteMs(segment: Segment): Long {
    val span = (segment.end - segment.start).coerceAtLeast(1L)
    val frac = effectiveAnimCompleteFraction(segment)
    return segment.start + (span * frac).toLong().coerceAtLeast(1L)
}

fun isSegmentAnimSettled(segment: Segment, timeMs: Long): Boolean {
    if (segment.animationCompleteFraction == null) return false
    return timeMs >= effectiveAnimCompleteMs(segment)
}

data class WordAnimTiming(
    val wordStartMs: Long,
    val wordDurationMs: Float,
    val isSettled: Boolean,
    val completeAtMs: Long,
    val animWindowMs: Float
)

/**
 * Resolves start time & duration for a single word inside a segment.
 * When [Segment.animationCompleteFraction] is set, all word animations are scaled
 * to finish exactly at [completeAtMs], after which words stay completely static.
 */
fun resolveWordAnimTiming(
    segment: Segment,
    wordIndex: Int,
    word: Word,
    defaultWordDurationMs: Float,
    hasDistinctWordTimes: Boolean,
    autoStaggerMs: Long,
    playbackMs: Long
): WordAnimTiming {
    val segStart = segment.start
    val segEnd = segment.end.coerceAtLeast(segStart + 1L)
    val customFrac = segment.animationCompleteFraction
    if (customFrac == null) {
        val rawStart = if (hasDistinctWordTimes) {
            word.start.coerceIn(segStart, segEnd)
        } else {
            segStart + wordIndex * autoStaggerMs
        }
        return WordAnimTiming(
            wordStartMs = rawStart,
            wordDurationMs = defaultWordDurationMs.coerceAtLeast(1f),
            isSettled = false,
            completeAtMs = segEnd,
            animWindowMs = (segEnd - segStart).coerceAtLeast(1L).toFloat()
        )
    }

    val clampedFrac = customFrac.coerceIn(0.05f, 1.0f)
    val segSpan = (segEnd - segStart).coerceAtLeast(1L)
    val completeAtMs = segStart + (segSpan * clampedFrac).toLong().coerceAtLeast(1L)
    val windowMs = (completeAtMs - segStart).coerceAtLeast(1L).toFloat()
    val settled = playbackMs >= completeAtMs

    val wordCount = segment.words.size.coerceAtLeast(1)
    if (wordCount == 1) {
        return WordAnimTiming(
            wordStartMs = segStart,
            wordDurationMs = windowMs,
            isSettled = settled,
            completeAtMs = completeAtMs,
            animWindowMs = windowMs
        )
    }

    val origMaxStartOffset = (segment.words.last().start - segStart).coerceAtLeast(1L).toFloat()
    val rel = if (hasDistinctWordTimes) {
        ((word.start - segStart).coerceAtLeast(0L).toFloat() / origMaxStartOffset).coerceIn(0f, 1f)
    } else {
        (wordIndex.toFloat() / (wordCount - 1).toFloat()).coerceIn(0f, 1f)
    }
    val maxStartFrac = 0.62f
    val wStart = segStart + (rel * windowMs * maxStartFrac).toLong()
    val wDur = (completeAtMs - wStart).coerceAtLeast(1L).toFloat()

    return WordAnimTiming(
        wordStartMs = wStart,
        wordDurationMs = wDur,
        isSettled = settled,
        completeAtMs = completeAtMs,
        animWindowMs = windowMs
    )
}

fun collectUsedColors(
    projects: List<Project>,
    swatches: List<CustomSwatch>,
    presets: List<HighlightPreset> = emptyList()
): List<String> {
    val ordered = LinkedHashSet<String>()
    fun addColor(hex: String?) {
        val clean = hex?.trim()?.uppercase(Locale.US) ?: return
        if (clean.matches(Regex("^#([0-9A-F]{6}|[0-9A-F]{8})$"))) {
            ordered.add(clean)
        }
    }
    fun addFromStyle(st: Style) {
        addColor(st.textColor)
        addColor(st.gradientStart)
        addColor(st.gradientEnd)
        addColor(st.outlineColor)
        addColor(st.boxColor)
        addColor(st.boxBorderColor)
        addColor(st.glowColor)
    }
    swatches.forEach { addColor(it.colorHex) }
    presets.forEach { addFromStyle(it.style) }
    projects.forEach { proj ->
        addFromStyle(proj.globalStyle)
        proj.segments.forEach { seg ->
            seg.words.forEach { w -> w.style?.let(::addFromStyle) }
        }
    }
    return ordered.toList()
}

data class Project(
    val id: String = UUID.randomUUID().toString(),
    val title: String,
    val videoPath: String,
    val durationMs: Long,
    val language: CaptionLanguage,
    val globalStyle: Style = Style(),
    val positionPreset: CaptionPosition = CaptionPosition.BOTTOM,
    val boxOffsetX: Float = 0f,
    val boxOffsetY: Float = 0.28f,
    val segments: List<Segment> = emptyList(),
    val createdAt: Long = System.currentTimeMillis(),
    val updatedAt: Long = System.currentTimeMillis()
) {
    val wordCount: Int
        get() = segments.sumOf { it.words.size }
}

data class CustomFont(
    val id: String,
    val familyName: String,
    val filePath: String?,
    val isBundled: Boolean
)

data class CustomSwatch(
    val id: String,
    val colorHex: String,
    val createdAt: Long
)

data class EditorSnapshot(
    val segments: List<Segment>,
    val globalStyle: Style,
    val boxOffsetX: Float,
    val boxOffsetY: Float,
    val positionPreset: CaptionPosition
)

fun parseHexColor(hex: String?, fallback: Color = Color.White): Color {
    if (hex.isNullOrBlank()) return fallback
    return try {
        val clean = hex.trim().removePrefix("#")
        val parsed = when (clean.length) {
            6 -> 0xFF000000L or clean.toLong(16)
            8 -> clean.toLong(16)
            else -> return fallback
        }
        Color(parsed.toInt())
    } catch (_: NumberFormatException) {
        fallback
    }
}

fun parseHexColorInt(hex: String?, fallback: Int = android.graphics.Color.WHITE): Int {
    if (hex.isNullOrBlank()) return fallback
    return try {
        val clean = hex.trim().removePrefix("#")
        when (clean.length) {
            6 -> (0xFF000000L or clean.toLong(16)).toInt()
            8 -> clean.toLong(16).toInt()
            else -> fallback
        }
    } catch (_: NumberFormatException) {
        fallback
    }
}

fun Color.toHexString(includeAlpha: Boolean = true): String {
    val a = (alpha * 255f).toInt().coerceIn(0, 255)
    val r = (red * 255f).toInt().coerceIn(0, 255)
    val g = (green * 255f).toInt().coerceIn(0, 255)
    val b = (blue * 255f).toInt().coerceIn(0, 255)
    return if (includeAlpha) {
        String.format(Locale.US, "#%02X%02X%02X%02X", a, r, g, b)
    } else {
        String.format(Locale.US, "#%02X%02X%02X", r, g, b)
    }
}

fun formatTimestampMmSs(ms: Long): String {
    val safeMs = if (ms < 0L) 0L else ms
    val totalSeconds = safeMs / 1000L
    val minutes = totalSeconds / 60L
    val seconds = totalSeconds % 60L
    return String.format(Locale.US, "%02d:%02d", minutes, seconds)
}

fun formatTimestampDetailed(ms: Long): String {
    val clamped = if (ms < 0L) 0L else ms
    val minutes = clamped / 60_000L
    val seconds = (clamped % 60_000L) / 1000L
    val tenths = (clamped % 1000L) / 100L
    return String.format(Locale.US, "%02d:%02d.%d", minutes, seconds, tenths)
}

fun formatSrtTimestamp(ms: Long): String {
    val clamped = if (ms < 0L) 0L else ms
    val hours = clamped / 3_600_000L
    val minutes = (clamped % 3_600_000L) / 60_000L
    val seconds = (clamped % 60_000L) / 1000L
    val millis = clamped % 1000L
    return String.format(Locale.US, "%02d:%02d:%02d,%03d", hours, minutes, seconds, millis)
}

fun normalizeRotationDeg(deg: Float): Float {
    if (!deg.isFinite()) return 0f
    var r = deg % 360f
    if (r > 180f) r -= 360f
    if (r < -180f) r += 360f
    return r
}

fun snapRotationAngle(deg: Float, thresholdDeg: Float = 4f): Pair<Float, Boolean> {
    val normalized = normalizeRotationDeg(deg)
    val targets = floatArrayOf(-180f, -135f, -90f, -45f, 0f, 45f, 90f, 135f, 180f)
    for (t in targets) {
        if (kotlin.math.abs(normalized - t) <= thresholdDeg) {
            return (if (t == -180f) 180f else t) to true
        }
    }
    return normalized to false
}

fun sanitizeSegmentTimings(segments: List<Segment>, maxDurationMs: Long = Long.MAX_VALUE): List<Segment> {
    if (segments.isEmpty()) return emptyList()
    val ceiling = if (maxDurationMs > 0L && maxDurationMs != Long.MAX_VALUE) maxDurationMs else Long.MAX_VALUE
    var prevSegEnd = 0L
    return segments
        .filter { it.words.isNotEmpty() }
        .sortedBy { it.start.coerceAtLeast(0L) }
        .map { seg ->
            val rawSegStart = seg.start.coerceAtLeast(0L)
            val safeSegStart = rawSegStart.coerceAtLeast(prevSegEnd)
            val rawSegEnd = seg.end.coerceAtLeast(safeSegStart + 150L)
            val safeSegEnd = if (ceiling < Long.MAX_VALUE) {
                rawSegEnd.coerceAtMost(ceiling.coerceAtLeast(safeSegStart + 100L))
            } else rawSegEnd

            val count = seg.words.size
            val totalSpan = (safeSegEnd - safeSegStart).coerceAtLeast(count * 80L)
            var cursor = safeSegStart
            val sanitizedWords = seg.words.mapIndexed { idx, w ->
                val rawStart = w.start.coerceIn(safeSegStart, safeSegEnd)
                val rawEnd = w.end.coerceIn(rawStart, safeSegEnd)
                val valid = w.start >= 0L && w.end > w.start && rawStart >= cursor
                if (valid && count > 1 && idx < count - 1) {
                    val end = rawEnd.coerceAtLeast(rawStart + 60L)
                    cursor = end
                    w.copy(start = rawStart, end = end)
                } else {
                    val remainingWords = (count - idx).coerceAtLeast(1)
                    val remainingSpan = (safeSegEnd - cursor).coerceAtLeast(remainingWords * 60L)
                    val step = (remainingSpan / remainingWords).coerceAtLeast(60L)
                    val ws = cursor
                    val we = if (idx == count - 1) safeSegEnd.coerceAtLeast(ws + 60L) else ws + step
                    cursor = we
                    w.copy(start = ws, end = we)
                }
            }
            val finalStart = sanitizedWords.first().start
            val finalEnd = sanitizedWords.last().end.coerceAtLeast(finalStart + 100L)
            prevSegEnd = finalEnd
            seg.copy(start = finalStart, end = finalEnd, words = sanitizedWords)
        }
}

fun effectiveStyleFor(word: Word, globalStyle: Style): Style = word.style ?: globalStyle

fun mergeStyleIntoWord(word: Word, globalStyle: Style, transform: (Style) -> Style): Word {
    val isNewOverride = word.style == null
    val base = word.style ?: globalStyle.copy(
        rotationDeg = 0f,
        rotationLocked = false,
        animation = null
    )
    val updated = transform(base)
    // Never let global rotation be accidentally baked into per-word style
    return word.copy(
        style = if (isNewOverride && updated.animation == null) {
            updated.copy(rotationDeg = 0f, animation = null)
        } else {
            updated.copy(rotationDeg = 0f)
        }
    )
}

/**
 * Exact cubic Bezier easing solver matching CSS cubic-bezier(x1, y1, x2, y2).
 * Supports overshoot (y < 0 or y > 1) for anime bounce/snap motion graphs.
 */
fun cubicBezierEase(rawT: Float, curve: EasingCurve): Float {
    val x = rawT.coerceIn(0f, 1f)
    if (x <= 0f) return 0f
    if (x >= 1f) return 1f
    val x1 = curve.x1.coerceIn(0f, 1f)
    val x2 = curve.x2.coerceIn(0f, 1f)
    val y1 = curve.y1.coerceIn(-0.6f, 1.8f)
    val y2 = curve.y2.coerceIn(-0.6f, 1.8f)

    if (kotlin.math.abs(x1 - y1) < 0.001f && kotlin.math.abs(x2 - y2) < 0.001f) {
        return x
    }

    fun sampleX(u: Float): Float {
        val inv = 1f - u
        return 3f * inv * inv * u * x1 + 3f * inv * u * u * x2 + u * u * u
    }

    fun sampleDX(u: Float): Float {
        val inv = 1f - u
        return 3f * inv * inv * x1 + 6f * inv * u * (x2 - x1) + 3f * u * u * (1f - x2)
    }

    fun sampleY(u: Float): Float {
        val inv = 1f - u
        return 3f * inv * inv * u * y1 + 3f * inv * u * u * y2 + u * u * u
    }

    var u = x
    for (i in 0 until 6) {
        val err = sampleX(u) - x
        val d = sampleDX(u)
        if (kotlin.math.abs(err) < 1e-4f || kotlin.math.abs(d) < 1e-5f) break
        u = (u - err / d).coerceIn(0f, 1f)
    }

    // Bisection fallback for extreme S-curves
    var lo = 0f
    var hi = 1f
    if (kotlin.math.abs(sampleX(u) - x) > 1e-3f) {
        u = x
        repeat(10) {
            val sx = sampleX(u)
            if (sx < x) lo = u else hi = u
            u = 0.5f * (lo + hi)
        }
    }

    return sampleY(u).let { if (it.isFinite()) it else x }
}

fun evaluateKeyframes(
    segment: Segment,
    playbackMs: Long,
    fallbackCurve: EasingCurve
): KeyframeEval {
    val kfs = segment.keyframes
    if (kfs.isEmpty()) return KeyframeEval()
    val sorted = if (kfs.size == 1) kfs else kfs.sortedBy { it.timeFraction }
    val span = (segment.end - segment.start).coerceAtLeast(1L).toFloat()
    val t = ((playbackMs - segment.start) / span).coerceIn(0f, 1f)

    val first = sorted.first()
    if (t <= first.timeFraction || sorted.size == 1) {
        return KeyframeEval(
            offsetX = first.offsetX,
            offsetY = first.offsetY,
            scale = first.scale.coerceIn(0.25f, 3.5f),
            rotationDeg = first.rotationDeg,
            alpha = first.alpha.coerceIn(0f, 1f)
        )
    }
    val last = sorted.last()
    if (t >= last.timeFraction) {
        return KeyframeEval(
            offsetX = last.offsetX,
            offsetY = last.offsetY,
            scale = last.scale.coerceIn(0.25f, 3.5f),
            rotationDeg = last.rotationDeg,
            alpha = last.alpha.coerceIn(0f, 1f)
        )
    }

    var idx = 0
    while (idx < sorted.lastIndex - 1 && t > sorted[idx + 1].timeFraction) {
        idx++
    }
    val a = sorted[idx]
    val b = sorted[idx + 1]
    val localSpan = (b.timeFraction - a.timeFraction).coerceAtLeast(0.0001f)
    val localT = ((t - a.timeFraction) / localSpan).coerceIn(0f, 1f)
    val curve = if (b.easing.presetName != "Smooth Out" || b.easing != EasingCurve()) b.easing else fallbackCurve
    val eased = cubicBezierEase(localT, curve)

    return KeyframeEval(
        offsetX = a.offsetX + (b.offsetX - a.offsetX) * eased,
        offsetY = a.offsetY + (b.offsetY - a.offsetY) * eased,
        scale = (a.scale + (b.scale - a.scale) * eased).coerceIn(0.25f, 3.5f),
        rotationDeg = a.rotationDeg + (b.rotationDeg - a.rotationDeg) * eased,
        alpha = (a.alpha + (b.alpha - a.alpha) * eased).coerceIn(0f, 1f)
    )
}

