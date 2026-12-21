package com.neon.ascent.core.data.repository

import android.content.ContextWrapper
import com.google.gson.Gson
import com.neon.ascent.core.data.local.dao.RoutineExerciseWithOrder
import com.neon.ascent.core.data.local.dao.WorkoutDao
import com.neon.ascent.core.data.local.dao.WorkoutRoutineWithDetails
import com.neon.ascent.core.data.local.entity.ExerciseDefinitionEntity
import com.neon.ascent.core.data.local.entity.RoutineAugmentCrossRef
import com.neon.ascent.core.data.local.entity.RoutineExerciseCrossRef
import com.neon.ascent.core.data.local.entity.RoutineExerciseCustomizationDto
import com.neon.ascent.core.data.local.entity.RoutineSetEntity
import com.neon.ascent.core.data.local.entity.UserRoutineCustomizationEntity
import com.neon.ascent.core.data.local.entity.WorkoutRoutineEntity
import com.neon.ascent.core.data.mapper.toDomain
import com.neon.ascent.core.domain.workout.models.RoutineExercise
import com.neon.ascent.core.domain.workout.models.RoutineSet
import com.neon.ascent.core.domain.workout.models.SetType
import com.neon.ascent.core.domain.workout.models.WorkoutProtocol
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.runBlocking
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test
import java.lang.reflect.Proxy
import java.time.Instant

class WorkoutRoutinePersistenceTest {

    private object TestContext : ContextWrapper(null)

    private class FakeRoutineStore {
        val exercises = linkedMapOf<String, ExerciseDefinitionEntity>()
        val routines = linkedMapOf<String, WorkoutRoutineEntity>()
        val crossRefs = mutableListOf<RoutineExerciseCrossRef>()
        val sets = mutableListOf<RoutineSetEntity>()
        val customizations = linkedMapOf<String, UserRoutineCustomizationEntity>()
        private val revision = MutableStateFlow(0)

        fun bump() {
            revision.value++
        }

        fun buildDao(): WorkoutDao {
            return Proxy.newProxyInstance(
                WorkoutDao::class.java.classLoader,
                arrayOf(WorkoutDao::class.java)
            ) { _, method, args ->
                when (method.name) {
                    "getAllRoutines" -> revision.map {
                        routines.values.map { routineEntity ->
                            val exWithOrder = crossRefs
                                .filter { it.routineId == routineEntity.id }
                                .mapNotNull { ref ->
                                    exercises[ref.exerciseId]?.let { RoutineExerciseWithOrder(ref, it) }
                                }
                            val routineSets = sets.filter { it.routineId == routineEntity.id }
                            WorkoutRoutineWithDetails(
                                routine = routineEntity,
                                exercisesWithOrder = exWithOrder,
                                routineSets = routineSets,
                                augmentsWithOrder = emptyList()
                            )
                        }
                    }
                    "getAllRoutineCustomizations" -> revision.map { customizations.values.toList() }
                    "getExerciseDefinitions" -> revision.map { exercises.values.toList() }
                    "insertFullRoutine" -> {
                        val routine = args[0] as WorkoutRoutineEntity
                        @Suppress("UNCHECKED_CAST")
                        val refs = args[1] as List<RoutineExerciseCrossRef>
                        @Suppress("UNCHECKED_CAST")
                        val routineSets = args[2] as List<RoutineSetEntity>
                        @Suppress("UNCHECKED_CAST")
                        val augmentRefs = args[3] as List<RoutineAugmentCrossRef>
                        sets.removeAll { it.routineId == routine.id }
                        crossRefs.removeAll { it.routineId == routine.id }
                        routines[routine.id] = routine
                        crossRefs.addAll(refs)
                        sets.addAll(routineSets)
                        // augmentRefs unused in these tests
                        augmentRefs.size
                        bump()
                    }
                    "upsertRoutineCustomization" -> {
                        val cust = args[0] as UserRoutineCustomizationEntity
                        customizations[cust.routineId] = cust
                        bump()
                    }
                    "deleteRoutineCustomization" -> {
                        val routineId = args[0] as String
                        customizations.remove(routineId)
                        bump()
                    }
                    "deleteRoutine" -> {
                        val routineId = args[0] as String
                        routines.remove(routineId)
                        crossRefs.removeAll { it.routineId == routineId }
                        sets.removeAll { it.routineId == routineId }
                        bump()
                    }
                    else -> throw UnsupportedOperationException("Unexpected WorkoutDao call: ${method.name}")
                }
            } as WorkoutDao
        }
    }

    private fun exerciseEntity(id: String, name: String) = ExerciseDefinitionEntity(
        id = id,
        name = name,
        description = "",
        cues = emptyList(),
        muscleGroups = listOf("Chest"),
        equipment = listOf("Barbell"),
        gifAssetPath = null,
        isLockedClassic = false,
        injurySubstitutions = emptyList(),
        familyId = id,
        familyName = name,
        implement = "BARBELL"
    )

    @Test
    fun `getAllRoutines resolves legacy substituted exercises from exercise_definitions instead of dropping them`() = runBlocking {
        val store = FakeRoutineStore()
        val bench = exerciseEntity("bench_press", "Bench Press")
        val ohp = exerciseEntity("military_press", "Military Press")
        val inclineDb = exerciseEntity("incline_db_press", "Incline DB Press")
        store.exercises[bench.id] = bench
        store.exercises[ohp.id] = ohp
        store.exercises[inclineDb.id] = inclineDb

        val routineId = "routine_cybercrapp_a"
        store.routines[routineId] = WorkoutRoutineEntity(
            id = routineId,
            name = "CyberCrapp A (Push)",
            description = null,
            protocol = WorkoutProtocol.CYBER_CRAPP.name,
            createdAt = Instant.now(),
            isSystem = true,
            isAddedToLibrary = true
        )
        store.crossRefs.add(RoutineExerciseCrossRef(routineId, bench.id, 0))
        store.crossRefs.add(RoutineExerciseCrossRef(routineId, ohp.id, 1))
        store.sets.add(RoutineSetEntity("s1", routineId, bench.id, 0, SetType.WARMUP.name, 0f, 0))
        store.sets.add(RoutineSetEntity("s2", routineId, bench.id, 1, SetType.WARMUP.name, 0f, 0))
        store.sets.add(RoutineSetEntity("s3", routineId, bench.id, 2, SetType.REST_PAUSE.name, 0f, 0))

        // Legacy customization swapping bench_press -> incline_db_press
        val dtos = listOf(
            RoutineExerciseCustomizationDto(exerciseId = inclineDb.id, customSetCount = 3, sortOrder = 0),
            RoutineExerciseCustomizationDto(exerciseId = ohp.id, customSetCount = 3, sortOrder = 1)
        )
        store.customizations[routineId] = UserRoutineCustomizationEntity(
            routineId = routineId,
            customExercisesJson = Gson().toJson(dtos),
            updatedAt = Instant.now()
        )
        store.bump()

        val repo = WorkoutRepositoryImpl(store.buildDao(), TestContext)
        val loaded = repo.getAllRoutines().first().single()

        assertEquals(listOf("incline_db_press", "military_press"), loaded.exercises.map { it.exercise.id })
        assertEquals(
            listOf(SetType.WARMUP, SetType.WARMUP, SetType.REST_PAUSE),
            loaded.exercises.first().sets.map { it.type }
        )
    }

    @Test
    fun `saveRoutine clears stale routine customization so added exercises persist on subsequent loads`() = runBlocking {
        val store = FakeRoutineStore()
        val bench = exerciseEntity("bench_press", "Bench Press")
        val ohp = exerciseEntity("military_press", "Military Press")
        val cableFly = exerciseEntity("cable_fly", "Cable Fly")
        store.exercises[bench.id] = bench
        store.exercises[ohp.id] = ohp
        store.exercises[cableFly.id] = cableFly

        val routineId = "routine_cybercrapp_a"
        store.routines[routineId] = WorkoutRoutineEntity(
            id = routineId,
            name = "CyberCrapp A (Push)",
            description = null,
            protocol = WorkoutProtocol.CYBER_CRAPP.name,
            createdAt = Instant.now(),
            isSystem = true,
            isAddedToLibrary = true
        )
        store.crossRefs.add(RoutineExerciseCrossRef(routineId, bench.id, 0))
        store.crossRefs.add(RoutineExerciseCrossRef(routineId, ohp.id, 1))

        // Pre-existing stale customization containing only bench + ohp
        val staleDtos = listOf(
            RoutineExerciseCustomizationDto(exerciseId = bench.id, customSetCount = 3, sortOrder = 0),
            RoutineExerciseCustomizationDto(exerciseId = ohp.id, customSetCount = 3, sortOrder = 1)
        )
        store.customizations[routineId] = UserRoutineCustomizationEntity(
            routineId = routineId,
            customExercisesJson = Gson().toJson(staleDtos),
            updatedAt = Instant.now()
        )
        store.bump()

        val repo = WorkoutRepositoryImpl(store.buildDao(), TestContext)
        val current = repo.getAllRoutines().first().single()

        // Save updated routine with newly added cable_fly
        val updated = current.copy(
            exercises = current.exercises + RoutineExercise(
                exercise = cableFly.toDomain(),
                sets = listOf(
                    RoutineSet(type = SetType.WARMUP),
                    RoutineSet(type = SetType.WARMUP),
                    RoutineSet(type = SetType.REST_PAUSE, weight = 40f, reps = 12)
                )
            )
        )
        repo.saveRoutine(updated)

        assertTrue(store.customizations.isEmpty())
        val reloaded = repo.getAllRoutines().first().single()
        assertEquals(listOf("bench_press", "military_press", "cable_fly"), reloaded.exercises.map { it.exercise.id })
        assertEquals(
            listOf(SetType.WARMUP, SetType.WARMUP, SetType.REST_PAUSE),
            reloaded.exercises.last().sets.map { it.type }
        )
    }
}
