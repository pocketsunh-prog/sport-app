package com.example.sportapp.data

import androidx.room.Entity
import androidx.room.Index
import androidx.room.PrimaryKey
import com.example.sportapp.data.model.User

@Entity(tableName = "users", indices = [Index(value = ["username"], unique = true)])
data class UserEntity(
    @PrimaryKey(autoGenerate = true) val id: Long = 0,
    val username: String,
    val passwordHash: String,
    val salt: String,
    val createdAt: Long,
    val photoPath: String? = null,
    val dob: String? = null,
    val gender: String? = null,
    val defaultLatitude: Double? = null,
    val defaultLongitude: Double? = null
) {
    fun toDomain() = User(
        id = id,
        username = username,
        photoPath = photoPath,
        dob = dob,
        gender = gender,
        defaultLatitude = defaultLatitude,
        defaultLongitude = defaultLongitude
    )
}
