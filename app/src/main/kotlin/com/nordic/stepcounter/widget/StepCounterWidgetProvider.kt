package com.nordic.stepcounter.widget

import android.app.PendingIntent
import android.appwidget.AppWidgetManager
import android.appwidget.AppWidgetProvider
import android.content.ComponentName
import android.content.Context
import android.content.Intent
import android.content.res.Configuration
import android.widget.RemoteViews
import androidx.compose.ui.graphics.toArgb
import com.nordic.stepcounter.MainActivity
import com.nordic.stepcounter.R
import com.nordic.stepcounter.data.preferences.AppTheme
import com.nordic.stepcounter.data.preferences.UserProfile
import com.nordic.stepcounter.data.repository.StepRepository
import com.nordic.stepcounter.ui.theme.toStepColorPalette
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.launch
import kotlinx.coroutines.withTimeoutOrNull
import java.time.LocalDate
import java.util.Locale

class StepCounterWidgetProvider : AppWidgetProvider() {

    override fun onUpdate(
        context: Context,
        appWidgetManager: AppWidgetManager,
        appWidgetIds: IntArray
    ) {
        if (appWidgetIds.isEmpty()) return

        val appContext = context.applicationContext
        val isSystemDark = isSystemDark(context)
        val pendingResult = goAsync()
        val scope = CoroutineScope(SupervisorJob() + Dispatchers.IO)

        scope.launch {
            try {
                withTimeoutOrNull(UPDATE_TIMEOUT_MS) {
                    val repository = StepRepository.getInstance(appContext)
                    val today = LocalDate.now().toString()
                    val todaySteps = repository.getDailyRecordDirect(today)?.steps ?: 0
                    val profile = repository.userProfileFlow.first()
                    val isPaused = repository.isPausedFlow.first()
                    val resolvedTheme = resolveTheme(profile = profile, isSystemDark = isSystemDark)

                    val views = buildRemoteViews(
                        context = appContext,
                        steps = todaySteps,
                        goal = profile.dailyGoal,
                        isPaused = isPaused,
                        appTheme = resolvedTheme
                    )
                    appWidgetIds.forEach { widgetId ->
                        appWidgetManager.updateAppWidget(widgetId, views)
                    }
                }
            } catch (_: Exception) {
                // Keep previous widget contents intact if storage is temporarily unavailable.
            } finally {
                pendingResult?.finish()
            }
        }
    }

    companion object {
        private const val UPDATE_TIMEOUT_MS = 8_000L

        /**
         * Requests an asynchronous refresh of all active home screen widgets.
         * Safe to call from services, activities, or receivers.
         */
        fun requestUpdate(context: Context) {
            val appContext = context.applicationContext
            val manager = AppWidgetManager.getInstance(appContext)
            val component = ComponentName(appContext, StepCounterWidgetProvider::class.java)
            val ids = manager.getAppWidgetIds(component)
            if (ids.isEmpty()) return

            val intent = Intent(appContext, StepCounterWidgetProvider::class.java).apply {
                action = AppWidgetManager.ACTION_APPWIDGET_UPDATE
                putExtra(AppWidgetManager.EXTRA_APPWIDGET_IDS, ids)
            }
            appContext.sendBroadcast(intent)
        }

        internal fun isSystemDark(context: Context): Boolean {
            return (context.resources.configuration.uiMode and Configuration.UI_MODE_NIGHT_MASK) ==
                Configuration.UI_MODE_NIGHT_YES
        }

        internal fun resolveTheme(profile: UserProfile, isSystemDark: Boolean): AppTheme {
            return AppTheme.resolve(
                palette = profile.themePalette,
                appearance = profile.themeAppearance,
                isSystemDark = isSystemDark
            )
        }

        internal fun resolveTheme(context: Context, profile: UserProfile): AppTheme {
            return resolveTheme(profile = profile, isSystemDark = isSystemDark(context))
        }

        internal fun buildRemoteViews(
            context: Context,
            steps: Int,
            goal: Int,
            isPaused: Boolean,
            appTheme: AppTheme
        ): RemoteViews {
            val palette = appTheme.toStepColorPalette()
            val formattedSteps = String.format(Locale.getDefault(), "%,d", steps.coerceAtLeast(0))
            val formattedGoal = String.format(Locale.getDefault(), "%,d", goal.coerceAtLeast(0))
            val percent = WidgetRingRenderer.calculatePercent(steps, goal)

            val statusText = if (isPaused) {
                context.getString(R.string.widget_status_paused)
            } else {
                context.getString(R.string.widget_status_goal, formattedGoal)
            }
            val contentDescription = if (isPaused) {
                context.getString(R.string.widget_cd_paused, formattedSteps)
            } else {
                context.getString(R.string.widget_cd_active, formattedSteps, formattedGoal, percent)
            }

            val ringBitmap = WidgetRingRenderer.renderRingBitmap(
                steps = steps,
                goal = goal,
                isPaused = isPaused,
                palette = palette
            )

            val launchIntent = Intent(context, MainActivity::class.java).apply {
                flags = Intent.FLAG_ACTIVITY_SINGLE_TOP or Intent.FLAG_ACTIVITY_CLEAR_TOP
            }
            val pendingIntent = PendingIntent.getActivity(
                context,
                0,
                launchIntent,
                PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE
            )

            return RemoteViews(context.packageName, R.layout.widget_step_counter).apply {
                setInt(R.id.widget_bg_fill, "setColorFilter", palette.surface.toArgb())
                setInt(R.id.widget_bg_border, "setColorFilter", palette.border.toArgb())
                setImageViewBitmap(R.id.widget_ring_image, ringBitmap)
                setTextViewText(R.id.widget_step_count, formattedSteps)
                setTextColor(R.id.widget_step_count, palette.primaryText.toArgb())
                setTextViewText(R.id.widget_status_label, statusText)
                setTextColor(R.id.widget_status_label, palette.mutedText.toArgb())
                setContentDescription(R.id.widget_root, contentDescription)
                setOnClickPendingIntent(R.id.widget_root, pendingIntent)
            }
        }
    }
}
