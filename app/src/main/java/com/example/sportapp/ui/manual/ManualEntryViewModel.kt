package com.example.sportapp.ui.manual

import android.app.Application
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableLongStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.lifecycle.AndroidViewModel
import androidx.lifecycle.viewModelScope
import com.example.sportapp.SportApp
import com.example.sportapp.data.model.RecordType
import kotlinx.coroutines.launch

class ManualEntryViewModel(app: Application) : AndroidViewModel(app) {

    private val container = (app as SportApp).container

    var distanceText by mutableStateOf("")
        private set

    var minutesText by mutableStateOf("")
        private set

    var secondsText by mutableStateOf("")
        private set

    var millisText by mutableStateOf("")
        private set

    /** Timestamp for the record; defaults to now and can be overridden. */
    var timestamp by mutableLongStateOf(System.currentTimeMillis())
        private set

    var error by mutableStateOf<String?>(null)
        private set

    /** True after a successful save so the UI can show confirmation / clear the form. */
    var saveSuccess by mutableStateOf(false)
        private set

    fun updateDistance(value: String) {
        distanceText = digitsOnly(value, maxLength = 5)
        saveSuccess = false
    }

    fun updateMinutes(value: String) {
        minutesText = digitsOnly(value, maxLength = 3)
        saveSuccess = false
    }

    fun updateSeconds(value: String) {
        secondsText = digitsOnly(value, maxLength = 2)
        saveSuccess = false
    }

    fun updateMillis(value: String) {
        millisText = digitsOnly(value, maxLength = 3)
        saveSuccess = false
    }

    fun updateTimestamp(value: Long) {
        timestamp = value
    }

    fun save() {
        val distance = distanceText.trim().toIntOrNull()
        if (distance == null || distance <= 0) {
            error = "Enter a valid distance in meters."
            return
        }

        val minutes = minutesText.trim().toLongOrNull() ?: 0L
        val seconds = secondsText.trim().toLongOrNull() ?: 0L
        val millis = millisText.trim().toLongOrNull() ?: 0L
        if (seconds !in 0..59 || millis !in 0..999) {
            error = "Seconds must be 0–59 and milliseconds must be 0–999."
            return
        }
        val timeMs = minutes * 60_000L + seconds * 1_000L + millis
        if (timeMs <= 0) {
            error = "Enter a valid time."
            return
        }

        val userId = container.session.value?.id
        if (userId == null) {
            error = "You must be logged in to save a record."
            return
        }

        viewModelScope.launch {
            runCatching {
                container.raceRepository.save(
                    userId = userId,
                    distanceMeters = distance,
                    timeMs = timeMs,
                    timestamp = timestamp,
                    recordType = RecordType.MANUAL
                )
            }.onSuccess {
                reset()
                saveSuccess = true
                error = null
            }.onFailure {
                error = it.message ?: "Failed to save record."
            }
        }
    }

    fun reset() {
        distanceText = ""
        minutesText = ""
        secondsText = ""
        millisText = ""
        timestamp = System.currentTimeMillis()
        saveSuccess = false
    }

    fun clearError() {
        error = null
    }

    private fun digitsOnly(value: String, maxLength: Int): String =
        value.filter { it.isDigit() }.take(maxLength)
}
