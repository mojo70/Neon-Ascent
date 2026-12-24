package com.neon.ascent.core.data.datastore

import android.content.Context
import com.neon.ascent.core.data.glucose.GlucoseAccountMigrationStateStore
import com.neon.ascent.core.data.glucose.GlucoseSourceProvenanceStore
import com.neon.ascent.core.data.glucose.GlucoseSubjectStore
import com.neon.ascent.core.domain.glucose.GlucoseAlarmPreferences
import com.neon.ascent.core.domain.glucose.GlucoseAlarmSnoozeStore
import com.neon.ascent.core.domain.glucose.NightscoutFallbackPreferences
import dagger.Module
import dagger.Provides
import dagger.hilt.InstallIn
import dagger.hilt.android.qualifiers.ApplicationContext
import dagger.hilt.components.SingletonComponent
import javax.inject.Singleton

@Module
@InstallIn(SingletonComponent::class)
object DataStoreModule {

    @Provides
    @Singleton
    fun provideHealthPreferencesDataStore(
        @ApplicationContext context: Context
    ): HealthPreferencesDataStore = HealthPreferencesDataStore(context)

    @Provides
    @Singleton
    fun provideDirectivePreferencesDataStore(
        @ApplicationContext context: Context
    ): DirectivePreferencesDataStore = DirectivePreferencesDataStore(context)

    @Provides
    @Singleton
    fun provideWorkoutPreferencesDataStore(
        @ApplicationContext context: Context
    ): WorkoutPreferencesDataStore = WorkoutPreferencesDataStore(context)

    @Provides
    @Singleton
    fun provideDietPreferencesDataStore(
        @ApplicationContext context: Context
    ): DietPreferencesDataStore = DietPreferencesDataStore(context)

    @Provides
    @Singleton
    fun provideSupplementPreferencesDataStore(
        @ApplicationContext context: Context
    ): SupplementPreferencesDataStore = SupplementPreferencesDataStore(context)

    @Provides
    @Singleton
    fun provideLabsFocusPreferencesDataStore(
        @ApplicationContext context: Context
    ): LabsFocusPreferencesDataStore = LabsFocusPreferencesDataStore(context)

    @Provides
    @Singleton
    fun provideFollowerPreferencesDataStore(
        @ApplicationContext context: Context
    ): FollowerPreferencesDataStore = FollowerPreferencesDataStore(context)

    @Provides
    @Singleton
    fun provideGlucoseAlarmPreferences(
        followerPreferencesDataStore: FollowerPreferencesDataStore
    ): GlucoseAlarmPreferences = followerPreferencesDataStore

    @Provides
    @Singleton
    fun provideNightscoutFallbackPreferences(
        followerPreferencesDataStore: FollowerPreferencesDataStore
    ): NightscoutFallbackPreferences = followerPreferencesDataStore

    @Provides
    @Singleton
    fun provideGlucoseSourceProvenanceStore(
        followerPreferencesDataStore: FollowerPreferencesDataStore
    ): GlucoseSourceProvenanceStore = followerPreferencesDataStore

    @Provides
    @Singleton
    fun provideGlucoseSubjectStore(
        followerPreferencesDataStore: FollowerPreferencesDataStore
    ): GlucoseSubjectStore = followerPreferencesDataStore

    @Provides
    @Singleton
    fun provideGlucoseAccountMigrationStateStore(
        followerPreferencesDataStore: FollowerPreferencesDataStore
    ): GlucoseAccountMigrationStateStore = followerPreferencesDataStore

    @Provides
    @Singleton
    fun provideGlucoseAlarmSnoozeStore(
        followerPreferencesDataStore: FollowerPreferencesDataStore
    ): GlucoseAlarmSnoozeStore = followerPreferencesDataStore
}
