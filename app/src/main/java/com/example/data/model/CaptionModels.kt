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

enum class CaptionAnimation(val displayName: String) {
    NONE("None"),
    POP_IN("Pop-in"),
    FADE("Fade"),
    SLIDE_UP("Slide-up"),
    TYPEWRITER("Typewriter"),
    WORD_BOUNCE("Bounce")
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
    val underline: Boolean = false,
    val glow: Boolean = false,
    val animation: CaptionAnimation? = null,
    val animationDurationMs: Long = 280L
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
    val animationDurationMs: Long = 320L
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
    val totalSeconds = (ms.coerceAtLeast(0L) / 1000L)
    val minutes = totalSeconds / 60L
    val seconds = totalSeconds % 60L
    return String.format(Locale.US, "%02d:%02d", minutes, seconds)
}

fun formatTimestampDetailed(ms: Long): String {
    val clamped = ms.coerceAtLeast(0L)
    val minutes = (clamped / 60000L)
    val seconds = (clamped % 60000L) / 1000L
    val tenths = (clamped % 1000L) / 100L
    return String.format(Locale.US, "%02d:%02d.%d", minutes, seconds, tenths)
}

fun effectiveStyleFor(word: Word, globalStyle: Style): Style = word.style ?: globalStyle

fun mergeStyleIntoWord(word: Word, globalStyle: Style, transform: (Style) -> Style): Word {
    val base = word.style ?: globalStyle.copy()
    return word.copy(style = transform(base))
}
