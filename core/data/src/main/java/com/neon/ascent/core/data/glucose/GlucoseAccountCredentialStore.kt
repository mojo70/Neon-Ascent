package com.neon.ascent.core.data.glucose

import com.neon.ascent.core.data.local.UplinkSecurityManager
import java.util.concurrent.ConcurrentHashMap
import javax.inject.Inject
import javax.inject.Singleton

/**
 * Per-account encrypted credential store for Dexcom Share publisher credentials, cached Share
 * sessions, and optional Nightscout API secrets/tokens.
 *
 * Every secret is isolated strictly by `accountId` so accounts never share sessions or tokens,
 * and no secret value is ever logged.
 */
interface GlucoseAccountCredentialStore {

    /** Saves Dexcom Share publisher credentials for [accountId] and clears any cached Share session. */
    fun saveShareCredentials(accountId: String, username: String, password: String)

    /** Returns the stored Dexcom Share username for [accountId], or `null` if not configured. */
    fun getShareUsername(accountId: String): String?

    /** Returns the stored Dexcom Share password for [accountId], or `null` if not configured. */
    fun getSharePassword(accountId: String): String?

    /** Returns `true` when both Share username and password are stored for [accountId]. */
    fun hasShareCredentials(accountId: String): Boolean =
        !getShareUsername(accountId).isNullOrBlank() && !getSharePassword(accountId).isNullOrBlank()

    /** Returns the cached Dexcom Share publisher accountId for [accountId], or `null`. */
    fun getShareAccountId(accountId: String): String?

    /** Caches the Dexcom Share publisher accountId for [accountId]. */
    fun saveShareAccountId(accountId: String, dexcomAccountId: String)

    /** Returns the cached Dexcom Share sessionId for [accountId], or `null`. */
    fun getShareSessionId(accountId: String): String?

    /** Caches the Dexcom Share sessionId for [accountId]. */
    fun saveShareSessionId(accountId: String, sessionId: String)

    /** Clears only the cached Dexcom Share sessionId for [accountId]. */
    fun clearShareSession(accountId: String)

    /** Clears stored Dexcom Share credentials and cached session tokens for [accountId]. */
    fun clearShareCredentials(accountId: String)

    /** Saves the Nightscout API secret or access token for [accountId]; clears it if blank. */
    fun saveNightscoutSecret(accountId: String, secret: String)

    /** Returns the stored Nightscout API secret or access token for [accountId], or `null`. */
    fun getNightscoutSecret(accountId: String): String?

    /** Returns `true` when a non-blank Nightscout secret/token is stored for [accountId]. */
    fun hasNightscoutSecret(accountId: String): Boolean =
        !getNightscoutSecret(accountId).isNullOrBlank()

    /** Clears the stored Nightscout API secret or access token for [accountId]. */
    fun clearNightscoutSecret(accountId: String)

    /** Wipes all stored Share and Nightscout credentials and tokens for [accountId]. */
    fun clearAllForAccount(accountId: String) {
        clearShareCredentials(accountId)
        clearNightscoutSecret(accountId)
    }

    /**
     * Returns a [DexcomCredentialStore] view scoped strictly to [accountId] so existing
     * [ShareSource] logic can be reused per account without sharing state.
     */
    fun dexcomStoreForAccount(accountId: String): DexcomCredentialStore {
        require(accountId.isNotBlank()) { "accountId must not be blank" }
        val delegate = this
        return object : DexcomCredentialStore {
            override fun save(username: String, password: String) =
                delegate.saveShareCredentials(accountId, username, password)

            override fun getUsername(): String? = delegate.getShareUsername(accountId)

            override fun getPassword(): String? = delegate.getSharePassword(accountId)

            override fun clear() = delegate.clearShareCredentials(accountId)

            override fun getAccountId(): String? = delegate.getShareAccountId(accountId)

            override fun saveAccountId(accountId: String) =
                delegate.saveShareAccountId(accountId = accountIdForScope(), dexcomAccountId = accountId)

            override fun getSessionId(): String? = delegate.getShareSessionId(accountId)

            override fun saveSessionId(sessionId: String) =
                delegate.saveShareSessionId(accountId, sessionId)

            override fun clearSession() = delegate.clearShareSession(accountId)

            private fun accountIdForScope(): String = accountId
        }
    }

    /**
     * Returns a [NightscoutCredentialStore] view scoped strictly to [accountId].
     */
    fun nightscoutStoreForAccount(accountId: String): NightscoutCredentialStore {
        require(accountId.isNotBlank()) { "accountId must not be blank" }
        val delegate = this
        return object : NightscoutCredentialStore {
            override fun saveApiSecret(secret: String) =
                delegate.saveNightscoutSecret(accountId, secret)

            override fun getApiSecret(): String? = delegate.getNightscoutSecret(accountId)

            override fun clear() = delegate.clearNightscoutSecret(accountId)
        }
    }
}

/**
 * [GlucoseAccountCredentialStore] implementation backed by [UplinkSecurityManager]
 * (`EncryptedSharedPreferences` + Android Keystore AES256-GCM).
 *
 * Uses explicit per-key deletions and a `::` namespace separator so clearing one account can
 * never collide with another account whose ID shares a prefix.
 */
@Singleton
class EncryptedGlucoseAccountCredentialStore @Inject constructor(
    private val securityManager: UplinkSecurityManager,
) : GlucoseAccountCredentialStore {

    override fun saveShareCredentials(accountId: String, username: String, password: String) {
        val provider = shareProvider(accountId)
        securityManager.saveToken(provider, KEY_USERNAME, username.trim())
        securityManager.saveToken(provider, KEY_PASSWORD, password)
        securityManager.deleteToken(provider, KEY_ACCOUNT_ID)
        securityManager.deleteToken(provider, KEY_SESSION_ID)
    }

    override fun getShareUsername(accountId: String): String? =
        securityManager.getToken(shareProvider(accountId), KEY_USERNAME)?.takeIf { it.isNotBlank() }

    override fun getSharePassword(accountId: String): String? =
        securityManager.getToken(shareProvider(accountId), KEY_PASSWORD)?.takeIf { it.isNotBlank() }

    override fun getShareAccountId(accountId: String): String? =
        securityManager.getToken(shareProvider(accountId), KEY_ACCOUNT_ID)?.takeIf { it.isNotBlank() }

    override fun saveShareAccountId(accountId: String, dexcomAccountId: String) {
        securityManager.saveToken(shareProvider(accountId), KEY_ACCOUNT_ID, dexcomAccountId)
    }

    override fun getShareSessionId(accountId: String): String? =
        securityManager.getToken(shareProvider(accountId), KEY_SESSION_ID)?.takeIf { it.isNotBlank() }

    override fun saveShareSessionId(accountId: String, sessionId: String) {
        securityManager.saveToken(shareProvider(accountId), KEY_SESSION_ID, sessionId)
    }

    override fun clearShareSession(accountId: String) {
        securityManager.deleteToken(shareProvider(accountId), KEY_SESSION_ID)
    }

    override fun clearShareCredentials(accountId: String) {
        val provider = shareProvider(accountId)
        securityManager.deleteToken(provider, KEY_USERNAME)
        securityManager.deleteToken(provider, KEY_PASSWORD)
        securityManager.deleteToken(provider, KEY_ACCOUNT_ID)
        securityManager.deleteToken(provider, KEY_SESSION_ID)
    }

    override fun saveNightscoutSecret(accountId: String, secret: String) {
        val trimmed = secret.trim()
        if (trimmed.isEmpty()) {
            clearNightscoutSecret(accountId)
        } else {
            securityManager.saveToken(nightscoutProvider(accountId), KEY_API_SECRET, trimmed)
        }
    }

    override fun getNightscoutSecret(accountId: String): String? =
        securityManager.getToken(nightscoutProvider(accountId), KEY_API_SECRET)
            ?.takeIf { it.isNotBlank() }

    override fun clearNightscoutSecret(accountId: String) {
        securityManager.deleteToken(nightscoutProvider(accountId), KEY_API_SECRET)
    }

    private fun shareProvider(accountId: String): String {
        val cleanId = accountId.trim()
        require(cleanId.isNotBlank()) { "accountId must not be blank" }
        return "$SHARE_PROVIDER_PREFIX$cleanId$PROVIDER_SUFFIX"
    }

    private fun nightscoutProvider(accountId: String): String {
        val cleanId = accountId.trim()
        require(cleanId.isNotBlank()) { "accountId must not be blank" }
        return "$NIGHTSCOUT_PROVIDER_PREFIX$cleanId$PROVIDER_SUFFIX"
    }

    companion object {
        private const val SHARE_PROVIDER_PREFIX = "dexcom_share_acct::"
        private const val NIGHTSCOUT_PROVIDER_PREFIX = "nightscout_acct::"
        private const val PROVIDER_SUFFIX = "::v1"

        private const val KEY_USERNAME = "username"
        private const val KEY_PASSWORD = "password"
        private const val KEY_ACCOUNT_ID = "account_id"
        private const val KEY_SESSION_ID = "session_id"
        private const val KEY_API_SECRET = "api_secret"
    }
}

/**
 * In-memory [GlucoseAccountCredentialStore] for deterministic JVM unit tests.
 */
class InMemoryGlucoseAccountCredentialStore : GlucoseAccountCredentialStore {

    private data class ShareEntry(
        val username: String? = null,
        val password: String? = null,
        val dexcomAccountId: String? = null,
        val sessionId: String? = null,
    )

    private val shareMap = ConcurrentHashMap<String, ShareEntry>()
    private val nightscoutMap = ConcurrentHashMap<String, String>()

    override fun saveShareCredentials(accountId: String, username: String, password: String) {
        val key = requireCleanId(accountId)
        shareMap[key] = ShareEntry(username = username.trim(), password = password)
    }

    override fun getShareUsername(accountId: String): String? =
        shareMap[requireCleanId(accountId)]?.username?.takeIf { it.isNotBlank() }

    override fun getSharePassword(accountId: String): String? =
        shareMap[requireCleanId(accountId)]?.password?.takeIf { it.isNotBlank() }

    override fun getShareAccountId(accountId: String): String? =
        shareMap[requireCleanId(accountId)]?.dexcomAccountId?.takeIf { it.isNotBlank() }

    override fun saveShareAccountId(accountId: String, dexcomAccountId: String) {
        val key = requireCleanId(accountId)
        shareMap.compute(key) { _, existing ->
            (existing ?: ShareEntry()).copy(dexcomAccountId = dexcomAccountId)
        }
    }

    override fun getShareSessionId(accountId: String): String? =
        shareMap[requireCleanId(accountId)]?.sessionId?.takeIf { it.isNotBlank() }

    override fun saveShareSessionId(accountId: String, sessionId: String) {
        val key = requireCleanId(accountId)
        shareMap.compute(key) { _, existing ->
            (existing ?: ShareEntry()).copy(sessionId = sessionId)
        }
    }

    override fun clearShareSession(accountId: String) {
        val key = requireCleanId(accountId)
        shareMap.computeIfPresent(key) { _, existing ->
            existing.copy(sessionId = null)
        }
    }

    override fun clearShareCredentials(accountId: String) {
        shareMap.remove(requireCleanId(accountId))
    }

    override fun saveNightscoutSecret(accountId: String, secret: String) {
        val key = requireCleanId(accountId)
        val trimmed = secret.trim()
        if (trimmed.isEmpty()) {
            nightscoutMap.remove(key)
        } else {
            nightscoutMap[key] = trimmed
        }
    }

    override fun getNightscoutSecret(accountId: String): String? =
        nightscoutMap[requireCleanId(accountId)]?.takeIf { it.isNotBlank() }

    override fun clearNightscoutSecret(accountId: String) {
        nightscoutMap.remove(requireCleanId(accountId))
    }

    private fun requireCleanId(accountId: String): String {
        val clean = accountId.trim()
        require(clean.isNotBlank()) { "accountId must not be blank" }
        return clean
    }
}
