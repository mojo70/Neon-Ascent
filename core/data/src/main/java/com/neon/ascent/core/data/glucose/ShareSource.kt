package com.neon.ascent.core.data.glucose

import android.util.Log
import com.neon.ascent.core.domain.glucose.GlucoseReading
import com.neon.ascent.core.domain.glucose.GlucoseSource
import javax.inject.Inject
import javax.inject.Singleton

/**
 * Primary [GlucoseSource] backed by Dexcom Share ([ShareApiClient] + [DexcomCredentialStore]).
 *
 * Manages session reuse and single-shot re-authentication when a cached session expires.
 */
@Singleton
class ShareSource @Inject constructor(
    private val shareApiClient: ShareApiClient,
    private val credentialStore: DexcomCredentialStore
) : GlucoseSource {

    override suspend fun fetchLatest(): Result<List<GlucoseReading>> {
        val cachedSessionId = credentialStore.getSessionId()

        val fetchResult = if (cachedSessionId != null) {
            shareApiClient.getLatestReadings(
                sessionId = cachedSessionId,
                minutes = DEFAULT_FETCH_MINUTES,
                maxCount = DEFAULT_MAX_COUNT,
                reauthenticate = {
                    logDebug("Cached Dexcom Share session expired; re-authenticating once")
                    credentialStore.clearSession()
                    establishSession()
                }
            )
        } else {
            val freshSessionId = establishSession().getOrElse { authError ->
                return Result.failure(authError)
            }
            shareApiClient.getLatestReadings(
                sessionId = freshSessionId,
                minutes = DEFAULT_FETCH_MINUTES,
                maxCount = DEFAULT_MAX_COUNT
            )
        }

        if (fetchResult.exceptionOrNull() is ShareApiException.SessionExpiredException) {
            credentialStore.clearSession()
        }
        return fetchResult
    }

    /**
     * Establishes a new Dexcom Share session ID using stored credentials.
     * Reuses a cached `accountId` when present, falling back to full two-step authentication.
     */
    private suspend fun establishSession(): Result<String> {
        val username = credentialStore.getUsername()
        val password = credentialStore.getPassword()
        if (username.isNullOrBlank() || password.isNullOrBlank()) {
            return Result.failure(
                ShareApiException.AuthenticationException(
                    message = "Dexcom Share credentials are not configured"
                )
            )
        }

        val cachedAccountId = credentialStore.getAccountId()
        if (cachedAccountId != null) {
            val loginResult = shareApiClient.login(cachedAccountId, password)
            if (loginResult.isSuccess) {
                val sessionId = loginResult.getOrThrow()
                credentialStore.saveSessionId(sessionId)
                return Result.success(sessionId)
            }

            val loginError = loginResult.exceptionOrNull()
            if (loginError !is ShareApiException.AuthenticationException) {
                return Result.failure(loginError ?: IllegalStateException("Login failed"))
            }
            logDebug("Cached accountId login failed; running full two-step authentication")
        }

        val accountId = shareApiClient.authenticate(username, password)
            .getOrElse { error -> return Result.failure(error) }
        credentialStore.saveAccountId(accountId)

        val sessionId = shareApiClient.login(accountId, password)
            .getOrElse { error -> return Result.failure(error) }
        credentialStore.saveSessionId(sessionId)

        return Result.success(sessionId)
    }

    private fun logDebug(message: String) {
        runCatching { Log.d(TAG, ShareApiClient.sanitizeSensitiveText(message)) }
    }

    companion object {
        private const val TAG = "ShareSource"
        internal const val DEFAULT_FETCH_MINUTES = 60
        internal const val DEFAULT_MAX_COUNT = 12
    }
}
