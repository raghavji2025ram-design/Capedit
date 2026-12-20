package com.example.ui.components

import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.gestures.detectDragGestures
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.alpha
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Shadow
import androidx.compose.ui.graphics.StrokeJoin
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontStyle
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextDecoration
import androidx.compose.ui.unit.IntOffset
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.example.data.model.CaptionAnimation
import com.example.data.model.Project
import com.example.data.model.Style
import com.example.data.model.Word
import com.example.data.model.effectiveStyleFor
import com.example.data.model.parseHexColor
import com.example.media.FontManager
import com.example.ui.theme.CapSelectionYellow
import kotlin.math.PI
import kotlin.math.cos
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
    val latestOnDragStart by rememberUpdatedState(onDragStart)
    val latestOnDragOffset by rememberUpdatedState(onDragOffset)

    BoxWithConstraints(modifier = modifier.fillMaxSize()) {
        val boxW = with(density) { maxWidth.toPx() }
        val boxH = with(density) { maxHeight.toPx() }
        val latestBoxW by rememberUpdatedState(boxW)
        val latestBoxH by rememberUpdatedState(boxH)

        // Keep caption text scaled harmoniously inside compact 9:16 preview card
        val previewScale = (maxWidth.value / 340f).coerceIn(0.45f, 1.15f)

        val segAnim = if (activeSegment.animation != CaptionAnimation.NONE) {
            activeSegment.animation
        } else {
            project.globalStyle.animation ?: CaptionAnimation.NONE
        }
        val elapsed = (playbackMs - activeSegment.start).coerceAtLeast(0L)
        val dur = activeSegment.animationDurationMs.coerceAtLeast(80L).toFloat()
        val p = if (playbackMs in activeSegment.start..activeSegment.end) {
            (elapsed / dur).coerceIn(0f, 1f)
        } else 1f

        val segScale = when (segAnim) {
            CaptionAnimation.POP_IN -> when {
                p < 0.6f -> 0.55f + (p / 0.6f) * 0.53f
                p < 1f -> 1.08f - ((p - 0.6f) / 0.4f) * 0.08f
                else -> 1f
            }
            else -> 1f
        }
        val segAlpha = when (segAnim) {
            CaptionAnimation.POP_IN -> (p * 2.5f).coerceIn(0f, 1f)
            CaptionAnimation.FADE, CaptionAnimation.SLIDE_UP -> p
            else -> 1f
        }
        val segShiftY = when (segAnim) {
            CaptionAnimation.SLIDE_UP -> {
                val inv = 1f - p
                (inv * inv * inv) * 28f * previewScale
            }
            else -> 0f
        }

        val totalChars = activeSegment.words.sumOf { it.visibleText.length }.coerceAtLeast(1)
        val visibleChars = if (segAnim == CaptionAnimation.TYPEWRITER) {
            (p * totalChars).toInt()
        } else totalChars

        Box(
            modifier = Modifier
                .align(Alignment.Center)
                .offset {
                    IntOffset(
                        x = (project.boxOffsetX * boxW).roundToInt(),
                        y = (project.boxOffsetY * boxH).roundToInt()
                    )
                }
                .pointerInput(project.id) {
                    detectDragGestures(
                        onDragStart = { latestOnDragStart() },
                        onDrag = { change, dragAmount ->
                            change.consume()
                            val nx = latestOffsetX + dragAmount.x / latestBoxW.coerceAtLeast(1f)
                            val ny = latestOffsetY + dragAmount.y / latestBoxH.coerceAtLeast(1f)
                            latestOnDragOffset(nx, ny)
                        }
                    )
                }
                .then(
                    if (showBoundingBox) {
                        Modifier
                            .border(
                                width = 1.dp,
                                color = CapSelectionYellow.copy(alpha = 0.92f),
                                shape = RoundedCornerShape(3.dp)
                            )
                            .padding(horizontal = 6.dp, vertical = 4.dp)
                    } else Modifier
                )
                .graphicsLayer {
                    scaleX = segScale
                    scaleY = segScale
                    translationY = segShiftY
                    alpha = segAlpha
                }
                .widthIn(max = maxWidth * 0.88f)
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
                activeSegment.words.forEach { word ->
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
                        val wDur = st.animationDurationMs.coerceAtLeast(80L).toFloat()
                        val wp = (wElapsed / wDur).coerceIn(0f, 1f)

                        val wScale = if (wordAnim == CaptionAnimation.WORD_BOUNCE && isActiveWord) {
                            1f + 0.14f * sin(wp * PI.toFloat()).coerceAtLeast(0f)
                        } else if (st.animation == CaptionAnimation.POP_IN && isActiveWord) {
                            if (wp < 0.6f) 0.6f + (wp / 0.6f) * 0.5f else 1.1f - ((wp - 0.6f) / 0.4f) * 0.1f
                        } else 1f

                        val wShiftY = if (wordAnim == CaptionAnimation.WORD_BOUNCE && isActiveWord) {
                            -6f * previewScale * sin(wp * PI.toFloat()).coerceAtLeast(0f)
                        } else 0f

                        StyledCaptionWord(
                            word = word,
                            displayText = shownText,
                            style = st,
                            previewScale = previewScale,
                            modifier = Modifier.graphicsLayer {
                                scaleX = wScale
                                scaleY = wScale
                                translationY = wShiftY
                            }
                        )
                    }
                }
            }
        }
    }
}

@Composable
private fun StyledCaptionWord(
    word: Word,
    displayText: String,
    style: Style,
    previewScale: Float,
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
            color = parseHexColor(style.gradientStart ?: style.textColor, Color.White),
            offset = Offset.Zero,
            blurRadius = 18f * previewScale
        )
        style.shadow -> Shadow(
            color = Color.Black.copy(alpha = 0.8f),
            offset = Offset(0f, 2f * previewScale),
            blurRadius = 6f * previewScale
        )
        else -> null
    }

    Box(
        modifier = modifier
            .then(
                if (boxBg != null && boxBg.alpha > 0.01f) {
                    Modifier
                        .clip(RoundedCornerShape((5f * previewScale).dp))
                        .background(boxBg)
                        .padding(horizontal = (4f * previewScale).dp, vertical = (1.5f * previewScale).dp)
                } else Modifier
            ),
        contentAlignment = Alignment.Center
    ) {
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

        // Glow reinforcement layer
        if (style.glow) {
            Text(
                text = displayText,
                textAlign = TextAlign.Center,
                modifier = Modifier.alpha(0.75f),
                style = TextStyle(
                    fontFamily = fontFamily,
                    fontWeight = fontWeight,
                    fontStyle = fontStyle,
                    fontSize = fontSizeSp,
                    lineHeight = fontSizeSp * 1.18f,
                    color = parseHexColor(style.gradientStart ?: style.textColor, Color.White),
                    shadow = Shadow(
                        color = parseHexColor(style.gradientStart ?: style.textColor, Color.White),
                        offset = Offset.Zero,
                        blurRadius = 24f * previewScale
                    )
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
