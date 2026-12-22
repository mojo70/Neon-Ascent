package com.neon.ascent.core.data.glucose

import com.neon.ascent.core.domain.glucose.GlucoseDataSource
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.flowOf

/**
 * Lightweight persisted snapshot of which upstream source produced the latest reading so
 * the subtle "via Nightscout" indicator survives cold process restarts without a Room migration.
 */
data class PersistedGlucoseSourceProvenance(
    val activeSource: GlucoseDataSource? = null,
    val lastNightscoutReadingTimestamp: Long? = null,
)

/**
 * Persists minimal runtime source provenance for the latest glucose reading.
 */
interface GlucoseSourceProvenanceStore {
    val provenance: Flow<PersistedGlucoseSourceProvenance>

    suspend fun update(
        activeSource: GlucoseDataSource,
        lastNightscoutReadingTimestamp: Long?,
    )
}

/**
 * In-memory no-op implementation used by default in Share-only unit tests.
 */
object NoOpGlucoseSourceProvenanceStore : GlucoseSourceProvenanceStore {
    override val provenance: Flow<PersistedGlucoseSourceProvenance> =
        flowOf(PersistedGlucoseSourceProvenance())

    override suspend fun update(
        activeSource: GlucoseDataSource,
        lastNightscoutReadingTimestamp: Long?,
    ) = Unit
}
