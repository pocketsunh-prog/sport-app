package com.example.sportapp.processing

import kotlin.math.roundToLong

/**
 * Pure-Kotlin finish-line crossing detector.
 *
 * It consumes a stream of torso-centre samples and emits a crossing event once the runner has
 * clearly moved from one side of the line to the other. Compared to comparing raw positions
 * of consecutive frames it:
 *  - ignores jitter inside a hysteresis band around the line;
 *  - requires several consecutive frames beyond the band before confirming a crossing;
 *  - interpolates the crossing moment between the two frames that bracket the line, so the
 *    measured time is not quantised to the camera frame rate;
 *  - resets after long gaps (runner left the frame) and suppresses duplicate crossings.
 */
class FinishLineCrossDetector(
    private val lineX: Float = 0.5f,
    private val hysteresis: Float = 0.02f,
    private val minConfidence: Float = 0.4f,
    private val maxGapNs: Long = 500_000_000L,
    private val confirmFrames: Int = 2,
    private val cooldownNs: Long = 800_000_000L
) {

    data class Sample(
        val timestampNs: Long,
        val x: Float,
        val confidence: Float,
        val hasPose: Boolean
    )

    data class Crossing(
        /** Interpolated time at which the torso centre reached [lineX]. */
        val timestampNs: Long,
        /** +1 for left-to-right, -1 for right-to-left. */
        val direction: Int,
        val confidence: Float
    )

    private val history = ArrayDeque<Sample>()
    private var settledSide = 0
    private var pendingSide = 0
    private var pendingCount = 0
    private var lastSampleTs = Long.MIN_VALUE
    private var lastEventTs = Long.MIN_VALUE

    fun reset() {
        history.clear()
        settledSide = 0
        pendingSide = 0
        pendingCount = 0
        lastSampleTs = Long.MIN_VALUE
        lastEventTs = Long.MIN_VALUE
    }

    fun onSample(sample: Sample): Crossing? {
        val usable = sample.hasPose &&
            !sample.x.isNaN() &&
            sample.confidence >= minConfidence
        if (!usable) {
            // A run of missing frames longer than maxGap resets the tracker on the next valid
            // sample. Short dropouts keep the settled side so a single missed frame is harmless.
            return null
        }

        if (lastSampleTs != Long.MIN_VALUE && sample.timestampNs - lastSampleTs > maxGapNs) {
            reset()
        }
        lastSampleTs = sample.timestampNs

        history.addLast(sample)
        while (history.size > MAX_HISTORY) history.removeFirst()

        val sideNow = when {
            sample.x <= lineX - hysteresis -> -1
            sample.x >= lineX + hysteresis -> 1
            else -> 0
        }

        if (settledSide == 0) {
            // Arm on the first unambiguous side. Being inside the band keeps the tracker unarmed.
            if (sideNow != 0) settledSide = sideNow
            pendingSide = 0
            pendingCount = 0
            return null
        }

        val inCooldown = lastEventTs != Long.MIN_VALUE &&
            sample.timestampNs - lastEventTs < cooldownNs

        if (sideNow == 0 || sideNow == settledSide) {
            pendingSide = 0
            pendingCount = 0
            return null
        }

        if (inCooldown) {
            // A quick bounce right after a finish is a single physical crossing, not a new one.
            // Adopt the new side silently so a later, separate crossing can still be detected.
            settledSide = sideNow
            pendingSide = 0
            pendingCount = 0
            return null
        }

        val direction = sideNow
        if (pendingSide == direction) {
            pendingCount += 1
        } else {
            pendingSide = direction
            pendingCount = 1
        }
        if (pendingCount < confirmFrames) return null

        val crossingTs = interpolateAtLine(history, from = settledSide, to = direction)
            ?: sample.timestampNs
        val confidence = averageConfidence(history, direction)

        settledSide = direction
        pendingSide = 0
        pendingCount = 0
        lastEventTs = sample.timestampNs

        return Crossing(
            timestampNs = crossingTs,
            direction = direction,
            confidence = confidence
        )
    }

    /**
     * Walks back through recent samples to find the pair that brackets the finish line in the
     * crossing direction and linearly interpolates the time at which x == lineX.
     */
    private fun interpolateAtLine(samples: List<Sample>, from: Int, to: Int): Long? {
        for (i in samples.indices.reversed()) {
            if (i == 0) break
            val current = samples[i]
            val previous = samples[i - 1]
            if (current.timestampNs <= previous.timestampNs) continue
            if (lineSideOf(current.x) != to || lineSideOf(previous.x) != from) continue
            val dx = (current.x - lineX).toDouble()
            val px = (previous.x - lineX).toDouble()
            val span = dx - px
            if (span == 0.0) continue
            val fraction = (-px / span).coerceIn(0.0, 1.0)
            return previous.timestampNs +
                ((current.timestampNs - previous.timestampNs) * fraction).roundToLong()
        }
        return null
    }

    private fun lineSideOf(x: Float): Int = if (x < lineX) -1 else 1

    private fun averageConfidence(samples: List<Sample>, direction: Int): Float {
        val recent = samples.takeLast(confirmFrames).filter { lineSideOf(it.x) == direction }
        if (recent.isEmpty()) return 0f
        return (recent.sumOf { it.confidence.toDouble() } / recent.size).toFloat()
    }

    private companion object {
        const val MAX_HISTORY = 64
    }
}
