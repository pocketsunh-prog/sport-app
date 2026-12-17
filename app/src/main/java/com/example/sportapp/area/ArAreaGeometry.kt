package com.example.sportapp.area

import java.util.Locale
import kotlin.math.abs
import kotlin.math.sqrt

/** A point in ARCore world space; coordinates are metres. */
data class Vec3(val x: Double, val y: Double, val z: Double)

/** Projected screen position normalised to 0..1 on both axes. */
data class ScreenPoint(val x: Float, val y: Float)

/** Measurements of the polygon tapped in AR. All lengths are metres. */
data class PolygonMetrics(
    val areaSquareMeters: Double,
    val perimeterMeters: Double,
    val edgeLengthsMeters: List<Double>,
    val extentA: Double? = null,
    val extentB: Double? = null
)

/**
 * Pure 3D geometry for the AR camera measurement. ARCore already supplies metric world
 * coordinates, so no reference object is needed: sizes come out directly in metres and are
 * converted to mm/cm for display.
 */
object ArAreaGeometry {

    fun distance(a: Vec3, b: Vec3): Double {
        val dx = a.x - b.x
        val dy = a.y - b.y
        val dz = a.z - b.z
        return sqrt(dx * dx + dy * dy + dz * dz)
    }

    /**
     * Edge lengths around the polygon. With three or more points the closing edge back to the
     * first point is included; with two points only the single segment is returned.
     */
    fun polygonEdgeLengths(points: List<Vec3>): List<Double> {
        if (points.size < 2) return emptyList()
        val edges = ArrayList<Double>(points.size)
        for (index in 1 until points.size) {
            edges.add(distance(points[index - 1], points[index]))
        }
        if (points.size >= 3) {
            edges.add(distance(points.last(), points.first()))
        }
        return edges
    }

    fun perimeterMeters(points: List<Vec3>): Double = polygonEdgeLengths(points).sum()

    /**
     * Area of the polygon in 3D via the Newell vector. Works for horizontal, vertical and
     * tilted surfaces because it projects onto the plane's own normal.
     */
    fun areaSquareMeters(points: List<Vec3>): Double {
        if (points.size < 3) return 0.0
        val normal = newellVector(points)
        return sqrt(
            normal.x * normal.x + normal.y * normal.y + normal.z * normal.z
        ) / 2.0
    }

    /**
     * Extents of the polygon along two orthogonal axes lying in its best-fit plane. For a
     * rectangle on a horizontal or vertical plane these are its two side lengths.
     */
    fun boundingExtentsMeters(points: List<Vec3>): Pair<Double, Double>? {
        if (points.size < 3) return null
        val rawNormal = newellVector(points)
        val length = sqrt(
            rawNormal.x * rawNormal.x + rawNormal.y * rawNormal.y + rawNormal.z * rawNormal.z
        )
        if (length < 1e-9) return null
        val n = Vec3(rawNormal.x / length, rawNormal.y / length, rawNormal.z / length)

        val axes = listOf(Vec3(1.0, 0.0, 0.0), Vec3(0.0, 1.0, 0.0), Vec3(0.0, 0.0, 1.0))
        val reference = axes.minByOrNull { abs(it.x * n.x + it.y * n.y + it.z * n.z) } ?: axes[0]
        val dot = reference.x * n.x + reference.y * n.y + reference.z * n.z
        var u = Vec3(reference.x - n.x * dot, reference.y - n.y * dot, reference.z - n.z * dot)
        val uLength = sqrt(u.x * u.x + u.y * u.y + u.z * u.z)
        if (uLength < 1e-9) return null
        u = Vec3(u.x / uLength, u.y / uLength, u.z / uLength)
        val v = Vec3(
            n.y * u.z - n.z * u.y,
            n.z * u.x - n.x * u.z,
            n.x * u.y - n.y * u.x
        )

        var minU = Double.POSITIVE_INFINITY
        var maxU = Double.NEGATIVE_INFINITY
        var minV = Double.POSITIVE_INFINITY
        var maxV = Double.NEGATIVE_INFINITY
        for (point in points) {
            val pu = point.x * u.x + point.y * u.y + point.z * u.z
            val pv = point.x * v.x + point.y * v.y + point.z * v.z
            if (pu < minU) minU = pu
            if (pu > maxU) maxU = pu
            if (pv < minV) minV = pv
            if (pv > maxV) maxV = pv
        }
        return (maxU - minU) to (maxV - minV)
    }

    /**
     * Projects a world point through a column-major 4x4 view-projection matrix. Returns null
     * when the point is behind the camera.
     */
    fun projectToScreen(point: Vec3, viewProjection: FloatArray): ScreenPoint? {
        if (viewProjection.size < 16) return null
        val x = viewProjection[0] * point.x + viewProjection[4] * point.y +
            viewProjection[8] * point.z + viewProjection[12]
        val y = viewProjection[1] * point.x + viewProjection[5] * point.y +
            viewProjection[9] * point.z + viewProjection[13]
        val w = viewProjection[3] * point.x + viewProjection[7] * point.y +
            viewProjection[11] * point.z + viewProjection[15]
        if (w <= 1e-6) return null
        val ndcX = x / w
        val ndcY = y / w
        return ScreenPoint(
            x = ((ndcX + 1.0) / 2.0).toFloat(),
            y = ((1.0 - ndcY) / 2.0).toFloat()
        )
    }

    private fun newellVector(points: List<Vec3>): Vec3 {
        var nx = 0.0
        var ny = 0.0
        var nz = 0.0
        for (index in points.indices) {
            val a = points[index]
            val b = points[(index + 1) % points.size]
            nx += a.y * b.z - a.z * b.y
            ny += a.z * b.x - a.x * b.z
            nz += a.x * b.y - a.y * b.x
        }
        return Vec3(nx, ny, nz)
    }
}

/** Formats AR metric measurements using mm / cm / m — never pixels. */
object ArAreaFormatter {

    /** Lengths below 1 cm are shown in mm, up to 10 m in cm, larger in m. */
    fun formatLength(meters: Double): String {
        val value = meters.coerceAtLeast(0.0)
        return when {
            value < 0.01 -> String.format(Locale.US, "%.1f mm", value * 1_000.0)
            value < 10.0 -> String.format(Locale.US, "%.1f cm", value * 100.0)
            else -> String.format(Locale.US, "%.2f m", value)
        }
    }

    /** Areas below 1 cm² are shown in mm², up to 1 m² in cm², larger in m². */
    fun formatArea(squareMeters: Double): String {
        val value = squareMeters.coerceAtLeast(0.0)
        return when {
            value < 0.0001 -> String.format(Locale.US, "%.1f mm²", value * 1_000_000.0)
            value < 1.0 -> String.format(Locale.US, "%,.1f cm²", value * 10_000.0)
            else -> String.format(Locale.US, "%.2f m²", value)
        }
    }

    fun formatAreaInSquareCentimeters(squareMeters: Double): String =
        String.format(Locale.US, "%,.1f cm²", squareMeters.coerceAtLeast(0.0) * 10_000.0)

    fun formatExtents(extentA: Double, extentB: Double): String =
        "${formatLength(extentA)} × ${formatLength(extentB)}"
}
