package com.neon.ascent.core.domain.glucose

import com.neon.ascent.core.domain.alarm.AlarmReason
import com.neon.ascent.core.domain.alarm.AlarmState
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.flowOf

/**
 * Persists lightweight per-subject alarm snooze state shared across `FollowerService`,
 * `GlucoseViewModel`, `BriefFactsBuilder`, and DECK `DashboardViewModel`.
 *
 * Entries are strictly keyed by [GlucoseSubject.id] so snoozing one subject never suppresses
 * alarms or Neural Brief clauses for another subject.
 */
interface GlucoseAlarmSnoozeStore {
    /** Emits active per-subject snoozes keyed by `subjectId`. */
    fun observeSnoozedAlarms(): Flow<Map<String, AlarmState.Snoozed>> = flowOf(emptyMap())

    /** Persists a snooze state for [subjectId]. */
    suspend fun recordSnooze(subjectId: String, snooze: AlarmState.Snoozed) {}

    /** Clears any stored snooze state for [subjectId]. */
    suspend fun clearSnooze(subjectId: String) {}

    /** Removes any stored snooze entries whose `until` timestamp is at or before [nowMillis]. */
    suspend fun clearExpired(nowMillis: Long) {}
}

/**
 * Pure, dependency-free serializer for storing per-subject [AlarmState.Snoozed] maps in
 * DataStore preferences.
 */
object GlucoseAlarmSnoozeCodec {
    private const val FIELD_SEPARATOR = "\t"
    private const val ENTRY_SEPARATOR = "\n"

    fun encode(entries: Map<String, AlarmState.Snoozed>): String {
        if (entries.isEmpty()) return ""
        return entries.entries
            .sortedBy { it.key }
            .mapNotNull { (rawSubjectId, snooze) ->
                val cleanSubjectId = sanitizeSubjectId(rawSubjectId)
                if (cleanSubjectId.isBlank() || snooze.until <= 0L) {
                    null
                } else {
                    "$cleanSubjectId$FIELD_SEPARATOR${snooze.previousReason.name}$FIELD_SEPARATOR${snooze.until}"
                }
            }
            .joinToString(ENTRY_SEPARATOR)
    }

    fun decode(raw: String?): Map<String, AlarmState.Snoozed> {
        if (raw.isNullOrBlank()) return emptyMap()
        val result = LinkedHashMap<String, AlarmState.Snoozed>()
        raw.lineSequence().forEach { line ->
            if (line.isBlank()) return@forEach
            val parts = line.split(FIELD_SEPARATOR)
            if (parts.size != 3) return@forEach
            val subjectId = parts[0].trim()
            val reason = AlarmReason.entries.firstOrNull { it.name == parts[1].trim() }
            val until = parts[2].trim().toLongOrNull()
            if (subjectId.isNotBlank() && reason != null && until != null && until > 0L) {
                result[subjectId] = AlarmState.Snoozed(
                    until = until,
                    previousReason = reason,
                )
            }
        }
        return result
    }

    private fun sanitizeSubjectId(subjectId: String): String =
        subjectId.replace('\t', ' ').replace('\n', ' ').replace('\r', ' ').trim()
}
