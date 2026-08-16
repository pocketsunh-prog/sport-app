package com.example.sportapp.data.repository

import com.example.sportapp.data.UserDao
import com.example.sportapp.data.UserEntity
import com.example.sportapp.data.model.User
import java.security.MessageDigest
import java.security.SecureRandom

/**
 * Local account store: salted SHA-256 password hashes. Offline only; suitable
 * for a demo app, not a production backend.
 */
class AuthRepository(private val dao: UserDao) {

    suspend fun register(username: String, password: String): Result<User> {
        val name = username.trim()
        if (name.length < 3) return Result.failure(IllegalArgumentException("Username must be at least 3 characters"))
        if (password.length < 4) return Result.failure(IllegalArgumentException("Password must be at least 4 characters"))
        if (dao.findByUsername(name) != null) {
            return Result.failure(IllegalArgumentException("Username already taken"))
        }
        val salt = randomSalt()
        val hash = hash(password, salt)
        val id = dao.insert(
            UserEntity(id = 0, username = name, passwordHash = hash, salt = salt, createdAt = System.currentTimeMillis())
        )
        return Result.success(User(id = id, username = name))
    }

    suspend fun login(username: String, password: String): Result<User> {
        val name = username.trim()
        val user = dao.findByUsername(name)
            ?: return Result.failure(IllegalArgumentException("User not found"))
        if (user.passwordHash != hash(password, user.salt)) {
            return Result.failure(IllegalArgumentException("Incorrect password"))
        }
        return Result.success(user.toDomain())
    }

    /** Login without a password, for biometric authentication: the user's identity was already verified. */
    suspend fun loginRemembered(username: String): Result<User> {
        val user = dao.findByUsername(username.trim())
            ?: return Result.failure(IllegalArgumentException("User not found"))
        return Result.success(user.toDomain())
    }

    suspend fun getUser(userId: Long): Result<User> {
        val user = dao.findById(userId)
            ?: return Result.failure(IllegalArgumentException("User not found"))
        return Result.success(user.toDomain())
    }

    /** Updates the user profile (photo, date of birth, gender) and returns the fresh user. */
    suspend fun updateProfile(userId: Long, photoPath: String?, dob: String?, gender: String?): Result<User> {
        dao.updateProfile(userId, photoPath, dob, gender)
        return getUser(userId)
    }

    /** Saves a fallback location (used when GPS is unavailable) and returns the fresh user. */
    suspend fun updateDefaultLocation(userId: Long, latitude: Double?, longitude: Double?): Result<User> {
        dao.updateLocation(userId, latitude, longitude)
        return getUser(userId)
    }

    private fun randomSalt(): String {
        val bytes = ByteArray(16)
        SecureRandom().nextBytes(bytes)
        return bytes.joinToString("") { "%02x".format(it) }
    }

    private fun hash(password: String, salt: String): String {
        val digest = MessageDigest.getInstance("SHA-256").digest((salt + password).toByteArray())
        return digest.joinToString("") { "%02x".format(it) }
    }
}
