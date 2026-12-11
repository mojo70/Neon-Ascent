package com.neon.ascent.core.domain.workout.models

import java.time.Instant
import java.time.LocalDate

/**
 * Lightweight completed working-set projection joined with session metadata.
 * Used for strength-curve e1RM series and muscle-map volume aggregation without
 * hydrating full session/log/set trees in memory.
 */
data class CompletedWorkingSet(
    val sessionId: String,
    val sessionDate: Instant,
    val sessionSource: SessionSource,
    val isDeload: Boolean,
    val workoutLogId: String,
    val exerciseId: String,
    val weight: Float,
    val reps: Int,
    val setType: SetType,
    val setTimestamp: Instant
)

/**
 * Single daily peak e1RM point on a lift's strength curve.
 */
data class StrengthCurvePoint(
    val date: LocalDate,
    val sessionId: String,
    val e1rm: Float,
    val bestWeight: Float,
    val bestReps: Int,
    val isDeload: Boolean,
    val source: SessionSource
)

/**
 * Progression rate over a trailing 4–8 week window (or trailing N non-deload sessions
 * when sessions are spaced farther apart).
 */
data class ProgressionRate(
    val deltaE1rm: Float,
    val percentChange: Float,
    val deltaPer4Weeks: Float,
    val windowDays: Long,
    val sessionCount: Int,
    val hasEnoughData: Boolean
)

/**
 * Simple stall flag indicating no meaningful e1RM increase across the trailing N
 * non-deload sessions.
 */
data class StallSignal(
    val isStalled: Boolean,
    val sessionsEvaluated: Int,
    val bestRecentE1rm: Float,
    val baselineE1rm: Float,
    val deltaE1rm: Float
)

/**
 * Complete e1RM strength-curve payload for one exercise over a queried window.
 */
data class StrengthCurveSeries(
    val exerciseId: String,
    val exerciseName: String,
    val familyId: String = "",
    val points: List<StrengthCurvePoint>,
    val latestE1rm: Float?,
    val peakE1rm: Float?,
    val progressionRate: ProgressionRate,
    val stallSignal: StallSignal,
    val includesHeavyData: Boolean,
    val repCap: Int?,
    val excludedHighRepSetCount: Int = 0
)
