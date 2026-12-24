package com.neon.ascent.core.domain.glucose

import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.map

/**
 * Single source of truth for persisted [GlucoseAccount] metadata and secure per-account
 * credential management.
 *
 * Enforces:
 * - At most one [GlucoseSubjectType.SELF] account.
 * - Non-blank display names and isolated subject IDs for every [GlucoseSubjectType.OTHER] account.
 * - Maximum account cap ([GlucoseAccount.MAX_ACCOUNTS]).
 * - Encrypted storage for all Share and Nightscout credentials (never stored in plain text or logged).
 */
interface GlucoseAccountRepository {

    /** Observes all persisted accounts in canonical order ([GlucoseAccount.Comparator]). */
    fun observeAccounts(): Flow<List<GlucoseAccount>>

    /** Observes only enabled accounts in canonical order ([GlucoseAccount.Comparator]). */
    fun observeEnabledAccounts(): Flow<List<GlucoseAccount>> =
        observeAccounts().map { accounts -> accounts.filter { it.enabled } }

    /** Returns a snapshot of all persisted accounts in canonical order. */
    suspend fun getAccounts(): List<GlucoseAccount>

    /** Returns the account with [accountId], or `null` if none exists. */
    suspend fun getAccount(accountId: String): GlucoseAccount?

    /** Returns the account bound to [subjectId], or `null` if none exists. */
    suspend fun getAccountBySubjectId(subjectId: String): GlucoseAccount?

    /** Returns the single [GlucoseSubjectType.SELF] account, if configured. */
    suspend fun getSelfAccount(): GlucoseAccount?

    /**
     * Returns the primary account using [GlucoseAccount.selectPrimary]
     * (prefer enabled SELF, else first enabled OTHER, else disabled SELF, else first).
     */
    suspend fun getPrimaryAccount(): GlucoseAccount?

    /**
     * Validates and persists (inserts or updates) [account].
     *
     * Optionally updates encrypted Share credentials ([shareCredentials]) and/or Nightscout API
     * secret/token ([nightscoutSecret]; pass `null` to leave an existing secret unchanged, or a
     * blank string to clear it).
     *
     * Fails with [GlucoseAccountValidationException] if invariants are violated (e.g. a second
     * [GlucoseSubjectType.SELF] account, blank OTHER display name, or exceeding
     * [GlucoseAccount.MAX_ACCOUNTS]).
     */
    suspend fun saveAccount(
        account: GlucoseAccount,
        shareCredentials: ShareCredentials? = null,
        nightscoutSecret: String? = null,
    ): Result<GlucoseAccount>

    /** Updates the [enabled] state for an existing account. */
    suspend fun setAccountEnabled(accountId: String, enabled: Boolean): Result<GlucoseAccount>

    /** Removes [accountId] and wipes all associated encrypted Share and Nightscout credentials. */
    suspend fun deleteAccount(accountId: String)

    /**
     * Atomically replaces the entire persisted account list (used for Backup/P2P restore),
     * enforcing at-most-one [GlucoseSubjectType.SELF], valid OTHER display names, unique subject
     * IDs, and [GlucoseAccount.MAX_ACCOUNTS]. Clears encrypted credentials for any removed accounts.
     */
    suspend fun replaceAllAccounts(accounts: List<GlucoseAccount>): Result<List<GlucoseAccount>>

    /** Returns the non-secret encrypted credential presence status for [accountId]. */
    fun getCredentialStatus(accountId: String): GlucoseAccountCredentialStatus

    /** Saves encrypted Dexcom Share credentials for [accountId] and clears cached sessions. */
    suspend fun saveShareCredentials(accountId: String, credentials: ShareCredentials)

    /** Clears encrypted Dexcom Share credentials and cached sessions for [accountId]. */
    suspend fun clearShareCredentials(accountId: String)

    /** Saves encrypted Nightscout API secret/token for [accountId], or clears it if blank. */
    suspend fun saveNightscoutSecret(accountId: String, secret: String)

    /** Clears encrypted Nightscout API secret/token for [accountId]. */
    suspend fun clearNightscoutSecret(accountId: String)

    /**
     * Idempotent one-time bootstrap from legacy single-account preferences and encrypted stores.
     *
     * When no multi-account rows exist yet and legacy single-account data is present, migrates
     * that configuration into an initial [GlucoseAccount] and copies its encrypted credentials
     * without disturbing existing single-account storage.
     *
     * @return The migrated [GlucoseAccount], or `null` if no migration was needed.
     */
    suspend fun ensureMigratedFromLegacySingleAccount(): GlucoseAccount? = null
}
