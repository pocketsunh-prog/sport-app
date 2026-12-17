package com.example.sportapp.area

import java.util.Locale
import kotlin.math.abs
import kotlin.math.asin
import kotlin.math.cos
import kotlin.math.min
import kotlin.math.pow
import kotlin.math.sin
import kotlin.math.sqrt

/** One accepted GPS point of a measured loop. */
data class GeoPoint(
    val latitude: Double,
    val longitude: Double,
    val accuracyMeters: Float,
    val timestampMs: Long
)

/** A single raw GPS fix before filtering. */
data class GpsFix(
    val latitude: Double,
    val longitude: Double,
    val accuracyMeters: Float,
    val timestampMs: Long
)

/** Local east/north coordinates in metres. */
data class LocalPoint(val xMeters: Double, val yMeters: Double)

/**
 * Pure geometry for GPS loop area measurement.
 *
 * Points are projected onto a local east/north metre grid around their mean position before
 * applying the shoelace formula. For the field-sized loops this feature targets, the projection
 * error is negligible while keeping the calculation dependency-free and testable.
 */
object AreaGeometry {

    private const val EARTH_RADIUS_METERS = 6_371_008.8

    /** Great-circle distance between two coordinates in metres. */
    fun distanceMeters(lat1: Double, lon1: Double, lat2: Double, lon2: Double): Double {
        val phi1 = Math.toRadians(lat1)
        val phi2 = Math.toRadians(lat2)
        val dPhi = Math.toRadians(lat2 - lat1)
        val dLambda = Math.toRadians(lon2 - lon1)
        val a = sin(dPhi / 2).pow(2) +
            cos(phi1) * cos(phi2) * sin(dLambda / 2).pow(2)
        return 2 * EARTH_RADIUS_METERS * asin(sqrt(min(1.0, a)))
    }

    /** Projects points to east/north metres relative to their mean position. */
    fun projectToLocalMeters(points: List<GeoPoint>): List<LocalPoint> {
        if (points.isEmpty()) return emptyList()
        val originLatitude = points.sumOf { it.latitude } / points.size
        val originLongitude = points.sumOf { it.longitude } / points.size
        val cosLatitude = cos(Math.toRadians(originLatitude))
        return points.map { point ->
            LocalPoint(
                xMeters = Math.toRadians(point.longitude - originLongitude) *
                    EARTH_RADIUS_METERS * cosLatitude,
                yMeters = Math.toRadians(point.latitude - originLatitude) * EARTH_RADIUS_METERS
            )
        }
    }

    /** Enclosed area in square metres; fewer than three points enclose no area. */
    fun areaSquareMeters(points: List<GeoPoint>): Double {
        if (points.size < 3) return 0.0
        val local = projectToLocalMeters(points)
        var doubleArea = 0.0
        for (index in local.indices) {
            val a = local[index]
            val b = local[(index + 1) % local.size]
            doubleArea += a.xMeters * b.yMeters - b.xMeters * a.yMeters
        }
        return abs(doubleArea) / 2.0
    }

    /** Distance walked along the recorded path (does not include the closing segment). */
    fun pathLengthMeters(points: List<GeoPoint>): Double {
        if (points.size < 2) return 0.0
        var total = 0.0
        for (index in 1 until points.size) {
            val previous = points[index - 1]
            val current = points[index]
            total += distanceMeters(
                previous.latitude,
                previous.longitude,
                current.latitude,
                current.longitude
            )
        }
        return total
    }

    /** Perimeter of the closed polygon, including the segment from the last point to the first. */
    fun perimeterMeters(points: List<GeoPoint>): Double {
        if (points.size < 2) return 0.0
        val first = points.first()
        val last = points.last()
        return pathLengthMeters(points) + distanceMeters(
            last.latitude,
            last.longitude,
            first.latitude,
            first.longitude
        )
    }

    /** True when the walk ended close enough to its starting point to count as a closed loop. */
    fun isLoopClosed(points: List<GeoPoint>, toleranceMeters: Double): Boolean {
        if (points.size < 3) return false
        val first = points.first()
        val last = points.last()
        return distanceMeters(
            last.latitude,
            last.longitude,
            first.latitude,
            first.longitude
        ) <= toleranceMeters
    }
}

/** User-facing number formatting for area results. */
object AreaFormatter {

    fun formatArea(squareMeters: Double): String {
        val area = squareMeters.coerceAtLeast(0.0)
        if (area >= 10_000.0) {
            return String.format(Locale.US, "%.2f ha", area / 10_000.0)
        }
        val decimals = when {
            area >= 100.0 -> 0
            area >= 10.0 -> 1
            else -> 2
        }
        return String.format(Locale.US, "%,.${decimals}f m²", area)
    }

    fun formatSquareMeters(squareMeters: Double): String =
        String.format(Locale.US, "%,.1f m²", squareMeters.coerceAtLeast(0.0))

    fun formatDistance(meters: Double): String =
        String.format(Locale.US, "%,.1f m", meters.coerceAtLeast(0.0))

    fun formatAccuracy(accuracyMeters: Float?): String =
        if (accuracyMeters == null || !accuracyMeters.isFinite()) "—"
        else String.format(Locale.US, "±%.0f m", accuracyMeters.coerceAtLeast(0f))
}
