package com.nordic.stepcounter.ui.screens.profile

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class CalibrationStrideMathTest {

    @Test
    fun computeMeasuredStride_computesTypicalWalkAndRoundsToTwoDecimals() {
        val result = computeMeasuredStride("20", "26")!!
        assertEquals(0.77f, result.strideMeters, 0.001f)
        assertFalse(result.wasClamped)
    }

    @Test
    fun computeMeasuredStride_supportsCommaDecimalSeparator() {
        val result = computeMeasuredStride("20,5", "25")!!
        assertEquals(0.82f, result.strideMeters, 0.001f)
        assertFalse(result.wasClamped)
    }

    @Test
    fun computeMeasuredStride_clampsBelowMinimumAndAboveMaximum() {
        val tooShort = computeMeasuredStride("10", "100")!!
        assertEquals(MIN_STRIDE_METERS, tooShort.strideMeters, 0.001f)
        assertTrue(tooShort.wasClamped)

        val tooLong = computeMeasuredStride("50", "10")!!
        assertEquals(MAX_STRIDE_METERS, tooLong.strideMeters, 0.001f)
        assertTrue(tooLong.wasClamped)
    }

    @Test
    fun computeMeasuredStrideMeters_returnsNullForInvalidInputs() {
        assertNull(computeMeasuredStrideMeters("", "26"))
        assertNull(computeMeasuredStrideMeters("20", ""))
        assertNull(computeMeasuredStrideMeters("0", "26"))
        assertNull(computeMeasuredStrideMeters("-10", "26"))
        assertNull(computeMeasuredStrideMeters("20", "0"))
        assertNull(computeMeasuredStrideMeters("abc", "26"))
        assertNull(computeMeasuredStrideMeters("20", "xyz"))
    }
}
