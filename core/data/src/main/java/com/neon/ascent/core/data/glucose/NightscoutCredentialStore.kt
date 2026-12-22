package com.neon.ascent.core.data.glucose

import com.neon.ascent.core.data.local.UplinkSecurityManager
import javax.inject.Inject
import javax.inject.Singleton

/**
 * Secure credential store for the optional Nightscout API secret or access token.
 *
 * Persisted via [UplinkSecurityManager] (`EncryptedSharedPreferences` + Android Keystore AES256-GCM)
 * and never logged.
 */
interface NightscoutCredentialStore {
    /** Saves the Nightscout API secret or access token securely; clears it if blank. */
    fun saveApiSecret(secret: String)

    /** Returns the stored API secret or access token, or `null` if not configured. */
    fun getApiSecret(): String?

    /** Clears the stored Nightscout API secret or access token. */
    fun clear()

    /** Returns `true` when a non-blank API secret or access token is stored. */
    fun hasApiSecret(): Boolean = !getApiSecret().isNullOrBlank()
}

/**
 * [NightscoutCredentialStore] implementation backed by [UplinkSecurityManager].
 */
@Singleton
class EncryptedNightscoutCredentialStore @Inject constructor(
    private val securityManager: UplinkSecurityManager,
) : NightscoutCredentialStore {

    override fun saveApiSecret(secret: String) {
        val trimmed = secret.trim()
        if (trimmed.isEmpty()) {
            clear()
        } else {
            securityManager.saveToken(PROVIDER, KEY_API_SECRET, trimmed)
        }
    }

    override fun getApiSecret(): String? =
        securityManager.getToken(PROVIDER, KEY_API_SECRET)?.takeIf { it.isNotBlank() }

    override fun clear() {
        securityManager.clearProviderTokens(PROVIDER)
    }

    companion object {
        private const val PROVIDER = "nightscout_fallback"
        private const val KEY_API_SECRET = "api_secret"
    }
}
