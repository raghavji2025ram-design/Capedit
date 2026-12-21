package com.example.ui.components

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
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.outlined.Add
import androidx.compose.material.icons.outlined.Delete
import androidx.compose.material.icons.outlined.FormatBold
import androidx.compose.material.icons.outlined.FormatItalic
import androidx.compose.material.icons.outlined.FormatUnderlined
import androidx.compose.material.icons.outlined.RestartAlt
import androidx.compose.material.icons.rounded.Close
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.OutlinedTextFieldDefaults
import androidx.compose.material3.Slider
import androidx.compose.material3.SliderDefaults
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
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
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.example.data.model.CaptionAnimation
import com.example.data.model.CustomFont
import com.example.data.model.Style
import com.example.data.model.Word
import com.example.data.model.parseHexColor
import com.example.media.FontManager
import com.example.ui.theme.CapActiveSegment
import com.example.ui.theme.CapBackground
import com.example.ui.theme.CapChip
import com.example.ui.theme.CapDanger
import com.example.ui.theme.CapDivider
import com.example.ui.theme.CapSelectionYellow
import com.example.ui.theme.CapSheet
import com.example.ui.theme.CapTextPrimary
import com.example.ui.theme.CapTextSecondary

enum class ColorTarget {
    TEXT,
    OUTLINE,
    BOX,
    BOX_BORDER
}

@OptIn(ExperimentalLayoutApi::class)
@Composable
fun HighlightStylePanel(
    selectedWords: List<Word>,
    globalStyle: Style,
    fonts: List<CustomFont>,
    onStyleChange: ((Style) -> Style) -> Unit,
    onDisplayTextChange: (String?) -> Unit,
    onOpenColorPicker: (ColorTarget, Style) -> Unit,
    onUploadFont: () -> Unit,
    onDeleteFont: (CustomFont) -> Unit,
    onClearHighlight: () -> Unit,
    onClose: () -> Unit,
    modifier: Modifier = Modifier
) {
    if (selectedWords.isEmpty()) return
    val representative = selectedWords.first()
    val activeStyle = representative.style ?: globalStyle
    var overrideText by remember(representative.id, representative.displayText) {
        mutableStateOf(representative.displayText.orEmpty())
    }

    Surface(
        modifier = modifier
            .fillMaxWidth()
            .testTag("highlight_style_panel"),
        color = CapSheet,
        shape = RoundedCornerShape(topStart = 20.dp, topEnd = 20.dp),
        tonalElevation = 4.dp
    ) {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .verticalScroll(rememberScrollState())
                .padding(horizontal = 16.dp)
                .padding(top = 10.dp, bottom = 14.dp),
            verticalArrangement = Arrangement.spacedBy(12.dp)
        ) {
            // Drag indicator
            Box(
                modifier = Modifier
                    .align(Alignment.CenterHorizontally)
                    .size(width = 36.dp, height = 4.dp)
                    .clip(RoundedCornerShape(50))
                    .background(Color(0xFF5A6170))
            )

            // Header
            Row(
                modifier = Modifier.fillMaxWidth(),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.SpaceBetween
            ) {
                Column {
                    Text(
                        text = if (selectedWords.size == 1) {
                            "Highlight: \"${representative.visibleText}\""
                        } else {
                            "Highlight ${selectedWords.size} words"
                        },
                        style = MaterialTheme.typography.titleMedium,
                        color = CapTextPrimary
                    )
                    Text(
                        text = "Applies only to selected words",
                        style = MaterialTheme.typography.labelMedium,
                        color = CapTextSecondary
                    )
                }
                Row(verticalAlignment = Alignment.CenterVertically) {
                    IconButton(
                        onClick = onClearHighlight,
                        modifier = Modifier.testTag("reset_highlight_button")
                    ) {
                        Icon(
                            Icons.Outlined.RestartAlt,
                            contentDescription = "Clear highlight style",
                            tint = CapTextSecondary
                        )
                    }
                    IconButton(
                        onClick = onClose,
                        modifier = Modifier.testTag("close_highlight_panel")
                    ) {
                        Icon(
                            Icons.Rounded.Close,
                            contentDescription = "Close highlight panel",
                            tint = CapTextPrimary
                        )
                    }
                }
            }

            // Display text override (single selected word only to avoid overwriting ranges)
            if (selectedWords.size == 1) {
                OutlinedTextField(
                    value = overrideText,
                    onValueChange = {
                        overrideText = it
                        onDisplayTextChange(it.takeIf { s -> s.isNotBlank() })
                    },
                    label = { Text("Display text override (optional)", fontSize = 12.sp) },
                    placeholder = { Text(representative.text, color = CapTextSecondary) },
                    singleLine = true,
                    modifier = Modifier
                        .fillMaxWidth()
                        .testTag("display_text_override_input"),
                    colors = OutlinedTextFieldDefaults.colors(
                        focusedBorderColor = CapSelectionYellow,
                        unfocusedBorderColor = CapDivider,
                        focusedContainerColor = CapChip,
                        unfocusedContainerColor = CapChip,
                        focusedTextColor = CapTextPrimary,
                        unfocusedTextColor = CapTextPrimary
                    ),
                    shape = RoundedCornerShape(12.dp)
                )
            }

            // Font picker (each font previewed in its own typeface!)
            Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.SpaceBetween,
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Text("Font", style = MaterialTheme.typography.labelMedium, color = CapTextSecondary)
                    TextButton(
                        onClick = onUploadFont,
                        modifier = Modifier.testTag("upload_font_button")
                    ) {
                        Icon(Icons.Outlined.Add, contentDescription = null, modifier = Modifier.size(16.dp))
                        Spacer(Modifier.width(4.dp))
                        Text("Upload .ttf/.otf", fontSize = 12.sp)
                    }
                }
                LazyRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    items(fonts, key = { it.id }) { font ->
                        val isSelected = activeStyle.fontFamily == font.familyName
                        Row(
                            modifier = Modifier
                                .height(48.dp)
                                .clip(RoundedCornerShape(12.dp))
                                .background(if (isSelected) CapTextPrimary else CapChip)
                                .border(
                                    1.dp,
                                    if (isSelected) CapTextPrimary else CapDivider,
                                    RoundedCornerShape(12.dp)
                                )
                                .clickable { onStyleChange { it.copy(fontFamily = font.familyName) } }
                                .padding(horizontal = 14.dp),
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(6.dp)
                        ) {
                            Text(
                                text = font.familyName,
                                fontFamily = FontManager.getComposeFontFamily(font.familyName),
                                fontSize = 14.sp,
                                color = if (isSelected) CapBackground else CapTextPrimary,
                                fontWeight = FontWeight.Medium
                            )
                            if (!font.isBundled) {
                                Icon(
                                    imageVector = Icons.Outlined.Delete,
                                    contentDescription = "Delete custom font ${font.familyName}",
                                    tint = if (isSelected) CapDanger else CapTextSecondary,
                                    modifier = Modifier
                                        .size(16.dp)
                                        .clickable { onDeleteFont(font) }
                                )
                            }
                        }
                    }
                }
            }

            // Size slider
            Row(
                modifier = Modifier.fillMaxWidth(),
                verticalAlignment = Alignment.CenterVertically
            ) {
                Text(
                    "Size ${activeStyle.size.toInt()}",
                    style = MaterialTheme.typography.labelMedium,
                    color = CapTextSecondary,
                    modifier = Modifier.width(64.dp)
                )
                Slider(
                    value = activeStyle.size,
                    onValueChange = { sz -> onStyleChange { it.copy(size = sz) } },
                    valueRange = 12f..48f,
                    modifier = Modifier.weight(1f),
                    colors = SliderDefaults.colors(
                        thumbColor = CapTextPrimary,
                        activeTrackColor = CapSelectionYellow
                    )
                )
            }

            // Bold / Italic / Underline / Shadow / Glow toggles
            FlowRow(
                horizontalArrangement = Arrangement.spacedBy(8.dp),
                verticalArrangement = Arrangement.spacedBy(8.dp)
            ) {
                StyleToggleChip(
                    label = "Bold",
                    active = activeStyle.bold,
                    icon = Icons.Outlined.FormatBold,
                    onClick = { onStyleChange { it.copy(bold = !it.bold) } }
                )
                StyleToggleChip(
                    label = "Italic",
                    active = activeStyle.italic,
                    icon = Icons.Outlined.FormatItalic,
                    onClick = { onStyleChange { it.copy(italic = !it.italic) } }
                )
                StyleToggleChip(
                    label = "Underline",
                    active = activeStyle.underline,
                    icon = Icons.Outlined.FormatUnderlined,
                    onClick = { onStyleChange { it.copy(underline = !it.underline) } }
                )
                StyleToggleChip(
                    label = "Shadow",
                    active = activeStyle.shadow,
                    icon = null,
                    onClick = { onStyleChange { it.copy(shadow = !it.shadow) } }
                )
                StyleToggleChip(
                    label = "Glow",
                    active = activeStyle.glow,
                    icon = null,
                    onClick = { onStyleChange { it.copy(glow = !it.glow) } }
                )
            }

            // Color row: Text / Outline / Box
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.spacedBy(8.dp)
            ) {
                ColorOptionCard(
                    label = if (activeStyle.hasGradient) "Gradient" else "Text",
                    previewBrush = if (activeStyle.hasGradient) {
                        Brush.linearGradient(
                            listOf(
                                parseHexColor(activeStyle.gradientStart, Color.White),
                                parseHexColor(activeStyle.gradientEnd, CapSelectionYellow)
                            )
                        )
                    } else null,
                    previewColor = parseHexColor(activeStyle.textColor, Color.White),
                    onClick = { onOpenColorPicker(ColorTarget.TEXT, activeStyle) },
                    modifier = Modifier.weight(1f)
                )
                ColorOptionCard(
                    label = "Outline",
                    previewBrush = null,
                    previewColor = parseHexColor(activeStyle.outlineColor, Color.Black),
                    onClick = { onOpenColorPicker(ColorTarget.OUTLINE, activeStyle) },
                    modifier = Modifier.weight(1f)
                )
                ColorOptionCard(
                    label = if (activeStyle.boxColor != null) "Box" else "No Box",
                    previewBrush = null,
                    previewColor = activeStyle.boxColor?.let { parseHexColor(it, Color.Black) } ?: Color.Transparent,
                    onClick = { onOpenColorPicker(ColorTarget.BOX, activeStyle) },
                    modifier = Modifier.weight(1f)
                )
            }

            // Outline width + Clear box option
            Row(
                modifier = Modifier.fillMaxWidth(),
                verticalAlignment = Alignment.CenterVertically
            ) {
                Text(
                    "Outline ${String.format("%.1f", activeStyle.outlineWidth)}",
                    style = MaterialTheme.typography.labelMedium,
                    color = CapTextSecondary,
                    modifier = Modifier.width(80.dp)
                )
                Slider(
                    value = activeStyle.outlineWidth,
                    onValueChange = { w -> onStyleChange { it.copy(outlineWidth = w) } },
                    valueRange = 0f..8f,
                    modifier = Modifier.weight(1f),
                    colors = SliderDefaults.colors(
                        thumbColor = CapTextPrimary,
                        activeTrackColor = CapSelectionYellow
                    )
                )
                if (activeStyle.boxColor != null) {
                    TextButton(onClick = { onStyleChange { it.copy(boxColor = null) } }) {
                        Text("Clear box", fontSize = 11.sp, color = CapTextSecondary)
                    }
                }
            }

            // Word-level Animation picker
            Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
                Text("Word animation", style = MaterialTheme.typography.labelMedium, color = CapTextSecondary)
                LazyRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    items(CaptionAnimation.entries) { anim ->
                        val active = (activeStyle.animation ?: CaptionAnimation.NONE) == anim
                        Box(
                            modifier = Modifier
                                .height(48.dp)
                                .clip(RoundedCornerShape(50))
                                .background(if (active) CapTextPrimary else CapChip)
                                .clickable {
                                    onStyleChange {
                                        it.copy(animation = if (anim == CaptionAnimation.NONE) null else anim)
                                    }
                                }
                                .padding(horizontal = 14.dp),
                            contentAlignment = Alignment.Center
                        ) {
                            Text(
                                text = anim.displayName,
                                fontSize = 12.sp,
                                fontWeight = FontWeight.Medium,
                                color = if (active) CapBackground else CapTextPrimary
                            )
                        }
                    }
                }
            }
        }
    }
}

@Composable
private fun StyleToggleChip(
    label: String,
    active: Boolean,
    icon: androidx.compose.ui.graphics.vector.ImageVector?,
    onClick: () -> Unit
) {
    Row(
        modifier = Modifier
            .height(48.dp)
            .clip(RoundedCornerShape(12.dp))
            .background(if (active) CapTextPrimary else CapChip)
            .clickable(onClick = onClick)
            .padding(horizontal = 12.dp),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(4.dp)
    ) {
        if (icon != null) {
            Icon(
                imageVector = icon,
                contentDescription = label,
                tint = if (active) CapBackground else CapTextPrimary,
                modifier = Modifier.size(18.dp)
            )
        }
        Text(
            text = label,
            fontSize = 12.sp,
            fontWeight = FontWeight.SemiBold,
            color = if (active) CapBackground else CapTextPrimary
        )
    }
}

@Composable
private fun ColorOptionCard(
    label: String,
    previewBrush: Brush?,
    previewColor: Color,
    onClick: () -> Unit,
    modifier: Modifier = Modifier
) {
    Row(
        modifier = modifier
            .height(48.dp)
            .clip(RoundedCornerShape(12.dp))
            .background(CapActiveSegment)
            .border(1.dp, CapDivider, RoundedCornerShape(12.dp))
            .clickable(onClick = onClick)
            .padding(horizontal = 10.dp),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(8.dp)
    ) {
        Box(
            modifier = Modifier
                .size(20.dp)
                .clip(CircleShape)
                .then(
                    if (previewBrush != null) Modifier.background(previewBrush)
                    else Modifier.background(previewColor)
                )
                .border(1.dp, Color.White.copy(alpha = 0.45f), CircleShape)
        )
        Text(
            text = label,
            fontSize = 12.sp,
            color = CapTextPrimary,
            fontWeight = FontWeight.Medium,
            maxLines = 1
        )
    }
}
