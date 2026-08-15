package com.example.sportapp.ui.charts

import android.app.Application
import androidx.lifecycle.AndroidViewModel
import androidx.lifecycle.viewModelScope
import com.example.sportapp.SportApp
import com.example.sportapp.data.model.RaceRecord
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.flatMapLatest
import kotlinx.coroutines.flow.flowOf
import kotlinx.coroutines.flow.stateIn

class ChartViewModel(app: Application) : AndroidViewModel(app) {

    private val container = (app as SportApp).container

    /** Follows the current session so charts always show the logged-in user's records. */
    val records: StateFlow<List<RaceRecord>> = container.session
        .flatMapLatest { user ->
            if (user == null) flowOf(emptyList())
            else container.raceRepository.observeByUser(user.id)
        }
        .stateIn(
            scope = viewModelScope,
            started = SharingStarted.WhileSubscribed(5_000),
            initialValue = emptyList()
        )
}
