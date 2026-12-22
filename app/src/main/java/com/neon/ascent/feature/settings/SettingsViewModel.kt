package com.neon.ascent.feature.settings

import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.neon.ascent.core.domain.character.models.UserCharacter
import com.neon.ascent.data.local.BiohackingDao
import com.neon.ascent.data.local.DailyPrayerDao
import com.neon.ascent.core.domain.character.repository.CharacterRepository
import com.neon.ascent.data.repository.HealthRepository
import com.neon.ascent.data.repository.JournalRepository
import com.neon.ascent.data.repository.SettingsRepository
import com.neon.ascent.data.repository.UserPreferencesRepository
import com.neon.ascent.data.repository.UserStoryRepository
import com.neon.ascent.core.domain.SpecialRepository
import com.neon.ascent.core.domain.repository.WorkoutRepository
import com.neon.ascent.feature.goals.domain.usecases.ExportNeuralLogUseCase
import com.neon.ascent.model.DailyPrayer
import com.neon.ascent.model.JournalEntry
import dagger.hilt.android.lifecycle.HiltViewModel
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.asSharedFlow
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.launch
import com.neon.ascent.data.AppSessionManager
import com.neon.ascent.data.BiometricLockManager
import com.neon.ascent.feature.notifications.data.SmartPingScheduler
import com.neon.ascent.core.common.VisualMode
import com.neon.ascent.core.domain.backup.models.*
import com.neon.ascent.core.domain.repository.FullDataBackupRepository
import com.neon.ascent.data.backup.GoogleDriveBackupManager
import com.neon.ascent.data.backup.FullBackupWorker
import com.neon.ascent.data.backup.p2p.P2pMigrationServer
import com.neon.ascent.data.backup.p2p.P2pServerInfo
import com.neon.ascent.data.backup.p2p.P2pServerState
import android.content.Context
import com.google.gson.Gson
import com.neon.ascent.core.data.repository.RitesRepository
import dagger.hilt.android.qualifiers.ApplicationContext
import javax.inject.Inject
import kotlinx.coroutines.channels.BufferOverflow
import kotlinx.coroutines.flow.MutableSharedFlow
import java.util.UUID

import com.neon.ascent.core.data.datastore.DirectivePreferencesDataStore
import com.neon.ascent.core.data.datastore.BriefPreferencesDataStore
import com.neon.ascent.core.data.datastore.SelfMapPreferencesDataStore
import com.neon.ascent.core.data.repository.SelfMapRepository
import com.neon.ascent.core.data.datastore.WorkoutPreferencesDataStore
import com.neon.ascent.core.domain.goals.models.DirectiveIntakeMode
import com.neon.ascent.core.domain.selfmap.SelfMapIntakeMode
import com.neon.ascent.core.data.glucose.DexcomCredentialStore
import com.neon.ascent.core.domain.workout.models.UnitSystem
import com.neon.ascent.core.domain.workout.models.WorkoutLayoutMode
import com.neon.ascent.follower.FollowerController

data class BackupPreview(
    val sessionCount: Int,
    val characterName: String,
    val rawJson: String
)

@HiltViewModel
class SettingsViewModel @Inject constructor(
    private val characterRepository: CharacterRepository,
    private val biohackingDao: BiohackingDao,
    private val settingsRepository: SettingsRepository,
    private val userPreferencesRepository: UserPreferencesRepository,
    private val directivePreferencesDataStore: DirectivePreferencesDataStore,
    private val briefPreferencesDataStore: BriefPreferencesDataStore,
    private val selfMapPreferencesDataStore: SelfMapPreferencesDataStore,
    private val selfMapRepository: SelfMapRepository,
    private val workoutPreferencesDataStore: WorkoutPreferencesDataStore,
    private val dailyPrayerDao: DailyPrayerDao,
    private val journalRepository: JournalRepository,
    private val healthRepository: HealthRepository,
    private val exportNeuralLogUseCase: ExportNeuralLogUseCase,
    private val userStoryRepository: UserStoryRepository,
    private val specialRepository: SpecialRepository,
    private val notificationScheduler: SmartPingScheduler,
    private val workoutRepository: WorkoutRepository,
    private val appSessionManager: AppSessionManager,
    private val biometricLockManager: BiometricLockManager,
    private val fullDataBackupRepository: FullDataBackupRepository,
    private val ritesRepository: RitesRepository,
    private val googleDriveBackupManager: GoogleDriveBackupManager,
    private val followerController: FollowerController,
    private val dexcomCredentialStore: DexcomCredentialStore,
    @ApplicationContext private val context: Context
) : ViewModel() {

    private val _prayerToast = MutableStateFlow<String?>(null)
    val prayerToast = _prayerToast.asStateFlow()

    private val _currentDailyPrayer = MutableStateFlow<DailyPrayer?>(null)
    val currentDailyPrayer = _currentDailyPrayer.asStateFlow()

    private val _isHealthConnectGranted = MutableStateFlow(false)
    val isHealthConnectGranted = _isHealthConnectGranted.asStateFlow()

    val isGlucoseFollowerEnabled: StateFlow<Boolean> = followerController.isEnabled
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5000), false)

    private val _hasGlucoseCredentials = MutableStateFlow(dexcomCredentialStore.hasCredentials())
    val hasGlucoseCredentials: StateFlow<Boolean> = _hasGlucoseCredentials.asStateFlow()

    private val _glucoseSettingsError = MutableStateFlow<String?>(null)
    val glucoseSettingsError: StateFlow<String?> = _glucoseSettingsError.asStateFlow()

    val backupFrequency = userPreferencesRepository.backupFrequency
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5000), "DAILY")

    val backupScopeWorkout = userPreferencesRepository.backupScopeWorkout
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5000), true)

    val backupScopeBiometrics = userPreferencesRepository.backupScopeBiometrics
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5000), true)

    val backupScopeCodex = userPreferencesRepository.backupScopeCodex
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5000), true)

    val backupScopeJournal = userPreferencesRepository.backupScopeJournal
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5000), true)

    val backupScopeCharacter = userPreferencesRepository.backupScopeCharacter
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5000), true)

    val backupWifiOnly = userPreferencesRepository.backupWifiOnly
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5000), true)

    val backupRequireCharging = userPreferencesRepository.backupRequireCharging
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5000), false)

    val lastBackupTimestamp = userPreferencesRepository.lastBackupTimestamp
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5000), 0L)

    val lastBackupVersion = userPreferencesRepository.lastBackupVersion
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5000), 5)

    val directiveIntakeMode: StateFlow<DirectiveIntakeMode> = directivePreferencesDataStore.directiveIntakeMode
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5000), DirectiveIntakeMode.MENTOR)

    fun setDirectiveIntakeMode(mode: DirectiveIntakeMode) {
        viewModelScope.launch {
            directivePreferencesDataStore.setDirectiveIntakeMode(mode)
        }
    }

    val selfMapIntakeMode: StateFlow<SelfMapIntakeMode> = selfMapPreferencesDataStore.selfMapIntakeMode
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5000), SelfMapIntakeMode.CHAT)

    fun setSelfMapIntakeMode(mode: SelfMapIntakeMode) {
        viewModelScope.launch {
            selfMapPreferencesDataStore.setSelfMapIntakeMode(mode)
        }
    }

    /** Clears Self Map rows and intake progress so the next open runs intake again. */
    fun clearSelfMap(onComplete: () -> Unit = {}) {
        viewModelScope.launch {
            selfMapRepository.resetMapForNewIntake()
            onComplete()
        }
    }

    val workoutLayoutMode: StateFlow<WorkoutLayoutMode> = workoutPreferencesDataStore.workoutLayoutMode
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5000), WorkoutLayoutMode.CLASSIC)

    fun setWorkoutLayoutMode(mode: WorkoutLayoutMode) {
        viewModelScope.launch {
            workoutPreferencesDataStore.setWorkoutLayoutMode(mode)
        }
    }

    val cyberCrappRotationMode: StateFlow<com.neon.ascent.core.domain.workout.models.CyberCrappRotationMode> = workoutPreferencesDataStore.cyberCrappRotationMode
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5000), com.neon.ascent.core.domain.workout.models.CyberCrappRotationMode.STRAIGHT)

    fun setCyberCrappRotationMode(mode: com.neon.ascent.core.domain.workout.models.CyberCrappRotationMode) {
        viewModelScope.launch {
            workoutPreferencesDataStore.setCyberCrappRotationMode(mode)
        }
    }

    val preferNativeOverHeavy: StateFlow<Boolean> = workoutPreferencesDataStore.preferNativeOverHeavy
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5000), true)

    fun setPreferNativeOverHeavy(enabled: Boolean) {
        viewModelScope.launch {
            workoutPreferencesDataStore.setPreferNativeOverHeavy(enabled)
        }
    }

    private val gson = Gson()

    private val _pendingRestorePreview = MutableStateFlow<BackupPreview?>(null)
    val pendingRestorePreview = _pendingRestorePreview.asStateFlow()

    val lastVaultTimestamp = userPreferencesRepository.lastBackupTimestamp.map { ts ->
        googleDriveBackupManager.getLastVaultModifiedTimestamp() ?: if (ts > 0L) ts else null
    }.stateIn(viewModelScope, SharingStarted.WhileSubscribed(5000), googleDriveBackupManager.getLastVaultModifiedTimestamp())

    private val _backupToastMessage = MutableStateFlow<String?>(null)
    val backupToastMessage = _backupToastMessage.asStateFlow()

    private val _pendingRestoreJson = MutableStateFlow<String?>(null)
    val pendingRestoreJson = _pendingRestoreJson.asStateFlow()

    private val _restoreProgress = MutableStateFlow<com.neon.ascent.core.domain.backup.models.RestoreProgress?>(null)
    val restoreProgress = _restoreProgress.asStateFlow()

    private val _backupExportEvent = MutableSharedFlow<String>(
        replay = 1,
        extraBufferCapacity = 1,
        onBufferOverflow = BufferOverflow.DROP_OLDEST
    )
    val backupExportEvent = _backupExportEvent.asSharedFlow()

    private val _exportEvent = kotlinx.coroutines.flow.MutableSharedFlow<String>()
    val exportEvent = _exportEvent.asSharedFlow()

    init {
        seedPrayersIfEmpty()
        checkHealthConnectStatus()
    }

    fun checkHealthConnectStatus() {
        viewModelScope.launch {
            _isHealthConnectGranted.value = healthRepository.hasAllPermissions()
        }
    }

    fun getHealthPermissions(): Set<String> {
        return healthRepository.permissions
    }

    private fun seedPrayersIfEmpty() {
        viewModelScope.launch {
            val existingPrayers = dailyPrayerDao.getAllPrayers().first()
            if (existingPrayers.isEmpty()) {
                dailyPrayerDao.insertPrayers(DailyPrayerSeeds.PRAYER_SEED)
            } else if (existingPrayers.size < 60) {
                dailyPrayerDao.insertPrayers(DailyPrayerSeeds.MONTH_2_SEED)
            } else if (existingPrayers.size < 90) {
                dailyPrayerDao.insertPrayers(DailyPrayerSeeds.MONTH_3_SEED)
            } else if (existingPrayers.size < 120) {
                dailyPrayerDao.insertPrayers(DailyPrayerSeeds.MONTH_4_SEED)
            } else if (existingPrayers.size < 150) {
                dailyPrayerDao.insertPrayers(DailyPrayerSeeds.MONTH_5_SEED)
            } else if (existingPrayers.size < 180) {
                dailyPrayerDao.insertPrayers(DailyPrayerSeeds.MONTH_6_SEED)
            } else if (existingPrayers.size < 210) {
                dailyPrayerDao.insertPrayers(DailyPrayerSeeds.MONTH_7_SEED)
            } else if (existingPrayers.size < 240) {
                dailyPrayerDao.insertPrayers(DailyPrayerSeeds.MONTH_8_SEED)
            } else if (existingPrayers.size < 270) {
                dailyPrayerDao.insertPrayers(DailyPrayerSeeds.MONTH_9_SEED)
            } else if (existingPrayers.size < 300) {
                dailyPrayerDao.insertPrayers(DailyPrayerSeeds.MONTH_10_SEED)
            } else if (existingPrayers.size < 330) {
                dailyPrayerDao.insertPrayers(DailyPrayerSeeds.MONTH_11_SEED)
            } else if (existingPrayers.size < 365) {
                dailyPrayerDao.insertPrayers(DailyPrayerSeeds.MONTH_12_SEED)
            }
        }
    }

    fun loadTodayPrayer() {
        viewModelScope.launch {
            val char = userCharacter.value ?: return@launch
            val dayToFetch = (char.prayerStreak % 365) + 1
            _currentDailyPrayer.value = dailyPrayerDao.getPrayerForDay(dayToFetch)
        }
    }

    fun sealDailyPrayer(amen: String, reflection: String = "") {
        viewModelScope.launch {
            val prayer = _currentDailyPrayer.value ?: return@launch
            val now = System.currentTimeMillis()

            ritesRepository.recordSession(
                kind = "PRAYER",
                durationMin = 5,
                source = "ALTAR"
            )

            if (reflection.isNotBlank()) {
                val entryText = "VERSE: ${prayer.scripture}\n\nREFLECTION: $reflection"
                journalRepository.saveToJournal(
                    JournalEntry(
                        id = UUID.randomUUID().toString(),
                        text = entryText,
                        category = "DIVINE_DOWNLOAD",
                        timestamp = now
                    )
                )
            }

            val char = userCharacter.value ?: return@launch
            val isSameDay = isSameDay(char.lastPrayerDate, now)
            if (isSameDay) {
                _prayerToast.value = "Neural Reflection logged. Streak already maintained for today."
                return@launch
            }

            val isNextDay = isNextDay(char.lastPrayerDate, now)
            val newStreak = if (isNextDay || char.lastPrayerDate == 0L) char.prayerStreak + 1 else 1
            
            var expToAdd = 10
            if (newStreak % 7 == 0) expToAdd += 15

            val updatedChar = char.copy(
                experience = char.experience + expToAdd,
                prayerStreak = newStreak,
                lastPrayerDate = now
            )
            characterRepository.saveCharacter(updatedChar)
            
            _prayerToast.value = "Prayer Pulse Received. Holy Ghost Signal Strengthened."
            settingsRepository.setLastAltarVisit(now)
        }
    }

    fun dismissPrayerToast() {
        _prayerToast.value = null
    }

    private fun isSameDay(t1: Long, t2: Long): Boolean {
        val d1 = t1 / (1000 * 60 * 60 * 24)
        val d2 = t2 / (1000 * 60 * 60 * 24)
        return d1 == d2
    }

    private fun isNextDay(t1: Long, t2: Long): Boolean {
        val d1 = t1 / (1000 * 60 * 60 * 24)
        val d2 = t2 / (1000 * 60 * 60 * 24)
        return d2 == d1 + 1
    }

    val isBiometricLockEnabled: StateFlow<Boolean> = settingsRepository.isBiometricLockEnabled
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5000), false)

    val biometricLockTimeout: StateFlow<String> = settingsRepository.biometricLockTimeout
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5000), "IMMEDIATE")

    val isReligionShortcutEnabled: StateFlow<Boolean> = settingsRepository.isReligionShortcutEnabled
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5000), false)

    val isLocalAiOnly: StateFlow<Boolean> = settingsRepository.isLocalAiOnly
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5000), false)

    val hasCompletedSinnersPrayer: StateFlow<Boolean> = settingsRepository.hasCompletedSinnersPrayer
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5000), false)

    val lastAltarVisit: StateFlow<Long> = settingsRepository.lastAltarVisit
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5000), 0L)

    val measurementUnit: StateFlow<String> = userPreferencesRepository.measurementUnit
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5000), "Metric")

    val userCharacter: StateFlow<UserCharacter?> = characterRepository.getUserCharacter()
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5000), null)

    val visualMode: StateFlow<VisualMode> = userPreferencesRepository.themeMode
        .map { mode ->
            try {
                VisualMode.valueOf(mode.uppercase())
            } catch (e: Exception) {
                VisualMode.CYBER
            }
        }
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5000), VisualMode.CYBER)

    fun setVisualMode(mode: VisualMode) {
        viewModelScope.launch {
            userPreferencesRepository.setThemeMode(mode.name)
        }
    }

    // Notification Settings
    val isNeuralBriefEnabled = settingsRepository.isNeuralBriefEnabled
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5000), true)

    val quietHoursStart = settingsRepository.quietHoursStart
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5000), "22:00")

    val quietHoursEnd = settingsRepository.quietHoursEnd
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5000), "07:00")

    val briefFrequency = settingsRepository.briefFrequency
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5000), "DAILY")

    val showDirectivesOnMorningShade = briefPreferencesDataStore.showDirectivesOnMorningShade
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5000), true)

    val insightDepth = settingsRepository.insightDepth
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5000), "DETAILED")

    // Neon Guide & AI
    val guideVerbosity = userPreferencesRepository.guideVerbosity
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5000), "STANDARD")
        
    val cloudFallbackEnabled = userPreferencesRepository.cloudFallbackEnabled
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5000), true)
        
    val expertWeighting = userPreferencesRepository.expertWeighting
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5000), "BALANCED")

    // Appearance & Interface
    val isDopamineMenuVisible = userPreferencesRepository.isDopamineMenuVisible
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5000), true)
        
    val isSelfMapVisible = userPreferencesRepository.isSelfMapVisible
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5000), true)
        
    val neonIntensity = userPreferencesRepository.neonIntensity
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5000), 0.8f)

    // Privacy
    val isShardVaultEnabled = userPreferencesRepository.isShardVaultEnabled
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5000), false)

    fun setNeuralBriefEnabled(enabled: Boolean) {
        viewModelScope.launch {
            settingsRepository.setNeuralBriefEnabled(enabled)
            notificationScheduler.scheduleSmartPings()
        }
    }

    fun setQuietHoursStart(time: String) {
        viewModelScope.launch {
            settingsRepository.setQuietHoursStart(time)
            notificationScheduler.scheduleSmartPings()
        }
    }

    fun setQuietHoursEnd(time: String) {
        viewModelScope.launch {
            settingsRepository.setQuietHoursEnd(time)
            notificationScheduler.scheduleSmartPings()
        }
    }

    fun setBriefFrequency(frequency: String) {
        viewModelScope.launch {
            settingsRepository.setBriefFrequency(frequency)
            notificationScheduler.scheduleSmartPings()
        }
    }

    fun setShowDirectivesOnMorningShade(enabled: Boolean) {
        viewModelScope.launch {
            briefPreferencesDataStore.setShowDirectivesOnMorningShade(enabled)
        }
    }

    fun setInsightDepth(depth: String) {
        viewModelScope.launch {
            settingsRepository.setInsightDepth(depth)
        }
    }

    fun setGuideVerbosity(verbosity: String) {
        viewModelScope.launch { userPreferencesRepository.setGuideVerbosity(verbosity) }
    }

    fun setCloudFallbackEnabled(enabled: Boolean) {
        viewModelScope.launch { userPreferencesRepository.setCloudFallbackEnabled(enabled) }
    }

    fun setExpertWeighting(weighting: String) {
        viewModelScope.launch { userPreferencesRepository.setExpertWeighting(weighting) }
    }

    fun setDopamineMenuVisible(visible: Boolean) {
        viewModelScope.launch { userPreferencesRepository.setDopamineMenuVisible(visible) }
    }

    fun setSelfMapVisible(visible: Boolean) {
        viewModelScope.launch { userPreferencesRepository.setSelfMapVisible(visible) }
    }

    fun setNeonIntensity(intensity: Float) {
        viewModelScope.launch { userPreferencesRepository.setNeonIntensity(intensity) }
    }

    fun setShardVaultEnabled(enabled: Boolean) {
        viewModelScope.launch { userPreferencesRepository.setShardVaultEnabled(enabled) }
    }

    fun debugTriggerTestBrief() {
        viewModelScope.launch {
            notificationScheduler.enqueueDailyNeuralBrief(isTestRequest = true)
        }
    }

    fun setBiometricLockEnabled(enabled: Boolean) {
        viewModelScope.launch {
            settingsRepository.setBiometricLockEnabled(enabled)
            biometricLockManager.unlock()
        }
    }

    fun setBiometricLockTimeout(timeout: String) {
        viewModelScope.launch {
            settingsRepository.setBiometricLockTimeout(timeout)
        }
    }

    fun setLocalAiOnly(enabled: Boolean) {
        viewModelScope.launch {
            settingsRepository.setLocalAiOnly(enabled)
        }
    }

    fun setReligionShortcutEnabled(enabled: Boolean) {
        viewModelScope.launch {
            settingsRepository.setReligionShortcutEnabled(enabled)
        }
    }

    fun acceptHolyGhost() {
        viewModelScope.launch {
            settingsRepository.setCompletedSinnersPrayer(true)
            val char = characterRepository.getUserCharacter().first()
            if (char != null && (char.holyGhost ?: 0) < 1) {
                characterRepository.saveCharacter(char.copy(holyGhost = 1))
            }
        }
    }

    fun completeWaterBaptism() {
        viewModelScope.launch {
            val char = characterRepository.getUserCharacter().first()
            if (char != null) {
                val currentLevel = char.holyGhost ?: 1
                characterRepository.saveCharacter(char.copy(waterBaptized = true, holyGhost = currentLevel + 1))
            }
        }
    }

    fun completeHolySpiritBaptism() {
        viewModelScope.launch {
            val char = characterRepository.getUserCharacter().first()
            if (char != null) {
                characterRepository.saveCharacter(char.copy(holySpiritBaptized = true, holyGhost = 3))
            }
        }
    }

    fun initializeWorkoutLibrary() {
        viewModelScope.launch {
            workoutRepository.seedStarterExercises()
        }
    }

    fun setMeasurementUnit(unit: String) {
        viewModelScope.launch {
            userPreferencesRepository.updateMeasurementUnit(unit)
            val char = characterRepository.getUserCharacter().first()
            if (char != null && !char.units.equals(unit, ignoreCase = true)) {
                val updatedChar = char.convertUnits(unit)
                characterRepository.saveCharacter(updatedChar)
            }
            val targetUnitSystem = if (unit.equals("Imperial", ignoreCase = true)) {
                UnitSystem.IMPERIAL
            } else {
                UnitSystem.METRIC
            }
            val workoutProfile = workoutRepository.getUserProfile("default_user").first()
            if (workoutProfile != null && workoutProfile.unitSystem != targetUnitSystem) {
                workoutRepository.saveUserProfile(workoutProfile.copy(unitSystem = targetUnitSystem))
            }
        }
    }

    fun exportNeuralLog() {
        viewModelScope.launch {
            val logContent = exportNeuralLogUseCase()
            _exportEvent.emit(logContent)
        }
    }

    fun resetProfile(onComplete: () -> Unit) {
        viewModelScope.launch {
            appSessionManager.resetAppLoaded()
            characterRepository.resetCharacter()
            settingsRepository.setReligionShortcutEnabled(false)
            settingsRepository.setLocalAiOnly(false)
            settingsRepository.setNetrunnerMode(false)
            settingsRepository.setFirstAiCoreEntry(true)
            settingsRepository.setCompletedSinnersPrayer(false)
            settingsRepository.setLastAltarVisit(0L)
            biohackingDao.deleteBiohackingData(0)
            biohackingDao.deleteBioProtocolLogs(0)
            userStoryRepository.resetStory()
            specialRepository.resetSpecialAttributes()
            onComplete()
        }
    }

    fun setBackupFrequency(freq: String) {
        viewModelScope.launch {
            userPreferencesRepository.setBackupFrequency(freq)
            FullBackupWorker.schedulePeriodicBackup(
                context,
                freq,
                backupWifiOnly.value,
                backupRequireCharging.value
            )
        }
    }

    fun setBackupScopeWorkout(enabled: Boolean) {
        viewModelScope.launch { userPreferencesRepository.setBackupScopeWorkout(enabled) }
    }

    fun setBackupScopeBiometrics(enabled: Boolean) {
        viewModelScope.launch { userPreferencesRepository.setBackupScopeBiometrics(enabled) }
    }

    fun setBackupScopeCodex(enabled: Boolean) {
        viewModelScope.launch { userPreferencesRepository.setBackupScopeCodex(enabled) }
    }

    fun setBackupScopeJournal(enabled: Boolean) {
        viewModelScope.launch { userPreferencesRepository.setBackupScopeJournal(enabled) }
    }

    fun setBackupScopeCharacter(enabled: Boolean) {
        viewModelScope.launch { userPreferencesRepository.setBackupScopeCharacter(enabled) }
    }

    fun setBackupWifiOnly(enabled: Boolean) {
        viewModelScope.launch {
            userPreferencesRepository.setBackupWifiOnly(enabled)
            FullBackupWorker.schedulePeriodicBackup(
                context,
                backupFrequency.value,
                enabled,
                backupRequireCharging.value
            )
        }
    }

    fun setBackupRequireCharging(enabled: Boolean) {
        viewModelScope.launch {
            userPreferencesRepository.setBackupRequireCharging(enabled)
            FullBackupWorker.schedulePeriodicBackup(
                context,
                backupFrequency.value,
                backupWifiOnly.value,
                enabled
            )
        }
    }

    val p2pMigrationServer = P2pMigrationServer()
    val p2pServerState: StateFlow<P2pServerState> = p2pMigrationServer.serverState
    val p2pStatusMessage: StateFlow<String> = p2pMigrationServer.statusMessage

    private val _p2pServerInfo = MutableStateFlow<P2pServerInfo?>(null)
    val p2pServerInfo: StateFlow<P2pServerInfo?> = _p2pServerInfo.asStateFlow()

    fun startP2pMigrationServer() {
        viewModelScope.launch {
            val json = fullDataBackupRepository.exportBackupJson(BackupScope())
            val info = p2pMigrationServer.startServer(json)
            _p2pServerInfo.value = info
        }
    }

    fun stopP2pMigrationServer() {
        p2pMigrationServer.stopServer()
        _p2pServerInfo.value = null
    }

    override fun onCleared() {
        super.onCleared()
        p2pMigrationServer.stopServer()
    }

    fun triggerManualBackup() {
        viewModelScope.launch {
            val scope = BackupScope(
                includeWorkout = backupScopeWorkout.value,
                includeBiometrics = backupScopeBiometrics.value,
                includeCodex = backupScopeCodex.value,
                includeJournal = backupScopeJournal.value,
                includeCharacter = backupScopeCharacter.value
            )
            val json = fullDataBackupRepository.exportBackupJson(scope)
            googleDriveBackupManager.saveBackupToLocalVault(json)
            userPreferencesRepository.setLastBackupTimestamp(System.currentTimeMillis())
            _backupExportEvent.emit(json)
            _backupToastMessage.value = "Uplink backup compiled successfully"
        }
    }

    fun onRestoreFileSelected(jsonString: String) {
        try {
            val sanitized = jsonString.trim().removePrefix("\uFEFF")
            val payload = gson.fromJson(sanitized, NeonAscentBackupPayload::class.java)
            val sessionCount = payload?.workoutPayload?.sessions?.size ?: 0
            val charName = payload?.characterPayload?.operativeProfile?.name?.takeIf { it.isNotBlank() }
                ?: payload?.characterPayload?.userCharacter?.name?.takeIf { it.isNotBlank() }
                ?: "Unknown Operative"
            _pendingRestorePreview.value = BackupPreview(sessionCount, charName, sanitized)
            _pendingRestoreJson.value = sanitized
        } catch (e: Exception) {
            _backupToastMessage.value = "Invalid backup file JSON"
        }
    }

    fun dismissRestoreDialog() {
        _pendingRestorePreview.value = null
        _pendingRestoreJson.value = null
        _restoreProgress.value = null
    }

    fun dismissRestoreTerminal() {
        _restoreProgress.value = null
        _pendingRestorePreview.value = null
        _pendingRestoreJson.value = null
    }

    fun confirmRestore(mode: RestoreMode) {
        val preview = _pendingRestorePreview.value
        val json = preview?.rawJson ?: _pendingRestoreJson.value ?: return
        viewModelScope.launch {
            val result = fullDataBackupRepository.restoreBackupJson(json, mode) { progress ->
                _restoreProgress.value = progress
            }
            _backupToastMessage.value = result.message
        }
    }

    fun clearBackupToast() {
        _backupToastMessage.value = null
    }

    fun refreshGlucoseCredentialStatus() {
        val configured = dexcomCredentialStore.hasCredentials()
        _hasGlucoseCredentials.value = configured
        if (configured) {
            _glucoseSettingsError.value = null
        }
    }

    fun clearGlucoseSettingsError() {
        _glucoseSettingsError.value = null
    }

    fun setGlucoseFollowerEnabled(enabled: Boolean, launchContext: Context = context) {
        val configured = dexcomCredentialStore.hasCredentials()
        _hasGlucoseCredentials.value = configured
        if (enabled && !configured) {
            _glucoseSettingsError.value =
                "Dexcom Share credentials are required. Open Glucose Monitor to sign in."
            return
        }
        _glucoseSettingsError.value = null
        viewModelScope.launch {
            if (enabled) {
                followerController.startFollower(launchContext)
            } else {
                followerController.stopFollower()
            }
        }
    }
}
