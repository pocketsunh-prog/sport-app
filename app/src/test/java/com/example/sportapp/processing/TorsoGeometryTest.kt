package com.example.sportapp.processing

import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Test

class TorsoGeometryTest {

    private fun pixelLandmarks(
        confidence: Float = 0.9f,
        shoulderY: Float = 200f,
        hipY: Float = 400f
    ) = listOf(
        TorsoGeometry.Landmark(TorsoGeometry.Joint.LEFT_SHOULDER, 150f, shoulderY, confidence),
        TorsoGeometry.Landmark(TorsoGeometry.Joint.RIGHT_SHOULDER, 250f, shoulderY, confidence),
        TorsoGeometry.Landmark(TorsoGeometry.Joint.LEFT_HIP, 160f, hipY, confidence),
        TorsoGeometry.Landmark(TorsoGeometry.Joint.RIGHT_HIP, 240f, hipY, confidence)
    )

    @Test
    fun pixelLandmarksAreNormalisedByUprightFrameSize() {
        val center = TorsoGeometry.compute(pixelLandmarks(), uprightWidth = 480, uprightHeight = 640)

        assertNotNull(center)
        assertEquals(200f / 480f, center!!.x, 1e-4f)
        assertEquals(300f / 640f, center.y, 1e-4f)
        assertEquals(0.9f, center.confidence, 1e-4f)
    }

    @Test
    fun alreadyNormalisedCoordinatesAreAccepted() {
        val landmarks = listOf(
            TorsoGeometry.Landmark(TorsoGeometry.Joint.LEFT_SHOULDER, 0.3f, 0.3f, 0.8f),
            TorsoGeometry.Landmark(TorsoGeometry.Joint.RIGHT_SHOULDER, 0.7f, 0.3f, 0.8f),
            TorsoGeometry.Landmark(TorsoGeometry.Joint.LEFT_HIP, 0.35f, 0.6f, 0.8f),
            TorsoGeometry.Landmark(TorsoGeometry.Joint.RIGHT_HIP, 0.65f, 0.6f, 0.8f)
        )
        val center = TorsoGeometry.compute(landmarks, uprightWidth = 480, uprightHeight = 640)

        assertNotNull(center)
        assertEquals(0.5f, center!!.x, 1e-4f)
        assertEquals(0.45f, center.y, 1e-4f)
    }

    @Test
    fun torsoThatIsTooSmallIsRejected() {
        val landmarks = pixelLandmarks(shoulderY = 300f, hipY = 305f)
        assertNull(TorsoGeometry.compute(landmarks, uprightWidth = 480, uprightHeight = 640))
    }

    @Test
    fun lowConfidenceLandmarksAreRejected() {
        val landmarks = pixelLandmarks(confidence = 0.2f)
        assertNull(TorsoGeometry.compute(landmarks, uprightWidth = 480, uprightHeight = 640))
    }

    @Test
    fun oneCompleteBodyPartCanStillLocateTheRunner() {
        val shouldersOnly = listOf(
            TorsoGeometry.Landmark(TorsoGeometry.Joint.LEFT_SHOULDER, 150f, 200f, 0.9f),
            TorsoGeometry.Landmark(TorsoGeometry.Joint.RIGHT_SHOULDER, 250f, 200f, 0.9f)
        )
        val center = TorsoGeometry.compute(shouldersOnly, uprightWidth = 480, uprightHeight = 640)

        assertNotNull(center)
        assertEquals(200f / 480f, center!!.x, 1e-4f)
    }

    @Test
    fun onlyIncompleteGroupsAreRejected() {
        val singleSided = listOf(
            TorsoGeometry.Landmark(TorsoGeometry.Joint.LEFT_SHOULDER, 150f, 200f, 0.9f),
            TorsoGeometry.Landmark(TorsoGeometry.Joint.LEFT_HIP, 160f, 400f, 0.9f)
        )
        assertNull(TorsoGeometry.compute(singleSided, uprightWidth = 480, uprightHeight = 640))
    }

    @Test
    fun invalidFrameSizeIsRejected() {
        assertNull(TorsoGeometry.compute(pixelLandmarks(), uprightWidth = 0, uprightHeight = 640))
    }
}
