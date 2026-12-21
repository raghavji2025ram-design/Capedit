package com.example.ui.components

import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.gestures.detectDragGestures
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.Lock
import androidx.compose.material.icons.rounded.RotateRight
import androidx.compose.material3.Icon
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.alpha
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.PathEffect
import androidx.compose.ui.graphics.Shadow
import androidx.compose.ui.graphics.StrokeJoin
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontStyle
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextDecoration
import androidx.compose.ui.unit.IntOffset
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.example.data.model.CaptionAnimation
import com.example.data.model.Project
import com.example.data.model.Style
import com.example.data.model.effectiveStyleFor
import com.example.data.model.parseHexColor
import com.example.data.model.snapRotationAngle
import com.example.media.FontManager
import com.example.ui.theme.CapAccentCyan
import com.example.ui.theme.CapBackground
import com.example.ui.theme.CapSelectionYellow
import com.example.ui.theme.JetBrainsMonoFontFamily
import kotlin.math.PI
import kotlin.math.abs
import kotlin.math.cos
import kotlin.math.pow
import kotlin.math.roundToInt
import kotlin.math.sin

@OptIn(ExperimentalLayoutApi::class)
@Composable
fun CaptionOverlay(
    project: Project,
    playbackMs: Long,
    showBoundingBox: Boolean,
    selectedWordIds: Set<String>,
    onDragStart: () -> Unit = {},
    onDragOffset: (Float, Float) -> Unit,
    onRotateStart: () -> Unit = {},
    onRotateChange: (Float) -> Unit = {},
    onToggleRotationLock: () -> Unit = {},
    modifier: Modifier = Modifier
) {
    val activeSegment = project.segments.firstOrNull { playbackMs in it.start..it.end }
        ?: if (showBoundingBox) {
            project.segments.firstOrNull { seg -> seg.words.any { it.id in selectedWordIds } }
                ?: project.segments.firstOrNull()
        } else null

    if (activeSegment == null || activeSegment.words.isEmpty()) return

    val density = LocalDensity.current
    val latestOffsetX by rememberUpdatedState(project.boxOffsetX)
    val latestOffsetY by rememberUpdatedState(project.boxOffsetY)
    val latestRotation by rememberUpdatedState(project.globalStyle.rotationDeg)
    val latestLocked by rememberUpdatedState(project.globalStyle.rotationLocked)
    val latestOnDragStart by rememberUpdatedState(onDragStart)
    val latestOnDragOffset by rememberUpdatedState(onDragOffset)
    val latestOnRotateStart by rememberUpdatedState(onRotateStart)
    val latestOnRotateChange by rememberUpdatedState(onRotateChange)

    var isRotating by remember { mutableStateOf(false) }
    var isDraggingBox by remember { mutableStateOf(false) }

    val boxRotationDeg = project.globalStyle.rotationDeg
    val isLocked = project.globalStyle.rotationLocked
    val (_, isSnappedCardinal) = snapRotationAngle(boxRotationDeg, thresholdDeg = 0.6f)
    val isCenteredX = abs(project.boxOffsetX) <= 0.015f
    val isCenteredY = abs(project.boxOffsetY) <= 0.015f

    BoxWithConstraints(
        modifier = modifier
            .fillMaxSize()
            .then(
                if (showBoundingBox) {
                    Modifier.pointerInput(project.id) {
                        var rawDragX = 0f
                        var rawDragY = 0f
                        detectDragGestures(
                            onDragStart = {
                                isDraggingBox = true
                                rawDragX = latestOffsetX
                                rawDragY = latestOffsetY
                                latestOnDragStart()
                            },
                            onDragEnd = { isDraggingBox = false },
                            onDragCancel = { isDraggingBox = false },
                            onDrag = { change, dragAmount ->
                                change.consume()
                                val w = size.width.toFloat().coerceAtLeast(1f)
                                val h = size.height.toFloat().coerceAtLeast(1f)
                                rawDragX = (rawDragX + dragAmount.x / w).coerceIn(-0.44f, 0.44f)
                                rawDragY = (rawDragY + dragAmount.y / h).coerceIn(-0.46f, 0.46f)
                                val outX = if (abs(rawDragX) < 0.012f) 0f else rawDragX
                                val outY = if (abs(rawDragY) < 0.012f) 0f else rawDragY
                                latestOnDragOffset(outX, outY)
                            }
                        )
                    }
                } else Modifier
            )
    ) {
        val containerMaxWidth = maxWidth
        val boxW = with(density) { containerMaxWidth.toPx() }
        val boxH = with(density) { maxHeight.toPx() }

        // Subtle alignment guide lines when dragging, rotating, or snapped near center/cardinal angles
        if (showBoundingBox && (isDraggingBox || isRotating || (abs(boxRotationDeg) > 0.1f && isSnappedCardinal))) {
            Canvas(modifier = Modifier.fillMaxSize()) {
                val cx = size.width * (0.5f + project.boxOffsetX)
                val cy = size.height * (0.5f + project.boxOffsetY)
                val dash = PathEffect.dashPathEffect(floatArrayOf(10f, 8f), 0f)
                val guideColor = if (isSnappedCardinal && isRotating) CapAccentCyan.copy(alpha = 0.78f)
                else if (isDraggingBox && (isCenteredX || isCenteredY)) CapSelectionYellow.copy(alpha = 0.72f)
                else Color.White.copy(alpha = 0.28f)

                drawLine(
                    color = if (isDraggingBox && isCenteredY) CapSelectionYellow.copy(alpha = 0.85f) else guideColor,
                    start = Offset(0f, cy),
                    end = Offset(size.width, cy),
                    strokeWidth = if (isDraggingBox && isCenteredY) 2f else 1.5f,
                    pathEffect = dash
                )
                drawLine(
                    color = if (isDraggingBox && isCenteredX) CapSelectionYellow.copy(alpha = 0.85f) else guideColor,
                    start = Offset(cx, 0f),
                    end = Offset(cx, size.height),
                    strokeWidth = if (isDraggingBox && isCenteredX) 2f else 1.5f,
                    pathEffect = dash
                )
            }
        }

        val previewScale = (maxWidth.value / 340f).coerceIn(0.45f, 1.15f)

        val segAnim = if (activeSegment.animation != CaptionAnimation.NONE) {
            activeSegment.animation
        } else {
            project.globalStyle.animation ?: CaptionAnimation.NONE
        }
        val elapsed = (playbackMs - activeSegment.start).coerceAtLeast(0L)
        val dur = activeSegment.animationDurationMs.coerceIn(100L, 10_000L).toFloat()
        val isPlayingSeg = playbackMs in activeSegment.start..activeSegment.end
        val p = if (isPlayingSeg) (elapsed / dur).coerceIn(0f, 1f) else 1f
        val timeSec = elapsed / 1000f

        val segScale = when (segAnim) {
            CaptionAnimation.POP_IN -> when {
                p < 0.58f -> 0.58f + (p / 0.58f) * 0.50f
                p < 1f -> 1.08f - ((p - 0.58f) / 0.42f) * 0.08f
                else -> 1f
            }
            CaptionAnimation.SOFT_ZOOM -> {
                val eased = 1f - (1f - p).pow(4)
                0.86f + 0.14f * eased
            }
            CaptionAnimation.CINEMATIC_ZOOM -> {
                val eased = easeOutCubic(p)
                0.90f + 0.20f * eased
            }
            CaptionAnimation.BLUR_REVEAL -> {
                1.08f - 0.08f * easeOutCubic(p)
            }
            CaptionAnimation.HEARTBEAT -> {
                if (isPlayingSeg) {
                    val beat = ((timeSec * 1.65f) % 1f)
                    val thump1 = if (beat < 0.16f) sin((beat / 0.16f) * PI.toFloat()) else 0f
                    val thump2 = if (beat in 0.22f..0.38f) sin(((beat - 0.22f) / 0.16f) * PI.toFloat()) * 0.65f else 0f
                    1f + 0.11f * (thump1 + thump2)
                } else 1f
            }
            CaptionAnimation.GLITCH_SNAP -> {
                if (p < 0.45f) 1f + sin(p * 42f) * 0.08f * (1f - p / 0.45f) else 1f
            }
            else -> 1f
        }
        val segAlpha = when (segAnim) {
            CaptionAnimation.POP_IN -> (p * 2.8f).coerceIn(0f, 1f)
            CaptionAnimation.FADE, CaptionAnimation.SLIDE_UP, CaptionAnimation.SLIDE_LEFT -> easeOutCubic(p)
            CaptionAnimation.SMOOTH_RISE, CaptionAnimation.SOFT_ZOOM, CaptionAnimation.CINEMATIC_ZOOM -> (1f - (1f - p).pow(3)).coerceIn(0f, 1f)
            CaptionAnimation.BLUR_REVEAL -> easeOutCubic(p).coerceIn(0.18f, 1f)
            CaptionAnimation.FLOAT_DRIFT -> (p * 2.4f).coerceIn(0f, 1f)
            CaptionAnimation.SPARKLE_FADE -> (easeOutCubic(p) * (0.90f + 0.10f * sin(timeSec * 5.2f))).coerceIn(0f, 1f)
            CaptionAnimation.GLITCH_SNAP -> if (p < 0.35f && sin(p * 65f) > 0.55f) 0.55f else 1f
            else -> 1f
        }
        val segShiftX = when (segAnim) {
            CaptionAnimation.SLIDE_LEFT -> (1f - easeOutQuint(p)) * 78f * previewScale
            CaptionAnimation.FLOAT_DRIFT -> if (isPlayingSeg) sin(timeSec * 1.4f) * 7f * previewScale else 0f
            CaptionAnimation.GLITCH_SNAP -> if (p < 0.48f) sin(p * 74f) * 14f * previewScale * (1f - p / 0.48f) else 0f
            else -> 0f
        }
        val segShiftY = when (segAnim) {
            CaptionAnimation.SLIDE_UP -> (1f - easeOutCubic(p)) * 28f * previewScale
            CaptionAnimation.SMOOTH_RISE -> (1f - easeOutQuint(p)) * 34f * previewScale
            CaptionAnimation.FLOAT_DRIFT -> if (isPlayingSeg) cos(timeSec * 1.85f) * 8f * previewScale else 0f
            CaptionAnimation.SPARKLE_FADE -> (1f - easeOutCubic(p)) * 18f * previewScale
            else -> 0f
        }
        val segBlurAmount = when (segAnim) {
            CaptionAnimation.BLUR_REVEAL -> (1f - easeOutCubic(p)).coerceIn(0f, 1f)
            CaptionAnimation.SPARKLE_FADE -> ((1f - easeOutCubic(p)) * 0.45f).coerceIn(0f, 1f)
            else -> 0f
        }
        val segGlowBoost = when (segAnim) {
            CaptionAnimation.GLOW_PULSE -> if (isPlayingSeg) 0.65f + 0.55f * (0.5f + 0.5f * sin(timeSec * 4.2f)) else 0.7f
            CaptionAnimation.SPARKLE_FADE -> if (isPlayingSeg) 0.35f + 0.25f * (0.5f + 0.5f * sin(timeSec * 5.8f)) else 0f
            else -> 0f
        }

        val totalChars = activeSegment.words.sumOf { it.visibleText.length }.coerceAtLeast(1)
        val visibleChars = if (segAnim == CaptionAnimation.TYPEWRITER) {
            (p * totalChars).toInt()
        } else totalChars

        val wavePhase = if (segAnim == CaptionAnimation.WAVE && isPlayingSeg) {
            (elapsed / 260f)
        } else 0f

        Box(
            modifier = Modifier
                .align(Alignment.Center)
                .offset {
                    IntOffset(
                        x = (project.boxOffsetX * boxW).roundToInt(),
                        y = (project.boxOffsetY * boxH).roundToInt()
                    )
                }
                .graphicsLayer {
                    rotationZ = boxRotationDeg
                }
        ) {
            // Main caption box with border & smooth base motion
            Box(
                modifier = Modifier
                    .then(
                        if (showBoundingBox) {
                            val borderColor = when {
                                isLocked -> CapAccentCyan.copy(alpha = 0.9f)
                                isRotating && isSnappedCardinal -> CapAccentCyan
                                else -> CapSelectionYellow.copy(alpha = 0.92f)
                            }
                            Modifier
                                .border(
                                    width = if (isRotating || isLocked) 1.5.dp else 1.dp,
                                    color = borderColor,
                                    shape = RoundedCornerShape(6.dp)
                                )
                                .padding(horizontal = 8.dp, vertical = 5.dp)
                        } else Modifier
                    )
                    .graphicsLayer {
                        scaleX = segScale
                        scaleY = segScale
                        translationX = segShiftX
                        translationY = segShiftY
                        alpha = segAlpha
                    }
                    .widthIn(max = containerMaxWidth * 0.86f)
            ) {
                var charCursor = 0
                FlowRow(
                    horizontalArrangement = Arrangement.spacedBy(
                        (5f * previewScale).dp,
                        Alignment.CenterHorizontally
                    ),
                    verticalArrangement = Arrangement.spacedBy((2f * previewScale).dp),
                    modifier = Modifier.align(Alignment.Center)
                ) {
                    activeSegment.words.forEachIndexed { wIdx, word ->
                        val full = word.visibleText
                        val allowed = (visibleChars - charCursor).coerceIn(0, full.length)
                        charCursor += full.length
                        val shownText = if (segAnim == CaptionAnimation.TYPEWRITER) {
                            full.substring(0, allowed)
                        } else full

                        if (shownText.isNotEmpty()) {
                            val st = effectiveStyleFor(word, project.globalStyle)
                            val isActiveWord = playbackMs in word.start..word.end
                            val wordAnim = st.animation ?: segAnim
                            val wElapsed = (playbackMs - word.start).coerceAtLeast(0L)
                            val wDur = st.animationDurationMs.coerceAtLeast(100L).toFloat()
                            val wp = (wElapsed / wDur).coerceIn(0f, 1f)

                            val hasWordAnim = st.animation != null && st.animation != CaptionAnimation.NONE
                            val wTimeSec = wElapsed / 1000f
                            val wScale = when {
                                wordAnim == CaptionAnimation.WORD_BOUNCE && isActiveWord ->
                                    1f + 0.16f * sin(wp * PI.toFloat()).coerceAtLeast(0f)
                                hasWordAnim && wordAnim == CaptionAnimation.POP_IN && isActiveWord ->
                                    if (wp < 0.58f) 0.58f + (wp / 0.58f) * 0.52f else 1.10f - ((wp - 0.58f) / 0.42f) * 0.10f
                                hasWordAnim && wordAnim == CaptionAnimation.SOFT_ZOOM && isActiveWord ->
                                    0.82f + 0.18f * (1f - (1f - wp).pow(4))
                                hasWordAnim && wordAnim == CaptionAnimation.CINEMATIC_ZOOM && isActiveWord ->
                                    0.88f + 0.22f * easeOutCubic(wp)
                                hasWordAnim && wordAnim == CaptionAnimation.HEARTBEAT && isActiveWord ->
                                    1f + 0.14f * sin(wp * PI.toFloat() * 2f).coerceAtLeast(0f)
                                else -> 1f
                            }

                            val wShiftX = when {
                                hasWordAnim && wordAnim == CaptionAnimation.SLIDE_LEFT && isActiveWord ->
                                    (1f - easeOutQuint(wp)) * 34f * previewScale
                                hasWordAnim && wordAnim == CaptionAnimation.GLITCH_SNAP && isActiveWord && wp < 0.5f ->
                                    sin(wp * 70f) * 8f * previewScale * (1f - wp / 0.5f)
                                else -> 0f
                            }

                            val wShiftY = when {
                                wordAnim == CaptionAnimation.WORD_BOUNCE && isActiveWord ->
                                    -7f * previewScale * sin(wp * PI.toFloat()).coerceAtLeast(0f)
                                hasWordAnim && wordAnim == CaptionAnimation.SLIDE_UP && isActiveWord ->
                                    (1f - easeOutCubic(wp)) * 18f * previewScale
                                hasWordAnim && wordAnim == CaptionAnimation.SMOOTH_RISE && isActiveWord ->
                                    (1f - easeOutQuint(wp)) * 22f * previewScale
                                hasWordAnim && wordAnim == CaptionAnimation.FLOAT_DRIFT && isActiveWord ->
                                    sin(wTimeSec * 2.6f) * 6f * previewScale
                                (segAnim == CaptionAnimation.WAVE || wordAnim == CaptionAnimation.WAVE) &&
                                    isPlayingSeg ->
                                    sin((wavePhase - wIdx * 0.55f).toDouble()).toFloat() * 4.5f * previewScale
                                else -> 0f
                            }

                            val wAlpha = when {
                                hasWordAnim && (wordAnim == CaptionAnimation.FADE || wordAnim == CaptionAnimation.SPARKLE_FADE) && isActiveWord ->
                                    easeOutCubic(wp).coerceIn(0.15f, 1f)
                                hasWordAnim && (wordAnim == CaptionAnimation.SMOOTH_RISE || wordAnim == CaptionAnimation.SOFT_ZOOM || wordAnim == CaptionAnimation.BLUR_REVEAL) && isActiveWord ->
                                    (1f - (1f - wp).pow(3)).coerceIn(0.22f, 1f)
                                else -> 1f
                            }

                            val wordBlur = (if (hasWordAnim && wordAnim == CaptionAnimation.BLUR_REVEAL && isActiveWord) {
                                (1f - easeOutCubic(wp))
                            } else 0f).coerceAtLeast(segBlurAmount)

                            val wordGlowBoost = (if (hasWordAnim && wordAnim == CaptionAnimation.GLOW_PULSE && isActiveWord) {
                                0.6f + 0.55f * sin(wp * PI.toFloat()).coerceAtLeast(0f)
                            } else 0f).coerceAtLeast(segGlowBoost)

                            // Only apply per-word extra rotation if different from global box rotation
                            val extraWordRot = if (word.style != null) {
                                word.style.rotationDeg - boxRotationDeg
                            } else 0f

                            StyledCaptionWord(
                                displayText = shownText,
                                style = st,
                                previewScale = previewScale,
                                softBlurAmount = wordBlur,
                                glowPulseBoost = wordGlowBoost,
                                modifier = Modifier.graphicsLayer {
                                    scaleX = wScale
                                    scaleY = wScale
                                    translationX = wShiftX
                                    translationY = wShiftY
                                    alpha = wAlpha
                                    rotationZ = extraWordRot
                                }
                            )
                        }
                    }
                }
            }

            // Verification Angle Badge & Lock Toggle (top-center outside box)
            if (showBoundingBox && (abs(boxRotationDeg) > 0.1f || isRotating || isLocked)) {
                val badgeBg = if (isLocked) CapAccentCyan else if (isSnappedCardinal) CapAccentCyan else CapSelectionYellow
                Row(
                    modifier = Modifier
                        .align(Alignment.TopCenter)
                        .offset(y = (-26).dp)
                        .graphicsLayer {
                            rotationZ = -boxRotationDeg
                        }
                        .clip(RoundedCornerShape(50))
                        .background(badgeBg)
                        .clickable { onToggleRotationLock() }
                        .padding(horizontal = 7.dp, vertical = 2.dp),
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    if (isLocked) {
                        Icon(
                            Icons.Rounded.Lock,
                            contentDescription = "Rotation locked",
                            tint = CapBackground,
                            modifier = Modifier.size(10.dp)
                        )
                        Spacer(Modifier.width(3.dp))
                    }
                    Text(
                        text = "${boxRotationDeg.roundToInt()}°${if (isSnappedCardinal && !isLocked) " ✓" else ""}",
                        fontFamily = JetBrainsMonoFontFamily,
                        fontSize = 9.sp,
                        fontWeight = FontWeight.Bold,
                        color = CapBackground
                    )
                }
            }

            // Corner Rotate Handle (bottom-end) — un-rotated delta + raw accumulator to prevent snap-sticking
            if (showBoundingBox) {
                Box(
                    modifier = Modifier
                        .align(Alignment.BottomEnd)
                        .offset(x = 18.dp, y = 18.dp)
                        .size(36.dp)
                        .pointerInput(project.id) {
                            var rawRotation = 0f
                            detectDragGestures(
                                onDragStart = {
                                    if (!latestLocked) {
                                        isRotating = true
                                        rawRotation = latestRotation
                                        latestOnRotateStart()
                                    }
                                },
                                onDragEnd = { isRotating = false },
                                onDragCancel = { isRotating = false },
                                onDrag = { change, dragAmount ->
                                    if (!latestLocked) {
                                        change.consume()
                                        val rad = Math.toRadians(rawRotation.toDouble())
                                        val cosA = cos(rad).toFloat()
                                        val sinA = sin(rad).toFloat()
                                        val screenDx = dragAmount.x * cosA - dragAmount.y * sinA
                                        val screenDy = dragAmount.x * sinA + dragAmount.y * cosA
                                        rawRotation += (screenDx - screenDy) * 0.45f
                                        val (snapped, _) = snapRotationAngle(rawRotation, thresholdDeg = 3.0f)
                                        latestOnRotateChange(snapped)
                                    }
                                }
                            )
                        },
                    contentAlignment = Alignment.Center
                ) {
                    Box(
                        modifier = Modifier
                            .size(24.dp)
                            .graphicsLayer { rotationZ = -boxRotationDeg }
                            .clip(CircleShape)
                            .background(if (isLocked) CapAccentCyan else CapSelectionYellow)
                            .border(1.5.dp, CapBackground, CircleShape),
                        contentAlignment = Alignment.Center
                    ) {
                        Icon(
                            imageVector = if (isLocked) Icons.Rounded.Lock else Icons.Rounded.RotateRight,
                            contentDescription = if (isLocked) "Rotation locked" else "Drag to rotate captions",
                            tint = CapBackground,
                            modifier = Modifier.size(13.dp)
                        )
                    }
                }
            }
        }
    }
}

@Composable
private fun StyledCaptionWord(
    displayText: String,
    style: Style,
    previewScale: Float,
    softBlurAmount: Float = 0f,
    glowPulseBoost: Float = 0f,
    modifier: Modifier = Modifier
) {
    val fontSizeSp = (style.size * previewScale).coerceIn(7f, 44f).sp
    val fontFamily = FontManager.getComposeFontFamily(style.fontFamily)
    val fontWeight = FontManager.composeFontWeight(style.bold)
    val fontStyle = if (style.italic) FontStyle.Italic else FontStyle.Normal
    val decoration = if (style.underline) TextDecoration.Underline else TextDecoration.None

    val boxBg = style.boxColor?.let { parseHexColor(it, Color.Transparent) }
    val fillColor = parseHexColor(style.textColor, Color.White)
    val outlineColor = parseHexColor(style.outlineColor, Color.Black)
    val glowHex = style.glowColor ?: style.gradientStart ?: style.textColor
    val glowCol = parseHexColor(glowHex, Color.White)
    val effectiveGlow = style.glow || glowPulseBoost > 0.05f
    val glowStrength = (if (style.glow) style.glowIntensity else 0.45f).coerceIn(0.1f, 1.5f) + glowPulseBoost * 0.65f

    val textBrush: Brush? = if (style.hasGradient) {
        val c1 = parseHexColor(style.gradientStart, Color.White)
        val c2 = parseHexColor(style.gradientEnd, CapSelectionYellow)
        val rad = Math.toRadians(style.gradientAngle.toDouble())
        val dx = cos(rad).toFloat() * 140f
        val dy = sin(rad).toFloat() * 60f
        Brush.linearGradient(
            colors = listOf(c1, c2),
            start = Offset(70f - dx, 30f - dy),
            end = Offset(70f + dx, 30f + dy)
        )
    } else null

    val shadow = when {
        style.glow -> Shadow(
            color = glowCol.copy(alpha = (0.85f * glowStrength).coerceIn(0.2f, 1f)),
            offset = Offset.Zero,
            blurRadius = 22f * glowStrength * previewScale
        )
        style.shadow -> Shadow(
            color = Color.Black.copy(alpha = 0.82f),
            offset = Offset(0f, 2f * previewScale),
            blurRadius = 6f * previewScale
        )
        else -> null
    }

    val hasBoxBg = boxBg != null && boxBg.alpha > 0.01f
    val hasBoxBorder = style.boxBorderWidth > 0.1f
    val boxBorderCol = parseHexColor(style.boxBorderColor ?: style.outlineColor, Color.White)
    val boxShape = RoundedCornerShape((6f * previewScale).dp)

    Box(
        modifier = modifier
            .then(
                if (hasBoxBg || hasBoxBorder) {
                    Modifier
                        .clip(boxShape)
                        .then(if (hasBoxBg) Modifier.background(boxBg!!) else Modifier)
                        .then(
                            if (hasBoxBorder) {
                                Modifier.border(
                                    width = (style.boxBorderWidth * previewScale * 0.9f).coerceAtLeast(1f).dp,
                                    color = boxBorderCol,
                                    shape = boxShape
                                )
                            } else Modifier
                        )
                        .padding(horizontal = (6f * previewScale).dp, vertical = (2.5f * previewScale).dp)
                } else Modifier
            ),
        contentAlignment = Alignment.Center
    ) {
        // Multi-layer soft glow halo behind stroke & fill (also powers GLOW_PULSE anime animation)
        if (effectiveGlow) {
            Text(
                text = displayText,
                textAlign = TextAlign.Center,
                modifier = Modifier.alpha((0.68f * glowStrength).coerceIn(0.18f, 0.95f)),
                style = TextStyle(
                    fontFamily = fontFamily,
                    fontWeight = fontWeight,
                    fontStyle = fontStyle,
                    fontSize = fontSizeSp,
                    lineHeight = fontSizeSp * 1.18f,
                    color = glowCol,
                    shadow = Shadow(
                        color = glowCol,
                        offset = Offset.Zero,
                        blurRadius = 32f * glowStrength * previewScale
                    )
                )
            )
            Text(
                text = displayText,
                textAlign = TextAlign.Center,
                modifier = Modifier.alpha((0.5f * glowStrength).coerceIn(0.15f, 0.85f)),
                style = TextStyle(
                    fontFamily = fontFamily,
                    fontWeight = fontWeight,
                    fontStyle = fontStyle,
                    fontSize = fontSizeSp,
                    lineHeight = fontSizeSp * 1.18f,
                    color = glowCol,
                    shadow = Shadow(
                        color = glowCol,
                        offset = Offset.Zero,
                        blurRadius = 14f * glowStrength * previewScale
                    )
                )
            )
        }

        // Cross-API Soft Blur ghost focus pass for BLUR_REVEAL & SPARKLE_FADE anime transitions
        if (softBlurAmount > 0.04f) {
            val spread = softBlurAmount * 14f * previewScale
            Text(
                text = displayText,
                textAlign = TextAlign.Center,
                modifier = Modifier.alpha((softBlurAmount * 0.45f).coerceIn(0f, 0.45f)),
                style = TextStyle(
                    fontFamily = fontFamily,
                    fontWeight = fontWeight,
                    fontStyle = fontStyle,
                    fontSize = fontSizeSp,
                    lineHeight = fontSizeSp * 1.18f,
                    color = fillColor,
                    shadow = Shadow(
                        color = fillColor.copy(alpha = 0.8f),
                        offset = Offset.Zero,
                        blurRadius = spread.coerceAtLeast(1f) * 2.2f
                    )
                )
            )
        }

        // Outline stroke layer
        if (style.outlineWidth > 0.1f) {
            Text(
                text = displayText,
                textAlign = TextAlign.Center,
                style = TextStyle(
                    fontFamily = fontFamily,
                    fontWeight = fontWeight,
                    fontStyle = fontStyle,
                    fontSize = fontSizeSp,
                    lineHeight = fontSizeSp * 1.18f,
                    color = outlineColor,
                    drawStyle = Stroke(
                        width = style.outlineWidth * 2.2f * previewScale,
                        join = StrokeJoin.Round
                    ),
                    shadow = if (style.shadow || style.glow) shadow else null
                )
            )
        }

        // Foreground fill layer
        Text(
            text = displayText,
            textAlign = TextAlign.Center,
            style = if (textBrush != null) {
                TextStyle(
                    fontFamily = fontFamily,
                    fontWeight = fontWeight,
                    fontStyle = fontStyle,
                    fontSize = fontSizeSp,
                    lineHeight = fontSizeSp * 1.18f,
                    brush = textBrush,
                    textDecoration = decoration
                )
            } else {
                TextStyle(
                    fontFamily = fontFamily,
                    fontWeight = fontWeight,
                    fontStyle = fontStyle,
                    fontSize = fontSizeSp,
                    lineHeight = fontSizeSp * 1.18f,
                    color = fillColor,
                    textDecoration = decoration,
                    shadow = if (style.outlineWidth <= 0.1f) shadow else null
                )
            }
        )
    }
}

private fun easeOutCubic(p: Float): Float {
    val inv = 1f - p.coerceIn(0f, 1f)
    return 1f - inv * inv * inv
}

private fun easeOutQuint(p: Float): Float {
    val inv = 1f - p.coerceIn(0f, 1f)
    return 1f - inv * inv * inv * inv * inv
}
