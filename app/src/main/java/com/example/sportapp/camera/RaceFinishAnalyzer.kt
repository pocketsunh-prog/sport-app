package com.example.sportapp.camera

import android.annotation.SuppressLint
import android.os.SystemClock
import android.util.Log
import androidx.camera.core.ExperimentalGetImage
import androidx.camera.core.ImageAnalysis
import androidx.camera.core.ImageProxy
import com.example.sportapp.processing.FrameClock
import com.example.sportapp.processing.PoseDetector
import com.google.mlkit.vision.common.InputImage

/**
 * Result of analysing one camera frame. [timestampNs] is on the
 * [SystemClock.elapsedRealtimeNanos] timeline (sensor capture time when available).
 */
data class PoseFrame(
    val hasPose: Boolean,
    val centerXNormalized: Float? = null,
    val centerYNormalized: Float? = null,
    val confidence: Float = 0f,
    val timestampNs: Long = 0L,
    val uprightWidth: Int = 0,
    val uprightHeight: Int = 0
)

class RaceFinishAnalyzer(
    private val poseDetector: PoseDetector,
    private val onResult: (PoseFrame) -> Unit
) : ImageAnalysis.Analyzer {

    @SuppressLint("UnsafeOptInUsageError") // imageProxy.image is guarded by @OptIn below.
    @OptIn(ExperimentalGetImage::class)
    override fun analyze(image: ImageProxy) {
        try {
            val receivedNs = SystemClock.elapsedRealtimeNanos()
            val mediaImage = image.image ?: return
            val rotation = image.imageInfo.rotationDegrees

            // ML Kit reports landmarks in upright (rotated) pixels, so width and height swap
            // for 90/270 degree rotation.
            val uprightWidth = if (rotation % 180 == 0) image.width else image.height
            val uprightHeight = if (rotation % 180 == 0) image.height else image.width

            val timestampNs = FrameClock.resolveTimestampNs(
                sensorTimestampNs = image.imageInfo.timestamp,
                receiptElapsedRealtimeNs = receivedNs
            )

            val inputImage = InputImage.fromMediaImage(mediaImage, rotation)
            val torso = poseDetector.detectTorso(inputImage, uprightWidth, uprightHeight)
            onResult(
                PoseFrame(
                    hasPose = torso.hasPose,
                    centerXNormalized = torso.centerXNormalized,
                    centerYNormalized = torso.centerYNormalized,
                    confidence = torso.confidence,
                    timestampNs = timestampNs,
                    uprightWidth = uprightWidth,
                    uprightHeight = uprightHeight
                )
            )
        } catch (t: Throwable) {
            Log.e(TAG, "Frame analysis failed", t)
        } finally {
            image.close()
        }
    }

    private companion object {
        const val TAG = "RaceFinishAnalyzer"
    }
}
