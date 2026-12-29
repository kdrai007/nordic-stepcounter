package com.nordic.stepcounter.domain

import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

class StepCalculationEngineTest {

    @Test
    fun testDefaultStrideLengthForMale() {
        val heightCm = 180f
        val strideMeters = StepCalculationEngine.calculateDefaultStrideLengthMeters(heightCm, isMale = true)
        assertEquals(0.747f, strideMeters, 0.001f)
    }

    @Test
    fun testDefaultStrideLengthForFemale() {
        val heightCm = 165f
        val strideMeters = StepCalculationEngine.calculateDefaultStrideLengthMeters(heightCm, isMale = false)
        assertEquals(0.681f, strideMeters, 0.001f)
    }

    @Test
    fun testDistanceCalculationInKm() {
        val distanceKm = StepCalculationEngine.calculateDistanceKm(steps = 10000, strideMeters = 0.75f)
        assertEquals(7.5f, distanceKm, 0.01f)
    }

    @Test
    fun testCaloriesCalculationUsesDistanceAndWeight() {
        // 10,000 steps * 0.75 m = 7.5 km * 70 kg * 0.60 = 315 kcal
        val calories = StepCalculationEngine.calculateCaloriesKcal(
            steps = 10000,
            weightKg = 70f,
            strideMeters = 0.75f
        )
        assertEquals(315f, calories, 0.1f)

        // Longer stride covers more distance and burns proportionally more calories
        val longerStrideCalories = StepCalculationEngine.calculateCaloriesKcal(
            steps = 10000,
            weightKg = 70f,
            strideMeters = 0.90f
        )
        assertTrue(longerStrideCalories > calories)
        assertEquals(378f, longerStrideCalories, 0.1f)
    }

    @Test
    fun testActiveTimeEstimationMinutesAndSeconds() {
        assertEquals(60, StepCalculationEngine.calculateActiveMinutes(steps = 6000))
        assertEquals(3600L, StepCalculationEngine.calculateActiveSeconds(steps = 6000))
        // Sub-minute accuracy: 199 steps * 60 / 100 = 119s
        assertEquals(119L, StepCalculationEngine.calculateActiveSeconds(steps = 199))
    }

    @Test
    fun testEdgeCasesZeroOrNegativeInputs() {
        assertEquals(0f, StepCalculationEngine.calculateDefaultStrideLengthMeters(0f, isMale = true), 0.0001f)
        assertEquals(0f, StepCalculationEngine.calculateDefaultStrideLengthMeters(-10f, isMale = false), 0.0001f)

        assertEquals(0f, StepCalculationEngine.calculateDistanceKm(steps = 0, strideMeters = 0.75f), 0.0001f)
        assertEquals(0f, StepCalculationEngine.calculateDistanceKm(steps = -100, strideMeters = 0.75f), 0.0001f)
        assertEquals(0f, StepCalculationEngine.calculateDistanceKm(steps = 1000, strideMeters = 0f), 0.0001f)
        assertEquals(0f, StepCalculationEngine.calculateDistanceKm(steps = 1000, strideMeters = -0.5f), 0.0001f)

        assertEquals(0f, StepCalculationEngine.calculateCaloriesKcal(steps = 0, weightKg = 70f, strideMeters = 0.75f), 0.0001f)
        assertEquals(0f, StepCalculationEngine.calculateCaloriesKcal(steps = -500, weightKg = 70f, strideMeters = 0.75f), 0.0001f)
        assertEquals(0f, StepCalculationEngine.calculateCaloriesKcal(steps = 1000, weightKg = 0f, strideMeters = 0.75f), 0.0001f)
        assertEquals(0f, StepCalculationEngine.calculateCaloriesKcal(steps = 1000, weightKg = -70f, strideMeters = 0.75f), 0.0001f)
        assertEquals(0f, StepCalculationEngine.calculateCaloriesKcal(steps = 1000, weightKg = 70f, strideMeters = 0f), 0.0001f)

        assertEquals(0, StepCalculationEngine.calculateActiveMinutes(steps = 0))
        assertEquals(0, StepCalculationEngine.calculateActiveMinutes(steps = -100))
        assertEquals(0L, StepCalculationEngine.calculateActiveSeconds(steps = 0))
        assertEquals(0L, StepCalculationEngine.calculateActiveSeconds(steps = -100))

        assertEquals(0f, StepCalculationEngine.calculateDefaultStrideLengthMeters(Float.NaN, isMale = true), 0.0001f)
        assertEquals(0f, StepCalculationEngine.calculateDefaultStrideLengthMeters(Float.POSITIVE_INFINITY, isMale = true), 0.0001f)
        assertEquals(0f, StepCalculationEngine.calculateDistanceKm(steps = 1000, strideMeters = Float.NaN), 0.0001f)
        assertEquals(0f, StepCalculationEngine.calculateCaloriesKcal(steps = 1000, weightKg = Float.POSITIVE_INFINITY, strideMeters = 0.75f), 0.0001f)
        assertEquals(0f, StepCalculationEngine.calculateCaloriesKcal(steps = 1000, weightKg = 70f, strideMeters = Float.NaN), 0.0001f)
    }

    @Test
    fun testUnitSystemFromStorageValue() {
        assertEquals(UnitSystem.METRIC, UnitSystem.fromStorageValue("metric"))
        assertEquals(UnitSystem.IMPERIAL, UnitSystem.fromStorageValue("imperial"))
        assertEquals(UnitSystem.IMPERIAL, UnitSystem.fromStorageValue("IMPERIAL"))
        assertEquals(UnitSystem.METRIC, UnitSystem.fromStorageValue("unknown"))
        assertEquals(UnitSystem.METRIC, UnitSystem.fromStorageValue(null))
        assertEquals(UnitSystem.METRIC, UnitSystem.fromStorageValue(""))
    }

    @Test
    fun testUnitConversions() {
        assertEquals(6.2137f, StepCalculationEngine.kmToMiles(10f), 0.001f)
        assertEquals(16.0934f, StepCalculationEngine.milesToKm(10f), 0.001f)
        assertEquals(5.0f, StepCalculationEngine.milesToKm(StepCalculationEngine.kmToMiles(5.0f)), 0.001f)

        // 175.26 cm = 69 in = 5 ft 9 in
        assertEquals(5 to 9, StepCalculationEngine.cmToFeetInches(175.26f))
        // 182.88 cm = 72 in = 6 ft 0 in (must not round to 5 ft 12 in)
        assertEquals(6 to 0, StepCalculationEngine.cmToFeetInches(182.88f))
        assertEquals(175.26f, StepCalculationEngine.feetInchesToCm(5, 9), 0.01f)

        assertEquals(154.3236f, StepCalculationEngine.kgToLbs(70f), 0.01f)
        assertEquals(70.0f, StepCalculationEngine.lbsToKg(StepCalculationEngine.kgToLbs(70f)), 0.01f)

        assertEquals(29.5276f, StepCalculationEngine.metersToInches(0.75f), 0.01f)

        // Edge cases
        assertEquals(0f, StepCalculationEngine.kmToMiles(-1f), 0.0001f)
        assertEquals(0f, StepCalculationEngine.kmToMiles(Float.NaN), 0.0001f)
        assertEquals(0f, StepCalculationEngine.milesToKm(0f), 0.0001f)
        assertEquals(0 to 0, StepCalculationEngine.cmToFeetInches(0f))
        assertEquals(0 to 0, StepCalculationEngine.cmToFeetInches(Float.POSITIVE_INFINITY))
        assertEquals(0f, StepCalculationEngine.feetInchesToCm(-5, -2), 0.0001f)
        assertEquals(0f, StepCalculationEngine.kgToLbs(-10f), 0.0001f)
        assertEquals(0f, StepCalculationEngine.lbsToKg(Float.NaN), 0.0001f)
        assertEquals(0f, StepCalculationEngine.metersToInches(0f), 0.0001f)
    }

    @Test
    fun testCalculateStrideFromWalkAndClamping() {
        // 100 meters in 125 steps = 0.80m
        assertEquals(0.80f, StepCalculationEngine.calculateStrideFromWalk(100f, 125), 0.001f)
        // Clamped to lower bound 0.30m
        assertEquals(0.30f, StepCalculationEngine.calculateStrideFromWalk(10f, 200), 0.001f)
        // Clamped to upper bound 1.50m
        assertEquals(1.50f, StepCalculationEngine.calculateStrideFromWalk(500f, 100), 0.001f)
        // Invalid inputs return 0f
        assertEquals(0f, StepCalculationEngine.calculateStrideFromWalk(0f, 100), 0.0001f)
        assertEquals(0f, StepCalculationEngine.calculateStrideFromWalk(100f, 0), 0.0001f)
        assertEquals(0f, StepCalculationEngine.calculateStrideFromWalk(Float.NaN, 100), 0.0001f)
    }

    @Test
    fun testCalculateCadenceSpm() {
        // 1200 steps in 600s (10 min) = 120 spm
        assertEquals(120, StepCalculationEngine.calculateCadenceSpm(1200, 600L))
        // 100 steps in 55s = 109.09 -> 109 spm
        assertEquals(109, StepCalculationEngine.calculateCadenceSpm(100, 55L))
        // Edge cases
        assertEquals(0, StepCalculationEngine.calculateCadenceSpm(0, 600L))
        assertEquals(0, StepCalculationEngine.calculateCadenceSpm(100, 0L))
        assertEquals(0, StepCalculationEngine.calculateCadenceSpm(-50, 60L))
    }
}
