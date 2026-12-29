package com.nordic.stepcounter.ui.theme

import android.app.Activity
import androidx.compose.foundation.isSystemInDarkTheme
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.darkColorScheme
import androidx.compose.material3.lightColorScheme
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.SideEffect
import androidx.compose.ui.platform.LocalView
import androidx.core.view.WindowCompat
import com.nordic.stepcounter.data.preferences.AppTheme
import com.nordic.stepcounter.data.preferences.ThemeAppearance
import com.nordic.stepcounter.data.preferences.ThemePalette

@Composable
fun NordicStepTheme(
    palette: ThemePalette,
    appearance: ThemeAppearance,
    content: @Composable () -> Unit
) {
    val resolvedTheme = AppTheme.resolve(
        palette = palette,
        appearance = appearance,
        isSystemDark = isSystemInDarkTheme()
    )
    NordicStepTheme(appTheme = resolvedTheme, content = content)
}

@Composable
fun NordicStepTheme(
    appTheme: AppTheme = AppTheme.NORDIC_DARK,
    content: @Composable () -> Unit
) {
    val palette = appTheme.toStepColorPalette()

    val colorScheme = if (appTheme.isDark) {
        darkColorScheme(
            primary = palette.accent,
            onPrimary = palette.background,
            secondary = palette.accent,
            onSecondary = palette.background,
            secondaryContainer = palette.accent.copy(alpha = 0.16f),
            onSecondaryContainer = palette.primaryText,
            background = palette.background,
            onBackground = palette.primaryText,
            surface = palette.surface,
            onSurface = palette.primaryText,
            surfaceVariant = palette.surface,
            onSurfaceVariant = palette.mutedText,
            surfaceContainer = palette.surface,
            outline = palette.border,
            outlineVariant = palette.border
        )
    } else {
        lightColorScheme(
            primary = palette.accent,
            onPrimary = palette.background,
            secondary = palette.accent,
            onSecondary = palette.background,
            secondaryContainer = palette.accent.copy(alpha = 0.16f),
            onSecondaryContainer = palette.primaryText,
            background = palette.background,
            onBackground = palette.primaryText,
            surface = palette.surface,
            onSurface = palette.primaryText,
            surfaceVariant = palette.surface,
            onSurfaceVariant = palette.mutedText,
            surfaceContainer = palette.surface,
            outline = palette.border,
            outlineVariant = palette.border
        )
    }

    val view = LocalView.current
    if (!view.isInEditMode) {
        SideEffect {
            val window = (view.context as? Activity)?.window ?: return@SideEffect
            val insetsController = WindowCompat.getInsetsController(window, view)
            insetsController.isAppearanceLightStatusBars = !appTheme.isDark
            insetsController.isAppearanceLightNavigationBars = !appTheme.isDark
        }
    }

    CompositionLocalProvider(LocalStepPalette provides palette) {
        MaterialTheme(
            colorScheme = colorScheme,
            typography = SwissTypography,
            content = content
        )
    }
}
