package com.neon.ascent.feature.codex.ui.importer

import com.neon.ascent.core.domain.repository.WorkoutRepository
import com.neon.ascent.core.domain.workout.importer.ExerciseResolution
import com.neon.ascent.core.domain.workout.importer.HeavyExerciseMapping
import com.neon.ascent.core.domain.workout.importer.HeavyImportUseCase
import com.neon.ascent.core.domain.workout.importer.HeavyOverlapDetector
import com.neon.ascent.core.domain.workout.importer.OverlapResolution
import com.neon.ascent.core.domain.workout.models.Exercise
import com.neon.ascent.core.domain.workout.models.Implement
import com.neon.ascent.core.domain.workout.models.MovementType
import com.neon.ascent.core.domain.workout.models.SessionSource
import com.neon.ascent.core.domain.workout.models.SetLog
import com.neon.ascent.core.domain.workout.models.Stance
import com.neon.ascent.core.domain.workout.models.WorkoutLog
import com.neon.ascent.core.domain.workout.models.WorkoutProtocol
import com.neon.ascent.core.domain.workout.models.WorkoutSession
import kotlinx.coroutines.flow.flowOf
import kotlinx.coroutines.runBlocking
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertTrue
import org.junit.Test
import java.lang.reflect.Proxy
import java.time.Instant
import java.time.ZoneOffset

class HeavyImportStateMachineTest {

    private val benchExercise = Exercise(
        id = "bench_barbell",
        name = "Barbell Bench Press",
        description = "",
        cues = emptyList(),
        muscleGroups = listOf("Chest", "Triceps"),
        equipment = listOf("barbell"),
        movementType = MovementType.COMPOUND_UPPER,
        familyId = "fam_bench",
        familyName = "Bench Press",
        implement = Implement.BARBELL
    )

    private val rowExercise = Exercise(
        id = "row_barbell",
        name = "Barbell Row",
        description = "",
        cues = emptyList(),
        muscleGroups = listOf("Upper Back", "Lats"),
        equipment = listOf("barbell"),
        movementType = MovementType.BACK_THICKNESS,
        familyId = "fam_row",
        familyName = "Row",
        implement = Implement.BARBELL
    )

    private val sampleCleanCsv = """
        title,start_time,end_time,exercise_title,set_index,set_type,weight_lbs,reps,notes
        "Upper A","10 Jan 2026, 17:00","10 Jan 2026, 17:45","Bench Press (Barbell)",0,warmup,135,8,"Warmup"
        "Upper A","10 Jan 2026, 17:00","10 Jan 2026, 17:45","Bench Press (Barbell)",1,normal,225,5,"Top set"
        "Upper A","10 Jan 2026, 17:00","10 Jan 2026, 17:45","Barbell Row",0,normal,185,8,""
        "Upper B","14 Jan 2026, 18:00","14 Jan 2026, 18:40","Bench Press (Barbell)",0,normal,230,5,""
    """.trimIndent()

    private val sampleUnknownAndOverlapCsv = """
        title,start_time,end_time,exercise_title,set_index,set_type,weight_lbs,reps,notes
        "Push Day","10 Jan 2026, 17:00","10 Jan 2026, 17:50","Bench Press (Barbell)",0,normal,225,5,""
        "Push Day","10 Jan 2026, 17:00","10 Jan 2026, 17:50","Zirconia Thruster Machine",0,normal,140,10,""
        "Pull Day","12 Jan 2026, 17:00","12 Jan 2026, 17:45","Barbell Row",0,normal,190,8,""
    """.trimIndent()

    @Test
    fun cleanSampleCsv_previewsBeforeWrite_commitsAndIsIdempotentOnReimport(): Unit = runBlocking {
        val fake = FakeImportStore(initialCatalog = listOf(benchExercise, rowExercise))
        val machine = createStateMachine(fake)

        machine.parseCsvContent(
            fileName = "heavy_clean.csv",
            csvContent = sampleCleanCsv,
            zoneId = ZoneOffset.UTC
        )

        val previewState = machine.uiState.value
        assertEquals(HeavyImportStep.PREVIEW, previewState.step)
        assertEquals("heavy_clean.csv", previewState.selectedFileName)
        assertNotNull(previewState.preview)
        assertEquals(2, previewState.preview!!.parseResult.summary.sessionCount)
        assertEquals(4, previewState.preview!!.parseResult.summary.totalSetCount)
        assertEquals(2, previewState.preview!!.parseResult.summary.uniqueExerciseCount)
        assertEquals(0, previewState.unresolvedUnknownCount)
        assertFalse(previewState.preview!!.overlapAnalysis.hasOverlaps)
        assertEquals(0, fake.commitCalls)

        machine.proceedFromPreview()

        val completeState = machine.uiState.value
        assertEquals(HeavyImportStep.COMPLETE, completeState.step)
        val result = completeState.commitResult!!
        assertEquals(2, result.importedSessionCount)
        assertEquals(4, result.importedSetCount)
        assertEquals(0, result.skippedOverlapCount)
        assertEquals(1, fake.commitCalls)
        assertTrue(fake.sessions.values.all { it.first.source == SessionSource.HEAVY })
        assertTrue(fake.sessions.values.flatMap { it.second }.flatMap { it.second }.all { it.clusterMiniSetIndex == null })

        // Re-importing the exact same CSV is a pure no-op
        machine.parseCsvContent("heavy_clean.csv", sampleCleanCsv, ZoneOffset.UTC)
        assertEquals(HeavyImportStep.PREVIEW, machine.uiState.value.step)
        assertEquals(2, machine.uiState.value.preview!!.overlapAnalysis.alreadyImportedCandidates.size)
        assertFalse(machine.uiState.value.hasActionableCandidates)

        machine.proceedFromPreview()
        assertEquals(HeavyImportStep.COMPLETE, machine.uiState.value.step)
        assertTrue(machine.uiState.value.commitResult!!.isNoOp)
        assertEquals(2, machine.uiState.value.commitResult!!.skippedAlreadyImportedCount)
        assertEquals(1, fake.commitCalls)
    }

    @Test
    fun unknownExerciseAndOverlap_guidesUserThroughSlottedCustomAndSkipDefault(): Unit = runBlocking {
        val existingNativeSession = WorkoutSession(
            id = "native_jan12",
            date = Instant.parse("2026-01-12T17:15:00Z"),
            protocol = WorkoutProtocol.CYBER_CRAPP,
            durationSeconds = 2700,
            source = SessionSource.NATIVE
        )
        val fake = FakeImportStore(
            initialCatalog = listOf(benchExercise, rowExercise),
            initialSessions = listOf(existingNativeSession to emptyList())
        )
        val machine = createStateMachine(fake)

        machine.parseCsvContent("heavy_overlap.csv", sampleUnknownAndOverlapCsv, ZoneOffset.UTC)

        val previewState = machine.uiState.value
        assertEquals(HeavyImportStep.PREVIEW, previewState.step)
        assertEquals(1, previewState.unresolvedUnknownCount)
        assertTrue(previewState.preview!!.overlapAnalysis.hasOverlaps)
        assertEquals(1, previewState.preview!!.overlapAnalysis.overlapCount)
        assertEquals(0, fake.commitCalls)

        // Step 1: proceed from preview routes to unknown confirmation
        machine.proceedFromPreview()
        assertEquals(HeavyImportStep.RESOLVE_UNKNOWNS, machine.uiState.value.step)

        val unknownNorm = previewState.preview!!.unknownExercises.single().normalizedTitle
        machine.setExerciseResolution(
            normalizedTitle = unknownNorm,
            resolution = ExerciseResolution.CreateCustomFamily(
                name = "Zirconia Thruster Machine",
                slotId = "vertical_press",
                implement = Implement.MACHINE,
                stance = Stance.SEATED
            )
        )
        assertEquals(0, machine.uiState.value.unresolvedUnknownCount)

        // Step 2: proceed from unknowns routes to mandatory overlap confirmation with Skip default
        machine.proceedFromUnknowns()
        val overlapState = machine.uiState.value
        assertEquals(HeavyImportStep.CONFIRM_OVERLAPS, overlapState.step)
        assertEquals(OverlapResolution.SKIP_OVERLAPS, overlapState.selectedOverlapResolution)
        assertEquals(0, fake.commitCalls)

        // Step 3: confirm default Skip overlaps
        machine.confirmOverlapChoice()

        val completeState = machine.uiState.value
        assertEquals(HeavyImportStep.COMPLETE, completeState.step)
        val result = completeState.commitResult!!
        assertEquals(1, result.importedSessionCount)
        assertEquals(1, result.skippedOverlapCount)
        assertEquals(0, result.replacedSessionCount)
        assertEquals(1, result.createdCustomExerciseCount)
        assertTrue("native_jan12" in fake.sessions)
        assertTrue(fake.catalog.any { it.isCustom && it.name == "Zirconia Thruster Machine" })
        assertTrue(fake.mappings.any { it.normalizedTitle == unknownNorm })
    }

    @Test
    fun overlapCancel_closesSheetWithoutAnyWrites(): Unit = runBlocking {
        val existingNative = WorkoutSession(
            id = "native_jan10",
            date = Instant.parse("2026-01-10T17:10:00Z"),
            protocol = WorkoutProtocol.FIVE_THREE_ONE,
            durationSeconds = 3000,
            source = SessionSource.NATIVE
        )
        val fake = FakeImportStore(
            initialCatalog = listOf(benchExercise, rowExercise),
            initialSessions = listOf(existingNative to emptyList())
        )
        val machine = createStateMachine(fake)

        machine.parseCsvContent("heavy_clean.csv", sampleCleanCsv, ZoneOffset.UTC)
        machine.proceedFromPreview()
        assertEquals(HeavyImportStep.CONFIRM_OVERLAPS, machine.uiState.value.step)

        machine.selectOverlapResolution(OverlapResolution.CANCEL)
        machine.confirmOverlapChoice()

        assertFalse(machine.uiState.value.isSheetOpen)
        assertEquals(HeavyImportStep.IDLE, machine.uiState.value.step)
        assertEquals(0, fake.commitCalls)
        assertTrue("native_jan10" in fake.sessions)
    }

    @Test
    fun overlapReplace_removesCollidingSessionAndWritesIncoming(): Unit = runBlocking {
        val existingNative = WorkoutSession(
            id = "native_jan10",
            date = Instant.parse("2026-01-10T17:10:00Z"),
            protocol = WorkoutProtocol.FIVE_THREE_ONE,
            durationSeconds = 3000,
            source = SessionSource.NATIVE
        )
        val fake = FakeImportStore(
            initialCatalog = listOf(benchExercise, rowExercise),
            initialSessions = listOf(existingNative to emptyList())
        )
        val machine = createStateMachine(fake)

        machine.parseCsvContent("heavy_clean.csv", sampleCleanCsv, ZoneOffset.UTC)
        machine.proceedFromPreview()
        assertEquals(HeavyImportStep.CONFIRM_OVERLAPS, machine.uiState.value.step)

        machine.selectOverlapResolution(OverlapResolution.REPLACE_OVERLAPS)
        machine.confirmOverlapChoice()

        val result = machine.uiState.value.commitResult!!
        assertEquals(HeavyImportStep.COMPLETE, machine.uiState.value.step)
        assertEquals(2, result.importedSessionCount)
        assertEquals(1, result.replacedSessionCount)
        assertFalse("native_jan10" in fake.sessions)
    }

    @Test
    fun emptyOrMalformedCsv_showsCalmNoticeWithNoErrorWording(): Unit = runBlocking {
        val fake = FakeImportStore(initialCatalog = listOf(benchExercise))
        val machine = createStateMachine(fake)

        machine.parseCsvContent("bad.csv", "title,start_time,exercise_title\n\"Broken\",\"not-a-date\",\"Bench\"", ZoneOffset.UTC)

        val state = machine.uiState.value
        assertEquals(HeavyImportStep.NOTICE, state.step)
        assertNotNull(state.noticeTitle)
        assertNotNull(state.noticeMessage)
        assertFalse(state.noticeTitle!!.contains("error", ignoreCase = true))
        assertFalse(state.noticeMessage!!.contains("error", ignoreCase = true))
        assertEquals(0, fake.commitCalls)
    }

    private fun createStateMachine(store: FakeImportStore): HeavyImportStateMachine {
        val repo = store.asRepository()
        val detector = HeavyOverlapDetector(repo)
        val useCase = HeavyImportUseCase(repo, detector)
        return HeavyImportStateMachine(useCase)
    }

    private class FakeImportStore(
        initialCatalog: List<Exercise> = emptyList(),
        initialSessions: List<Pair<WorkoutSession, List<Pair<WorkoutLog, List<SetLog>>>>> = emptyList()
    ) {
        val catalog = initialCatalog.toMutableList()
        val mappings = mutableListOf<HeavyExerciseMapping>()
        val sessions = linkedMapOf<String, Pair<WorkoutSession, List<Pair<WorkoutLog, List<SetLog>>>>>().apply {
            initialSessions.forEach { put(it.first.id, it) }
        }
        var commitCalls = 0

        @Suppress("UNCHECKED_CAST")
        fun asRepository(): WorkoutRepository = Proxy.newProxyInstance(
            WorkoutRepository::class.java.classLoader,
            arrayOf(WorkoutRepository::class.java)
        ) { _, method, args ->
            when (method.name) {
                "getSessionsBetween" -> {
                    val start = args[0] as Instant
                    val end = args[1] as Instant
                    val matched = sessions.values.filter { (s, _) ->
                        !s.date.isBefore(start) && !s.date.isAfter(end)
                    }
                    flowOf(matched)
                }
                "getExerciseDefinitions" -> flowOf(catalog.toList())
                "getHeavyExerciseMappings" -> mappings.toList()
                "getExistingHeavySessionIds" -> {
                    val ids = args[0] as List<String>
                    ids.filter { id ->
                        sessions[id]?.first?.source == SessionSource.HEAVY
                    }.toSet()
                }
                "commitHeavyImport" -> {
                    commitCalls++
                    val customExercises = args[0] as List<Exercise>
                    val newMappings = args[1] as List<HeavyExerciseMapping>
                    val deletes = args[2] as List<String>
                    val newSessions = args[3] as List<WorkoutSession>
                    val newLogs = args[4] as List<WorkoutLog>
                    val newSets = args[5] as List<SetLog>

                    catalog.addAll(customExercises)
                    newMappings.forEach { m ->
                        mappings.removeAll { it.normalizedTitle == m.normalizedTitle }
                        mappings.add(m)
                    }
                    deletes.forEach { sessions.remove(it) }

                    val setsByLog = newSets.groupBy { it.workoutLogId }
                    val logsBySession = newLogs.groupBy { it.sessionId }
                    newSessions.forEach { s ->
                        val logs = logsBySession[s.id].orEmpty().map { log ->
                            log to setsByLog[log.id].orEmpty()
                        }
                        sessions[s.id] = s to logs
                    }
                    Unit
                }
                else -> throw UnsupportedOperationException("Unexpected call: ${method.name}")
            }
        } as WorkoutRepository
    }
}
