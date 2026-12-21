package com.example.media

import com.example.data.model.CaptionAnimation
import com.example.data.model.Segment
import com.example.data.model.Style
import com.example.data.model.Word
import com.example.data.model.sanitizeSegmentTimings
import java.util.UUID

data class SrtImportResult(
    val segments: List<Segment>,
    val repairedCount: Int,
    val totalWords: Int
)

/**
 * Tolerant, offline SRT subtitle parser supporting UTF-8 BOM, CRLF/LF,
 * comma/dot millisecond separators, short MM:SS timecodes, HTML style tags,
 * and automatic repair of overlapping/inverted/malformed timecodes.
 */
object SrtParser {

    private val TIMECODE_ARROW_REGEX = Regex(
        """^\s*([0-9:,.\s]+?)\s*-->\s*([0-9:,.\s]+?)(?:\s+.*)?$"""
    )
    private val HTML_TAG_REGEX = Regex("""<[^>]+>""")
    private val WHITESPACE_REGEX = Regex("""\s+""")

    fun parse(
        rawContent: String,
        maxDurationMs: Long = Long.MAX_VALUE,
        baseStyle: Style = Style(),
        defaultAnimation: CaptionAnimation = CaptionAnimation.SMOOTH_RISE
    ): SrtImportResult {
        val cleaned = rawContent
            .removePrefix("\uFEFF")
            .replace("\r\n", "\n")
            .replace("\r", "\n")
            .trim()

        if (cleaned.isEmpty()) {
            return SrtImportResult(emptyList(), repairedCount = 0, totalWords = 0)
        }

        val blocks = cleaned.split(Regex("""\n\s*\n+"""))
        val rawSegments = mutableListOf<Segment>()
        var repairedCount = 0
        var lastValidEnd = 0L

        for (block in blocks) {
            val lines = block.lines().map { it.trim() }.filter { it.isNotEmpty() }
            if (lines.isEmpty()) continue

            // Find the timecode line (usually line 1 after index, or line 0 if index is omitted)
            var timeLineIndex = -1
            var match: MatchResult? = null
            for (i in lines.indices) {
                val m = TIMECODE_ARROW_REGEX.find(lines[i])
                if (m != null) {
                    timeLineIndex = i
                    match = m
                    break
                }
            }
            if (match == null || timeLineIndex == -1) {
                repairedCount++
                continue
            }

            val parsedStart = parseTimecodeToMs(match.groupValues[1])
            val parsedEnd = parseTimecodeToMs(match.groupValues[2])

            val textLines = lines.drop(timeLineIndex + 1)
            if (textLines.isEmpty()) continue

            val rawJoined = textLines.joinToString(" ")
            val hasBold = rawJoined.contains("<b>", ignoreCase = true)
            val hasItalic = rawJoined.contains("<i>", ignoreCase = true)
            val hasUnderline = rawJoined.contains("<u>", ignoreCase = true)

            val strippedText = rawJoined
                .replace(Regex("""\{\\[^}]*\}"""), "") // strip accidental ASS tags
                .replace(HTML_TAG_REGEX, "")
                .replace("&amp;", "&")
                .replace("&lt;", "<")
                .replace("&gt;", ">")
                .replace("&quot;", "\"")
                .replace("&#39;", "'")
                .replace(WHITESPACE_REGEX, " ")
                .trim()

            if (strippedText.isEmpty()) continue

            val tokens = strippedText.split(" ").filter { it.isNotBlank() }
            if (tokens.isEmpty()) continue

            var startMs: Long
            var endMs: Long

            if (parsedStart == null || parsedEnd == null) {
                repairedCount++
                startMs = lastValidEnd
                endMs = startMs + (tokens.size * 380L).coerceIn(1000L, 4500L)
            } else {
                startMs = parsedStart.coerceAtLeast(0L)
                endMs = parsedEnd.coerceAtLeast(0L)
                if (endMs <= startMs) {
                    repairedCount++
                    endMs = startMs + (tokens.size * 380L).coerceIn(800L, 4000L)
                }
                if (startMs < lastValidEnd) {
                    repairedCount++
                    startMs = lastValidEnd
                    if (endMs <= startMs + 150L) {
                        endMs = startMs + (tokens.size * 300L).coerceIn(600L, 3500L)
                    }
                }
            }

            if (maxDurationMs in 1 until Long.MAX_VALUE && startMs >= maxDurationMs) {
                repairedCount++
                continue
            }
            if (maxDurationMs in 1 until Long.MAX_VALUE && endMs > maxDurationMs) {
                endMs = maxDurationMs.coerceAtLeast(startMs + 100L)
            }

            lastValidEnd = endMs

            val inlineStyle = if (hasBold || hasItalic || hasUnderline) {
                baseStyle.copy(
                    bold = baseStyle.bold || hasBold,
                    italic = baseStyle.italic || hasItalic,
                    underline = baseStyle.underline || hasUnderline
                )
            } else null

            // Distribute word timestamps proportionally by character length for natural sync
            val totalWeight = tokens.sumOf { it.length.coerceAtLeast(1) }.toFloat().coerceAtLeast(1f)
            val spanMs = (endMs - startMs).coerceAtLeast(tokens.size * 60L)
            var cursorMs = startMs
            val words = tokens.mapIndexed { idx, token ->
                val weight = token.length.coerceAtLeast(1) / totalWeight
                val duration = (spanMs * weight).toLong().coerceAtLeast(60L)
                val ws = cursorMs
                val we = if (idx == tokens.lastIndex) {
                    endMs.coerceAtLeast(ws + 60L)
                } else {
                    (ws + duration).coerceAtMost(endMs.coerceAtLeast(ws + 60L))
                }
                cursorMs = we
                Word(
                    id = UUID.randomUUID().toString(),
                    text = token,
                    start = ws,
                    end = we,
                    style = inlineStyle
                )
            }

            rawSegments.add(
                Segment(
                    id = UUID.randomUUID().toString(),
                    start = words.first().start,
                    end = words.last().end,
                    words = words,
                    animation = defaultAnimation,
                    animationDurationMs = baseStyle.animationDurationMs.coerceIn(1L, 10_000L),
                    animationDirection = baseStyle.animationDirection,
                    animationSpeed = baseStyle.animationSpeed.coerceIn(0.25f, 4.0f)
                )
            )
        }

        val sanitized = sanitizeSegmentTimings(rawSegments, maxDurationMs)
        return SrtImportResult(
            segments = sanitized,
            repairedCount = repairedCount,
            totalWords = sanitized.sumOf { it.words.size }
        )
    }

    /**
     * Parses SRT/VTT-like timecodes forgivingly:
     * - 00:01:23,456
     * - 00:01:23.456
     * - 0:1:23,45
     * - 01:23,456 (MM:SS,mmm)
     * - 01:23 (MM:SS)
     */
    fun parseTimecodeToMs(raw: String): Long? {
        val cleaned = raw.trim().replace(" ", "")
        if (cleaned.isEmpty()) return null

        val parts = cleaned.split(":")
        return try {
            when (parts.size) {
                3 -> {
                    val h = parts[0].toLong().coerceAtLeast(0L)
                    val m = parts[1].toLong().coerceAtLeast(0L)
                    val (s, ms) = splitSecondsAndMillis(parts[2])
                    h * 3_600_000L + m * 60_000L + s * 1000L + ms
                }
                2 -> {
                    val m = parts[0].toLong().coerceAtLeast(0L)
                    val (s, ms) = splitSecondsAndMillis(parts[1])
                    m * 60_000L + s * 1000L + ms
                }
                else -> null
            }
        } catch (_: NumberFormatException) {
            null
        }
    }

    private fun splitSecondsAndMillis(secRaw: String): Pair<Long, Long> {
        val normalized = secRaw.replace(",", ".")
        val dotIdx = normalized.indexOf('.')
        if (dotIdx == -1) {
            return normalized.toLong().coerceAtLeast(0L) to 0L
        }
        val sec = normalized.substring(0, dotIdx).ifEmpty { "0" }.toLong().coerceAtLeast(0L)
        val msStr = normalized.substring(dotIdx + 1).filter { it.isDigit() }
        val ms = when {
            msStr.isEmpty() -> 0L
            msStr.length == 1 -> msStr.toLong() * 100L
            msStr.length == 2 -> msStr.toLong() * 10L
            else -> msStr.take(3).toLong()
        }.coerceIn(0L, 999L)
        return sec to ms
    }
}
