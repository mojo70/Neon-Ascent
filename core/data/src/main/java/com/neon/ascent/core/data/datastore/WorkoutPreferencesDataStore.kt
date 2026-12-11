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
import kotlinx.coroutines.flow.map
import javax.inject.Inject
import javax.inject.Singleton

import androidx.datastore.preferences.core.booleanPreferencesKey

private val Context.workoutDataStore: DataStore<Preferences> by preferencesDataStore(name = "workout_preferences")

@Singleton
class WorkoutPreferencesDataStore @Inject constructor(
    @ApplicationContext private val context: Context
) {
    private object Keys {
        val WORKOUT_LAYOUT_MODE = stringPreferencesKey("workoutLayoutMode")
        val USE_CUSTOM_NUMPAD_FOCUS_MODE = booleanPreferencesKey("useCustomNumpadFocusMode")
        val CYBER_CRAPP_ROTATION_MODE = stringPreferencesKey("cyberCrappRotationMode")
        val PREFER_NATIVE_OVER_HEAVY = booleanPreferencesKey("preferNativeOverHeavy")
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
}
