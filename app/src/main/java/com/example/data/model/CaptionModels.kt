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
    SPARKLE_FADE("Dream Fade", "Ethereal lofi fade")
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
    BURNED_MP4("Video with captions", "1080×1920 • 30fps MP4 with audio", "mp4"),
    TRANSPARENT_PNG_ZIP("Transparent overlay", "1080×1920 RGBA PNG sequence (.zip)", "zip"),
    SRT("SRT subtitles", "Standard plain-text subtitle file", "srt"),
    ASS("ASS styled subtitles", "Per-word color, font & animation tags", "ass")
}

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
    val animationSpeed: Float = 1f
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
    val animationSpeed: Float = 1f
)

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
