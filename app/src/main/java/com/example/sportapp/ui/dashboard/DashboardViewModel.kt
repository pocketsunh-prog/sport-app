package com.example.sportapp.ui.dashboard

import android.app.Application
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.lifecycle.AndroidViewModel
import androidx.lifecycle.viewModelScope
import com.example.sportapp.SportApp
import com.example.sportapp.data.model.RaceRecord
import com.example.sportapp.data.weather.HongKongWeatherApi
import com.example.sportapp.data.weather.WeatherInfo
import com.example.sportapp.location.LocationHelper
import kotlinx.coroutines.flow.flatMapLatest
import kotlinx.coroutines.flow.flowOf
import kotlinx.coroutines.launch

/** Summary of the logged-in user's records for the dashboard. */
class DashboardViewModel(app: Application) : AndroidViewModel(app) {

    sealed interface WeatherUiState {
        data object Loading : WeatherUiState
        data class Success(val weather: WeatherInfo) : WeatherUiState
        data object NotInHongKong : WeatherUiState
        data object NoLocation : WeatherUiState
        data class Error(val message: String) : WeatherUiState
    }

    private val container = (app as SportApp).container
    private val locationHelper = LocationHelper(app)
    private val weatherApi = HongKongWeatherApi()

    var recordCount by mutableIntStateOf(0)
        private set
    var totalDistance by mutableIntStateOf(0)
        private set
    var bestRecord by mutableStateOf<RaceRecord?>(null)
        private set

    var weather by mutableStateOf<WeatherUiState>(WeatherUiState.Loading)
        private set

    init {
        // Follow the session so the summary follows the logged-in user when accounts are switched.
        viewModelScope.launch {
            container.session
                .flatMapLatest { user ->
                    if (user == null) flowOf(emptyList())
                    else container.raceRepository.observeByUser(user.id)
                }
                .collect { records ->
                    recordCount = records.size
                    totalDistance = records.sumOf { it.distanceMeters }
                    bestRecord = records.minByOrNull { it.timeMs }
                }
        }
        refreshWeather()
    }

    /** Refreshes the weather card: locate the user (GPS, falling back to the profile location), check Hong Kong coverage, then fetch HKO data. */
    fun refreshWeather() {
        weather = WeatherUiState.Loading
        viewModelScope.launch {
            // GPS first; fall back to the user's saved profile location when there is no GPS fix.
            val location = locationHelper.lastKnownLocation()
                ?: container.session.value?.let { user ->
                    val lat = user.defaultLatitude
                    val lng = user.defaultLongitude
                    if (lat != null && lng != null) lat to lng else null
                }
            if (location == null) {
                weather = WeatherUiState.NoLocation
                return@launch
            }
            if (distanceMeters(location.first, location.second, HK_LAT, HK_LON) > HK_RADIUS_METERS) {
                weather = WeatherUiState.NotInHongKong
                return@launch
            }
            weatherApi.fetchCurrentWeather()
                .onSuccess { weather = WeatherUiState.Success(it) }
                .onFailure { weather = WeatherUiState.Error(it.message ?: "Weather unavailable") }
        }
    }

    companion object {
        private const val HK_LAT = 22.3193
        private const val HK_LON = 114.1694
        private const val HK_RADIUS_METERS = 50_000.0

        /** Haversine distance in meters. */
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
