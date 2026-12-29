package com.nordic.stepcounter.domain

import kotlin.math.roundToInt

enum class UnitSystem(val storageKey: String) {
    METRIC("metric"),
    IMPERIAL("imperial");

    companion object {
        fun fromStorageValue(raw: String?): UnitSystem {
            if (raw.isNullOrBlank()) return METRIC
            return entries.firstOrNull { it.storageKey.equals(raw, ignoreCase = true) }
                ?: entries.firstOrNull { it.name.equals(raw, ignoreCase = true) }
                ?: METRIC
        }
    }
}

/**
 * Pure domain calculation engine for physical fitness metrics:
 * Stride length, distance, net walking calories, active duration, cadence, and unit conversions.
 */
object StepCalculationEngine {
    private const val MALE_STRIDE_RATIO = 0.415f
    private const val FEMALE_STRIDE_RATIO = 0.413f
    private const val NET_WALKING_KCAL_PER_KG_PER_KM = 0.60f
    private const val ESTIMATED_STEPS_PER_MINUTE = 100

    private const val MILES_PER_KM = 0.6213712f
    private const val KM_PER_MILE = 1.609344f
    private const val CM_PER_INCH = 2.54f
    private const val INCHES_PER_FOOT = 12
    private const val LBS_PER_KG = 2.2046226f
    private const val KG_PER_LB = 0.45359237f
    private const val INCHES_PER_METER = 39.37008f

    const val MIN_STRIDE_METERS = 0.30f
    const val MAX_STRIDE_METERS = 1.50f

    fun calculateDefaultStrideLengthMeters(heightCm: Float, isMale: Boolean): Float {
        if (!heightCm.isFinite() || heightCm <= 0f) return 0f
        val ratio = if (isMale) MALE_STRIDE_RATIO else FEMALE_STRIDE_RATIO
        return (heightCm * ratio) / 100f
    }

    fun calculateDistanceKm(steps: Int, strideMeters: Float): Float {
        if (steps <= 0 || !strideMeters.isFinite() || strideMeters <= 0f) return 0f
        return (steps * strideMeters) / 1000f
    }

    /**
     * Estimates net active walking expenditure in kcal from distance covered and body mass.
     */
    fun calculateCaloriesKcal(steps: Int, weightKg: Float, strideMeters: Float): Float {
        if (steps <= 0 || !weightKg.isFinite() || weightKg <= 0f) return 0f
        val distanceKm = calculateDistanceKm(steps, strideMeters)
        if (distanceKm <= 0f) return 0f
        return distanceKm * weightKg * NET_WALKING_KCAL_PER_KG_PER_KM
    }

    fun calculateActiveSeconds(steps: Int): Long {
        if (steps <= 0) return 0L
        return (steps.toLong() * 60L) / ESTIMATED_STEPS_PER_MINUTE
    }

    fun calculateActiveMinutes(steps: Int): Int {
        if (steps <= 0) return 0
        return steps / ESTIMATED_STEPS_PER_MINUTE
    }

    fun kmToMiles(km: Float): Float {
        if (!km.isFinite() || km <= 0f) return 0f
        return km * MILES_PER_KM
    }

    fun milesToKm(miles: Float): Float {
        if (!miles.isFinite() || miles <= 0f) return 0f
        return miles * KM_PER_MILE
    }

    fun cmToFeetInches(cm: Float): Pair<Int, Int> {
        if (!cm.isFinite() || cm <= 0f) return 0 to 0
        val totalInches = (cm / CM_PER_INCH).roundToInt().coerceAtLeast(0)
        val feet = totalInches / INCHES_PER_FOOT
        val inches = totalInches % INCHES_PER_FOOT
        return feet to inches
    }

    fun feetInchesToCm(feet: Int, inches: Int): Float {
        val safeFeet = feet.coerceAtLeast(0)
        val safeInches = inches.coerceAtLeast(0)
        val totalInches = safeFeet * INCHES_PER_FOOT + safeInches
        if (totalInches <= 0) return 0f
        return totalInches * CM_PER_INCH
    }

    fun kgToLbs(kg: Float): Float {
        if (!kg.isFinite() || kg <= 0f) return 0f
        return kg * LBS_PER_KG
    }

    fun lbsToKg(lbs: Float): Float {
        if (!lbs.isFinite() || lbs <= 0f) return 0f
        return lbs * KG_PER_LB
    }

    fun metersToInches(meters: Float): Float {
        if (!meters.isFinite() || meters <= 0f) return 0f
        return meters * INCHES_PER_METER
    }

    /**
     * Calibrates stride length in meters from a measured walk distance and step count,
     * clamped to realistic human stride bounds [0.30m, 1.50m].
     */
    fun calculateStrideFromWalk(distanceMeters: Float, stepCount: Int): Float {
        if (!distanceMeters.isFinite() || distanceMeters <= 0f || stepCount <= 0) return 0f
        return (distanceMeters / stepCount.toFloat()).coerceIn(MIN_STRIDE_METERS, MAX_STRIDE_METERS)
    }

    /**
     * Computes walking cadence in steps per minute (SPM) from step count and active duration.
     */
    fun calculateCadenceSpm(steps: Int, activeDurationSeconds: Long): Int {
        if (steps <= 0 || activeDurationSeconds <= 0L) return 0
        return (steps.toDouble() * 60.0 / activeDurationSeconds.toDouble())
            .roundToInt()
            .coerceAtLeast(0)
    }
}
