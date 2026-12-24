package com.neon.ascent.feature.codex.ui

import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import kotlinx.coroutines.Job
import com.neon.ascent.core.data.datastore.HealthPreferencesDataStore
import com.neon.ascent.core.data.datastore.WorkoutPreferencesDataStore
import com.neon.ascent.core.data.local.dao.DailyVitalRollupDao
import com.neon.ascent.core.data.local.dao.BodySampleDao
import com.neon.ascent.core.data.local.entity.BodySampleEntity
import com.neon.ascent.core.data.local.entity.DailyVitalRollupEntity
import com.neon.ascent.core.domain.health.HealthManager
import com.neon.ascent.core.domain.repository.WorkoutRepository
import com.neon.ascent.core.data.local.dao.InsightDao
import com.neon.ascent.core.data.repository.RitesRepository
import com.neon.ascent.core.domain.codex.models.BiomarkerKeys
import com.neon.ascent.core.domain.codex.models.BiomarkerSample
import com.neon.ascent.core.domain.codex.models.BiomarkerStatus
import com.neon.ascent.core.domain.glucose.GlucoseAccountRepository
import com.neon.ascent.core.domain.glucose.GlucoseRepository
import com.neon.ascent.core.domain.glucose.GlucoseSubject
import com.neon.ascent.core.domain.repository.BiomarkerRepository
import com.neon.ascent.core.domain.workout.models.Exercise
import com.neon.ascent.core.domain.workout.models.ExerciseAccomplishments
import com.neon.ascent.core.domain.workout.models.RecoveryScore
import com.neon.ascent.core.domain.workout.models.SessionSource
import com.neon.ascent.core.domain.workout.models.SetType
import com.neon.ascent.core.domain.workout.models.UserWorkoutProfile
import com.neon.ascent.core.domain.workout.models.WorkoutLog
import com.neon.ascent.core.domain.workout.models.MuscleMapSnapshot
import com.neon.ascent.core.domain.workout.models.SetLog
import com.neon.ascent.core.domain.workout.models.StrengthCurveSeries
import com.neon.ascent.core.domain.workout.importer.StrengthCurveSourceFilter
import com.neon.ascent.core.domain.workout.rules.CyberCrappRules
import com.neon.ascent.core.domain.workout.rules.ProgressionCalculator
import com.neon.ascent.core.domain.workout.rules.StrengthCurveCalculator
import com.neon.ascent.core.domain.backup.models.BackupScope
import com.neon.ascent.core.domain.character.repository.CharacterRepository
import com.neon.ascent.core.domain.repository.FullDataBackupRepository
import com.neon.ascent.core.domain.repository.MeasurementUnitRepository
import com.neon.ascent.core.domain.workout.models.MovementType
import com.neon.ascent.core.domain.workout.models.Implement
import com.neon.ascent.core.domain.workout.models.ProtocolDayType
import com.neon.ascent.core.domain.workout.models.UnitSystem
import com.neon.ascent.core.domain.goals.models.AscensionDirective
import com.neon.ascent.core.domain.goals.models.AscensionDirectiveComparator
import com.neon.ascent.core.domain.goals.models.PriorityTier
import com.neon.ascent.core.domain.repository.AscensionRepository
import com.neon.ascent.core.domain.labs.models.Diet
import com.neon.ascent.core.domain.labs.models.DietOverrides
import com.neon.ascent.core.domain.labs.models.LabsFocus
import com.neon.ascent.core.domain.labs.models.Supplement
import com.neon.ascent.core.domain.labs.models.SupplementOverride
import com.neon.ascent.core.domain.labs.models.BiohackingProtocol
import com.neon.ascent.core.domain.labs.models.BiohackingProtocolOverride
import com.neon.ascent.core.domain.repository.DietRepository
import com.neon.ascent.core.domain.repository.SupplementRepository
import com.neon.ascent.core.domain.repository.BiohackingProtocolRepository
import com.neon.ascent.core.domain.repository.LabsFocusRepository
import dagger.hilt.android.lifecycle.HiltViewModel
import dagger.hilt.android.qualifiers.ApplicationContext
import android.content.Context
import org.json.JSONObject
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.channels.BufferOverflow
import kotlinx.coroutines.flow.*
import kotlinx.coroutines.launch
import java.time.Instant
import java.time.LocalDate
import java.util.Locale
import java.time.LocalTime
import java.time.ZoneId
import java.time.format.DateTimeFormatter
import java.time.temporal.ChronoUnit
import java.time.temporal.TemporalAdjusters
import javax.inject.Inject

enum class CodexWing {
    OPS_LOG, VITALS, STACK, CHRONICLE
}

enum class CodexOpsLogSubPanel(val label: String) {
    OVERVIEW("ARCHIVE"),
    MUSCLE_MAP("MUSCLE_MAP")
}

enum class CodexStackSubPanel(val label: String) {
    SERUM("SERUM"),
    DIET("DIET"),
    PROTOCOLS("PROTOCOLS"),
    SUPPLEMENTS("SUPPLEMENTS")
}

enum class CodexPeriod(val label: String, val days: Int?) {
    SEVEN_DAYS("7D", 7),
    THIRTY_DAYS("30D", 30),
    NINETY_DAYS("90D", 90),
    YTD("YTD", null),
    ALL("ALL", null)
}

data class CodexUiState(
    val activeWing: CodexWing = CodexWing.OPS_LOG,
    val activeOpsLogSubPanel: CodexOpsLogSubPanel = CodexOpsLogSubPanel.OVERVIEW,
    val activeStackSubPanel: CodexStackSubPanel = CodexStackSubPanel.SERUM,
    val selectedPeriod: CodexPeriod = CodexPeriod.THIRTY_DAYS,
    val sessionCount: Int = 0,
    val weekCount: Int = 0,
    val monthCount: Int = 0,
    val yearCount: Int = 0,
    val totalVolume: Long = 0,
    val streak: Int = 0,
    val sessionSummaries: List<SessionSummary> = emptyList(),
    val selectedSessionId: String? = null,
    val selectedSessionDetail: Pair<com.neon.ascent.core.domain.workout.models.WorkoutSession, List<Pair<com.neon.ascent.core.domain.workout.models.WorkoutLog, List<com.neon.ascent.core.domain.workout.models.SetLog>>>>? = null,
    val prs: List<PrDisplayData> = emptyList(),
    val muscleFrequency: Map<String, Int> = emptyMap(),
    val hitRate: Float = 0f,
    val isLoading: Boolean = false,
    
    // Vitals State
    val vitalsGroup: VitalsGroup = VitalsGroup.BODY,
    val vitalsType: VitalsType = VitalsType.BLOOD_PRESSURE,
    val vitalsData: List<VitalsPoint> = emptyList(),
    val sleepDualPoints: List<DualVitalsPoint> = emptyList(),
    val hrvNightPoints: List<VitalsPoint> = emptyList(),
    val chargePoints: List<VitalsPoint> = emptyList(),
    val hrLoadPoints: List<VitalsPoint> = emptyList(),
    val rhrPoints: List<VitalsPoint> = emptyList(),
    val hrvDayPoints: List<VitalsPoint> = emptyList(),
    val stepsPoints: List<VitalsPoint> = emptyList(),
    val kcalTotalPoints: List<VitalsPoint> = emptyList(),
    val kcalEatenPoints: List<VitalsPoint> = emptyList(),
    val bpDualPoints: List<DualVitalsPoint> = emptyList(),
    val glucoseSubjects: List<GlucoseSubject> = listOf(GlucoseSubject.self()),
    val selectedGlucoseSubjectId: String = GlucoseSubject.SELF_SUBJECT_ID,
    val glucoseArchive: GlucoseCodexArchiveState = GlucoseCodexArchiveState(),
    val glucosePoints: List<VitalsPoint> = emptyList(),
    val bodyEntries: List<BodyEntryItem> = emptyList(),
    val selectedBpPosition: String = "SITTING", // "SITTING" or "STANDING"
    val bodyPartMeasurements: List<BodyPartMeasurementSection> = emptyList(),
    val hasNutritionPermission: Boolean = true,
    val availableBfMethods: List<String> = emptyList(),
    val selectedBfMethod: String? = null,
    val fuelHistory: List<com.neon.ascent.core.domain.workout.models.FuelSnapshot> = emptyList(),
    val latestInsight: String? = null,
    val recoveryScore: RecoveryScore? = null,
    val ritesState: RitesAggregateState = RitesAggregateState(),
    val strengthBoard: StrengthBoardState = StrengthBoardState(),
    val stallItems: List<StallItem> = emptyList(),

    // Serum State
    val latestBiomarkers: List<BiomarkerStatus> = emptyList(),
    val selectedMarkerKey: String? = null,
    val selectedMarkerHistory: List<BiomarkerSample> = emptyList(),

    // Dossier State
    val selectedExerciseId: String? = null,
    val dossier: ExerciseDossier? = null,
    val exerciseSearchQuery: String = "",
    val availableExercises: List<Exercise> = emptyList(),
    val periodExerciseIds: Set<String> = emptySet(),
    val userProfile: UserWorkoutProfile? = null,
    val unitSystem: UnitSystem = UnitSystem.IMPERIAL,
    val activeDirectives: List<AscensionDirective> = emptyList(),
    val showDensityBanner: Boolean = false,
    val densityNoteMessage: String? = null,

    // Diet Archive State
    val allDiets: List<Diet> = emptyList(),
    val selectedOutcomeDomainFilter: String = "ALL",
    val activeDiet: Diet? = null,
    val dietOverrides: DietOverrides = DietOverrides(),
    val selectedDietDetail: Diet? = null,

    // Supplement Archive State
    val allSupplements: List<Supplement> = emptyList(),
    val activeSupplementStack: List<Supplement> = emptyList(),
    val supplementOverrides: Map<String, SupplementOverride> = emptyMap(),
    val selectedSupplementOutcomeDomainFilter: String = "ALL",
    val supplementSearchQuery: String = "",
    val selectedSupplementDetail: Supplement? = null,

    // Biohacking Protocol Archive State
    val allProtocols: List<BiohackingProtocol> = emptyList(),
    val activeProtocols: List<BiohackingProtocol> = emptyList(),
    val protocolOverrides: Map<String, BiohackingProtocolOverride> = emptyMap(),
    val selectedProtocolOutcomeDomainFilter: String = "ALL",
    val selectedProtocolDetail: BiohackingProtocol? = null,

    // Labs Focus Lens
    val labsFocus: LabsFocus = LabsFocus(),

    // Strength curve source priority when both NATIVE and HEAVY exist on the same day
    val preferNativeOverHeavy: Boolean = true,
    val strengthCurveRepCap: Int? = StrengthCurveCalculator.DEFAULT_REP_CAP,
    val majorLiftStrengthCurves: List<StrengthCurveSeries> = emptyList(),
    val muscleMapSnapshot: MuscleMapSnapshot? = null,
    val isStrengthBoardExpanded: Boolean = true,
    val isStrengthCurvesExpanded: Boolean = true
) {
    val isImperial: Boolean
        get() = unitSystem == UnitSystem.IMPERIAL

    val selectedGlucoseSubject: GlucoseSubject
        get() = resolveSelectedGlucoseSubject(glucoseSubjects, selectedGlucoseSubjectId)
}

enum class VitalsGroup(val label: String) {
    BODY("BODY"),
    SLEEP("SLEEP"),
    TANK("TANK"),
    HEART("HEART"),
    GLUCOSE("GLUCOSE"),
    MOVE("MOVE"),
    FUEL("FUEL"),
    DIET("DIET"),
    SUPPLEMENTS("SUPP"),
    PROTO("PROTO"),
    RITES("RITES")
}

enum class VitalsType(val label: String, val rollupMetric: String) {
    SANCTUM("SANCTUM", "SANCTUM"),
    STEPS("STEPS", "STEPS"),
    RHR("RHR", "RHR"),
    HRV("HRV", "HRV_RMSSD"),
    HRV_NIGHT("HRV_NIGHT", "HRV_NIGHT"),
    HR_LOAD("HR_LOAD", "HR_LOAD_MIN"),
    SLEEP_MIN("SLEEP", "SLEEP_MIN"),
    KCAL_TOTAL("KCAL_TOTAL", "KCAL_TOTAL"),
    KCAL_EATEN("KCAL_EATEN", "KCAL_EATEN"),
    GLUCOSE("GLUCOSE", "GLUCOSE"),
    WEIGHT("WEIGHT", "WEIGHT"),
    BF_PCT("BF_PCT", "BF_PCT"),
    BODY_MEASUREMENTS("BODY_MEASUREMENTS", "TAPE_WAIST_NAVEL"),
    BLOOD_PRESSURE("BLOOD_PRESSURE", "BP_SYS_SIT")
}

data class BodyPartMeasurementSection(
    val siteKey: String,
    val displayName: String,
    val data: List<VitalsPoint>
)

data class DualVitalsPoint(
    val date: LocalDate,
    val primaryValue: Double,
    val secondaryValue: Double
)

data class BodyEntryItem(
    val id: String,
    val date: LocalDate,
    val timeStr: String,
    val primaryValue: Double,
    val secondaryValue: Double? = null,
    val displayValue: String,
    val subtitle: String? = null
)

data class VitalsPoint(
    val date: LocalDate,
    val value: Double
)

data class RiteDayDot(
    val date: LocalDate,
    val isDone: Boolean
)

data class RiteKindSummary(
    val kind: String, // PRAYER, SIT, KEGEL
    val daysDone: Int,
    val sessionCount: Int,
    val totalMinutes: Int,
    val dayDots: List<RiteDayDot>
)

data class RitesAggregateState(
    val prayerSummary: RiteKindSummary = RiteKindSummary("PRAYER", 0, 0, 0, emptyList()),
    val sitSummary: RiteKindSummary = RiteKindSummary("SIT", 0, 0, 0, emptyList()),
    val kegelSummary: RiteKindSummary = RiteKindSummary("KEGEL", 0, 0, 0, emptyList()),
    val prayerStreak: Int = 0
)

enum class StrengthTier(val displayName: String) {
    UNRATED("UNRATED"),
    NOVICE("NOVICE"),
    INTERMEDIATE("INTERMEDIATE"),
    ADVANCED("ADVANCED"),
    WORLD_CLASS("WORLD CLASS"),
    LEGENDARY("LEGENDARY")
}

data class StrengthPillarRow(
    val pillarKey: String,
    val pillarName: String,
    val exerciseName: String?,
    val e1rmLbs: Float,
    val bwRatio: Float,
    val tier: StrengthTier,
    val nextTierName: String?,
    val progressToNextTier: Float,
    val nextTierWeightLbs: Float = 0f,
    val nextTierAddedWeightLbs: Float? = null,
    val currentTierWeightLbs: Float = 0f,
    val bestSetSummary: String?,
    val isUnrated: Boolean
)

data class StrengthBoardState(
    val rows: List<StrengthPillarRow> = emptyList(),
    val bodyWeightKg: Double = 75.0,
    val userSex: String = "MALE",
    val showProgressPercentage: Boolean = true
)

data class StallItem(
    val exerciseId: String,
    val exerciseName: String,
    val currentWeightLbs: Float,
    val consecutiveMisses: Int,
    val lastDateStr: String,
    val familyName: String,
    val swapSuggestion: String
)

data class SessionSummary(
    val id: String = "",
    val date: LocalDate,
    val isDeload: Boolean,
    val volume: Long = 0,
    val protocol: com.neon.ascent.core.domain.workout.models.WorkoutProtocol? = null,
    val primaryAugmentName: String? = null,
    val dayType: ProtocolDayType? = null,
    val durationSeconds: Long = 0,
    val sessionRpe: Int? = null,
    val jointHealth: Int? = null,
    val notes: String? = null,
    val source: SessionSource = SessionSource.NATIVE
) {
    val sessionId: String get() = id
}

data class ExerciseDossier(
    val exercise: Exercise,
    val accomplishments: ExerciseAccomplishments?,
    val sessions: List<DossierSession>,
    val weightSeries: List<StepPoint>,
    val widowmakerSeries: List<StepPoint> = emptyList(),
    val repRange: com.neon.ascent.core.domain.workout.rules.RepRange,
    val nextIncrementCopy: String? = null,
    val isStalled: Boolean = false,
    val weeklyVelocityLbs: Float = 0f,
    val targetWeightLbs: Float = 0f,
    val predictedTargetDate: LocalDate? = null,
    val predictionConfidenceText: String? = null,
    val e1rmSeries: StrengthCurveSeries? = null
)

data class DossierSession(
    val date: LocalDate,
    val weight: Float,
    val displaySummary: String,
    val rir: Int?,
    val isWidowmaker: Boolean = false,
    val isDeload: Boolean = false,
    val source: SessionSource = SessionSource.NATIVE
)

data class StepPoint(
    val date: LocalDate,
    val value: Float,
    val reps: Int,
    val isDeload: Boolean = false
)

data class PrDisplayData(
    val exerciseId: String,
    val exerciseName: String,
    val heaviestWeight: Float,
    val heaviestWeightReps: Int,
    val heaviestWeightDate: Instant?,
    val bestClusterReps: Int,
    val bestClusterWeight: Float,
    val bestClusterDate: Instant?
)

@HiltViewModel
class CodexViewModel @Inject constructor(
    private val workoutRepository: WorkoutRepository,
    private val biomarkerRepository: BiomarkerRepository,
    private val rollupDao: DailyVitalRollupDao,
    private val bodySampleDao: BodySampleDao,
    private val dataStore: HealthPreferencesDataStore,
    private val workoutPreferencesDataStore: WorkoutPreferencesDataStore,
    private val insightDao: InsightDao,
    private val healthManager: HealthManager,
    private val fullDataBackupRepository: FullDataBackupRepository,
    private val ritesRepository: RitesRepository,
    private val characterRepository: CharacterRepository,
    measurementUnitRepository: MeasurementUnitRepository,
    private val ascensionRepository: AscensionRepository,
    private val dietRepository: DietRepository,
    private val supplementRepository: SupplementRepository,
    private val biohackingProtocolRepository: BiohackingProtocolRepository,
    private val labsFocusRepository: LabsFocusRepository,
    private val glucoseRepository: GlucoseRepository,
    private val glucoseAccountRepository: GlucoseAccountRepository,
    @ApplicationContext private val context: Context
) : ViewModel() {

    private val _uiState = MutableStateFlow(CodexUiState())
    val uiState: StateFlow<CodexUiState> = _uiState.asStateFlow()

    private val effectiveUnitSystemFlow: Flow<UnitSystem> = combine(
        measurementUnitRepository.explicitMeasurementUnit,
        characterRepository.getUserCharacter(),
        workoutRepository.getUserProfile("default_user")
    ) { explicitPrefUnit, character, profile ->
        resolveCodexUnitSystem(
            explicitPreferenceUnit = explicitPrefUnit,
            characterUnits = character?.units,
            workoutProfileUnitSystem = profile?.unitSystem
        )
    }.distinctUntilChanged()

    private val _repCapFlow = MutableStateFlow<Int?>(StrengthCurveCalculator.DEFAULT_REP_CAP)
    private var majorLiftCurvesJob: Job? = null
    private var muscleMapJob: Job? = null
    private var dossierJob: Job? = null
    private var glucoseHistoryJob: Job? = null
    private var activeGlucosePeriod: CodexPeriod? = null
    private var activeGlucoseSubjectId: String? = null
    private var hasExplicitGlucoseSubjectSelection: Boolean = false

    private val _exportJsonEvent = MutableSharedFlow<String>(
        replay = 1,
        extraBufferCapacity = 1,
        onBufferOverflow = BufferOverflow.DROP_OLDEST
    )
    val exportJsonEvent = _exportJsonEvent.asSharedFlow()

    init {
        viewModelScope.launch {
            combine(
                glucoseAccountRepository.observeAccounts(),
                glucoseRepository.observeSubjects()
            ) { accounts, observedSubjects ->
                resolveCodexGlucoseSubjects(
                    accounts = accounts,
                    archiveSubjects = observedSubjects
                )
            }.collect { subjects ->
                val previousSelection = _uiState.value.selectedGlucoseSubjectId
                val desiredSelection = if (hasExplicitGlucoseSubjectSelection) {
                    previousSelection
                } else {
                    null
                }
                val resolved = resolveSelectedGlucoseSubject(subjects, desiredSelection)
                _uiState.update { state ->
                    state.copy(
                        glucoseSubjects = subjects,
                        selectedGlucoseSubjectId = resolved.id
                    )
                }
                val currentState = _uiState.value
                if (currentState.vitalsGroup == VitalsGroup.GLUCOSE || currentState.vitalsType == VitalsType.GLUCOSE) {
                    if (activeGlucoseSubjectId != resolved.id || glucoseHistoryJob?.isActive != true) {
                        loadGlucoseHistory(currentState.selectedPeriod, resolved.id)
                    }
                }
            }
        }

        viewModelScope.launch {
            workoutPreferencesDataStore.preferNativeOverHeavy.collect { preferNative ->
                _uiState.update { it.copy(preferNativeOverHeavy = preferNative) }
            }
        }

        viewModelScope.launch {
            combine(
                dataStore.codexStrengthBoardExpanded,
                dataStore.codexStrengthCurvesExpanded
            ) { boardExpanded, curvesExpanded ->
                boardExpanded to curvesExpanded
            }.collect { (boardExpanded, curvesExpanded) ->
                _uiState.update {
                    it.copy(
                        isStrengthBoardExpanded = boardExpanded,
                        isStrengthCurvesExpanded = curvesExpanded
                    )
                }
            }
        }

        viewModelScope.launch {
            ascensionRepository.getActiveDirectives().collect { directives ->
                val sorted = directives.sortedWith(AscensionDirectiveComparator)
                val today = java.time.LocalDate.now()
                val horizon = today.plusDays(90)
                val nearTermCount = directives.count { 
                    val endDate = it.targetEndDate
                    endDate != null && !endDate.isAfter(horizon) 
                }
                val aTierCount = directives.count { it.priorityTier == PriorityTier.A }
                val isDense = (nearTermCount >= 4 || aTierCount >= 3)
                
                val noteMsg = if (isDense) {
                    "$nearTermCount near-term · $aTierCount A-tier. Review priority?"
                } else null

                _uiState.update { 
                    it.copy(
                        activeDirectives = sorted,
                        showDensityBanner = isDense,
                        densityNoteMessage = noteMsg
                    ) 
                }
            }
        }

        viewModelScope.launch {
            dietRepository.observeAll().collect { diets ->
                _uiState.update { it.copy(allDiets = diets) }
            }
        }

        viewModelScope.launch {
            dietRepository.observeActiveDiet().collect { active ->
                _uiState.update { it.copy(activeDiet = active) }
            }
        }

        viewModelScope.launch {
            dietRepository.observeOverrides().collect { overrides ->
                _uiState.update { it.copy(dietOverrides = overrides) }
            }
        }

        viewModelScope.launch {
            supplementRepository.observeAll().collect { supplements ->
                _uiState.update { it.copy(allSupplements = supplements) }
            }
        }

        viewModelScope.launch {
            supplementRepository.observeActiveStack().collect { stack ->
                _uiState.update { it.copy(activeSupplementStack = stack) }
            }
        }

        viewModelScope.launch {
            supplementRepository.observeOverrides().collect { overrides ->
                _uiState.update { it.copy(supplementOverrides = overrides) }
            }
        }

        viewModelScope.launch {
            biohackingProtocolRepository.observeAll().collect { protocols ->
                _uiState.update { it.copy(allProtocols = protocols) }
            }
        }

        viewModelScope.launch {
            biohackingProtocolRepository.observeActiveProtocols().collect { active ->
                _uiState.update { it.copy(activeProtocols = active) }
            }
        }

        viewModelScope.launch {
            biohackingProtocolRepository.observeOverrides().collect { overrides ->
                _uiState.update { it.copy(protocolOverrides = overrides) }
            }
        }

        viewModelScope.launch {
            labsFocusRepository.observeLabsFocus().collect { focus ->
                _uiState.update { it.copy(labsFocus = focus) }
            }
        }
        viewModelScope.launch {
            combine(
                dataStore.codexPeriod,
                dataStore.codexWing,
                dataStore.codexStackSubPanel,
                dataStore.codexLastExerciseId
            ) { periodName, wingName, subPanelName, lastExerciseId ->
                listOf(periodName, wingName, subPanelName, lastExerciseId)
            }.collect { params ->
                val periodName = params[0] as String
                val wingName = params[1] as String
                val subPanelName = params[2] as String
                val lastExerciseId = params[3] as String?

                val period = CodexPeriod.entries.find { 
                    it.name.equals(periodName, ignoreCase = true) || it.label.equals(periodName, ignoreCase = true) 
                } ?: CodexPeriod.THIRTY_DAYS
                val wing = when (wingName) {
                    "STACK" -> CodexWing.STACK
                    "SERUM" -> CodexWing.STACK
                    "OPS_LOG" -> CodexWing.OPS_LOG
                    "VITALS" -> CodexWing.VITALS
                    "CHRONICLE" -> CodexWing.CHRONICLE
                    else -> runCatching { CodexWing.valueOf(wingName) }.getOrDefault(CodexWing.OPS_LOG)
                }
                val subPanel = runCatching { CodexStackSubPanel.valueOf(subPanelName) }.getOrDefault(CodexStackSubPanel.SERUM)
                
                _uiState.update { it.copy(
                    selectedPeriod = period,
                    activeWing = wing,
                    activeStackSubPanel = if (wingName == "SERUM") CodexStackSubPanel.SERUM else subPanel,
                    selectedExerciseId = lastExerciseId
                ) }

                loadCodexData(period)
                loadMajorLiftStrengthCurves(period)
                loadMuscleMapSnapshot(period)
                loadVitalsData(period, _uiState.value.vitalsType)
                loadVitalsGroupData(period, _uiState.value.vitalsGroup)
                loadFuelHistory(period)
                if (lastExerciseId != null) {
                    loadDossier(lastExerciseId, period)
                } else {
                    dossierJob?.cancel()
                    _uiState.update { it.copy(dossier = null) }
                }
            }
        }
        ensureAccomplishmentsUpToDate()
        loadPrs()
        loadExercises()
        loadUserProfile()
        loadStrengthBoard()
        loadStallDossier()
        loadLatestInsight()
        loadRecoveryScore()
        loadSerumData()
    }

    private fun ensureAccomplishmentsUpToDate() {
        viewModelScope.launch {
            try {
                val version = workoutPreferencesDataStore.accomplishmentsRecomputeVersion.first()
                if (version < WorkoutPreferencesDataStore.CURRENT_ACCOMPLISHMENTS_RECOMPUTE_VERSION) {
                    workoutRepository.recomputeAllAccomplishments()
                    workoutPreferencesDataStore.setAccomplishmentsRecomputeVersion(
                        WorkoutPreferencesDataStore.CURRENT_ACCOMPLISHMENTS_RECOMPUTE_VERSION
                    )
                }
            } catch (_: Throwable) {
                // Non-fatal; existing persisted accomplishments remain intact
            }
        }
    }

    fun dismissDensityBanner() {
        _uiState.update { it.copy(showDensityBanner = false) }
    }

    private fun loadSerumData() {
        viewModelScope.launch {
            biomarkerRepository.getLatestPerMarker().collect { latestSamples ->
                val statuses = latestSamples.map { latest ->
                    biomarkerRepository.getSamplesForMarker(latest.markerKey).first().let { history ->
                        val previous = history.getOrNull(1)
                        BiomarkerStatus(
                            latest = latest,
                            previous = previous,
                            delta = if (previous != null) latest.value - previous.value else null,
                            history = history
                        )
                    }
                }
                _uiState.update { it.copy(latestBiomarkers = statuses) }
            }
        }
    }

    fun selectWing(wing: CodexWing) {
        viewModelScope.launch {
            dataStore.setCodexWing(wing.name)
        }
    }

    fun selectOpsLogSubPanel(subPanel: CodexOpsLogSubPanel) {
        _uiState.update { it.copy(activeOpsLogSubPanel = subPanel) }
    }

    fun selectStackSubPanel(subPanel: CodexStackSubPanel) {
        viewModelScope.launch {
            dataStore.setCodexStackSubPanel(subPanel.name)
        }
    }

    fun selectStackSubPanelAndWing(subPanel: CodexStackSubPanel) {
        viewModelScope.launch {
            dataStore.setCodexWing(CodexWing.STACK.name)
            dataStore.setCodexStackSubPanel(subPanel.name)
        }
    }

    fun selectPeriod(period: CodexPeriod) {
        viewModelScope.launch {
            dataStore.setCodexPeriod(period.name)
        }
    }

    fun selectMarker(markerKey: String?) {
        _uiState.update { it.copy(selectedMarkerKey = markerKey) }
        if (markerKey != null) {
            viewModelScope.launch {
                biomarkerRepository.getSamplesForMarker(markerKey).collect { history ->
                    _uiState.update { it.copy(selectedMarkerHistory = history) }
                }
            }
        }
    }

    fun exportLogs(scope: BackupScope = BackupScope()) {
        viewModelScope.launch {
            val json = fullDataBackupRepository.exportBackupJson(scope)
            _exportJsonEvent.emit(json)
        }
    }

    fun addBiomarkerSample(
        key: String,
        name: String,
        value: Double,
        unit: String,
        date: Instant,
        notes: String?,
        source: String = "MANUAL"
    ) {
        viewModelScope.launch {
            val sample = BiomarkerSample(
                id = java.util.UUID.randomUUID().toString(),
                markerKey = key,
                displayName = name,
                value = value,
                unit = unit,
                drawnAt = date,
                source = source.ifBlank { "MANUAL" },
                notes = notes
            )
            biomarkerRepository.saveSample(sample)
        }
    }

    fun deleteBiomarkerSample(id: String) {
        viewModelScope.launch {
            biomarkerRepository.deleteSample(id)
        }
    }

    fun selectExercise(exerciseId: String?) {
        viewModelScope.launch {
            dataStore.setCodexLastExerciseId(exerciseId)
        }
    }

    fun updateSearchQuery(query: String) {
        _uiState.update { it.copy(exerciseSearchQuery = query) }
    }

    fun selectVitalsGroup(group: VitalsGroup) {
        val nextType = when (group) {
            VitalsGroup.BODY -> {
                if (_uiState.value.vitalsType in listOf(VitalsType.BLOOD_PRESSURE, VitalsType.WEIGHT, VitalsType.BF_PCT, VitalsType.BODY_MEASUREMENTS)) {
                    _uiState.value.vitalsType
                } else {
                    VitalsType.BLOOD_PRESSURE
                }
            }
            VitalsGroup.SLEEP -> VitalsType.SLEEP_MIN
            VitalsGroup.TANK -> VitalsType.SANCTUM
            VitalsGroup.HEART -> VitalsType.RHR
            VitalsGroup.GLUCOSE -> VitalsType.GLUCOSE
            VitalsGroup.MOVE -> VitalsType.STEPS
            VitalsGroup.FUEL -> VitalsType.KCAL_EATEN
            VitalsGroup.DIET -> VitalsType.KCAL_EATEN
            VitalsGroup.SUPPLEMENTS -> VitalsType.SANCTUM
            VitalsGroup.PROTO -> VitalsType.SANCTUM
            VitalsGroup.RITES -> VitalsType.SANCTUM
        }
        _uiState.update { it.copy(vitalsGroup = group, vitalsType = nextType) }
        loadVitalsGroupData(_uiState.value.selectedPeriod, group)
        loadVitalsData(_uiState.value.selectedPeriod, nextType)
    }

    fun selectOutcomeDomainFilter(domain: String) {
        _uiState.update { it.copy(selectedOutcomeDomainFilter = domain) }
    }

    fun selectDietDetail(diet: Diet?) {
        _uiState.update { it.copy(selectedDietDetail = diet) }
    }

    fun setActiveDiet(dietId: String?) {
        viewModelScope.launch {
            dietRepository.setActiveDiet(dietId)
        }
    }

    fun updateDietOverrides(overrides: DietOverrides) {
        viewModelScope.launch {
            dietRepository.updateOverrides(overrides)
        }
    }

    fun selectSupplementOutcomeDomainFilter(domain: String) {
        _uiState.update { it.copy(selectedSupplementOutcomeDomainFilter = domain) }
    }

    fun selectSupplementSearchQuery(query: String) {
        _uiState.update { it.copy(supplementSearchQuery = query) }
    }

    fun selectSupplementDetail(supplement: Supplement?) {
        _uiState.update { it.copy(selectedSupplementDetail = supplement) }
    }

    fun toggleSupplementInActiveStack(supplementId: String) {
        val currentStackIds = _uiState.value.activeSupplementStack.map { it.id }.toMutableSet()
        if (currentStackIds.contains(supplementId)) {
            currentStackIds.remove(supplementId)
        } else {
            currentStackIds.add(supplementId)
        }
        viewModelScope.launch {
            supplementRepository.setActiveStack(currentStackIds)
        }
    }

    fun updateSupplementOverride(supplementId: String, override: SupplementOverride?) {
        viewModelScope.launch {
            supplementRepository.updateOverride(supplementId, override)
        }
    }

    fun selectProtocolOutcomeDomainFilter(domain: String) {
        _uiState.update { it.copy(selectedProtocolOutcomeDomainFilter = domain) }
    }

    fun selectProtocolDetail(protocol: BiohackingProtocol?) {
        _uiState.update { it.copy(selectedProtocolDetail = protocol) }
    }

    fun toggleActiveProtocol(protocolId: String) {
        val currentActiveIds = _uiState.value.activeProtocols.map { it.id }.toMutableSet()
        if (currentActiveIds.contains(protocolId)) {
            currentActiveIds.remove(protocolId)
        } else {
            currentActiveIds.add(protocolId)
        }
        viewModelScope.launch {
            biohackingProtocolRepository.setActiveProtocols(currentActiveIds)
        }
    }

    fun updateProtocolOverride(protocolId: String, override: BiohackingProtocolOverride?) {
        viewModelScope.launch {
            biohackingProtocolRepository.updateOverride(protocolId, override)
        }
    }

    fun selectVitalsType(type: VitalsType) {
        _uiState.update { it.copy(vitalsType = type) }
        loadVitalsData(_uiState.value.selectedPeriod, type)
    }

    fun selectBpPosition(position: String) {
        _uiState.update { it.copy(selectedBpPosition = position) }
        loadVitalsData(_uiState.value.selectedPeriod, _uiState.value.vitalsType)
    }

    fun addBodySample(
        metric: String,
        value: Double,
        unit: String,
        date: LocalDate,
        time: LocalTime = LocalTime.now(),
        method: String? = null,
        position: String? = null,
        note: String? = null
    ) {
        viewModelScope.launch {
            val zone = ZoneId.systemDefault()
            val loggedAt = date.atTime(time).atZone(zone).toInstant().toEpochMilli()
            val sample = BodySampleEntity(
                localDate = date.toString(),
                loggedAt = loggedAt,
                metric = metric,
                value = value,
                unit = unit,
                method = method,
                position = position,
                source = "NEON",
                note = note
            )
            bodySampleDao.upsertSample(sample)
            recalculateRollupForDate(date.toString())
            loadVitalsData(_uiState.value.selectedPeriod, _uiState.value.vitalsType)
        }
    }

    fun addBloodPressureSample(
        systolicMmHg: Double,
        diastolicMmHg: Double,
        position: String,
        date: LocalDate,
        time: LocalTime = LocalTime.now(),
        note: String? = null
    ) {
        viewModelScope.launch {
            val zone = ZoneId.systemDefault()
            val loggedAt = date.atTime(time).atZone(zone).toInstant().toEpochMilli()
            val sysSample = BodySampleEntity(
                localDate = date.toString(),
                loggedAt = loggedAt,
                metric = "BP_SYS",
                value = systolicMmHg,
                unit = "MMHG",
                position = position,
                source = "NEON",
                note = note
            )
            val diaSample = BodySampleEntity(
                localDate = date.toString(),
                loggedAt = loggedAt,
                metric = "BP_DIA",
                value = diastolicMmHg,
                unit = "MMHG",
                position = position,
                source = "NEON",
                note = note
            )
            bodySampleDao.upsertSamples(listOf(sysSample, diaSample))
            recalculateRollupForDate(date.toString())
            loadVitalsData(_uiState.value.selectedPeriod, _uiState.value.vitalsType)
        }
    }

    fun updateBloodPressureSample(
        sampleId: String,
        systolicMmHg: Double,
        diastolicMmHg: Double,
        position: String,
        date: LocalDate,
        time: LocalTime = LocalTime.now(),
        note: String? = null
    ) {
        viewModelScope.launch {
            val allSamples = bodySampleDao.getSamplesBetween(0, Long.MAX_VALUE)
            val oldSys = allSamples.find { it.id == sampleId }
            if (oldSys != null) {
                val matchingDia = allSamples.find { it.localDate == oldSys.localDate && it.metric == "BP_DIA" && Math.abs(it.loggedAt - oldSys.loggedAt) < 60000 }
                bodySampleDao.deleteSample(sampleId)
                if (matchingDia != null) {
                    bodySampleDao.deleteSample(matchingDia.id)
                }
                recalculateRollupForDate(oldSys.localDate)
            }
            val zone = ZoneId.systemDefault()
            val loggedAt = date.atTime(time).atZone(zone).toInstant().toEpochMilli()
            val sysSample = BodySampleEntity(
                localDate = date.toString(),
                loggedAt = loggedAt,
                metric = "BP_SYS",
                value = systolicMmHg,
                unit = "MMHG",
                position = position,
                source = "NEON",
                note = note
            )
            val diaSample = BodySampleEntity(
                localDate = date.toString(),
                loggedAt = loggedAt,
                metric = "BP_DIA",
                value = diastolicMmHg,
                unit = "MMHG",
                position = position,
                source = "NEON",
                note = note
            )
            bodySampleDao.upsertSamples(listOf(sysSample, diaSample))
            recalculateRollupForDate(date.toString())
            loadVitalsData(_uiState.value.selectedPeriod, _uiState.value.vitalsType)
        }
    }

    fun deleteBodySample(sampleId: String) {
        viewModelScope.launch {
            val sample = bodySampleDao.getSamplesBetween(0, Long.MAX_VALUE).find { it.id == sampleId }
            bodySampleDao.deleteSample(sampleId)
            if (sample != null) {
                recalculateRollupForDate(sample.localDate)
            }
            loadVitalsData(_uiState.value.selectedPeriod, _uiState.value.vitalsType)
        }
    }

    private suspend fun recalculateRollupForDate(localDate: String) {
        val samples = bodySampleDao.getSamplesForDayList(localDate)
        val nowMillis = System.currentTimeMillis()

        val weightSample = samples.filter { it.metric == "WEIGHT" }.maxByOrNull { it.loggedAt }
        if (weightSample != null) {
            rollupDao.upsert(
                DailyVitalRollupEntity(
                    localDate = localDate,
                    metric = "WEIGHT",
                    value = weightSample.value,
                    source = weightSample.source,
                    quality = "OK",
                    updatedAt = nowMillis
                )
            )
        }

        val bfSamples = samples.filter { it.metric == "BF_PCT" }
        if (bfSamples.isNotEmpty()) {
            val latestOverall = bfSamples.maxByOrNull { it.loggedAt }
            if (latestOverall != null) {
                rollupDao.upsert(
                    DailyVitalRollupEntity(
                        localDate = localDate,
                        metric = "BF_PCT",
                        value = latestOverall.value,
                        source = latestOverall.source,
                        quality = "OK",
                        updatedAt = nowMillis
                    )
                )
            }
            bfSamples.groupBy { it.method }.forEach { (method, methodGroup) ->
                if (!method.isNullOrBlank() && methodGroup.isNotEmpty()) {
                    val latestMethod = methodGroup.maxByOrNull { it.loggedAt }
                    if (latestMethod != null) {
                        rollupDao.upsert(
                            DailyVitalRollupEntity(
                                localDate = localDate,
                                metric = "BF_PCT_${method}",
                                value = latestMethod.value,
                                source = latestMethod.source,
                                quality = "OK",
                                updatedAt = nowMillis
                            )
                        )
                    }
                }
            }
        }

        val bpSysSamples = samples.filter { it.metric == "BP_SYS" }
        val bpDiaSamples = samples.filter { it.metric == "BP_DIA" }
        listOf("SITTING", "STANDING", "LYING").forEach { posture ->
            val postfix = when (posture) {
                "SITTING" -> "_SIT"
                "STANDING" -> "_STAND"
                else -> "_LYING"
            }
            val sys = bpSysSamples.filter { it.position == posture }.maxByOrNull { it.loggedAt }
            val dia = bpDiaSamples.filter { it.position == posture }.maxByOrNull { it.loggedAt }
            if (sys != null) {
                rollupDao.upsert(
                    DailyVitalRollupEntity(
                        localDate = localDate,
                        metric = "BP_SYS${postfix}",
                        value = sys.value,
                        source = sys.source,
                        quality = "OK",
                        updatedAt = nowMillis
                    )
                )
            }
            if (dia != null) {
                rollupDao.upsert(
                    DailyVitalRollupEntity(
                        localDate = localDate,
                        metric = "BP_DIA${postfix}",
                        value = dia.value,
                        source = dia.source,
                        quality = "OK",
                        updatedAt = nowMillis
                    )
                )
            }
        }
    }

    private fun loadFuelHistory(period: CodexPeriod) {
        val (start, end) = getRangeForPeriod(period)
        viewModelScope.launch {
            workoutRepository.getFuelHistory(start, end).collect { history ->
                if (history.isEmpty() && (period == CodexPeriod.THIRTY_DAYS || period == CodexPeriod.ALL)) {
                    backfillBaseline()
                }
                _uiState.update { it.copy(fuelHistory = history) }
            }
        }
    }

    private fun backfillBaseline() {
        viewModelScope.launch {
            val profile = workoutRepository.getUserProfile("default_user").first() ?: return@launch
            val macros = com.neon.ascent.core.domain.workout.rules.MacroCalculator.calculateMacros(profile)
            workoutRepository.saveFuelSnapshot(
                com.neon.ascent.core.domain.workout.models.FuelSnapshot(
                    weightKg = profile.weightKg,
                    tdee = macros.calories,
                    protein = macros.protein,
                    carb = macros.carbs,
                    fat = macros.fat,
                    activityFactor = profile.activityFactor,
                    somatotype = profile.somatotype,
                    timestamp = Instant.now().minus(30, java.time.temporal.ChronoUnit.DAYS)
                )
            )
        }
    }

    private fun loadRecoveryScore() {
        viewModelScope.launch {
            workoutRepository.getRecoveryScore().collect { score ->
                _uiState.update { it.copy(recoveryScore = score) }
            }
        }
    }

    private fun loadLatestInsight() {
        viewModelScope.launch {
            insightDao.getLatestInsight().collect { insight ->
                _uiState.update { it.copy(latestInsight = insight?.content) }
            }
        }
    }

    fun refreshPermissions() {
        viewModelScope.launch {
            _uiState.update { it.copy(hasNutritionPermission = healthManager.hasNutritionPermission()) }
        }
    }

    suspend fun getPermissionsToRequest(): Set<String> {
        return healthManager.getPermissionsToRequest()
    }

    fun getPermissionRationale(): Map<String, String> {
        return healthManager.getPermissionRationale()
    }

    fun selectBfMethod(method: String) {
        _uiState.update { it.copy(selectedBfMethod = method) }
        loadVitalsData(_uiState.value.selectedPeriod, _uiState.value.vitalsType)
    }

    private fun loadVitalsGroupData(period: CodexPeriod, group: VitalsGroup) {
        val (start, end) = getRangeForPeriod(period)
        val zone = ZoneId.systemDefault()
        val startDate = start.atZone(zone).toLocalDate().toString()
        val endDate = end.atZone(zone).toLocalDate().toString()

        viewModelScope.launch {
            when (group) {
                VitalsGroup.SLEEP -> {
                    val sleepFlow = rollupDao.getRange("SLEEP_MIN", startDate, endDate)
                    val sanctumFlow = rollupDao.getRange("SANCTUM", startDate, endDate)
                    val hrvNightFlow = rollupDao.getRange("HRV_NIGHT", startDate, endDate)

                    combine(sleepFlow, sanctumFlow, hrvNightFlow) { sleepList, sanctumList, hrvNightList ->
                        val sleepMap = sleepList.associate { it.localDate to it.value }
                        val sanctumMap = sanctumList.associate { it.localDate to it.value }
                        val allDates = (sleepMap.keys + sanctumMap.keys).sorted()
                        val dualPoints = allDates.mapNotNull { d ->
                            val sMin = sleepMap[d] ?: 0.0
                            val sanctum = sanctumMap[d] ?: 0.0
                            if (sMin > 0.0 || sanctum > 0.0) {
                                DualVitalsPoint(LocalDate.parse(d), sMin / 60.0, sanctum)
                            } else null
                        }
                        val hrvNightPts = hrvNightList.filter { it.value > 0.0 }.map {
                            VitalsPoint(LocalDate.parse(it.localDate), it.value)
                        }
                        Pair(dualPoints, hrvNightPts)
                    }.collect { (dualPoints, hrvNightPts) ->
                        _uiState.update {
                            it.copy(
                                sleepDualPoints = dualPoints,
                                hrvNightPoints = hrvNightPts
                            )
                        }
                    }
                }
                VitalsGroup.TANK -> {
                    val sanctumFlow = rollupDao.getRange("SANCTUM", startDate, endDate)
                    val hrLoadFlow = rollupDao.getRange("HR_LOAD_MIN", startDate, endDate)

                    combine(sanctumFlow, hrLoadFlow) { sanctumList, hrLoadList ->
                        val chargePts = sanctumList.filter { it.value > 0.0 }.map {
                            VitalsPoint(LocalDate.parse(it.localDate), it.value)
                        }
                        val hrLoadPts = hrLoadList.filter { it.value > 0.0 }.map {
                            VitalsPoint(LocalDate.parse(it.localDate), it.value)
                        }
                        Pair(chargePts, hrLoadPts)
                    }.collect { (chargePts, hrLoadPts) ->
                        _uiState.update {
                            it.copy(
                                chargePoints = chargePts,
                                hrLoadPoints = hrLoadPts
                            )
                        }
                    }
                }
                VitalsGroup.HEART -> {
                    val rhrFlow = rollupDao.getRange("RHR", startDate, endDate)
                    val hrvDayFlow = rollupDao.getRange("HRV_RMSSD", startDate, endDate)

                    combine(rhrFlow, hrvDayFlow) { rhrList, hrvDayList ->
                        val rhrPts = rhrList.filter { it.value > 0.0 }.map {
                            VitalsPoint(LocalDate.parse(it.localDate), it.value)
                        }
                        val hrvDayPts = hrvDayList.filter { it.value > 0.0 }.map {
                            VitalsPoint(LocalDate.parse(it.localDate), it.value)
                        }
                        Pair(rhrPts, hrvDayPts)
                    }.collect { (rhrPts, hrvDayPts) ->
                        _uiState.update {
                            it.copy(
                                rhrPoints = rhrPts,
                                hrvDayPoints = hrvDayPts
                            )
                        }
                    }
                }
                VitalsGroup.GLUCOSE -> {
                    loadGlucoseHistory(period)
                }
                VitalsGroup.MOVE -> {
                    val stepsFlow = rollupDao.getRange("STEPS", startDate, endDate)
                    val kcalTotalFlow = rollupDao.getRange("KCAL_TOTAL", startDate, endDate)

                    combine(stepsFlow, kcalTotalFlow) { stepsList, kcalTotalList ->
                        val stepsPts = stepsList.map {
                            VitalsPoint(LocalDate.parse(it.localDate), it.value)
                        }
                        val kcalTotalPts = kcalTotalList.map {
                            VitalsPoint(LocalDate.parse(it.localDate), it.value)
                        }
                        Pair(stepsPts, kcalTotalPts)
                    }.collect { (stepsPts, kcalTotalPts) ->
                        _uiState.update {
                            it.copy(
                                stepsPoints = stepsPts,
                                kcalTotalPoints = kcalTotalPts
                            )
                        }
                    }
                }
                VitalsGroup.BODY -> {
                    loadVitalsData(period, _uiState.value.vitalsType)
                }
                VitalsGroup.FUEL -> {
                    val hasNutr = healthManager.hasNutritionPermission()
                    _uiState.update { it.copy(hasNutritionPermission = hasNutr) }
                    rollupDao.getRange("KCAL_EATEN", startDate, endDate).collect { list ->
                        val eatenPts = list.filter { it.value > 0.0 }.map {
                            VitalsPoint(LocalDate.parse(it.localDate), it.value)
                        }
                        _uiState.update {
                            it.copy(kcalEatenPoints = eatenPts)
                        }
                    }
                }
                VitalsGroup.DIET -> { }
                VitalsGroup.SUPPLEMENTS -> { }
                VitalsGroup.PROTO -> { }
                VitalsGroup.RITES -> {
                    val startDateObj = if (period == CodexPeriod.ALL) {
                        LocalDate.now().minusDays(365)
                    } else {
                        start.atZone(zone).toLocalDate()
                    }
                    val endDateObj = end.atZone(zone).toLocalDate()
                    val daysInPeriod = (ChronoUnit.DAYS.between(startDateObj, endDateObj).toInt() + 1).coerceAtLeast(1)
                    val datesList = (0 until daysInPeriod).map { startDateObj.plusDays(it.toLong()) }

                    ritesRepository.getAllSessions().collect { allSessions ->
                        val char = characterRepository.getUserCharacter().firstOrNull()
                        val prayerStreak = char?.prayerStreak ?: 0

                        val periodSessions = allSessions.filter { session ->
                            val sessionDate = LocalDate.parse(session.localDate)
                            !sessionDate.isBefore(startDateObj) && !sessionDate.isAfter(endDateObj)
                        }

                        fun summarizeKind(kind: String): RiteKindSummary {
                            val kindSessions = periodSessions.filter { it.kind == kind }
                            val doneDates = kindSessions.map { it.localDate }.toSet()
                            val daysDone = doneDates.size
                            val totalMinutes = kindSessions.sumOf { it.durationMin }
                            val dayDots = datesList.map { date ->
                                RiteDayDot(date, doneDates.contains(date.toString()))
                            }
                            return RiteKindSummary(
                                kind = kind,
                                daysDone = daysDone,
                                sessionCount = kindSessions.size,
                                totalMinutes = totalMinutes,
                                dayDots = dayDots
                            )
                        }

                        _uiState.update {
                            it.copy(
                                ritesState = RitesAggregateState(
                                    prayerSummary = summarizeKind("PRAYER"),
                                    sitSummary = summarizeKind("SIT"),
                                    kegelSummary = summarizeKind("KEGEL"),
                                    prayerStreak = prayerStreak
                                )
                            )
                        }
                    }
                }
            }
        }
    }

    fun recordQuickStampRite(kind: String, durationMin: Int = 0) {
        viewModelScope.launch {
            ritesRepository.recordSession(
                kind = kind,
                durationMin = durationMin,
                source = "QUICK_STAMP"
            )
            loadVitalsGroupData(_uiState.value.selectedPeriod, VitalsGroup.RITES)
        }
    }

    private fun loadVitalsData(period: CodexPeriod, type: VitalsType) {
        val (start, end) = getRangeForPeriod(period)
        val zone = ZoneId.systemDefault()
        val startDate = start.atZone(zone).toLocalDate().toString()
        val endDate = end.atZone(zone).toLocalDate().toString()

        viewModelScope.launch {
            val hasNutr = healthManager.hasNutritionPermission()
            _uiState.update { it.copy(hasNutritionPermission = hasNutr) }

            if (type == VitalsType.BF_PCT) {
                // Query all BF samples to find available methods and the last-used method
                val bfSamples = bodySampleDao.getSamplesForMetricRange(
                    metric = "BF_PCT",
                    fromDate = startDate,
                    toDate = endDate
                )
                val methods = bfSamples.mapNotNull { it.method }.filter { it.isNotBlank() }.distinct()
                val activeMethod = _uiState.value.selectedBfMethod?.takeIf { it in methods }
                    ?: bfSamples.maxByOrNull { it.loggedAt }?.method
                    ?: methods.firstOrNull()

                _uiState.update { 
                    it.copy(
                        availableBfMethods = methods,
                        selectedBfMethod = activeMethod
                    ) 
                }

                val samplesFlow = bodySampleDao.getSamplesForMetricRangeFlow("BF_PCT", startDate, endDate)
                val metricQuery = if (activeMethod != null) "BF_PCT_${activeMethod}" else "BF_PCT"
                val rollupFlow = rollupDao.getRange(metricQuery, startDate, endDate)

                combine(rollupFlow, samplesFlow) { rollups, samples ->
                    val targetRollups = if (rollups.isEmpty() && activeMethod != null) {
                        rollupDao.getRangeList("BF_PCT", startDate, endDate)
                    } else {
                        rollups
                    }
                    val points = targetRollups.map { VitalsPoint(LocalDate.parse(it.localDate), it.value) }
                    val filteredSamples = if (activeMethod != null) {
                        samples.filter { it.method == activeMethod }
                    } else {
                        samples
                    }
                    val entries = filteredSamples.map { s ->
                        val date = LocalDate.parse(s.localDate)
                        val timeInstant = Instant.ofEpochMilli(s.loggedAt)
                        val timeStr = timeInstant.atZone(zone).toLocalTime().format(
                            DateTimeFormatter.ofPattern("h:mm a"))
                        BodyEntryItem(
                            id = s.id,
                            date = date,
                            timeStr = timeStr,
                            primaryValue = s.value,
                            displayValue = String.format(Locale.US, "%.1f%%", s.value),
                            subtitle = listOfNotNull(s.method?.let { "Method: $it" }, s.conditionTag, s.source.takeIf { it != "NEON" }).joinToString(" • ").ifBlank { null }
                        )
                    }.sortedByDescending { it.date }
                    Pair(points, entries)
                }.collect { (points, entries) ->
                    _uiState.update {
                        it.copy(
                            vitalsData = points,
                            bodyEntries = entries,
                            bpDualPoints = emptyList(),
                            bodyPartMeasurements = emptyList()
                        )
                    }
                }
            } else if (type == VitalsType.BODY_MEASUREMENTS) {
                val knownSiteOrder = listOf(
                    "WAIST_NAVEL" to "WAIST (NAVEL)",
                    "WAIST_NARROW" to "WAIST (NARROW)",
                    "CHEST" to "CHEST",
                    "NECK" to "NECK",
                    "HIPS" to "HIPS",
                    "BICEP" to "BICEP",
                    "THIGH" to "THIGH",
                    "CALF" to "CALF",
                    "FOREARM" to "FOREARM",
                    "SHOULDERS" to "SHOULDERS"
                )

                rollupDao.getTapeRollups(startDate, endDate).collect { rollups ->
                    val grouped = rollups.groupBy { it.metric.removePrefix("TAPE_") }
                    val sections = mutableListOf<BodyPartMeasurementSection>()

                    // First add known sites in order if they exist
                    for ((siteKey, displayName) in knownSiteOrder) {
                        val siteRollups = grouped[siteKey]
                        if (!siteRollups.isNullOrEmpty()) {
                            val pts = siteRollups.map { VitalsPoint(LocalDate.parse(it.localDate), it.value) }
                            sections.add(BodyPartMeasurementSection(siteKey, displayName, pts))
                        }
                    }

                    // Any remaining tape metrics
                    for ((siteKey, siteRollups) in grouped) {
                        if (knownSiteOrder.none { it.first == siteKey } && siteRollups.isNotEmpty()) {
                            val pts = siteRollups.map { VitalsPoint(LocalDate.parse(it.localDate), it.value) }
                            sections.add(BodyPartMeasurementSection(siteKey, siteKey.replace('_', ' '), pts))
                        }
                    }

                    val firstPoints = sections.firstOrNull()?.data ?: emptyList()
                    _uiState.update {
                        it.copy(
                            bodyPartMeasurements = sections,
                            vitalsData = firstPoints,
                            bpDualPoints = emptyList(),
                            bodyEntries = emptyList()
                        )
                    }
                }
            } else if (type == VitalsType.BLOOD_PRESSURE) {
                val position = _uiState.value.selectedBpPosition
                val postfix = if (position == "STANDING") "_STAND" else "_SIT"
                val sysFlow = rollupDao.getRange("BP_SYS$postfix", startDate, endDate)
                val diaFlow = rollupDao.getRange("BP_DIA$postfix", startDate, endDate)
                val sysSamplesFlow = bodySampleDao.getSamplesForMetricRangeFlow("BP_SYS", startDate, endDate)
                val diaSamplesFlow = bodySampleDao.getSamplesForMetricRangeFlow("BP_DIA", startDate, endDate)

                combine(sysFlow, diaFlow, sysSamplesFlow, diaSamplesFlow) { sysList, diaList, sysSamples, diaSamples ->
                    val sysMap = sysList.associate { it.localDate to it.value }
                    val diaMap = diaList.associate { it.localDate to it.value }
                    val allDates = (sysMap.keys + diaMap.keys).sorted()
                    val dualPoints = allDates.mapNotNull { d ->
                        val s = sysMap[d]
                        val dia = diaMap[d]
                        if (s != null && dia != null) {
                            DualVitalsPoint(LocalDate.parse(d), s, dia)
                        } else null
                    }

                    // Build entry history items
                    val filteredSys = sysSamples.filter { it.position == position || (position == "SITTING" && it.position == null) }
                    val entries = filteredSys.map { sys ->
                        val matchingDia = diaSamples.find { it.localDate == sys.localDate && Math.abs(it.loggedAt - sys.loggedAt) < 60000 }
                        val diaVal = matchingDia?.value ?: 0.0
                        val date = LocalDate.parse(sys.localDate)
                        val timeInstant = Instant.ofEpochMilli(sys.loggedAt)
                        val timeStr = timeInstant.atZone(zone).toLocalTime().format(
                            DateTimeFormatter.ofPattern("h:mm a"))
                        BodyEntryItem(
                            id = sys.id,
                            date = date,
                            timeStr = timeStr,
                            primaryValue = sys.value,
                            secondaryValue = diaVal,
                            displayValue = "${sys.value.toInt()}/${diaVal.toInt()} mmHg",
                            subtitle = sys.conditionTag ?: sys.source
                        )
                    }.sortedByDescending { it.date }

                    val effectiveDualPoints = if (dualPoints.isNotEmpty()) {
                        dualPoints
                    } else {
                        filteredSys.mapNotNull { sys ->
                            val matchingDia = diaSamples.find { it.localDate == sys.localDate && Math.abs(it.loggedAt - sys.loggedAt) < 60000 }
                            if (matchingDia != null) {
                                DualVitalsPoint(LocalDate.parse(sys.localDate), sys.value, matchingDia.value)
                            } else null
                        }.sortedBy { it.date }
                    }

                    Pair(effectiveDualPoints, entries)
                }.collect { (dualPoints, entries) ->
                    _uiState.update {
                        it.copy(
                            bpDualPoints = dualPoints,
                            bodyEntries = entries,
                            vitalsData = emptyList(),
                            bodyPartMeasurements = emptyList()
                        )
                    }
                }
            } else if (type == VitalsType.WEIGHT) {
                val samplesFlow = bodySampleDao.getSamplesForMetricRangeFlow("WEIGHT", startDate, endDate)
                val rollupFlow = rollupDao.getRange("WEIGHT", startDate, endDate)

                combine(rollupFlow, samplesFlow, effectiveUnitSystemFlow) { rollups, samples, unitSystem ->
                    val points = if (rollups.isNotEmpty()) {
                        rollups.map { VitalsPoint(LocalDate.parse(it.localDate), it.value) }
                    } else {
                        samples.groupBy { it.localDate }
                            .map { (dateStr, daySamples) ->
                                VitalsPoint(LocalDate.parse(dateStr), daySamples.first().value)
                            }
                            .sortedBy { it.date }
                    }
                    val isImp = unitSystem == UnitSystem.IMPERIAL
                    val entries = samples.map { s ->
                        val date = LocalDate.parse(s.localDate)
                        val timeInstant = Instant.ofEpochMilli(s.loggedAt)
                        val timeStr = timeInstant.atZone(zone).toLocalTime().format(
                            DateTimeFormatter.ofPattern("h:mm a"))
                        val disp = if (isImp) {
                            String.format(Locale.US, "%.1f lbs", s.value * 2.20462262)
                        } else {
                            String.format(Locale.US, "%.1f kg", s.value)
                        }
                        BodyEntryItem(
                            id = s.id,
                            date = date,
                            timeStr = timeStr,
                            primaryValue = s.value,
                            displayValue = disp,
                            subtitle = listOfNotNull(s.conditionTag, s.source.takeIf { it != "NEON" }).joinToString(" • ").ifBlank { null }
                        )
                    }.sortedByDescending { it.date }
                    Pair(points, entries)
                }.collect { (points, entries) ->
                    _uiState.update {
                        it.copy(
                            vitalsData = points,
                            bodyEntries = entries,
                            bpDualPoints = emptyList(),
                            bodyPartMeasurements = emptyList()
                        )
                    }
                }
            } else if (type == VitalsType.GLUCOSE) {
                loadGlucoseHistory(period)
            } else {
                rollupDao.getRange(type.rollupMetric, startDate, endDate).collect { list ->
                    val points = list
                        .filter { 
                            when (type) {
                                VitalsType.KCAL_EATEN, VitalsType.SANCTUM, VitalsType.HR_LOAD -> it.value > 0.0
                                else -> true
                            }
                        }
                        .map { VitalsPoint(LocalDate.parse(it.localDate), it.value) }
                    _uiState.update { 
                        it.copy(
                            vitalsData = points, 
                            bodyPartMeasurements = emptyList(),
                            bpDualPoints = emptyList(),
                            bodyEntries = emptyList()
                        ) 
                    }
                }
            }
        }
    }

    fun selectGlucoseSubject(subjectId: String) {
        val subjects = _uiState.value.glucoseSubjects
        val resolved = resolveSelectedGlucoseSubject(subjects, subjectId)
        hasExplicitGlucoseSubjectSelection = true
        _uiState.update { it.copy(selectedGlucoseSubjectId = resolved.id) }
        loadGlucoseHistory(_uiState.value.selectedPeriod, resolved.id)
    }

    private fun loadGlucoseHistory(
        period: CodexPeriod,
        subjectId: String = _uiState.value.selectedGlucoseSubject.id
    ) {
        val resolvedSubject = resolveSelectedGlucoseSubject(_uiState.value.glucoseSubjects, subjectId)
        if (glucoseHistoryJob?.isActive == true &&
            activeGlucosePeriod == period &&
            activeGlucoseSubjectId == resolvedSubject.id
        ) {
            return
        }
        glucoseHistoryJob?.cancel()
        activeGlucosePeriod = period
        activeGlucoseSubjectId = resolvedSubject.id
        val (start, end) = getRangeForPeriod(period)
        val zone = ZoneId.systemDefault()
        val startMillis = start.toEpochMilli()
        val endMillis = end.toEpochMilli()

        glucoseHistoryJob = viewModelScope.launch {
            glucoseRepository.observeHistoryForSubject(resolvedSubject.id, startMillis).collect { readings ->
                val currentSubject = resolveSelectedGlucoseSubject(
                    _uiState.value.glucoseSubjects,
                    resolvedSubject.id
                )
                val archive = buildGlucoseCodexArchive(
                    readings = readings,
                    startMillis = startMillis,
                    endMillis = endMillis,
                    subject = currentSubject,
                    zone = zone
                )
                _uiState.update { state ->
                    state.copy(
                        glucoseArchive = archive,
                        glucosePoints = archive.vitalsPoints,
                        vitalsData = if (state.vitalsType == VitalsType.GLUCOSE) {
                            archive.vitalsPoints
                        } else {
                            state.vitalsData
                        },
                        bodyPartMeasurements = if (state.vitalsType == VitalsType.GLUCOSE) {
                            emptyList()
                        } else {
                            state.bodyPartMeasurements
                        },
                        bpDualPoints = if (state.vitalsType == VitalsType.GLUCOSE) {
                            emptyList()
                        } else {
                            state.bpDualPoints
                        },
                        bodyEntries = if (state.vitalsType == VitalsType.GLUCOSE) {
                            emptyList()
                        } else {
                            state.bodyEntries
                        }
                    )
                }
            }
        }
    }

    private var sessionDetailJob: Job? = null

    fun selectSession(sessionId: String) {
        sessionDetailJob?.cancel()
        _uiState.update { it.copy(selectedSessionId = sessionId, selectedSessionDetail = null) }
        sessionDetailJob = viewModelScope.launch {
            workoutRepository.getSessionWithDetails(sessionId).collect { detail ->
                _uiState.update { it.copy(selectedSessionDetail = detail) }
            }
        }
    }

    fun dismissSessionDetail() {
        sessionDetailJob?.cancel()
        sessionDetailJob = null
        _uiState.update { it.copy(selectedSessionId = null, selectedSessionDetail = null) }
    }

    private fun loadUserProfile() {
        viewModelScope.launch {
            workoutRepository.getUserProfile("default_user").collect { profile ->
                _uiState.update { it.copy(userProfile = profile) }
            }
        }
        viewModelScope.launch {
            effectiveUnitSystemFlow.collect { unitSystem ->
                _uiState.update { it.copy(unitSystem = unitSystem) }
            }
        }
    }

    private fun loadExercises() {
        viewModelScope.launch {
            workoutRepository.getExerciseDefinitions().collect { exercises ->
                _uiState.update { it.copy(availableExercises = exercises) }
            }
        }
    }

    private fun loadCodexData(period: CodexPeriod) {
        val (start, end) = getRangeForPeriod(period)
        val zone = ZoneId.systemDefault()

        viewModelScope.launch {
            val sessionsFlow = if (period == CodexPeriod.YTD) {
                workoutRepository.getSessionsBetween(Instant.ofEpochMilli(0L), end).map { allSessions ->
                    if (allSessions.isEmpty()) {
                        emptyList()
                    } else {
                        val currentYear = LocalDate.now(zone).year
                        val currentYearSessions = allSessions.filter { it.first.date.atZone(zone).year == currentYear }
                        if (currentYearSessions.isNotEmpty()) {
                            currentYearSessions
                        } else {
                            val latestYear = allSessions.maxOf { it.first.date.atZone(zone).year }
                            allSessions.filter { it.first.date.atZone(zone).year == latestYear }
                        }
                    }
                }
            } else {
                workoutRepository.getSessionsBetween(start, end)
            }

            sessionsFlow.collect { sessions ->
                val totalVol = sessions.sumOf { (_, logs) ->
                    logs.sumOf { (_, sets) -> 
                        sets.sumOf { (it.weight * it.reps).toLong() }
                    }
                }
                
                val summaries = sessions.map { (session, logs) ->
                    val vol = logs.sumOf { (_, sets) -> 
                        sets.sumOf { (it.weight * it.reps).toLong() }
                    }
                    val augmentName = logs.firstOrNull { it.first.augmentId == session.primaryAugmentId }?.first?.augmentName
                        ?: logs.firstOrNull { it.first.augmentName != null }?.first?.augmentName
                    
                    SessionSummary(
                        id = session.id,
                        date = session.date.atZone(zone).toLocalDate(), 
                        isDeload = session.isDeload, 
                        volume = vol,
                        protocol = session.protocol,
                        primaryAugmentName = augmentName,
                        dayType = session.protocolDayType,
                        durationSeconds = session.durationSeconds,
                        sessionRpe = session.sessionRpe,
                        jointHealth = session.jointHealth,
                        notes = session.notes,
                        source = session.source
                    )
                }.sortedByDescending { it.date }

                val exerciseIds = sessions.flatMap { it.second }.map { it.first.exerciseId }.toSet()
                
                _uiState.update { it.copy(
                    sessionCount = sessions.size,
                    totalVolume = totalVol,
                    sessionSummaries = summaries,
                    periodExerciseIds = exerciseIds,
                    streak = calculateStreak(sessions.map { it.first.date })
                ) }
                calculateHitRate(summaries, period)
            }
        }

        val nineDaysAgo = Instant.now().minus(9, java.time.temporal.ChronoUnit.DAYS)
        viewModelScope.launch {
            workoutRepository.getMuscleGroupsHitBetween(nineDaysAgo, end).collect { groups ->
                val freq = groups.groupingBy { it }.eachCount()
                _uiState.update { it.copy(muscleFrequency = freq) }
            }
        }

        val today = LocalDate.now()
        val startOfWeek = today.with(TemporalAdjusters.previousOrSame(java.time.DayOfWeek.MONDAY)).atStartOfDay(zone).toInstant()
        val startOfMonth = today.with(TemporalAdjusters.firstDayOfMonth()).atStartOfDay(zone).toInstant()
        val startOfYear = today.with(TemporalAdjusters.firstDayOfYear()).atStartOfDay(zone).toInstant()

        viewModelScope.launch {
            combine(
                workoutRepository.countSessionsBetween(startOfWeek, end),
                workoutRepository.countSessionsBetween(startOfMonth, end),
                workoutRepository.countSessionsBetween(startOfYear, end)
            ) { week, month, year ->
                Triple(week, month, year)
            }.collect { (week, month, year) ->
                _uiState.update { it.copy(weekCount = week, monthCount = month, yearCount = year) }
            }
        }
    }

    fun loadStrengthBoard() {
        viewModelScope.launch {
            combine(
                workoutRepository.getAllAccomplishments(),
                workoutRepository.getExerciseDefinitions(),
                bodySampleDao.getSamplesForMetricRangeFlow("WEIGHT", "2020-01-01", LocalDate.now().toString()),
                workoutRepository.getUserProfile("default_user")
            ) { accomplishments, exercises, weightSamples, profile ->
                val now = Instant.now()
                val cutoff180Days = now.minus(180, ChronoUnit.DAYS)

                val amFastedWeight = weightSamples.filter { it.conditionTag == "AM_FASTED" }.maxByOrNull { it.loggedAt }?.value
                val latestWeight = weightSamples.maxByOrNull { it.loggedAt }?.value
                val bwKg = amFastedWeight ?: latestWeight ?: profile?.weightKg?.toDouble() ?: 75.0
                val bwLbs = (bwKg * 2.20462262).toFloat()
                val sexStr = profile?.gender?.name?.uppercase() ?: "MALE"
                val isFemale = sexStr.contains("FEMALE") || sexStr == "F"
                val sexKey = if (isFemale) "FEMALE" else "MALE"

                val standardsJson = try {
                    context.assets.open("strength_standards_v1.json").bufferedReader().use { it.readText() }
                } catch (e: Exception) {
                    null
                }

                val jsonObject = if (standardsJson != null) JSONObject(standardsJson) else null
                val familiesObj = jsonObject?.optJSONObject("families")

                val accMap = accomplishments.associateBy { it.exerciseId }

                fun getPillarPriority(pillarKey: String, ex: Exercise): Int {
                    return when (pillarKey) {
                        "SQUAT" -> when {
                            ex.id == "back_squat" -> 10
                            ex.familyId == "squat" && ex.implement == Implement.BARBELL -> 8
                            ex.familyId == "squat" -> 6
                            else -> 1
                        }
                        "HINGE" -> when {
                            ex.id == "deadlift" || ex.id == "deadlift_sumo" -> 10
                            ex.familyId == "deadlift" && ex.implement == Implement.BARBELL -> 8
                            ex.familyId == "deadlift" -> 6
                            ex.familyId == "romanian_deadlift" || ex.familyId == "rack_pull" -> 4
                            else -> 1
                        }
                        "BENCH" -> when {
                            ex.id == "bench_press" -> 10
                            ex.familyId == "bench_press" && ex.implement == Implement.BARBELL -> 8
                            ex.familyId == "bench_press" -> 6
                            else -> 1
                        }
                        "PRESS" -> when {
                            ex.id == "military_press" -> 10
                            ex.familyId == "overhead_press" && ex.implement == Implement.BARBELL -> 8
                            ex.familyId == "overhead_press" -> 6
                            else -> 1
                        }
                        "ROW" -> when {
                            ex.id == "bent_over_row" -> 10
                            (ex.familyId == "rows" || ex.familyId == "bent_over_row") && ex.implement == Implement.BARBELL -> 8
                            ex.familyId == "rows" || ex.familyId == "bent_over_row" || ex.familyId == "tbar_row" -> 6
                            else -> 1
                        }
                        "PULL" -> when {
                            ex.id == "weighted_pullups" || ex.id == "pullup_bodyweight" -> 10
                            ex.familyId == "pull_up" -> 8
                            ex.familyId == "chin_up" -> 7
                            ex.familyId == "lat_pulldown" -> 4
                            else -> 1
                        }
                        else -> 0
                    }
                }

                val pillars = listOf(
                    Triple("SQUAT", "Squat") { ex: Exercise -> 
                        ex.familyId == "squat" || ex.id == "back_squat" || (ex.name.contains("squat", true) && !ex.name.contains("split", true) && !ex.name.contains("hack", true))
                    },
                    Triple("HINGE", "Hinge") { ex: Exercise -> 
                        (ex.familyId == "deadlift" || ex.familyId == "romanian_deadlift" || ex.familyId == "rack_pull" || ex.id.contains("deadlift", true) || ex.name.contains("deadlift", true)) &&
                        !ex.id.contains("hip_thrust") && !ex.name.contains("hip thrust", true)
                    },
                    Triple("BENCH", "Bench") { ex: Exercise -> 
                        (ex.familyId == "bench_press" || ex.id == "bench_press" || ex.name.contains("bench press", true)) &&
                        !ex.name.contains("overhead", true)
                    },
                    Triple("PRESS", "Press") { ex: Exercise -> 
                        (ex.familyId == "overhead_press" || ex.id == "military_press" || ex.name.contains("overhead", true) || ex.name.contains("military", true) || ex.name.contains("shoulder press", true)) &&
                        !ex.familyId.contains("bench", true) && !ex.name.contains("bench", true) && !ex.name.contains("chest", true)
                    },
                    Triple("ROW", "Row") { ex: Exercise -> 
                        (ex.familyId == "rows" || ex.familyId == "bent_over_row" || ex.familyId == "tbar_row" || ex.familyId == "one_arm_row" || ex.familyId == "seated_row" || ex.name.contains("row", true)) &&
                        !ex.name.contains("upright", true)
                    },
                    Triple("PULL", "Pull") { ex: Exercise -> 
                        ex.familyId == "pull_up" || ex.familyId == "chin_up" || ex.familyId == "lat_pulldown" || ex.name.contains("pullup", true) || ex.name.contains("pull-up", true) || ex.name.contains("chinup", true) || ex.name.contains("chin-up", true)
                    }
                )

                fun isBodyweightExercise(ex: Exercise): Boolean {
                    return ex.implement == Implement.BODYWEIGHT ||
                           ex.equipment.any { it.equals("Bodyweight", ignoreCase = true) } ||
                           ex.familyId in setOf("pull_up", "chin_up", "dip", "pushup") ||
                           ex.id in setOf(
                               "weighted_pullups", "pullup_bodyweight", "chinup_weighted", "chinup_bodyweight",
                               "weighted_dip", "dip_bodyweight", "pushup_bodyweight", "decline_pushup_bodyweight",
                               "atlas_pushup_bodyweight", "inverted_row"
                           )
                }

                val rows = pillars.map { (pillarKey, pillarName, filter) ->
                    val matchingExs = exercises.filter(filter)
                    var bestAcc: ExerciseAccomplishments? = null
                    var bestEx: Exercise? = null
                    var bestE1rm = 0f
                    var bestPriority = -1

                    for (ex in matchingExs) {
                        val acc = accMap[ex.id] ?: continue
                        val date = acc.maxOneRepMaxDate ?: acc.heaviestWeightDate ?: continue
                        if (date.isBefore(cutoff180Days)) continue

                        val isBw = isBodyweightExercise(ex)

                        val w1 = acc.maxOneRepMaxWeight
                        val r1 = acc.maxOneRepMaxReps
                        val e1rm1 = if (r1 > 0) com.neon.ascent.core.domain.workout.rules.AccomplishmentEngine.calculateEstimatedOneRepMax(if (isBw) bwLbs + w1 else w1, r1) else 0f

                        val w2 = acc.heaviestWeight
                        val r2 = acc.heaviestWeightReps
                        val e1rm2 = if (r2 > 0) com.neon.ascent.core.domain.workout.rules.AccomplishmentEngine.calculateEstimatedOneRepMax(if (isBw) bwLbs + w2 else w2, r2) else 0f

                        val e1rm = if (isBw) maxOf(e1rm1, e1rm2) else maxOf(acc.maxEstimatedOneRepMax, e1rm1, e1rm2)
                        if (e1rm <= 0f) continue

                        val priority = getPillarPriority(pillarKey, ex)

                        if (priority > bestPriority || (priority == bestPriority && e1rm > bestE1rm)) {
                            bestPriority = priority
                            bestE1rm = e1rm
                            bestAcc = acc
                            bestEx = ex
                        }
                    }

                    if (bestAcc == null || bestEx == null || bestE1rm <= 0f) {
                        val familyObj = familiesObj?.optJSONObject(pillarKey)
                        val sexObj = familyObj?.optJSONObject(sexKey)
                        val novTh = sexObj?.optDouble("NOVICE", 1.0)?.toFloat() ?: 1.0f
                        val nextWeight = novTh * bwLbs

                        StrengthPillarRow(
                            pillarKey = pillarKey,
                            pillarName = pillarName,
                            exerciseName = null,
                            e1rmLbs = 0f,
                            bwRatio = 0f,
                            tier = StrengthTier.UNRATED,
                            nextTierName = "NOVICE",
                            progressToNextTier = 0f,
                            nextTierWeightLbs = nextWeight,
                            nextTierAddedWeightLbs = null,
                            currentTierWeightLbs = 0f,
                            bestSetSummary = "No tested max in last 180 days",
                            isUnrated = true
                        )
                    } else {
                        val ratio = if (bwLbs > 0) bestE1rm / bwLbs else 0f
                        val familyObj = familiesObj?.optJSONObject(pillarKey)
                        val sexObj = familyObj?.optJSONObject(sexKey)

                        val novTh = sexObj?.optDouble("NOVICE", 1.0)?.toFloat() ?: 1.0f
                        val intTh = sexObj?.optDouble("INTERMEDIATE", 1.5)?.toFloat() ?: 1.5f
                        val advTh = sexObj?.optDouble("ADVANCED", 2.0)?.toFloat() ?: 2.0f
                        val worldTh = sexObj?.optDouble("WORLD_CLASS", 2.5)?.toFloat() ?: 2.5f
                        val legTh = sexObj?.optDouble("LEGENDARY", 3.0)?.toFloat() ?: 3.0f

                        data class PillarTierCalc(
                            val tier: StrengthTier,
                            val nextTierName: String?,
                            val progress: Float,
                            val currentTh: Float,
                            val nextTh: Float?
                        )

                        val calc = when {
                            ratio < novTh -> PillarTierCalc(StrengthTier.UNRATED, "NOVICE", (ratio / novTh).coerceIn(0f, 1f), 0f, novTh)
                            ratio < intTh -> PillarTierCalc(StrengthTier.NOVICE, "INTERMEDIATE", ((ratio - novTh) / (intTh - novTh)).coerceIn(0f, 1f), novTh, intTh)
                            ratio < advTh -> PillarTierCalc(StrengthTier.INTERMEDIATE, "ADVANCED", ((ratio - intTh) / (advTh - intTh)).coerceIn(0f, 1f), intTh, advTh)
                            ratio < worldTh -> PillarTierCalc(StrengthTier.ADVANCED, "WORLD CLASS", ((ratio - advTh) / (worldTh - advTh)).coerceIn(0f, 1f), advTh, worldTh)
                            ratio < legTh -> PillarTierCalc(StrengthTier.WORLD_CLASS, "LEGENDARY", ((ratio - worldTh) / (legTh - worldTh)).coerceIn(0f, 1f), worldTh, legTh)
                            else -> PillarTierCalc(StrengthTier.LEGENDARY, null, 1.0f, legTh, null)
                        }

                        val tier = calc.tier
                        val nextTier = calc.nextTierName
                        val progress = calc.progress
                        val currentTh = calc.currentTh
                        val nextTh = calc.nextTh

                        val nextTierWeightLbs = if (nextTh != null) nextTh * bwLbs else currentTh * bwLbs
                        val currentTierWeightLbs = currentTh * bwLbs

                        val isBwEx = isBodyweightExercise(bestEx)
                        val nextTierAddedWeightLbs = if (isBwEx && nextTh != null) {
                            (nextTierWeightLbs - bwLbs).coerceAtLeast(0f)
                        } else null

                        val useMax1RmSet = if (bestAcc.maxOneRepMaxReps > 0) {
                            val e1rmFromBestSet = com.neon.ascent.core.domain.workout.rules.AccomplishmentEngine.calculateEstimatedOneRepMax(
                                if (isBwEx) bwLbs + bestAcc.maxOneRepMaxWeight else bestAcc.maxOneRepMaxWeight,
                                bestAcc.maxOneRepMaxReps
                            )
                            val e1rmFromHeaviest = if (bestAcc.heaviestWeightReps > 0) {
                                com.neon.ascent.core.domain.workout.rules.AccomplishmentEngine.calculateEstimatedOneRepMax(
                                    if (isBwEx) bwLbs + bestAcc.heaviestWeight else bestAcc.heaviestWeight,
                                    bestAcc.heaviestWeightReps
                                )
                            } else 0f
                            e1rmFromBestSet >= e1rmFromHeaviest
                        } else {
                            false
                        }
                        val summaryWeight = if (useMax1RmSet) bestAcc.maxOneRepMaxWeight else bestAcc.heaviestWeight
                        val summaryReps = if (useMax1RmSet) bestAcc.maxOneRepMaxReps else bestAcc.heaviestWeightReps
                        val summaryDate = (if (useMax1RmSet) bestAcc.maxOneRepMaxDate else bestAcc.heaviestWeightDate)
                            ?: bestAcc.maxOneRepMaxDate
                            ?: bestAcc.heaviestWeightDate
                        val dateStr = summaryDate?.atZone(ZoneId.systemDefault())?.toLocalDate()?.toString() ?: ""
                        val weightLabel = if (isBwEx) {
                            if (summaryWeight <= 0f) "BW (+${bwLbs.toInt()} lbs BW)" else "+${summaryWeight.toInt()} lbs (+${bwLbs.toInt()} lbs BW)"
                        } else {
                            if (summaryWeight <= 0f) "BW" else "${summaryWeight.toInt()} lbs"
                        }
                        val summary = "Estimated from $summaryReps @ $weightLabel on $dateStr"

                        StrengthPillarRow(
                            pillarKey = pillarKey,
                            pillarName = pillarName,
                            exerciseName = bestEx.name,
                            e1rmLbs = bestE1rm,
                            bwRatio = ratio,
                            tier = tier,
                            nextTierName = nextTier,
                            progressToNextTier = progress,
                            nextTierWeightLbs = nextTierWeightLbs,
                            nextTierAddedWeightLbs = nextTierAddedWeightLbs,
                            currentTierWeightLbs = currentTierWeightLbs,
                            bestSetSummary = summary,
                            isUnrated = false
                        )
                    }
                }

                StrengthBoardState(
                    rows = rows,
                    bodyWeightKg = bwKg,
                    userSex = sexKey,
                    showProgressPercentage = _uiState.value.strengthBoard.showProgressPercentage
                )
            }.collect { boardState ->
                _uiState.update { it.copy(strengthBoard = boardState) }
            }
        }
    }

    fun toggleStrengthProgressPercentage() {
        _uiState.update { currentState ->
            val currentBoard = currentState.strengthBoard
            currentState.copy(
                strengthBoard = currentBoard.copy(
                    showProgressPercentage = !currentBoard.showProgressPercentage
                )
            )
        }
    }

    fun loadStallDossier() {
        viewModelScope.launch {
            combine(
                workoutRepository.getStalledProgressionStates(),
                workoutRepository.getExerciseDefinitions(),
                workoutRepository.getAllAccomplishments()
            ) { stalledStates, exercises, accomplishments ->
                val exMap = exercises.associateBy { it.id }
                val accMap = accomplishments.associateBy { it.exerciseId }

                stalledStates.map { state ->
                    val ex = exMap[state.exerciseId]
                    val acc = accMap[state.exerciseId]
                    val name = ex?.name ?: state.exerciseId
                    val family = ex?.familyName ?: "exercise"
                    val weight = if (state.currentWeight > 0f) state.currentWeight else state.weightAtBest
                    val dateStr = acc?.maxOneRepMaxDate?.atZone(ZoneId.systemDefault())?.toLocalDate()?.toString()
                        ?: acc?.heaviestWeightDate?.atZone(ZoneId.systemDefault())?.toLocalDate()?.toString()
                        ?: "Recent"

                    StallItem(
                        exerciseId = state.exerciseId,
                        exerciseName = name,
                        currentWeightLbs = weight,
                        consecutiveMisses = state.consecutiveMisses,
                        lastDateStr = dateStr,
                        familyName = family,
                        swapSuggestion = "Swap to another $family implement inside family"
                    )
                }
            }.collect { stalls ->
                _uiState.update { it.copy(stallItems = stalls) }
            }
        }
    }

    private fun loadPrs() {
        viewModelScope.launch {
            combine(
                workoutRepository.getAllAccomplishments(),
                workoutRepository.getExerciseDefinitions()
            ) { allPrs, exercises ->
                val exerciseMap = exercises.associateBy { it.id }
                allPrs
                    .filter { it.heaviestWeightDate != null || it.bestClusterDate != null }
                    .sortedByDescending { 
                        maxOf(it.heaviestWeightDate ?: Instant.EPOCH, it.bestClusterDate ?: Instant.EPOCH) 
                    }
                    .take(12)
                    .map { pr ->
                        PrDisplayData(
                            exerciseId = pr.exerciseId,
                            exerciseName = exerciseMap[pr.exerciseId]?.name ?: "Unknown Exercise",
                            heaviestWeight = pr.heaviestWeight,
                            heaviestWeightReps = pr.heaviestWeightReps,
                            heaviestWeightDate = pr.heaviestWeightDate,
                            bestClusterReps = pr.bestClusterReps,
                            bestClusterWeight = pr.bestClusterWeight,
                            bestClusterDate = pr.bestClusterDate
                        )
                    }
            }.collect { displayPrs ->
                _uiState.update { it.copy(prs = displayPrs) }
            }
        }
    }

    private fun calculateStreak(dates: List<Instant>): Int {
        if (dates.isEmpty()) return 0
        val zone = ZoneId.systemDefault()
        val sortedDates = dates.map { it.atZone(zone).toLocalDate() }
            .distinct()
            .sortedDescending()
        
        var currentStreak = 0
        val today = LocalDate.now()
        
        if (sortedDates.first() != today && sortedDates.first() != today.minusDays(1)) {
            return 0
        }

        var checkDate = sortedDates.first()
        for (date in sortedDates) {
            if (date == checkDate) {
                currentStreak++
                checkDate = checkDate.minusDays(1)
            } else {
                break
            }
        }
        return currentStreak
    }

    private fun calculateHitRate(summaries: List<SessionSummary>, period: CodexPeriod) {
        val profile = _uiState.value.userProfile ?: return
        if (profile.scheduledDays.isEmpty()) return

        val (start, end) = getRangeForPeriod(period)
        val zone = ZoneId.systemDefault()
        
        val effectiveStart = if (period == CodexPeriod.ALL) {
            summaries.minOfOrNull { it.date }?.atStartOfDay(zone)?.toInstant() ?: start
        } else {
            start
        }

        var expectedCount = 0
        var check = effectiveStart.atZone(zone).toLocalDate()
        val endLocalDate = end.atZone(zone).toLocalDate()
        
        val scheduledDaysSet = profile.scheduledDays.map { it.dayOfWeek }.toSet()
        
        while (check.isBefore(endLocalDate) || check.isEqual(endLocalDate)) {
            if (scheduledDaysSet.contains(check.dayOfWeek.value)) {
                expectedCount++
            }
            check = check.plusDays(1)
        }

        if (expectedCount > 0) {
            val hitRate = (summaries.size.toFloat() / expectedCount).coerceIn(0f, 1f)
            _uiState.update { it.copy(hitRate = hitRate) }
        }
    }

    fun togglePreferNativeOverHeavy() {
        val next = !_uiState.value.preferNativeOverHeavy
        _uiState.update { it.copy(preferNativeOverHeavy = next) }
        viewModelScope.launch {
            workoutPreferencesDataStore.setPreferNativeOverHeavy(next)
        }
    }

    fun toggleStrengthCurveRepCap() {
        val next = if (_repCapFlow.value == null) StrengthCurveCalculator.DEFAULT_REP_CAP else null
        _repCapFlow.value = next
        _uiState.update { it.copy(strengthCurveRepCap = next) }
    }

    fun toggleStrengthBoardExpanded() {
        val next = !_uiState.value.isStrengthBoardExpanded
        _uiState.update { it.copy(isStrengthBoardExpanded = next) }
        viewModelScope.launch {
            dataStore.setCodexStrengthBoardExpanded(next)
        }
    }

    fun toggleStrengthCurvesExpanded() {
        val next = !_uiState.value.isStrengthCurvesExpanded
        _uiState.update { it.copy(isStrengthCurvesExpanded = next) }
        viewModelScope.launch {
            dataStore.setCodexStrengthCurvesExpanded(next)
        }
    }

    private fun loadMajorLiftStrengthCurves(period: CodexPeriod) {
        majorLiftCurvesJob?.cancel()
        val (start, end) = getRangeForPeriod(period)
        majorLiftCurvesJob = viewModelScope.launch {
            combine(
                workoutRepository.getCompletedWorkingSetsBetween(start, end),
                workoutRepository.getExerciseDefinitions(),
                workoutPreferencesDataStore.preferNativeOverHeavy,
                _repCapFlow
            ) { sets, exercises, preferNative, repCap ->
                StrengthCurveCalculator.buildMajorLiftSeries(
                    exercises = exercises,
                    sets = sets,
                    preferNativeOverHeavy = preferNative,
                    repCap = repCap
                )
            }.collect { curves ->
                _uiState.update { it.copy(majorLiftStrengthCurves = curves) }
            }
        }
    }

    @OptIn(ExperimentalCoroutinesApi::class)
    private fun loadMuscleMapSnapshot(period: CodexPeriod) {
        muscleMapJob?.cancel()
        val (start, end) = getRangeForPeriod(period)
        muscleMapJob = viewModelScope.launch {
            workoutPreferencesDataStore.preferNativeOverHeavy
                .flatMapLatest { preferNative ->
                    workoutRepository.getMuscleMapSnapshot(
                        from = start,
                        to = end,
                        preferNativeOverHeavy = preferNative
                    )
                }
                .collect { snapshot ->
                    _uiState.update { it.copy(muscleMapSnapshot = snapshot) }
                }
        }
    }

    private fun loadDossier(exerciseId: String, period: CodexPeriod = _uiState.value.selectedPeriod) {
        dossierJob?.cancel()
        dossierJob = viewModelScope.launch {
            val allRange = getRangeForPeriod(CodexPeriod.ALL)
            val periodRange = getRangeForPeriod(period)
            val logsFlow = workoutRepository.getLogsForExerciseBetween(exerciseId, allRange.first, allRange.second)
            val accFlow = workoutRepository.getAccomplishments(exerciseId)
            val progressionFlow = workoutRepository.getProgressionState(exerciseId)
            val sessionsFlow = workoutRepository.getSessionsBetween(allRange.first, allRange.second)
            val workingSetsFlow = workoutRepository.getCompletedWorkingSetsBetween(periodRange.first, periodRange.second)
            val exercisesFlow = workoutRepository.getExerciseDefinitions()
            val preferNativeFlow = workoutPreferencesDataStore.preferNativeOverHeavy

            val baseDataFlow = combine(
                logsFlow,
                accFlow,
                progressionFlow,
                sessionsFlow,
                exercisesFlow
            ) { logs, accomplishments, progression, allSessions, exercises ->
                DossierBaseInputs(
                    exercise = exercises.find { it.id == exerciseId },
                    logs = logs,
                    accomplishments = accomplishments,
                    progression = progression,
                    sessionSourcesById = allSessions.associate { it.first.id to it.first.source },
                    sessionDeloadById = allSessions.associate { it.first.id to it.first.isDeload }
                )
            }

            combine(
                baseDataFlow,
                workingSetsFlow,
                preferNativeFlow,
                _repCapFlow
            ) { base, workingSets, preferNative, repCap ->
                val exercise = base.exercise ?: return@combine null
                val e1rmSeries = StrengthCurveCalculator.buildSeriesForExercise(
                    exerciseId = exercise.id,
                    exerciseName = exercise.name,
                    familyId = exercise.familyId,
                    sets = workingSets,
                    preferNativeOverHeavy = preferNative,
                    repCap = repCap
                )
                processDossier(
                    exercise = exercise,
                    logs = base.logs,
                    accomplishments = base.accomplishments,
                    progression = base.progression,
                    sessionSourcesById = base.sessionSourcesById,
                    sessionDeloadById = base.sessionDeloadById,
                    preferNativeOverHeavy = preferNative,
                    e1rmSeries = e1rmSeries
                )
            }.collect { dossier ->
                if (dossier != null) {
                    _uiState.update { it.copy(dossier = dossier) }
                }
            }
        }
    }

    private data class DossierBaseInputs(
        val exercise: Exercise?,
        val logs: List<Pair<WorkoutLog, List<SetLog>>>,
        val accomplishments: ExerciseAccomplishments?,
        val progression: com.neon.ascent.core.domain.workout.models.ProgressionState?,
        val sessionSourcesById: Map<String, SessionSource>,
        val sessionDeloadById: Map<String, Boolean>
    )

    private fun processDossier(
        exercise: Exercise,
        logs: List<Pair<WorkoutLog, List<SetLog>>>,
        accomplishments: ExerciseAccomplishments?,
        progression: com.neon.ascent.core.domain.workout.models.ProgressionState?,
        sessionSourcesById: Map<String, SessionSource> = emptyMap(),
        sessionDeloadById: Map<String, Boolean> = emptyMap(),
        preferNativeOverHeavy: Boolean = true,
        e1rmSeries: StrengthCurveSeries? = null
    ): ExerciseDossier {
        val zone = ZoneId.systemDefault()
        val sessions = mutableListOf<DossierSession>()
        val mainWeightSeries = mutableListOf<StepPoint>()
        val widowmakerSeries = mutableListOf<StepPoint>()
        
        val isSquatQuad = exercise.movementType == com.neon.ascent.core.domain.workout.models.MovementType.QUAD_DOMINANT
        val effectiveLogs = StrengthCurveSourceFilter.filterLogsPreferringNative(
            logs = logs,
            sessionSourcesById = sessionSourcesById,
            preferNativeOverHeavy = preferNativeOverHeavy,
            zoneId = zone
        )

        effectiveLogs.reversed().forEach { (log, sets) ->
            val date = sets.firstOrNull()?.timestamp?.atZone(zone)?.toLocalDate() ?: return@forEach
            val completedSets = sets.filter { it.isCompleted }
            if (completedSets.isEmpty()) return@forEach
            val logSource = sessionSourcesById[log.sessionId] ?: SessionSource.NATIVE

            val clusterSets = completedSets.filter { it.clusterMiniSetIndex != null }
            val widowmakerSet = completedSets.find { it.type == SetType.WIDOWMAKER }
            val heavySet = completedSets.find { it.type == SetType.NORMAL || it.type == SetType.FAILURE || it.type == SetType.POWER }

            val isProbablyDeload = sessionDeloadById[log.sessionId]
                ?: (clusterSets.isEmpty() && completedSets.count { it.type == SetType.NORMAL } >= 3)

            if (clusterSets.isNotEmpty()) {
                val weight = clusterSets.first().weight
                val totalReps = clusterSets.sumOf { it.reps }
                val rir = clusterSets.mapNotNull { it.rir }.maxOrNull()
                sessions.add(DossierSession(date, weight, "$totalReps reps (Cluster)", rir, isDeload = isProbablyDeload, source = logSource))
                mainWeightSeries.add(StepPoint(date, weight, totalReps, isDeload = isProbablyDeload))
            } else if (isSquatQuad) {
                if (heavySet != null) {
                    mainWeightSeries.add(StepPoint(date, heavySet.weight, heavySet.reps, isDeload = isProbablyDeload))
                }
                if (widowmakerSet != null) {
                    widowmakerSeries.add(StepPoint(date, widowmakerSet.weight, widowmakerSet.reps, isDeload = isProbablyDeload))
                    sessions.add(DossierSession(date, widowmakerSet.weight, "${widowmakerSet.reps} reps (Widowmaker)", widowmakerSet.rir, isWidowmaker = true, isDeload = isProbablyDeload, source = logSource))
                }
                if (heavySet != null) {
                    sessions.add(DossierSession(date, heavySet.weight, "${heavySet.reps} reps (Heavy)", heavySet.rir, isDeload = isProbablyDeload, source = logSource))
                }
            } else {
                val topSet = completedSets.maxBy { it.weight }
                sessions.add(DossierSession(date, topSet.weight, "${topSet.reps} reps", topSet.rir, isDeload = isProbablyDeload, source = logSource))
                mainWeightSeries.add(StepPoint(date, topSet.weight, topSet.reps, isDeload = isProbablyDeload))
            }
        }

        val repRange = CyberCrappRules.getRepRange(exercise.movementType)
        
        val profile = _uiState.value.userProfile
        var incrementCopy: String? = null
        if (mainWeightSeries.isNotEmpty() && profile?.autoWeightIncrement == true) {
            val last = mainWeightSeries.last()
            if (last.reps >= repRange.max) {
                val nextLoad = ProgressionCalculator.calculateNextWeight(
                    currentWeight = last.value,
                    movementType = exercise.movementType,
                    profile = profile
                )
                val displayNext = if (nextLoad % 1f == 0f) nextLoad.toInt().toString() else "%.1f".format(nextLoad)
                val displayLast = if (last.value % 1f == 0f) last.value.toInt().toString() else "%.1f".format(last.value)
                incrementCopy = "Hit ${repRange.max} @ $displayLast -> next load $displayNext, min ${repRange.min}"
            }
        }

        // Progression Velocity & Target Weight Date Prediction
        val validPoints = mainWeightSeries.filter { !it.isDeload && it.value > 0f }
        val currentWeight = mainWeightSeries.lastOrNull()?.value ?: 0f
        val defaultTargetWeight = if (currentWeight > 0f) {
            (Math.ceil((currentWeight * 1.10f) / 5.0) * 5.0).toFloat()
        } else 0f

        var weeklyVelocity = 0f
        var predictedDate: LocalDate? = null
        var confidenceText: String? = null

        if (validPoints.size >= 2) {
            val firstP = validPoints.first()
            val lastP = validPoints.last()
            val daysDiff = ChronoUnit.DAYS.between(firstP.date, lastP.date).coerceAtLeast(1)
            val weeksDiff = daysDiff / 7.0f
            val weightDiff = lastP.value - firstP.value

            weeklyVelocity = if (weeksDiff >= 0.5f) (weightDiff / weeksDiff).coerceAtLeast(0f) else 0f

            if (weeklyVelocity > 0f && defaultTargetWeight > currentWeight) {
                val weeksNeeded = (defaultTargetWeight - currentWeight) / weeklyVelocity
                val daysNeeded = (weeksNeeded * 7).toLong().coerceAtLeast(1)
                predictedDate = lastP.date.plusDays(daysNeeded)
                confidenceText = "Based on $daysDiff-day trend (+${String.format(Locale.US, "%.1f", weeklyVelocity)} lbs/wk)"
            } else if (weightDiff <= 0f) {
                confidenceText = "Stalled or plateaud trend across $daysDiff days"
            }
        } else {
            confidenceText = "Insufficient session history for trend prediction"
        }

        return ExerciseDossier(
            exercise = exercise,
            accomplishments = accomplishments,
            sessions = sessions.sortedByDescending { it.date }.take(8),
            weightSeries = mainWeightSeries,
            widowmakerSeries = widowmakerSeries,
            repRange = repRange,
            nextIncrementCopy = incrementCopy,
            isStalled = ((progression?.consecutiveMisses ?: 0) >= 2) || (e1rmSeries?.stallSignal?.isStalled == true),
            weeklyVelocityLbs = weeklyVelocity,
            targetWeightLbs = defaultTargetWeight,
            predictedTargetDate = predictedDate,
            predictionConfidenceText = confidenceText,
            e1rmSeries = e1rmSeries
        )
    }

    fun setDossierTargetWeight(targetLbs: Float) {
        val currentDossier = _uiState.value.dossier ?: return
        val currentWeight = currentDossier.weightSeries.lastOrNull()?.value ?: 0f
        val velocity = currentDossier.weeklyVelocityLbs
        val lastDate = currentDossier.weightSeries.lastOrNull()?.date ?: LocalDate.now()

        val (predDate, conf) = if (velocity > 0f && targetLbs > currentWeight) {
            val weeks = (targetLbs - currentWeight) / velocity
            val days = (weeks * 7).toLong().coerceAtLeast(1)
            val date = lastDate.plusDays(days)
            date to "Based on trend (+${String.format(Locale.US, "%.1f", velocity)} lbs/wk)"
        } else {
            null to "Insufficient progression velocity for target estimation"
        }

        _uiState.update { state ->
            val updatedDossier = currentDossier.copy(
                targetWeightLbs = targetLbs,
                predictedTargetDate = predDate,
                predictionConfidenceText = conf
            )
            state.copy(dossier = updatedDossier)
        }
    }

    private fun getRangeForPeriod(period: CodexPeriod): Pair<Instant, Instant> {
        val localNow = LocalDate.now()
        val zone = ZoneId.systemDefault()
        val end = localNow.plusDays(1).atStartOfDay(zone).toInstant()
        
        val start = when (period) {
            CodexPeriod.SEVEN_DAYS -> localNow.minusDays(7).atStartOfDay(zone).toInstant()
            CodexPeriod.THIRTY_DAYS -> localNow.minusDays(30).atStartOfDay(zone).toInstant()
            CodexPeriod.NINETY_DAYS -> localNow.minusDays(90).atStartOfDay(zone).toInstant()
            CodexPeriod.YTD -> localNow.with(TemporalAdjusters.firstDayOfYear()).atStartOfDay(zone).toInstant()
            CodexPeriod.ALL -> Instant.ofEpochMilli(0L)
        }
        
        return start to end
    }
}

internal fun parseUnitSystem(raw: String?): UnitSystem? {
    val normalized = raw?.trim()?.uppercase(Locale.US) ?: return null
    return when (normalized) {
        "IMPERIAL", "LBS", "LB" -> UnitSystem.IMPERIAL
        "METRIC", "KG", "KGS" -> UnitSystem.METRIC
        else -> null
    }
}

internal fun resolveCodexUnitSystem(
    explicitPreferenceUnit: String?,
    characterUnits: String?,
    workoutProfileUnitSystem: UnitSystem?
): UnitSystem {
    return parseUnitSystem(explicitPreferenceUnit)
        ?: parseUnitSystem(characterUnits)
        ?: workoutProfileUnitSystem
        ?: UnitSystem.IMPERIAL
}

