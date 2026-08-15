package com.example.sportapp

import android.app.Application
import android.content.Context
import androidx.room.Room
import com.example.sportapp.data.AppDatabase
import com.example.sportapp.data.SessionStore
import com.example.sportapp.data.model.User
import com.example.sportapp.data.repository.AuthRepository
import com.example.sportapp.data.repository.RaceRepository
import kotlinx.coroutines.flow.MutableStateFlow

/** Application singleton holding shared repositories and the logged-in session. */
class SportApp : Application() {
    lateinit var container: AppContainer
        private set

    override fun onCreate() {
        super.onCreate()
        container = AppContainer(this)
    }
}

class AppContainer(context: Context) {
    private val db = Room.databaseBuilder(context, AppDatabase::class.java, "sport_db")
        .fallbackToDestructiveMigration()
        .build()

    val authRepository = AuthRepository(db.userDao())
    val raceRepository = RaceRepository(db.raceRecordDao())
    val sessionStore = SessionStore(context)

    /** Currently logged-in user; null means the auth screen is shown. */
    val session = MutableStateFlow<User?>(null)

    /** Restores the persisted session on app start (auto-login). */
    suspend fun restoreSession(): User? {
        val userId = sessionStore.loggedInUserId ?: return null
        return authRepository.getUser(userId).getOrNull()
    }
}
