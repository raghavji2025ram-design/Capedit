package com.example.media

import android.content.Context
import android.graphics.Canvas
import android.graphics.Color
import android.graphics.LinearGradient
import android.graphics.Paint
import android.graphics.RectF
import android.graphics.Shader
import com.example.data.model.CaptionAnimation
import com.example.data.model.Project
import com.example.data.model.Style
import com.example.data.model.Word
import com.example.data.model.effectiveStyleFor
import com.example.data.model.parseHexColorInt
import kotlin.math.PI
import kotlin.math.cos
import kotlin.math.hypot
import kotlin.math.max
import kotlin.math.pow
import kotlin.math.sin

object CaptionCanvasRenderer {

    private data class MeasuredWord(
        val word: Word,
        val style: Style,
        val text: String,
        val width: Float,
        val textSizePx: Float,
        val ascent: Float,
        val descent: Float,
        val isActive: Boolean
    )

    fun drawCaptionOverlay(
        context: Context,
        canvas: Canvas,
        canvasWidth: Int,
        canvasHeight: Int,
        project: Project,
        timeMs: Long
    ) {
        val segment = project.segments.firstOrNull { timeMs in it.start..it.end } ?: return
        if (segment.words.isEmpty()) return

        val scaleFactor = canvasWidth / 360f
        val maxLineWidth = canvasWidth * 0.84f
        val spaceBase = 10f * scaleFactor

        val segElapsed = (timeMs - segment.start).coerceAtLeast(0L)
        val segAnim = if (segment.animation != CaptionAnimation.NONE) {
            segment.animation
        } else {
            project.globalStyle.animation ?: CaptionAnimation.NONE
        }
        val segDur = segment.animationDurationMs.coerceIn(100L, 10_000L).toFloat()
        val segProgress = (segElapsed.toFloat() / segDur).coerceIn(0f, 1f)
        val segTimeSec = segElapsed / 1000f

        var globalAlpha = 1f
        var globalScale = 1f
        var globalTranslateX = 0f
        var globalTranslateY = 0f
        var globalBlurAmount = 0f
        var globalGlowBoost = 0f

        when (segAnim) {
            CaptionAnimation.POP_IN -> {
                globalScale = popScale(segProgress)
                globalAlpha = (segProgress * 2.8f).coerceIn(0f, 1f)
            }
            CaptionAnimation.SOFT_ZOOM -> {
                val eased = 1f - (1f - segProgress).pow(4)
                globalScale = 0.86f + 0.14f * eased
                globalAlpha = (1f - (1f - segProgress).pow(3)).coerceIn(0f, 1f)
            }
            CaptionAnimation.CINEMATIC_ZOOM -> {
                globalScale = 0.90f + 0.20f * easeOutCubic(segProgress)
                globalAlpha = (1f - (1f - segProgress).pow(3)).coerceIn(0f, 1f)
            }
            CaptionAnimation.BLUR_REVEAL -> {
                globalScale = 1.08f - 0.08f * easeOutCubic(segProgress)
                globalAlpha = easeOutCubic(segProgress).coerceIn(0.18f, 1f)
                globalBlurAmount = (1f - easeOutCubic(segProgress)).coerceIn(0f, 1f)
            }
            CaptionAnimation.FADE -> {
                globalAlpha = easeOutCubic(segProgress)
            }
            CaptionAnimation.SPARKLE_FADE -> {
                globalAlpha = (easeOutCubic(segProgress) * (0.90f + 0.10f * sin(segTimeSec * 5.2f))).coerceIn(0f, 1f)
                globalTranslateY = (1f - easeOutCubic(segProgress)) * 22f * scaleFactor
                globalBlurAmount = ((1f - easeOutCubic(segProgress)) * 0.45f).coerceIn(0f, 1f)
                globalGlowBoost = 0.35f + 0.25f * (0.5f + 0.5f * sin(segTimeSec * 5.8f))
            }
            CaptionAnimation.SLIDE_UP -> {
                globalAlpha = easeOutCubic(segProgress)
                globalTranslateY = (1f - easeOutCubic(segProgress)) * 38f * scaleFactor
            }
            CaptionAnimation.SLIDE_LEFT -> {
                globalAlpha = easeOutCubic(segProgress)
                globalTranslateX = (1f - easeOutQuint(segProgress)) * 88f * scaleFactor
            }
            CaptionAnimation.SMOOTH_RISE -> {
                globalAlpha = (1f - (1f - segProgress).pow(3)).coerceIn(0f, 1f)
                globalTranslateY = (1f - easeOutQuint(segProgress)) * 44f * scaleFactor
            }
            CaptionAnimation.FLOAT_DRIFT -> {
                globalAlpha = (segProgress * 2.4f).coerceIn(0f, 1f)
                globalTranslateX = sin(segTimeSec * 1.4f) * 8f * scaleFactor
                globalTranslateY = cos(segTimeSec * 1.85f) * 10f * scaleFactor
            }
            CaptionAnimation.GLOW_PULSE -> {
                globalGlowBoost = 0.65f + 0.55f * (0.5f + 0.5f * sin(segTimeSec * 4.2f))
            }
            CaptionAnimation.HEARTBEAT -> {
                val beat = ((segTimeSec * 1.65f) % 1f)
                val thump1 = if (beat < 0.16f) sin((beat / 0.16f) * PI.toFloat()) else 0f
                val thump2 = if (beat in 0.22f..0.38f) sin(((beat - 0.22f) / 0.16f) * PI.toFloat()) * 0.65f else 0f
                globalScale = 1f + 0.11f * (thump1 + thump2)
            }
            CaptionAnimation.GLITCH_SNAP -> {
                if (segProgress < 0.48f) {
                    val decay = 1f - segProgress / 0.48f
                    globalTranslateX = sin(segProgress * 74f) * 16f * scaleFactor * decay
                    globalScale = 1f + sin(segProgress * 42f) * 0.08f * decay
                    if (segProgress < 0.35f && sin(segProgress * 65f) > 0.55f) globalAlpha = 0.55f
                }
            }
            else -> Unit
        }

        val wavePhase = if (segAnim == CaptionAnimation.WAVE) {
            ((timeMs - segment.start).coerceAtLeast(0L)) / 260f
        } else 0f

        val paint = Paint(Paint.ANTI_ALIAS_FLAG)
        val measuredWords = segment.words.mapIndexed { idx, w ->
            val st = effectiveStyleFor(w, project.globalStyle)
            val textSizePx = st.size * scaleFactor * 0.92f
            paint.typeface = FontManager.getAndroidTypeface(context, st.fontFamily, st.bold, st.italic)
            paint.textSize = textSizePx

            var display = w.visibleText
            if (segAnim == CaptionAnimation.TYPEWRITER) {
                val totalChars = segment.words.sumOf { it.visibleText.length }.coerceAtLeast(1)
                val visibleChars = (segProgress * totalChars).toInt()
                val charsBefore = segment.words.take(idx).sumOf { it.visibleText.length }
                val allowed = (visibleChars - charsBefore).coerceIn(0, display.length)
                display = display.substring(0, allowed)
            }

            val isActive = timeMs in w.start..w.end
            MeasuredWord(
                word = w,
                style = st,
                text = display,
                width = if (display.isEmpty()) 0f else paint.measureText(display),
                textSizePx = textSizePx,
                ascent = paint.fontMetrics.ascent,
                descent = paint.fontMetrics.descent,
                isActive = isActive
            )
        }.filter { it.text.isNotEmpty() }

        if (measuredWords.isEmpty()) return

        val lines = mutableListOf<List<MeasuredWord>>()
        var currentLine = mutableListOf<MeasuredWord>()
        var currentWidth = 0f

        for (mw in measuredWords) {
            val extraSpace = if (currentLine.isEmpty()) 0f else spaceBase
            if (currentLine.isNotEmpty() && currentWidth + extraSpace + mw.width > maxLineWidth) {
                lines.add(currentLine)
                currentLine = mutableListOf(mw)
                currentWidth = mw.width
            } else {
                currentLine.add(mw)
                currentWidth += extraSpace + mw.width
            }
        }
        if (currentLine.isNotEmpty()) lines.add(currentLine)

        val lineHeights = lines.map { line ->
            val maxHeight = line.maxOf { it.descent - it.ascent }
            maxHeight + 10f * scaleFactor
        }
        val totalHeight = lineHeights.sum()

        val centerX = canvasWidth * (0.5f + project.boxOffsetX)
        val centerY = canvasHeight * (0.5f + project.boxOffsetY)
        val boxRotation = project.globalStyle.rotationDeg

        canvas.save()
        // Apply global rotation around caption box center, then smooth animation transform
        canvas.translate(centerX, centerY)
        canvas.rotate(boxRotation)
        canvas.translate(globalTranslateX, globalTranslateY)
        canvas.scale(globalScale, globalScale)
        canvas.translate(-centerX, -centerY)

        var baselineCursorY = centerY - totalHeight / 2f
        var globalWordIdx = 0

        lines.forEachIndexed { lineIdx, line ->
            val lineHeight = lineHeights[lineIdx]
            val lineWidth = line.sumOf { it.width.toDouble() }.toFloat() +
                spaceBase * max(0, line.size - 1)
            var cursorX = centerX - lineWidth / 2f
            val maxAscent = line.minOf { it.ascent }
            val baselineY = baselineCursorY - maxAscent + 4f * scaleFactor

            for (mw in line) {
                val st = mw.style
                val wordAnim = st.animation ?: segAnim
                val wordElapsed = (timeMs - mw.word.start).coerceAtLeast(0L)
                val wordDur = st.animationDurationMs.coerceAtLeast(100L).toFloat()
                val wordProgress = (wordElapsed.toFloat() / wordDur).coerceIn(0f, 1f)

                var wScale = 1f
                var wOffsetX = 0f
                var wOffsetY = 0f
                var wGlowBoost = globalGlowBoost
                var wBlur = globalBlurAmount
                val hasWordAnim = st.animation != null && st.animation != CaptionAnimation.NONE
                val wordTimeSec = wordElapsed / 1000f
                when {
                    wordAnim == CaptionAnimation.WORD_BOUNCE && mw.isActive -> {
                        wScale = 1f + 0.16f * sin(wordProgress * PI.toFloat()).coerceAtLeast(0f)
                        wOffsetY = -8f * scaleFactor * sin(wordProgress * PI.toFloat()).coerceAtLeast(0f)
                    }
                    hasWordAnim && wordAnim == CaptionAnimation.POP_IN && mw.isActive -> {
                        wScale = popScale(wordProgress)
                    }
                    hasWordAnim && wordAnim == CaptionAnimation.SOFT_ZOOM && mw.isActive -> {
                        wScale = 0.82f + 0.18f * (1f - (1f - wordProgress).pow(4))
                    }
                    hasWordAnim && wordAnim == CaptionAnimation.CINEMATIC_ZOOM && mw.isActive -> {
                        wScale = 0.88f + 0.22f * easeOutCubic(wordProgress)
                    }
                    hasWordAnim && wordAnim == CaptionAnimation.HEARTBEAT && mw.isActive -> {
                        wScale = 1f + 0.14f * sin(wordProgress * PI.toFloat() * 2f).coerceAtLeast(0f)
                    }
                    hasWordAnim && wordAnim == CaptionAnimation.SLIDE_UP && mw.isActive -> {
                        wOffsetY = (1f - easeOutCubic(wordProgress)) * 20f * scaleFactor
                    }
                    hasWordAnim && wordAnim == CaptionAnimation.SLIDE_LEFT && mw.isActive -> {
                        wOffsetX = (1f - easeOutQuint(wordProgress)) * 38f * scaleFactor
                    }
                    hasWordAnim && wordAnim == CaptionAnimation.SMOOTH_RISE && mw.isActive -> {
                        wOffsetY = (1f - easeOutQuint(wordProgress)) * 24f * scaleFactor
                    }
                    hasWordAnim && wordAnim == CaptionAnimation.FLOAT_DRIFT && mw.isActive -> {
                        wOffsetY = sin(wordTimeSec * 2.6f) * 7f * scaleFactor
                    }
                    hasWordAnim && wordAnim == CaptionAnimation.GLITCH_SNAP && mw.isActive && wordProgress < 0.5f -> {
                        wOffsetX = sin(wordProgress * 70f) * 9f * scaleFactor * (1f - wordProgress / 0.5f)
                    }
                    hasWordAnim && wordAnim == CaptionAnimation.BLUR_REVEAL && mw.isActive -> {
                        wBlur = wBlur.coerceAtLeast(1f - easeOutCubic(wordProgress))
                    }
                    hasWordAnim && wordAnim == CaptionAnimation.GLOW_PULSE && mw.isActive -> {
                        wGlowBoost = wGlowBoost.coerceAtLeast(0.6f + 0.55f * sin(wordProgress * PI.toFloat()).coerceAtLeast(0f))
                    }
                    segAnim == CaptionAnimation.WAVE || wordAnim == CaptionAnimation.WAVE -> {
                        wOffsetY = sin((wavePhase - globalWordIdx * 0.55f).toDouble()).toFloat() * 5.5f * scaleFactor
                    }
                }
                globalWordIdx++

                val extraWordRot = if (mw.word.style != null) {
                    mw.word.style.rotationDeg - boxRotation
                } else 0f

                val wordCenterX = cursorX + wOffsetX + mw.width / 2f
                val wordCenterY = baselineY + (mw.ascent + mw.descent) / 2f + wOffsetY

                canvas.save()
                canvas.translate(wordCenterX, wordCenterY)
                canvas.rotate(extraWordRot)
                canvas.scale(wScale, wScale)
                canvas.translate(-wordCenterX, -wordCenterY)

                val drawX = cursorX + wOffsetX
                val drawY = baselineY + wOffsetY
                val padX = 5f * scaleFactor
                val padY = 3f * scaleFactor

                val rect = RectF(
                    drawX - padX,
                    drawY + mw.ascent - padY,
                    drawX + mw.width + padX,
                    drawY + mw.descent + padY
                )
                val radius = 7f * scaleFactor

                // Background box fill
                if (!st.boxColor.isNullOrBlank()) {
                    val boxPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
                        style = Paint.Style.FILL
                        color = applyAlpha(parseHexColorInt(st.boxColor, Color.BLACK), globalAlpha)
                    }
                    canvas.drawRoundRect(rect, radius, radius, boxPaint)
                }

                // Independent box border stroke
                if (st.boxBorderWidth > 0.1f) {
                    val borderPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
                        style = Paint.Style.STROKE
                        strokeWidth = st.boxBorderWidth * scaleFactor * 0.9f
                        color = applyAlpha(
                            parseHexColorInt(st.boxBorderColor ?: st.outlineColor, Color.WHITE),
                            globalAlpha
                        )
                    }
                    canvas.drawRoundRect(rect, radius, radius, borderPaint)
                }

                val tf = FontManager.getAndroidTypeface(context, st.fontFamily, st.bold, st.italic)

                // Multi-layer glow pass matching Compose preview (plus GLOW_PULSE boost)
                if (st.glow || wGlowBoost > 0.05f) {
                    val strength = (if (st.glow) st.glowIntensity else 0.45f).coerceIn(0.1f, 1.5f) + wGlowBoost * 0.65f
                    val glowRgb = parseHexColorInt(
                        st.glowColor ?: st.gradientStart ?: st.textColor,
                        Color.WHITE
                    )
                    val outerGlow = Paint(Paint.ANTI_ALIAS_FLAG).apply {
                        typeface = tf
                        textSize = mw.textSizePx
                        style = Paint.Style.FILL
                        color = applyAlpha(glowRgb, globalAlpha * (0.72f * strength).coerceAtMost(0.95f))
                        setShadowLayer(22f * strength * scaleFactor, 0f, 0f, color)
                    }
                    canvas.drawText(mw.text, drawX, drawY, outerGlow)

                    val innerGlow = Paint(Paint.ANTI_ALIAS_FLAG).apply {
                        typeface = tf
                        textSize = mw.textSizePx
                        style = Paint.Style.FILL
                        color = applyAlpha(glowRgb, globalAlpha * (0.55f * strength).coerceAtMost(0.85f))
                        setShadowLayer(10f * strength * scaleFactor, 0f, 0f, color)
                    }
                    canvas.drawText(mw.text, drawX, drawY, innerGlow)
                }

                // Soft Blur focus pass matching Compose preview
                if (wBlur > 0.04f) {
                    val blurRgb = parseHexColorInt(st.textColor, Color.WHITE)
                    val blurPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
                        typeface = tf
                        textSize = mw.textSizePx
                        style = Paint.Style.FILL
                        color = applyAlpha(blurRgb, globalAlpha * (wBlur * 0.45f).coerceAtMost(0.45f))
                        setShadowLayer(wBlur * 22f * scaleFactor, 0f, 0f, color)
                    }
                    canvas.drawText(mw.text, drawX, drawY, blurPaint)
                }

                // Outline stroke pass
                if (st.outlineWidth > 0.1f) {
                    val strokePaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
                        typeface = tf
                        textSize = mw.textSizePx
                        style = Paint.Style.STROKE
                        strokeJoin = Paint.Join.ROUND
                        strokeCap = Paint.Cap.ROUND
                        strokeWidth = st.outlineWidth * scaleFactor * 1.4f
                        color = applyAlpha(parseHexColorInt(st.outlineColor, Color.BLACK), globalAlpha)
                        if (st.shadow) {
                            setShadowLayer(
                                4f * scaleFactor,
                                0f,
                                2f * scaleFactor,
                                applyAlpha(Color.BLACK, globalAlpha * 0.75f)
                            )
                        }
                    }
                    canvas.drawText(mw.text, drawX, drawY, strokePaint)
                }

                // Fill pass (Solid or Gradient)
                val fillPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
                    typeface = tf
                    textSize = mw.textSizePx
                    style = Paint.Style.FILL
                    isUnderlineText = st.underline
                    if (st.hasGradient) {
                        val rad = Math.toRadians(st.gradientAngle.toDouble())
                        val halfDiag = hypot(mw.width * 0.5, (mw.descent - mw.ascent) * 0.5).toFloat()
                            .coerceAtLeast(1f)
                        val dx = cos(rad).toFloat() * halfDiag
                        val dy = sin(rad).toFloat() * halfDiag
                        val c1 = applyAlpha(parseHexColorInt(st.gradientStart, Color.WHITE), globalAlpha)
                        val c2 = applyAlpha(parseHexColorInt(st.gradientEnd, Color.YELLOW), globalAlpha)
                        shader = LinearGradient(
                            wordCenterX - dx,
                            wordCenterY - dy,
                            wordCenterX + dx,
                            wordCenterY + dy,
                            c1,
                            c2,
                            Shader.TileMode.CLAMP
                        )
                    } else {
                        color = applyAlpha(parseHexColorInt(st.textColor, Color.WHITE), globalAlpha)
                    }
                    if (st.shadow && st.outlineWidth <= 0.1f) {
                        setShadowLayer(
                            5f * scaleFactor,
                            0f,
                            2f * scaleFactor,
                            applyAlpha(Color.BLACK, globalAlpha * 0.75f)
                        )
                    }
                }
                canvas.drawText(mw.text, drawX, drawY, fillPaint)

                canvas.restore()
                cursorX += mw.width + spaceBase
            }

            baselineCursorY += lineHeight
        }

        canvas.restore()
    }

    private fun popScale(p: Float): Float = when {
        p < 0.58f -> 0.58f + (p / 0.58f) * 0.50f
        p < 1f -> 1.08f - ((p - 0.58f) / 0.42f) * 0.08f
        else -> 1f
    }

    private fun easeOutCubic(p: Float): Float {
        val inv = 1f - p.coerceIn(0f, 1f)
        return 1f - inv * inv * inv
    }

    private fun easeOutQuint(p: Float): Float {
        val inv = 1f - p.coerceIn(0f, 1f)
        return 1f - inv * inv * inv * inv * inv
    }

    private fun applyAlpha(color: Int, factor: Float): Int {
        val baseAlpha = Color.alpha(color)
        val outAlpha = (baseAlpha * factor.coerceIn(0f, 1f)).toInt().coerceIn(0, 255)
        return Color.argb(outAlpha, Color.red(color), Color.green(color), Color.blue(color))
    }
}
