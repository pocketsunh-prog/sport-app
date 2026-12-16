package com.example.sportapp.processing

import android.util.Log
import com.google.android.gms.tasks.Tasks
import com.google.mlkit.vision.common.InputImage
import com.google.mlkit.vision.pose.Pose
import com.google.mlkit.vision.pose.PoseDetection
import com.google.mlkit.vision.pose.PoseLandmark
import com.google.mlkit.vision.pose.accurate.AccuratePoseDetectorOptions

/**
 * On-device pose detector that reports the runner's torso centre.
 *
 * ML Kit landmark positions are returned in the coordinate space of the upright (rotated)
 * frame. [detectTorso] therefore takes the upright frame size explicitly: using the raw
 * `InputImage.width` on a portrait phone measures along the unrotated landscape width and
 * shifts the apparent finish line.
 */
class PoseDetector {

    data class TorsoResult(
        val hasPose: Boolean,
        val centerXNormalized: Float? = null,
        val centerYNormalized: Float? = null,
        val confidence: Float = 0f
    )

    private val detector = PoseDetection.getClient(
        AccuratePoseDetectorOptions.Builder()
            .setDetectorMode(AccuratePoseDetectorOptions.STREAM_MODE)
            .build()
    )

    fun detectTorso(image: InputImage, uprightWidth: Int, uprightHeight: Int): TorsoResult {
        if (uprightWidth <= 0 || uprightHeight <= 0) return TorsoResult(hasPose = false)
        return try {
            val pose = Tasks.await(detector.process(image))
            torsoCenter(pose, uprightWidth, uprightHeight)
        } catch (e: Exception) {
            Log.e(TAG, "Pose detection failed", e)
            TorsoResult(hasPose = false)
        }
    }

    fun close() {
        detector.close()
    }

    private fun torsoCenter(pose: Pose, uprightWidth: Int, uprightHeight: Int): TorsoResult {
        val landmarks = pose.allPoseLandmarks
        if (landmarks.isEmpty()) return TorsoResult(hasPose = false)

        val torsoPoints = buildList {
            for (landmark in landmarks) {
                val joint = when (landmark.landmarkType) {
                    PoseLandmark.LEFT_SHOULDER -> TorsoGeometry.Joint.LEFT_SHOULDER
                    PoseLandmark.RIGHT_SHOULDER -> TorsoGeometry.Joint.RIGHT_SHOULDER
                    PoseLandmark.LEFT_HIP -> TorsoGeometry.Joint.LEFT_HIP
                    PoseLandmark.RIGHT_HIP -> TorsoGeometry.Joint.RIGHT_HIP
                    else -> null
                } ?: continue
                add(
                    TorsoGeometry.Landmark(
                        joint = joint,
                        x = landmark.position.x,
                        y = landmark.position.y,
                        likelihood = landmark.inFrameLikelihood
                    )
                )
            }
        }

        val center = TorsoGeometry.compute(torsoPoints, uprightWidth, uprightHeight)
            ?: return TorsoResult(hasPose = false)
        return TorsoResult(
            hasPose = true,
            centerXNormalized = center.x,
            centerYNormalized = center.y,
            confidence = center.confidence
        )
    }

    companion object {
        private const val TAG = "PoseDetector"
    }
}
