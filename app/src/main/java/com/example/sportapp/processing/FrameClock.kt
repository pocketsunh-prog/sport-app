package com.example.sportapp.processing

/**
 * Resolves the wall-clock time of a camera frame on the [android.os.SystemClock.elapsedRealtimeNanos]
 * timeline used by the race timer.
 *
 * Camera2 sensor timestamps are normally on the REALTIME timeline (the same clock as
 * elapsedRealtimeNanos). Some devices use an unknown timebase, in which case the sensor
 * timestamp is not comparable with the timer. The frame's receipt time is then used as a
 * safe fallback instead of mixing two unrelated clocks.
 */
object FrameClock {

    /** A frame should reach the analyzer from the sensor well within this window. */
    const val MAX_SENSOR_AGE_NS = 2_000_000_000L

    fun resolveTimestampNs(sensorTimestampNs: Long, receiptElapsedRealtimeNs: Long): Long {
        if (sensorTimestampNs <= 0L) return receiptElapsedRealtimeNs
        val age = receiptElapsedRealtimeNs - sensorTimestampNs
        return if (age in 0..MAX_SENSOR_AGE_NS) sensorTimestampNs else receiptElapsedRealtimeNs
    }
}
