package com.example

import com.example.data.model.CaptionLanguage
import com.example.data.model.CaptionPacing
import com.example.media.SmartShareHelper
import com.example.media.SrtParser
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class SmartShareHelperTest {

    @Test
    fun formatSrtTimestamp_usesFullHhMmSsMillisFormat() {
        assertEquals("00:00:00,000", SmartShareHelper.formatSrtTimestamp(0L))
        assertEquals("00:00:45,000", SmartShareHelper.formatSrtTimestamp(45_000L))
        assertEquals("00:02:13,450", SmartShareHelper.formatSrtTimestamp(133_450L))
        assertEquals("01:05:09,007", SmartShareHelper.formatSrtTimestamp(3_909_007L))
    }

    @Test
    fun buildSrtPrompt_includesLanguagePacingDurationAndHint() {
        val prompt = SmartShareHelper.buildSrtPrompt(
            language = CaptionLanguage.HINGLISH,
            pacing = CaptionPacing.PUNCHY,
            durationMs = 45_000L,
            contextHint = "Dekha ek khwaab"
        )
        assertTrue(prompt.contains("00:45"))
        assertTrue(prompt.contains("00:00:45,000"))
        assertTrue(prompt.contains("Roman Hindi"))
        assertTrue(prompt.contains("Dekha ek khwaab"))
        assertTrue(prompt.contains("valid .srt"))
    }

    @Test
    fun extractSubtitleBlock_unwrapsCodeFenceStripsChatterAndParsesCleanly() {
        val messyReply = """
            Sure! Here are your Hinglish lyrics in SRT format:

            ```srt
            1
            00:00:00,200 -> 00:00:02,100
            Dekha ek khwaab

            2
            00:00:02,200 –> 00:00:04,500
            Toh yeh silsile hue
            ```

            Hope this helps! Let me know if you want changes.
        """.trimIndent()

        assertTrue(SmartShareHelper.looksLikeSubtitleText(messyReply))
        val extracted = SmartShareHelper.extractSubtitleBlock(messyReply)
        assertFalse(extracted.contains("```"))
        assertFalse(extracted.contains("Sure!"))
        assertFalse(extracted.contains("Hope this helps"))
        assertTrue(extracted.contains("00:00:00,200 --> 00:00:02,100"))
        assertTrue(extracted.contains("00:00:02,200 --> 00:00:04,500"))

        val parsed = SrtParser.parse(extracted, maxDurationMs = 10_000L)
        assertEquals(2, parsed.segments.size)
        assertEquals("Dekha ek khwaab", parsed.segments[0].words.joinToString(" ") { it.text })
        assertEquals("Toh yeh silsile hue", parsed.segments[1].words.joinToString(" ") { it.text })
        assertEquals(200L, parsed.segments[0].start)
        assertEquals(4500L, parsed.segments[1].end)
    }

    @Test
    fun extractSubtitleBlock_handlesMissingBlankLinesAndWebVttHeader() {
        val reply = """
            WEBVTT

            1
            00:00:01.000 --> 00:00:02.500
            Hello world
            2
            00:00:02.600 --> 00:00:04.000
            Second line
        """.trimIndent()

        assertTrue(SmartShareHelper.looksLikeSubtitleText(reply))
        val parsed = SrtParser.parse(SmartShareHelper.extractSubtitleBlock(reply))
        assertEquals(2, parsed.segments.size)
        assertEquals(2, parsed.segments[0].words.size)
        assertEquals(2, parsed.segments[1].words.size)
    }

    @Test
    fun extractSubtitleBlock_stripsOutroWhenNoCodeFencePresent() {
        val unfenced = """
            Here is the transcription:
            **1**
            **00:00:00,500 --> 00:00:02,000**
            Aaj ki raat

            Note: Timestamps are approximate.
        """.trimIndent()

        val extracted = SmartShareHelper.extractSubtitleBlock(unfenced)
        assertFalse(extracted.contains("Here is"))
        assertFalse(extracted.contains("Note:"))
        assertFalse(extracted.contains("**"))
        val parsed = SrtParser.parse(extracted)
        assertEquals(1, parsed.segments.size)
        assertEquals("Aaj ki raat", parsed.segments[0].words.joinToString(" ") { it.text })
    }

    @Test
    fun looksLikeSubtitleText_rejectsOrdinaryChatMessagesAndPrompts() {
        assertFalse(SmartShareHelper.looksLikeSubtitleText("Hi, how can I help you today?"))
        assertFalse(SmartShareHelper.looksLikeSubtitleText(""))
        val prompt = SmartShareHelper.buildSrtPrompt(
            language = CaptionLanguage.ENGLISH,
            pacing = CaptionPacing.BALANCED,
            durationMs = 30_000L
        )
        assertFalse(SmartShareHelper.looksLikeSubtitleText(prompt))
    }

    @Test
    fun countDetectedCues_handlesAssFormatToo() {
        val ass = """
            [Script Info]
            Title: Test
            [Events]
            Format: Layer, Start, End, Style, Name, MarginL, MarginR, MarginV, Effect, Text
            Dialogue: 0,0:00:01.00,0:00:03.00,Default,,0,0,0,,Khwaab silsile hue
        """.trimIndent()

        assertTrue(SmartShareHelper.looksLikeSubtitleText(ass))
        assertEquals(1, SmartShareHelper.countDetectedCues(ass))
    }

    @Test
    fun extractSubtitleBlock_preservesStandardArrowAndHandlesMultilineCue() {
        val standard = """
            Here is your SRT:
            ```srt
            1
            00:00:00,000 --> 00:00:02,400
            Dekha ek khwaab
            toh yeh silsile hue

            2
            00:00:02,500 --> 00:00:05,000
            Door tak nigahon mein
            ```
        """.trimIndent()

        val extracted = SmartShareHelper.extractSubtitleBlock(standard)
        assertTrue(extracted.contains("00:00:00,000 --> 00:00:02,400"))
        assertTrue(extracted.contains("00:00:02,500 --> 00:00:05,000"))
        assertFalse(extracted.contains("- -->"))
        val parsed = SrtParser.parse(extracted, maxDurationMs = 10_000L)
        assertEquals(2, parsed.segments.size)
        assertEquals("Dekha ek khwaab toh yeh silsile hue", parsed.segments[0].words.joinToString(" ") { it.text })
    }
}

