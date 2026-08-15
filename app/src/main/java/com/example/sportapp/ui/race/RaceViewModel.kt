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
import kotlinx.coroutines.launch

/**
 * Session-based race timer: one Start begins a session that can hold multiple
 * segments. A segment is saved either automatically when the pose crosses the
 * finish line (AUTO) or manually via Next record / Stop all (MANUAL). Each
 * segment is persisted with a photo and the current location.
 */
class RaceViewModel(app: Application) : AndroidViewModel(app) {

    enum class RaceMode { AUTO, MANUAL }

    private val container = (app as SportApp).container
    val cameraManager = RaceCameraManager(app)
    private val locationHelper = LocationHelper(app)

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
    var lastRecord by mutableStateOf<RaceRecord?>(null)
        private set

    /** Segments saved within the current session. */
    var segmentCount by mutableIntStateOf(0)
        private set

    var error by mutableStateOf<String?>(null)
        private set

    var zoom by mutableFloatStateOf(1f)
        private set

    private var lastSide = 0

    init {
        viewModelScope.launch {
            cameraManager.torsoX.collect { result ->
                if (!isRunning) return@collect
                // In MANUAL mode line-crossing is ignored; segments are saved via the buttons only.
                if (mode == RaceMode.MANUAL) return@collect
                if (result == null || !result.hasPose) return@collect
                val cx = result.centerXNormalized ?: return@collect

                val side = when {
                    cx < FINISH_LINE_X - HYSTERESIS -> -1
                    cx > FINISH_LINE_X + HYSTERESIS -> 1
                    else -> 0
                }
                if (side == 0) return@collect
                if (lastSide == 0) {
                    lastSide = side
                    return@collect
                }
                if (side != lastSide) {
                    lastSide = side
                    finishSegment(auto = true)
                }
            }
        }
    }

    fun start() {
        lastSide = 0
        finalMs = null
        lastRecord = null
        segmentCount = 0
        isSessionRunning = true
        startedAt = SystemClock.elapsedRealtime()
        isRunning = true
    }

    /** Manually save the current segment and start the next one (session continues). */
    fun nextRecord() {
        if (!isRunning) return
        finishSegment(auto = false)
    }

    fun selectMode(value: RaceMode) {
        mode = value
        if (value == RaceMode.MANUAL) {
            // Reset the crossing tracker so re-entering AUTO mode needs a fresh crossing.
            lastSide = 0
        }
    }

    /** Save the final segment (if running) and end the whole session. */
    fun stopAll() {
        if (!isSessionRunning) return
        isSessionRunning = false
        if (isRunning) {
            finishSegment(auto = false)
        }
    }

    private fun finishSegment(auto: Boolean) {
        if (!isRunning) return
        val elapsed = SystemClock.elapsedRealtime() - startedAt
        isRunning = false
        finalMs = elapsed

        val userId = container.session.value?.id
            ?: return
        viewModelScope.launch {
            try {
                // Capture the segment photo (best effort) and the current location, then persist.
                val photoPath = cameraManager.takePhoto().getOrNull()
                val location = locationHelper.lastKnownLocation()
                val type = if (auto) RecordType.AUTO else RecordType.MANUAL
                val record = RaceRecord(
                    distanceMeters = distance,
                    timeMs = elapsed,
                    timestamp = System.currentTimeMillis(),
                    photoPath = photoPath,
                    latitude = location?.first,
                    longitude = location?.second,
                    recordType = type
                )
                container.raceRepository.save(
                    userId = userId,
                    distanceMeters = record.distanceMeters,
                    timeMs = record.timeMs,
                    photoPath = record.photoPath,
                    latitude = record.latitude,
                    longitude = record.longitude,
                    recordType = record.recordType
                )
                segmentCount += 1
                lastRecord = record
                if (isSessionRunning) {
                    // Session continues: begin the next segment immediately.
                    startedAt = SystemClock.elapsedRealtime()
                    lastSide = 0
                    isRunning = true
                }
            } catch (e: Exception) {
                error = e.message
                isSessionRunning = false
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
        if (meters > 0) distance = meters
    }

    fun setCustomDistance(text: String) {
        text.trim().toIntOrNull()?.takeIf { it > 0 }?.let { distance = it }
    }

    fun clearError() {
        error = null
    }

    fun format(ms: Long): String {
        val total = ms.coerceAtLeast(0L)
        val minutes = total / 60_000L
        val seconds = (total % 60_000L) / 1_000L
        val millis = total % 1_000L
        return "%02d.%02d.%03d".format(minutes, seconds, millis)
    }

    override fun onCleared() {
        super.onCleared()
        cameraManager.stop()
    }

    private companion object {
        const val FINISH_LINE_X = 0.5f
        const val HYSTERESIS = 0.03f
        const val ZOOM_STEP = 1.25f
    }
}
