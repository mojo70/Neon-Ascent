package com.neon.ascent.core.data.glucose

import com.neon.ascent.core.domain.glucose.GlucoseAccount
import com.neon.ascent.core.domain.glucose.GlucoseAccountCredentialStatus
import com.neon.ascent.core.domain.glucose.GlucoseAccountRepository
import com.neon.ascent.core.domain.glucose.GlucoseAccountValidationException
import com.neon.ascent.core.domain.glucose.GlucoseAlarmPreferences
import com.neon.ascent.core.domain.glucose.GlucoseSubject
import com.neon.ascent.core.domain.glucose.GlucoseSubjectType
import com.neon.ascent.core.domain.glucose.NightscoutFallbackPreferences
import com.neon.ascent.core.domain.glucose.ShareCredentials
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import javax.inject.Inject
import javax.inject.Singleton

/**
 * Room + [GlucoseAccountCredentialStore]-backed implementation of [GlucoseAccountRepository].
 *
 * Guarantees:
 * - At most one [GlucoseSubjectType.SELF] account (serialized under [mutationMutex]).
 * - Non-blank display names and unique isolated `subjectId`s for every [GlucoseSubjectType.OTHER].
 * - Maximum [GlucoseAccount.MAX_ACCOUNTS] configured accounts.
 * - All Share and Nightscout credentials live strictly in encrypted storage and are wiped when
 *   an account is deleted or omitted from a full restore.
 * - Subject metadata is mirrored into [GlucoseDao] so Codex and subject selectors stay in sync.
 */
@Singleton
class GlucoseAccountRepositoryImpl internal constructor(
    private val accountDao: GlucoseAccountDao,
    private val glucoseDao: GlucoseDao,
    private val credentialStore: GlucoseAccountCredentialStore,
    private val legacyDexcomCredentialStore: DexcomCredentialStore?,
    private val legacyNightscoutCredentialStore: NightscoutCredentialStore?,
    private val legacySubjectStore: GlucoseSubjectStore?,
    private val legacyAlarmPreferences: GlucoseAlarmPreferences?,
    private val legacyNightscoutPreferences: NightscoutFallbackPreferences?,
    private val migrationStateStore: GlucoseAccountMigrationStateStore,
    private val nowMillis: () -> Long = System::currentTimeMillis,
) : GlucoseAccountRepository {

    @Inject
    constructor(
        accountDao: GlucoseAccountDao,
        glucoseDao: GlucoseDao,
        credentialStore: GlucoseAccountCredentialStore,
        legacyDexcomCredentialStore: DexcomCredentialStore,
        legacyNightscoutCredentialStore: NightscoutCredentialStore,
        legacySubjectStore: GlucoseSubjectStore,
        legacyAlarmPreferences: GlucoseAlarmPreferences,
        legacyNightscoutPreferences: NightscoutFallbackPreferences,
        migrationStateStore: GlucoseAccountMigrationStateStore,
    ) : this(
        accountDao = accountDao,
        glucoseDao = glucoseDao,
        credentialStore = credentialStore,
        legacyDexcomCredentialStore = legacyDexcomCredentialStore,
        legacyNightscoutCredentialStore = legacyNightscoutCredentialStore,
        legacySubjectStore = legacySubjectStore,
        legacyAlarmPreferences = legacyAlarmPreferences,
        legacyNightscoutPreferences = legacyNightscoutPreferences,
        migrationStateStore = migrationStateStore,
        nowMillis = System::currentTimeMillis,
    )

    private val mutationMutex = Mutex()

    override fun observeAccounts(): Flow<List<GlucoseAccount>> =
        accountDao.observeAll().map { entities ->
            entities.map { it.toDomain() }.sortedWith(GlucoseAccount.Comparator)
        }

    override suspend fun getAccounts(): List<GlucoseAccount> =
        accountDao.getAll().map { it.toDomain() }.sortedWith(GlucoseAccount.Comparator)

    override suspend fun getAccount(accountId: String): GlucoseAccount? =
        accountDao.getById(accountId.trim())?.toDomain()

    override suspend fun getAccountBySubjectId(subjectId: String): GlucoseAccount? {
        val clean = subjectId.trim()
        if (clean.isBlank()) return null
        return getAccounts().firstOrNull { it.subjectId == clean }
    }

    override suspend fun getSelfAccount(): GlucoseAccount? =
        accountDao.getSelf()?.toDomain()

    override suspend fun getPrimaryAccount(): GlucoseAccount? =
        GlucoseAccount.selectPrimary(getAccounts())

    override suspend fun saveAccount(
        account: GlucoseAccount,
        shareCredentials: ShareCredentials?,
        nightscoutSecret: String?,
    ): Result<GlucoseAccount> = mutationMutex.withLock {
        val existingAll = accountDao.getAll().map { it.toDomain() }
        val cleanId = account.id.trim()
        val existing = existingAll.firstOrNull { it.id == cleanId }

        if (existing == null && existingAll.size >= GlucoseAccount.MAX_ACCOUNTS) {
            return Result.failure(
                GlucoseAccountValidationException.MaxAccountsReached(GlucoseAccount.MAX_ACCOUNTS)
            )
        }

        if (account.subject == GlucoseSubjectType.OTHER && account.displayName.isNullOrBlank()) {
            return Result.failure(GlucoseAccountValidationException.BlankOtherDisplayName())
        }

        if (account.subject == GlucoseSubjectType.SELF) {
            val conflictingSelf = existingAll.firstOrNull {
                it.subject == GlucoseSubjectType.SELF && it.id != cleanId
            }
            if (conflictingSelf != null) {
                return Result.failure(
                    GlucoseAccountValidationException.DuplicateSelfAccount(conflictingSelf.id)
                )
            }
        }

        val usedSubjectIds = existingAll
            .filter { it.id != cleanId }
            .map { it.subjectId }
            .toSet()

        val resolvedSubjectId = when (account.subject) {
            GlucoseSubjectType.SELF -> GlucoseSubject.SELF_SUBJECT_ID
            GlucoseSubjectType.OTHER -> {
                val preferred = when {
                    existing != null && existing.subject == GlucoseSubjectType.OTHER -> {
                        account.subjectId.trim()
                            .takeIf { it.isNotBlank() && it != GlucoseSubject.SELF_SUBJECT_ID }
                            ?: existing.subjectId
                    }

                    else -> {
                        account.subjectId.trim()
                            .takeIf { it.isNotBlank() && it != GlucoseSubject.SELF_SUBJECT_ID }
                            ?: GlucoseSubject.buildOtherSubjectId(account.resolvedDisplayName)
                    }
                }
                ensureUniqueOtherSubjectId(preferred, usedSubjectIds)
            }
        }

        val normalizedThresholds = GlucoseAccount.normalizeThresholds(account.thresholds)
        val normalizedNightscout = GlucoseAccount.normalizeNightscout(account.nightscout)
        val createdAt = existing?.createdAt
            ?: account.createdAt.takeIf { it > 0L }
            ?: nowMillis()

        val clearShareReentry = shareCredentials != null
        val clearNightscoutReentry =
            !normalizedNightscout.isConfigured || !nightscoutSecret.isNullOrBlank()

        val normalizedAccount = GlucoseAccount(
            id = cleanId,
            subject = account.subject,
            displayName = if (account.isSelf) null else account.resolvedDisplayName,
            subjectId = resolvedSubjectId,
            enabled = account.enabled,
            thresholds = normalizedThresholds,
            nightscout = normalizedNightscout,
            shareCredentialsReentryPending = if (clearShareReentry) false else account.shareCredentialsReentryPending,
            nightscoutTokenReentryPending = if (clearNightscoutReentry) false else account.nightscoutTokenReentryPending,
            createdAt = createdAt,
        )

        accountDao.upsert(normalizedAccount.toEntity())
        glucoseDao.upsertSubject(normalizedAccount.toGlucoseSubject().toEntity(createdAt = createdAt))

        if (shareCredentials != null) {
            credentialStore.saveShareCredentials(
                accountId = normalizedAccount.id,
                username = shareCredentials.username,
                password = shareCredentials.password,
            )
        }
        if (nightscoutSecret != null) {
            credentialStore.saveNightscoutSecret(
                accountId = normalizedAccount.id,
                secret = nightscoutSecret,
            )
        }

        migrationStateStore.markLegacySingleAccountMigrated()
        Result.success(normalizedAccount)
    }

    override suspend fun setAccountEnabled(
        accountId: String,
        enabled: Boolean,
    ): Result<GlucoseAccount> = mutationMutex.withLock {
        val cleanId = accountId.trim()
        val existing = accountDao.getById(cleanId)?.toDomain()
            ?: return Result.failure(GlucoseAccountValidationException.AccountNotFound(cleanId))

        val updated = existing.copy(enabled = enabled)
        accountDao.upsert(updated.toEntity())
        Result.success(updated)
    }

    override suspend fun deleteAccount(accountId: String) = mutationMutex.withLock {
        val cleanId = accountId.trim()
        if (cleanId.isBlank()) return@withLock
        accountDao.deleteById(cleanId)
        credentialStore.clearAllForAccount(cleanId)
        migrationStateStore.markLegacySingleAccountMigrated()
    }

    override suspend fun replaceAllAccounts(
        accounts: List<GlucoseAccount>,
    ): Result<List<GlucoseAccount>> = mutationMutex.withLock {
        if (accounts.size > GlucoseAccount.MAX_ACCOUNTS) {
            return Result.failure(
                GlucoseAccountValidationException.MaxAccountsReached(GlucoseAccount.MAX_ACCOUNTS)
            )
        }

        val selfAccounts = accounts.filter { it.subject == GlucoseSubjectType.SELF }
        if (selfAccounts.size > 1) {
            return Result.failure(
                GlucoseAccountValidationException.DuplicateSelfAccount(selfAccounts.first().id)
            )
        }

        val existingIds = accountDao.getAll().map { it.id }.toSet()
        val seenIds = HashSet<String>()
        val usedSubjectIds = HashSet<String>()
        val normalized = ArrayList<GlucoseAccount>(accounts.size)
        val now = nowMillis()

        for (raw in accounts) {
            if (raw.subject == GlucoseSubjectType.OTHER && raw.displayName.isNullOrBlank()) {
                return Result.failure(GlucoseAccountValidationException.BlankOtherDisplayName())
            }
            val cleanId = raw.id.trim()
            if (!seenIds.add(cleanId)) continue

            val resolvedSubjectId = when (raw.subject) {
                GlucoseSubjectType.SELF -> GlucoseSubject.SELF_SUBJECT_ID
                GlucoseSubjectType.OTHER -> {
                    val base = raw.subjectId.trim()
                        .takeIf { it.isNotBlank() && it != GlucoseSubject.SELF_SUBJECT_ID }
                        ?: GlucoseSubject.buildOtherSubjectId(raw.resolvedDisplayName)
                    ensureUniqueOtherSubjectId(base, usedSubjectIds)
                }
            }
            usedSubjectIds.add(resolvedSubjectId)

            val normalizedNightscout = GlucoseAccount.normalizeNightscout(raw.nightscout)
            normalized.add(
                GlucoseAccount(
                    id = cleanId,
                    subject = raw.subject,
                    displayName = if (raw.isSelf) null else raw.resolvedDisplayName,
                    subjectId = resolvedSubjectId,
                    enabled = raw.enabled,
                    thresholds = GlucoseAccount.normalizeThresholds(raw.thresholds),
                    nightscout = normalizedNightscout,
                    shareCredentialsReentryPending = raw.shareCredentialsReentryPending,
                    nightscoutTokenReentryPending = raw.nightscoutTokenReentryPending && normalizedNightscout.isConfigured,
                    createdAt = raw.createdAt.takeIf { it > 0L } ?: now,
                )
            )
        }

        val sorted = normalized.sortedWith(GlucoseAccount.Comparator)
        accountDao.replaceAll(sorted.map { it.toEntity() })
        if (sorted.isNotEmpty()) {
            glucoseDao.upsertSubjects(
                sorted.map { it.toGlucoseSubject().toEntity(createdAt = it.createdAt) }
            )
        }

        val retainedIds = sorted.map { it.id }.toSet()
        (existingIds - retainedIds).forEach { removedId ->
            credentialStore.clearAllForAccount(removedId)
        }

        migrationStateStore.markLegacySingleAccountMigrated()
        Result.success(sorted)
    }

    override fun getCredentialStatus(accountId: String): GlucoseAccountCredentialStatus {
        val cleanId = accountId.trim()
        if (cleanId.isBlank()) {
            return GlucoseAccountCredentialStatus(
                accountId = cleanId,
                hasShareCredentials = false,
                shareUsername = null,
                hasNightscoutSecret = false,
            )
        }
        return GlucoseAccountCredentialStatus(
            accountId = cleanId,
            hasShareCredentials = credentialStore.hasShareCredentials(cleanId),
            shareUsername = credentialStore.getShareUsername(cleanId),
            hasNightscoutSecret = credentialStore.hasNightscoutSecret(cleanId),
        )
    }

    override suspend fun saveShareCredentials(
        accountId: String,
        credentials: ShareCredentials,
    ) = mutationMutex.withLock {
        val cleanId = accountId.trim()
        credentialStore.saveShareCredentials(
            accountId = cleanId,
            username = credentials.username,
            password = credentials.password,
        )
        val existing = accountDao.getById(cleanId)?.toDomain()
        if (existing != null && existing.shareCredentialsReentryPending) {
            accountDao.upsert(existing.copy(shareCredentialsReentryPending = false).toEntity())
        }
    }

    override suspend fun clearShareCredentials(accountId: String) = mutationMutex.withLock {
        val cleanId = accountId.trim()
        if (cleanId.isBlank()) return@withLock
        credentialStore.clearShareCredentials(cleanId)
    }

    override suspend fun saveNightscoutSecret(
        accountId: String,
        secret: String,
    ) = mutationMutex.withLock {
        val cleanId = accountId.trim()
        credentialStore.saveNightscoutSecret(cleanId, secret)
        if (secret.isNotBlank()) {
            val existing = accountDao.getById(cleanId)?.toDomain()
            if (existing != null && existing.nightscoutTokenReentryPending) {
                accountDao.upsert(existing.copy(nightscoutTokenReentryPending = false).toEntity())
            }
        }
    }

    override suspend fun clearNightscoutSecret(accountId: String) = mutationMutex.withLock {
        val cleanId = accountId.trim()
        if (cleanId.isBlank()) return@withLock
        credentialStore.clearNightscoutSecret(cleanId)
    }

    override suspend fun ensureMigratedFromLegacySingleAccount(): GlucoseAccount? =
        mutationMutex.withLock {
            if (migrationStateStore.isLegacySingleAccountMigrated()) {
                return@withLock null
            }

            if (accountDao.getAll().isNotEmpty()) {
                migrationStateStore.markLegacySingleAccountMigrated()
                return@withLock null
            }

            val legacyShareUsername = legacyDexcomCredentialStore?.getUsername()
            val legacySharePassword = legacyDexcomCredentialStore?.getPassword()
            val hasLegacyShare =
                !legacyShareUsername.isNullOrBlank() && !legacySharePassword.isNullOrBlank()

            val legacyNightscout = legacyNightscoutPreferences?.nightscoutSettings?.first()
            val hasLegacyNightscout = legacyNightscout?.isConfigured == true
            val legacySubject = legacySubjectStore?.activeSubject?.first() ?: GlucoseSubject.self()
            val hasLegacyOtherSubject = legacySubject.type == GlucoseSubjectType.OTHER

            if (!hasLegacyShare && !hasLegacyNightscout && !hasLegacyOtherSubject) {
                return@withLock null
            }

            val legacyAlarmRule = legacyAlarmPreferences?.alarmRule?.first()
                ?: com.neon.ascent.core.domain.alarm.AlarmRule()
            val legacyReentryPending =
                legacyNightscoutPreferences?.nightscoutTokenReentryPending?.first() ?: false
            val createdAt = nowMillis()

            val migratedAccount = if (legacySubject.type == GlucoseSubjectType.SELF) {
                GlucoseAccount.self(
                    id = GlucoseSubject.SELF_SUBJECT_ID,
                    enabled = true,
                    thresholds = legacyAlarmRule,
                    nightscout = legacyNightscout ?: com.neon.ascent.core.domain.glucose.NightscoutFallbackSettings(),
                    nightscoutTokenReentryPending = legacyReentryPending,
                    createdAt = createdAt,
                )
            } else {
                GlucoseAccount.other(
                    displayName = legacySubject.resolvedDisplayName,
                    id = legacySubject.id,
                    subjectId = legacySubject.id,
                    enabled = true,
                    thresholds = legacyAlarmRule,
                    nightscout = legacyNightscout ?: com.neon.ascent.core.domain.glucose.NightscoutFallbackSettings(),
                    nightscoutTokenReentryPending = legacyReentryPending,
                    createdAt = createdAt,
                )
            }

            accountDao.upsert(migratedAccount.toEntity())
            glucoseDao.upsertSubject(migratedAccount.toGlucoseSubject().toEntity(createdAt = createdAt))

            if (hasLegacyShare) {
                credentialStore.saveShareCredentials(
                    accountId = migratedAccount.id,
                    username = legacyShareUsername,
                    password = legacySharePassword,
                )
                legacyDexcomCredentialStore.getAccountId()?.let { cachedAccountId ->
                    credentialStore.saveShareAccountId(migratedAccount.id, cachedAccountId)
                }
                legacyDexcomCredentialStore.getSessionId()?.let { cachedSessionId ->
                    credentialStore.saveShareSessionId(migratedAccount.id, cachedSessionId)
                }
            }

            legacyNightscoutCredentialStore?.getApiSecret()?.let { secret ->
                credentialStore.saveNightscoutSecret(migratedAccount.id, secret)
            }

            migrationStateStore.markLegacySingleAccountMigrated()
            migratedAccount
        }

    private fun ensureUniqueOtherSubjectId(
        preferred: String,
        usedSubjectIds: Set<String>,
    ): String {
        val base = preferred.trim()
            .takeIf { it.isNotBlank() && it != GlucoseSubject.SELF_SUBJECT_ID }
            ?: "other_person"
        if (base !in usedSubjectIds) return base
        var suffix = 2
        while ("${base}_$suffix" in usedSubjectIds) {
            suffix++
        }
        return "${base}_$suffix"
    }
}
