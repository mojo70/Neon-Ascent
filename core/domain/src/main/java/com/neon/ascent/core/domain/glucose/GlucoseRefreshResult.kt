package com.neon.ascent.core.domain.glucose

/**
 * Outcome of a Dexcom Share polling attempt via [GlucoseRepository.refresh].
 *
 * Lets callers such as `FollowerService` and `GlucoseViewModel` cleanly distinguish
 * newly received readings, a healthy poll with no new data, and a failed request.
 */
sealed interface GlucoseRefreshResult {
    /** Poll succeeded and persisted one or more readings newer than previously stored data. */
    data class NewData(
        val latestReading: GlucoseReading,
        val newReadingCount: Int,
        val polledAtMillis: Long,
        val source: GlucoseDataSource = GlucoseDataSource.SHARE,
    ) : GlucoseRefreshResult

    /** Poll succeeded, but the source returned no readings newer than already stored data. */
    data class NoNewData(
        val polledAtMillis: Long,
        val source: GlucoseDataSource = GlucoseDataSource.SHARE,
    ) : GlucoseRefreshResult

    /** Poll failed due to network timeout/I/O error, authentication/session error, or server fault. */
    data class RequestFailed(
        val reason: GlucoseRefreshFailureReason,
        val message: String,
        val cause: Throwable? = null,
    ) : GlucoseRefreshResult
}

/** Categorized failure reason for [GlucoseRefreshResult.RequestFailed]. */
enum class GlucoseRefreshFailureReason {
    NETWORK_TIMEOUT,
    NETWORK_ERROR,
    AUTHENTICATION_FAILED,
    SESSION_EXPIRED,
    SERVER_ERROR,
    PARSE_ERROR,
    UNKNOWN,
}
