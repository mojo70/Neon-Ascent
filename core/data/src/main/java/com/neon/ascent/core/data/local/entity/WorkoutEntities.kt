package com.neon.ascent.core.data.local.entity

import androidx.room.Entity
import androidx.room.ForeignKey
import androidx.room.Index
import androidx.room.PrimaryKey
import java.time.Instant

@Entity(
    tableName = "workout_sessions",
    indices = [Index("date")]
)
data class WorkoutSessionEntity(
    @PrimaryKey val id: String,
    val date: Instant,
    val protocol: String,
    val durationSeconds: Long,
    val notes: String?,
    val experienceLevel: String,
    val somatotype: String,
    val sessionRpe: Int? = null,
    val jointHealth: Int? = null,
    val isDeload: Boolean = false,
    val cycleId: String? = null,
    val protocolDayType: String? = null,
    val primaryAugmentId: String? = null,
    val source: String = "NATIVE"
)

@Entity(tableName = "protocol_cycles")
data class ProtocolCycleEntity(
    @PrimaryKey val id: String,
    val userId: String,
    val protocol: String,
    val startedAt: Instant,
    val endedAt: Instant? = null,
    val status: String,
    val currentWeek: Int,
    val currentDayIndex: Int,
    val configJson: String?
)

@Entity(tableName = "exercise_maxes")
data class ExerciseMaxEntity(
    @PrimaryKey val familyId: String,
    val testedAt: Instant,
    val oneRepMax: Float,
    val rm15: Float? = null,
    val rm10: Float? = null,
    val rm5: Float? = null,
    val trainingMax: Float? = null,
    val source: String
)

@Entity(tableName = "exercise_definitions")
data class ExerciseDefinitionEntity(
    @PrimaryKey val id: String,
    val name: String,
    val description: String,
    val cues: List<String>,
    val muscleGroups: List<String>,
    val equipment: List<String>,
    val gifAssetPath: String?,
    val isLockedClassic: Boolean,
    val injurySubstitutions: List<String>,
    val dangerousFor: List<String> = emptyList(),
    val movementType: String = "UNDEFINED",
    val notes: String? = null,
    val familyId: String = "",
    val familyName: String = "",
    val implement: String = "OTHER",
    val stance: String = "STANDARD",
    val specialtyBar: String? = null,
    val rangeOverrideMin: Int? = null,
    val rangeOverrideMax: Int? = null,
    val allowsAddedLoad: Boolean = false,
    val isPrimaryVariant: Boolean = false,
    val tags: List<String> = emptyList(),
    val isCustom: Boolean = false
)

@Entity(tableName = "progression_states")
data class ProgressionStateEntity(
    @PrimaryKey val exerciseId: String,
    val bestClusterReps: Int,
    val weightAtBest: Float,
    val consecutiveMisses: Int,
    val currentWeight: Float,
    val lastRotationDate: Instant?
)

@Entity(tableName = "exercise_accomplishments")
data class ExerciseAccomplishmentsEntity(
    @PrimaryKey val exerciseId: String,
    val heaviestWeight: Float,
    val heaviestWeightReps: Int,
    val heaviestWeightDate: Instant?,
    val maxEstimatedOneRepMax: Float,
    val maxOneRepMaxWeight: Float,
    val maxOneRepMaxReps: Int,
    val maxOneRepMaxDate: Instant?,
    val maxSessionVolume: Float,
    val maxSessionVolumeDate: Instant?,
    val maxRepsAtTopWeight: Int,
    val topWeightForReps: Float,
    val bestClusterReps: Int,
    val bestClusterWeight: Float,
    val bestClusterDate: Instant?
)

@Entity(
    tableName = "workout_logs",
    foreignKeys = [
        ForeignKey(
            entity = WorkoutSessionEntity::class,
            parentColumns = ["id"],
            childColumns = ["sessionId"],
            onDelete = ForeignKey.CASCADE
        )
    ],
    indices = [Index("sessionId"), Index("exerciseId")]
)
data class WorkoutLogEntity(
    @PrimaryKey val id: String,
    val sessionId: String,
    val exerciseId: String,
    val order: Int,
    val exerciseName: String,
    val protocolOverride: String?,
    val supersetId: String? = null,
    val augmentId: String? = null,
    val augmentName: String? = null,
    val augmentColor: String? = null,
    val showGoalReps: Boolean = false
)

@Entity(tableName = "workout_augments")
data class WorkoutAugmentEntity(
    @PrimaryKey val id: String,
    val name: String,
    val description: String?,
    val focusBodyPart: String,
    val colorHex: String,
    val isSystem: Boolean = false,
    val isAddedToLibrary: Boolean = true,
    val scheduledDays: String = "[]" // JSON string of List<ScheduledDay>
)

@Entity(
    tableName = "augment_exercise_cross_ref",
    primaryKeys = ["augmentId", "exerciseId"],
    foreignKeys = [
        ForeignKey(
            entity = WorkoutAugmentEntity::class,
            parentColumns = ["id"],
            childColumns = ["augmentId"],
            onDelete = ForeignKey.CASCADE
        ),
        ForeignKey(
            entity = ExerciseDefinitionEntity::class,
            parentColumns = ["id"],
            childColumns = ["exerciseId"],
            onDelete = ForeignKey.CASCADE
        )
    ],
    indices = [Index("augmentId"), Index("exerciseId")]
)
data class AugmentExerciseCrossRef(
    val augmentId: String,
    val exerciseId: String,
    val order: Int
)

@Entity(
    tableName = "augment_sets",
    foreignKeys = [
        ForeignKey(
            entity = WorkoutAugmentEntity::class,
            parentColumns = ["id"],
            childColumns = ["augmentId"],
            onDelete = ForeignKey.CASCADE
        ),
        ForeignKey(
            entity = ExerciseDefinitionEntity::class,
            parentColumns = ["id"],
            childColumns = ["exerciseId"],
            onDelete = ForeignKey.CASCADE
        )
    ],
    indices = [Index("augmentId"), Index("exerciseId")]
)
data class AugmentSetEntity(
    @PrimaryKey val id: String,
    val augmentId: String,
    val exerciseId: String,
    val order: Int,
    val type: String,
    val weight: Float,
    val reps: Int,
    val goalReps: String? = null
)

@Entity(
    tableName = "routine_augment_cross_ref",
    primaryKeys = ["routineId", "augmentId"],
    foreignKeys = [
        ForeignKey(
            entity = WorkoutRoutineEntity::class,
            parentColumns = ["id"],
            childColumns = ["routineId"],
            onDelete = ForeignKey.CASCADE
        ),
        ForeignKey(
            entity = WorkoutAugmentEntity::class,
            parentColumns = ["id"],
            childColumns = ["augmentId"],
            onDelete = ForeignKey.CASCADE
        )
    ],
    indices = [Index("routineId"), Index("augmentId")]
)
data class RoutineAugmentCrossRef(
    val routineId: String,
    val augmentId: String,
    val order: Int
)

@Entity(
    tableName = "augment_activations",
    foreignKeys = [
        ForeignKey(
            entity = WorkoutAugmentEntity::class,
            parentColumns = ["id"],
            childColumns = ["augmentId"],
            onDelete = ForeignKey.CASCADE
        )
    ],
    indices = [Index("augmentId"), Index("userId")]
)
data class AugmentActivationEntity(
    @PrimaryKey val id: String,
    val augmentId: String,
    val userId: String,
    val mode: String,
    val status: String,
    val loggingStyle: String,
    val scheduledDays: String, // JSON serialized List<ScheduledDay>
    val createdAt: Instant,
    val windowStart: Instant?,
    val windowEnd: Instant?,
    val hostProtocolFilter: String?,
    val dayTypeFilter: String?,
    val reminderEnabled: Boolean
)

@Entity(
    tableName = "set_logs",
    foreignKeys = [
        ForeignKey(
            entity = WorkoutLogEntity::class,
            parentColumns = ["id"],
            childColumns = ["workoutLogId"],
            onDelete = ForeignKey.CASCADE
        )
    ],
    indices = [Index("workoutLogId")]
)
data class SetLogEntity(
    @PrimaryKey val id: String,
    val workoutLogId: String,
    val weight: Float,
    val reps: Int,
    val setType: String,
    val goalReps: String? = null,
    val isCompleted: Boolean,
    val rir: Int?,
    val isWarmup: Boolean,
    val timestamp: Instant,
    val clusterMiniSetIndex: Int?,
    val isLengthenedPartial: Boolean,
    val isLoadedStretch: Boolean,
    val stretchDurationSeconds: Int?,
    val prescribedWeight: Float? = null,
    val prescribedReps: Int? = null,
    val percentOfMax: Float? = null,
    val isAmrap: Boolean = false,
    val accommodatingLoad: Float? = null,
    val isAutoIncremented: Boolean = false,
    val autoIncrementReason: String? = null
)

@Entity(tableName = "user_workout_profiles")
data class UserWorkoutProfileEntity(
    @PrimaryKey val userId: String,
    val experienceLevel: String,
    val somatotype: String,
    val injuries: List<String>,
    val timePerSessionMinutes: Int,
    val age: Int,
    val heightCm: Float,
    val weightKg: Float,
    val gender: String,
    val activityFactor: Float,
    val unitSystem: String,
    val activeProtocol: String?,
    val rotationIndex: Int,
    val scheduledDays: String, // JSON serialized List<ScheduledDay>
    val deepLinkToRoutine: Boolean,
    val autoWeightIncrement: Boolean = true,
    val enableWarmupProgression: Boolean = true,
    val progressionMode: String = "FIXED_INCREMENT",
    val weightIncrementCompound: Float = 5.0f,
    val weightIncrementUpperCompound: Float = 5.0f,
    val weightIncrementLowerCompound: Float = 10.0f,
    val weightIncrementIsolation: Float = 5.0f,
    val progressionPercentage: Float = 2.5f,
    val roundingIncrement: Float = 5.0f,
    val rirCapturePerMiniSet: Boolean = false,
    val sequencerEnabled: Boolean = true,
    val customSequenceIds: String = "[]",
    val coachingHintsEnabled: Boolean = true,
    val cyberCrappRotationMode: String = "STRAIGHT",
    val lastBlastStartDate: Instant? = null
)

@Entity(
    tableName = "protocol_rep_targets",
    indices = [Index(value = ["protocol", "movementType", "setType", "familyId"], unique = true)]
)
data class ProtocolRepTargetEntity(
    @PrimaryKey val id: String,
    val protocol: String,
    val movementType: String,
    val setType: String,
    val familyId: String? = null,
    val minReps: Int,
    val maxReps: Int,
    val unit: String = "REPS"
)

@Entity(tableName = "workout_routines")
data class WorkoutRoutineEntity(
    @PrimaryKey val id: String,
    val name: String,
    val description: String?,
    val protocol: String,
    val createdAt: Instant,
    val isSystem: Boolean = false,
    val isAddedToLibrary: Boolean = true,
    val scheduledDays: String = "[]"
)

@Entity(
    tableName = "routine_exercise_cross_ref",
    primaryKeys = ["routineId", "exerciseId"],
    foreignKeys = [
        ForeignKey(
            entity = WorkoutRoutineEntity::class,
            parentColumns = ["id"],
            childColumns = ["routineId"],
            onDelete = ForeignKey.CASCADE
        ),
        ForeignKey(
            entity = ExerciseDefinitionEntity::class,
            parentColumns = ["id"],
            childColumns = ["exerciseId"],
            onDelete = ForeignKey.CASCADE
        )
    ],
    indices = [Index("routineId"), Index("exerciseId")]
)
data class RoutineExerciseCrossRef(
    val routineId: String,
    val exerciseId: String,
    val order: Int
)

@Entity(tableName = "routine_sets",
    foreignKeys = [
        ForeignKey(
            entity = WorkoutRoutineEntity::class,
            parentColumns = ["id"],
            childColumns = ["routineId"],
            onDelete = ForeignKey.CASCADE
        ),
        ForeignKey(
            entity = ExerciseDefinitionEntity::class,
            parentColumns = ["id"],
            childColumns = ["exerciseId"],
            onDelete = ForeignKey.CASCADE
        )
    ],
    indices = [Index("routineId"), Index("exerciseId")]
)
data class RoutineSetEntity(
    @PrimaryKey val id: String,
    val routineId: String,
    val exerciseId: String,
    val order: Int,
    val type: String,
    val weight: Float,
    val reps: Int,
    val goalReps: String? = null
)

@Entity(tableName = "fuel_snapshots")
data class FuelSnapshotEntity(
    @PrimaryKey val id: String,
    val timestamp: Instant,
    val weightKg: Float,
    val tdee: Int,
    val protein: Int,
    val carb: Int,
    val fat: Int,
    val activityFactor: Float,
    val somatotype: String
)

@Entity(tableName = "deload_windows")
data class DeloadWindowEntity(
    @PrimaryKey val id: String,
    val userId: String,
    val start: Instant,
    val end: Instant,
    val source: String,
    val status: String,
    val snoozedUntil: Instant? = null
)

@Entity(tableName = "heavy_exercise_mappings")
data class HeavyExerciseMappingEntity(
    @PrimaryKey val normalizedTitle: String,
    val rawTitle: String,
    val exerciseId: String,
    val updatedAt: Instant
)

