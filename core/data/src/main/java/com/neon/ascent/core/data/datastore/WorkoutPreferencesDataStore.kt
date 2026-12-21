package com.neon.ascent.core.data.datastore

import android.content.Context
import androidx.datastore.core.DataStore
import androidx.datastore.preferences.core.Preferences
import androidx.datastore.preferences.core.edit
import androidx.datastore.preferences.core.stringPreferencesKey
import androidx.datastore.preferences.preferencesDataStore
import com.neon.ascent.core.domain.workout.models.CyberCrappRotationMode
import com.neon.ascent.core.domain.workout.models.WorkoutLayoutMode
import dagger.hilt.android.qualifiers.ApplicationContext
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.map
import javax.inject.Inject
import javax.inject.Singleton

import androidx.datastore.preferences.core.booleanPreferencesKey
import androidx.datastore.preferences.core.intPreferencesKey

private val Context.workoutDataStore: DataStore<Preferences> by preferencesDataStore(name = "workout_preferences")

@Singleton
class WorkoutPreferencesDataStore @Inject constructor(
    @ApplicationContext private val context: Context
) {
    companion object {
        /**
         * Bump whenever AccomplishmentEngine rules change and persisted
         * exercise_accomplishments rows need a one-time lossless rebuild from set_logs.
         */
        const val CURRENT_ACCOMPLISHMENTS_RECOMPUTE_VERSION = 1
    }

    private object Keys {
        val WORKOUT_LAYOUT_MODE = stringPreferencesKey("workoutLayoutMode")
        val USE_CUSTOM_NUMPAD_FOCUS_MODE = booleanPreferencesKey("useCustomNumpadFocusMode")
        val CYBER_CRAPP_ROTATION_MODE = stringPreferencesKey("cyberCrappRotationMode")
        val PREFER_NATIVE_OVER_HEAVY = booleanPreferencesKey("preferNativeOverHeavy")
        val ACCOMPLISHMENTS_RECOMPUTE_VERSION = intPreferencesKey("accomplishmentsRecomputeVersion")
        val ACTIVE_WORKOUT_SESSION_ID = stringPreferencesKey("activeWorkoutSessionId")
        val ACTIVE_WORKOUT_LOG_ID = stringPreferencesKey("activeWorkoutLogId")
        val ACTIVE_ROUTINE_SESSION_ID = stringPreferencesKey("activeRoutineSessionId")
        val ACTIVE_ROUTINE_ID = stringPreferencesKey("activeRoutineId")
    }

    private val dataStore = context.workoutDataStore

    val cyberCrappRotationMode: Flow<CyberCrappRotationMode> = dataStore.data.map { prefs ->
        val modeStr = prefs[Keys.CYBER_CRAPP_ROTATION_MODE]
        if (modeStr != null) {
            try {
                CyberCrappRotationMode.valueOf(modeStr)
            } catch (e: Exception) {
                CyberCrappRotationMode.STRAIGHT
            }
        } else {
            CyberCrappRotationMode.STRAIGHT
        }
    }

    val workoutLayoutMode: Flow<WorkoutLayoutMode> = dataStore.data.map { prefs ->
        val modeStr = prefs[Keys.WORKOUT_LAYOUT_MODE]
        if (modeStr != null) {
            try {
                WorkoutLayoutMode.valueOf(modeStr)
            } catch (e: Exception) {
                WorkoutLayoutMode.CLASSIC
            }
        } else {
            WorkoutLayoutMode.CLASSIC
        }
    }

    val useCustomNumpadInFocusMode: Flow<Boolean> = dataStore.data.map { prefs ->
        prefs[Keys.USE_CUSTOM_NUMPAD_FOCUS_MODE] ?: false
    }

    val preferNativeOverHeavy: Flow<Boolean> = dataStore.data.map { prefs ->
        prefs[Keys.PREFER_NATIVE_OVER_HEAVY] ?: true
    }

    val accomplishmentsRecomputeVersion: Flow<Int> = dataStore.data.map { prefs ->
        prefs[Keys.ACCOMPLISHMENTS_RECOMPUTE_VERSION] ?: 0
    }

    suspend fun setWorkoutLayoutMode(mode: WorkoutLayoutMode) {
        dataStore.edit { prefs ->
            prefs[Keys.WORKOUT_LAYOUT_MODE] = mode.name
        }
    }

    suspend fun setUseCustomNumpadInFocusMode(enabled: Boolean) {
        dataStore.edit { prefs ->
            prefs[Keys.USE_CUSTOM_NUMPAD_FOCUS_MODE] = enabled
        }
    }

    suspend fun setCyberCrappRotationMode(mode: CyberCrappRotationMode) {
        dataStore.edit { prefs ->
            prefs[Keys.CYBER_CRAPP_ROTATION_MODE] = mode.name
        }
    }

    suspend fun setPreferNativeOverHeavy(enabled: Boolean) {
        dataStore.edit { prefs ->
            prefs[Keys.PREFER_NATIVE_OVER_HEAVY] = enabled
        }
    }

    suspend fun setAccomplishmentsRecomputeVersion(version: Int) {
        dataStore.edit { prefs ->
            prefs[Keys.ACCOMPLISHMENTS_RECOMPUTE_VERSION] = version
        }
    }

    suspend fun getActiveWorkoutLogId(sessionId: String): String? {
        val prefs = dataStore.data.first()
        return if (prefs[Keys.ACTIVE_WORKOUT_SESSION_ID] == sessionId) {
            prefs[Keys.ACTIVE_WORKOUT_LOG_ID]
        } else {
            null
        }
    }

    suspend fun setActiveWorkoutLogId(sessionId: String, logId: String?) {
        dataStore.edit { prefs ->
            if (logId == null) {
                prefs.remove(Keys.ACTIVE_WORKOUT_SESSION_ID)
                prefs.remove(Keys.ACTIVE_WORKOUT_LOG_ID)
            } else {
                prefs[Keys.ACTIVE_WORKOUT_SESSION_ID] = sessionId
                prefs[Keys.ACTIVE_WORKOUT_LOG_ID] = logId
            }
        }
    }

    suspend fun clearActiveWorkoutLogId() {
        dataStore.edit { prefs ->
            prefs.remove(Keys.ACTIVE_WORKOUT_SESSION_ID)
            prefs.remove(Keys.ACTIVE_WORKOUT_LOG_ID)
        }
    }

    suspend fun getActiveWorkoutRoutineId(sessionId: String): String? {
        val prefs = dataStore.data.first()
        return if (prefs[Keys.ACTIVE_ROUTINE_SESSION_ID] == sessionId) {
            prefs[Keys.ACTIVE_ROUTINE_ID]
        } else {
            null
        }
    }

    suspend fun setActiveWorkoutRoutineId(sessionId: String, routineId: String?) {
        dataStore.edit { prefs ->
            if (routineId == null) {
                prefs.remove(Keys.ACTIVE_ROUTINE_SESSION_ID)
                prefs.remove(Keys.ACTIVE_ROUTINE_ID)
            } else {
                prefs[Keys.ACTIVE_ROUTINE_SESSION_ID] = sessionId
                prefs[Keys.ACTIVE_ROUTINE_ID] = routineId
            }
        }
    }

    suspend fun clearActiveWorkoutRoutineId() {
        dataStore.edit { prefs ->
            prefs.remove(Keys.ACTIVE_ROUTINE_SESSION_ID)
            prefs.remove(Keys.ACTIVE_ROUTINE_ID)
        }
    }
}
