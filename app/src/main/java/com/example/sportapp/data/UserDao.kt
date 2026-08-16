package com.example.sportapp.data

import androidx.room.Dao
import androidx.room.Insert
import androidx.room.Query

@Dao
interface UserDao {
    @Insert
    suspend fun insert(user: UserEntity): Long

    @Query("SELECT * FROM users WHERE username = :username LIMIT 1")
    suspend fun findByUsername(username: String): UserEntity?

    @Query("SELECT * FROM users WHERE id = :id LIMIT 1")
    suspend fun findById(id: Long): UserEntity?

    @Query("UPDATE users SET photoPath = :photoPath, dob = :dob, gender = :gender WHERE id = :id")
    suspend fun updateProfile(id: Long, photoPath: String?, dob: String?, gender: String?)

    @Query("UPDATE users SET defaultLatitude = :latitude, defaultLongitude = :longitude WHERE id = :id")
    suspend fun updateLocation(id: Long, latitude: Double?, longitude: Double?)
}
