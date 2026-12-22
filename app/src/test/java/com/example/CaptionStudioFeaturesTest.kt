package com.example

import com.example.data.model.BackupFont
import com.example.data.model.CapEditBackup
import com.example.data.model.CaptionAnimation
import com.example.data.model.CaptionJson
import com.example.data.model.CaptionLanguage
import com.example.data.model.CustomSwatch
import com.example.data.model.HighlightPreset
import com.example.data.model.Project
import com.example.data.model.Segment
import com.example.data.model.Style
import com.example.data.model.Word
import com.example.data.model.collectUsedColors
import com.example.data.model.effectiveAnimCompleteFraction
import com.example.data.model.effectiveAnimCompleteMs
import com.example.data.model.effectiveBoxHeightScale
import com.example.data.model.effectiveBoxOffsetX
import com.example.data.model.effectiveBoxOffsetY
import com.example.data.model.effectiveBoxWidthFraction
import com.example.data.model.isSegmentAnimSettled
import com.example.data.model.resolveWordAnimTiming
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class CaptionStudioFeaturesTest {

    @Test
    fun perSegmentPosition_isIndependentAndFallsBackToProjectDefault() {
        val seg1 = Segment(
            id = "s1",
            start = 0L,
            end = 1500L,
            words = listOf(Word(id = "w1", text = "Hello", start = 0L, end = 1500L)),
            boxOffsetX = -0.25f,
            boxOffsetY = -0.30f
        )
        val seg2 = Segment(
            id = "s2",
            start = 1500L,
            end = 3000L,
            words = listOf(Word(id = "w2", text = "World", start = 1500L, end = 3000L))
        )
        val project = Project(
            id = "p1",
            title = "Test",
            videoPath = "/tmp/test.mp4",
            durationMs = 3000L,
            language = CaptionLanguage.HINGLISH,
            boxOffsetX = 0.05f,
            boxOffsetY = 0.28f,
            segments = listOf(seg1, seg2)
        )

        assertEquals(-0.25f, effectiveBoxOffsetX(seg1, project), 0.0001f)
        assertEquals(-0.30f, effectiveBoxOffsetY(seg1, project), 0.0001f)
        assertEquals(0.05f, effectiveBoxOffsetX(seg2, project), 0.0001f)
        assertEquals(0.28f, effectiveBoxOffsetY(seg2, project), 0.0001f)

        // Updating seg1 must leave seg2 untouched
        val movedSeg1 = seg1.copy(boxOffsetX = 0.35f, boxOffsetY = 0.10f)
        val updated = project.copy(segments = listOf(movedSeg1, seg2))
        assertEquals(0.35f, effectiveBoxOffsetX(updated.segments[0], updated), 0.0001f)
        assertEquals(0.10f, effectiveBoxOffsetY(updated.segments[0], updated), 0.0001f)
        assertEquals(0.05f, effectiveBoxOffsetX(updated.segments[1], updated), 0.0001f)
        assertEquals(0.28f, effectiveBoxOffsetY(updated.segments[1], updated), 0.0001f)
    }

    @Test
    fun boxSizeHelpers_clampToSafeBounds() {
        val tiny = Segment(
            start = 0L, end = 1000L,
            words = listOf(Word(text = "A", start = 0L, end = 1000L)),
            boxWidthFraction = 0.05f,
            boxHeightScale = 0.1f
        )
        val huge = Segment(
            start = 0L, end = 1000L,
            words = listOf(Word(text = "B", start = 0L, end = 1000L)),
            boxWidthFraction = 2.5f,
            boxHeightScale = 5.0f
        )
        val defaults = Segment(
            start = 0L, end = 1000L,
            words = listOf(Word(text = "C", start = 0L, end = 1000L))
        )

        assertEquals(0.28f, effectiveBoxWidthFraction(tiny), 0.0001f)
        assertEquals(0.6f, effectiveBoxHeightScale(tiny), 0.0001f)
        assertEquals(1.0f, effectiveBoxWidthFraction(huge), 0.0001f)
        assertEquals(2.4f, effectiveBoxHeightScale(huge), 0.0001f)
        assertEquals(0.88f, effectiveBoxWidthFraction(defaults), 0.0001f)
        assertEquals(1.0f, effectiveBoxHeightScale(defaults), 0.0001f)
    }

    @Test
    fun segmentJson_preservesNewFieldsAndSupportsLegacyJson() {
        val seg = Segment(
            id = "seg_new",
            start = 200L,
            end = 1400L,
            words = listOf(Word(id = "w1", text = "Anime", start = 200L, end = 1400L)),
            boxOffsetX = -0.18f,
            boxOffsetY = 0.12f,
            boxWidthFraction = 0.62f,
            boxHeightScale = 1.45f
        )
        val json = CaptionJson.encodeSegments(listOf(seg))
        val decoded = CaptionJson.decodeSegments(json)
        assertEquals(1, decoded.size)
        assertEquals(-0.18f, decoded[0].boxOffsetX!!, 0.0001f)
        assertEquals(0.12f, decoded[0].boxOffsetY!!, 0.0001f)
        assertEquals(0.62f, decoded[0].boxWidthFraction!!, 0.0001f)
        assertEquals(1.45f, decoded[0].boxHeightScale!!, 0.0001f)

        // Legacy JSON missing the new optional properties must deserialize cleanly
        val legacyJson = """[{"id":"old","start":0,"end":1000,"words":[{"id":"w","text":"Hi","start":0,"end":1000}]}]"""
        val legacyDecoded = CaptionJson.decodeSegments(legacyJson)
        assertEquals(1, legacyDecoded.size)
        assertEquals(null, legacyDecoded[0].boxOffsetX)
        assertEquals(null, legacyDecoded[0].boxWidthFraction)
    }

    @Test
    fun highlightPresetAndBackupJson_roundTripAndCollectUniqueColors() {
        val glowStyle = Style(
            fontFamily = "Montserrat",
            size = 24f,
            bold = true,
            textColor = "#FF34D399",
            glow = true,
            glowColor = "#FF10B981",
            glowIntensity = 1.85f,
            boxColor = "#CC052E16"
        )
        val preset = HighlightPreset(
            id = "preset_1",
            name = "Emerald Neon",
            style = glowStyle
        )
        val presetsDecoded = CaptionJson.decodePresets(CaptionJson.encodePresets(listOf(preset)))
        assertEquals(1, presetsDecoded.size)
        assertEquals("Emerald Neon", presetsDecoded[0].name)
        assertEquals(1.85f, presetsDecoded[0].style.glowIntensity, 0.0001f)
        assertEquals("#FF10B981", presetsDecoded[0].style.glowColor)

        val project = Project(
            id = "p1",
            title = "Reel",
            videoPath = "/tmp/r.mp4",
            durationMs = 5000L,
            language = CaptionLanguage.HINGLISH,
            globalStyle = Style(textColor = "#ffffffff", outlineColor = "#FF000000"),
            segments = listOf(
                Segment(
                    start = 0L, end = 2000L,
                    words = listOf(
                        Word(text = "Khwab", start = 0L, end = 1000L, style = glowStyle)
                    )
                )
            )
        )
        val swatches = listOf(
            CustomSwatch("sw1", "#ffffffFF", 1L),
            CustomSwatch("sw2", "invalid", 2L),
            CustomSwatch("sw3", "#FF38BDF8", 3L)
        )
        val colors = collectUsedColors(listOf(project), swatches, listOf(preset))
        assertTrue(colors.contains("#FFFFFFFF"))
        assertTrue(colors.contains("#FF38BDF8"))
        assertTrue(colors.contains("#FF34D399"))
        assertTrue(colors.contains("#FF10B981"))
        assertTrue(colors.contains("#CC052E16"))
        assertEquals(colors.size, colors.toSet().size)

        val backup = CapEditBackup(
            version = 1,
            colors = colors,
            fonts = listOf(
                BackupFont(familyName = "Poppins", isBundled = true),
                BackupFont(familyName = "MyCustom", isBundled = false, ext = "ttf", base64Data = "AQIDBA==")
            ),
            presets = listOf(preset)
        )
        val decodedBackup = CaptionJson.decodeBackup(CaptionJson.encodeBackup(backup))
        assertNotNull(decodedBackup)
        assertEquals(colors, decodedBackup!!.colors)
        assertEquals(2, decodedBackup.fonts.size)
        assertEquals("AQIDBA==", decodedBackup.fonts[1].base64Data)
        assertEquals(1, decodedBackup.presets.size)
    }

    @Test
    fun animCompleteFraction_clampsComputesMsAndSettlesStaticAfterThreshold() {
        val seg = Segment(
            id = "s_anim",
            start = 1000L,
            end = 5000L,
            words = listOf(
                Word(id = "w1", text = "Dekha", start = 1000L, end = 2000L),
                Word(id = "w2", text = "ek", start = 2000L, end = 3000L),
                Word(id = "w3", text = "khwaab", start = 3000L, end = 5000L)
            ),
            animationCompleteFraction = 0.50f
        )

        assertEquals(0.50f, effectiveAnimCompleteFraction(seg), 0.0001f)
        assertEquals(3000L, effectiveAnimCompleteMs(seg))
        assertFalse(isSegmentAnimSettled(seg, 2999L))
        assertTrue(isSegmentAnimSettled(seg, 3000L))
        assertTrue(isSegmentAnimSettled(seg, 4500L))

        // Every word's start + duration must finish on or before completeAtMs (3000ms)
        seg.words.forEachIndexed { idx, w ->
            val timingBefore = resolveWordAnimTiming(
                segment = seg,
                wordIndex = idx,
                word = w,
                defaultWordDurationMs = 900f,
                hasDistinctWordTimes = true,
                autoStaggerMs = 400L,
                playbackMs = 2000L
            )
            assertFalse(timingBefore.isSettled)
            assertTrue(timingBefore.wordStartMs >= seg.start)
            assertEquals(3000f, timingBefore.wordStartMs + timingBefore.wordDurationMs, 2.0f)

            val timingAfter = resolveWordAnimTiming(
                segment = seg,
                wordIndex = idx,
                word = w,
                defaultWordDurationMs = 900f,
                hasDistinctWordTimes = true,
                autoStaggerMs = 400L,
                playbackMs = 3100L
            )
            assertTrue(timingAfter.isSettled)
        }

        // Clamping extreme values & null default
        val tooSmall = seg.copy(animationCompleteFraction = 0.001f)
        val tooLarge = seg.copy(animationCompleteFraction = 3.0f)
        val defaultSeg = seg.copy(animationCompleteFraction = null)
        assertEquals(0.05f, effectiveAnimCompleteFraction(tooSmall), 0.0001f)
        assertEquals(1.0f, effectiveAnimCompleteFraction(tooLarge), 0.0001f)
        assertEquals(1.0f, effectiveAnimCompleteFraction(defaultSeg), 0.0001f)
        assertFalse(isSegmentAnimSettled(defaultSeg, 4999L))
    }

    @Test
    fun animCompleteFraction_roundTripsThroughJsonAndHandlesLegacy() {
        val seg = Segment(
            id = "s_json",
            start = 0L,
            end = 2000L,
            words = listOf(Word(id = "w1", text = "Silsile", start = 0L, end = 2000L)),
            animationCompleteFraction = 0.35f
        )
        val encoded = CaptionJson.encodeSegments(listOf(seg))
        val decoded = CaptionJson.decodeSegments(encoded)
        assertEquals(1, decoded.size)
        assertEquals(0.35f, decoded[0].animationCompleteFraction!!, 0.0001f)

        val legacyJson = """[{"id":"old","start":0,"end":1000,"words":[{"id":"w","text":"Hue","start":0,"end":1000}]}]"""
        val legacyDecoded = CaptionJson.decodeSegments(legacyJson)
        assertNull(legacyDecoded[0].animationCompleteFraction)
    }

    @Test
    fun cursiveWriteOption_roundTripsAndWorksWithAnimCompleteSlider() {
        val seg = Segment(
            id = "s_cursive",
            start = 500L,
            end = 4500L,
            words = listOf(
                Word(id = "w1", text = "Khwaab", start = 500L, end = 2500L),
                Word(id = "w2", text = "silsile", start = 2500L, end = 4500L)
            ),
            animation = CaptionAnimation.CURSIVE_WRITE,
            animationDurationMs = 850L,
            animationCompleteFraction = 0.60f
        )
        val decoded = CaptionJson.decodeSegments(CaptionJson.encodeSegments(listOf(seg)))
        assertEquals(1, decoded.size)
        assertEquals(CaptionAnimation.CURSIVE_WRITE, decoded[0].animation)
        assertEquals(2900L, effectiveAnimCompleteMs(decoded[0]))
        assertFalse(isSegmentAnimSettled(decoded[0], 2800L))
        assertTrue(isSegmentAnimSettled(decoded[0], 2900L))

        val preset = HighlightPreset(
            id = "p_cursive",
            name = "Cursive Ink",
            style = Style(fontFamily = "Dancing Script", animation = CaptionAnimation.CURSIVE_WRITE, glow = true, glowIntensity = 1.6f)
        )
        val decodedPresets = CaptionJson.decodePresets(CaptionJson.encodePresets(listOf(preset)))
        assertEquals(CaptionAnimation.CURSIVE_WRITE, decodedPresets[0].style.animation)
    }
}
