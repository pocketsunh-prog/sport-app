package com.example.sportapp.area

import android.Manifest
import android.app.Application
import android.content.Context
import android.content.pm.PackageManager
import android.location.Location
import android.location.LocationListener
import android.location.LocationManager
import android.os.Bundle
import android.os.Looper
import android.os.SystemClock
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableDoubleStateOf
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.core.content.ContextCompat
import androidx.lifecycle.AndroidViewModel

/** UI state holder for the GPS walk-around area measurement screen. */
class AreaViewModel(app: Application) : AndroidViewModel(app) {

    enum class Status { IDLE, TRACKING, PAUSED, FINISHED }

    private val context = app.applicationContext
    private val locationManager =
        context.getSystemService(Context.LOCATION_SERVICE) as LocationManager
    private val tracker = GpsAreaTracker()

    var status by mutableStateOf(Status.IDLE)
        private set
    var points by mutableStateOf<List<GeoPoint>>(emptyList())
        private set
    var areaSquareMeters by mutableDoubleStateOf(0.0)
        private set
    var perimeterMeters by mutableDoubleStateOf(0.0)
        private set
    var walkedMeters by mutableDoubleStateOf(0.0)
        private set
    var loopClosed by mutableStateOf(false)
        private set
    var pointCount by mutableIntStateOf(0)
        private set

    /** Accuracy of the latest GPS fix, even when that fix was filtered out. */
    var currentAccuracyMeters by mutableStateOf<Float?>(null)
        private set

    var hasPrecisePermission by mutableStateOf(hasFineLocationPermission())
        private set
    var isGpsEnabled by mutableStateOf(isGpsProviderEnabled())
        private set
    var message by mutableStateOf<String?>(null)
        private set

    /** Set once the system permission dialog has been shown to avoid asking repeatedly. */
    var permissionPromptRequested by mutableStateOf(false)

    private var listening = false

    private val locationListener = object : LocationListener {
        override fun onLocationChanged(location: Location) {
            handleLocation(location)
        }

        override fun onProviderEnabled(provider: String) {
            if (provider == LocationManager.GPS_PROVIDER) {
                isGpsEnabled = true
                message = null
            }
        }

        override fun onProviderDisabled(provider: String) {
            if (provider == LocationManager.GPS_PROVIDER) {
                isGpsEnabled = false
                if (status == Status.TRACKING) {
                    status = Status.PAUSED
                    stopLocationUpdates()
                }
            }
        }

        @Deprecated("Deprecated in Java")
        override fun onStatusChanged(provider: String?, status: Int, extras: Bundle?) {
            // GPS availability changes are handled in onProviderEnabled/onProviderDisabled.
        }
    }

    fun refreshEnvironment() {
        val hadPermission = hasPrecisePermission
        hasPrecisePermission = hasFineLocationPermission()
        if (!hadPermission && hasPrecisePermission) message = null

        val gpsWasEnabled = isGpsEnabled
        isGpsEnabled = isGpsProviderEnabled()
        if (!gpsWasEnabled && isGpsEnabled) message = null
    }

    fun start() {
        refreshEnvironment()
        if (!hasPrecisePermission) {
            message = "Precise location permission is required to measure an area."
            return
        }
        if (!isGpsEnabled) {
            message = "Turn on GPS, then tap Start measuring."
            return
        }

        tracker.reset()
        points = emptyList()
        areaSquareMeters = 0.0
        perimeterMeters = 0.0
        walkedMeters = 0.0
        loopClosed = false
        pointCount = 0
        currentAccuracyMeters = null
        message = null

        status = Status.TRACKING
        startLocationUpdates()
    }

    fun pause() {
        if (status != Status.TRACKING) return
        status = Status.PAUSED
        stopLocationUpdates()
    }

    fun resume() {
        if (status != Status.PAUSED) return
        refreshEnvironment()
        if (!hasPrecisePermission) {
            message = "Precise location permission is required to continue measuring."
            return
        }
        if (!isGpsEnabled) {
            message = "Turn on GPS, then tap Resume."
            return
        }
        message = null
        status = Status.TRACKING
        startLocationUpdates()
    }

    fun finish() {
        if (status != Status.TRACKING && status != Status.PAUSED) return
        if (pointCount < GpsAreaTracker.MIN_POINTS_FOR_AREA) {
            message = "Walk a longer boundary first — at least 3 GPS points are needed for an area."
            return
        }
        stopLocationUpdates()
        message = null
        status = Status.FINISHED
    }

    fun reset() {
        stopLocationUpdates()
        tracker.reset()
        points = emptyList()
        areaSquareMeters = 0.0
        perimeterMeters = 0.0
        walkedMeters = 0.0
        loopClosed = false
        pointCount = 0
        currentAccuracyMeters = null
        message = null
        status = Status.IDLE
        refreshEnvironment()
    }

    fun clearMessage() {
        message = null
    }

    private fun handleLocation(location: Location) {
        if (status != Status.TRACKING) return
        if (!location.hasAccuracy()) return

        val accuracy = location.accuracy
        currentAccuracyMeters = accuracy
        val fix = GpsFix(
            latitude = location.latitude,
            longitude = location.longitude,
            accuracyMeters = accuracy,
            timestampMs = if (location.elapsedRealtimeNanos > 0L) {
                location.elapsedRealtimeNanos / 1_000_000L
            } else {
                SystemClock.elapsedRealtime()
            }
        )

        if (tracker.addFix(fix) == null) {
            if (message != null) message = null
            publish(tracker.points)
        }
    }

    private fun publish(snapshot: List<GeoPoint>) {
        points = snapshot
        pointCount = snapshot.size
        areaSquareMeters = AreaGeometry.areaSquareMeters(snapshot)
        perimeterMeters = AreaGeometry.perimeterMeters(snapshot)
        walkedMeters = AreaGeometry.pathLengthMeters(snapshot)
        loopClosed = tracker.loopClosed
    }

    private fun startLocationUpdates() {
        if (listening) return
        if (!hasFineLocationPermission()) return
        try {
            locationManager.requestLocationUpdates(
                LocationManager.GPS_PROVIDER,
                UPDATE_INTERVAL_MS,
                MIN_DISTANCE_METERS,
                locationListener,
                Looper.getMainLooper()
            )
            listening = true
        } catch (e: SecurityException) {
            hasPrecisePermission = false
            message = "Precise location permission is required to measure an area."
            if (status == Status.TRACKING) status = Status.PAUSED
        } catch (e: Exception) {
            message = "GPS is unavailable: ${e.message ?: "please try again."}"
            if (status == Status.TRACKING) status = Status.PAUSED
        }
    }

    private fun stopLocationUpdates() {
        if (!listening) return
        runCatching { locationManager.removeUpdates(locationListener) }
        listening = false
    }

    private fun hasFineLocationPermission(): Boolean =
        ContextCompat.checkSelfPermission(
            context,
            Manifest.permission.ACCESS_FINE_LOCATION
        ) == PackageManager.PERMISSION_GRANTED

    private fun isGpsProviderEnabled(): Boolean =
        runCatching {
            locationManager.isProviderEnabled(LocationManager.GPS_PROVIDER)
        }.getOrDefault(false)

    override fun onCleared() {
        super.onCleared()
        stopLocationUpdates()
    }

    private companion object {
        const val UPDATE_INTERVAL_MS = 1_000L
        const val MIN_DISTANCE_METERS = 1f
    }
}
