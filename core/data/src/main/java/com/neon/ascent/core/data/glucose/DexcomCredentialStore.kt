package com.neon.ascent.core.data.glucose

import com.neon.ascent.core.data.local.UplinkSecurityManager
import javax.inject.Inject
import javax.inject.Singleton

/**
 * Secure credential and session store for Dexcom Share publisher authentication.
 *
 * Credentials and tokens are persisted using Neon Ascent's [UplinkSecurityManager]
 * (`EncryptedSharedPreferences` + Android Keystore AES256-GCM).
 */
interface DexcomCredentialStore {
    /** Saves Dexcom Share publisher credentials and clears any stale cached session/account IDs. */
    fun save(username: String, password: String)

    /** Returns the stored publisher username, or null if not configured. */
    fun getUsername(): String?

    /** Returns the stored publisher password, or null if not configured. */
    fun getPassword(): String?

    /** Clears all stored Dexcom Share credentials and cached session tokens. */
    fun clear()

    /** Returns true when both username and password are present. */
    fun hasCredentials(): Boolean =
        !getUsername().isNullOrBlank() && !getPassword().isNullOrBlank()

    fun getAccountId(): String?
    fun saveAccountId(accountId: String)
    fun getSessionId(): String?
    fun saveSessionId(sessionId: String)
    fun clearSession()
}

/**
 * [DexcomCredentialStore] implementation backed by [UplinkSecurityManager].
 */
@Singleton
class EncryptedDexcomCredentialStore @Inject constructor(
    private val securityManager: UplinkSecurityManager
) : DexcomCredentialStore {

    override fun save(username: String, password: String) {
        securityManager.saveToken(PROVIDER, KEY_USERNAME, username.trim())
        securityManager.saveToken(PROVIDER, KEY_PASSWORD, password)
        securityManager.deleteToken(PROVIDER, KEY_ACCOUNT_ID)
        securityManager.deleteToken(PROVIDER, KEY_SESSION_ID)
    }

    override fun getUsername(): String? =
        securityManager.getToken(PROVIDER, KEY_USERNAME)?.takeIf { it.isNotBlank() }

    override fun getPassword(): String? =
        securityManager.getToken(PROVIDER, KEY_PASSWORD)?.takeIf { it.isNotBlank() }

    override fun clear() {
        securityManager.clearProviderTokens(PROVIDER)
    }

    override fun getAccountId(): String? =
        securityManager.getToken(PROVIDER, KEY_ACCOUNT_ID)?.takeIf { it.isNotBlank() }

    override fun saveAccountId(accountId: String) {
        securityManager.saveToken(PROVIDER, KEY_ACCOUNT_ID, accountId)
    }

    override fun getSessionId(): String? =
        securityManager.getToken(PROVIDER, KEY_SESSION_ID)?.takeIf { it.isNotBlank() }

    override fun saveSessionId(sessionId: String) {
        securityManager.saveToken(PROVIDER, KEY_SESSION_ID, sessionId)
    }

    override fun clearSession() {
        securityManager.deleteToken(PROVIDER, KEY_SESSION_ID)
    }

    companion object {
        private const val PROVIDER = "dexcom_share"
        private const val KEY_USERNAME = "username"
        private const val KEY_PASSWORD = "password"
        private const val KEY_ACCOUNT_ID = "account_id"
        private const val KEY_SESSION_ID = "session_id"
    }
}
