package com.nordic.stepcounter.ui.screens.profile

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.unit.dp
import com.nordic.stepcounter.R
import com.nordic.stepcounter.ui.theme.LocalStepPalette

private const val MIN_DAILY_GOAL = 1_000
private const val MAX_DAILY_GOAL = 100_000

@Composable
internal fun CustomGoalDialog(
    currentGoal: Int,
    onDismiss: () -> Unit,
    onSaveGoal: (Int) -> Unit
) {
    val palette = LocalStepPalette.current
    var goalText by rememberSaveable(currentGoal) {
        mutableStateOf(currentGoal.toString())
    }
    val parsedGoal = goalText.trim().toIntOrNull()
    val isGoalValid = parsedGoal != null && parsedGoal in MIN_DAILY_GOAL..MAX_DAILY_GOAL

    AlertDialog(
        onDismissRequest = onDismiss,
        containerColor = palette.surface,
        title = {
            Text(
                text = stringResource(R.string.profile_custom_goal_dialog_title),
                style = MaterialTheme.typography.titleMedium,
                color = palette.primaryText
            )
        },
        text = {
            Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                OutlinedTextField(
                    value = goalText,
                    onValueChange = { input ->
                        goalText = input.filter { it.isDigit() }.take(6)
                    },
                    singleLine = true,
                    isError = goalText.isNotEmpty() && !isGoalValid,
                    label = {
                        Text(
                            text = stringResource(R.string.profile_custom_goal_hint),
                            style = MaterialTheme.typography.bodySmall
                        )
                    },
                    keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Number),
                    modifier = Modifier.fillMaxWidth()
                )
                if (goalText.isNotEmpty() && !isGoalValid) {
                    Text(
                        text = stringResource(R.string.profile_custom_goal_error),
                        style = MaterialTheme.typography.bodySmall,
                        color = palette.accent
                    )
                }
            }
        },
        confirmButton = {
            Button(
                enabled = isGoalValid,
                onClick = {
                    if (parsedGoal != null && parsedGoal in MIN_DAILY_GOAL..MAX_DAILY_GOAL) {
                        onSaveGoal(parsedGoal)
                    }
                },
                colors = ButtonDefaults.buttonColors(containerColor = palette.accent)
            ) {
                Text(stringResource(R.string.action_save), color = palette.background)
            }
        },
        dismissButton = {
            TextButton(onClick = onDismiss) {
                Text(stringResource(R.string.action_cancel), color = palette.mutedText)
            }
        }
    )
}
