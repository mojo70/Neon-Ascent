package com.neon.ascent.core.domain.workout.importer

import com.neon.ascent.core.domain.workout.models.SessionSource
import com.neon.ascent.core.domain.workout.models.SetLog
import com.neon.ascent.core.domain.workout.models.WorkoutLog
import java.time.ZoneId

/**
 * Resolves same-day lift collisions between NATIVE Neon Ascent sessions and
 * imported HEAVY sessions when building exercise strength curves.
 */
object StrengthCurveSourceFilter {

    /**
     * When [preferNativeOverHeavy] is true and both [SessionSource.NATIVE] and
     * [SessionSource.HEAVY] logs exist for the same lift on the same calendar day,
     * drops the [SessionSource.HEAVY] logs for that day so strength curves favor
     * native full-fidelity logs. Days with only HEAVY or only NATIVE logs are kept.
     */
    fun filterLogsPreferringNative(
        logs: List<Pair<WorkoutLog, List<SetLog>>>,
        sessionSourcesById: Map<String, SessionSource>,
        preferNativeOverHeavy: Boolean,
        zoneId: ZoneId = ZoneId.systemDefault()
    ): List<Pair<WorkoutLog, List<SetLog>>> {
        if (!preferNativeOverHeavy || logs.isEmpty()) return logs

        val nativeDates = logs.mapNotNull { (log, sets) ->
            val source = sessionSourcesById[log.sessionId] ?: SessionSource.NATIVE
            if (source == SessionSource.NATIVE) {
                sets.firstOrNull()?.timestamp?.atZone(zoneId)?.toLocalDate()
            } else {
                null
            }
        }.toSet()

        if (nativeDates.isEmpty()) return logs

        return logs.filter { (log, sets) ->
            val source = sessionSourcesById[log.sessionId] ?: SessionSource.NATIVE
            if (source != SessionSource.HEAVY) {
                true
            } else {
                val date = sets.firstOrNull()?.timestamp?.atZone(zoneId)?.toLocalDate()
                date == null || date !in nativeDates
            }
        }
    }
}
