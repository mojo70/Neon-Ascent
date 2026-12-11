package com.neon.ascent.core.data.local.dao

import androidx.room.*
import com.neon.ascent.core.data.local.entity.*
import kotlinx.coroutines.flow.Flow
import java.time.Instant

@Dao
interface WorkoutDao {
    @Upsert
    suspend fun upsertSession(session: WorkoutSessionEntity)

    @Query("SELECT * FROM workout_sessions ORDER BY date DESC")
    fun getAllSessions(): Flow<List<WorkoutSessionEntity>>

    @Query("SELECT * FROM workout_sessions WHERE id = :sessionId")
    suspend fun getSessionById(sessionId: String): WorkoutSessionEntity?

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun insertExerciseDefinition(exercise: ExerciseDefinitionEntity)

    @Query("DELETE FROM exercise_definitions WHERE id = :id AND isCustom = 1")
    suspend fun deleteCustomExerciseDefinition(id: String)

    @Query("SELECT * FROM exercise_definitions")
    fun getExerciseDefinitions(): Flow<List<ExerciseDefinitionEntity>>

    @Query("SELECT * FROM exercise_definitions WHERE familyId = :familyId")
    fun getExercisesByFamily(familyId: String): Flow<List<ExerciseDefinitionEntity>>

    @Upsert
    suspend fun upsertWorkoutLog(log: WorkoutLogEntity)

    @Upsert
    suspend fun upsertWorkoutLogs(logs: List<WorkoutLogEntity>)

    @Upsert
    suspend fun upsertSetLog(set: SetLogEntity)

    @Upsert
    suspend fun upsertSetLogs(sets: List<SetLogEntity>)

    @Transaction
    @Query("SELECT * FROM workout_logs WHERE sessionId = :sessionId ORDER BY `order` ASC")
    fun getLogsForSession(sessionId: String): Flow<List<WorkoutLogWithSets>>

    @Query("SELECT * FROM set_logs WHERE workoutLogId = :workoutLogId ORDER BY timestamp ASC")
    fun getSetsForLog(workoutLogId: String): Flow<List<SetLogEntity>>

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun insertUserProfile(profile: UserWorkoutProfileEntity)

    @Query("SELECT * FROM user_workout_profiles WHERE userId = :userId")
    fun getUserProfile(userId: String): Flow<UserWorkoutProfileEntity?>

    @Query("SELECT * FROM user_workout_profiles")
    fun getAllUserProfiles(): Flow<List<UserWorkoutProfileEntity>>

    @Query("DELETE FROM user_workout_profiles WHERE userId = :userId")
    suspend fun deleteUserProfile(userId: String)

    @Upsert
    suspend fun upsertRoutineCustomization(customization: UserRoutineCustomizationEntity)

    @Query("SELECT * FROM user_routine_customizations WHERE routineId = :routineId")
    fun getRoutineCustomization(routineId: String): Flow<UserRoutineCustomizationEntity?>

    @Query("SELECT * FROM user_routine_customizations")
    fun getAllRoutineCustomizations(): Flow<List<UserRoutineCustomizationEntity>>

    @Query("DELETE FROM user_routine_customizations WHERE routineId = :routineId")
    suspend fun deleteRoutineCustomization(routineId: String)

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun insertDeloadWindow(window: DeloadWindowEntity)

    @Query("SELECT * FROM deload_windows WHERE userId = :userId AND status = 'ACTIVE' ORDER BY start DESC LIMIT 1")
    fun getActiveDeloadWindow(userId: String): Flow<DeloadWindowEntity?>

    @Query("SELECT * FROM deload_windows WHERE userId = :userId ORDER BY start DESC LIMIT 1")
    fun getLatestDeloadWindow(userId: String): Flow<DeloadWindowEntity?>

    @Query("SELECT * FROM deload_windows")
    fun getAllDeloadWindows(): Flow<List<DeloadWindowEntity>>

    @Query("UPDATE deload_windows SET status = :status WHERE userId = :userId AND status = 'ACTIVE'")
    suspend fun updateActiveDeloadWindowStatus(userId: String, status: String)

    @Query("UPDATE deload_windows SET `end` = :endedAt, status = 'COMPLETED' WHERE userId = :userId AND status = 'ACTIVE'")
    suspend fun endActiveDeloadWindow(userId: String, endedAt: Instant)

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun insertProgressionState(state: ProgressionStateEntity)

    @Query("SELECT * FROM progression_states WHERE exerciseId = :exerciseId")
    fun getProgressionState(exerciseId: String): Flow<ProgressionStateEntity?>

    @Query("SELECT * FROM progression_states WHERE consecutiveMisses >= 2")
    fun getStalledProgressionStates(): Flow<List<ProgressionStateEntity>>

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun insertAccomplishments(entity: ExerciseAccomplishmentsEntity)

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun insertAccomplishmentsBatch(entities: List<ExerciseAccomplishmentsEntity>)

    @Query("DELETE FROM exercise_accomplishments WHERE exerciseId IN (:exerciseIds)")
    suspend fun deleteAccomplishmentsForExercises(exerciseIds: List<String>)

    @Transaction
    suspend fun replaceAccomplishmentsForExercises(
        exerciseIdsToDelete: List<String>,
        updatedEntities: List<ExerciseAccomplishmentsEntity>
    ) {
        exerciseIdsToDelete.chunked(500).forEach { chunk ->
            deleteAccomplishmentsForExercises(chunk)
        }
        if (updatedEntities.isNotEmpty()) {
            insertAccomplishmentsBatch(updatedEntities)
        }
    }

    @Query("SELECT * FROM exercise_accomplishments WHERE exerciseId = :exerciseId")
    fun getAccomplishments(exerciseId: String): Flow<ExerciseAccomplishmentsEntity?>

    @Query("SELECT * FROM exercise_accomplishments")
    fun getAllAccomplishments(): Flow<List<ExerciseAccomplishmentsEntity>>

    @Transaction
    @Query("SELECT * FROM workout_routines")
    fun getAllRoutines(): Flow<List<WorkoutRoutineWithDetails>>

    @Query("SELECT isAddedToLibrary FROM workout_routines WHERE id = :id")
    suspend fun getRoutineLibraryStatus(id: String): Boolean?

    @Query("SELECT isAddedToLibrary FROM workout_augMENTS WHERE id = :id")
    suspend fun getAugmentLibraryStatus(id: String): Boolean?

    @Query("SELECT * FROM workout_routines WHERE id = :id")
    suspend fun getRoutineById(id: String): WorkoutRoutineEntity?

    @Query("SELECT * FROM workout_augments WHERE id = :id")
    suspend fun getAugmentById(id: String): WorkoutAugmentEntity?

    @Query("UPDATE workout_routines SET isAddedToLibrary = :status WHERE id = :id")
    suspend fun updateRoutineLibraryStatus(id: String, status: Boolean)

    @Query("UPDATE workout_augments SET isAddedToLibrary = :status WHERE id = :id")
    suspend fun updateAugmentLibraryStatus(id: String, status: Boolean)

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun insertRoutine(routine: WorkoutRoutineEntity)

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun insertRoutineExerciseCrossRef(crossRef: RoutineExerciseCrossRef)

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun insertRoutineAugmentCrossRef(crossRef: RoutineAugmentCrossRef)

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun insertRoutineSet(set: RoutineSetEntity)

    @Query("DELETE FROM routine_sets WHERE routineId = :routineId")
    suspend fun deleteRoutineSets(routineId: String)

    @Query("DELETE FROM routine_exercise_cross_ref WHERE routineId = :routineId")
    suspend fun deleteRoutineExerciseCrossRefs(routineId: String)

    @Query("DELETE FROM routine_augment_cross_ref WHERE routineId = :routineId")
    suspend fun deleteRoutineAugmentCrossRefs(routineId: String)

    @Transaction
    suspend fun insertFullRoutine(
        routine: WorkoutRoutineEntity,
        exerciseRefs: List<RoutineExerciseCrossRef>,
        routineSets: List<RoutineSetEntity>,
        augmentRefs: List<RoutineAugmentCrossRef>
    ) {
        deleteRoutineSets(routine.id)
        deleteRoutineExerciseCrossRefs(routine.id)
        deleteRoutineAugmentCrossRefs(routine.id)
        
        insertRoutine(routine)
        exerciseRefs.forEach { insertRoutineExerciseCrossRef(it) }
        routineSets.forEach { insertRoutineSet(it) }
        augmentRefs.forEach { insertRoutineAugmentCrossRef(it) }
    }

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun insertAugment(augment: WorkoutAugmentEntity)

    @Transaction
    suspend fun insertFullAugment(
        augment: WorkoutAugmentEntity,
        exerciseRefs: List<AugmentExerciseCrossRef>,
        augmentSets: List<AugmentSetEntity>
    ) {
        deleteAugmentSets(augment.id)
        deleteAugmentExerciseCrossRefs(augment.id)
        
        insertAugment(augment)
        exerciseRefs.forEach { insertAugmentExerciseCrossRef(it) }
        augmentSets.forEach { insertAugmentSet(it) }
    }

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun insertAugmentExerciseCrossRef(crossRef: AugmentExerciseCrossRef)

    @Query("DELETE FROM augment_exercise_cross_ref WHERE augmentId = :augmentId")
    suspend fun deleteAugmentExerciseCrossRefs(augmentId: String)

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun insertAugmentSet(set: AugmentSetEntity)

    @Query("DELETE FROM augment_sets WHERE augmentId = :augmentId")
    suspend fun deleteAugmentSets(augmentId: String)

    @Transaction
    @Query("SELECT * FROM workout_augments")
    fun getAllAugments(): Flow<List<WorkoutAugmentWithExercises>>

    @Query("DELETE FROM workout_augments WHERE id = :augmentId")
    suspend fun deleteAugment(augmentId: String)

    @Upsert
    suspend fun upsertAugmentActivation(activation: AugmentActivationEntity)

    @Query("SELECT * FROM augment_activations WHERE userId = :userId")
    fun getActivationsByUserId(userId: String): Flow<List<AugmentActivationEntity>>

    @Query("SELECT * FROM augment_activations WHERE status = 'ACTIVE'")
    fun getActiveActivations(): Flow<List<AugmentActivationEntity>>

    @Query("UPDATE augment_activations SET status = 'ENDED' WHERE id = :id")
    suspend fun endActivation(id: String)

    @Query("DELETE FROM workout_routines WHERE id = :routineId")
    suspend fun deleteRoutine(routineId: String)

    @Query("DELETE FROM workout_sessions WHERE id = :sessionId")
    suspend fun deleteSession(sessionId: String)

    @Transaction
    @Query("""
        SELECT wl.* FROM workout_logs wl
        INNER JOIN workout_sessions ws ON wl.sessionId = ws.id
        WHERE wl.exerciseId = :exerciseId 
        AND wl.sessionId != :excludedSessionId
        AND EXISTS (SELECT 1 FROM set_logs sl WHERE sl.workoutLogId = wl.id AND sl.isCompleted = 1)
        ORDER BY ws.date DESC 
        LIMIT 1
    """)
    fun getLatestLogForExercise(exerciseId: String, excludedSessionId: String): Flow<WorkoutLogWithSets?>

    @Query("DELETE FROM set_logs WHERE id = :setLogId")
    suspend fun deleteSetLog(setLogId: String)

    @Query("DELETE FROM workout_logs WHERE id = :workoutLogId")
    suspend fun deleteWorkoutLog(workoutLogId: String)

    @Query("UPDATE workout_logs SET `order` = :newOrder WHERE id = :workoutLogId")
    suspend fun updateWorkoutLogOrder(workoutLogId: String, newOrder: Int)

    @Transaction
    suspend fun updateWorkoutLogOrders(orderedLogIds: List<String>) {
        orderedLogIds.forEachIndexed { index, workoutLogId ->
            updateWorkoutLogOrder(workoutLogId, index)
        }
    }

    @Query("UPDATE workout_logs SET showGoalReps = :show WHERE id = :workoutLogId")
    suspend fun updateShowGoalReps(workoutLogId: String, show: Boolean)

    @Query("UPDATE workout_logs SET supersetId = :supersetId WHERE id = :workoutLogId")
    suspend fun updateSupersetId(workoutLogId: String, supersetId: String?)

    @Query("SELECT * FROM workout_sessions WHERE durationSeconds = 0 ORDER BY date DESC LIMIT 1")
    fun getActiveSession(): Flow<WorkoutSessionEntity?>

    @Transaction
    @Query("SELECT * FROM workout_sessions ORDER BY date DESC")
    fun getAllSessionsWithDetails(): Flow<List<WorkoutSessionWithLogs>>

    @Transaction
    @Query("SELECT * FROM workout_sessions ORDER BY date DESC LIMIT :limit")
    fun getRecentSessionsWithDetails(limit: Int): Flow<List<WorkoutSessionWithLogs>>

    @Transaction
    @Query("SELECT * FROM workout_sessions WHERE id = :sessionId")
    fun getSessionWithDetails(sessionId: String): Flow<WorkoutSessionWithLogs?>

    @Query("SELECT COUNT(*) FROM workout_sessions WHERE date BETWEEN :from AND :to")
    fun countSessionsBetween(from: Instant, to: Instant): Flow<Int>

    @Transaction
    @Query("SELECT * FROM workout_sessions WHERE date BETWEEN :from AND :to ORDER BY date DESC")
    fun getSessionsWithDetailsBetween(from: Instant, to: Instant): Flow<List<WorkoutSessionWithLogs>>

    @Query("SELECT date, isDeload FROM workout_sessions WHERE date BETWEEN :from AND :to ORDER BY date ASC")
    fun getSessionDatesAndDeloadBetween(from: Instant, to: Instant): Flow<List<SessionDateAndDeload>>

    @Query("""
        SELECT ed.muscleGroups 
        FROM workout_sessions ws
        JOIN workout_logs wl ON ws.id = wl.sessionId
        JOIN exercise_definitions ed ON wl.exerciseId = ed.id
        WHERE ws.date BETWEEN :from AND :to
        AND EXISTS (SELECT 1 FROM set_logs WHERE workoutLogId = wl.id AND isCompleted = 1)
    """)
    fun getMuscleGroupsHitBetween(from: Instant, to: Instant): Flow<List<MuscleGroupsWrapper>>

    @Transaction
    @Query("""
        SELECT wl.* FROM workout_logs wl
        INNER JOIN workout_sessions ws ON wl.sessionId = ws.id
        WHERE wl.exerciseId = :exerciseId 
        AND ws.date BETWEEN :from AND :to
        ORDER BY ws.date DESC
    """)
    fun getLogsForExerciseBetween(exerciseId: String, from: Instant, to: Instant): Flow<List<WorkoutLogWithSets>>

    @Upsert
    suspend fun upsertFuelSnapshot(snapshot: FuelSnapshotEntity)

    @Query("SELECT * FROM fuel_snapshots WHERE timestamp BETWEEN :from AND :to ORDER BY timestamp ASC")
    fun getFuelHistory(from: Instant, to: Instant): Flow<List<FuelSnapshotEntity>>

    @Upsert
    suspend fun upsertProtocolRepTarget(target: ProtocolRepTargetEntity)

    @Query("SELECT * FROM protocol_rep_targets")
    fun getAllProtocolRepTargets(): Flow<List<ProtocolRepTargetEntity>>

    @Upsert
    suspend fun upsertProtocolCycle(cycle: ProtocolCycleEntity)

    @Query("SELECT * FROM protocol_cycles WHERE userId = :userId AND status = 'ACTIVE' LIMIT 1")
    fun getActiveCycle(userId: String): Flow<ProtocolCycleEntity?>

    @Query("SELECT * FROM protocol_cycles WHERE id = :id")
    suspend fun getProtocolCycleById(id: String): ProtocolCycleEntity?

    @Upsert
    suspend fun upsertExerciseMax(max: ExerciseMaxEntity)

    @Query("SELECT * FROM exercise_maxes WHERE familyId = :familyId")
    fun getExerciseMax(familyId: String): Flow<ExerciseMaxEntity?>

    @Query("SELECT * FROM exercise_maxes")
    fun getAllExerciseMaxes(): Flow<List<ExerciseMaxEntity>>

    @Query("SELECT * FROM protocol_cycles")
    fun getAllProtocolCycles(): Flow<List<ProtocolCycleEntity>>

    @Query("SELECT * FROM progression_states")
    fun getAllProgressionStates(): Flow<List<ProgressionStateEntity>>

    @Query("SELECT * FROM routine_exercise_cross_ref")
    fun getAllRoutineExerciseCrossRefs(): Flow<List<RoutineExerciseCrossRef>>

    @Query("SELECT * FROM routine_sets")
    fun getAllRoutineSets(): Flow<List<RoutineSetEntity>>

    @Query("SELECT * FROM routine_augment_cross_ref")
    fun getAllRoutineAugmentCrossRefs(): Flow<List<RoutineAugmentCrossRef>>

    @Query("SELECT * FROM augment_exercise_cross_ref")
    fun getAllAugmentExerciseCrossRefs(): Flow<List<AugmentExerciseCrossRef>>

    @Query("SELECT * FROM augment_sets")
    fun getAllAugmentSets(): Flow<List<AugmentSetEntity>>

    @Query("SELECT * FROM augment_activations")
    fun getAllAugmentActivations(): Flow<List<AugmentActivationEntity>>

    // Heavy CSV import support
    @Upsert
    suspend fun upsertSessions(sessions: List<WorkoutSessionEntity>)

    @Query("DELETE FROM workout_sessions WHERE id IN (:sessionIds)")
    suspend fun deleteSessionsByIds(sessionIds: List<String>)

    @Query("SELECT id FROM workout_sessions WHERE source = 'HEAVY' AND id IN (:sessionIds)")
    suspend fun getExistingHeavySessionIds(sessionIds: List<String>): List<String>

    @Query("SELECT * FROM heavy_exercise_mappings")
    suspend fun getAllHeavyExerciseMappings(): List<HeavyExerciseMappingEntity>

    @Upsert
    suspend fun upsertHeavyExerciseMappings(mappings: List<HeavyExerciseMappingEntity>)

    @Transaction
    suspend fun commitHeavyImport(
        customExercises: List<ExerciseDefinitionEntity>,
        mappings: List<HeavyExerciseMappingEntity>,
        sessionIdsToDelete: List<String>,
        sessions: List<WorkoutSessionEntity>,
        logs: List<WorkoutLogEntity>,
        sets: List<SetLogEntity>
    ) {
        customExercises.forEach { insertExerciseDefinition(it) }
        if (mappings.isNotEmpty()) {
            upsertHeavyExerciseMappings(mappings)
        }
        if (sessionIdsToDelete.isNotEmpty()) {
            sessionIdsToDelete.chunked(500).forEach { chunk ->
                deleteSessionsByIds(chunk)
            }
        }
        if (sessions.isNotEmpty()) {
            upsertSessions(sessions)
        }
        if (logs.isNotEmpty()) {
            upsertWorkoutLogs(logs)
        }
        if (sets.isNotEmpty()) {
            upsertSetLogs(sets)
        }
    }

    // Flat completed working-set projections for strength curves and muscle-map rollups
    @Query("""
        SELECT
            ws.id AS sessionId,
            ws.date AS sessionDate,
            ws.source AS sessionSource,
            ws.isDeload AS isDeload,
            wl.id AS workoutLogId,
            wl.exerciseId AS exerciseId,
            sl.weight AS weight,
            sl.reps AS reps,
            sl.setType AS setType,
            sl.timestamp AS setTimestamp
        FROM set_logs sl
        INNER JOIN workout_logs wl ON sl.workoutLogId = wl.id
        INNER JOIN workout_sessions ws ON wl.sessionId = ws.id
        WHERE sl.isCompleted = 1
          AND sl.isWarmup = 0
          AND sl.setType NOT IN ('WARMUP', 'STRETCH', 'PARTIAL')
          AND sl.isLoadedStretch = 0
          AND sl.isLengthenedPartial = 0
          AND sl.weight > 0
          AND sl.reps > 0
          AND ws.date BETWEEN :from AND :to
        ORDER BY ws.date ASC, sl.timestamp ASC
    """)
    fun getCompletedWorkingSetsBetween(from: Instant, to: Instant): Flow<List<CompletedWorkingSetRow>>

    @Query("""
        SELECT
            ws.id AS sessionId,
            ws.date AS sessionDate,
            ws.source AS sessionSource,
            ws.isDeload AS isDeload,
            wl.id AS workoutLogId,
            wl.exerciseId AS exerciseId,
            sl.weight AS weight,
            sl.reps AS reps,
            sl.setType AS setType,
            sl.timestamp AS setTimestamp
        FROM set_logs sl
        INNER JOIN workout_logs wl ON sl.workoutLogId = wl.id
        INNER JOIN workout_sessions ws ON wl.sessionId = ws.id
        WHERE sl.isCompleted = 1
          AND sl.isWarmup = 0
          AND sl.setType NOT IN ('WARMUP', 'STRETCH', 'PARTIAL')
          AND sl.isLoadedStretch = 0
          AND sl.isLengthenedPartial = 0
          AND sl.weight > 0
          AND sl.reps > 0
          AND ws.date <= :to
        ORDER BY ws.date ASC, sl.timestamp ASC
    """)
    fun getAllCompletedWorkingSetsUpTo(to: Instant): Flow<List<CompletedWorkingSetRow>>

    @Query("""
        SELECT
            ws.id AS sessionId,
            ws.date AS sessionDate,
            ws.source AS sessionSource,
            ws.isDeload AS isDeload,
            wl.id AS workoutLogId,
            wl.exerciseId AS exerciseId,
            sl.weight AS weight,
            sl.reps AS reps,
            sl.setType AS setType,
            sl.timestamp AS setTimestamp
        FROM set_logs sl
        INNER JOIN workout_logs wl ON sl.workoutLogId = wl.id
        INNER JOIN workout_sessions ws ON wl.sessionId = ws.id
        WHERE wl.exerciseId = :exerciseId
          AND sl.isCompleted = 1
          AND sl.isWarmup = 0
          AND sl.setType NOT IN ('WARMUP', 'STRETCH', 'PARTIAL')
          AND sl.isLoadedStretch = 0
          AND sl.isLengthenedPartial = 0
          AND sl.weight > 0
          AND sl.reps > 0
          AND ws.date BETWEEN :from AND :to
        ORDER BY ws.date ASC, sl.timestamp ASC
    """)
    fun getCompletedWorkingSetsForExerciseBetween(
        exerciseId: String,
        from: Instant,
        to: Instant
    ): Flow<List<CompletedWorkingSetRow>>

    @Query("""
        SELECT
            ws.id AS sessionId,
            ws.date AS sessionDate,
            ws.source AS sessionSource,
            ws.isDeload AS isDeload,
            wl.id AS workoutLogId,
            wl.exerciseId AS exerciseId,
            sl.weight AS weight,
            sl.reps AS reps,
            sl.setType AS setType,
            sl.timestamp AS setTimestamp
        FROM set_logs sl
        INNER JOIN workout_logs wl ON sl.workoutLogId = wl.id
        INNER JOIN workout_sessions ws ON wl.sessionId = ws.id
        WHERE wl.exerciseId = :exerciseId
          AND sl.isCompleted = 1
          AND sl.isWarmup = 0
          AND sl.setType NOT IN ('WARMUP', 'STRETCH', 'PARTIAL')
          AND sl.isLoadedStretch = 0
          AND sl.isLengthenedPartial = 0
          AND sl.weight > 0
          AND sl.reps > 0
          AND ws.date <= :to
        ORDER BY ws.date ASC, sl.timestamp ASC
    """)
    fun getAllCompletedWorkingSetsForExerciseUpTo(
        exerciseId: String,
        to: Instant
    ): Flow<List<CompletedWorkingSetRow>>
}

data class CompletedWorkingSetRow(
    val sessionId: String,
    val sessionDate: Instant,
    val sessionSource: String,
    val isDeload: Boolean,
    val workoutLogId: String,
    val exerciseId: String,
    val weight: Float,
    val reps: Int,
    val setType: String,
    val setTimestamp: Instant
)

data class SessionDateAndDeload(
    val date: Instant,
    val isDeload: Boolean
)

data class MuscleGroupsWrapper(
    val muscleGroups: List<String>
)

data class WorkoutSessionWithLogs(
    @Embedded val session: WorkoutSessionEntity,
    @Relation(
        entity = WorkoutLogEntity::class,
        parentColumn = "id",
        entityColumn = "sessionId"
    )
    val logs: List<WorkoutLogWithSets>
)

data class WorkoutLogWithSets(
    @Embedded val log: WorkoutLogEntity,
    @Relation(
        parentColumn = "id",
        entityColumn = "workoutLogId"
    )
    val sets: List<SetLogEntity>
)

data class WorkoutRoutineWithDetails(
    @Embedded val routine: WorkoutRoutineEntity,
    @Relation(
        entity = RoutineExerciseCrossRef::class,
        parentColumn = "id",
        entityColumn = "routineId"
    )
    val exercisesWithOrder: List<RoutineExerciseWithOrder>,
    @Relation(
        parentColumn = "id",
        entityColumn = "routineId"
    )
    val routineSets: List<RoutineSetEntity>,
    @Relation(
        entity = RoutineAugmentCrossRef::class,
        parentColumn = "id",
        entityColumn = "routineId"
    )
    val augmentsWithOrder: List<RoutineAugmentWithOrder>
)

data class RoutineExerciseWithOrder(
    @Embedded val ref: RoutineExerciseCrossRef,
    @Relation(
        parentColumn = "exerciseId",
        entityColumn = "id"
    )
    val exercise: ExerciseDefinitionEntity
)

data class RoutineAugmentWithOrder(
    @Embedded val ref: RoutineAugmentCrossRef,
    @Relation(
        entity = WorkoutAugmentEntity::class,
        parentColumn = "augmentId",
        entityColumn = "id"
    )
    val augmentDetails: WorkoutAugmentWithExercises
)

data class WorkoutAugmentWithExercises(
    @Embedded val augment: WorkoutAugmentEntity,
    @Relation(
        parentColumn = "id",
        entityColumn = "augmentId"
    )
    val exerciseRefs: List<AugmentExerciseCrossRef>,
    @Relation(
        parentColumn = "id",
        entityColumn = "id",
        associateBy = Junction(
            value = AugmentExerciseCrossRef::class,
            parentColumn = "augmentId",
            entityColumn = "exerciseId"
        )
    )
    val exercises: List<ExerciseDefinitionEntity>,
    @Relation(
        parentColumn = "id",
        entityColumn = "augmentId"
    )
    val augmentSets: List<AugmentSetEntity>
)
