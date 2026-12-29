package com.nordic.stepcounter.ui.screens

import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.clickable
import androidx.compose.foundation.isSystemInDarkTheme
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.IntrinsicSize
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.FilterChip
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Surface
import androidx.compose.material3.Switch
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.unit.dp
import com.nordic.stepcounter.R
import com.nordic.stepcounter.data.preferences.AppTheme
import com.nordic.stepcounter.data.preferences.ThemeAppearance
import com.nordic.stepcounter.data.preferences.ThemePalette
import com.nordic.stepcounter.domain.StepCalculationEngine
import com.nordic.stepcounter.domain.UnitSystem
import com.nordic.stepcounter.domain.backup.BackupSnapshot
import com.nordic.stepcounter.ui.BackupErrorReason
import com.nordic.stepcounter.ui.BackupSuccessType
import com.nordic.stepcounter.ui.BackupUiState
import com.nordic.stepcounter.ui.StepUiState
import com.nordic.stepcounter.ui.screens.profile.CalibrationDialog
import com.nordic.stepcounter.ui.screens.profile.CustomGoalDialog
import com.nordic.stepcounter.ui.screens.profile.ExportPassphraseDialog
import com.nordic.stepcounter.ui.screens.profile.RestorePreviewDialog
import com.nordic.stepcounter.ui.screens.profile.UnlockBackupDialog
import com.nordic.stepcounter.ui.theme.LocalStepPalette
import com.nordic.stepcounter.ui.theme.isDark
import com.nordic.stepcounter.ui.theme.toStepColorPalette
import java.time.Instant
import java.time.ZoneId
import java.time.format.DateTimeFormatter
import java.time.format.FormatStyle
import java.util.Locale
import kotlin.math.roundToInt

private val GOAL_PRESETS = listOf(6000, 8000, 10000, 12000)
private const val STALE_BACKUP_THRESHOLD_MS = 30L * 24L * 60L * 60L * 1_000L

@OptIn(ExperimentalLayoutApi::class)
@Composable
fun ProfileScreen(
    state: StepUiState,
    onSelectGoal: (Int) -> Unit,
    onSelectTheme: (AppTheme) -> Unit,
    onUpdatePhysicalProfile: (heightCm: Float, weightKg: Float, isMale: Boolean, customStrideMeters: Float) -> Unit = { _, _, _, _ -> },
    backupState: BackupUiState = BackupUiState.Idle,
    onRequestExportBackup: (passphrase: String?) -> Unit = {},
    onRequestRestoreBackup: () -> Unit = {},
    onUnlockEncryptedBackup: (pendingBytes: ByteArray, passphrase: String) -> Unit = { _, _ -> },
    onConfirmRestoreBackup: (snapshot: BackupSnapshot, restoreProfile: Boolean) -> Unit = { _, _ -> },
    onDismissBackupState: () -> Unit = {},
    onSelectUnitSystem: (UnitSystem) -> Unit = {},
    onSelectThemeSelection: (ThemePalette, ThemeAppearance) -> Unit = { palette, appearance ->
        onSelectTheme(AppTheme.resolve(palette, appearance, isSystemDark = appearance != ThemeAppearance.LIGHT))
    },
    onToggleGoalNotification: (Boolean) -> Unit = {},
    onToggleLockScreenPrivacy: (Boolean) -> Unit = {},
    onRequestExportCsv: () -> Unit = {},
    onToggleAutoBackup: (Boolean) -> Unit = {},
    onChooseAutoBackupFolder: () -> Unit = {},
    isBatteryUnrestricted: Boolean = true,
    onOpenBatterySettings: () -> Unit = {},
    modifier: Modifier = Modifier
) {
    val palette = LocalStepPalette.current
    val locale = Locale.getDefault()
    val systemIsDark = isSystemInDarkTheme()
    val isImperial = state.unitSystem == UnitSystem.IMPERIAL
    var showCalibrationDialog by rememberSaveable { mutableStateOf(false) }
    var showCustomGoalDialog by rememberSaveable { mutableStateOf(false) }
    var showExportPassphraseDialog by rememberSaveable { mutableStateOf(false) }

    Column(
        modifier = modifier
            .fillMaxSize()
            .verticalScroll(rememberScrollState())
            .padding(24.dp)
    ) {
        Text(
            text = stringResource(R.string.profile_header),
            style = MaterialTheme.typography.labelSmall,
            color = palette.mutedText
        )

        Spacer(modifier = Modifier.height(20.dp))
        Text(
            text = stringResource(R.string.profile_daily_goal),
            style = MaterialTheme.typography.labelSmall,
            color = palette.primaryText
        )
        Spacer(modifier = Modifier.height(8.dp))
        FlowRow(
            horizontalArrangement = Arrangement.spacedBy(8.dp),
            verticalArrangement = Arrangement.spacedBy(4.dp)
        ) {
            GOAL_PRESETS.forEach { preset ->
                FilterChip(
                    selected = state.dailyGoal == preset,
                    onClick = { onSelectGoal(preset) },
                    label = {
                        Text(
                            String.format(locale, "%,d", preset),
                            style = MaterialTheme.typography.labelSmall
                        )
                    }
                )
            }
            val isCustomGoal = state.dailyGoal !in GOAL_PRESETS
            val customLabel = if (isCustomGoal) {
                stringResource(
                    R.string.profile_custom_goal_active,
                    String.format(locale, "%,d", state.dailyGoal)
                )
            } else {
                stringResource(R.string.profile_custom_goal)
            }
            FilterChip(
                selected = isCustomGoal,
                onClick = { showCustomGoalDialog = true },
                label = { Text(customLabel, style = MaterialTheme.typography.labelSmall) }
            )
        }

        // Units selector
        Spacer(modifier = Modifier.height(24.dp))
        Text(
            text = stringResource(R.string.profile_units),
            style = MaterialTheme.typography.labelSmall,
            color = palette.primaryText
        )
        Spacer(modifier = Modifier.height(8.dp))
        FlowRow(
            horizontalArrangement = Arrangement.spacedBy(8.dp),
            verticalArrangement = Arrangement.spacedBy(4.dp)
        ) {
            FilterChip(
                selected = state.unitSystem == UnitSystem.METRIC,
                onClick = { onSelectUnitSystem(UnitSystem.METRIC) },
                label = {
                    Text(
                        stringResource(R.string.profile_units_metric),
                        style = MaterialTheme.typography.labelSmall
                    )
                }
            )
            FilterChip(
                selected = state.unitSystem == UnitSystem.IMPERIAL,
                onClick = { onSelectUnitSystem(UnitSystem.IMPERIAL) },
                label = {
                    Text(
                        stringResource(R.string.profile_units_imperial),
                        style = MaterialTheme.typography.labelSmall
                    )
                }
            )
        }

        // Biometrics & Stride
        Spacer(modifier = Modifier.height(24.dp))
        Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.SpaceBetween,
            verticalAlignment = Alignment.CenterVertically
        ) {
            Text(
                text = stringResource(R.string.profile_biometrics_stride),
                style = MaterialTheme.typography.labelSmall,
                color = palette.primaryText
            )
            Text(
                text = stringResource(R.string.profile_calibrate),
                style = MaterialTheme.typography.labelSmall,
                color = palette.accent,
                modifier = Modifier
                    .clickable { showCalibrationDialog = true }
                    .padding(4.dp)
            )
        }
        Spacer(modifier = Modifier.height(8.dp))
        Surface(
            modifier = Modifier
                .fillMaxWidth()
                .clickable { showCalibrationDialog = true },
            shape = RoundedCornerShape(10.dp),
            color = palette.surface,
            border = BorderStroke(1.dp, palette.border)
        ) {
            Column(modifier = Modifier.padding(14.dp)) {
                val biometricsText = if (isImperial) {
                    val (feet, inches) = StepCalculationEngine.cmToFeetInches(state.heightCm)
                    val weightLbs = StepCalculationEngine.kgToLbs(state.weightKg).roundToInt()
                    stringResource(R.string.profile_biometrics_summary_imperial, feet, inches, weightLbs)
                } else {
                    stringResource(
                        R.string.profile_biometrics_summary,
                        state.heightCm.toInt(),
                        state.weightKg.toInt()
                    )
                }
                Text(
                    text = biometricsText,
                    style = MaterialTheme.typography.titleMedium,
                    color = palette.primaryText
                )
                Spacer(modifier = Modifier.height(4.dp))
                val sexLabel = stringResource(if (state.isMale) R.string.sex_male else R.string.sex_female)
                val strideType = stringResource(
                    if (state.customStrideMeters > 0f) R.string.profile_stride_custom else R.string.profile_stride_estimated
                )
                val strideSummary = if (isImperial) {
                    stringResource(
                        R.string.profile_stride_summary_imperial,
                        sexLabel,
                        StepCalculationEngine.metersToInches(state.effectiveStrideLengthMeters),
                        strideType
                    )
                } else {
                    stringResource(
                        R.string.profile_stride_summary,
                        sexLabel,
                        state.effectiveStrideLengthMeters,
                        strideType
                    )
                }
                Text(
                    text = strideSummary,
                    style = MaterialTheme.typography.bodySmall,
                    color = palette.mutedText
                )
            }
        }

        // Notifications & Privacy
        Spacer(modifier = Modifier.height(28.dp))
        Text(
            text = stringResource(R.string.profile_notifications_privacy),
            style = MaterialTheme.typography.labelSmall,
            color = palette.primaryText
        )
        Spacer(modifier = Modifier.height(8.dp))
        Surface(
            modifier = Modifier.fillMaxWidth(),
            shape = RoundedCornerShape(10.dp),
            color = palette.surface,
            border = BorderStroke(1.dp, palette.border)
        ) {
            Column(
                modifier = Modifier.padding(14.dp),
                verticalArrangement = Arrangement.spacedBy(12.dp)
            ) {
                SettingsSwitchRow(
                    title = stringResource(R.string.profile_goal_notification_title),
                    subtitle = stringResource(R.string.profile_goal_notification_desc),
                    checked = state.goalNotificationEnabled,
                    onCheckedChange = onToggleGoalNotification
                )
                HorizontalDivider(color = palette.border)
                SettingsSwitchRow(
                    title = stringResource(R.string.profile_lockscreen_privacy_title),
                    subtitle = stringResource(R.string.profile_lockscreen_privacy_desc),
                    checked = state.lockScreenPrivacyEnabled,
                    onCheckedChange = onToggleLockScreenPrivacy
                )
            }
        }

        // Backup & Export
        Spacer(modifier = Modifier.height(28.dp))
        Text(
            text = stringResource(R.string.profile_cloud_backup),
            style = MaterialTheme.typography.labelSmall,
            color = palette.primaryText
        )
        Spacer(modifier = Modifier.height(8.dp))
        val isBackupWorking = backupState is BackupUiState.InProgress
        val lastBackupFormatted = remember(state.lastBackupTimestampMs, locale) {
            if (state.lastBackupTimestampMs > 0L) {
                DateTimeFormatter.ofLocalizedDateTime(FormatStyle.MEDIUM, FormatStyle.SHORT)
                    .withLocale(locale)
                    .withZone(ZoneId.systemDefault())
                    .format(Instant.ofEpochMilli(state.lastBackupTimestampMs))
            } else {
                null
            }
        }
        val isBackupStale = remember(state.lastBackupTimestampMs) {
            state.lastBackupTimestampMs > 0L &&
                (System.currentTimeMillis() - state.lastBackupTimestampMs) > STALE_BACKUP_THRESHOLD_MS
        }
        Surface(
            modifier = Modifier.fillMaxWidth(),
            shape = RoundedCornerShape(10.dp),
            color = palette.surface,
            border = BorderStroke(1.dp, palette.border)
        ) {
            Column(
                modifier = Modifier.padding(14.dp),
                verticalArrangement = Arrangement.spacedBy(10.dp)
            ) {
                Text(
                    text = stringResource(R.string.backup_auto_status),
                    style = MaterialTheme.typography.bodySmall,
                    color = palette.primaryText
                )
                Text(
                    text = if (lastBackupFormatted != null) {
                        stringResource(R.string.backup_last_manual_date, lastBackupFormatted)
                    } else {
                        stringResource(R.string.backup_last_manual_never)
                    },
                    style = MaterialTheme.typography.bodySmall,
                    color = palette.mutedText
                )
                if (isBackupStale) {
                    Text(
                        text = stringResource(R.string.backup_stale_notice),
                        style = MaterialTheme.typography.bodySmall,
                        color = palette.accent
                    )
                }
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.spacedBy(10.dp)
                ) {
                    Button(
                        enabled = !isBackupWorking,
                        onClick = { showExportPassphraseDialog = true },
                        colors = ButtonDefaults.buttonColors(containerColor = palette.accent),
                        modifier = Modifier.weight(1f),
                        contentPadding = PaddingValues(horizontal = 8.dp, vertical = 10.dp)
                    ) {
                        Text(
                            text = stringResource(R.string.backup_export_button),
                            style = MaterialTheme.typography.labelSmall,
                            color = palette.background,
                            maxLines = 1
                        )
                    }
                    OutlinedButton(
                        enabled = !isBackupWorking,
                        onClick = onRequestRestoreBackup,
                        modifier = Modifier.weight(1f),
                        contentPadding = PaddingValues(horizontal = 8.dp, vertical = 10.dp)
                    ) {
                        Text(
                            text = stringResource(R.string.backup_restore_button),
                            style = MaterialTheme.typography.labelSmall,
                            color = palette.primaryText,
                            maxLines = 1
                        )
                    }
                }
                OutlinedButton(
                    enabled = !isBackupWorking,
                    onClick = onRequestExportCsv,
                    modifier = Modifier.fillMaxWidth(),
                    contentPadding = PaddingValues(horizontal = 8.dp, vertical = 10.dp)
                ) {
                    Text(
                        text = stringResource(R.string.backup_export_csv_button),
                        style = MaterialTheme.typography.labelSmall,
                        color = palette.primaryText,
                        maxLines = 1
                    )
                }

                HorizontalDivider(color = palette.border)
                SettingsSwitchRow(
                    title = stringResource(R.string.backup_scheduled_title),
                    subtitle = stringResource(
                        if (state.autoBackupEnabled && state.autoBackupTreeUri.isNotBlank()) {
                            R.string.backup_scheduled_active
                        } else {
                            R.string.backup_scheduled_inactive
                        }
                    ),
                    checked = state.autoBackupEnabled,
                    onCheckedChange = onToggleAutoBackup
                )
                TextButton(
                    onClick = onChooseAutoBackupFolder,
                    contentPadding = PaddingValues(horizontal = 0.dp, vertical = 2.dp)
                ) {
                    Text(
                        text = stringResource(
                            if (state.autoBackupTreeUri.isNotBlank()) {
                                R.string.backup_change_folder
                            } else {
                                R.string.backup_choose_folder
                            }
                        ),
                        style = MaterialTheme.typography.labelSmall,
                        color = palette.accent
                    )
                }

                when (backupState) {
                    is BackupUiState.InProgress -> {
                        Text(
                            text = stringResource(
                                if (backupState.isExport) {
                                    R.string.backup_working_export
                                } else {
                                    R.string.backup_working_restore
                                }
                            ),
                            style = MaterialTheme.typography.bodySmall,
                            color = palette.accent
                        )
                    }
                    is BackupUiState.Success -> {
                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            horizontalArrangement = Arrangement.SpaceBetween,
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            Text(
                                text = when (backupState.type) {
                                    BackupSuccessType.EXPORT -> stringResource(
                                        R.string.backup_success_export,
                                        backupState.dayCount
                                    )
                                    BackupSuccessType.RESTORE -> stringResource(
                                        R.string.backup_success_restore,
                                        backupState.dayCount,
                                        backupState.updatedDays
                                    )
                                    BackupSuccessType.CSV_EXPORT -> stringResource(
                                        R.string.backup_success_csv_export,
                                        backupState.dayCount
                                    )
                                },
                                style = MaterialTheme.typography.bodySmall,
                                color = palette.accent,
                                modifier = Modifier.weight(1f)
                            )
                            TextButton(onClick = onDismissBackupState) {
                                Text(stringResource(R.string.action_dismiss), color = palette.mutedText)
                            }
                        }
                    }
                    is BackupUiState.Error -> {
                        val errorText = when (backupState.reason) {
                            BackupErrorReason.READ_FAILED -> stringResource(R.string.backup_error_read_failed)
                            BackupErrorReason.WRITE_FAILED -> stringResource(R.string.backup_error_write_failed)
                            BackupErrorReason.FILE_TOO_LARGE -> stringResource(R.string.backup_error_too_large)
                            BackupErrorReason.INVALID_FORMAT -> stringResource(R.string.backup_error_invalid_format)
                            BackupErrorReason.UNSUPPORTED_VERSION -> stringResource(R.string.backup_error_unsupported_version)
                            BackupErrorReason.UNKNOWN -> stringResource(R.string.backup_error_unknown)
                        }
                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            horizontalArrangement = Arrangement.SpaceBetween,
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            Text(
                                text = errorText,
                                style = MaterialTheme.typography.bodySmall,
                                color = palette.accent,
                                modifier = Modifier.weight(1f)
                            )
                            TextButton(onClick = onDismissBackupState) {
                                Text(stringResource(R.string.action_dismiss), color = palette.mutedText)
                            }
                        }
                    }
                    else -> Unit
                }
            }
        }

        // Background Reliability
        Spacer(modifier = Modifier.height(28.dp))
        Text(
            text = stringResource(R.string.profile_background_reliability),
            style = MaterialTheme.typography.labelSmall,
            color = palette.primaryText
        )
        Spacer(modifier = Modifier.height(8.dp))
        Surface(
            modifier = Modifier.fillMaxWidth(),
            shape = RoundedCornerShape(10.dp),
            color = palette.surface,
            border = BorderStroke(1.dp, palette.border)
        ) {
            Column(
                modifier = Modifier.padding(14.dp),
                verticalArrangement = Arrangement.spacedBy(10.dp)
            ) {
                Text(
                    text = stringResource(
                        if (isBatteryUnrestricted) {
                            R.string.battery_unrestricted_status
                        } else {
                            R.string.battery_restricted_status
                        }
                    ),
                    style = MaterialTheme.typography.bodySmall,
                    color = if (isBatteryUnrestricted) palette.mutedText else palette.accent
                )
                if (!isBatteryUnrestricted) {
                    OutlinedButton(
                        onClick = onOpenBatterySettings,
                        contentPadding = PaddingValues(horizontal = 12.dp, vertical = 8.dp)
                    ) {
                        Text(
                            text = stringResource(R.string.battery_fix_in_settings),
                            style = MaterialTheme.typography.labelSmall,
                            color = palette.primaryText
                        )
                    }
                }
            }
        }

        // Appearance & Palette
        Spacer(modifier = Modifier.height(28.dp))
        Text(
            text = stringResource(R.string.profile_theme_section),
            style = MaterialTheme.typography.labelSmall,
            color = palette.primaryText
        )
        Spacer(modifier = Modifier.height(8.dp))
        FlowRow(
            horizontalArrangement = Arrangement.spacedBy(8.dp),
            verticalArrangement = Arrangement.spacedBy(4.dp)
        ) {
            ThemeAppearance.entries.forEach { appearance ->
                FilterChip(
                    selected = state.themeAppearance == appearance,
                    onClick = { onSelectThemeSelection(state.themePalette, appearance) },
                    label = {
                        Text(
                            text = stringResource(appearanceLabelRes(appearance)),
                            style = MaterialTheme.typography.labelSmall
                        )
                    }
                )
            }
        }
        Spacer(modifier = Modifier.height(12.dp))

        Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
            ThemePalette.entries.chunked(2).forEach { palettePair ->
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .height(IntrinsicSize.Max),
                    horizontalArrangement = Arrangement.spacedBy(10.dp)
                ) {
                    palettePair.forEach { paletteOption ->
                        val resolvedPreviewTheme = AppTheme.resolve(
                            palette = paletteOption,
                            appearance = state.themeAppearance,
                            isSystemDark = systemIsDark
                        )
                        val optionPalette = resolvedPreviewTheme.toStepColorPalette()
                        val isSelected = state.themePalette == paletteOption
                        Surface(
                            modifier = Modifier
                                .weight(1f)
                                .fillMaxHeight()
                                .clickable { onSelectThemeSelection(paletteOption, state.themeAppearance) },
                            shape = RoundedCornerShape(10.dp),
                            color = optionPalette.surface,
                            border = BorderStroke(
                                width = if (isSelected) 2.dp else 1.dp,
                                color = if (isSelected) optionPalette.accent else optionPalette.border
                            )
                        ) {
                            Column(
                                modifier = Modifier
                                    .fillMaxSize()
                                    .padding(14.dp),
                                verticalArrangement = Arrangement.SpaceBetween
                            ) {
                                Text(
                                    text = stringResource(paletteLabelRes(paletteOption)),
                                    style = MaterialTheme.typography.titleMedium,
                                    color = optionPalette.primaryText
                                )
                                Spacer(modifier = Modifier.height(6.dp))
                                Text(
                                    text = stringResource(
                                        if (resolvedPreviewTheme.isDark) {
                                            R.string.profile_theme_dark
                                        } else {
                                            R.string.profile_theme_light
                                        }
                                    ),
                                    style = MaterialTheme.typography.labelSmall,
                                    color = optionPalette.accent
                                )
                            }
                        }
                    }
                    if (palettePair.size == 1) {
                        Spacer(modifier = Modifier.weight(1f))
                    }
                }
            }
        }
    }

    if (showCustomGoalDialog) {
        CustomGoalDialog(
            currentGoal = state.dailyGoal,
            onDismiss = { showCustomGoalDialog = false },
            onSaveGoal = { newGoal ->
                onSelectGoal(newGoal)
                showCustomGoalDialog = false
            }
        )
    }

    if (showCalibrationDialog) {
        CalibrationDialog(
            initialHeightCm = state.heightCm,
            initialWeightKg = state.weightKg,
            initialIsMale = state.isMale,
            initialCustomStrideMeters = state.customStrideMeters,
            onDismiss = { showCalibrationDialog = false },
            onSave = { heightCm, weightKg, isMale, customStrideMeters ->
                onUpdatePhysicalProfile(heightCm, weightKg, isMale, customStrideMeters)
                showCalibrationDialog = false
            },
            unitSystem = state.unitSystem
        )
    }

    if (showExportPassphraseDialog) {
        ExportPassphraseDialog(
            onDismiss = { showExportPassphraseDialog = false },
            onContinue = { chosen ->
                showExportPassphraseDialog = false
                onRequestExportBackup(chosen)
            }
        )
    }

    if (backupState is BackupUiState.PassphraseRequired) {
        UnlockBackupDialog(
            state = backupState,
            onDismiss = onDismissBackupState,
            onUnlock = onUnlockEncryptedBackup
        )
    }

    if (backupState is BackupUiState.RestorePreview) {
        RestorePreviewDialog(
            state = backupState,
            locale = locale,
            onDismiss = onDismissBackupState,
            onConfirm = onConfirmRestoreBackup
        )
    }
}

@Composable
private fun SettingsSwitchRow(
    title: String,
    subtitle: String,
    checked: Boolean,
    onCheckedChange: (Boolean) -> Unit
) {
    val palette = LocalStepPalette.current
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .clickable { onCheckedChange(!checked) },
        horizontalArrangement = Arrangement.SpaceBetween,
        verticalAlignment = Alignment.CenterVertically
    ) {
        Column(
            modifier = Modifier
                .weight(1f)
                .padding(end = 12.dp)
        ) {
            Text(
                text = title,
                style = MaterialTheme.typography.titleMedium,
                color = palette.primaryText
            )
            Text(
                text = subtitle,
                style = MaterialTheme.typography.bodySmall,
                color = palette.mutedText
            )
        }
        Switch(
            checked = checked,
            onCheckedChange = onCheckedChange
        )
    }
}

private fun appearanceLabelRes(appearance: ThemeAppearance): Int = when (appearance) {
    ThemeAppearance.SYSTEM -> R.string.profile_appearance_system
    ThemeAppearance.DARK -> R.string.profile_appearance_dark
    ThemeAppearance.LIGHT -> R.string.profile_appearance_light
}

private fun paletteLabelRes(palette: ThemePalette): Int = when (palette) {
    ThemePalette.NORDIC -> R.string.palette_nordic
    ThemePalette.GRUVBOX -> R.string.palette_gruvbox
    ThemePalette.CATPPUCCIN -> R.string.palette_catppuccin
    ThemePalette.TOKYONIGHT -> R.string.palette_tokyonight
}
