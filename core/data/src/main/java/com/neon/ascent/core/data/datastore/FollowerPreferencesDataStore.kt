package com.neon.ascent.core.data.datastore

import android.content.Context
import androidx.datastore.core.DataStore
import androidx.datastore.preferences.core.Preferences
import androidx.datastore.preferences.core.booleanPreferencesKey
import androidx.datastore.preferences.core.edit
import androidx.datastore.preferences.core.intPreferencesKey
import androidx.datastore.preferences.core.longPreferencesKey
import androidx.datastore.preferences.core.stringPreferencesKey
import androidx.datastore.preferences.preferencesDataStore
import com.neon.ascent.core.data.glucose.GlucoseAccountMigrationStateStore
import com.neon.ascent.core.data.glucose.GlucoseSourceProvenanceStore
import com.neon.ascent.core.data.glucose.GlucoseSubjectStore
import com.neon.ascent.core.data.glucose.PersistedGlucoseSourceProvenance
import com.neon.ascent.core.domain.alarm.AlarmRule
import com.neon.ascent.core.domain.alarm.AlarmState
import com.neon.ascent.core.domain.glucose.GlucoseAlarmPreferences
import com.neon.ascent.core.domain.glucose.GlucoseAlarmSnoozeCodec
import com.neon.ascent.core.domain.glucose.GlucoseAlarmSnoozeStore
import com.neon.ascent.core.domain.glucose.GlucoseAlarmSounds
import com.neon.ascent.core.domain.glucose.GlucoseDataSource
import com.neon.ascent.core.domain.glucose.GlucoseSubject
import com.neon.ascent.core.domain.glucose.GlucoseSubjectType
import com.neon.ascent.core.domain.glucose.NightscoutFallbackPreferences
import com.neon.ascent.core.domain.glucose.NightscoutFallbackSettings
import dagger.hilt.android.qualifiers.ApplicationContext
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.map
import javax.inject.Inject
import javax.inject.Singleton

private val Context.followerDataStore: DataStore<Preferences> by preferencesDataStore(
    name = "follower_preferences",
)

/**
 * Persists Dexcom follower runtime state, alarm rule configuration, non-secret Nightscout
 * fallback preferences, active follower subject metadata, and lightweight reading source
 * provenance in Preferences DataStore.
 */
@Singleton
class FollowerPreferencesDataStore @Inject constructor(
    @param:ApplicationContext private val context: Context,
) : GlucoseAlarmPreferences,
    GlucoseAlarmSnoozeStore,
    NightscoutFallbackPreferences,
    GlucoseSourceProvenanceStore,
    GlucoseSubjectStore,
    GlucoseAccountMigrationStateStore {
    private object Keys {
        val GLUCOSE_FOLLOWER_ENABLED = booleanPreferencesKey("glucose_follower_enabled")
        val HIGH_THRESHOLD = intPreferencesKey("alarm_high_threshold")
        val LOW_THRESHOLD = intPreferencesKey("alarm_low_threshold")
        val URGENT_LOW_THRESHOLD = intPreferencesKey("alarm_urgent_low_threshold")
        val NO_DATA_TIMEOUT_MINUTES = intPreferencesKey("alarm_no_data_timeout_minutes")
        val ALARMS_ENABLED = booleanPreferencesKey("alarm_enabled")
        val SNOOZE_MINUTES = intPreferencesKey("alarm_snooze_minutes")
        val URGENT_LOW_ALARM_SOUND_URI = stringPreferencesKey("alarm_urgent_low_sound_uri")
        val STANDARD_ALARM_SOUND_URI = stringPreferencesKey("alarm_standard_sound_uri")
        val POLLING_INTERVAL_SECONDS = intPreferencesKey("glucose_polling_interval_seconds")
        val NIGHTSCOUT_FALLBACK_ENABLED = booleanPreferencesKey("nightscout_fallback_enabled")
        val NIGHTSCOUT_BASE_URL = stringPreferencesKey("nightscout_base_url")
        val NIGHTSCOUT_STALE_THRESHOLD_MINUTES = intPreferencesKey("nightscout_stale_threshold_minutes")
        val NIGHTSCOUT_TOKEN_REENTRY_PENDING = booleanPreferencesKey("nightscout_token_reentry_pending")
        val LAST_ACTIVE_SOURCE = stringPreferencesKey("glucose_last_active_source")
        val LAST_NIGHTSCOUT_READING_TIMESTAMP =
            longPreferencesKey("glucose_last_nightscout_reading_timestamp")
        val ACTIVE_SUBJECT_ID = stringPreferencesKey("glucose_active_subject_id")
        val ACTIVE_SUBJECT_TYPE = stringPreferencesKey("glucose_active_subject_type")
        val ACTIVE_SUBJECT_DISPLAY_NAME = stringPreferencesKey("glucose_active_subject_display_name")
        val LEGACY_SINGLE_ACCOUNT_MIGRATED =
            booleanPreferencesKey("glucose_accounts_legacy_migrated")
        val SNOOZED_ALARMS = stringPreferencesKey("glucose_snoozed_alarms")
    }

    private val dataStore = context.followerDataStore

    /** Emits `true` when the user has enabled the glucose follower service (persisted across process death and reboot). */
    val glucoseFollowerEnabled: Flow<Boolean> = dataStore.data.map { prefs ->
        prefs[Keys.GLUCOSE_FOLLOWER_ENABLED] ?: false
    }

    /** Emits the persisted [AlarmRule], falling back to default clinical thresholds. */
    override val alarmRule: Flow<AlarmRule> = dataStore.data.map { prefs ->
        val defaults = AlarmRule()
        AlarmRule(
            highThreshold = prefs[Keys.HIGH_THRESHOLD] ?: defaults.highThreshold,
            lowThreshold = prefs[Keys.LOW_THRESHOLD] ?: defaults.lowThreshold,
            urgentLowThreshold = prefs[Keys.URGENT_LOW_THRESHOLD] ?: defaults.urgentLowThreshold,
            noDataTimeoutMinutes = prefs[Keys.NO_DATA_TIMEOUT_MINUTES] ?: defaults.noDataTimeoutMinutes,
            enabled = prefs[Keys.ALARMS_ENABLED] ?: defaults.enabled,
        )
    }

    /** Emits the snooze duration in minutes (default 15 minutes). */
    override val snoozeMinutes: Flow<Int> = dataStore.data.map { prefs ->
        (prefs[Keys.SNOOZE_MINUTES] ?: DEFAULT_SNOOZE_MINUTES).coerceAtLeast(1)
    }

    /** Emits configured Urgent Low and Standard alarm sound URIs (`null` = system default). */
    override val alarmSounds: Flow<GlucoseAlarmSounds> = dataStore.data.map { prefs ->
        GlucoseAlarmSounds(
            urgentLowSoundUri = prefs[Keys.URGENT_LOW_ALARM_SOUND_URI]?.trim()?.takeIf { it.isNotBlank() },
            standardAlarmSoundUri = prefs[Keys.STANDARD_ALARM_SOUND_URI]?.trim()?.takeIf { it.isNotBlank() },
        )
    }

    /** Emits the background polling cadence in seconds (default 90 seconds, min 60 seconds). */
    override val pollingIntervalSeconds: Flow<Int> = dataStore.data.map { prefs ->
        (prefs[Keys.POLLING_INTERVAL_SECONDS] ?: GlucoseAlarmPreferences.DEFAULT_POLLING_INTERVAL_SECONDS)
            .coerceAtLeast(GlucoseAlarmPreferences.MIN_POLLING_INTERVAL_SECONDS)
    }

    /** Emits the persisted non-secret [NightscoutFallbackSettings] (disabled by default). */
    override val nightscoutSettings: Flow<NightscoutFallbackSettings> = dataStore.data.map { prefs ->
        val defaults = NightscoutFallbackSettings()
        val storedUrl = prefs[Keys.NIGHTSCOUT_BASE_URL].orEmpty().trim()
        val storedThreshold = (
            prefs[Keys.NIGHTSCOUT_STALE_THRESHOLD_MINUTES]
                ?: defaults.staleThresholdMinutes
            ).coerceIn(
            NightscoutFallbackSettings.MIN_STALE_THRESHOLD_MINUTES,
            NightscoutFallbackSettings.MAX_STALE_THRESHOLD_MINUTES,
        )
        NightscoutFallbackSettings(
            enabled = prefs[Keys.NIGHTSCOUT_FALLBACK_ENABLED] ?: defaults.enabled,
            baseUrl = storedUrl,
            staleThresholdMinutes = storedThreshold,
        )
    }

    /** Emits `true` when a backup/P2P restore imported a Nightscout URL whose secret may need re-entry. */
    override val nightscoutTokenReentryPending: Flow<Boolean> = dataStore.data.map { prefs ->
        prefs[Keys.NIGHTSCOUT_TOKEN_REENTRY_PENDING] ?: false
    }

    /** Emits the persisted source provenance for the latest glucose reading across process restarts. */
    override val provenance: Flow<PersistedGlucoseSourceProvenance> = dataStore.data.map { prefs ->
        val source = prefs[Keys.LAST_ACTIVE_SOURCE]?.let { raw ->
            GlucoseDataSource.entries.firstOrNull { it.name == raw }
        }
        PersistedGlucoseSourceProvenance(
            activeSource = source,
            lastNightscoutReadingTimestamp = prefs[Keys.LAST_NIGHTSCOUT_READING_TIMESTAMP],
        )
    }

    suspend fun setGlucoseFollowerEnabled(enabled: Boolean) {
        dataStore.edit { prefs ->
            prefs[Keys.GLUCOSE_FOLLOWER_ENABLED] = enabled
        }
    }

    override suspend fun setAlarmRule(rule: AlarmRule) {
        dataStore.edit { prefs ->
            prefs[Keys.HIGH_THRESHOLD] = rule.highThreshold
            prefs[Keys.LOW_THRESHOLD] = rule.lowThreshold
            prefs[Keys.URGENT_LOW_THRESHOLD] = rule.urgentLowThreshold
            prefs[Keys.NO_DATA_TIMEOUT_MINUTES] = rule.noDataTimeoutMinutes
            prefs[Keys.ALARMS_ENABLED] = rule.enabled
        }
    }

    override suspend fun setSnoozeMinutes(minutes: Int) {
        dataStore.edit { prefs ->
            prefs[Keys.SNOOZE_MINUTES] = minutes.coerceAtLeast(1)
        }
    }

    override suspend fun setUrgentLowSoundUri(uri: String?) {
        val clean = uri?.trim()?.takeIf { it.isNotBlank() }
        dataStore.edit { prefs ->
            if (clean != null) {
                prefs[Keys.URGENT_LOW_ALARM_SOUND_URI] = clean
            } else {
                prefs.remove(Keys.URGENT_LOW_ALARM_SOUND_URI)
            }
        }
    }

    override suspend fun setStandardAlarmSoundUri(uri: String?) {
        val clean = uri?.trim()?.takeIf { it.isNotBlank() }
        dataStore.edit { prefs ->
            if (clean != null) {
                prefs[Keys.STANDARD_ALARM_SOUND_URI] = clean
            } else {
                prefs.remove(Keys.STANDARD_ALARM_SOUND_URI)
            }
        }
    }

    override suspend fun setPollingIntervalSeconds(seconds: Int) {
        dataStore.edit { prefs ->
            prefs[Keys.POLLING_INTERVAL_SECONDS] =
                seconds.coerceAtLeast(GlucoseAlarmPreferences.MIN_POLLING_INTERVAL_SECONDS)
        }
    }

    override suspend fun setNightscoutSettings(settings: NightscoutFallbackSettings) {
        val cleanUrl = settings.baseUrl.trim()
        val clampedThreshold = settings.clampedStaleThresholdMinutes
        dataStore.edit { prefs ->
            prefs[Keys.NIGHTSCOUT_FALLBACK_ENABLED] = settings.enabled && cleanUrl.isNotBlank()
            prefs[Keys.NIGHTSCOUT_BASE_URL] = cleanUrl
            prefs[Keys.NIGHTSCOUT_STALE_THRESHOLD_MINUTES] = clampedThreshold
            if (cleanUrl.isBlank()) {
                prefs[Keys.NIGHTSCOUT_TOKEN_REENTRY_PENDING] = false
            }
        }
    }

    override suspend fun setNightscoutTokenReentryPending(pending: Boolean) {
        dataStore.edit { prefs ->
            prefs[Keys.NIGHTSCOUT_TOKEN_REENTRY_PENDING] = pending
        }
    }

    /** Emits the persisted active follower [GlucoseSubject], defaulting to [GlucoseSubject.self]. */
    override val activeSubject: Flow<GlucoseSubject> = dataStore.data.map { prefs ->
        val rawType = prefs[Keys.ACTIVE_SUBJECT_TYPE]
        val type = GlucoseSubjectType.entries.firstOrNull { it.name == rawType }
            ?: GlucoseSubjectType.SELF
        if (type == GlucoseSubjectType.SELF) {
            GlucoseSubject.self()
        } else {
            val name = prefs[Keys.ACTIVE_SUBJECT_DISPLAY_NAME].orEmpty().trim()
            val id = prefs[Keys.ACTIVE_SUBJECT_ID].orEmpty().trim()
            if (name.isBlank()) {
                GlucoseSubject.self()
            } else {
                GlucoseSubject.other(displayName = name, id = id.ifBlank { null })
            }
        }
    }

    override suspend fun setActiveSubject(subject: GlucoseSubject) {
        dataStore.edit { prefs ->
            prefs[Keys.ACTIVE_SUBJECT_ID] = subject.id
            prefs[Keys.ACTIVE_SUBJECT_TYPE] = subject.type.name
            prefs[Keys.ACTIVE_SUBJECT_DISPLAY_NAME] = subject.resolvedDisplayName
        }
    }

    override suspend fun update(
        activeSource: GlucoseDataSource,
        lastNightscoutReadingTimestamp: Long?,
    ) {
        dataStore.edit { prefs ->
            prefs[Keys.LAST_ACTIVE_SOURCE] = activeSource.name
            if (lastNightscoutReadingTimestamp != null) {
                prefs[Keys.LAST_NIGHTSCOUT_READING_TIMESTAMP] = lastNightscoutReadingTimestamp
            } else {
                prefs.remove(Keys.LAST_NIGHTSCOUT_READING_TIMESTAMP)
            }
        }
    }

    override suspend fun isLegacySingleAccountMigrated(): Boolean =
        dataStore.data.map { prefs -> prefs[Keys.LEGACY_SINGLE_ACCOUNT_MIGRATED] ?: false }.first()

    override suspend fun markLegacySingleAccountMigrated() {
        dataStore.edit { prefs ->
            prefs[Keys.LEGACY_SINGLE_ACCOUNT_MIGRATED] = true
        }
    }

    override fun observeSnoozedAlarms(): Flow<Map<String, AlarmState.Snoozed>> =
        dataStore.data.map { prefs ->
            GlucoseAlarmSnoozeCodec.decode(prefs[Keys.SNOOZED_ALARMS])
        }

    override suspend fun recordSnooze(subjectId: String, snooze: AlarmState.Snoozed) {
        val cleanId = subjectId.trim()
        if (cleanId.isBlank()) return
        dataStore.edit { prefs ->
            val current = GlucoseAlarmSnoozeCodec.decode(prefs[Keys.SNOOZED_ALARMS]).toMutableMap()
            current[cleanId] = snooze
            val encoded = GlucoseAlarmSnoozeCodec.encode(current)
            if (encoded.isBlank()) {
                prefs.remove(Keys.SNOOZED_ALARMS)
            } else {
                prefs[Keys.SNOOZED_ALARMS] = encoded
            }
        }
    }

    override suspend fun clearSnooze(subjectId: String) {
        val cleanId = subjectId.trim()
        if (cleanId.isBlank()) return
        dataStore.edit { prefs ->
            val current = GlucoseAlarmSnoozeCodec.decode(prefs[Keys.SNOOZED_ALARMS]).toMutableMap()
            if (current.remove(cleanId) != null) {
                val encoded = GlucoseAlarmSnoozeCodec.encode(current)
                if (encoded.isBlank()) {
                    prefs.remove(Keys.SNOOZED_ALARMS)
                } else {
                    prefs[Keys.SNOOZED_ALARMS] = encoded
                }
            }
        }
    }

    override suspend fun clearExpired(nowMillis: Long) {
        dataStore.edit { prefs ->
            val current = GlucoseAlarmSnoozeCodec.decode(prefs[Keys.SNOOZED_ALARMS])
            val active = current.filterValues { it.until > nowMillis }
            if (active.size != current.size) {
                val encoded = GlucoseAlarmSnoozeCodec.encode(active)
                if (encoded.isBlank()) {
                    prefs.remove(Keys.SNOOZED_ALARMS)
                } else {
                    prefs[Keys.SNOOZED_ALARMS] = encoded
                }
            }
        }
    }

    companion object {
        const val DEFAULT_SNOOZE_MINUTES = 15
    }
}
