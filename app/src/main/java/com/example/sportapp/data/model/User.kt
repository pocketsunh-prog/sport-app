package com.example.sportapp.data.model

data class User(
    val id: Long,
    val username: String,
    val photoPath: String? = null,
    val dob: String? = null,
    val gender: String? = null,
    val defaultLatitude: Double? = null,
    val defaultLongitude: Double? = null
)
