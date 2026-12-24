package com.neon.ascent.feature.codex.ui

import androidx.compose.animation.AnimatedVisibility
import androidx.compose.foundation.*
import androidx.compose.foundation.gestures.detectDragGestures
import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.foundation.layout.*
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.foundation.lazy.*
import androidx.compose.foundation.lazy.grid.GridCells
import androidx.compose.foundation.lazy.grid.LazyHorizontalGrid
import androidx.compose.foundation.lazy.grid.items
import androidx.compose.foundation.lazy.grid.rememberLazyGridState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ArrowBack
import androidx.compose.material.icons.filled.*
import androidx.compose.material3.*
import androidx.compose.runtime.*
import com.neon.ascent.core.common.LocalNeonTheme
import com.neon.ascent.core.common.VisualMode
import androidx.hilt.navigation.compose.hiltViewModel
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.PathEffect
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import android.widget.Toast
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.window.Dialog
import com.neon.ascent.core.common.Scanlines
import com.neon.ascent.core.domain.backup.models.BackupScope
import com.neon.ascent.core.domain.codex.models.BiomarkerKeys
import com.neon.ascent.core.domain.codex.models.BiomarkerSample
import com.neon.ascent.core.domain.codex.models.BiomarkerStatus
import com.neon.ascent.core.domain.workout.models.SessionSource
import com.neon.ascent.feature.codex.ui.importer.HeavyImportSheet
import com.neon.ascent.feature.codex.ui.importer.HeavyImportViewModel
import com.neon.ascent.feature.codex.ui.importer.HeavySourcePill
import com.neon.ascent.feature.codex.ui.importer.rememberHeavyCsvPickerLauncher
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.layout.ContentScale
import coil.compose.AsyncImage
import kotlin.math.abs
import com.neon.ascent.core.common.NeonCyan
import com.neon.ascent.core.common.NeonPink
import com.neon.ascent.core.domain.labs.models.Diet
import com.neon.ascent.core.domain.labs.models.BiohackingProtocol
import com.neon.ascent.core.domain.labs.models.BiohackingProtocolOverride
import com.neon.ascent.core.domain.labs.models.Supplement
import com.neon.ascent.core.domain.labs.models.SupplementOverride
import com.neon.ascent.core.domain.goals.models.AscensionDirective
import com.neon.ascent.core.domain.goals.models.PriorityTier
import java.time.LocalDate
import java.time.LocalTime
import java.time.format.DateTimeFormatter
import java.time.Instant
import java.time.temporal.ChronoUnit
import java.time.temporal.TemporalAdjusters
import java.util.Locale
import kotlin.math.roundToInt

@OptIn(ExperimentalMaterial3Api::class, ExperimentalFoundationApi::class)
@Composable
fun CodexScreen(
    onBack: () -> Unit,
    chronicleContent: @Composable () -> Unit,
    onDirectiveClick: ((String) -> Unit)? = null,
    onForgeClick: (() -> Unit)? = null,
    onRequestNutritionPermission: (() -> Unit)? = null,
    viewModel: CodexViewModel = hiltViewModel(),
    heavyImportViewModel: HeavyImportViewModel = hiltViewModel()
) {
    val context = LocalContext.current
    val uiState by viewModel.uiState.collectAsState()
    val importUiState by heavyImportViewModel.uiState.collectAsState()
    var showExportDialog by remember { mutableStateOf(false) }

    val launchHeavyCsvPicker = rememberHeavyCsvPickerLauncher(
        onCsvLoaded = { displayName, csvText ->
            heavyImportViewModel.parseCsvContent(
                fileName = displayName,
                csvContent = csvText
            )
        },
        onReadIssue = { message ->
            heavyImportViewModel.reportFileReadIssue(message)
        }
    )

    val createDocumentLauncher = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.CreateDocument("application/json")
    ) { uri ->
        uri?.let { contentUri ->
            viewModel.exportJsonEvent.replayCache.lastOrNull()?.let { json ->
                context.contentResolver.openOutputStream(contentUri)?.use { out ->
                    out.write(json.toByteArray(Charsets.UTF_8))
                }
                Toast.makeText(context, "Neural logs exported successfully", Toast.LENGTH_SHORT).show()
            }
        }
    }

    LaunchedEffect(Unit) {
        viewModel.exportJsonEvent.collect { _ ->
            createDocumentLauncher.launch("neural_archive_export_${System.currentTimeMillis()}.json")
        }
    }

    if (showExportDialog) {
        ExportLogsPromptDialog(
            onDismiss = { showExportDialog = false },
            onExport = { scope ->
                viewModel.exportLogs(scope)
                showExportDialog = false
            }
        )
    }

    if (uiState.selectedExerciseId != null) {
        ExerciseDossierPane(
            uiState = uiState,
            onBack = { viewModel.selectExercise(null) },
            onSetTargetWeight = { viewModel.setDossierTargetWeight(it) },
            onTogglePreferNativeOverHeavy = { viewModel.togglePreferNativeOverHeavy() },
            onPeriodSelected = { viewModel.selectPeriod(it) },
            onToggleRepCap = { viewModel.toggleStrengthCurveRepCap() }
        )
    } else if (uiState.selectedMarkerKey != null) {
        MarkerDossierPane(
            uiState = uiState,
            onBack = { viewModel.selectMarker(null) },
            onAddSample = { value, date, notes ->
                val marker = uiState.latestBiomarkers.find { it.latest.markerKey == uiState.selectedMarkerKey }?.latest
                if (marker != null) {
                    viewModel.addBiomarkerSample(
                        marker.markerKey,
                        marker.displayName,
                        value,
                        marker.unit,
                        date,
                        notes
                    )
                }
            },
            onDeleteSample = { viewModel.deleteBiomarkerSample(it) }
        )
    } else {
        Scaffold(
            topBar = {
                var showMenu by remember { mutableStateOf(false) }
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .background(MaterialTheme.colorScheme.background)
                        .statusBarsPadding()
                        .padding(horizontal = 16.dp, vertical = 12.dp),
                    horizontalArrangement = Arrangement.SpaceBetween,
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Box(modifier = Modifier.size(48.dp)) // Spacer for center alignment

                    Text(
                        text = "NEURAL_ARCHIVE",
                        color = MaterialTheme.colorScheme.primary,
                        fontFamily = FontFamily.Monospace,
                        fontWeight = FontWeight.Black,
                        fontSize = 20.sp,
                        letterSpacing = 2.sp
                    )

                    Box {
                        IconButton(onClick = { showMenu = true }) {
                            Icon(Icons.Default.MoreVert, contentDescription = "OPTIONS", tint = MaterialTheme.colorScheme.primary)
                        }
                        DropdownMenu(
                            expanded = showMenu,
                            onDismissRequest = { showMenu = false },
                            modifier = Modifier.background(LocalNeonTheme.current.surface)
                        ) {
                            DropdownMenuItem(
                                text = {
                                    Text(
                                        "IMPORT_HEAVY (.CSV)",
                                        color = LocalNeonTheme.current.ink,
                                        fontSize = 12.sp,
                                        fontFamily = FontFamily.Monospace
                                    )
                                },
                                onClick = {
                                    showMenu = false
                                    heavyImportViewModel.openImportSheet()
                                }
                            )
                            DropdownMenuItem(
                                text = {
                                    Text(
                                        if (uiState.preferNativeOverHeavy) {
                                            "PREFER_NATIVE_SESSIONS: ON"
                                        } else {
                                            "PREFER_NATIVE_SESSIONS: OFF"
                                        },
                                        color = LocalNeonTheme.current.ink,
                                        fontSize = 12.sp,
                                        fontFamily = FontFamily.Monospace
                                    )
                                },
                                onClick = {
                                    viewModel.togglePreferNativeOverHeavy()
                                    showMenu = false
                                }
                            )
                            DropdownMenuItem(
                                text = {
                                    Text(
                                        "EXPORT_LOGS (.JSON)",
                                        color = LocalNeonTheme.current.ink,
                                        fontSize = 12.sp,
                                        fontFamily = FontFamily.Monospace
                                    )
                                },
                                onClick = {
                                    showExportDialog = true
                                    showMenu = false
                                }
                            )
                        }
                    }
                }
            },
            containerColor = MaterialTheme.colorScheme.background
        ) { padding ->
            Column(
                modifier = Modifier
                    .fillMaxSize()
                    .padding(padding)
            ) {
                // Directives Panel
                CodexDirectivesPanel(
                    directives = uiState.activeDirectives,
                    showDensityBanner = uiState.showDensityBanner,
                    densityNoteMessage = uiState.densityNoteMessage,
                    onDismissDensityBanner = { viewModel.dismissDensityBanner() },
                    onDirectiveClick = { directiveId -> onDirectiveClick?.invoke(directiveId) },
                    onForgeClick = onForgeClick
                )

                // Wing Switcher
                WingSwitcher(
                    selectedWing = uiState.activeWing,
                    onWingSelected = { viewModel.selectWing(it) }
                )

                Box(modifier = Modifier.weight(1f)) {
                    Scanlines(intensity = 0.05f)
                    
                    when (uiState.activeWing) {
                        CodexWing.OPS_LOG -> OpsLogWing(
                            period = uiState.selectedPeriod,
                            sessionCount = uiState.sessionCount,
                            uiState = uiState,
                            isLoading = uiState.isLoading,
                            onPeriodSelected = { viewModel.selectPeriod(it) },
                            onSubPanelSelected = { viewModel.selectOpsLogSubPanel(it) },
                            onTogglePreferNativeOverHeavy = { viewModel.togglePreferNativeOverHeavy() },
                            onExerciseSelected = { viewModel.selectExercise(it) },
                            onQueryChanged = { viewModel.updateSearchQuery(it) },
                            onSelectSession = { viewModel.selectSession(it) },
                            onToggleStrengthProgressPercentage = { viewModel.toggleStrengthProgressPercentage() },
                            onToggleStrengthBoardExpanded = { viewModel.toggleStrengthBoardExpanded() },
                            onToggleStrengthCurvesExpanded = { viewModel.toggleStrengthCurvesExpanded() },
                            onImportHeavyCsv = { heavyImportViewModel.openImportSheet() }
                        )
                        CodexWing.VITALS -> VitalsWing(
                            uiState = uiState,
                            isLoading = uiState.isLoading,
                            onGroupSelected = { viewModel.selectVitalsGroup(it) },
                            onTypeSelected = { viewModel.selectVitalsType(it) },
                            onPeriodSelected = { viewModel.selectPeriod(it) },
                            onGlucoseSubjectSelected = { viewModel.selectGlucoseSubject(it) },
                            onQuickStampRite = { kind, dur -> viewModel.recordQuickStampRite(kind, dur) },
                            onBfMethodSelected = { viewModel.selectBfMethod(it) },
                            onBpPositionSelected = { viewModel.selectBpPosition(it) },
                            onDeleteSample = { viewModel.deleteBodySample(it) },
                            onUpdateBpSample = { id, sys, dia, pos, date, time, note ->
                                viewModel.updateBloodPressureSample(id, sys, dia, pos, date, time, note)
                            },
                            onRequestNutritionPermission = { onRequestNutritionPermission?.invoke() },
                            onAddWeightSample = { valKg, date, time, note ->
                                viewModel.addBodySample(
                                    metric = "WEIGHT",
                                    value = valKg,
                                    unit = "KG",
                                    date = date,
                                    time = time,
                                    note = note
                                )
                            },
                            onAddBfSample = { valPct, method, date, time, note ->
                                viewModel.addBodySample(
                                    metric = "BF_PCT",
                                    value = valPct,
                                    unit = "PCT",
                                    method = method,
                                    date = date,
                                    time = time,
                                    note = note
                                )
                            },
                            onAddBpSample = { sys, dia, pos, date, time, note ->
                                viewModel.addBloodPressureSample(
                                    systolicMmHg = sys,
                                    diastolicMmHg = dia,
                                    position = pos,
                                    date = date,
                                    time = time,
                                    note = note
                                )
                            }
                        )
                        CodexWing.STACK -> StackWing(
                            uiState = uiState,
                            isLoading = uiState.isLoading,
                            onSubPanelSelected = { viewModel.selectStackSubPanel(it) },
                            onMarkerSelected = { viewModel.selectMarker(it) },
                            onAddBiomarkerSample = { key, name, value, unit, date, notes, source ->
                                viewModel.addBiomarkerSample(key, name, value, unit, date, notes, source)
                            },
                            onDietFilterSelected = { viewModel.selectOutcomeDomainFilter(it) },
                            onDietSelected = { viewModel.selectDietDetail(it) },
                            onSetActiveDiet = { viewModel.setActiveDiet(it) },
                            onDismissDietDetail = { viewModel.selectDietDetail(null) },
                            onProtocolFilterSelected = { viewModel.selectProtocolOutcomeDomainFilter(it) },
                            onProtocolSelected = { viewModel.selectProtocolDetail(it) },
                            onToggleActiveProtocol = { viewModel.toggleActiveProtocol(it) },
                            onUpdateProtocolOverride = { id, override -> viewModel.updateProtocolOverride(id, override) },
                            onDismissProtocolDetail = { viewModel.selectProtocolDetail(null) },
                            onSupplementFilterSelected = { viewModel.selectSupplementOutcomeDomainFilter(it) },
                            onSupplementSearchQueryChanged = { viewModel.selectSupplementSearchQuery(it) },
                            onSupplementSelected = { viewModel.selectSupplementDetail(it) },
                            onToggleActiveStack = { viewModel.toggleSupplementInActiveStack(it) },
                            onUpdateSupplementOverride = { id, override -> viewModel.updateSupplementOverride(id, override) },
                            onDismissSupplementDetail = { viewModel.selectSupplementDetail(null) }
                        )
                        CodexWing.CHRONICLE -> chronicleContent()
                    }
                }

                uiState.selectedSessionDetail?.let { sessionDetail ->
                    SessionDetailSheet(
                        sessionDetail = sessionDetail,
                        onDismiss = { viewModel.dismissSessionDetail() }
                    )
                }

                if (importUiState.isSheetOpen) {
                    HeavyImportSheet(
                        uiState = importUiState,
                        onPickCsvFile = launchHeavyCsvPicker,
                        onDismiss = { heavyImportViewModel.dismissSheet() },
                        onProceedFromPreview = { heavyImportViewModel.proceedFromPreview() },
                        onOpenResolveUnknowns = { heavyImportViewModel.openResolveUnknowns() },
                        onBackToPreview = { heavyImportViewModel.backToPreview() },
                        onSetExerciseResolution = { normTitle, resolution ->
                            heavyImportViewModel.setExerciseResolution(normTitle, resolution)
                        },
                        onClearExerciseResolution = { normTitle ->
                            heavyImportViewModel.clearExerciseResolution(normTitle)
                        },
                        onProceedFromUnknowns = { heavyImportViewModel.proceedFromUnknowns() },
                        onSelectOverlapResolution = { resolution ->
                            heavyImportViewModel.selectOverlapResolution(resolution)
                        },
                        onConfirmOverlapChoice = { resolution ->
                            heavyImportViewModel.confirmOverlapChoice(resolution)
                        }
                    )
                }
            }
        }
    }
}

@Composable
fun WingSwitcher(
    selectedWing: CodexWing,
    onWingSelected: (CodexWing) -> Unit
) {
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .padding(horizontal = 16.dp, vertical = 8.dp)
            .background(MaterialTheme.colorScheme.surface, RoundedCornerShape(4.dp))
            .padding(2.dp)
            .semantics { contentDescription = "ARCHIVE_WING_SWITCHER" }
    ) {
        CodexWing.entries.forEach { wing ->
            val isSelected = selectedWing == wing
            Box(
                modifier = Modifier
                    .weight(1f)
                    .height(32.dp)
                    .background(
                        if (isSelected) MaterialTheme.colorScheme.primary else Color.Transparent,
                        RoundedCornerShape(2.dp)
                    )
                    .clickable(
                        onClick = { onWingSelected(wing) },
                        onClickLabel = "SWITCH_TO_${wing.name}"
                    ),
                contentAlignment = Alignment.Center
            ) {
                Text(
                    text = wing.name.replace("_", " "),
                    color = if (isSelected) MaterialTheme.colorScheme.background else Color.Gray,
                    fontSize = 10.sp,
                    fontWeight = FontWeight.Black,
                    fontFamily = FontFamily.Monospace
                )
            }
        }
    }
}

@Composable
fun OpsLogWing(
    period: CodexPeriod,
    sessionCount: Int,
    uiState: CodexUiState,
    isLoading: Boolean = false,
    onPeriodSelected: (CodexPeriod) -> Unit,
    onSubPanelSelected: (CodexOpsLogSubPanel) -> Unit = {},
    onTogglePreferNativeOverHeavy: () -> Unit = {},
    onExerciseSelected: (String) -> Unit,
    onQueryChanged: (String) -> Unit,
    onSelectSession: (String) -> Unit = {},
    onToggleStrengthProgressPercentage: () -> Unit = {},
    onToggleStrengthBoardExpanded: () -> Unit = {},
    onToggleStrengthCurvesExpanded: () -> Unit = {},
    onImportHeavyCsv: () -> Unit = {}
) {
    if (isLoading) {
        LoadingWing("SCANNING_OPS_LOG")
        return
    }
    val isImperial = uiState.isImperial

    Column(modifier = Modifier.fillMaxSize()) {
        OpsLogSubPanelSwitcher(
            selectedSubPanel = uiState.activeOpsLogSubPanel,
            onSubPanelSelected = onSubPanelSelected,
            modifier = Modifier.padding(horizontal = 16.dp, vertical = 8.dp)
        )

        if (uiState.activeOpsLogSubPanel == CodexOpsLogSubPanel.MUSCLE_MAP) {
            MuscleMapPanel(
                snapshot = uiState.muscleMapSnapshot,
                selectedPeriod = period,
                preferNativeOverHeavy = uiState.preferNativeOverHeavy,
                isImperial = isImperial,
                onPeriodSelected = onPeriodSelected,
                onTogglePreferNativeOverHeavy = onTogglePreferNativeOverHeavy,
                modifier = Modifier.weight(1f)
            )
            return
        }

        Column(
            modifier = Modifier
                .weight(1f)
                .fillMaxWidth()
                .verticalScroll(rememberScrollState())
                .padding(horizontal = 16.dp, vertical = 8.dp)
        ) {
        // Period Chips
        Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.SpaceBetween,
            verticalAlignment = Alignment.CenterVertically
        ) {
            LazyRow(
                horizontalArrangement = Arrangement.spacedBy(8.dp),
                modifier = Modifier.weight(1f)
            ) {
                items(CodexPeriod.entries) { p ->
                    val isSelected = period == p
                    Surface(
                        onClick = { onPeriodSelected(p) },
                        shape = RoundedCornerShape(4.dp),
                        color = if (isSelected) Color(0xFF00CCFF).copy(alpha = 0.2f) else Color.Transparent,
                        border = BorderStroke(
                            1.dp, 
                            if (isSelected) Color(0xFF00CCFF) else Color.DarkGray
                        ),
                        modifier = Modifier.semantics { contentDescription = "PERIOD_${p.label}" }
                    ) {
                        Text(
                            text = p.label,
                            color = if (isSelected) Color(0xFF00CCFF) else Color.Gray,
                            fontSize = 12.sp,
                            fontWeight = FontWeight.Bold,
                            fontFamily = FontFamily.Monospace,
                            modifier = Modifier.padding(horizontal = 12.dp, vertical = 6.dp)
                        )
                    }
                }
            }

            var showPicker by remember { mutableStateOf(false) }
            IconButton(onClick = { showPicker = true }) {
                Icon(Icons.Default.Search, contentDescription = "PICKER", tint = MaterialTheme.colorScheme.primary)
            }
            
            if (showPicker) {
                ExercisePicker(
                    uiState = uiState,
                    onDismiss = { showPicker = false },
                    onSelect = { 
                        onExerciseSelected(it)
                        showPicker = false
                    },
                    onQueryChanged = onQueryChanged
                )
            }
        }

        Spacer(modifier = Modifier.height(24.dp))

        // Heatmap
        SectionHeader("SESSION_HEATMAP")
        SessionHeatmap(uiState.sessionSummaries, period, onSelectSession = onSelectSession)

        Spacer(modifier = Modifier.height(24.dp))

        // Strength Board (collapsible, persists last state)
        CollapsibleSectionHeader(
            text = "STRENGTH_BOARD",
            expanded = uiState.isStrengthBoardExpanded,
            summary = if (!uiState.isStrengthBoardExpanded && uiState.strengthBoard.rows.isNotEmpty()) {
                "${uiState.strengthBoard.rows.size} PILLARS"
            } else {
                null
            },
            onToggle = onToggleStrengthBoardExpanded
        )
        AnimatedVisibility(visible = uiState.isStrengthBoardExpanded) {
            StrengthBoardCard(
                boardState = uiState.strengthBoard,
                isImperial = isImperial,
                onToggleProgressPercentage = onToggleStrengthProgressPercentage
            )
        }

        Spacer(modifier = Modifier.height(24.dp))

        // Major Lift Strength Curves (collapsible, persists last state)
        CollapsibleSectionHeader(
            text = "STRENGTH_CURVES",
            expanded = uiState.isStrengthCurvesExpanded,
            summary = if (!uiState.isStrengthCurvesExpanded) {
                "${uiState.majorLiftStrengthCurves.size} LIFTS"
            } else {
                null
            },
            onToggle = onToggleStrengthCurvesExpanded
        )
        AnimatedVisibility(visible = uiState.isStrengthCurvesExpanded) {
            MajorLiftSparklinesCard(
                curves = uiState.majorLiftStrengthCurves,
                repCap = uiState.strengthCurveRepCap,
                preferNativeOverHeavy = uiState.preferNativeOverHeavy,
                isImperial = isImperial,
                onSelectExercise = onExerciseSelected
            )
        }

        Spacer(modifier = Modifier.height(24.dp))

        // Stall Cards
        SectionHeader("STALL_DOSSIER")
        StallCardsSection(uiState.stallItems)

        Spacer(modifier = Modifier.height(24.dp))

        // Protocol Metrics
        SectionHeader("PROTOCOL_SYNC")
        Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(12.dp)) {
            ProtocolMetric("HIT_RATE", "${(uiState.hitRate * 100).toInt()}%", MaterialTheme.colorScheme.primary, Modifier.weight(1f))
            ProtocolMetric("ROTATION", "${uiState.sessionSummaries.filter { it.date.isAfter(LocalDate.now().minusDays(9)) }.size}/3", Color(0xFF00CCFF), Modifier.weight(1f))
        }
        Text(
            "Target: ~2x per muscle / 8-9 days",
            color = Color.DarkGray,
            fontSize = 9.sp,
            fontFamily = FontFamily.Monospace,
            modifier = Modifier.padding(top = 4.dp)
        )

        Spacer(modifier = Modifier.height(24.dp))

        // Muscle Frequency
        if (uiState.muscleFrequency.isNotEmpty()) {
            SectionHeader("MUSCLE_FOCUS // LAST_9D")
            MuscleFrequencyRow(uiState.muscleFrequency)
            Spacer(modifier = Modifier.height(24.dp))
        }

        // Summary Stats
        SectionHeader("SUMMARY_ANALYSIS")
        Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(16.dp)) {
            StatBox(
                label = "STREAK",
                value = "${uiState.streak}",
                subValue = "DAYS",
                icon = Icons.Default.Whatshot,
                color = Color(0xFFFF5F1F),
                modifier = Modifier.weight(1f)
            )
            StatBox(
                label = "TOTAL_VOL",
                value = formatVolume(uiState.totalVolume),
                subValue = "LBS",
                icon = Icons.Default.FitnessCenter,
                color = Color(0xFF00CCFF),
                modifier = Modifier.weight(1f)
            )
        }

        Spacer(modifier = Modifier.height(24.dp))

        // Calendar Stats
        Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(12.dp)) {
            CalendarStat("WEEK", uiState.weekCount, Modifier.weight(1f))
            CalendarStat("MONTH", uiState.monthCount, Modifier.weight(1f))
            CalendarStat("YEAR", uiState.yearCount, Modifier.weight(1f))
        }

        Spacer(modifier = Modifier.height(32.dp))

        // PR Rail
        if (uiState.prs.isNotEmpty()) {
            SectionHeader("PERSONAL_RECORDS // ARCHIVE")
            PrRail(uiState.prs, onSelect = onExerciseSelected)
            Spacer(modifier = Modifier.height(32.dp))
        }

        // Session History List
        if (uiState.sessionSummaries.isNotEmpty()) {
            val importTheme = LocalNeonTheme.current
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically
            ) {
                Box(modifier = Modifier.weight(1f)) {
                    SectionHeader("SESSION_HISTORY // ACTIVITY_LOG")
                }
                OutlinedButton(
                    onClick = onImportHeavyCsv,
                    shape = RoundedCornerShape(4.dp),
                    border = BorderStroke(1.dp, importTheme.hairline),
                    contentPadding = PaddingValues(horizontal = 10.dp, vertical = 4.dp),
                    colors = ButtonDefaults.outlinedButtonColors(contentColor = importTheme.accent)
                ) {
                    Icon(
                        imageVector = Icons.Default.UploadFile,
                        contentDescription = null,
                        modifier = Modifier.size(13.dp)
                    )
                    Spacer(modifier = Modifier.width(6.dp))
                    Text(
                        text = "IMPORT CSV",
                        fontSize = 10.sp,
                        fontFamily = FontFamily.Monospace,
                        fontWeight = FontWeight.Bold
                    )
                }
            }
            uiState.sessionSummaries.forEach { summary ->
                SessionRow(summary, onClick = { onSelectSession(summary.sessionId) })
            }
        }

        if (sessionCount == 0) {
            val emptyTheme = LocalNeonTheme.current
            Spacer(modifier = Modifier.height(64.dp))
            Box(modifier = Modifier.fillMaxWidth(), contentAlignment = Alignment.Center) {
                Column(horizontalAlignment = Alignment.CenterHorizontally) {
                    Icon(
                        Icons.Default.History, 
                        contentDescription = null, 
                        tint = emptyTheme.inkMuted,
                        modifier = Modifier.size(48.dp)
                    )
                    Spacer(modifier = Modifier.height(16.dp))
                    Text(
                        "0 sessions in this window.",
                        color = emptyTheme.ink,
                        fontSize = 14.sp,
                        fontFamily = FontFamily.Monospace
                    )
                    Text(
                        "Open OPS and the archive writes itself.",
                        color = emptyTheme.inkMuted,
                        fontSize = 12.sp,
                        fontFamily = FontFamily.Monospace
                    )
                    Spacer(modifier = Modifier.height(16.dp))
                    OutlinedButton(
                        onClick = onImportHeavyCsv,
                        shape = RoundedCornerShape(4.dp),
                        border = BorderStroke(1.dp, emptyTheme.accent.copy(alpha = 0.6f)),
                        colors = ButtonDefaults.outlinedButtonColors(contentColor = emptyTheme.accent)
                    ) {
                        Icon(
                            imageVector = Icons.Default.UploadFile,
                            contentDescription = null,
                            modifier = Modifier.size(15.dp)
                        )
                        Spacer(modifier = Modifier.width(8.dp))
                        Text(
                            text = "IMPORT HEAVY CSV",
                            fontSize = 11.sp,
                            fontFamily = FontFamily.Monospace,
                            fontWeight = FontWeight.Bold
                        )
                    }
                }
            }
        }
        
        Spacer(modifier = Modifier.height(80.dp))
        }
    }
}

@Composable
fun VitalsWing(
    uiState: CodexUiState,
    isLoading: Boolean = false,
    viewModel: CodexViewModel = hiltViewModel(),
    onGroupSelected: (VitalsGroup) -> Unit = {},
    onTypeSelected: (VitalsType) -> Unit = {},
    onPeriodSelected: (CodexPeriod) -> Unit = {},
    onGlucoseSubjectSelected: (String) -> Unit = {},
    onQuickStampRite: (String, Int) -> Unit = { _, _ -> },
    onBfMethodSelected: (String) -> Unit = {},
    onBpPositionSelected: (String) -> Unit = {},
    onDeleteSample: (String) -> Unit = {},
    onUpdateBpSample: (String, Double, Double, String, LocalDate, LocalTime, String?) -> Unit = { _, _, _, _, _, _, _ -> },
    onAddWeightSample: (Double, LocalDate, LocalTime, String?) -> Unit = { _, _, _, _ -> },
    onAddBfSample: (Double, String, LocalDate, LocalTime, String?) -> Unit = { _, _, _, _, _ -> },
    onAddBpSample: (Double, Double, String, LocalDate, LocalTime, String?) -> Unit = { _, _, _, _, _, _ -> },
    onRequestNutritionPermission: () -> Unit = {}
) {
    if (isLoading) {
        LoadingWing("SYNCING_BIOMETRICS")
        return
    }
    var showRecordDialog by remember { mutableStateOf(false) }
    var selectedEditingBpEntry by remember { mutableStateOf<BodyEntryItem?>(null) }
    val isImperial = uiState.isImperial
    val theme = LocalNeonTheme.current
    val isCyber = theme.mode == VisualMode.CYBER

    Column(
        modifier = Modifier
            .fillMaxSize()
            .verticalScroll(rememberScrollState())
            .padding(16.dp)
    ) {
        // Period Chips
        LazyRow(
            horizontalArrangement = Arrangement.spacedBy(8.dp),
            modifier = Modifier.fillMaxWidth()
        ) {
            items(CodexPeriod.entries) { p ->
                val isSelected = uiState.selectedPeriod == p
                val selectedChipBg = if (theme.mode == VisualMode.STEVE) {
                    theme.ink
                } else {
                    theme.accent.copy(alpha = 0.2f)
                }
                val selectedChipText = if (theme.mode == VisualMode.STEVE) {
                    theme.canvas
                } else {
                    theme.accent
                }
                Surface(
                    onClick = { onPeriodSelected(p) },
                    shape = RoundedCornerShape(4.dp),
                    color = if (isSelected) selectedChipBg else Color.Transparent,
                    border = BorderStroke(
                        1.dp,
                        if (isSelected) theme.accent else theme.hairline
                    ),
                    modifier = Modifier.semantics { contentDescription = "PERIOD_${p.label}" }
                ) {
                    Text(
                        text = p.label,
                        color = if (isSelected) selectedChipText else theme.inkMuted,
                        fontSize = 12.sp,
                        fontWeight = FontWeight.Bold,
                        fontFamily = FontFamily.Monospace,
                        modifier = Modifier.padding(horizontal = 12.dp, vertical = 6.dp)
                    )
                }
            }
        }

        Spacer(modifier = Modifier.height(16.dp))

        // Group Selector Chips
        LazyRow(
            horizontalArrangement = Arrangement.spacedBy(8.dp),
            modifier = Modifier.fillMaxWidth()
        ) {
            items(VitalsGroup.entries) { group ->
                val isSelected = uiState.vitalsGroup == group
                FilterChip(
                    selected = isSelected,
                    onClick = { onGroupSelected(group) },
                    modifier = Modifier.semantics { contentDescription = "VITALS_GROUP_${group.name}" },
                    label = {
                        Text(
                            group.label,
                            fontSize = 11.sp,
                            fontFamily = FontFamily.Monospace,
                            fontWeight = if (isSelected) FontWeight.Black else FontWeight.Normal
                        )
                    },
                    colors = FilterChipDefaults.filterChipColors(
                        selectedContainerColor = if (theme.mode == VisualMode.STEVE) theme.ink else theme.accent.copy(alpha = 0.25f),
                        selectedLabelColor = when (theme.mode) {
                            VisualMode.STEVE -> theme.canvas
                            VisualMode.PILOT -> theme.ink
                            VisualMode.CYBER -> theme.accent
                        },
                        labelColor = if (theme.mode == VisualMode.CYBER) Color(0xFF8AA1AE) else theme.inkMuted
                    ),
                    border = FilterChipDefaults.filterChipBorder(
                        enabled = true,
                        selected = isSelected,
                        borderColor = theme.hairline,
                        selectedBorderColor = theme.accent
                    )
                )
            }
        }

        // Sub-type selector and controls when BODY group is active
        if (uiState.vitalsGroup == VitalsGroup.BODY) {
            Spacer(modifier = Modifier.height(12.dp))
            LazyRow(
                horizontalArrangement = Arrangement.spacedBy(8.dp),
                modifier = Modifier.fillMaxWidth()
            ) {
                items(listOf(VitalsType.BLOOD_PRESSURE, VitalsType.WEIGHT, VitalsType.BF_PCT, VitalsType.BODY_MEASUREMENTS)) { type ->
                    val isSelected = uiState.vitalsType == type
                    FilterChip(
                        selected = isSelected,
                        onClick = { onTypeSelected(type) },
                        label = {
                            Text(
                                type.label,
                                fontSize = 9.sp,
                                fontFamily = FontFamily.Monospace,
                                fontWeight = if (isSelected) FontWeight.Bold else FontWeight.Normal
                            )
                        },
                        colors = FilterChipDefaults.filterChipColors(
                            selectedContainerColor = Color(0xFF00CCFF).copy(alpha = 0.2f),
                            selectedLabelColor = Color(0xFF00CCFF),
                            labelColor = Color.Gray
                        ),
                        border = FilterChipDefaults.filterChipBorder(
                            enabled = true,
                            selected = isSelected,
                            borderColor = Color.DarkGray,
                            selectedBorderColor = Color(0xFF00CCFF)
                        )
                    )
                }
            }

            // Posture Chips for BLOOD_PRESSURE
            if (uiState.vitalsType == VitalsType.BLOOD_PRESSURE) {
                Spacer(modifier = Modifier.height(12.dp))
                Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    listOf("SITTING", "STANDING").forEach { pos ->
                        val isSelected = uiState.selectedBpPosition == pos
                        FilterChip(
                            selected = isSelected,
                            onClick = { onBpPositionSelected(pos) },
                            label = {
                                Text(
                                    text = "POSTURE: $pos",
                                    fontSize = 9.sp,
                                    fontFamily = FontFamily.Monospace,
                                    fontWeight = if (isSelected) FontWeight.Bold else FontWeight.Normal
                                )
                            },
                            colors = FilterChipDefaults.filterChipColors(
                                selectedContainerColor = Color(0xFF00CCFF).copy(alpha = 0.2f),
                                selectedLabelColor = Color(0xFF00CCFF),
                                labelColor = Color.Gray
                            ),
                            border = FilterChipDefaults.filterChipBorder(
                                enabled = true,
                                selected = isSelected,
                                borderColor = Color.DarkGray,
                                selectedBorderColor = Color(0xFF00CCFF)
                            )
                        )
                    }
                }
            }

            // BF% Method Chips (shown only when BF_PCT is selected and multiple methods exist)
            if (uiState.vitalsType == VitalsType.BF_PCT && uiState.availableBfMethods.size > 1) {
                Spacer(modifier = Modifier.height(12.dp))
                LazyRow(
                    horizontalArrangement = Arrangement.spacedBy(6.dp),
                    modifier = Modifier.fillMaxWidth()
                ) {
                    items(uiState.availableBfMethods) { method ->
                        val isSelected = uiState.selectedBfMethod == method
                        FilterChip(
                            selected = isSelected,
                            onClick = { onBfMethodSelected(method) },
                            label = {
                                Text(
                                    text = "METHOD: $method",
                                    fontSize = 9.sp,
                                    fontFamily = FontFamily.Monospace,
                                    fontWeight = if (isSelected) FontWeight.Bold else FontWeight.Normal
                                )
                            },
                            colors = FilterChipDefaults.filterChipColors(
                                selectedContainerColor = Color(0xFFFF0088).copy(alpha = 0.2f),
                                selectedLabelColor = Color(0xFFFF0088),
                                labelColor = Color.Gray
                            ),
                            border = FilterChipDefaults.filterChipBorder(
                                enabled = true,
                                selected = isSelected,
                                borderColor = Color.DarkGray,
                                selectedBorderColor = Color(0xFFFF0088)
                            )
                        )
                    }
                }
            }

            Spacer(modifier = Modifier.height(16.dp))
            Button(
                onClick = { showRecordDialog = true },
                modifier = Modifier.fillMaxWidth().height(42.dp),
                colors = ButtonDefaults.buttonColors(
                    containerColor = Color(0xFF00CCFF),
                    contentColor = Color.Black
                ),
                shape = RoundedCornerShape(2.dp)
            ) {
                Icon(
                    imageVector = Icons.Default.Add,
                    contentDescription = null,
                    tint = Color.Black,
                    modifier = Modifier.size(18.dp)
                )
                Spacer(modifier = Modifier.width(8.dp))
                Text(
                    text = when (uiState.vitalsType) {
                        VitalsType.BLOOD_PRESSURE -> "+ RECORD BLOOD PRESSURE"
                        VitalsType.WEIGHT -> "+ RECORD WEIGHT"
                        VitalsType.BF_PCT -> "+ RECORD BODY FAT %"
                        else -> "+ RECORD ENTRY"
                    },
                    fontWeight = FontWeight.Black,
                    fontFamily = FontFamily.Monospace,
                    fontSize = 12.sp,
                    letterSpacing = 1.sp
                )
            }
        }

        Spacer(modifier = Modifier.height(24.dp))

        when (uiState.vitalsGroup) {
            VitalsGroup.SLEEP -> {
                Column(verticalArrangement = Arrangement.spacedBy(20.dp)) {
                    SleepDualChart(
                        data = uiState.sleepDualPoints,
                        customTitle = "SLEEP_DURATION_AND_SANCTUM"
                    )
                    VitalsChart(
                        data = uiState.hrvNightPoints,
                        sessionSummaries = uiState.sessionSummaries,
                        vitalsType = VitalsType.HRV_NIGHT,
                        customTitle = "HRV_NIGHT_TIMELINE"
                    )
                }
            }
            VitalsGroup.TANK -> {
                Column(verticalArrangement = Arrangement.spacedBy(20.dp)) {
                    VitalsChart(
                        data = uiState.chargePoints,
                        sessionSummaries = uiState.sessionSummaries,
                        vitalsType = VitalsType.SANCTUM,
                        customTitle = "CHARGE_LEVEL_TIMELINE"
                    )
                    VitalsChart(
                        data = uiState.hrLoadPoints,
                        sessionSummaries = uiState.sessionSummaries,
                        vitalsType = VitalsType.HR_LOAD,
                        customTitle = "HR_LOAD_MIN_TIMELINE"
                    )
                }
            }
            VitalsGroup.HEART -> {
                Column(verticalArrangement = Arrangement.spacedBy(20.dp)) {
                    VitalsChart(
                        data = uiState.rhrPoints,
                        sessionSummaries = uiState.sessionSummaries,
                        vitalsType = VitalsType.RHR,
                        customTitle = "RHR_TIMELINE"
                    )
                    VitalsChart(
                        data = uiState.hrvDayPoints,
                        sessionSummaries = uiState.sessionSummaries,
                        vitalsType = VitalsType.HRV,
                        customTitle = "DAY_HRV_TIMELINE"
                    )
                }
            }
            VitalsGroup.GLUCOSE -> {
                GlucoseCodexChart(
                    archive = uiState.glucoseArchive,
                    sessionSummaries = uiState.sessionSummaries,
                    periodLabel = uiState.selectedPeriod.label,
                    subjects = uiState.glucoseSubjects,
                    selectedSubject = uiState.selectedGlucoseSubject,
                    onSubjectSelected = onGlucoseSubjectSelected,
                    customTitle = "GLUCOSE_TIMELINE"
                )
            }
            VitalsGroup.MOVE -> {
                Column(verticalArrangement = Arrangement.spacedBy(20.dp)) {
                    VitalsChart(
                        data = uiState.stepsPoints,
                        sessionSummaries = uiState.sessionSummaries,
                        vitalsType = VitalsType.STEPS,
                        customTitle = "STEPS_TIMELINE"
                    )
                    VitalsChart(
                        data = uiState.kcalTotalPoints,
                        sessionSummaries = uiState.sessionSummaries,
                        vitalsType = VitalsType.KCAL_TOTAL,
                        customTitle = "KCAL_TOTAL_TIMELINE"
                    )
                }
            }
            VitalsGroup.BODY -> {
                if (uiState.vitalsType == VitalsType.BODY_MEASUREMENTS) {
                    if (uiState.bodyPartMeasurements.isEmpty()) {
                        Box(
                            modifier = Modifier
                                .fillMaxWidth()
                                .height(180.dp)
                                .background(cardSurfaceColor(), RoundedCornerShape(4.dp)),
                            contentAlignment = Alignment.Center
                        ) {
                            Text("NOT_LOGGED", color = Color.Gray, fontSize = 12.sp, fontFamily = FontFamily.Monospace, fontWeight = FontWeight.Bold)
                        }
                    } else {
                        Column(verticalArrangement = Arrangement.spacedBy(20.dp)) {
                            uiState.bodyPartMeasurements.forEach { section ->
                                VitalsChart(
                                    data = section.data,
                                    sessionSummaries = uiState.sessionSummaries,
                                    vitalsType = VitalsType.BODY_MEASUREMENTS,
                                    customTitle = "${section.displayName}_TIMELINE",
                                    isImperial = isImperial
                                )
                            }
                        }
                    }
                } else if (uiState.vitalsType == VitalsType.BLOOD_PRESSURE) {
                    if (uiState.bpDualPoints.isEmpty()) {
                        Box(
                            modifier = Modifier
                                .fillMaxWidth()
                                .height(180.dp)
                                .background(cardSurfaceColor(), RoundedCornerShape(4.dp)),
                            contentAlignment = Alignment.Center
                        ) {
                            Text("NOT_LOGGED", color = Color.Gray, fontSize = 12.sp, fontFamily = FontFamily.Monospace, fontWeight = FontWeight.Bold)
                        }
                    } else {
                        Column(verticalArrangement = Arrangement.spacedBy(16.dp)) {
                            BloodPressureDualChart(
                                data = uiState.bpDualPoints,
                                customTitle = "BP_${uiState.selectedBpPosition}_TIMELINE"
                            )

                            var showDoctorTextLog by remember { mutableStateOf(false) }
                            val cyanColor = Color(0xFF00CCFF)

                            Surface(
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .clickable { showDoctorTextLog = !showDoctorTextLog },
                                color = cardSurfaceColor(),
                                shape = RoundedCornerShape(4.dp),
                                border = BorderStroke(1.dp, cyanColor.copy(alpha = 0.3f))
                            ) {
                                Column(modifier = Modifier.padding(12.dp)) {
                                    Row(
                                        modifier = Modifier.fillMaxWidth(),
                                        horizontalArrangement = Arrangement.SpaceBetween,
                                        verticalAlignment = Alignment.CenterVertically
                                    ) {
                                        Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                                            Icon(
                                                imageVector = if (showDoctorTextLog) Icons.Default.KeyboardArrowUp else Icons.Default.KeyboardArrowDown,
                                                contentDescription = "Toggle Doctor Log",
                                                tint = cyanColor,
                                                modifier = Modifier.size(18.dp)
                                            )
                                            Text(
                                                text = "BLOOD PRESSURE LOGS",
                                                color = cyanColor,
                                                fontSize = 11.sp,
                                                fontWeight = FontWeight.Bold,
                                                fontFamily = FontFamily.Monospace
                                            )
                                        }
                                        Text(
                                            text = "${uiState.bodyEntries.size} ENTRIES",
                                            color = Color.Gray,
                                            fontSize = 10.sp,
                                            fontFamily = FontFamily.Monospace
                                        )
                                    }

                                    AnimatedVisibility(visible = showDoctorTextLog) {
                                        Column(modifier = Modifier.padding(top = 12.dp)) {
                                            if (uiState.bodyEntries.isEmpty()) {
                                                Text("No entries recorded.", color = Color.Gray, fontSize = 11.sp, fontFamily = FontFamily.Monospace)
                                            } else {
                                                uiState.bodyEntries.forEach { entry ->
                                                    BodyEntryRow(
                                                        entry = entry,
                                                        onDelete = { onDeleteSample(entry.id) },
                                                        onEdit = { editingEntry ->
                                                            selectedEditingBpEntry = editingEntry
                                                        }
                                                    )
                                                }
                                            }
                                        }
                                    }
                                }
                            }
                        }
                    }
                } else {
                    if (uiState.vitalsData.isEmpty()) {
                        Box(
                            modifier = Modifier
                                .fillMaxWidth()
                                .height(180.dp)
                                .background(cardSurfaceColor(), RoundedCornerShape(4.dp)),
                            contentAlignment = Alignment.Center
                        ) {
                            Text("NOT_LOGGED", color = Color.Gray, fontSize = 12.sp, fontFamily = FontFamily.Monospace, fontWeight = FontWeight.Bold)
                        }
                    } else {
                        VitalsChart(
                            data = uiState.vitalsData,
                            sessionSummaries = uiState.sessionSummaries,
                            vitalsType = uiState.vitalsType,
                            isImperial = isImperial
                        )
                    }
                }
            }
            VitalsGroup.FUEL -> {
                if (!uiState.hasNutritionPermission) {
                    Box(
                        modifier = Modifier
                            .fillMaxWidth()
                            .height(180.dp)
                            .background(cardSurfaceColor(), RoundedCornerShape(4.dp))
                            .clickable { onRequestNutritionPermission() },
                        contentAlignment = Alignment.Center
                    ) {
                        Column(horizontalAlignment = Alignment.CenterHorizontally, modifier = Modifier.padding(16.dp)) {
                            Text("GRANT_NUTRITION", color = Color(0xFFFF8C00), fontSize = 14.sp, fontWeight = FontWeight.Bold, fontFamily = FontFamily.Monospace)
                            Spacer(modifier = Modifier.height(8.dp))
                            Text("Tap to grant Health Connect Nutrition permission.", color = Color.Gray, fontSize = 10.sp, fontFamily = FontFamily.Monospace, textAlign = TextAlign.Center)
                        }
                    }
                } else if (uiState.kcalEatenPoints.isEmpty()) {
                    Box(
                        modifier = Modifier
                            .fillMaxWidth()
                            .height(180.dp)
                            .background(cardSurfaceColor(), RoundedCornerShape(4.dp)),
                        contentAlignment = Alignment.Center
                    ) {
                        Column(horizontalAlignment = Alignment.CenterHorizontally, modifier = Modifier.padding(16.dp)) {
                            Text("NOT_LOGGED", color = Color.Gray, fontSize = 14.sp, fontWeight = FontWeight.Bold, fontFamily = FontFamily.Monospace)
                            Spacer(modifier = Modifier.height(8.dp))
                            Text("Log meals in Google Fit or connected app.", color = Color.DarkGray, fontSize = 10.sp, fontFamily = FontFamily.Monospace, textAlign = TextAlign.Center)
                        }
                    }
                } else {
                    VitalsChart(uiState.kcalEatenPoints, uiState.sessionSummaries, VitalsType.KCAL_EATEN)
                }
            }
            VitalsGroup.DIET -> {
                DietArchivePanel(
                    uiState = uiState,
                    isCyber = isCyber,
                    onFilterSelected = { viewModel.selectOutcomeDomainFilter(it) },
                    onDietSelected = { viewModel.selectDietDetail(it) },
                    onSetActiveDiet = { viewModel.setActiveDiet(it) },
                    onDismissDetail = { viewModel.selectDietDetail(null) }
                )
            }
            VitalsGroup.SUPPLEMENTS -> {
                SupplementArchivePanel(
                    uiState = uiState,
                    isCyber = isCyber,
                    onFilterSelected = { viewModel.selectSupplementOutcomeDomainFilter(it) },
                    onSearchQueryChanged = { viewModel.selectSupplementSearchQuery(it) },
                    onSupplementSelected = { viewModel.selectSupplementDetail(it) },
                    onToggleActiveStack = { viewModel.toggleSupplementInActiveStack(it) },
                    onUpdateOverride = { id, override -> viewModel.updateSupplementOverride(id, override) },
                    onDismissDetail = { viewModel.selectSupplementDetail(null) }
                )
            }
            VitalsGroup.PROTO -> {
                ProtocolArchivePanel(
                    uiState = uiState,
                    isCyber = isCyber,
                    onFilterSelected = { viewModel.selectProtocolOutcomeDomainFilter(it) },
                    onProtocolSelected = { viewModel.selectProtocolDetail(it) },
                    onToggleActiveProtocol = { viewModel.toggleActiveProtocol(it) },
                    onUpdateOverride = { id, override -> viewModel.updateProtocolOverride(id, override) },
                    onDismissDetail = { viewModel.selectProtocolDetail(null) }
                )
            }
            VitalsGroup.RITES -> {
                RitesGroupView(
                    ritesState = uiState.ritesState,
                    onQuickStamp = onQuickStampRite
                )
            }
        }

        // Recovery & Volume Sparkline
        Spacer(modifier = Modifier.height(32.dp))
        SectionHeader("RECOVERY_ANALYSIS")
        RecoverySparklineRow(uiState)

        // NEURAL_ANALYSIS
        val hasData = if (uiState.vitalsType == VitalsType.BODY_MEASUREMENTS) {
            uiState.bodyPartMeasurements.isNotEmpty()
        } else {
            uiState.vitalsData.isNotEmpty()
        }
        val rawInsight = uiState.latestInsight ?: ""
        val cleanInsight = if (rawInsight.contains("remarkable cardiovascular stability", ignoreCase = true) && !rawInsight.any { it.isDigit() }) {
            ""
        } else {
            rawInsight.replace(Regex("(?i)remarkable cardiovascular stability"), "").trim()
        }

        if (hasData || cleanInsight.isNotBlank()) {
            Spacer(modifier = Modifier.height(24.dp))
            SectionHeader("NEURAL_ANALYSIS")
            
            val textToDisplay = if (hasData) {
                if (uiState.vitalsType == VitalsType.BODY_MEASUREMENTS) {
                    val summaries = uiState.bodyPartMeasurements.map { section ->
                        val lastVal = section.data.last().value
                        val displayVal = if (isImperial) lastVal * 0.393700787 else lastVal
                        val unitStr = if (isImperial) "IN" else "CM"
                        val lastStr = String.format(Locale.US, "%.1f %s", displayVal, unitStr)
                        "${section.displayName}: $lastStr"
                    }.joinToString(" // ")
                    val statsSummary = "BODY_MEASUREMENTS: $summaries"
                    if (cleanInsight.isNotBlank()) {
                        "$statsSummary\n\n$cleanInsight"
                    } else {
                        statsSummary
                    }
                } else {
                    val lastPt = uiState.vitalsData.last().value
                    val minPt = uiState.vitalsData.minOf { it.value }
                    val maxPt = uiState.vitalsData.maxOf { it.value }
                    
                    val lastStr = formatHeaderValue(lastPt, uiState.vitalsType, isImperial)
                    val minStr = formatHeaderValue(minPt, uiState.vitalsType, isImperial)
                    val maxStr = formatHeaderValue(maxPt, uiState.vitalsType, isImperial)
                    
                    val metricHeader = if (uiState.vitalsType == VitalsType.GLUCOSE) {
                        "GLUCOSE (${uiState.selectedGlucoseSubject.resolvedDisplayName.uppercase(Locale.US)})"
                    } else {
                        uiState.vitalsType.name
                    }
                    val statsSummary = "$metricHeader: LATEST $lastStr // ${uiState.selectedPeriod.label} RANGE: $minStr - $maxStr"
                    if (cleanInsight.isNotBlank()) {
                        "$statsSummary\n\n$cleanInsight"
                    } else {
                        statsSummary
                    }
                }
            } else {
                cleanInsight
            }

            Surface(
                color = theme.surface,
                shape = RoundedCornerShape(4.dp),
                border = BorderStroke(1.dp, theme.hairline)
            ) {
                Text(
                    text = textToDisplay,
                    color = theme.ink,
                    fontSize = 11.sp,
                    fontFamily = FontFamily.Monospace,
                    modifier = Modifier.padding(12.dp)
                )
            }
        }
        
        Spacer(modifier = Modifier.height(100.dp))
    }

    if (showRecordDialog && uiState.vitalsGroup == VitalsGroup.BODY) {
        RecordBodyMetricDialog(
            metricType = uiState.vitalsType,
            isImperial = isImperial,
            onDismiss = { showRecordDialog = false },
            onSaveWeight = onAddWeightSample,
            onSaveBf = onAddBfSample,
            onSaveBp = onAddBpSample
        )
    }

    if (selectedEditingBpEntry != null) {
        EditBloodPressureDialog(
            entry = selectedEditingBpEntry!!,
            onDismiss = { selectedEditingBpEntry = null },
            onSave = { sys, dia, pos, date, time, note ->
                onUpdateBpSample(selectedEditingBpEntry!!.id, sys, dia, pos, date, time, note)
            }
        )
    }
}

@Composable
fun StackWing(
    uiState: CodexUiState,
    isLoading: Boolean = false,
    onSubPanelSelected: (CodexStackSubPanel) -> Unit,
    onMarkerSelected: (String) -> Unit,
    onAddBiomarkerSample: (String, String, Double, String, java.time.Instant, String?, String) -> Unit,
    onDietFilterSelected: (String) -> Unit,
    onDietSelected: (Diet) -> Unit,
    onSetActiveDiet: (String?) -> Unit,
    onDismissDietDetail: () -> Unit,
    onProtocolFilterSelected: (String) -> Unit,
    onProtocolSelected: (BiohackingProtocol) -> Unit,
    onToggleActiveProtocol: (String) -> Unit,
    onUpdateProtocolOverride: (String, BiohackingProtocolOverride?) -> Unit,
    onDismissProtocolDetail: () -> Unit,
    onSupplementFilterSelected: (String) -> Unit,
    onSupplementSearchQueryChanged: (String) -> Unit,
    onSupplementSelected: (Supplement) -> Unit,
    onToggleActiveStack: (String) -> Unit,
    onUpdateSupplementOverride: (String, SupplementOverride?) -> Unit,
    onDismissSupplementDetail: () -> Unit,
    modifier: Modifier = Modifier
) {
    val isCyber = LocalNeonTheme.current.mode == VisualMode.CYBER

    Column(modifier = modifier.fillMaxSize()) {
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = 16.dp, vertical = 6.dp)
                .background(MaterialTheme.colorScheme.surface, RoundedCornerShape(4.dp))
                .padding(2.dp)
                .semantics { contentDescription = "STACK_SUB_PANEL_SWITCHER" },
            horizontalArrangement = Arrangement.SpaceBetween
        ) {
            CodexStackSubPanel.entries.forEach { subPanel ->
                val isSelected = uiState.activeStackSubPanel == subPanel
                Box(
                    modifier = Modifier
                        .weight(1f)
                        .height(28.dp)
                        .background(
                            if (isSelected) MaterialTheme.colorScheme.secondary.copy(alpha = 0.3f) else Color.Transparent,
                            RoundedCornerShape(2.dp)
                        )
                        .border(
                            width = if (isSelected) 1.dp else 0.dp,
                            color = if (isSelected) MaterialTheme.colorScheme.secondary else Color.Transparent,
                            shape = RoundedCornerShape(2.dp)
                        )
                        .clickable(
                            onClick = { onSubPanelSelected(subPanel) },
                            onClickLabel = "SWITCH_TO_${subPanel.name}"
                        ),
                    contentAlignment = Alignment.Center
                ) {
                    Text(
                        text = subPanel.label,
                        color = if (isSelected) MaterialTheme.colorScheme.secondary else Color.Gray,
                        fontSize = 10.sp,
                        fontWeight = FontWeight.Bold,
                        fontFamily = FontFamily.Monospace
                    )
                }
            }
        }

        Box(modifier = Modifier.weight(1f)) {
            when (uiState.activeStackSubPanel) {
                CodexStackSubPanel.SERUM -> SerumWing(
                    uiState = uiState,
                    isLoading = isLoading,
                    onMarkerSelected = onMarkerSelected,
                    onAddSample = onAddBiomarkerSample
                )
                CodexStackSubPanel.DIET -> DietArchivePanel(
                    uiState = uiState,
                    isCyber = isCyber,
                    onFilterSelected = onDietFilterSelected,
                    onDietSelected = onDietSelected,
                    onSetActiveDiet = onSetActiveDiet,
                    onDismissDetail = onDismissDietDetail
                )
                CodexStackSubPanel.PROTOCOLS -> ProtocolArchivePanel(
                    uiState = uiState,
                    isCyber = isCyber,
                    onFilterSelected = onProtocolFilterSelected,
                    onProtocolSelected = onProtocolSelected,
                    onToggleActiveProtocol = onToggleActiveProtocol,
                    onUpdateOverride = onUpdateProtocolOverride,
                    onDismissDetail = onDismissProtocolDetail
                )
                CodexStackSubPanel.SUPPLEMENTS -> SupplementArchivePanel(
                    uiState = uiState,
                    isCyber = isCyber,
                    onFilterSelected = onSupplementFilterSelected,
                    onSearchQueryChanged = onSupplementSearchQueryChanged,
                    onSupplementSelected = onSupplementSelected,
                    onToggleActiveStack = onToggleActiveStack,
                    onUpdateOverride = onUpdateSupplementOverride,
                    onDismissDetail = onDismissSupplementDetail
                )
            }
        }
    }
}

@Composable
fun SerumWing(
    uiState: CodexUiState,
    isLoading: Boolean = false,
    onMarkerSelected: (String) -> Unit,
    onAddSample: (String, String, Double, String, Instant, String?, String) -> Unit
) {
    if (isLoading) {
        LoadingWing("EXTRACTING_SERUM_DATA")
        return
    }
    var showAddDialog by remember { mutableStateOf(false) }

    Column(
        modifier = Modifier
            .fillMaxSize()
            .verticalScroll(rememberScrollState())
            .padding(16.dp)
    ) {
        Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.SpaceBetween,
            verticalAlignment = Alignment.CenterVertically
        ) {
            SectionHeader("SERUM // BLOODWORK")
            IconButton(onClick = { showAddDialog = true }) {
                Icon(Icons.Default.Add, contentDescription = "ADD_SAMPLE", tint = MaterialTheme.colorScheme.primary)
            }
        }

        Spacer(modifier = Modifier.height(8.dp))

        // Bio-Age Snapshot Card if bio_age marker exists
        val bioAgeStatus = uiState.latestBiomarkers.find { it.latest.markerKey == BiomarkerKeys.BIO_AGE }
        if (bioAgeStatus != null) {
            val latestAge = bioAgeStatus.latest.value
            val delta = bioAgeStatus.delta

            Surface(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(vertical = 6.dp)
                    .clickable { onMarkerSelected(BiomarkerKeys.BIO_AGE) },
                color = MaterialTheme.colorScheme.surface,
                border = BorderStroke(1.dp, MaterialTheme.colorScheme.secondary.copy(alpha = 0.5f)),
                shape = RoundedCornerShape(4.dp)
            ) {
                Column(modifier = Modifier.padding(12.dp)) {
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.SpaceBetween,
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Text(
                            text = "BIOLOGICAL_AGE // ONNX_TRACE",
                            color = MaterialTheme.colorScheme.secondary,
                            fontSize = 11.sp,
                            fontWeight = FontWeight.Bold,
                            fontFamily = FontFamily.Monospace
                        )
                        if (delta != null) {
                            val color = if (delta <= 0) MaterialTheme.colorScheme.primary else Color(0xFFFF006E)
                            val sign = if (delta > 0) "+" else ""
                            Text(
                                text = "$sign${"%.1f".format(delta)} yrs",
                                color = color,
                                fontSize = 11.sp,
                                fontWeight = FontWeight.Bold,
                                fontFamily = FontFamily.Monospace
                            )
                        }
                    }
                    Spacer(modifier = Modifier.height(4.dp))
                    Row(verticalAlignment = Alignment.Bottom) {
                        Text(
                            text = "%.1f".format(latestAge),
                            color = Color.White,
                            fontSize = 24.sp,
                            fontWeight = FontWeight.Black,
                            fontFamily = FontFamily.Monospace
                        )
                        Spacer(modifier = Modifier.width(4.dp))
                        Text(
                            text = "YRS",
                            color = MaterialTheme.colorScheme.secondary,
                            fontSize = 12.sp,
                            fontWeight = FontWeight.Bold,
                            fontFamily = FontFamily.Monospace,
                            modifier = Modifier.padding(bottom = 2.dp)
                        )
                    }
                }
            }
            Spacer(modifier = Modifier.height(8.dp))
        }

        if (uiState.latestBiomarkers.isEmpty()) {
            Box(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(vertical = 24.dp)
                    .background(cardSurfaceColor(), RoundedCornerShape(4.dp))
                    .border(1.dp, Color.White.copy(alpha = 0.1f), RoundedCornerShape(4.dp))
                    .padding(24.dp),
                contentAlignment = Alignment.Center
            ) {
                Column(horizontalAlignment = Alignment.CenterHorizontally) {
                    Text(
                        "NO_SERUM_DATA // INITIATE_DRAW_ENTRY",
                        color = MaterialTheme.colorScheme.primary,
                        fontSize = 12.sp,
                        fontWeight = FontWeight.Bold,
                        fontFamily = FontFamily.Monospace
                    )
                    Spacer(modifier = Modifier.height(8.dp))
                    Text(
                        "Record lab bloodwork draws (Testosterone, A1C, Lipids, Metabolic) to enable longitudinal trends.",
                        color = Color.Gray,
                        fontSize = 10.sp,
                        textAlign = TextAlign.Center,
                        fontFamily = FontFamily.Monospace
                    )
                    Spacer(modifier = Modifier.height(16.dp))
                    Button(
                        onClick = { showAddDialog = true },
                        colors = ButtonDefaults.buttonColors(containerColor = MaterialTheme.colorScheme.primary)
                    ) {
                        Text("RECORD LAB DRAW", color = Color.Black, fontWeight = FontWeight.Black, fontSize = 11.sp)
                    }
                }
            }
        } else {
            uiState.latestBiomarkers.forEach { status ->
                MarkerRow(status, onMarkerSelected)
            }
        }

        Spacer(modifier = Modifier.height(100.dp))
    }

    if (showAddDialog) {
        AddBiomarkerDialog(
            onDismiss = { showAddDialog = false },
            onSave = { key, name, value, unit, date, notes, source ->
                onAddSample(key, name, value, unit, date, notes, source)
                showAddDialog = false
            }
        )
    }
}

@Composable
fun MarkerRow(status: BiomarkerStatus, onClick: (String) -> Unit) {
    val latest = status.latest
    val refRange = BiomarkerKeys.REFERENCE_RANGES[latest.markerKey]

    Surface(
        modifier = Modifier
            .fillMaxWidth()
            .padding(vertical = 4.dp)
            .clickable { onClick(latest.markerKey) },
        color = MaterialTheme.colorScheme.surface,
        border = BorderStroke(1.dp, Color.White.copy(alpha = 0.05f)),
        shape = RoundedCornerShape(4.dp)
    ) {
        Row(
            modifier = Modifier.padding(12.dp),
            verticalAlignment = Alignment.CenterVertically
        ) {
            Column(modifier = Modifier.weight(1f)) {
                Row(verticalAlignment = Alignment.CenterVertically) {
                    Text(latest.displayName.uppercase(), color = Color.White, fontSize = 11.sp, fontWeight = FontWeight.Bold, fontFamily = FontFamily.Monospace)
                    if (latest.source.isNotBlank() && latest.source != "MANUAL") {
                        Spacer(modifier = Modifier.width(6.dp))
                        Text(
                            "[${latest.source.uppercase()}]",
                            color = MaterialTheme.colorScheme.primary.copy(alpha = 0.7f),
                            fontSize = 8.sp,
                            fontFamily = FontFamily.Monospace
                        )
                    }
                }
                Spacer(modifier = Modifier.height(2.dp))
                Row(verticalAlignment = Alignment.CenterVertically) {
                    Text("${latest.value} ${latest.unit}", color = MaterialTheme.colorScheme.primary, fontSize = 14.sp, fontWeight = FontWeight.Black, fontFamily = FontFamily.Monospace)
                    if (refRange != null) {
                        Spacer(modifier = Modifier.width(8.dp))
                        Text("Ref: ${refRange.displayText}", color = Color.Gray, fontSize = 9.sp, fontFamily = FontFamily.Monospace)
                    }
                }
            }

            if (status.delta != null) {
                val delta = status.delta!!
                val color = if (delta >= 0) MaterialTheme.colorScheme.primary else Color(0xFFFF006E)
                val sign = if (delta > 0) "+" else ""
                Text(
                    text = "$sign${"%.2f".format(delta)}",
                    color = color.copy(alpha = 0.8f),
                    fontSize = 10.sp,
                    fontFamily = FontFamily.Monospace,
                    modifier = Modifier.padding(horizontal = 8.dp)
                )
            }

            // Tiny Sparkline
            Box(modifier = Modifier.size(60.dp, 24.dp)) {
                Canvas(modifier = Modifier.fillMaxSize()) {
                    val history = status.history.reversed()
                    if (history.size >= 2) {
                        val max = history.maxOf { it.value }.toFloat()
                        val min = history.minOf { it.value }.toFloat()
                        val range = (max - min).coerceAtLeast(1f)
                        val path = Path()
                        history.forEachIndexed { i, sample ->
                            val x = i * (size.width / (history.size - 1))
                            val y = size.height - ((sample.value.toFloat() - min) / range * size.height)
                            if (i == 0) path.moveTo(x, y) else path.lineTo(x, y)
                        }
                        drawPath(path, Color(0xFF00CCFF).copy(alpha = 0.6f), style = Stroke(1.5.dp.toPx()))
                    }
                }
            }
        }
    }
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun MarkerDossierPane(
    uiState: CodexUiState,
    onBack: () -> Unit,
    onAddSample: (Double, Instant, String?) -> Unit,
    onDeleteSample: (String) -> Unit
) {
    val history = uiState.selectedMarkerHistory
    val marker = uiState.latestBiomarkers.find { it.latest.markerKey == uiState.selectedMarkerKey }?.latest
    val formatter = DateTimeFormatter.ofPattern("MMM d, yyyy")
    var showAddDialog by remember { mutableStateOf(false) }

    Scaffold(
        topBar = {
            CenterAlignedTopAppBar(
                title = { Text(marker?.displayName?.uppercase() ?: "BIOMARKER", style = MaterialTheme.typography.labelLarge.copy(letterSpacing = 2.sp)) },
                navigationIcon = {
                    IconButton(onClick = onBack) {
                        Icon(Icons.AutoMirrored.Filled.ArrowBack, contentDescription = "BACK")
                    }
                },
                actions = {
                    IconButton(onClick = { showAddDialog = true }) {
                        Icon(Icons.Default.Add, contentDescription = "ADD", tint = MaterialTheme.colorScheme.primary)
                    }
                },
                colors = TopAppBarDefaults.centerAlignedTopAppBarColors(
                    containerColor = MaterialTheme.colorScheme.background,
                    titleContentColor = MaterialTheme.colorScheme.primary
                )
            )
        },
        containerColor = MaterialTheme.colorScheme.background
    ) { padding ->
        Column(
            modifier = Modifier
                .fillMaxSize()
                .padding(padding)
                .verticalScroll(rememberScrollState())
                .padding(16.dp)
        ) {
            if (history.size >= 2) {
                SectionHeader("HISTORICAL_TRACE")
                MarkerChart(history, marker?.markerKey)
            }

            Spacer(modifier = Modifier.height(32.dp))

            SectionHeader("SAMPLE_HISTORY")
            history.forEach { sample ->
                SampleRow(sample, formatter, onDeleteSample)
            }

            Spacer(modifier = Modifier.height(100.dp))
        }
    }

    if (showAddDialog && marker != null) {
        AddSampleQuickDialog(
            markerName = marker.displayName,
            unit = marker.unit,
            onDismiss = { showAddDialog = false },
            onSave = { value, date, notes ->
                onAddSample(value, date, notes)
                showAddDialog = false
            }
        )
    }
}

@Composable
fun MarkerChart(history: List<BiomarkerSample>, markerKey: String? = null) {
    val data = history.reversed()
    val primaryColor = MaterialTheme.colorScheme.primary
    val refRange = markerKey?.let { BiomarkerKeys.REFERENCE_RANGES[it] }

    val formatter = DateTimeFormatter.ofPattern("M/d")
    val latestSample = data.lastOrNull()
    val minVal = data.minOfOrNull { it.value }?.toFloat() ?: 0f
    val maxVal = data.maxOfOrNull { it.value }?.toFloat() ?: 100f

    Column(
        modifier = Modifier
            .fillMaxWidth()
            .background(cardSurfaceColor(), RoundedCornerShape(4.dp))
            .border(1.dp, Color.White.copy(alpha = 0.05f), RoundedCornerShape(4.dp))
            .padding(12.dp)
    ) {
        // Header: Last Value + Unit
        if (latestSample != null) {
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically
            ) {
                Text(
                    text = "${latestSample.value} ${latestSample.unit}",
                    color = primaryColor,
                    fontSize = 16.sp,
                    fontWeight = FontWeight.Black,
                    fontFamily = FontFamily.Monospace
                )
                if (refRange != null) {
                    Text(
                        text = "RANGE: ${refRange.displayText}",
                        color = Color.Gray,
                        fontSize = 10.sp,
                        fontFamily = FontFamily.Monospace
                    )
                }
            }
            Spacer(modifier = Modifier.height(8.dp))
        }

        Box(
            modifier = Modifier
                .fillMaxWidth()
                .height(180.dp)
        ) {
            Canvas(modifier = Modifier.fillMaxSize()) {
                val width = size.width
                val height = size.height
                val range = (maxVal - minVal).coerceAtLeast(1f)

                // Reference Band Shading if min and max range exist
                val refMinVal = refRange?.min
                val refMaxVal = refRange?.max
                if (refMinVal != null && refMaxVal != null) {
                    val rMin = refMinVal.toFloat()
                    val rMax = refMaxVal.toFloat()
                    if (rMax >= minVal && rMin <= maxVal) {
                        val topY = height - ((rMax - minVal) / range * height).coerceIn(0f, height)
                        val bottomY = height - ((rMin - minVal) / range * height).coerceIn(0f, height)
                        drawRect(
                            color = primaryColor.copy(alpha = 0.08f),
                            topLeft = Offset(0f, topY.coerceAtMost(bottomY)),
                            size = Size(width, (bottomY - topY).coerceAtLeast(2f))
                        )
                    }
                }

                // Reference Line Grid
                val gridColor = Color.White.copy(alpha = 0.05f)
                drawLine(gridColor, Offset(0f, 0f), Offset(width, 0f))
                drawLine(gridColor, Offset(0f, height / 2f), Offset(width, height / 2f))
                drawLine(gridColor, Offset(0f, height), Offset(width, height))

                // Trend Line & Points
                val path = Path()
                data.forEachIndexed { index, sample ->
                    val x = index * (width / (data.size - 1).coerceAtLeast(1))
                    val y = height - ((sample.value.toFloat() - minVal) / range * height)
                    if (index == 0) path.moveTo(x, y) else path.lineTo(x, y)
                }
                drawPath(path, Color(0xFF00CCFF), style = Stroke(width = 2.dp.toPx()))

                data.forEachIndexed { index, sample ->
                    val x = index * (width / (data.size - 1).coerceAtLeast(1))
                    val y = height - ((sample.value.toFloat() - minVal) / range * height)
                    drawCircle(primaryColor, 3.dp.toPx(), Offset(x, y))
                }
            }
        }

        Spacer(modifier = Modifier.height(6.dp))

        // Y and X Axis Ticks
        Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.SpaceBetween
        ) {
            val firstDate = data.firstOrNull()?.drawnAt?.atZone(java.time.ZoneId.systemDefault())?.toLocalDate()?.format(formatter) ?: ""
            val midDate = data.getOrNull(data.size / 2)?.drawnAt?.atZone(java.time.ZoneId.systemDefault())?.toLocalDate()?.format(formatter) ?: ""
            val lastDate = data.lastOrNull()?.drawnAt?.atZone(java.time.ZoneId.systemDefault())?.toLocalDate()?.format(formatter) ?: ""

            Text(firstDate, color = Color.Gray, fontSize = 9.sp, fontFamily = FontFamily.Monospace)
            if (data.size > 2) {
                Text(midDate, color = Color.Gray, fontSize = 9.sp, fontFamily = FontFamily.Monospace)
            }
            Text(lastDate, color = Color.Gray, fontSize = 9.sp, fontFamily = FontFamily.Monospace)
        }
    }
}

@OptIn(ExperimentalFoundationApi::class)
@Composable
fun SampleRow(sample: BiomarkerSample, formatter: DateTimeFormatter, onDelete: (String) -> Unit) {
    var showMenu by remember { mutableStateOf(false) }
    Box {
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .padding(vertical = 4.dp)
                .border(1.dp, Color.White.copy(alpha = 0.05f), RoundedCornerShape(4.dp))
                .padding(12.dp)
                .combinedClickable(
                    onClick = {},
                    onLongClick = { showMenu = true }
                ),
            horizontalArrangement = Arrangement.SpaceBetween,
            verticalAlignment = Alignment.CenterVertically
        ) {
            Column {
                Row(verticalAlignment = Alignment.CenterVertically) {
                    Text(
                        sample.drawnAt.atZone(java.time.ZoneId.systemDefault()).toLocalDate().format(formatter),
                        color = Color.Gray,
                        fontSize = 10.sp,
                        fontFamily = FontFamily.Monospace
                    )
                    if (sample.source.isNotBlank()) {
                        Spacer(modifier = Modifier.width(6.dp))
                        Text(
                            "[${sample.source.uppercase()}]",
                            color = MaterialTheme.colorScheme.primary.copy(alpha = 0.7f),
                            fontSize = 8.sp,
                            fontFamily = FontFamily.Monospace
                        )
                    }
                }
                Spacer(modifier = Modifier.height(2.dp))
                Text("${sample.value} ${sample.unit}", color = Color.White, fontSize = 14.sp, fontWeight = FontWeight.Bold, fontFamily = FontFamily.Monospace)
            }
            sample.notes?.let { notes ->
                Text(notes, color = Color.DarkGray, fontSize = 9.sp, fontFamily = FontFamily.Monospace, maxLines = 1)
            }
        }
        DropdownMenu(expanded = showMenu, onDismissRequest = { showMenu = false }) {
            DropdownMenuItem(
                text = { Text("DELETE_ENTRY", color = Color.Red) },
                onClick = {
                    onDelete(sample.id)
                    showMenu = false
                }
            )
        }
    }
}

@Composable
fun AddBiomarkerDialog(
    onDismiss: () -> Unit,
    onSave: (String, String, Double, String, Instant, String?, String) -> Unit
) {
    var key by remember { mutableStateOf("") }
    var name by remember { mutableStateOf("") }
    var value by remember { mutableStateOf("") }
    var unit by remember { mutableStateOf("") }
    var source by remember { mutableStateOf("MANUAL") }
    var notes by remember { mutableStateOf("") }
    val seedData = BiomarkerKeys.SEED_DATA

    Dialog(onDismissRequest = onDismiss) {
        Surface(
            color = MaterialTheme.colorScheme.surface,
            shape = RoundedCornerShape(8.dp),
            border = BorderStroke(1.dp, MaterialTheme.colorScheme.primary.copy(alpha = 0.5f))
        ) {
            Column(modifier = Modifier.padding(16.dp).verticalScroll(rememberScrollState())) {
                Text("ADD_BIOMARKER_DRAW", color = MaterialTheme.colorScheme.primary, fontWeight = FontWeight.Black, fontSize = 14.sp, fontFamily = FontFamily.Monospace)
                Spacer(modifier = Modifier.height(12.dp))

                // Suggestions
                Text("SUGGESTIONS", color = Color.Gray, fontSize = 8.sp, fontFamily = FontFamily.Monospace)
                LazyRow(modifier = Modifier.padding(vertical = 6.dp), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    items(seedData.toList()) { (k, n) ->
                        Surface(
                            onClick = {
                                key = k
                                name = n
                                BiomarkerKeys.REFERENCE_RANGES[k]?.unit?.let { unit = it }
                            },
                            shape = RoundedCornerShape(2.dp),
                            color = if (key == k) MaterialTheme.colorScheme.primary.copy(alpha = 0.2f) else Color.Transparent,
                            border = BorderStroke(1.dp, if (key == k) MaterialTheme.colorScheme.primary else Color.DarkGray)
                        ) {
                            Text(n, color = Color.White, fontSize = 9.sp, modifier = Modifier.padding(6.dp))
                        }
                    }
                }

                OutlinedTextField(
                    value = name,
                    onValueChange = { name = it },
                    label = { Text("MARKER_NAME") },
                    modifier = Modifier.fillMaxWidth()
                )
                Spacer(modifier = Modifier.height(8.dp))
                Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    OutlinedTextField(
                        value = value,
                        onValueChange = { value = it },
                        label = { Text("VALUE") },
                        modifier = Modifier.weight(1f)
                    )
                    OutlinedTextField(
                        value = unit,
                        onValueChange = { unit = it },
                        label = { Text("UNIT") },
                        modifier = Modifier.weight(0.6f)
                    )
                }
                Spacer(modifier = Modifier.height(8.dp))

                // Source Chips
                Text("SOURCE", color = Color.Gray, fontSize = 8.sp, fontFamily = FontFamily.Monospace)
                Row(modifier = Modifier.padding(vertical = 4.dp), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    listOf("MANUAL", "QUEST", "LABCORP").forEach { s ->
                        Surface(
                            onClick = { source = s },
                            shape = RoundedCornerShape(2.dp),
                            color = if (source == s) MaterialTheme.colorScheme.primary.copy(alpha = 0.2f) else Color.Transparent,
                            border = BorderStroke(1.dp, if (source == s) MaterialTheme.colorScheme.primary else Color.DarkGray)
                        ) {
                            Text(s, color = Color.White, fontSize = 9.sp, modifier = Modifier.padding(6.dp))
                        }
                    }
                }

                OutlinedTextField(
                    value = notes,
                    onValueChange = { notes = it },
                    label = { Text("NOTES") },
                    modifier = Modifier.fillMaxWidth()
                )

                Spacer(modifier = Modifier.height(20.dp))
                Button(
                    onClick = {
                        val dVal = value.toDoubleOrNull() ?: 0.0
                        onSave(
                            key.ifBlank { name.lowercase().replace(" ", "_") },
                            name,
                            dVal,
                            unit,
                            Instant.now(),
                            notes.ifBlank { null },
                            source
                        )
                    },
                    modifier = Modifier.fillMaxWidth(),
                    colors = ButtonDefaults.buttonColors(containerColor = MaterialTheme.colorScheme.primary, contentColor = MaterialTheme.colorScheme.background)
                ) {
                    Text("RECORD_LAB_DRAW", fontWeight = FontWeight.Black)
                }
            }
        }
    }
}

@Composable
fun AddSampleQuickDialog(
    markerName: String,
    unit: String,
    onDismiss: () -> Unit,
    onSave: (Double, Instant, String?) -> Unit
) {
    var value by remember { mutableStateOf("") }
    var notes by remember { mutableStateOf("") }

    Dialog(onDismissRequest = onDismiss) {
        Surface(
            color = MaterialTheme.colorScheme.surface,
            shape = RoundedCornerShape(8.dp),
            border = BorderStroke(1.dp, MaterialTheme.colorScheme.primary.copy(alpha = 0.5f))
        ) {
            Column(modifier = Modifier.padding(16.dp)) {
                Text("ADD_SAMPLE: $markerName", color = MaterialTheme.colorScheme.primary, fontWeight = FontWeight.Black, fontSize = 14.sp, fontFamily = FontFamily.Monospace)
                Spacer(modifier = Modifier.height(16.dp))

                OutlinedTextField(
                    value = value,
                    onValueChange = { value = it },
                    label = { Text("VALUE ($unit)") },
                    modifier = Modifier.fillMaxWidth()
                )
                Spacer(modifier = Modifier.height(8.dp))
                OutlinedTextField(
                    value = notes,
                    onValueChange = { notes = it },
                    label = { Text("NOTES") },
                    modifier = Modifier.fillMaxWidth()
                )

                Spacer(modifier = Modifier.height(24.dp))
                Button(
                    onClick = {
                        val dVal = value.toDoubleOrNull() ?: 0.0
                        onSave(dVal, Instant.now(), notes.ifBlank { null })
                    },
                    modifier = Modifier.fillMaxWidth(),
                    colors = ButtonDefaults.buttonColors(containerColor = MaterialTheme.colorScheme.primary, contentColor = MaterialTheme.colorScheme.background)
                ) {
                    Text("SAVE_SAMPLE", fontWeight = FontWeight.Black)
                }
            }
        }
    }
}

@Composable
fun SessionRow(summary: SessionSummary, onClick: () -> Unit = {}) {
    val formatter = DateTimeFormatter.ofPattern("dd MMM yyyy")
    Surface(
        modifier = Modifier
            .fillMaxWidth()
            .padding(vertical = 4.dp)
            .clickable(onClick = onClick),
        color = MaterialTheme.colorScheme.surface,
        border = BorderStroke(1.dp, Color.White.copy(alpha = 0.05f)),
        shape = RoundedCornerShape(4.dp)
    ) {
        Row(
            modifier = Modifier.padding(12.dp),
            verticalAlignment = Alignment.CenterVertically
        ) {
            Column(modifier = Modifier.weight(1f)) {
                Text(
                    summary.date.format(formatter).uppercase(),
                    color = Color.Gray,
                    fontSize = 10.sp,
                    fontFamily = FontFamily.Monospace
                )
                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(6.dp)
                ) {
                    val protocolName = summary.protocol?.displayName ?: "OPS / FREE"
                    Text(
                        protocolName,
                        color = Color.White,
                        fontSize = 14.sp,
                        fontWeight = FontWeight.Bold,
                        fontFamily = FontFamily.Monospace
                    )
                    if (summary.source == SessionSource.HEAVY) {
                        HeavySourcePill()
                    }
                    if (summary.dayType != null) {
                        Text(
                            " · ${summary.dayType.name}",
                            color = MaterialTheme.colorScheme.primary,
                            fontSize = 10.sp,
                            fontWeight = FontWeight.Bold
                        )
                    }
                }
                
                if (summary.primaryAugmentName != null) {
                    Text(
                        "SUB-PROTOCOL: ${summary.primaryAugmentName}",
                        color = Color(0xFF00CCFF),
                        fontSize = 11.sp,
                        fontWeight = FontWeight.Bold,
                        fontFamily = FontFamily.Monospace,
                        modifier = Modifier.padding(top = 2.dp)
                    )
                }
            }
            
            Column(horizontalAlignment = Alignment.End) {
                Text(
                    "${formatVolume(summary.volume)}",
                    color = Color.White,
                    fontSize = 14.sp,
                    fontWeight = FontWeight.Black,
                    fontFamily = FontFamily.Monospace
                )
                Text(
                    "VOLUME (LBS)",
                    color = Color.DarkGray,
                    fontSize = 8.sp,
                    fontFamily = FontFamily.Monospace
                )
            }
        }
    }
}

@Composable
fun RecoverySparklineRow(uiState: CodexUiState) {
    Surface(
        color = MaterialTheme.colorScheme.surface,
        shape = RoundedCornerShape(4.dp),
        border = BorderStroke(1.dp, Color.White.copy(alpha = 0.05f))
    ) {
        Row(
            modifier = Modifier.padding(16.dp),
            verticalAlignment = Alignment.CenterVertically
        ) {
            Column(modifier = Modifier.weight(1f)) {
                Text("CURRENT_RECOVERY", color = Color.Gray, fontSize = 8.sp, fontFamily = FontFamily.Monospace)
                Text(
                    text = "${uiState.recoveryScore?.totalScore ?: "--"}%", 
                    color = when (uiState.recoveryScore?.status) {
                        com.neon.ascent.core.domain.workout.models.RecoveryStatus.OPTIMAL -> MaterialTheme.colorScheme.primary
                        com.neon.ascent.core.domain.workout.models.RecoveryStatus.CAUTION -> Color.Yellow
                        else -> Color.Red
                    },
                    fontSize = 24.sp, 
                    fontWeight = FontWeight.Black, 
                    fontFamily = FontFamily.Monospace
                )
                Text(
                    uiState.recoveryScore?.status?.name ?: "UNKNOWN", 
                    color = Color.DarkGray, 
                    fontSize = 9.sp, 
                    fontFamily = FontFamily.Monospace
                )
            }
            
            Box(modifier = Modifier.size(120.dp, 40.dp).background(Color.White.copy(alpha = 0.02f))) {
                val summaries = uiState.sessionSummaries
                if (summaries.size >= 2) {
                    Canvas(modifier = Modifier.fillMaxSize()) {
                        val maxVol = summaries.maxOf { it.volume }.toFloat().coerceAtLeast(1f)
                        val path = Path()
                        summaries.forEachIndexed { index, summary ->
                            val x = index * (size.width / (summaries.size - 1))
                            val y = size.height - (summary.volume.toFloat() / maxVol * size.height)
                            if (index == 0) path.moveTo(x, y) else path.lineTo(x, y)
                        }
                        drawPath(path, Color(0xFF00CCFF).copy(alpha = 0.4f), style = Stroke(1.dp.toPx()))
                    }
                } else {
                    Text("VOLUME_TREND", color = Color.DarkGray, fontSize = 7.sp, modifier = Modifier.align(Alignment.Center))
                }
            }
        }
    }
}

@Composable
fun RecoveryMetric(label: String, value: String, color: Color, modifier: Modifier = Modifier) {
    Column(
        modifier = modifier
            .background(cardSurfaceColor03(), RoundedCornerShape(2.dp))
            .border(1.dp, color.copy(alpha = 0.1f), RoundedCornerShape(2.dp))
            .padding(12.dp),
        horizontalAlignment = Alignment.CenterHorizontally
    ) {
        Text(label, color = Color.Gray, fontSize = 8.sp, fontWeight = FontWeight.Bold, fontFamily = FontFamily.Monospace)
        Text(value, color = color, fontSize = 16.sp, fontWeight = FontWeight.Black, fontFamily = FontFamily.Monospace)
    }
}

fun formatHeaderValue(value: Double, type: VitalsType, isImperial: Boolean = false): String {
    return when (type) {
        VitalsType.SANCTUM -> "${value.toInt()}"
        VitalsType.STEPS -> {
            if (value >= 1000) {
                String.format(Locale.US, "%.1fK STEPS", value / 1000.0)
            } else {
                "${value.toInt()} STEPS"
            }
        }
        VitalsType.RHR -> "${value.toInt()} BPM"
        VitalsType.HRV, VitalsType.HRV_NIGHT -> "${value.toInt()} ms"
        VitalsType.HR_LOAD -> "${value.toInt()} MIN"
        VitalsType.SLEEP_MIN -> {
            val hours = value / 60.0
            String.format(Locale.US, "%.1f H", hours)
        }
        VitalsType.KCAL_TOTAL, VitalsType.KCAL_EATEN -> "${value.toInt()} KCAL"
        VitalsType.GLUCOSE -> "${value.roundToInt()} mg/dL"
        VitalsType.WEIGHT -> {
            val displayVal = if (isImperial) value * 2.20462262 else value
            val unit = if (isImperial) "LBS" else "KG"
            String.format(Locale.US, "%.1f %s", displayVal, unit)
        }
        VitalsType.BF_PCT -> String.format(Locale.US, "%.1f%%", value)
        VitalsType.BODY_MEASUREMENTS -> {
            val displayVal = if (isImperial) value * 0.393700787 else value
            val unit = if (isImperial) "IN" else "CM"
            String.format(Locale.US, "%.1f %s", displayVal, unit)
        }
        VitalsType.BLOOD_PRESSURE -> "${value.toInt()} mmHg"
    }
}

fun formatAxisValue(value: Double, type: VitalsType, isImperial: Boolean = false): String {
    return when (type) {
        VitalsType.SANCTUM -> "${value.toInt()}"
        VitalsType.STEPS -> {
            if (value >= 1000) {
                String.format(Locale.US, "%.1fK", value / 1000.0)
            } else {
                "${value.toInt()}"
            }
        }
        VitalsType.RHR, VitalsType.HRV, VitalsType.HRV_NIGHT -> "${value.toInt()}"
        VitalsType.HR_LOAD -> "${value.toInt()}m"
        VitalsType.SLEEP_MIN -> {
            val hours = value / 60.0
            String.format(Locale.US, "%.1fH", hours)
        }
        VitalsType.KCAL_TOTAL, VitalsType.KCAL_EATEN -> "${value.toInt()}"
        VitalsType.GLUCOSE -> "${value.roundToInt()}"
        VitalsType.WEIGHT -> {
            val displayVal = if (isImperial) value * 2.20462262 else value
            String.format(Locale.US, "%.1f", displayVal)
        }
        VitalsType.BF_PCT -> String.format(Locale.US, "%.1f", value)
        VitalsType.BODY_MEASUREMENTS -> {
            val displayVal = if (isImperial) value * 0.393700787 else value
            String.format(Locale.US, "%.1f", displayVal)
        }
        VitalsType.BLOOD_PRESSURE -> "${value.toInt()}"
    }
}

@Composable
fun RitesGroupView(
    ritesState: RitesAggregateState,
    onQuickStamp: (String, Int) -> Unit
) {
    Column(verticalArrangement = Arrangement.spacedBy(20.dp)) {
        // PRAYER CARD
        RiteCard(
            title = "PRAYER_RITE",
            streakText = "STREAK: ${ritesState.prayerStreak} DAYS",
            summary = ritesState.prayerSummary,
            accentColor = Color(0xFF00F5FF),
            onStamp = { onQuickStamp("PRAYER", 5) }
        )

        // SIT CARD
        RiteCard(
            title = "SIT_RITE",
            streakText = null,
            summary = ritesState.sitSummary,
            accentColor = Color(0xFFFF8C00),
            onStamp = { onQuickStamp("SIT", 10) }
        )

        // KEGEL CARD
        RiteCard(
            title = "KEGEL_RITE",
            streakText = null,
            summary = ritesState.kegelSummary,
            accentColor = Color(0xFFFF0088),
            onStamp = { onQuickStamp("KEGEL", 0) }
        )
    }
}

@Composable
fun RiteCard(
    title: String,
    streakText: String?,
    summary: RiteKindSummary,
    accentColor: Color,
    onStamp: () -> Unit
) {
    Column(
        modifier = Modifier
            .fillMaxWidth()
            .background(cardSurfaceColor(), RoundedCornerShape(4.dp))
            .border(1.dp, accentColor.copy(alpha = 0.3f), RoundedCornerShape(4.dp))
            .padding(16.dp)
    ) {
        Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.SpaceBetween,
            verticalAlignment = Alignment.CenterVertically
        ) {
            Text(
                text = title,
                color = accentColor,
                fontSize = 12.sp,
                fontWeight = FontWeight.Bold,
                fontFamily = FontFamily.Monospace
            )

            streakText?.let {
                Box(
                    modifier = Modifier
                        .background(accentColor.copy(alpha = 0.15f), RoundedCornerShape(4.dp))
                        .border(1.dp, accentColor, RoundedCornerShape(4.dp))
                        .padding(horizontal = 8.dp, vertical = 4.dp)
                ) {
                    Text(
                        text = it,
                        color = accentColor,
                        fontSize = 10.sp,
                        fontWeight = FontWeight.Bold,
                        fontFamily = FontFamily.Monospace
                    )
                }
            }
        }

        Spacer(modifier = Modifier.height(10.dp))

        val minStr = if (summary.kind == "KEGEL" && summary.totalMinutes == 0) "" else " · Total: ${summary.totalMinutes}m"
        Text(
            text = "Days: ${summary.daysDone} · Sessions: ${summary.sessionCount}$minStr",
            color = Color.White.copy(alpha = 0.9f),
            fontSize = 12.sp,
            fontFamily = FontFamily.Monospace
        )

        Spacer(modifier = Modifier.height(12.dp))

        Text(
            text = "COMPLIANCE_GRID",
            color = Color.Gray,
            fontSize = 9.sp,
            fontFamily = FontFamily.Monospace
        )
        Spacer(modifier = Modifier.height(6.dp))

        LazyRow(
            horizontalArrangement = Arrangement.spacedBy(4.dp),
            modifier = Modifier.fillMaxWidth()
        ) {
            items(summary.dayDots) { dot ->
                Box(
                    modifier = Modifier
                        .size(14.dp)
                        .background(
                            if (dot.isDone) accentColor else Color.White.copy(alpha = 0.05f),
                            RoundedCornerShape(2.dp)
                        )
                        .border(
                            1.dp,
                            if (dot.isDone) accentColor else Color.DarkGray.copy(alpha = 0.3f),
                            RoundedCornerShape(2.dp)
                        )
                )
            }
        }

        Spacer(modifier = Modifier.height(16.dp))

        Button(
            onClick = onStamp,
            modifier = Modifier.align(Alignment.End),
            colors = ButtonDefaults.buttonColors(containerColor = accentColor.copy(alpha = 0.2f), contentColor = accentColor),
            shape = RoundedCornerShape(4.dp),
            border = BorderStroke(1.dp, accentColor)
        ) {
            Text(
                text = "STAMP TODAY",
                fontSize = 10.sp,
                fontFamily = FontFamily.Monospace,
                fontWeight = FontWeight.Bold
            )
        }
    }
}

@Composable
fun SleepDualChart(
    data: List<DualVitalsPoint>,
    customTitle: String? = null
) {
    if (data.isEmpty()) {
        Box(
            modifier = Modifier
                .fillMaxWidth()
                .height(180.dp)
                .background(cardSurfaceColor(), RoundedCornerShape(4.dp))
                .padding(16.dp),
            contentAlignment = Alignment.Center
        ) {
            Text(
                "NOT_LOGGED",
                color = Color.Gray,
                fontSize = 12.sp,
                fontFamily = FontFamily.Monospace,
                fontWeight = FontWeight.Bold
            )
        }
        return
    }

    val cyanColor = Color(0xFF00CCFF)
    val greenColor = Color(0xFF00FF9C)
    val gridColor = Color.White.copy(alpha = 0.08f)
    val labelColor = Color.Gray

    val lastPt = data.last()
    val hours = lastPt.primaryValue.toInt()
    val mins = (((lastPt.primaryValue - hours) * 60)).toInt()
    val timeStr = if (mins > 0) "${hours}h ${mins}m" else "${hours}h"
    val headerText = "$timeStr · SANCTUM ${lastPt.secondaryValue.toInt()}"

    var selectedIndex by remember(data) { mutableStateOf<Int?>(null) }

    val startDate = data.first().date
    val endDate = data.last().date
    val midIndex = data.size / 2
    val midDate = data[midIndex].date

    val dateFormatter = DateTimeFormatter.ofPattern("M/d")
    val startDateStr = startDate.format(dateFormatter)
    val midDateStr = midDate.format(dateFormatter)
    val endDateStr = endDate.format(dateFormatter)

    Column(
        modifier = Modifier
            .fillMaxWidth()
            .background(cardSurfaceColor(), RoundedCornerShape(4.dp))
            .padding(12.dp)
    ) {
        Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.SpaceBetween,
            verticalAlignment = Alignment.CenterVertically
        ) {
            Text(
                text = customTitle ?: "SLEEP_DURATION_AND_SANCTUM",
                color = labelColor,
                fontSize = 10.sp,
                fontWeight = FontWeight.Bold,
                letterSpacing = 1.sp,
                fontFamily = FontFamily.Monospace
            )
            Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                Text("SLEEP", color = cyanColor, fontSize = 9.sp, fontWeight = FontWeight.Bold, fontFamily = FontFamily.Monospace)
                Text("•", color = Color.DarkGray, fontSize = 9.sp)
                Text("SANCTUM", color = greenColor, fontSize = 9.sp, fontWeight = FontWeight.Bold, fontFamily = FontFamily.Monospace)
                Spacer(modifier = Modifier.width(4.dp))
                Text(
                    text = headerText,
                    color = Color.White,
                    fontSize = 12.sp,
                    fontWeight = FontWeight.Black,
                    fontFamily = FontFamily.Monospace
                )
            }
        }

        AnimatedVisibility(visible = selectedIndex != null) {
            val sel = data.getOrNull(selectedIndex ?: -1)
            if (sel != null) {
                val selDateStr = sel.date.format(DateTimeFormatter.ofPattern("EEE, MMM d"))
                val hVal = sel.primaryValue.toInt()
                val mVal = (((sel.primaryValue - hVal) * 60)).toInt()
                val tDisplay = if (mVal > 0) "${hVal}h ${mVal}m" else "${hVal}h"
                val selSleepStr = "$tDisplay · SANCTUM ${sel.secondaryValue.toInt()}"
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(top = 8.dp)
                        .background(cyanColor.copy(alpha = 0.15f), RoundedCornerShape(2.dp))
                        .border(1.dp, cyanColor, RoundedCornerShape(2.dp))
                        .padding(horizontal = 8.dp, vertical = 4.dp),
                    horizontalArrangement = Arrangement.SpaceBetween,
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Text(
                        text = "$selDateStr: $selSleepStr",
                        color = Color.White,
                        fontSize = 11.sp,
                        fontWeight = FontWeight.Bold,
                        fontFamily = FontFamily.Monospace
                    )
                    Icon(
                        imageVector = Icons.Default.Close,
                        contentDescription = "Clear Selection",
                        tint = cyanColor,
                        modifier = Modifier
                            .size(16.dp)
                            .clickable { selectedIndex = null }
                    )
                }
            }
        }

        Spacer(modifier = Modifier.height(12.dp))

        Row(
            modifier = Modifier
                .fillMaxWidth()
                .height(180.dp)
        ) {
            Column(
                modifier = Modifier
                    .width(42.dp)
                    .fillMaxHeight(),
                verticalArrangement = Arrangement.SpaceBetween,
                horizontalAlignment = Alignment.End
            ) {
                Text("10h", color = labelColor, fontSize = 8.sp, fontFamily = FontFamily.Monospace)
                Text("5h", color = labelColor, fontSize = 8.sp, fontFamily = FontFamily.Monospace)
                Text("0h", color = labelColor, fontSize = 8.sp, fontFamily = FontFamily.Monospace)
            }

            Spacer(modifier = Modifier.width(6.dp))

            Canvas(
                modifier = Modifier
                    .weight(1f)
                    .fillMaxHeight()
                    .pointerInput(data) {
                        detectTapGestures { offset ->
                            val w = size.width
                            val touchX = offset.x
                            val div = (data.size - 1).toFloat().coerceAtLeast(1f)
                            selectedIndex = data.indices.minByOrNull { i ->
                                val ptX = if (data.size > 1) i * (w / div) else w / 2f
                                abs(ptX - touchX)
                            }
                        }
                    }
                    .pointerInput(data) {
                        detectDragGestures(
                            onDragStart = { offset ->
                                val w = size.width
                                val touchX = offset.x
                                val div = (data.size - 1).toFloat().coerceAtLeast(1f)
                                selectedIndex = data.indices.minByOrNull { i ->
                                    val ptX = if (data.size > 1) i * (w / div) else w / 2f
                                    abs(ptX - touchX)
                                }
                            },
                            onDrag = { change, _ ->
                                val w = size.width
                                val touchX = change.position.x
                                val div = (data.size - 1).toFloat().coerceAtLeast(1f)
                                selectedIndex = data.indices.minByOrNull { i ->
                                    val ptX = if (data.size > 1) i * (w / div) else w / 2f
                                    abs(ptX - touchX)
                                }
                            }
                        )
                    }
            ) {
                val w = size.width
                val h = size.height

                drawLine(gridColor, Offset(0f, 0f), Offset(w, 0f), strokeWidth = 1f)
                drawLine(gridColor, Offset(0f, h / 2f), Offset(w, h / 2f), strokeWidth = 1f)
                drawLine(gridColor, Offset(0f, h), Offset(w, h), strokeWidth = 1f)

                if (data.size >= 2) {
                    val sleepPath = Path()
                    val sanctumPath = Path()

                    data.forEachIndexed { i, pt ->
                        val x = i * (w / (data.size - 1))
                        val sleepY = h - (pt.primaryValue / 12.0 * h).coerceIn(0.0, h.toDouble()).toFloat()
                        val sanctumY = h - (pt.secondaryValue / 100.0 * h).coerceIn(0.0, h.toDouble()).toFloat()

                        if (i == 0) {
                            sleepPath.moveTo(x, sleepY)
                            sanctumPath.moveTo(x, sanctumY)
                        } else {
                            sleepPath.lineTo(x, sleepY)
                            sanctumPath.lineTo(x, sanctumY)
                        }
                    }

                    drawPath(sleepPath, color = cyanColor, style = Stroke(width = 2.dp.toPx()))
                    drawPath(sanctumPath, color = greenColor, style = Stroke(width = 2.dp.toPx()))
                }

                // Selected Point Guideline and Highlights
                val idx = selectedIndex
                if (idx != null && idx in data.indices) {
                    val selPt = data[idx]
                    val selX = if (data.size > 1) idx * (w / (data.size - 1)) else w / 2f
                    val sleepY = h - (selPt.primaryValue / 12.0 * h).coerceIn(0.0, h.toDouble()).toFloat()
                    val sanctumY = h - (selPt.secondaryValue / 100.0 * h).coerceIn(0.0, h.toDouble()).toFloat()

                    drawLine(
                        color = Color.White.copy(alpha = 0.7f),
                        start = Offset(selX, 0f),
                        end = Offset(selX, h),
                        strokeWidth = 1.dp.toPx(),
                        pathEffect = PathEffect.dashPathEffect(floatArrayOf(10f, 10f), 0f)
                    )

                    // Sleep Highlight
                    drawCircle(cyanColor.copy(alpha = 0.35f), 8.dp.toPx(), Offset(selX, sleepY))
                    drawCircle(Color.White, 4.dp.toPx(), Offset(selX, sleepY))
                    drawCircle(cyanColor, 2.5.dp.toPx(), Offset(selX, sleepY))

                    // Sanctum Highlight
                    drawCircle(greenColor.copy(alpha = 0.35f), 8.dp.toPx(), Offset(selX, sanctumY))
                    drawCircle(Color.White, 4.dp.toPx(), Offset(selX, sanctumY))
                    drawCircle(greenColor, 2.5.dp.toPx(), Offset(selX, sanctumY))
                }
            }
        }

        Spacer(modifier = Modifier.height(6.dp))

        Row(
            modifier = Modifier.fillMaxWidth().padding(start = 48.dp),
            horizontalArrangement = Arrangement.SpaceBetween
        ) {
            Text(startDateStr, color = labelColor, fontSize = 8.sp, fontFamily = FontFamily.Monospace)
            Text(midDateStr, color = labelColor, fontSize = 8.sp, fontFamily = FontFamily.Monospace)
            Text(endDateStr, color = labelColor, fontSize = 8.sp, fontFamily = FontFamily.Monospace)
        }
    }
}

@Composable
fun BloodPressureDualChart(
    data: List<DualVitalsPoint>,
    customTitle: String? = null
) {
    if (data.isEmpty()) {
        Box(
            modifier = Modifier
                .fillMaxWidth()
                .height(180.dp)
                .background(cardSurfaceColor(), RoundedCornerShape(4.dp))
                .padding(16.dp),
            contentAlignment = Alignment.Center
        ) {
            Text(
                "NOT_LOGGED",
                color = Color.Gray,
                fontSize = 12.sp,
                fontFamily = FontFamily.Monospace,
                fontWeight = FontWeight.Bold
            )
        }
        return
    }

    val cyanColor = Color(0xFF00CCFF)
    val pinkColor = Color(0xFFFF006E)
    val gridColor = Color.White.copy(alpha = 0.08f)
    val labelColor = Color.Gray

    val allValues = data.flatMap { listOf(it.primaryValue, it.secondaryValue) }
    val rawMin = allValues.minOrNull() ?: 60.0
    val rawMax = allValues.maxOrNull() ?: 140.0
    val padding = 10.0

    val minY = (rawMin - padding).coerceAtLeast(40.0)
    val maxY = (rawMax + padding).coerceAtLeast(140.0)
    val midY = (minY + maxY) / 2.0
    val rangeY = (maxY - minY).coerceAtLeast(1.0)

    val lastPt = data.last()
    val headerText = "${lastPt.primaryValue.toInt()}/${lastPt.secondaryValue.toInt()} mmHg"

    var selectedIndex by remember(data) { mutableStateOf<Int?>(null) }

    val startDate = data.first().date
    val endDate = data.last().date

    val midIndex = data.size / 2
    val midDate = data[midIndex].date

    val dateFormatter = DateTimeFormatter.ofPattern("M/d")
    val startDateStr = startDate.format(dateFormatter)
    val midDateStr = midDate.format(dateFormatter)
    val endDateStr = endDate.format(dateFormatter)

    val maxLabel = "${maxY.toInt()}"
    val midLabel = "${midY.toInt()}"
    val minLabel = "${minY.toInt()}"

    Column(
        modifier = Modifier
            .fillMaxWidth()
            .background(cardSurfaceColor(), RoundedCornerShape(4.dp))
            .padding(12.dp)
    ) {
        // Header row: Section title + Last value + Legend
        Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.SpaceBetween,
            verticalAlignment = Alignment.CenterVertically
        ) {
            Text(
                text = customTitle ?: "BLOOD_PRESSURE_TIMELINE",
                color = labelColor,
                fontSize = 10.sp,
                fontWeight = FontWeight.Bold,
                letterSpacing = 1.sp,
                fontFamily = FontFamily.Monospace
            )
            Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                Text("SYS", color = cyanColor, fontSize = 9.sp, fontWeight = FontWeight.Bold, fontFamily = FontFamily.Monospace)
                Text("•", color = Color.DarkGray, fontSize = 9.sp)
                Text("DIA", color = pinkColor, fontSize = 9.sp, fontWeight = FontWeight.Bold, fontFamily = FontFamily.Monospace)
                Spacer(modifier = Modifier.width(4.dp))
                Text(
                    text = headerText,
                    color = Color.White,
                    fontSize = 12.sp,
                    fontWeight = FontWeight.Black,
                    fontFamily = FontFamily.Monospace
                )
            }
        }

        AnimatedVisibility(visible = selectedIndex != null) {
            val sel = data.getOrNull(selectedIndex ?: -1)
            if (sel != null) {
                val selDateStr = sel.date.format(DateTimeFormatter.ofPattern("EEE, MMM d"))
                val selBpStr = "${sel.primaryValue.toInt()}/${sel.secondaryValue.toInt()} mmHg"
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(top = 8.dp)
                        .background(cyanColor.copy(alpha = 0.15f), RoundedCornerShape(2.dp))
                        .border(1.dp, cyanColor, RoundedCornerShape(2.dp))
                        .padding(horizontal = 8.dp, vertical = 4.dp),
                    horizontalArrangement = Arrangement.SpaceBetween,
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Text(
                        text = "$selDateStr: $selBpStr",
                        color = Color.White,
                        fontSize = 11.sp,
                        fontWeight = FontWeight.Bold,
                        fontFamily = FontFamily.Monospace
                    )
                    Icon(
                        imageVector = Icons.Default.Close,
                        contentDescription = "Clear Selection",
                        tint = cyanColor,
                        modifier = Modifier
                            .size(16.dp)
                            .clickable { selectedIndex = null }
                    )
                }
            }
        }

        Spacer(modifier = Modifier.height(12.dp))

        // Chart area with Y-axis ticks
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .height(180.dp)
        ) {
            Column(
                modifier = Modifier
                    .width(42.dp)
                    .fillMaxHeight(),
                verticalArrangement = Arrangement.SpaceBetween,
                horizontalAlignment = Alignment.End
            ) {
                Text(maxLabel, color = labelColor, fontSize = 8.sp, fontFamily = FontFamily.Monospace, maxLines = 1)
                Text(midLabel, color = labelColor, fontSize = 8.sp, fontFamily = FontFamily.Monospace, maxLines = 1)
                Text(minLabel, color = labelColor, fontSize = 8.sp, fontFamily = FontFamily.Monospace, maxLines = 1)
            }

            Spacer(modifier = Modifier.width(6.dp))

            Canvas(
                modifier = Modifier
                    .weight(1f)
                    .fillMaxHeight()
                    .pointerInput(data) {
                        detectTapGestures { offset ->
                            val w = size.width
                            val touchX = offset.x
                            val div = (data.size - 1).toFloat().coerceAtLeast(1f)
                            selectedIndex = data.indices.minByOrNull { i ->
                                val ptX = if (data.size > 1) i * (w / div) else w / 2f
                                abs(ptX - touchX)
                            }
                        }
                    }
                    .pointerInput(data) {
                        detectDragGestures(
                            onDragStart = { offset ->
                                val w = size.width
                                val touchX = offset.x
                                val div = (data.size - 1).toFloat().coerceAtLeast(1f)
                                selectedIndex = data.indices.minByOrNull { i ->
                                    val ptX = if (data.size > 1) i * (w / div) else w / 2f
                                    abs(ptX - touchX)
                                }
                            },
                            onDrag = { change, _ ->
                                val w = size.width
                                val touchX = change.position.x
                                val div = (data.size - 1).toFloat().coerceAtLeast(1f)
                                selectedIndex = data.indices.minByOrNull { i ->
                                    val ptX = if (data.size > 1) i * (w / div) else w / 2f
                                    abs(ptX - touchX)
                                }
                            }
                        )
                    }
            ) {
                val w = size.width
                val h = size.height

                // Grid lines
                drawLine(gridColor, Offset(0f, 0f), Offset(w, 0f), strokeWidth = 1f)
                drawLine(gridColor, Offset(0f, h / 2f), Offset(w, h / 2f), strokeWidth = 1f)
                drawLine(gridColor, Offset(0f, h), Offset(w, h), strokeWidth = 1f)

                // Reference dashed lines: 120 (Normal Systolic limit) & 80 (Normal Diastolic limit)
                val y120 = h - ((120.0 - minY) / rangeY * h).toFloat()
                if (y120 in 0f..h) {
                    drawLine(
                        Color.White.copy(alpha = 0.25f),
                        Offset(0f, y120),
                        Offset(w, y120),
                        strokeWidth = 1f,
                        pathEffect = PathEffect.dashPathEffect(floatArrayOf(8f, 6f))
                    )
                }

                val y80 = h - ((80.0 - minY) / rangeY * h).toFloat()
                if (y80 in 0f..h) {
                    drawLine(
                        Color.White.copy(alpha = 0.25f),
                        Offset(0f, y80),
                        Offset(w, y80),
                        strokeWidth = 1f,
                        pathEffect = PathEffect.dashPathEffect(floatArrayOf(8f, 6f))
                    )
                }

                if (data.size > 1) {
                    val sysPath = Path()
                    val diaPath = Path()

                    data.forEachIndexed { i, pt ->
                        val x = i * (w / (data.size - 1))
                        val ySys = h - ((pt.primaryValue - minY) / rangeY * h).toFloat()
                        val yDia = h - ((pt.secondaryValue - minY) / rangeY * h).toFloat()

                        if (i == 0) {
                            sysPath.moveTo(x, ySys)
                            diaPath.moveTo(x, yDia)
                        } else {
                            sysPath.lineTo(x, ySys)
                            diaPath.lineTo(x, yDia)
                        }
                    }

                    drawPath(sysPath, cyanColor, style = Stroke(width = 2.dp.toPx()))
                    drawPath(diaPath, pinkColor, style = Stroke(width = 2.dp.toPx()))

                    data.forEachIndexed { i, pt ->
                        val x = i * (w / (data.size - 1))
                        val ySys = h - ((pt.primaryValue - minY) / rangeY * h).toFloat()
                        val yDia = h - ((pt.secondaryValue - minY) / rangeY * h).toFloat()
                        drawCircle(cyanColor, 3.dp.toPx(), Offset(x, ySys))
                        drawCircle(pinkColor, 3.dp.toPx(), Offset(x, yDia))
                    }
                } else {
                    val x = w / 2f
                    val ySys = h - ((lastPt.primaryValue - minY) / rangeY * h).toFloat()
                    val yDia = h - ((lastPt.secondaryValue - minY) / rangeY * h).toFloat()
                    drawCircle(cyanColor, 4.dp.toPx(), Offset(x, ySys))
                    drawCircle(pinkColor, 4.dp.toPx(), Offset(x, yDia))
                }

                // Selected Point Guideline and Highlights
                val idx = selectedIndex
                if (idx != null && idx in data.indices) {
                    val selPt = data[idx]
                    val selX = if (data.size > 1) idx * (w / (data.size - 1)) else w / 2f
                    val ySys = h - ((selPt.primaryValue - minY) / rangeY * h).toFloat()
                    val yDia = h - ((selPt.secondaryValue - minY) / rangeY * h).toFloat()

                    drawLine(
                        color = Color.White.copy(alpha = 0.7f),
                        start = Offset(selX, 0f),
                        end = Offset(selX, h),
                        strokeWidth = 1.dp.toPx(),
                        pathEffect = PathEffect.dashPathEffect(floatArrayOf(10f, 10f), 0f)
                    )

                    // Systolic Highlight
                    drawCircle(cyanColor.copy(alpha = 0.35f), 8.dp.toPx(), Offset(selX, ySys))
                    drawCircle(Color.White, 4.dp.toPx(), Offset(selX, ySys))
                    drawCircle(cyanColor, 2.5.dp.toPx(), Offset(selX, ySys))

                    // Diastolic Highlight
                    drawCircle(pinkColor.copy(alpha = 0.35f), 8.dp.toPx(), Offset(selX, yDia))
                    drawCircle(Color.White, 4.dp.toPx(), Offset(selX, yDia))
                    drawCircle(pinkColor, 2.5.dp.toPx(), Offset(selX, yDia))
                }
            }
        }

        Spacer(modifier = Modifier.height(8.dp))

        // X-axis Dates row
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .padding(start = 48.dp),
            horizontalArrangement = Arrangement.SpaceBetween
        ) {
            Text(startDateStr, color = labelColor, fontSize = 8.sp, fontFamily = FontFamily.Monospace)
            if (data.size > 2) {
                Text(midDateStr, color = labelColor, fontSize = 8.sp, fontFamily = FontFamily.Monospace)
            }
            Text(endDateStr, color = labelColor, fontSize = 8.sp, fontFamily = FontFamily.Monospace)
        }
    }
}

@OptIn(ExperimentalFoundationApi::class)
@Composable
fun BodyEntryRow(
    entry: BodyEntryItem,
    onDelete: (String) -> Unit,
    onEdit: ((BodyEntryItem) -> Unit)? = null
) {
    var showMenu by remember { mutableStateOf(false) }
    val formatter = remember { DateTimeFormatter.ofPattern("EEE, MMM d, yyyy") }
    val dateStr = entry.date.format(formatter)
    val isToday = entry.date == LocalDate.now()

    Surface(
        modifier = Modifier
            .fillMaxWidth()
            .padding(vertical = 4.dp)
            .combinedClickable(
                onClick = {},
                onLongClick = { showMenu = true }
            ),
        color = MaterialTheme.colorScheme.surface,
        border = BorderStroke(1.dp, Color.White.copy(alpha = 0.05f)),
        shape = RoundedCornerShape(4.dp)
    ) {
        Row(
            modifier = Modifier.padding(14.dp),
            horizontalArrangement = Arrangement.SpaceBetween,
            verticalAlignment = Alignment.CenterVertically
        ) {
            Column(modifier = Modifier.weight(1f)) {
                Text(
                    text = dateStr,
                    color = Color.White,
                    fontSize = 12.sp,
                    fontWeight = FontWeight.Bold,
                    fontFamily = FontFamily.Monospace
                )
                Spacer(modifier = Modifier.height(2.dp))
                Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                    Text(
                        text = entry.timeStr,
                        color = Color.Gray,
                        fontSize = 10.sp,
                        fontFamily = FontFamily.Monospace
                    )
                    if (!entry.subtitle.isNullOrBlank()) {
                        Text("•", color = Color.DarkGray, fontSize = 9.sp)
                        Text(
                            text = entry.subtitle,
                            color = Color.DarkGray,
                            fontSize = 10.sp,
                            fontFamily = FontFamily.Monospace
                        )
                    }
                }
            }

            Text(
                text = entry.displayValue,
                color = MaterialTheme.colorScheme.primary,
                fontSize = 14.sp,
                fontWeight = FontWeight.Black,
                fontFamily = FontFamily.Monospace
            )

            Box {
                IconButton(onClick = { showMenu = true }, modifier = Modifier.size(24.dp)) {
                    Icon(
                        Icons.Default.MoreVert,
                        contentDescription = "ENTRY_OPTIONS",
                        tint = Color.Gray,
                        modifier = Modifier.size(16.dp)
                    )
                }
                DropdownMenu(expanded = showMenu, onDismissRequest = { showMenu = false }) {
                    if (isToday && onEdit != null) {
                        DropdownMenuItem(
                            text = { Text("EDIT_ENTRY", color = MaterialTheme.colorScheme.primary, fontSize = 11.sp, fontFamily = FontFamily.Monospace) },
                            onClick = {
                                onEdit(entry)
                                showMenu = false
                            }
                        )
                    }
                    DropdownMenuItem(
                        text = { Text("DELETE_ENTRY", color = Color.Red, fontSize = 11.sp, fontFamily = FontFamily.Monospace) },
                        onClick = {
                            onDelete(entry.id)
                            showMenu = false
                        }
                    )
                }
            }
        }
    }
}

@Composable
fun EditBloodPressureDialog(
    entry: BodyEntryItem,
    onDismiss: () -> Unit,
    onSave: (Double, Double, String, LocalDate, LocalTime, String?) -> Unit
) {
    var sysVal by remember { mutableStateOf(entry.primaryValue.toInt().toString()) }
    var diaVal by remember { mutableStateOf((entry.secondaryValue ?: 80.0).toInt().toString()) }
    var posture by remember { mutableStateOf("SITTING") }
    var note by remember { mutableStateOf(entry.subtitle ?: "") }

    Dialog(onDismissRequest = onDismiss) {
        Surface(
            color = MaterialTheme.colorScheme.surface,
            shape = RoundedCornerShape(8.dp),
            border = BorderStroke(1.dp, MaterialTheme.colorScheme.primary.copy(alpha = 0.5f))
        ) {
            Column(
                modifier = Modifier
                    .padding(18.dp)
                    .verticalScroll(rememberScrollState())
            ) {
                Text(
                    text = "EDIT BLOOD PRESSURE ENTRY",
                    color = MaterialTheme.colorScheme.primary,
                    fontWeight = FontWeight.Black,
                    fontSize = 14.sp,
                    fontFamily = FontFamily.Monospace
                )

                Spacer(modifier = Modifier.height(16.dp))

                Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    OutlinedTextField(
                        value = sysVal,
                        onValueChange = { sysVal = it },
                        label = { Text("SYSTOLIC (mmHg)", fontSize = 10.sp, fontFamily = FontFamily.Monospace) },
                        keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Number),
                        modifier = Modifier.weight(1f),
                        textStyle = MaterialTheme.typography.bodyMedium.copy(fontFamily = FontFamily.Monospace)
                    )
                    OutlinedTextField(
                        value = diaVal,
                        onValueChange = { diaVal = it },
                        label = { Text("DIASTOLIC (mmHg)", fontSize = 10.sp, fontFamily = FontFamily.Monospace) },
                        keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Number),
                        modifier = Modifier.weight(1f),
                        textStyle = MaterialTheme.typography.bodyMedium.copy(fontFamily = FontFamily.Monospace)
                    )
                }

                Spacer(modifier = Modifier.height(12.dp))
                Text("POSTURE", color = Color.Gray, fontSize = 9.sp, fontFamily = FontFamily.Monospace)
                Row(modifier = Modifier.padding(top = 4.dp), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    listOf("SITTING", "STANDING").forEach { p ->
                        val isSel = posture == p
                        FilterChip(
                            selected = isSel,
                            onClick = { posture = p },
                            label = { Text(p, fontSize = 9.sp, fontFamily = FontFamily.Monospace) },
                            colors = FilterChipDefaults.filterChipColors(
                                selectedContainerColor = MaterialTheme.colorScheme.primary.copy(alpha = 0.2f),
                                selectedLabelColor = MaterialTheme.colorScheme.primary
                            )
                        )
                    }
                }

                Spacer(modifier = Modifier.height(12.dp))
                OutlinedTextField(
                    value = note,
                    onValueChange = { note = it },
                    label = { Text("NOTE (OPTIONAL)", fontSize = 10.sp, fontFamily = FontFamily.Monospace) },
                    modifier = Modifier.fillMaxWidth(),
                    textStyle = MaterialTheme.typography.bodyMedium.copy(fontFamily = FontFamily.Monospace)
                )

                Spacer(modifier = Modifier.height(20.dp))

                Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.End) {
                    TextButton(onClick = onDismiss) {
                        Text("CANCEL", color = Color.Gray, fontFamily = FontFamily.Monospace)
                    }
                    Spacer(modifier = Modifier.width(8.dp))
                    Button(
                        onClick = {
                            val sys = sysVal.toDoubleOrNull()
                            val dia = diaVal.toDoubleOrNull()
                            if (sys != null && dia != null) {
                                onSave(sys, dia, posture, entry.date, LocalTime.now(), note.ifBlank { null })
                                onDismiss()
                            }
                        },
                        colors = ButtonDefaults.buttonColors(containerColor = MaterialTheme.colorScheme.primary)
                    ) {
                        Text("SAVE_ENTRY", color = Color.Black, fontWeight = FontWeight.Bold, fontFamily = FontFamily.Monospace)
                    }
                }
            }
        }
    }
}

@Composable
fun RecordBodyMetricDialog(
    metricType: VitalsType,
    isImperial: Boolean,
    onDismiss: () -> Unit,
    onSaveWeight: (Double, LocalDate, LocalTime, String?) -> Unit,
    onSaveBf: (Double, String, LocalDate, LocalTime, String?) -> Unit,
    onSaveBp: (Double, Double, String, LocalDate, LocalTime, String?) -> Unit
) {
    var date by remember { mutableStateOf(LocalDate.now()) }
    var time by remember { mutableStateOf(LocalTime.now()) }
    var note by remember { mutableStateOf("") }

    // Metric specific inputs
    var val1 by remember { mutableStateOf("") } // Weight (lbs or kg), BF%, or Sys
    var val2 by remember { mutableStateOf("") } // Dia
    var selectedMethod by remember { mutableStateOf("CALIPER") }
    var selectedPosture by remember { mutableStateOf("SITTING") }

    val title = when (metricType) {
        VitalsType.BLOOD_PRESSURE -> "RECORD_BLOOD_PRESSURE"
        VitalsType.WEIGHT -> "RECORD_WEIGHT"
        VitalsType.BF_PCT -> "RECORD_BODY_FAT"
        else -> "RECORD_ENTRY"
    }

    Dialog(onDismissRequest = onDismiss) {
        Surface(
            color = MaterialTheme.colorScheme.surface,
            shape = RoundedCornerShape(8.dp),
            border = BorderStroke(1.dp, MaterialTheme.colorScheme.primary.copy(alpha = 0.5f))
        ) {
            Column(
                modifier = Modifier
                    .padding(18.dp)
                    .verticalScroll(rememberScrollState())
            ) {
                Text(
                    text = title,
                    color = MaterialTheme.colorScheme.primary,
                    fontWeight = FontWeight.Black,
                    fontSize = 14.sp,
                    fontFamily = FontFamily.Monospace
                )

                Spacer(modifier = Modifier.height(16.dp))

                when (metricType) {
                    VitalsType.BLOOD_PRESSURE -> {
                        Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                            OutlinedTextField(
                                value = val1,
                                onValueChange = { val1 = it },
                                label = { Text("SYSTOLIC (mmHg)", fontSize = 10.sp, fontFamily = FontFamily.Monospace) },
                                keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Number),
                                modifier = Modifier.weight(1f),
                                textStyle = MaterialTheme.typography.bodyMedium.copy(fontFamily = FontFamily.Monospace)
                            )
                            OutlinedTextField(
                                value = val2,
                                onValueChange = { val2 = it },
                                label = { Text("DIASTOLIC (mmHg)", fontSize = 10.sp, fontFamily = FontFamily.Monospace) },
                                keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Number),
                                modifier = Modifier.weight(1f),
                                textStyle = MaterialTheme.typography.bodyMedium.copy(fontFamily = FontFamily.Monospace)
                            )
                        }

                        Spacer(modifier = Modifier.height(12.dp))
                        Text("POSTURE", color = Color.Gray, fontSize = 9.sp, fontFamily = FontFamily.Monospace)
                        Row(modifier = Modifier.padding(top = 4.dp), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                            listOf("SITTING", "STANDING").forEach { posture ->
                                val isSel = selectedPosture == posture
                                FilterChip(
                                    selected = isSel,
                                    onClick = { selectedPosture = posture },
                                    label = { Text(posture, fontSize = 9.sp, fontFamily = FontFamily.Monospace) },
                                    colors = FilterChipDefaults.filterChipColors(
                                        selectedContainerColor = MaterialTheme.colorScheme.primary.copy(alpha = 0.2f),
                                        selectedLabelColor = MaterialTheme.colorScheme.primary
                                    )
                                )
                            }
                        }
                    }
                    VitalsType.WEIGHT -> {
                        val unitLabel = if (isImperial) "LBS" else "KG"
                        OutlinedTextField(
                            value = val1,
                            onValueChange = { val1 = it },
                            label = { Text("WEIGHT ($unitLabel)", fontSize = 10.sp, fontFamily = FontFamily.Monospace) },
                            keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Decimal),
                            modifier = Modifier.fillMaxWidth(),
                            textStyle = MaterialTheme.typography.bodyMedium.copy(fontFamily = FontFamily.Monospace)
                        )
                    }
                    VitalsType.BF_PCT -> {
                        OutlinedTextField(
                            value = val1,
                            onValueChange = { val1 = it },
                            label = { Text("BODY FAT (%)", fontSize = 10.sp, fontFamily = FontFamily.Monospace) },
                            keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Decimal),
                            modifier = Modifier.fillMaxWidth(),
                            textStyle = MaterialTheme.typography.bodyMedium.copy(fontFamily = FontFamily.Monospace)
                        )
                        Spacer(modifier = Modifier.height(12.dp))
                        Text("MEASUREMENT METHOD", color = Color.Gray, fontSize = 9.sp, fontFamily = FontFamily.Monospace)
                        LazyRow(modifier = Modifier.padding(top = 4.dp), horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                            items(listOf("CALIPER", "DEXA", "BIA_SCALE", "NAVY_TAPE", "PHOTO_EST")) { m ->
                                val isSel = selectedMethod == m
                                FilterChip(
                                    selected = isSel,
                                    onClick = { selectedMethod = m },
                                    label = { Text(m, fontSize = 9.sp, fontFamily = FontFamily.Monospace) },
                                    colors = FilterChipDefaults.filterChipColors(
                                        selectedContainerColor = Color(0xFFFF0088).copy(alpha = 0.2f),
                                        selectedLabelColor = Color(0xFFFF0088)
                                    )
                                )
                            }
                        }
                    }
                    else -> {}
                }

                Spacer(modifier = Modifier.height(12.dp))
                OutlinedTextField(
                    value = note,
                    onValueChange = { note = it },
                    label = { Text("NOTE (OPTIONAL)", fontSize = 10.sp, fontFamily = FontFamily.Monospace) },
                    modifier = Modifier.fillMaxWidth(),
                    textStyle = MaterialTheme.typography.bodyMedium.copy(fontFamily = FontFamily.Monospace)
                )

                Spacer(modifier = Modifier.height(20.dp))

                Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.End) {
                    TextButton(onClick = onDismiss) {
                        Text("CANCEL", color = Color.Gray, fontFamily = FontFamily.Monospace)
                    }
                    Spacer(modifier = Modifier.width(8.dp))
                    Button(
                        onClick = {
                            when (metricType) {
                                VitalsType.BLOOD_PRESSURE -> {
                                    val sys = val1.toDoubleOrNull()
                                    val dia = val2.toDoubleOrNull()
                                    if (sys != null && dia != null) {
                                        onSaveBp(sys, dia, selectedPosture, date, time, note.ifBlank { null })
                                        onDismiss()
                                    }
                                }
                                VitalsType.WEIGHT -> {
                                    val w = val1.toDoubleOrNull()
                                    if (w != null) {
                                        val kg = if (isImperial) w * 0.45359237 else w
                                        onSaveWeight(kg, date, time, note.ifBlank { null })
                                        onDismiss()
                                    }
                                }
                                VitalsType.BF_PCT -> {
                                    val bf = val1.toDoubleOrNull()
                                    if (bf != null) {
                                        onSaveBf(bf, selectedMethod, date, time, note.ifBlank { null })
                                        onDismiss()
                                    }
                                }
                                else -> onDismiss()
                            }
                        },
                        colors = ButtonDefaults.buttonColors(containerColor = MaterialTheme.colorScheme.primary)
                    ) {
                        Text("SAVE_ENTRY", color = Color.Black, fontWeight = FontWeight.Bold, fontFamily = FontFamily.Monospace)
                    }
                }
            }
        }
    }
}

@Composable
fun VitalsChart(
    data: List<VitalsPoint>,
    sessionSummaries: List<SessionSummary>,
    vitalsType: VitalsType,
    customTitle: String? = null,
    isImperial: Boolean = false
) {
    if (data.isEmpty()) {
        Box(
            modifier = Modifier
                .fillMaxWidth()
                .height(180.dp)
                .background(cardSurfaceColor(), RoundedCornerShape(4.dp))
                .padding(16.dp),
            contentAlignment = Alignment.Center
        ) {
            Text(
                "NOT_LOGGED",
                color = Color.Gray,
                fontSize = 12.sp,
                fontFamily = FontFamily.Monospace,
                fontWeight = FontWeight.Bold
            )
        }
        return
    }

    val primaryColor = MaterialTheme.colorScheme.primary
    val cyanColor = Color(0xFF00CCFF)
    val gridColor = Color.White.copy(alpha = 0.08f)
    val labelColor = Color.Gray

    var selectedIndex by remember(data) { mutableStateOf<Int?>(null) }

    val rawMin = data.minOf { it.value }
    val rawMax = data.maxOf { it.value }
    val rawRange = rawMax - rawMin

    val canBeZero = vitalsType == VitalsType.STEPS || 
                    vitalsType == VitalsType.KCAL_TOTAL || 
                    vitalsType == VitalsType.KCAL_EATEN

    val padding = if (rawRange == 0.0) {
        if (rawMin == 0.0) 1.0 else rawMin * 0.05
    } else {
        rawRange * 0.05
    }

    val minY = if (canBeZero) 0.0 else (rawMin - padding).coerceAtLeast(0.0)
    val maxY = rawMax + padding
    val midY = (minY + maxY) / 2.0
    val rangeY = (maxY - minY).coerceAtLeast(1.0)

    val lastValue = data.last().value
    val headerText = formatHeaderValue(lastValue, vitalsType, isImperial)

    val startDate = data.first().date
    val endDate = data.last().date
    val daysRange = java.time.temporal.ChronoUnit.DAYS.between(startDate, endDate).coerceAtLeast(1)

    val midIndex = data.size / 2
    val midDate = data[midIndex].date

    val dateFormatter = DateTimeFormatter.ofPattern("M/d")
    val startDateStr = startDate.format(dateFormatter)
    val midDateStr = midDate.format(dateFormatter)
    val endDateStr = endDate.format(dateFormatter)

    val maxLabel = formatAxisValue(maxY, vitalsType, isImperial)
    val midLabel = formatAxisValue(midY, vitalsType, isImperial)
    val minLabel = formatAxisValue(minY, vitalsType, isImperial)

    Column(
        modifier = Modifier
            .fillMaxWidth()
            .background(cardSurfaceColor(), RoundedCornerShape(4.dp))
            .padding(12.dp)
    ) {
        // Header row: Section title + Last value with unit
        Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.SpaceBetween,
            verticalAlignment = Alignment.CenterVertically
        ) {
            Text(
                text = customTitle ?: "${vitalsType.name}_TIMELINE",
                color = labelColor,
                fontSize = 10.sp,
                fontWeight = FontWeight.Bold,
                letterSpacing = 1.sp,
                fontFamily = FontFamily.Monospace
            )
            Text(
                text = headerText,
                color = cyanColor,
                fontSize = 12.sp,
                fontWeight = FontWeight.Black,
                fontFamily = FontFamily.Monospace
            )
        }

        AnimatedVisibility(visible = selectedIndex != null) {
            val sel = data.getOrNull(selectedIndex ?: -1)
            if (sel != null) {
                val selDateStr = sel.date.format(DateTimeFormatter.ofPattern("EEE, MMM d"))
                val selValStr = formatHeaderValue(sel.value, vitalsType, isImperial)
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(top = 8.dp)
                        .background(cyanColor.copy(alpha = 0.15f), RoundedCornerShape(2.dp))
                        .border(1.dp, cyanColor, RoundedCornerShape(2.dp))
                        .padding(horizontal = 8.dp, vertical = 4.dp),
                    horizontalArrangement = Arrangement.SpaceBetween,
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Text(
                        text = "$selDateStr: $selValStr",
                        color = Color.White,
                        fontSize = 11.sp,
                        fontWeight = FontWeight.Bold,
                        fontFamily = FontFamily.Monospace
                    )
                    Icon(
                        imageVector = Icons.Default.Close,
                        contentDescription = "Clear Selection",
                        tint = cyanColor,
                        modifier = Modifier
                            .size(16.dp)
                            .clickable { selectedIndex = null }
                    )
                }
            }
        }

        Spacer(modifier = Modifier.height(12.dp))

        // Chart area with Y-axis ticks
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .height(180.dp)
        ) {
            // Y-axis labels column
            Column(
                modifier = Modifier
                    .width(42.dp)
                    .fillMaxHeight(),
                verticalArrangement = Arrangement.SpaceBetween,
                horizontalAlignment = Alignment.End
            ) {
                Text(maxLabel, color = labelColor, fontSize = 8.sp, fontFamily = FontFamily.Monospace, maxLines = 1)
                Text(midLabel, color = labelColor, fontSize = 8.sp, fontFamily = FontFamily.Monospace, maxLines = 1)
                Text(minLabel, color = labelColor, fontSize = 8.sp, fontFamily = FontFamily.Monospace, maxLines = 1)
            }

            Spacer(modifier = Modifier.width(6.dp))

            // Canvas for grid, session ticks, sparkline, and points
            Canvas(
                modifier = Modifier
                    .weight(1f)
                    .fillMaxHeight()
                    .pointerInput(data, daysRange) {
                        detectTapGestures { offset ->
                            val w = size.width
                            val touchX = offset.x
                            selectedIndex = data.indices.minByOrNull { i ->
                                val pointX = (ChronoUnit.DAYS.between(startDate, data[i].date).toFloat() / daysRange) * w
                                abs(pointX - touchX)
                            }
                        }
                    }
                    .pointerInput(data, daysRange) {
                        detectDragGestures(
                            onDragStart = { offset ->
                                val w = size.width
                                val touchX = offset.x
                                selectedIndex = data.indices.minByOrNull { i ->
                                    val pointX = (ChronoUnit.DAYS.between(startDate, data[i].date).toFloat() / daysRange) * w
                                    abs(pointX - touchX)
                                }
                            },
                            onDrag = { change, _ ->
                                val w = size.width
                                val touchX = change.position.x
                                selectedIndex = data.indices.minByOrNull { i ->
                                    val pointX = (ChronoUnit.DAYS.between(startDate, data[i].date).toFloat() / daysRange) * w
                                    abs(pointX - touchX)
                                }
                            }
                        )
                    }
            ) {
                val w = size.width
                val h = size.height

                // 3 Horizontal Grid lines corresponding to Y-axis ticks
                drawLine(gridColor, Offset(0f, 0f), Offset(w, 0f), strokeWidth = 1f)
                drawLine(gridColor, Offset(0f, h / 2f), Offset(w, h / 2f), strokeWidth = 1f)
                drawLine(gridColor, Offset(0f, h), Offset(w, h), strokeWidth = 1f)

                // Session Ticks (vertical training-day lines)
                sessionSummaries.forEach { session ->
                    if ((session.date.isAfter(startDate) || session.date.isEqual(startDate)) &&
                        (session.date.isBefore(endDate) || session.date.isEqual(endDate))) {
                        val d = ChronoUnit.DAYS.between(startDate, session.date)
                        val x = (d.toFloat() / daysRange) * w
                        drawLine(
                            color = primaryColor.copy(alpha = 0.35f),
                            start = Offset(x, 0f),
                            end = Offset(x, h),
                            strokeWidth = 1.dp.toPx()
                        )
                    }
                }

                // Line Path
                val path = Path()
                data.forEachIndexed { index, point ->
                    val d = ChronoUnit.DAYS.between(startDate, point.date)
                    val x = (d.toFloat() / daysRange) * w
                    val y = h - (((point.value - minY) / rangeY) * h).toFloat()

                    if (index == 0) {
                        path.moveTo(x, y)
                    } else {
                        path.lineTo(x, y)
                    }
                }

                drawPath(
                    path = path,
                    color = cyanColor,
                    style = Stroke(width = 2.dp.toPx())
                )

                // Data Points
                data.forEach { point ->
                    val d = ChronoUnit.DAYS.between(startDate, point.date)
                    val x = (d.toFloat() / daysRange) * w
                    val y = h - (((point.value - minY) / rangeY) * h).toFloat()
                    drawCircle(
                        color = cyanColor,
                        radius = 2.5.dp.toPx(),
                        center = Offset(x, y)
                    )
                }

                // Selected Point Guideline and Highlight
                val idx = selectedIndex
                if (idx != null && idx in data.indices) {
                    val selPoint = data[idx]
                    val d = ChronoUnit.DAYS.between(startDate, selPoint.date)
                    val selX = (d.toFloat() / daysRange) * w
                    val selY = h - (((selPoint.value - minY) / rangeY) * h).toFloat()

                    drawLine(
                        color = Color.White.copy(alpha = 0.7f),
                        start = Offset(selX, 0f),
                        end = Offset(selX, h),
                        strokeWidth = 1.dp.toPx(),
                        pathEffect = PathEffect.dashPathEffect(floatArrayOf(10f, 10f), 0f)
                    )

                    drawCircle(
                        color = cyanColor.copy(alpha = 0.35f),
                        radius = 8.dp.toPx(),
                        center = Offset(selX, selY)
                    )
                    drawCircle(
                        color = Color.White,
                        radius = 4.dp.toPx(),
                        center = Offset(selX, selY)
                    )
                    drawCircle(
                        color = cyanColor,
                        radius = 2.5.dp.toPx(),
                        center = Offset(selX, selY)
                    )
                }
            }
        }

        Spacer(modifier = Modifier.height(6.dp))

        // X-axis dates row (M/D)
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .padding(start = 48.dp),
            horizontalArrangement = Arrangement.SpaceBetween
        ) {
            Text(startDateStr, color = labelColor, fontSize = 8.sp, fontFamily = FontFamily.Monospace)
            if (data.size > 2) {
                Text(midDateStr, color = labelColor, fontSize = 8.sp, fontFamily = FontFamily.Monospace)
            }
            Text(endDateStr, color = labelColor, fontSize = 8.sp, fontFamily = FontFamily.Monospace)
        }
    }
}

@Composable
fun FuelEmptyState() {
    Box(
        modifier = Modifier
            .fillMaxWidth()
            .height(200.dp)
            .background(cardSurfaceColor(), RoundedCornerShape(4.dp)),
        contentAlignment = Alignment.Center
    ) {
        Column(horizontalAlignment = Alignment.CenterHorizontally) {
            Text(
                "No fuel snapshots recorded.",
                color = Color.Gray,
                fontSize = 12.sp,
                fontFamily = FontFamily.Monospace
            )
            Text(
                "Weight or profile changes trigger logs.",
                color = Color.DarkGray,
                fontSize = 10.sp,
                fontFamily = FontFamily.Monospace
            )
        }
    }
}

@Composable
fun FuelChart(
    history: List<com.neon.ascent.core.domain.workout.models.FuelSnapshot>,
    isImperial: Boolean = false
) {
    val data = history.sortedBy { it.timestamp }
    val primaryColor = MaterialTheme.colorScheme.primary
    Column {
        Canvas(
            modifier = Modifier
                .fillMaxWidth()
                .height(220.dp)
                .background(cardSurfaceColor(), RoundedCornerShape(4.dp))
                .padding(16.dp)
        ) {
            val width = size.width
            val height = size.height
            
            val minWeight = data.minOf { it.weightKg } * 0.95f
            val maxWeight = data.maxOf { it.weightKg } * 1.05f
            val weightRange = (maxWeight - minWeight).coerceAtLeast(1f)
            
            val minTdee = data.minOf { it.tdee } * 0.9f
            val maxTdee = data.maxOf { it.tdee } * 1.1f
            val tdeeRange = (maxTdee - minTdee).coerceAtLeast(1f)
            
            val start = data.first().timestamp.toEpochMilli()
            val end = data.last().timestamp.toEpochMilli()
            val timeRange = (end - start).coerceAtLeast(1).toFloat()

            // TDEE Background Path (Step)
            val tdeePath = Path()
            data.forEachIndexed { i, snapshot ->
                val x = (snapshot.timestamp.toEpochMilli() - start) / timeRange * width
                val y = height - ((snapshot.tdee - minTdee) / tdeeRange * height)
                if (i == 0) {
                    tdeePath.moveTo(x, y)
                } else {
                    val prevX = (data[i-1].timestamp.toEpochMilli() - start) / timeRange * width
                    val prevY = height - ((data[i-1].tdee - minTdee) / tdeeRange * height)
                    tdeePath.lineTo(x, prevY)
                    tdeePath.lineTo(x, y)
                }
            }
            drawPath(tdeePath, Color(0xFF00CCFF).copy(alpha = 0.15f), style = Stroke(1.dp.toPx()))

            // Weight Line
            val weightPath = Path()
            data.forEachIndexed { i, snapshot ->
                val x = (snapshot.timestamp.toEpochMilli() - start) / timeRange * width
                val y = height - ((snapshot.weightKg - minWeight) / weightRange * height)
                if (i == 0) weightPath.moveTo(x, y) else weightPath.lineTo(x, y)
            }
            drawPath(weightPath, primaryColor, style = Stroke(2.dp.toPx()))
            
            data.forEach { snapshot ->
                val x = (snapshot.timestamp.toEpochMilli() - start) / timeRange * width
                val y = height - ((snapshot.weightKg - minWeight) / weightRange * height)
                drawCircle(primaryColor, 3.dp.toPx(), Offset(x, y))
            }
        }
        
        Spacer(modifier = Modifier.height(12.dp))
        
        // Latest Metrics
        val latest = data.last()
        val weightStr = if (isImperial) {
            String.format(Locale.US, "%.1f lbs", latest.weightKg * 2.20462262f)
        } else {
            String.format(Locale.US, "%.1f kg", latest.weightKg)
        }
        Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            FuelMetric("WEIGHT", weightStr, MaterialTheme.colorScheme.primary, Modifier.weight(1f))
            FuelMetric("TDEE", "${latest.tdee}", Color(0xFF00CCFF), Modifier.weight(1f))
            FuelMetric("PROTEIN", "${latest.protein}g", Color(0xFFFF006E), Modifier.weight(1f))
        }
    }
}

@Composable
fun FuelMetric(label: String, value: String, color: Color, modifier: Modifier = Modifier) {
    Column(
        modifier = modifier
            .background(cardSurfaceColor03(), RoundedCornerShape(2.dp))
            .border(1.dp, color.copy(alpha = 0.1f), RoundedCornerShape(2.dp))
            .padding(8.dp),
        horizontalAlignment = Alignment.CenterHorizontally
    ) {
        Text(label, color = Color.Gray, fontSize = 8.sp, fontWeight = FontWeight.Bold, fontFamily = FontFamily.Monospace)
        Text(value, color = color, fontSize = 14.sp, fontWeight = FontWeight.Black, fontFamily = FontFamily.Monospace)
    }
}

@Composable
fun LoadingWing(label: String) {
    Box(modifier = Modifier.fillMaxSize(), contentAlignment = Alignment.Center) {
        Column(horizontalAlignment = Alignment.CenterHorizontally) {
            CircularProgressIndicator(color = MaterialTheme.colorScheme.primary, modifier = Modifier.size(32.dp))
            Spacer(modifier = Modifier.height(16.dp))
            Text(
                text = "$label...",
                color = MaterialTheme.colorScheme.primary,
                fontSize = 10.sp,
                fontFamily = FontFamily.Monospace,
                fontWeight = FontWeight.Bold,
                letterSpacing = 2.sp
            )
        }
    }
}

fun formatVolume(volume: Long): String {
    return if (volume >= 1000) "%.1fk".format(volume / 1000f) else volume.toString()
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun ExerciseDossierPane(
    uiState: CodexUiState,
    onBack: () -> Unit,
    onSetTargetWeight: (Float) -> Unit = {},
    onTogglePreferNativeOverHeavy: () -> Unit = {},
    onPeriodSelected: (CodexPeriod) -> Unit = {},
    onToggleRepCap: () -> Unit = {}
) {
    val dossier = uiState.dossier
    val isImperial = uiState.isImperial
    Scaffold(
        topBar = {
            CenterAlignedTopAppBar(
                title = { Text(dossier?.exercise?.name?.uppercase() ?: "EXERCISE_DOSSIER", style = MaterialTheme.typography.labelLarge.copy(letterSpacing = 2.sp)) },
                navigationIcon = {
                    IconButton(onClick = onBack) {
                        Icon(Icons.AutoMirrored.Filled.ArrowBack, contentDescription = "BACK")
                    }
                },
                colors = TopAppBarDefaults.centerAlignedTopAppBarColors(
                    containerColor = MaterialTheme.colorScheme.background,
                    titleContentColor = MaterialTheme.colorScheme.primary
                )
            )
        },
        containerColor = MaterialTheme.colorScheme.background
    ) { padding ->
        if (dossier == null) {
            LoadingWing("COMPILING_DOSSIER")
            return@Scaffold
        }

        val currentW = dossier.weightSeries.lastOrNull()?.value ?: 0f

        Column(
            modifier = Modifier
                .fillMaxSize()
                .padding(padding)
                .verticalScroll(rememberScrollState())
                .padding(16.dp)
        ) {
            // Estimated 1RM Strength Curve (native-preferred, soft-deload shaded, dual visual mode)
            ExerciseE1rmCurveCard(
                series = dossier.e1rmSeries,
                selectedPeriod = uiState.selectedPeriod,
                preferNativeOverHeavy = uiState.preferNativeOverHeavy,
                repCap = uiState.strengthCurveRepCap,
                isImperial = isImperial,
                onPeriodSelected = onPeriodSelected,
                onTogglePreferNativeOverHeavy = onTogglePreferNativeOverHeavy,
                onToggleRepCap = onToggleRepCap
            )

            Spacer(modifier = Modifier.height(16.dp))

            // Progression Velocity & Target Date Cards Row
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.spacedBy(10.dp)
            ) {
                // Velocity Card
                Surface(
                    modifier = Modifier.weight(1f),
                    color = cardSurfaceColor(),
                    shape = RoundedCornerShape(4.dp),
                    border = BorderStroke(1.dp, Color.White.copy(alpha = 0.05f))
                ) {
                    Column(modifier = Modifier.padding(12.dp)) {
                        Text(
                            text = "WEEKLY VELOCITY",
                            color = Color.Gray,
                            fontSize = 9.sp,
                            fontWeight = FontWeight.Bold,
                            fontFamily = FontFamily.Monospace
                        )
                        Spacer(modifier = Modifier.height(4.dp))
                        val velStr = if (dossier.weeklyVelocityLbs > 0f) "+${String.format(Locale.US, "%.1f", dossier.weeklyVelocityLbs)} LBS/WK" else "STATIONARY"
                        Text(
                            text = velStr,
                            color = if (dossier.weeklyVelocityLbs > 0f) Color(0xFF00FF9C) else Color.Gray,
                            fontSize = 13.sp,
                            fontWeight = FontWeight.Black,
                            fontFamily = FontFamily.Monospace
                        )
                    }
                }

                // Target Date Card
                Surface(
                    modifier = Modifier.weight(1.3f),
                    color = cardSurfaceColor(),
                    shape = RoundedCornerShape(4.dp),
                    border = BorderStroke(1.dp, MaterialTheme.colorScheme.primary.copy(alpha = 0.3f))
                ) {
                    Column(modifier = Modifier.padding(12.dp)) {
                        Text(
                            text = "GOAL TARGET PREDICTION",
                            color = MaterialTheme.colorScheme.primary,
                            fontSize = 9.sp,
                            fontWeight = FontWeight.Bold,
                            fontFamily = FontFamily.Monospace
                        )
                        Spacer(modifier = Modifier.height(4.dp))
                        val predStr = dossier.predictedTargetDate?.toString() ?: "ESTIMATING..."
                        Text(
                            text = if (dossier.targetWeightLbs > 0f) "${dossier.targetWeightLbs.toInt()} LBS @ $predStr" else "SET GOAL TARGET",
                            color = Color.White,
                            fontSize = 12.sp,
                            fontWeight = FontWeight.Black,
                            fontFamily = FontFamily.Monospace
                        )
                        if (dossier.predictionConfidenceText != null) {
                            Text(
                                text = dossier.predictionConfidenceText,
                                color = Color.Gray,
                                fontSize = 8.sp,
                                fontFamily = FontFamily.Monospace
                            )
                        }
                    }
                }
            }

            Spacer(modifier = Modifier.height(16.dp))

            // Target Weight Adjuster Bar
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .background(cardSurfaceColor(), RoundedCornerShape(4.dp))
                    .padding(8.dp),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.SpaceBetween
            ) {
                Text(
                    text = "TARGET GOAL: ${dossier.targetWeightLbs.toInt()} LBS",
                    color = Color.White,
                    fontSize = 10.sp,
                    fontWeight = FontWeight.Bold,
                    fontFamily = FontFamily.Monospace
                )
                Row(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                    listOf(5f, 10f, 25f).forEach { inc ->
                        Box(
                            modifier = Modifier
                                .clip(RoundedCornerShape(4.dp))
                                .background(MaterialTheme.colorScheme.primary.copy(alpha = 0.15f))
                                .border(1.dp, MaterialTheme.colorScheme.primary.copy(alpha = 0.3f), RoundedCornerShape(4.dp))
                                .clickable { onSetTargetWeight(currentW + inc) }
                                .padding(horizontal = 6.dp, vertical = 3.dp)
                        ) {
                            Text(
                                text = "+${inc.toInt()} LBS",
                                color = MaterialTheme.colorScheme.primary,
                                fontSize = 9.sp,
                                fontWeight = FontWeight.Bold,
                                fontFamily = FontFamily.Monospace
                            )
                        }
                    }
                }
            }

            Spacer(modifier = Modifier.height(16.dp))

            SectionHeader("PROGRESSION_STEP_FUNCTION")
            DossierChart(dossier)

            Spacer(modifier = Modifier.height(24.dp))

            if (dossier.nextIncrementCopy != null) {
                ProgressionBanner(
                    text = dossier.nextIncrementCopy!!,
                    color = MaterialTheme.colorScheme.primary,
                    icon = Icons.Default.Bolt
                )
                Spacer(modifier = Modifier.height(24.dp))
            }

            SectionHeader("SESSION_HISTORY")
            dossier.sessions.forEach { session ->
                DossierSessionRow(session)
            }

            Spacer(modifier = Modifier.height(100.dp))
        }
    }
}

@Composable
fun DossierChart(dossier: ExerciseDossier) {
    Canvas(
        modifier = Modifier
            .fillMaxWidth()
            .height(220.dp)
            .background(cardSurfaceColor(), RoundedCornerShape(4.dp))
            .padding(16.dp)
    ) {
        val data = dossier.weightSeries
        if (data.isEmpty()) return@Canvas

        val targetW = dossier.targetWeightLbs
        val maxVal = maxOf(data.maxOf { it.value }, if (targetW > 0f) targetW else 0f).coerceAtLeast(1f)
        val minVal = data.minOf { it.value }.coerceAtMost(maxVal - 1f)
        val range = (maxVal - minVal).coerceAtLeast(1f)

        // Draw Target Horizon Line if present
        if (targetW > 0f) {
            val targetY = size.height - ((targetW - minVal) / range * size.height)
            drawLine(
                color = Color(0xFFFF8C00),
                start = Offset(0f, targetY),
                end = Offset(size.width, targetY),
                strokeWidth = 1.dp.toPx(),
                pathEffect = PathEffect.dashPathEffect(floatArrayOf(10f, 10f), 0f)
            )
        }

        // Draw Historical Trend Line
        val path = Path()
        val numPoints = data.size + (if (targetW > data.last().value) 1 else 0)
        val stepX = size.width / (numPoints - 1).coerceAtLeast(1)

        data.forEachIndexed { index, point ->
            val x = index * stepX
            val y = size.height - ((point.value - minVal) / range * size.height)
            if (index == 0) path.moveTo(x, y) else path.lineTo(x, y)
            drawCircle(Color(0xFF00CCFF), radius = 3.dp.toPx(), center = Offset(x, y))
        }
        drawPath(path, Color(0xFF00CCFF), style = Stroke(2.dp.toPx()))

        // Draw Projection Vector to Target Line
        if (targetW > data.last().value && data.size >= 2) {
            val lastIdx = data.size - 1
            val startX = lastIdx * stepX
            val startY = size.height - ((data.last().value - minVal) / range * size.height)
            val endX = size.width
            val endY = size.height - ((targetW - minVal) / range * size.height)

            drawLine(
                color = Color(0xFF00FF9C),
                start = Offset(startX, startY),
                end = Offset(endX, endY),
                strokeWidth = 2.dp.toPx(),
                pathEffect = PathEffect.dashPathEffect(floatArrayOf(8f, 8f), 0f)
            )
            drawCircle(Color(0xFF00FF9C), radius = 4.dp.toPx(), center = Offset(endX, endY))
        }
    }
}

@Composable
fun DossierSessionRow(session: DossierSession) {
    Surface(
        modifier = Modifier
            .fillMaxWidth()
            .padding(vertical = 4.dp),
        color = MaterialTheme.colorScheme.surface,
        border = BorderStroke(1.dp, Color.White.copy(alpha = 0.05f)),
        shape = RoundedCornerShape(4.dp)
    ) {
        Row(
            modifier = Modifier.padding(12.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.SpaceBetween
        ) {
            Column {
                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(6.dp)
                ) {
                    Text(session.date.toString(), color = Color.Gray, fontSize = 10.sp, fontFamily = FontFamily.Monospace)
                    if (session.source == SessionSource.HEAVY) {
                        HeavySourcePill()
                    }
                }
                Text("${session.weight.toInt()} LBS", color = Color.White, fontSize = 14.sp, fontWeight = FontWeight.Bold, fontFamily = FontFamily.Monospace)
            }
            Text(session.displaySummary, color = MaterialTheme.colorScheme.primary, fontSize = 12.sp, fontFamily = FontFamily.Monospace)
        }
    }
}

@Composable
fun ProgressionBanner(
    text: String,
    color: Color,
    icon: ImageVector
) {
    Surface(
        color = color.copy(alpha = 0.1f),
        shape = RoundedCornerShape(4.dp),
        border = BorderStroke(1.dp, color.copy(alpha = 0.3f)),
        modifier = Modifier.fillMaxWidth()
    ) {
        Row(
            modifier = Modifier.padding(12.dp),
            verticalAlignment = Alignment.CenterVertically
        ) {
            Icon(icon, contentDescription = null, tint = color, modifier = Modifier.size(16.dp))
            Spacer(modifier = Modifier.width(12.dp))
            Text(text, color = color, fontSize = 11.sp, fontWeight = FontWeight.Bold, fontFamily = FontFamily.Monospace)
        }
    }
}

@Composable
fun SectionHeader(text: String) {
    Text(
        text = text,
        color = Color.Gray,
        fontSize = 10.sp,
        fontWeight = FontWeight.Bold,
        letterSpacing = 1.sp,
        fontFamily = FontFamily.Monospace,
        modifier = Modifier.padding(bottom = 12.dp)
    )
}

@Composable
fun CollapsibleSectionHeader(
    text: String,
    expanded: Boolean,
    summary: String? = null,
    onToggle: () -> Unit
) {
    val theme = LocalNeonTheme.current
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .clip(RoundedCornerShape(4.dp))
            .clickable(onClick = onToggle)
            .padding(top = 2.dp, bottom = 10.dp)
            .semantics { contentDescription = "TOGGLE_$text" },
        horizontalArrangement = Arrangement.SpaceBetween,
        verticalAlignment = Alignment.CenterVertically
    ) {
        Row(
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(8.dp)
        ) {
            Text(
                text = text,
                color = theme.inkMuted,
                fontSize = 10.sp,
                fontWeight = FontWeight.Bold,
                letterSpacing = 1.sp,
                fontFamily = FontFamily.Monospace
            )
            if (summary != null) {
                Text(
                    text = summary,
                    color = theme.inkMuted.copy(alpha = 0.75f),
                    fontSize = 9.sp,
                    fontFamily = FontFamily.Monospace
                )
            }
        }
        Icon(
            imageVector = if (expanded) Icons.Default.ExpandLess else Icons.Default.ExpandMore,
            contentDescription = if (expanded) "COLLAPSE_$text" else "EXPAND_$text",
            tint = theme.inkMuted,
            modifier = Modifier.size(18.dp)
        )
    }
}

@Composable
fun ProtocolMetric(label: String, value: String, color: Color, modifier: Modifier = Modifier) {
    Column(
        modifier = modifier
            .background(cardSurfaceColor03(), RoundedCornerShape(2.dp))
            .border(1.dp, color.copy(alpha = 0.1f), RoundedCornerShape(2.dp))
            .padding(12.dp),
        horizontalAlignment = Alignment.CenterHorizontally
    ) {
        Text(label, color = Color.Gray, fontSize = 8.sp, fontWeight = FontWeight.Bold, fontFamily = FontFamily.Monospace)
        Text(value, color = color, fontSize = 16.sp, fontWeight = FontWeight.Black, fontFamily = FontFamily.Monospace)
    }
}

@Composable
fun MuscleFrequencyRow(frequency: Map<String, Int>) {
    LazyRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
        items(frequency.toList().sortedByDescending { it.second }) { (group, count) ->
            Surface(
                color = MaterialTheme.colorScheme.background,
                border = BorderStroke(1.dp, Color.White.copy(alpha = 0.1f)),
                shape = RoundedCornerShape(2.dp)
            ) {
                Row(modifier = Modifier.padding(horizontal = 8.dp, vertical = 4.dp), verticalAlignment = Alignment.CenterVertically) {
                    Text(group.uppercase(), color = Color.LightGray, fontSize = 9.sp, fontFamily = FontFamily.Monospace)
                    Spacer(modifier = Modifier.width(6.dp))
                    Text("$count", color = MaterialTheme.colorScheme.primary, fontSize = 10.sp, fontWeight = FontWeight.Black, fontFamily = FontFamily.Monospace)
                }
            }
        }
    }
}

@Composable
fun SessionHeatmap(
    summaries: List<SessionSummary>,
    period: CodexPeriod,
    onSelectSession: (String) -> Unit = {}
) {
    val theme = LocalNeonTheme.current
    val cyanColor = theme.accent
    val deloadColor = if (theme.mode == VisualMode.STEVE) theme.inkMuted else theme.accentDanger
    val heavyCellFill = theme.accent.copy(alpha = 0.35f)
    val emptyColor = theme.inkFaint.copy(alpha = 0.45f)
    val selectedBorderColor = theme.ink
    val hasAnyHeavy = summaries.any { it.source == SessionSource.HEAVY }

    val today = LocalDate.now()
    val earliestSummaryDate = summaries.minOfOrNull { it.date }

    val startDate = when (period) {
        CodexPeriod.SEVEN_DAYS -> today.minusDays(6)
        CodexPeriod.THIRTY_DAYS -> today.minusDays(34)
        CodexPeriod.NINETY_DAYS -> today.minusDays(90)
        CodexPeriod.YTD -> today.with(TemporalAdjusters.firstDayOfYear())
        CodexPeriod.ALL -> {
            val start = earliestSummaryDate ?: today.minusDays(90)
            if (start.isBefore(today.minusDays(90))) start else today.minusDays(90)
        }
    }

    val daysToShow = (ChronoUnit.DAYS.between(startDate, today).toInt() + 1).coerceAtLeast(1)
    var selectedDate by remember { mutableStateOf<LocalDate?>(null) }
    val gridState = rememberLazyGridState()

    LaunchedEffect(daysToShow, period) {
        if (daysToShow > 0) {
            gridState.scrollToItem((daysToShow - 1).coerceAtLeast(0))
        }
    }

    val gridTitle = when (period) {
        CodexPeriod.SEVEN_DAYS -> "7D_ACTIVITY_GRID"
        CodexPeriod.THIRTY_DAYS -> "30D_ACTIVITY_GRID"
        CodexPeriod.NINETY_DAYS -> "90D_ACTIVITY_GRID"
        CodexPeriod.YTD -> "YTD_ACTIVITY_GRID"
        CodexPeriod.ALL -> "ALL_TIME_ACTIVITY_GRID"
    }

    Column(modifier = Modifier.fillMaxWidth()) {
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .padding(bottom = 8.dp),
            horizontalArrangement = Arrangement.SpaceBetween,
            verticalAlignment = Alignment.CenterVertically
        ) {
            Text(
                text = gridTitle,
                color = theme.inkMuted,
                fontSize = 9.sp,
                fontFamily = FontFamily.Monospace,
                fontWeight = FontWeight.Bold
            )
            Row(horizontalArrangement = Arrangement.spacedBy(10.dp), verticalAlignment = Alignment.CenterVertically) {
                Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(4.dp)) {
                    Box(modifier = Modifier.size(8.dp).background(cyanColor, RoundedCornerShape(1.dp)))
                    Text("Session", color = theme.inkMuted, fontSize = 8.sp, fontFamily = FontFamily.Monospace)
                }
                if (hasAnyHeavy) {
                    Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(4.dp)) {
                        Box(
                            modifier = Modifier
                                .size(8.dp)
                                .background(heavyCellFill, RoundedCornerShape(1.dp))
                                .border(1.dp, theme.accent, RoundedCornerShape(1.dp))
                        )
                        Text("Heavy", color = theme.inkMuted, fontSize = 8.sp, fontFamily = FontFamily.Monospace)
                    }
                }
                Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(4.dp)) {
                    Box(modifier = Modifier.size(8.dp).background(deloadColor, RoundedCornerShape(1.dp)))
                    Text("Deload", color = theme.inkMuted, fontSize = 8.sp, fontFamily = FontFamily.Monospace)
                }
            }
        }

        Box(
            modifier = Modifier
                .fillMaxWidth()
                .height(110.dp)
                .background(theme.surface, RoundedCornerShape(4.dp))
                .border(1.dp, theme.hairline, RoundedCornerShape(4.dp))
                .padding(8.dp)
        ) {
            LazyHorizontalGrid(
                state = gridState,
                rows = GridCells.Fixed(7),
                horizontalArrangement = Arrangement.spacedBy(4.dp),
                verticalArrangement = Arrangement.spacedBy(4.dp),
                modifier = Modifier.fillMaxSize()
            ) {
                items(daysToShow) { index ->
                    val date = startDate.plusDays(index.toLong())
                    val daySessions = summaries.filter { it.date == date }
                    val isHit = daySessions.isNotEmpty()
                    val isDeload = daySessions.any { it.isDeload }
                    val isHeavyOnly = isHit && daySessions.all { it.source == SessionSource.HEAVY }
                    val isFuture = date.isAfter(today)
                    val isSelected = selectedDate == date

                    val bgColor = when {
                        isFuture -> Color.Transparent
                        isHit && isDeload -> deloadColor
                        isHeavyOnly -> heavyCellFill
                        isHit -> cyanColor
                        else -> emptyColor
                    }

                    Box(
                        modifier = Modifier
                            .size(10.dp)
                            .clip(RoundedCornerShape(2.dp))
                            .background(bgColor)
                            .then(
                                when {
                                    isSelected -> Modifier.border(1.5.dp, selectedBorderColor, RoundedCornerShape(2.dp))
                                    isHeavyOnly -> Modifier.border(1.dp, theme.accent, RoundedCornerShape(2.dp))
                                    else -> Modifier
                                }
                            )
                            .clickable(enabled = !isFuture) {
                                selectedDate = if (selectedDate == date) null else date
                                if (daySessions.size == 1 && daySessions.first().sessionId.isNotEmpty()) {
                                    onSelectSession(daySessions.first().sessionId)
                                }
                            }
                    )
                }
            }
        }

        selectedDate?.let { date ->
            val matchingSessions = summaries.filter { it.date == date }
            val dateFormatter = remember { DateTimeFormatter.ofPattern("EEE, MMM d, yyyy") }

            Spacer(modifier = Modifier.height(10.dp))
            Column(
                modifier = Modifier
                    .fillMaxWidth()
                    .background(Color.White.copy(alpha = 0.03f), RoundedCornerShape(4.dp))
                    .border(1.dp, selectedBorderColor.copy(alpha = 0.5f), RoundedCornerShape(4.dp))
                    .padding(12.dp)
            ) {
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.SpaceBetween,
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Text(
                        text = date.format(dateFormatter).uppercase(),
                        color = selectedBorderColor,
                        fontSize = 11.sp,
                        fontWeight = FontWeight.Bold,
                        fontFamily = FontFamily.Monospace
                    )
                    IconButton(
                        onClick = { selectedDate = null },
                        modifier = Modifier.size(18.dp)
                    ) {
                        Icon(
                            imageVector = Icons.Default.Close,
                            contentDescription = "Close",
                            tint = Color.Gray,
                            modifier = Modifier.size(12.dp)
                        )
                    }
                }

                Spacer(modifier = Modifier.height(8.dp))

                if (matchingSessions.isEmpty()) {
                    Text(
                        text = "NO_WORKOUT_SESSIONS_LOGGED",
                        color = Color.Gray,
                        fontSize = 10.sp,
                        fontFamily = FontFamily.Monospace
                    )
                } else {
                    matchingSessions.forEach { s ->
                        val protoStr = s.protocol?.displayName ?: "OPS / FREE"
                        val dayTypeStr = s.dayType?.name?.let { " · $it" } ?: ""
                        val durMin = s.durationSeconds / 60
                        val durStr = if (durMin > 0) " · ${durMin}m" else ""
                        val rpeStr = s.sessionRpe?.let { " · RPE $it" } ?: ""
                        val deloadBadge = if (s.isDeload) " [DELOAD]" else ""

                        Row(
                            modifier = Modifier
                                .fillMaxWidth()
                                .then(
                                    if (s.sessionId.isNotEmpty()) Modifier.clickable { onSelectSession(s.sessionId) }
                                    else Modifier
                                )
                                .padding(vertical = 4.dp),
                            horizontalArrangement = Arrangement.SpaceBetween,
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            Column(modifier = Modifier.weight(1f)) {
                                Row(
                                    verticalAlignment = Alignment.CenterVertically,
                                    horizontalArrangement = Arrangement.spacedBy(6.dp)
                                ) {
                                    Text(
                                        text = "• $protoStr$dayTypeStr$durStr$rpeStr$deloadBadge",
                                        color = theme.ink,
                                        fontSize = 11.sp,
                                        fontFamily = FontFamily.Monospace,
                                        fontWeight = FontWeight.Medium
                                    )
                                    if (s.source == SessionSource.HEAVY) {
                                        HeavySourcePill()
                                    }
                                }
                                if (s.primaryAugmentName != null) {
                                    Text(
                                        text = "  + ${s.primaryAugmentName}",
                                        color = theme.inkMuted,
                                        fontSize = 9.sp,
                                        fontFamily = FontFamily.Monospace
                                    )
                                }
                            }
                            Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                                if (s.volume > 0) {
                                    Text(
                                        text = "${s.volume} lbs",
                                        color = cyanColor,
                                        fontSize = 10.sp,
                                        fontFamily = FontFamily.Monospace
                                    )
                                }
                                Text(
                                    text = "VIEW >",
                                    color = selectedBorderColor,
                                    fontSize = 9.sp,
                                    fontFamily = FontFamily.Monospace,
                                    fontWeight = FontWeight.Bold
                                )
                            }
                        }
                    }
                }
            }
        }
    }
}

@Composable
fun StrengthBoardCard(
    boardState: StrengthBoardState,
    isImperial: Boolean = false,
    onToggleProgressPercentage: () -> Unit = {}
) {
    val bwStr = if (isImperial) {
        String.format(Locale.US, "%.1f lbs", boardState.bodyWeightKg * 2.20462262)
    } else {
        String.format(Locale.US, "%.1f kg", boardState.bodyWeightKg)
    }

    Column(
        modifier = Modifier
            .fillMaxWidth()
            .background(cardSurfaceColor(), RoundedCornerShape(4.dp))
            .border(1.dp, MaterialTheme.colorScheme.primary.copy(alpha = 0.3f), RoundedCornerShape(4.dp))
            .padding(16.dp)
    ) {
        Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.SpaceBetween,
            verticalAlignment = Alignment.CenterVertically
        ) {
            Column {
                Text(
                    text = "STRENGTH_BOARD // 6_PILLARS",
                    color = MaterialTheme.colorScheme.primary,
                    fontSize = 11.sp,
                    fontWeight = FontWeight.Bold,
                    fontFamily = FontFamily.Monospace
                )
                Spacer(modifier = Modifier.height(2.dp))
                Text(
                    text = "BW: $bwStr · ${boardState.userSex}",
                    color = Color.Gray,
                    fontSize = 10.sp,
                    fontFamily = FontFamily.Monospace
                )
            }

            Box(
                modifier = Modifier
                    .clip(RoundedCornerShape(4.dp))
                    .background(Color.White.copy(alpha = 0.05f))
                    .border(1.dp, Color.White.copy(alpha = 0.1f), RoundedCornerShape(4.dp))
                    .clickable { onToggleProgressPercentage() }
                    .padding(horizontal = 8.dp, vertical = 4.dp)
            ) {
                Text(
                    text = if (boardState.showProgressPercentage) "% ON" else "% OFF",
                    color = if (boardState.showProgressPercentage) MaterialTheme.colorScheme.primary else Color.Gray,
                    fontSize = 9.sp,
                    fontWeight = FontWeight.Bold,
                    fontFamily = FontFamily.Monospace
                )
            }
        }

        Spacer(modifier = Modifier.height(16.dp))

        Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
            boardState.rows.forEach { row ->
                StrengthPillarRowItem(
                    row = row,
                    showProgressPercentage = boardState.showProgressPercentage
                )
            }
        }
    }
}

@Composable
fun StrengthPillarRowItem(
    row: StrengthPillarRow,
    showProgressPercentage: Boolean = true
) {
    var isExpanded by remember { mutableStateOf(false) }

    val tierColor = when (row.tier) {
        StrengthTier.UNRATED -> Color.Gray
        StrengthTier.NOVICE -> Color(0xFF00CCFF)
        StrengthTier.INTERMEDIATE -> Color(0xFF00FF9C)
        StrengthTier.ADVANCED -> Color(0xFFFF8C00)
        StrengthTier.WORLD_CLASS -> Color(0xFFFF0088)
        StrengthTier.LEGENDARY -> Color(0xFFFFD700)
    }

    Column(
        modifier = Modifier
            .fillMaxWidth()
            .background(cardSurfaceColor(), RoundedCornerShape(4.dp))
            .border(1.dp, if (isExpanded) tierColor else Color.White.copy(alpha = 0.05f), RoundedCornerShape(4.dp))
            .clickable { isExpanded = !isExpanded }
            .padding(12.dp)
    ) {
        Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.SpaceBetween,
            verticalAlignment = Alignment.CenterVertically
        ) {
            Column(
                modifier = Modifier
                    .weight(1f)
                    .padding(end = 8.dp)
            ) {
                Text(
                    text = row.pillarName.uppercase(),
                    color = Color.White,
                    fontSize = 12.sp,
                    fontWeight = FontWeight.Bold,
                    fontFamily = FontFamily.Monospace,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis
                )
                if (row.exerciseName != null) {
                    Text(
                        text = row.exerciseName,
                        color = Color.Gray,
                        fontSize = 9.sp,
                        fontFamily = FontFamily.Monospace,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis
                    )
                }
            }

            Row(
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(6.dp)
            ) {
                if (!row.isUnrated) {
                    Text(
                        text = "${row.e1rmLbs.toInt()} lbs",
                        color = Color.White,
                        fontSize = 13.sp,
                        fontWeight = FontWeight.Black,
                        fontFamily = FontFamily.Monospace,
                        maxLines = 1
                    )
                    Text(
                        text = "${String.format(Locale.US, "%.2f", row.bwRatio)}x",
                        color = Color.Gray,
                        fontSize = 10.sp,
                        fontFamily = FontFamily.Monospace,
                        maxLines = 1
                    )
                }

                Box(
                    modifier = Modifier
                        .background(tierColor.copy(alpha = 0.15f), RoundedCornerShape(4.dp))
                        .border(1.dp, tierColor, RoundedCornerShape(4.dp))
                        .padding(horizontal = 6.dp, vertical = 3.dp)
                ) {
                    Text(
                        text = row.tier.displayName.replace("_", " "),
                        color = tierColor,
                        fontSize = 9.sp,
                        fontWeight = FontWeight.Bold,
                        fontFamily = FontFamily.Monospace,
                        maxLines = 1,
                        softWrap = false
                    )
                }
            }
        }

        // Progress Bar to Next Tier
        if (!row.isUnrated && row.nextTierName != null) {
            Spacer(modifier = Modifier.height(8.dp))
            val pctInt = (row.progressToNextTier * 100).toInt()
            val nextTierFormatted = row.nextTierName.replace("_", " ")
            Row(verticalAlignment = Alignment.CenterVertically) {
                LinearProgressIndicator(
                    progress = { row.progressToNextTier },
                    modifier = Modifier
                        .weight(1f)
                        .height(4.dp)
                        .clip(RoundedCornerShape(2.dp)),
                    color = tierColor,
                    trackColor = Color.White.copy(alpha = 0.1f)
                )
                Spacer(modifier = Modifier.width(8.dp))
                val targetText = if (showProgressPercentage) {
                    val addedStr = if (row.nextTierAddedWeightLbs != null) " · +${row.nextTierAddedWeightLbs.toInt()} lbs added" else ""
                    "$pctInt% to $nextTierFormatted (${row.nextTierWeightLbs.toInt()} lbs$addedStr)"
                } else {
                    "NEXT: $nextTierFormatted"
                }
                Text(
                    text = targetText,
                    color = Color.Gray,
                    fontSize = 8.sp,
                    fontFamily = FontFamily.Monospace
                )
            }
        }

        // Expanded details
        if (isExpanded) {
            Spacer(modifier = Modifier.height(8.dp))
            HorizontalDivider(color = Color.White.copy(alpha = 0.08f))
            Spacer(modifier = Modifier.height(8.dp))
            Text(
                text = row.bestSetSummary ?: "No tested max in last 180 days",
                color = Color.LightGray,
                fontSize = 10.sp,
                fontFamily = FontFamily.Monospace
            )
            if (row.nextTierName != null && row.nextTierWeightLbs > 0f) {
                Spacer(modifier = Modifier.height(4.dp))
                val pctInt = (row.progressToNextTier * 100).toInt()
                val addedInfo = if (row.nextTierAddedWeightLbs != null) " (Belt Load Needed: +${row.nextTierAddedWeightLbs.toInt()} lbs)" else ""
                val nextTierFormatted = row.nextTierName.replace("_", " ")
                Text(
                    text = "TARGET: $pctInt% to $nextTierFormatted — ${row.nextTierWeightLbs.toInt()} lbs e1RM$addedInfo",
                    color = tierColor,
                    fontSize = 10.sp,
                    fontWeight = FontWeight.Bold,
                    fontFamily = FontFamily.Monospace
                )
            }
        }
    }
}

@Composable
fun StallCardsSection(
    stallItems: List<StallItem>
) {
    Column(
        modifier = Modifier
            .fillMaxWidth()
            .background(cardSurfaceColor(), RoundedCornerShape(4.dp))
            .border(
                1.dp,
                if (stallItems.isNotEmpty()) Color(0xFFFF8C00).copy(alpha = 0.5f) else Color.White.copy(alpha = 0.05f),
                RoundedCornerShape(4.dp)
            )
            .padding(16.dp)
    ) {
        Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.SpaceBetween,
            verticalAlignment = Alignment.CenterVertically
        ) {
            Text(
                text = "STALL_DOSSIER // CONSECUTIVE_MISSES",
                color = if (stallItems.isNotEmpty()) Color(0xFFFF8C00) else Color.Gray,
                fontSize = 11.sp,
                fontWeight = FontWeight.Bold,
                fontFamily = FontFamily.Monospace
            )
            Text(
                text = if (stallItems.isNotEmpty()) "${stallItems.size} STALLED" else "0 STALLED",
                color = if (stallItems.isNotEmpty()) Color(0xFFFF8C00) else Color.DarkGray,
                fontSize = 10.sp,
                fontFamily = FontFamily.Monospace,
                fontWeight = FontWeight.Bold
            )
        }

        Spacer(modifier = Modifier.height(12.dp))

        if (stallItems.isEmpty()) {
            Text(
                text = "NO_STALLED_EXERCISES // ALL_PILLARS_PROGRESSING",
                color = Color.DarkGray,
                fontSize = 11.sp,
                fontFamily = FontFamily.Monospace
            )
        } else {
            Column(verticalArrangement = Arrangement.spacedBy(12.dp)) {
                stallItems.forEach { item ->
                    StallCardItem(item)
                }
            }
        }
    }
}

@Composable
fun StallCardItem(item: StallItem) {
    Column(
        modifier = Modifier
            .fillMaxWidth()
            .background(Color.White.copy(alpha = 0.03f), RoundedCornerShape(4.dp))
            .border(1.dp, Color(0xFFFF8C00).copy(alpha = 0.3f), RoundedCornerShape(4.dp))
            .padding(12.dp)
    ) {
        Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.SpaceBetween,
            verticalAlignment = Alignment.CenterVertically
        ) {
            Text(
                text = item.exerciseName,
                color = Color.White,
                fontSize = 12.sp,
                fontWeight = FontWeight.Bold,
                fontFamily = FontFamily.Monospace,
                modifier = Modifier
                    .weight(1f)
                    .padding(end = 8.dp),
                maxLines = 1,
                overflow = TextOverflow.Ellipsis
            )

            Box(
                modifier = Modifier
                    .background(Color(0xFFFF8C00).copy(alpha = 0.15f), RoundedCornerShape(4.dp))
                    .border(1.dp, Color(0xFFFF8C00), RoundedCornerShape(4.dp))
                    .padding(horizontal = 6.dp, vertical = 3.dp)
            ) {
                Text(
                    text = "${item.consecutiveMisses} MISSES",
                    color = Color(0xFFFF8C00),
                    fontSize = 9.sp,
                    fontWeight = FontWeight.Bold,
                    fontFamily = FontFamily.Monospace,
                    maxLines = 1,
                    softWrap = false
                )
            }
        }

        Spacer(modifier = Modifier.height(6.dp))

        Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.SpaceBetween
        ) {
            Text(
                text = "Load: ${item.currentWeightLbs.toInt()} lbs",
                color = Color.LightGray,
                fontSize = 11.sp,
                fontFamily = FontFamily.Monospace
            )
            Text(
                text = "Last: ${item.lastDateStr}",
                color = Color.Gray,
                fontSize = 10.sp,
                fontFamily = FontFamily.Monospace
            )
        }

        Spacer(modifier = Modifier.height(8.dp))
        HorizontalDivider(color = Color.White.copy(alpha = 0.08f))
        Spacer(modifier = Modifier.height(8.dp))

        Text(
            text = "ACTION: ${item.swapSuggestion}",
            color = Color(0xFF00CCFF),
            fontSize = 10.sp,
            fontFamily = FontFamily.Monospace,
            fontWeight = FontWeight.Medium
        )
    }
}

@Composable
fun StatBox(label: String, value: String, subValue: String, icon: ImageVector, color: Color, modifier: Modifier = Modifier) {
    Surface(
        modifier = modifier.height(90.dp),
        color = MaterialTheme.colorScheme.surface,
        shape = RoundedCornerShape(4.dp),
        border = BorderStroke(1.dp, color.copy(alpha = 0.2f))
    ) {
        Column(modifier = Modifier.padding(12.dp)) {
            Row(verticalAlignment = Alignment.CenterVertically) {
                Icon(icon, contentDescription = null, tint = color, modifier = Modifier.size(14.dp))
                Spacer(modifier = Modifier.width(6.dp))
                Text(label, color = color, fontSize = 9.sp, fontWeight = FontWeight.Black, fontFamily = FontFamily.Monospace)
            }
            Spacer(modifier = Modifier.weight(1f))
            Row(verticalAlignment = Alignment.Bottom) {
                Text(value, color = Color.White, fontSize = 24.sp, fontWeight = FontWeight.Black, fontFamily = FontFamily.Monospace)
                Spacer(modifier = Modifier.width(4.dp))
                Text(subValue, color = Color.Gray, fontSize = 10.sp, modifier = Modifier.padding(bottom = 4.dp), fontFamily = FontFamily.Monospace)
            }
        }
    }
}

@Composable
fun CalendarStat(label: String, count: Int, modifier: Modifier = Modifier) {
    Column(
        modifier = modifier
            .background(cardSurfaceColor03(), RoundedCornerShape(2.dp))
            .padding(12.dp),
        horizontalAlignment = Alignment.CenterHorizontally
    ) {
        Text(label, color = Color.Gray, fontSize = 8.sp, fontWeight = FontWeight.Bold, fontFamily = FontFamily.Monospace)
        Text("$count", color = Color.White, fontSize = 18.sp, fontWeight = FontWeight.Black, fontFamily = FontFamily.Monospace)
    }
}

@Composable
fun PrRail(prs: List<PrDisplayData>, onSelect: (String) -> Unit) {
    LazyRow(
        horizontalArrangement = Arrangement.spacedBy(12.dp),
        contentPadding = PaddingValues(bottom = 16.dp)
    ) {
        items(prs) { pr ->
            Surface(
                modifier = Modifier
                    .width(220.dp)
                    .clickable { onSelect(pr.exerciseId) },
                color = MaterialTheme.colorScheme.surface,
                border = BorderStroke(1.dp, Color.White.copy(alpha = 0.1f)),
                shape = RoundedCornerShape(4.dp)
            ) {
                Column(modifier = Modifier.padding(12.dp)) {
                    Text(
                        pr.exerciseName.uppercase(), 
                        color = Color.White, 
                        fontWeight = FontWeight.Black, 
                        fontSize = 11.sp,
                        fontFamily = FontFamily.Monospace,
                        maxLines = 1
                    )
                    Spacer(modifier = Modifier.height(12.dp))
                    
                    if (pr.heaviestWeightDate != null) {
                        PrRow("HEAVY", "${pr.heaviestWeight.toInt()} LBS x ${pr.heaviestWeightReps}", Color(0xFF00CCFF))
                    }
                    
                    if (pr.bestClusterDate != null) {
                        Spacer(modifier = Modifier.height(4.dp))
                        PrRow("CLUSTER", "${pr.bestClusterReps} REPS @ ${pr.bestClusterWeight.toInt()}", MaterialTheme.colorScheme.primary)
                    }
                }
            }
        }
    }
}

@Composable
fun PrRow(label: String, value: String, color: Color) {
    Row(
        modifier = Modifier.fillMaxWidth(),
        horizontalArrangement = Arrangement.SpaceBetween,
        verticalAlignment = Alignment.CenterVertically
    ) {
        Text(label, color = color, fontSize = 8.sp, fontWeight = FontWeight.Bold, fontFamily = FontFamily.Monospace)
        Text(value, color = Color.White, fontSize = 10.sp, fontWeight = FontWeight.Bold, fontFamily = FontFamily.Monospace)
    }
}

@Composable
fun PlaceholderWing(title: String, description: String) {
    Box(modifier = Modifier.fillMaxSize().padding(32.dp), contentAlignment = Alignment.Center) {
        Column(horizontalAlignment = Alignment.CenterHorizontally) {
            Text(
                text = "$title // OFFLINE",
                color = Color.Red.copy(alpha = 0.6f),
                fontSize = 14.sp,
                fontWeight = FontWeight.Black,
                fontFamily = FontFamily.Monospace
            )
            Spacer(modifier = Modifier.height(16.dp))
            Text(
                text = description,
                color = Color.Gray,
                fontSize = 12.sp,
                textAlign = TextAlign.Center,
                lineHeight = 20.sp,
                fontFamily = FontFamily.Monospace
            )
            Spacer(modifier = Modifier.height(32.dp))
            LinearProgressIndicator(
                modifier = Modifier.width(120.dp).height(2.dp),
                color = Color.Red.copy(alpha = 0.3f),
                trackColor = Color.Transparent
            )
        }
    }
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun ExercisePicker(
    uiState: CodexUiState,
    onDismiss: () -> Unit,
    onSelect: (String) -> Unit,
    onQueryChanged: (String) -> Unit
) {
    ModalBottomSheet(
        onDismissRequest = onDismiss,
        containerColor = MaterialTheme.colorScheme.surface,
        scrimColor = MaterialTheme.colorScheme.background.copy(alpha = 0.7f)
    ) {
        Column(modifier = Modifier.padding(16.dp).fillMaxHeight(0.8f)) {
            OutlinedTextField(
                value = uiState.exerciseSearchQuery,
                onValueChange = onQueryChanged,
                modifier = Modifier.fillMaxWidth(),
                placeholder = { Text("SEARCH_EXERCISE", color = Color.DarkGray) },
                textStyle = MaterialTheme.typography.bodyMedium.copy(fontFamily = FontFamily.Monospace),
                colors = OutlinedTextFieldDefaults.colors(
                    focusedBorderColor = MaterialTheme.colorScheme.primary,
                    unfocusedBorderColor = Color.DarkGray
                ),
                leadingIcon = { Icon(Icons.Default.Search, contentDescription = null, tint = Color.Gray) }
            )

            Spacer(modifier = Modifier.height(16.dp))

            val filtered = uiState.availableExercises
                .filter { it.name.contains(uiState.exerciseSearchQuery, ignoreCase = true) }
                .sortedByDescending { uiState.periodExerciseIds.contains(it.id) }

            LazyColumn(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                items(filtered) { exercise ->
                    val isRecent = uiState.periodExerciseIds.contains(exercise.id)
                    Surface(
                        onClick = { onSelect(exercise.id) },
                        color = MaterialTheme.colorScheme.background,
                        border = BorderStroke(1.dp, if (isRecent) MaterialTheme.colorScheme.primary.copy(alpha = 0.3f) else Color.White.copy(alpha = 0.05f)),
                        shape = RoundedCornerShape(4.dp)
                    ) {
                        Row(
                            modifier = Modifier.fillMaxWidth().padding(12.dp),
                            horizontalArrangement = Arrangement.SpaceBetween,
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            Text(exercise.name, color = Color.White, fontSize = 14.sp, fontFamily = FontFamily.Monospace)
                            if (isRecent) {
                                Text("RECENT", color = MaterialTheme.colorScheme.primary, fontSize = 8.sp, fontWeight = FontWeight.Bold, fontFamily = FontFamily.Monospace)
                            }
                        }
                    }
                }
            }
        }
    }
}

@Composable
private fun ExportLogsPromptDialog(
    onDismiss: () -> Unit,
    onExport: (BackupScope) -> Unit
) {
    var includeWorkout by remember { mutableStateOf(true) }
    var includeBiometrics by remember { mutableStateOf(true) }
    var includeCodex by remember { mutableStateOf(true) }
    var includeJournal by remember { mutableStateOf(true) }
    var includeCharacter by remember { mutableStateOf(true) }

    Dialog(onDismissRequest = onDismiss) {
        Box(
            modifier = Modifier
                .fillMaxWidth()
                .clip(RoundedCornerShape(8.dp))
                .background(MaterialTheme.colorScheme.surface)
                .border(2.dp, MaterialTheme.colorScheme.primary, RoundedCornerShape(8.dp))
                .padding(20.dp)
        ) {
            Column {
                Text(
                    text = "NEURAL_ARCHIVE_EXPORT",
                    color = MaterialTheme.colorScheme.primary,
                    fontWeight = FontWeight.Bold,
                    fontSize = 16.sp,
                    fontFamily = FontFamily.Monospace
                )
                Spacer(modifier = Modifier.height(6.dp))
                Text(
                    text = "Select which log categories to compile into the JSON archive:",
                    color = MaterialTheme.colorScheme.onSurface.copy(alpha = 0.8f),
                    fontSize = 12.sp,
                    fontFamily = FontFamily.Monospace
                )
                Spacer(modifier = Modifier.height(16.dp))

                ExportLogOptionRow("Workout & Operations Logs", includeWorkout) { includeWorkout = it }
                ExportLogOptionRow("Biometrics & Health Vitals", includeBiometrics) { includeBiometrics = it }
                ExportLogOptionRow("Codex & Knowledge Vault", includeCodex) { includeCodex = it }
                ExportLogOptionRow("Journal & Reflections", includeJournal) { includeJournal = it }
                ExportLogOptionRow("Character & Progression", includeCharacter) { includeCharacter = it }

                Spacer(modifier = Modifier.height(20.dp))

                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.spacedBy(8.dp)
                ) {
                    TextButton(
                        onClick = onDismiss,
                        modifier = Modifier.weight(1f)
                    ) {
                        Text(
                            text = "CANCEL",
                            color = MaterialTheme.colorScheme.onSurface.copy(alpha = 0.6f),
                            fontFamily = FontFamily.Monospace
                        )
                    }

                    Button(
                        onClick = {
                            onExport(
                                BackupScope(
                                    includeWorkout = includeWorkout,
                                    includeBiometrics = includeBiometrics,
                                    includeCodex = includeCodex,
                                    includeJournal = includeJournal,
                                    includeCharacter = includeCharacter
                                )
                            )
                        },
                        modifier = Modifier.weight(1f),
                        colors = ButtonDefaults.buttonColors(containerColor = MaterialTheme.colorScheme.primary)
                    ) {
                        Text(
                            text = "EXPORT (.JSON)",
                            color = Color.Black,
                            fontWeight = FontWeight.Bold,
                            fontFamily = FontFamily.Monospace,
                            fontSize = 11.sp
                        )
                    }
                }
            }
        }
    }
}

@Composable
private fun ExportLogOptionRow(
    label: String,
    checked: Boolean,
    onCheckedChange: (Boolean) -> Unit
) {
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .clickable { onCheckedChange(!checked) }
            .padding(vertical = 4.dp),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.SpaceBetween
    ) {
        Text(
            text = label,
            color = MaterialTheme.colorScheme.onSurface,
            fontSize = 13.sp,
            fontFamily = FontFamily.Monospace
        )
        Checkbox(
            checked = checked,
            onCheckedChange = onCheckedChange,
            colors = CheckboxDefaults.colors(
                checkedColor = MaterialTheme.colorScheme.primary,
                uncheckedColor = MaterialTheme.colorScheme.onSurface.copy(alpha = 0.4f),
                checkmarkColor = Color.Black
            )
        )
    }
}

@Composable
fun CodexDirectivesPanel(
    directives: List<AscensionDirective>,
    showDensityBanner: Boolean = false,
    densityNoteMessage: String? = null,
    onDismissDensityBanner: () -> Unit = {},
    onForgeClick: (() -> Unit)? = null,
    onDirectiveClick: (String) -> Unit
) {
    Column(
        modifier = Modifier
            .fillMaxWidth()
            .padding(horizontal = 16.dp, vertical = 6.dp)
            .background(Color(0xFF0D0A12), RoundedCornerShape(4.dp))
            .border(1.dp, NeonCyan.copy(alpha = 0.4f), RoundedCornerShape(4.dp))
            .padding(8.dp)
    ) {
        if (showDensityBanner && densityNoteMessage != null) {
            Surface(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(bottom = 8.dp),
                color = Color(0xFF1E1600),
                shape = RoundedCornerShape(4.dp),
                border = BorderStroke(1.dp, Color(0xFFFFB703))
            ) {
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(8.dp),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.SpaceBetween
                ) {
                    Row(
                        modifier = Modifier.weight(1f),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(6.dp)
                    ) {
                        Icon(
                            imageVector = Icons.Default.Warning,
                            contentDescription = null,
                            tint = Color(0xFFFFB703),
                            modifier = Modifier.size(16.dp)
                        )
                        Text(
                            text = densityNoteMessage,
                            color = Color(0xFFFFB703),
                            fontSize = 10.sp,
                            fontFamily = FontFamily.Monospace,
                            lineHeight = 13.sp
                        )
                    }
                    IconButton(
                        onClick = onDismissDensityBanner,
                        modifier = Modifier.size(20.dp)
                    ) {
                        Icon(
                            imageVector = Icons.Default.Close,
                            contentDescription = "Dismiss Note",
                            tint = Color(0xFFFFB703),
                            modifier = Modifier.size(14.dp)
                        )
                    }
                }
            }
        }
        Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.SpaceBetween,
            verticalAlignment = Alignment.CenterVertically
        ) {
            Text(
                text = "⚡ ACTIVE_DIRECTIVES // BIG_GOALS",
                color = NeonCyan,
                fontSize = 11.sp,
                fontFamily = FontFamily.Monospace,
                fontWeight = FontWeight.Bold
            )
            Row(
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(8.dp)
            ) {
                Text(
                    text = "${directives.size} ACTIVE",
                    color = Color.Gray,
                    fontSize = 9.sp,
                    fontFamily = FontFamily.Monospace
                )
                if (onForgeClick != null) {
                    Box(
                        modifier = Modifier
                            .background(NeonCyan.copy(alpha = 0.15f), RoundedCornerShape(2.dp))
                            .border(1.dp, NeonCyan.copy(alpha = 0.5f), RoundedCornerShape(2.dp))
                            .clickable { onForgeClick() }
                            .padding(horizontal = 6.dp, vertical = 2.dp)
                    ) {
                        Text(
                            text = "+ FORGE",
                            color = NeonCyan,
                            fontSize = 9.sp,
                            fontFamily = FontFamily.Monospace,
                            fontWeight = FontWeight.Bold
                        )
                    }
                }
            }
        }

        Spacer(modifier = Modifier.height(6.dp))

        if (directives.isEmpty()) {
            Box(
                modifier = Modifier
                    .fillMaxWidth()
                    .then(if (onForgeClick != null) Modifier.clickable { onForgeClick() } else Modifier)
                    .padding(vertical = 12.dp),
                contentAlignment = Alignment.Center
            ) {
                Text(
                    text = if (onForgeClick != null) "No directives. Tap to forge one." else "No directives. Forge one in OPS.",
                    color = NeonCyan,
                    fontSize = 11.sp,
                    fontFamily = FontFamily.Monospace,
                    fontWeight = FontWeight.Bold
                )
            }
        } else {
            LazyRow(
                horizontalArrangement = Arrangement.spacedBy(8.dp),
                modifier = Modifier.fillMaxWidth()
            ) {
                itemsIndexed(directives, key = { _, directive -> directive.id }) { index, directive ->
                    CodexDirectiveCard(
                        directive = directive,
                        isNext = (index == 0),
                        onClick = { onDirectiveClick(directive.id) }
                    )
                }
            }
        }
    }
}

@Composable
fun CodexDirectiveCard(
    directive: AscensionDirective,
    isNext: Boolean = false,
    onClick: () -> Unit
) {
    Surface(
        modifier = Modifier
            .width(170.dp)
            .height(100.dp)
            .clickable(onClick = onClick),
        color = Color(0xFF140F1D),
        shape = RoundedCornerShape(4.dp),
        border = BorderStroke(1.dp, if (isNext) NeonCyan else NeonPink.copy(alpha = 0.5f))
    ) {
        Column(
            modifier = Modifier.padding(6.dp),
            verticalArrangement = Arrangement.spacedBy(3.dp)
        ) {
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically
            ) {
                Text(
                    text = directive.title.uppercase(),
                    color = Color.White,
                    fontSize = 11.sp,
                    fontFamily = FontFamily.Monospace,
                    fontWeight = FontWeight.Bold,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                    modifier = Modifier.weight(1f)
                )
                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(3.dp)
                ) {
                    if (isNext) {
                        Surface(
                            color = NeonCyan.copy(alpha = 0.25f),
                            shape = RoundedCornerShape(2.dp),
                            border = BorderStroke(1.dp, NeonCyan)
                        ) {
                            Text(
                                text = "NEXT",
                                color = NeonCyan,
                                fontSize = 8.sp,
                                fontFamily = FontFamily.Monospace,
                                fontWeight = FontWeight.Bold,
                                modifier = Modifier.padding(horizontal = 4.dp, vertical = 1.dp)
                            )
                        }
                    }
                    val priority = directive.priorityTier
                    if (priority != null) {
                        val isATier = priority == PriorityTier.A
                        Surface(
                            color = if (isATier) NeonPink.copy(alpha = 0.35f) else Color.White.copy(alpha = 0.08f),
                            shape = RoundedCornerShape(2.dp),
                            border = BorderStroke(1.dp, if (isATier) NeonPink else Color.White.copy(alpha = 0.25f))
                        ) {
                            Text(
                                text = "TIER ${priority.name}",
                                color = if (isATier) NeonPink else Color.White.copy(alpha = 0.8f),
                                fontSize = 8.sp,
                                fontFamily = FontFamily.Monospace,
                                fontWeight = FontWeight.Bold,
                                modifier = Modifier.padding(horizontal = 4.dp, vertical = 1.dp)
                            )
                        }
                    }
                }
            }

            // Target Date + Days Remaining or "NO DATE" (Short Format)
            val targetDateText = if (directive.targetEndDate != null) {
                val days = ChronoUnit.DAYS.between(LocalDate.now(), directive.targetEndDate)
                when {
                    days > 0 -> "${days}d"
                    days == 0L -> "DUE TODAY"
                    else -> "${abs(days)}d OVER"
                }
            } else {
                "NO DATE"
            }

            Text(
                text = targetDateText,
                color = if (directive.targetEndDate != null) NeonCyan else Color.Gray,
                fontSize = 9.sp,
                fontFamily = FontFamily.Monospace,
                fontWeight = FontWeight.Medium
            )

            // Outcome statement, affirmation, or description
            val subtitleText = directive.outcomeStatement.takeIf { !it.isNullOrBlank() }
                ?: directive.affirmation.takeIf { !it.isNullOrBlank() }
                ?: directive.description

            if (subtitleText.isNotBlank()) {
                Text(
                    text = subtitleText,
                    color = Color.White.copy(alpha = 0.8f),
                    fontSize = 10.sp,
                    fontFamily = FontFamily.Monospace,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis
                )
            }

            // Optional Thumbnail if visualUri is set
            if (!directive.visualUri.isNullOrBlank()) {
                var isImageError by remember(directive.visualUri) { mutableStateOf(false) }
                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(4.dp)
                ) {
                    if (!isImageError) {
                        AsyncImage(
                            model = directive.visualUri,
                            contentDescription = "Directive Visual",
                            contentScale = ContentScale.Crop,
                            onError = { isImageError = true },
                            modifier = Modifier
                                .size(32.dp)
                                .clip(RoundedCornerShape(2.dp))
                                .border(1.dp, NeonCyan.copy(alpha = 0.4f), RoundedCornerShape(2.dp))
                        )
                    } else {
                        Icon(
                            imageVector = Icons.Default.Image,
                            contentDescription = "Visual Reference",
                            tint = NeonCyan,
                            modifier = Modifier.size(12.dp)
                        )
                    }
                    Text(
                        text = "VISUAL",
                        color = NeonCyan,
                        fontSize = 8.sp,
                        fontFamily = FontFamily.Monospace
                    )
                }
            }
        }
    }
}

@Composable
private fun cardSurfaceColor(): Color = if (LocalNeonTheme.current.mode == VisualMode.STEVE || LocalNeonTheme.current.mode == VisualMode.PILOT) LocalNeonTheme.current.surface else Color.White.copy(alpha = 0.02f)

@Composable
private fun cardSurfaceColor03(): Color = if (LocalNeonTheme.current.mode == VisualMode.STEVE || LocalNeonTheme.current.mode == VisualMode.PILOT) LocalNeonTheme.current.surface else Color.White.copy(alpha = 0.03f)

@Composable
private fun cardBorderColor(): Color = if (LocalNeonTheme.current.mode == VisualMode.STEVE || LocalNeonTheme.current.mode == VisualMode.PILOT) LocalNeonTheme.current.hairline else Color.White.copy(alpha = 0.05f)
