package com.neon.ascent.feature.codex.ui

import com.neon.ascent.core.domain.glucose.GlucoseAccount
import com.neon.ascent.core.domain.glucose.GlucoseDataSource
import com.neon.ascent.core.domain.glucose.GlucoseReading
import com.neon.ascent.core.domain.glucose.GlucoseSubject
import com.neon.ascent.core.domain.glucose.GlucoseSubjectType
import java.time.Instant
import java.time.LocalDate
import java.time.ZoneId
import java.time.format.DateTimeFormatter
import java.time.temporal.ChronoUnit
import kotlin.math.abs
import kotlin.math.roundToInt

/**
 * Aggregated daily glucose point for the read-only Codex VITALS historical series.
 * All values remain in mg/dL and belong to a single [GlucoseSubject].
 */
data class GlucoseArchivePoint(
    val date: LocalDate,
    val averageMgDl: Double,
    val minMgDl: Int,
    val maxMgDl: Int,
    val latestMgDl: Int,
    val latestTimestampMillis: Long,
    val readingCount: Int,
    val sources: Set<GlucoseDataSource>
) {
    fun toVitalsPoint(): VitalsPoint = VitalsPoint(
        date = date,
        value = averageMgDl
    )
}

/**
 * Read-only historical glucose archive state derived directly from
 * [com.neon.ascent.core.domain.glucose.GlucoseRepository] for a single [subject].
 */
data class GlucoseCodexArchiveState(
    val subject: GlucoseSubject = GlucoseSubject.self(),
    val points: List<GlucoseArchivePoint> = emptyList(),
    val vitalsPoints: List<VitalsPoint> = emptyList(),
    val latestReading: GlucoseReading? = null,
    val totalReadings: Int = 0,
    val sourcesPresent: Set<GlucoseDataSource> = emptySet()
) {
    val isEmpty: Boolean
        get() = points.isEmpty()
}

/**
 * Y-axis bounds (min, mid, max) in mg/dL for the Codex glucose archive chart.
 */
data class GlucoseYAxisBounds(
    val minY: Double,
    val midY: Double,
    val maxY: Double
) {
    val rangeY: Double
        get() = (maxY - minY).coerceAtLeast(1.0)
}

/**
 * Recency window (24 hours) within which the most recent glucose archive point is highlighted
 * as current on the Codex VITALS timeline.
 */
const val GLUCOSE_RECENT_POINT_WINDOW_MILLIS: Long = 24L * 60L * 60L * 1000L

private const val FUTURE_CLOCK_SKEW_MILLIS: Long = 5L * 60L * 1000L
private const val MIN_Y_AXIS_PADDING_MG_DL: Double = 5.0
private val GLUCOSE_SELECTION_DATE_FORMATTER: DateTimeFormatter =
    DateTimeFormatter.ofPattern("EEE, MMM d")

/**
 * Builds the canonical Codex glucose subject selector list fed by configured [accounts]
 * while preserving any historical [archiveSubjects] that still have archived readings.
 *
 * Configured accounts take precedence for display names so renames in Settings immediately
 * propagate to Codex without duplicating or mixing subjects.
 */
fun resolveCodexGlucoseSubjects(
    accounts: List<GlucoseAccount>,
    archiveSubjects: List<GlucoseSubject>,
): List<GlucoseSubject> {
    val byId = LinkedHashMap<String, GlucoseSubject>()
    archiveSubjects.forEach { subject ->
        byId[subject.id] = subject
    }
    accounts.sortedWith(GlucoseAccount.Comparator).forEach { account ->
        val subject = account.toGlucoseSubject()
        byId[subject.id] = subject
    }
    if (byId.isEmpty()) {
        return listOf(GlucoseSubject.self())
    }
    return byId.values.sortedWith(GlucoseSubject.Comparator)
}

/**
 * Resolves the active Codex glucose subject from [subjects].
 *
 * Keeps [currentSelectionId] if still present; otherwise defaults to `SELF` ("You") when present,
 * falling back to the first known subject or [GlucoseSubject.self].
 */
fun resolveSelectedGlucoseSubject(
    subjects: List<GlucoseSubject>,
    currentSelectionId: String? = null
): GlucoseSubject {
    if (subjects.isEmpty()) return GlucoseSubject.self()
    if (!currentSelectionId.isNullOrBlank()) {
        subjects.firstOrNull { it.id == currentSelectionId }?.let { return it }
    }
    return subjects.firstOrNull { it.type == GlucoseSubjectType.SELF } ?: subjects.first()
}

/**
 * Maps raw historical [GlucoseReading] entries (both Dexcom Share and Nightscout-mapped)
 * within `[startMillis, endMillis)` for a single [subject] into chronological daily archive
 * points in mg/dL. Readings belonging to any other subject are strictly excluded so two
 * subjects are never mixed, averaged, or plotted together.
 */
fun buildGlucoseCodexArchive(
    readings: List<GlucoseReading>,
    startMillis: Long,
    endMillis: Long,
    subject: GlucoseSubject = GlucoseSubject.self(),
    zone: ZoneId = ZoneId.systemDefault()
): GlucoseCodexArchiveState {
    val inWindow = readings.filter { reading ->
        reading.subjectId == subject.id &&
            reading.value > 0 &&
            reading.timestamp >= startMillis &&
            reading.timestamp < endMillis
    }
    if (inWindow.isEmpty()) {
        return GlucoseCodexArchiveState(subject = subject)
    }

    val archivePoints = inWindow
        .groupBy { reading ->
            Instant.ofEpochMilli(reading.timestamp).atZone(zone).toLocalDate()
        }
        .toSortedMap()
        .map { (date, dayReadings) ->
            val latest = dayReadings.maxBy { it.timestamp }
            GlucoseArchivePoint(
                date = date,
                averageMgDl = dayReadings.map { it.value }.average(),
                minMgDl = dayReadings.minOf { it.value },
                maxMgDl = dayReadings.maxOf { it.value },
                latestMgDl = latest.value,
                latestTimestampMillis = latest.timestamp,
                readingCount = dayReadings.size,
                sources = dayReadings.mapTo(LinkedHashSet()) { it.source }
            )
        }

    return GlucoseCodexArchiveState(
        subject = subject,
        points = archivePoints,
        vitalsPoints = archivePoints.map { it.toVitalsPoint() },
        latestReading = inWindow.maxByOrNull { it.timestamp },
        totalReadings = inWindow.size,
        sourcesPresent = inWindow.mapTo(LinkedHashSet()) { it.source }
    )
}

/**
 * Returns true when the archive's most recent reading is within [recencyWindowMillis] of
 * [nowMillis], indicating the latest point on the chart should be highlighted as current.
 */
fun shouldHighlightCurrentGlucosePoint(
    archive: GlucoseCodexArchiveState,
    nowMillis: Long = System.currentTimeMillis(),
    recencyWindowMillis: Long = GLUCOSE_RECENT_POINT_WINDOW_MILLIS
): Boolean {
    if (archive.isEmpty) return false
    val latestTimestamp = archive.latestReading?.timestamp
        ?: archive.points.lastOrNull()?.latestTimestampMillis
        ?: return false
    return latestTimestamp >= (nowMillis - recencyWindowMillis) &&
        latestTimestamp <= (nowMillis + FUTURE_CLOCK_SKEW_MILLIS)
}

/**
 * Returns a subtle Nightscout provenance label when Nightscout supplied readings for the
 * active selection or series, or `null` when readings are exclusively from primary Dexcom Share.
 */
fun resolveGlucoseSourceBadge(
    archive: GlucoseCodexArchiveState,
    selectedPoint: GlucoseArchivePoint? = null
): String? {
    if (selectedPoint != null) {
        return when {
            selectedPoint.sources == setOf(GlucoseDataSource.NIGHTSCOUT) -> "VIA NIGHTSCOUT"
            GlucoseDataSource.NIGHTSCOUT in selectedPoint.sources -> "INCL. NIGHTSCOUT"
            else -> null
        }
    }
    return when {
        archive.latestReading?.source == GlucoseDataSource.NIGHTSCOUT -> "VIA NIGHTSCOUT"
        GlucoseDataSource.NIGHTSCOUT in archive.sourcesPresent -> "INCL. NIGHTSCOUT"
        else -> null
    }
}

/**
 * Computes padded Y-axis bounds (min / mid / max) in mg/dL so ticks remain legible even
 * when historical values are tightly clustered or contain only a single point.
 */
fun computeGlucoseYAxisBounds(points: List<GlucoseArchivePoint>): GlucoseYAxisBounds {
    if (points.isEmpty()) {
        return GlucoseYAxisBounds(minY = 0.0, midY = 100.0, maxY = 200.0)
    }
    val rawMin = points.minOf { it.averageMgDl }
    val rawMax = points.maxOf { it.averageMgDl }
    val rawRange = rawMax - rawMin
    val padding = maxOf(rawRange * 0.08, MIN_Y_AXIS_PADDING_MG_DL)

    val minY = (rawMin - padding).coerceAtLeast(0.0)
    val maxY = rawMax + padding
    val midY = (minY + maxY) / 2.0
    return GlucoseYAxisBounds(minY = minY, midY = midY, maxY = maxY)
}

/**
 * Formats the read-only tap/drag selection callout for a single daily [GlucoseArchivePoint].
 * When [subject] is provided, prefixes the subject's display name so tapped values remain
 * unambiguously scoped to that subject.
 */
fun formatGlucosePointSelection(
    point: GlucoseArchivePoint,
    subject: GlucoseSubject? = null
): String {
    val dateStr = point.date.format(GLUCOSE_SELECTION_DATE_FORMATTER)
    val valueStr = "${point.averageMgDl.roundToInt()} mg/dL"
    val core = if (point.readingCount > 1 && point.minMgDl != point.maxMgDl) {
        "$dateStr: $valueStr avg (${point.minMgDl}-${point.maxMgDl})"
    } else {
        "$dateStr: $valueStr"
    }
    return if (subject != null) {
        "${subject.resolvedDisplayName} · $core"
    } else {
        core
    }
}

/**
 * Resolves the index of the nearest plotted [GlucoseArchivePoint] to a horizontal tap/drag
 * coordinate within `[plotLeft, plotLeft + plotWidth]`.
 */
fun findNearestGlucosePointIndex(
    points: List<GlucoseArchivePoint>,
    touchX: Float,
    plotLeft: Float,
    plotWidth: Float
): Int? {
    if (points.isEmpty()) return null
    if (points.size == 1) return 0
    val startDate = points.first().date
    val endDate = points.last().date
    val daysRange = ChronoUnit.DAYS.between(startDate, endDate).coerceAtLeast(1)
    val safeWidth = plotWidth.coerceAtLeast(1f)
    return points.indices.minByOrNull { index ->
        val dayOffset = ChronoUnit.DAYS.between(startDate, points[index].date).toFloat()
        val pointX = plotLeft + (dayOffset / daysRange) * safeWidth
        abs(pointX - touchX)
    }
}
