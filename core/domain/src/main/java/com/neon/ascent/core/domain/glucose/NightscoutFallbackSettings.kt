package com.neon.ascent.core.domain.glucose

/**
 * Non-secret Nightscout fallback configuration.
 *
 * Nightscout is strictly a fallback behind Dexcom Share and remains disabled until configured
 * and explicitly enabled by the user.
 *
 * @property enabled Whether Nightscout fallback is enabled.
 * @property baseUrl User-configured Nightscout site URL (e.g. `https://my-site.herokuapp.com`).
 * @property staleThresholdMinutes Maximum age (in minutes) of the latest Share reading before
 *   attempting Nightscout fallback (default 15 minutes).
 */
data class NightscoutFallbackSettings(
    val enabled: Boolean = false,
    val baseUrl: String = "",
    val staleThresholdMinutes: Int = DEFAULT_STALE_THRESHOLD_MINUTES,
) {
    /** True when a non-blank Nightscout URL has been configured. */
    val isConfigured: Boolean
        get() = baseUrl.isNotBlank()

    /** True when fallback is both enabled and has a configured URL. */
    val isActive: Boolean
        get() = enabled && isConfigured

    /** Threshold clamped to a safe operational range. */
    val clampedStaleThresholdMinutes: Int
        get() = staleThresholdMinutes.coerceIn(
            MIN_STALE_THRESHOLD_MINUTES,
            MAX_STALE_THRESHOLD_MINUTES,
        )

    companion object {
        const val DEFAULT_STALE_THRESHOLD_MINUTES = 15
        const val MIN_STALE_THRESHOLD_MINUTES = 5
        const val MAX_STALE_THRESHOLD_MINUTES = 60
    }
}

/**
 * Latest runtime outcome from an automatic Nightscout fallback poll attempt.
 */
sealed interface NightscoutFallbackStatus {
    /** No fallback attempt has been recorded since startup or last reset. */
    data object Idle : NightscoutFallbackStatus

    /** Fallback succeeded and returned [readingCount] entries at [atMillis]. */
    data class Succeeded(
        val readingCount: Int,
        val atMillis: Long,
    ) : NightscoutFallbackStatus

    /** Fallback was attempted at [atMillis] but failed with a categorized [reason]. */
    data class Failed(
        val reason: NightscoutFallbackFailureReason,
        val httpCode: Int? = null,
        val atMillis: Long,
    ) : NightscoutFallbackStatus
}

/** Categorized failure reason for [NightscoutFallbackStatus.Failed]. */
enum class NightscoutFallbackFailureReason {
    INVALID_URL,
    UNAUTHORIZED,
    TIMEOUT,
    UNREACHABLE,
    SERVER_ERROR,
    PARSE_ERROR,
}
