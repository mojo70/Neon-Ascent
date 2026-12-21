package com.neon.ascent.core.data.glucose

import android.util.Log
import com.neon.ascent.core.domain.glucose.GlucoseReading
import com.neon.ascent.core.domain.glucose.GlucoseRepository
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import javax.inject.Inject
import javax.inject.Singleton

/**
 * Room-backed [GlucoseRepository] implementation synchronized from [ShareApiClient].
 *
 * Room is the single source of truth for all observations and history queries.
 * Concurrent [refresh] calls are serialized to avoid duplicate re-authentication storms.
 */
@Singleton
class GlucoseRepositoryImpl internal constructor(
    private val shareApiClient: ShareApiClient,
    private val glucoseDao: GlucoseDao,
    private val credentialStore: DexcomCredentialStore,
    private val nowMillis: () -> Long = System::currentTimeMillis
) : GlucoseRepository {

    @Inject
    constructor(
        shareApiClient: ShareApiClient,
        glucoseDao: GlucoseDao,
        credentialStore: DexcomCredentialStore
    ) : this(
        shareApiClient = shareApiClient,
        glucoseDao = glucoseDao,
        credentialStore = credentialStore,
        nowMillis = System::currentTimeMillis
    )

    private val refreshMutex = Mutex()

    override fun observeLatest(): Flow<GlucoseReading?> =
        glucoseDao.getLatest().map { entity -> entity?.toDomain() }

    override suspend fun getHistory(hours: Int): List<GlucoseReading> {
        if (hours <= 0) return emptyList()
        val sinceTimestamp = nowMillis() - hours.toLong() * MILLIS_PER_HOUR
        return glucoseDao.getSince(sinceTimestamp).first().map { it.toDomain() }
    }

    override suspend fun refresh(): Result<Unit> = refreshMutex.withLock {
        try {
            val cachedSessionId = credentialStore.getSessionId()

            if (cachedSessionId != null) {
                val firstAttempt = shareApiClient.getLatestReadings(
                    sessionId = cachedSessionId,
                    minutes = DEFAULT_FETCH_MINUTES,
                    maxCount = DEFAULT_MAX_COUNT
                )
                if (firstAttempt.isSuccess) {
                    persistAndPrune(firstAttempt.getOrThrow())
                    return@withLock Result.success(Unit)
                }

                val error = firstAttempt.exceptionOrNull()
                if (error !is ShareApiException.SessionExpiredException) {
                    return@withLock Result.failure(error ?: IllegalStateException("Unknown Share API error"))
                }

                // Session expired: clear it and re-authenticate exactly once.
                logDebug("Cached Dexcom Share session expired; re-authenticating once")
                credentialStore.clearSession()
            }

            val freshSessionId = establishSession().getOrElse { authError ->
                return@withLock Result.failure(authError)
            }

            val fetchResult = shareApiClient.getLatestReadings(
                sessionId = freshSessionId,
                minutes = DEFAULT_FETCH_MINUTES,
                maxCount = DEFAULT_MAX_COUNT
            )

            fetchResult.fold(
                onSuccess = { readings ->
                    persistAndPrune(readings)
                    Result.success(Unit)
                },
                onFailure = { error ->
                    if (error is ShareApiException.SessionExpiredException) {
                        credentialStore.clearSession()
                    }
                    Result.failure(error)
                }
            )
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            logWarn("Glucose refresh failed unexpectedly: ${e.javaClass.simpleName}")
            Result.failure(e)
        }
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

    private suspend fun persistAndPrune(readings: List<GlucoseReading>) {
        if (readings.isNotEmpty()) {
            glucoseDao.insertAll(readings.map { it.toEntity() })
        }
        val cutoff = nowMillis() - RETENTION_MILLIS
        glucoseDao.deleteOlderThan(cutoff)
    }

    private fun logDebug(message: String) {
        runCatching { Log.d(TAG, message) }
    }

    private fun logWarn(message: String) {
        runCatching { Log.w(TAG, message) }
    }

    companion object {
        private const val TAG = "GlucoseRepositoryImpl"
        private const val DEFAULT_FETCH_MINUTES = 60
        private const val DEFAULT_MAX_COUNT = 12
        private const val MILLIS_PER_HOUR = 60L * 60L * 1000L
        private const val RETENTION_MILLIS = 7L * 24L * MILLIS_PER_HOUR
    }
}
