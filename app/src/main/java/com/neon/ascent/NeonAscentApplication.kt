package com.neon.ascent

import android.app.Application
import android.util.Log
import androidx.hilt.work.HiltWorkerFactory
import androidx.work.Configuration
import com.neon.ascent.core.data.datastore.WorkoutPreferencesDataStore
import com.neon.ascent.core.domain.ai.AiCore
import com.neon.ascent.core.domain.repository.WorkoutRepository
import com.neon.ascent.data.chronicle.ChronicleImportUseCase
import com.neon.ascent.follower.FollowerController
import com.neon.ascent.follower.GlucoseNotificationChannels
import dagger.hilt.android.HiltAndroidApp
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.launch
import net.sqlcipher.database.SQLiteDatabase
import javax.inject.Inject

@HiltAndroidApp
class NeonAscentApplication : Application(), Configuration.Provider {

    @Inject
    lateinit var workerFactory: HiltWorkerFactory

    @Inject
    lateinit var aiCore: AiCore

    @Inject
    lateinit var chronicleImportUseCase: ChronicleImportUseCase

    @Inject
    lateinit var workoutRepository: WorkoutRepository

    @Inject
    lateinit var workoutPreferencesDataStore: WorkoutPreferencesDataStore

    @Inject
    lateinit var glucoseNotificationChannels: GlucoseNotificationChannels

    @Inject
    lateinit var followerController: FollowerController

    override fun onCreate() {
        super.onCreate()
        glucoseNotificationChannels.createChannels()
        try {
            SQLiteDatabase.loadLibs(this)
        } catch (e: Throwable) {
            Log.e("NeonAscentApplication", "Failed to load SQLCipher libs", e)
        }
        
        // Restore background glucose follower immediately without waiting on AI warmup or imports
        CoroutineScope(Dispatchers.IO).launch {
            try {
                followerController.restoreIfEnabled()
            } catch (e: Throwable) {
                Log.e("NeonAscentApplication", "Failed to restore FollowerService", e)
            }
        }

        // Background tasks: Recompute accomplishments if needed, warmup AI core & run Chronicle import
        CoroutineScope(Dispatchers.IO).launch {
            try {
                val version = workoutPreferencesDataStore.accomplishmentsRecomputeVersion.first()
                if (version < WorkoutPreferencesDataStore.CURRENT_ACCOMPLISHMENTS_RECOMPUTE_VERSION) {
                    workoutRepository.recomputeAllAccomplishments()
                    workoutPreferencesDataStore.setAccomplishmentsRecomputeVersion(
                        WorkoutPreferencesDataStore.CURRENT_ACCOMPLISHMENTS_RECOMPUTE_VERSION
                    )
                }
            } catch (e: Throwable) {
                Log.e("NeonAscentApplication", "Failed to recompute accomplishments", e)
            }
            try {
                aiCore.warmup()
            } catch (e: Throwable) {
                Log.e("NeonAscentApplication", "Failed to warmup AI core", e)
            }
            try {
                chronicleImportUseCase.runImport()
            } catch (e: Throwable) {
                Log.e("NeonAscentApplication", "Failed to run Chronicle import", e)
            }
        }
    }

    override val workManagerConfiguration: Configuration
        get() {
            val builder = Configuration.Builder()
            if (::workerFactory.isInitialized) {
                builder.setWorkerFactory(workerFactory)
            } else {
                Log.w("NeonAscentApplication", "workerFactory not yet injected when WorkManager config requested")
            }
            return builder.build()
        }
}
