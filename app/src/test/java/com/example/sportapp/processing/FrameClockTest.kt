package com.example.sportapp.processing

import org.junit.Assert.assertEquals
import org.junit.Test

class FrameClockTest {

    @Test
    fun realtimeSensorTimestampIsUsedDirectly() {
        val receipt = 10_000_000_000L
        val sensor = receipt - 80_000_000L
        assertEquals(sensor, FrameClock.resolveTimestampNs(sensor, receipt))
    }

    @Test
    fun missingSensorTimestampFallsBackToReceiptTime() {
        val receipt = 10_000_000_000L
        assertEquals(receipt, FrameClock.resolveTimestampNs(0L, receipt))
    }

    @Test
    fun futureSensorTimestampFallsBackToReceiptTime() {
        val receipt = 10_000_000_000L
        assertEquals(receipt, FrameClock.resolveTimestampNs(receipt + 500_000_000L, receipt))
    }

    @Test
    fun unknownTimebaseFallsBackToReceiptTime() {
        val receipt = 10_000_000_000L
        // A boot-time or arbitrary clock far away from elapsedRealtime must not be mixed in.
        assertEquals(receipt, FrameClock.resolveTimestampNs(3_500_000_000L, receipt))
    }
}
