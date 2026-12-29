package com.nordic.stepcounter.ui.screens.profile

import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.Checkbox
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.input.PasswordVisualTransformation
import androidx.compose.ui.text.input.VisualTransformation
import androidx.compose.ui.unit.dp
import com.nordic.stepcounter.R
import com.nordic.stepcounter.domain.backup.BackupSnapshot
import com.nordic.stepcounter.ui.BackupUiState
import com.nordic.stepcounter.ui.theme.LocalStepPalette
import java.util.Locale

@Composable
internal fun ExportPassphraseDialog(
    onDismiss: () -> Unit,
    onContinue: (passphrase: String?) -> Unit
) {
    val palette = LocalStepPalette.current
    var passphrase by remember { mutableStateOf("") }
    var confirmPassphrase by remember { mutableStateOf("") }
    var showPassword by remember { mutableStateOf(false) }
    val needsConfirm = passphrase.isNotEmpty()
    val isMismatch = needsConfirm && confirmPassphrase != passphrase
    val canProceed = !needsConfirm || confirmPassphrase == passphrase

    AlertDialog(
        onDismissRequest = onDismiss,
        containerColor = palette.surface,
        title = {
            Text(
                text = stringResource(R.string.backup_export_dialog_title),
                style = MaterialTheme.typography.titleMedium,
                color = palette.primaryText
            )
        },
        text = {
            Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
                Text(
                    text = stringResource(R.string.backup_export_dialog_desc),
                    style = MaterialTheme.typography.bodySmall,
                    color = palette.mutedText
                )
                PassphraseTextField(
                    value = passphrase,
                    onValueChange = { passphrase = it },
                    label = stringResource(R.string.backup_passphrase_label),
                    showPassword = showPassword,
                    onToggleShowPassword = { showPassword = !showPassword }
                )
                if (needsConfirm) {
                    OutlinedTextField(
                        value = confirmPassphrase,
                        onValueChange = { confirmPassphrase = it },
                        singleLine = true,
                        isError = isMismatch,
                        label = { Text(stringResource(R.string.backup_passphrase_confirm_label)) },
                        visualTransformation = if (showPassword) VisualTransformation.None else PasswordVisualTransformation(),
                        modifier = Modifier.fillMaxWidth()
                    )
                    if (isMismatch) {
                        Text(
                            text = stringResource(R.string.backup_passphrase_mismatch),
                            style = MaterialTheme.typography.bodySmall,
                            color = palette.accent
                        )
                    }
                }
            }
        },
        confirmButton = {
            Button(
                enabled = canProceed,
                onClick = { onContinue(passphrase.ifEmpty { null }) },
                colors = ButtonDefaults.buttonColors(containerColor = palette.accent)
            ) {
                Text(stringResource(R.string.backup_export_continue), color = palette.background)
            }
        },
        dismissButton = {
            TextButton(onClick = onDismiss) {
                Text(stringResource(R.string.action_cancel), color = palette.mutedText)
            }
        }
    )
}

@Composable
internal fun UnlockBackupDialog(
    state: BackupUiState.PassphraseRequired,
    onDismiss: () -> Unit,
    onUnlock: (pendingBytes: ByteArray, passphrase: String) -> Unit
) {
    val palette = LocalStepPalette.current
    var unlockPassphrase by remember(state.pendingBytes) { mutableStateOf("") }
    var showPassword by remember { mutableStateOf(false) }

    AlertDialog(
        onDismissRequest = onDismiss,
        containerColor = palette.surface,
        title = {
            Text(
                text = stringResource(R.string.backup_unlock_title),
                style = MaterialTheme.typography.titleMedium,
                color = palette.primaryText
            )
        },
        text = {
            Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
                Text(
                    text = stringResource(R.string.backup_unlock_desc),
                    style = MaterialTheme.typography.bodySmall,
                    color = palette.mutedText
                )
                PassphraseTextField(
                    value = unlockPassphrase,
                    onValueChange = { unlockPassphrase = it },
                    label = stringResource(R.string.backup_unlock_label),
                    showPassword = showPassword,
                    onToggleShowPassword = { showPassword = !showPassword },
                    isError = state.isRetry
                )
                if (state.isRetry) {
                    Text(
                        text = stringResource(R.string.backup_unlock_wrong),
                        style = MaterialTheme.typography.bodySmall,
                        color = palette.accent
                    )
                }
            }
        },
        confirmButton = {
            Button(
                enabled = unlockPassphrase.isNotEmpty(),
                onClick = { onUnlock(state.pendingBytes, unlockPassphrase) },
                colors = ButtonDefaults.buttonColors(containerColor = palette.accent)
            ) {
                Text(stringResource(R.string.backup_unlock_action), color = palette.background)
            }
        },
        dismissButton = {
            TextButton(onClick = onDismiss) {
                Text(stringResource(R.string.action_cancel), color = palette.mutedText)
            }
        }
    )
}

@Composable
internal fun RestorePreviewDialog(
    state: BackupUiState.RestorePreview,
    locale: Locale,
    onDismiss: () -> Unit,
    onConfirm: (snapshot: BackupSnapshot, restoreProfile: Boolean) -> Unit
) {
    val palette = LocalStepPalette.current
    var restoreProfile by remember(state.snapshot) { mutableStateOf(true) }
    val summary = state.summary

    AlertDialog(
        onDismissRequest = onDismiss,
        containerColor = palette.surface,
        title = {
            Text(
                text = stringResource(R.string.backup_preview_title),
                style = MaterialTheme.typography.titleMedium,
                color = palette.primaryText
            )
        },
        text = {
            Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
                if (summary.dayCount > 0) {
                    Text(
                        text = stringResource(
                            R.string.backup_preview_summary,
                            summary.dayCount,
                            String.format(locale, "%,d", summary.totalSteps)
                        ),
                        style = MaterialTheme.typography.titleMedium,
                        color = palette.primaryText
                    )
                    if (summary.earliestDate != null && summary.latestDate != null) {
                        Text(
                            text = stringResource(
                                R.string.backup_preview_range,
                                summary.earliestDate,
                                summary.latestDate
                            ),
                            style = MaterialTheme.typography.bodySmall,
                            color = palette.mutedText
                        )
                    }
                } else {
                    Text(
                        text = stringResource(R.string.backup_preview_empty),
                        style = MaterialTheme.typography.bodySmall,
                        color = palette.mutedText
                    )
                }
                Text(
                    text = stringResource(R.string.backup_preview_merge_note),
                    style = MaterialTheme.typography.bodySmall,
                    color = palette.mutedText
                )
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .clickable { restoreProfile = !restoreProfile },
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Checkbox(
                        checked = restoreProfile,
                        onCheckedChange = { restoreProfile = it }
                    )
                    Text(
                        text = stringResource(R.string.backup_preview_restore_profile),
                        style = MaterialTheme.typography.bodySmall,
                        color = palette.primaryText
                    )
                }
            }
        },
        confirmButton = {
            Button(
                onClick = { onConfirm(state.snapshot, restoreProfile) },
                colors = ButtonDefaults.buttonColors(containerColor = palette.accent)
            ) {
                Text(stringResource(R.string.backup_preview_confirm), color = palette.background)
            }
        },
        dismissButton = {
            TextButton(onClick = onDismiss) {
                Text(stringResource(R.string.action_cancel), color = palette.mutedText)
            }
        }
    )
}

@Composable
internal fun PassphraseTextField(
    value: String,
    onValueChange: (String) -> Unit,
    label: String,
    showPassword: Boolean,
    onToggleShowPassword: () -> Unit,
    isError: Boolean = false
) {
    val palette = LocalStepPalette.current
    OutlinedTextField(
        value = value,
        onValueChange = onValueChange,
        singleLine = true,
        isError = isError,
        label = { Text(label) },
        visualTransformation = if (showPassword) VisualTransformation.None else PasswordVisualTransformation(),
        trailingIcon = {
            TextButton(onClick = onToggleShowPassword) {
                Text(
                    text = stringResource(
                        if (showPassword) R.string.backup_passphrase_hide else R.string.backup_passphrase_show
                    ),
                    style = MaterialTheme.typography.labelSmall,
                    color = palette.accent
                )
            }
        },
        modifier = Modifier.fillMaxWidth()
    )
}
