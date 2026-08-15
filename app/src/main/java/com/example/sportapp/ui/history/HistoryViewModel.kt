package com.example.sportapp.ui.history

import android.app.Application
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.lifecycle.AndroidViewModel
import androidx.lifecycle.viewModelScope
import com.example.sportapp.SportApp
import com.example.sportapp.data.model.RaceRecord
import com.example.sportapp.data.model.RecordType
import com.example.sportapp.location.LocationHelper
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.flatMapLatest
import kotlinx.coroutines.flow.flowOf
import kotlinx.coroutines.launch

class HistoryViewModel(app: Application) : AndroidViewModel(app) {

    enum class Filter { ALL, AUTO, MANUAL }

    private val container = (app as SportApp).container
    private val locationHelper = LocationHelper(app)

    val records = MutableStateFlow<List<RaceRecord>>(emptyList())

    var filter by mutableStateOf(Filter.ALL)
        private set

    /** Current device position used to flag nearby records; null when permission is missing or no fix yet. */
    var currentLocation by mutableStateOf<Pair<Double, Double>?>(null)
        private set

    init {
        // Follow the session so records follow the logged-in user when accounts are switched.
        viewModelScope.launch {
            container.session
                .flatMapLatest { user ->
                    if (user == null) flowOf(emptyList())
                    else container.raceRepository.observeByUser(user.id)
                }
                .collect { records.value = it }
        }
        currentLocation = locationHelper.lastKnownLocation()
    }

    fun selectFilter(value: Filter) {
        filter = value
    }

    fun filteredRecords(): List<RaceRecord> = when (filter) {
        Filter.ALL -> records.value
        Filter.AUTO -> records.value.filter { it.recordType == RecordType.AUTO }
        Filter.MANUAL -> records.value.filter { it.recordType == RecordType.MANUAL }
    }

    fun delete(record: RaceRecord) {
        viewModelScope.launch {
            runCatching { container.raceRepository.delete(record) }
                .onFailure { error = it.message }
        }
    }

    /** Deletes every record of the current user (including their photos). */
    fun deleteAll() {
        val userId = container.session.value?.id ?: return
        viewModelScope.launch {
            runCatching { container.raceRepository.deleteAll(userId) }
                .onFailure { error = it.message }
        }
    }

    var error by mutableStateOf<String?>(null)
        private set

    fun clearError() {
        error = null
    }

    fun isNearby(record: RaceRecord): Boolean {
        val lat = record.latitude ?: return false
        val lon = record.longitude ?: return false
        val current = currentLocation ?: return false
        return distanceMeters(lat, lon, current.first, current.second) <= NEARBY_RADIUS_METERS
    }

    fun nearbyDistanceMeters(record: RaceRecord): Double? {
        val lat = record.latitude ?: return null
        val lon = record.longitude ?: return null
        val current = currentLocation ?: return null
        return distanceMeters(lat, lon, current.first, current.second)
    }

    companion object {
        const val NEARBY_RADIUS_METERS = 2000.0

        /** Haversine distance in meters between two coordinates. */
        fun distanceMeters(lat1: Double, lon1: Double, lat2: Double, lon2: Double): Double {
            val r = 6371000.0
            val dLat = Math.toRadians(lat2 - lat1)
            val dLon = Math.toRadians(lon2 - lon1)
            val a = Math.sin(dLat / 2) * Math.sin(dLat / 2) +
                Math.cos(Math.toRadians(lat1)) * Math.cos(Math.toRadians(lat2)) *
                Math.sin(dLon / 2) * Math.sin(dLon / 2)
            return 2 * r * Math.asin(Math.sqrt(a))
        }
    }
}
