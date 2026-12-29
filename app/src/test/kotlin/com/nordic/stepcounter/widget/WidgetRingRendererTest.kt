package com.nordic.stepcounter.widget

import android.content.Context
import android.view.View
import android.widget.FrameLayout
import android.widget.ImageView
import android.widget.TextView
import androidx.test.core.app.ApplicationProvider
import com.nordic.stepcounter.R
import com.nordic.stepcounter.data.preferences.AppTheme
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner

@RunWith(RobolectricTestRunner::class)
class WidgetRingRendererTest {

    @Test
    fun calculateSweepAngle_handlesBoundsAndEdgeCases() {
        assertEquals(0f, WidgetRingRenderer.calculateSweepAngle(0, 10_000), 0.001f)
        assertEquals(0f, WidgetRingRenderer.calculateSweepAngle(-50, 10_000), 0.001f)
        assertEquals(0f, WidgetRingRenderer.calculateSweepAngle(5_000, 0), 0.001f)
        assertEquals(0f, WidgetRingRenderer.calculateSweepAngle(5_000, -100), 0.001f)
        assertEquals(90f, WidgetRingRenderer.calculateSweepAngle(2_500, 10_000), 0.001f)
        assertEquals(180f, WidgetRingRenderer.calculateSweepAngle(5_000, 10_000), 0.001f)
        assertEquals(360f, WidgetRingRenderer.calculateSweepAngle(10_000, 10_000), 0.001f)
        assertEquals(360f, WidgetRingRenderer.calculateSweepAngle(25_000, 10_000), 0.001f)
    }

    @Test
    fun calculatePercentAndFormat_clampsSafelyWithoutOverflow() {
        assertEquals(0, WidgetRingRenderer.calculatePercent(0, 6_000))
        assertEquals(0, WidgetRingRenderer.calculatePercent(1_000, 0))
        assertEquals(0, WidgetRingRenderer.calculatePercent(-500, 6_000))
        assertEquals(50, WidgetRingRenderer.calculatePercent(3_000, 6_000))
        assertEquals(100, WidgetRingRenderer.calculatePercent(12_000, 6_000))
        assertEquals(100, WidgetRingRenderer.calculatePercent(Int.MAX_VALUE, 10_000))
        assertEquals("75%", WidgetRingRenderer.formatPercent(7_500, 10_000))
        assertEquals("0%", WidgetRingRenderer.formatPercent(0, 10_000))
    }

    @Test
    fun renderRingBitmap_producesRequestedSizeAcrossThemesAndStates() {
        val activeDark = WidgetRingRenderer.renderRingBitmap(
            steps = 5_000,
            goal = 10_000,
            isPaused = false,
            appTheme = AppTheme.NORDIC_DARK,
            sizePx = 128
        )
        assertEquals(128, activeDark.width)
        assertEquals(128, activeDark.height)

        val pausedLight = WidgetRingRenderer.renderRingBitmap(
            steps = 5_000,
            goal = 10_000,
            isPaused = true,
            appTheme = AppTheme.GRUVBOX_LIGHT,
            sizePx = 96,
            showCenterLabel = false
        )
        assertEquals(96, pausedLight.width)
        assertEquals(96, pausedLight.height)

        val clampedSmall = WidgetRingRenderer.renderRingBitmap(
            steps = 1_000,
            goal = 10_000,
            isPaused = false,
            appTheme = AppTheme.TOKYONIGHT_DARK,
            sizePx = 4
        )
        assertTrue(clampedSmall.width >= 16)
        assertTrue(clampedSmall.height >= 16)
    }

    @Test
    fun buildRemoteViews_populatesActiveAndPausedStates() {
        val context = ApplicationProvider.getApplicationContext<Context>()
        val parent = FrameLayout(context)

        val activeViews = StepCounterWidgetProvider.buildRemoteViews(
            context = context,
            steps = 4_200,
            goal = 8_000,
            isPaused = false,
            appTheme = AppTheme.NORDIC_DARK
        )
        val activeView = activeViews.apply(context, parent)
        assertEquals("4,200", activeView.findViewById<TextView>(R.id.widget_step_count).text.toString())
        assertEquals("OF 8,000", activeView.findViewById<TextView>(R.id.widget_status_label).text.toString())
        assertNotNull(activeView.findViewById<ImageView>(R.id.widget_ring_image).drawable)
        assertTrue(activeView.findViewById<View>(R.id.widget_root).contentDescription.toString().contains("4,200"))

        val pausedViews = StepCounterWidgetProvider.buildRemoteViews(
            context = context,
            steps = 4_200,
            goal = 8_000,
            isPaused = true,
            appTheme = AppTheme.CATPPUCCIN_LIGHT
        )
        val pausedView = pausedViews.apply(context, parent)
        assertEquals("PAUSED", pausedView.findViewById<TextView>(R.id.widget_status_label).text.toString())
        assertTrue(pausedView.findViewById<View>(R.id.widget_root).contentDescription.toString().contains("paused"))
    }
}
