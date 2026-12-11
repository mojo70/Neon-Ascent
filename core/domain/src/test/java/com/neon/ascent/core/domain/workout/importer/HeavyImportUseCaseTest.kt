package com.neon.ascent.core.domain.workout.importer

import com.neon.ascent.core.domain.repository.WorkoutRepository
import com.neon.ascent.core.domain.workout.models.Exercise
import com.neon.ascent.core.domain.workout.models.ExerciseAccomplishments
import com.neon.ascent.core.domain.workout.models.Implement
import com.neon.ascent.core.domain.workout.models.MovementType
import com.neon.ascent.core.domain.workout.models.SessionSource
import com.neon.ascent.core.domain.workout.models.SetLog
import com.neon.ascent.core.domain.workout.models.SetType
import com.neon.ascent.core.domain.workout.models.Stance
import com.neon.ascent.core.domain.workout.models.WorkoutLog
import com.neon.ascent.core.domain.workout.models.WorkoutProtocol
import com.neon.ascent.core.domain.workout.models.WorkoutSession
import com.neon.ascent.core.domain.workout.rules.AccomplishmentEngine
import kotlinx.coroutines.flow.flowOf
import kotlinx.coroutines.runBlocking
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Test
import java.lang.reflect.Proxy
import java.time.Instant
import java.time.LocalDateTime
import java.time.ZoneOffset

class HeavyImportUseCaseTest {

    private val utc = ZoneOffset.UTC

    private lateinit var store: InMemoryWorkoutStore
    private lateinit var useCase: HeavyImportUseCase

    private val csvWithTwoDays = """
        title,start_time,end_time,exercise_title,set_index,set_type,weight_lbs,reps,notes
        "Push A",2026-10-01 08:00:00,2026-10-01 08:45:00,"Bench Press (Barbell)",0,warmup,135,10,"Warmup"
        "Push A",2026-10-01 08:00:00,2026-10-01 08:45:00,"Bench Press (Barbell)",1,normal,225,8,"Top set"
        "Pull A",2026-10-03 09:00:00,2026-10-03 09:50:00,"Lat Pulldown (Cable)",0,normal,180,10,""
        "Pull A",2026-10-03 09:00:00,2026-10-03 09:50:00,"Lat Pulldown (Cable)",1,failure,180,8,""
    """.trimIndent()

    @Before
    fun setup() {
        store = InMemoryWorkoutStore(
            initialCatalog = listOf(
                Exercise(
                    id = "bench_barbell",
                    name = "Bench Press (Barbell)",
                    description = "",
                    cues = emptyList(),
                    muscleGroups = listOf("Chest"),
                    equipment = listOf("Barbell"),
                    movementType = MovementType.COMPOUND_UPPER,
                    familyId = "bench_press",
                    familyName = "Bench Press",
                    implement = Implement.BARBELL,
                    stance = Stance.STANDARD,
                    isPrimaryVariant = true
                ),
                Exercise(
                    id = "lat_pulldown_cable",
                    name = "Lat Pulldown (Cable)",
                    description = "",
                    cues = emptyList(),
                    muscleGroups = listOf("Lats"),
                    equipment = listOf("Cable"),
                    movementType = MovementType.BACK_WIDTH,
                    familyId = "lat_pulldown",
                    familyName = "Lat Pulldown",
                    implement = Implement.CABLE,
                    stance = Stance.SEATED,
                    isPrimaryVariant = true
                )
            )
        )
        val repo = store.asRepository()
        useCase = HeavyImportUseCase(repo, HeavyOverlapDetector(repo))
    }

    private fun seedNativeRestPauseSessionOnOct3() {
        val nativeSession = WorkoutSession(
            id = "native_cc_oct_03",
            date = LocalDateTime.of(2026, 10, 3, 17, 0).toInstant(utc),
            protocol = WorkoutProtocol.CYBER_CRAPP,
            durationSeconds = 2700L,
            sessionRpe = 9,
            source = SessionSource.NATIVE
        )
        val nativeLog = WorkoutLog(
            id = "native_log_1",
            sessionId = nativeSession.id,
            exerciseId = "lat_pulldown_cable",
            order = 0,
            exerciseName = "Lat Pulldown (Cable)"
        )
        val nativeClusterSets = listOf(
            SetLog(
                id = "native_set_1",
                workoutLogId = nativeLog.id,
                weight = 190f,
                reps = 8,
                type = SetType.REST_PAUSE,
                isCompleted = true,
                clusterMiniSetIndex = 1
            ),
            SetLog(
                id = "native_set_2",
                workoutLogId = nativeLog.id,
                weight = 190f,
                reps = 5,
                type = SetType.REST_PAUSE,
                isCompleted = true,
                clusterMiniSetIndex = 2
            ),
            SetLog(
                id = "native_set_3",
                workoutLogId = nativeLog.id,
                weight = 190f,
                reps = 3,
                type = SetType.REST_PAUSE,
                isCompleted = true,
                clusterMiniSetIndex = 3
            )
        )
        store.sessions[nativeSession.id] = nativeSession
        store.logs[nativeLog.id] = nativeLog
        nativeClusterSets.forEach { store.sets[it.id] = it }
    }

    @Test
    fun `skip-overlaps writes only non-overlapping Heavy sessions and preserves native rest-pause clusters`() = runBlocking {
        seedNativeRestPauseSessionOnOct3()

        val preview = useCase.preparePreview(csvWithTwoDays, zoneId = utc)
        assertTrue(preview.overlapAnalysis.hasOverlaps)
        assertEquals(1, preview.overlapAnalysis.overlapCount)
        assertEquals(1, preview.overlapAnalysis.nonOverlappingCandidates.size)
        assertFalse(preview.hasUnknownExercises)

        val result = useCase.commitImport(
            preview = preview,
            overlapResolution = OverlapResolution.SKIP_OVERLAPS
        )

        assertEquals(1, result.importedSessionCount)
        assertEquals(1, result.importedLogCount)
        assertEquals(2, result.importedSetCount)
        assertEquals(0, result.replacedSessionCount)
        assertEquals(1, result.skippedOverlapCount)
        assertEquals(1800f, result.importedWorkingVolumeLoad, 0.01f)
        assertEquals(
            225f * (1f + 8f / 30f),
            result.maxEstimatedOneRepMaxByExerciseId["bench_barbell"] ?: 0f,
            0.05f
        )

        // Native session + its 3 rest-pause cluster mini-sets remain untouched
        assertNotNull(store.sessions["native_cc_oct_03"])
        assertEquals(SessionSource.NATIVE, store.sessions["native_cc_oct_03"]?.source)
        val nativeMiniIndices = store.sets.values
            .filter { it.workoutLogId == "native_log_1" }
            .map { it.clusterMiniSetIndex }
            .sortedBy { it }
        assertEquals(listOf(1, 2, 3), nativeMiniIndices)

        // Imported session has source HEAVY, linked Arsenal exerciseId, null clusterMiniSetIndex, null RPE/RIR
        val importedId = result.importedSessionIds.single()
        val importedSession = store.sessions[importedId]
        assertNotNull(importedSession)
        assertEquals(SessionSource.HEAVY, importedSession?.source)
        assertNull(importedSession?.sessionRpe)
        assertNull(importedSession?.jointHealth)

        val importedLog = store.logs.values.single { it.sessionId == importedId }
        assertEquals("bench_barbell", importedLog.exerciseId)

        val importedSets = store.sets.values.filter { it.workoutLogId == importedLog.id }
        assertEquals(2, importedSets.size)
        assertTrue(importedSets.all { it.clusterMiniSetIndex == null })
        assertTrue(importedSets.all { it.rir == null })

        // Accomplishments computed and stored for bench_barbell
        val benchAcc = store.accomplishments["bench_barbell"]
        assertNotNull(benchAcc)
        assertEquals(1800f, benchAcc!!.maxSessionVolume, 0.01f)
        assertEquals(225f * (1f + 8f / 30f), benchAcc.maxEstimatedOneRepMax, 0.05f)
    }

    @Test
    fun `replace-overlaps deletes colliding existing session and inserts incoming Heavy session`() = runBlocking {
        seedNativeRestPauseSessionOnOct3()

        val preview = useCase.preparePreview(csvWithTwoDays, zoneId = utc)
        val result = useCase.commitImport(
            preview = preview,
            overlapResolution = OverlapResolution.REPLACE_OVERLAPS
        )

        assertEquals(2, result.importedSessionCount)
        assertEquals(1, result.replacedSessionCount)
        assertEquals(0, result.skippedOverlapCount)
        assertEquals(4, result.importedSetCount)

        // Colliding native session + its logs/sets were removed
        assertNull(store.sessions["native_cc_oct_03"])
        assertNull(store.logs["native_log_1"])
        assertTrue(store.sets.values.none { it.workoutLogId == "native_log_1" })

        // Both Heavy sessions are now stored with source = HEAVY and clusterMiniSetIndex == null
        assertEquals(2, store.sessions.size)
        assertTrue(store.sessions.values.all { it.source == SessionSource.HEAVY })
        assertTrue(store.sets.values.all { it.clusterMiniSetIndex == null })

        // Accomplishments reflect the newly imported Pull A working sets (180*10 + 180*8 = 3240)
        val latAcc = store.accomplishments["lat_pulldown_cable"]
        assertNotNull(latAcc)
        assertEquals(3240f, latAcc!!.maxSessionVolume, 0.01f)
    }

    @Test
    fun `re-import of same non-overlapping file is a strict idempotent no-op`() = runBlocking {
        seedNativeRestPauseSessionOnOct3()

        // First import (skipping overlap on Oct 3)
        val firstPreview = useCase.preparePreview(csvWithTwoDays, zoneId = utc)
        val firstResult = useCase.commitImport(firstPreview, OverlapResolution.SKIP_OVERLAPS)
        assertEquals(1, firstResult.importedSessionCount)
        assertFalse(firstResult.isNoOp)

        val sessionCountAfterFirst = store.sessions.size
        val logCountAfterFirst = store.logs.size
        val setCountAfterFirst = store.sets.size

        // Second import of identical CSV via fresh preview -> Push A is alreadyImported, Pull A still overlaps
        val secondPreview = useCase.preparePreview(csvWithTwoDays, zoneId = utc)
        assertEquals(1, secondPreview.overlapAnalysis.alreadyImportedCandidates.size)
        assertEquals(0, secondPreview.overlapAnalysis.nonOverlappingCandidates.size)
        assertEquals(1, secondPreview.overlapAnalysis.overlapCount)

        val secondResult = useCase.commitImport(secondPreview, OverlapResolution.SKIP_OVERLAPS)
        assertTrue(secondResult.isNoOp)
        assertEquals(0, secondResult.importedSessionCount)
        assertEquals(1, secondResult.skippedAlreadyImportedCount)
        assertEquals(1, secondResult.skippedOverlapCount)
        assertEquals(sessionCountAfterFirst, store.sessions.size)
        assertEquals(logCountAfterFirst, store.logs.size)
        assertEquals(setCountAfterFirst, store.sets.size)

        // Even re-calling commitImport directly with the stale firstPreview is a no-op via fresh DB check
        val staleRetryResult = useCase.commitImport(firstPreview, OverlapResolution.SKIP_OVERLAPS)
        assertTrue(staleRetryResult.isNoOp)
        assertEquals(0, staleRetryResult.importedSessionCount)
        assertEquals(1, staleRetryResult.skippedAlreadyImportedCount)
    }

    @Test
    fun `unknown exercises are not auto-created and persist slotted custom mapping once confirmed`() = runBlocking {
        val unknownCsv = """
            title,start_time,end_time,exercise_title,set_index,set_type,weight_lbs,reps,notes
            "Special Day",2026-10-12 08:00:00,2026-10-12 08:40:00,"Viking Press (Landmine)",0,normal,145,10,""
        """.trimIndent()

        // Preview collects unknown without creating anything in catalog
        val preview = useCase.preparePreview(unknownCsv, zoneId = utc)
        assertTrue(preview.hasUnknownExercises)
        assertEquals(listOf("Viking Press (Landmine)"), preview.unknownExercises.map { it.rawTitle })
        assertEquals(2, store.catalog.size)

        // Committing without explicit resolution does NOT auto-create the unknown
        val unresolvedCommit = useCase.commitImport(preview, OverlapResolution.SKIP_OVERLAPS)
        assertEquals(0, unresolvedCommit.importedSessionCount)
        assertEquals(0, unresolvedCommit.createdCustomExerciseCount)
        assertEquals(listOf("Viking Press (Landmine)"), unresolvedCommit.unresolvedExerciseTitles)
        assertEquals(2, store.catalog.size)

        // Committing with explicit slotted custom family resolution creates custom + saves mapping
        val normKey = HeavyCsvParser.normalizeKey("Viking Press (Landmine)")
        val resolvedCommit = useCase.commitImport(
            preview = preview,
            overlapResolution = OverlapResolution.SKIP_OVERLAPS,
            exerciseResolutions = mapOf(
                normKey to ExerciseResolution.CreateCustomFamily(
                    name = "Viking Press",
                    slotId = "vertical_press",
                    implement = Implement.SPECIALTY_BAR
                )
            )
        )
        assertEquals(1, resolvedCommit.importedSessionCount)
        assertEquals(1, resolvedCommit.createdCustomExerciseCount)
        assertTrue(resolvedCommit.unresolvedExerciseTitles.isEmpty())
        assertEquals(3, store.catalog.size)
        val customEx = store.catalog.values.single { it.isCustom }
        assertEquals(MovementType.COMPOUND_UPPER, customEx.movementType)
        assertEquals(customEx.id, store.mappings[normKey]?.exerciseId)

        // Subsequent import of a new session with the same exercise title auto-matches via saved mapping
        val nextWeekCsv = """
            title,start_time,end_time,exercise_title,set_index,set_type,weight_lbs,reps,notes
            "Special Day 2",2026-10-19 08:00:00,2026-10-19 08:40:00,"Viking Press (Landmine)",0,normal,150,10,""
        """.trimIndent()
        val nextPreview = useCase.preparePreview(nextWeekCsv, zoneId = utc)
        assertFalse(nextPreview.hasUnknownExercises)
        assertEquals(ExerciseMatchStatus.SAVED_MAPPING, nextPreview.matchedExercises.single().status)
        assertEquals(customEx.id, nextPreview.matchedExercises.single().matchedExercise?.id)
    }

    private class InMemoryWorkoutStore(initialCatalog: List<Exercise>) {
        val catalog = initialCatalog.associateBy { it.id }.toMutableMap()
        val sessions = mutableMapOf<String, WorkoutSession>()
        val logs = mutableMapOf<String, WorkoutLog>()
        val sets = mutableMapOf<String, SetLog>()
        val mappings = mutableMapOf<String, HeavyExerciseMapping>()
        val accomplishments = mutableMapOf<String, ExerciseAccomplishments>()

        @Suppress("UNCHECKED_CAST")
        fun asRepository(): WorkoutRepository {
            return Proxy.newProxyInstance(
                WorkoutRepository::class.java.classLoader,
                arrayOf(WorkoutRepository::class.java)
            ) { _, method, args ->
                when (method.name) {
                    "getExerciseDefinitions" -> flowOf(catalog.values.toList())
                    "getHeavyExerciseMappings" -> mappings.values.toList()
                    "getExistingHeavySessionIds" -> {
                        val ids = args[0] as List<String>
                        ids.filter { sessions[it]?.source == SessionSource.HEAVY }.toSet()
                    }
                    "getSessionsBetween" -> {
                        val from = args[0] as Instant
                        val to = args[1] as Instant
                        val matched = sessions.values
                            .filter { !it.date.isBefore(from) && !it.date.isAfter(to) }
                            .sortedByDescending { it.date }
                            .map { s ->
                                val sLogs = logs.values.filter { it.sessionId == s.id }.sortedBy { it.order }
                                s to sLogs.map { l -> l to sets.values.filter { it.workoutLogId == l.id } }
                            }
                        flowOf(matched)
                    }
                    "commitHeavyImport" -> {
                        val customExercises = args[0] as List<Exercise>
                        val newMappings = args[1] as List<HeavyExerciseMapping>
                        val sessionIdsToDelete = args[2] as List<String>
                        val newSessions = args[3] as List<WorkoutSession>
                        val newLogs = args[4] as List<WorkoutLog>
                        val newSets = args[5] as List<SetLog>

                        customExercises.forEach { catalog[it.id] = it }
                        newMappings.forEach { mappings[it.normalizedTitle] = it }
                        sessionIdsToDelete.forEach { sid ->
                            sessions.remove(sid)
                            val removedLogIds = logs.values.filter { it.sessionId == sid }.map { it.id }
                            removedLogIds.forEach { lid ->
                                logs.remove(lid)
                                sets.entries.removeAll { it.value.workoutLogId == lid }
                            }
                        }
                        newSessions.forEach { sessions[it.id] = it }
                        newLogs.forEach { logs[it.id] = it }
                        newSets.forEach { sets[it.id] = it }

                        // Mirror WorkoutRepositoryImpl's accomplishment recomputation
                        val affected = newLogs.map { it.exerciseId }.distinct().toSet()
                        if (sessionIdsToDelete.isNotEmpty()) {
                            affected.forEach { accomplishments.remove(it) }
                            sessions.values.sortedBy { it.date }.forEach { s ->
                                logs.values.filter { it.sessionId == s.id && it.exerciseId in affected }.forEach { l ->
                                    val lSets = sets.values.filter { it.workoutLogId == l.id }
                                    accomplishments[l.exerciseId] = AccomplishmentEngine.evaluateAccomplishments(
                                        exerciseId = l.exerciseId,
                                        currentAccomplishments = accomplishments[l.exerciseId],
                                        completedSets = lSets,
                                        sessionDate = s.date
                                    )
                                }
                            }
                        } else {
                            val dateById = newSessions.associate { it.id to it.date }
                            newLogs.sortedBy { dateById[it.sessionId] ?: Instant.EPOCH }.forEach { l ->
                                val lSets = newSets.filter { it.workoutLogId == l.id }
                                accomplishments[l.exerciseId] = AccomplishmentEngine.evaluateAccomplishments(
                                    exerciseId = l.exerciseId,
                                    currentAccomplishments = accomplishments[l.exerciseId],
                                    completedSets = lSets,
                                    sessionDate = dateById[l.sessionId] ?: Instant.now()
                                )
                            }
                        }
                        Unit
                    }
                    else -> throw UnsupportedOperationException("Unexpected repo call: ${method.name}")
                }
            } as WorkoutRepository
        }
    }
}
