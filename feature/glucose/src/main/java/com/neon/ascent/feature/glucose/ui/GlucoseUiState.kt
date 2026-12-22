package com.neon.ascent.feature.glucose.ui

import com.neon.ascent.core.domain.alarm.AlarmDecision
import com.neon.ascent.core.domain.alarm.AlarmRule
import com.neon.ascent.core.domain.glucose.GlucoseReading

/**
 * Typed, user-facing error states for the Glucose monitoring surface.
 */
sealed interface GlucoseError {
    /** Dexcom Share publisher credentials have not been configured yet. */
    data object CredentialsMissing : GlucoseError

    /** Dexcom Share servers could not be reached or returned an error. */
    data class ShareUnreachable(val detail: String? = null) : GlucoseError

    /** Dexcom Share rejected the stored publisher credentials. */
    data class AuthenticationFailed(val detail: String? = null) : GlucoseError
}

/**
 * High-level reliability state so the UI can cleanly distinguish missing credentials,
 * Share connectivity failures ("Cannot reach Share"), and sensor dropouts ("No data from sensor").
 */
enum class GlucoseReliabilityStatus {
    /** Credentials are set, Share is reachable, and a fresh sensor reading is available. */
    HEALTHY,

    /** Share is reachable, but no recent reading has arrived from the sensor/transmitter. */
    NO_SENSOR_DATA,

    /** Cannot reach Dexcom Share servers or authentication with Share failed. */
    SHARE_UNREACHABLE,

    /** Dexcom Share credentials have not been configured yet. */
    CREDENTIALS_REQUIRED,
}

/**
 * Immutable UI state for the Glucose monitoring feature.
 */
data class GlucoseUiState(
    val latest: GlucoseReading? = null,
    val history: List<GlucoseReading> = emptyList(),
    val alarmDecision: AlarmDecision? = null,
    val isFollowing: Boolean = false,
    val rule: AlarmRule = AlarmRule(),
    val isLoading: Boolean = true,
    val isRefreshing: Boolean = false,
    val error: GlucoseError? = null,
    val lastUpdatedMillis: Long? = null,
    val lastSuccessfulPollMillis: Long? = null,
    val hasCredentials: Boolean = true,
    val configuredUsername: String? = null,
    val reliabilityStatus: GlucoseReliabilityStatus = GlucoseReliabilityStatus.HEALTHY,
)
