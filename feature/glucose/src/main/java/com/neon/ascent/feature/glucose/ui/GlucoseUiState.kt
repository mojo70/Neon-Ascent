package com.neon.ascent.feature.glucose.ui

import com.neon.ascent.core.domain.alarm.AlarmDecision
import com.neon.ascent.core.domain.alarm.AlarmRule
import com.neon.ascent.core.domain.glucose.GlucoseAccount
import com.neon.ascent.core.domain.glucose.GlucoseAlarmPreferences
import com.neon.ascent.core.domain.glucose.GlucoseAlarmSounds
import com.neon.ascent.core.domain.glucose.GlucoseDataSource
import com.neon.ascent.core.domain.glucose.GlucoseReading
import com.neon.ascent.core.domain.glucose.GlucoseSubject
import com.neon.ascent.core.domain.glucose.GlucoseSystemHealth
import com.neon.ascent.core.domain.glucose.NightscoutFallbackSettings
import com.neon.ascent.core.domain.glucose.NightscoutFallbackStatus

/**
 * Presentation model for a configured [GlucoseAccount] in Glucose Settings.
 *
 * Sensitive secrets (Share password, Nightscout token) are never placed on this model,
 * and [toString] redacts [shareUsername] so credentials cannot leak into logs.
 */
data class GlucoseAccountItemUi(
    val account: GlucoseAccount,
    val hasShareCredentials: Boolean = false,
    val shareUsername: String? = null,
    val hasNightscoutSecret: Boolean = false,
    val lastSuccessfulPollMillis: Long? = null,
    val activeSource: GlucoseDataSource? = null,
    val nightscoutFallbackStatus: NightscoutFallbackStatus = NightscoutFallbackStatus.Idle,
) {
    override fun toString(): String =
        "GlucoseAccountItemUi(id=${account.id}, subject=${account.subject}, " +
            "displayName=${account.resolvedDisplayName}, enabled=${account.enabled}, " +
            "hasShareCredentials=$hasShareCredentials, hasNightscoutSecret=$hasNightscoutSecret)"
}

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
 * Connection verification status for the Nightscout fallback settings UI.
 */
sealed interface NightscoutConnectionState {
    /** No connection check run yet (or cleared). */
    data object Idle : NightscoutConnectionState

    /** Connection check against `/api/v1/entries.json` is currently in progress. */
    data object Testing : NightscoutConnectionState

    /** Nightscout site responded cleanly. */
    data class Reachable(val readingCount: Int) : NightscoutConnectionState

    /** Nightscout rejected the API secret or access token (HTTP 401/403). */
    data class Unauthorized(val detail: String) : NightscoutConnectionState

    /** Configured URL is malformed or missing `http://` / `https://`. */
    data class InvalidUrl(val detail: String) : NightscoutConnectionState

    /** Nightscout site could not be reached (timeout, offline, DNS, HTTP 5xx, or bad response). */
    data class Unreachable(val detail: String) : NightscoutConnectionState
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
    val snoozeMinutes: Int = GlucoseAlarmPreferences.DEFAULT_SNOOZE_MINUTES,
    val alarmSounds: GlucoseAlarmSounds = GlucoseAlarmSounds(),
    val pollingIntervalSeconds: Int = GlucoseAlarmPreferences.DEFAULT_POLLING_INTERVAL_SECONDS,
    val systemHealth: GlucoseSystemHealth = GlucoseSystemHealth(),
    val isLoading: Boolean = true,
    val isRefreshing: Boolean = false,
    val error: GlucoseError? = null,
    val lastUpdatedMillis: Long? = null,
    val lastSuccessfulPollMillis: Long? = null,
    val hasCredentials: Boolean = true,
    val configuredUsername: String? = null,
    val reliabilityStatus: GlucoseReliabilityStatus = GlucoseReliabilityStatus.HEALTHY,
    val nightscoutSettings: NightscoutFallbackSettings = NightscoutFallbackSettings(),
    val hasNightscoutSecret: Boolean = false,
    val nightscoutConnectionState: NightscoutConnectionState = NightscoutConnectionState.Idle,
    val nightscoutTokenReentryNeeded: Boolean = false,
    val activeSource: GlucoseDataSource? = null,
    val activeSubject: GlucoseSubject = GlucoseSubject.self(),
    val knownSubjects: List<GlucoseSubject> = listOf(GlucoseSubject.self()),
    val accounts: List<GlucoseAccountItemUi> = emptyList(),
    val accountMutationError: String? = null,
    val accountNightscoutTestState: NightscoutConnectionState = NightscoutConnectionState.Idle,
)
