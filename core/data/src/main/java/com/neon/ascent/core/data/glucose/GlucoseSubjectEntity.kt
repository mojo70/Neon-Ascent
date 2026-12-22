package com.neon.ascent.core.data.glucose

import androidx.room.Entity
import androidx.room.PrimaryKey
import com.neon.ascent.core.domain.glucose.GlucoseSubject
import com.neon.ascent.core.domain.glucose.GlucoseSubjectType

/**
 * Room persistence model for a glucose subject (`SELF` or `OTHER` with user-entered display name).
 */
@Entity(tableName = "glucose_subjects")
data class GlucoseSubjectEntity(
    @PrimaryKey val id: String,
    val type: String,
    val displayName: String,
    val createdAt: Long = System.currentTimeMillis()
)

fun GlucoseSubjectEntity.toDomain(): GlucoseSubject {
    val parsedType = GlucoseSubjectType.entries.firstOrNull { it.name == type }
        ?: if (id == GlucoseSubject.SELF_SUBJECT_ID) GlucoseSubjectType.SELF else GlucoseSubjectType.OTHER
    return if (parsedType == GlucoseSubjectType.SELF) {
        GlucoseSubject.self()
    } else {
        val safeName = displayName.trim().ifBlank { id }
        GlucoseSubject(
            id = id,
            type = GlucoseSubjectType.OTHER,
            displayName = safeName
        )
    }
}

fun GlucoseSubject.toEntity(createdAt: Long = System.currentTimeMillis()): GlucoseSubjectEntity =
    GlucoseSubjectEntity(
        id = id,
        type = type.name,
        displayName = resolvedDisplayName,
        createdAt = createdAt
    )
