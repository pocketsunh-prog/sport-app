package com.example.sportapp.data

import androidx.room.Entity
import androidx.room.PrimaryKey
import com.example.sportapp.data.model.RaceRecord
import com.example.sportapp.data.model.RecordType

@Entity(tableName = "race_records")
data class RaceRecordEntity(
    @PrimaryKey(autoGenerate = true) val id: Long = 0,
    val userId: Long,
    val distanceMeters: Int,
    val timeMs: Long,
    val timestamp: Long,
    val photoPath: String? = null,
    val latitude: Double? = null,
    val longitude: Double? = null,
    val recordType: String = RecordType.MANUAL.name
) {
    fun toDomain() = RaceRecord(
        id = id,
        distanceMeters = distanceMeters,
        timeMs = timeMs,
        timestamp = timestamp,
        photoPath = photoPath,
        latitude = latitude,
        longitude = longitude,
        recordType = RecordType.valueOf(recordType)
    )
}
