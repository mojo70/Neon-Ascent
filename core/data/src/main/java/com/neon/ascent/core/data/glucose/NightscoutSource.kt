package com.neon.ascent.core.data.glucose

import android.util.Log
import com.neon.ascent.core.domain.glucose.GlucoseDataSource
import com.neon.ascent.core.domain.glucose.GlucoseReading
import com.neon.ascent.core.domain.glucose.GlucoseSource
import com.neon.ascent.core.domain.glucose.Trend
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.suspendCancellableCoroutine
import kotlinx.serialization.SerializationException
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.contentOrNull
import okhttp3.Call
import okhttp3.Callback
import okhttp3.HttpUrl
import okhttp3.HttpUrl.Companion.toHttpUrlOrNull
import okhttp3.OkHttpClient
import okhttp3.Request
import okhttp3.Response
import java.io.IOException
import java.io.InterruptedIOException
import java.net.SocketTimeoutException
import java.security.MessageDigest
import java.time.Instant
import java.time.OffsetDateTime
import java.util.concurrent.TimeUnit
import javax.inject.Inject
import javax.inject.Singleton
import kotlin.coroutines.resume
import kotlin.coroutines.resumeWithException
import kotlin.math.roundToInt

/**
 * Minimal Nightscout `/api/v1/entries.json` fallback [GlucoseSource].
 *
 * - Supports `api-secret` header (SHA-1 hashed or pre-hashed 40-char hex) and `?token=` query auth.
 * - Maps Nightscout SGV entries directly into [GlucoseReading] + [Trend].
 * - Assumes mg/dL unless an entry specifies mmol units, in which case it converts to mg/dL.
 * - Never logs API secrets, access tokens, or raw URLs containing credentials.
 */
@Singleton
class NightscoutSource internal constructor(
    private val configProvider: suspend () -> NightscoutConfig?,
    private val httpClient: OkHttpClient = defaultHttpClient(),
    private val json: Json = defaultJson,
    private val logger: (level: Int, message: String) -> Unit = defaultLogger
) : GlucoseSource {

    @Inject
    constructor(
        fallbackConfigProvider: NightscoutFallbackConfigProvider
    ) : this(
        configProvider = { fallbackConfigProvider.getNightscoutConfigOrNull() },
        httpClient = defaultHttpClient()
    )

    constructor(
        config: NightscoutConfig,
        httpClient: OkHttpClient = defaultHttpClient()
    ) : this(
        configProvider = { config },
        httpClient = httpClient
    )

    override suspend fun fetchLatest(): Result<List<GlucoseReading>> {
        val config = configProvider()
            ?: return Result.failure(
                NightscoutApiException.InvalidUrlException("Nightscout is not configured")
            )
        return fetchLatest(config)
    }

    /**
     * Fetches recent SGV readings from the Nightscout site described by [config].
     */
    suspend fun fetchLatest(config: NightscoutConfig): Result<List<GlucoseReading>> {
        val resolvedAuth = resolveAuth(config.apiSecret, config.authMode)
        val secretsToRedact = listOfNotNull(
            config.apiSecret?.trim()?.takeIf { it.isNotEmpty() },
            resolvedAuth.apiSecretHeader,
            resolvedAuth.queryToken
        )

        val entriesUrl = try {
            buildEntriesUrl(
                rawBaseUrl = config.baseUrl,
                count = config.count,
                queryToken = resolvedAuth.queryToken
            )
        } catch (e: NightscoutApiException.InvalidUrlException) {
            logWarn("Nightscout request aborted: invalid URL", secretsToRedact)
            return Result.failure(e)
        }

        val requestBuilder = Request.Builder()
            .url(entriesUrl)
            .header("Accept", APPLICATION_JSON)
            .get()

        if (resolvedAuth.apiSecretHeader != null) {
            requestBuilder.header(HEADER_API_SECRET, resolvedAuth.apiSecretHeader)
        }

        val request = requestBuilder.build()

        return try {
            val httpResult = httpClient.newCall(request).awaitResponse()
            when {
                httpResult.code == 401 || httpResult.code == 403 -> {
                    logWarn("Nightscout authentication failed (http=${httpResult.code})", secretsToRedact)
                    Result.failure(
                        NightscoutApiException.AuthenticationException(
                            httpCode = httpResult.code,
                            message = "Nightscout authentication failed (HTTP ${httpResult.code})"
                        )
                    )
                }

                !httpResult.isSuccessful -> {
                    logWarn("Nightscout request failed (http=${httpResult.code})", secretsToRedact)
                    Result.failure(
                        NightscoutApiException.HttpErrorException(
                            httpCode = httpResult.code,
                            message = "Nightscout request failed (HTTP ${httpResult.code})"
                        )
                    )
                }

                else -> {
                    val readings = parseEntriesResponse(httpResult.body)
                    logDebug("Fetched ${readings.size} Nightscout glucose readings", secretsToRedact)
                    Result.success(readings)
                }
            }
        } catch (e: CancellationException) {
            throw e
        } catch (e: NightscoutApiException) {
            logWarn("Nightscout failure (${e::class.simpleName})", secretsToRedact)
            Result.failure(e)
        } catch (e: IOException) {
            val isTimeout = isTimeoutException(e)
            logWarn(
                "Nightscout network error (${e.javaClass.simpleName}, timeout=$isTimeout)",
                secretsToRedact
            )
            val message = if (isTimeout) {
                "Nightscout request timed out"
            } else {
                "Network error contacting Nightscout (${e.javaClass.simpleName})"
            }
            Result.failure(
                NightscoutApiException.NetworkException(
                    message = message,
                    cause = e,
                    isTimeout = isTimeout
                )
            )
        } catch (e: Exception) {
            // Never log raw exception message or stack trace in case URL/token params are embedded.
            logError("Unexpected Nightscout error (${e.javaClass.simpleName})", secretsToRedact)
            Result.failure(
                NightscoutApiException.NetworkException(
                    message = "Unexpected Nightscout error (${e.javaClass.simpleName})",
                    cause = null,
                    isTimeout = false
                )
            )
        }
    }

    private fun parseEntriesResponse(body: String): List<GlucoseReading> {
        val trimmed = body.trim()
        if (trimmed.isEmpty()) return emptyList()

        val entries = try {
            json.decodeFromString<List<NightscoutEntryResponse>>(trimmed)
        } catch (e: SerializationException) {
            throw NightscoutApiException.ParseException(
                message = "Failed to decode Nightscout entries response",
                cause = e
            )
        } catch (e: IllegalArgumentException) {
            throw NightscoutApiException.ParseException(
                message = "Failed to decode Nightscout entries response",
                cause = e
            )
        }

        return entries
            .mapNotNull { entry -> entry.toDomainOrNull() }
            .sortedByDescending { it.timestamp }
    }

    private fun NightscoutEntryResponse.toDomainOrNull(): GlucoseReading? {
        if (type != null && !type.equals(ENTRY_TYPE_SGV, ignoreCase = true)) {
            return null
        }

        val rawSgv = sgv ?: return null
        if (!rawSgv.isFinite() || rawSgv <= 0.0) return null

        val valueMgDl = convertToMgDl(rawSgv, units)
        if (valueMgDl <= 0) return null

        val timestamp = parseTimestamp(date, dateString, sysTime) ?: return null
        val mappedTrend = Trend.fromNightscoutValue(
            direction = direction,
            trend = trend?.contentOrNull
        )

        return GlucoseReading(
            value = valueMgDl,
            timestamp = timestamp,
            trend = mappedTrend,
            rawDt = dateString?.takeIf { it.isNotBlank() },
            source = GlucoseDataSource.NIGHTSCOUT
        )
    }

    private fun isTimeoutException(e: IOException): Boolean {
        if (e is SocketTimeoutException) return true
        if (e is InterruptedIOException) {
            val msg = e.message
            return msg == null || msg.contains("timeout", ignoreCase = true)
        }
        return false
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

    internal data class ResolvedAuth(
        val apiSecretHeader: String? = null,
        val queryToken: String? = null
    )

    private fun logDebug(message: String, secrets: List<String>) {
        logger(Log.DEBUG, sanitizeSensitiveText(message, secrets))
    }

    private fun logWarn(message: String, secrets: List<String>) {
        logger(Log.WARN, sanitizeSensitiveText(message, secrets))
    }

    private fun logError(message: String, secrets: List<String>) {
        logger(Log.ERROR, sanitizeSensitiveText(message, secrets))
    }

    companion object {
        private const val TAG = "NightscoutSource"
        private const val APPLICATION_JSON = "application/json"
        private const val HEADER_API_SECRET = "api-secret"
        private const val ENTRY_TYPE_SGV = "sgv"
        private const val MAX_COUNT = 288
        private const val EPOCH_SECONDS_UPPER_BOUND = 10_000_000_000L
        internal const val MMOL_TO_MGDL_FACTOR = 18.0182

        private val SHA1_HEX_REGEX = Regex("^[0-9a-fA-F]{40}$")
        private val NIGHTSCOUT_ACCESS_TOKEN_REGEX = Regex("^[A-Za-z0-9._-]+-[0-9a-fA-F]{16}$")
        private val TOKEN_PARAM_REGEX = Regex("""(?i)(token\s*=\s*)[^&\s"']+""")
        private val API_SECRET_REGEX = Regex("""(?i)(api-secret\s*[:=]\s*"?)[^"&,\s}]+("?)""")
        private val URL_USERINFO_REGEX = Regex("""(https?://)[^/@\s]+@""")
        private val INLINE_SHA1_REGEX = Regex("""(?i)\b[0-9a-f]{40}\b""")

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
        }

        internal fun defaultHttpClient(): OkHttpClient =
            OkHttpClient.Builder()
                .connectTimeout(15, TimeUnit.SECONDS)
                .readTimeout(15, TimeUnit.SECONDS)
                .writeTimeout(15, TimeUnit.SECONDS)
                .callTimeout(30, TimeUnit.SECONDS)
                .retryOnConnectionFailure(true)
                .build()

        internal fun convertToMgDl(rawSgv: Double, units: String?): Int {
            val isMmol = units?.trim()?.contains("mmol", ignoreCase = true) == true
            return if (isMmol) {
                (rawSgv * MMOL_TO_MGDL_FACTOR).roundToInt()
            } else {
                rawSgv.roundToInt()
            }
        }

        internal fun parseTimestamp(
            date: Double?,
            dateString: String?,
            sysTime: String?
        ): Long? {
            if (date != null && date.isFinite()) {
                val raw = date.toLong()
                if (raw > 0L) {
                    return if (raw < EPOCH_SECONDS_UPPER_BOUND) raw * 1_000L else raw
                }
            }
            return parseIsoTimestamp(dateString) ?: parseIsoTimestamp(sysTime)
        }

        private fun parseIsoTimestamp(raw: String?): Long? {
            val trimmed = raw?.trim() ?: return null
            if (trimmed.isEmpty()) return null
            return runCatching { Instant.parse(trimmed).toEpochMilli() }.getOrNull()
                ?: runCatching { OffsetDateTime.parse(trimmed).toInstant().toEpochMilli() }.getOrNull()
        }

        internal fun resolveAuth(
            rawSecret: String?,
            mode: NightscoutAuthMode = NightscoutAuthMode.AUTO
        ): ResolvedAuth {
            val trimmed = rawSecret?.trim().orEmpty()
            if (trimmed.isEmpty()) return ResolvedAuth()

            return when (mode) {
                NightscoutAuthMode.QUERY_TOKEN -> {
                    val token = stripTokenPrefix(trimmed)
                    ResolvedAuth(queryToken = token.takeIf { it.isNotEmpty() })
                }

                NightscoutAuthMode.API_SECRET_HEADER -> {
                    ResolvedAuth(apiSecretHeader = toApiSecretHeader(trimmed))
                }

                NightscoutAuthMode.AUTO -> {
                    when {
                        trimmed.startsWith("token=", ignoreCase = true) -> {
                            val token = stripTokenPrefix(trimmed)
                            ResolvedAuth(queryToken = token.takeIf { it.isNotEmpty() })
                        }

                        NIGHTSCOUT_ACCESS_TOKEN_REGEX.matches(trimmed) -> {
                            ResolvedAuth(queryToken = trimmed)
                        }

                        else -> {
                            ResolvedAuth(apiSecretHeader = toApiSecretHeader(trimmed))
                        }
                    }
                }
            }
        }

        private fun stripTokenPrefix(value: String): String =
            if (value.startsWith("token=", ignoreCase = true)) {
                value.substring(6).trim()
            } else {
                value
            }

        private fun toApiSecretHeader(secret: String): String =
            if (SHA1_HEX_REGEX.matches(secret)) {
                secret.lowercase()
            } else {
                sha1Hex(secret)
            }

        internal fun sha1Hex(input: String): String {
            val digest = MessageDigest.getInstance("SHA-1").digest(input.toByteArray(Charsets.UTF_8))
            return buildString(digest.size * 2) {
                for (byte in digest) {
                    val unsigned = byte.toInt() and 0xFF
                    if (unsigned < 16) append('0')
                    append(unsigned.toString(16))
                }
            }
        }

        /**
         * Validates and normalizes [rawBaseUrl] into a Nightscout `/api/v1/entries.json` [HttpUrl].
         *
         * Rejects blank, malformed, or non-HTTP(S) URLs with [NightscoutApiException.InvalidUrlException].
         */
        internal fun buildEntriesUrl(
            rawBaseUrl: String,
            count: Int = NightscoutConfig.DEFAULT_COUNT,
            queryToken: String? = null
        ): HttpUrl {
            val trimmed = rawBaseUrl.trim()
            if (trimmed.isEmpty()) {
                throw NightscoutApiException.InvalidUrlException("Nightscout URL is empty")
            }
            if (trimmed.any { it.isWhitespace() || it.isISOControl() }) {
                throw NightscoutApiException.InvalidUrlException("Nightscout URL contains invalid whitespace")
            }
            if (!trimmed.startsWith("https://", ignoreCase = true) &&
                !trimmed.startsWith("http://", ignoreCase = true)
            ) {
                throw NightscoutApiException.InvalidUrlException(
                    "Nightscout URL must start with https:// or http://"
                )
            }

            val parsed = trimmed.toHttpUrlOrNull()
                ?: throw NightscoutApiException.InvalidUrlException("Invalid Nightscout URL")
            if (parsed.host.isBlank()) {
                throw NightscoutApiException.InvalidUrlException("Nightscout URL is missing a host")
            }

            val baseSegments = stripTrailingApiSegments(
                parsed.pathSegments.filter { it.isNotEmpty() }
            )
            val existingToken = parsed.queryParameter("token")?.takeIf { it.isNotBlank() }
            val effectiveToken = queryToken?.takeIf { it.isNotBlank() } ?: existingToken
            val clampedCount = count.coerceIn(1, MAX_COUNT)

            val builder = HttpUrl.Builder()
                .scheme(parsed.scheme)
                .host(parsed.host)
                .port(parsed.port)

            baseSegments.forEach { segment -> builder.addPathSegment(segment) }
            builder
                .addPathSegment("api")
                .addPathSegment("v1")
                .addPathSegment("entries.json")
                .addQueryParameter("count", clampedCount.toString())

            if (effectiveToken != null) {
                builder.addQueryParameter("token", effectiveToken)
            }

            return builder.build()
        }

        private fun stripTrailingApiSegments(segments: List<String>): List<String> {
            val lower = segments.map { it.lowercase() }
            return when {
                lower.size >= 4 && lower.takeLast(4) == listOf("api", "v1", "entries", "sgv.json") ->
                    segments.dropLast(4)
                lower.size >= 3 && lower.takeLast(3) == listOf("api", "v1", "entries.json") ->
                    segments.dropLast(3)
                lower.size >= 3 && lower.takeLast(3) == listOf("api", "v1", "entries") ->
                    segments.dropLast(3)
                lower.size >= 2 && lower.takeLast(2) == listOf("api", "v1") ->
                    segments.dropLast(2)
                else -> segments
            }
        }

        /**
         * Validates [rawBaseUrl] using the same rules as [buildEntriesUrl].
         *
         * @return `null` if valid, or a user-facing validation error message if invalid.
         */
        fun validateBaseUrl(rawBaseUrl: String): String? =
            try {
                buildEntriesUrl(rawBaseUrl)
                null
            } catch (e: NightscoutApiException.InvalidUrlException) {
                e.message ?: "Invalid Nightscout URL"
            }

        fun redactUrl(rawUrl: String): String {
            val trimmed = rawUrl.trim()
            if (trimmed.isEmpty()) return ""
            val parsed = trimmed.toHttpUrlOrNull() ?: return "[REDACTED_URL]"
            return "${parsed.scheme}://${parsed.host}${if (parsed.port != HttpUrl.defaultPort(parsed.scheme)) ":${parsed.port}" else ""}"
        }

        /**
         * Strips embedded URL credentials (`user:pass@`) and query parameters (such as `?token=...`)
         * while preserving scheme, host, port, and normalized base subpath for safe backup/export.
         *
         * Returns `""` if [rawUrl] is blank or not a valid HTTP(S) URL.
         */
        fun stripUrlSecrets(rawUrl: String): String {
            val trimmed = rawUrl.trim()
            if (trimmed.isEmpty()) return ""
            val parsed = trimmed.toHttpUrlOrNull() ?: return ""
            if (parsed.scheme != "http" && parsed.scheme != "https") return ""
            if (parsed.host.isBlank()) return ""

            val baseSegments = stripTrailingApiSegments(
                parsed.pathSegments.filter { it.isNotEmpty() }
            )
            val builder = HttpUrl.Builder()
                .scheme(parsed.scheme)
                .host(parsed.host)
                .port(parsed.port)
            baseSegments.forEach { segment -> builder.addPathSegment(segment) }
            return builder.build().toString().trimEnd('/')
        }

        internal fun sanitizeSensitiveText(
            text: String,
            secrets: List<String> = emptyList()
        ): String {
            if (text.isEmpty()) return text
            var sanitized = text
            for (secret in secrets) {
                if (secret.isNotEmpty()) {
                    sanitized = sanitized.replace(secret, "***")
                }
            }
            return sanitized
                .replace(TOKEN_PARAM_REGEX, "$1***")
                .replace(API_SECRET_REGEX, "$1***$2")
                .replace(URL_USERINFO_REGEX, "$1***@")
                .replace(INLINE_SHA1_REGEX, "[REDACTED_SECRET]")
        }
    }
}
