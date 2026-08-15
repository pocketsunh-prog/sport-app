package com.example.sportapp.processing

import android.graphics.PointF
import android.util.Log
import com.google.android.gms.tasks.Tasks
import com.google.mlkit.vision.common.InputImage
import com.google.mlkit.vision.pose.Pose
import com.google.mlkit.vision.pose.PoseDetection
import com.google.mlkit.vision.pose.PoseLandmark
import com.google.mlkit.vision.pose.accurate.AccuratePoseDetectorOptions

/** On-device pose detector that reports the runner's torso centre x (0..1). */
class PoseDetector {

    data class TorsoResult(
        val hasPose: Boolean,
        val centerXNormalized: Float?
    )

    private val detector = PoseDetection.getClient(
        AccuratePoseDetectorOptions.Builder()
            .setDetectorMode(AccuratePoseDetectorOptions.STREAM_MODE)
            .build()
    )

    fun detectTorsoCenterX(image: InputImage): TorsoResult {
        return try {
            val pose = Tasks.await(detector.process(image))
            torsoCenter(pose, image.width)
        } catch (e: Exception) {
            Log.e(TAG, "Pose detection failed", e)
            TorsoResult(hasPose = false, centerXNormalized = null)
        }
    }

    fun close() {
        detector.close()
    }

    private fun torsoCenter(pose: Pose, imageWidth: Int): TorsoResult {
        val landmarks = pose.allPoseLandmarks
        val shoulder = midpoint(landmarks, PoseLandmark.LEFT_SHOULDER, PoseLandmark.RIGHT_SHOULDER)
        val hip = midpoint(landmarks, PoseLandmark.LEFT_HIP, PoseLandmark.RIGHT_HIP)
        if (shoulder == null || hip == null || imageWidth <= 0) {
            return TorsoResult(hasPose = false, centerXNormalized = null)
        }
        val cx = (shoulder.x + hip.x) / 2f
        return TorsoResult(hasPose = true, centerXNormalized = (cx / imageWidth).coerceIn(0f, 1f))
    }

    private fun midpoint(landmarks: List<PoseLandmark>, a: Int, b: Int): PointF? {
        val la = landmarks.firstOrNull { it.landmarkType == a } ?: return null
        val lb = landmarks.firstOrNull { it.landmarkType == b } ?: return null
        return PointF((la.position.x + lb.position.x) / 2f, (la.position.y + lb.position.y) / 2f)
    }

    companion object {
        private const val TAG = "PoseDetector"
    }
}
