package com.neon.ascent.core.domain.workout.importer

import com.neon.ascent.core.domain.workout.models.Exercise
import com.neon.ascent.core.domain.workout.models.Implement
import com.neon.ascent.core.domain.workout.models.MovementType
import com.neon.ascent.core.domain.workout.models.SessionSource
import com.neon.ascent.core.domain.workout.models.SetType
import com.neon.ascent.core.domain.workout.models.Stance
import java.time.Instant

/**
 * Resolution strategy presented when incoming Heavy CSV sessions overlap
 * existing Neon Ascent sessions.
 */
enum class OverlapResolution {
    SKIP_OVERLAPS,
    REPLACE_OVERLAPS,
    IMPORT_ALL_ANYWAY,
    CANCEL
}

enum class OverlapMatchReason {
    SAME_CALENDAR_DAY,
    TIME_WINDOW
}

enum class ExerciseMatchStatus {
    SAVED_MAPPING,
    AUTO_MATCHED,
    UNKNOWN
}

data class SkippedCsvRow(
    val lineNumber: Int,
    val reason: String
)

/**
 * Persisted user-confirmed mapping from a normalized Heavy `exercise_title`
 * to an Arsenal [Exercise.id], reused automatically on subsequent imports.
 */
data class HeavyExerciseMapping(
    val normalizedTitle: String,
    val rawTitle: String,
    val exerciseId: String,
    val updatedAt: Instant = Instant.now()
)

/**
 * Single parsed set from a Heavy / Strong-style CSV export.
 * Never invents RPE, RIR, or rest-pause cluster mini-set indices.
 */
data class HeavySetCandidate(
    val setIdempotencyKey: String,
    val setIndex: Int,
    val setType: SetType,
    val rawSetType: String,
    val weightLbs: Float,
    val reps: Int,
    val notes: String? = null,
    val volumeLoad: Float,
    val estimatedOneRepMax: Float
)

data class HeavyExerciseCandidate(
    val logIdempotencyKey: String,
    val order: Int,
    val rawTitle: String,
    val normalizedTitle: String,
    val notes: String? = null,
    val sets: List<HeavySetCandidate>
) {
    val setCount: Int get() = sets.size

    val workingVolumeLoad: Float
        get() = sets
            .filter { it.setType != SetType.WARMUP && it.setType != SetType.STRETCH }
            .sumOf { it.volumeLoad.toDouble() }
            .toFloat()

    val maxEstimatedOneRepMax: Float
        get() = sets
            .filter { it.setType != SetType.WARMUP && it.setType != SetType.STRETCH }
            .maxOfOrNull { it.estimatedOneRepMax }
            ?: 0f
}

data class HeavySessionCandidate(
    val sessionIdempotencyKey: String,
    val title: String,
    val startTime: Instant,
    val endTime: Instant? = null,
    val durationSeconds: Long = 0L,
    val notes: String? = null,
    val exercises: List<HeavyExerciseCandidate>
) {
    val exerciseCount: Int get() = exercises.size
    val setCount: Int get() = exercises.sumOf { it.setCount }

    val workingVolumeLoad: Float
        get() = exercises.sumOf { it.workingVolumeLoad.toDouble() }.toFloat()
}

data class HeavyParseSummary(
    val earliestStartTime: Instant?,
    val latestStartTime: Instant?,
    val sessionCount: Int,
    val exerciseCount: Int,
    val uniqueExerciseTitles: List<String>,
    val uniqueExerciseCount: Int,
    val totalSetCount: Int,
    val workingVolumeLoad: Float,
    val skippedRowCount: Int,
    val skippedRows: List<SkippedCsvRow> = emptyList()
)

data class HeavyParseResult(
    val sessions: List<HeavySessionCandidate>,
    val summary: HeavyParseSummary
)

/**
 * Lightweight snapshot of an existing persisted WorkoutSession used for
 * overlap detection and confirmation-sheet display.
 */
data class ExistingSessionSnapshot(
    val sessionId: String,
    val date: Instant,
    val titleOrProtocol: String,
    val exerciseCount: Int,
    val setCount: Int,
    val exerciseNames: List<String> = emptyList(),
    val source: SessionSource = SessionSource.NATIVE
)

data class OverlappingSessionCandidate(
    val candidate: HeavySessionCandidate,
    val existingSessions: List<ExistingSessionSnapshot>,
    val matchReason: OverlapMatchReason
) {
    val existingSessionIds: List<String>
        get() = existingSessions.map { it.sessionId }
}

data class HeavyOverlapAnalysisResult(
    val queryWindowStart: Instant?,
    val queryWindowEnd: Instant?,
    val summary: HeavyParseSummary,
    val nonOverlappingCandidates: List<HeavySessionCandidate>,
    val overlappingCandidates: List<OverlappingSessionCandidate>,
    val alreadyImportedCandidates: List<HeavySessionCandidate> = emptyList()
) {
    val hasOverlaps: Boolean get() = overlappingCandidates.isNotEmpty()
    val overlapCount: Int get() = overlappingCandidates.size
    val existingOverlappingSessionIds: Set<String>
        get() = overlappingCandidates.flatMap { it.existingSessionIds }.toSet()
}

data class ExerciseMatchCandidate(
    val exercise: Exercise,
    val score: Float
)

data class ExerciseMatchResult(
    val rawTitle: String,
    val normalizedTitle: String,
    val status: ExerciseMatchStatus,
    val matchedExercise: Exercise?,
    val confidence: Float,
    val suggestions: List<ExerciseMatchCandidate> = emptyList()
)

/**
 * Explicit caller/user resolution for an unknown (or overridden) Heavy exercise title.
 * Unknowns are never auto-created without an explicit resolution.
 */
sealed interface ExerciseResolution {
    data class MapToExisting(val exerciseId: String) : ExerciseResolution

    data class CreateCustomVariant(
        val name: String,
        val parentFamilyId: String,
        val parentFamilyName: String,
        val movementType: MovementType,
        val muscleGroups: List<String> = emptyList(),
        val implement: Implement,
        val stance: Stance = Stance.STANDARD,
        val tags: List<String> = emptyList()
    ) : ExerciseResolution

    data class CreateCustomFamily(
        val name: String,
        val slotId: String,
        val implement: Implement,
        val stance: Stance = Stance.STANDARD,
        val tags: List<String> = emptyList()
    ) : ExerciseResolution

    data object Skip : ExerciseResolution
}

data class HeavyImportPreview(
    val parseResult: HeavyParseResult,
    val overlapAnalysis: HeavyOverlapAnalysisResult,
    val matchedExercises: List<ExerciseMatchResult>,
    val unknownExercises: List<ExerciseMatchResult>,
    val catalog: List<Exercise>
) {
    val hasUnknownExercises: Boolean get() = unknownExercises.isNotEmpty()
    val allMatchResults: List<ExerciseMatchResult> get() = matchedExercises + unknownExercises
}

data class HeavyImportCommitResult(
    val importedSessionCount: Int,
    val importedLogCount: Int,
    val importedSetCount: Int,
    val replacedSessionCount: Int,
    val skippedOverlapCount: Int,
    val skippedAlreadyImportedCount: Int,
    val createdCustomExerciseCount: Int,
    val unresolvedExerciseTitles: List<String>,
    val importedWorkingVolumeLoad: Float,
    val maxEstimatedOneRepMaxByExerciseId: Map<String, Float>,
    val importedSessionIds: List<String>
) {
    val isNoOp: Boolean get() = importedSessionCount == 0 && replacedSessionCount == 0
}
