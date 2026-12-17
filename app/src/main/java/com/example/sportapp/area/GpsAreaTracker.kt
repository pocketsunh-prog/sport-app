package com.example.sportapp.area

/** Why a GPS fix was not added to the measured loop. */
enum class FixRejection {
    INVALID,
    LOW_ACCURACY,
    TOO_CLOSE,
    SPEED_OUTLIER,
    STALE
}

/**
 * Stateful filter that turns raw GPS fixes into the polygon used for area calculation.
 *
 * Filtering keeps GPS jitter and bad fixes from distorting the area:
 *  - fixes with poor reported accuracy are skipped;
 *  - fixes that barely moved from the previous point are skipped;
 *  - discontinuous jumps that imply impossible speed are skipped.
 */
class GpsAreaTracker(
    private val minPointDistanceMeters: Double = DEFAULT_MIN_POINT_DISTANCE_METERS,
    private val maxAccuracyMeters: Float = DEFAULT_MAX_ACCURACY_METERS,
    private val maxSpeedMetersPerSecond: Double = DEFAULT_MAX_SPEED_METERS_PER_SECOND,
    private val loopCloseDistanceMeters: Double = DEFAULT_LOOP_CLOSE_DISTANCE_METERS
) {

    private val accepted = mutableListOf<GeoPoint>()

    val points: List<GeoPoint> get() = accepted.toList()

    val pointCount: Int get() = accepted.size

    val loopClosed: Boolean
        get() = AreaGeometry.isLoopClosed(accepted, loopCloseDistanceMeters)

    /** Returns null when the fix was accepted, otherwise the reason it was skipped. */
    fun addFix(fix: GpsFix): FixRejection? {
        if (!fix.latitude.isFinite() || !fix.longitude.isFinite() ||
            fix.latitude !in -90.0..90.0 || fix.longitude !in -180.0..180.0
        ) {
            return FixRejection.INVALID
        }
        if (!fix.accuracyMeters.isFinite() || fix.accuracyMeters <= 0f) {
            return FixRejection.INVALID
        }
        if (fix.accuracyMeters > maxAccuracyMeters) {
            return FixRejection.LOW_ACCURACY
        }

        val last = accepted.lastOrNull()
        if (last != null) {
            val deltaMs = fix.timestampMs - last.timestampMs
            if (deltaMs <= 0L) return FixRejection.STALE
            val distance = AreaGeometry.distanceMeters(
                last.latitude,
                last.longitude,
                fix.latitude,
                fix.longitude
            )
            if (distance < minPointDistanceMeters) return FixRejection.TOO_CLOSE
            val speed = distance / (deltaMs / 1000.0)
            if (speed > maxSpeedMetersPerSecond) return FixRejection.SPEED_OUTLIER
        }

        accepted.add(
            GeoPoint(
                latitude = fix.latitude,
                longitude = fix.longitude,
                accuracyMeters = fix.accuracyMeters,
                timestampMs = fix.timestampMs
            )
        )
        return null
    }

    fun reset() {
        accepted.clear()
    }

    companion object {
        /** Minimum 3 points are needed to form an area. */
        const val MIN_POINTS_FOR_AREA = 3

        const val DEFAULT_MIN_POINT_DISTANCE_METERS = 2.0
        const val DEFAULT_MAX_ACCURACY_METERS = 20f
        const val DEFAULT_MAX_SPEED_METERS_PER_SECOND = 30.0
        const val DEFAULT_LOOP_CLOSE_DISTANCE_METERS = 10.0
    }
}
