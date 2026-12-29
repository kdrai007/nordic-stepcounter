package com.nordic.stepcounter.widget

import android.graphics.Bitmap
import android.graphics.Canvas
import android.graphics.Paint
import android.graphics.RectF
import android.graphics.Typeface
import androidx.compose.ui.graphics.toArgb
import androidx.core.graphics.createBitmap
import com.nordic.stepcounter.data.preferences.AppTheme
import com.nordic.stepcounter.ui.theme.StepColorPalette
import com.nordic.stepcounter.ui.theme.toStepColorPalette

/**
 * Pure Android Canvas renderer that draws a Swiss minimalist radial progress ring
 * matching the active [StepColorPalette] for use in home screen widget RemoteViews.
 */
object WidgetRingRenderer {

    const val DEFAULT_SIZE_PX = 144
    private const val START_ANGLE_DEGREES = -90f
    private const val FULL_SWEEP_DEGREES = 360f
    private const val DEFAULT_STROKE_RATIO = 0.11f
    private const val DEFAULT_TEXT_SIZE_RATIO = 0.27f

    fun calculateProgress(steps: Int, goal: Int): Float {
        if (goal <= 0 || steps <= 0) return 0f
        return (steps.toFloat() / goal.toFloat()).coerceIn(0f, 1f)
    }

    fun calculateSweepAngle(steps: Int, goal: Int): Float {
        return calculateProgress(steps, goal) * FULL_SWEEP_DEGREES
    }

    fun calculatePercent(steps: Int, goal: Int): Int {
        if (goal <= 0 || steps <= 0) return 0
        return ((steps.toLong() * 100L) / goal.toLong()).coerceIn(0L, 100L).toInt()
    }

    fun formatPercent(steps: Int, goal: Int): String {
        return "${calculatePercent(steps, goal)}%"
    }

    fun renderRingBitmap(
        steps: Int,
        goal: Int,
        isPaused: Boolean,
        appTheme: AppTheme,
        sizePx: Int = DEFAULT_SIZE_PX,
        strokeWidthPx: Float = sizePx * DEFAULT_STROKE_RATIO,
        showCenterLabel: Boolean = true
    ): Bitmap {
        return renderRingBitmap(
            steps = steps,
            goal = goal,
            isPaused = isPaused,
            palette = appTheme.toStepColorPalette(),
            sizePx = sizePx,
            strokeWidthPx = strokeWidthPx,
            showCenterLabel = showCenterLabel
        )
    }

    fun renderRingBitmap(
        steps: Int,
        goal: Int,
        isPaused: Boolean,
        palette: StepColorPalette,
        sizePx: Int = DEFAULT_SIZE_PX,
        strokeWidthPx: Float = sizePx * DEFAULT_STROKE_RATIO,
        showCenterLabel: Boolean = true
    ): Bitmap {
        val safeSize = sizePx.coerceAtLeast(16)
        val safeStroke = strokeWidthPx.coerceIn(1f, safeSize / 3f)
        val bitmap = createBitmap(safeSize, safeSize)
        val canvas = Canvas(bitmap)

        val inset = safeStroke / 2f + 1f
        val oval = RectF(inset, inset, safeSize - inset, safeSize - inset)

        val trackPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
            style = Paint.Style.STROKE
            strokeWidth = safeStroke
            strokeCap = Paint.Cap.ROUND
            color = palette.trackBackground.toArgb()
        }
        canvas.drawArc(oval, START_ANGLE_DEGREES, FULL_SWEEP_DEGREES, false, trackPaint)

        val sweepAngle = calculateSweepAngle(steps, goal)
        if (sweepAngle > 0f) {
            val progressPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
                style = Paint.Style.STROKE
                strokeWidth = safeStroke
                strokeCap = Paint.Cap.ROUND
                color = if (isPaused) palette.mutedText.toArgb() else palette.accent.toArgb()
            }
            canvas.drawArc(oval, START_ANGLE_DEGREES, sweepAngle, false, progressPaint)
        }

        if (showCenterLabel) {
            val label = formatPercent(steps, goal)
            val textPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
                color = if (isPaused) palette.mutedText.toArgb() else palette.primaryText.toArgb()
                textSize = safeSize * DEFAULT_TEXT_SIZE_RATIO
                textAlign = Paint.Align.CENTER
                typeface = Typeface.create(Typeface.DEFAULT, Typeface.BOLD)
            }
            val fontMetrics = textPaint.fontMetrics
            val baselineY = (safeSize / 2f) - ((fontMetrics.ascent + fontMetrics.descent) / 2f)
            canvas.drawText(label, safeSize / 2f, baselineY, textPaint)
        }

        return bitmap
    }
}
