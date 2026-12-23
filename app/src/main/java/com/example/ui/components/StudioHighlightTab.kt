package com.example.ui.components

import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.outlined.Add
import androidx.compose.material.icons.outlined.FormatBold
import androidx.compose.material.icons.outlined.FormatItalic
import androidx.compose.material.icons.outlined.FormatUnderlined
import androidx.compose.material.icons.rounded.AutoFixHigh
import androidx.compose.material.icons.rounded.BookmarkAdd
import androidx.compose.material.icons.rounded.Check
import androidx.compose.material.icons.rounded.Clear
import androidx.compose.material.icons.rounded.Close
import androidx.compose.material.icons.rounded.Refresh
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.Icon
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.OutlinedTextFieldDefaults
import androidx.compose.material3.Slider
import androidx.compose.material3.SliderDefaults
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.example.data.model.CaptionAnimation
import com.example.data.model.CustomFont
import com.example.data.model.HighlightPreset
import com.example.data.model.Project
import com.example.data.model.Segment
import com.example.data.model.Style
import com.example.data.model.Word
import com.example.data.model.formatTimestampDetailed
import com.example.data.model.parseHexColor
import com.example.media.FontManager
import com.example.ui.theme.CapAccentCyan
import com.example.ui.theme.CapActiveSegment
import com.example.ui.theme.CapBackground
import com.example.ui.theme.CapChip
import com.example.ui.theme.CapDanger
import com.example.ui.theme.CapDivider
import com.example.ui.theme.CapSelectionYellow
import com.example.ui.theme.CapSurfaceElevated
import com.example.ui.theme.CapTextPrimary
import com.example.ui.theme.CapTextSecondary
import com.example.ui.theme.CapTextTimestamp
import com.example.ui.theme.JetBrainsMonoFontFamily
import kotlin.math.roundToInt

private data class HighlightDesignPreset(
    val id: String,
    val label: String,
    val previewColor: Color,
    val previewBg: Color? = null,
    val transform: (Style) -> Style
)

private val highlightPresets = listOf(
    HighlightDesignPreset(
        id = "amber_pop",
        label = "Amber Pop",
        previewColor = Color(0xFFFFC233)
    ) { st ->
        st.copy(
            textColor = "#FFFFC233",
            gradientStart = null,
            gradientEnd = null,
            bold = true,
            glow = true,
            glowColor = "#FFFFC233",
            glowIntensity = 0.65f,
            boxColor = null,
            boxBorderWidth = 0f,
            outlineWidth = 2.2f,
            outlineColor = "#FF000000"
        )
    },
    HighlightDesignPreset(
        id = "neon_cyan",
        label = "Neon Cyan",
        previewColor = Color(0xFF2DD4BF)
    ) { st ->
        st.copy(
            textColor = "#FF2DD4BF",
            gradientStart = null,
            gradientEnd = null,
            bold = true,
            glow = true,
            glowColor = "#FF2DD4BF",
            glowIntensity = 0.95f,
            boxColor = null,
            boxBorderWidth = 0f
        )
    },
    HighlightDesignPreset(
        id = "pink_glow",
        label = "Pink Glow",
        previewColor = Color(0xFFFF4D8D)
    ) { st ->
        st.copy(
            textColor = "#FFFFE6F0",
            gradientStart = null,
            gradientEnd = null,
            bold = true,
            glow = true,
            glowColor = "#FFFF4D8D",
            glowIntensity = 1.25f,
            boxColor = null,
            boxBorderWidth = 0f
        )
    },
    HighlightDesignPreset(
        id = "boxed_gold",
        label = "Boxed",
        previewColor = Color(0xFF090C12),
        previewBg = Color(0xFFFFC233)
    ) { st ->
        st.copy(
            textColor = "#FF090C12",
            gradientStart = null,
            gradientEnd = null,
            bold = true,
            glow = false,
            boxColor = "#FFFFC233",
            boxBorderColor = "#FFFFFFFF",
            boxBorderWidth = 1.5f,
            outlineWidth = 0f,
            shadow = false
        )
    },
    HighlightDesignPreset(
        id = "outline_bold",
        label = "Framed",
        previewColor = Color.White,
        previewBg = Color(0xFF181F2D)
    ) { st ->
        st.copy(
            textColor = "#FFFFFFFF",
            gradientStart = null,
            gradientEnd = null,
            bold = true,
            boxColor = "#CC101520",
            boxBorderColor = "#FF2DD4BF",
            boxBorderWidth = 2.4f,
            outlineWidth = 2f,
            outlineColor = "#FF000000"
        )
    },
    HighlightDesignPreset(
        id = "sunset_grad",
        label = "Gradient",
        previewColor = Color(0xFFFF8A00)
    ) { st ->
        st.copy(
            gradientStart = "#FFFFC233",
            gradientEnd = "#FFFF4D8D",
            gradientAngle = 15f,
            bold = true,
            glow = true,
            glowColor = "#FFFF8A00",
            glowIntensity = 0.55f,
            boxColor = null
        )
    }
)

@OptIn(ExperimentalLayoutApi::class)
@Composable
fun StudioHighlightTab(
    project: Project,
    playbackMs: Long,
    selectedWordIds: Set<String>,
    fonts: List<CustomFont>,
    highlightPresetsList: List<HighlightPreset> = emptyList(),
    onSavePreset: (name: String, style: Style) -> Unit = { _, _ -> },
    onDeletePreset: (id: String) -> Unit = {},
    onApplyPresetToSelected: (HighlightPreset) -> Unit = {},
    onApplyPresetToAllLines: (HighlightPreset) -> Unit = {},
    onSelectSegment: (Segment) -> Unit,
    onSeekTo: (Long) -> Unit,
    onToggleWord: (Word) -> Unit,
    onSelectAllInSegment: (Segment) -> Unit,
    onClearSelection: () -> Unit,
    onApplyStyleToSelected: ((Style) -> Style) -> Unit,
    onUpdateDisplayTextOverride: (String?) -> Unit,
    onClearHighlightForSelected: () -> Unit,
    onImportFont: () -> Unit,
    onOpenColorPicker: (ColorTarget, Style) -> Unit,
    onOpenGlowColorPicker: () -> Unit,
    onPreviewSelectedWord: (Word) -> Unit,
    modifier: Modifier = Modifier
) {
    val activeSegment = project.segments.firstOrNull { seg ->
        seg.words.any { it.id in selectedWordIds }
    } ?: project.segments.firstOrNull { playbackMs in it.start..it.end }
        ?: project.segments.firstOrNull()

    val selectedWords = remember(project.segments, selectedWordIds) {
        project.segments.flatMap { it.words }.filter { it.id in selectedWordIds }
    }
    val sampleWord = selectedWords.firstOrNull()
    val editStyle = sampleWord?.style ?: activeSegment?.words?.firstOrNull { it.style != null }?.style ?: project.globalStyle
    var showSavePresetDialog by remember { mutableStateOf(false) }

    Column(
        modifier = modifier
            .fillMaxSize()
            .verticalScroll(rememberScrollState())
            .padding(horizontal = 14.dp, vertical = 10.dp),
        verticalArrangement = Arrangement.spacedBy(10.dp)
    ) {
        if (project.segments.isEmpty()) {
            Box(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(vertical = 36.dp),
                contentAlignment = Alignment.Center
            ) {
                Text(
                    "Add captions or import an .SRT file first to highlight individual words.",
                    color = CapTextSecondary,
                    fontSize = 13.sp,
                    textAlign = TextAlign.Center
                )
            }
            return@Column
        }

        // ---- Cue Switcher Pills ----
        if (project.segments.size > 1) {
            LazyRow(
                horizontalArrangement = Arrangement.spacedBy(6.dp),
                modifier = Modifier.fillMaxWidth()
            ) {
                itemsIndexed(project.segments, key = { _, seg -> seg.id }) { idx, seg ->
                    val isCurrentSeg = seg.id == activeSegment?.id
                    val highlightedCount = seg.words.count { it.style != null || it.displayText != null }
                    Row(
                        modifier = Modifier
                            .clip(RoundedCornerShape(50))
                            .background(if (isCurrentSeg) CapActiveSegment else CapSurfaceElevated)
                            .border(
                                1.dp,
                                if (isCurrentSeg) CapSelectionYellow else CapDivider,
                                RoundedCornerShape(50)
                            )
                            .clickable {
                                onClearSelection()
                                onSeekTo(seg.start)
                            }
                            .padding(horizontal = 10.dp, vertical = 5.dp),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(4.dp)
                    ) {
                        Text(
                            text = "#${idx + 1}",
                            fontFamily = JetBrainsMonoFontFamily,
                            fontSize = 11.sp,
                            fontWeight = FontWeight.SemiBold,
                            color = if (isCurrentSeg) CapSelectionYellow else CapTextSecondary
                        )
                        if (highlightedCount > 0) {
                            Box(
                                modifier = Modifier
                                    .size(6.dp)
                                    .clip(CircleShape)
                                    .background(CapAccentCyan)
                            )
                        }
                    }
                }
            }
        }

        // ---- Saved User Highlight Presets (Add once, reuse on any line!) ----
        HighlightSectionCard(
            title = "Saved presets (${highlightPresetsList.size})",
            trailing = {
                Row(
                    modifier = Modifier
                        .clip(RoundedCornerShape(50))
                        .background(CapSelectionYellow)
                        .clickable { showSavePresetDialog = true }
                        .padding(horizontal = 9.dp, vertical = 4.dp)
                        .testTag("add_highlight_preset_button"),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(3.dp)
                ) {
                    Icon(Icons.Rounded.BookmarkAdd, contentDescription = null, tint = CapBackground, modifier = Modifier.size(13.dp))
                    Text("Save preset", fontSize = 10.sp, fontWeight = FontWeight.Bold, color = CapBackground)
                }
            }
        ) {
            if (highlightPresetsList.isEmpty()) {
                Text(
                    text = "Style a word with color & glow, tap \"Save preset\", then reuse it on selected words or all highlighted words (normal text stays untouched).",
                    fontSize = 10.sp,
                    color = CapTextTimestamp,
                    lineHeight = 14.sp
                )
            } else {
                LazyRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    items(highlightPresetsList, key = { it.id }) { preset ->
                        val pColor = parseHexColor(preset.style.gradientStart ?: preset.style.textColor, Color.White)
                        val pGlow = if (preset.style.glow) {
                            parseHexColor(preset.style.glowColor ?: preset.style.textColor, pColor)
                        } else null
                        val pBg = preset.style.boxColor?.let { parseHexColor(it, CapBackground) } ?: CapBackground
                        Column(
                            modifier = Modifier
                                .clip(RoundedCornerShape(12.dp))
                                .background(CapBackground)
                                .border(1.2.dp, (pGlow ?: pColor).copy(alpha = 0.72f), RoundedCornerShape(12.dp))
                                .clickable { onApplyPresetToSelected(preset) }
                                .padding(horizontal = 9.dp, vertical = 7.dp)
                                .testTag("user_preset_card"),
                            horizontalAlignment = Alignment.CenterHorizontally,
                            verticalArrangement = Arrangement.spacedBy(4.dp)
                        ) {
                            Row(
                                verticalAlignment = Alignment.CenterVertically,
                                horizontalArrangement = Arrangement.spacedBy(6.dp)
                            ) {
                                Box(
                                    modifier = Modifier
                                        .clip(RoundedCornerShape(6.dp))
                                        .background(pBg)
                                        .then(
                                            if (pGlow != null) Modifier.border(0.8.dp, pGlow.copy(alpha = 0.8f), RoundedCornerShape(6.dp))
                                            else Modifier
                                        )
                                        .padding(horizontal = 7.dp, vertical = 2.dp)
                                ) {
                                    Text(
                                        text = "Aa",
                                        fontFamily = FontManager.getComposeFontFamily(preset.style.fontFamily),
                                        fontSize = 13.sp,
                                        fontWeight = FontWeight.ExtraBold,
                                        color = pColor
                                    )
                                }
                                Icon(
                                    Icons.Rounded.Close,
                                    contentDescription = "Delete preset",
                                    tint = CapTextTimestamp,
                                    modifier = Modifier
                                        .size(14.dp)
                                        .clickable { onDeletePreset(preset.id) }
                                )
                            }
                            Text(
                                text = preset.name,
                                fontSize = 10.sp,
                                fontWeight = FontWeight.SemiBold,
                                color = CapTextPrimary,
                                maxLines = 1,
                                overflow = TextOverflow.Ellipsis
                            )
                            Text(
                                text = "All Highlights",
                                fontSize = 9.sp,
                                fontWeight = FontWeight.Bold,
                                color = CapAccentCyan,
                                modifier = Modifier
                                    .clip(RoundedCornerShape(50))
                                    .background(CapActiveSegment)
                                    .clickable { onApplyPresetToAllLines(preset) }
                                    .padding(horizontal = 7.dp, vertical = 2.dp)
                            )
                        }
                    }
                }
            }
        }

        if (showSavePresetDialog) {
            var presetName by remember { mutableStateOf("") }
            val previewColor = parseHexColor(editStyle.gradientStart ?: editStyle.textColor, Color.White)
            val previewGlow = if (editStyle.glow) {
                parseHexColor(editStyle.glowColor ?: editStyle.textColor, previewColor)
            } else null
            AlertDialog(
                onDismissRequest = { showSavePresetDialog = false },
                containerColor = CapSurfaceElevated,
                title = { Text("Save highlight preset", color = CapTextPrimary, fontWeight = FontWeight.Bold, fontSize = 17.sp) },
                text = {
                    Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
                        Text(
                            text = if (selectedWords.isNotEmpty()) {
                                "Saves the current selected word's color, glow (${if (editStyle.glow) "${(editStyle.glowIntensity * 100).roundToInt()}%" else "Off"}), font & border."
                            } else {
                                "Saves this line's highlight style so you can apply it to any other line."
                            },
                            color = CapTextSecondary,
                            fontSize = 11.sp
                        )
                        Row(
                            modifier = Modifier
                                .fillMaxWidth()
                                .clip(RoundedCornerShape(10.dp))
                                .background(CapBackground)
                                .border(1.dp, (previewGlow ?: previewColor).copy(alpha = 0.65f), RoundedCornerShape(10.dp))
                                .padding(horizontal = 12.dp, vertical = 8.dp),
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.SpaceBetween
                        ) {
                            Text(
                                text = "Preview Aa",
                                fontFamily = FontManager.getComposeFontFamily(editStyle.fontFamily),
                                fontWeight = if (editStyle.bold) FontWeight.Bold else FontWeight.Normal,
                                fontSize = 15.sp,
                                color = previewColor
                            )
                            Text(
                                text = "${editStyle.fontFamily} • Glow ${if (editStyle.glow) "${(editStyle.glowIntensity * 100).roundToInt()}%" else "Off"}",
                                fontSize = 10.sp,
                                fontFamily = JetBrainsMonoFontFamily,
                                color = CapTextTimestamp
                            )
                        }
                        OutlinedTextField(
                            value = presetName,
                            onValueChange = { presetName = it },
                            label = { Text("Preset name", fontSize = 12.sp) },
                            placeholder = { Text("e.g. Emerald Neon, Anime Gold", color = CapTextTimestamp, fontSize = 12.sp) },
                            singleLine = true,
                            modifier = Modifier.fillMaxWidth().testTag("preset_name_input"),
                            colors = OutlinedTextFieldDefaults.colors(
                                focusedBorderColor = CapSelectionYellow,
                                unfocusedBorderColor = CapDivider,
                                focusedTextColor = CapTextPrimary,
                                unfocusedTextColor = CapTextPrimary
                            )
                        )
                    }
                },
                confirmButton = {
                    Button(
                        onClick = {
                            onSavePreset(presetName.ifBlank { "Preset ${highlightPresetsList.size + 1}" }, editStyle)
                            showSavePresetDialog = false
                        },
                        colors = ButtonDefaults.buttonColors(containerColor = CapSelectionYellow, contentColor = CapBackground),
                        modifier = Modifier.testTag("confirm_save_preset_button")
                    ) {
                        Text("Save", fontWeight = FontWeight.Bold)
                    }
                },
                dismissButton = {
                    TextButton(onClick = { showSavePresetDialog = false }) {
                        Text("Cancel", color = CapTextSecondary)
                    }
                }
            )
        }

        // ---- Multi-Word Highlight Picker Card ----
        if (activeSegment != null) {
            Column(
                modifier = Modifier
                    .fillMaxWidth()
                    .clip(RoundedCornerShape(14.dp))
                    .background(CapSurfaceElevated)
                    .border(
                        1.dp,
                        if (selectedWords.isNotEmpty()) CapSelectionYellow.copy(alpha = 0.7f) else CapDivider,
                        RoundedCornerShape(14.dp)
                    )
                    .padding(12.dp),
                verticalArrangement = Arrangement.spacedBy(10.dp)
            ) {
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.SpaceBetween
                ) {
                    Column {
                        Text(
                            "Tap words to highlight",
                            fontSize = 13.sp,
                            fontWeight = FontWeight.SemiBold,
                            color = CapTextPrimary
                        )
                        Text(
                            if (selectedWords.isEmpty()) {
                                "Select 1, 2, or more words in this line"
                            } else {
                                "${selectedWords.size} selected • ${formatTimestampDetailed(activeSegment.start)}"
                            },
                            fontSize = 10.sp,
                            fontFamily = JetBrainsMonoFontFamily,
                            color = if (selectedWords.isNotEmpty()) CapSelectionYellow else CapTextTimestamp
                        )
                    }
                    Row(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                        MiniChipButton("All") { onSelectAllInSegment(activeSegment) }
                        if (selectedWords.isNotEmpty()) {
                            MiniChipButton("Clear") { onClearSelection() }
                        }
                    }
                }

                FlowRow(
                    horizontalArrangement = Arrangement.spacedBy(7.dp),
                    verticalArrangement = Arrangement.spacedBy(7.dp)
                ) {
                    activeSegment.words.forEach { word ->
                        val isSel = word.id in selectedWordIds
                        val hasCustom = word.style != null || !word.displayText.isNullOrBlank()
                        val customColor = word.style?.let {
                            parseHexColor(it.gradientStart ?: it.textColor, CapAccentCyan)
                        }
                        Row(
                            modifier = Modifier
                                .clip(RoundedCornerShape(10.dp))
                                .background(
                                    when {
                                        isSel -> CapSelectionYellow
                                        hasCustom -> CapActiveSegment
                                        else -> CapChip
                                    }
                                )
                                .border(
                                    width = if (isSel || hasCustom) 1.2.dp else 1.dp,
                                    color = when {
                                        isSel -> CapSelectionYellow
                                        hasCustom -> customColor ?: CapAccentCyan
                                        else -> CapDivider
                                    },
                                    shape = RoundedCornerShape(10.dp)
                                )
                                .clickable { onToggleWord(word) }
                                .padding(horizontal = 10.dp, vertical = 7.dp)
                                .testTag("highlight_word_chip"),
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(4.dp)
                        ) {
                            if (isSel) {
                                Icon(
                                    Icons.Rounded.Check,
                                    contentDescription = "Selected",
                                    tint = CapBackground,
                                    modifier = Modifier.size(13.dp)
                                )
                            } else if (hasCustom) {
                                Box(
                                    modifier = Modifier
                                        .size(6.dp)
                                        .clip(CircleShape)
                                        .background(customColor ?: CapAccentCyan)
                                )
                            }
                            Text(
                                text = word.visibleText,
                                fontSize = 13.sp,
                                fontWeight = if (isSel || hasCustom) FontWeight.Bold else FontWeight.Medium,
                                color = if (isSel) CapBackground else CapTextPrimary
                            )
                        }
                    }
                }
            }
        }

        if (selectedWords.isEmpty()) {
            Box(
                modifier = Modifier
                    .fillMaxWidth()
                    .clip(RoundedCornerShape(14.dp))
                    .background(CapSurfaceElevated.copy(alpha = 0.6f))
                    .border(1.dp, CapDivider, RoundedCornerShape(14.dp))
                    .padding(18.dp),
                contentAlignment = Alignment.Center
            ) {
                Column(
                    horizontalAlignment = Alignment.CenterHorizontally,
                    verticalArrangement = Arrangement.spacedBy(6.dp)
                ) {
                    Icon(Icons.Rounded.AutoFixHigh, contentDescription = null, tint = CapSelectionYellow, modifier = Modifier.size(26.dp))
                    Text(
                        "Pick words above to customize",
                        fontSize = 13.sp,
                        fontWeight = FontWeight.SemiBold,
                        color = CapTextPrimary
                    )
                    Text(
                        "Change text, font, color, glow, border, or animation for only those selected words.",
                        fontSize = 11.sp,
                        color = CapTextSecondary,
                        textAlign = TextAlign.Center
                    )
                }
            }
            return@Column
        }

        // ---- 1. Display Text Override (Selected word(s) only) ----
        var displayTextDraft by remember(selectedWordIds, sampleWord?.displayText, sampleWord?.text) {
            mutableStateOf(
                if (selectedWords.size == 1) sampleWord?.displayText ?: sampleWord?.text ?: ""
                else sampleWord?.displayText ?: ""
            )
        }
        LaunchedEffect(sampleWord?.id) {
            if (selectedWords.size == 1) {
                displayTextDraft = sampleWord?.displayText ?: sampleWord?.text ?: ""
            }
        }

        HighlightSectionCard(
            title = if (selectedWords.size == 1) "Display text" else "Override selected text",
            trailing = {
                if (selectedWords.any { !it.displayText.isNullOrBlank() }) {
                    Row(
                        modifier = Modifier
                            .clip(RoundedCornerShape(8.dp))
                            .clickable {
                                onUpdateDisplayTextOverride(null)
                                displayTextDraft = if (selectedWords.size == 1) sampleWord?.text ?: "" else ""
                            }
                            .padding(horizontal = 6.dp, vertical = 2.dp),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(3.dp)
                    ) {
                        Icon(Icons.Rounded.Refresh, contentDescription = "Reset text", tint = CapAccentCyan, modifier = Modifier.size(13.dp))
                        Text("Original", fontSize = 10.sp, color = CapAccentCyan)
                    }
                }
            }
        ) {
            Row(
                modifier = Modifier.fillMaxWidth(),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(8.dp)
            ) {
                OutlinedTextField(
                    value = displayTextDraft,
                    onValueChange = { displayTextDraft = it },
                    placeholder = {
                        Text(
                            if (selectedWords.size == 1) "Custom text (e.g. KHWAB)" else "Replace selected words…",
                            fontSize = 12.sp,
                            color = CapTextTimestamp
                        )
                    },
                    singleLine = true,
                    modifier = Modifier.weight(1f),
                    colors = OutlinedTextFieldDefaults.colors(
                        focusedBorderColor = CapSelectionYellow,
                        unfocusedBorderColor = CapDivider,
                        focusedTextColor = CapTextPrimary,
                        unfocusedTextColor = CapTextPrimary
                    )
                )
                Box(
                    modifier = Modifier
                        .clip(RoundedCornerShape(10.dp))
                        .background(CapSelectionYellow)
                        .clickable {
                            val clean = displayTextDraft.trim()
                            onUpdateDisplayTextOverride(clean.ifEmpty { null })
                        }
                        .padding(horizontal = 12.dp, vertical = 14.dp)
                        .testTag("apply_display_text_button")
                ) {
                    Text("Set", fontSize = 12.sp, fontWeight = FontWeight.Bold, color = CapBackground)
                }
            }
        }

        // ---- 2. One-Tap Highlight Designs ----
        Text("Quick highlight designs", fontSize = 12.sp, fontWeight = FontWeight.SemiBold, color = CapTextSecondary)
        LazyRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            item {
                Column(
                    modifier = Modifier
                        .clip(RoundedCornerShape(12.dp))
                        .background(CapSurfaceElevated)
                        .border(1.dp, CapDivider, RoundedCornerShape(12.dp))
                        .clickable(onClick = onClearHighlightForSelected)
                        .padding(horizontal = 12.dp, vertical = 9.dp),
                    horizontalAlignment = Alignment.CenterHorizontally
                ) {
                    Icon(Icons.Rounded.Clear, contentDescription = null, tint = CapTextSecondary, modifier = Modifier.size(16.dp))
                    Text("None", fontSize = 10.sp, fontWeight = FontWeight.SemiBold, color = CapTextSecondary)
                }
            }
            items(highlightPresets, key = { it.id }) { preset ->
                Column(
                    modifier = Modifier
                        .clip(RoundedCornerShape(12.dp))
                        .background(preset.previewBg ?: CapSurfaceElevated)
                        .border(1.dp, preset.previewColor.copy(alpha = 0.7f), RoundedCornerShape(12.dp))
                        .clickable {
                            onApplyStyleToSelected(preset.transform)
                            sampleWord?.let(onPreviewSelectedWord)
                        }
                        .padding(horizontal = 13.dp, vertical = 10.dp),
                    horizontalAlignment = Alignment.CenterHorizontally
                ) {
                    Text(
                        "Aa",
                        fontSize = 14.sp,
                        fontWeight = FontWeight.ExtraBold,
                        color = preset.previewColor
                    )
                    Text(
                        preset.label,
                        fontSize = 10.sp,
                        fontWeight = FontWeight.SemiBold,
                        color = if (preset.previewBg != null && preset.id == "boxed_gold") Color(0xFF090C12) else CapTextPrimary
                    )
                }
            }
        }

        // ---- 3. Font Picker (selected word(s) only) ----
        Row(
            modifier = Modifier.fillMaxWidth(),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.SpaceBetween
        ) {
            Text("Font (selected words)", fontSize = 12.sp, fontWeight = FontWeight.SemiBold, color = CapTextSecondary)
            Row(
                modifier = Modifier
                    .clip(RoundedCornerShape(50))
                    .background(CapAccentCyan.copy(alpha = 0.16f))
                    .border(1.dp, CapAccentCyan.copy(alpha = 0.6f), RoundedCornerShape(50))
                    .clickable(onClick = onImportFont)
                    .padding(horizontal = 10.dp, vertical = 4.dp),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(3.dp)
            ) {
                Icon(Icons.Outlined.Add, contentDescription = null, tint = CapAccentCyan, modifier = Modifier.size(13.dp))
                Text("Import", fontSize = 10.sp, fontWeight = FontWeight.SemiBold, color = CapAccentCyan)
            }
        }
        LazyRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            items(fonts, key = { it.id }) { font ->
                val sel = editStyle.fontFamily == font.familyName
                Box(
                    modifier = Modifier
                        .clip(RoundedCornerShape(10.dp))
                        .background(if (sel) CapSelectionYellow else CapSurfaceElevated)
                        .border(1.dp, if (sel) CapSelectionYellow else CapDivider, RoundedCornerShape(10.dp))
                        .clickable { onApplyStyleToSelected { it.copy(fontFamily = font.familyName) } }
                        .padding(horizontal = 12.dp, vertical = 8.dp)
                ) {
                    Text(
                        text = font.familyName,
                        fontFamily = FontManager.getComposeFontFamily(font.familyName),
                        fontSize = 13.sp,
                        fontWeight = FontWeight.SemiBold,
                        color = if (sel) CapBackground else CapTextPrimary
                    )
                }
            }
        }

        // ---- 4. Color, Gradient & Glow (with smooth 0%–250% slider) ----
        HighlightSectionCard(
            title = "Color & glow",
            trailing = {
                Row(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                    SmallColorPill(
                        label = if (editStyle.hasGradient) "Gradient" else "Color",
                        hex = editStyle.gradientStart ?: editStyle.textColor,
                        secondHex = editStyle.gradientEnd
                    ) { onOpenColorPicker(ColorTarget.TEXT, editStyle) }
                    SmallColorPill(
                        label = "Glow",
                        hex = editStyle.glowColor ?: editStyle.textColor
                    ) { onOpenGlowColorPicker() }
                }
            }
        ) {
            Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(5.dp)) {
                HighlightPresetPill("Off", !editStyle.glow, Modifier.weight(1f)) {
                    onApplyStyleToSelected { it.copy(glow = false) }
                }
                HighlightPresetPill("Soft", editStyle.glow && editStyle.glowIntensity < 0.65f, Modifier.weight(1f)) {
                    onApplyStyleToSelected { it.copy(glow = true, glowIntensity = 0.45f) }
                }
                HighlightPresetPill("Neon", editStyle.glow && editStyle.glowIntensity in 0.65f..1.15f, Modifier.weight(1f)) {
                    onApplyStyleToSelected { it.copy(glow = true, glowIntensity = 0.90f) }
                }
                HighlightPresetPill("Max", editStyle.glow && editStyle.glowIntensity in 1.16f..1.8f, Modifier.weight(1f)) {
                    onApplyStyleToSelected { it.copy(glow = true, glowIntensity = 1.45f) }
                }
                HighlightPresetPill("Ultra", editStyle.glow && editStyle.glowIntensity > 1.8f, Modifier.weight(1f)) {
                    onApplyStyleToSelected { it.copy(glow = true, glowIntensity = 2.2f) }
                }
            }
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically
            ) {
                Text("Glow intensity", fontSize = 11.sp, color = CapTextSecondary)
                Text(
                    text = if (editStyle.glow) "${(editStyle.glowIntensity.coerceIn(0.05f, 2.5f) * 100).roundToInt()}%" else "0%",
                    fontFamily = JetBrainsMonoFontFamily,
                    fontSize = 11.sp,
                    fontWeight = FontWeight.SemiBold,
                    color = if (editStyle.glow) CapSelectionYellow else CapTextTimestamp
                )
            }
            Slider(
                value = if (editStyle.glow) editStyle.glowIntensity.coerceIn(0.05f, 2.5f) else 0f,
                onValueChange = { gi ->
                    if (gi <= 0.03f) {
                        onApplyStyleToSelected { it.copy(glow = false) }
                    } else {
                        onApplyStyleToSelected { it.copy(glow = true, glowIntensity = gi.coerceIn(0.05f, 2.5f)) }
                    }
                },
                valueRange = 0f..2.5f,
                colors = SliderDefaults.colors(thumbColor = CapSelectionYellow, activeTrackColor = CapSelectionYellow),
                modifier = Modifier.testTag("highlight_glow_slider")
            )
        }

        // ---- 5. Size, Format, Outline, Border, Box (each with None) ----
        HighlightSectionCard(
            title = "Size & design (${editStyle.size.roundToInt()}sp)"
        ) {
            Slider(
                value = editStyle.size.coerceIn(12f, 48f),
                onValueChange = { sz -> onApplyStyleToSelected { it.copy(size = sz) } },
                valueRange = 12f..48f,
                colors = SliderDefaults.colors(thumbColor = CapSelectionYellow, activeTrackColor = CapSelectionYellow)
            )
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.spacedBy(6.dp),
                verticalAlignment = Alignment.CenterVertically
            ) {
                HighlightPresetPill("Plain", !editStyle.bold && !editStyle.italic && !editStyle.underline, Modifier.weight(1f)) {
                    onApplyStyleToSelected { it.copy(bold = false, italic = false, underline = false) }
                }
                HighlightIconChip(Icons.Outlined.FormatBold, "Bold", editStyle.bold) {
                    onApplyStyleToSelected { it.copy(bold = !it.bold) }
                }
                HighlightIconChip(Icons.Outlined.FormatItalic, "Italic", editStyle.italic) {
                    onApplyStyleToSelected { it.copy(italic = !it.italic) }
                }
                HighlightIconChip(Icons.Outlined.FormatUnderlined, "Underline", editStyle.underline) {
                    onApplyStyleToSelected { it.copy(underline = !it.underline) }
                }
            }

            // Outline row
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically
            ) {
                Text("Outline", fontSize = 11.sp, color = CapTextSecondary)
                SmallColorPill("Color", editStyle.outlineColor) {
                    onOpenColorPicker(ColorTarget.OUTLINE, editStyle)
                }
            }
            Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                HighlightPresetPill("None", editStyle.outlineWidth <= 0.1f, Modifier.weight(1f)) {
                    onApplyStyleToSelected { it.copy(outlineWidth = 0f) }
                }
                HighlightPresetPill("Thin", editStyle.outlineWidth in 0.2f..2.0f, Modifier.weight(1f)) {
                    onApplyStyleToSelected { it.copy(outlineWidth = 1.6f) }
                }
                HighlightPresetPill("Med", editStyle.outlineWidth in 2.1f..3.9f, Modifier.weight(1f)) {
                    onApplyStyleToSelected { it.copy(outlineWidth = 3.0f) }
                }
                HighlightPresetPill("Bold", editStyle.outlineWidth >= 4.0f, Modifier.weight(1f)) {
                    onApplyStyleToSelected { it.copy(outlineWidth = 5.0f) }
                }
            }

            // Box Border & Background row
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically
            ) {
                Text("Box & border", fontSize = 11.sp, color = CapTextSecondary)
                Row(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                    SmallColorPill("Box", editStyle.boxColor ?: "#00000000") {
                        onOpenColorPicker(ColorTarget.BOX, editStyle)
                    }
                    SmallColorPill("Border", editStyle.boxBorderColor ?: "#FFFFFFFF") {
                        onOpenColorPicker(ColorTarget.BOX_BORDER, editStyle)
                    }
                }
            }
            Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                HighlightPresetPill("No box", editStyle.boxColor.isNullOrBlank(), Modifier.weight(1f)) {
                    onApplyStyleToSelected { it.copy(boxColor = null) }
                }
                HighlightPresetPill("Dark", editStyle.boxColor.equals("#B8000000", ignoreCase = true), Modifier.weight(1f)) {
                    onApplyStyleToSelected { it.copy(boxColor = "#B8000000") }
                }
                HighlightPresetPill("No border", editStyle.boxBorderWidth <= 0.1f, Modifier.weight(1f)) {
                    onApplyStyleToSelected { it.copy(boxBorderWidth = 0f, boxBorderColor = null) }
                }
                HighlightPresetPill("Frame", editStyle.boxBorderWidth > 0.1f, Modifier.weight(1f)) {
                    onApplyStyleToSelected {
                        it.copy(boxBorderWidth = 2.2f, boxBorderColor = it.boxBorderColor ?: "#FFFFC233")
                    }
                }
            }
        }

        // ---- 6. Per-Word Animation (selected word(s) only, smooth + Right → toggle) ----
        val wordAnim = editStyle.animation ?: CaptionAnimation.NONE
        val wordDir = editStyle.animationDirection
        val isWordRight = wordDir == com.example.data.model.CaptionAnimationDirection.RIGHT
        HighlightSectionCard(
            title = "Word animation",
            trailing = {
                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(6.dp)
                ) {
                    Text(
                        text = if (isWordRight) "Right →" else "Classic",
                        fontSize = 10.sp,
                        fontWeight = FontWeight.Bold,
                        color = if (isWordRight) CapBackground else CapAccentCyan,
                        modifier = Modifier
                            .clip(RoundedCornerShape(50))
                            .background(if (isWordRight) CapAccentCyan else CapBackground)
                            .border(1.dp, CapAccentCyan, RoundedCornerShape(50))
                            .clickable {
                                val nextDir = if (isWordRight) {
                                    com.example.data.model.CaptionAnimationDirection.DEFAULT
                                } else {
                                    com.example.data.model.CaptionAnimationDirection.RIGHT
                                }
                                onApplyStyleToSelected { it.copy(animationDirection = nextDir) }
                                sampleWord?.let(onPreviewSelectedWord)
                            }
                            .padding(horizontal = 8.dp, vertical = 4.dp)
                    )
                    sampleWord?.let { w ->
                        Text(
                            text = "Preview",
                            fontSize = 11.sp,
                            fontWeight = FontWeight.Bold,
                            color = CapBackground,
                            modifier = Modifier
                                .clip(RoundedCornerShape(50))
                                .background(CapSelectionYellow)
                                .clickable { onPreviewSelectedWord(w) }
                                .padding(horizontal = 10.dp, vertical = 4.dp)
                        )
                    }
                }
            }
        ) {
            val isCursivePenWord = wordAnim == CaptionAnimation.CURSIVE_WRITE
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(bottom = 8.dp)
                    .clip(RoundedCornerShape(10.dp))
                    .background(if (isCursivePenWord) CapActiveSegment else CapBackground)
                    .border(
                        width = if (isCursivePenWord) 1.5.dp else 1.dp,
                        color = if (isCursivePenWord) CapSelectionYellow else CapDivider,
                        shape = RoundedCornerShape(10.dp)
                    )
                    .clickable {
                        onApplyStyleToSelected {
                            it.copy(
                                animation = if (isCursivePenWord) null else CaptionAnimation.CURSIVE_WRITE
                            )
                        }
                        sampleWord?.let(onPreviewSelectedWord)
                    }
                    .padding(horizontal = 10.dp, vertical = 9.dp)
                    .testTag("highlight_cursive_pen_toggle"),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.SpaceBetween
            ) {
                Column(modifier = Modifier.weight(1f)) {
                    Text(
                        text = "Cursive Pen Write-On",
                        fontSize = 11.sp,
                        fontWeight = FontWeight.Bold,
                        color = if (isCursivePenWord) CapSelectionYellow else CapTextPrimary
                    )
                    Text(
                        text = "Separate handwriting ink reveal for selected words",
                        fontSize = 9.sp,
                        color = CapTextTimestamp,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis
                    )
                }
                Text(
                    text = if (isCursivePenWord) "ON" else "OFF",
                    fontSize = 10.sp,
                    fontWeight = FontWeight.Bold,
                    color = if (isCursivePenWord) CapBackground else CapTextSecondary,
                    modifier = Modifier
                        .clip(RoundedCornerShape(50))
                        .background(if (isCursivePenWord) CapSelectionYellow else CapSurfaceElevated)
                        .padding(horizontal = 9.dp, vertical = 3.dp)
                )
            }
            FlowRow(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.spacedBy(6.dp),
                verticalArrangement = Arrangement.spacedBy(6.dp),
                maxItemsInEachRow = 3
            ) {
                CaptionAnimation.entries.filter {
                    it != CaptionAnimation.TYPEWRITER && it != CaptionAnimation.CURSIVE_WRITE
                }.forEach { anim ->
                    val selected = wordAnim == anim
                    Box(
                        modifier = Modifier
                            .weight(1f)
                            .clip(RoundedCornerShape(10.dp))
                            .background(if (selected) CapActiveSegment else CapBackground)
                            .border(
                                1.dp,
                                if (selected) CapAccentCyan else CapDivider,
                                RoundedCornerShape(10.dp)
                            )
                            .clickable {
                                onApplyStyleToSelected {
                                    it.copy(animation = if (anim == CaptionAnimation.NONE) null else anim)
                                }
                                sampleWord?.let(onPreviewSelectedWord)
                            }
                            .padding(vertical = 8.dp, horizontal = 4.dp),
                        contentAlignment = Alignment.Center
                    ) {
                        Text(
                            text = if (isWordRight && anim != CaptionAnimation.NONE) "${anim.displayName} →" else anim.displayName,
                            fontSize = 10.sp,
                            fontWeight = FontWeight.SemiBold,
                            color = if (selected) CapAccentCyan else CapTextPrimary,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis
                        )
                    }
                }
            }
        }

        // ---- Clear Highlight Reset Button ----
        OutlinedButton(
            onClick = onClearHighlightForSelected,
            modifier = Modifier
                .fillMaxWidth()
                .testTag("clear_word_highlight_button"),
            shape = RoundedCornerShape(12.dp),
            border = BorderStroke(1.dp, CapDanger.copy(alpha = 0.6f)),
            colors = ButtonDefaults.outlinedButtonColors(contentColor = CapDanger)
        ) {
            Text("Reset selected words to normal", fontSize = 12.sp, fontWeight = FontWeight.SemiBold)
        }
        Spacer(Modifier.height(10.dp))
    }
}

@Composable
private fun HighlightSectionCard(
    title: String,
    trailing: (@Composable () -> Unit)? = null,
    content: @Composable () -> Unit
) {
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
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.SpaceBetween
        ) {
            Text(title, fontSize = 12.sp, fontWeight = FontWeight.SemiBold, color = CapTextPrimary)
            trailing?.invoke()
        }
        content()
    }
}

@Composable
private fun MiniChipButton(label: String, onClick: () -> Unit) {
    Text(
        text = label,
        fontSize = 10.sp,
        fontWeight = FontWeight.SemiBold,
        color = CapTextPrimary,
        modifier = Modifier
            .clip(RoundedCornerShape(50))
            .background(CapBackground)
            .border(1.dp, CapDivider, RoundedCornerShape(50))
            .clickable(onClick = onClick)
            .padding(horizontal = 9.dp, vertical = 4.dp)
    )
}

@Composable
private fun HighlightPresetPill(
    label: String,
    selected: Boolean,
    modifier: Modifier = Modifier,
    onClick: () -> Unit
) {
    Box(
        modifier = modifier
            .clip(RoundedCornerShape(9.dp))
            .background(if (selected) CapSelectionYellow else CapBackground)
            .border(1.dp, if (selected) CapSelectionYellow else CapDivider, RoundedCornerShape(9.dp))
            .clickable(onClick = onClick)
            .padding(vertical = 8.dp),
        contentAlignment = Alignment.Center
    ) {
        Text(
            text = label,
            fontSize = 10.sp,
            fontWeight = FontWeight.SemiBold,
            color = if (selected) CapBackground else CapTextSecondary,
            maxLines = 1,
            overflow = TextOverflow.Ellipsis
        )
    }
}

@Composable
private fun HighlightIconChip(
    icon: androidx.compose.ui.graphics.vector.ImageVector,
    label: String,
    active: Boolean,
    onClick: () -> Unit
) {
    Box(
        modifier = Modifier
            .size(38.dp)
            .clip(RoundedCornerShape(9.dp))
            .background(if (active) CapSelectionYellow else CapBackground)
            .border(1.dp, if (active) CapSelectionYellow else CapDivider, RoundedCornerShape(9.dp))
            .clickable(onClick = onClick),
        contentAlignment = Alignment.Center
    ) {
        Icon(icon, contentDescription = label, tint = if (active) CapBackground else CapTextPrimary, modifier = Modifier.size(18.dp))
    }
}

@Composable
private fun SmallColorPill(
    label: String,
    hex: String,
    secondHex: String? = null,
    onClick: () -> Unit
) {
    Row(
        modifier = Modifier
            .clip(RoundedCornerShape(50))
            .background(CapBackground)
            .border(1.dp, CapDivider, RoundedCornerShape(50))
            .clickable(onClick = onClick)
            .padding(horizontal = 7.dp, vertical = 3.dp),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(4.dp)
    ) {
        Box(
            modifier = Modifier
                .size(12.dp)
                .clip(CircleShape)
                .then(
                    if (!secondHex.isNullOrBlank()) {
                        Modifier.background(
                            Brush.linearGradient(
                                listOf(parseHexColor(hex, Color.White), parseHexColor(secondHex, CapSelectionYellow))
                            )
                        )
                    } else {
                        Modifier.background(parseHexColor(hex, Color.Transparent))
                    }
                )
                .border(1.dp, Color.White.copy(alpha = 0.7f), CircleShape)
        )
        Text(label, fontSize = 10.sp, fontWeight = FontWeight.Medium, color = CapTextPrimary)
    }
}
