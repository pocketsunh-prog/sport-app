package com.example.sportapp.ui.charts

import android.app.Application
import androidx.lifecycle.AndroidViewModel
import androidx.lifecycle.viewModelScope
import com.example.sportapp.SportApp
import com.example.sportapp.data.model.RaceRecord
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.stateIn

class ChartViewModel(app: Application) : AndroidViewModel(app) {

    private val container = (app as SportApp).container
    private val userId = container.session.value?.id ?: -1L

    val records: StateFlow<List<RaceRecord>> = container.raceRepository.observeByUser(userId)
        .stateIn(
            scope = viewModelScope,
            started = SharingStarted.WhileSubscribed(5_000),
            initialValue = emptyList()
        )
}
