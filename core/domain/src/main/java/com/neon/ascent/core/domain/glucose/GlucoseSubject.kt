package com.neon.ascent.core.domain.glucose

import java.util.Locale

/**
 * Classifies whose CGM readings are being stored or displayed.
 *
 * Readings belonging to different subjects are strictly isolated and must never be
 * mixed, averaged, or charted together.
 */
enum class GlucoseSubjectType {
    /** The primary app user. */
    SELF,

    /** A followed person (requires a user-entered display name). */
    OTHER,
}

/**
 * Identifies a distinct person whose glucose readings are tracked in Neon Ascent.
 *
 * @property id Stable unique identifier (`"self"` for [GlucoseSubjectType.SELF], or a
 *   non-blank subject identifier for [GlucoseSubjectType.OTHER]).
 * @property type Whether this subject is [GlucoseSubjectType.SELF] or [GlucoseSubjectType.OTHER].
 * @property displayName Human-readable subject name (`"You"` for [GlucoseSubjectType.SELF],
 *   or the user-entered display name for [GlucoseSubjectType.OTHER]).
 */
data class GlucoseSubject(
    val id: String,
    val type: GlucoseSubjectType,
    val displayName: String,
) {
    init {
        require(id.isNotBlank()) { "GlucoseSubject id must not be blank" }
        if (type == GlucoseSubjectType.OTHER) {
            require(displayName.isNotBlank()) {
                "OTHER glucose subject requires a non-blank display name"
            }
        }
    }

    /** Normalized label for headers and selectors (`"You"` for SELF, trimmed name for OTHER). */
    val resolvedDisplayName: String
        get() = when (type) {
            GlucoseSubjectType.SELF -> SELF_DISPLAY_NAME
            GlucoseSubjectType.OTHER -> displayName.trim()
        }

    companion object {
        const val SELF_SUBJECT_ID: String = "self"
        const val SELF_DISPLAY_NAME: String = "You"

        fun self(): GlucoseSubject = GlucoseSubject(
            id = SELF_SUBJECT_ID,
            type = GlucoseSubjectType.SELF,
            displayName = SELF_DISPLAY_NAME,
        )

        /**
         * Creates an [GlucoseSubjectType.OTHER] subject with a required user-entered [displayName].
         * If [id] is omitted, derives a deterministic slug prefixed with `"other_"`.
         */
        fun other(displayName: String, id: String? = null): GlucoseSubject {
            val cleanName = displayName.trim()
            require(cleanName.isNotBlank()) {
                "OTHER glucose subject requires a non-blank display name"
            }
            val resolvedId = id?.trim()?.takeIf { it.isNotBlank() && it != SELF_SUBJECT_ID }
                ?: buildOtherSubjectId(cleanName)
            return GlucoseSubject(
                id = resolvedId,
                type = GlucoseSubjectType.OTHER,
                displayName = cleanName,
            )
        }

        fun buildOtherSubjectId(displayName: String): String {
            val slug = displayName
                .trim()
                .lowercase(Locale.US)
                .replace(Regex("[^a-z0-9]+"), "_")
                .trim('_')
                .ifBlank { "person" }
            return "other_$slug"
        }

        /**
         * Canonical ordering for subject selectors: [GlucoseSubjectType.SELF] first,
         * followed by [GlucoseSubjectType.OTHER] subjects sorted alphabetically by display name.
         */
        val Comparator: java.util.Comparator<GlucoseSubject> = compareBy<GlucoseSubject>(
            { if (it.type == GlucoseSubjectType.SELF) 0 else 1 },
            { it.resolvedDisplayName.lowercase(Locale.US) },
            { it.id }
        )
    }
}
