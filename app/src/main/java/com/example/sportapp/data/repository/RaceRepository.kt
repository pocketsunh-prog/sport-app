package com.example.sportapp.data.repository

import com.example.sportapp.data.RaceRecordDao
import com.example.sportapp.data.RaceRecordEntity
import com.example.sportapp.data.model.RaceRecord
import com.example.sportapp.data.model.RecordType
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.map
import java.io.File

class RaceRepository(private val dao: RaceRecordDao) {

    suspend fun save(
        userId: Long,
        distanceMeters: Int,
        timeMs: Long,
        timestamp: Long = System.currentTimeMillis(),
        photoPath: String? = null,
        latitude: Double? = null,
        longitude: Double? = null,
        recordType: RecordType = RecordType.MANUAL
    ): Long =
        dao.insert(
            RaceRecordEntity(
                userId = userId,
                distanceMeters = distanceMeters,
                timeMs = timeMs,
                timestamp = timestamp,
                photoPath = photoPath,
                latitude = latitude,
                longitude = longitude,
                recordType = recordType.name
            )
        )

    fun observeByUser(userId: Long): Flow<List<RaceRecord>> =
        dao.observeByUser(userId).map { list -> list.map { it.toDomain() } }

    /** One-shot fetch of all records for a user (used for export). */
    suspend fun getByUser(userId: Long): List<RaceRecord> =
        dao.getByUser(userId).map { it.toDomain() }

    /** Deletes the record and its photo file (best effort). */
    suspend fun delete(record: RaceRecord) {
        dao.delete(record.id)
        record.photoPath?.let { runCatching { File(it).delete() } }
    }

    /** Deletes all records of the user and their photo files (best effort). */
    suspend fun deleteAll(userId: Long) {
        dao.getByUser(userId).forEach { entity ->
            entity.photoPath?.let { runCatching { File(it).delete() } }
        }
        dao.deleteByUser(userId)
    }
}
