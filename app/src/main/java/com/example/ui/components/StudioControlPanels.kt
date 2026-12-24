package com.example.ui.components

import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.outlined.Add
import androidx.compose.material.icons.outlined.AutoAwesome
import androidx.compose.material.icons.outlined.DeleteOutline
import androidx.compose.material.icons.outlined.Edit
import androidx.compose.material.icons.outlined.FormatBold
import androidx.compose.material.icons.outlined.FormatItalic
import androidx.compose.material.icons.outlined.FormatUnderlined
import androidx.compose.material.icons.outlined.Palette
import androidx.compose.material.icons.outlined.Schedule
import androidx.compose.material.icons.outlined.Subtitles
import androidx.compose.material.icons.outlined.TextFields
import androidx.compose.material.icons.outlined.Tune
import androidx.compose.material.icons.rounded.AutoFixHigh
import androidx.compose.foundation.Canvas
import androidx.compose.material.icons.rounded.Add
import androidx.compose.material.icons.rounded.CheckCircle
import androidx.compose.material.icons.rounded.DeleteOutline
import androidx.compose.material.icons.rounded.Lock
import androidx.compose.material.icons.rounded.LockOpen
import androidx.compose.material.icons.rounded.PlayArrow
import androidx.compose.material.icons.rounded.Refresh
import androidx.compose.material.icons.rounded.Subtitles
import androidx.compose.material.icons.rounded.Timeline
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Slider
import androidx.compose.material3.SliderDefaults
import androidx.compose.material3.Switch
import androidx.compose.material3.SwitchDefaults
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.example.data.model.CaptionAnimation
import com.example.data.model.CaptionKeyframe
import com.example.data.model.CaptionPosition
import com.example.data.model.CustomFont
import com.example.data.model.EasingCurve
import com.example.data.model.Project
import com.example.data.model.Segment
import com.example.data.model.Style
import com.example.data.model.Word
import com.example.data.model.formatTimestampDetailed
import com.example.data.model.parseHexColor
import com.example.data.model.snapRotationAngle
import com.example.media.FontManager
import com.example.ui.theme.CapAccentCyan
import com.example.ui.theme.CapActiveSegment
import com.example.ui.theme.CapBackground
import com.example.ui.theme.CapChip
import com.example.ui.theme.CapDanger
import com.example.ui.theme.CapDivider
import com.example.ui.theme.CapHandle
import com.example.ui.theme.CapSelectionYellow
import com.example.ui.theme.CapSheet
import com.example.ui.theme.CapSuccess
import com.example.ui.theme.CapSurfaceElevated
import com.example.ui.theme.CapTextDisabled
import com.example.ui.theme.CapTextPrimary
import com.example.ui.theme.CapTextSecondary
import com.example.ui.theme.CapTextTimestamp
import com.example.ui.theme.JetBrainsMonoFontFamily
import kotlin.math.abs
import kotlin.math.roundToInt

enum class StudioTab(val label: String) {
    CAPTIONS("Captions"),
    HIGHLIGHT("Highlight"),
    STYLE("Style"),
    MOTION("Motion"),
    ROTATE("Rotate")
}

@OptIn(ExperimentalLayoutApi::class)
@Composable
fun StudioCaptionsTab(
    project: Project,
    playbackMs: Long,
    isPlaying: Boolean,
    selectedSegmentId: String?,
    selectedWordIds: Set<String>,
    onAddSegment: () -> Unit,
    onImportSrt: () -> Unit,
    onOpenSmartShare: () -> Unit = {},
    onFixTimecodes: () -> Unit,
    onOpenRetranscribe: () -> Unit,
    onAutoHighlight: () -> Unit,
    onSelectSegment: (Segment) -> Unit,
    onEditSegment: (Segment) -> Unit,
    onAdjustSegmentTiming: (Segment) -> Unit,
    onDeleteSegment: (Segment) -> Unit,
    onWordClick: (Word) -> Unit,
    onToggleWordSelection: (Word) -> Unit = onWordClick,
    onOpenHighlightTab: () -> Unit = {},
    modifier: Modifier = Modifier
) {
    val listState = rememberLazyListState()
    val activeIdx = project.segments.indexOfFirst { playbackMs in it.start..it.end }

    LaunchedEffect(activeIdx, isPlaying) {
        if (isPlaying && activeIdx >= 0) {
            listState.animateScrollToItem(activeIdx)
        }
    }

    Column(modifier = modifier.fillMaxSize()) {
        // Quick Action Pill Row
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .horizontalScroll(rememberScrollState())
                .padding(horizontal = 12.dp, vertical = 8.dp),
            horizontalArrangement = Arrangement.spacedBy(8.dp)
        ) {
            QuickStudioPill(Icons.Outlined.Add, "Add cue", CapSelectionYellow, onAddSegment, "add_cue_button")
            QuickStudioPill(Icons.Rounded.AutoFixHigh, "Highlight", CapAccentCyan, onOpenHighlightTab, "open_highlight_tab_button")
            QuickStudioPill(Icons.Outlined.Subtitles, "Import SRT", CapAccentCyan, onImportSrt, "import_srt_editor_button")
            QuickStudioPill(Icons.Outlined.Subtitles, "Import ASS", CapSelectionYellow, onImportSrt, "import_ass_editor_button")
            QuickStudioPill(Icons.Outlined.AutoAwesome, "Smart AI", CapSelectionYellow, onOpenSmartShare, "smart_share_editor_button")
            QuickStudioPill(Icons.Outlined.Schedule, "Fix timing", CapTextPrimary, onFixTimecodes, "fix_timing_button")
            QuickStudioPill(Icons.Outlined.AutoAwesome, "Auto AI", CapTextPrimary, onOpenRetranscribe, "retranscribe_button")
            if (project.segments.isNotEmpty()) {
                QuickStudioPill(Icons.Rounded.AutoFixHigh, "AI Highlight", CapSelectionYellow, onAutoHighlight, "ai_highlight_button")
            }
        }

        if (project.segments.isEmpty()) {
            Box(
                modifier = Modifier
                    .weight(1f)
                    .fillMaxWidth()
                    .padding(horizontal = 24.dp),
                contentAlignment = Alignment.Center
            ) {
                Column(
                    horizontalAlignment = Alignment.CenterHorizontally,
                    verticalArrangement = Arrangement.spacedBy(10.dp)
                ) {
                    Icon(Icons.Rounded.Subtitles, contentDescription = null, tint = CapAccentCyan, modifier = Modifier.size(34.dp))
                    Text("No captions on timeline", color = CapTextPrimary, fontWeight = FontWeight.SemiBold, fontSize = 15.sp)
                    Text(
                        "Import an .srt or .ass subtitle file offline, tap Add cue at ${formatTimestampDetailed(playbackMs)}, or run Auto AI.",
                        color = CapTextSecondary,
                        fontSize = 12.sp,
                        textAlign = TextAlign.Center
                    )
                    Row(
                        horizontalArrangement = Arrangement.spacedBy(8.dp),
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Button(
                            onClick = onImportSrt,
                            colors = ButtonDefaults.buttonColors(containerColor = CapAccentCyan, contentColor = CapBackground),
                            shape = RoundedCornerShape(12.dp),
                            modifier = Modifier.testTag("empty_import_srt_button")
                        ) {
                            Icon(Icons.Outlined.Subtitles, contentDescription = null, modifier = Modifier.size(16.dp))
                            Spacer(Modifier.width(5.dp))
                            Text("Import .SRT", fontWeight = FontWeight.Bold, fontSize = 12.sp)
                        }
                        Button(
                            onClick = onImportSrt,
                            colors = ButtonDefaults.buttonColors(containerColor = CapSelectionYellow, contentColor = CapBackground),
                            shape = RoundedCornerShape(12.dp),
                            modifier = Modifier.testTag("empty_import_ass_button")
                        ) {
                            Icon(Icons.Outlined.Subtitles, contentDescription = null, modifier = Modifier.size(16.dp))
                            Spacer(Modifier.width(5.dp))
                            Text("Import .ASS", fontWeight = FontWeight.Bold, fontSize = 12.sp)
                        }
                    }
                    OutlinedButton(
                        onClick = onOpenSmartShare,
                        border = BorderStroke(1.2.dp, CapSelectionYellow.copy(alpha = 0.75f)),
                        shape = RoundedCornerShape(12.dp),
                        modifier = Modifier.testTag("empty_smart_share_button")
                    ) {
                        Icon(
                            Icons.Outlined.AutoAwesome,
                            contentDescription = null,
                            tint = CapSelectionYellow,
                            modifier = Modifier.size(16.dp)
                        )
                        Spacer(Modifier.width(6.dp))
                        Text(
                            "Smart Share (Gemini / ChatGPT / Claude)",
                            color = CapTextPrimary,
                            fontWeight = FontWeight.SemiBold,
                            fontSize = 12.sp
                        )
                    }
                }
            }
        } else {
            LazyColumn(
                state = listState,
                modifier = Modifier
                    .weight(1f)
                    .fillMaxWidth(),
                contentPadding = PaddingValues(horizontal = 12.dp, vertical = 4.dp),
                verticalArrangement = Arrangement.spacedBy(8.dp)
            ) {
                itemsIndexed(project.segments, key = { _, seg -> seg.id }) { idx, seg ->
                    val isActive = idx == activeIdx
                    val isSelected = seg.id == selectedSegmentId
                    Column(
                        modifier = Modifier
                            .fillMaxWidth()
                            .clip(RoundedCornerShape(14.dp))
                            .background(
                                when {
                                    isSelected -> CapActiveSegment
                                    isActive -> Color(0xFF153125)
                                    else -> CapSurfaceElevated
                                }
                            )
                            .border(
                                width = if (isSelected || isActive) 1.2.dp else 1.dp,
                                color = when {
                                    isSelected -> CapSelectionYellow
                                    isActive -> CapAccentCyan
                                    else -> CapDivider
                                },
                                shape = RoundedCornerShape(14.dp)
                            )
                            .clickable { onSelectSegment(seg) }
                            .padding(horizontal = 12.dp, vertical = 10.dp),
                        verticalArrangement = Arrangement.spacedBy(6.dp)
                    ) {
                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.SpaceBetween
                        ) {
                            Row(
                                verticalAlignment = Alignment.CenterVertically,
                                horizontalArrangement = Arrangement.spacedBy(6.dp)
                            ) {
                                Text(
                                    text = "${formatTimestampDetailed(seg.start)} → ${formatTimestampDetailed(seg.end)}",
                                    fontFamily = JetBrainsMonoFontFamily,
                                    fontSize = 10.sp,
                                    color = if (isSelected) CapSelectionYellow else CapAccentCyan,
                                    modifier = Modifier
                                        .clip(RoundedCornerShape(6.dp))
                                        .background(CapBackground)
                                        .padding(horizontal = 6.dp, vertical = 2.dp)
                                )
                                Text(
                                    text = "#${idx + 1}",
                                    fontFamily = JetBrainsMonoFontFamily,
                                    fontSize = 10.sp,
                                    color = CapTextTimestamp
                                )
                            }
                            Row {
                                IconButton(
                                    onClick = { onEditSegment(seg) },
                                    modifier = Modifier.size(34.dp)
                                ) {
                                    Icon(Icons.Outlined.Edit, contentDescription = "Edit cue text", tint = CapTextSecondary, modifier = Modifier.size(16.dp))
                                }
                                IconButton(
                                    onClick = { onAdjustSegmentTiming(seg) },
                                    modifier = Modifier.size(34.dp)
                                ) {
                                    Icon(Icons.Outlined.Schedule, contentDescription = "Edit cue timing", tint = CapTextSecondary, modifier = Modifier.size(16.dp))
                                }
                                IconButton(
                                    onClick = { onDeleteSegment(seg) },
                                    modifier = Modifier.size(34.dp)
                                ) {
                                    Icon(Icons.Outlined.DeleteOutline, contentDescription = "Delete cue", tint = CapDanger, modifier = Modifier.size(16.dp))
                                }
                            }
                        }

                        if (isSelected) {
                            // Expanded word chips: tap toggles multi-word highlight selection cleanly
                            Row(
                                modifier = Modifier.fillMaxWidth(),
                                verticalAlignment = Alignment.CenterVertically,
                                horizontalArrangement = Arrangement.SpaceBetween
                            ) {
                                Text(
                                    text = if (selectedWordIds.isEmpty()) "Tap words to highlight" else "${selectedWordIds.size} word(s) selected",
                                    fontSize = 10.sp,
                                    color = CapSelectionYellow
                                )
                                Text(
                                    text = "Edit Highlight →",
                                    fontSize = 10.sp,
                                    fontWeight = FontWeight.Bold,
                                    color = CapBackground,
                                    modifier = Modifier
                                        .clip(RoundedCornerShape(50))
                                        .background(CapAccentCyan)
                                        .clickable(onClick = onOpenHighlightTab)
                                        .padding(horizontal = 8.dp, vertical = 3.dp)
                                )
                            }
                            FlowRow(
                                horizontalArrangement = Arrangement.spacedBy(6.dp),
                                verticalArrangement = Arrangement.spacedBy(6.dp)
                            ) {
                                seg.words.forEach { w ->
                                    val wordSelected = w.id in selectedWordIds
                                    val hasHighlight = w.style != null || !w.displayText.isNullOrBlank()
                                    val isPlayingWord = isActive && playbackMs in w.start..w.end
                                    Row(
                                        modifier = Modifier
                                            .clip(RoundedCornerShape(8.dp))
                                            .background(
                                                when {
                                                    wordSelected -> CapSelectionYellow.copy(alpha = 0.22f)
                                                    isPlayingWord -> Color(0xFF1F4C39)
                                                    else -> CapChip
                                                }
                                            )
                                            .border(
                                                if (wordSelected) 1.3.dp else 1.dp,
                                                when {
                                                    wordSelected -> CapSelectionYellow
                                                    hasHighlight -> CapAccentCyan
                                                    else -> Color.Transparent
                                                },
                                                RoundedCornerShape(8.dp)
                                            )
                                            .clickable { onToggleWordSelection(w) }
                                            .padding(horizontal = 9.dp, vertical = 5.dp),
                                        verticalAlignment = Alignment.CenterVertically,
                                        horizontalArrangement = Arrangement.spacedBy(4.dp)
                                    ) {
                                        if (hasHighlight) {
                                            Box(
                                                modifier = Modifier
                                                    .size(5.dp)
                                                    .clip(CircleShape)
                                                    .background(CapAccentCyan)
                                            )
                                        }
                                        Text(
                                            text = w.visibleText,
                                            fontSize = 13.sp,
                                            fontWeight = if (isPlayingWord || wordSelected) FontWeight.Bold else FontWeight.Medium,
                                            color = if (wordSelected) CapSelectionYellow else CapTextPrimary
                                        )
                                    }
                                }
                            }
                        } else {
                            Text(
                                text = seg.words.joinToString(" ") { it.visibleText },
                                fontSize = 14.sp,
                                color = CapTextPrimary,
                                maxLines = 2,
                                overflow = TextOverflow.Ellipsis
                            )
                        }
                    }
                }
            }
        }
    }
}

@Composable
fun StudioStyleTab(
    style: Style,
    fonts: List<CustomFont>,
    applyToSelectedOnly: Boolean,
    selectedWordCount: Int,
    protectedHighlightCount: Int = 0,
    activeSegment: Segment? = null,
    onToggleScope: (Boolean) -> Unit,
    onUpdateStyle: ((Style) -> Style) -> Unit,
    onImportFont: () -> Unit,
    onDeleteFont: (CustomFont) -> Unit,
    onOpenColorPicker: (ColorTarget, Style) -> Unit,
    onOpenGlowColorPicker: () -> Unit,
    onBeginBoxResize: () -> Unit = {},
    onUpdateBoxSize: (segmentId: String, widthFraction: Float?, heightScale: Float?) -> Unit = { _, _, _ -> },
    onResetBoxSize: (segmentId: String) -> Unit = {},
    onApplyBoxToAll: (segmentId: String) -> Unit = {},
    wordSpacing: Float = style.wordSpacing,
    lineSpacing: Float = style.lineSpacing,
    onUpdateSpacing: (wordSpacing: Float?, lineSpacing: Float?) -> Unit = { ws, ls ->
        onUpdateStyle { s ->
            s.copy(
                wordSpacing = ws ?: s.wordSpacing,
                lineSpacing = ls ?: s.lineSpacing
            )
        }
    },
    modifier: Modifier = Modifier
) {
    Column(
        modifier = modifier
            .fillMaxSize()
            .verticalScroll(rememberScrollState())
            .padding(horizontal = 14.dp, vertical = 10.dp),
        verticalArrangement = Arrangement.spacedBy(10.dp)
    ) {
        // Explicit separation notice: Style tab edits normal text only without touching Highlights
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .clip(RoundedCornerShape(12.dp))
                .background(CapAccentCyan.copy(alpha = 0.12f))
                .border(1.dp, CapAccentCyan.copy(alpha = 0.45f), RoundedCornerShape(12.dp))
                .padding(horizontal = 12.dp, vertical = 8.dp)
                .testTag("style_normal_only_banner"),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(8.dp)
        ) {
            Icon(
                imageVector = Icons.Outlined.Palette,
                contentDescription = null,
                tint = CapAccentCyan,
                modifier = Modifier.size(16.dp)
            )
            Column(modifier = Modifier.weight(1f)) {
                Text(
                    text = "Normal text style only",
                    fontSize = 11.sp,
                    fontWeight = FontWeight.Bold,
                    color = CapAccentCyan
                )
                Text(
                    text = if (protectedHighlightCount > 0) {
                        "$protectedHighlightCount highlighted word(s) stay protected & separate"
                    } else {
                        "Changes here never overwrite highlighted words"
                    },
                    fontSize = 10.sp,
                    color = CapTextSecondary
                )
            }
        }

        // ---- 1. Fonts + Custom Font Import ----
        Row(
            modifier = Modifier.fillMaxWidth(),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.SpaceBetween
        ) {
            Text("Font family", fontSize = 12.sp, fontWeight = FontWeight.SemiBold, color = CapTextSecondary)
            Row(
                modifier = Modifier
                    .clip(RoundedCornerShape(50))
                    .background(CapAccentCyan.copy(alpha = 0.16f))
                    .border(1.dp, CapAccentCyan.copy(alpha = 0.6f), RoundedCornerShape(50))
                    .clickable(onClick = onImportFont)
                    .padding(horizontal = 10.dp, vertical = 5.dp)
                    .testTag("studio_import_font_button"),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(4.dp)
            ) {
                Icon(Icons.Outlined.Add, contentDescription = null, tint = CapAccentCyan, modifier = Modifier.size(14.dp))
                Text("Import .TTF / .OTF", fontSize = 11.sp, fontWeight = FontWeight.SemiBold, color = CapAccentCyan)
            }
        }

        LazyRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            items(fonts, key = { it.id }) { font ->
                val selected = style.fontFamily == font.familyName
                Row(
                    modifier = Modifier
                        .clip(RoundedCornerShape(12.dp))
                        .background(if (selected) CapSelectionYellow else CapSurfaceElevated)
                        .border(1.dp, if (selected) CapSelectionYellow else CapDivider, RoundedCornerShape(12.dp))
                        .clickable { onUpdateStyle { it.copy(fontFamily = font.familyName) } }
                        .padding(horizontal = 12.dp, vertical = 9.dp),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(6.dp)
                ) {
                    Text(
                        text = font.familyName,
                        fontFamily = FontManager.getComposeFontFamily(font.familyName),
                        fontSize = 13.sp,
                        fontWeight = FontWeight.SemiBold,
                        color = if (selected) CapBackground else CapTextPrimary
                    )
                    if (!font.isBundled) {
                        Icon(
                            Icons.Outlined.DeleteOutline,
                            contentDescription = "Remove custom font",
                            tint = if (selected) CapBackground else CapDanger,
                            modifier = Modifier
                                .size(15.dp)
                                .clickable { onDeleteFont(font) }
                        )
                    }
                }
            }
        }

        // ---- 2. Size + Format (with None reset) ----
        StyleEffectCard(
            title = "Text size & style",
            statusText = "${style.size.roundToInt()}sp"
        ) {
            Slider(
                value = style.size.coerceIn(12f, 44f),
                onValueChange = { sz -> onUpdateStyle { it.copy(size = sz) } },
                valueRange = 12f..44f,
                colors = SliderDefaults.colors(thumbColor = CapSelectionYellow, activeTrackColor = CapSelectionYellow)
            )
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.spacedBy(8.dp),
                verticalAlignment = Alignment.CenterVertically
            ) {
                EffectPresetChip(
                    label = "None",
                    selected = !style.bold && !style.italic && !style.underline,
                    modifier = Modifier.weight(1f)
                ) {
                    onUpdateStyle { it.copy(bold = false, italic = false, underline = false) }
                }
                StyleToggleButton(Icons.Outlined.FormatBold, "Bold", style.bold) { onUpdateStyle { it.copy(bold = !it.bold) } }
                StyleToggleButton(Icons.Outlined.FormatItalic, "Italic", style.italic) { onUpdateStyle { it.copy(italic = !it.italic) } }
                StyleToggleButton(Icons.Outlined.FormatUnderlined, "Underline", style.underline) { onUpdateStyle { it.copy(underline = !it.underline) } }
            }
        }

        // ---- 2b. Word & Line Spacing ----
        val spacingActive = kotlin.math.abs(wordSpacing) > 0.2f || kotlin.math.abs(lineSpacing) > 0.2f
        StyleEffectCard(
            title = "Text spacing",
            statusText = "${if (wordSpacing >= 0f) "+" else ""}${wordSpacing.roundToInt()} / ${if (lineSpacing >= 0f) "+" else ""}${lineSpacing.roundToInt()}",
            accentActive = spacingActive
        ) {
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.spacedBy(6.dp)
            ) {
                EffectPresetChip(
                    label = "Tight",
                    selected = kotlin.math.abs(wordSpacing + 4f) < 1f && kotlin.math.abs(lineSpacing + 4f) < 1f,
                    modifier = Modifier.weight(1f)
                ) {
                    onUpdateSpacing(-4f, -4f)
                }
                EffectPresetChip(
                    label = "Normal",
                    selected = kotlin.math.abs(wordSpacing) < 0.6f && kotlin.math.abs(lineSpacing) < 0.6f,
                    modifier = Modifier.weight(1f)
                ) {
                    onUpdateSpacing(0f, 0f)
                }
                EffectPresetChip(
                    label = "Airy",
                    selected = kotlin.math.abs(wordSpacing - 6f) < 1f && kotlin.math.abs(lineSpacing - 6f) < 1f,
                    modifier = Modifier.weight(1f)
                ) {
                    onUpdateSpacing(6f, 6f)
                }
                EffectPresetChip(
                    label = "Wide",
                    selected = kotlin.math.abs(wordSpacing - 14f) < 1f && kotlin.math.abs(lineSpacing - 12f) < 1f,
                    modifier = Modifier.weight(1f)
                ) {
                    onUpdateSpacing(14f, 12f)
                }
            }
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically
            ) {
                Text("Word gap (left ↔ right)", fontSize = 11.sp, color = CapTextSecondary)
                Text(
                    text = "${if (wordSpacing >= 0f) "+" else ""}${wordSpacing.roundToInt()}dp",
                    fontFamily = JetBrainsMonoFontFamily,
                    fontSize = 11.sp,
                    fontWeight = FontWeight.SemiBold,
                    color = CapAccentCyan
                )
            }
            Slider(
                value = wordSpacing.coerceIn(-12f, 36f),
                onValueChange = { ws -> onUpdateSpacing(ws, null) },
                valueRange = -12f..36f,
                colors = SliderDefaults.colors(thumbColor = CapAccentCyan, activeTrackColor = CapAccentCyan),
                modifier = Modifier.testTag("style_word_spacing_slider")
            )
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically
            ) {
                Text("Line gap (top ↕ bottom)", fontSize = 11.sp, color = CapTextSecondary)
                Text(
                    text = "${if (lineSpacing >= 0f) "+" else ""}${lineSpacing.roundToInt()}dp",
                    fontFamily = JetBrainsMonoFontFamily,
                    fontSize = 11.sp,
                    fontWeight = FontWeight.SemiBold,
                    color = CapSelectionYellow
                )
            }
            Slider(
                value = lineSpacing.coerceIn(-14f, 40f),
                onValueChange = { ls -> onUpdateSpacing(null, ls) },
                valueRange = -14f..40f,
                colors = SliderDefaults.colors(thumbColor = CapSelectionYellow, activeTrackColor = CapSelectionYellow),
                modifier = Modifier.testTag("style_line_spacing_slider")
            )
        }

        // ---- 3. Text Fill & Gradient (with None reset) ----
        StyleEffectCard(
            title = "Text color",
            statusText = if (style.hasGradient) "Gradient" else style.textColor.takeLast(6),
            trailing = {
                ColorMiniSwatchButton(
                    colorHex = style.gradientStart ?: style.textColor,
                    secondaryHex = style.gradientEnd,
                    label = "Pick",
                    onClick = { onOpenColorPicker(ColorTarget.TEXT, style) }
                )
            }
        ) {
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.spacedBy(6.dp)
            ) {
                EffectPresetChip(
                    label = "None",
                    selected = !style.hasGradient && style.textColor.equals("#FFFFFFFF", ignoreCase = true),
                    modifier = Modifier.weight(1f)
                ) {
                    onUpdateStyle { it.copy(textColor = "#FFFFFFFF", gradientStart = null, gradientEnd = null) }
                }
                EffectPresetChip(
                    label = "Amber",
                    selected = !style.hasGradient && style.textColor.equals("#FFFFC233", ignoreCase = true),
                    modifier = Modifier.weight(1f)
                ) {
                    onUpdateStyle { it.copy(textColor = "#FFFFC233", gradientStart = null, gradientEnd = null) }
                }
                EffectPresetChip(
                    label = "Cyan",
                    selected = !style.hasGradient && style.textColor.equals("#FF2DD4BF", ignoreCase = true),
                    modifier = Modifier.weight(1f)
                ) {
                    onUpdateStyle { it.copy(textColor = "#FF2DD4BF", gradientStart = null, gradientEnd = null) }
                }
                EffectPresetChip(
                    label = "Gradient",
                    selected = style.hasGradient,
                    modifier = Modifier.weight(1f)
                ) {
                    onOpenColorPicker(ColorTarget.TEXT, style)
                }
            }
        }

        // ---- 4. Text Outline (explicit None option) ----
        val outlineNone = style.outlineWidth <= 0.1f
        StyleEffectCard(
            title = "Outline",
            statusText = if (outlineNone) "None" else String.format("%.1f", style.outlineWidth),
            accentActive = !outlineNone,
            trailing = {
                ColorMiniSwatchButton(
                    colorHex = style.outlineColor,
                    label = "Color",
                    onClick = { onOpenColorPicker(ColorTarget.OUTLINE, style) }
                )
            }
        ) {
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.spacedBy(6.dp)
            ) {
                EffectPresetChip("None", outlineNone, Modifier.weight(1f)) {
                    onUpdateStyle { it.copy(outlineWidth = 0f) }
                }
                EffectPresetChip("Thin", style.outlineWidth in 0.2f..2.0f, Modifier.weight(1f)) {
                    onUpdateStyle { it.copy(outlineWidth = 1.5f) }
                }
                EffectPresetChip("Med", style.outlineWidth in 2.1f..3.9f, Modifier.weight(1f)) {
                    onUpdateStyle { it.copy(outlineWidth = 3.0f) }
                }
                EffectPresetChip("Bold", style.outlineWidth >= 4.0f, Modifier.weight(1f)) {
                    onUpdateStyle { it.copy(outlineWidth = 5.0f) }
                }
            }
            if (!outlineNone) {
                Slider(
                    value = style.outlineWidth.coerceIn(0f, 7f),
                    onValueChange = { w -> onUpdateStyle { it.copy(outlineWidth = w) } },
                    valueRange = 0f..7f,
                    colors = SliderDefaults.colors(thumbColor = CapAccentCyan, activeTrackColor = CapAccentCyan)
                )
            }
        }

        // ---- 5. Box Border (independent caption frame border with explicit None) ----
        val borderNone = style.boxBorderWidth <= 0.1f
        StyleEffectCard(
            title = "Border (box frame)",
            statusText = if (borderNone) "None" else String.format("%.1f", style.boxBorderWidth),
            accentActive = !borderNone,
            trailing = {
                ColorMiniSwatchButton(
                    colorHex = style.boxBorderColor ?: "#FFFFFFFF",
                    label = "Color",
                    onClick = { onOpenColorPicker(ColorTarget.BOX_BORDER, style) }
                )
            }
        ) {
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.spacedBy(6.dp)
            ) {
                EffectPresetChip("None", borderNone, Modifier.weight(1f)) {
                    onUpdateStyle { it.copy(boxBorderWidth = 0f, boxBorderColor = null) }
                }
                EffectPresetChip("Thin", style.boxBorderWidth in 0.2f..1.8f, Modifier.weight(1f)) {
                    onUpdateStyle { it.copy(boxBorderWidth = 1.5f, boxBorderColor = it.boxBorderColor ?: "#FFFFFFFF") }
                }
                EffectPresetChip("Med", style.boxBorderWidth in 1.9f..3.2f, Modifier.weight(1f)) {
                    onUpdateStyle { it.copy(boxBorderWidth = 2.6f, boxBorderColor = it.boxBorderColor ?: "#FFFFC233") }
                }
                EffectPresetChip("Thick", style.boxBorderWidth > 3.2f, Modifier.weight(1f)) {
                    onUpdateStyle { it.copy(boxBorderWidth = 4.2f, boxBorderColor = it.boxBorderColor ?: "#FF2DD4BF") }
                }
            }
            if (!borderNone) {
                Slider(
                    value = style.boxBorderWidth.coerceIn(0f, 6f),
                    onValueChange = { bw -> onUpdateStyle { it.copy(boxBorderWidth = bw) } },
                    valueRange = 0f..6f,
                    colors = SliderDefaults.colors(thumbColor = CapSelectionYellow, activeTrackColor = CapSelectionYellow)
                )
            }
        }

        // ---- 6. Background Box (explicit None option) ----
        val boxNone = style.boxColor.isNullOrBlank()
        StyleEffectCard(
            title = "Background box",
            statusText = if (boxNone) "None" else "On",
            accentActive = !boxNone,
            trailing = {
                ColorMiniSwatchButton(
                    colorHex = style.boxColor ?: "#00000000",
                    label = "Color",
                    onClick = { onOpenColorPicker(ColorTarget.BOX, style) }
                )
            }
        ) {
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.spacedBy(6.dp)
            ) {
                EffectPresetChip("None", boxNone, Modifier.weight(1f)) {
                    onUpdateStyle { it.copy(boxColor = null) }
                }
                EffectPresetChip("Dark", style.boxColor.equals("#B8000000", ignoreCase = true), Modifier.weight(1f)) {
                    onUpdateStyle { it.copy(boxColor = "#B8000000") }
                }
                EffectPresetChip("Slate", style.boxColor.equals("#D9181F2D", ignoreCase = true), Modifier.weight(1f)) {
                    onUpdateStyle { it.copy(boxColor = "#D9181F2D") }
                }
                EffectPresetChip("Amber", style.boxColor.equals("#D9FFC233", ignoreCase = true), Modifier.weight(1f)) {
                    onUpdateStyle { it.copy(boxColor = "#D9FFC233") }
                }
            }
        }

        // ---- 7. Text Glow (always-visible smooth slider 5%–250% + presets) ----
        StyleEffectCard(
            title = "Text glow",
            statusText = if (!style.glow) "Off" else "${(style.glowIntensity * 100).roundToInt()}%",
            accentActive = style.glow,
            trailing = {
                ColorMiniSwatchButton(
                    colorHex = style.glowColor ?: style.gradientStart ?: style.textColor,
                    label = "Color",
                    onClick = onOpenGlowColorPicker
                )
            }
        ) {
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.spacedBy(5.dp)
            ) {
                EffectPresetChip("Off", !style.glow, Modifier.weight(1f)) {
                    onUpdateStyle { it.copy(glow = false) }
                }
                EffectPresetChip("Soft", style.glow && style.glowIntensity < 0.65f, Modifier.weight(1f)) {
                    onUpdateStyle { it.copy(glow = true, glowIntensity = 0.45f) }
                }
                EffectPresetChip("Neon", style.glow && style.glowIntensity in 0.65f..1.15f, Modifier.weight(1f)) {
                    onUpdateStyle { it.copy(glow = true, glowIntensity = 0.90f) }
                }
                EffectPresetChip("Max", style.glow && style.glowIntensity in 1.16f..1.8f, Modifier.weight(1f)) {
                    onUpdateStyle { it.copy(glow = true, glowIntensity = 1.45f) }
                }
                EffectPresetChip("Ultra", style.glow && style.glowIntensity > 1.8f, Modifier.weight(1f)) {
                    onUpdateStyle { it.copy(glow = true, glowIntensity = 2.2f) }
                }
            }
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically
            ) {
                Text("Glow intensity", fontSize = 11.sp, color = CapTextSecondary)
                Text(
                    text = if (style.glow) "${(style.glowIntensity.coerceIn(0.05f, 2.5f) * 100).roundToInt()}%" else "0%",
                    fontFamily = JetBrainsMonoFontFamily,
                    fontSize = 11.sp,
                    fontWeight = FontWeight.SemiBold,
                    color = if (style.glow) CapSelectionYellow else CapTextTimestamp
                )
            }
            Slider(
                value = if (style.glow) style.glowIntensity.coerceIn(0.05f, 2.5f) else 0f,
                onValueChange = { gi ->
                    if (gi <= 0.03f) {
                        onUpdateStyle { it.copy(glow = false) }
                    } else {
                        onUpdateStyle { it.copy(glow = true, glowIntensity = gi.coerceIn(0.05f, 2.5f)) }
                    }
                },
                valueRange = 0f..2.5f,
                colors = SliderDefaults.colors(thumbColor = CapSelectionYellow, activeTrackColor = CapSelectionYellow),
                modifier = Modifier.testTag("style_glow_slider")
            )
        }

        // ---- 8. Text Box Width & Height (Per Line) ----
        if (activeSegment != null) {
            val boxW = com.example.data.model.effectiveBoxWidthFraction(activeSegment)
            val boxH = com.example.data.model.effectiveBoxHeightScale(activeSegment)
            var sizeUndoPushed by remember(activeSegment.id) { mutableStateOf(false) }
            StyleEffectCard(
                title = "Text box size (this line)",
                statusText = "${(boxW * 100).roundToInt()}% × ${(boxH * 100).roundToInt()}%",
                accentActive = activeSegment.boxWidthFraction != null || activeSegment.boxHeightScale != null
            ) {
                Text(
                    text = "Each line moves & resizes independently on the video.",
                    fontSize = 10.sp,
                    color = CapTextTimestamp
                )
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.SpaceBetween
                ) {
                    Text("Box width", fontSize = 11.sp, color = CapTextSecondary)
                    Text(
                        "${(boxW * 100).roundToInt()}%",
                        fontFamily = JetBrainsMonoFontFamily,
                        fontSize = 11.sp,
                        fontWeight = FontWeight.SemiBold,
                        color = CapAccentCyan
                    )
                }
                Slider(
                    value = boxW,
                    onValueChange = { w ->
                        if (!sizeUndoPushed) {
                            onBeginBoxResize()
                            sizeUndoPushed = true
                        }
                        onUpdateBoxSize(activeSegment.id, w, null)
                    },
                    onValueChangeFinished = { sizeUndoPushed = false },
                    valueRange = 0.28f..1.0f,
                    colors = SliderDefaults.colors(thumbColor = CapAccentCyan, activeTrackColor = CapAccentCyan),
                    modifier = Modifier.testTag("box_width_slider")
                )
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.SpaceBetween
                ) {
                    Text("Box height / line spacing", fontSize = 11.sp, color = CapTextSecondary)
                    Text(
                        "${(boxH * 100).roundToInt()}%",
                        fontFamily = JetBrainsMonoFontFamily,
                        fontSize = 11.sp,
                        fontWeight = FontWeight.SemiBold,
                        color = CapSelectionYellow
                    )
                }
                Slider(
                    value = boxH,
                    onValueChange = { h ->
                        if (!sizeUndoPushed) {
                            onBeginBoxResize()
                            sizeUndoPushed = true
                        }
                        onUpdateBoxSize(activeSegment.id, null, h)
                    },
                    onValueChangeFinished = { sizeUndoPushed = false },
                    valueRange = 0.6f..2.4f,
                    colors = SliderDefaults.colors(thumbColor = CapSelectionYellow, activeTrackColor = CapSelectionYellow),
                    modifier = Modifier.testTag("box_height_slider")
                )
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.spacedBy(8.dp)
                ) {
                    EffectPresetChip("Apply pos/size to all", false, Modifier.weight(1.4f)) {
                        onApplyBoxToAll(activeSegment.id)
                    }
                    EffectPresetChip("Reset size", false, Modifier.weight(1f)) {
                        onResetBoxSize(activeSegment.id)
                    }
                }
            }
        }

        // ---- 9. Drop Shadow (explicit None option) ----
        StyleEffectCard(
            title = "Shadow",
            statusText = if (style.shadow) "Soft" else "None",
            accentActive = style.shadow
        ) {
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.spacedBy(8.dp)
            ) {
                EffectPresetChip("None", !style.shadow, Modifier.weight(1f)) {
                    onUpdateStyle { it.copy(shadow = false) }
                }
                EffectPresetChip("Soft shadow", style.shadow, Modifier.weight(1f)) {
                    onUpdateStyle { it.copy(shadow = true) }
                }
            }
        }
        Spacer(Modifier.height(12.dp))
    }
}

@Composable
private fun StyleEffectCard(
    title: String,
    statusText: String,
    accentActive: Boolean = false,
    trailing: (@Composable () -> Unit)? = null,
    content: @Composable () -> Unit
) {
    Column(
        modifier = Modifier
            .fillMaxWidth()
            .clip(RoundedCornerShape(14.dp))
            .background(CapSurfaceElevated)
            .border(
                width = 1.dp,
                color = if (accentActive) CapAccentCyan.copy(alpha = 0.45f) else CapDivider,
                shape = RoundedCornerShape(14.dp)
            )
            .padding(horizontal = 12.dp, vertical = 10.dp),
        verticalArrangement = Arrangement.spacedBy(8.dp)
    ) {
        Row(
            modifier = Modifier.fillMaxWidth(),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.SpaceBetween
        ) {
            Row(
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(8.dp)
            ) {
                Text(title, fontSize = 13.sp, fontWeight = FontWeight.SemiBold, color = CapTextPrimary)
                Text(
                    text = statusText,
                    fontFamily = JetBrainsMonoFontFamily,
                    fontSize = 10.sp,
                    color = if (accentActive) CapAccentCyan else CapTextTimestamp,
                    modifier = Modifier
                        .clip(RoundedCornerShape(6.dp))
                        .background(CapBackground)
                        .padding(horizontal = 6.dp, vertical = 2.dp)
                )
            }
            trailing?.invoke()
        }
        content()
    }
}

@Composable
private fun EffectPresetChip(
    label: String,
    selected: Boolean,
    modifier: Modifier = Modifier,
    onClick: () -> Unit
) {
    Box(
        modifier = modifier
            .clip(RoundedCornerShape(10.dp))
            .background(if (selected) CapSelectionYellow else CapBackground)
            .border(1.dp, if (selected) CapSelectionYellow else CapDivider, RoundedCornerShape(10.dp))
            .clickable(onClick = onClick)
            .padding(vertical = 8.dp),
        contentAlignment = Alignment.Center
    ) {
        Text(
            text = label,
            fontSize = 11.sp,
            fontWeight = FontWeight.SemiBold,
            color = if (selected) CapBackground else CapTextSecondary,
            maxLines = 1,
            overflow = TextOverflow.Ellipsis
        )
    }
}

@Composable
private fun ColorMiniSwatchButton(
    colorHex: String,
    secondaryHex: String? = null,
    label: String,
    onClick: () -> Unit
) {
    Row(
        modifier = Modifier
            .clip(RoundedCornerShape(50))
            .background(CapBackground)
            .border(1.dp, CapDivider, RoundedCornerShape(50))
            .clickable(onClick = onClick)
            .padding(horizontal = 8.dp, vertical = 4.dp),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(5.dp)
    ) {
        Box(
            modifier = Modifier
                .size(14.dp)
                .clip(CircleShape)
                .then(
                    if (!secondaryHex.isNullOrBlank()) {
                        Modifier.background(
                            Brush.linearGradient(
                                listOf(parseHexColor(colorHex, Color.White), parseHexColor(secondaryHex, CapSelectionYellow))
                            )
                        )
                    } else {
                        Modifier.background(parseHexColor(colorHex, Color.Transparent))
                    }
                )
                .border(1.dp, Color.White.copy(alpha = 0.7f), CircleShape)
        )
        Text(label, fontSize = 10.sp, fontWeight = FontWeight.SemiBold, color = CapTextPrimary)
    }
}

@OptIn(ExperimentalLayoutApi::class)
@Composable
fun StudioMotionTab(
    currentAnimation: CaptionAnimation,
    currentDirection: com.example.data.model.CaptionAnimationDirection = com.example.data.model.CaptionAnimationDirection.DEFAULT,
    durationMs: Long,
    speedMultiplier: Float = 1f,
    currentEasingCurve: EasingCurve = EasingCurve(),
    activeSegment: Segment? = null,
    playbackMs: Long = 0L,
    onSelectAnimation: (CaptionAnimation, Long, com.example.data.model.CaptionAnimationDirection, Float) -> Unit,
    onUpdateEasingCurve: (EasingCurve) -> Unit = {},
    onSeekTo: (Long) -> Unit = {},
    onAddOrUpdateKeyframe: (segmentId: String, timeFraction: Float) -> String? = { _, _ -> null },
    onUpdateKeyframe: (segmentId: String, keyframeId: String, (CaptionKeyframe) -> CaptionKeyframe) -> Unit = { _, _, _ -> },
    onDeleteKeyframe: (segmentId: String, keyframeId: String) -> Unit = { _, _ -> },
    onClearKeyframes: (segmentId: String) -> Unit = {},
    onPreviewAnimation: () -> Unit,
    modifier: Modifier = Modifier
) {
    val isRightMode = currentDirection == com.example.data.model.CaptionAnimationDirection.RIGHT
    var subTab by remember { mutableIntStateOf(0) } // 0 = Motion, 1 = Cursive Pen, 2 = Graph, 3 = Keyframes
    var selectedKfId by remember(activeSegment?.id) {
        mutableStateOf(activeSegment?.keyframes?.firstOrNull()?.id)
    }

    LaunchedEffect(activeSegment?.keyframes) {
        val list = activeSegment?.keyframes.orEmpty()
        if (selectedKfId != null && list.none { it.id == selectedKfId }) {
            selectedKfId = list.firstOrNull()?.id
        } else if (selectedKfId == null && list.isNotEmpty()) {
            selectedKfId = list.first().id
        }
    }

    Column(
        modifier = modifier
            .fillMaxSize()
            .verticalScroll(rememberScrollState())
            .padding(horizontal = 14.dp, vertical = 10.dp),
        verticalArrangement = Arrangement.spacedBy(12.dp)
    ) {
        // ---- Top 4-Way Sub-Tab Switcher: Motion | Cursive Pen | Graph | Keyframes ----
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .clip(RoundedCornerShape(12.dp))
                .background(CapBackground)
                .border(1.dp, CapDivider, RoundedCornerShape(12.dp))
                .padding(3.dp),
            horizontalArrangement = Arrangement.spacedBy(3.dp)
        ) {
            listOf(
                Triple(0, "Motion", "motion_subtab_effects"),
                Triple(1, "Cursive Pen", "motion_subtab_cursive_pen"),
                Triple(2, "Graph", "motion_subtab_graph"),
                Triple(3, "Keys", "motion_subtab_keyframes")
            ).forEach { (idx, label, tag) ->
                val selected = subTab == idx
                val isCursiveActiveBadge = idx == 1 && currentAnimation == CaptionAnimation.CURSIVE_WRITE
                Box(
                    modifier = Modifier
                        .weight(if (idx == 1) 1.25f else 1f)
                        .clip(RoundedCornerShape(9.dp))
                        .background(
                            when {
                                selected -> CapSelectionYellow
                                isCursiveActiveBadge -> CapActiveSegment
                                else -> Color.Transparent
                            }
                        )
                        .clickable { subTab = idx }
                        .padding(vertical = 8.dp, horizontal = 2.dp)
                        .testTag(tag),
                    contentAlignment = Alignment.Center
                ) {
                    Text(
                        text = if (idx == 3 && (activeSegment?.keyframes?.isNotEmpty() == true)) {
                            "$label (${activeSegment.keyframes.size})"
                        } else if (isCursiveActiveBadge && !selected) {
                            "● $label"
                        } else label,
                        fontSize = 10.5.sp,
                        fontWeight = FontWeight.Bold,
                        color = when {
                            selected -> CapBackground
                            isCursiveActiveBadge -> CapAccentCyan
                            else -> CapTextSecondary
                        },
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis
                    )
                }
            }
        }

        if (subTab == 1) {
            // ---- DEDICATED CURSIVE PEN (HANDWRITING WRITE-ON) OPTION ----
            val cursiveEnabled = currentAnimation == CaptionAnimation.CURSIVE_WRITE
            Column(
                modifier = Modifier
                    .fillMaxWidth()
                    .clip(RoundedCornerShape(16.dp))
                    .background(CapSurfaceElevated)
                    .border(
                        width = if (cursiveEnabled) 1.5.dp else 1.dp,
                        color = if (cursiveEnabled) CapSelectionYellow else CapDivider,
                        shape = RoundedCornerShape(16.dp)
                    )
                    .padding(14.dp),
                verticalArrangement = Arrangement.spacedBy(12.dp)
            ) {
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.SpaceBetween
                ) {
                    Row(
                        modifier = Modifier.weight(1f),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(10.dp)
                    ) {
                        Box(
                            modifier = Modifier
                                .size(38.dp)
                                .clip(RoundedCornerShape(11.dp))
                                .background(if (cursiveEnabled) CapSelectionYellow else CapBackground)
                                .border(1.dp, if (cursiveEnabled) CapSelectionYellow else CapDivider, RoundedCornerShape(11.dp)),
                            contentAlignment = Alignment.Center
                        ) {
                            Icon(
                                imageVector = Icons.Outlined.Edit,
                                contentDescription = "Cursive pen write-on",
                                tint = if (cursiveEnabled) CapBackground else CapAccentCyan,
                                modifier = Modifier.size(20.dp)
                            )
                        }
                        Column(verticalArrangement = Arrangement.spacedBy(2.dp)) {
                            Text(
                                text = "Cursive Pen Write-On",
                                fontSize = 14.sp,
                                fontWeight = FontWeight.Bold,
                                color = CapTextPrimary
                            )
                            Text(
                                text = if (cursiveEnabled) "Active on captions • smooth ink sweep" else "Smooth handwriting ink reveal for any font",
                                fontSize = 11.sp,
                                color = if (cursiveEnabled) CapAccentCyan else CapTextTimestamp
                            )
                        }
                    }
                    Switch(
                        checked = cursiveEnabled,
                        onCheckedChange = { enabled ->
                            val targetAnim = if (enabled) CaptionAnimation.CURSIVE_WRITE else CaptionAnimation.NONE
                            onSelectAnimation(
                                targetAnim,
                                if (enabled && durationMs < 250L) 850L else durationMs,
                                currentDirection,
                                speedMultiplier
                            )
                        },
                        colors = SwitchDefaults.colors(
                            checkedThumbColor = CapBackground,
                            checkedTrackColor = CapSelectionYellow
                        ),
                        modifier = Modifier.testTag("cursive_pen_enable_switch")
                    )
                }

                Text(
                    text = "Works smoothly with cursive, script, Hindi & custom TTF/OTF fonts using a slanted feathered ink edge — with full top & bottom clearance so loops, matras, glow & outlines never clip.",
                    fontSize = 11.sp,
                    color = CapTextSecondary,
                    lineHeight = 15.sp
                )

                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.spacedBy(8.dp)
                ) {
                    Button(
                        onClick = {
                            onSelectAnimation(
                                CaptionAnimation.CURSIVE_WRITE,
                                if (durationMs < 250L) 850L else durationMs,
                                currentDirection,
                                speedMultiplier
                            )
                        },
                        shape = RoundedCornerShape(12.dp),
                        colors = ButtonDefaults.buttonColors(
                            containerColor = CapSelectionYellow,
                            contentColor = CapBackground
                        ),
                        modifier = Modifier
                            .weight(1f)
                            .testTag("cursive_pen_apply_button")
                    ) {
                        Icon(Icons.Rounded.PlayArrow, contentDescription = null, modifier = Modifier.size(16.dp))
                        Spacer(Modifier.width(4.dp))
                        Text(
                            if (cursiveEnabled) "Replay Line" else "Enable & Preview",
                            fontSize = 12.sp,
                            fontWeight = FontWeight.Bold
                        )
                    }
                    if (cursiveEnabled) {
                        OutlinedButton(
                            onClick = {
                                onSelectAnimation(CaptionAnimation.NONE, durationMs, currentDirection, speedMultiplier)
                            },
                            shape = RoundedCornerShape(12.dp),
                            border = BorderStroke(1.dp, CapDivider)
                        ) {
                            Text("Turn Off", fontSize = 12.sp, color = CapTextPrimary)
                        }
                    }
                }
            }

            // Pen write duration (1ms to 10s)
            Column(
                modifier = Modifier
                    .fillMaxWidth()
                    .clip(RoundedCornerShape(14.dp))
                    .background(CapSurfaceElevated)
                    .border(1.dp, CapDivider, RoundedCornerShape(14.dp))
                    .padding(12.dp),
                verticalArrangement = Arrangement.spacedBy(8.dp)
            ) {
                val formattedDur = if (durationMs >= 1000L) {
                    String.format(java.util.Locale.US, "%.1fs", durationMs / 1000f)
                } else {
                    "${durationMs}ms"
                }
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.SpaceBetween,
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Text("Pen writing duration", fontSize = 12.sp, color = CapTextSecondary)
                    Text(
                        formattedDur,
                        fontFamily = JetBrainsMonoFontFamily,
                        fontSize = 12.sp,
                        fontWeight = FontWeight.SemiBold,
                        color = CapAccentCyan
                    )
                }
                Slider(
                    value = durationMs.toFloat().coerceIn(50f, 10000f),
                    onValueChange = {
                        onSelectAnimation(
                            CaptionAnimation.CURSIVE_WRITE,
                            it.toLong().coerceIn(50L, 10000L),
                            currentDirection,
                            speedMultiplier
                        )
                    },
                    valueRange = 50f..10000f,
                    colors = SliderDefaults.colors(thumbColor = CapAccentCyan, activeTrackColor = CapAccentCyan),
                    modifier = Modifier.testTag("cursive_pen_duration_slider")
                )
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.spacedBy(6.dp)
                ) {
                    listOf(400L to "Fast", 850L to "Normal", 1600L to "Slow", 3000L to "Poem").forEach { (ms, label) ->
                        val active = abs(durationMs - ms) <= 120L
                        Box(
                            modifier = Modifier
                                .weight(1f)
                                .clip(RoundedCornerShape(8.dp))
                                .background(if (active) CapAccentCyan else CapBackground)
                                .border(1.dp, if (active) CapAccentCyan else CapDivider, RoundedCornerShape(8.dp))
                                .clickable {
                                    onSelectAnimation(CaptionAnimation.CURSIVE_WRITE, ms, currentDirection, speedMultiplier)
                                }
                                .padding(vertical = 7.dp),
                            contentAlignment = Alignment.Center
                        ) {
                            Text(
                                text = label,
                                fontSize = 10.sp,
                                fontWeight = FontWeight.SemiBold,
                                color = if (active) CapBackground else CapTextSecondary
                            )
                        }
                    }
                }
            }

            // Tip card connecting with the double-tap timeline slider
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .clip(RoundedCornerShape(12.dp))
                    .background(CapBackground)
                    .border(1.dp, CapAccentCyan.copy(alpha = 0.35f), RoundedCornerShape(12.dp))
                    .padding(11.dp),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(8.dp)
            ) {
                Icon(Icons.Rounded.Timeline, contentDescription = null, tint = CapAccentCyan, modifier = Modifier.size(16.dp))
                Text(
                    text = "Tip: Double-tap any line on the timeline to set the exact point where Cursive Pen finishes writing and stays static.",
                    fontSize = 10.5.sp,
                    color = CapTextSecondary,
                    lineHeight = 14.sp
                )
            }

            Spacer(Modifier.height(10.dp))
            return@Column
        }

        if (subTab == 2) {
            // ---- MOTION GRAPH (CUBIC BEZIER) EDITOR ----
            EasingGraphEditor(
                curve = currentEasingCurve,
                onCurveChange = onUpdateEasingCurve,
                onPreviewLine = onPreviewAnimation
            )
            Spacer(Modifier.height(10.dp))
            return@Column
        }

        if (subTab == 3) {
            // ---- KEYFRAME EDITOR ----
            val seg = activeSegment
            if (seg == null) {
                Box(
                    modifier = Modifier
                        .fillMaxWidth()
                        .clip(RoundedCornerShape(14.dp))
                        .background(CapSurfaceElevated)
                        .border(1.dp, CapDivider, RoundedCornerShape(14.dp))
                        .padding(20.dp),
                    contentAlignment = Alignment.Center
                ) {
                    Text(
                        text = "Select or move the playhead onto a caption line to add keyframes.",
                        fontSize = 12.sp,
                        color = CapTextSecondary,
                        textAlign = TextAlign.Center
                    )
                }
                return@Column
            }

            val segSpan = (seg.end - seg.start).coerceAtLeast(1L).toFloat()
            val playheadFrac = ((playbackMs - seg.start) / segSpan).coerceIn(0f, 1f)
            val kfs = seg.keyframes.sortedBy { it.timeFraction }
            val activeKf = kfs.firstOrNull { it.id == selectedKfId }

            Column(
                modifier = Modifier
                    .fillMaxWidth()
                    .clip(RoundedCornerShape(14.dp))
                    .background(CapSurfaceElevated)
                    .border(1.dp, CapDivider, RoundedCornerShape(14.dp))
                    .padding(12.dp),
                verticalArrangement = Arrangement.spacedBy(10.dp)
            ) {
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.SpaceBetween
                ) {
                    Column(modifier = Modifier.weight(1f)) {
                        Text(
                            text = seg.words.joinToString(" ") { it.visibleText },
                            fontSize = 12.sp,
                            fontWeight = FontWeight.Bold,
                            color = CapTextPrimary,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis
                        )
                        Text(
                            text = "Playhead ${(playheadFrac * 100).toInt()}% • ${kfs.size} keyframe${if (kfs.size == 1) "" else "s"}",
                            fontFamily = JetBrainsMonoFontFamily,
                            fontSize = 10.sp,
                            color = CapAccentCyan
                        )
                    }

                    Row(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                        Row(
                            modifier = Modifier
                                .clip(RoundedCornerShape(50))
                                .background(CapSelectionYellow)
                                .clickable {
                                    val id = onAddOrUpdateKeyframe(seg.id, playheadFrac)
                                    if (id != null) selectedKfId = id
                                }
                                .padding(horizontal = 10.dp, vertical = 6.dp)
                                .testTag("add_keyframe_button"),
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(3.dp)
                        ) {
                            Icon(Icons.Rounded.Add, contentDescription = null, tint = CapBackground, modifier = Modifier.size(14.dp))
                            Text("Add ◆", fontSize = 11.sp, fontWeight = FontWeight.Bold, color = CapBackground)
                        }
                        Row(
                            modifier = Modifier
                                .clip(RoundedCornerShape(50))
                                .background(CapChip)
                                .border(1.dp, CapAccentCyan.copy(alpha = 0.6f), RoundedCornerShape(50))
                                .clickable(onClick = onPreviewAnimation)
                                .padding(horizontal = 9.dp, vertical = 6.dp)
                                .testTag("preview_keyframes_button"),
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(2.dp)
                        ) {
                            Icon(Icons.Rounded.PlayArrow, contentDescription = null, tint = CapAccentCyan, modifier = Modifier.size(15.dp))
                            Text("Play", fontSize = 11.sp, fontWeight = FontWeight.Bold, color = CapAccentCyan)
                        }
                    }
                }

                // Visual keyframe diamond track
                Canvas(
                    modifier = Modifier
                        .fillMaxWidth()
                        .height(34.dp)
                        .clip(RoundedCornerShape(8.dp))
                        .background(CapBackground)
                        .border(1.dp, CapDivider, RoundedCornerShape(8.dp))
                ) {
                    val pad = 14.dp.toPx()
                    val trackW = (size.width - pad * 2f).coerceAtLeast(1f)
                    val cy = size.height / 2f
                    drawLine(
                        color = CapDivider,
                        start = Offset(pad, cy),
                        end = Offset(pad + trackW, cy),
                        strokeWidth = 3f
                    )
                    // Playhead marker
                    val px = pad + trackW * playheadFrac
                    drawLine(
                        color = CapAccentCyan,
                        start = Offset(px, 4.dp.toPx()),
                        end = Offset(px, size.height - 4.dp.toPx()),
                        strokeWidth = 2.dp.toPx()
                    )
                    // Diamond keyframe markers
                    kfs.forEach { kf ->
                        val kx = pad + trackW * kf.timeFraction.coerceIn(0f, 1f)
                        val r = if (kf.id == selectedKfId) 8.dp.toPx() else 6.dp.toPx()
                        val dPath = Path().apply {
                            moveTo(kx, cy - r)
                            lineTo(kx + r, cy)
                            lineTo(kx, cy + r)
                            lineTo(kx - r, cy)
                            close()
                        }
                        drawPath(
                            dPath,
                            color = if (kf.id == selectedKfId) CapSelectionYellow else CapAccentCyan
                        )
                    }
                }

                if (kfs.isNotEmpty()) {
                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .horizontalScroll(rememberScrollState()),
                        horizontalArrangement = Arrangement.spacedBy(6.dp),
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        kfs.forEachIndexed { idx, kf ->
                            val isSel = kf.id == selectedKfId
                            Box(
                                modifier = Modifier
                                    .clip(RoundedCornerShape(8.dp))
                                    .background(if (isSel) CapActiveSegment else CapBackground)
                                    .border(1.dp, if (isSel) CapSelectionYellow else CapDivider, RoundedCornerShape(8.dp))
                                    .clickable {
                                        selectedKfId = kf.id
                                        onSeekTo(seg.start + (segSpan * kf.timeFraction).toLong())
                                    }
                                    .padding(horizontal = 9.dp, vertical = 5.dp)
                            ) {
                                Text(
                                    text = "◆ #${idx + 1} (${(kf.timeFraction * 100).toInt()}%)",
                                    fontFamily = JetBrainsMonoFontFamily,
                                    fontSize = 10.sp,
                                    fontWeight = if (isSel) FontWeight.Bold else FontWeight.Medium,
                                    color = if (isSel) CapSelectionYellow else CapTextSecondary
                                )
                            }
                        }
                        Box(
                            modifier = Modifier
                                .clip(RoundedCornerShape(8.dp))
                                .background(CapDanger.copy(alpha = 0.14f))
                                .border(1.dp, CapDanger.copy(alpha = 0.45f), RoundedCornerShape(8.dp))
                                .clickable {
                                    onClearKeyframes(seg.id)
                                    selectedKfId = null
                                }
                                .padding(horizontal = 8.dp, vertical = 5.dp)
                        ) {
                            Text("Clear", fontSize = 10.sp, fontWeight = FontWeight.SemiBold, color = CapDanger)
                        }
                    }
                }

                if (activeKf != null) {
                    val kf = activeKf
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.SpaceBetween,
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Text(
                            text = "Edit keyframe (${(kf.timeFraction * 100).toInt()}%)",
                            fontSize = 11.sp,
                            fontWeight = FontWeight.Bold,
                            color = CapSelectionYellow
                        )
                        Row(
                            modifier = Modifier
                                .clip(RoundedCornerShape(8.dp))
                                .background(CapDanger.copy(alpha = 0.14f))
                                .clickable {
                                    onDeleteKeyframe(seg.id, kf.id)
                                }
                                .padding(horizontal = 8.dp, vertical = 4.dp),
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(3.dp)
                        ) {
                            Icon(Icons.Rounded.DeleteOutline, contentDescription = "Delete keyframe", tint = CapDanger, modifier = Modifier.size(13.dp))
                            Text("Delete", fontSize = 10.sp, color = CapDanger, fontWeight = FontWeight.SemiBold)
                        }
                    }

                    KeyframeSliderRow("Move X", "${(kf.offsetX * 100).toInt()}%", kf.offsetX, -0.40f..0.40f) { v ->
                        onUpdateKeyframe(seg.id, kf.id) { it.copy(offsetX = v) }
                    }
                    KeyframeSliderRow("Move Y", "${(kf.offsetY * 100).toInt()}%", kf.offsetY, -0.42f..0.42f) { v ->
                        onUpdateKeyframe(seg.id, kf.id) { it.copy(offsetY = v) }
                    }
                    KeyframeSliderRow("Scale", String.format(java.util.Locale.US, "%.2fx", kf.scale), kf.scale, 0.4f..2.2f) { v ->
                        onUpdateKeyframe(seg.id, kf.id) { it.copy(scale = v) }
                    }
                    KeyframeSliderRow("Rotate", "${kf.rotationDeg.toInt()}°", kf.rotationDeg, -180f..180f) { v ->
                        onUpdateKeyframe(seg.id, kf.id) { it.copy(rotationDeg = v) }
                    }
                    KeyframeSliderRow("Opacity", "${(kf.alpha * 100).toInt()}%", kf.alpha, 0f..1f) { v ->
                        onUpdateKeyframe(seg.id, kf.id) { it.copy(alpha = v) }
                    }
                } else {
                    Text(
                        text = "Tip: Move the playhead to 0%, tap Add ◆, then move to 100%, tap Add ◆ and adjust Move X/Y, Scale or Rotate!",
                        fontSize = 11.sp,
                        color = CapTextTimestamp,
                        lineHeight = 15.sp
                    )
                }
            }
            Spacer(Modifier.height(10.dp))
            return@Column
        }

        // ---- SUB-TAB 0: WORD-BY-WORD MOTION EFFECTS ----
        Row(
            modifier = Modifier.fillMaxWidth(),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.SpaceBetween
        ) {
            Column {
                Text("Word-by-word motion", fontWeight = FontWeight.SemiBold, fontSize = 14.sp, color = CapTextPrimary)
                Text(
                    if (isRightMode) "Every animation flows smooth → right" else "Auto-plays line when selected",
                    fontSize = 11.sp,
                    color = if (isRightMode) CapAccentCyan else CapTextTimestamp
                )
            }
            Row(
                modifier = Modifier
                    .clip(RoundedCornerShape(50))
                    .background(CapSelectionYellow)
                    .clickable(onClick = onPreviewAnimation)
                    .padding(horizontal = 10.dp, vertical = 6.dp)
                    .testTag("preview_animation_button"),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(4.dp)
            ) {
                Icon(Icons.Rounded.PlayArrow, contentDescription = null, tint = CapBackground, modifier = Modifier.size(16.dp))
                Text("Play Line", fontSize = 11.sp, fontWeight = FontWeight.Bold, color = CapBackground)
            }
        }

        // Quick shortcut cards to Cursive Pen & Motion Graph
        Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.spacedBy(8.dp)
        ) {
            val isCursiveActive = currentAnimation == CaptionAnimation.CURSIVE_WRITE
            Row(
                modifier = Modifier
                    .weight(1f)
                    .clip(RoundedCornerShape(10.dp))
                    .background(if (isCursiveActive) CapActiveSegment else CapBackground)
                    .border(
                        1.dp,
                        if (isCursiveActive) CapSelectionYellow else CapDivider,
                        RoundedCornerShape(10.dp)
                    )
                    .clickable { subTab = 1 }
                    .padding(horizontal = 9.dp, vertical = 7.dp),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(5.dp)
            ) {
                Icon(Icons.Outlined.Edit, contentDescription = null, tint = CapSelectionYellow, modifier = Modifier.size(14.dp))
                Text(
                    text = if (isCursiveActive) "Cursive Pen: ON" else "Cursive Pen →",
                    fontSize = 10.sp,
                    fontWeight = FontWeight.Bold,
                    color = if (isCursiveActive) CapSelectionYellow else CapTextPrimary,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis
                )
            }
            Row(
                modifier = Modifier
                    .weight(1f)
                    .clip(RoundedCornerShape(10.dp))
                    .background(CapBackground)
                    .border(1.dp, CapAccentCyan.copy(alpha = 0.45f), RoundedCornerShape(10.dp))
                    .clickable { subTab = 2 }
                    .padding(horizontal = 9.dp, vertical = 7.dp),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(5.dp)
            ) {
                Icon(Icons.Rounded.Timeline, contentDescription = null, tint = CapAccentCyan, modifier = Modifier.size(14.dp))
                Text(
                    text = currentEasingCurve.presetName,
                    fontSize = 10.sp,
                    fontWeight = FontWeight.SemiBold,
                    color = CapTextPrimary,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis
                )
            }
        }

        // ---- Direction Mode Toggle: Classic | Right → (applies to every animation!) ----
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .clip(RoundedCornerShape(12.dp))
                .background(CapBackground)
                .border(1.dp, CapDivider, RoundedCornerShape(12.dp))
                .padding(4.dp),
            horizontalArrangement = Arrangement.spacedBy(6.dp)
        ) {
            com.example.data.model.CaptionAnimationDirection.entries.forEach { dir ->
                val selected = currentDirection == dir
                Column(
                    modifier = Modifier
                        .weight(1f)
                        .clip(RoundedCornerShape(9.dp))
                        .background(if (selected) CapSelectionYellow else Color.Transparent)
                        .clickable { onSelectAnimation(currentAnimation, durationMs, dir, speedMultiplier) }
                        .padding(vertical = 8.dp, horizontal = 8.dp)
                        .testTag("motion_dir_${dir.name.lowercase()}"),
                    horizontalAlignment = Alignment.CenterHorizontally
                ) {
                    Text(
                        text = dir.displayName,
                        fontSize = 12.sp,
                        fontWeight = FontWeight.Bold,
                        color = if (selected) CapBackground else CapTextPrimary
                    )
                    Text(
                        text = dir.subtitle,
                        fontSize = 9.sp,
                        color = if (selected) CapBackground.copy(alpha = 0.78f) else CapTextTimestamp,
                        maxLines = 1
                    )
                }
            }
        }

        FlowRow(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.spacedBy(8.dp),
            verticalArrangement = Arrangement.spacedBy(8.dp),
            maxItemsInEachRow = 3
        ) {
            CaptionAnimation.entries.filter { it != CaptionAnimation.CURSIVE_WRITE }.forEach { anim ->
                val selected = currentAnimation == anim
                val cardTitle = if (isRightMode && anim != CaptionAnimation.NONE) {
                    "${anim.displayName} →"
                } else {
                    anim.displayName
                }
                Column(
                    modifier = Modifier
                        .weight(1f)
                        .clip(RoundedCornerShape(12.dp))
                        .background(if (selected) CapActiveSegment else CapSurfaceElevated)
                        .border(
                            width = if (selected) 1.5.dp else 1.dp,
                            color = if (selected) CapAccentCyan else CapDivider,
                            shape = RoundedCornerShape(12.dp)
                        )
                        .clickable { onSelectAnimation(anim, durationMs, currentDirection, speedMultiplier) }
                        .padding(horizontal = 8.dp, vertical = 10.dp),
                    horizontalAlignment = Alignment.CenterHorizontally,
                    verticalArrangement = Arrangement.spacedBy(2.dp)
                ) {
                    Text(
                        cardTitle,
                        fontSize = 11.sp,
                        fontWeight = FontWeight.SemiBold,
                        color = if (selected) CapAccentCyan else CapTextPrimary,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis
                    )
                    Text(
                        if (isRightMode && anim != CaptionAnimation.NONE) "Word → right glide" else anim.subtitle,
                        fontSize = 9.sp,
                        color = CapTextTimestamp,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis
                    )
                }
            }
        }

        // ---- Motion Duration (1ms to 10.0s) ----
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .clip(RoundedCornerShape(14.dp))
                .background(CapSurfaceElevated)
                .border(1.dp, CapDivider, RoundedCornerShape(14.dp))
                .padding(12.dp),
            verticalArrangement = Arrangement.spacedBy(8.dp)
        ) {
            val formattedDuration = if (durationMs >= 1000L) {
                val secs = durationMs / 1000f
                if (durationMs % 1000L == 0L) "${durationMs / 1000L}.0s"
                else String.format(java.util.Locale.US, "%.1fs", secs)
            } else {
                "${durationMs}ms"
            }
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically
            ) {
                Text("Smooth duration (1ms–10s)", fontSize = 12.sp, color = CapTextSecondary)
                Text(
                    formattedDuration,
                    fontFamily = JetBrainsMonoFontFamily,
                    fontSize = 12.sp,
                    color = CapAccentCyan,
                    fontWeight = FontWeight.SemiBold
                )
            }
            Slider(
                value = durationMs.toFloat().coerceIn(1f, 10000f),
                onValueChange = { onSelectAnimation(currentAnimation, it.toLong().coerceIn(1L, 10000L), currentDirection, speedMultiplier) },
                valueRange = 1f..10000f,
                colors = SliderDefaults.colors(thumbColor = CapAccentCyan, activeTrackColor = CapAccentCyan),
                modifier = Modifier.testTag("motion_duration_slider")
            )
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.spacedBy(5.dp)
            ) {
                listOf(1L to "1ms", 100L to "100ms", 400L to "0.4s", 1200L to "1.2s", 3000L to "3s", 10000L to "10s").forEach { (ms, label) ->
                    val active = kotlin.math.abs(durationMs - ms) <= (if (ms < 100L) 10L else 120L)
                    Box(
                        modifier = Modifier
                            .weight(1f)
                            .clip(RoundedCornerShape(8.dp))
                            .background(if (active) CapAccentCyan else CapBackground)
                            .border(1.dp, if (active) CapAccentCyan else CapDivider, RoundedCornerShape(8.dp))
                            .clickable { onSelectAnimation(currentAnimation, ms, currentDirection, speedMultiplier) }
                            .padding(vertical = 6.dp),
                        contentAlignment = Alignment.Center
                    ) {
                        Text(
                            text = label,
                            fontFamily = JetBrainsMonoFontFamily,
                            fontSize = 9.sp,
                            fontWeight = FontWeight.SemiBold,
                            color = if (active) CapBackground else CapTextSecondary
                        )
                    }
                }
            }
        }

        // ---- Animation Speed Multiplier (0.25x to 4.0x) ----
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .clip(RoundedCornerShape(14.dp))
                .background(CapSurfaceElevated)
                .border(1.dp, CapDivider, RoundedCornerShape(14.dp))
                .padding(12.dp),
            verticalArrangement = Arrangement.spacedBy(8.dp)
        ) {
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically
            ) {
                Text("Animation speed", fontSize = 12.sp, color = CapTextSecondary)
                Text(
                    String.format(java.util.Locale.US, "%.2fx", speedMultiplier),
                    fontFamily = JetBrainsMonoFontFamily,
                    fontSize = 12.sp,
                    color = CapSelectionYellow,
                    fontWeight = FontWeight.SemiBold
                )
            }
            Slider(
                value = speedMultiplier.coerceIn(0.25f, 4.0f),
                onValueChange = { raw ->
                    val rounded = (kotlin.math.round(raw * 20f) / 20f).coerceIn(0.25f, 4.0f)
                    onSelectAnimation(currentAnimation, durationMs, currentDirection, rounded)
                },
                valueRange = 0.25f..4.0f,
                colors = SliderDefaults.colors(thumbColor = CapSelectionYellow, activeTrackColor = CapSelectionYellow),
                modifier = Modifier.testTag("motion_speed_slider")
            )
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.spacedBy(5.dp)
            ) {
                listOf(0.25f to "0.25x", 0.5f to "0.5x", 1.0f to "1x", 1.5f to "1.5x", 2.0f to "2x", 4.0f to "4x").forEach { (spd, label) ->
                    val active = abs(speedMultiplier - spd) < 0.08f
                    Box(
                        modifier = Modifier
                            .weight(1f)
                            .clip(RoundedCornerShape(8.dp))
                            .background(if (active) CapSelectionYellow else CapBackground)
                            .border(1.dp, if (active) CapSelectionYellow else CapDivider, RoundedCornerShape(8.dp))
                            .clickable { onSelectAnimation(currentAnimation, durationMs, currentDirection, spd) }
                            .padding(vertical = 6.dp),
                        contentAlignment = Alignment.Center
                    ) {
                        Text(
                            text = label,
                            fontFamily = JetBrainsMonoFontFamily,
                            fontSize = 9.sp,
                            fontWeight = FontWeight.SemiBold,
                            color = if (active) CapBackground else CapTextSecondary
                        )
                    }
                }
            }
        }
        Spacer(Modifier.height(10.dp))
    }
}

@Composable
private fun KeyframeSliderRow(
    label: String,
    valueText: String,
    value: Float,
    range: ClosedFloatingPointRange<Float>,
    onValueChange: (Float) -> Unit
) {
    Column(verticalArrangement = Arrangement.spacedBy(1.dp)) {
        Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.SpaceBetween
        ) {
            Text(label, fontSize = 11.sp, color = CapTextSecondary)
            Text(
                valueText,
                fontFamily = JetBrainsMonoFontFamily,
                fontSize = 11.sp,
                fontWeight = FontWeight.SemiBold,
                color = CapAccentCyan
            )
        }
        Slider(
            value = value.coerceIn(range.start, range.endInclusive),
            onValueChange = onValueChange,
            valueRange = range,
            colors = SliderDefaults.colors(thumbColor = CapSelectionYellow, activeTrackColor = CapSelectionYellow)
        )
    }
}

@Composable
fun StudioRotateTab(
    rotationDeg: Float,
    rotationLocked: Boolean,
    positionPreset: CaptionPosition,
    onBeginRotate: () -> Unit,
    onChangeRotation: (Float) -> Unit,
    onSnapRotation: (Float) -> Unit,
    onToggleLock: () -> Unit,
    onResetRotation: () -> Unit,
    onSelectPosition: (CaptionPosition) -> Unit,
    modifier: Modifier = Modifier
) {
    val (_, isCardinal) = snapRotationAngle(rotationDeg, thresholdDeg = 0.6f)

    Column(
        modifier = modifier
            .fillMaxSize()
            .verticalScroll(rememberScrollState())
            .padding(horizontal = 14.dp, vertical = 10.dp),
        verticalArrangement = Arrangement.spacedBy(12.dp)
    ) {
        // ---- Angle Verification & Lock Card ----
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .clip(RoundedCornerShape(16.dp))
                .background(CapSurfaceElevated)
                .border(
                    width = 1.5.dp,
                    color = when {
                        rotationLocked -> CapAccentCyan
                        isCardinal -> CapSuccess.copy(alpha = 0.7f)
                        else -> CapSelectionYellow.copy(alpha = 0.65f)
                    },
                    shape = RoundedCornerShape(16.dp)
                )
                .padding(14.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.SpaceBetween
        ) {
            Column(verticalArrangement = Arrangement.spacedBy(3.dp)) {
                Text(
                    text = "${if (rotationDeg > 0.4f) "+" else ""}${rotationDeg.roundToInt()}°",
                    fontFamily = JetBrainsMonoFontFamily,
                    fontSize = 26.sp,
                    fontWeight = FontWeight.Bold,
                    color = if (rotationLocked) CapAccentCyan else CapTextPrimary
                )
                Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(4.dp)) {
                    Icon(
                        imageVector = if (rotationLocked) Icons.Rounded.Lock else Icons.Rounded.CheckCircle,
                        contentDescription = null,
                        tint = if (rotationLocked) CapAccentCyan else if (isCardinal) CapSuccess else CapSelectionYellow,
                        modifier = Modifier.size(14.dp)
                    )
                    Text(
                        text = when {
                            rotationLocked -> "Angle locked & fixed"
                            abs(rotationDeg) <= 0.6f -> "Level (0° aligned)"
                            isCardinal -> "Snapped cleanly"
                            else -> "Custom angle (verify on video)"
                        },
                        fontSize = 11.sp,
                        color = CapTextSecondary
                    )
                }
            }

            Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                Button(
                    onClick = onToggleLock,
                    shape = RoundedCornerShape(12.dp),
                    colors = ButtonDefaults.buttonColors(
                        containerColor = if (rotationLocked) CapAccentCyan else CapSelectionYellow,
                        contentColor = CapBackground
                    ),
                    modifier = Modifier.testTag("lock_rotation_button")
                ) {
                    Icon(
                        imageVector = if (rotationLocked) Icons.Rounded.LockOpen else Icons.Rounded.Lock,
                        contentDescription = null,
                        modifier = Modifier.size(16.dp)
                    )
                    Spacer(Modifier.width(4.dp))
                    Text(if (rotationLocked) "Unlock" else "Fix & Lock", fontSize = 12.sp, fontWeight = FontWeight.Bold)
                }
            }
        }

        // ---- Rotation Slider ----
        Column(modifier = Modifier.fillMaxWidth()) {
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically
            ) {
                Text("Fine rotate (-180° to +180°)", fontSize = 12.sp, color = CapTextSecondary)
                Row(
                    modifier = Modifier
                        .clip(RoundedCornerShape(8.dp))
                        .clickable(onClick = onResetRotation)
                        .padding(horizontal = 8.dp, vertical = 4.dp),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(4.dp)
                ) {
                    Icon(Icons.Rounded.Refresh, contentDescription = "Reset rotation", tint = CapTextSecondary, modifier = Modifier.size(14.dp))
                    Text("Reset 0°", fontSize = 11.sp, color = CapTextSecondary)
                }
            }
            var sliderUndoPushed by remember { mutableStateOf(false) }
            Slider(
                value = rotationDeg.coerceIn(-180f, 180f),
                enabled = !rotationLocked,
                onValueChange = { raw ->
                    if (!sliderUndoPushed) {
                        onBeginRotate()
                        sliderUndoPushed = true
                    }
                    val (snapped, _) = snapRotationAngle(raw, thresholdDeg = 2.5f)
                    onChangeRotation(snapped)
                },
                onValueChangeFinished = { sliderUndoPushed = false },
                valueRange = -180f..180f,
                colors = SliderDefaults.colors(
                    thumbColor = CapSelectionYellow,
                    activeTrackColor = CapSelectionYellow,
                    disabledThumbColor = CapAccentCyan,
                    disabledActiveTrackColor = CapAccentCyan.copy(alpha = 0.5f)
                )
            )
        }

        // ---- Quick Angle Snap Presets ----
        Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.spacedBy(8.dp)
        ) {
            listOf(-90f, -45f, 0f, 45f, 90f).forEach { deg ->
                val isMatch = abs(rotationDeg - deg) <= 0.6f
                Box(
                    modifier = Modifier
                        .weight(1f)
                        .clip(RoundedCornerShape(10.dp))
                        .background(if (isMatch) CapAccentCyan else CapSurfaceElevated)
                        .border(1.dp, if (isMatch) CapAccentCyan else CapDivider, RoundedCornerShape(10.dp))
                        .clickable(enabled = !rotationLocked) {
                            onBeginRotate()
                            onSnapRotation(deg)
                        }
                        .padding(vertical = 10.dp),
                    contentAlignment = Alignment.Center
                ) {
                    Text(
                        text = "${if (deg > 0) "+" else ""}${deg.toInt()}°",
                        fontFamily = JetBrainsMonoFontFamily,
                        fontSize = 12.sp,
                        fontWeight = FontWeight.SemiBold,
                        color = when {
                            isMatch -> CapBackground
                            rotationLocked -> CapTextDisabled
                            else -> CapTextPrimary
                        }
                    )
                }
            }
        }

        // ---- Position Presets ----
        Text("Vertical position", fontSize = 12.sp, color = CapTextSecondary)
        Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.spacedBy(8.dp)
        ) {
            listOf(CaptionPosition.TOP, CaptionPosition.MIDDLE, CaptionPosition.BOTTOM).forEach { pos ->
                val active = positionPreset == pos
                Box(
                    modifier = Modifier
                        .weight(1f)
                        .clip(RoundedCornerShape(10.dp))
                        .background(if (active) CapActiveSegment else CapSurfaceElevated)
                        .border(1.dp, if (active) CapSelectionYellow else CapDivider, RoundedCornerShape(10.dp))
                        .clickable { onSelectPosition(pos) }
                        .padding(vertical = 10.dp),
                    contentAlignment = Alignment.Center
                ) {
                    Text(
                        pos.displayName,
                        fontSize = 12.sp,
                        fontWeight = FontWeight.SemiBold,
                        color = if (active) CapSelectionYellow else CapTextPrimary
                    )
                }
            }
        }
        Spacer(Modifier.height(8.dp))
    }
}

@Composable
private fun QuickStudioPill(
    icon: ImageVector,
    label: String,
    tint: Color,
    onClick: () -> Unit,
    testTag: String
) {
    Row(
        modifier = Modifier
            .clip(RoundedCornerShape(50))
            .background(CapSurfaceElevated)
            .border(1.dp, CapDivider, RoundedCornerShape(50))
            .clickable(onClick = onClick)
            .padding(horizontal = 12.dp, vertical = 8.dp)
            .testTag(testTag),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(5.dp)
    ) {
        Icon(icon, contentDescription = null, tint = tint, modifier = Modifier.size(16.dp))
        Text(label, fontSize = 12.sp, fontWeight = FontWeight.SemiBold, color = CapTextPrimary)
    }
}

@Composable
private fun ScopeTabButton(
    label: String,
    selected: Boolean,
    modifier: Modifier = Modifier,
    onClick: () -> Unit
) {
    Box(
        modifier = modifier
            .clip(RoundedCornerShape(9.dp))
            .background(if (selected) CapActiveSegment else Color.Transparent)
            .clickable(onClick = onClick)
            .padding(vertical = 8.dp),
        contentAlignment = Alignment.Center
    ) {
        Text(
            label,
            fontSize = 12.sp,
            fontWeight = FontWeight.SemiBold,
            color = if (selected) CapSelectionYellow else CapTextSecondary
        )
    }
}

@Composable
private fun StyleToggleButton(
    icon: ImageVector,
    label: String,
    active: Boolean,
    onClick: () -> Unit
) {
    Box(
        modifier = Modifier
            .size(44.dp)
            .clip(RoundedCornerShape(12.dp))
            .background(if (active) CapSelectionYellow else CapSurfaceElevated)
            .border(1.dp, if (active) CapSelectionYellow else CapDivider, RoundedCornerShape(12.dp))
            .clickable(onClick = onClick),
        contentAlignment = Alignment.Center
    ) {
        Icon(icon, contentDescription = label, tint = if (active) CapBackground else CapTextPrimary, modifier = Modifier.size(20.dp))
    }
}

@Composable
private fun ColorActionCard(
    label: String,
    colorHex: String,
    secondaryHex: String? = null,
    modifier: Modifier = Modifier,
    onClick: () -> Unit
) {
    Row(
        modifier = modifier
            .clip(RoundedCornerShape(12.dp))
            .background(CapSurfaceElevated)
            .border(1.dp, CapDivider, RoundedCornerShape(12.dp))
            .clickable(onClick = onClick)
            .padding(horizontal = 10.dp, vertical = 10.dp),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(8.dp)
    ) {
        Box(
            modifier = Modifier
                .size(20.dp)
                .clip(CircleShape)
                .then(
                    if (!secondaryHex.isNullOrBlank()) {
                        Modifier.background(
                            Brush.linearGradient(
                                listOf(parseHexColor(colorHex, Color.White), parseHexColor(secondaryHex, CapSelectionYellow))
                            )
                        )
                    } else {
                        Modifier.background(parseHexColor(colorHex, Color.White))
                    }
                )
                .border(1.dp, Color.White.copy(alpha = 0.6f), CircleShape)
        )
        Text(label, fontSize = 11.sp, color = CapTextPrimary, fontWeight = FontWeight.Medium, maxLines = 1)
    }
}
