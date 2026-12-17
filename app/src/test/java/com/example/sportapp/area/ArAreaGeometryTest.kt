package com.example.sportapp.area

import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import kotlin.math.sqrt

class ArAreaGeometryTest {

    @Test
    fun horizontalRectangleAreaPerimeterAndExtents() {
        val rectangle = listOf(
            Vec3(0.0, 0.0, 0.0),
            Vec3(2.0, 0.0, 0.0),
            Vec3(2.0, 0.0, 1.0),
            Vec3(0.0, 0.0, 1.0)
        )
        assertEquals(2.0, ArAreaGeometry.areaSquareMeters(rectangle), 1e-6)
        assertEquals(6.0, ArAreaGeometry.perimeterMeters(rectangle), 1e-6)
        assertEquals(listOf(2.0, 1.0, 2.0, 1.0), ArAreaGeometry.polygonEdgeLengths(rectangle))
        val extents = ArAreaGeometry.boundingExtentsMeters(rectangle)
        assertNotNull(extents)
        assertEquals(2.0, extents!!.first, 1e-6)
        assertEquals(1.0, extents.second, 1e-6)
    }

    @Test
    fun verticalRectangleUsesItsOwnPlane() {
        val rectangle = listOf(
            Vec3(0.0, 0.0, 0.0),
            Vec3(0.0, 2.0, 0.0),
            Vec3(0.0, 2.0, 1.0),
            Vec3(0.0, 0.0, 1.0)
        )
        assertEquals(2.0, ArAreaGeometry.areaSquareMeters(rectangle), 1e-6)
        assertEquals(6.0, ArAreaGeometry.perimeterMeters(rectangle), 1e-6)
        val extents = ArAreaGeometry.boundingExtentsMeters(rectangle)!!
        assertEquals(2.0, extents.first, 1e-6)
        assertEquals(1.0, extents.second, 1e-6)
    }

    @Test
    fun triangleAreaIsHalfBaseTimesHeight() {
        val triangle = listOf(
            Vec3(0.0, 0.0, 0.0),
            Vec3(2.0, 0.0, 0.0),
            Vec3(0.0, 1.0, 0.0)
        )
        assertEquals(1.0, ArAreaGeometry.areaSquareMeters(triangle), 1e-6)
        assertEquals(2.0 + 1.0 + sqrt(5.0), ArAreaGeometry.perimeterMeters(triangle), 1e-6)
    }

    @Test
    fun twoPointsHaveOneEdgeAndNoArea() {
        val points = listOf(Vec3(0.0, 0.0, 0.0), Vec3(0.0, 0.0, 0.25))
        assertEquals(0.0, ArAreaGeometry.areaSquareMeters(points), 0.0)
        assertEquals(0.25, ArAreaGeometry.perimeterMeters(points), 1e-6)
        assertEquals(1, ArAreaGeometry.polygonEdgeLengths(points).size)
        assertNull(ArAreaGeometry.boundingExtentsMeters(points))
    }

    @Test
    fun projectionMapsWorldPointToNormalisedScreen() {
        val identity = FloatArray(16)
        identity[0] = 1f
        identity[5] = 1f
        identity[10] = 1f
        identity[15] = 1f

        val center = ArAreaGeometry.projectToScreen(Vec3(0.0, 0.0, 0.0), identity)
        assertNotNull(center)
        assertEquals(0.5f, center!!.x, 1e-6f)
        assertEquals(0.5f, center.y, 1e-6f)

        val upperRight = ArAreaGeometry.projectToScreen(Vec3(0.5, 0.5, 0.0), identity)!!
        assertEquals(0.75f, upperRight.x, 1e-6f)
        assertEquals(0.25f, upperRight.y, 1e-6f)
    }

    @Test
    fun pointBehindCameraIsNotProjected() {
        val matrix = FloatArray(16)
        matrix[11] = -1f
        matrix[15] = 0f
        assertNull(ArAreaGeometry.projectToScreen(Vec3(0.0, 0.0, 1.0), matrix))
    }
}

class ArAreaFormatterTest {

    @Test
    fun lengthsUseMillimetresCentimetresAndMetres() {
        assertEquals("8.5 mm", ArAreaFormatter.formatLength(0.0085))
        assertEquals("12.5 cm", ArAreaFormatter.formatLength(0.125))
        assertEquals("200.0 cm", ArAreaFormatter.formatLength(2.0))
        assertEquals("12.50 m", ArAreaFormatter.formatLength(12.5))
    }

    @Test
    fun areasUseSquareMillimetresCentimetresAndMetres() {
        assertEquals("50.0 mm²", ArAreaFormatter.formatArea(0.00005))
        assertEquals("1,250.0 cm²", ArAreaFormatter.formatArea(0.125))
        assertEquals("2.00 m²", ArAreaFormatter.formatArea(2.0))
        assertEquals("20,000.0 cm²", ArAreaFormatter.formatAreaInSquareCentimeters(2.0))
    }

    @Test
    fun extentsAreShownAsTwoMetricSideLengths() {
        assertEquals("200.0 cm × 100.0 cm", ArAreaFormatter.formatExtents(2.0, 1.0))
        assertTrue(ArAreaFormatter.formatArea(0.125).contains("cm"))
    }
}
