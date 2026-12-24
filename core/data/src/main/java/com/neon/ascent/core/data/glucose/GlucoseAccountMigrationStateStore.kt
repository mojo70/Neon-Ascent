package com.neon.ascent.core.data.glucose

import kotlinx.coroutines.flow.MutableStateFlow

/**
 * Tracks whether the one-time legacy single-account to multi-account migration has already
 * completed so deleted accounts are never resurrected on subsequent startups.
 */
interface GlucoseAccountMigrationStateStore {
    suspend fun isLegacySingleAccountMigrated(): Boolean
    suspend fun markLegacySingleAccountMigrated()
}

/**
 * In-memory [GlucoseAccountMigrationStateStore] for unit tests.
 */
class InMemoryGlucoseAccountMigrationStateStore(
    initialMigrated: Boolean = false,
) : GlucoseAccountMigrationStateStore {
    private val migrated = MutableStateFlow(initialMigrated)

    override suspend fun isLegacySingleAccountMigrated(): Boolean = migrated.value

    override suspend fun markLegacySingleAccountMigrated() {
        migrated.value = true
    }
}
