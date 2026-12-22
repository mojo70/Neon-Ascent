package com.neon.ascent.core.data.glucose

import kotlinx.serialization.SerialName
import kotlinx.serialization.Serializable
import kotlinx.serialization.json.JsonPrimitive

/**
 * How [NightscoutSource] attaches credentials to `/api/v1/entries.json` requests.
 */
enum class NightscoutAuthMode {
    /**
     * Automatically chooses between `?token=` (for Nightscout access tokens like `reader-0123456789abcdef`
     * or values prefixed with `token=`) and the `api-secret` HTTP header (SHA-1 hex hash of `API_SECRET`,
     * or a pre-hashed 40-char hex string).
     */
    AUTO,

    /** Always send the `api-secret` HTTP header (SHA-1 hashed unless already a 40-char hex string). */
    API_SECRET_HEADER,

    /** Always send the `token` query parameter. */
    QUERY_TOKEN
}

/**
 * Configuration for fetching glucose entries from a Nightscout site.
 *
 * [toString] redacts credentials and URL query/userinfo components so secrets cannot leak to logs.
 */
data class NightscoutConfig(
    val baseUrl: String,
    val apiSecret: String? = null,
    val authMode: NightscoutAuthMode = NightscoutAuthMode.AUTO,
    val count: Int = DEFAULT_COUNT
) {
    override fun toString(): String =
        "NightscoutConfig(baseUrl=${NightscoutSource.redactUrl(baseUrl)}, " +
            "apiSecret=${if (apiSecret.isNullOrBlank()) "null" else "***"}, " +
            "authMode=$authMode, count=$count)"

    companion object {
        const val DEFAULT_COUNT = 12
    }
}

/**
 * Typed failures emitted by [NightscoutSource] so callers can surface clear error states
 * for invalid URLs, auth rejections, timeouts, network errors, and malformed responses.
 */
sealed class NightscoutApiException(
    message: String,
    cause: Throwable? = null
) : Exception(message, cause) {

    /** Configured Nightscout URL is blank, malformed, or uses an unsupported scheme. */
    class InvalidUrlException(
        message: String
    ) : NightscoutApiException(message)

    /** Nightscout rejected the API secret or access token (HTTP 401/403). */
    class AuthenticationException(
        val httpCode: Int,
        message: String
    ) : NightscoutApiException(message)

    /** Unexpected non-2xx HTTP response from Nightscout. */
    class HttpErrorException(
        val httpCode: Int,
        message: String
    ) : NightscoutApiException(message)

    /** Network/transport I/O or timeout error contacting Nightscout. */
    class NetworkException(
        message: String,
        cause: Throwable? = null,
        val isTimeout: Boolean = false
    ) : NightscoutApiException(message, cause)

    /** Response body could not be parsed as Nightscout JSON entries. */
    class ParseException(
        message: String,
        cause: Throwable? = null
    ) : NightscoutApiException(message, cause)
}

/**
 * Minimal Nightscout `/api/v1/entries.json` SGV entry payload.
 */
@Serializable
data class NightscoutEntryResponse(
    @SerialName("sgv") val sgv: Double? = null,
    @SerialName("date") val date: Double? = null,
    @SerialName("dateString") val dateString: String? = null,
    @SerialName("sysTime") val sysTime: String? = null,
    @SerialName("direction") val direction: String? = null,
    @SerialName("trend") val trend: JsonPrimitive? = null,
    @SerialName("type") val type: String? = null,
    @SerialName("units") val units: String? = null
)
