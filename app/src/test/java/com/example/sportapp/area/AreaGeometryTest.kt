package com.example.sportapp.area

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test
import kotlin.math.cos

class AreaGeometryTest {

    private val baseLatitude = 22.3
    private val baseLongitude = 114.17
    private val metersPerDegreeLatitude = Math.toRadians(1.0) * 6_371_008.8

    private fun point(eastMeters: Double, northMeters: Double): GeoPoint {
        val lat = baseLatitude + northMeters / metersPerDegreeLatitude
        val lon = baseLongitude + eastMeters /
            (metersPerDegreeLatitude * cos(Math.toRadians(baseLatitude)))
        return GeoPoint(lat, lon, accuracyMeters = 5f, timestampMs = 0L)
    }

    @Test
    fun squareAreaIsCalculatedFromEnclosedCoordinates() {
        val square = listOf(
            point(0.0, 0.0),
            point(100.0, 0.0),
            point(100.0, 100.0),
            point(0.0, 100.0)
        )
        assertEquals(10_000.0, AreaGeometry.areaSquareMeters(square), 50.0)
    }

    @Test
    fun triangleAreaIsHalfBaseTimesHeight() {
        val triangle = listOf(point(0.0, 0.0), point(100.0, 0.0), point(0.0, 100.0))
        assertEquals(5_000.0, AreaGeometry.areaSquareMeters(triangle), 50.0)
    }

    @Test
    fun fewerThanThreePointsEncloseNoArea() {
        assertEquals(0.0, AreaGeometry.areaSquareMeters(emptyList()), 0.0)
        assertEquals(0.0, AreaGeometry.areaSquareMeters(listOf(point(0.0, 0.0))), 0.0)
        assertEquals(
            0.0,
            AreaGeometry.areaSquareMeters(listOf(point(0.0, 0.0), point(50.0, 0.0))),
            0.0
        )
    }

    @Test
    fun perimeterIncludesTheClosingSegment() {
        val triangle = listOf(point(0.0, 0.0), point(100.0, 0.0), point(100.0, 100.0))
        assertEquals(200.0, AreaGeometry.pathLengthMeters(triangle), 0.5)
        assertEquals(100.0 + 100.0 + 141.42, AreaGeometry.perimeterMeters(triangle), 1.0)
    }

    @Test
    fun loopClosureDependsOnDistanceBackToTheStart() {
        val closed = listOf(
            point(0.0, 0.0),
            point(20.0, 0.0),
            point(20.0, 20.0),
            point(0.5, 0.5)
        )
        val open = listOf(point(0.0, 0.0), point(20.0, 0.0), point(20.0, 20.0))
        assertTrue(AreaGeometry.isLoopClosed(closed, toleranceMeters = 10.0))
        assertFalse(AreaGeometry.isLoopClosed(open, toleranceMeters = 10.0))
    }

    @Test
    fun haversineDistanceMatchesOneThousandthOfADegreeOfLatitude() {
        val distance = AreaGeometry.distanceMeters(22.3, 114.17, 22.301, 114.17)
        assertEquals(111.195, distance, 0.1)
    }
}
