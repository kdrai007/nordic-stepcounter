package com.nordic.stepcounter.ui.screens.profile

import androidx.compose.animation.AnimatedVisibility
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.FilterChip
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.unit.dp
import com.nordic.stepcounter.R
import com.nordic.stepcounter.domain.StepCalculationEngine
import com.nordic.stepcounter.ui.theme.LocalStepPalette
import kotlin.math.roundToInt

internal const val MIN_STRIDE_METERS = 0.30f
internal const val MAX_STRIDE_METERS = 1.50f

internal data class MeasuredStrideResult(
    val strideMeters: Float,
    val wasClamped: Boolean
)

internal fun roundStride(value: Float): Float = (value * 100f).roundToInt() / 100f

internal fun computeMeasuredStride(
    distanceMetersText: String,
    stepsText: String
): MeasuredStrideResult? {
    val normalizedDistance = distanceMetersText.trim().replace(',', '.')
    val distance = normalizedDistance.toFloatOrNull() ?: return null
    val steps = stepsText.trim().toIntOrNull() ?: return null
    if (!distance.isFinite() || distance <= 0f || steps <= 0) return null
    val raw = distance / steps.toFloat()
    val clamped = roundStride(raw).coerceIn(MIN_STRIDE_METERS, MAX_STRIDE_METERS)
    val wasClamped = raw < MIN_STRIDE_METERS || raw > MAX_STRIDE_METERS
    return MeasuredStrideResult(strideMeters = clamped, wasClamped = wasClamped)
}

internal fun computeMeasuredStrideMeters(
    distanceMetersText: String,
    stepsText: String
): Float? = computeMeasuredStride(distanceMetersText, stepsText)?.strideMeters

@Composable
internal fun CalibrationDialog(
    initialHeightCm: Float,
    initialWeightKg: Float,
    initialIsMale: Boolean,
    initialCustomStrideMeters: Float,
    onDismiss: () -> Unit,
    onSave: (heightCm: Float, weightKg: Float, isMale: Boolean, customStrideMeters: Float) -> Unit
) {
    val palette = LocalStepPalette.current
    var editHeight by rememberSaveable { mutableFloatStateOf(initialHeightCm) }
    var editWeight by rememberSaveable { mutableFloatStateOf(initialWeightKg) }
    var editIsMale by rememberSaveable { mutableStateOf(initialIsMale) }
    var editCustomStride by rememberSaveable { mutableFloatStateOf(initialCustomStrideMeters) }

    var showMeasureHelper by rememberSaveable { mutableStateOf(false) }
    var measureDistanceText by rememberSaveable { mutableStateOf("") }
    var measureStepsText by rememberSaveable { mutableStateOf("") }

    val measuredResult = computeMeasuredStride(measureDistanceText, measureStepsText)
    val hasMeasureInput = measureDistanceText.isNotBlank() && measureStepsText.isNotBlank()

    AlertDialog(
        onDismissRequest = onDismiss,
        containerColor = palette.surface,
        title = {
            Text(
                text = stringResource(R.string.dialog_calibrate_title),
                style = MaterialTheme.typography.titleMedium,
                color = palette.primaryText
            )
        },
        text = {
            Column(
                modifier = Modifier
                    .fillMaxWidth()
                    .verticalScroll(rememberScrollState()),
                verticalArrangement = Arrangement.spacedBy(16.dp)
            ) {
                // Sex selection
                Column {
                    Text(
                        stringResource(R.string.dialog_sex_label),
                        style = MaterialTheme.typography.labelSmall,
                        color = palette.mutedText
                    )
                    Spacer(modifier = Modifier.height(4.dp))
                    Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                        FilterChip(
                            selected = editIsMale,
                            onClick = { editIsMale = true },
                            label = { Text(stringResource(R.string.sex_male), style = MaterialTheme.typography.labelSmall) }
                        )
                        FilterChip(
                            selected = !editIsMale,
                            onClick = { editIsMale = false },
                            label = { Text(stringResource(R.string.sex_female), style = MaterialTheme.typography.labelSmall) }
                        )
                    }
                }

                // Height adjustment
                Column {
                    Text(
                        stringResource(R.string.dialog_height_label, editHeight.toInt()),
                        style = MaterialTheme.typography.labelSmall,
                        color = palette.mutedText
                    )
                    Spacer(modifier = Modifier.height(4.dp))
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(6.dp)
                    ) {
                        OutlinedButton(
                            onClick = { editHeight = (editHeight - 5f).coerceAtLeast(100f) },
                            modifier = Modifier.weight(1f),
                            contentPadding = PaddingValues(horizontal = 4.dp, vertical = 6.dp)
                        ) {
                            Text("-5", color = palette.primaryText, maxLines = 1)
                        }
                        OutlinedButton(
                            onClick = { editHeight = (editHeight - 1f).coerceAtLeast(100f) },
                            modifier = Modifier.weight(1f),
                            contentPadding = PaddingValues(horizontal = 4.dp, vertical = 6.dp)
                        ) {
                            Text("-1", color = palette.primaryText, maxLines = 1)
                        }
                        OutlinedButton(
                            onClick = { editHeight = (editHeight + 1f).coerceAtMost(250f) },
                            modifier = Modifier.weight(1f),
                            contentPadding = PaddingValues(horizontal = 4.dp, vertical = 6.dp)
                        ) {
                            Text("+1", color = palette.primaryText, maxLines = 1)
                        }
                        OutlinedButton(
                            onClick = { editHeight = (editHeight + 5f).coerceAtMost(250f) },
                            modifier = Modifier.weight(1f),
                            contentPadding = PaddingValues(horizontal = 4.dp, vertical = 6.dp)
                        ) {
                            Text("+5", color = palette.primaryText, maxLines = 1)
                        }
                    }
                }

                // Weight adjustment
                Column {
                    Text(
                        stringResource(R.string.dialog_weight_label, editWeight.toInt()),
                        style = MaterialTheme.typography.labelSmall,
                        color = palette.mutedText
                    )
                    Spacer(modifier = Modifier.height(4.dp))
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(6.dp)
                    ) {
                        OutlinedButton(
                            onClick = { editWeight = (editWeight - 5f).coerceAtLeast(30f) },
                            modifier = Modifier.weight(1f),
                            contentPadding = PaddingValues(horizontal = 4.dp, vertical = 6.dp)
                        ) {
                            Text("-5", color = palette.primaryText, maxLines = 1)
                        }
                        OutlinedButton(
                            onClick = { editWeight = (editWeight - 1f).coerceAtLeast(30f) },
                            modifier = Modifier.weight(1f),
                            contentPadding = PaddingValues(horizontal = 4.dp, vertical = 6.dp)
                        ) {
                            Text("-1", color = palette.primaryText, maxLines = 1)
                        }
                        OutlinedButton(
                            onClick = { editWeight = (editWeight + 1f).coerceAtMost(250f) },
                            modifier = Modifier.weight(1f),
                            contentPadding = PaddingValues(horizontal = 4.dp, vertical = 6.dp)
                        ) {
                            Text("+1", color = palette.primaryText, maxLines = 1)
                        }
                        OutlinedButton(
                            onClick = { editWeight = (editWeight + 5f).coerceAtMost(250f) },
                            modifier = Modifier.weight(1f),
                            contentPadding = PaddingValues(horizontal = 4.dp, vertical = 6.dp)
                        ) {
                            Text("+5", color = palette.primaryText, maxLines = 1)
                        }
                    }
                }

                // Custom Stride adjustment (rounded cleanly to 2 decimal places)
                Column {
                    val computedStride = StepCalculationEngine.calculateDefaultStrideLengthMeters(editHeight, editIsMale)
                    Text(
                        text = if (editCustomStride > 0f) {
                            stringResource(R.string.dialog_custom_stride_label, editCustomStride)
                        } else {
                            stringResource(R.string.dialog_estimated_stride_label, computedStride)
                        },
                        style = MaterialTheme.typography.labelSmall,
                        color = palette.mutedText
                    )
                    Spacer(modifier = Modifier.height(4.dp))
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(6.dp)
                    ) {
                        FilterChip(
                            selected = editCustomStride == 0f,
                            onClick = { editCustomStride = 0f },
                            label = {
                                Text(
                                    stringResource(R.string.stride_auto),
                                    style = MaterialTheme.typography.labelSmall,
                                    maxLines = 1
                                )
                            },
                            modifier = Modifier.weight(1f)
                        )
                        OutlinedButton(
                            onClick = {
                                val base = roundStride(if (editCustomStride > 0f) editCustomStride else computedStride)
                                editCustomStride = roundStride(base - 0.02f).coerceIn(MIN_STRIDE_METERS, MAX_STRIDE_METERS)
                            },
                            modifier = Modifier.weight(1f),
                            contentPadding = PaddingValues(horizontal = 4.dp, vertical = 6.dp)
                        ) {
                            Text("-0.02", color = palette.primaryText, maxLines = 1)
                        }
                        OutlinedButton(
                            onClick = {
                                val base = roundStride(if (editCustomStride > 0f) editCustomStride else computedStride)
                                editCustomStride = roundStride(base + 0.02f).coerceIn(MIN_STRIDE_METERS, MAX_STRIDE_METERS)
                            },
                            modifier = Modifier.weight(1f),
                            contentPadding = PaddingValues(horizontal = 4.dp, vertical = 6.dp)
                        ) {
                            Text("+0.02", color = palette.primaryText, maxLines = 1)
                        }
                    }

                    Spacer(modifier = Modifier.height(8.dp))
                    FilterChip(
                        selected = showMeasureHelper,
                        onClick = { showMeasureHelper = !showMeasureHelper },
                        label = {
                            Text(
                                text = stringResource(R.string.stride_measure_toggle),
                                style = MaterialTheme.typography.labelSmall
                            )
                        }
                    )

                    AnimatedVisibility(visible = showMeasureHelper) {
                        Surface(
                            modifier = Modifier
                                .fillMaxWidth()
                                .padding(top = 6.dp),
                            shape = RoundedCornerShape(10.dp),
                            color = palette.background,
                            border = BorderStroke(1.dp, palette.border)
                        ) {
                            Column(
                                modifier = Modifier.padding(12.dp),
                                verticalArrangement = Arrangement.spacedBy(8.dp)
                            ) {
                                Text(
                                    text = stringResource(R.string.stride_measure_desc),
                                    style = MaterialTheme.typography.bodySmall,
                                    color = palette.mutedText
                                )
                                Row(
                                    modifier = Modifier.fillMaxWidth(),
                                    horizontalArrangement = Arrangement.spacedBy(8.dp)
                                ) {
                                    OutlinedTextField(
                                        value = measureDistanceText,
                                        onValueChange = { input ->
                                            measureDistanceText = input
                                                .filter { it.isDigit() || it == '.' || it == ',' }
                                                .take(7)
                                        },
                                        singleLine = true,
                                        label = {
                                            Text(
                                                text = stringResource(R.string.stride_measure_distance_label),
                                                style = MaterialTheme.typography.labelSmall
                                            )
                                        },
                                        keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Decimal),
                                        modifier = Modifier.weight(1f)
                                    )
                                    OutlinedTextField(
                                        value = measureStepsText,
                                        onValueChange = { input ->
                                            measureStepsText = input.filter { it.isDigit() }.take(5)
                                        },
                                        singleLine = true,
                                        label = {
                                            Text(
                                                text = stringResource(R.string.stride_measure_steps_label),
                                                style = MaterialTheme.typography.labelSmall
                                            )
                                        },
                                        keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Number),
                                        modifier = Modifier.weight(1f)
                                    )
                                }
                                if (measuredResult != null) {
                                    Row(
                                        modifier = Modifier.fillMaxWidth(),
                                        horizontalArrangement = Arrangement.SpaceBetween,
                                        verticalAlignment = Alignment.CenterVertically
                                    ) {
                                        Text(
                                            text = if (measuredResult.wasClamped) {
                                                stringResource(
                                                    R.string.stride_measure_clamped,
                                                    measuredResult.strideMeters
                                                )
                                            } else {
                                                stringResource(
                                                    R.string.stride_measure_result,
                                                    measuredResult.strideMeters
                                                )
                                            },
                                            style = MaterialTheme.typography.bodySmall,
                                            color = palette.accent,
                                            modifier = Modifier.weight(1f)
                                        )
                                        TextButton(
                                            onClick = {
                                                editCustomStride = measuredResult.strideMeters
                                                showMeasureHelper = false
                                            }
                                        ) {
                                            Text(
                                                text = stringResource(R.string.stride_measure_apply),
                                                style = MaterialTheme.typography.labelSmall,
                                                color = palette.accent
                                            )
                                        }
                                    }
                                } else if (hasMeasureInput) {
                                    Text(
                                        text = stringResource(R.string.stride_measure_error),
                                        style = MaterialTheme.typography.bodySmall,
                                        color = palette.accent
                                    )
                                }
                            }
                        }
                    }
                }
            }
        },
        confirmButton = {
            Button(
                onClick = {
                    val finalCustomStride = if (editCustomStride > 0f) roundStride(editCustomStride) else 0f
                    onSave(editHeight, editWeight, editIsMale, finalCustomStride)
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
