package com.example.ui.components

import android.graphics.Color as AndroidColor
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.ExperimentalFoundationApi
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.combinedClickable
import androidx.compose.foundation.gestures.detectDragGestures
import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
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
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.outlined.Add
import androidx.compose.material.icons.outlined.Colorize
import androidx.compose.material.icons.rounded.Check
import androidx.compose.material.icons.rounded.Close
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.ModalBottomSheet
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.OutlinedTextFieldDefaults
import androidx.compose.material3.Slider
import androidx.compose.material3.SliderDefaults
import androidx.compose.material3.Text
import androidx.compose.material3.rememberModalBottomSheetState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.example.data.model.CustomSwatch
import com.example.data.model.parseHexColor
import com.example.data.model.parseHexColorInt
import com.example.data.model.toHexString
import com.example.ui.theme.CapActiveSegment
import com.example.ui.theme.CapBackground
import com.example.ui.theme.CapChip
import com.example.ui.theme.CapDivider
import com.example.ui.theme.CapSelectionYellow
import com.example.ui.theme.CapSheet
import com.example.ui.theme.CapTextPrimary
import com.example.ui.theme.CapTextSecondary
import com.example.ui.theme.JetBrainsMonoFontFamily

@OptIn(ExperimentalMaterial3Api::class, ExperimentalFoundationApi::class)
@Composable
fun ColorPickerSheet(
    title: String,
    initialHex: String,
    allowGradient: Boolean = false,
    initialGradientStart: String? = null,
    initialGradientEnd: String? = null,
    initialGradientAngle: Float = 0f,
    swatches: List<CustomSwatch>,
    onAddSwatch: (String) -> Unit,
    onDeleteSwatch: (String) -> Unit,
    onPickEyedropper: ((Color) -> Unit) -> Unit,
    onApplySolid: (String) -> Unit,
    onApplyGradient: (startHex: String, endHex: String, angle: Float) -> Unit,
    onDismiss: () -> Unit
) {
    val sheetState = rememberModalBottomSheetState(skipPartiallyExpanded = true)

    var isGradient by remember {
        mutableStateOf(allowGradient && !initialGradientStart.isNullOrBlank() && !initialGradientEnd.isNullOrBlank())
    }
    var editingGradientStop by remember { mutableStateOf(0) } // 0 = start, 1 = end
    var gradStartHex by remember { mutableStateOf(initialGradientStart ?: initialHex) }
    var gradEndHex by remember { mutableStateOf(initialGradientEnd ?: "#FFF5D547") }
    var gradAngle by remember { mutableFloatStateOf(initialGradientAngle) }

    val startHsv = remember(initialHex) {
        val hsv = FloatArray(3)
        AndroidColor.colorToHSV(parseHexColorInt(initialHex, AndroidColor.WHITE), hsv)
        hsv
    }
    var hue by remember { mutableFloatStateOf(startHsv[0]) }
    var saturation by remember { mutableFloatStateOf(startHsv[1]) }
    var value by remember { mutableFloatStateOf(startHsv[2]) }
    var hexInput by remember { mutableStateOf(initialHex.removePrefix("#").takeLast(6).uppercase()) }

    val currentColor = remember(hue, saturation, value) {
        Color(AndroidColor.HSVToColor(floatArrayOf(hue, saturation, value)))
    }
    val currentHex = remember(currentColor) { currentColor.toHexString(includeAlpha = true) }

    fun updateHsv(h: Float, s: Float, v: Float) {
        hue = h.coerceIn(0f, 360f)
        saturation = s.coerceIn(0f, 1f)
        value = v.coerceIn(0f, 1f)
        val newHex = Color(AndroidColor.HSVToColor(floatArrayOf(hue, saturation, value)))
            .toHexString(includeAlpha = true)
        hexInput = newHex.removePrefix("#").takeLast(6)
        if (isGradient) {
            if (editingGradientStop == 0) gradStartHex = newHex
            else gradEndHex = newHex
        }
    }

    fun syncFromHex(hex: String) {
        val cInt = parseHexColorInt(hex, AndroidColor.WHITE)
        val hsv = FloatArray(3)
        AndroidColor.colorToHSV(cInt, hsv)
        hue = hsv[0]
        saturation = hsv[1]
        value = hsv[2]
        val normalized = Color(cInt).toHexString(includeAlpha = true)
        hexInput = normalized.removePrefix("#").takeLast(6).uppercase()
        if (isGradient) {
            if (editingGradientStop == 0) gradStartHex = normalized
            else gradEndHex = normalized
        }
    }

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
                .padding(horizontal = 20.dp)
                .padding(bottom = 28.dp),
            verticalArrangement = Arrangement.spacedBy(14.dp)
        ) {
            // Header
            Row(
                modifier = Modifier.fillMaxWidth(),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.SpaceBetween
            ) {
                Text(text = title, style = MaterialTheme.typography.titleMedium)
                IconButton(
                    onClick = onDismiss,
                    modifier = Modifier.testTag("color_picker_close_button")
                ) {
                    Icon(Icons.Rounded.Close, contentDescription = "Close color picker")
                }
            }

            // Solid / Gradient toggle
            if (allowGradient) {
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .clip(RoundedCornerShape(50))
                        .background(CapChip)
                        .padding(3.dp)
                ) {
                    listOf("Solid" to false, "Gradient" to true).forEach { (label, grad) ->
                        val active = isGradient == grad
                        Box(
                            modifier = Modifier
                                .weight(1f)
                                .height(38.dp)
                                .clip(RoundedCornerShape(50))
                                .background(if (active) CapTextPrimary else Color.Transparent)
                                .clickable { isGradient = grad },
                            contentAlignment = Alignment.Center
                        ) {
                            Text(
                                text = label,
                                color = if (active) CapBackground else CapTextSecondary,
                                fontWeight = FontWeight.SemiBold,
                                fontSize = 13.sp
                            )
                        }
                    }
                }
            }

            // Gradient stops + preview
            if (isGradient) {
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(10.dp)
                ) {
                    GradientStopChip(
                        label = "Color 1",
                        hex = gradStartHex,
                        selected = editingGradientStop == 0,
                        onClick = {
                            editingGradientStop = 0
                            syncFromHex(gradStartHex)
                        },
                        modifier = Modifier.weight(1f)
                    )
                    GradientStopChip(
                        label = "Color 2",
                        hex = gradEndHex,
                        selected = editingGradientStop == 1,
                        onClick = {
                            editingGradientStop = 1
                            syncFromHex(gradEndHex)
                        },
                        modifier = Modifier.weight(1f)
                    )
                }

                // Live gradient preview bar + angle
                Box(
                    modifier = Modifier
                        .fillMaxWidth()
                        .height(32.dp)
                        .clip(RoundedCornerShape(10.dp))
                        .background(
                            Brush.horizontalGradient(
                                listOf(
                                    parseHexColor(gradStartHex, Color.White),
                                    parseHexColor(gradEndHex, CapSelectionYellow)
                                )
                            )
                        )
                        .border(1.dp, CapDivider, RoundedCornerShape(10.dp))
                )

                Row(
                    modifier = Modifier.fillMaxWidth(),
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Text("Angle ${gradAngle.toInt()}°", fontSize = 12.sp, color = CapTextSecondary)
                    Spacer(Modifier.width(12.dp))
                    Slider(
                        value = gradAngle,
                        onValueChange = { gradAngle = it },
                        valueRange = 0f..360f,
                        modifier = Modifier.weight(1f),
                        colors = SliderDefaults.colors(
                            thumbColor = CapTextPrimary,
                            activeTrackColor = CapSelectionYellow
                        )
                    )
                }
            }

            // 2D Saturation / Brightness canvas
            Box(
                modifier = Modifier
                    .fillMaxWidth()
                    .height(170.dp)
                    .clip(RoundedCornerShape(14.dp))
                    .pointerInput(hue, isGradient, editingGradientStop) {
                        detectTapGestures { offset ->
                            updateHsv(
                                hue,
                                (offset.x / size.width).coerceIn(0f, 1f),
                                (1f - offset.y / size.height).coerceIn(0f, 1f)
                            )
                        }
                    }
                    .pointerInput(hue, isGradient, editingGradientStop) {
                        detectDragGestures { change, _ ->
                            change.consume()
                            updateHsv(
                                hue,
                                (change.position.x / size.width).coerceIn(0f, 1f),
                                (1f - change.position.y / size.height).coerceIn(0f, 1f)
                            )
                        }
                    }
            ) {
                Canvas(modifier = Modifier.fillMaxSize()) {
                    val pureHue = Color(AndroidColor.HSVToColor(floatArrayOf(hue, 1f, 1f)))
                    drawRect(
                        brush = Brush.horizontalGradient(listOf(Color.White, pureHue))
                    )
                    drawRect(
                        brush = Brush.verticalGradient(listOf(Color.Transparent, Color.Black))
                    )
                    val cx = saturation * size.width
                    val cy = (1f - value) * size.height
                    drawCircle(
                        color = Color.Black.copy(alpha = 0.5f),
                        radius = 12.dp.toPx(),
                        center = Offset(cx, cy),
                        style = Stroke(width = 3.dp.toPx())
                    )
                    drawCircle(
                        color = Color.White,
                        radius = 10.dp.toPx(),
                        center = Offset(cx, cy),
                        style = Stroke(width = 2.5.dp.toPx())
                    )
                }
            }

            // Hue rainbow bar
            val rainbow = remember {
                listOf(
                    Color.Red, Color.Yellow, Color.Green, Color.Cyan,
                    Color.Blue, Color.Magenta, Color.Red
                )
            }
            Box(
                modifier = Modifier
                    .fillMaxWidth()
                    .height(28.dp)
                    .clip(RoundedCornerShape(50))
                    .pointerInput(saturation, value, isGradient, editingGradientStop) {
                        detectTapGestures { offset ->
                            updateHsv(
                                ((offset.x / size.width) * 360f).coerceIn(0f, 360f),
                                saturation,
                                value
                            )
                        }
                    }
                    .pointerInput(saturation, value, isGradient, editingGradientStop) {
                        detectDragGestures { change, _ ->
                            change.consume()
                            updateHsv(
                                ((change.position.x / size.width) * 360f).coerceIn(0f, 360f),
                                saturation,
                                value
                            )
                        }
                    }
            ) {
                Canvas(modifier = Modifier.fillMaxSize()) {
                    drawRect(brush = Brush.horizontalGradient(rainbow))
                    val hx = (hue / 360f) * size.width
                    drawCircle(
                        color = Color.White,
                        radius = size.height / 2f - 2.dp.toPx(),
                        center = Offset(hx.coerceIn(10f, size.width - 10f), size.height / 2f),
                        style = Stroke(width = 3.dp.toPx())
                    )
                }
            }

            // Hex input + Eyedropper + preview dot
            Row(
                modifier = Modifier.fillMaxWidth(),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(10.dp)
            ) {
                Box(
                    modifier = Modifier
                        .size(44.dp)
                        .clip(RoundedCornerShape(12.dp))
                        .background(currentColor)
                        .border(1.dp, CapDivider, RoundedCornerShape(12.dp))
                )
                OutlinedTextField(
                    value = hexInput,
                    onValueChange = { raw ->
                        val clean = raw.uppercase().filter { it in "0123456789ABCDEF" }.take(6)
                        hexInput = clean
                        if (clean.length == 6) {
                            val parsed = parseHexColorInt("#FF$clean", -1)
                            if (parsed != -1) {
                                val hsv = FloatArray(3)
                                AndroidColor.colorToHSV(parsed, hsv)
                                hue = hsv[0]
                                saturation = hsv[1]
                                value = hsv[2]
                                if (isGradient) {
                                    val fullHex = "#FF$clean"
                                    if (editingGradientStop == 0) gradStartHex = fullHex
                                    else gradEndHex = fullHex
                                }
                            }
                        }
                    },
                    prefix = { Text("#", fontFamily = JetBrainsMonoFontFamily, color = CapTextSecondary) },
                    singleLine = true,
                    textStyle = MaterialTheme.typography.bodyMedium.copy(
                        fontFamily = JetBrainsMonoFontFamily,
                        color = CapTextPrimary
                    ),
                    modifier = Modifier
                        .weight(1f)
                        .testTag("color_hex_input"),
                    colors = OutlinedTextFieldDefaults.colors(
                        focusedBorderColor = CapSelectionYellow,
                        unfocusedBorderColor = CapDivider,
                        focusedContainerColor = CapChip,
                        unfocusedContainerColor = CapChip
                    ),
                    shape = RoundedCornerShape(12.dp)
                )
                IconButton(
                    onClick = {
                        onPickEyedropper { sampled ->
                            val hex = sampled.toHexString(includeAlpha = true)
                            syncFromHex(hex)
                        }
                    },
                    modifier = Modifier
                        .size(48.dp)
                        .clip(RoundedCornerShape(12.dp))
                        .background(CapChip)
                        .testTag("color_eyedropper_button")
                ) {
                    Icon(
                        imageVector = Icons.Outlined.Colorize,
                        contentDescription = "Sample color from video frame",
                        tint = CapTextPrimary
                    )
                }
            }

            // Saved unlimited swatches row
            Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
                Text(
                    text = "Saved swatches (long-press to delete)",
                    style = MaterialTheme.typography.labelMedium,
                    color = CapTextSecondary
                )
                LazyRow(
                    horizontalArrangement = Arrangement.spacedBy(10.dp),
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    item {
                        Box(
                            modifier = Modifier
                                .size(48.dp)
                                .clip(CircleShape)
                                .background(CapChip)
                                .border(1.dp, CapDivider, CircleShape)
                                .clickable { onAddSwatch(currentHex) }
                                .testTag("add_swatch_button"),
                            contentAlignment = Alignment.Center
                        ) {
                            Icon(
                                imageVector = Icons.Outlined.Add,
                                contentDescription = "Save current color swatch",
                                tint = CapTextPrimary
                            )
                        }
                    }
                    items(swatches, key = { it.id }) { swatch ->
                        val swColor = parseHexColor(swatch.colorHex, Color.White)
                        val isMatch = currentHex.equals(swatch.colorHex, ignoreCase = true)
                        Box(
                            modifier = Modifier
                                .size(48.dp)
                                .clip(CircleShape)
                                .background(swColor)
                                .border(
                                    width = if (isMatch) 2.5.dp else 1.dp,
                                    color = if (isMatch) CapSelectionYellow else CapDivider,
                                    shape = CircleShape
                                )
                                .combinedClickable(
                                    onClick = { syncFromHex(swatch.colorHex) },
                                    onLongClick = { onDeleteSwatch(swatch.id) }
                                ),
                            contentAlignment = Alignment.Center
                        ) {
                            if (isMatch) {
                                Icon(
                                    Icons.Rounded.Check,
                                    contentDescription = "Selected color",
                                    tint = if (swColor.red * 0.3f + swColor.green * 0.6f + swColor.blue * 0.1f > 0.55f) {
                                        Color.Black
                                    } else Color.White,
                                    modifier = Modifier.size(18.dp)
                                )
                            }
                        }
                    }
                }
            }

            // Apply button
            Button(
                onClick = {
                    if (isGradient) {
                        onApplyGradient(gradStartHex, gradEndHex, gradAngle)
                    } else {
                        onApplySolid(currentHex)
                    }
                    onDismiss()
                },
                modifier = Modifier
                    .fillMaxWidth()
                    .height(50.dp)
                    .testTag("apply_color_button"),
                shape = RoundedCornerShape(50),
                colors = ButtonDefaults.buttonColors(
                    containerColor = CapTextPrimary,
                    contentColor = CapBackground
                )
            ) {
                Text(
                    text = if (isGradient) "Apply gradient" else "Apply color",
                    fontWeight = FontWeight.SemiBold
                )
            }
        }
    }
}

@Composable
private fun GradientStopChip(
    label: String,
    hex: String,
    selected: Boolean,
    onClick: () -> Unit,
    modifier: Modifier = Modifier
) {
    Row(
        modifier = modifier
            .height(48.dp)
            .clip(RoundedCornerShape(12.dp))
            .background(CapActiveSegment)
            .border(
                width = if (selected) 1.5.dp else 1.dp,
                color = if (selected) CapSelectionYellow else CapDivider,
                shape = RoundedCornerShape(12.dp)
            )
            .clickable(onClick = onClick)
            .padding(horizontal = 12.dp),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(8.dp)
    ) {
        Box(
            modifier = Modifier
                .size(22.dp)
                .clip(CircleShape)
                .background(parseHexColor(hex, Color.White))
                .border(1.dp, CapDivider, CircleShape)
        )
        Text(text = label, fontSize = 13.sp, color = CapTextPrimary, fontWeight = FontWeight.Medium)
    }
}
