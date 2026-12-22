package com.example.ui.components

import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.LinearEasing
import androidx.compose.animation.core.tween
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.gestures.detectDragGestures
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.PlayArrow
import androidx.compose.material.icons.rounded.Refresh
import androidx.compose.material3.Icon
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.PathEffect
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.example.data.model.EasingCurve
import com.example.data.model.cubicBezierEase
import com.example.data.model.easingPresets
import com.example.ui.theme.CapAccentCyan
import com.example.ui.theme.CapBackground
import com.example.ui.theme.CapChip
import com.example.ui.theme.CapDivider
import com.example.ui.theme.CapSelectionYellow
import com.example.ui.theme.CapSurfaceElevated
import com.example.ui.theme.CapTextPrimary
import com.example.ui.theme.CapTextSecondary
import com.example.ui.theme.CapTextTimestamp
import com.example.ui.theme.JetBrainsMonoFontFamily
import java.util.Locale
import kotlin.math.hypot

/**
 * Interactive Cubic Bezier motion graph editor with draggable P1/P2 handles,
 * live motion preview dot, overshoot support, and 10 anime/reel easing presets.
 */
@Composable
fun EasingGraphEditor(
    curve: EasingCurve,
    onCurveChange: (EasingCurve) -> Unit,
    onPreviewLine: () -> Unit,
    modifier: Modifier = Modifier
) {
    val latestCurve by rememberUpdatedState(curve)
    val latestOnChange by rememberUpdatedState(onCurveChange)

    var draggingHandle by remember { mutableIntStateOf(0) } // 0=none, 1=P1, 2=P2
    var previewTrigger by remember { mutableIntStateOf(0) }
    val animProgress = remember { Animatable(0f) }

    LaunchedEffect(curve, previewTrigger) {
        animProgress.snapTo(0f)
        animProgress.animateTo(
            targetValue = 1f,
            animationSpec = tween(durationMillis = 900, easing = LinearEasing)
        )
    }

    val yMin = -0.35f
    val yMax = 1.45f
    val ySpan = yMax - yMin

    Column(
        modifier = modifier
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
            Column {
                Text(
                    text = "Smooth Motion Graph",
                    fontSize = 13.sp,
                    fontWeight = FontWeight.SemiBold,
                    color = CapTextPrimary
                )
                Text(
                    text = String.format(
                        Locale.US,
                        "%s • (%.2f, %.2f, %.2f, %.2f)",
                        curve.presetName,
                        curve.x1,
                        curve.y1,
                        curve.x2,
                        curve.y2
                    ),
                    fontFamily = JetBrainsMonoFontFamily,
                    fontSize = 10.sp,
                    color = CapAccentCyan
                )
            }
            Row(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                Box(
                    modifier = Modifier
                        .size(30.dp)
                        .clip(RoundedCornerShape(8.dp))
                        .background(CapBackground)
                        .border(1.dp, CapDivider, RoundedCornerShape(8.dp))
                        .clickable {
                            val reset = EasingCurve()
                            onCurveChange(reset)
                            previewTrigger++
                        },
                    contentAlignment = Alignment.Center
                ) {
                    Icon(
                        Icons.Rounded.Refresh,
                        contentDescription = "Reset curve",
                        tint = CapTextSecondary,
                        modifier = Modifier.size(16.dp)
                    )
                }
                Row(
                    modifier = Modifier
                        .clip(RoundedCornerShape(50))
                        .background(CapSelectionYellow)
                        .clickable {
                            previewTrigger++
                            onPreviewLine()
                        }
                        .padding(horizontal = 10.dp, vertical = 6.dp),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(3.dp)
                ) {
                    Icon(
                        Icons.Rounded.PlayArrow,
                        contentDescription = "Preview curve on line",
                        tint = CapBackground,
                        modifier = Modifier.size(14.dp)
                    )
                    Text("Play", fontSize = 11.sp, fontWeight = FontWeight.Bold, color = CapBackground)
                }
            }
        }

        // Interactive Graph Canvas
        Box(
            modifier = Modifier
                .fillMaxWidth()
                .height(178.dp)
                .clip(RoundedCornerShape(12.dp))
                .background(CapBackground)
                .border(1.dp, CapDivider, RoundedCornerShape(12.dp))
                .testTag("easing_graph_canvas")
        ) {
            var activeW by remember { mutableStateOf(1f) }
            var activeH by remember { mutableStateOf(1f) }

            Canvas(
                modifier = Modifier
                    .fillMaxWidth()
                    .height(178.dp)
                    .pointerInput(Unit) {
                        val pad = 22.dp.toPx()
                        detectDragGestures(
                            onDragStart = { startOffset ->
                                val w = (size.width - pad * 2f).coerceAtLeast(1f)
                                val h = (size.height - pad * 2f).coerceAtLeast(1f)
                                val c = latestCurve
                                val p1 = Offset(pad + c.x1 * w, pad + ((yMax - c.y1) / ySpan) * h)
                                val p2 = Offset(pad + c.x2 * w, pad + ((yMax - c.y2) / ySpan) * h)
                                val d1 = hypot((startOffset.x - p1.x).toDouble(), (startOffset.y - p1.y).toDouble())
                                val d2 = hypot((startOffset.x - p2.x).toDouble(), (startOffset.y - p2.y).toDouble())
                                draggingHandle = when {
                                    d1 <= d2 && d1 <= 68f -> 1
                                    d2 <= 68f -> 2
                                    else -> 0
                                }
                            },
                            onDragEnd = {
                                draggingHandle = 0
                                previewTrigger++
                            },
                            onDragCancel = { draggingHandle = 0 },
                            onDrag = { change, _ ->
                                if (draggingHandle == 0) return@detectDragGestures
                                change.consume()
                                val w = (size.width - pad * 2f).coerceAtLeast(1f)
                                val h = (size.height - pad * 2f).coerceAtLeast(1f)
                                val nx = ((change.position.x - pad) / w).coerceIn(0f, 1f)
                                val ny = (yMax - ((change.position.y - pad) / h) * ySpan).coerceIn(yMin, yMax)
                                val c = latestCurve
                                val updated = if (draggingHandle == 1) {
                                    c.copy(x1 = nx, y1 = ny, presetName = "Custom")
                                } else {
                                    c.copy(x2 = nx, y2 = ny, presetName = "Custom")
                                }
                                latestOnChange(updated)
                            }
                        )
                    }
            ) {
                activeW = size.width
                activeH = size.height
                val pad = 22.dp.toPx()
                val w = (size.width - pad * 2f).coerceAtLeast(1f)
                val h = (size.height - pad * 2f).coerceAtLeast(1f)

                fun toScreen(gx: Float, gy: Float): Offset =
                    Offset(pad + gx * w, pad + ((yMax - gy) / ySpan) * h)

                val p0 = toScreen(0f, 0f)
                val p3 = toScreen(1f, 1f)
                val p1 = toScreen(curve.x1, curve.y1)
                val p2 = toScreen(curve.x2, curve.y2)

                // Safe zone box [0..1] x [0..1]
                val zoneTopLeft = toScreen(0f, 1f)
                val zoneBottomRight = toScreen(1f, 0f)
                drawRect(
                    color = Color(0xFF10241C).copy(alpha = 0.7f),
                    topLeft = zoneTopLeft,
                    size = androidx.compose.ui.geometry.Size(
                        zoneBottomRight.x - zoneTopLeft.x,
                        zoneBottomRight.y - zoneTopLeft.y
                    )
                )

                // Subtle gridlines inside [0..1]
                for (step in 0..4) {
                    val f = step / 4f
                    val gx = toScreen(f, 0f).x
                    drawLine(
                        color = CapDivider.copy(alpha = if (step == 0 || step == 4) 0.9f else 0.35f),
                        start = Offset(gx, zoneTopLeft.y),
                        end = Offset(gx, zoneBottomRight.y),
                        strokeWidth = 1f
                    )
                    val gy = toScreen(0f, f).y
                    drawLine(
                        color = CapDivider.copy(alpha = if (step == 0 || step == 4) 0.9f else 0.35f),
                        start = Offset(zoneTopLeft.x, gy),
                        end = Offset(zoneBottomRight.x, gy),
                        strokeWidth = 1f
                    )
                }

                // Dashed linear reference
                drawLine(
                    color = CapTextTimestamp.copy(alpha = 0.45f),
                    start = p0,
                    end = p3,
                    strokeWidth = 2f,
                    pathEffect = PathEffect.dashPathEffect(floatArrayOf(8f, 8f), 0f)
                )

                // Handle tangent arms
                drawLine(color = CapAccentCyan.copy(alpha = 0.65f), start = p0, end = p1, strokeWidth = 2.2f)
                drawLine(color = CapSelectionYellow.copy(alpha = 0.65f), start = p3, end = p2, strokeWidth = 2.2f)

                // Cubic Bezier curve path
                val bezierPath = Path().apply {
                    moveTo(p0.x, p0.y)
                    cubicTo(p1.x, p1.y, p2.x, p2.y, p3.x, p3.y)
                }
                drawPath(
                    path = bezierPath,
                    color = CapSelectionYellow.copy(alpha = 0.25f),
                    style = Stroke(width = 8.dp.toPx(), cap = StrokeCap.Round)
                )
                drawPath(
                    path = bezierPath,
                    color = CapSelectionYellow,
                    style = Stroke(width = 3.dp.toPx(), cap = StrokeCap.Round)
                )

                // Live animated dot showing true easing feel
                val t = animProgress.value
                val easedY = cubicBezierEase(t, curve)
                val dotPos = toScreen(t, easedY)
                drawCircle(color = Color.White.copy(alpha = 0.32f), radius = 10.dp.toPx(), center = dotPos)
                drawCircle(color = Color.White, radius = 4.5.dp.toPx(), center = dotPos)

                // Anchor endpoints
                drawCircle(color = CapTextPrimary, radius = 4.5.dp.toPx(), center = p0)
                drawCircle(color = CapTextPrimary, radius = 4.5.dp.toPx(), center = p3)

                // Draggable P1 & P2 handles
                val r1 = if (draggingHandle == 1) 11.dp.toPx() else 8.5.dp.toPx()
                val r2 = if (draggingHandle == 2) 11.dp.toPx() else 8.5.dp.toPx()
                drawCircle(color = CapBackground, radius = r1 + 2f, center = p1)
                drawCircle(color = CapAccentCyan, radius = r1, center = p1)
                drawCircle(color = CapBackground, radius = r2 + 2f, center = p2)
                drawCircle(color = CapSelectionYellow, radius = r2, center = p2)
            }
        }

        // Live horizontal motion preview track
        Box(
            modifier = Modifier
                .fillMaxWidth()
                .height(22.dp)
                .clip(RoundedCornerShape(50))
                .background(CapBackground)
                .border(1.dp, CapDivider, RoundedCornerShape(50))
        ) {
            Canvas(modifier = Modifier.fillMaxWidth().height(22.dp)) {
                val pad = 12.dp.toPx()
                val span = (size.width - pad * 2f).coerceAtLeast(1f)
                val eased = cubicBezierEase(animProgress.value, curve)
                val x = pad + (eased * span).coerceIn(-6f, size.width - pad + 6f)
                drawCircle(
                    color = CapSelectionYellow.copy(alpha = 0.3f),
                    radius = 9.dp.toPx(),
                    center = Offset(x, size.height / 2f)
                )
                drawCircle(
                    color = CapSelectionYellow,
                    radius = 5.5.dp.toPx(),
                    center = Offset(x, size.height / 2f)
                )
            }
        }

        // Built-in Curve Presets Row
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .horizontalScroll(rememberScrollState()),
            horizontalArrangement = Arrangement.spacedBy(6.dp)
        ) {
            easingPresets.forEach { preset ->
                val selected = curve.presetName == preset.presetName
                Row(
                    modifier = Modifier
                        .clip(RoundedCornerShape(10.dp))
                        .background(if (selected) CapActivePresetBg else CapChip)
                        .border(
                            1.dp,
                            if (selected) CapSelectionYellow else CapDivider,
                            RoundedCornerShape(10.dp)
                        )
                        .clickable {
                            onCurveChange(preset)
                            previewTrigger++
                            onPreviewLine()
                        }
                        .padding(horizontal = 9.dp, vertical = 6.dp),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(5.dp)
                ) {
                    Canvas(modifier = Modifier.size(18.dp)) {
                        val p0 = Offset(1f, size.height - 2f)
                        val p3 = Offset(size.width - 1f, 2f)
                        val p1 = Offset(1f + preset.x1 * (size.width - 2f), (size.height - 2f) - preset.y1.coerceIn(-0.2f, 1.2f) * (size.height - 4f))
                        val p2 = Offset(1f + preset.x2 * (size.width - 2f), (size.height - 2f) - preset.y2.coerceIn(-0.2f, 1.2f) * (size.height - 4f))
                        val path = Path().apply {
                            moveTo(p0.x, p0.y)
                            cubicTo(p1.x, p1.y, p2.x, p2.y, p3.x, p3.y)
                        }
                        drawPath(
                            path = path,
                            color = if (selected) CapSelectionYellow else CapAccentCyan,
                            style = Stroke(width = 2.dp.toPx(), cap = StrokeCap.Round)
                        )
                    }
                    Text(
                        text = preset.presetName,
                        fontSize = 11.sp,
                        fontWeight = if (selected) FontWeight.Bold else FontWeight.Medium,
                        color = if (selected) CapSelectionYellow else CapTextPrimary
                    )
                }
            }
        }
        Spacer(Modifier.height(2.dp))
    }
}

private val CapActivePresetBg = Color(0xFF153829)
