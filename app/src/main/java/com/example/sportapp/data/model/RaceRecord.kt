package com.example.sportapp.data.model

data class RaceRecord(
    val id: Long = 0,
    val distanceMeters: Int,
    val timeMs: Long,
    val timestamp: Long,
    val photoPath: String? = null,
    val latitude: Double? = null,
    val longitude: Double? = null,
    val recordType: RecordType = RecordType.MANUAL
)
