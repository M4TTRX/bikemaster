package com.velo.app.ui.components

import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

class SpeedStretchCalculatorTest {

    @Test
    fun fewerDigitsStretchWiderThanMoreDigitsForSameContainerWidth() {
        val oneDigit = computeSpeedStretchSpec(
            availableWidthDp = 360f,
            availableHeightDp = 220f,
            integerDigits = 1,
            compactMode = false
        )
        val twoDigit = computeSpeedStretchSpec(
            availableWidthDp = 360f,
            availableHeightDp = 220f,
            integerDigits = 2,
            compactMode = false
        )
        val threeDigit = computeSpeedStretchSpec(
            availableWidthDp = 360f,
            availableHeightDp = 220f,
            integerDigits = 3,
            compactMode = false
        )

        assertTrue(
            "Expected 1-digit (${oneDigit.widthAxis}) > 2-digit (${twoDigit.widthAxis})",
            oneDigit.widthAxis > twoDigit.widthAxis
        )
        assertTrue(
            "Expected 2-digit (${twoDigit.widthAxis}) > 3-digit (${threeDigit.widthAxis})",
            twoDigit.widthAxis > threeDigit.widthAxis
        )
        assertTrue(oneDigit.widthAxis <= 135f)
        assertTrue(threeDigit.widthAxis >= 25f)
    }

    @Test
    fun narrowContainerCompressesWidthAxisTowardMinimumWithoutUnderflowing() {
        val standard = computeSpeedStretchSpec(
            availableWidthDp = 360f,
            availableHeightDp = 200f,
            integerDigits = 2,
            compactMode = false
        )
        val narrow = computeSpeedStretchSpec(
            availableWidthDp = 200f,
            availableHeightDp = 200f,
            integerDigits = 2,
            compactMode = false
        )
        val extremeNarrow = computeSpeedStretchSpec(
            availableWidthDp = 60f,
            availableHeightDp = 200f,
            integerDigits = 3,
            compactMode = false
        )

        assertTrue(narrow.widthAxis < standard.widthAxis)
        assertTrue(narrow.widthAxis >= 25f)
        assertEquals(25f, extremeNarrow.widthAxis, 0.001f)
    }

    @Test
    fun tallContainerScalesFontSizeUpWithinFullBoundsAndMaximizesUppercaseHeight() {
        val shortContainer = computeSpeedStretchSpec(
            availableWidthDp = 360f,
            availableHeightDp = 120f,
            integerDigits = 2,
            compactMode = false
        )
        val mediumContainer = computeSpeedStretchSpec(
            availableWidthDp = 360f,
            availableHeightDp = 185f,
            integerDigits = 2,
            compactMode = false
        )
        val tallContainer = computeSpeedStretchSpec(
            availableWidthDp = 360f,
            availableHeightDp = 280f,
            integerDigits = 2,
            compactMode = false
        )

        assertEquals(120f, shortContainer.fontSizeSp, 0.001f)
        assertTrue(mediumContainer.fontSizeSp in 120f..188f)
        assertTrue(tallContainer.fontSizeSp > mediumContainer.fontSizeSp)
        assertEquals(188f, tallContainer.fontSizeSp, 0.001f)
        assertEquals(760f, tallContainer.uppercaseHeight, 0.001f)
        assertEquals(650, tallContainer.weight)
    }

    @Test
    fun compactModeRespectsCompactBoundsAndHandlesUnboundedConstraintsSafely() {
        val unbounded = computeSpeedStretchSpec(
            availableWidthDp = Float.POSITIVE_INFINITY,
            availableHeightDp = Float.POSITIVE_INFINITY,
            integerDigits = 2,
            compactMode = true
        )
        val compactTight = computeSpeedStretchSpec(
            availableWidthDp = 140f,
            availableHeightDp = 85f,
            integerDigits = 3,
            compactMode = true
        )
        val compactTall = computeSpeedStretchSpec(
            availableWidthDp = 240f,
            availableHeightDp = 160f,
            integerDigits = 1,
            compactMode = true
        )

        assertTrue(unbounded.fontSizeSp in 78f..98f)
        assertTrue(unbounded.widthAxis in 25f..135f)
        assertTrue(unbounded.fontSizeSp.isFinite())
        assertTrue(unbounded.widthAxis.isFinite())
        assertEquals(700, unbounded.weight)
        assertEquals(760f, unbounded.uppercaseHeight, 0.001f)

        assertEquals(78f, compactTight.fontSizeSp, 0.001f)
        assertEquals(98f, compactTall.fontSizeSp, 0.001f)
        assertTrue(compactTight.widthAxis in 25f..135f)
        assertTrue(compactTall.widthAxis > compactTight.widthAxis)
    }
}
