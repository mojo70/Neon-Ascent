package com.neon.ascent.core.data.glucose

import androidx.room.Dao
import androidx.room.Insert
import androidx.room.OnConflictStrategy
import androidx.room.Query
import kotlinx.coroutines.flow.Flow

@Dao
interface GlucoseDao {

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun insert(reading: GlucoseReadingEntity)

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun insertAll(readings: List<GlucoseReadingEntity>)

    @Query("SELECT * FROM glucose_readings ORDER BY timestamp DESC LIMIT 1")
    fun getLatest(): Flow<GlucoseReadingEntity?>

    @Query("SELECT * FROM glucose_readings WHERE timestamp >= :timestamp ORDER BY timestamp DESC")
    fun getSince(timestamp: Long): Flow<List<GlucoseReadingEntity>>

    @Query("DELETE FROM glucose_readings WHERE timestamp < :timestamp")
    suspend fun deleteOlderThan(timestamp: Long)
}
