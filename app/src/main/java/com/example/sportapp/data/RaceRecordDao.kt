package com.example.sportapp.data

import androidx.room.Dao
import androidx.room.Insert
import androidx.room.Query
import kotlinx.coroutines.flow.Flow

@Dao
interface RaceRecordDao {
    @Insert
    suspend fun insert(record: RaceRecordEntity): Long

    @Query("SELECT * FROM race_records WHERE userId = :userId ORDER BY timestamp ASC")
    fun observeByUser(userId: Long): Flow<List<RaceRecordEntity>>

    @Query("SELECT * FROM race_records WHERE userId = :userId")
    suspend fun getByUser(userId: Long): List<RaceRecordEntity>

    @Query("DELETE FROM race_records WHERE id = :id")
    suspend fun delete(id: Long)

    @Query("DELETE FROM race_records WHERE userId = :userId")
    suspend fun deleteByUser(userId: Long)
}
