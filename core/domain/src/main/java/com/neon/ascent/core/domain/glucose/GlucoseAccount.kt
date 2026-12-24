package com.neon.ascent.core.domain.glucose

import com.neon.ascent.core.domain.alarm.AlarmRule
import java.util.Locale
import java.util.UUID

/**
 * Represents a single independent Dexcom Share follower account bound to exactly one subject
 * ([GlucoseSubjectType.SELF] or a named [GlucoseSubjectType.OTHER]).
 *
 * Non-secret account configuration lives here; sensitive credentials (Dexcom Share username,
 * password, cached session tokens, and Nightscout API secret/token) are stored exclusively in
 * encrypted storage keyed by [id] and are never serialized into logs or plain-text payloads.
 *
 * Invariants:
 * - At most one [GlucoseSubjectType.SELF] account may exist (enforced at repository level).
 * - [GlucoseSubjectType.SELF] accounts are always bound to [GlucoseSubject.SELF_SUBJECT_ID].
 * - [GlucoseSubjectType.OTHER] accounts require a non-blank [displayName] and a non-blank
 *   [subjectId] distinct from [GlucoseSubject.SELF_SUBJECT_ID].
 *
 * @property id Stable unique account identifier used to key encrypted credentials and runtime state.
 * @property subject Whether this account tracks [GlucoseSubjectType.SELF] or [GlucoseSubjectType.OTHER].
 * @property subjectId Stable subject identifier used to isolate readings, alarms, charts, and Codex history.
 * @property displayName Optional for [GlucoseSubjectType.SELF] (resolves to `"You"`); required and
 *   non-blank for [GlucoseSubjectType.OTHER].
 * @property enabled Whether background polling and alarm evaluation are enabled for this account.
 * @property thresholds Per-account [AlarmRule] thresholds (high, low, urgent low, no-data timeout, enabled).
 * @property nightscout Optional per-account non-secret [NightscoutFallbackSettings].
 * @property shareCredentialsReentryPending True when a restore imported this account without Share credentials.
 * @property nightscoutTokenReentryPending True when a restore imported a Nightscout URL whose secret may need re-entry.
 * @property createdAt UTC epoch millis when this account was created.
 */
data class GlucoseAccount(
    val id: String,
    val subject: GlucoseSubjectType,
    val displayName: String? = null,
    val subjectId: String = defaultSubjectId(subject, displayName),
    val enabled: Boolean = true,
    val thresholds: AlarmRule = AlarmRule(),
    val nightscout: NightscoutFallbackSettings = NightscoutFallbackSettings(),
    val shareCredentialsReentryPending: Boolean = false,
    val nightscoutTokenReentryPending: Boolean = false,
    val createdAt: Long = 0L,
) {
    init {
        require(id.isNotBlank()) { "GlucoseAccount id must not be blank" }
        when (subject) {
            GlucoseSubjectType.SELF -> {
                require(subjectId == GlucoseSubject.SELF_SUBJECT_ID) {
                    "SELF glucose account must use subjectId '${GlucoseSubject.SELF_SUBJECT_ID}'"
                }
            }

            GlucoseSubjectType.OTHER -> {
                require(!displayName.isNullOrBlank()) {
                    "OTHER glucose account requires a non-blank display name"
                }
                require(subjectId.isNotBlank() && subjectId != GlucoseSubject.SELF_SUBJECT_ID) {
                    "OTHER glucose account requires a non-blank subjectId distinct from '${GlucoseSubject.SELF_SUBJECT_ID}'"
                }
            }
        }
    }

    /** True when this account represents [GlucoseSubjectType.SELF]. */
    val isSelf: Boolean
        get() = subject == GlucoseSubjectType.SELF

    /** Normalized user-facing label (`"You"` for SELF, trimmed [displayName] for OTHER). */
    val resolvedDisplayName: String
        get() = when (subject) {
            GlucoseSubjectType.SELF -> GlucoseSubject.SELF_DISPLAY_NAME
            GlucoseSubjectType.OTHER -> displayName!!.trim()
        }

    /** Projects this account's subject binding into a [GlucoseSubject] for Room/Codex/DECK isolation. */
    fun toGlucoseSubject(): GlucoseSubject = when (subject) {
        GlucoseSubjectType.SELF -> GlucoseSubject.self()
        GlucoseSubjectType.OTHER -> GlucoseSubject(
            id = subjectId,
            type = GlucoseSubjectType.OTHER,
            displayName = resolvedDisplayName,
        )
    }

    override fun toString(): String =
        "GlucoseAccount(id=$id, subject=$subject, subjectId=$subjectId, " +
            "displayName=$resolvedDisplayName, enabled=$enabled, " +
            "thresholds=$thresholds, nightscoutEnabled=${nightscout.enabled}, " +
            "nightscoutConfigured=${nightscout.isConfigured}, " +
            "shareCredentialsReentryPending=$shareCredentialsReentryPending, " +
            "nightscoutTokenReentryPending=$nightscoutTokenReentryPending)"

    companion object {
        /** Practical upper bound on configured Share follower accounts. */
        const val MAX_ACCOUNTS: Int = 5

        /**
         * Canonical ordering for account lists and subject selectors:
         * [GlucoseSubjectType.SELF] first, then [GlucoseSubjectType.OTHER] sorted alphabetically
         * by display name, then creation timestamp, then id.
         */
        val Comparator: java.util.Comparator<GlucoseAccount> = compareBy<GlucoseAccount>(
            { if (it.subject == GlucoseSubjectType.SELF) 0 else 1 },
            { it.resolvedDisplayName.lowercase(Locale.US) },
            { it.createdAt },
            { it.id },
        )

        fun generateAccountId(): String = "acct_${UUID.randomUUID()}"

        fun defaultSubjectId(
            subject: GlucoseSubjectType,
            displayName: String?,
        ): String = when (subject) {
            GlucoseSubjectType.SELF -> GlucoseSubject.SELF_SUBJECT_ID
            GlucoseSubjectType.OTHER -> GlucoseSubject.buildOtherSubjectId(displayName.orEmpty())
        }

        /** Creates a [GlucoseSubjectType.SELF] account. */
        fun self(
            id: String = GlucoseSubject.SELF_SUBJECT_ID,
            enabled: Boolean = true,
            thresholds: AlarmRule = AlarmRule(),
            nightscout: NightscoutFallbackSettings = NightscoutFallbackSettings(),
            shareCredentialsReentryPending: Boolean = false,
            nightscoutTokenReentryPending: Boolean = false,
            createdAt: Long = System.currentTimeMillis(),
        ): GlucoseAccount = GlucoseAccount(
            id = id.trim(),
            subject = GlucoseSubjectType.SELF,
            subjectId = GlucoseSubject.SELF_SUBJECT_ID,
            displayName = null,
            enabled = enabled,
            thresholds = normalizeThresholds(thresholds),
            nightscout = normalizeNightscout(nightscout),
            shareCredentialsReentryPending = shareCredentialsReentryPending,
            nightscoutTokenReentryPending = nightscoutTokenReentryPending,
            createdAt = createdAt,
        )

        /** Creates a [GlucoseSubjectType.OTHER] account with a required non-blank [displayName]. */
        fun other(
            displayName: String,
            id: String = generateAccountId(),
            subjectId: String? = null,
            enabled: Boolean = true,
            thresholds: AlarmRule = AlarmRule(),
            nightscout: NightscoutFallbackSettings = NightscoutFallbackSettings(),
            shareCredentialsReentryPending: Boolean = false,
            nightscoutTokenReentryPending: Boolean = false,
            createdAt: Long = System.currentTimeMillis(),
        ): GlucoseAccount {
            val cleanName = displayName.trim()
            require(cleanName.isNotBlank()) {
                "OTHER glucose account requires a non-blank display name"
            }
            val resolvedSubjectId = subjectId?.trim()
                ?.takeIf { it.isNotBlank() && it != GlucoseSubject.SELF_SUBJECT_ID }
                ?: GlucoseSubject.buildOtherSubjectId(cleanName)
            return GlucoseAccount(
                id = id.trim(),
                subject = GlucoseSubjectType.OTHER,
                subjectId = resolvedSubjectId,
                displayName = cleanName,
                enabled = enabled,
                thresholds = normalizeThresholds(thresholds),
                nightscout = normalizeNightscout(nightscout),
                shareCredentialsReentryPending = shareCredentialsReentryPending,
                nightscoutTokenReentryPending = nightscoutTokenReentryPending,
                createdAt = createdAt,
            )
        }

        /**
         * Normalizes per-account [AlarmRule] thresholds into a valid ordered range
         * (`1 <= urgentLow <= low < high`, `noDataTimeoutMinutes >= 1`).
         */
        fun normalizeThresholds(rule: AlarmRule): AlarmRule {
            val low = rule.lowThreshold.coerceAtLeast(1)
            val urgentLow = rule.urgentLowThreshold.coerceIn(1, low)
            val high = rule.highThreshold.coerceAtLeast(low + 1)
            val timeout = rule.noDataTimeoutMinutes.coerceAtLeast(1)
            return rule.copy(
                highThreshold = high,
                lowThreshold = low,
                urgentLowThreshold = urgentLow,
                noDataTimeoutMinutes = timeout,
            )
        }

        /** Normalizes per-account [NightscoutFallbackSettings]. */
        fun normalizeNightscout(settings: NightscoutFallbackSettings): NightscoutFallbackSettings {
            val cleanUrl = settings.baseUrl.trim()
            return NightscoutFallbackSettings(
                enabled = settings.enabled && cleanUrl.isNotBlank(),
                baseUrl = cleanUrl,
                staleThresholdMinutes = settings.clampedStaleThresholdMinutes,
            )
        }

        /**
         * Selects the primary account from [accounts]:
         * 1. Enabled [GlucoseSubjectType.SELF] account, if present.
         * 2. First enabled [GlucoseSubjectType.OTHER] account (canonical order).
         * 3. Disabled [GlucoseSubjectType.SELF] account, if present.
         * 4. First account in canonical order, or `null` when [accounts] is empty.
         */
        fun selectPrimary(accounts: List<GlucoseAccount>): GlucoseAccount? {
            if (accounts.isEmpty()) return null
            val sorted = accounts.sortedWith(Comparator)
            return sorted.firstOrNull { it.isSelf && it.enabled }
                ?: sorted.firstOrNull { it.enabled }
                ?: sorted.firstOrNull { it.isSelf }
                ?: sorted.first()
        }
    }
}

/**
 * In-memory carrier for Dexcom Share publisher credentials being saved to encrypted storage.
 *
 * [toString] is explicitly redacted so credentials are never accidentally logged.
 */
data class ShareCredentials(
    val username: String,
    val password: String,
) {
    init {
        require(username.isNotBlank()) { "Share username must not be blank" }
        require(password.isNotBlank()) { "Share password must not be blank" }
    }

    override fun toString(): String = "ShareCredentials(username=<redacted>, password=<redacted>)"
}

/**
 * Summary of whether encrypted credentials exist for a [GlucoseAccount].
 *
 * [toString] redacts [shareUsername] so account credentials are never logged.
 */
data class GlucoseAccountCredentialStatus(
    val accountId: String,
    val hasShareCredentials: Boolean,
    val shareUsername: String? = null,
    val hasNightscoutSecret: Boolean = false,
) {
    override fun toString(): String =
        "GlucoseAccountCredentialStatus(accountId=$accountId, " +
            "hasShareCredentials=$hasShareCredentials, " +
            "shareUsername=${if (shareUsername.isNullOrBlank()) "null" else "<redacted>"}, " +
            "hasNightscoutSecret=$hasNightscoutSecret)"
}

/**
 * Typed domain validation errors returned when creating, updating, or restoring [GlucoseAccount]s.
 */
sealed class GlucoseAccountValidationException(message: String) : IllegalArgumentException(message) {
    class DuplicateSelfAccount(
        val existingAccountId: String,
    ) : GlucoseAccountValidationException("At most one SELF glucose account is allowed")

    class BlankOtherDisplayName :
        GlucoseAccountValidationException("OTHER glucose account requires a non-blank display name")

    class MaxAccountsReached(
        val limit: Int = GlucoseAccount.MAX_ACCOUNTS,
    ) : GlucoseAccountValidationException("Cannot configure more than $limit glucose accounts")

    class AccountNotFound(
        val accountId: String,
    ) : GlucoseAccountValidationException("Glucose account not found: $accountId")
}
