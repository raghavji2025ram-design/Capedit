package com.example.media

import com.example.data.model.CaptionAnimation
import com.example.data.model.Segment
import com.example.data.model.Style
import com.example.data.model.Word
import com.example.data.model.sanitizeSegmentTimings
import java.util.Locale
import java.util.UUID
import kotlin.math.abs

data class AssImportResult(
    val segments: List<Segment>,
    val repairedCount: Int,
    val totalWords: Int,
    val stylesImported: Int,
    val detectedGlobalStyle: Style? = null
)

/**
 * Offline Advanced SubStation Alpha (.ass / .ssa) subtitle parser.
 * Supports:
 * - [Script Info] PlayResX / PlayResY scaling
 * - [V4+ Styles] dynamic Format: columns (font, size, colors, bold, italic, underline, outline, shadow, border box, angle)
 * - [Events] Dialogue: lines with dynamic Format: columns (skips Comment: lines)
 * - Inline override tags: \fn, \fs, \b, \i, \u, \c / \1c, \3c, \4c, \bord, \blur, \frz, \pos, \move, \fad, \fscx
 * - Karaoke tags: \k, \kf, \ko, \K (centiseconds) for accurate per-word timing
 * - Skips vector drawing commands (\p1 ... \p0)
 */
object AssParser {

    private val ASS_TAG_BLOCK_REGEX = Regex("""\{([^}]*)\}""")
    private val WHITESPACE_REGEX = Regex("""\s+""")
    private val POS_REGEX = Regex("""\\pos\(\s*([-0-9.]+)\s*,\s*([-0-9.]+)\s*\)""")
    private val MOVE_REGEX = Regex("""\\move\(\s*([-0-9.]+)\s*,\s*([-0-9.]+)\s*,\s*([-0-9.]+)\s*,\s*([-0-9.]+)""")
    private val KARAOKE_REGEX = Regex("""\\[kK][fo]?\s*(\d+)""")
    private val HEX_COLOR_REGEX = Regex("""&H([0-9A-Fa-f]{1,8})&?""")

    private data class ParsedAssStyle(
        val name: String,
        val style: Style
    )

    private data class StyledRun(
        val text: String,
        val style: Style?,
        val karaokeMs: Long?
    )

    fun isAssFormat(rawContent: String, fileName: String? = null): Boolean {
        val ext = fileName?.substringAfterLast('.', "")?.lowercase(Locale.US)
        if (ext == "ass" || ext == "ssa") return true
        val head = rawContent.removePrefix("\uFEFF").take(4096)
        return head.contains("[Script Info]", ignoreCase = true) ||
            head.contains("[V4+ Styles]", ignoreCase = true) ||
            head.contains("[V4 Styles]", ignoreCase = true) ||
            head.lines().any { it.trimStart().startsWith("Dialogue:", ignoreCase = true) }
    }

    fun parse(
        rawContent: String,
        maxDurationMs: Long = Long.MAX_VALUE,
        baseStyle: Style = Style(),
        defaultAnimation: CaptionAnimation = CaptionAnimation.SMOOTH_RISE
    ): AssImportResult {
        val cleaned = rawContent
            .removePrefix("\uFEFF")
            .replace("\r\n", "\n")
            .replace("\r", "\n")

        if (cleaned.isBlank()) {
            return AssImportResult(emptyList(), 0, 0, 0, null)
        }

        var playResX = 1080f
        var playResY = 1920f
        val stylesMap = linkedMapOf<String, Style>()
        var styleFormat = emptyList<String>()
        var eventFormat = emptyList<String>()
        var currentSection = ""

        data class RawDialogue(
            val startMs: Long,
            val endMs: Long,
            val styleName: String,
            val text: String
        )

        val rawDialogues = mutableListOf<RawDialogue>()
        var repairedCount = 0

        for (rawLine in cleaned.lines()) {
            val line = rawLine.trim()
            if (line.isEmpty() || line.startsWith(";")) continue

            if (line.startsWith("[") && line.endsWith("]")) {
                currentSection = line.substring(1, line.length - 1).trim().lowercase(Locale.US)
                continue
            }

            when (currentSection) {
                "script info" -> {
                    when {
                        line.startsWith("PlayResX:", ignoreCase = true) -> {
                            line.substringAfter(":").trim().toFloatOrNull()?.takeIf { it > 0f }?.let {
                                playResX = it
                            }
                        }
                        line.startsWith("PlayResY:", ignoreCase = true) -> {
                            line.substringAfter(":").trim().toFloatOrNull()?.takeIf { it > 0f }?.let {
                                playResY = it
                            }
                        }
                    }
                }

                "v4+ styles", "v4 styles" -> {
                    when {
                        line.startsWith("Format:", ignoreCase = true) -> {
                            styleFormat = line.substringAfter(":")
                                .split(",")
                                .map { it.trim().lowercase(Locale.US) }
                        }
                        line.startsWith("Style:", ignoreCase = true) -> {
                            val parsed = parseStyleLine(
                                valuesRaw = line.substringAfter(":").trim(),
                                formatCols = styleFormat,
                                playResY = playResY,
                                fallback = baseStyle
                            )
                            if (parsed != null) {
                                stylesMap[parsed.name.lowercase(Locale.US)] = parsed.style
                            }
                        }
                    }
                }

                "events" -> {
                    when {
                        line.startsWith("Format:", ignoreCase = true) -> {
                            eventFormat = line.substringAfter(":")
                                .split(",")
                                .map { it.trim().lowercase(Locale.US) }
                        }
                        line.startsWith("Dialogue:", ignoreCase = true) -> {
                            val payload = line.substringAfter(":").trimStart()
                            val cols = eventFormat.ifEmpty {
                                listOf("layer", "start", "end", "style", "name", "marginl", "marginr", "marginv", "effect", "text")
                            }
                            val textIdx = cols.indexOf("text").takeIf { it >= 0 } ?: (cols.size - 1)
                            val fields = splitAssCsv(payload, cols.size)
                            val startIdx = cols.indexOf("start").takeIf { it >= 0 } ?: 1
                            val endIdx = cols.indexOf("end").takeIf { it >= 0 } ?: 2
                            val styleIdx = cols.indexOf("style").takeIf { it >= 0 } ?: 3

                            val startStr = fields.getOrNull(startIdx).orEmpty()
                            val endStr = fields.getOrNull(endIdx).orEmpty()
                            val styleName = fields.getOrNull(styleIdx)?.trim().orEmpty()
                            val text = fields.getOrNull(textIdx).orEmpty()

                            val startMs = parseAssTimeToMs(startStr)
                            val endMs = parseAssTimeToMs(endStr)
                            if (startMs == null || endMs == null) {
                                repairedCount++
                                continue
                            }
                            rawDialogues.add(
                                RawDialogue(
                                    startMs = startMs.coerceAtLeast(0L),
                                    endMs = endMs.coerceAtLeast(0L),
                                    styleName = styleName,
                                    text = text
                                )
                            )
                        }
                    }
                }
            }
        }

        val defaultStyle = stylesMap["default"] ?: stylesMap.values.firstOrNull()
        val fontSizeScale = if (playResY > 0f) (1920f / playResY) else 1f
        val sortedDialogues = rawDialogues.sortedBy { it.startMs }
        val rawSegments = mutableListOf<Segment>()
        var detectedGlobalRotation: Float? = null

        for (dlg in sortedDialogues) {
            val lineBaseStyle = stylesMap[dlg.styleName.lowercase(Locale.US)] ?: defaultStyle ?: baseStyle

            // Detect line-level position, animation, and rotation from override tags
            var boxOffsetX: Float? = null
            var boxOffsetY: Float? = null
            var segAnim = defaultAnimation
            var lineRotDeg: Float? = null

            val allTagContent = ASS_TAG_BLOCK_REGEX.findAll(dlg.text).joinToString("") { it.groupValues[1] }

            // Skip vector drawing lines (e.g. {\p1}m 0 0 l 100 0 ...)
            if (Regex("""\\p[1-9]\d*""").containsMatchIn(allTagContent)) {
                continue
            }

            POS_REGEX.find(allTagContent)?.let { m ->
                val px = m.groupValues[1].toFloatOrNull()
                val py = m.groupValues[2].toFloatOrNull()
                if (px != null && py != null && playResX > 0f && playResY > 0f) {
                    boxOffsetX = (px / playResX - 0.5f).coerceIn(-0.44f, 0.44f)
                    boxOffsetY = (py / playResY - 0.5f).coerceIn(-0.46f, 0.46f)
                }
            } ?: MOVE_REGEX.find(allTagContent)?.let { m ->
                val x1 = m.groupValues[1].toFloatOrNull()
                val y1 = m.groupValues[2].toFloatOrNull()
                val x2 = m.groupValues[3].toFloatOrNull()
                val y2 = m.groupValues[4].toFloatOrNull()
                if (x1 != null && y1 != null && x2 != null && y2 != null && playResX > 0f && playResY > 0f) {
                    boxOffsetX = (x2 / playResX - 0.5f).coerceIn(-0.44f, 0.44f)
                    boxOffsetY = (y2 / playResY - 0.5f).coerceIn(-0.46f, 0.46f)
                    val dx = x2 - x1
                    val dy = y2 - y1
                    segAnim = when {
                        abs(dx) > abs(dy) && dx < -10f -> CaptionAnimation.SLIDE_LEFT
                        abs(dy) >= abs(dx) && dy < -10f -> CaptionAnimation.SMOOTH_RISE
                        else -> CaptionAnimation.SLIDE_UP
                    }
                }
            }

            if (segAnim == defaultAnimation) {
                segAnim = when {
                    allTagContent.contains("\\blur8") -> CaptionAnimation.BLUR_REVEAL
                    allTagContent.contains("\\fscx60") || allTagContent.contains("\\fscx50") -> CaptionAnimation.POP_IN
                    allTagContent.contains("\\fscx86") || allTagContent.contains("\\fscx85") -> CaptionAnimation.SOFT_ZOOM
                    allTagContent.contains("\\fscx92") -> CaptionAnimation.CINEMATIC_ZOOM
                    allTagContent.contains("\\fad(") -> CaptionAnimation.FADE
                    else -> defaultAnimation
                }
            }

            Regex("""\\frz\s*([-0-9.]+)""").find(allTagContent)?.groupValues?.get(1)?.toFloatOrNull()?.let { assRot ->
                // ASS \frz is counter-clockwise positive; CapEdit rotationDeg is clockwise positive
                val rot = -assRot
                if (abs(rot) > 0.1f) {
                    lineRotDeg = rot
                    if (detectedGlobalRotation == null) detectedGlobalRotation = rot
                }
            }

            // Parse inline tags into styled word runs
            val runs = parseInlineRuns(
                text = dlg.text,
                lineBaseStyle = lineBaseStyle,
                globalBaseStyle = baseStyle,
                fontSizeScale = fontSizeScale
            )
            if (runs.isEmpty()) continue

            var startMs = dlg.startMs
            var endMs = dlg.endMs
            if (endMs <= startMs) {
                repairedCount++
                endMs = startMs + (runs.size * 380L).coerceIn(800L, 4000L)
            }
            if (maxDurationMs in 1 until Long.MAX_VALUE && startMs >= maxDurationMs) {
                repairedCount++
                continue
            }
            if (maxDurationMs in 1 until Long.MAX_VALUE && endMs > maxDurationMs) {
                endMs = maxDurationMs.coerceAtLeast(startMs + 100L)
            }

            val totalKaraokeMs = runs.sumOf { it.karaokeMs ?: 0L }
            val hasFullKaraoke = totalKaraokeMs > 0L && runs.any { (it.karaokeMs ?: 0L) > 0L }
            val totalWeight = runs.sumOf { it.text.length.coerceAtLeast(1) }.toFloat().coerceAtLeast(1f)
            val spanMs = (endMs - startMs).coerceAtLeast(runs.size * 60L)
            var cursorMs = startMs

            val words = runs.mapIndexed { idx, run ->
                val dur = if (hasFullKaraoke && run.karaokeMs != null && run.karaokeMs > 0L) {
                    val scaled = ((run.karaokeMs.toFloat() / totalKaraokeMs.toFloat()) * spanMs).toLong()
                    scaled.coerceAtLeast(60L)
                } else {
                    val weight = run.text.length.coerceAtLeast(1) / totalWeight
                    (spanMs * weight).toLong().coerceAtLeast(60L)
                }
                val ws = cursorMs
                val we = if (idx == runs.lastIndex) {
                    endMs.coerceAtLeast(ws + 60L)
                } else {
                    (ws + dur).coerceAtMost(endMs.coerceAtLeast(ws + 60L))
                }
                cursorMs = we
                Word(
                    id = UUID.randomUUID().toString(),
                    text = run.text,
                    start = ws,
                    end = we,
                    style = run.style?.copy(rotationDeg = 0f)
                )
            }

            rawSegments.add(
                Segment(
                    id = UUID.randomUUID().toString(),
                    start = words.first().start,
                    end = words.last().end,
                    words = words,
                    animation = segAnim,
                    animationDurationMs = (lineBaseStyle.animationDurationMs).coerceIn(1L, 10_000L),
                    animationDirection = lineBaseStyle.animationDirection,
                    animationSpeed = lineBaseStyle.animationSpeed.coerceIn(0.25f, 4.0f),
                    boxOffsetX = boxOffsetX,
                    boxOffsetY = boxOffsetY
                )
            )
        }

        // Count overlapping segments before sanitization adjusts them
        var prevEnd = 0L
        for (seg in rawSegments.sortedBy { it.start }) {
            if (seg.start < prevEnd) repairedCount++
            prevEnd = maxOf(prevEnd, seg.end)
        }

        val sanitized = sanitizeSegmentTimings(rawSegments, maxDurationMs)
        val mergedGlobal = defaultStyle?.let { ds ->
            val rot = detectedGlobalRotation ?: ds.rotationDeg
            ds.copy(
                rotationDeg = rot,
                animation = ds.animation ?: defaultAnimation
            )
        } ?: detectedGlobalRotation?.let { rot ->
            baseStyle.copy(rotationDeg = rot)
        }

        return AssImportResult(
            segments = sanitized,
            repairedCount = repairedCount,
            totalWords = sanitized.sumOf { it.words.size },
            stylesImported = stylesMap.size,
            detectedGlobalStyle = mergedGlobal
        )
    }

    private fun parseStyleLine(
        valuesRaw: String,
        formatCols: List<String>,
        playResY: Float,
        fallback: Style
    ): ParsedAssStyle? {
        val cols = formatCols.ifEmpty {
            listOf(
                "name", "fontname", "fontsize", "primarycolour", "secondarycolour",
                "outlinecolour", "backcolour", "bold", "italic", "underline", "strikeout",
                "scalex", "scaley", "spacing", "angle", "borderstyle", "outline", "shadow",
                "alignment", "marginl", "marginr", "marginv", "encoding"
            )
        }
        val fields = splitAssCsv(valuesRaw, cols.size)
        fun col(name: String): String? {
            val idx = cols.indexOf(name)
            return if (idx in fields.indices) fields[idx].trim() else null
        }

        val name = col("name")?.takeIf { it.isNotBlank() } ?: return null
        val fontName = col("fontname")?.takeIf { it.isNotBlank() } ?: fallback.fontFamily
        val fontSizeScale = if (playResY > 0f) (1920f / playResY) else 1f
        val rawFs = col("fontsize")?.toFloatOrNull()
        val mappedSize = if (rawFs != null && rawFs > 0f) {
            ((rawFs / fontSizeScale) / 2.8f).coerceIn(12f, 44f)
        } else fallback.size

        val primaryColor = col("primarycolour")?.let { parseAssColorToHex(it) } ?: fallback.textColor
        val outlineColor = col("outlinecolour")?.let { parseAssColorToHex(it) } ?: fallback.outlineColor
        val backColor = col("backcolour")?.let { parseAssColorToHex(it) }
        val bold = col("bold")?.let { it == "-1" || it == "1" } ?: fallback.bold
        val italic = col("italic")?.let { it == "-1" || it == "1" } ?: fallback.italic
        val underline = col("underline")?.let { it == "-1" || it == "1" } ?: fallback.underline
        val borderStyle = col("borderstyle")?.toIntOrNull() ?: 1
        val outlineWidth = col("outline")?.toFloatOrNull()?.coerceIn(0f, 7f) ?: fallback.outlineWidth
        val shadowVal = col("shadow")?.toFloatOrNull() ?: if (fallback.shadow) 1f else 0f
        val assAngle = col("angle")?.toFloatOrNull() ?: 0f

        val boxColor = if (borderStyle == 3 && !backColor.isNullOrBlank()) backColor else null

        val style = fallback.copy(
            fontFamily = fontName,
            size = mappedSize,
            bold = bold,
            italic = italic,
            underline = underline,
            textColor = primaryColor,
            outlineColor = outlineColor,
            outlineWidth = outlineWidth,
            shadow = shadowVal > 0.05f,
            boxColor = boxColor,
            rotationDeg = if (abs(assAngle) > 0.1f) -assAngle else fallback.rotationDeg
        )
        return ParsedAssStyle(name = name, style = style)
    }

    private fun parseInlineRuns(
        text: String,
        lineBaseStyle: Style,
        globalBaseStyle: Style,
        fontSizeScale: Float
    ): List<StyledRun> {
        val runs = mutableListOf<StyledRun>()
        var currentStyle = lineBaseStyle
        var hasCustomOverride = lineBaseStyle.differSignificantlyFrom(globalBaseStyle)
        var pendingKaraokeMs: Long? = null
        var cursor = 0

        fun emitText(rawChunk: String) {
            val normalized = rawChunk
                .replace("\\N", " ")
                .replace("\\n", " ")
                .replace("\\h", " ")
                .replace(WHITESPACE_REGEX, " ")
                .trim()
            if (normalized.isEmpty()) return
            val tokens = normalized.split(" ").filter { it.isNotBlank() }
            tokens.forEachIndexed { idx, token ->
                val kMs = if (idx == 0) pendingKaraokeMs else null
                if (idx == 0) pendingKaraokeMs = null
                runs.add(
                    StyledRun(
                        text = token,
                        style = if (hasCustomOverride) currentStyle else null,
                        karaokeMs = kMs
                    )
                )
            }
        }

        for (match in ASS_TAG_BLOCK_REGEX.findAll(text)) {
            if (match.range.first > cursor) {
                emitText(text.substring(cursor, match.range.first))
            }
            val tags = match.groupValues[1]
            // Handle reset tag \r
            if (Regex("""\\r(?:$|[^a-zA-Z])""").containsMatchIn(tags)) {
                currentStyle = lineBaseStyle
                hasCustomOverride = lineBaseStyle.differSignificantlyFrom(globalBaseStyle)
            }
            // Extract karaoke timing if present
            KARAOKE_REGEX.find(tags)?.groupValues?.get(1)?.toLongOrNull()?.let { cs ->
                pendingKaraokeMs = (pendingKaraokeMs ?: 0L) + (cs * 10L)
            }
            // Apply font/size/format/color/glow overrides
            Regex("""\\fn([^\\]+)""").find(tags)?.groupValues?.get(1)?.trim()?.takeIf { it.isNotBlank() }?.let { fn ->
                currentStyle = currentStyle.copy(fontFamily = fn)
                hasCustomOverride = true
            }
            Regex("""\\fs([0-9.]+)""").find(tags)?.groupValues?.get(1)?.toFloatOrNull()?.takeIf { it > 0f }?.let { fs ->
                val mapped = ((fs / fontSizeScale) / 2.8f).coerceIn(12f, 44f)
                currentStyle = currentStyle.copy(size = mapped)
                hasCustomOverride = true
            }
            Regex("""\\b([01])""").find(tags)?.groupValues?.get(1)?.let { b ->
                currentStyle = currentStyle.copy(bold = b == "1")
                hasCustomOverride = true
            }
            Regex("""\\i([01])""").find(tags)?.groupValues?.get(1)?.let { i ->
                currentStyle = currentStyle.copy(italic = i == "1")
                hasCustomOverride = true
            }
            Regex("""\\u([01])""").find(tags)?.groupValues?.get(1)?.let { u ->
                currentStyle = currentStyle.copy(underline = u == "1")
                hasCustomOverride = true
            }
            Regex("""\\(?:1c|c)(&H[0-9A-Fa-f]+&?)""").find(tags)?.groupValues?.get(1)?.let { rawCol ->
                parseAssColorToHex(rawCol)?.let { hex ->
                    currentStyle = currentStyle.copy(textColor = hex, gradientStart = null, gradientEnd = null)
                    hasCustomOverride = true
                }
            }
            Regex("""\\3c(&H[0-9A-Fa-f]+&?)""").find(tags)?.groupValues?.get(1)?.let { rawCol ->
                parseAssColorToHex(rawCol)?.let { hex ->
                    currentStyle = currentStyle.copy(outlineColor = hex)
                    hasCustomOverride = true
                }
            }
            Regex("""\\4c(&H[0-9A-Fa-f]+&?)""").find(tags)?.groupValues?.get(1)?.let { rawCol ->
                parseAssColorToHex(rawCol)?.let { hex ->
                    if (!currentStyle.boxColor.isNullOrBlank()) {
                        currentStyle = currentStyle.copy(boxColor = hex)
                        hasCustomOverride = true
                    }
                }
            }
            Regex("""\\bord([0-9.]+)""").find(tags)?.groupValues?.get(1)?.toFloatOrNull()?.let { bw ->
                currentStyle = currentStyle.copy(outlineWidth = bw.coerceIn(0f, 7f))
                hasCustomOverride = true
            }
            Regex("""\\blur([0-9.]+)""").find(tags)?.groupValues?.get(1)?.toFloatOrNull()?.let { bl ->
                if (bl >= 1.5f) {
                    currentStyle = currentStyle.copy(
                        glow = true,
                        glowIntensity = (bl / 3.5f).coerceIn(0.25f, 1.8f),
                        glowColor = currentStyle.textColor
                    )
                    hasCustomOverride = true
                } else if (bl <= 0.1f && tags.contains("\\blur0")) {
                    currentStyle = currentStyle.copy(glow = false)
                }
            }
            cursor = match.range.last + 1
        }
        if (cursor < text.length) {
            emitText(text.substring(cursor))
        }
        return runs
    }

    private fun Style.differSignificantlyFrom(other: Style): Boolean {
        return !fontFamily.equals(other.fontFamily, ignoreCase = true) ||
            abs(size - other.size) > 0.5f ||
            bold != other.bold ||
            italic != other.italic ||
            underline != other.underline ||
            !textColor.equals(other.textColor, ignoreCase = true) ||
            !outlineColor.equals(other.outlineColor, ignoreCase = true) ||
            abs(outlineWidth - other.outlineWidth) > 0.2f ||
            boxColor != other.boxColor ||
            glow != other.glow
    }

    /**
     * Parses ASS timecode: H:MM:SS.cc (centiseconds) or H:MM:SS.mmm
     */
    fun parseAssTimeToMs(raw: String): Long? {
        val cleaned = raw.trim()
        if (cleaned.isEmpty()) return null
        val parts = cleaned.split(":")
        if (parts.size != 3) return SrtParser.parseTimecodeToMs(cleaned)
        return try {
            val h = parts[0].toLong().coerceAtLeast(0L)
            val m = parts[1].toLong().coerceAtLeast(0L)
            val secPart = parts[2].replace(",", ".")
            val dotIdx = secPart.indexOf('.')
            val s: Long
            val ms: Long
            if (dotIdx == -1) {
                s = secPart.toLong().coerceAtLeast(0L)
                ms = 0L
            } else {
                s = secPart.substring(0, dotIdx).ifEmpty { "0" }.toLong().coerceAtLeast(0L)
                val frac = secPart.substring(dotIdx + 1).filter { it.isDigit() }
                ms = when {
                    frac.isEmpty() -> 0L
                    frac.length == 1 -> frac.toLong() * 100L
                    frac.length == 2 -> frac.toLong() * 10L // ASS standard centiseconds
                    else -> frac.take(3).toLong()
                }.coerceIn(0L, 999L)
            }
            h * 3_600_000L + m * 60_000L + s * 1000L + ms
        } catch (_: NumberFormatException) {
            null
        }
    }

    /**
     * Converts ASS color `&HAABBGGRR&` or `&HBBGGRR&` to `#AARRGGBB`.
     * Note: ASS alpha is inverted (`00` = fully opaque, `FF` = fully transparent).
     */
    fun parseAssColorToHex(raw: String): String? {
        val match = HEX_COLOR_REGEX.find(raw.trim()) ?: return null
        val padded = match.groupValues[1].uppercase(Locale.US).padStart(8, '0')
        return try {
            val assAlpha = padded.substring(0, 2).toInt(16)
            val bb = padded.substring(2, 4)
            val gg = padded.substring(4, 6)
            val rr = padded.substring(6, 8)
            val argbAlpha = if (match.groupValues[1].length <= 6) 255 else (255 - assAlpha).coerceIn(0, 255)
            String.format(Locale.US, "#%02X%s%s%s", argbAlpha, rr, gg, bb)
        } catch (_: Exception) {
            null
        }
    }

    private fun splitAssCsv(line: String, maxFields: Int): List<String> {
        if (maxFields <= 1) return listOf(line)
        val out = ArrayList<String>(maxFields)
        var start = 0
        for (i in 0 until maxFields - 1) {
            val comma = line.indexOf(',', start)
            if (comma == -1) {
                out.add(line.substring(start))
                return out
            }
            out.add(line.substring(start, comma))
            start = comma + 1
        }
        out.add(line.substring(start))
        return out
    }
}
