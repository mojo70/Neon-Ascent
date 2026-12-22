package com.neon.ascent.feature.glucose.ui.components

import androidx.compose.ui.graphics.Color
import com.neon.ascent.core.common.NeonGreen
import com.neon.ascent.core.common.NeonRed
import com.neon.ascent.core.common.NeonThemeData
import com.neon.ascent.core.common.NeonYellow
import com.neon.ascent.core.common.VisualMode
import com.neon.ascent.core.domain.alarm.AlarmRule
import com.neon.ascent.core.domain.glucose.GlucoseReading
import com.neon.ascent.core.domain.glucose.Trend
import java.time.Instant
import java.time.ZoneId
import java.time.format.DateTimeFormatter

private const val NEAR_THRESHOLD_MARGIN_MG_DL = 15
private const val MILLIS_PER_MINUTE = 60_000L
private const val MINUTES_PER_HOUR = 60L
private const val HOURS_PER_DAY = 24L
private val CLOCK_TIME_FORMATTER: DateTimeFormatter = DateTimeFormatter.ofPattern("h:mm a")

/**
 * Visual range band for a glucose reading relative to an [AlarmRule].
 */
enum class GlucoseZone {
    NO_DATA,
    IN_RANGE,
    NEAR_THRESHOLD,
    OUT_OF_RANGE,
}

/**
 * Classifies a glucose value in mg/dL against [rule]:
 * - [GlucoseZone.OUT_OF_RANGE] when `<= lowThreshold` or `>= highThreshold`
 * - [GlucoseZone.NEAR_THRESHOLD] when within the warning buffer inside either threshold
 * - [GlucoseZone.IN_RANGE] otherwise
 */
internal fun classifyGlucoseZone(
    value: Int,
    rule: AlarmRule,
): GlucoseZone {
    if (value <= rule.lowThreshold || value >= rule.highThreshold) {
        return GlucoseZone.OUT_OF_RANGE
    }

    val span = (rule.highThreshold - rule.lowThreshold).coerceAtLeast(0)
    val margin = minOf(NEAR_THRESHOLD_MARGIN_MG_DL, span / 4)
    if (margin > 0 && (value <= rule.lowThreshold + margin || value >= rule.highThreshold - margin)) {
        return GlucoseZone.NEAR_THRESHOLD
    }

    return GlucoseZone.IN_RANGE
}

/**
 * Resolves a human-readable status label for [reading] against [rule].
 */
internal fun statusLabelFor(
    reading: GlucoseReading?,
    rule: AlarmRule,
): String {
    if (reading == null) return "NO DATA"
    return when {
        reading.value <= rule.urgentLowThreshold -> "URGENT LOW"
        reading.value <= rule.lowThreshold -> "LOW"
        reading.value >= rule.highThreshold -> "HIGH"
        classifyGlucoseZone(reading.value, rule) == GlucoseZone.NEAR_THRESHOLD -> "NEAR LIMIT"
        else -> "IN RANGE"
    }
}

/**
 * Spoken accessibility description for a glucose [Trend] arrow.
 */
internal fun trendAccessibilityDescription(trend: Trend): String = when (trend) {
    Trend.Flat -> "Steady"
    Trend.FortyFiveUp -> "Rising slightly"
    Trend.Up -> "Rising"
    Trend.DoubleUp -> "Rising rapidly"
    Trend.FortyFiveDown -> "Falling slightly"
    Trend.Down -> "Falling"
    Trend.DoubleDown -> "Falling rapidly"
    Trend.None -> "Unknown trend"
}

/**
 * Returns `true` when [reading] is older than [AlarmRule.noDataTimeoutMinutes].
 */
internal fun isReadingStale(
    reading: GlucoseReading,
    rule: AlarmRule,
    nowMillis: Long,
): Boolean {
    val timeoutMillis = rule.noDataTimeoutMinutes.coerceAtLeast(1) * MILLIS_PER_MINUTE
    return (nowMillis - reading.timestamp) > timeoutMillis
}

/**
 * Formats reading age as a concise relative string (e.g. `"Just now"`, `"2 min ago"`, `"1h 15m ago"`).
 */
internal fun formatReadingAge(
    timestampMillis: Long,
    nowMillis: Long,
): String {
    val elapsedMillis = (nowMillis - timestampMillis).coerceAtLeast(0L)
    val totalMinutes = elapsedMillis / MILLIS_PER_MINUTE
    return when {
        totalMinutes < 1L -> "Just now"
        totalMinutes < MINUTES_PER_HOUR -> "$totalMinutes min ago"
        totalMinutes < HOURS_PER_DAY * MINUTES_PER_HOUR -> {
            val hours = totalMinutes / MINUTES_PER_HOUR
            val remMinutes = totalMinutes % MINUTES_PER_HOUR
            if (remMinutes == 0L) "${hours}h ago" else "${hours}h ${remMinutes}m ago"
        }

        else -> "${totalMinutes / (HOURS_PER_DAY * MINUTES_PER_HOUR)}d ago"
    }
}

/**
 * Formats a "Last updated" clock timestamp (e.g. `"Last updated 11:46 AM"` or `"Last updated: Never"`).
 */
internal fun formatLastUpdatedTimestamp(
    epochMillis: Long?,
    zoneId: ZoneId = ZoneId.systemDefault(),
): String {
    if (epochMillis == null) return "Last updated: Never"
    val formatted = CLOCK_TIME_FORMATTER.format(Instant.ofEpochMilli(epochMillis).atZone(zoneId))
    return "Last updated $formatted"
}

/**
 * Formats the last successful poll time as a glanceable relative string:
 * - Healthy poll: `"Updated just now"` or `"Updated 2 min ago"`
 * - Degraded / Share unreachable: `"Last success 18 min ago"` or `"No successful poll yet"`
 */
internal fun formatLastSuccessfulPoll(
    lastSuccessfulPollMillis: Long?,
    fallbackUpdatedMillis: Long?,
    nowMillis: Long,
    isShareUnreachable: Boolean,
): String {
    if (isShareUnreachable) {
        if (lastSuccessfulPollMillis == null) return "No successful poll yet"
        val age = formatReadingAge(lastSuccessfulPollMillis, nowMillis)
        return if (age == "Just now") "Last success just now" else "Last success $age"
    }

    val effectiveMillis = lastSuccessfulPollMillis ?: fallbackUpdatedMillis ?: return "Not synced yet"
    val age = formatReadingAge(effectiveMillis, nowMillis)
    return if (age == "Just now") "Updated just now" else "Updated $age"
}

/**
 * Maps a [GlucoseZone] to a mode-aware, high-contrast color across CYBER, STEVE, and PILOT themes.
 */
internal fun glucoseZoneColor(
    zone: GlucoseZone,
    theme: NeonThemeData,
): Color {
    return when (theme.mode) {
        VisualMode.STEVE -> when (zone) {
            GlucoseZone.IN_RANGE -> Color(0xFF136B44)
            GlucoseZone.NEAR_THRESHOLD -> Color(0xFF7D4B00)
            GlucoseZone.OUT_OF_RANGE -> Color(0xFFB71C1C)
            GlucoseZone.NO_DATA -> theme.inkMuted
        }
        VisualMode.PILOT -> when (zone) {
            GlucoseZone.IN_RANGE -> Color(0xFF66BB6A)
            GlucoseZone.NEAR_THRESHOLD -> Color(0xFFFFB300)
            GlucoseZone.OUT_OF_RANGE -> theme.ink
            GlucoseZone.NO_DATA -> theme.inkMuted
        }
        VisualMode.CYBER -> when (zone) {
            GlucoseZone.IN_RANGE -> NeonGreen
            GlucoseZone.NEAR_THRESHOLD -> NeonYellow
            GlucoseZone.OUT_OF_RANGE -> NeonRed
            GlucoseZone.NO_DATA -> theme.inkMuted
        }
    }
}
