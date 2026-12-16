package com.example.sportapp.processing

import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import kotlin.math.abs

class FinishLineCrossDetectorTest {

    private fun detector() = FinishLineCrossDetector(
        lineX = 0.5f,
        hysteresis = 0.02f,
        minConfidence = 0.4f,
        maxGapNs = 500_000_000L,
        confirmFrames = 2,
        cooldownNs = 800_000_000L
    )

    private fun sample(
        ms: Long,
        x: Float,
        confidence: Float = 0.9f,
        hasPose: Boolean = true
    ) = FinishLineCrossDetector.Sample(
        timestampNs = ms * 1_000_000L,
        x = x,
        confidence = confidence,
        hasPose = hasPose
    )

    @Test
    fun leftToRightCrossingIsInterpolatedAtTheLine() {
        val detector = detector()
        assertNull(detector.onSample(sample(0, 0.40f)))
        assertNull(detector.onSample(sample(100, 0.55f)))
        val event = detector.onSample(sample(133, 0.56f))

        assertNotNull(event)
        assertEquals(1, event!!.direction)
        // Line at 0.50 between (0.40 @ 0 ms) and (0.55 @ 100 ms) => 66.67 ms.
        assertTrue(abs(event.timestampNs - 66_666_667L) <= 1_000_000L)
    }

    @Test
    fun rightToLeftCrossingIsDetectedWithOppositeDirection() {
        val detector = detector()
        assertNull(detector.onSample(sample(0, 0.60f)))
        assertNull(detector.onSample(sample(100, 0.45f)))
        val event = detector.onSample(sample(133, 0.44f))

        assertNotNull(event)
        assertEquals(-1, event!!.direction)
        assertTrue(abs(event.timestampNs - 66_666_667L) <= 1_000_000L)
    }

    @Test
    fun jitterInsideHysteresisBandDoesNotTrigger() {
        val detector = detector()
        detector.onSample(sample(0, 0.45f))
        assertNull(detector.onSample(sample(50, 0.51f)))
        assertNull(detector.onSample(sample(100, 0.49f)))
        assertNull(detector.onSample(sample(150, 0.52f)))
        assertNull(detector.onSample(sample(200, 0.48f)))
    }

    @Test
    fun singleFrameSpikeIsRejected() {
        val detector = detector()
        detector.onSample(sample(0, 0.45f))
        assertNull(detector.onSample(sample(50, 0.60f)))
        assertNull(detector.onSample(sample(80, 0.45f)))
        assertNull(detector.onSample(sample(110, 0.46f)))
    }

    @Test
    fun longGapResetsTrackingAndRequiresFreshSides() {
        val detector = detector()
        detector.onSample(sample(0, 0.45f))
        assertNull(detector.onSample(sample(100, 0.60f)))
        // The runner left the frame for longer than maxGap: this must arm on the new side only.
        assertNull(detector.onSample(sample(700, 0.60f)))
        assertNull(detector.onSample(sample(730, 0.40f)))
        val event = detector.onSample(sample(760, 0.39f))
        assertNotNull(event)
        assertEquals(-1, event!!.direction)
    }

    @Test
    fun missingPoseFramesAreIgnoredAndResetAfterLongGap() {
        val detector = detector()
        detector.onSample(sample(0, 0.45f))
        assertNull(detector.onSample(sample(50, 0.60f)))
        assertNull(detector.onSample(sample(100, 0.60f, hasPose = false)))
        assertNull(detector.onSample(sample(700, 0.60f)))
        assertNull(detector.onSample(sample(730, 0.59f)))
    }

    @Test
    fun lowConfidenceSamplesAreIgnored() {
        val detector = detector()
        detector.onSample(sample(0, 0.45f))
        assertNull(detector.onSample(sample(50, 0.60f, confidence = 0.1f)))
        assertNull(detector.onSample(sample(80, 0.61f, confidence = 0.9f)))
        val event = detector.onSample(sample(110, 0.62f, confidence = 0.9f))
        assertNotNull(event)
    }

    @Test
    fun quickBounceDuringCooldownIsNotASecondCrossing() {
        val detector = detector()
        detector.onSample(sample(0, 0.45f))
        detector.onSample(sample(100, 0.55f))
        val first = detector.onSample(sample(133, 0.56f))
        assertNotNull(first)

        // The runner steps back left within the cooldown window.
        assertNull(detector.onSample(sample(250, 0.40f)))
        assertNull(detector.onSample(sample(280, 0.39f)))
        // Staying on that side is also not a crossing.
        assertNull(detector.onSample(sample(400, 0.40f)))
    }

    @Test
    fun separateCrossingAfterCooldownIsDetected() {
        val detector = detector()
        detector.onSample(sample(0, 0.45f))
        detector.onSample(sample(100, 0.55f))
        assertNotNull(detector.onSample(sample(133, 0.56f)))

        // Absorbed bounce during cooldown.
        assertNull(detector.onSample(sample(250, 0.40f)))
        // Runner waits on the start side (kept visible so tracking does not reset).
        assertNull(detector.onSample(sample(600, 0.40f)))
        assertNull(detector.onSample(sample(900, 0.41f)))
        assertNull(detector.onSample(sample(1150, 0.40f)))
        // Fresh crossing after the cooldown window.
        assertNull(detector.onSample(sample(1200, 0.60f)))
        val second = detector.onSample(sample(1233, 0.61f))
        assertNotNull(second)
        assertEquals(1, second!!.direction)
    }
}
