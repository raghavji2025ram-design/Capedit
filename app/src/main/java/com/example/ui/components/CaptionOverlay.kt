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
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.layout.wrapContentHeight
import androidx.compose.foundation.layout.wrapContentWidth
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
import androidx.compose.ui.draw.drawWithContent
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.BlendMode
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.CompositingStrategy
import androidx.compose.ui.graphics.PathEffect
import androidx.compose.ui.graphics.Shadow
import androidx.compose.ui.graphics.StrokeJoin
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.layout.layout
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.text.PlatformTextStyle
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontStyle
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextDecoration
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.IntOffset
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.example.data.model.CaptionAnimation
import com.example.data.model.Project
import com.example.data.model.Style
import com.example.data.model.cubicBezierEase
import com.example.data.model.effectiveAnimCompleteMs
import com.example.data.model.effectiveBoxHeightScale
import com.example.data.model.effectiveBoxOffsetX
import com.example.data.model.effectiveBoxOffsetY
import com.example.data.model.effectiveBoxWidthFraction
import com.example.data.model.effectiveStyleFor
import com.example.data.model.evaluateKeyframes
import com.example.data.model.isSegmentAnimSettled
import com.example.data.model.parseHexColor
import com.example.data.model.resolveWordAnimTiming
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
    onResizeStart: () -> Unit = {},
    onResizeBox: (segmentId: String, widthFraction: Float?, heightScale: Float?) -> Unit = { _, _, _ -> },
    onRotateStart: () -> Unit = {},
    onRotateChange: (Float) -> Unit = {},
    onToggleRotationLock: () -> Unit = {},
    previewRotationDeg: Float = 0f,
    modifier: Modifier = Modifier
) {
    val activeSegment = project.segments.firstOrNull { playbackMs in it.start..it.end }
        ?: return

    if (activeSegment.words.isEmpty()) return

    val density = LocalDensity.current
    val segOffsetX = effectiveBoxOffsetX(activeSegment, project)
    val segOffsetY = effectiveBoxOffsetY(activeSegment, project)
    val segWidthFrac = effectiveBoxWidthFraction(activeSegment)
    val segHeightScale = effectiveBoxHeightScale(activeSegment)

    val latestOffsetX by rememberUpdatedState(segOffsetX)
    val latestOffsetY by rememberUpdatedState(segOffsetY)
    val latestWidthFrac by rememberUpdatedState(segWidthFrac)
    val latestHeightScale by rememberUpdatedState(segHeightScale)
    val latestSegmentId by rememberUpdatedState(activeSegment.id)
    val latestRotation by rememberUpdatedState(project.globalStyle.rotationDeg)
    val latestLocked by rememberUpdatedState(project.globalStyle.rotationLocked)
    val latestOnDragStart by rememberUpdatedState(onDragStart)
    val latestOnDragOffset by rememberUpdatedState(onDragOffset)
    val latestOnResizeStart by rememberUpdatedState(onResizeStart)
    val latestOnResizeBox by rememberUpdatedState(onResizeBox)
    val latestOnRotateStart by rememberUpdatedState(onRotateStart)
    val latestOnRotateChange by rememberUpdatedState(onRotateChange)

    var isRotating by remember { mutableStateOf(false) }
    var isDraggingBox by remember { mutableStateOf(false) }
    var isResizingBox by remember { mutableStateOf(false) }

    val boxRotationDeg = project.globalStyle.rotationDeg
    val isLocked = project.globalStyle.rotationLocked
    val (_, isSnappedCardinal) = snapRotationAngle(boxRotationDeg, thresholdDeg = 0.6f)
    val isCenteredX = abs(segOffsetX) <= 0.015f
    val isCenteredY = abs(segOffsetY) <= 0.015f
    val guideDashEffect = remember { PathEffect.dashPathEffect(floatArrayOf(10f, 8f), 0f) }

    BoxWithConstraints(
        modifier = modifier
            .fillMaxSize()
            .graphicsLayer { clip = false }
            .then(
                if (showBoundingBox) {
                    Modifier.pointerInput(project.id, activeSegment.id) {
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
        val containerMaxHeight = maxHeight
        val boxW = with(density) { containerMaxWidth.toPx() }
        val boxH = with(density) { containerMaxHeight.toPx() }
        // Compute true available span along the rotated text axis respecting this segment's box width
        val rotRad = Math.toRadians(boxRotationDeg.toDouble())
        val rotCos = abs(cos(rotRad)).toFloat()
        val rotSin = abs(sin(rotRad)).toFloat()
        val rotatedMaxWidth = (containerMaxWidth * segWidthFrac) * rotCos +
            (containerMaxHeight * segWidthFrac.coerceAtLeast(0.32f)) * rotSin

        // Subtle alignment guide lines when dragging, rotating, resizing, or snapped near center/cardinal angles
        if (showBoundingBox && (isDraggingBox || isRotating || isResizingBox || (abs(boxRotationDeg) > 0.1f && isSnappedCardinal))) {
            Canvas(modifier = Modifier.fillMaxSize()) {
                val cx = size.width * (0.5f + segOffsetX)
                val cy = size.height * (0.5f + segOffsetY)
                val guideColor = if (isSnappedCardinal && isRotating) CapAccentCyan.copy(alpha = 0.78f)
                else if (isDraggingBox && (isCenteredX || isCenteredY)) CapSelectionYellow.copy(alpha = 0.72f)
                else Color.White.copy(alpha = 0.28f)

                drawLine(
                    color = if (isDraggingBox && isCenteredY) CapSelectionYellow.copy(alpha = 0.85f) else guideColor,
                    start = Offset(0f, cy),
                    end = Offset(size.width, cy),
                    strokeWidth = if (isDraggingBox && isCenteredY) 2f else 1.5f,
                    pathEffect = guideDashEffect
                )
                drawLine(
                    color = if (isDraggingBox && isCenteredX) CapSelectionYellow.copy(alpha = 0.85f) else guideColor,
                    start = Offset(cx, 0f),
                    end = Offset(cx, size.height),
                    strokeWidth = if (isDraggingBox && isCenteredX) 2f else 1.5f,
                    pathEffect = guideDashEffect
                )
            }
        }

        val previewScale = (maxWidth.value / 340f).coerceIn(0.45f, 1.15f)

        val segAnim = if (activeSegment.animation != CaptionAnimation.NONE) {
            activeSegment.animation
        } else {
            project.globalStyle.animation ?: CaptionAnimation.NONE
        }
        val segDir = if (activeSegment.animation != CaptionAnimation.NONE) {
            activeSegment.animationDirection
        } else {
            project.globalStyle.animationDirection
        }
        val elapsed = (playbackMs - activeSegment.start).coerceAtLeast(0L)
        val segSpeed = activeSegment.animationSpeed.coerceIn(0.25f, 4.0f)
        val segDur = (activeSegment.animationDurationMs.coerceIn(1L, 10_000L) / segSpeed).coerceAtLeast(1f)
        val isPlayingSeg = playbackMs in activeSegment.start..activeSegment.end

        val hasCustomAnimEnd = activeSegment.animationCompleteFraction != null
        val customCompleteAtMs = if (hasCustomAnimEnd) effectiveAnimCompleteMs(activeSegment) else activeSegment.end
        val isSegmentSettled = isSegmentAnimSettled(activeSegment, playbackMs)

        val totalChars = activeSegment.words.sumOf { it.visibleText.length }.coerceAtLeast(1)
        val visibleChars = if (segAnim == CaptionAnimation.TYPEWRITER && isPlayingSeg && !isSegmentSettled) {
            val twSpan = if (hasCustomAnimEnd) {
                (customCompleteAtMs - activeSegment.start).coerceAtLeast(1L).toFloat()
            } else {
                minOf(segDur, (activeSegment.end - activeSegment.start).coerceAtLeast(100L).toFloat()).coerceAtLeast(1f)
            }
            val twProg = (elapsed / twSpan).coerceIn(0f, 1f)
            (twProg * totalChars).toInt()
        } else totalChars

        val wavePhase = if (isPlayingSeg && !isSegmentSettled) (elapsed / 260f) * segSpeed else 0f

        // Detect whether words have distinct timestamps; otherwise stagger them smoothly word-by-word
        val hasDistinctWordTimes = activeSegment.words.size <= 1 ||
            (activeSegment.words.last().start - activeSegment.words.first().start) >= 80L
        val autoStaggerMs = ((activeSegment.end - activeSegment.start) /
            activeSegment.words.size.coerceAtLeast(1)).coerceIn(40L, 420L)

        val segCurve = activeSegment.easingCurve
        val kf = evaluateKeyframes(activeSegment, playbackMs, segCurve)
        val combinedRotationDeg = boxRotationDeg + kf.rotationDeg
        val combinedOffsetX = segOffsetX + kf.offsetX
        val combinedOffsetY = segOffsetY + kf.offsetY
        val customBoxPadY = ((segHeightScale - 1f).coerceAtLeast(0f) * 18f * previewScale).dp
        val wordGapDp = ((6f + project.globalStyle.wordSpacing) * previewScale).coerceIn(-16f, 48f).dp
        val lineGapDp = (((2f + project.globalStyle.lineSpacing) * previewScale) * segHeightScale).coerceIn(-22f, 56f).dp
        val boxMinHeightDp = if (segHeightScale > 1.02f) (34f * previewScale * segHeightScale).dp else 0.dp

        Box(
            modifier = Modifier
                .align(Alignment.Center)
                .wrapContentWidth(unbounded = true)
                .wrapContentHeight(unbounded = true)
                .offset {
                    IntOffset(
                        x = (combinedOffsetX * boxW).roundToInt(),
                        y = (combinedOffsetY * boxH).roundToInt()
                    )
                }
                .graphicsLayer {
                    rotationZ = combinedRotationDeg
                    scaleX = kf.scale
                    scaleY = kf.scale
                    alpha = kf.alpha
                    clip = false
                }
        ) {
            // Main caption box with border (unbounded rotated width & height so words never clip during animation)
            Box(
                modifier = Modifier
                    .wrapContentWidth(unbounded = true)
                    .wrapContentHeight(unbounded = true)
                    .widthIn(max = rotatedMaxWidth)
                    .heightIn(min = boxMinHeightDp)
                    .graphicsLayer { clip = false }
                    .then(
                        if (showBoundingBox) {
                            val borderColor = when {
                                isLocked -> CapAccentCyan.copy(alpha = 0.9f)
                                isResizingBox -> CapAccentCyan
                                isRotating && isSnappedCardinal -> CapAccentCyan
                                else -> CapSelectionYellow.copy(alpha = 0.92f)
                            }
                            Modifier
                                .border(
                                    width = if (isRotating || isLocked || isResizingBox) 1.5.dp else 1.dp,
                                    color = borderColor,
                                    shape = RoundedCornerShape(6.dp)
                                )
                                .padding(horizontal = 10.dp, vertical = 8.dp + customBoxPadY)
                        } else {
                            Modifier.padding(horizontal = 6.dp, vertical = 6.dp + customBoxPadY)
                        }
                    )
            ) {
                var charCursor = 0
                FlowRow(
                    horizontalArrangement = Arrangement.spacedBy(
                        wordGapDp,
                        Alignment.CenterHorizontally
                    ),
                    verticalArrangement = Arrangement.spacedBy(lineGapDp),
                    modifier = Modifier
                        .align(Alignment.Center)
                        .graphicsLayer { clip = false }
                ) {
                    activeSegment.words.forEachIndexed { wIdx, word ->
                        val full = word.visibleText
                        val allowed = (visibleChars - charCursor).coerceIn(0, full.length)
                        charCursor += full.length
                        val shownText = if (segAnim == CaptionAnimation.TYPEWRITER && isPlayingSeg) {
                            full.substring(0, allowed)
                        } else full

                        if (shownText.isNotEmpty()) {
                            val st = effectiveStyleFor(word, project.globalStyle)
                            val wordAnim = st.animation ?: segAnim
                            val wordDir = if (st.animation != null && st.animation != CaptionAnimation.NONE) {
                                st.animationDirection
                            } else {
                                segDir
                            }
                            val isRightDir = wordDir == com.example.data.model.CaptionAnimationDirection.RIGHT
                            val hasCustomWordAnim = st.animation != null && st.animation != CaptionAnimation.NONE
                            val wSpeed = (if (hasCustomWordAnim) st.animationSpeed else activeSegment.animationSpeed)
                                .coerceIn(0.25f, 4.0f)
                            val wDurRaw = (if (hasCustomWordAnim) st.animationDurationMs else activeSegment.animationDurationMs)
                                .coerceIn(1L, 10_000L).toFloat()
                            val defaultWDur = (wDurRaw / wSpeed).coerceAtLeast(1f)
                            val timing = resolveWordAnimTiming(
                                segment = activeSegment,
                                wordIndex = wIdx,
                                word = word,
                                defaultWordDurationMs = defaultWDur,
                                hasDistinctWordTimes = hasDistinctWordTimes,
                                autoStaggerMs = autoStaggerMs,
                                playbackMs = playbackMs
                            )
                            val wordSettled = timing.isSettled
                            val wElapsed = playbackMs - timing.wordStartMs
                            val wDur = timing.wordDurationMs

                            // When animationCompleteFraction has passed, freeze completely static in place!
                            val wp = if (wordSettled || !isPlayingSeg || wordAnim == CaptionAnimation.NONE) {
                                1f
                            } else if (wElapsed < 0L) {
                                0f
                            } else {
                                (wElapsed.toFloat() / wDur).let { if (it.isNaN()) 1f else it.coerceIn(0f, 1f) }
                            }
                            val wordVisible = wordSettled || !isPlayingSeg || wordAnim == CaptionAnimation.NONE || wElapsed >= 0L
                            val wTimeSec = if (wordSettled) 0f else (wElapsed.coerceAtLeast(0L) / 1000f) * wSpeed

                            val wordCurve = if (hasCustomWordAnim) st.easingCurve else segCurve
                            val easedP = if (wordSettled) 1f else cubicBezierEase(wp, wordCurve)
                            val clampedEasedAlpha = easedP.coerceIn(0f, 1f)

                            // Base smooth rightward sweep for the "Right →" version of EVERY animation
                            val rightGlideX = if (!wordSettled && isRightDir && wordAnim != CaptionAnimation.NONE && isPlayingSeg) {
                                val dist = when (wordAnim) {
                                    CaptionAnimation.SLIDE_LEFT -> 68f
                                    CaptionAnimation.SMOOTH_RISE, CaptionAnimation.SLIDE_UP -> 46f
                                    CaptionAnimation.FLOAT_DRIFT -> 42f
                                    else -> 40f
                                }
                                -(1f - easedP) * dist * previewScale
                            } else 0f

                            val wScale = if (wordSettled || !wordVisible || wordAnim == CaptionAnimation.NONE) 1f else when (wordAnim) {
                                CaptionAnimation.POP_IN -> 0.55f + 0.45f * easedP
                                CaptionAnimation.WORD_BOUNCE ->
                                    1f + 0.16f * sin(wp * PI.toFloat()).coerceAtLeast(0f)
                                CaptionAnimation.SOFT_ZOOM ->
                                    0.82f + 0.18f * easedP
                                CaptionAnimation.CINEMATIC_ZOOM ->
                                    0.88f + 0.20f * easedP
                                CaptionAnimation.BLUR_REVEAL ->
                                    1.10f - 0.10f * easedP
                                CaptionAnimation.HEARTBEAT -> {
                                    val beat = ((wTimeSec * 1.7f) % 1f)
                                    val t1 = if (beat < 0.16f) sin((beat / 0.16f) * PI.toFloat()) else 0f
                                    val t2 = if (beat in 0.22f..0.38f) sin(((beat - 0.22f) / 0.16f) * PI.toFloat()) * 0.65f else 0f
                                    1f + 0.12f * (t1 + t2)
                                }
                                CaptionAnimation.GLITCH_SNAP ->
                                    if (wp < 0.45f) 1f + sin(wp * 42f) * 0.08f * (1f - wp / 0.45f) else 1f
                                else -> 1f
                            }

                            val wShiftX = if (wordSettled || !wordVisible || wordAnim == CaptionAnimation.NONE) 0f else {
                                val ownX = when (wordAnim) {
                                    CaptionAnimation.SLIDE_LEFT ->
                                        if (isRightDir) 0f else (1f - easedP) * 58f * previewScale
                                    CaptionAnimation.FLOAT_DRIFT ->
                                        if (isPlayingSeg) {
                                            val drift = sin(wTimeSec * 1.4f - wIdx * 0.45f) * 6f * previewScale
                                            if (isRightDir) drift + 4f * previewScale * easedP else drift
                                        } else 0f
                                    CaptionAnimation.GLITCH_SNAP ->
                                        if (wp < 0.48f) sin(wp * 74f) * 11f * previewScale * (1f - wp / 0.48f) else 0f
                                    else -> 0f
                                }
                                ownX + rightGlideX
                            }

                            val wShiftY = if (wordSettled || !wordVisible || wordAnim == CaptionAnimation.NONE) 0f else when (wordAnim) {
                                CaptionAnimation.WORD_BOUNCE ->
                                    -8f * previewScale * sin(wp * PI.toFloat()).coerceAtLeast(0f)
                                CaptionAnimation.SLIDE_UP ->
                                    (1f - easedP) * 24f * previewScale
                                CaptionAnimation.SMOOTH_RISE ->
                                    (1f - easedP) * 28f * previewScale
                                CaptionAnimation.FLOAT_DRIFT ->
                                    if (isPlayingSeg) cos(wTimeSec * 1.85f - wIdx * 0.45f) * 7f * previewScale else 0f
                                CaptionAnimation.SPARKLE_FADE ->
                                    (1f - easedP) * 14f * previewScale
                                CaptionAnimation.WAVE ->
                                    if (isPlayingSeg) sin((wavePhase - wIdx * 0.55f).toDouble()).toFloat() * 5.2f * previewScale else 0f
                                else -> 0f
                            }

                            val wAlpha = when {
                                wordSettled -> 1f
                                !wordVisible -> 0f
                                wordAnim == CaptionAnimation.NONE || !isPlayingSeg -> 1f
                                wordAnim == CaptionAnimation.POP_IN -> (wp * 3.0f).coerceIn(0f, 1f)
                                wordAnim == CaptionAnimation.FADE ||
                                    wordAnim == CaptionAnimation.SLIDE_UP ||
                                    wordAnim == CaptionAnimation.SLIDE_LEFT ||
                                    wordAnim == CaptionAnimation.SMOOTH_RISE ||
                                    wordAnim == CaptionAnimation.SOFT_ZOOM ||
                                    wordAnim == CaptionAnimation.CINEMATIC_ZOOM -> clampedEasedAlpha
                                wordAnim == CaptionAnimation.BLUR_REVEAL -> clampedEasedAlpha.coerceIn(0.15f, 1f)
                                wordAnim == CaptionAnimation.FLOAT_DRIFT -> (wp * 2.5f).coerceIn(0f, 1f)
                                wordAnim == CaptionAnimation.SPARKLE_FADE -> (clampedEasedAlpha * (0.90f + 0.10f * sin(wTimeSec * 5.2f))).coerceIn(0f, 1f)
                                wordAnim == CaptionAnimation.GLITCH_SNAP -> if (wp < 0.35f && sin(wp * 65f) > 0.55f) 0.52f else (wp * 3.5f).coerceIn(0f, 1f)
                                wordAnim == CaptionAnimation.WAVE ||
                                    wordAnim == CaptionAnimation.WORD_BOUNCE ||
                                    wordAnim == CaptionAnimation.GLOW_PULSE ||
                                    wordAnim == CaptionAnimation.HEARTBEAT -> easeOutCubic((wp * 2.2f).coerceIn(0f, 1f))
                                else -> 1f
                            }

                            val wordBlur = if (wordSettled || !wordVisible || !isPlayingSeg) 0f else when (wordAnim) {
                                CaptionAnimation.BLUR_REVEAL -> (1f - clampedEasedAlpha).coerceIn(0f, 1f)
                                CaptionAnimation.SPARKLE_FADE -> ((1f - clampedEasedAlpha) * 0.45f).coerceIn(0f, 1f)
                                else -> 0f
                            }

                            val wordGlowBoost = if (wordSettled || !wordVisible || !isPlayingSeg) 0f else when (wordAnim) {
                                CaptionAnimation.GLOW_PULSE ->
                                    0.65f + 0.55f * (0.5f + 0.5f * sin(wTimeSec * 4.2f - wIdx * 0.4f))
                                CaptionAnimation.SPARKLE_FADE ->
                                    0.35f + 0.25f * (0.5f + 0.5f * sin(wTimeSec * 5.8f - wIdx * 0.4f))
                                else -> 0f
                            }

                            val cursiveReveal = if (wordAnim == CaptionAnimation.CURSIVE_WRITE && isPlayingSeg && !wordSettled) {
                                if (!wordVisible) 0f else clampedEasedAlpha
                            } else 1f

                            StyledCaptionWord(
                                displayText = shownText,
                                style = st,
                                previewScale = previewScale,
                                heightScale = segHeightScale,
                                softBlurAmount = wordBlur,
                                glowPulseBoost = wordGlowBoost,
                                cursiveRevealProgress = cursiveReveal,
                                usesCursiveWrite = wordAnim == CaptionAnimation.CURSIVE_WRITE,
                                modifier = Modifier.graphicsLayer {
                                    scaleX = wScale
                                    scaleY = wScale
                                    translationX = wShiftX
                                    translationY = wShiftY
                                    alpha = if (wordAnim == CaptionAnimation.CURSIVE_WRITE) {
                                        if (wordVisible || wordSettled) 1f else 0f
                                    } else wAlpha
                                    clip = false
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
                            rotationZ = -boxRotationDeg - previewRotationDeg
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

            // Right-edge Width Resize Handle (shown only when studio options are open)
            if (showBoundingBox) {
                Box(
                    modifier = Modifier
                        .align(Alignment.CenterEnd)
                        .offset(x = 14.dp)
                        .size(width = 28.dp, height = 42.dp)
                        .pointerInput(activeSegment.id) {
                            var curW = 0.88f
                            detectDragGestures(
                                onDragStart = {
                                    isResizingBox = true
                                    curW = latestWidthFrac
                                    latestOnResizeStart()
                                },
                                onDragEnd = { isResizingBox = false },
                                onDragCancel = { isResizingBox = false },
                                onDrag = { change, dragAmount ->
                                    change.consume()
                                    val delta = (dragAmount.x * 2f) / boxW.coerceAtLeast(1f)
                                    curW = (curW + delta).coerceIn(0.28f, 1.0f)
                                    latestOnResizeBox(latestSegmentId, curW, null)
                                }
                            )
                        },
                    contentAlignment = Alignment.Center
                ) {
                    Box(
                        modifier = Modifier
                            .size(width = 5.dp, height = 22.dp)
                            .clip(RoundedCornerShape(50))
                            .background(if (isResizingBox) CapAccentCyan else CapSelectionYellow)
                            .border(1.dp, CapBackground, RoundedCornerShape(50))
                    )
                }

                // Bottom-edge Height Resize Handle (shown only when studio options are open)
                Box(
                    modifier = Modifier
                        .align(Alignment.BottomCenter)
                        .offset(y = 14.dp)
                        .size(width = 44.dp, height = 28.dp)
                        .pointerInput(activeSegment.id) {
                            var curH = 1.0f
                            detectDragGestures(
                                onDragStart = {
                                    isResizingBox = true
                                    curH = latestHeightScale
                                    latestOnResizeStart()
                                },
                                onDragEnd = { isResizingBox = false },
                                onDragCancel = { isResizingBox = false },
                                onDrag = { change, dragAmount ->
                                    change.consume()
                                    val delta = dragAmount.y / (boxH.coerceAtLeast(1f) * 0.28f)
                                    curH = (curH + delta).coerceIn(0.6f, 2.4f)
                                    latestOnResizeBox(latestSegmentId, null, curH)
                                }
                            )
                        },
                    contentAlignment = Alignment.Center
                ) {
                    Box(
                        modifier = Modifier
                            .size(width = 24.dp, height = 5.dp)
                            .clip(RoundedCornerShape(50))
                            .background(if (isResizingBox) CapAccentCyan else CapSelectionYellow)
                            .border(1.dp, CapBackground, RoundedCornerShape(50))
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
    heightScale: Float = 1.0f,
    softBlurAmount: Float = 0f,
    glowPulseBoost: Float = 0f,
    cursiveRevealProgress: Float = 1f,
    usesCursiveWrite: Boolean = false,
    modifier: Modifier = Modifier
) {
    val fontSizeSp = (style.size * previewScale).coerceIn(7f, 44f).sp
    val fontFamily = remember(style.fontFamily) { FontManager.getComposeFontFamily(style.fontFamily) }
    val fontWeight = FontManager.composeFontWeight(style.bold)
    val fontStyle = if (style.italic) FontStyle.Italic else FontStyle.Normal
    val decoration = if (style.underline) TextDecoration.Underline else TextDecoration.None

    val boxBg = remember(style.boxColor) { style.boxColor?.let { parseHexColor(it, Color.Transparent) } }
    val fillColor = remember(style.textColor) { parseHexColor(style.textColor, Color.White) }
    val outlineColor = remember(style.outlineColor) { parseHexColor(style.outlineColor, Color.Black) }
    val glowHex = style.glowColor ?: style.gradientStart ?: style.textColor
    val glowCol = remember(glowHex) { parseHexColor(glowHex, Color.White) }
    val effectiveGlow = style.glow || glowPulseBoost > 0.05f
    val glowStrength = (if (style.glow) style.glowIntensity else 0.45f).coerceIn(0.05f, 2.5f) + glowPulseBoost * 0.65f
    // Safe minimum lineHeight prevents top/bottom clipping on tall cursive, Devanagari & bold outline glyphs
    val lineHeightSp = fontSizeSp * (1.42f * heightScale.coerceIn(0.78f, 2.4f)).coerceAtLeast(1.36f)

    val textBrush: Brush? = remember(style.hasGradient, style.gradientStart, style.gradientEnd, style.gradientAngle) {
        if (style.hasGradient) {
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
    }

    val shadow = when {
        style.glow -> Shadow(
            color = glowCol.copy(alpha = (0.85f * glowStrength).coerceIn(0.18f, 1f)),
            offset = Offset.Zero,
            blurRadius = 22f * glowStrength.coerceAtMost(2.5f) * previewScale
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
    val boxBorderCol = remember(style.boxBorderColor, style.outlineColor) {
        parseHexColor(style.boxBorderColor ?: style.outlineColor, Color.White)
    }
    val boxShape = remember(previewScale) { RoundedCornerShape((6f * previewScale).dp) }
    val platformStyle = remember { PlatformTextStyle(includeFontPadding = true) }
    val isCursiveOrItalic = remember(style.italic, style.fontFamily) {
        style.italic || style.fontFamily.contains("Script", true) || style.fontFamily.contains("Cursive", true) ||
            style.fontFamily.contains("Dancing", true) || style.fontFamily.contains("Pacifico", true) ||
            style.fontFamily.contains("Caveat", true) || style.fontFamily.contains("Great", true) ||
            style.fontFamily.contains("Alex", true) || style.fontFamily.contains("Satisfy", true) ||
            style.fontFamily.contains("Lobster", true)
    }
    val isCursiveRevealing = cursiveRevealProgress < 0.999f
    val maskBleedX = remember(isCursiveOrItalic, previewScale) {
        ((if (isCursiveOrItalic) 14f else 10f) * previewScale).dp
    }
    val maskBleedY = remember(isCursiveOrItalic, previewScale) {
        ((if (isCursiveOrItalic) 14f else 11f) * previewScale).dp
    }
    val density = LocalDensity.current

    // Apply offscreen DstIn slanted pen-nib mask ONLY while actively writing.
    // The layout modifier expands the offscreen drawing buffer by (maskBleedX, maskBleedY)
    // WITHOUT increasing the layout footprint reported to FlowRow, so words never get huge gaps
    // AND tall cursive loops / ascenders / descenders / glows are NEVER clipped top or bottom!
    val revealModifier = if (isCursiveRevealing) {
        val bleedXPx = with(density) { maskBleedX.roundToPx() }
        val bleedYPx = with(density) { maskBleedY.roundToPx() }
        Modifier
            .layout { measurable, constraints ->
                val placeable = measurable.measure(
                    constraints.copy(minWidth = 0, minHeight = 0)
                )
                val reportedW = (placeable.width - bleedXPx * 2).coerceAtLeast(0)
                val reportedH = (placeable.height - bleedYPx * 2).coerceAtLeast(0)
                layout(reportedW, reportedH) {
                    placeable.place(-bleedXPx, -bleedYPx)
                }
            }
            .graphicsLayer {
                compositingStrategy = CompositingStrategy.Offscreen
                clip = false
            }
            .drawWithContent {
                if (cursiveRevealProgress <= 0.001f) return@drawWithContent
                drawContent()
                val padX = size.height * 0.35f + 16f
                val padY = size.height * 0.65f + 24f
                val feather = (size.height * 0.28f).coerceIn(10f, 38f)
                val edgeX = -feather + (size.width + feather * 2f) * cursiveRevealProgress.coerceIn(0f, 1f)
                val maskBrush = Brush.linearGradient(
                    colors = listOf(Color.Black, Color.Transparent),
                    start = Offset(edgeX - feather * 0.55f, 0f),
                    end = Offset(edgeX + feather * 0.55f, size.height * 0.22f)
                )
                drawRect(
                    brush = maskBrush,
                    topLeft = Offset(-padX, -padY),
                    size = Size(size.width + padX * 2f, size.height + padY * 2f),
                    blendMode = BlendMode.DstIn
                )
            }
            .padding(horizontal = maskBleedX, vertical = maskBleedY)
    } else Modifier

    // Compact layout footprint so word & line spacing sliders stay exact; clip = false lets overhangs/glows render freely
    Box(
        modifier = modifier
            .then(revealModifier)
            .graphicsLayer { clip = false },
        contentAlignment = Alignment.Center
    ) {
        if (hasBoxBg || hasBoxBorder) {
            Box(
                modifier = Modifier
                    .matchParentSize()
                    .then(if (hasBoxBg) Modifier.background(boxBg!!, boxShape) else Modifier)
                    .then(
                        if (hasBoxBorder) {
                            Modifier.border(
                                width = (style.boxBorderWidth * previewScale * 0.9f).coerceAtLeast(1f).dp,
                                color = boxBorderCol,
                                shape = boxShape
                            )
                        } else Modifier
                    )
            )
        }

        Box(
            modifier = Modifier
                .graphicsLayer { clip = false }
                .padding(
                    horizontal = ((if (hasBoxBg || hasBoxBorder) 5f else 0.5f) * previewScale).dp,
                    vertical = ((if (hasBoxBg || hasBoxBorder) 2.5f else 0f) * previewScale).dp
                ),
            contentAlignment = Alignment.Center
        ) {
            // Multi-layer soft glow halo behind stroke & fill (also powers GLOW_PULSE anime animation)
            if (effectiveGlow) {
                Text(
                    text = displayText,
                    softWrap = false,
                    overflow = TextOverflow.Visible,
                    textAlign = TextAlign.Center,
                    modifier = Modifier.alpha((0.68f * glowStrength).coerceIn(0.18f, 0.95f)),
                    style = TextStyle(
                        fontFamily = fontFamily,
                        fontWeight = fontWeight,
                        fontStyle = fontStyle,
                        fontSize = fontSizeSp,
                        lineHeight = lineHeightSp,
                        platformStyle = platformStyle,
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
                    softWrap = false,
                    overflow = TextOverflow.Visible,
                    textAlign = TextAlign.Center,
                    modifier = Modifier.alpha((0.5f * glowStrength).coerceIn(0.15f, 0.85f)),
                    style = TextStyle(
                        fontFamily = fontFamily,
                        fontWeight = fontWeight,
                        fontStyle = fontStyle,
                        fontSize = fontSizeSp,
                        lineHeight = lineHeightSp,
                        platformStyle = platformStyle,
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
                    softWrap = false,
                    overflow = TextOverflow.Visible,
                    textAlign = TextAlign.Center,
                    modifier = Modifier.alpha((softBlurAmount * 0.45f).coerceIn(0f, 0.45f)),
                    style = TextStyle(
                        fontFamily = fontFamily,
                        fontWeight = fontWeight,
                        fontStyle = fontStyle,
                        fontSize = fontSizeSp,
                        lineHeight = lineHeightSp,
                        platformStyle = platformStyle,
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
                    softWrap = false,
                    overflow = TextOverflow.Visible,
                    textAlign = TextAlign.Center,
                    style = TextStyle(
                        fontFamily = fontFamily,
                        fontWeight = fontWeight,
                        fontStyle = fontStyle,
                        fontSize = fontSizeSp,
                        lineHeight = lineHeightSp,
                        platformStyle = platformStyle,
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
                softWrap = false,
                overflow = TextOverflow.Visible,
                textAlign = TextAlign.Center,
                style = if (textBrush != null) {
                    TextStyle(
                        fontFamily = fontFamily,
                        fontWeight = fontWeight,
                        fontStyle = fontStyle,
                        fontSize = fontSizeSp,
                        lineHeight = lineHeightSp,
                        platformStyle = platformStyle,
                        brush = textBrush,
                        textDecoration = decoration
                    )
                } else {
                    TextStyle(
                        fontFamily = fontFamily,
                        fontWeight = fontWeight,
                        fontStyle = fontStyle,
                        fontSize = fontSizeSp,
                        lineHeight = lineHeightSp,
                        platformStyle = platformStyle,
                        color = fillColor,
                        textDecoration = decoration,
                        shadow = if (style.outlineWidth <= 0.1f) shadow else null
                    )
                }
            )
        }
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
