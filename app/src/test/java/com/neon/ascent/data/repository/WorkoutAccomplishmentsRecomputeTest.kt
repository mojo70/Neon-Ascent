package com.neon.ascent.data.repository

import android.content.ContextWrapper
import com.neon.ascent.core.data.local.dao.WorkoutDao
import com.neon.ascent.core.data.local.dao.WorkoutLogWithSets
import com.neon.ascent.core.data.local.dao.WorkoutSessionWithLogs
import com.neon.ascent.core.data.local.entity.ExerciseAccomplishmentsEntity
import com.neon.ascent.core.data.local.entity.SetLogEntity
import com.neon.ascent.core.data.local.entity.WorkoutLogEntity
import com.neon.ascent.core.data.local.entity.WorkoutSessionEntity
import com.neon.ascent.core.data.repository.WorkoutRepositoryImpl
import kotlinx.coroutines.flow.flowOf
import kotlinx.coroutines.runBlocking
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Test
import java.lang.reflect.Proxy
import java.time.Instant

class WorkoutAccomplishmentsRecomputeTest {

    @Test
    fun `recomputeAllAccomplishments repairs stretch-polluted Hinge e1RM without losing workout data`() = runBlocking {
        val sessionDate = Instant.parse("2026-12-08T14:00:00Z")

        val sessions = listOf(
            WorkoutSessionWithLogs(
                session = WorkoutSessionEntity(
                    id = "session_1",
                    date = sessionDate,
                    protocol = "CYBER_CRAPP",
                    durationSeconds = 3600L,
                    notes = null,
                    experienceLevel = "ADVANCED",
                    somatotype = "MESOMORPH"
                ),
                logs = listOf(
                    WorkoutLogWithSets(
                        log = WorkoutLogEntity(
                            id = "log_rdl",
                            sessionId = "session_1",
                            exerciseId = "romanian_deadlift_barbell",
                            order = 0,
                            exerciseName = "Romanian Deadlift (Barbell)",
                            protocolOverride = null
                        ),
                        sets = listOf(
                            SetLogEntity(
                                id = "set_work",
                                workoutLogId = "log_rdl",
                                weight = 330f,
                                reps = 5,
                                setType = "NORMAL",
                                isCompleted = true,
                                rir = 1,
                                isWarmup = false,
                                timestamp = sessionDate,
                                clusterMiniSetIndex = null,
                                isLengthenedPartial = false,
                                isLoadedStretch = false,
                                stretchDurationSeconds = null
                            ),
                            SetLogEntity(
                                id = "set_partial",
                                workoutLogId = "log_rdl",
                                weight = 330f,
                                reps = 4,
                                setType = "PARTIAL",
                                isCompleted = true,
                                rir = 0,
                                isWarmup = false,
                                timestamp = sessionDate.plusSeconds(30),
                                clusterMiniSetIndex = null,
                                isLengthenedPartial = true,
                                isLoadedStretch = false,
                                stretchDurationSeconds = null
                            ),
                            SetLogEntity(
                                id = "set_stretch",
                                workoutLogId = "log_rdl",
                                weight = 330f,
                                reps = 45,
                                setType = "STRETCH",
                                isCompleted = true,
                                rir = null,
                                isWarmup = false,
                                timestamp = sessionDate.plusSeconds(90),
                                clusterMiniSetIndex = null,
                                isLengthenedPartial = false,
                                isLoadedStretch = true,
                                stretchDurationSeconds = 45
                            )
                        )
                    ),
                    WorkoutLogWithSets(
                        log = WorkoutLogEntity(
                            id = "log_stretch_only",
                            sessionId = "session_1",
                            exerciseId = "stretch_only_ex",
                            order = 1,
                            exerciseName = "Stretch Only",
                            protocolOverride = null
                        ),
                        sets = listOf(
                            SetLogEntity(
                                id = "set_stretch_only",
                                workoutLogId = "log_stretch_only",
                                weight = 100f,
                                reps = 60,
                                setType = "STRETCH",
                                isCompleted = true,
                                rir = null,
                                isWarmup = false,
                                timestamp = sessionDate.plusSeconds(120),
                                clusterMiniSetIndex = null,
                                isLengthenedPartial = false,
                                isLoadedStretch = true,
                                stretchDurationSeconds = 60
                            )
                        )
                    )
                )
            )
        )

        val accomplishmentsStore = mutableMapOf(
            // Stale polluted row from before stretch/partial filtering (330 * (1 + 45/30) = 825 lbs)
            "romanian_deadlift_barbell" to ExerciseAccomplishmentsEntity(
                exerciseId = "romanian_deadlift_barbell",
                heaviestWeight = 330f,
                heaviestWeightReps = 45,
                heaviestWeightDate = sessionDate,
                maxEstimatedOneRepMax = 825f,
                maxOneRepMaxWeight = 330f,
                maxOneRepMaxReps = 45,
                maxOneRepMaxDate = sessionDate,
                maxSessionVolume = 17820f,
                maxSessionVolumeDate = sessionDate,
                maxRepsAtTopWeight = 45,
                topWeightForReps = 330f,
                bestClusterReps = 0,
                bestClusterWeight = 0f,
                bestClusterDate = null
            ),
            // Stale row for an exercise that only ever had a stretch set
            "stretch_only_ex" to ExerciseAccomplishmentsEntity(
                exerciseId = "stretch_only_ex",
                heaviestWeight = 100f,
                heaviestWeightReps = 60,
                heaviestWeightDate = sessionDate,
                maxEstimatedOneRepMax = 300f,
                maxOneRepMaxWeight = 100f,
                maxOneRepMaxReps = 60,
                maxOneRepMaxDate = sessionDate,
                maxSessionVolume = 6000f,
                maxSessionVolumeDate = sessionDate,
                maxRepsAtTopWeight = 60,
                topWeightForReps = 100f,
                bestClusterReps = 0,
                bestClusterWeight = 0f,
                bestClusterDate = null
            ),
            // Standalone accomplishment with no workout_logs should remain untouched
            "legacy_unbacked_ex" to ExerciseAccomplishmentsEntity(
                exerciseId = "legacy_unbacked_ex",
                heaviestWeight = 225f,
                heaviestWeightReps = 5,
                heaviestWeightDate = sessionDate,
                maxEstimatedOneRepMax = 262.5f,
                maxOneRepMaxWeight = 225f,
                maxOneRepMaxReps = 5,
                maxOneRepMaxDate = sessionDate,
                maxSessionVolume = 1125f,
                maxSessionVolumeDate = sessionDate,
                maxRepsAtTopWeight = 5,
                topWeightForReps = 225f,
                bestClusterReps = 0,
                bestClusterWeight = 0f,
                bestClusterDate = null
            )
        )

        val fakeDao = Proxy.newProxyInstance(
            WorkoutDao::class.java.classLoader,
            arrayOf(WorkoutDao::class.java)
        ) { _, method, args ->
            when (method.name) {
                "getAllSessionsWithDetails" -> flowOf(sessions)
                "replaceAccomplishmentsForExercises" -> {
                    @Suppress("UNCHECKED_CAST")
                    val toDelete = args[0] as List<String>
                    @Suppress("UNCHECKED_CAST")
                    val toUpsert = args[1] as List<ExerciseAccomplishmentsEntity>
                    toDelete.forEach { accomplishmentsStore.remove(it) }
                    toUpsert.forEach { accomplishmentsStore[it.exerciseId] = it }
                }
                else -> throw UnsupportedOperationException("Unexpected DAO call: ${method.name}")
            }
        } as WorkoutDao

        val repo = WorkoutRepositoryImpl(fakeDao, ContextWrapper(null))
        repo.recomputeAllAccomplishments()

        // RDL repaired from 825 lbs (45s stretch) to 385 lbs (5 reps @ 330 lbs)
        val rdl = accomplishmentsStore["romanian_deadlift_barbell"]
        assertNotNull(rdl)
        assertEquals(385f, rdl!!.maxEstimatedOneRepMax, 0.01f)
        assertEquals(330f, rdl.maxOneRepMaxWeight, 0.01f)
        assertEquals(5, rdl.maxOneRepMaxReps)
        assertEquals(330f, rdl.heaviestWeight, 0.01f)
        assertEquals(5, rdl.heaviestWeightReps)

        // Stretch-only exercise stale accomplishment removed
        assertNull(accomplishmentsStore["stretch_only_ex"])

        // Unbacked row preserved without data loss
        assertNotNull(accomplishmentsStore["legacy_unbacked_ex"])
        assertEquals(262.5f, accomplishmentsStore["legacy_unbacked_ex"]!!.maxEstimatedOneRepMax, 0.01f)
    }
}
