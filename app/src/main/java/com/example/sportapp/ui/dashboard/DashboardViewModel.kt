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
import kotlinx.coroutines.flow.flatMapLatest
import kotlinx.coroutines.flow.flowOf
import kotlinx.coroutines.launch

/** Summary of the logged-in user's records for the dashboard. */
class DashboardViewModel(app: Application) : AndroidViewModel(app) {

    private val container = (app as SportApp).container

    var recordCount by mutableIntStateOf(0)
        private set
    var totalDistance by mutableIntStateOf(0)
        private set
    var bestRecord by mutableStateOf<RaceRecord?>(null)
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
    }
}
