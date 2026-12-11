package com.neon.ascent.core.domain.workout.importer

import com.neon.ascent.core.domain.repository.WorkoutRepository
import kotlinx.coroutines.flow.first
import java.time.Duration
import java.time.Instant
import java.time.ZoneId
import javax.inject.Inject
import javax.inject.Singleton

/**
 * Read-only overlap detector for Heavy CSV imports.
 *
 * Queries existing [com.neon.ascent.core.domain.workout.models.WorkoutSession] rows inside
 * the incoming file's date range (with a configurable timezone buffer) and partitions candidates
 * into non-overlapping, overlapping (with colliding existing session IDs), and already-imported
 * idempotent matches. Performs zero database writes.
 */
@Singleton
class HeavyOverlapDetector @Inject constructor(
    private val workoutRepository: WorkoutRepository
) {

    /**
     * Queries existing sessions within the incoming CSV date range (buffered for timezone shifts)
     * and returns a structured overlap analysis.
     */
    suspend fun detectOverlaps(
        parseResult: HeavyParseResult,
        zoneId: ZoneId = ZoneId.systemDefault(),
        timezoneBuffer: Duration = DEFAULT_TIMEZONE_BUFFER
    ): HeavyOverlapAnalysisResult {
        val window = computeQueryWindow(parseResult.sessions, timezoneBuffer)
            ?: return HeavyOverlapAnalysisResult(
                queryWindowStart = null,
                queryWindowEnd = null,
                summary = parseResult.summary,
                nonOverlappingCandidates = emptyList(),
                overlappingCandidates = emptyList(),
                alreadyImportedCandidates = emptyList()
            )

        val existingRows = workoutRepository.getSessionsBetween(window.first, window.second).first()
        val existingSnapshots = existingRows.map { (session, logs) ->
            ExistingSessionSnapshot(
                sessionId = session.id,
                date = session.date,
                titleOrProtocol = session.protocolDayType?.name ?: session.protocol.displayName,
                exerciseCount = logs.size,
                setCount = logs.sumOf { it.second.size },
                exerciseNames = logs.map { it.first.exerciseName },
                source = session.source
            )
        }

        return analyze(
            parseResult = parseResult,
            existingSessions = existingSnapshots,
            queryWindowStart = window.first,
            queryWindowEnd = window.second,
            zoneId = zoneId
        )
    }

    companion object {
        /** Buffer applied to both ends of the incoming date range to absorb timezone offsets. */
        val DEFAULT_TIMEZONE_BUFFER: Duration = Duration.ofHours(12)

        /** Window around a candidate's start/end time to catch cross-midnight or offset collisions. */
        val DEFAULT_TIME_WINDOW_MARGIN: Duration = Duration.ofHours(2)

        fun computeQueryWindow(
            candidates: List<HeavySessionCandidate>,
            timezoneBuffer: Duration = DEFAULT_TIMEZONE_BUFFER
        ): Pair<Instant, Instant>? {
            if (candidates.isEmpty()) return null
            val earliest = candidates.minOf { it.startTime }
            val latest = candidates.maxOf { candidate ->
                val end = candidate.endTime
                if (end != null && end.isAfter(candidate.startTime)) end else candidate.startTime
            }
            return earliest.minus(timezoneBuffer) to latest.plus(timezoneBuffer)
        }

        /**
         * Pure overlap classification suitable for direct unit testing and preview evaluation.
         */
        fun analyze(
            parseResult: HeavyParseResult,
            existingSessions: List<ExistingSessionSnapshot>,
            queryWindowStart: Instant? = computeQueryWindow(parseResult.sessions)?.first,
            queryWindowEnd: Instant? = computeQueryWindow(parseResult.sessions)?.second,
            zoneId: ZoneId = ZoneId.systemDefault(),
            timeWindowMargin: Duration = DEFAULT_TIME_WINDOW_MARGIN
        ): HeavyOverlapAnalysisResult {
            if (parseResult.sessions.isEmpty()) {
                return HeavyOverlapAnalysisResult(
                    queryWindowStart = queryWindowStart,
                    queryWindowEnd = queryWindowEnd,
                    summary = parseResult.summary,
                    nonOverlappingCandidates = emptyList(),
                    overlappingCandidates = emptyList(),
                    alreadyImportedCandidates = emptyList()
                )
            }

            val existingById = existingSessions.associateBy { it.sessionId }
            val nonOverlapping = mutableListOf<HeavySessionCandidate>()
            val overlapping = mutableListOf<OverlappingSessionCandidate>()
            val alreadyImported = mutableListOf<HeavySessionCandidate>()

            for (candidate in parseResult.sessions) {
                // 1. Exact idempotency hit: already imported with source HEAVY -> no-op
                val existingSameId = existingById[candidate.sessionIdempotencyKey]
                if (existingSameId != null && existingSameId.source == com.neon.ascent.core.domain.workout.models.SessionSource.HEAVY) {
                    alreadyImported.add(candidate)
                    continue
                }

                // 2. Date / time-window overlap check against other existing sessions
                val candidateLocalDate = candidate.startTime.atZone(zoneId).toLocalDate()
                val windowStart = candidate.startTime.minus(timeWindowMargin)
                val effectiveEnd = candidate.endTime
                    ?.takeIf { it.isAfter(candidate.startTime) }
                    ?: candidate.startTime
                val windowEnd = effectiveEnd.plus(timeWindowMargin)

                var matchedByTimeWindow = false
                val colliding = existingSessions.filter { existing ->
                    if (existing.sessionId == candidate.sessionIdempotencyKey) return@filter false
                    val existingLocalDate = existing.date.atZone(zoneId).toLocalDate()
                    val sameDay = existingLocalDate == candidateLocalDate
                    val inTimeWindow = !existing.date.isBefore(windowStart) && !existing.date.isAfter(windowEnd)
                    if (inTimeWindow && !sameDay) {
                        matchedByTimeWindow = true
                    }
                    sameDay || inTimeWindow
                }

                if (colliding.isNotEmpty()) {
                    val reason = if (matchedByTimeWindow && colliding.none {
                            it.date.atZone(zoneId).toLocalDate() == candidateLocalDate
                        }
                    ) {
                        OverlapMatchReason.TIME_WINDOW
                    } else {
                        OverlapMatchReason.SAME_CALENDAR_DAY
                    }
                    overlapping.add(
                        OverlappingSessionCandidate(
                            candidate = candidate,
                            existingSessions = colliding,
                            matchReason = reason
                        )
                    )
                } else {
                    nonOverlapping.add(candidate)
                }
            }

            return HeavyOverlapAnalysisResult(
                queryWindowStart = queryWindowStart,
                queryWindowEnd = queryWindowEnd,
                summary = parseResult.summary,
                nonOverlappingCandidates = nonOverlapping,
                overlappingCandidates = overlapping,
                alreadyImportedCandidates = alreadyImported
            )
        }
    }
}
