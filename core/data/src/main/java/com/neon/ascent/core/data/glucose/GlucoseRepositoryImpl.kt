package com.neon.ascent.core.data.glucose

import android.util.Log
import com.neon.ascent.core.domain.glucose.GlucoseReading
import com.neon.ascent.core.domain.glucose.GlucoseRefreshFailureReason
import com.neon.ascent.core.domain.glucose.GlucoseRefreshResult
import com.neon.ascent.core.domain.glucose.GlucoseRepository
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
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
 * Tracks [lastSuccessfulPoll] and returns [GlucoseRefreshResult] so callers can distinguish
 * new readings, no new data, and request failures.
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
    private val _lastSuccessfulPoll = MutableStateFlow<Long?>(null)

    override val lastSuccessfulPoll: StateFlow<Long?> = _lastSuccessfulPoll.asStateFlow()

    override fun observeLatest(): Flow<GlucoseReading?> =
        glucoseDao.getLatest().map { entity -> entity?.toDomain() }

    override suspend fun getHistory(hours: Int): List<GlucoseReading> {
        if (hours <= 0) return emptyList()
        val sinceTimestamp = nowMillis() - hours.toLong() * MILLIS_PER_HOUR
        return glucoseDao.getSince(sinceTimestamp).first().map { it.toDomain() }
    }

    override suspend fun refresh(): GlucoseRefreshResult = refreshMutex.withLock {
        try {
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
                    return@withLock mapFailure(authError)
                }
                shareApiClient.getLatestReadings(
                    sessionId = freshSessionId,
                    minutes = DEFAULT_FETCH_MINUTES,
                    maxCount = DEFAULT_MAX_COUNT
                )
            }

            fetchResult.fold(
                onSuccess = { readings ->
                    handleSuccessfulFetch(readings)
                },
                onFailure = { error ->
                    if (error is ShareApiException.SessionExpiredException) {
                        credentialStore.clearSession()
                    }
                    mapFailure(error)
                }
            )
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            logWarn("Glucose refresh failed unexpectedly: ${e.javaClass.simpleName}")
            GlucoseRefreshResult.RequestFailed(
                reason = GlucoseRefreshFailureReason.UNKNOWN,
                message = "Unexpected glucose refresh failure (${e.javaClass.simpleName})",
                cause = null
            )
        }
    }

    private suspend fun handleSuccessfulFetch(readings: List<GlucoseReading>): GlucoseRefreshResult {
        val previousLatestTimestamp = glucoseDao.getLatest().first()?.timestamp
        val polledAt = nowMillis()

        if (readings.isNotEmpty()) {
            glucoseDao.insertAll(readings.map { it.toEntity() })
        }
        val cutoff = polledAt - RETENTION_MILLIS
        glucoseDao.deleteOlderThan(cutoff)

        _lastSuccessfulPoll.value = polledAt

        val newReadings = if (previousLatestTimestamp == null) {
            readings
        } else {
            readings.filter { it.timestamp > previousLatestTimestamp }
        }

        val newestReading = newReadings.maxByOrNull { it.timestamp }
        return if (newestReading != null) {
            GlucoseRefreshResult.NewData(
                latestReading = newestReading,
                newReadingCount = newReadings.size,
                polledAtMillis = polledAt
            )
        } else {
            GlucoseRefreshResult.NoNewData(polledAtMillis = polledAt)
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

    private fun mapFailure(error: Throwable): GlucoseRefreshResult.RequestFailed {
        val reason = when (error) {
            is ShareApiException.NetworkException ->
                if (error.isTimeout) {
                    GlucoseRefreshFailureReason.NETWORK_TIMEOUT
                } else {
                    GlucoseRefreshFailureReason.NETWORK_ERROR
                }
            is ShareApiException.AuthenticationException ->
                GlucoseRefreshFailureReason.AUTHENTICATION_FAILED
            is ShareApiException.SessionExpiredException ->
                GlucoseRefreshFailureReason.SESSION_EXPIRED
            is ShareApiException.HttpErrorException ->
                GlucoseRefreshFailureReason.SERVER_ERROR
            is ShareApiException.ParseException ->
                GlucoseRefreshFailureReason.PARSE_ERROR
            else -> GlucoseRefreshFailureReason.UNKNOWN
        }

        val safeMessage = ShareApiClient.sanitizeSensitiveText(
            error.message?.takeIf { it.isNotBlank() } ?: "Dexcom Share request failed"
        )
        return GlucoseRefreshResult.RequestFailed(
            reason = reason,
            message = safeMessage,
            cause = error
        )
    }

    private fun logDebug(message: String) {
        runCatching { Log.d(TAG, ShareApiClient.sanitizeSensitiveText(message)) }
    }

    private fun logWarn(message: String) {
        runCatching { Log.w(TAG, ShareApiClient.sanitizeSensitiveText(message)) }
    }

    companion object {
        private const val TAG = "GlucoseRepositoryImpl"
        private const val DEFAULT_FETCH_MINUTES = 60
        private const val DEFAULT_MAX_COUNT = 12
        private const val MILLIS_PER_HOUR = 60L * 60L * 1000L
        private const val RETENTION_MILLIS = 7L * 24L * MILLIS_PER_HOUR
    }
}
