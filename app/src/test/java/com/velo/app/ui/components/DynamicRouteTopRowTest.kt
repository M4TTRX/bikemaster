package com.velo.app.ui.components

import com.velo.app.model.gpx.DynamicTopRowState
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotEquals
import org.junit.Assert.assertTrue
import org.junit.Test
import java.io.File

class DynamicRouteTopRowTest {

    @Test
    fun toModeMapsAllDynamicTopRowStateSubtypes() {
        val approach = DynamicTopRowState.ApproachHill(
            distanceDoneMeters = 100.0,
            nextHillDistanceAwayMeters = 900.0,
            nextHillGainMeters = 120.0
        )
        val climb = DynamicTopRowState.InClimb(
            climbIndex = 1,
            totalClimbs = 2,
            hillDistanceDoneMeters = 200.0,
            hillLengthMeters = 2000.0,
            distanceProgressFraction = 0.1f,
            hillHeightDoneMeters = 15.0,
            hillTotalGainMeters = 150.0,
            heightProgressFraction = 0.1f,
            currentGradePercent = 6.5f
        )
        val noHills = DynamicTopRowState.NoHillsAhead(
            distanceDoneMeters = 15000.0,
            timeInHrZoneSeconds = 420L
        )

        assertEquals(DynamicTopRowMode.APPROACH_HILL, approach.toMode())
        assertEquals(DynamicTopRowMode.IN_CLIMB, climb.toMode())
        assertEquals(DynamicTopRowMode.NO_HILLS_AHEAD, noHills.toMode())
    }

    @Test
    fun oneHzTelemetryUpdatesWithinSameModePreserveIdenticalModeKey() {
        val approachTick1 = DynamicTopRowState.ApproachHill(100.0, 2300.0, 140.0)
        val approachTick2 = DynamicTopRowState.ApproachHill(109.7, 2290.3, 140.0)
        assertNotEquals(approachTick1, approachTick2)
        assertEquals(approachTick1.toMode(), approachTick2.toMode())

        val climbTick1 = DynamicTopRowState.InClimb(1, 3, 150.0, 2500.0, 0.06f, 8.4, 140.0, 0.06f, 5.6f)
        val climbTick2 = DynamicTopRowState.InClimb(1, 3, 155.2, 2500.0, 0.062f, 8.7, 140.0, 0.062f, 5.8f)
        assertNotEquals(climbTick1, climbTick2)
        assertEquals(climbTick1.toMode(), climbTick2.toMode())

        val noHillsTick1 = DynamicTopRowState.NoHillsAhead(18000.0, 42L)
        val noHillsTick2 = DynamicTopRowState.NoHillsAhead(18010.0, 43L)
        assertNotEquals(noHillsTick1, noHillsTick2)
        assertEquals(noHillsTick1.toMode(), noHillsTick2.toMode())
    }

    @Test
    fun switchingBetweenDistinctTopRowSubtypesChangesModeKey() {
        val approach = DynamicTopRowState.ApproachHill(500.0, 10.0, 140.0)
        val climb = DynamicTopRowState.InClimb(1, 3, 5.0, 2500.0, 0.002f, 0.3, 140.0, 0.002f, 5.6f)
        val noHills = DynamicTopRowState.NoHillsAhead(24500.0, 120L)

        assertNotEquals(approach.toMode(), climb.toMode())
        assertNotEquals(climb.toMode(), noHills.toMode())
        assertNotEquals(approach.toMode(), noHills.toMode())
    }

    @Test
    fun dynamicRouteTopRowDoesNotKeyAnimatedContentDirectlyOnTelemetryState() {
        val root = File(".").canonicalFile.let {
            if (it.name == "app" || it.name == "wear") it.parentFile else it
        }
        val sourceFile = File(root, "app/src/main/java/com/velo/app/ui/components/DynamicRouteTopRow.kt")
        assertTrue("Expected DynamicRouteTopRow.kt to exist", sourceFile.isFile)
        val source = sourceFile.readText()
        assertFalse(
            "AnimatedContent targetState must not bind directly to topRowState (causes 1Hz re-animation)",
            Regex("""targetState\s*=\s*topRowState\b(?!\.toMode\()""").containsMatchIn(source)
        )
        assertTrue(
            "Expected AnimatedContent targetState to key on topRowState.toMode()",
            source.contains("targetState = topRowState.toMode()")
        )
    }
}
