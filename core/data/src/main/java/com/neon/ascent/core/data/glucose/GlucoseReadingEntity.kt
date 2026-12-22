package com.neon.ascent.core.data.glucose

import androidx.room.Entity
import com.neon.ascent.core.domain.glucose.GlucoseDataSource
import com.neon.ascent.core.domain.glucose.GlucoseReading
import com.neon.ascent.core.domain.glucose.GlucoseSubject
import com.neon.ascent.core.domain.glucose.Trend

/**
 * Room persistence model for blood glucose readings.
 *
 * Keyed by composite `(subjectId, timestamp)` (UTC epoch millis) so overlapping CGM polls
 * naturally deduplicate per subject without ever mixing or overwriting readings across people.
 * Persists per-reading [source] (`SHARE` or `NIGHTSCOUT`) so historical provenance survives
 * cold process restarts.
 */
@Entity(
    tableName = "glucose_readings",
    primaryKeys = ["subjectId", "timestamp"]
)
data class GlucoseReadingEntity(
    val timestamp: Long,
    val value: Int,
    val trend: String,
    val rawDt: String? = null,
    val subjectId: String = GlucoseSubject.SELF_SUBJECT_ID,
    val source: String = GlucoseDataSource.SHARE.name
)

fun GlucoseReadingEntity.toDomain(): GlucoseReading = GlucoseReading(
    value = value,
    timestamp = timestamp,
    trend = Trend.entries.firstOrNull { it.name == trend } ?: Trend.fromShareValue(trend),
    rawDt = rawDt,
    source = GlucoseDataSource.entries.firstOrNull { it.name == source } ?: GlucoseDataSource.SHARE,
    subjectId = subjectId.ifBlank { GlucoseSubject.SELF_SUBJECT_ID }
)

fun GlucoseReading.toEntity(): GlucoseReadingEntity = GlucoseReadingEntity(
    timestamp = timestamp,
    value = value,
    trend = trend.name,
    rawDt = rawDt,
    subjectId = subjectId.ifBlank { GlucoseSubject.SELF_SUBJECT_ID },
    source = source.name
)
