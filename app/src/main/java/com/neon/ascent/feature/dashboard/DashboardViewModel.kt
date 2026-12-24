package com.neon.ascent.feature.dashboard

import android.annotation.SuppressLint
import android.location.Location
import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.neon.ascent.core.data.datastore.BriefPreferencesDataStore
import com.neon.ascent.core.data.datastore.FollowerPreferencesDataStore
import com.neon.ascent.core.data.local.dao.InsightDao
import com.neon.ascent.core.data.local.entity.ActionEventEntity
import com.neon.ascent.core.data.processor.InsightProjectionProcessor
import com.neon.ascent.core.domain.glucose.GlucoseAccount
import com.neon.ascent.core.domain.glucose.GlucoseAccountRepository
import com.neon.ascent.core.domain.glucose.GlucoseReading
import com.neon.ascent.core.domain.glucose.GlucoseRepository
import com.neon.ascent.core.domain.glucose.GlucoseSubject
import com.neon.ascent.core.domain.notifications.brief.BriefGlucoseSnapshotResolver
import com.neon.ascent.core.domain.notifications.models.BriefGlucoseClause
import com.google.android.gms.location.FusedLocationProviderClient
import com.google.android.gms.location.Priority
import com.neon.ascent.data.local.BiohackingDao
import com.neon.ascent.data.repository.*
import com.neon.ascent.core.domain.character.repository.CharacterRepository
import com.neon.ascent.data.local.HabitMetricDao
import com.neon.ascent.feature.health.HealthSyncUseCase
import com.neon.ascent.domain.usecase.GenerateCyberLoreUseCase
import com.neon.ascent.domain.usecase.GenerateDailyTasksUseCase
import com.neon.ascent.domain.usecase.SuggestGoalsUseCase
import com.neon.ascent.feature.biohacking.AiProvider
import com.neon.ascent.core.ai.AiPersona
import com.neon.ascent.core.data.repository.RitesRepository
import com.neon.ascent.feature.health.data.HealthConnectManager
import com.neon.ascent.feature.health.data.uplink.*
import com.neon.ascent.feature.health.domain.uplink.*
import com.neon.ascent.core.domain.character.models.UserCharacter
import com.neon.ascent.model.BiohackingData
import com.neon.ascent.model.Saying
import com.neon.ascent.core.domain.goals.models.*
import com.neon.ascent.core.domain.repository.WorkoutRepository
import dagger.hilt.android.lifecycle.HiltViewModel
import kotlinx.coroutines.flow.*
import kotlinx.coroutines.launch
import kotlinx.coroutines.delay
import kotlinx.coroutines.tasks.await
import java.time.DayOfWeek
import java.time.Instant
import java.time.LocalDate
import java.time.LocalTime
import java.time.ZoneId
import java.time.temporal.ChronoUnit
import java.time.temporal.TemporalAdjusters
import java.util.Locale
import javax.inject.Inject
import kotlin.math.abs
import kotlin.random.Random

data class WeatherState(
    val isRaining: Boolean = false,
    val isNight: Boolean = false,
    val temperature: Int = 22,
    val unitSymbol: String = if (Locale.getDefault().country == "US") "F" else "C"
)

@HiltViewModel
class DashboardViewModel @Inject constructor(
    private val characterRepository: CharacterRepository,
    private val biohackingDao: BiohackingDao,
    private val sayingsRepository: SayingsRepository,
    private val weatherRepository: WeatherRepository,
    private val settingsRepository: SettingsRepository,
    private val benchmarkRepository: BenchmarkRepository,
    private val userStoryRepository: UserStoryRepository,
    private val goalRepository: GoalRepository,
    private val taskRepository: TaskRepository,
    private val habitMetricDao: HabitMetricDao,
    private val ascensionRepository: com.neon.ascent.core.domain.repository.AscensionRepository,
    private val suggestGoalsUseCase: SuggestGoalsUseCase,
    private val generateDailyTasksUseCase: GenerateDailyTasksUseCase,
    private val generateCyberLoreUseCase: GenerateCyberLoreUseCase,
    private val bioAgePredictor: BioAgePredictor,
    private val fusedLocationClient: FusedLocationProviderClient,
    private val aiProvider: AiProvider,
    private val dopamineCoordinator: com.neon.ascent.core.common.DopamineCoordinator,
    private val identityCoordinator: com.neon.ascent.core.common.IdentityCoordinator,
    private val specialRepository: com.neon.ascent.core.domain.SpecialRepository,
    private val memoryPalaceManager: MemoryPalaceManager,
    private val uplinkManager: NeuralUplinkManager,
    private val healthSyncUseCase: HealthSyncUseCase,
    private val insightRepository: com.neon.ascent.core.domain.repository.InsightProjectionRepository,
    private val insightDao: InsightDao,
    private val insightProcessor: InsightProjectionProcessor,
    private val briefPrefs: BriefPreferencesDataStore,
    private val healthManager: com.neon.ascent.core.domain.health.HealthManager,
    private val workoutRepository: WorkoutRepository,
    private val healthRepository: HealthRepository,
    private val ritesRepository: RitesRepository,
    private val workoutPreferencesDataStore: com.neon.ascent.core.data.datastore.WorkoutPreferencesDataStore,
    private val glucoseRepository: GlucoseRepository,
    private val glucoseAccountRepository: GlucoseAccountRepository,
    private val followerPrefs: FollowerPreferencesDataStore
) : ViewModel() {
    val userCharacter: StateFlow<UserCharacter?> = characterRepository.getUserCharacter()
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5000), null)

    suspend fun getOrFetchUserCharacter(): UserCharacter? {
        return characterRepository.getUserCharacter().first()
    }

    private val _isCharacterLoaded = MutableStateFlow(false)
    val isCharacterLoaded = _isCharacterLoaded.asStateFlow()

    val biohackingData: StateFlow<BiohackingData?> = biohackingDao.getBiohackingData(0)
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5000), null)

    private val _uiState = MutableStateFlow(DashboardUiState())
    val uiState: StateFlow<DashboardUiState> = _uiState.asStateFlow()

    private val _weatherState = MutableStateFlow(WeatherState())
    val weatherState: StateFlow<WeatherState> = _weatherState.asStateFlow()

    val healthState: StateFlow<LiveBiometrics?> = uplinkManager.combinedLiveMetrics
    val deepMetrics: StateFlow<DeepBiometrics?> = uplinkManager.combinedDeepMetrics

    val socraticInsight: StateFlow<com.neon.ascent.core.domain.repository.SocraticInsight?> = insightRepository.getLatestInsight()
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5000), null)

    val neonCharge: StateFlow<com.neon.ascent.core.domain.health.NeonCharge?> = combine(
        uplinkManager.combinedVitalsSnapshot,
        healthRepository.series("RHR", 7),
        healthRepository.series("HRV_RMSSD", 7),
        workoutRepository.getFullHistory(),
        ritesRepository.getSitMaskWindowsFlow()
    ) { snapshot, rhrList, hrvList, history, sitWindows ->
        val now = java.time.Instant.now()
        val startOfDay = now.atZone(ZoneId.systemDefault()).toLocalDate().atStartOfDay(ZoneId.systemDefault()).toInstant()

        val todaysSessions = history.filter { (session, _) ->
            !session.date.isBefore(startOfDay)
        }.map { (session, _) ->
            com.neon.ascent.core.domain.health.SessionLoad(
                sessionRpe = session.sessionRpe,
                protocol = session.protocol,
                startedAt = session.date,
                durationSeconds = session.durationSeconds
            )
        }

        val hrSamples = try { healthManager.heartRateSamples(startOfDay, now) } catch (e: Exception) { emptyList() }
        val exerciseWindows = try { healthManager.exerciseSessions(startOfDay, now) } catch (e: Exception) { emptyList() }

        val input = com.neon.ascent.core.domain.health.NeonChargeInput(
            sleepMinutesLastNight = snapshot?.sleepDurationMinutes,
            sanctumScore = snapshot?.sanctumResult?.score,
            sleepEndedAt = snapshot?.sessionEndTime,
            rhrToday = snapshot?.restingHeartRate?.toDouble(),
            rhr7d = rhrList.map { it.second },
            hrvToday = snapshot?.hrvRmssd,
            hrv7d = hrvList.map { it.second },
            stepsToday = snapshot?.steps ?: 0L,
            todaysSessions = todaysSessions,
            hrSamplesToday = hrSamples,
            exerciseWindowsToday = exerciseWindows,
            sitWindowsToday = sitWindows,
            napsMinutesToday = 0,
            now = now
        )

        com.neon.ascent.core.domain.health.NeonChargeEngine.calculateCharge(input)
    }.stateIn(viewModelScope, SharingStarted.WhileSubscribed(5000), null)

    init {
        viewModelScope.launch {
            aiProvider.engineTelemetry.collect { telemetry ->
                _uiState.update { current ->
                    current.copy(aiEngineTelemetry = telemetry)
                }
            }
        }

        viewModelScope.launch {
            neonCharge.collectLatest { charge ->
                if (charge != null) {
                    val floatLoad = charge.value / 100f
                    val currentChar = characterRepository.getUserCharacter().first()
                    if (currentChar != null && abs(currentChar.neuralLoad - floatLoad) > 0.01f) {
                        characterRepository.saveCharacter(currentChar.copy(neuralLoad = floatLoad))
                    }
                }
            }
        }
    }

    private val _systemAdvice = MutableStateFlow("NEURAL_LINK_ESTABLISHED. SCANNING_SYSTEM...")
    val systemAdvice: StateFlow<String> = _systemAdvice.asStateFlow()

    private val _snapshotSaying = MutableStateFlow("STAY_CHROME")
    val snapshotSaying: StateFlow<String> = _snapshotSaying.asStateFlow()

    val allSayings: StateFlow<List<Saying>> = sayingsRepository.getAllSayings()
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5000), emptyList())

    val tickerMessages: StateFlow<List<String>> = combine(userCharacter, _weatherState) { character, weather ->
        generateTickerMessages(character, weather)
    }.stateIn(viewModelScope, SharingStarted.WhileSubscribed(5000), emptyList())

    val isNetrunnerMode: StateFlow<Boolean> = settingsRepository.isNetrunnerMode
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5000), false)

    val isReligionShortcutEnabled: StateFlow<Boolean> = settingsRepository.isReligionShortcutEnabled
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5000), false)

    val briefTitle: StateFlow<String?> = briefPrefs.lastBriefTitle
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5000), null)
        
    val briefBody: StateFlow<String?> = briefPrefs.lastBriefBody
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5000), null)

    val briefCardBody: StateFlow<String?> = briefPrefs.lastBriefCardBody
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5000), null)

    val briefStatus: StateFlow<String?> = briefPrefs.lastBriefStatus
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5000), null)

    val dismissedAltarNudgeDate: StateFlow<String?> = briefPrefs.dismissedAltarNudgeDate
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5000), null)

    @OptIn(kotlinx.coroutines.ExperimentalCoroutinesApi::class)
    val briefGlucoseClause: StateFlow<BriefGlucoseClause?> = combine(
        glucoseAccountRepository.observeAccounts(),
        glucoseRepository.observeSubjects(),
    ) { accounts, observedSubjects ->
        val byId = LinkedHashMap<String, GlucoseSubject>()
        observedSubjects.forEach { byId[it.id] = it }
        accounts.sortedWith(GlucoseAccount.Comparator).forEach { account ->
            val subject = account.toGlucoseSubject()
            byId[subject.id] = subject
        }
        accounts to byId.values.sortedWith(GlucoseSubject.Comparator)
    }
        .flatMapLatest { (accounts, subjects) ->
            if (subjects.isEmpty()) {
                flowOf(null)
            } else {
                val perSubjectLatestFlow: Flow<List<Pair<GlucoseSubject, GlucoseReading?>>> =
                    combine(
                        subjects.map { subject ->
                            glucoseRepository.observeLatestForSubject(subject.id).map { latest ->
                                subject to latest
                            }
                        }
                    ) { array -> array.toList() }

                val clockTickFlow = flow {
                    while (true) {
                        emit(System.currentTimeMillis())
                        delay(30_000L)
                    }
                }

                val alarmAndSnoozeFlow = combine(
                    followerPrefs.alarmRule,
                    followerPrefs.observeSnoozedAlarms(),
                ) { alarmRule, snoozedAlarms ->
                    alarmRule to snoozedAlarms
                }

                combine(
                    perSubjectLatestFlow,
                    glucoseRepository.observeActiveSubject(),
                    followerPrefs.glucoseFollowerEnabled,
                    alarmAndSnoozeFlow,
                    clockTickFlow,
                ) { pairs, activeSubject, followerEnabled, (alarmRule, snoozedAlarms), nowMillis ->
                    BriefGlucoseSnapshotResolver.resolveFromPairs(
                        subjectReadings = pairs,
                        activeSubject = activeSubject,
                        followerEnabled = followerEnabled,
                        alarmRule = alarmRule,
                        nowMillis = nowMillis,
                        accounts = accounts,
                        snoozedAlarmsBySubjectId = snoozedAlarms,
                    )
                }
            }
        }
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5000), null)

    private val _dopamineEvent = MutableStateFlow<com.neon.ascent.core.common.DopamineEvent?>(null)

    init {
        viewModelScope.launch {
            characterRepository.getUserCharacter().first()
            _isCharacterLoaded.value = true
        }
        seedSayingsIfEmpty()
        updateAtmosphereSimulated()
        fetchRealWeather()
        loadDashboard()

        viewModelScope.launch {
            memoryPalaceManager.installExpertSkills()
        }

        viewModelScope.launch {
            dopamineCoordinator.events.collect { event ->
                _dopamineEvent.value = event
            }
        }

        // Trigger initial health sync
        refreshHealthData()
        
        // Generate initial advice once we have some data context
        viewModelScope.launch {
            delay(1000) // Give a moment for initial repo fetches
            generateSystemAdvice()
            refreshSnapshotSaying()
        }

        viewModelScope.launch {
            benchmarkRepository.populateBenchmarksFromCsv()
        }

        viewModelScope.launch {
            userCharacter.collect { character ->
                if (character != null && character.netrunnerName.isNullOrBlank()) {
                    generateDefaultNetrunnerName()
                }
            }
        }
    }

    private fun loadDashboard() {
        viewModelScope.launch {
            combine(
                userStoryRepository.getMainStory(),
                ascensionRepository.getAllDirectives(),
                ascensionRepository.getActiveMissions(),
                ascensionRepository.getAllRecurringTasks(),
                bioAgePredictor.lastResultFlow,
                habitMetricDao.getTotalCompletedDays(),
                _dopamineEvent,
                specialRepository.getAllSpecialAttributes(),
                identityCoordinator.identity,
                ascensionRepository.getCompletionsInRange(Instant.now().minus(90, ChronoUnit.DAYS)),
                workoutRepository.getAllSessions(),
                workoutRepository.getUserProfile("default_user"),
                workoutRepository.getAllRoutines()
            ) { array ->
                val story = array[0] as com.neon.ascent.domain.model.UserStory
                val directives = array[1] as List<AscensionDirective>
                val missions = array[2] as List<AscensionMission>
                val dailyTasks = array[3] as List<AscensionTask>
                val bioAge = array[4] as com.neon.ascent.model.BioAgeResult?
                val totalCompletedDays = array[5] as Int
                val dopamine = array[6] as com.neon.ascent.core.common.DopamineEvent?
                val specialAttrs = array[7] as List<com.neon.ascent.core.domain.model.SpecialAttribute>
                val identity = array[8] as com.neon.ascent.core.common.OperatorIdentity
                val quarterlyCompletions = array[9] as List<AscensionTaskCompletion>
                val sessions = array[10] as List<com.neon.ascent.core.domain.workout.models.WorkoutSession>
                val userProfile = array[11] as com.neon.ascent.core.domain.workout.models.UserWorkoutProfile?
                val routines = (array[12] as? List<*>)?.filterIsInstance<com.neon.ascent.core.domain.workout.models.WorkoutRoutine>() ?: emptyList()

                // Calculate total XP this quarter
                val totalXpThisQuarter = quarterlyCompletions.sumOf { completion ->
                    dailyTasks.find { it.id == completion.taskId }?.xpValue?.toLong() ?: 0L
                }

                // Determine top attribute for identity resonance
                val topAttr = specialAttrs.maxByOrNull { it.currentValue }?.type?.name
                identityCoordinator.updateIdentity(topAttr, totalCompletedDays)

                // Map completions to titles for micro-logs
                val recentLogMessages = quarterlyCompletions.takeLast(5).mapNotNull { completion ->
                    dailyTasks.find { it.id == completion.taskId }?.title?.let { "SYNC_SUCCESS // $it" }
                }

                val lore = if (story.cyberLore.isNotBlank()) {
                    story.cyberLore
                } else if (story.bio.isNotBlank()) {
                    "Your cyber lore is being synthesized..."
                } else {
                    "Your cyber lore is still being written..."
                }

                val today = LocalDate.now()
                val zone = ZoneId.systemDefault()
                val startOfWeek = today.with(TemporalAdjusters.previousOrSame(DayOfWeek.MONDAY)).atStartOfDay(zone).toInstant()
                val sessionsThisWeekCount = sessions.count { !it.date.isBefore(startOfWeek) }

                val scheduledCount = userProfile?.scheduledDays?.takeIf { it.isNotEmpty() }?.size ?: 3
                val isWeeklyTargetMet = sessionsThisWeekCount >= scheduledCount

                val rotationMode = workoutPreferencesDataStore.cyberCrappRotationMode.first()
                val nextRoutine = com.neon.ascent.core.domain.workout.rules.WorkoutRotationResolver.resolveNextRoutine(sessions, routines, com.neon.ascent.core.domain.workout.models.WorkoutProtocol.CYBER_CRAPP, rotationMode)
                val routineTitle = "TRAINING SESSION: ${(nextRoutine?.name ?: "GENERAL").uppercase()}"

                val scheduledToday = userProfile?.scheduledDays?.find { DayOfWeek.of(it.dayOfWeek) == today.dayOfWeek }
                val completedToday = sessions.any { it.date.atZone(zone).toLocalDate() == today }

                var workoutTask = dailyTasks.find { it.tags.contains("workout_session") }

                val pulsesList = mutableListOf<AscensionTask>()

                if (scheduledToday != null && !completedToday && !isWeeklyTargetMet) {
                    if (workoutTask == null) {
                        workoutTask = AscensionTask(
                            id = "workout_session_today",
                            parentId = null,
                            title = routineTitle,
                            description = "Sync with ${nextRoutine?.name ?: "scheduled workout"}.",
                            type = AscensionTaskType.RECURRING,
                            recurrence = RecurrenceV3(
                                type = RecurrenceTypeV3.DAYS_OF_WEEK,
                                daysOfWeek = setOf(today.dayOfWeek)
                            ),
                            timeWindows = listOf(scheduledToday.time),
                            reminderEnabled = true,
                            xpValue = 25,
                            tags = listOf("workout_session", "routine_${nextRoutine?.id ?: "default"}")
                        )
                    } else {
                        workoutTask = workoutTask.copy(
                            title = routineTitle,
                            timeWindows = if (workoutTask.timeWindows.isEmpty()) listOf(scheduledToday.time) else workoutTask.timeWindows
                        )
                    }
                    pulsesList.add(workoutTask)
                }

                dailyTasks.forEach { task ->
                    if (task.tags.contains("workout_session")) {
                        return@forEach
                    }
                    val recurrence = task.recurrence ?: run {
                        pulsesList.add(task)
                        return@forEach
                    }
                    val matchesDay = when (recurrence.type) {
                        RecurrenceTypeV3.DAILY -> true
                        RecurrenceTypeV3.WEEKDAYS -> today.dayOfWeek.value in 1..5
                        RecurrenceTypeV3.DAYS_OF_WEEK -> recurrence.daysOfWeek.contains(today.dayOfWeek)
                        else -> true
                    }
                    if (matchesDay) {
                        val completedInstant = task.lastCompleted
                        val isCompletedToday = completedInstant != null && completedInstant.atZone(zone).toLocalDate() == today
                        if (!isCompletedToday) {
                            pulsesList.add(task)
                        }
                    }
                }

                val pulsesToday = pulsesList.distinctBy { it.id }

                DashboardUiState(
                    userStory = story,
                    cyberLoreSnippet = lore.take(180) + if (lore.length > 180) "..." else "",
                    operationalDirectives = directives,
                    activeMissions = missions,
                    todayPulses = pulsesToday,
                    terminalFeed = emptyList(), // Now handled by BiohackingViewModel
                    bioAgeResult = bioAge,
                    totalHabitDays = totalCompletedDays,
                    totalXpThisQuarter = totalXpThisQuarter,
                    isLoading = false,
                    dopamineEvent = dopamine,
                    identity = identity,
                    recentLogMessages = recentLogMessages.ifEmpty { listOf("NEURAL_LINK_STABLE", "SYNC_RATIO: 98.4%") }
                )
            }.collect { state ->
                _uiState.update { current ->
                    state.copy(
                        terminalInput = current.terminalInput,
                        terminalMessages = current.terminalMessages,
                        isTerminalProcessing = current.isTerminalProcessing,
                        aiEngineTelemetry = current.aiEngineTelemetry
                    )
                }
            }
        }
    }

    fun suggestNewGoals() {
        viewModelScope.launch {
            val newGoals = suggestGoalsUseCase.suggestGoals()
            newGoals.forEach { goalRepository.createGoal(it) }
        }
    }

    fun generateTodaysTasks() {
        viewModelScope.launch {
            val tasks = generateDailyTasksUseCase.generateTodaysTasks()
            tasks.forEach { taskRepository.createTask(it) }
        }
    }

    fun completePulse(taskId: String) {
        viewModelScope.launch {
            val pulse = uiState.value.todayPulses.find { it.id == taskId }
            if (pulse != null) {
                ascensionRepository.completeTask(pulse, null, null, null)
                
                logSystemEvent("SYNC_SUCCESS // ${pulse.title}")

                // Increment SPECIAL stats if linked
                pulse.linkedAttributes.forEach { attrType ->
                    val currentAttr = specialRepository.getSpecialAttribute(attrType).first()
                    currentAttr?.let {
                        val updated = it.copy(totalXp = it.totalXp + pulse.xpValue)
                        specialRepository.updateSpecialAttribute(updated)
                    }
                }

                // Store in Memory Palace
                memoryPalaceManager.storeMemory(
                    wing = "PULSES",
                    room = "COMPLETIONS",
                    content = "Synchronized pulse: ${pulse.title}. Objective: ${pulse.description}",
                    importance = 0.4f
                )

                // Ingest as Action Event for Insight Projection
                insightDao.insertActionEvent(
                    ActionEventEntity(
                        timestamp = java.time.Instant.now(),
                        actionType = "PULSE_COMPLETION",
                        content = pulse.title,
                        metadata = mapOf("pulseId" to pulse.id)
                    )
                )
                insightProcessor.processProjections()

                // Trigger Dopamine Menu
                if (pulse.type == AscensionTaskType.RECURRING) {
                    dopamineCoordinator.triggerSync(xp = pulse.xpValue)
                } else {
                    dopamineCoordinator.triggerSubtle(xp = pulse.xpValue)
                }
            }
        }
    }

    fun logSystemEvent(message: String) {
        _uiState.update { current ->
            current.copy(
                recentLogMessages = (listOf(message.uppercase()) + current.recentLogMessages).take(10)
            )
        }
    }

    fun clearDopamineEvent() {
        _dopamineEvent.value = null
    }

    private fun seedSayingsIfEmpty() {
        viewModelScope.launch {
            sayingsRepository.syncUserSayingsFromDatabase()
        }
    }

    private fun generateTickerMessages(character: UserCharacter?, weather: WeatherState): List<String> {
        val messages = mutableListOf<String>()
        character?.let {
            messages.add("SUBJECT: ${it.name.uppercase()} // ARCHETYPE: ${it.archetype ?: "UNKNOWN"}")
            messages.add("LEVEL ${it.level} OPERATIVE DETECTED IN SECTOR 7")
            val mbti = it.mbti
            if (mbti != null) messages.add("NEURAL_PATTERN: $mbti // SYNC_RATIO: 98.4%")
            val alignment = it.alignment
            if (alignment != null) messages.add("MORAL_ALIGNMENT: ${alignment.uppercase()}")
        }
        val weatherStatus = if (weather.isRaining) "ACID_RAIN_WARNING" else "ATMOSPHERE_STABLE"
        messages.add("LOCAL_CONDITIONS: ${weather.temperature}°${weather.unitSymbol} // $weatherStatus")
        messages.add("MARKET_TICKER: \$SOL +4.2% // \$ETH -1.5% // \$EURODOLLAR STABLE")
        messages.add("MISSION_LOG: 'NEURAL_BREACH' SUCCESSFUL // REWARD: 5000 ED")
        messages.add("ALERT: ARASAKA_SECURITY_LEVEL_INCREASED_IN_WATSON")
        messages.add("STOCK: KANGA_BIOTECH (KBT) UP 12% AFTER NEURAL_LINK_BREAKTHROUGH")
        return messages
    }

    private fun generateSystemAdvice() {
        viewModelScope.launch {
            // First priority: Real Socratic Insights from the processor
            val latestInsight = socraticInsight.value
            if (latestInsight != null) {
                _systemAdvice.value = latestInsight.content
                return@launch
            }

            // Fallback: Generate one-off advice
            val live = healthState.value
            val deep = deepMetrics.value
            val steps = live?.heartRate ?: 0 // Temporary mapping
            val hr = live?.heartRate ?: 0
            val charge = deep?.sanctumResult?.score ?: 100
            val weather = if (weatherState.value.isRaining) "Acid Rain" else "Clear"
            val archetype = userCharacter.value?.archetype ?: "Unknown"

            val contextData = """
                - HEART_RATE: $hr
                - SANCTUM_CHARGE: $charge
                - ATMOSPHERE: $weather
                - ARCHETYPE: $archetype
            """.trimIndent()
            
            // Fetch relevant Palace memories for the system advice
            val memories = memoryPalaceManager.fetchContext("Current state and recent missions", limit = 3)
            val context = "BIO_METRICS:\n$contextData\n\nNEURAL_MEMORIES:\n$memories"

            val prompt = AiPersona.getSocratesPrompt(context) + "\nTask: Generate one short, cryptic advice (max 12 words). OUTPUT:"
            
            val result = aiProvider.generateContent(prompt)
            if (result.startsWith("ERROR:")) {
                _systemAdvice.value = getRandomSayingFromDb()
            } else {
                // Defensive cleaning to handle small model hallucinations or prompt echoing
                val cleaned = result
                    .substringAfter("OUTPUT:")
                    .substringBefore("\n")
                    .replace("\"", "")
                    .trim()
                
                if (cleaned.isNotEmpty() && !cleaned.contains("STEPS:") && !cleaned.contains("HR:")) {
                    _systemAdvice.value = cleaned
                } else {
                    // Fallback to first line if tags weren't followed perfectly
                    val firstLine = result.split("\n").firstOrNull { it.isNotBlank() && !it.contains(":") }
                    _systemAdvice.value = firstLine?.trim() ?: getRandomSayingFromDb()
                }
            }
        }
    }

    fun refreshSnapshotSaying(flavor: String? = null) {
        viewModelScope.launch {
            val archetype = userCharacter.value?.archetype ?: "Unknown"
            val prompt = """
                Generate a short, cool cyberpunk saying (max 10 words) for a character snapshot.
                Flavor: ${flavor ?: "RANDOM_STREET_WISDOM"}
                Archetype: $archetype
                OUTPUT:
            """.trimIndent()
            
            val result = aiProvider.generateContent(prompt)
            if (result.startsWith("ERROR:")) {
                _snapshotSaying.value = getRandomSayingFromDb()
            } else {
                val cleaned = result
                    .substringAfter("OUTPUT:")
                    .substringBefore("\n")
                    .replace("\"", "")
                    .trim()
                
                _snapshotSaying.value = if (cleaned.isNotEmpty()) cleaned else result.split("\n").first().trim()
            }
        }
    }

    private suspend fun getRandomSayingFromDb(): String {
        val sayings = sayingsRepository.getAllSayings().first()
        return if (sayings.isNotEmpty()) {
            val total = sayings.sumOf { it.engagementScore }
            var rand = Random.nextInt(total + 1)
            var selected = sayings.first().text
            for (saying in sayings) {
                rand -= saying.engagementScore
                if (rand <= 0) {
                    selected = saying.text
                    break
                }
            }
            selected
        } else {
            "NEURAL_LINK_STABLE // STAY_VIGILANT"
        }
    }

    @SuppressLint("MissingPermission")
    fun fetchRealWeather() {
        viewModelScope.launch {
            try {
                val location: Location? = fusedLocationClient.getCurrentLocation(Priority.PRIORITY_BALANCED_POWER_ACCURACY, null).await()
                if (location != null) {
                    val realWeather = weatherRepository.getWeatherData(location.latitude, location.longitude)
                    _weatherState.value = realWeather
                } else {
                    updateAtmosphereSimulated()
                }
            } catch (e: Exception) {
                // If real fetch fails, ensure we have at least simulated data that respects units
                updateAtmosphereSimulated()
            }
        }
    }

    private fun updateAtmosphereSimulated() {
        val now = LocalTime.now()
        val isNight = now.hour < 6 || now.hour > 19
        val useFahrenheit = Locale.getDefault().country == "US"
        
        // Provide more realistic defaults if fetch fails or hasn't run yet
        _weatherState.value = WeatherState(
            isRaining = false,
            isNight = isNight,
            temperature = if (useFahrenheit) {
                if (isNight) 65 else 78
            } else {
                if (isNight) 18 else 26
            }
        )
    }

    fun updateNetrunnerName(newName: String) {
        viewModelScope.launch {
            userCharacter.value?.let {
                characterRepository.saveCharacter(it.copy(netrunnerName = newName))
            }
        }
    }

    private fun generateDefaultNetrunnerName() {
        val prefixes = listOf("GHOST", "NEON", "SILVER", "VOID", "CYBER", "COBALT", "VECTOR", "STATIC")
        val suffixes = listOf("STRIKER", "RUNNER", "GHOST", "BLADE", "PHANTOM", "SHADOW", "PULSE", "BREACH")
        val randomId = (100..999).random()
        val generatedName = "${prefixes.random()}_${suffixes.random()}_$randomId"
        
        updateNetrunnerName(generatedName)
    }

    fun refreshHealthData() {
        viewModelScope.launch {
            // Trigger the integrated sync use case (Health Connect + S.P.E.C.I.A.L. update)
            healthSyncUseCase()
            
            // Also fetch deep metrics (Garmin + Body Battery etc)
            val deep = uplinkManager.fetchAllDeepMetrics()
            
            // Mine into Memory Palace
            memoryPalaceManager.mineBiometrics(deep)
        }
    }

    fun updateTerminalInput(text: String) {
        _uiState.update { it.copy(terminalInput = text) }
    }

    fun sendTerminalMessage() {
        val input = _uiState.value.terminalInput
        if (input.isBlank() || _uiState.value.isTerminalProcessing) return

        viewModelScope.launch {
            val userMsg = TerminalMessage(input, isFromUser = true)
            _uiState.update { state ->
                state.copy(
                    terminalMessages = state.terminalMessages + userMsg,
                    terminalInput = "",
                    isTerminalProcessing = true
                )
            }

            try {
                // Fetch Memory Palace Context
                val palaceContext = memoryPalaceManager.fetchContext(input)
                
                val context = "Memory Palace Fragments:\n$palaceContext\n\n" +
                    "Conversation history: " + _uiState.value.terminalMessages.takeLast(5).joinToString { if(it.isFromUser) "Runner: ${it.text}" else "CYBR-TES: ${it.text}" }
                
                val prompt = AiPersona.getSocratesPrompt(context) + "\nRunner: $input\nRespond as CYBR-TES."
                
                val response = aiProvider.generateContent(prompt)
                val cleanedResponse = response.substringAfter("CYBR-TES:").trim()
                val aiMsg = TerminalMessage(cleanedResponse, isFromUser = false)
                
                _uiState.update { state ->
                    state.copy(
                        terminalMessages = state.terminalMessages + aiMsg,
                        isTerminalProcessing = false
                    )
                }

                // Log to Palace
                memoryPalaceManager.logDialogue(input, cleanedResponse)
            } catch (e: Exception) {
                val errorMsg = TerminalMessage("ERROR // LINK_INTERRUPTED. Cyber Tes connection timed out.", isFromUser = false)
                _uiState.update { state ->
                    state.copy(
                        terminalMessages = state.terminalMessages + errorMsg,
                        isTerminalProcessing = false
                    )
                }
            }
        }
    }

    fun updateChessElo(newElo: Int) {
        viewModelScope.launch {
            userCharacter.value?.let {
                characterRepository.saveCharacter(it.copy(chessElo = newElo))
            }
        }
    }

    fun dismissAltarNudge() {
        viewModelScope.launch {
            val todayStr = LocalDate.now().toString()
            briefPrefs.dismissAltarNudgeForDate(todayStr)
        }
    }
}
