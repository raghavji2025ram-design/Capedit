package com.example.ui.components

import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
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
import androidx.compose.material.icons.rounded.Close
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.ModalBottomSheet
import androidx.compose.material3.Slider
import androidx.compose.material3.SliderDefaults
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.rememberModalBottomSheetState
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.example.data.model.CaptionAnimation
import com.example.data.model.CaptionPosition
import com.example.data.model.CustomFont
import com.example.data.model.Project
import com.example.data.model.Style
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

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun GlobalStyleSheet(
    project: Project,
    fonts: List<CustomFont>,
    onUpdateGlobalStyle: ((Style) -> Style) -> Unit,
    onSelectPositionPreset: (CaptionPosition) -> Unit,
    onApplyAnimationAll: (CaptionAnimation, Long) -> Unit,
    onOpenColorPicker: (ColorTarget, Style) -> Unit,
    onUploadFont: () -> Unit,
    onDeleteFont: (CustomFont) -> Unit,
    onDismiss: () -> Unit
) {
    val sheetState = rememberModalBottomSheetState(skipPartiallyExpanded = true)
    val g = project.globalStyle

    ModalBottomSheet(
        onDismissRequest = onDismiss,
        sheetState = sheetState,
        containerColor = CapSheet,
        contentColor = CapTextPrimary,
        dragHandle = {
            Box(
                modifier = Modifier
                    .padding(vertical = 12.dp)
                    .size(width = 36.dp, height = 4.dp)
                    .clip(RoundedCornerShape(50))
                    .background(Color(0xFF5A6170))
            )
        }
    ) {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .verticalScroll(rememberScrollState())
                .padding(horizontal = 20.dp)
                .padding(bottom = 28.dp),
            verticalArrangement = Arrangement.spacedBy(16.dp)
        ) {
            Row(
                modifier = Modifier.fillMaxWidth(),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.SpaceBetween
            ) {
                Column {
                    Text("Global caption style", style = MaterialTheme.typography.titleMedium)
                    Text(
                        "Applies to all non-highlighted words",
                        style = MaterialTheme.typography.labelMedium,
                        color = CapTextSecondary
                    )
                }
                IconButton(onClick = onDismiss) {
                    Icon(Icons.Rounded.Close, contentDescription = "Close global style")
                }
            }

            // Position presets (Top / Middle / Bottom)
            Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                Text("Position", style = MaterialTheme.typography.labelMedium, color = CapTextSecondary)
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.spacedBy(8.dp)
                ) {
                    listOf(CaptionPosition.TOP, CaptionPosition.MIDDLE, CaptionPosition.BOTTOM).forEach { preset ->
                        val active = project.positionPreset == preset
                        Box(
                            modifier = Modifier
                                .weight(1f)
                                .height(46.dp)
                                .clip(RoundedCornerShape(12.dp))
                                .background(if (active) CapTextPrimary else CapChip)
                                .clickable { onSelectPositionPreset(preset) },
                            contentAlignment = Alignment.Center
                        ) {
                            Text(
                                preset.displayName,
                                fontSize = 13.sp,
                                fontWeight = FontWeight.SemiBold,
                                color = if (active) CapBackground else CapTextPrimary
                            )
                        }
                    }
                }
            }

            // Font list + upload
            Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.SpaceBetween,
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Text("Default font", style = MaterialTheme.typography.labelMedium, color = CapTextSecondary)
                    TextButton(onClick = onUploadFont) {
                        Icon(Icons.Outlined.Add, contentDescription = null, modifier = Modifier.size(16.dp))
                        Spacer(Modifier.width(4.dp))
                        Text("Upload font", fontSize = 12.sp)
                    }
                }
                LazyRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    items(fonts, key = { it.id }) { font ->
                        val active = g.fontFamily == font.familyName
                        Row(
                            modifier = Modifier
                                .height(48.dp)
                                .clip(RoundedCornerShape(12.dp))
                                .background(if (active) CapTextPrimary else CapChip)
                                .border(1.dp, if (active) CapTextPrimary else CapDivider, RoundedCornerShape(12.dp))
                                .clickable { onUpdateGlobalStyle { it.copy(fontFamily = font.familyName) } }
                                .padding(horizontal = 14.dp),
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(6.dp)
                        ) {
                            Text(
                                text = font.familyName,
                                fontFamily = FontManager.getComposeFontFamily(font.familyName),
                                fontSize = 14.sp,
                                color = if (active) CapBackground else CapTextPrimary
                            )
                            if (!font.isBundled) {
                                Icon(
                                    Icons.Outlined.Delete,
                                    contentDescription = "Delete font",
                                    tint = if (active) CapDanger else CapTextSecondary,
                                    modifier = Modifier
                                        .size(16.dp)
                                        .clickable { onDeleteFont(font) }
                                )
                            }
                        }
                    }
                }
            }

            // Default Size
            Row(verticalAlignment = Alignment.CenterVertically) {
                Text(
                    "Size ${g.size.toInt()}",
                    style = MaterialTheme.typography.labelMedium,
                    color = CapTextSecondary,
                    modifier = Modifier.width(68.dp)
                )
                Slider(
                    value = g.size,
                    onValueChange = { sz -> onUpdateGlobalStyle { it.copy(size = sz) } },
                    valueRange = 12f..42f,
                    modifier = Modifier.weight(1f),
                    colors = SliderDefaults.colors(
                        thumbColor = CapTextPrimary,
                        activeTrackColor = CapSelectionYellow
                    )
                )
            }

            // Global Bold / Italic / Underline / Shadow / Glow toggles
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.spacedBy(6.dp)
            ) {
                listOf(
                    Triple("Bold", g.bold) { s: Style -> s.copy(bold = !s.bold) },
                    Triple("Italic", g.italic) { s: Style -> s.copy(italic = !s.italic) },
                    Triple("Under", g.underline) { s: Style -> s.copy(underline = !s.underline) },
                    Triple("Shadow", g.shadow) { s: Style -> s.copy(shadow = !s.shadow) },
                    Triple("Glow", g.glow) { s: Style -> s.copy(glow = !s.glow) }
                ).forEach { (label, active, fn) ->
                    Box(
                        modifier = Modifier
                            .weight(1f)
                            .height(48.dp)
                            .clip(RoundedCornerShape(10.dp))
                            .background(if (active) CapTextPrimary else CapChip)
                            .clickable { onUpdateGlobalStyle(fn) },
                        contentAlignment = Alignment.Center
                    ) {
                        Text(
                            label,
                            fontSize = 11.sp,
                            fontWeight = FontWeight.SemiBold,
                            color = if (active) CapBackground else CapTextPrimary
                        )
                    }
                }
            }

            // Default Outline Width
            Row(verticalAlignment = Alignment.CenterVertically) {
                Text(
                    "Outline ${String.format("%.1f", g.outlineWidth)}",
                    style = MaterialTheme.typography.labelMedium,
                    color = CapTextSecondary,
                    modifier = Modifier.width(76.dp)
                )
                Slider(
                    value = g.outlineWidth,
                    onValueChange = { w -> onUpdateGlobalStyle { it.copy(outlineWidth = w) } },
                    valueRange = 0f..8f,
                    modifier = Modifier.weight(1f),
                    colors = SliderDefaults.colors(
                        thumbColor = CapTextPrimary,
                        activeTrackColor = CapSelectionYellow
                    )
                )
            }

            // Default Colors
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.spacedBy(8.dp)
            ) {
                listOf(
                    Triple("Text", ColorTarget.TEXT, parseHexColor(g.textColor, Color.White)),
                    Triple("Outline", ColorTarget.OUTLINE, parseHexColor(g.outlineColor, Color.Black)),
                    Triple("Box", ColorTarget.BOX, g.boxColor?.let { parseHexColor(it, Color.Black) } ?: Color.Transparent)
                ).forEach { (label, target, col) ->
                    Row(
                        modifier = Modifier
                            .weight(1f)
                            .height(48.dp)
                            .clip(RoundedCornerShape(12.dp))
                            .background(CapActiveSegment)
                            .border(1.dp, CapDivider, RoundedCornerShape(12.dp))
                            .clickable { onOpenColorPicker(target, g) }
                            .padding(horizontal = 10.dp),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(8.dp)
                    ) {
                        Box(
                            modifier = Modifier
                                .size(20.dp)
                                .clip(CircleShape)
                                .background(col)
                                .border(1.dp, Color.White.copy(alpha = 0.45f), CircleShape)
                        )
                        Text(label, fontSize = 12.sp, color = CapTextPrimary, fontWeight = FontWeight.Medium)
                    }
                }
            }

            // Default Animation across all segments
            val currentAnim = g.animation ?: CaptionAnimation.NONE
            Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                Text("Default animation", style = MaterialTheme.typography.labelMedium, color = CapTextSecondary)
                LazyRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    items(CaptionAnimation.entries) { anim ->
                        val active = currentAnim == anim
                        Box(
                            modifier = Modifier
                                .height(44.dp)
                                .clip(RoundedCornerShape(50))
                                .background(if (active) CapTextPrimary else CapChip)
                                .clickable { onApplyAnimationAll(anim, g.animationDurationMs) }
                                .padding(horizontal = 14.dp),
                            contentAlignment = Alignment.Center
                        ) {
                            Text(
                                anim.displayName,
                                fontSize = 12.sp,
                                fontWeight = FontWeight.SemiBold,
                                color = if (active) CapBackground else CapTextPrimary
                            )
                        }
                    }
                }
                if (currentAnim != CaptionAnimation.NONE) {
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        val durLabel = if (g.animationDurationMs >= 1000L) {
                            String.format(java.util.Locale.US, "%.1fs", g.animationDurationMs / 1000f)
                        } else "${g.animationDurationMs}ms"
                        Text(
                            durLabel,
                            style = MaterialTheme.typography.labelSmall,
                            color = CapTextSecondary,
                            modifier = Modifier.width(60.dp)
                        )
                        Slider(
                            value = g.animationDurationMs.toFloat().coerceIn(1f, 10000f),
                            onValueChange = { ms -> onApplyAnimationAll(currentAnim, ms.toLong().coerceIn(1L, 10000L)) },
                            valueRange = 1f..10000f,
                            modifier = Modifier.weight(1f),
                            colors = SliderDefaults.colors(
                                thumbColor = CapTextPrimary,
                                activeTrackColor = CapSelectionYellow
                            )
                        )
                    }
                }
            }

            Button(
                onClick = onDismiss,
                modifier = Modifier
                    .fillMaxWidth()
                    .height(50.dp),
                shape = RoundedCornerShape(50),
                colors = ButtonDefaults.buttonColors(
                    containerColor = CapTextPrimary,
                    contentColor = CapBackground
                )
            ) {
                Text("Done", fontWeight = FontWeight.SemiBold)
            }
        }
    }
}
