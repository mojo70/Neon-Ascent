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

    @Query("SELECT * FROM glucose_readings WHERE subjectId = :subjectId ORDER BY timestamp DESC LIMIT 1")
    fun getLatestForSubject(subjectId: String): Flow<GlucoseReadingEntity?>

    @Query("SELECT * FROM glucose_readings WHERE timestamp >= :timestamp ORDER BY timestamp DESC")
    fun getSince(timestamp: Long): Flow<List<GlucoseReadingEntity>>

    @Query("SELECT * FROM glucose_readings WHERE subjectId = :subjectId AND timestamp >= :timestamp ORDER BY timestamp DESC")
    fun getSinceForSubject(subjectId: String, timestamp: Long): Flow<List<GlucoseReadingEntity>>

    @Query("DELETE FROM glucose_readings WHERE timestamp < :timestamp")
    suspend fun deleteOlderThan(timestamp: Long)

    @Query("DELETE FROM glucose_readings WHERE subjectId = :subjectId AND timestamp < :timestamp")
    suspend fun deleteOlderThanForSubject(subjectId: String, timestamp: Long)

    @Query("SELECT * FROM glucose_readings ORDER BY subjectId ASC, timestamp DESC")
    suspend fun getAllReadings(): List<GlucoseReadingEntity>

    @Query("DELETE FROM glucose_readings")
    suspend fun clearAllReadings()

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun upsertSubject(subject: GlucoseSubjectEntity)

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun upsertSubjects(subjects: List<GlucoseSubjectEntity>)

    @Query("SELECT * FROM glucose_subjects ORDER BY CASE WHEN type = 'SELF' THEN 0 ELSE 1 END, displayName ASC")
    fun observeSubjects(): Flow<List<GlucoseSubjectEntity>>

    @Query("SELECT * FROM glucose_subjects ORDER BY CASE WHEN type = 'SELF' THEN 0 ELSE 1 END, displayName ASC")
    suspend fun getAllSubjects(): List<GlucoseSubjectEntity>

    @Query("DELETE FROM glucose_subjects")
    suspend fun clearAllSubjects()
}
