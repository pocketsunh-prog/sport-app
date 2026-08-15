package com.example.sportapp.ui.auth

import android.app.Application
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.lifecycle.AndroidViewModel
import androidx.lifecycle.viewModelScope
import com.example.sportapp.SportApp
import kotlinx.coroutines.launch

class AuthViewModel(app: Application) : AndroidViewModel(app) {

    private val container = (app as SportApp).container

    var error by mutableStateOf<String?>(null)
        private set

    var isLoading by mutableStateOf(false)
        private set

    fun register(username: String, password: String) {
        if (isLoading) return
        isLoading = true
        error = null
        viewModelScope.launch {
            container.authRepository.register(username, password)
                .onSuccess {
                    container.session.value = it
                    container.sessionStore.rememberedUsername = it.username
                    container.sessionStore.loggedInUserId = it.id
                }
                .onFailure { error = it.message }
            isLoading = false
        }
    }

    fun login(username: String, password: String) {
        if (isLoading) return
        isLoading = true
        error = null
        viewModelScope.launch {
            container.authRepository.login(username, password)
                .onSuccess {
                    container.session.value = it
                    container.sessionStore.rememberedUsername = it.username
                    container.sessionStore.loggedInUserId = it.id
                }
                .onFailure { error = it.message }
            isLoading = false
        }
    }

    /** Login with the remembered account after a successful biometric check. */
    fun loginWithFingerprint() {
        val remembered = container.sessionStore.rememberedUsername
            ?: return
        if (isLoading) return
        isLoading = true
        error = null
        viewModelScope.launch {
            container.authRepository.loginRemembered(remembered)
                .onSuccess {
                    container.session.value = it
                    container.sessionStore.loggedInUserId = it.id
                }
                .onFailure { error = it.message }
            isLoading = false
        }
    }

    /** Clears the current session and the persistent auto-login, but keeps the remembered username for fingerprint login. */
    fun logout() {
        container.session.value = null
        container.sessionStore.loggedInUserId = null
    }

    val rememberedUsername: String?
        get() = container.sessionStore.rememberedUsername

    fun clearError() {
        error = null
    }

    fun showError(message: String) {
        error = message
    }
}
