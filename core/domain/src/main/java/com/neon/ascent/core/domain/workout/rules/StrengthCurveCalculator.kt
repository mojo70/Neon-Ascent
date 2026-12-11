package com.neon.ascent.core.domain.workout.rules

import com.neon.ascent.core.domain.workout.importer.StrengthCurveSourceFilter
import com.neon.ascent.core.domain.workout.models.CompletedWorkingSet
import com.neon.ascent.core.domain.workout.models.Exercise
import com.neon.ascent.core.domain.workout.models.Implement
import com.neon.ascent.core.domain.workout.models.ProgressionRate
import com.neon.ascent.core.domain.workout.models.SessionSource
import com.neon.ascent.core.domain.workout.models.SetType
import com.neon.ascent.core.domain.workout.models.StallSignal
import com.neon.ascent.core.domain.workout.models.StrengthCurvePoint
import com.neon.ascent.core.domain.workout.models.StrengthCurveSeries
import java.time.ZoneId
import java.time.temporal.ChronoUnit

/**
 * Pure-domain strength-curve engine computing Epley e1RM time series,
 * 4–8 week progression rates, and simple stall flags with native-over-HEAVY
 * daily precedence and optional rep-cap filtering.
 */
object StrengthCurveCalculator {

    const val DEFAULT_REP_CAP: Int = 12
    const val DEFAULT_PROGRESSION_MIN_DAYS: Long = 28L
    const val DEFAULT_PROGRESSION_MAX_DAYS: Long = 56L
    const val DEFAULT_PROGRESSION_FALLBACK_SESSIONS: Int = 4
    const val DEFAULT_STALL_SESSIONS: Int = 4
    const val DEFAULT_STALL_MIN_DELTA_LBS: Float = 2.5f
    const val DEFAULT_STALL_MIN_PERCENT: Float = 0.01f

    private val NON_WORKING_SET_TYPES = setOf(
        SetType.WARMUP,
        SetType.STRETCH,
        SetType.PARTIAL
    )

    /**
     * Epley estimated 1RM: `weight * (1 + reps / 30.0)`.
     * Returns exact [weight] for 1 rep and `0f` for invalid non-positive inputs.
     */
    fun calculateEpleyE1rm(weight: Float, reps: Int): Float {
        if (weight <= 0f || reps <= 0) return 0f
        if (reps == 1) return weight
        return (weight.toDouble() * (1.0 + reps.toDouble() / 30.0)).toFloat()
    }

    /**
     * Builds an e1RM [StrengthCurveSeries] for a single exercise from a stream of
     * [CompletedWorkingSet] rows.
     *
     * - Applies native-over-HEAVY same-day precedence per exercise when [preferNativeOverHeavy] is true.
     * - Skips warmups/stretches/partials, non-positive weights/reps, and sets with `reps > repCap`
     *   when [repCap] is non-null (default 12).
     * - Aggregates each calendar day to the highest valid e1RM set on that day.
     */
    fun buildSeriesForExercise(
        exerciseId: String,
        exerciseName: String,
        sets: List<CompletedWorkingSet>,
        familyId: String = "",
        preferNativeOverHeavy: Boolean = true,
        repCap: Int? = DEFAULT_REP_CAP,
        stallSessionWindow: Int = DEFAULT_STALL_SESSIONS,
        stallMinDeltaLbs: Float = DEFAULT_STALL_MIN_DELTA_LBS,
        stallMinPercent: Float = DEFAULT_STALL_MIN_PERCENT,
        zoneId: ZoneId = ZoneId.systemDefault()
    ): StrengthCurveSeries {
        val exerciseSets = sets.filter { it.exerciseId == exerciseId }
        val sourceResolved = StrengthCurveSourceFilter.filterWorkingSetsPreferringNative(
            sets = exerciseSets,
            preferNativeOverHeavy = preferNativeOverHeavy,
            zoneId = zoneId
        )

        var excludedHighRepCount = 0
        val eligibleSets = sourceResolved.filter { set ->
            if (set.weight <= 0f || set.reps <= 0 || set.setType in NON_WORKING_SET_TYPES) {
                false
            } else if (repCap != null && set.reps > repCap) {
                excludedHighRepCount++
                false
            } else {
                true
            }
        }

        val points = eligibleSets
            .groupBy { it.sessionDate.atZone(zoneId).toLocalDate() }
            .entries
            .sortedBy { it.key }
            .mapNotNull { (date, daySets) ->
                val best = daySets.maxWithOrNull(
                    compareBy<CompletedWorkingSet> { calculateEpleyE1rm(it.weight, it.reps) }
                        .thenBy { it.weight }
                        .thenBy { it.reps }
                ) ?: return@mapNotNull null

                val e1rm = calculateEpleyE1rm(best.weight, best.reps)
                if (e1rm <= 0f) return@mapNotNull null

                StrengthCurvePoint(
                    date = date,
                    sessionId = best.sessionId,
                    e1rm = e1rm,
                    bestWeight = best.weight,
                    bestReps = best.reps,
                    isDeload = best.isDeload,
                    source = best.sessionSource
                )
            }

        val progressionRate = calculateProgressionRate(points)
        val stallSignal = evaluateStall(
            points = points,
            sessionWindow = stallSessionWindow,
            minMeaningfulDeltaLbs = stallMinDeltaLbs,
            minMeaningfulPercent = stallMinPercent
        )

        return StrengthCurveSeries(
            exerciseId = exerciseId,
            exerciseName = exerciseName,
            familyId = familyId,
            points = points,
            latestE1rm = points.lastOrNull()?.e1rm,
            peakE1rm = points.maxOfOrNull { it.e1rm },
            progressionRate = progressionRate,
            stallSignal = stallSignal,
            includesHeavyData = points.any { it.source == SessionSource.HEAVY },
            repCap = repCap,
            excludedHighRepSetCount = excludedHighRepCount
        )
    }

    /**
     * Builds e1RM series for an explicit list of exercise IDs, preserving order.
     */
    fun buildSeriesForExercises(
        exerciseIds: List<String>,
        exercisesById: Map<String, Exercise>,
        sets: List<CompletedWorkingSet>,
        preferNativeOverHeavy: Boolean = true,
        repCap: Int? = DEFAULT_REP_CAP,
        stallSessionWindow: Int = DEFAULT_STALL_SESSIONS,
        zoneId: ZoneId = ZoneId.systemDefault()
    ): List<StrengthCurveSeries> {
        if (exerciseIds.isEmpty()) return emptyList()
        val setsByExercise = sets.groupBy { it.exerciseId }
        return exerciseIds.distinct().map { id ->
            val exercise = exercisesById[id]
            buildSeriesForExercise(
                exerciseId = id,
                exerciseName = exercise?.name ?: id,
                familyId = exercise?.familyId ?: "",
                sets = setsByExercise[id].orEmpty(),
                preferNativeOverHeavy = preferNativeOverHeavy,
                repCap = repCap,
                stallSessionWindow = stallSessionWindow,
                zoneId = zoneId
            )
        }
    }

    /**
     * Selects major lifts with logged history (Bench, Squat, Deadlift, OHP, Row, Weighted Pull-Up,
     * plus any Arsenal-flagged `isPrimaryVariant` exercise with valid points) and computes their
     * e1RM strength curves.
     */
    fun buildMajorLiftSeries(
        exercises: List<Exercise>,
        sets: List<CompletedWorkingSet>,
        preferNativeOverHeavy: Boolean = true,
        repCap: Int? = DEFAULT_REP_CAP,
        stallSessionWindow: Int = DEFAULT_STALL_SESSIONS,
        zoneId: ZoneId = ZoneId.systemDefault()
    ): List<StrengthCurveSeries> {
        if (sets.isEmpty()) return emptyList()

        val exercisesById = exercises.associateBy { it.id }
        val setsByExercise = sets.groupBy { it.exerciseId }
        val loggedIds = setsByExercise.keys

        val selectedIds = LinkedHashSet<String>()

        // 1. Canonical 6 major lifts first (best available logged variant per pillar)
        MAJOR_LIFT_MATCHERS.forEach { matcher ->
            val bestCandidate = loggedIds
                .mapNotNull { exercisesById[it] }
                .filter(matcher.predicate)
                .maxWithOrNull(
                    compareBy<Exercise> { matcher.priority(it) }
                        .thenBy { setsByExercise[it.id]?.size ?: 0 }
                )
            if (bestCandidate != null) {
                selectedIds.add(bestCandidate.id)
            }
        }

        // 2. Any additional Arsenal-flagged primary variants that have logged history
        loggedIds
            .mapNotNull { exercisesById[it] }
            .filter { it.isPrimaryVariant && it.id !in selectedIds }
            .sortedByDescending { setsByExercise[it.id]?.size ?: 0 }
            .forEach { selectedIds.add(it.id) }

        return selectedIds
            .map { id ->
                val ex = exercisesById[id]
                buildSeriesForExercise(
                    exerciseId = id,
                    exerciseName = ex?.name ?: id,
                    familyId = ex?.familyId ?: "",
                    sets = setsByExercise[id].orEmpty(),
                    preferNativeOverHeavy = preferNativeOverHeavy,
                    repCap = repCap,
                    stallSessionWindow = stallSessionWindow,
                    zoneId = zoneId
                )
            }
            .filter { it.points.isNotEmpty() }
    }

    /**
     * Computes e1RM progression rate over the trailing 4–8 week window (default 28–56 days)
     * across non-deload sessions. Falls back to the last [fallbackSessionCount] non-deload
     * sessions when fewer than 2 non-deload sessions fall within [maxWindowDays].
     */
    fun calculateProgressionRate(
        points: List<StrengthCurvePoint>,
        minWindowDays: Long = DEFAULT_PROGRESSION_MIN_DAYS,
        maxWindowDays: Long = DEFAULT_PROGRESSION_MAX_DAYS,
        fallbackSessionCount: Int = DEFAULT_PROGRESSION_FALLBACK_SESSIONS
    ): ProgressionRate {
        val nonDeload = points.filter { !it.isDeload }.sortedBy { it.date }
        if (nonDeload.size < 2) {
            return ProgressionRate(
                deltaE1rm = 0f,
                percentChange = 0f,
                deltaPer4Weeks = 0f,
                windowDays = 0L,
                sessionCount = nonDeload.size,
                hasEnoughData = false
            )
        }

        val latest = nonDeload.last()
        val windowStartCutoff = latest.date.minusDays(maxWindowDays.coerceAtLeast(minWindowDays))
        val inMaxWindow = nonDeload.filter { !it.date.isBefore(windowStartCutoff) }

        val evaluatedSlice = if (inMaxWindow.size >= 2) {
            inMaxWindow
        } else {
            nonDeload.takeLast(fallbackSessionCount.coerceAtLeast(2))
        }

        val anchor = evaluatedSlice.first()
        val delta = latest.e1rm - anchor.e1rm
        val percent = if (anchor.e1rm > 0f) (delta / anchor.e1rm) * 100f else 0f
        val days = ChronoUnit.DAYS.between(anchor.date, latest.date).coerceAtLeast(1L)
        val deltaPer4Weeks = if (days >= 7L) {
            delta * (28f / days.toFloat())
        } else {
            delta
        }

        return ProgressionRate(
            deltaE1rm = delta,
            percentChange = percent,
            deltaPer4Weeks = deltaPer4Weeks,
            windowDays = days,
            sessionCount = evaluatedSlice.size,
            hasEnoughData = true
        )
    }

    /**
     * Simple stall flag: true when at least [sessionWindow] non-deload sessions exist and
     * no subsequent session in that trailing window improved e1RM over the window baseline
     * by at least `max(minMeaningfulDeltaLbs, baseline * minMeaningfulPercent)`.
     */
    fun evaluateStall(
        points: List<StrengthCurvePoint>,
        sessionWindow: Int = DEFAULT_STALL_SESSIONS,
        minMeaningfulDeltaLbs: Float = DEFAULT_STALL_MIN_DELTA_LBS,
        minMeaningfulPercent: Float = DEFAULT_STALL_MIN_PERCENT
    ): StallSignal {
        val requiredSessions = sessionWindow.coerceAtLeast(2)
        val nonDeload = points.filter { !it.isDeload }.sortedBy { it.date }
        if (nonDeload.size < requiredSessions) {
            val latest = nonDeload.lastOrNull()?.e1rm ?: 0f
            return StallSignal(
                isStalled = false,
                sessionsEvaluated = nonDeload.size,
                bestRecentE1rm = latest,
                baselineE1rm = nonDeload.firstOrNull()?.e1rm ?: 0f,
                deltaE1rm = 0f
            )
        }

        val window = nonDeload.takeLast(requiredSessions)
        val baseline = window.first().e1rm
        val bestSubsequent = window.drop(1).maxOf { it.e1rm }
        val delta = bestSubsequent - baseline
        val meaningfulThreshold = maxOf(minMeaningfulDeltaLbs, baseline * minMeaningfulPercent)

        return StallSignal(
            isStalled = delta < meaningfulThreshold,
            sessionsEvaluated = window.size,
            bestRecentE1rm = bestSubsequent,
            baselineE1rm = baseline,
            deltaE1rm = delta
        )
    }

    private data class MajorLiftMatcher(
        val key: String,
        val predicate: (Exercise) -> Boolean,
        val priority: (Exercise) -> Int
    )

    private val MAJOR_LIFT_MATCHERS: List<MajorLiftMatcher> = listOf(
        MajorLiftMatcher(
            key = "BENCH",
            predicate = { ex ->
                (ex.familyId == "bench_press" || ex.id == "bench_press" || ex.name.contains("bench press", true)) &&
                    !ex.name.contains("overhead", true)
            },
            priority = { ex ->
                when {
                    ex.id == "bench_press" -> 10
                    ex.familyId == "bench_press" && ex.implement == Implement.BARBELL -> 8
                    ex.isPrimaryVariant -> 7
                    else -> 5
                }
            }
        ),
        MajorLiftMatcher(
            key = "SQUAT",
            predicate = { ex ->
                ex.familyId == "squat" || ex.id == "back_squat" ||
                    (ex.name.contains("squat", true) && !ex.name.contains("split", true) && !ex.name.contains("hack", true))
            },
            priority = { ex ->
                when {
                    ex.id == "back_squat" -> 10
                    ex.familyId == "squat" && ex.implement == Implement.BARBELL -> 8
                    ex.isPrimaryVariant -> 7
                    else -> 5
                }
            }
        ),
        MajorLiftMatcher(
            key = "DEADLIFT",
            predicate = { ex ->
                (ex.familyId == "deadlift" || ex.familyId == "romanian_deadlift" || ex.id.contains("deadlift", true) || ex.name.contains("deadlift", true)) &&
                    !ex.id.contains("hip_thrust") && !ex.name.contains("hip thrust", true)
            },
            priority = { ex ->
                when {
                    ex.id == "deadlift" || ex.id == "deadlift_sumo" -> 10
                    ex.familyId == "deadlift" && ex.implement == Implement.BARBELL -> 8
                    ex.isPrimaryVariant -> 7
                    else -> 5
                }
            }
        ),
        MajorLiftMatcher(
            key = "OHP",
            predicate = { ex ->
                (ex.familyId == "overhead_press" || ex.id == "military_press" || ex.name.contains("overhead", true) || ex.name.contains("military", true) || ex.name.contains("shoulder press", true)) &&
                    !ex.familyId.contains("bench", true) && !ex.name.contains("bench", true)
            },
            priority = { ex ->
                when {
                    ex.id == "military_press" -> 10
                    ex.familyId == "overhead_press" && ex.implement == Implement.BARBELL -> 8
                    ex.isPrimaryVariant -> 7
                    else -> 5
                }
            }
        ),
        MajorLiftMatcher(
            key = "ROW",
            predicate = { ex ->
                (ex.familyId == "rows" || ex.familyId == "bent_over_row" || ex.familyId == "tbar_row" || ex.name.contains("row", true)) &&
                    !ex.name.contains("upright", true)
            },
            priority = { ex ->
                when {
                    ex.id == "bent_over_row" -> 10
                    (ex.familyId == "rows" || ex.familyId == "bent_over_row") && ex.implement == Implement.BARBELL -> 8
                    ex.isPrimaryVariant -> 7
                    else -> 5
                }
            }
        ),
        MajorLiftMatcher(
            key = "PULL_UP",
            predicate = { ex ->
                ex.familyId == "pull_up" || ex.familyId == "chin_up" || ex.id == "weighted_pullups" ||
                    ex.name.contains("pullup", true) || ex.name.contains("pull-up", true) ||
                    ex.name.contains("chinup", true) || ex.name.contains("chin-up", true)
            },
            priority = { ex ->
                when {
                    ex.id == "weighted_pullups" -> 10
                    ex.familyId == "pull_up" -> 8
                    ex.familyId == "chin_up" -> 7
                    else -> 5
                }
            }
        )
    )
}
