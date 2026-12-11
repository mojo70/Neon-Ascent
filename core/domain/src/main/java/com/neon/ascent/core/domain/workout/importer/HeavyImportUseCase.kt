package com.neon.ascent.core.domain.workout.importer

import com.neon.ascent.core.domain.repository.WorkoutRepository
import com.neon.ascent.core.domain.workout.models.ArsenalSlots
import com.neon.ascent.core.domain.workout.models.Exercise
import com.neon.ascent.core.domain.workout.models.SessionSource
import com.neon.ascent.core.domain.workout.models.SetLog
import com.neon.ascent.core.domain.workout.models.SetType
import com.neon.ascent.core.domain.workout.models.WorkoutLog
import com.neon.ascent.core.domain.workout.models.WorkoutProtocol
import com.neon.ascent.core.domain.workout.models.WorkoutSession
import kotlinx.coroutines.flow.first
import java.time.Instant
import java.time.ZoneId
import javax.inject.Inject
import javax.inject.Singleton

/**
 * Orchestrates Heavy / Strong CSV history import:
 * 1. [preparePreview] parses, checks overlaps, and fuzzy-matches exercises against Arsenal
 *    without performing any writes or auto-creating unknown exercises.
 * 2. [commitImport] writes strictly the caller-accepted sessions (skip / replace / import-all),
 *    persists confirmed exercise mappings and any explicitly requested slotted customs, marks
 *    imported sessions with [SessionSource.HEAVY], leaves `clusterMiniSetIndex` null, enforces
 *    idempotency for existing HEAVY rows, and recomputes volume load + estimated 1RM accomplishments.
 */
@Singleton
class HeavyImportUseCase @Inject constructor(
    private val workoutRepository: WorkoutRepository,
    private val overlapDetector: HeavyOverlapDetector
) {

    suspend fun preparePreview(
        csvContent: String,
        zoneId: ZoneId = ZoneId.systemDefault()
    ): HeavyImportPreview {
        val parseResult = HeavyCsvParser.parse(csvContent, zoneId = zoneId)
        val overlapAnalysis = overlapDetector.detectOverlaps(parseResult, zoneId = zoneId)
        val catalog = workoutRepository.getExerciseDefinitions().first()
        val savedMappings = workoutRepository.getHeavyExerciseMappings()

        val matchResults = ArsenalFuzzyMatcher.matchAll(
            uniqueRawTitles = parseResult.summary.uniqueExerciseTitles,
            catalog = catalog,
            savedMappings = savedMappings
        )

        val matched = matchResults.filter { it.status != ExerciseMatchStatus.UNKNOWN }
        val unknown = matchResults.filter { it.status == ExerciseMatchStatus.UNKNOWN }

        return HeavyImportPreview(
            parseResult = parseResult,
            overlapAnalysis = overlapAnalysis,
            matchedExercises = matched,
            unknownExercises = unknown,
            catalog = catalog
        )
    }

    suspend fun commitImport(
        preview: HeavyImportPreview,
        overlapResolution: OverlapResolution,
        exerciseResolutions: Map<String, ExerciseResolution> = emptyMap()
    ): HeavyImportCommitResult {
        val overlapAnalysis = preview.overlapAnalysis
        val alreadyImportedCountFromPreview = overlapAnalysis.alreadyImportedCandidates.size

        if (overlapResolution == OverlapResolution.CANCEL) {
            return emptyCommitResult(
                skippedOverlapCount = overlapAnalysis.overlapCount,
                skippedAlreadyImportedCount = alreadyImportedCountFromPreview
            )
        }

        val acceptedCandidates: List<HeavySessionCandidate>
        val sessionIdsToDelete: List<String>
        val skippedOverlapCount: Int

        when (overlapResolution) {
            OverlapResolution.SKIP_OVERLAPS -> {
                acceptedCandidates = overlapAnalysis.nonOverlappingCandidates
                sessionIdsToDelete = emptyList()
                skippedOverlapCount = overlapAnalysis.overlapCount
            }
            OverlapResolution.REPLACE_OVERLAPS -> {
                acceptedCandidates = overlapAnalysis.nonOverlappingCandidates +
                    overlapAnalysis.overlappingCandidates.map { it.candidate }
                sessionIdsToDelete = overlapAnalysis.existingOverlappingSessionIds.toList()
                skippedOverlapCount = 0
            }
            OverlapResolution.IMPORT_ALL_ANYWAY -> {
                acceptedCandidates = overlapAnalysis.nonOverlappingCandidates +
                    overlapAnalysis.overlappingCandidates.map { it.candidate }
                sessionIdsToDelete = emptyList()
                skippedOverlapCount = 0
            }
            OverlapResolution.CANCEL -> {
                return emptyCommitResult(
                    skippedOverlapCount = overlapAnalysis.overlapCount,
                    skippedAlreadyImportedCount = alreadyImportedCountFromPreview
                )
            }
        }

        if (acceptedCandidates.isEmpty()) {
            return emptyCommitResult(
                skippedOverlapCount = skippedOverlapCount,
                skippedAlreadyImportedCount = alreadyImportedCountFromPreview
            )
        }

        // Fresh idempotency check against persisted HEAVY sessions so repeated calls are pure no-ops
        val existingHeavyIds = workoutRepository.getExistingHeavySessionIds(
            acceptedCandidates.map { it.sessionIdempotencyKey }
        )
        val candidatesToWrite = acceptedCandidates.filterNot { it.sessionIdempotencyKey in existingHeavyIds }
        val totalAlreadyImportedSkipped = alreadyImportedCountFromPreview +
            (acceptedCandidates.size - candidatesToWrite.size)

        if (candidatesToWrite.isEmpty()) {
            return emptyCommitResult(
                skippedOverlapCount = skippedOverlapCount,
                skippedAlreadyImportedCount = totalAlreadyImportedSkipped
            )
        }

        // Build exercise lookup from catalog + auto-matches + explicit resolutions (never auto-creating unknowns)
        val catalogById = preview.catalog.associateBy { it.id }.toMutableMap()
        val matchByNormalized = preview.allMatchResults.associateBy { it.normalizedTitle }

        val resolvedExercisesByNorm = mutableMapOf<String, Exercise>()
        val skippedExerciseNorms = mutableSetOf<String>()
        val createdCustomExercises = mutableListOf<Exercise>()
        val mappingsToPersist = mutableListOf<HeavyExerciseMapping>()
        val now = Instant.now()

        val referencedTitles = candidatesToWrite
            .flatMap { it.exercises }
            .associate { it.normalizedTitle to it.rawTitle }

        for ((normTitle, rawTitle) in referencedTitles) {
            val explicit = exerciseResolutions[normTitle]
            when (explicit) {
                is ExerciseResolution.Skip -> {
                    skippedExerciseNorms.add(normTitle)
                }
                is ExerciseResolution.MapToExisting -> {
                    val target = catalogById[explicit.exerciseId]
                    if (target != null) {
                        resolvedExercisesByNorm[normTitle] = target
                        mappingsToPersist.add(
                            HeavyExerciseMapping(
                                normalizedTitle = normTitle,
                                rawTitle = rawTitle,
                                exerciseId = target.id,
                                updatedAt = now
                            )
                        )
                    }
                }
                is ExerciseResolution.CreateCustomVariant -> {
                    val custom = ArsenalSlots.createCustomVariant(
                        name = explicit.name.ifBlank { rawTitle },
                        parentFamilyId = explicit.parentFamilyId,
                        parentFamilyName = explicit.parentFamilyName,
                        movementType = explicit.movementType,
                        muscleGroups = explicit.muscleGroups,
                        implement = explicit.implement,
                        stance = explicit.stance,
                        tags = explicit.tags
                    )
                    catalogById[custom.id] = custom
                    createdCustomExercises.add(custom)
                    resolvedExercisesByNorm[normTitle] = custom
                    mappingsToPersist.add(
                        HeavyExerciseMapping(
                            normalizedTitle = normTitle,
                            rawTitle = rawTitle,
                            exerciseId = custom.id,
                            updatedAt = now
                        )
                    )
                }
                is ExerciseResolution.CreateCustomFamily -> {
                    val custom = ArsenalSlots.createCustomFamily(
                        name = explicit.name.ifBlank { rawTitle },
                        slotId = explicit.slotId,
                        implement = explicit.implement,
                        stance = explicit.stance,
                        tags = explicit.tags
                    )
                    catalogById[custom.id] = custom
                    createdCustomExercises.add(custom)
                    resolvedExercisesByNorm[normTitle] = custom
                    mappingsToPersist.add(
                        HeavyExerciseMapping(
                            normalizedTitle = normTitle,
                            rawTitle = rawTitle,
                            exerciseId = custom.id,
                            updatedAt = now
                        )
                    )
                }
                null -> {
                    val match = matchByNormalized[normTitle]
                    val matchedExercise = match?.matchedExercise
                    if (match != null && match.status != ExerciseMatchStatus.UNKNOWN && matchedExercise != null) {
                        resolvedExercisesByNorm[normTitle] = matchedExercise
                    }
                }
            }
        }

        val unresolvedTitles = referencedTitles
            .filterKeys { it !in resolvedExercisesByNorm && it !in skippedExerciseNorms }
            .values
            .toList()

        // Materialize WorkoutSession -> WorkoutLog -> SetLog rows
        val sessionsToInsert = mutableListOf<WorkoutSession>()
        val logsToInsert = mutableListOf<WorkoutLog>()
        val setsToInsert = mutableListOf<SetLog>()
        var importedWorkingVolume = 0.0
        val maxE1rmByExercise = mutableMapOf<String, Float>()

        for (candidate in candidatesToWrite) {
            val sessionLogs = mutableListOf<WorkoutLog>()
            val sessionSets = mutableListOf<SetLog>()

            candidate.exercises.forEachIndexed { originalIndex, exerciseCandidate ->
                val arsenalExercise = resolvedExercisesByNorm[exerciseCandidate.normalizedTitle]
                    ?: return@forEachIndexed

                val log = WorkoutLog(
                    id = exerciseCandidate.logIdempotencyKey,
                    sessionId = candidate.sessionIdempotencyKey,
                    exerciseId = arsenalExercise.id,
                    order = sessionLogs.size,
                    exerciseName = arsenalExercise.name
                )
                sessionLogs.add(log)

                exerciseCandidate.sets.forEachIndexed { setOffset, setCandidate ->
                    val setTimestamp = candidate.startTime.plusSeconds(
                        (originalIndex * 60L) + setOffset.toLong()
                    )
                    val setLog = SetLog(
                        id = setCandidate.setIdempotencyKey,
                        workoutLogId = log.id,
                        weight = setCandidate.weightLbs,
                        reps = setCandidate.reps,
                        type = setCandidate.setType,
                        isCompleted = true,
                        rir = null, // Never invent RPE/RIR
                        isWarmup = setCandidate.setType == SetType.WARMUP,
                        timestamp = setTimestamp,
                        clusterMiniSetIndex = null, // Locked: always null on imported sets
                        isLengthenedPartial = false,
                        isLoadedStretch = false
                    )
                    sessionSets.add(setLog)

                    if (setCandidate.setType != SetType.WARMUP && setCandidate.setType != SetType.STRETCH) {
                        importedWorkingVolume += setCandidate.volumeLoad.toDouble()
                        val prevMax = maxE1rmByExercise[arsenalExercise.id] ?: 0f
                        if (setCandidate.estimatedOneRepMax > prevMax) {
                            maxE1rmByExercise[arsenalExercise.id] = setCandidate.estimatedOneRepMax
                        }
                    }
                }
            }

            // Skip empty sessions if every exercise was unresolved or explicitly skipped
            if (sessionLogs.isEmpty() || sessionSets.isEmpty()) continue

            val sessionNotes = buildSessionNotes(candidate.title, candidate.notes)
            // Keep duration >= 60s so imported historical sessions never match WorkoutDao.getActiveSession() (durationSeconds = 0)
            val safeDurationSeconds = if (candidate.durationSeconds > 0L) candidate.durationSeconds else 60L

            sessionsToInsert.add(
                WorkoutSession(
                    id = candidate.sessionIdempotencyKey,
                    date = candidate.startTime,
                    protocol = WorkoutProtocol.GENERAL,
                    durationSeconds = safeDurationSeconds,
                    notes = sessionNotes,
                    sessionRpe = null,
                    jointHealth = null,
                    isDeload = false,
                    source = SessionSource.HEAVY
                )
            )
            logsToInsert.addAll(sessionLogs)
            setsToInsert.addAll(sessionSets)
        }

        // Only delete overlapping sessions if we actually have sessions to replace them with
        val effectiveDeletes = if (sessionsToInsert.isNotEmpty()) sessionIdsToDelete else emptyList()

        if (sessionsToInsert.isEmpty() && createdCustomExercises.isEmpty() && mappingsToPersist.isEmpty()) {
            return HeavyImportCommitResult(
                importedSessionCount = 0,
                importedLogCount = 0,
                importedSetCount = 0,
                replacedSessionCount = 0,
                skippedOverlapCount = skippedOverlapCount,
                skippedAlreadyImportedCount = totalAlreadyImportedSkipped,
                createdCustomExerciseCount = 0,
                unresolvedExerciseTitles = unresolvedTitles,
                importedWorkingVolumeLoad = 0f,
                maxEstimatedOneRepMaxByExerciseId = emptyMap(),
                importedSessionIds = emptyList()
            )
        }

        workoutRepository.commitHeavyImport(
            customExercises = createdCustomExercises,
            mappings = mappingsToPersist,
            sessionIdsToDelete = effectiveDeletes,
            sessions = sessionsToInsert,
            logs = logsToInsert,
            sets = setsToInsert
        )

        return HeavyImportCommitResult(
            importedSessionCount = sessionsToInsert.size,
            importedLogCount = logsToInsert.size,
            importedSetCount = setsToInsert.size,
            replacedSessionCount = effectiveDeletes.size,
            skippedOverlapCount = skippedOverlapCount,
            skippedAlreadyImportedCount = totalAlreadyImportedSkipped,
            createdCustomExerciseCount = createdCustomExercises.size,
            unresolvedExerciseTitles = unresolvedTitles,
            importedWorkingVolumeLoad = importedWorkingVolume.toFloat(),
            maxEstimatedOneRepMaxByExerciseId = maxE1rmByExercise,
            importedSessionIds = sessionsToInsert.map { it.id }
        )
    }

    private fun buildSessionNotes(title: String, notes: String?): String? {
        val cleanTitle = title.trim()
        val cleanNotes = notes?.trim()?.ifBlank { null }
        return when {
            cleanTitle.isNotBlank() && cleanNotes != null -> "$cleanTitle — $cleanNotes"
            cleanTitle.isNotBlank() -> cleanTitle
            else -> cleanNotes
        }
    }

    private fun emptyCommitResult(
        skippedOverlapCount: Int,
        skippedAlreadyImportedCount: Int
    ) = HeavyImportCommitResult(
        importedSessionCount = 0,
        importedLogCount = 0,
        importedSetCount = 0,
        replacedSessionCount = 0,
        skippedOverlapCount = skippedOverlapCount,
        skippedAlreadyImportedCount = skippedAlreadyImportedCount,
        createdCustomExerciseCount = 0,
        unresolvedExerciseTitles = emptyList(),
        importedWorkingVolumeLoad = 0f,
        maxEstimatedOneRepMaxByExerciseId = emptyMap(),
        importedSessionIds = emptyList()
    )
}
