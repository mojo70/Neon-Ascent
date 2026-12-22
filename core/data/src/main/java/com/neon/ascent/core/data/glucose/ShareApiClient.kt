package com.neon.ascent.core.data.glucose

import android.util.Log
import com.neon.ascent.core.domain.glucose.GlucoseReading
import com.neon.ascent.core.domain.glucose.Trend
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.delay
import kotlinx.coroutines.suspendCancellableCoroutine
import kotlinx.serialization.SerializationException
import kotlinx.serialization.encodeToString
import kotlinx.serialization.json.Json
import okhttp3.Call
import okhttp3.Callback
import okhttp3.HttpUrl.Companion.toHttpUrl
import okhttp3.MediaType.Companion.toMediaType
import okhttp3.OkHttpClient
import okhttp3.Request
import okhttp3.RequestBody.Companion.toRequestBody
import okhttp3.Response
import java.io.IOException
import java.io.InterruptedIOException
import java.net.SocketTimeoutException
import java.util.concurrent.TimeUnit
import javax.inject.Inject
import javax.inject.Singleton
import kotlin.coroutines.resume
import kotlin.coroutines.resumeWithException
import kotlin.time.Duration.Companion.milliseconds

/**
 * Typed failures emitted by [ShareApiClient] so callers can distinguish
 * session expiration (requiring re-auth) from credential, network, or parse errors.
 */
sealed class ShareApiException(
    message: String,
    cause: Throwable? = null
) : Exception(message, cause) {

    /** Session is missing, invalid, or expired — caller should re-authenticate. */
    class SessionExpiredException(
        val httpCode: Int,
        val errorCode: String? = null,
        message: String
    ) : ShareApiException(message)

    /** Publisher credentials or account ID were rejected by Dexcom Share. */
    class AuthenticationException(
        val httpCode: Int? = null,
        val errorCode: String? = null,
        message: String
    ) : ShareApiException(message)

    /** Unexpected non-2xx HTTP response from Dexcom Share. */
    class HttpErrorException(
        val httpCode: Int,
        val errorCode: String? = null,
        message: String
    ) : ShareApiException(message)

    /** Network/transport I/O or timeout failure. */
    class NetworkException(
        message: String,
        cause: Throwable? = null,
        val isTimeout: Boolean = false,
        internal val isRetryable: Boolean = true
    ) : ShareApiException(message, cause)

    /** Response body could not be decoded as expected JSON. */
    class ParseException(
        message: String,
        cause: Throwable? = null
    ) : ShareApiException(message, cause)
}

/**
 * HTTP client for the unofficial Dexcom Share follower API.
 *
 * Hardened against transient network failures and session expiry:
 * - Retries transient network/5xx errors up to [retryBackoffMillis] attempts with short backoff.
 * - Optionally re-authenticates once and retries on 401/session-invalid responses.
 * - Uses a dedicated [OkHttpClient] with strict timeouts and no body/URL logging so credentials
 *   and session IDs are never emitted to logcat.
 */
@Singleton
class ShareApiClient internal constructor(
    private val httpClient: OkHttpClient,
    private val baseUrl: String = ShareConstants.US_BASE_URL,
    private val json: Json = defaultJson,
    private val retryBackoffMillis: List<Long> = DEFAULT_RETRY_BACKOFF_MILLIS,
    private val delayMillis: suspend (Long) -> Unit = { delay(it.milliseconds) },
    private val logger: (level: Int, message: String) -> Unit = defaultLogger
) {
    @Inject
    constructor() : this(
        httpClient = defaultHttpClient(),
        baseUrl = ShareConstants.US_BASE_URL,
        json = defaultJson,
        retryBackoffMillis = DEFAULT_RETRY_BACKOFF_MILLIS,
        delayMillis = { delay(it.milliseconds) },
        logger = defaultLogger
    )

    /**
     * Step 1 of the Dexcom Share auth flow: exchanges publisher credentials for an `accountId`.
     */
    suspend fun authenticate(username: String, password: String): Result<String> {
        if (username.isBlank() || password.isBlank()) {
            return Result.failure(
                ShareApiException.AuthenticationException(
                    message = "Username and password must not be blank"
                )
            )
        }

        logDebug("Authenticating Dexcom Share publisher account")
        val payload = ShareAuthRequest(
            accountName = username,
            password = password,
            applicationId = ShareConstants.APPLICATION_ID
        )
        val request = buildJsonPostRequest(
            url = buildEndpointUrl(ShareConstants.AUTHENTICATE),
            jsonBody = json.encodeToString(payload)
        )

        return executeRequest(request, isAuthEndpoint = true) { body ->
            val accountId = decodeQuotedId(body)
            if (!isValidGuid(accountId)) {
                throw ShareApiException.AuthenticationException(
                    httpCode = 200,
                    message = "Dexcom Share returned an invalid account ID"
                )
            }
            logDebug("Dexcom Share publisher authentication succeeded")
            accountId
        }
    }

    /**
     * Step 2 of the Dexcom Share auth flow: exchanges `accountId` + password for a `sessionId`.
     */
    suspend fun login(accountId: String, password: String): Result<String> {
        if (!isValidGuid(accountId) || password.isBlank()) {
            return Result.failure(
                ShareApiException.AuthenticationException(
                    message = "Valid accountId and non-blank password are required"
                )
            )
        }

        logDebug("Logging into Dexcom Share session")
        val payload = ShareLoginByIdRequest(
            accountId = accountId,
            password = password,
            applicationId = ShareConstants.APPLICATION_ID
        )
        val request = buildJsonPostRequest(
            url = buildEndpointUrl(ShareConstants.LOGIN_BY_ID),
            jsonBody = json.encodeToString(payload)
        )

        return executeRequest(request, isAuthEndpoint = true) { body ->
            val sessionId = decodeQuotedId(body)
            if (!isValidGuid(sessionId)) {
                throw ShareApiException.AuthenticationException(
                    httpCode = 200,
                    message = "Dexcom Share returned an invalid session ID"
                )
            }
            logDebug("Dexcom Share session login succeeded")
            sessionId
        }
    }

    /**
     * Convenience wrapper running the full two-step auth flow (`authenticate` -> `login`)
     * and returning a ready-to-use `sessionId`.
     */
    suspend fun authenticateAndLogin(username: String, password: String): Result<String> {
        val accountId = authenticate(username, password).getOrElse { error ->
            return Result.failure(error)
        }
        return login(accountId, password)
    }

    /**
     * Fetches the latest publisher glucose readings for an active [sessionId].
     *
     * On 401/403 or Dexcom session fault responses (`SessionIdNotFound`, `SessionNotValid`):
     * - If [reauthenticate] is provided, invokes it once to obtain a fresh session ID and retries
     *   the readings request once (never looping if the retry also fails with session expiry).
     * - Otherwise returns `Result.failure(ShareApiException.SessionExpiredException)`.
     */
    suspend fun getLatestReadings(
        sessionId: String,
        minutes: Int = 60,
        maxCount: Int = 10,
        reauthenticate: (suspend () -> Result<String>)? = null
    ): Result<List<GlucoseReading>> {
        val initialResult = fetchLatestReadingsOnce(
            sessionId = sessionId,
            minutes = minutes,
            maxCount = maxCount
        )
        if (initialResult.isSuccess || reauthenticate == null) {
            return initialResult
        }

        val error = initialResult.exceptionOrNull()
        if (error !is ShareApiException.SessionExpiredException) {
            return initialResult
        }

        logWarn("Dexcom Share session invalid or expired; re-authenticating once")
        val freshSessionId = try {
            reauthenticate().getOrElse { authError ->
                return Result.failure(authError)
            }
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            logWarn("Dexcom Share re-authentication failed unexpectedly (${e.javaClass.simpleName})")
            return Result.failure(
                ShareApiException.AuthenticationException(
                    message = "Failed to re-authenticate with Dexcom Share"
                )
            )
        }

        return fetchLatestReadingsOnce(
            sessionId = freshSessionId,
            minutes = minutes,
            maxCount = maxCount
        )
    }

    private suspend fun fetchLatestReadingsOnce(
        sessionId: String,
        minutes: Int,
        maxCount: Int
    ): Result<List<GlucoseReading>> {
        if (!isValidGuid(sessionId)) {
            return Result.failure(
                ShareApiException.SessionExpiredException(
                    httpCode = 401,
                    errorCode = "SessionNotValid",
                    message = "Session ID is missing or invalid; re-authentication required"
                )
            )
        }

        val clampedMinutes = minutes.coerceIn(1, 1440)
        val clampedMaxCount = maxCount.coerceIn(1, 288)
        logDebug("Fetching latest glucose readings (minutes=$clampedMinutes, maxCount=$clampedMaxCount)")

        val url = buildEndpointUrl(ShareConstants.READ_GLUCOSE)
            .toHttpUrl()
            .newBuilder()
            .addQueryParameter("sessionId", sessionId)
            .addQueryParameter("minutes", clampedMinutes.toString())
            .addQueryParameter("maxCount", clampedMaxCount.toString())
            .build()

        val request = Request.Builder()
            .url(url)
            .header("Accept", APPLICATION_JSON)
            .header("Content-Type", APPLICATION_JSON)
            .header("User-Agent", USER_AGENT)
            .post(ByteArray(0).toRequestBody(JSON_MEDIA_TYPE))
            .build()

        return executeRequest(request, isAuthEndpoint = false) { body ->
            val items = try {
                json.decodeFromString<List<ShareGlucoseResponse>>(body)
            } catch (e: SerializationException) {
                throw ShareApiException.ParseException(
                    message = "Failed to decode Dexcom Share glucose response",
                    cause = e
                )
            }

            val readings = items.mapNotNull { item -> item.toDomain() }
                .sortedByDescending { it.timestamp }

            logDebug("Fetched ${readings.size} glucose readings")
            readings
        }
    }

    private suspend fun <T> executeRequest(
        request: Request,
        isAuthEndpoint: Boolean,
        parseSuccess: (String) -> T
    ): Result<T> {
        val maxAttempts = 1 + retryBackoffMillis.size
        var attempt = 0

        while (true) {
            attempt++
            val result = executeSingleAttempt(request, isAuthEndpoint, parseSuccess)
            if (result.isSuccess) {
                return result
            }

            val error = result.exceptionOrNull()
            if (attempt >= maxAttempts || !isTransientFailure(error)) {
                return result
            }

            val backoffMs = retryBackoffMillis[attempt - 1].coerceAtLeast(0L)
            logWarn(
                "Transient Dexcom Share failure (${error?.javaClass?.simpleName}); " +
                    "retrying attempt ${attempt + 1}/$maxAttempts after ${backoffMs}ms"
            )
            delayMillis(backoffMs)
        }
    }

    private suspend fun <T> executeSingleAttempt(
        request: Request,
        isAuthEndpoint: Boolean,
        parseSuccess: (String) -> T
    ): Result<T> {
        return try {
            val httpResult = httpClient.newCall(request).awaitResponse()
            if (!httpResult.isSuccessful) {
                val exception = mapHttpFailure(
                    httpCode = httpResult.code,
                    responseBody = httpResult.body,
                    isAuthEndpoint = isAuthEndpoint
                )
                logWarn("Dexcom Share request failed (http=${httpResult.code}, type=${exception::class.simpleName})")
                return Result.failure(exception)
            }

            Result.success(parseSuccess(httpResult.body))
        } catch (e: CancellationException) {
            throw e
        } catch (e: ShareApiException) {
            logWarn("Dexcom Share API failure (${e::class.simpleName}): ${sanitizeSensitiveText(e.message.orEmpty())}")
            Result.failure(e)
        } catch (e: IOException) {
            val isTimeout = isTimeoutException(e)
            logWarn("Dexcom Share network error (${e.javaClass.simpleName}, timeout=$isTimeout)")
            val message = if (isTimeout) {
                "Dexcom Share request timed out"
            } else {
                "Network error contacting Dexcom Share (${e.javaClass.simpleName})"
            }
            Result.failure(
                ShareApiException.NetworkException(
                    message = message,
                    cause = e,
                    isTimeout = isTimeout,
                    isRetryable = true
                )
            )
        } catch (e: Exception) {
            // Never log raw exception message or stack trace here in case URL/session params are embedded.
            logError("Unexpected error communicating with Dexcom Share (${e.javaClass.simpleName})")
            Result.failure(
                ShareApiException.NetworkException(
                    message = "Unexpected Dexcom Share error (${e.javaClass.simpleName})",
                    cause = null,
                    isTimeout = false,
                    isRetryable = false
                )
            )
        }
    }

    private fun isTransientFailure(error: Throwable?): Boolean = when (error) {
        is ShareApiException.NetworkException -> error.isRetryable
        is ShareApiException.HttpErrorException ->
            error.httpCode == 408 || error.httpCode == 429 || error.httpCode in 500..599
        else -> false
    }

    private fun isTimeoutException(e: IOException): Boolean {
        if (e is SocketTimeoutException) return true
        if (e is InterruptedIOException) {
            val msg = e.message
            return msg == null || msg.contains("timeout", ignoreCase = true)
        }
        return false
    }

    private fun mapHttpFailure(
        httpCode: Int,
        responseBody: String,
        isAuthEndpoint: Boolean
    ): ShareApiException {
        val errorPayload = runCatching {
            if (responseBody.isNotBlank()) {
                json.decodeFromString<ShareErrorResponse>(responseBody)
            } else {
                null
            }
        }.getOrNull()

        val errorCode = errorPayload?.code
        val rawErrorMessage = errorPayload?.message?.takeIf { it.isNotBlank() }
            ?: "HTTP $httpCode from Dexcom Share"
        val errorMessage = sanitizeSensitiveText(rawErrorMessage)

        val normalizedCode = errorCode?.trim()?.lowercase()

        if (normalizedCode in SESSION_ERROR_CODES || (!isAuthEndpoint && (httpCode == 401 || httpCode == 403))) {
            return ShareApiException.SessionExpiredException(
                httpCode = httpCode,
                errorCode = errorCode,
                message = "Dexcom Share session expired or invalid ($errorMessage)"
            )
        }

        if (isAuthEndpoint && (
                httpCode == 401 ||
                    httpCode == 403 ||
                    normalizedCode in AUTH_ERROR_CODES ||
                    normalizedCode?.startsWith("sso_authenticate") == true
                )
        ) {
            return ShareApiException.AuthenticationException(
                httpCode = httpCode,
                errorCode = errorCode,
                message = "Dexcom Share authentication failed ($errorMessage)"
            )
        }

        return ShareApiException.HttpErrorException(
            httpCode = httpCode,
            errorCode = errorCode,
            message = "Dexcom Share HTTP $httpCode${errorCode?.let { " [$it]" } ?: ""}: $errorMessage"
        )
    }

    private fun decodeQuotedId(body: String): String {
        val trimmed = body.trim()
        if (trimmed.isEmpty()) {
            throw ShareApiException.ParseException("Empty ID response from Dexcom Share")
        }
        return try {
            json.decodeFromString<String>(trimmed).trim()
        } catch (e: SerializationException) {
            // Fallback in case the server returns an unquoted plain string
            trimmed.trim('"').ifBlank {
                throw ShareApiException.ParseException("Failed to decode ID from Dexcom Share", e)
            }
        }
    }

    private fun ShareGlucoseResponse.toDomain(): GlucoseReading? {
        val timestamp = parseDexcomDate(wt)
            ?: parseDexcomDate(st)
            ?: parseDexcomDate(dt)

        if (timestamp == null) {
            logWarn("Skipping glucose reading with unparseable timestamp")
            return null
        }

        return GlucoseReading(
            value = value,
            timestamp = timestamp,
            trend = Trend.fromShareValue(trend),
            rawDt = dt.takeIf { it.isNotBlank() }
        )
    }

    private fun buildEndpointUrl(endpoint: String): String {
        val normalizedBase = baseUrl.trimEnd('/')
        val normalizedEndpoint = endpoint.trimStart('/')
        return "$normalizedBase/$normalizedEndpoint"
    }

    private fun buildJsonPostRequest(url: String, jsonBody: String): Request {
        return Request.Builder()
            .url(url)
            .header("Accept", APPLICATION_JSON)
            .header("Content-Type", APPLICATION_JSON)
            .header("User-Agent", USER_AGENT)
            .post(jsonBody.toRequestBody(JSON_MEDIA_TYPE))
            .build()
    }

    private suspend fun Call.awaitResponse(): RawHttpResponse =
        suspendCancellableCoroutine { continuation ->
            continuation.invokeOnCancellation {
                runCatching { cancel() }
            }
            enqueue(object : Callback {
                override fun onFailure(call: Call, e: IOException) {
                    if (continuation.isActive) {
                        continuation.resumeWithException(e)
                    }
                }

                override fun onResponse(call: Call, response: Response) {
                    try {
                        val raw = response.use { res ->
                            RawHttpResponse(
                                code = res.code,
                                isSuccessful = res.isSuccessful,
                                body = res.body?.string().orEmpty()
                            )
                        }
                        if (continuation.isActive) {
                            continuation.resume(raw)
                        }
                    } catch (e: Exception) {
                        if (continuation.isActive) {
                            continuation.resumeWithException(e)
                        }
                    }
                }
            })
        }

    private data class RawHttpResponse(
        val code: Int,
        val isSuccessful: Boolean,
        val body: String
    )

    private fun logDebug(message: String) {
        logger(Log.DEBUG, sanitizeSensitiveText(message))
    }

    private fun logWarn(message: String) {
        logger(Log.WARN, sanitizeSensitiveText(message))
    }

    private fun logError(message: String) {
        logger(Log.ERROR, sanitizeSensitiveText(message))
    }

    companion object {
        private const val TAG = "ShareApiClient"
        private const val APPLICATION_JSON = "application/json"
        private const val USER_AGENT = "Dexcom Share/3.0.2.11 CFNetwork/711.2.23 Darwin/14.0.0"
        private const val NULL_UUID = "00000000-0000-0000-0000-000000000000"

        internal val DEFAULT_RETRY_BACKOFF_MILLIS: List<Long> = listOf(500L, 1_500L)

        private val JSON_MEDIA_TYPE = "application/json; charset=utf-8".toMediaType()
        private val DEXCOM_DATE_REGEX = Regex("""^/?Date\((-?\d+)(?:[+-]\d{4})?\)/?$""")
        private val SESSION_PARAM_REGEX = Regex("""(?i)(sessionId\s*=\s*)[^&\s"']+""")
        private val PASSWORD_FIELD_REGEX = Regex("""(?i)("?password"?\s*[:=]\s*"?)[^"&,\s}]+("?)""")
        private val ACCOUNT_NAME_FIELD_REGEX = Regex("""(?i)("?accountName"?\s*[:=]\s*"?)[^"&,\s}]+("?)""")
        private val GUID_REGEX = Regex("""(?i)\b[0-9a-f]{8}-[0-9a-f]{4}-[0-9a-f]{4}-[0-9a-f]{4}-[0-9a-f]{12}\b""")

        private val SESSION_ERROR_CODES = setOf(
            "sessionidnotfound",
            "sessionnotvalid",
            "sessionexpired"
        )

        private val AUTH_ERROR_CODES = setOf(
            "accountpasswordinvalid",
            "accountlocked",
            "accountidnotfound",
            "invalidargument"
        )

        private val defaultLogger: (Int, String) -> Unit = { level, message ->
            runCatching {
                when (level) {
                    Log.DEBUG -> Log.d(TAG, message)
                    Log.WARN -> Log.w(TAG, message)
                    Log.ERROR -> Log.e(TAG, message)
                    else -> Log.i(TAG, message)
                }
            }
        }

        internal val defaultJson: Json = Json {
            ignoreUnknownKeys = true
            isLenient = true
            encodeDefaults = true
        }

        private fun defaultHttpClient(): OkHttpClient =
            OkHttpClient.Builder()
                .connectTimeout(15, TimeUnit.SECONDS)
                .readTimeout(15, TimeUnit.SECONDS)
                .writeTimeout(15, TimeUnit.SECONDS)
                .callTimeout(30, TimeUnit.SECONDS)
                .retryOnConnectionFailure(true)
                .build()

        private fun isValidGuid(value: String?): Boolean {
            val trimmed = value?.trim() ?: return false
            return trimmed.isNotEmpty() && trimmed != NULL_UUID
        }

        /**
         * Strips session IDs, account GUIDs, and credential fields from text before logging or
         * surfacing server fault messages.
         */
        internal fun sanitizeSensitiveText(text: String): String {
            if (text.isEmpty()) return text
            return text
                .replace(SESSION_PARAM_REGEX, "$1***")
                .replace(PASSWORD_FIELD_REGEX, "$1***$2")
                .replace(ACCOUNT_NAME_FIELD_REGEX, "$1***$2")
                .replace(GUID_REGEX, "[REDACTED_ID]")
        }

        /**
         * Parses Dexcom Share's WCF/ASP.NET JSON date format into UTC epoch milliseconds.
         *
         * Supported formats include:
         * - `"/Date(1700000000000-0500)/"`
         * - `"/Date(1700000000000+0200)/"`
         * - `"Date(1700000000000-0500)"`
         * - `"Date(1700000000000)"`
         *
         * The numeric portion in WCF date strings is already UTC epoch milliseconds;
         * any trailing `±HHMM` suffix is only a display timezone offset.
         */
        internal fun parseDexcomDate(raw: String?): Long? {
            val trimmed = raw?.trim() ?: return null
            if (trimmed.isEmpty()) return null
            val match = DEXCOM_DATE_REGEX.matchEntire(trimmed) ?: return null
            return match.groupValues[1].toLongOrNull()
        }
    }
}
