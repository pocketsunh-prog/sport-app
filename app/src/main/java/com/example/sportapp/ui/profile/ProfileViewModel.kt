package com.example.sportapp.ui.profile

import android.app.Application
import android.net.Uri
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.lifecycle.AndroidViewModel
import androidx.lifecycle.viewModelScope
import com.example.sportapp.SportApp
import com.example.sportapp.data.model.User
import com.example.sportapp.location.LocationHelper
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.flatMapLatest
import kotlinx.coroutines.flow.flowOf
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import java.io.File

class ProfileViewModel(app: Application) : AndroidViewModel(app) {

    private val container = (app as SportApp).container
    private val locationHelper = LocationHelper(app)

    var user by mutableStateOf<User?>(null)
        private set

    /** Best time per distance, e.g. (100 to 12500) for the fastest 100 m record. */
    var bestRecords by mutableStateOf<List<Pair<Int, Long>>>(emptyList())
        private set

    var error by mutableStateOf<String?>(null)
        private set

    /** Whether fingerprint login is enabled (a remembered account exists). */
    var fingerprintEnabled by mutableStateOf(false)
        private set

    init {
        // Follow the session so profile data follows the logged-in user when accounts are switched.
        viewModelScope.launch {
            container.session
                .flatMapLatest { user ->
                    this@ProfileViewModel.user = user
                    fingerprintEnabled = container.sessionStore.rememberedUsername != null
                    if (user == null) flowOf(emptyList())
                    else container.raceRepository.observeByUser(user.id)
                }
                .collect { records ->
                    bestRecords = records
                        .groupBy { it.distanceMeters }
                        .mapValues { (_, list) -> list.minOf { it.timeMs } }
                        .toSortedMap()
                        .map { (distance, timeMs) -> distance to timeMs }
                }
        }
    }

    /** Called after a successful biometric check: remember this account for one-tap login. */
    fun enableFingerprint() {
        user?.let { container.sessionStore.rememberedUsername = it.username }
        fingerprintEnabled = container.sessionStore.rememberedUsername != null
    }

    fun disableFingerprint() {
        container.sessionStore.rememberedUsername = null
        fingerprintEnabled = false
    }

    /** Copies the picked image into app storage and saves its path on the profile. */
    fun savePhotoFromUri(uri: Uri) {
        val userId = user?.id ?: return
        viewModelScope.launch {
            try {
                val file = withContext(Dispatchers.IO) {
                    val dir = File(getApplication<Application>().filesDir, "profile").apply { mkdirs() }
                    val target = File(dir, "user_$userId.jpg")
                    val input = getApplication<Application>().contentResolver.openInputStream(uri)
                        ?: throw IllegalStateException("Cannot read selected image")
                    input.use { it.copyTo(target.outputStream()) }
                    target
                }
                updateProfile(photoPath = file.absolutePath)
            } catch (e: Exception) {
                error = e.message
            }
        }
    }

    fun updateDob(dob: String) {
        viewModelScope.launch { updateProfile(dob = dob) }
    }

    fun updateGender(gender: String) {
        viewModelScope.launch { updateProfile(gender = gender) }
    }

    /** Saves the current GPS fix as the default location (fallback when GPS is later unavailable). */
    fun saveLocationFromGps() {
        val current = user ?: return
        viewModelScope.launch {
            val location = locationHelper.lastKnownLocation()
                ?: run {
                    error = "No GPS fix available right now"
                    return@launch
                }
            updateLocation(location.first, location.second)
        }
    }

    /** Saves a manually entered coordinate as the default location. */
    fun saveLocationManual(latitudeText: String, longitudeText: String) {
        val lat = latitudeText.trim().toDoubleOrNull()
        val lng = longitudeText.trim().toDoubleOrNull()
        if (lat == null || lng == null || lat !in -90.0..90.0 || lng !in -180.0..180.0) {
            error = "Enter valid coordinates: latitude -90..90, longitude -180..180"
            return
        }
        viewModelScope.launch { updateLocation(lat, lng) }
    }

    fun clearLocation() {
        viewModelScope.launch { updateLocation(null, null) }
    }

    private suspend fun updateLocation(latitude: Double?, longitude: Double?) {
        val current = user ?: return
        container.authRepository.updateDefaultLocation(current.id, latitude, longitude)
            .onSuccess { updated ->
                container.session.value = updated
                user = updated
            }
            .onFailure { error = it.message }
    }

    private suspend fun updateProfile(photoPath: String? = null, dob: String? = null, gender: String? = null) {
        val current = user ?: return
        container.authRepository.updateProfile(
            userId = current.id,
            photoPath = photoPath ?: current.photoPath,
            dob = dob ?: current.dob,
            gender = gender ?: current.gender
        )
            .onSuccess { updated ->
                container.session.value = updated
                user = updated
            }
            .onFailure { error = it.message }
    }

    fun clearError() {
        error = null
    }

    fun showError(message: String) {
        error = message
    }
}
