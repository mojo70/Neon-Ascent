package com.neon.ascent.core.data.local.entity

import androidx.room.Entity
import androidx.room.PrimaryKey
import java.time.Instant

@Entity(tableName = "user_routine_customizations")
data class UserRoutineCustomizationEntity(
    @PrimaryKey val routineId: String,
    val customExercisesJson: String,
    val updatedAt: Instant = Instant.now()
)

data class RoutineExerciseCustomizationDto(
    val exerciseId: String,
    val customSetCount: Int? = null,
    val sortOrder: Int
)
