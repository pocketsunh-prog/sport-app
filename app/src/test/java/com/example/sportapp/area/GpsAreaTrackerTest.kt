package com.example.sportapp.area

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import kotlin.math.cos

class GpsAreaTrackerTest {

    private val baseLatitude = 22.3
    private val baseLongitude = 114.17
    private val metersPerDegreeLatitude = Math.toRadians(1.0) * 6_371_008.8

    private fun fix(
        eastMeters: Double,
        northMeters: Double,
        timestampMs: Long,
        accuracyMeters: Float = 5f
    ): GpsFix {
        val lat = baseLatitude + northMeters / metersPerDegreeLatitude
        val lon = baseLongitude + eastMeters /
            (metersPerDegreeLatitude * cos(Math.toRadians(baseLatitude)))
        return GpsFix(lat, lon, accuracyMeters, timestampMs)
    }

    @Test
    fun acceptsWalkedLoopAndDetectsClosure() {
        val tracker = GpsAreaTracker()
        val walk = listOf(
            0.0 to 0.0, 3.0 to 0.0, 6.0 to 0.0, 9.0 to 0.0, 12.0 to 0.0,
            12.0 to 3.0, 12.0 to 6.0, 12.0 to 9.0, 12.0 to 12.0,
            9.0 to 12.0, 6.0 to 12.0, 3.0 to 12.0, 0.0 to 12.0,
            0.0 to 9.0, 0.0 to 6.0, 0.0 to 3.0, 0.0 to 0.5
        )
        walk.forEachIndexed { index, (east, north) ->
            assertNull(tracker.addFix(fix(east, north, index * 1000L)))
        }

        assertEquals(walk.size, tracker.pointCount)
        assertTrue(tracker.loopClosed)
        val area = AreaGeometry.areaSquareMeters(tracker.points)
        assertEquals(144.0, area, 5.0)
    }

    @Test
    fun rejectsInvalidPoorAccuracyCloseAndImpossibleFixes() {
        val tracker = GpsAreaTracker()
        assertNull(tracker.addFix(fix(0.0, 0.0, 0L)))

        assertEquals(
            FixRejection.INVALID,
            tracker.addFix(GpsFix(Double.NaN, baseLongitude, 5f, 1000L))
        )
        assertEquals(
            FixRejection.LOW_ACCURACY,
            tracker.addFix(fix(10.0, 0.0, 1000L, accuracyMeters = 25f))
        )
        assertEquals(
            FixRejection.TOO_CLOSE,
            tracker.addFix(fix(1.0, 0.0, 1000L))
        )
        assertEquals(
            FixRejection.SPEED_OUTLIER,
            tracker.addFix(fix(50.0, 0.0, 1000L))
        )
        assertEquals(
            FixRejection.STALE,
            tracker.addFix(fix(5.0, 0.0, 0L))
        )

        assertEquals(1, tracker.pointCount)
        assertNull(tracker.addFix(fix(5.0, 0.0, 2000L)))
        assertEquals(2, tracker.pointCount)
        assertFalse(tracker.loopClosed)
    }

    @Test
    fun resetClearsAllPoints() {
        val tracker = GpsAreaTracker()
        tracker.addFix(fix(0.0, 0.0, 0L))
        tracker.addFix(fix(5.0, 0.0, 2000L))
        assertEquals(2, tracker.pointCount)

        tracker.reset()
        assertEquals(0, tracker.pointCount)
        assertFalse(tracker.loopClosed)
        assertNull(tracker.addFix(fix(0.0, 0.0, 3000L)))
        assertEquals(1, tracker.pointCount)
    }
}
