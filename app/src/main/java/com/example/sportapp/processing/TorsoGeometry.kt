package com.example.sportapp.processing

import kotlin.math.abs

/**
 * Pure geometry for turning shoulder/hip landmarks into the runner's torso centre.
 *
 * ML Kit returns landmark positions in pixels of the upright (rotated) frame while
 * `InputImage.width`/`height` still describe the unrotated buffer. Callers therefore pass
 * the upright dimensions. As a safety net, coordinates that already look normalised
 * (all values within 0..1) are accepted unchanged.
 */
object TorsoGeometry {

    enum class Joint { LEFT_SHOULDER, RIGHT_SHOULDER, LEFT_HIP, RIGHT_HIP }

    data class Landmark(
        val joint: Joint,
        val x: Float,
        val y: Float,
        val likelihood: Float
    )

    data class Center(
        val x: Float,
        val y: Float,
        val confidence: Float
    )

    /** Landmarks below this in-frame likelihood are treated as unreliable. */
    const val MIN_LANDMARK_LIKELIHOOD = 0.35f

    /** Minimum confidence the combined torso centre must reach to be reported. */
    const val MIN_TORSO_CONFIDENCE = 0.40f

    /** Shoulder-to-hip vertical distance below this fraction of the frame is too small to trust. */
    const val MIN_TORSO_HEIGHT = 0.025f

    private const val INCOMPLETE_GROUP_PENALTY = 0.6f

    /** Real pixel coordinates of a torso are far larger than this near the frame edge. */
    private const val NORMALIZED_COORDINATE_LIMIT = 1.5f

    fun compute(
        landmarks: List<Landmark>,
        uprightWidth: Int,
        uprightHeight: Int
    ): Center? {
        if (uprightWidth <= 0 || uprightHeight <= 0 || landmarks.isEmpty()) return null

        val maxCoordinate = landmarks.maxOf { maxOf(abs(it.x), abs(it.y)) }
        val alreadyNormalized = maxCoordinate <= NORMALIZED_COORDINATE_LIMIT
        val scaleX = if (alreadyNormalized) 1f else uprightWidth.toFloat()
        val scaleY = if (alreadyNormalized) 1f else uprightHeight.toFloat()

        fun normalised(lm: Landmark?): Pair<Float, Float>? {
            if (lm == null || lm.likelihood < MIN_LANDMARK_LIKELIHOOD) return null
            if (lm.x.isNaN() || lm.y.isNaN()) return null
            return (lm.x / scaleX).coerceIn(0f, 1f) to (lm.y / scaleY).coerceIn(0f, 1f)
        }

        val byJoint = landmarks.associateBy { it.joint }
        val leftShoulder = normalised(byJoint[Joint.LEFT_SHOULDER])
        val rightShoulder = normalised(byJoint[Joint.RIGHT_SHOULDER])
        val leftHip = normalised(byJoint[Joint.LEFT_HIP])
        val rightHip = normalised(byJoint[Joint.RIGHT_HIP])

        val shoulderGroup = group(leftShoulder, rightShoulder, byJoint[Joint.LEFT_SHOULDER], byJoint[Joint.RIGHT_SHOULDER])
        val hipGroup = group(leftHip, rightHip, byJoint[Joint.LEFT_HIP], byJoint[Joint.RIGHT_HIP])

        // Both groups together describe the torso. A single complete group is still useful
        // (for example when the hips are cut off by the bottom of the frame).
        val groups = listOfNotNull(shoulderGroup, hipGroup)
        if (groups.isEmpty()) return null
        if (groups.all { !it.complete }) return null

        if (shoulderGroup != null && hipGroup != null) {
            val torsoHeight = abs(hipGroup.y - shoulderGroup.y)
            if (torsoHeight < MIN_TORSO_HEIGHT) return null
        }

        val totalWeight = groups.sumOf { it.weight.toDouble() }.toFloat()
        if (totalWeight <= 0f) return null
        val centerX = (groups.sumOf { (it.x * it.weight).toDouble() } / totalWeight).toFloat()
        val centerY = (groups.sumOf { (it.y * it.weight).toDouble() } / totalWeight).toFloat()
        val confidence = (groups.sumOf { (it.confidence * it.weight).toDouble() } / totalWeight).toFloat()

        if (confidence < MIN_TORSO_CONFIDENCE) return null

        return Center(
            x = centerX.coerceIn(0f, 1f),
            y = centerY.coerceIn(0f, 1f),
            confidence = confidence.coerceIn(0f, 1f)
        )
    }

    private data class Group(
        val x: Float,
        val y: Float,
        val confidence: Float,
        val weight: Float,
        val complete: Boolean
    )

    private fun group(
        left: Pair<Float, Float>?,
        right: Pair<Float, Float>?,
        rawLeft: Landmark?,
        rawRight: Landmark?
    ): Group? {
        if (left == null && right == null) return null
        return when {
            left != null && right != null -> {
                val confidence = ((likelihood(rawLeft) + likelihood(rawRight)) / 2f).coerceIn(0f, 1f)
                Group(
                    x = (left.first + right.first) / 2f,
                    y = (left.second + right.second) / 2f,
                    confidence = confidence,
                    weight = confidence,
                    complete = true
                )
            }
            else -> {
                val point = left ?: right!!
                val confidence = if (left != null) likelihood(rawLeft) else likelihood(rawRight)
                Group(
                    x = point.first,
                    y = point.second,
                    confidence = confidence.coerceIn(0f, 1f),
                    weight = confidence.coerceIn(0f, 1f) * INCOMPLETE_GROUP_PENALTY,
                    complete = false
                )
            }
        }
    }

    private fun likelihood(lm: Landmark?): Float =
        (lm?.likelihood ?: 0f).coerceIn(0f, 1f)
}
