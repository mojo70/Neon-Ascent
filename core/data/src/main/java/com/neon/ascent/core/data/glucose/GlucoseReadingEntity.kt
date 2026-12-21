package com.neon.ascent.core.data.glucose

import androidx.room.Entity
import androidx.room.PrimaryKey
import com.neon.ascent.core.domain.glucose.GlucoseReading
import com.neon.ascent.core.domain.glucose.Trend

/**
 * Room persistence model for blood glucose readings.
 *
 * Keyed by [timestamp] (UTC epoch millis) so overlapping Dexcom Share polls
 * naturally deduplicate readings.
 */
@Entity(tableName = "glucose_readings")
data class GlucoseReadingEntity(
    @PrimaryKey val timestamp: Long,
    val value: Int,
    val trend: String,
    val rawDt: String? = null
)

fun GlucoseReadingEntity.toDomain(): GlucoseReading = GlucoseReading(
    value = value,
    timestamp = timestamp,
    trend = Trend.entries.firstOrNull { it.name == trend } ?: Trend.fromShareValue(trend),
    rawDt = rawDt
)

fun GlucoseReading.toEntity(): GlucoseReadingEntity = GlucoseReadingEntity(
    timestamp = timestamp,
    value = value,
    trend = trend.name,
    rawDt = rawDt
)
