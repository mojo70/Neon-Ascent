package com.neon.ascent.core.domain.notifications.brief

import com.neon.ascent.core.domain.alarm.AlarmRule
import com.neon.ascent.core.domain.glucose.GlucoseReading
import com.neon.ascent.core.domain.glucose.GlucoseSubject
import com.neon.ascent.core.domain.glucose.GlucoseSubjectType
import com.neon.ascent.core.domain.glucose.Trend
import com.neon.ascent.core.domain.notifications.models.BriefGlucoseClause
import com.neon.ascent.core.domain.notifications.models.GlucoseClauseTrigger
import java.util.Locale

/**
 * Isolated per-subject snapshot used to evaluate an optional deterministic glucose clause
 * for Neural Brief without mixing readings across subjects.
 */
data class GlucoseSubjectSnapshot(
    val subject: GlucoseSubject,
    val latestReading: GlucoseReading?,
    val isFollowerExpected: Boolean = false,
    val hasActiveAlarm: Boolean = false,
    val rule: AlarmRule? = null,
)

/**
 * Deterministically resolves at most one facts-first glucose clause for Neural Brief.
 *
 * Subject rules:
 * 1. Prefer [GlucoseSubjectType.SELF] whenever a SELF follower or fresh SELF reading is present.
 * 2. Otherwise evaluate [GlucoseSubjectType.OTHER] subjects independently and select at most one:
 *    active alarm first, then highest urgency, then most recent reading.
 * 3. Never mix or mention two subjects in one clause.
 */
object GlucoseClauseResolver {

    private const val MILLIS_PER_MINUTE = 60_000L
    private const val MINUTES_PER_HOUR = 60L
    private const val MINUTES_PER_DAY = 24L * MINUTES_PER_HOUR

    private val otherGlucoseClauseLineRegex = Regex("^.+['’]s? glucose\\b.*")

    fun resolve(
        snapshots: List<GlucoseSubjectSnapshot>,
        rule: AlarmRule = AlarmRule(),
        nowMillis: Long = System.currentTimeMillis(),
    ): BriefGlucoseClause? {
        if (snapshots.isEmpty()) return null

        val isolated = snapshots.map { snapshot ->
            val matchedReading = snapshot.latestReading?.takeIf { it.subjectId == snapshot.subject.id }
            snapshot.copy(latestReading = matchedReading)
        }

        // 1. Prefer SELF when a SELF follower or fresh SELF reading is present.
        val selfSnapshot = isolated.firstOrNull { snapshot ->
            val effectiveRule = snapshot.rule ?: rule
            snapshot.subject.type == GlucoseSubjectType.SELF &&
                isSelfPresent(snapshot, effectiveRule, nowMillis)
        }
        if (selfSnapshot != null) {
            return buildClause(selfSnapshot, selfSnapshot.rule ?: rule, nowMillis)
        }

        // 2. Otherwise pick a single OTHER subject: active alarm or most recent urgent reading.
        val otherCandidates = isolated
            .filter { it.subject.type == GlucoseSubjectType.OTHER }
            .mapNotNull { snapshot ->
                val effectiveRule = snapshot.rule ?: rule
                val clause = buildClause(snapshot, effectiveRule, nowMillis) ?: return@mapNotNull null
                OtherCandidate(
                    snapshot = snapshot,
                    clause = clause,
                    urgencyRank = urgencyRank(clause.trigger),
                    readingTimestamp = snapshot.latestReading?.timestamp ?: Long.MIN_VALUE,
                )
            }

        return otherCandidates
            .sortedWith(
                compareByDescending<OtherCandidate> { it.snapshot.hasActiveAlarm }
                    .thenByDescending { it.urgencyRank }
                    .thenByDescending { it.readingTimestamp }
                    .thenBy { it.snapshot.subject.resolvedDisplayName.lowercase(Locale.US) }
                    .thenBy { it.snapshot.subject.id }
            )
            .firstOrNull()
            ?.clause
    }

    /**
     * Strips any previously persisted glucose clause lines from [text] so DECK can render
     * a single live clause inside `NeuralBriefCard` without duplication.
     */
    fun stripGlucoseClauseLines(text: String): String {
        if (text.isBlank()) return text
        return text
            .lines()
            .filterNot { isGlucoseClauseLine(it) }
            .joinToString("\n")
            .trim()
    }

    fun isGlucoseClauseLine(line: String): Boolean {
        val trimmed = line.trim()
        if (trimmed.isEmpty()) return false
        return trimmed.startsWith("Glucose ") ||
            trimmed.startsWith("No glucose data") ||
            otherGlucoseClauseLineRegex.matches(trimmed)
    }

    private fun isSelfPresent(
        snapshot: GlucoseSubjectSnapshot,
        rule: AlarmRule,
        nowMillis: Long,
    ): Boolean {
        if (snapshot.isFollowerExpected || snapshot.hasActiveAlarm) return true
        val reading = snapshot.latestReading ?: return false
        return !isBeyondTimeout(reading, rule, nowMillis)
    }

    private fun isBeyondTimeout(
        reading: GlucoseReading,
        rule: AlarmRule,
        nowMillis: Long,
    ): Boolean {
        val timeoutMillis = rule.noDataTimeoutMinutes.coerceAtLeast(1) * MILLIS_PER_MINUTE
        return (nowMillis - reading.timestamp) > timeoutMillis
    }

    private fun buildClause(
        snapshot: GlucoseSubjectSnapshot,
        rule: AlarmRule,
        nowMillis: Long,
    ): BriefGlucoseClause? {
        val reading = snapshot.latestReading
        val staleOrMissing = reading == null || isBeyondTimeout(reading, rule, nowMillis)

        if (staleOrMissing) {
            if (!snapshot.isFollowerExpected) return null
            val elapsedMinutes = reading?.let {
                ((nowMillis - it.timestamp).coerceAtLeast(0L)) / MILLIS_PER_MINUTE
            }
            val (cardText, shadeText) = formatNoDataClause(
                subject = snapshot.subject,
                elapsedMinutes = elapsedMinutes,
            )
            return BriefGlucoseClause(
                subjectId = snapshot.subject.id,
                subjectType = snapshot.subject.type,
                subjectDisplayName = snapshot.subject.resolvedDisplayName,
                trigger = GlucoseClauseTrigger.NO_DATA,
                cardClauseText = cardText,
                shadeClauseText = shadeText,
                readingValue = null,
                trend = Trend.None,
                noDataMinutes = elapsedMinutes,
            )
        }

        val trigger = when {
            reading.value <= rule.urgentLowThreshold -> GlucoseClauseTrigger.URGENT_LOW
            reading.value <= rule.lowThreshold -> GlucoseClauseTrigger.LOW
            reading.value >= rule.highThreshold -> GlucoseClauseTrigger.HIGH
            reading.trend == Trend.DoubleDown -> GlucoseClauseTrigger.RAPID_FALL
            reading.trend == Trend.DoubleUp -> GlucoseClauseTrigger.RAPID_RISE
            else -> return null
        }

        val (cardText, shadeText) = formatReadingClause(
            subject = snapshot.subject,
            reading = reading,
            trigger = trigger,
        )

        return BriefGlucoseClause(
            subjectId = snapshot.subject.id,
            subjectType = snapshot.subject.type,
            subjectDisplayName = snapshot.subject.resolvedDisplayName,
            trigger = trigger,
            cardClauseText = cardText,
            shadeClauseText = shadeText,
            readingValue = reading.value,
            trend = reading.trend,
            noDataMinutes = null,
        )
    }

    private fun formatReadingClause(
        subject: GlucoseSubject,
        reading: GlucoseReading,
        trigger: GlucoseClauseTrigger,
    ): Pair<String, String> {
        val prefix = subjectGlucosePrefix(subject)
        val value = reading.value
        val arrow = reading.trend.arrow

        return when (trigger) {
            GlucoseClauseTrigger.URGENT_LOW -> {
                val card = if (arrow.isNotEmpty()) {
                    "$prefix $value $arrow urgent low"
                } else {
                    "$prefix $value mg/dL urgent low"
                }
                val shade = "$prefix $value urgent low"
                card to shade
            }

            GlucoseClauseTrigger.LOW -> {
                val card = if (arrow.isNotEmpty()) {
                    "$prefix $value $arrow low"
                } else {
                    "$prefix $value mg/dL low"
                }
                val shade = if (arrow.isNotEmpty()) {
                    "$prefix $value $arrow"
                } else {
                    "$prefix $value low"
                }
                card to shade
            }

            GlucoseClauseTrigger.HIGH -> {
                val card = if (arrow.isNotEmpty()) {
                    "$prefix $value $arrow high"
                } else {
                    "$prefix $value mg/dL high"
                }
                val shade = if (arrow.isNotEmpty()) {
                    "$prefix $value $arrow"
                } else {
                    "$prefix $value high"
                }
                card to shade
            }

            GlucoseClauseTrigger.RAPID_FALL -> {
                val card = "$prefix $value ${Trend.DoubleDown.arrow} falling fast"
                val shade = "$prefix $value ${Trend.DoubleDown.arrow}"
                card to shade
            }

            GlucoseClauseTrigger.RAPID_RISE -> {
                val card = "$prefix $value ${Trend.DoubleUp.arrow} rising fast"
                val shade = "$prefix $value ${Trend.DoubleUp.arrow}"
                card to shade
            }

            GlucoseClauseTrigger.NO_DATA -> formatNoDataClause(subject, null)
        }
    }

    private fun formatNoDataClause(
        subject: GlucoseSubject,
        elapsedMinutes: Long?,
    ): Pair<String, String> {
        val duration = elapsedMinutes?.let(::formatElapsedDuration)
        return when (subject.type) {
            GlucoseSubjectType.SELF -> {
                if (duration != null) {
                    "No glucose data for $duration" to "No glucose data $duration"
                } else {
                    "No glucose data available" to "No glucose data"
                }
            }

            GlucoseSubjectType.OTHER -> {
                val prefix = subjectGlucosePrefix(subject)
                if (duration != null) {
                    "$prefix: no data for $duration" to "$prefix: no data $duration"
                } else {
                    "$prefix: no data available" to "$prefix: no data"
                }
            }
        }
    }

    private fun subjectGlucosePrefix(subject: GlucoseSubject): String = when (subject.type) {
        GlucoseSubjectType.SELF -> "Glucose"
        GlucoseSubjectType.OTHER -> "${possessive(subject.resolvedDisplayName)} glucose"
    }

    private fun possessive(displayName: String): String {
        val clean = displayName.trim()
        return if (clean.endsWith("s", ignoreCase = true)) "$clean'" else "$clean's"
    }

    private fun formatElapsedDuration(totalMinutes: Long): String {
        val clamped = totalMinutes.coerceAtLeast(1L)
        return when {
            clamped < MINUTES_PER_HOUR -> "$clamped min"
            clamped < MINUTES_PER_DAY -> {
                val hours = clamped / MINUTES_PER_HOUR
                val remMinutes = clamped % MINUTES_PER_HOUR
                if (remMinutes == 0L) "${hours}h" else "${hours}h ${remMinutes}m"
            }

            else -> "${clamped / MINUTES_PER_DAY}d"
        }
    }

    private fun urgencyRank(trigger: GlucoseClauseTrigger): Int = when (trigger) {
        GlucoseClauseTrigger.URGENT_LOW -> 6
        GlucoseClauseTrigger.LOW -> 5
        GlucoseClauseTrigger.RAPID_FALL -> 4
        GlucoseClauseTrigger.HIGH -> 3
        GlucoseClauseTrigger.RAPID_RISE -> 2
        GlucoseClauseTrigger.NO_DATA -> 1
    }

    private data class OtherCandidate(
        val snapshot: GlucoseSubjectSnapshot,
        val clause: BriefGlucoseClause,
        val urgencyRank: Int,
        val readingTimestamp: Long,
    )
}
