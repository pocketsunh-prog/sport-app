package com.example.sportapp.ui.race

import android.app.Application
import android.os.SystemClock
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableLongStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.lifecycle.AndroidViewModel
import androidx.lifecycle.viewModelScope
import com.example.sportapp.SportApp
import com.example.sportapp.camera.RaceCameraManager
import com.example.sportapp.data.model.RaceRecord
import com.example.sportapp.data.model.RecordType
import com.example.sportapp.location.LocationHelper
import com.example.sportapp.processing.FinishLineCrossDetector
import com.example.sportapp.util.TimeFormat
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.launch
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock

/**
 * Session-based race timer: one Start begins a session that can hold multiple segments.
 *
 * AUTO mode saves a split whenever the detected runner crosses the finish line in the same
 * direction as the first finish of the session (walking back to the start line is ignored).
 * MANUAL mode saves only when the user presses a button. Each saved segment is persisted with
 * a finish photo and the current location.
 */
class RaceViewModel(app: Application) : AndroidViewModel(app) {

    enum class RaceMode { AUTO, MANUAL }

    private val container = (app as SportApp).container
    val cameraManager = RaceCameraManager(app)
    private val locationHelper = LocationHelper(app)

    private val crossingDetector = FinishLineCrossDetector(
        lineX = FINISH_LINE_X,
        hysteresis = HYSTERESIS,
        minConfidence = MIN_POSE_CONFIDENCE,
        maxGapNs = MAX_FRAME_GAP_NS,
        confirmFrames = CONFIRM_FRAMES,
        cooldownNs = CROSSING_COOLDOWN_NS
    )

    /** Whole session running (one or more segments). */
    var isSessionRunning by mutableStateOf(false)
        private set

    /** How segments are recorded: AUTO finishes on line-crossing, MANUAL requires a button press. */
    var mode by mutableStateOf(RaceMode.AUTO)
        private set

    /** Current segment timer running. */
    var isRunning by mutableStateOf(false)
        private set
    var startedAt by mutableLongStateOf(0L)
        private set
    var finalMs by mutableStateOf<Long?>(null)
        private set
    var distance by mutableIntStateOf(100)
        private set
    var lastRecord by mutableStateOf<RaceRecord?>(null)
        private set

    /** Segments saved within the current session. */
    var segmentCount by mutableIntStateOf(0)
        private set

    var error by mutableStateOf<String?>(null)
        private set

    var zoom by mutableFloatStateOf(1f)
        private set

    /** Set once the location permission prompt has been shown so it is not repeated on tab switches. */
    var locationPromptShown by mutableStateOf(false)

    private var segmentStartNs = 0L
    private var autoDirection = 0
    private val saveMutex = Mutex()

    init {
        viewModelScope.launch {
            cameraManager.pose.collect { frame ->
                if (frame == null) return@collect
                if (!isRunning || !isSessionRunning || mode != RaceMode.AUTO) return@collect
                // Frames captured before the current segment started cannot end it.
                if (frame.timestampNs < segmentStartNs) return@collect

                val crossing = crossingDetector.onSample(
                    FinishLineCrossDetector.Sample(
                        timestampNs = frame.timestampNs,
                        x = frame.centerXNormalized ?: Float.NaN,
                        confidence = frame.confidence,
                        hasPose = frame.hasPose
                    )
                ) ?: return@collect

                // Lock to the direction of the first finish. Walking back over the line to the
                // start (the opposite direction) must not create a near-zero split.
                if (autoDirection == 0) autoDirection = crossing.direction
                if (crossing.direction != autoDirection) return@collect

                finishSegment(auto = true, finishAtNs = crossing.timestampNs)
            }
        }
    }

    fun start() {
        if (isSessionRunning) return
        val nowNs = SystemClock.elapsedRealtimeNanos()
        segmentStartNs = nowNs
        startedAt = nowNs / 1_000_000L
        finalMs = null
        lastRecord = null
        segmentCount = 0
        autoDirection = 0
        crossingDetector.reset()
        isSessionRunning = true
        isRunning = true
        error = null
    }

    /**
     * Save the current segment immediately ("Save & next") and start a fresh one.
     * The session continues.
     */
    fun nextRecord() {
        if (!isSessionRunning || !isRunning) return
        finishSegment(auto = false, finishAtNs = SystemClock.elapsedRealtimeNanos())
    }

    /**
     * Ends the session. In MANUAL mode the running segment is saved first. In AUTO mode the
     * unfinished segment is discarded: auto splits are only created by crossing the line (or by
     * explicitly pressing Save & next), so stopping right after a finish does not add a bogus
     * near-zero record.
     */
    fun stopAll() {
        if (!isSessionRunning) return
        if (isRunning && mode == RaceMode.MANUAL) {
            finishSegment(
                auto = false,
                finishAtNs = SystemClock.elapsedRealtimeNanos(),
                endSession = true
            )
        } else {
            endSessionWithoutSaving()
        }
    }

    fun selectMode(value: RaceMode) {
        // The capture rules are locked while a session is running to keep every split comparable.
        if (isSessionRunning) return
        if (mode == value) return
        mode = value
        autoDirection = 0
        crossingDetector.reset()
    }

    private fun endSessionWithoutSaving() {
        isRunning = false
        isSessionRunning = false
        segmentStartNs = 0L
        autoDirection = 0
        crossingDetector.reset()
    }

    private fun finishSegment(auto: Boolean, finishAtNs: Long, endSession: Boolean = false) {
        if (!isRunning) return
        val userId = container.session.value?.id
        if (userId == null) {
            error = "You must be signed in to save a record."
            endSessionWithoutSaving()
            return
        }

        val nowNs = SystemClock.elapsedRealtimeNanos()
        val finishedNs = finishAtNs.coerceIn(segmentStartNs, maxOf(nowNs, segmentStartNs))
        val elapsedMs = ((finishedNs - segmentStartNs) + 500_000L) / 1_000_000L
        val recordDistance = distance
        val recordTimestamp = System.currentTimeMillis()
        val recordType = if (auto) RecordType.AUTO else RecordType.MANUAL
        val record = RaceRecord(
            distanceMeters = recordDistance,
            timeMs = elapsedMs,
            timestamp = recordTimestamp,
            recordType = recordType
        )

        isRunning = false
        finalMs = elapsedMs
        lastRecord = record
        segmentCount += 1

        if (isSessionRunning && !endSession) {
            // Start the next segment at the exact finish instant, not after the photo has been
            // captured. This keeps back-to-back splits continuous while the photo is saved
            // asynchronously.
            segmentStartNs = finishedNs
            startedAt = finishedNs / 1_000_000L
            crossingDetector.reset()
            isRunning = true
        } else {
            endSessionWithoutSaving()
        }

        viewModelScope.launch {
            saveMutex.withLock {
                try {
                    // Best-effort finish photo and location; the timing record is still saved
                    // when either is unavailable.
                    val photoPath = runCatching {
                        cameraManager.takePhoto().getOrNull()
                    }.getOrNull()
                    val location = runCatching {
                        locationHelper.lastKnownLocation()
                    }.getOrNull()
                    val id = container.raceRepository.save(
                        userId = userId,
                        distanceMeters = recordDistance,
                        timeMs = elapsedMs,
                        timestamp = recordTimestamp,
                        photoPath = photoPath,
                        latitude = location?.first,
                        longitude = location?.second,
                        recordType = recordType
                    )
                    if (lastRecord?.timestamp == recordTimestamp) {
                        lastRecord = record.copy(
                            id = id,
                            photoPath = photoPath,
                            latitude = location?.first,
                            longitude = location?.second
                        )
                    }
                } catch (e: CancellationException) {
                    throw e
                } catch (e: Exception) {
                    error = "Could not save the record: ${e.message ?: "unknown error"}"
                }
            }
        }
    }

    fun zoomIn() {
        val max = cameraManager.maxZoom()
        zoom = (zoom * ZOOM_STEP).coerceAtMost(max)
        cameraManager.setZoom(zoom)
    }

    fun zoomOut() {
        zoom = (zoom / ZOOM_STEP).coerceAtLeast(1f)
        cameraManager.setZoom(zoom)
    }

    fun selectDistance(meters: Int) {
        if (!isSessionRunning && meters > 0) distance = meters
    }

    fun setCustomDistance(text: String) {
        if (isSessionRunning) return
        text.trim().toIntOrNull()?.takeIf { it > 0 }?.let { distance = it }
    }

    fun reportCameraError(t: Throwable) {
        error = "Camera could not start: ${t.message ?: "please try reopening the Race tab."}"
    }

    fun clearError() {
        error = null
    }

    fun format(ms: Long): String = TimeFormat.format(ms)

    override fun onCleared() {
        super.onCleared()
        cameraManager.release()
    }

    companion object {
        const val FINISH_LINE_X = 0.5f
        private const val HYSTERESIS = 0.02f
        private const val MIN_POSE_CONFIDENCE = 0.4f
        private const val MAX_FRAME_GAP_NS = 500_000_000L
        private const val CONFIRM_FRAMES = 2
        private const val CROSSING_COOLDOWN_NS = 800_000_000L
        private const val ZOOM_STEP = 1.25f
    }
}
