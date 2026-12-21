package com.neon.ascent.feature.workout.ui

import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.expandVertically
import androidx.compose.animation.shrinkVertically
import androidx.compose.animation.core.FastOutSlowInEasing
import androidx.compose.animation.core.RepeatMode
import androidx.compose.animation.core.Spring
import androidx.compose.animation.core.animateFloat
import androidx.compose.animation.core.infiniteRepeatable
import androidx.compose.animation.core.rememberInfiniteTransition
import androidx.compose.animation.core.spring
import androidx.compose.animation.core.tween
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.gestures.detectTransformGestures
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.zIndex
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.selection.selectableGroup
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.BasicTextField
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.*
import androidx.compose.material.icons.filled.*
import androidx.compose.material3.*
import com.neon.ascent.core.domain.workout.models.DeloadSource
import com.neon.ascent.core.domain.workout.models.DeloadWindow
import com.neon.ascent.core.domain.workout.models.DeloadWindowStatus
import com.neon.ascent.core.domain.workout.models.SoftDeloadOffer
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.unit.Density
import androidx.compose.ui.focus.onFocusChanged
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.focus.FocusDirection
import androidx.compose.ui.platform.LocalFocusManager
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.SolidColor
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.layout.onGloballyPositioned
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.IntOffset
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.compose.ui.window.Dialog
import androidx.hilt.navigation.compose.hiltViewModel
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalHapticFeedback
import androidx.compose.ui.platform.LocalSoftwareKeyboardController
import androidx.compose.ui.hapticfeedback.HapticFeedbackType
import coil.compose.AsyncImage
import coil.decode.GifDecoder
import coil.decode.ImageDecoderDecoder
import kotlinx.coroutines.launch
import java.time.Instant
import coil.request.ImageRequest
import android.os.Build
import androidx.compose.ui.graphics.vector.ImageVector
import com.neon.ascent.core.common.*
import com.neon.ascent.core.domain.workout.models.*
import com.neon.ascent.core.domain.notifications.models.OperationalStatus
import com.neon.ascent.core.domain.workout.rules.CyberCrappRules
import com.neon.ascent.core.domain.workout.rules.RepRange

data class FieldEditor(
    val getValue: () -> String,
    val onValueChange: (String) -> Unit,
    val onComplete: () -> Unit = {}
)

@Composable
fun WorkoutLoggingScreen(
    taskId: String? = null,
    onBack: () -> Unit,
    onViewInCodex: (String) -> Unit = {},
    onPerformScan: () -> Unit = {},
    onOpenArsenalForSubstitute: ((String) -> Unit)? = null,
    viewModel: WorkoutViewModel = hiltViewModel()
) {
    val uiState by viewModel.uiState.collectAsState()
    val theme = LocalNeonTheme.current
    
    LaunchedEffect(taskId) {
        if (taskId != null) {
            viewModel.handleTaskLaunch(taskId)
        }
    }
    var showRoutineActionMenuFor by remember { mutableStateOf<WorkoutRoutine?>(null) }
    var showAugmentActionMenuFor by remember { mutableStateOf<WorkoutAugment?>(null) }
    var showAugmentScheduleDialogFor by remember { mutableStateOf<WorkoutAugment?>(null) }
    var showAugmentDossierFor by remember { mutableStateOf<WorkoutAugment?>(null) }
    var showRestTimerAdjustment by remember { mutableStateOf(false) }
    var showDurationBottomSheet by remember { mutableStateOf(false) }

    Box(
        modifier = Modifier
            .fillMaxSize()
            .background(theme.canvas)
    ) {
        if (uiState.userProfile == null && !uiState.isLoading) {
            OnboardingScreen(
                onComplete = { viewModel.resumeUserProfile() },
                onPerformScan = onPerformScan
            )
        } else {
            Column(
                modifier = Modifier
                    .fillMaxSize()
                    .background(theme.canvas)
            ) {
                if (uiState.showProtocolChangeReminderDialog != null) {
                    val newProtocol = uiState.showProtocolChangeReminderDialog!!
                    AlertDialog(
                        onDismissRequest = { viewModel.cancelProtocolChange() },
                        title = { Text("RESET REMINDERS?", color = MaterialTheme.colorScheme.onSurface, fontWeight = FontWeight.Black) },
                        text = { Text("Replace training reminders with the ${newProtocol.displayName} recommended pattern?", color = theme.inkMuted) },
                        confirmButton = {
                            TextButton(onClick = { viewModel.confirmProtocolChange(true) }) {
                                Text("YES, RESET", color = MaterialTheme.colorScheme.primary, fontWeight = FontWeight.Bold)
                            }
                        },
                        dismissButton = {
                            TextButton(onClick = { viewModel.confirmProtocolChange(false) }) {
                                Text("NO, KEEP CUSTOM", color = theme.ink)
                            }
                        },
                        containerColor = theme.surfaceRaised
                    )
                }

                if (uiState.isExploringProtocols) {
                    WorkoutExploreScreen(
                        uiState = uiState,
                        onBack = { viewModel.hideExploreProtocols() },
                        onProtocolClick = { viewModel.showProtocolDetail(it) },
                        onAddProtocol = { viewModel.addProtocolToLibrary(it) },
                        onActivateAugment = { showAugmentScheduleDialogFor = it },
                        onLaunchSoloAugment = { viewModel.startIndependentAugmentSession(it) },
                        onAugmentDossier = { showAugmentDossierFor = it },
                        onAugmentActionClick = { showAugmentActionMenuFor = it },
                        onAddRoutine = { viewModel.toggleRoutineLibrary(it) },
                        onOpenArsenal = {
                            onOpenArsenalForSubstitute?.invoke("")
                        }
                    )
                } else if (uiState.session == null) {
                    if (uiState.isCreatingRoutine) {
                        CreateRoutineScreen(
                            uiState = uiState,
                            onBack = { viewModel.cancelCreateRoutine() },
                            onSave = { viewModel.saveRoutine() },
                            onUpdateName = { viewModel.updateNewRoutineName(it) },
                            viewModel = viewModel
                        )
                    } else if (uiState.isCreatingAugment) {
                        CreateAugmentScreen(
                            uiState = uiState,
                            onBack = { viewModel.cancelCreateAugment() },
                            onSave = { viewModel.saveAugment() },
                            onUpdateName = { viewModel.updateNewAugmentName(it) },
                            onUpdateBodyPart = { viewModel.updateNewAugmentBodyPart(it) },
                            viewModel = viewModel
                        )
                        val dossier = uiState.configuringProtocol!!.dossier
                        ProtocolConfigScreen(
                            protocol = uiState.configuringProtocol!!,
                            recommendedDays = dossier.daysPerWeek,
                            frequencyCopy = dossier.frequencyCopy,
                            tempProfile = uiState.tempConfigProfile!!,
                            onUpdateSchedule = { viewModel.updateConfigSchedule(it) },
                            onSave = { viewModel.saveProtocolConfiguration() },
                            onCancel = { viewModel.cancelProtocolConfiguration() }
                        )
                    } else if (uiState.selectedRoutineForPreview != null) {
                        RoutinePreviewScreen(
                            routine = uiState.selectedRoutineForPreview!!,
                            onBack = { viewModel.hideRoutinePreview() },
                            onAdd = { 
                                viewModel.toggleRoutineLibrary(it)
                                viewModel.hideRoutinePreview()
                            },
                            onStart = { 
                                viewModel.startRoutine(it)
                                viewModel.hideRoutinePreview()
                                viewModel.hideProtocolDetail()
                                viewModel.hideExploreProtocols()
                            }
                        )
                    } else if (uiState.isShowingSettings) {
                        WorkoutSettingsScreen(
                            uiState = uiState,
                            onBack = { viewModel.hideSettings() },
                            onSave = { viewModel.saveWorkoutSettings() },
                            onUpdateProfile = { viewModel.updateTempSettingsProfile(it) },
                            onResetProfile = { viewModel.resetWorkoutProfile() },
                            onUpdateRestTimerMode = { viewModel.updateRestTimerMode(it) },
                            onUpdateLayoutMode = { viewModel.setWorkoutLayoutMode(it) },
                            onUpdateCustomNumpad = { viewModel.setUseCustomNumpadInFocusMode(it) },
                            onUpdateCyberCrappRotationMode = { viewModel.setCyberCrappRotationMode(it) },
                            onUpdateRoutineSchedule = { id, days -> viewModel.updateRoutineSchedule(id, days) },
                            onResetRoutineCustomizations = { uiState.activeRoutine?.id?.let { viewModel.resetRoutineToDefaults(it) } },
                            onStartDeload = { viewModel.startManualDeload() },
                            onEndDeloadEarly = { viewModel.endDeloadEarly() }
                        )
                    } else if (uiState.selectedProtocolForDetail != null) {
                        ProtocolDetailScreen(
                            protocol = uiState.selectedProtocolForDetail!!,
                            uiState = uiState,
                            viewModel = viewModel,
                            onBack = { viewModel.hideProtocolDetail() },
                            onStartProtocol = { 
                                viewModel.startSession(it)
                                viewModel.hideExploreProtocols()
                            },
                            onAddProtocol = { viewModel.addProtocolToLibrary(it) },
                            onAddRoutine = { viewModel.toggleRoutineLibrary(it) },
                            onRoutineClick = { viewModel.showRoutinePreview(it) }
                        )
                    } else if (uiState.protocolIntakeNeeded != null) {
                        if (uiState.protocolIntakeNeeded == WorkoutProtocol.HST) {
                            HstIntakeScreen(
                                onDismiss = { viewModel.dismissProtocolIntake() },
                                onSubmit = { 
                                    viewModel.startHstCycle(it)
                                    viewModel.dismissProtocolIntake()
                                },
                                uiState = uiState
                            )
                        } else {
                            ProtocolIntakeScreen(
                                protocol = uiState.protocolIntakeNeeded!!,
                                onDismiss = { viewModel.dismissProtocolIntake() },
                                onSubmit = { weights -> 
                                    when (uiState.protocolIntakeNeeded) {
                                        WorkoutProtocol.STARTING_STRENGTH -> viewModel.startStartingStrengthCycle(weights)
                                        WorkoutProtocol.FIVE_THREE_ONE -> viewModel.startFiveThreeOneCycle(weights)
                                        WorkoutProtocol.DUP -> viewModel.startDupCycle(weights)
                                        WorkoutProtocol.WESTSIDE -> viewModel.startWestsideCycle(weights)
                                        else -> {}
                                    }
                                    viewModel.dismissProtocolIntake()
                                }
                            )
                        }
                    } else if (uiState.isStrategicDeconditioningActive) {
                        StrategicDeconditioningWindow(
                            onDismiss = { viewModel.dismissSdWindow() }
                        )
                    } else {
                        WorkoutIntakeScreen(
                            uiState = uiState,
                            onBack = onBack,
                            onShowArchive = { onViewInCodex("") },
                            onStartProtocol = { protocol, deload -> viewModel.startSession(protocol, deload) },
                            onStartEmptyWorkout = { viewModel.startEmptyWorkout() },
                            onStartRoutine = { routine, deload -> viewModel.handleRoutineSelection(routine, deload) },
                            onStartSoloActivation = { viewModel.startIndependentAugmentSession(it) },
                            onActivateAugment = { showAugmentScheduleDialogFor = it },
                            onAugmentDossier = { showAugmentDossierFor = it },
                            onCreateRoutine = { viewModel.startCreateRoutine() },
                            onCreateAugment = { viewModel.startCreateAugment() },
                            onRoutineActionClick = { showRoutineActionMenuFor = it },
                            onAugmentActionClick = { showAugmentActionMenuFor = it },
                            onExplore = { viewModel.startExploreProtocols() },
                            onAddAugment = { viewModel.toggleAugmentLibrary(it) },
                            onAddRoutine = { viewModel.toggleRoutineLibrary(it) },
                            onDeactivateProtocol = { viewModel.initiateDeactivateProtocol() },
                            onShowSettings = { viewModel.showSettings() },
                            onStartDeload = { viewModel.startManualDeload() },
                            onEndDeloadEarly = { viewModel.endDeloadEarly() }
                        )
                    }
                } else if (uiState.isReorderingExercises) {
                    ReorderExercisesScreen(
                        uiState = uiState,
                        onBack = { viewModel.stopReordering() },
                        onMove = { from, to -> viewModel.moveWorkoutLog(from, to, persistImmediately = false) },
                        onCommitOrder = { viewModel.persistWorkoutLogOrder() },
                        onRemove = { viewModel.removeWorkoutLog(it) },
                        onDone = { viewModel.stopReordering() }
                    )
                } else {
                    val durationFormatted = remember(uiState.workoutDurationSeconds) {
                        val minutes = uiState.workoutDurationSeconds / 60
                        val seconds = uiState.workoutDurationSeconds % 60
                        "%d:%02d".format(minutes, seconds)
                    }
                    val originalDensity = LocalDensity.current
                    val haptic = LocalHapticFeedback.current
                    
                    // Pro-Calibrated Zoom Levels for HUD Stability
                    val zoomLevels = listOf(0.8f, 1.0f, 1.25f, 1.5f, 1.75f, 2.0f)
                    
                    var currentZoom by remember { mutableFloatStateOf(uiState.zoomLevel) }
                    var accumulatedZoomChange by remember { mutableFloatStateOf(1f) }

                    LaunchedEffect(uiState.zoomLevel) {
                        currentZoom = uiState.zoomLevel
                    }

                    val scaledDensity = remember(originalDensity, currentZoom) {
                        Density(
                            density = originalDensity.density * currentZoom,
                            fontScale = originalDensity.fontScale
                        )
                    }
                    
                    Box(
                        modifier = Modifier
                            .fillMaxSize()
                            .pointerInput(Unit) {
                                detectTransformGestures { _, _, zoom, _ ->
                                    if (zoom != 1f) {
                                        accumulatedZoomChange *= zoom
                                        
                                        // Sensitivity threshold: 15% change to trigger a snap
                                        if (kotlin.math.abs(accumulatedZoomChange - 1f) > 0.15f) {
                                            val direction = if (accumulatedZoomChange > 1f) 1 else -1
                                            val currentIndex = zoomLevels.indexOf(currentZoom).coerceAtLeast(0)
                                            val nextIndex = (currentIndex + direction).coerceIn(zoomLevels.indices)
                                            
                                            val newZoom = zoomLevels[nextIndex]
                                            if (newZoom != currentZoom) {
                                                currentZoom = newZoom
                                                haptic.performHapticFeedback(HapticFeedbackType.LongPress)
                                                viewModel.updateZoomLevel(newZoom)
                                            }
                                            accumulatedZoomChange = 1f // Reset after snap
                                        }
                                    }
                                }
                            }
                    ) {
                        CompositionLocalProvider(LocalDensity provides scaledDensity) {
                            Column(modifier = Modifier.fillMaxSize()) {
                                ActiveWorkoutHeader(
                                    duration = durationFormatted,
                                    zoomLevel = uiState.zoomLevel,
                                    onBack = onBack,
                                    onFinish = { viewModel.finishWorkout() },
                                    isPaused = uiState.isPaused,
                                    onPauseToggle = {
                                        if (uiState.isPaused) viewModel.resumeWorkout() else viewModel.pauseWorkout()
                                    },
                                    onDurationClick = { showDurationBottomSheet = true },
                                    onDiscard = { viewModel.discardWorkout() },
                                    onViewInCodex = { onViewInCodex("") },
                                    protocol = uiState.session?.protocol,
                                    dayType = uiState.session?.protocolDayType,
                                    isDeload = uiState.session?.isDeload == true,
                                    layoutMode = uiState.layoutMode,
                                    onToggleLayoutMode = { viewModel.toggleWorkoutLayoutMode() }
                                )

                            if ((uiState.operationalStatus == OperationalStatus.THROTTLE || uiState.operationalStatus == OperationalStatus.GROUNDED) && !uiState.isStatusBannerDismissed) {
                                OperationalStatusBanner(
                                    status = uiState.operationalStatus,
                                    onDismiss = { viewModel.dismissStatusBanner() }
                                )
                            }

                            if (uiState.layoutMode == WorkoutLayoutMode.FOCUS) {
                                FocusStatusChip(uiState, viewModel)
                            } else {
                                WorkoutSummaryBar(uiState, viewModel, onToggleSomatotype = { viewModel.toggleSomatotypeInfluence() })
                                
                                if (uiState.somatotypeNudgeText != null) {
                                    SomatotypeBadge(uiState.somatotypeNudgeText!!, uiState.userProfile?.somatotype)
                                }

                                if (uiState.stagnantExerciseId != null) {
                                    StagnationBadge(
                                        exerciseName = uiState.logs.find { it.first.exerciseId == uiState.stagnantExerciseId }?.first?.exerciseName ?: "Exercise",
                                        onRotate = { viewModel.forceRotateStagnant(uiState.stagnantExerciseId!!) }
                                    )
                                }
                            }

                            Box(modifier = Modifier.weight(1f)) {
                                if (uiState.isLoading && uiState.logs.isEmpty()) {
                                    BarbellLoadingAnimation(modifier = Modifier.fillMaxSize())
                                } else if (uiState.layoutMode == WorkoutLayoutMode.FOCUS) {
                                    FocusWorkoutContent(
                                        uiState = uiState,
                                        viewModel = viewModel,
                                        onRestTimerClick = { showRestTimerAdjustment = true },
                                        onViewInCodex = onViewInCodex
                                    )
                                } else {
                                    ActiveWorkoutContent(
                                        uiState = uiState, 
                                        viewModel = viewModel, 
                                        onRestTimerClick = { showRestTimerAdjustment = true },
                                        onViewInCodex = onViewInCodex
                                    )
                                }
                                
                                if (uiState.isPaused) {
                                    Box(
                                        modifier = Modifier
                                            .fillMaxSize()
                                            .background(theme.overlay)
                                            .clickable(enabled = false) {},
                                        contentAlignment = Alignment.Center
                                    ) {
                                        Column(horizontalAlignment = Alignment.CenterHorizontally) {
                                            Text(
                                                "WORKOUT PAUSED",
                                                color = MaterialTheme.colorScheme.onSurface,
                                                fontSize = 24.sp,
                                                fontWeight = FontWeight.Bold
                                            )
                                            Spacer(modifier = Modifier.height(16.dp))
                                        }
                                    }
                                }
                            }
                        }
                    }
                        }
                    }
                }
            }
        }

        // Deactivate Protocol Dialog
        if (uiState.showDeactivateProtocolDialog) {
            AlertDialog(
                onDismissRequest = { viewModel.cancelDeactivateProtocol() },
                title = { Text("DEACTIVATE PROTOCOL", color = MaterialTheme.colorScheme.onSurface, fontWeight = FontWeight.Black) },
                text = { 
                    Column {
                        Text("Are you sure you want to deactivate your active protocol?", color = theme.inkMuted)
                        Spacer(Modifier.height(16.dp))
                        Text("Would you also like to remove the associated routines from your library?", color = MaterialTheme.colorScheme.onSurface, fontSize = 14.sp)
                    }
                },
                confirmButton = {
                    Column(modifier = Modifier.fillMaxWidth()) {
                        Button(
                            onClick = { viewModel.confirmDeactivateProtocol(removeRoutines = true) },
                            modifier = Modifier.fillMaxWidth(),
                            colors = ButtonDefaults.buttonColors(containerColor = Color.Red)
                        ) {
                            Text("DEACTIVATE & REMOVE ROUTINES", fontSize = 12.sp, fontWeight = FontWeight.Black)
                        }
                        
                        Spacer(Modifier.height(8.dp))
                        
                        TextButton(
                            onClick = { viewModel.confirmDeactivateProtocol(removeRoutines = false) },
                            modifier = Modifier.fillMaxWidth()
                        ) {
                            Text("DEACTIVATE ONLY (KEEP ROUTINES)", color = MaterialTheme.colorScheme.primary, fontSize = 12.sp, fontWeight = FontWeight.Bold)
                        }

                        Spacer(Modifier.height(8.dp))

                        TextButton(
                            onClick = { viewModel.cancelDeactivateProtocol() },
                            modifier = Modifier.fillMaxWidth()
                        ) {
                            Text("CANCEL", color = theme.inkMuted, fontSize = 12.sp, fontWeight = FontWeight.Bold)
                        }
                    }
                },
                dismissButton = null,
                containerColor = theme.surfaceRaised
            )
        }

        // Active Session Error Dialog
        uiState.activeSessionError?.let { error ->
            AlertDialog(
                onDismissRequest = { viewModel.clearActiveSessionError() },
                title = { Text("Session Active", color = MaterialTheme.colorScheme.onSurface) },
                text = { Text(error, color = theme.inkMuted) },
                confirmButton = {
                    TextButton(onClick = { viewModel.clearActiveSessionError() }) {
                        Text("OK", color = Color(0xFF007AFF))
                    }
                },
                containerColor = theme.surfaceRaised
            )
        }

        if (uiState.showSoftDeloadOfferSheet && uiState.softDeloadOffer != null) {
            SoftDeloadOfferSheet(
                offer = uiState.softDeloadOffer!!,
                onAccept = { viewModel.acceptSoftDeloadOffer() },
                onDelay = { viewModel.delaySoftDeloadOffer() },
                onDismiss = { viewModel.dismissSoftDeloadOffer() }
            )
        }

        if (showRoutineActionMenuFor != null) {
            WorkoutRoutineActionMenu(
                routine = showRoutineActionMenuFor!!,
                onShare = { viewModel.shareRoutine(showRoutineActionMenuFor!!) },
                onDuplicate = { viewModel.duplicateRoutine(showRoutineActionMenuFor!!) },
                onEdit = { 
                    viewModel.editRoutine(showRoutineActionMenuFor!!)
                    showRoutineActionMenuFor = null
                },
                onDelete = { viewModel.deleteRoutine(showRoutineActionMenuFor!!) },
                onDismiss = { showRoutineActionMenuFor = null }
            )
        }

        if (showAugmentActionMenuFor != null) {
            WorkoutAugmentActionMenu(
                augment = showAugmentActionMenuFor!!,
                activation = uiState.augmentActivations.find { it.augmentId == showAugmentActionMenuFor!!.id },
                onShare = { viewModel.shareAugment(showAugmentActionMenuFor!!) },
                onDuplicate = { viewModel.duplicateAugment(showAugmentActionMenuFor!!) },
                onEdit = { 
                    viewModel.editAugment(showAugmentActionMenuFor!!)
                    showAugmentActionMenuFor = null
                },
                onToggleLibrary = { viewModel.toggleAugmentLibrary(showAugmentActionMenuFor!!) },
                onSchedule = {
                    showAugmentScheduleDialogFor = showAugmentActionMenuFor
                    showAugmentActionMenuFor = null
                },
                onPause = { viewModel.pauseAugmentActivation(it) },
                onEnd = { viewModel.endAugmentActivation(it) },
                onDelete = { viewModel.deleteAugment(showAugmentActionMenuFor!!) },
                onDismiss = { showAugmentActionMenuFor = null }
            )
        }

        if (showAugmentDossierFor != null) {
            val dossierAugment = showAugmentDossierFor!!
            val dossierActivation = uiState.augmentActivations.find { it.augmentId == dossierAugment.id }
            AugmentDossierSheet(
                augment = dossierAugment,
                activation = dossierActivation,
                onAddAugment = { viewModel.toggleAugmentLibrary(it) },
                onActivate = {
                    showAugmentDossierFor = null
                    showAugmentScheduleDialogFor = dossierAugment
                },
                onLaunchSolo = {
                    if (dossierActivation != null) {
                        viewModel.startIndependentAugmentSession(dossierActivation)
                    }
                },
                onActionClick = {
                    showAugmentDossierFor = null
                    showAugmentActionMenuFor = dossierAugment
                },
                onDismiss = { showAugmentDossierFor = null }
            )
        }

        if (showAugmentScheduleDialogFor != null) {
            AugmentActivationDialog(
                augment = showAugmentScheduleDialogFor!!,
                existingActivation = uiState.augmentActivations.find { it.augmentId == showAugmentScheduleDialogFor!!.id },
                userProfile = uiState.userProfile,
                onActivate = { activation ->
                    viewModel.saveAugmentActivation(activation)
                    showAugmentScheduleDialogFor = null
                },
                onAdHoc = { augment ->
                    viewModel.handleAdHocAugment(augment)
                    showAugmentScheduleDialogFor = null
                },
                onDismiss = { showAugmentScheduleDialogFor = null }
            )
        }

        // Uncompleted Sets Dialog
        if (uiState.showUncompletedSetsDialog) {
            AlertDialog(
                onDismissRequest = { viewModel.dismissUncompletedSetsDialog(discard = false) },
                title = { Text("Uncompleted Sets", color = MaterialTheme.colorScheme.onSurface) },
                text = { Text("You have sets that haven't been completed. Do you want to discard them and finish?", color = theme.inkMuted) },
                confirmButton = {
                    TextButton(onClick = { viewModel.dismissUncompletedSetsDialog(discard = true) }) {
                        Text("Discard & Finish", color = Color.Red)
                    }
                },
                dismissButton = {
                    TextButton(onClick = { viewModel.dismissUncompletedSetsDialog(discard = false) }) {
                        Text("Keep Editing", color = theme.inkMuted)
                    }
                },
                containerColor = theme.surfaceRaised
            )
        }

        // Save Routine Changes Dialog
        if (uiState.showSaveRoutineChangesDialog) {
            AlertDialog(
                onDismissRequest = { viewModel.confirmSaveRoutineChanges(save = false) },
                title = { Text("Save Changes?", color = MaterialTheme.colorScheme.onSurface) },
                text = { Text("You've modified the exercises or set counts in this routine. Would you like to update the routine with these changes for next time?", color = theme.inkMuted) },
                confirmButton = {
                    TextButton(onClick = { viewModel.confirmSaveRoutineChanges(save = true) }) {
                        Text("Save Changes", color = Color(0xFF007AFF))
                    }
                },
                dismissButton = {
                    TextButton(onClick = { viewModel.confirmSaveRoutineChanges(save = false) }) {
                        Text("No, Finish Only", color = theme.inkMuted)
                    }
                },
                containerColor = theme.surfaceRaised
            )
        }

        if (uiState.selectedExerciseForDetail != null) {
            ExerciseDetailModal(
                exercise = uiState.selectedExerciseForDetail!!,
                availableExercises = uiState.availableExercises,
                onExerciseClick = { viewModel.showExerciseDetail(it) },
                onDismiss = { viewModel.hideExerciseDetail() }
            )
        }

        if (uiState.showSubstitutionDialog && uiState.exerciseToSubstitute != null) {
            ExerciseSubstitutionDialog(
                oldExerciseId = uiState.exerciseToSubstitute!!,
                recommendations = uiState.recommendedSubstitutes,
                onSubstitute = { newExercise ->
                    viewModel.substituteExercise(uiState.exerciseToSubstitute!!, newExercise)
                },
                onBrowseLibrary = {
                    val exId = uiState.exerciseToSubstitute!!
                    viewModel.dismissSubstitution()
                    onOpenArsenalForSubstitute?.invoke(exId)
                },
                onDismiss = { viewModel.dismissSubstitution() }
            )
        }

        // Rest Pause Phase Dialogs
        if (uiState.showCyberFinisher && uiState.workoutPhase == RestPausePhase.FINISHER) {
            CyberFinisherDialog(onDone = { reps -> viewModel.startStretch(reps) })
        }
        if (uiState.showLoadedStretch && uiState.workoutPhase == RestPausePhase.LOADED_STRETCH) {
            LoadedStretchDialog(
                remaining = uiState.stretchTimeRemaining,
                onSkip = { viewModel.skipStretchTimer() }
            )
        }

        if (showRestTimerAdjustment) {
            RestTimerAdjustmentDialog(
                uiState = uiState,
                viewModel = viewModel,
                onDismiss = { showRestTimerAdjustment = false }
            )
        }

        if (showDurationBottomSheet) {
            WorkoutDurationBottomSheet(
                uiState = uiState,
                viewModel = viewModel,
                onDismiss = { showDurationBottomSheet = false }
            )
        }

        val isClusterActiveTimer = uiState.workoutPhase == RestPausePhase.MINI_SET_2 ||
                                   uiState.workoutPhase == RestPausePhase.MINI_SET_3

        if (uiState.isResting && !isClusterActiveTimer && (uiState.restTimerMode == RestTimerMode.POPUP || uiState.restTimerMode == RestTimerMode.BOTH)) {
            RestTimerPopup(
                remaining = uiState.restTimeRemaining,
                total = uiState.restTimerTotalSeconds,
                onAdjust = { viewModel.adjustRestTimer(it) },
                onSkip = { viewModel.skipRestTimer() }
            )
        }

        if (uiState.isResting && !isClusterActiveTimer && uiState.session != null && uiState.restTimerMode != RestTimerMode.POPUP) {
            StickyBottomTimer(
                remaining = uiState.restTimeRemaining,
                total = uiState.restTimerTotalSeconds,
                onAdjust = { viewModel.adjustRestTimer(it) },
                onSkip = { viewModel.skipRestTimer() }
            )
        }
        if (uiState.showPostWorkoutCheckIn) {
            PostWorkoutCheckInDialog(
                onFinish = { rpe: Int, joint: Int -> viewModel.submitPostWorkoutCheckIn(rpe, joint) },
                onCancel = { viewModel.cancelPostWorkoutCheckIn() }
            )
        }

        if (uiState.showSequenceOverrideDialog && uiState.pendingSequenceRoutine != null) {
            SequenceOverrideDialog(
                routine = uiState.pendingSequenceRoutine!!,
                onConfirm = { viewModel.confirmSequenceOverride(it) },
                onDismiss = { viewModel.dismissSequenceOverride() }
            )
        }

        if (uiState.showInjuryWarningDialog && uiState.pendingInjuryRoutine != null) {
            InjuryWarningDialog(
                injuredExercises = uiState.injuredExercises,
                onAutoSwap = { viewModel.confirmInjuryAutoSwap() },
                onIgnore = { viewModel.ignoreInjuryWarning() }
            )
        }
    }

@Composable
fun OperationalStatusBanner(
    status: OperationalStatus,
    onDismiss: () -> Unit
) {
    val text = when (status) {
        OperationalStatus.THROTTLE -> "THROTTLE — RHR elevated / Ease intensity"
        OperationalStatus.GROUNDED -> "GROUNDED — High load / Rest or Zone 2 recommended"
        else -> return
    }
    Surface(
        color = Color(0xFFFF8C00).copy(alpha = 0.18f),
        border = BorderStroke(1.dp, Color(0xFFFF8C00)),
        shape = RoundedCornerShape(4.dp),
        modifier = Modifier
            .fillMaxWidth()
            .padding(horizontal = 12.dp, vertical = 6.dp)
    ) {
        Row(
            modifier = Modifier.padding(horizontal = 12.dp, vertical = 8.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.SpaceBetween
        ) {
            Text(
                text = "⚠️ $text",
                color = Color(0xFFFF8C00),
                fontSize = 11.sp,
                fontFamily = FontFamily.Monospace,
                fontWeight = FontWeight.Bold,
                modifier = Modifier.weight(1f)
            )
            Icon(
                imageVector = Icons.Default.Close,
                contentDescription = "Dismiss",
                tint = Color(0xFFFF8C00),
                modifier = Modifier
                    .size(16.dp)
                    .clickable { onDismiss() }
            )
        }
    }
}

@Composable
private fun FocusEmptyWorkoutState(
    onAddExercise: () -> Unit,
    onAddAugment: () -> Unit
) {
    val theme = LocalNeonTheme.current
    Column(
        modifier = Modifier
            .fillMaxSize()
            .padding(24.dp),
        verticalArrangement = Arrangement.Center,
        horizontalAlignment = Alignment.CenterHorizontally
    ) {
        Surface(
            modifier = Modifier.fillMaxWidth(),
            color = theme.surfaceRaised,
            shape = RoundedCornerShape(12.dp),
            border = BorderStroke(1.dp, theme.hairline)
        ) {
            Column(
                modifier = Modifier.padding(24.dp),
                horizontalAlignment = Alignment.CenterHorizontally
            ) {
                Icon(
                    imageVector = Icons.Default.FitnessCenter,
                    contentDescription = null,
                    tint = MaterialTheme.colorScheme.primary,
                    modifier = Modifier.size(36.dp)
                )
                Spacer(modifier = Modifier.height(12.dp))
                Text(
                    text = "EMPTY WORKOUT",
                    color = MaterialTheme.colorScheme.onSurface,
                    fontSize = 16.sp,
                    fontWeight = FontWeight.Black,
                    fontFamily = FontFamily.Monospace,
                    letterSpacing = 2.sp
                )
                Spacer(modifier = Modifier.height(6.dp))
                Text(
                    text = "Build this session as you go. Add exercises or inject an augment to start logging.",
                    color = theme.inkMuted,
                    fontSize = 13.sp,
                    textAlign = TextAlign.Center
                )
                Spacer(modifier = Modifier.height(20.dp))
                Button(
                    onClick = onAddExercise,
                    modifier = Modifier
                        .fillMaxWidth()
                        .height(48.dp),
                    colors = ButtonDefaults.buttonColors(containerColor = MaterialTheme.colorScheme.primary),
                    shape = RoundedCornerShape(8.dp)
                ) {
                    Icon(
                        imageVector = Icons.Default.Add,
                        contentDescription = null,
                        tint = theme.canvas,
                        modifier = Modifier.size(18.dp)
                    )
                    Spacer(modifier = Modifier.width(8.dp))
                    Text(
                        text = "ADD EXERCISE",
                        color = theme.canvas,
                        fontWeight = FontWeight.Black,
                        fontFamily = FontFamily.Monospace,
                        fontSize = 13.sp
                    )
                }
                Spacer(modifier = Modifier.height(10.dp))
                OutlinedButton(
                    onClick = onAddAugment,
                    modifier = Modifier
                        .fillMaxWidth()
                        .height(48.dp),
                    shape = RoundedCornerShape(8.dp),
                    border = BorderStroke(1.dp, MaterialTheme.colorScheme.primary.copy(alpha = 0.6f))
                ) {
                    Icon(
                        imageVector = Icons.Default.Bolt,
                        contentDescription = null,
                        tint = MaterialTheme.colorScheme.primary,
                        modifier = Modifier.size(18.dp)
                    )
                    Spacer(modifier = Modifier.width(8.dp))
                    Text(
                        text = "ADD AUGMENT",
                        color = MaterialTheme.colorScheme.primary,
                        fontWeight = FontWeight.Black,
                        fontFamily = FontFamily.Monospace,
                        fontSize = 13.sp
                    )
                }
            }
        }
    }
}

internal fun resolveFocusSelectedIndex(
    currentIndex: Int,
    pendingTargetIndex: Int?,
    logCount: Int
): Pair<Int, Int?> {
    if (logCount <= 0) return 0 to null
    val lastIndex = logCount - 1
    if (pendingTargetIndex != null && logCount > pendingTargetIndex) {
        return pendingTargetIndex.coerceIn(0, lastIndex) to null
    }
    return currentIndex.coerceIn(0, lastIndex) to pendingTargetIndex
}

internal fun buildFocusDisplayItems(
    sets: List<SetLog>,
    uiMode: ProtocolUiMode
): List<Any> {
    val isCCMode = uiMode == ProtocolUiMode.CLUSTER
    val warmupSets = sets.filter { it.type == SetType.WARMUP && it.clusterMiniSetIndex == null }
    val nonWarmupSets = sets.filterNot { it.type == SetType.WARMUP && it.clusterMiniSetIndex == null }

    val items = mutableListOf<Any>()
    items.addAll(warmupSets)

    var handledCluster = false
    nonWarmupSets.forEach { set ->
        if ((isCCMode || set.clusterMiniSetIndex != null) &&
            (set.clusterMiniSetIndex != null || set.type == SetType.PARTIAL || set.type == SetType.STRETCH || set.type == SetType.REST_PAUSE)
        ) {
            if (!handledCluster) {
                val clusterGroup = nonWarmupSets.filter {
                    it.clusterMiniSetIndex != null || it.type == SetType.PARTIAL || it.type == SetType.STRETCH || it.type == SetType.REST_PAUSE
                }
                if (clusterGroup.isNotEmpty()) {
                    items.add(clusterGroup)
                    handledCluster = true
                }
            }
        } else {
            items.add(set)
        }
    }
    return items
}

internal data class FocusDisplayPartition(
    val completedWarmups: List<IndexedValue<SetLog>>,
    val remainingItems: List<IndexedValue<Any>>
)

internal fun partitionFocusDisplayItems(
    displayItems: List<Any>
): FocusDisplayPartition {
    val completedWarmups = mutableListOf<IndexedValue<SetLog>>()
    val remainingItems = mutableListOf<IndexedValue<Any>>()

    displayItems.forEachIndexed { index, item ->
        if (item is SetLog && item.type == SetType.WARMUP && item.isCompleted) {
            completedWarmups.add(IndexedValue(index, item))
        } else {
            remainingItems.add(IndexedValue(index, item))
        }
    }
    return FocusDisplayPartition(
        completedWarmups = completedWarmups,
        remainingItems = remainingItems
    )
}

internal fun formatCompletedWarmupsSummary(completedWarmups: List<SetLog>): String =
    completedWarmups.joinToString(" · ") { set ->
        val weightStr = if (set.weight % 1f == 0f) set.weight.toInt().toString() else set.weight.toString()
        when {
            set.weight > 0f && set.reps > 0 -> "${weightStr}×${set.reps}"
            set.weight > 0f -> "${weightStr}lb"
            set.reps > 0 -> "${set.reps}r"
            else -> "DONE"
        }
    }

@Composable
private fun FocusCompletedWarmupsBanner(
    completedWarmups: List<SetLog>,
    expanded: Boolean,
    onToggle: () -> Unit,
    modifier: Modifier = Modifier
) {
    val theme = LocalNeonTheme.current
    val accentColor = when (theme.mode) {
        VisualMode.STEVE -> Color(0xFF4CD964)
        VisualMode.PILOT -> theme.accent
        else -> Color(0xFF00FF9C)
    }
    val containerBg = when (theme.mode) {
        VisualMode.STEVE -> Color(0xFF1B5E20).copy(alpha = 0.25f)
        VisualMode.PILOT -> theme.accent.copy(alpha = 0.20f)
        else -> Color(0xFF00FF9C).copy(alpha = 0.12f)
    }
    val summary = remember(completedWarmups) { formatCompletedWarmupsSummary(completedWarmups) }
    val countLabel = if (completedWarmups.size == 1) "1 WARMUP" else "${completedWarmups.size} WARMUPS"

    Surface(
        modifier = modifier
            .fillMaxWidth()
            .clickable(onClick = onToggle),
        color = containerBg,
        shape = RoundedCornerShape(10.dp),
        border = BorderStroke(1.dp, accentColor.copy(alpha = 0.5f))
    ) {
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = 12.dp, vertical = 9.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(8.dp)
        ) {
            Icon(
                imageVector = Icons.Default.Check,
                contentDescription = null,
                tint = accentColor,
                modifier = Modifier.size(16.dp)
            )
            Text(
                text = countLabel,
                color = if (theme.mode == VisualMode.STEVE) theme.ink else Color(0xFFFFA500),
                fontSize = 11.sp,
                fontWeight = FontWeight.Black,
                fontFamily = FontFamily.Monospace
            )
            Text(
                text = summary,
                color = theme.ink.copy(alpha = 0.85f),
                fontSize = 12.sp,
                fontWeight = FontWeight.Bold,
                fontFamily = FontFamily.Monospace,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
                modifier = Modifier.weight(1f)
            )
            Icon(
                imageVector = if (expanded) Icons.Default.KeyboardArrowUp else Icons.Default.KeyboardArrowDown,
                contentDescription = if (expanded) "Collapse completed warmups" else "Expand completed warmups",
                tint = theme.inkMuted,
                modifier = Modifier.size(18.dp)
            )
        }
    }
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun FocusWorkoutContent(
    uiState: WorkoutUiState,
    viewModel: WorkoutViewModel,
    onRestTimerClick: () -> Unit,
    onViewInCodex: (String) -> Unit
) {
    val theme = LocalNeonTheme.current
    var pendingTargetIndex by remember(uiState.session?.id) { mutableStateOf<Int?>(null) }
    var showExercisePicker by remember { mutableStateOf(false) }
    var showAugmentPicker by remember { mutableStateOf(false) }
    var exerciseToReplace by remember { mutableStateOf<WorkoutLog?>(null) }
    val exerciseFamilies by viewModel.exerciseFamilies.collectAsState()

    val resolvedActiveLogId = remember(uiState.logs, uiState.activeExerciseLogId, uiState.lastCompletedSetId) {
        resolveActiveExerciseLogId(
            logs = uiState.logs,
            currentActiveLogId = uiState.activeExerciseLogId,
            lastCompletedSetId = uiState.lastCompletedSetId
        )
    }
    val selectedIndex = remember(uiState.logs, resolvedActiveLogId) {
        if (resolvedActiveLogId == null) 0
        else uiState.logs.indexOfFirst { it.first.id == resolvedActiveLogId }.coerceAtLeast(0)
    }

    LaunchedEffect(uiState.logs.size, pendingTargetIndex) {
        if (uiState.logs.isEmpty()) {
            pendingTargetIndex = null
            return@LaunchedEffect
        }
        val (resolvedIndex, remainingTarget) = resolveFocusSelectedIndex(
            currentIndex = selectedIndex,
            pendingTargetIndex = pendingTargetIndex,
            logCount = uiState.logs.size
        )
        pendingTargetIndex = remainingTarget
        val targetLogId = uiState.logs.getOrNull(resolvedIndex)?.first?.id
        if (targetLogId != null && targetLogId != uiState.activeExerciseLogId) {
            viewModel.setActiveExerciseLog(targetLogId)
        }
    }

    if (uiState.logs.isEmpty()) {
        FocusEmptyWorkoutState(
            onAddExercise = {
                exerciseToReplace = null
                showExercisePicker = true
            },
            onAddAugment = { showAugmentPicker = true }
        )
    } else {
    val safeIndex = selectedIndex.coerceIn(0, uiState.logs.lastIndex)
    val (log, sets) = uiState.logs[safeIndex]

    val previousLogs = uiState.previousLogs
    val previousSets = previousLogs[log.exerciseId] ?: emptyList()
    var secondaryExpanded by remember { mutableStateOf(false) }
    var showExerciseSelectSheet by remember { mutableStateOf(false) }
    var showSetTypeSelector by remember { mutableStateOf<SetLog?>(null) }
    var showClusterDialogFor by remember { mutableStateOf<List<SetLog>?>(null) }
    var showActionMenuForLog by remember { mutableStateOf<WorkoutLog?>(null) }
    var showSupersetMenuForLog by remember { mutableStateOf<WorkoutLog?>(null) }

    val exercise = remember(uiState.availableExercises, log.exerciseId) {
        uiState.availableExercises.find { it.id == log.exerciseId }
    }

    val variantTitle = remember(exercise) {
        if (exercise != null && !exercise.isPrimaryVariant) {
            buildString {
                if (exercise.stance != Stance.STANDARD) append(exercise.stance.name.replace("_", " "))
                if ((exercise.implement != Implement.BARBELL && exercise.implement != Implement.OTHER) || exercise.specialtyBar != null) {
                    if (isNotEmpty()) append(" · ")
                    append(exercise.specialtyBar ?: exercise.implement.name.replace("_", " "))
                }
            }
        } else ""
    }

    var activeFieldEditor by remember { mutableStateOf<FieldEditor?>(null) }
    val focusManager = LocalFocusManager.current

    // Grouping sets for display: warmups first (matching Classic mode), with Rest-Pause / Cluster mini-sets grouped into 1 row
    val displayItems = remember(sets, uiState.currentUiMode) {
        buildFocusDisplayItems(sets, uiState.currentUiMode)
    }
    val focusPartition = remember(displayItems) {
        partitionFocusDisplayItems(displayItems)
    }
    var completedWarmupsExpanded by remember(log.id) { mutableStateOf(false) }
    var previousCompletedWarmupCount by remember(log.id) { mutableIntStateOf(focusPartition.completedWarmups.size) }
    LaunchedEffect(focusPartition.completedWarmups.size) {
        if (focusPartition.completedWarmups.size > previousCompletedWarmupCount) {
            completedWarmupsExpanded = false
            activeFieldEditor = null
        }
        previousCompletedWarmupCount = focusPartition.completedWarmups.size
    }

    // Active set for quick adjustments (matches visible set order)
    val orderedSets = remember(displayItems) {
        displayItems.flatMap { item ->
            when (item) {
                is SetLog -> listOf(item)
                is List<*> -> item.filterIsInstance<SetLog>()
                else -> emptyList()
            }
        }
    }
    val activeUncompletedSet = orderedSets.find { !it.isCompleted } ?: orderedSets.lastOrNull()

    Column(modifier = Modifier.fillMaxSize().imePadding()) {
        // High-Visibility Exercise Header
        FocusExerciseHeader(
            exerciseName = exercise?.name ?: log.exerciseName,
            currentIndex = safeIndex,
            totalExercises = uiState.logs.size,
            equipmentTag = exercise?.equipment?.firstOrNull(),
            variantTitle = variantTitle,
            onPreviousExercise = {
                if (safeIndex > 0) {
                    viewModel.setActiveExerciseLog(uiState.logs[safeIndex - 1].first.id)
                }
            },
            onNextExercise = {
                if (safeIndex < uiState.logs.lastIndex) {
                    viewModel.setActiveExerciseLog(uiState.logs[safeIndex + 1].first.id)
                }
            },
            onSelectExerciseClick = { showExerciseSelectSheet = true },
            onActionMenuClick = { showActionMenuForLog = log },
            modifier = Modifier.padding(horizontal = 16.dp, vertical = 6.dp)
        )

        // Main Scrollable Area
        Column(
            modifier = Modifier
                .weight(1f)
                .verticalScroll(rememberScrollState())
                .padding(horizontal = 16.dp, vertical = 8.dp)
        ) {
            // Timer & Codex Banner Row
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically
            ) {
                val timerText = if (uiState.isResting) {
                    val minutes = uiState.restTimeRemaining / 60
                    val seconds = uiState.restTimeRemaining % 60
                    "RESTING: %d:%02d".format(minutes, seconds)
                } else {
                    val minutes = uiState.defaultRestTime / 60
                    val seconds = uiState.defaultRestTime % 60
                    "REST TIMER: %d:%02d".format(minutes, seconds)
                }

                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    modifier = Modifier
                        .background(theme.surfaceRaised, RoundedCornerShape(16.dp))
                        .clickable { onRestTimerClick() }
                        .padding(horizontal = 12.dp, vertical = 6.dp)
                ) {
                    Icon(
                        Icons.Default.Timer,
                        contentDescription = null,
                        tint = if (uiState.isResting) MaterialTheme.colorScheme.primary else Color(0xFF007AFF),
                        modifier = Modifier.size(16.dp)
                    )
                    Spacer(modifier = Modifier.width(6.dp))
                    Text(
                        timerText,
                        color = if (uiState.isResting) MaterialTheme.colorScheme.primary else Color(0xFF007AFF),
                        fontSize = 12.sp,
                        fontWeight = FontWeight.Bold,
                        fontFamily = FontFamily.Monospace
                    )
                }

                Text(
                    "VIEW IN CODEX ↗",
                    color = MaterialTheme.colorScheme.primary.copy(alpha = 0.8f),
                    fontSize = 11.sp,
                    fontWeight = FontWeight.Bold,
                    fontFamily = FontFamily.Monospace,
                    modifier = Modifier.clickable { onViewInCodex(log.exerciseId) }
                )
            }

            Spacer(Modifier.height(10.dp))

            // Quick-Increment Toolbar
            FocusIncrementToolbar(
                onAdjustWeight = { delta ->
                    activeUncompletedSet?.let { s ->
                        val newW = (s.weight + delta).coerceAtLeast(0f)
                        viewModel.updateSet(s, weight = newW)
                    }
                },
                onAdjustReps = { delta ->
                    activeUncompletedSet?.let { s ->
                        val newR = (s.reps + delta).coerceAtLeast(0)
                        viewModel.updateSet(s, reps = newR)
                    }
                },
                modifier = Modifier.padding(bottom = 12.dp)
            )

            // Helper renderer for a single SetLog row in Focus Mode
            val renderFocusSetRow: @Composable (Int, SetLog) -> Unit = { displayIndex, s ->
                key(s.id) {
                    val prevTypeSets = previousSets.filter { it.type == s.type && it.clusterMiniSetIndex == null }
                    val workSetsOfType = sets.filter { it.type == s.type && it.clusterMiniSetIndex == null }
                    val setTypeIndex = workSetsOfType.indexOfFirst { it.id == s.id }
                    val prevWork = if (setTypeIndex >= 0) prevTypeSets.getOrNull(setTypeIndex) else null
                    val workPrevText = if (prevWork != null && prevWork.weight > 0) {
                        if (prevWork.reps > 0) "${prevWork.weight.toInt()} × ${prevWork.reps}" else "${prevWork.weight.toInt()}lbs"
                    } else "-"

                    val goalText = s.goalReps ?: s.prescribedReps?.let { "${it}r @ ${s.prescribedWeight?.toInt() ?: 0}lb" }

                    FocusSetLogRow(
                        setNumber = displayIndex + 1,
                        set = s,
                        previousData = workPrevText,
                        goalData = goalText,
                        previousWeight = prevWork?.weight,
                        previousReps = prevWork?.reps,
                        useCustomNumpad = uiState.useCustomNumpadInFocusMode,
                        onUpdateWeight = { viewModel.updateSet(s, weight = it) },
                        onUpdateReps = { viewModel.updateSet(s, reps = it) },
                        onCompleteToggle = { viewModel.updateSet(s, isCompleted = !s.isCompleted) },
                        onSetLabelClick = { showSetTypeSelector = s },
                        onRegisterWeightEditor = { editor -> activeFieldEditor = editor },
                        onRegisterRepsEditor = { editor -> activeFieldEditor = editor },
                        modifier = Modifier.padding(vertical = 4.dp)
                    )
                }
            }

            // Completed Warmup Sets (collapsed by default once completed to maximize working-set room)
            if (focusPartition.completedWarmups.isNotEmpty()) {
                FocusCompletedWarmupsBanner(
                    completedWarmups = focusPartition.completedWarmups.map { it.value },
                    expanded = completedWarmupsExpanded,
                    onToggle = { completedWarmupsExpanded = !completedWarmupsExpanded },
                    modifier = Modifier.padding(vertical = 4.dp)
                )
                AnimatedVisibility(
                    visible = completedWarmupsExpanded,
                    enter = expandVertically(),
                    exit = shrinkVertically()
                ) {
                    Column(modifier = Modifier.fillMaxWidth()) {
                        focusPartition.completedWarmups.forEach { (displayIndex, warmupSet) ->
                            renderFocusSetRow(displayIndex, warmupSet)
                        }
                    }
                }
            }

            // High-Visibility Set Cards List (remaining uncompleted warmups & working sets)
            focusPartition.remainingItems.forEach { (index, item) ->
                if (item is List<*>) {
                    @Suppress("UNCHECKED_CAST")
                    val clusterSets = item as List<SetLog>
                    val clusterKey = clusterSets.firstOrNull()?.workoutLogId ?: "cluster_$index"
                    key(clusterKey) {
                        val prevClusterSets = previousSets.filter { it.clusterMiniSetIndex != null }
                        val pState = uiState.progressionStates[log.exerciseId]
                        val prevW = prevClusterSets.firstOrNull()?.weight ?: pState?.weightAtBest
                        val prevR = if (prevClusterSets.isNotEmpty()) prevClusterSets.sumOf { it.reps } else (pState?.bestClusterReps ?: 0)
                        FocusClusterSetRow(
                            sets = clusterSets,
                            previousSets = prevClusterSets,
                            previousWeight = if (prevW != null && prevW > 0) prevW else null,
                            previousReps = if (prevR > 0) prevR else null,
                            useCustomNumpad = uiState.useCustomNumpadInFocusMode,
                            onUpdateWeight = { weight -> clusterSets.forEach { viewModel.updateSet(it, weight = weight) } },
                            onClick = { showClusterDialogFor = clusterSets },
                            onSetLabelClick = { showSetTypeSelector = clusterSets.first() },
                            onRegisterWeightEditor = { editor -> activeFieldEditor = editor },
                            modifier = Modifier.padding(vertical = 4.dp)
                        )
                    }
                } else if (item is SetLog) {
                    renderFocusSetRow(index, item)
                }
            }

            // Add Set & Add Exercise Buttons Row
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(vertical = 8.dp),
                horizontalArrangement = Arrangement.spacedBy(8.dp)
            ) {
                OutlinedButton(
                    onClick = {
                        val lastWeight = sets.lastOrNull()?.weight ?: 0f
                        val lastReps = sets.lastOrNull()?.reps ?: 0
                        viewModel.logSet(log, lastWeight, lastReps)
                    },
                    modifier = Modifier
                        .weight(1f)
                        .height(44.dp),
                    shape = RoundedCornerShape(8.dp),
                    border = BorderStroke(1.dp, MaterialTheme.colorScheme.primary.copy(alpha = 0.5f))
                ) {
                    Text(
                        "+ ADD SET",
                        color = MaterialTheme.colorScheme.primary,
                        fontWeight = FontWeight.Black,
                        fontFamily = FontFamily.Monospace,
                        fontSize = 12.sp
                    )
                }

                OutlinedButton(
                    onClick = {
                        exerciseToReplace = null
                        showExercisePicker = true
                    },
                    modifier = Modifier
                        .weight(1f)
                        .height(44.dp),
                    shape = RoundedCornerShape(8.dp),
                    border = BorderStroke(1.dp, MaterialTheme.colorScheme.primary.copy(alpha = 0.5f))
                ) {
                    Text(
                        "+ ADD EXERCISE",
                        color = MaterialTheme.colorScheme.primary,
                        fontWeight = FontWeight.Black,
                        fontFamily = FontFamily.Monospace,
                        fontSize = 12.sp
                    )
                }
            }

            Spacer(Modifier.height(12.dp))

            // Expand Cues & History Section
            Box(
                modifier = Modifier
                    .fillMaxWidth()
                    .border(1.dp, theme.hairline, RoundedCornerShape(8.dp))
                    .clickable { secondaryExpanded = !secondaryExpanded }
                    .padding(vertical = 10.dp),
                contentAlignment = Alignment.Center
            ) {
                Text(
                    text = if (secondaryExpanded) "COLLAPSE CUES ▴" else "EXPAND CUES & NOTES ▾",
                    color = MaterialTheme.colorScheme.primary,
                    fontSize = 11.sp,
                    fontFamily = FontFamily.Monospace,
                    fontWeight = FontWeight.Bold
                )
            }

            if (secondaryExpanded) {
                Spacer(Modifier.height(12.dp))
                Column(modifier = Modifier.padding(horizontal = 8.dp)) {
                    Text(
                        "PROTOCOL & FORM CUES",
                        color = theme.inkMuted,
                        fontSize = 11.sp,
                        fontWeight = FontWeight.Black,
                        fontFamily = FontFamily.Monospace
                    )
                    Spacer(Modifier.height(6.dp))
                    if (exercise?.cues?.isNotEmpty() == true) {
                        exercise.cues.forEach { cue ->
                            Text("• $cue", color = theme.ink, fontSize = 12.sp, fontFamily = FontFamily.Monospace)
                        }
                    } else {
                        Text("No specific cues recorded.", color = theme.inkMuted, fontSize = 12.sp, fontFamily = FontFamily.Monospace)
                    }
                }
            }

            Spacer(Modifier.height(80.dp))
        }

        // Custom Oversized Keypad (If Enabled)
        if (uiState.useCustomNumpadInFocusMode) {
            FocusCustomKeypad(
                onKeyPress = { digit ->
                    if (activeFieldEditor != null) {
                        val editor = activeFieldEditor!!
                        val currentVal = editor.getValue()
                        val currentStr = if (currentVal == "0" || currentVal == "0.0") "" else currentVal
                        val newStr = currentStr + digit
                        editor.onValueChange(newStr)
                    } else {
                        activeUncompletedSet?.let { s ->
                            val currentStr = if (s.weight % 1 == 0f) s.weight.toInt().toString() else s.weight.toString()
                            val newStr = (if (currentStr == "0") "" else currentStr) + digit
                            newStr.toFloatOrNull()?.let { w -> viewModel.updateSet(s, weight = w) }
                        }
                    }
                },
                onBackspace = {
                    if (activeFieldEditor != null) {
                        val editor = activeFieldEditor!!
                        val currentVal = editor.getValue()
                        val currentStr = if (currentVal == "0" || currentVal == "0.0") "" else currentVal
                        val newStr = if (currentStr.length > 1) currentStr.dropLast(1) else ""
                        editor.onValueChange(newStr)
                    } else {
                        activeUncompletedSet?.let { s ->
                            viewModel.updateSet(s, weight = 0f)
                        }
                    }
                },
                onNext = {
                    focusManager.moveFocus(FocusDirection.Next)
                },
                onCompleteSet = {
                    if (activeFieldEditor != null) {
                        activeFieldEditor?.onComplete?.invoke()
                    } else {
                        activeUncompletedSet?.let { s ->
                            viewModel.updateSet(s, isCompleted = true)
                            focusManager.moveFocus(FocusDirection.Next)
                        }
                    }
                }
            )
        }
    }

    // Exercise Selection Sheet
    if (showExerciseSelectSheet) {
        ModalBottomSheet(
            onDismissRequest = { showExerciseSelectSheet = false },
            containerColor = theme.canvas
        ) {
            Column(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(16.dp)
            ) {
                Text(
                    "WORKOUT EXERCISES",
                    color = MaterialTheme.colorScheme.primary,
                    fontSize = 16.sp,
                    fontWeight = FontWeight.Black,
                    letterSpacing = 2.sp,
                    modifier = Modifier.padding(bottom = 12.dp)
                )

                uiState.logs.forEachIndexed { idx, (l, s) ->
                    val isDone = s.isNotEmpty() && s.all { it.isCompleted }
                    Surface(
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(vertical = 4.dp)
                            .clickable {
                                viewModel.setActiveExerciseLog(l.id)
                                showExerciseSelectSheet = false
                            },
                        color = if (idx == safeIndex) MaterialTheme.colorScheme.primary.copy(alpha = 0.2f) else theme.surfaceRaised,
                        shape = RoundedCornerShape(8.dp),
                        border = BorderStroke(1.dp, if (idx == safeIndex) MaterialTheme.colorScheme.primary else theme.hairline)
                    ) {
                        Row(
                            modifier = Modifier.padding(14.dp),
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.SpaceBetween
                        ) {
                            Text(
                                text = "${idx + 1}. ${l.exerciseName.uppercase()}",
                                color = if (idx == safeIndex) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.onSurface,
                                fontWeight = FontWeight.Bold,
                                fontSize = 14.sp
                            )
                            if (isDone) {
                                Text("✓ COMPLETE", color = if (theme.mode == VisualMode.STEVE) Color(0xFF1B5E20) else if (theme.mode == VisualMode.PILOT) theme.accent else Color(0xFF00FF9C), fontSize = 11.sp, fontWeight = FontWeight.Black)
                            } else {
                                Text("${s.count { it.isCompleted }}/${s.size} SETS", color = theme.inkMuted, fontSize = 11.sp)
                            }
                        }
                    }
                }

                Button(
                    onClick = {
                        showExerciseSelectSheet = false
                        exerciseToReplace = null
                        showExercisePicker = true
                    },
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(top = 16.dp)
                        .height(44.dp),
                    colors = ButtonDefaults.buttonColors(containerColor = MaterialTheme.colorScheme.primary)
                ) {
                    Text("+ ADD EXERCISE", color = theme.canvas, fontWeight = FontWeight.Black, fontSize = 12.sp)
                }

                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(top = 8.dp),
                    horizontalArrangement = Arrangement.spacedBy(8.dp)
                ) {
                    OutlinedButton(
                        onClick = {
                            showExerciseSelectSheet = false
                            showAugmentPicker = true
                        },
                        modifier = Modifier
                            .weight(1f)
                            .height(44.dp),
                        border = BorderStroke(1.dp, MaterialTheme.colorScheme.primary)
                    ) {
                        Text("⚡ AUGMENT", color = MaterialTheme.colorScheme.primary, fontWeight = FontWeight.Black, fontSize = 12.sp)
                    }

                    OutlinedButton(
                        onClick = {
                            showExerciseSelectSheet = false
                            viewModel.startReordering()
                        },
                        modifier = Modifier
                            .weight(1f)
                            .height(44.dp),
                        border = BorderStroke(1.dp, MaterialTheme.colorScheme.primary)
                    ) {
                        Text("⇅ REORDER", color = MaterialTheme.colorScheme.primary, fontWeight = FontWeight.Black, fontSize = 12.sp)
                    }
                }
            }
        }
    }

    if (showClusterDialogFor != null) {
        val currentSets = uiState.logs.find { it.first.id == log.id }?.second ?: showClusterDialogFor!!
        val clusterSetsInLog = currentSets.filter { it.clusterMiniSetIndex != null }
        ClusterLoggingDialog(
            sets = if (clusterSetsInLog.isNotEmpty()) clusterSetsInLog else showClusterDialogFor!!,
            previousSets = previousSets.filter { it.clusterMiniSetIndex != null },
            uiState = uiState,
            viewModel = viewModel,
            onDismiss = { showClusterDialogFor = null }
        )
    }

    if (showSetTypeSelector != null) {
        SetTypeSelectorBottomSheet(
            onTypeSelected = { type ->
                viewModel.updateSet(showSetTypeSelector!!, type = type)
                showSetTypeSelector = null
            },
            onRemoveSet = {
                viewModel.removeSet(showSetTypeSelector!!)
                showSetTypeSelector = null
            },
            onDismiss = { showSetTypeSelector = null }
        )
    }

    if (showActionMenuForLog != null) {
        val isMandatoryGoal = uiState.session?.protocol == WorkoutProtocol.CYBER_CRAPP
        WorkoutExerciseActionMenu(
            workoutLog = showActionMenuForLog!!,
            isMandatoryGoal = isMandatoryGoal,
            onReorder = {
                viewModel.startReordering()
                showActionMenuForLog = null
            },
            onReplace = {
                exerciseToReplace = showActionMenuForLog
                showExercisePicker = true
                showActionMenuForLog = null
            },
            onSubstitute = {
                viewModel.startSubstitution(showActionMenuForLog!!.exerciseId)
                showActionMenuForLog = null
            },
            onAddSuperset = {
                showSupersetMenuForLog = showActionMenuForLog
                showActionMenuForLog = null
            },
            onToggleGoalReps = {
                viewModel.toggleGoalReps(showActionMenuForLog!!)
                showActionMenuForLog = null
            },
            onRemove = {
                viewModel.removeWorkoutLog(showActionMenuForLog!!)
                showActionMenuForLog = null
            },
            onDismiss = { showActionMenuForLog = null }
        )
    }

    if (showSupersetMenuForLog != null) {
        SupersetSelectionMenu(
            sourceLog = showSupersetMenuForLog!!,
            allLogs = uiState.logs.map { it.first },
            onLogSelected = { targetLog: WorkoutLog ->
                viewModel.createSuperset(showSupersetMenuForLog!!, targetLog)
                showSupersetMenuForLog = null
            },
            onDismiss = { showSupersetMenuForLog = null }
        )
    }
    }

    if (showExercisePicker) {
        Dialog(onDismissRequest = { showExercisePicker = false }) {
            Surface(
                modifier = Modifier.fillMaxSize(),
                color = MaterialTheme.colorScheme.onPrimary
            ) {
                ExercisePicker(
                    uiState = uiState,
                    families = exerciseFamilies,
                    onSearchChange = { viewModel.updateExerciseSearch(it) },
                    onDetailClick = { viewModel.showExerciseDetail(it) },
                    onSelect = { selectedExercise ->
                        if (exerciseToReplace != null) {
                            viewModel.replaceWorkoutLog(exerciseToReplace!!, selectedExercise)
                            exerciseToReplace = null
                        } else {
                            pendingTargetIndex = uiState.logs.size
                            viewModel.selectExercise(selectedExercise)
                        }
                        showExercisePicker = false
                    },
                    onSelectFamily = { viewModel.selectFamilyInPicker(it) },
                    onToggleShowAll = { viewModel.toggleShowAllVariants(it) },
                    onSaveCustomExercise = { name, muscle, equip, desc ->
                        viewModel.saveCustomExercise(name, muscle, equip, desc)
                    },
                    onDismiss = {
                        showExercisePicker = false
                        exerciseToReplace = null
                    }
                )
            }
        }
    }

    if (showAugmentPicker) {
        Dialog(onDismissRequest = { showAugmentPicker = false }) {
            Surface(
                modifier = Modifier.fillMaxSize(),
                color = MaterialTheme.colorScheme.onPrimary
            ) {
                AugmentPicker(
                    myAugments = uiState.augments,
                    libraryAugments = uiState.exploreAugments,
                    onSelect = { augment ->
                        pendingTargetIndex = uiState.logs.size
                        viewModel.injectAugment(augment)
                        showAugmentPicker = false
                    },
                    onDismiss = { showAugmentPicker = false }
                )
            }
        }
    }
}

@Composable
fun PostWorkoutCheckInDialog(
    onFinish: (Int, Int) -> Unit,
    onCancel: () -> Unit,
    linkedDirectiveTitle: String? = null,
    linkedDirectiveId: String? = null,
    onNavigateToDirective: ((String) -> Unit)? = null
) {
    val theme = LocalNeonTheme.current
    var rpe by remember { mutableFloatStateOf(7f) }
    var jointHealth by remember { mutableFloatStateOf(1f) }

    Dialog(onDismissRequest = onCancel) {
        Surface(
            modifier = Modifier.fillMaxWidth().padding(16.dp),
            color = MaterialTheme.colorScheme.background,
            shape = RoundedCornerShape(16.dp),
            border = BorderStroke(1.dp, MaterialTheme.colorScheme.primary.copy(alpha = 0.5f))
        ) {
            Column(modifier = Modifier.padding(24.dp)) {
                Text(
                    "INTENSITY & WELLNESS",
                    color = MaterialTheme.colorScheme.primary,
                    fontSize = 18.sp,
                    fontWeight = FontWeight.Black,
                    letterSpacing = 2.sp
                )
                
                Spacer(Modifier.height(24.dp))

                Text("SESSION RPE: ${rpe.toInt()}", color = MaterialTheme.colorScheme.onSurface, fontWeight = FontWeight.Bold)
                Text(
                    when (rpe.toInt()) {
                        in 1..4 -> "CAKE (1–4) · Light recovery work."
                        in 5..7 -> "WORK (5–7) · Moderate training effort."
                        else -> "GRIND (8–10) · Hard to max effort intensity."
                    },
                    color = theme.inkMuted,
                    fontSize = 12.sp
                )
                Slider(
                    value = rpe,
                    onValueChange = { rpe = it },
                    valueRange = 1f..10f,
                    steps = 8,
                    colors = SliderDefaults.colors(thumbColor = MaterialTheme.colorScheme.primary, activeTrackColor = MaterialTheme.colorScheme.primary)
                )

                Spacer(Modifier.height(24.dp))

                Text("JOINT PAIN: ${jointHealth.toInt()}", color = MaterialTheme.colorScheme.onSurface, fontWeight = FontWeight.Bold)
                Text(
                    when {
                        jointHealth < 2 -> "Pain-free / Feeling strong."
                        jointHealth < 3 -> "Mild stiffness or fatigue."
                        jointHealth < 4 -> "Significant aches. Use caution."
                        else -> "Sharp pain. Immediate recovery needed."
                    },
                    color = theme.inkMuted,
                    fontSize = 12.sp
                )
                Slider(
                    value = jointHealth,
                    onValueChange = { jointHealth = it },
                    valueRange = 1f..5f,
                    steps = 3,
                    colors = SliderDefaults.colors(thumbColor = Color(0xFFFF006E), activeTrackColor = Color(0xFFFF006E))
                )

                Spacer(Modifier.height(32.dp))

                Button(
                    onClick = { onFinish(rpe.toInt(), jointHealth.toInt()) },
                    modifier = Modifier.fillMaxWidth().height(56.dp),
                    colors = ButtonDefaults.buttonColors(containerColor = MaterialTheme.colorScheme.primary),
                    shape = RoundedCornerShape(12.dp)
                ) {
                    Text("FINISH & LOG BIOMETRICS", color = MaterialTheme.colorScheme.onPrimary, fontWeight = FontWeight.Black)
                }

                if (linkedDirectiveTitle != null && linkedDirectiveId != null && onNavigateToDirective != null) {
                    Spacer(Modifier.height(12.dp))
                    OutlinedButton(
                        onClick = {
                            onFinish(rpe.toInt(), jointHealth.toInt())
                            onNavigateToDirective(linkedDirectiveId)
                        },
                        modifier = Modifier.fillMaxWidth().height(48.dp),
                        border = BorderStroke(1.dp, MaterialTheme.colorScheme.primary),
                        shape = RoundedCornerShape(12.dp)
                    ) {
                        Text(
                            "⚡ BACK TO [$linkedDirectiveTitle]",
                            color = MaterialTheme.colorScheme.primary,
                            fontWeight = FontWeight.Bold,
                            fontSize = 12.sp,
                            fontFamily = FontFamily.Monospace
                        )
                    }
                }
            }
        }
    }
}

@Composable
fun ActiveWorkoutHeader(
    duration: String,
    zoomLevel: Float,
    onBack: () -> Unit,
    onFinish: () -> Unit,
    isPaused: Boolean,
    onPauseToggle: () -> Unit,
    onDurationClick: () -> Unit,
    onDiscard: () -> Unit,
    onViewInCodex: () -> Unit = {},
    protocol: WorkoutProtocol? = null,
    dayType: ProtocolDayType? = null,
    isDeload: Boolean = false,
    layoutMode: WorkoutLayoutMode = WorkoutLayoutMode.CLASSIC,
    onToggleLayoutMode: (() -> Unit)? = null
) {
    val theme = LocalNeonTheme.current
    var showDiscardDialog by remember { mutableStateOf(false) }

    if (showDiscardDialog) {
        AlertDialog(
            onDismissRequest = { showDiscardDialog = false },
            title = { Text("Discard Workout?") },
            text = { Text("Are you sure you want to discard this workout? All progress will be lost.") },
            confirmButton = {
                TextButton(onClick = {
                    onDiscard()
                    showDiscardDialog = false
                }) {
                    Text("Discard", color = Color.Red)
                }
            },
            dismissButton = {
                TextButton(onClick = { showDiscardDialog = false }) {
                    Text("Cancel")
                }
            },
            containerColor = theme.surfaceRaised,
            titleContentColor = MaterialTheme.colorScheme.onSurface,
            textContentColor = theme.inkMuted
        )
    }

    val zoom = zoomLevel
    val hPadding = if (zoom >= 1.75f) 8.dp else 16.dp
    
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .statusBarsPadding()
            .padding(horizontal = hPadding, vertical = 8.dp),
        horizontalArrangement = Arrangement.SpaceBetween,
        verticalAlignment = Alignment.CenterVertically
    ) {
        Row(
            verticalAlignment = Alignment.CenterVertically,
            modifier = Modifier.weight(1f, fill = false)
        ) {
            Row(
                verticalAlignment = Alignment.CenterVertically,
                modifier = Modifier
                    .weight(1f, fill = false)
                    .clickable { onBack() }
            ) {
                Icon(Icons.Default.KeyboardArrowDown, contentDescription = "Back", tint = MaterialTheme.colorScheme.onSurface)
                if (zoom < 1.25f) {
                    Spacer(modifier = Modifier.width(4.dp))
                    Text(
                        if (zoom <= 0.8f) "ASCENT NEURAL LINK" else if (protocol != null) {
                            if (protocol == WorkoutProtocol.DUP) "UNDULATION" else protocol.displayName
                        } else "Log Workout", 
                        color = MaterialTheme.colorScheme.onSurface, 
                        fontSize = 16.sp, 
                        fontWeight = FontWeight.Black,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis
                    )
                    if (dayType != null && zoom < 1.0f) {
                        Text(
                            dayType.name,
                            color = MaterialTheme.colorScheme.primary,
                            fontSize = 10.sp,
                            fontWeight = FontWeight.Bold,
                            modifier = Modifier.padding(start = 6.dp),
                            maxLines = 1
                        )
                    }
                    if (isDeload && zoom < 1.25f) {
                        Surface(
                            color = Color(0xFFFFB703).copy(alpha = 0.2f),
                            shape = RoundedCornerShape(4.dp),
                            border = BorderStroke(1.dp, Color(0xFFFFB703)),
                            modifier = Modifier.padding(start = 6.dp)
                        ) {
                            Text(
                                "DELOAD",
                                color = Color(0xFFFFB703),
                                fontSize = 10.sp,
                                fontWeight = FontWeight.Bold,
                                modifier = Modifier.padding(horizontal = 6.dp, vertical = 2.dp)
                            )
                        }
                    }
                }
            }
            if (onToggleLayoutMode != null) {
                Surface(
                    color = theme.surfaceRaised,
                    shape = RoundedCornerShape(4.dp),
                    border = BorderStroke(1.dp, MaterialTheme.colorScheme.primary.copy(alpha = 0.5f)),
                    modifier = Modifier
                        .padding(start = 6.dp)
                        .clickable { onToggleLayoutMode() }
                ) {
                    Text(
                        text = if (layoutMode == WorkoutLayoutMode.FOCUS) "FOCUS" else "CLASSIC",
                        color = MaterialTheme.colorScheme.primary,
                        fontSize = 10.sp,
                        fontWeight = FontWeight.Bold,
                        fontFamily = FontFamily.Monospace,
                        modifier = Modifier.padding(horizontal = 6.dp, vertical = 3.dp)
                    )
                }
            }
        }
        
        Row(verticalAlignment = Alignment.CenterVertically) {
            val iconSize = if (zoom >= 1.5f) 18.dp else 20.dp
            
            if (zoom < 1.25f) {
                IconButton(onClick = onViewInCodex, modifier = Modifier.size(32.dp)) {
                    Icon(Icons.Default.History, contentDescription = "View In Archive", tint = MaterialTheme.colorScheme.primary, modifier = Modifier.size(iconSize))
                }
            }

            if (zoom < 1.75f) {
                IconButton(onClick = { showDiscardDialog = true }, modifier = Modifier.size(32.dp)) {
                    Icon(Icons.Default.Delete, contentDescription = "Discard", tint = Color.Red.copy(alpha = 0.7f), modifier = Modifier.size(iconSize))
                }
            }
            
            IconButton(onClick = onPauseToggle, modifier = Modifier.size(32.dp)) {
                Icon(
                    if (isPaused) Icons.Default.PlayArrow else Icons.Default.Pause,
                    contentDescription = if (isPaused) "Resume" else "Pause",
                    tint = MaterialTheme.colorScheme.onSurface,
                    modifier = Modifier.size(iconSize)
                )
            }

            Spacer(modifier = Modifier.width(if (zoom >= 1.5f) 2.dp else 4.dp))
            Text(
                duration, 
                color = MaterialTheme.colorScheme.onSurface, 
                fontSize = if (zoom >= 1.5f) 14.sp else 16.sp, 
                fontWeight = FontWeight.Black,
                fontFamily = FontFamily.Monospace,
                maxLines = 1,
                softWrap = false,
                modifier = Modifier.clickable { onDurationClick() }
            )
            
            val buttonWidth = if (zoom >= 1.75f) 56.dp else 72.dp
            val buttonText = if (zoom >= 1.75f) "OK" else "Finish"
            val isSteve = theme.mode == VisualMode.STEVE
            val finishContainer = if (isSteve) theme.ink else Color(0xFF007AFF)
            val finishTextColor = if (isSteve) theme.canvas else MaterialTheme.colorScheme.onSurface
            
            Spacer(modifier = Modifier.width(if (zoom >= 1.5f) 4.dp else 8.dp))
            Button(
                onClick = onFinish,
                colors = ButtonDefaults.buttonColors(containerColor = finishContainer),
                shape = RoundedCornerShape(6.dp),
                contentPadding = PaddingValues(horizontal = if (zoom >= 1.5f) 6.dp else 10.dp, vertical = 0.dp),
                modifier = Modifier
                    .height(30.dp)
                    .defaultMinSize(minWidth = 1.dp, minHeight = 1.dp)
                    .widthIn(min = buttonWidth)
            ) {
                Text(
                    buttonText,
                    color = finishTextColor,
                    fontWeight = FontWeight.Bold,
                    fontSize = if (zoom >= 1.5f) 12.sp else 13.sp,
                    maxLines = 1,
                    softWrap = false
                )
            }
        }
    }
}

@Composable
fun FocusStatusChip(uiState: WorkoutUiState, viewModel: WorkoutViewModel) {
    val theme = LocalNeonTheme.current
    var expanded by remember { mutableStateOf(false) }
    val durationMinutes = uiState.workoutDurationSeconds / 60
    val totalVolume = remember(uiState.logs) {
        uiState.logs.sumOf { (_, sets) -> sets.sumOf { (it.weight * it.reps).toDouble() } }.toInt()
    }
    val completedSets = remember(uiState.logs) {
        uiState.logs.sumOf { (_, sets) -> sets.count { it.isCompleted } }
    }
    val totalSets = remember(uiState.logs) {
        uiState.logs.sumOf { it.second.size }
    }

    Column(modifier = Modifier.fillMaxWidth().padding(horizontal = 16.dp, vertical = 2.dp)) {
        Surface(
            modifier = Modifier
                .fillMaxWidth()
                .clickable { expanded = !expanded },
            color = theme.surfaceRaised,
            shape = RoundedCornerShape(20.dp),
            border = BorderStroke(1.dp, MaterialTheme.colorScheme.primary.copy(alpha = 0.3f))
        ) {
            Row(
                modifier = Modifier.padding(horizontal = 12.dp, vertical = 6.dp),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically
            ) {
                Text(
                    text = "⏱ $durationMinutes MIN   •   ⚡ %,d LBS   •   ✓ $completedSets/$totalSets SETS".format(totalVolume),
                    color = MaterialTheme.colorScheme.primary,
                    fontSize = 11.sp,
                    fontWeight = FontWeight.Bold,
                    fontFamily = FontFamily.Monospace
                )
                Text(
                    text = if (expanded) "▲" else "▼",
                    color = theme.inkMuted,
                    fontSize = 10.sp
                )
            }
        }

        if (expanded) {
            Spacer(Modifier.height(4.dp))
            WorkoutSummaryBar(uiState, viewModel)
        }
    }
}

@Composable
fun WorkoutSummaryBar(uiState: WorkoutUiState, viewModel: WorkoutViewModel, onToggleSomatotype: () -> Unit = {}) {
    val theme = LocalNeonTheme.current
    val totalVolume = remember(uiState.logs) {
        uiState.logs.sumOf { (_, sets) -> 
            sets.sumOf { (it.weight * it.reps).toDouble() }
        }.toInt()
    }
    val totalSets = remember(uiState.logs) {
        uiState.logs.sumOf { it.second.size }
    }
    val durationMinutes = uiState.workoutDurationSeconds / 60

    val zoom = uiState.zoomLevel
    val hPadding = if (zoom >= 1.75f) 8.dp else 16.dp

    Row(
        modifier = Modifier
            .fillMaxWidth()
            .padding(horizontal = hPadding, vertical = 8.dp),
        horizontalArrangement = Arrangement.SpaceBetween,
        verticalAlignment = Alignment.CenterVertically
    ) {
        val blastWeek = viewModel.getBlastWeek()
        if (blastWeek != null && zoom < 1.75f) {
            SummaryStat("Blast", "Wk $blastWeek", MaterialTheme.colorScheme.primary)
        }
        SummaryStat("Duration", "${durationMinutes}m", Color(0xFF007AFF))
        SummaryStat("Volume", "%,d".format(totalVolume), MaterialTheme.colorScheme.onSurface)
        
        if (zoom < 1.5f) {
            SummaryStat("Sets", "$totalSets", MaterialTheme.colorScheme.onSurface)
        }
        
        if (zoom <= 0.8f) {
            val status = uiState.recoveryScore?.status?.name ?: "READY"
            SummaryStat("Status", status, MaterialTheme.colorScheme.primary)
        }

        IconButton(onClick = onToggleSomatotype) {
            Icon(
                Icons.Default.SettingsInputComponent, 
                contentDescription = "Toggle Somatotype Influence", 
                tint = if (uiState.useSomatotypeInfluence) MaterialTheme.colorScheme.primary else theme.inkMuted,
                modifier = Modifier.size(if (zoom >= 1.75f) 16.dp else 20.dp)
            )
        }
    }
}

@Composable
fun SomatotypeBadge(text: String, somatotype: Somatotype?) {
    val color = when (somatotype) {
        Somatotype.ECTOMORPH -> Color(0xFF00CCFF)
        Somatotype.ENDOMORPH -> Color(0xFFFF006E)
        else -> MaterialTheme.colorScheme.primary
    }
    
    Box(
        modifier = Modifier
            .fillMaxWidth()
            .padding(horizontal = 16.dp, vertical = 4.dp)
            .background(color.copy(alpha = 0.1f), RoundedCornerShape(4.dp))
            .border(0.5.dp, color.copy(alpha = 0.5f), RoundedCornerShape(4.dp))
            .padding(vertical = 4.dp, horizontal = 8.dp),
        contentAlignment = Alignment.Center
    ) {
        Text(
            text.uppercase(),
            color = color,
            fontSize = 10.sp,
            fontWeight = FontWeight.Black,
            letterSpacing = 1.sp
        )

    }
}

@Composable
fun SummaryStat(label: String, value: String, valueColor: Color) {
    val theme = LocalNeonTheme.current
    Column {
        Text(label, color = theme.inkMuted, fontSize = 10.sp, fontWeight = FontWeight.Bold)
        Text(value, color = valueColor, fontSize = 14.sp, fontWeight = FontWeight.Black)
    }
}

@Composable
fun WorkoutIntakeScreen(
    uiState: WorkoutUiState,
    onBack: () -> Unit,
    onShowArchive: () -> Unit,
    onStartProtocol: (WorkoutProtocol, Boolean) -> Unit,
    onStartEmptyWorkout: () -> Unit = { onStartProtocol(WorkoutProtocol.GENERAL, false) },
    onStartRoutine: (WorkoutRoutine, Boolean) -> Unit,
    onStartSoloActivation: (AugmentActivation) -> Unit,
    onActivateAugment: (WorkoutAugment) -> Unit,
    onAugmentDossier: (WorkoutAugment) -> Unit,
    onCreateRoutine: () -> Unit,
    onCreateAugment: () -> Unit,
    onRoutineActionClick: (WorkoutRoutine) -> Unit,
    onAugmentActionClick: (WorkoutAugment) -> Unit,
    onExplore: () -> Unit,
    onAddAugment: (WorkoutAugment) -> Unit,
    onAddRoutine: (WorkoutRoutine) -> Unit,
    onDeactivateProtocol: () -> Unit,
    onShowSettings: () -> Unit,
    onStartDeload: () -> Unit = {},
    onEndDeloadEarly: () -> Unit = {}
) {
    val theme = LocalNeonTheme.current
    var isRoutinesExpanded by remember { mutableStateOf(true) }
    var isAugmentsExpanded by remember { mutableStateOf(true) }

    Column(
        modifier = Modifier
            .fillMaxSize()
            .statusBarsPadding()
            .padding(horizontal = 16.dp)
            .verticalScroll(rememberScrollState())
    ) {
        // Header
        Row(
            modifier = Modifier.fillMaxWidth().padding(top = 16.dp),
            horizontalArrangement = Arrangement.SpaceBetween,
            verticalAlignment = Alignment.CenterVertically
        ) {
            Row(
                verticalAlignment = Alignment.CenterVertically
            ) {
                IconButton(onClick = onBack) {
                    Icon(Icons.AutoMirrored.Filled.ArrowBack, contentDescription = "Back", tint = MaterialTheme.colorScheme.onSurface)
                }
                Text(
                    "WORKOUT",
                    color = MaterialTheme.colorScheme.onSurface,
                    fontSize = 24.sp,
                    fontWeight = FontWeight.Black,
                    letterSpacing = 2.sp
                )
            }
            Row {
                IconButton(onClick = onShowSettings) {
                    Icon(
                        Icons.Default.Settings,
                        contentDescription = "Settings",
                        tint = MaterialTheme.colorScheme.onSurface,
                        modifier = Modifier.size(24.dp)
                    )
                }
                IconButton(onClick = onShowArchive) {
                    Icon(
                        Icons.AutoMirrored.Filled.TrendingUp,
                        contentDescription = "Archive",
                        tint = MaterialTheme.colorScheme.primary,
                        modifier = Modifier.size(24.dp)
                    )
                }
                IconButton(onClick = { /* Refresh logic */ }) {
                    Icon(
                        Icons.Default.Refresh,
                        contentDescription = "Sync",
                        tint = MaterialTheme.colorScheme.onSurface,
                        modifier = Modifier.size(24.dp)
                    )
                }
            }
        }

        Spacer(modifier = Modifier.height(20.dp))

        uiState.userProfile?.activeProtocol?.let { protocol ->
            ActiveProtocolCard(
                protocol = protocol,
                activeDeloadWindow = uiState.activeDeloadWindow,
                onDeactivate = onDeactivateProtocol,
                onStartDeload = onStartDeload,
                onEndDeloadEarly = onEndDeloadEarly
            )
            Spacer(modifier = Modifier.height(24.dp))
        }

        // OPS HUB: SUB-PROTOCOLS HORIZONTAL RAIL (Live Activations)
        val liveActivations = uiState.augmentActivations.filter { it.status == AugmentActivationStatus.ACTIVE }
        if (liveActivations.isNotEmpty()) {
            SubProtocolsHubRail(
                activations = liveActivations,
                allAugments = uiState.augments + uiState.exploreAugments,
                onLaunchSolo = onStartSoloActivation,
                onDossierClick = onAugmentDossier
            )
            Spacer(modifier = Modifier.height(24.dp))
        }

        // NEXT MISSION SEQUENCER
        uiState.nextSequencedRoutine?.let { routine ->
            NextMissionCard(
                routine = routine,
                onStart = { onStartRoutine(routine, false) }
            )
            Spacer(modifier = Modifier.height(24.dp))
        }

        // RECOVERY BRAIN DASHBOARD
        uiState.recoveryScore?.let { score ->
            RecoveryScoreCard(
                score = score, 
                onStartDeload = {
                    val activeRoutine = uiState.routines.find { it.protocol == uiState.userProfile?.activeProtocol }
                    if (activeRoutine != null) {
                        onStartRoutine(activeRoutine, true)
                    } else {
                        onStartProtocol(uiState.userProfile?.activeProtocol ?: WorkoutProtocol.GENERAL, true)
                    }
                }
            )
            Spacer(modifier = Modifier.height(24.dp))
        }

        // Start Empty Workout Button
        Button(
            onClick = onStartEmptyWorkout,
            modifier = Modifier
                .fillMaxWidth()
                .height(56.dp),
            colors = ButtonDefaults.buttonColors(containerColor = theme.surfaceRaised),
            shape = RoundedCornerShape(8.dp)
        ) {
            Row(verticalAlignment = Alignment.CenterVertically) {
                Icon(Icons.Default.Add, contentDescription = null, tint = theme.ink)
                Spacer(modifier = Modifier.width(8.dp))
                Text("Start Empty Workout", color = theme.ink, fontSize = 16.sp, fontWeight = FontWeight.Medium)
            }
        }

        Spacer(modifier = Modifier.height(32.dp))

        // Routines Header
        Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.SpaceBetween,
            verticalAlignment = Alignment.CenterVertically
        ) {
            Text(
                "Routines",
                color = MaterialTheme.colorScheme.onSurface,
                fontSize = 20.sp,
                fontWeight = FontWeight.Bold
            )
            IconButton(onClick = onCreateRoutine) {
                Icon(
                    Icons.Default.AddBox,
                    contentDescription = "New Routine",
                    tint = MaterialTheme.colorScheme.onSurface,
                    modifier = Modifier.size(24.dp)
                )
            }
        }

        Spacer(modifier = Modifier.height(12.dp))

        // New Routine, New Augment & Explore Buttons
        Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            IntakeActionButton(
                icon = Icons.AutoMirrored.Filled.Assignment,
                label = "New Routine",
                modifier = Modifier.weight(1f),
                onClick = onCreateRoutine
            )
            IntakeActionButton(
                icon = Icons.Default.Bolt,
                label = "New Augment",
                modifier = Modifier.weight(1f),
                onClick = onCreateAugment
            )
            IntakeActionButton(
                icon = Icons.Default.Search,
                label = "Explore",
                modifier = Modifier.weight(1f),
                onClick = onExplore
            )
        }

        Spacer(modifier = Modifier.height(24.dp))

        // My Routines List Toggle
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .clickable { isRoutinesExpanded = !isRoutinesExpanded }
                .padding(vertical = 8.dp),
            verticalAlignment = Alignment.CenterVertically
        ) {
            Icon(
                if (isRoutinesExpanded) Icons.Default.ArrowDropDown else Icons.AutoMirrored.Filled.ArrowRight,
                contentDescription = null,
                tint = theme.inkMuted,
                modifier = Modifier.size(20.dp)
            )
            Text(
                "My Routines (${uiState.routines.size})",
                color = theme.inkMuted,
                fontSize = 14.sp,
                fontWeight = FontWeight.SemiBold
            )
        }

        if (isRoutinesExpanded) {
            Spacer(modifier = Modifier.height(8.dp))
            
            uiState.routines.forEach { routine ->
                RoutineCard(
                    routine = routine, 
                    onStart = { onStartRoutine(routine, false) },
                    onActionClick = { onRoutineActionClick(routine) }
                )
                Spacer(modifier = Modifier.height(12.dp))
            }
        }

        Spacer(modifier = Modifier.height(16.dp))

        // Augments List Toggle
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .clickable { isAugmentsExpanded = !isAugmentsExpanded }
                .padding(vertical = 8.dp),
            verticalAlignment = Alignment.CenterVertically
        ) {
            Icon(
                if (isAugmentsExpanded) Icons.Default.ArrowDropDown else Icons.AutoMirrored.Filled.ArrowRight,
                contentDescription = null,
                tint = theme.inkMuted,
                modifier = Modifier.size(20.dp)
            )
            Text(
                "Sub Protocols / Augments (${uiState.augments.size})",
                color = theme.inkMuted,
                fontSize = 14.sp,
                fontWeight = FontWeight.SemiBold
            )
        }

        if (isAugmentsExpanded) {
            Spacer(modifier = Modifier.height(8.dp))
            uiState.augments.forEach { augment ->
                val activation = uiState.augmentActivations.find { it.augmentId == augment.id }
                AugmentCard(
                    augment = augment,
                    activation = activation,
                    onCardClick = { onAugmentDossier(augment) },
                    onActivate = { onActivateAugment(augment) },
                    onLaunchSolo = { 
                        if (activation != null) onStartSoloActivation(activation)
                    },
                    onActionClick = { onAugmentActionClick(augment) }
                )
                Spacer(modifier = Modifier.height(12.dp))
            }
        }
        
        Spacer(modifier = Modifier.height(100.dp))

    }
}

@Composable
fun NextMissionCard(routine: WorkoutRoutine, onStart: () -> Unit) {
    val theme = LocalNeonTheme.current
    Surface(
        modifier = Modifier.fillMaxWidth().clickable { onStart() },
        color = MaterialTheme.colorScheme.primary.copy(alpha = 0.05f),
        shape = RoundedCornerShape(16.dp),
        border = BorderStroke(1.dp, MaterialTheme.colorScheme.primary.copy(alpha = 0.5f))
    ) {
        Row(
            modifier = Modifier.padding(20.dp),
            verticalAlignment = Alignment.CenterVertically
        ) {
            Box(
                modifier = Modifier.size(48.dp).background(MaterialTheme.colorScheme.primary.copy(alpha = 0.1f), CircleShape),
                contentAlignment = Alignment.Center
            ) {
                Icon(Icons.Default.PlayArrow, contentDescription = null, tint = MaterialTheme.colorScheme.primary)
            }
            
            Spacer(Modifier.width(20.dp))
            
            Column(modifier = Modifier.weight(1f)) {
                Text(
                    "NEXT MISSION",
                    color = MaterialTheme.colorScheme.primary,
                    fontSize = 10.sp,
                    fontWeight = FontWeight.Black,
                    letterSpacing = 2.sp
                )
                Text(
                    routine.name,
                    color = MaterialTheme.colorScheme.onSurface,
                    fontSize = 20.sp,
                    fontWeight = FontWeight.Black
                )
                Text(
                    routine.exercises.take(3).joinToString(", ") { it.exercise.name } + if (routine.exercises.size > 3) "..." else "",
                    color = theme.inkMuted,
                    fontSize = 12.sp,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis
                )
            }
            
            Icon(Icons.AutoMirrored.Filled.ArrowForward, contentDescription = null, tint = MaterialTheme.colorScheme.primary)
        }
    }
}

@Composable
fun SequenceOverrideDialog(
    routine: WorkoutRoutine,
    onConfirm: (Boolean) -> Unit,
    onDismiss: () -> Unit
) {
    val theme = LocalNeonTheme.current
    AlertDialog(
        onDismissRequest = onDismiss,
        containerColor = theme.surfaceRaised,
        title = { 
            Text(
                "OFF-MISSION DETECTED", 
                color = Color(0xFFFF006E), 
                fontWeight = FontWeight.Black,
                letterSpacing = 2.sp,
                fontSize = 18.sp
            ) 
        },
        text = {
            Column {
                Text(
                    "You've selected ${routine.name}, but a different routine was due in your rotation.",
                    color = MaterialTheme.colorScheme.onSurface
                )
                Spacer(Modifier.height(16.dp))
                Text(
                    "Would you like to update your sequence baseline to this routine, or treat this as a one-off session?",
                    color = theme.inkMuted,
                    fontSize = 14.sp
                )
            }
        },
        confirmButton = {
            Column(
                modifier = Modifier.fillMaxWidth(),
                horizontalAlignment = Alignment.CenterHorizontally
            ) {
                Button(
                    onClick = { onConfirm(true) },
                    modifier = Modifier.fillMaxWidth(),
                    colors = ButtonDefaults.buttonColors(containerColor = MaterialTheme.colorScheme.primary),
                    shape = RoundedCornerShape(8.dp)
                ) {
                    Text("UPDATE SEQUENCE BASELINE", color = MaterialTheme.colorScheme.onPrimary, fontWeight = FontWeight.Bold, fontSize = 12.sp)
                }
                Spacer(Modifier.height(8.dp))
                Button(
                    onClick = { onConfirm(false) },
                    modifier = Modifier.fillMaxWidth(),
                    colors = ButtonDefaults.buttonColors(containerColor = theme.surface),
                    shape = RoundedCornerShape(8.dp)
                ) {
                    Text("ONE-OFF SESSION (KEEP SEQUENCE)", color = MaterialTheme.colorScheme.onSurface, fontWeight = FontWeight.Bold, fontSize = 12.sp)
                }
                Spacer(Modifier.height(4.dp))
                TextButton(
                    onClick = onDismiss,
                    modifier = Modifier.fillMaxWidth()
                ) {
                    Text("CANCEL", color = theme.inkMuted, fontSize = 12.sp, fontWeight = FontWeight.Bold)
                }
            }
        },
        dismissButton = null
    )
}

@Composable
fun InjuryWarningDialog(
    injuredExercises: List<Pair<Exercise, List<Exercise>>>,
    onAutoSwap: () -> Unit,
    onIgnore: () -> Unit
) {
    val theme = LocalNeonTheme.current
    AlertDialog(
        onDismissRequest = onIgnore,
        containerColor = theme.surfaceRaised,
        title = { 
            Row(verticalAlignment = Alignment.CenterVertically) {
                Icon(Icons.Default.Warning, contentDescription = null, tint = Color(0xFFFF006E))
                Spacer(Modifier.width(12.dp))
                Text(
                    "INJURY GUARD DETECTED", 
                    color = Color(0xFFFF006E), 
                    fontWeight = FontWeight.Black,
                    letterSpacing = 1.sp,
                    fontSize = 16.sp
                )
            }
        },
        text = {
            Column {
                Text(
                    "The following exercises in this routine are contraindicated for your current injuries:",
                    color = MaterialTheme.colorScheme.onSurface,
                    fontSize = 14.sp
                )
                Spacer(Modifier.height(16.dp))
                injuredExercises.forEach { (highRisk, alternatives) ->
                    Column(modifier = Modifier.padding(bottom = 12.dp)) {
                        Text(highRisk.name, color = Color(0xFFFF006E), fontWeight = FontWeight.Bold, fontSize = 14.sp)
                        if (alternatives.isNotEmpty()) {
                            Text("Safe swap: ${alternatives.first().name}", color = theme.inkMuted, fontSize = 12.sp)
                        }
                    }
                }
            }
        },
        confirmButton = {
            Column(
                modifier = Modifier.fillMaxWidth(),
                horizontalAlignment = Alignment.CenterHorizontally
            ) {
                Button(
                    onClick = onAutoSwap,
                    modifier = Modifier.fillMaxWidth(),
                    colors = ButtonDefaults.buttonColors(containerColor = MaterialTheme.colorScheme.primary),
                    shape = RoundedCornerShape(8.dp)
                ) {
                    Text("NEURAL SWAP (STABILITY-FIRST)", color = MaterialTheme.colorScheme.onPrimary, fontWeight = FontWeight.Bold)
                }
                Spacer(Modifier.height(8.dp))
                TextButton(
                    onClick = onIgnore,
                    modifier = Modifier.fillMaxWidth()
                ) {
                    Text("IGNORE & PROCEED AT RISK", color = MaterialTheme.colorScheme.onSurface.copy(alpha = 0.6f))
                }
            }
        },
        dismissButton = null
    )
}

@Composable
fun RecoveryScoreCard(score: RecoveryScore, onStartDeload: () -> Unit) {
    val theme = LocalNeonTheme.current
    val color = when (score.status) {
        RecoveryStatus.OPTIMAL -> MaterialTheme.colorScheme.primary
        RecoveryStatus.CAUTION -> Color(0xFFFFD700)
        RecoveryStatus.DELOAD -> Color(0xFFFF006E)
        RecoveryStatus.CRITICAL -> Color(0xFFFF0000)
    }

    Surface(
        modifier = Modifier.fillMaxWidth(),
        color = theme.surfaceRaised,
        shape = RoundedCornerShape(16.dp),
        border = BorderStroke(1.dp, color.copy(alpha = 0.5f))
    ) {
        Column(modifier = Modifier.padding(20.dp)) {
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically
            ) {
                Column(modifier = Modifier.weight(1f)) {
                    Text(
                        "RECOVERY BRAIN",
                        color = color,
                        fontSize = 10.sp,
                        fontWeight = FontWeight.Black,
                        letterSpacing = 2.sp
                    )
                    Text(
                        score.status.name,
                        color = MaterialTheme.colorScheme.onSurface,
                        fontSize = 20.sp,
                        fontWeight = FontWeight.Black
                    )
                }
                
                Box(contentAlignment = Alignment.Center, modifier = Modifier.size(60.dp)) {
                    CircularProgressIndicator(
                        progress = { score.totalScore / 100f },
                        modifier = Modifier.fillMaxSize(),
                        color = color,
                        trackColor = MaterialTheme.colorScheme.onSurface.copy(alpha = 0.1f),
                        strokeWidth = 6.dp,
                        strokeCap = androidx.compose.ui.graphics.StrokeCap.Round
                    )
                    Text(
                        "${score.totalScore}",
                        color = MaterialTheme.colorScheme.onSurface,
                        fontSize = 16.sp,
                        fontWeight = FontWeight.Black
                    )
                }
            }

            Spacer(modifier = Modifier.height(16.dp))

            Text(
                score.plainLanguageSummary,
                color = theme.inkMuted,
                fontSize = 13.sp,
                lineHeight = 18.sp
            )

            if (score.status == RecoveryStatus.DELOAD || score.status == RecoveryStatus.CRITICAL) {
                Spacer(modifier = Modifier.height(20.dp))
                Button(
                    onClick = onStartDeload,
                    modifier = Modifier.fillMaxWidth().height(48.dp),
                    colors = ButtonDefaults.buttonColors(containerColor = color),
                    shape = RoundedCornerShape(8.dp)
                ) {
                    Text("START SOFT DELOAD SESSION", color = MaterialTheme.colorScheme.onPrimary, fontWeight = FontWeight.Black, fontSize = 12.sp)
                }
            }
        }
    }
}

@Composable
fun ActiveProtocolCard(
    protocol: WorkoutProtocol,
    activeDeloadWindow: DeloadWindow? = null,
    onDeactivate: () -> Unit,
    onStartDeload: () -> Unit = {},
    onEndDeloadEarly: () -> Unit = {}
) {
    val theme = LocalNeonTheme.current
    var expanded by remember { mutableStateOf(false) }

    Surface(
        modifier = Modifier
            .fillMaxWidth()
            .clickable { expanded = !expanded },
        color = MaterialTheme.colorScheme.primary.copy(alpha = 0.1f),
        shape = RoundedCornerShape(12.dp),
        border = BorderStroke(1.dp, MaterialTheme.colorScheme.primary.copy(alpha = 0.5f))
    ) {
        Column(modifier = Modifier.padding(16.dp)) {
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically
            ) {
                Row(verticalAlignment = Alignment.CenterVertically) {
                    Icon(Icons.Default.Adjust, contentDescription = null, tint = MaterialTheme.colorScheme.primary, modifier = Modifier.size(16.dp))
                    Spacer(modifier = Modifier.width(8.dp))
                    Text("ACTIVE PROTOCOL", color = MaterialTheme.colorScheme.primary, fontSize = 10.sp, fontWeight = FontWeight.Black, letterSpacing = 2.sp)
                }
                Icon(
                    if (expanded) Icons.Default.KeyboardArrowUp else Icons.Default.KeyboardArrowDown,
                    contentDescription = null,
                    tint = MaterialTheme.colorScheme.primary.copy(alpha = 0.7f),
                    modifier = Modifier.size(20.dp)
                )
            }
            Text(
                protocol.displayName,
                color = MaterialTheme.colorScheme.onSurface,
                fontSize = 20.sp,
                fontWeight = FontWeight.Black,
                modifier = Modifier.padding(top = 4.dp)
            )

            if (activeDeloadWindow != null && activeDeloadWindow.status == DeloadWindowStatus.ACTIVE) {
                Surface(
                    color = Color(0xFFFFB703).copy(alpha = 0.2f),
                    shape = RoundedCornerShape(4.dp),
                    border = BorderStroke(1.dp, Color(0xFFFFB703)),
                    modifier = Modifier.padding(top = 8.dp)
                ) {
                    Text(
                        "SOFT DELOAD WINDOW ACTIVE",
                        color = Color(0xFFFFB703),
                        fontSize = 10.sp,
                        fontWeight = FontWeight.Bold,
                        modifier = Modifier.padding(horizontal = 8.dp, vertical = 4.dp)
                    )
                }
            }
            
            if (expanded) {
                Text(
                    protocol.description,
                    color = MaterialTheme.colorScheme.onSurface.copy(alpha = 0.8f),
                    fontSize = 12.sp,
                    lineHeight = 16.sp,
                    modifier = Modifier.padding(top = 12.dp)
                )
                
                Spacer(modifier = Modifier.height(16.dp))
                Text("PROTOCOL TENANTS", color = MaterialTheme.colorScheme.primary, fontSize = 10.sp, fontWeight = FontWeight.Black)
                protocol.tenants.forEach { tenant ->
                    Row(modifier = Modifier.padding(top = 8.dp)) {
                        Text("•", color = MaterialTheme.colorScheme.primary, modifier = Modifier.padding(end = 8.dp))
                        Text(tenant, color = theme.inkMuted, fontSize = 11.sp)
                    }
                }

                Spacer(modifier = Modifier.height(16.dp))

                if (activeDeloadWindow != null && activeDeloadWindow.status == DeloadWindowStatus.ACTIVE) {
                    Button(
                        onClick = onEndDeloadEarly,
                        modifier = Modifier.fillMaxWidth().height(44.dp),
                        colors = ButtonDefaults.buttonColors(containerColor = Color(0xFFFFB703)),
                        shape = RoundedCornerShape(8.dp)
                    ) {
                        Text("END SOFT DELOAD EARLY", color = Color.Black, fontWeight = FontWeight.Bold, fontSize = 12.sp)
                    }
                    Spacer(modifier = Modifier.height(8.dp))
                } else if (protocol == WorkoutProtocol.CYBER_CRAPP) {
                    Button(
                        onClick = onStartDeload,
                        modifier = Modifier.fillMaxWidth().height(44.dp),
                        colors = ButtonDefaults.buttonColors(containerColor = MaterialTheme.colorScheme.primary),
                        shape = RoundedCornerShape(8.dp)
                    ) {
                        Text("START SOFT DELOAD", color = MaterialTheme.colorScheme.onPrimary, fontWeight = FontWeight.Bold, fontSize = 12.sp)
                    }
                    Spacer(modifier = Modifier.height(8.dp))
                }

                OutlinedButton(
                    onClick = onDeactivate,
                    modifier = Modifier.fillMaxWidth(),
                    colors = ButtonDefaults.outlinedButtonColors(contentColor = Color.Red),
                    border = BorderStroke(1.dp, Color.Red.copy(alpha = 0.5f))
                ) {
                    Text("DEACTIVATE PROTOCOL", fontSize = 12.sp, fontWeight = FontWeight.Black)
                }
            } else {
                Text(
                    "Strict rotation enabled. Next routine auto-sequenced.",
                    color = theme.inkMuted,
                    fontSize = 11.sp,
                    modifier = Modifier.padding(top = 4.dp)
                )
            }
        }

    }
}

@Composable
fun IntakeActionButton(
    icon: androidx.compose.ui.graphics.vector.ImageVector,
    label: String,
    modifier: Modifier = Modifier,
    onClick: () -> Unit = {}
) {
    val theme = LocalNeonTheme.current
    Surface(
        modifier = modifier
            .height(56.dp)
            .clickable { onClick() },
        color = theme.surfaceRaised,
        shape = RoundedCornerShape(8.dp)
    ) {
        Row(
            modifier = Modifier.fillMaxSize(),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.Center
        ) {
            Icon(icon, contentDescription = null, tint = theme.ink, modifier = Modifier.size(20.dp))
            Spacer(modifier = Modifier.width(8.dp))
            Text(label, color = theme.ink, fontWeight = FontWeight.Medium, fontSize = 15.sp)
        }

    }
}

@Composable
fun RoutineCard(routine: WorkoutRoutine, onStart: () -> Unit, onActionClick: () -> Unit) {
    val theme = LocalNeonTheme.current
    Surface(
        modifier = Modifier.fillMaxWidth(),
        color = theme.surfaceRaised,
        shape = RoundedCornerShape(12.dp)
    ) {
        Column(modifier = Modifier.padding(16.dp)) {
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically
            ) {
                Text(
                    routine.name,
                    color = theme.ink,
                    fontSize = 17.sp,
                    fontWeight = FontWeight.Bold
                )
                IconButton(onClick = onActionClick, modifier = Modifier.size(24.dp)) {
                    Icon(Icons.Default.MoreHoriz, contentDescription = "Routine Actions", tint = theme.inkMuted)
                }
            }
            
            Spacer(modifier = Modifier.height(4.dp))
            
            Text(
                routine.exercises.joinToString(", ") { it.exercise.name } + (if (routine.augments.isNotEmpty()) ", " + routine.augments.joinToString(", ") { it.name } else ""),
                color = theme.inkMuted,
                fontSize = 13.sp,
                maxLines = 2,
                overflow = androidx.compose.ui.text.style.TextOverflow.Ellipsis
            )

            Spacer(modifier = Modifier.height(16.dp))

            Button(
                onClick = onStart,
                modifier = Modifier
                    .fillMaxWidth()
                    .height(44.dp),
                colors = ButtonDefaults.buttonColors(containerColor = Color(0xFF007AFF)),
                shape = RoundedCornerShape(6.dp)
            ) {
                Text("Start Routine", color = MaterialTheme.colorScheme.onSurface, fontWeight = FontWeight.Bold, fontSize = 15.sp)
            }
        }

    }
}

@Composable
fun AugmentCard(
    augment: WorkoutAugment, 
    activation: AugmentActivation? = null,
    onCardClick: () -> Unit,
    onActivate: () -> Unit,
    onLaunchSolo: () -> Unit,
    onActionClick: () -> Unit
) {
    val theme = LocalNeonTheme.current
    val color = Color(android.graphics.Color.parseColor(augment.colorHex))
    val isLive = activation?.status == AugmentActivationStatus.ACTIVE

    Surface(
        modifier = Modifier
            .fillMaxWidth()
            .clickable { onCardClick() },
        color = theme.surfaceRaised,
        shape = RoundedCornerShape(12.dp),
        border = BorderStroke(1.dp, if (isLive) MaterialTheme.colorScheme.primary.copy(alpha = 0.5f) else color.copy(alpha = 0.3f))
    ) {
        Column(modifier = Modifier.padding(16.dp)) {
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically
            ) {
                Column {
                    Text(
                        augment.name,
                        color = MaterialTheme.colorScheme.onSurface,
                        fontSize = 17.sp,
                        fontWeight = FontWeight.Bold
                    )
                    Text(
                        augment.focusBodyPart.uppercase(),
                        color = color,
                        fontSize = 10.sp,
                        fontWeight = FontWeight.Black
                    )
                }
                IconButton(onClick = onActionClick, modifier = Modifier.size(24.dp)) {
                    Icon(Icons.Default.MoreHoriz, contentDescription = "Augment Actions", tint = theme.inkMuted)
                }
            }

            if (activation != null && isLive) {
                val modeLabel = if (activation.mode == AugmentRunMode.INDEPENDENT) "SOLO" else "BOLT"
                val statusText = buildString {
                    append("ACTIVE · $modeLabel")
                    if (activation.mode == AugmentRunMode.INDEPENDENT && activation.scheduledDays.isNotEmpty()) {
                        val days = activation.scheduledDays.map { it.dayOfWeek }
                        val daysText = when {
                            days.containsAll(listOf(1, 2, 3, 4, 5)) -> "MON–FRI"
                            days.containsAll(listOf(1, 2, 3, 4, 5, 6, 7)) -> "DAILY"
                            else -> days.joinToString(",") { listOf("M", "T", "W", "T", "F", "S", "S")[it - 1] }
                        }
                        append(" · $daysText ${activation.scheduledDays.first().time}")
                    }
                    if (activation.windowEnd != null) {
                        val formatter = java.time.format.DateTimeFormatter.ofPattern("dd MMM")
                        append(" · ENDS ${java.time.LocalDateTime.ofInstant(activation.windowEnd, java.time.ZoneId.systemDefault()).format(formatter).uppercase()}")
                    } else {
                        append(" · ONGOING")
                    }
                }
                Text(
                    statusText,
                    color = MaterialTheme.colorScheme.primary,
                    fontSize = 10.sp,
                    fontWeight = FontWeight.Black,
                    modifier = Modifier.padding(top = 4.dp)
                )
            } else if (activation != null && activation.status == AugmentActivationStatus.PAUSED) {
                Text(
                    "PAUSED",
                    color = Color(0xFFFFB800),
                    fontSize = 10.sp,
                    fontWeight = FontWeight.Black,
                    modifier = Modifier.padding(top = 4.dp)
                )
            }
            
            Spacer(modifier = Modifier.height(8.dp))
            
            Text(
                augment.exercises.joinToString(", ") { it.exercise.name },
                color = theme.inkMuted,
                fontSize = 13.sp,
                maxLines = 2,
                overflow = androidx.compose.ui.text.style.TextOverflow.Ellipsis
            )

            Spacer(modifier = Modifier.height(16.dp))

            if (isLive) {
                if (activation != null && activation.mode == AugmentRunMode.INDEPENDENT) {
                    Button(
                        onClick = onLaunchSolo,
                        modifier = Modifier
                            .fillMaxWidth()
                            .height(44.dp),
                        colors = ButtonDefaults.buttonColors(containerColor = MaterialTheme.colorScheme.primary),
                        shape = RoundedCornerShape(6.dp)
                    ) {
                        Row(verticalAlignment = Alignment.CenterVertically) {
                            Icon(Icons.Default.PlayArrow, contentDescription = null, tint = MaterialTheme.colorScheme.onPrimary)
                            Spacer(modifier = Modifier.width(6.dp))
                            Text("LAUNCH", color = MaterialTheme.colorScheme.onPrimary, fontWeight = FontWeight.Black, fontSize = 15.sp)
                        }
                    }
                } else {
                    Surface(
                        modifier = Modifier.fillMaxWidth().height(40.dp),
                        color = theme.surface,
                        shape = RoundedCornerShape(6.dp)
                    ) {
                        Box(contentAlignment = Alignment.Center) {
                            Text("ON DECK · ADDS TO MAIN", color = theme.inkMuted, fontWeight = FontWeight.Bold, fontSize = 12.sp)
                        }
                    }
                }
            } else {
                Button(
                    onClick = onActivate,
                    modifier = Modifier
                        .fillMaxWidth()
                        .height(44.dp),
                    colors = ButtonDefaults.buttonColors(containerColor = MaterialTheme.colorScheme.primary),
                    shape = RoundedCornerShape(6.dp)
                ) {
                    Text("ACTIVATE", color = MaterialTheme.colorScheme.onPrimary, fontWeight = FontWeight.Black, fontSize = 15.sp)
                }
            }
        }
    }
}

@Composable
fun SubProtocolsHubRail(
    activations: List<AugmentActivation>,
    allAugments: List<WorkoutAugment>,
    onLaunchSolo: (AugmentActivation) -> Unit,
    onDossierClick: (WorkoutAugment) -> Unit
) {
    val theme = LocalNeonTheme.current
    val currentDayOfWeek = java.time.LocalDate.now().dayOfWeek.value // 1 = Monday .. 7 = Sunday

    Column(modifier = Modifier.fillMaxWidth()) {
        Text(
            "SUB-PROTOCOLS",
            color = MaterialTheme.colorScheme.primary,
            fontSize = 11.sp,
            fontWeight = FontWeight.Black,
            letterSpacing = 1.5.sp,
            modifier = Modifier.padding(bottom = 8.dp)
        )

        LazyRow(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.spacedBy(10.dp)
        ) {
            items(activations) { act ->
                val augment = allAugments.find { it.id == act.augmentId }
                if (augment != null) {
                    val isSolo = act.mode == AugmentRunMode.INDEPENDENT
                    val isDueToday = isSolo && act.scheduledDays.any { it.dayOfWeek == currentDayOfWeek }
                    val color = Color(android.graphics.Color.parseColor(augment.colorHex))

                    Surface(
                        modifier = Modifier
                            .clickable {
                                if (isSolo) {
                                    onLaunchSolo(act)
                                } else {
                                    onDossierClick(augment)
                                }
                            },
                        color = if (isSolo) theme.surfaceRaised else theme.surface,
                        shape = RoundedCornerShape(8.dp),
                        border = BorderStroke(
                            1.dp,
                            if (isDueToday) MaterialTheme.colorScheme.primary
                            else if (isSolo) color.copy(alpha = 0.5f)
                            else theme.hairline
                        )
                    ) {
                        Row(
                            modifier = Modifier.padding(horizontal = 12.dp, vertical = 10.dp),
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(8.dp)
                        ) {
                            if (isSolo) {
                                Box(
                                    modifier = Modifier
                                        .size(24.dp)
                                        .background(if (isDueToday) MaterialTheme.colorScheme.primary else color.copy(alpha = 0.2f), CircleShape),
                                    contentAlignment = Alignment.Center
                                ) {
                                    Icon(
                                        Icons.Default.PlayArrow,
                                        contentDescription = "Launch",
                                        tint = if (isDueToday) MaterialTheme.colorScheme.onPrimary else MaterialTheme.colorScheme.onSurface,
                                        modifier = Modifier.size(14.dp)
                                    )
                                }
                            }

                            Column {
                                Row(
                                    verticalAlignment = Alignment.CenterVertically,
                                    horizontalArrangement = Arrangement.spacedBy(6.dp)
                                ) {
                                    Text(
                                        augment.name.uppercase(),
                                        color = if (isSolo) MaterialTheme.colorScheme.onSurface else theme.inkMuted,
                                        fontSize = 12.sp,
                                        fontWeight = FontWeight.Black
                                    )
                                    if (isDueToday) {
                                        Surface(
                                            color = MaterialTheme.colorScheme.primary,
                                            shape = RoundedCornerShape(3.dp)
                                        ) {
                                            Text(
                                                "DUE",
                                                color = MaterialTheme.colorScheme.onPrimary,
                                                fontSize = 8.sp,
                                                fontWeight = FontWeight.Black,
                                                modifier = Modifier.padding(horizontal = 4.dp, vertical = 1.dp)
                                            )
                                        }
                                    }
                                }

                                val subText = if (isSolo) {
                                    if (act.scheduledDays.isNotEmpty()) {
                                        val matchDay = act.scheduledDays.find { it.dayOfWeek == currentDayOfWeek }
                                        matchDay?.time ?: act.scheduledDays.first().time
                                    } else "SOLO"
                                } else {
                                    "ON DECK · MAIN"
                                }

                                Text(
                                    subText,
                                    color = if (isDueToday) MaterialTheme.colorScheme.primary else theme.inkMuted,
                                    fontSize = 10.sp,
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

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun AugmentDossierSheet(
    augment: WorkoutAugment,
    activation: AugmentActivation? = null,
    onAddAugment: (WorkoutAugment) -> Unit,
    onActivate: () -> Unit,
    onLaunchSolo: () -> Unit,
    onActionClick: () -> Unit,
    onDismiss: () -> Unit
) {
    val theme = LocalNeonTheme.current
    val color = Color(android.graphics.Color.parseColor(augment.colorHex))
    val isLive = activation?.status == AugmentActivationStatus.ACTIVE

    ModalBottomSheet(
        onDismissRequest = onDismiss,
        containerColor = theme.overlay,
        dragHandle = { BottomSheetDefaults.DragHandle(color = theme.inkMuted) }
    ) {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = 20.dp)
                .padding(bottom = 36.dp)
        ) {
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically
            ) {
                Column {
                    Text(
                        augment.name.uppercase(),
                        color = MaterialTheme.colorScheme.onSurface,
                        fontSize = 22.sp,
                        fontWeight = FontWeight.Black,
                        letterSpacing = 1.sp
                    )
                    Text(
                        augment.focusBodyPart.uppercase(),
                        color = color,
                        fontSize = 11.sp,
                        fontWeight = FontWeight.Black
                    )
                }
                IconButton(onClick = onActionClick) {
                    Icon(Icons.Default.MoreHoriz, contentDescription = "Actions", tint = theme.inkMuted)
                }
            }

            val desc = augment.description
            if (!desc.isNullOrBlank()) {
                Spacer(modifier = Modifier.height(12.dp))
                Text(desc, color = theme.inkMuted, fontSize = 13.sp)
            }

            Spacer(modifier = Modifier.height(20.dp))
            Text("EXERCISES & PROTOCOL SCHEME", color = theme.inkMuted, fontSize = 10.sp, fontWeight = FontWeight.Bold, letterSpacing = 1.sp)
            Spacer(modifier = Modifier.height(10.dp))

            Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                augment.exercises.forEachIndexed { idx, ex ->
                    Surface(
                        modifier = Modifier.fillMaxWidth(),
                        color = theme.surfaceRaised,
                        shape = RoundedCornerShape(8.dp)
                    ) {
                        Row(
                            modifier = Modifier.padding(12.dp),
                            horizontalArrangement = Arrangement.SpaceBetween,
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            Text("${idx + 1}. ${ex.exercise.name}", color = MaterialTheme.colorScheme.onSurface, fontSize = 13.sp, fontWeight = FontWeight.Medium)
                            Text("${ex.sets.size} SETS", color = color, fontSize = 11.sp, fontWeight = FontWeight.Bold)
                        }
                    }
                }
            }

            Spacer(modifier = Modifier.height(28.dp))

            Button(
                onClick = { onAddAugment(augment) },
                modifier = Modifier
                    .fillMaxWidth()
                    .height(52.dp),
                colors = ButtonDefaults.buttonColors(
                    containerColor = if (augment.isAddedToLibrary) theme.surface else theme.surfaceRaised
                ),
                shape = RoundedCornerShape(8.dp),
                border = if (!augment.isAddedToLibrary) BorderStroke(1.dp, MaterialTheme.colorScheme.primary) else null
            ) {
                Row(verticalAlignment = Alignment.CenterVertically) {
                    Icon(
                        if (augment.isAddedToLibrary) Icons.Default.CheckCircle else Icons.Default.Download,
                        contentDescription = null,
                        tint = if (augment.isAddedToLibrary) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.onSurface
                    )
                    Spacer(modifier = Modifier.width(8.dp))
                    Text(
                        if (augment.isAddedToLibrary) "SUB-PROTOCOL ARCHIVED" else "ADD TO MY SUB-PROTOCOLS",
                        color = if (augment.isAddedToLibrary) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.onSurface,
                        fontWeight = FontWeight.Black
                    )
                }
            }

            Spacer(modifier = Modifier.height(12.dp))

            if (isLive) {
                if (activation != null && activation.mode == AugmentRunMode.INDEPENDENT) {
                    Button(
                        onClick = {
                            onDismiss()
                            onLaunchSolo()
                        },
                        modifier = Modifier.fillMaxWidth().height(52.dp),
                        colors = ButtonDefaults.buttonColors(containerColor = MaterialTheme.colorScheme.primary),
                        shape = RoundedCornerShape(8.dp)
                    ) {
                        Row(verticalAlignment = Alignment.CenterVertically) {
                            Icon(Icons.Default.PlayArrow, contentDescription = null, tint = MaterialTheme.colorScheme.onPrimary)
                            Spacer(modifier = Modifier.width(6.dp))
                            Text("LAUNCH SOLO SESSION", color = MaterialTheme.colorScheme.onPrimary, fontWeight = FontWeight.Black)
                        }
                    }
                } else {
                    Surface(
                        modifier = Modifier.fillMaxWidth().height(48.dp),
                        color = theme.surfaceRaised,
                        shape = RoundedCornerShape(8.dp)
                    ) {
                        Box(contentAlignment = Alignment.Center) {
                            Text("ON DECK · ADDS TO MAIN WORKOUT", color = theme.inkMuted, fontWeight = FontWeight.Bold, fontSize = 13.sp)
                        }
                    }
                }
            } else {
                Button(
                    onClick = {
                        onDismiss()
                        onActivate()
                    },
                    modifier = Modifier.fillMaxWidth().height(52.dp),
                    colors = ButtonDefaults.buttonColors(containerColor = MaterialTheme.colorScheme.primary),
                    shape = RoundedCornerShape(8.dp)
                ) {
                    Text("ACTIVATE SUB-PROTOCOL", color = MaterialTheme.colorScheme.onPrimary, fontWeight = FontWeight.Black)
                }
            }
        }
    }
}

@Composable
fun CreateRoutineScreen(
    uiState: WorkoutUiState,
    onBack: () -> Unit,
    onSave: () -> Unit,
    onUpdateName: (String) -> Unit,
    viewModel: WorkoutViewModel
) {
    val theme = LocalNeonTheme.current
    var showExercisePicker by remember { mutableStateOf(false) }
    var showAugmentPicker by remember { mutableStateOf(false) }
    val exerciseFamilies by viewModel.exerciseFamilies.collectAsState()

    Column(
        modifier = Modifier
            .fillMaxSize()
            .statusBarsPadding()
    ) {
        // Header
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = 16.dp, vertical = 12.dp),
            horizontalArrangement = Arrangement.SpaceBetween,
            verticalAlignment = Alignment.CenterVertically
        ) {
            Text(
                "Cancel",
                color = Color(0xFF007AFF),
                modifier = Modifier.clickable { onBack() },
                fontSize = 17.sp
            )
            Text(
                "Create Routine",
                color = MaterialTheme.colorScheme.onSurface,
                fontWeight = FontWeight.Bold,
                fontSize = 17.sp
            )
            Text(
                "Save",
                color = if (uiState.newRoutineName.isNotBlank() && (uiState.newRoutineExercises.isNotEmpty() || uiState.newRoutineAugments.isNotEmpty())) Color(0xFF007AFF) else theme.inkMuted,
                modifier = Modifier.clickable(enabled = uiState.newRoutineName.isNotBlank() && (uiState.newRoutineExercises.isNotEmpty() || uiState.newRoutineAugments.isNotEmpty())) { onSave() },
                fontSize = 17.sp,
                fontWeight = FontWeight.Bold
            )
        }

        // Title Input
        OutlinedTextField(
            value = uiState.newRoutineName,
            onValueChange = onUpdateName,
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = 16.dp)
                .padding(top = 8.dp),
            placeholder = { Text("Routine title", color = theme.inkMuted, fontSize = 20.sp, fontWeight = FontWeight.Bold) },
            colors = OutlinedTextFieldDefaults.colors(
                focusedBorderColor = Color(0xFF007AFF),
                unfocusedBorderColor = theme.hairline,
                cursorColor = Color(0xFF007AFF),
                focusedTextColor = MaterialTheme.colorScheme.onSurface,
                unfocusedTextColor = MaterialTheme.colorScheme.onSurface
            ),
            textStyle = LocalTextStyle.current.copy(fontSize = 20.sp, fontWeight = FontWeight.Bold),
            singleLine = true
        )

        Spacer(modifier = Modifier.height(24.dp))

        if (uiState.newRoutineExercises.isEmpty() && uiState.newRoutineAugments.isEmpty()) {
            Column(
                modifier = Modifier
                    .weight(1f)
                    .fillMaxWidth(),
                horizontalAlignment = Alignment.CenterHorizontally,
                verticalArrangement = Arrangement.Center
            ) {
                Icon(
                    Icons.Default.FitnessCenter,
                    contentDescription = null,
                    tint = theme.inkMuted,
                    modifier = Modifier.size(64.dp)
                )
                Spacer(modifier = Modifier.height(16.dp))
                Text(
                    "Get started by adding exercises or augments to your routine.",
                    color = theme.inkMuted,
                    fontSize = 14.sp,
                    textAlign = TextAlign.Center,
                    modifier = Modifier.padding(horizontal = 48.dp)
                )
                Spacer(modifier = Modifier.height(24.dp))
                Row(modifier = Modifier.padding(horizontal = 32.dp), horizontalArrangement = Arrangement.spacedBy(12.dp)) {
                    Button(
                        onClick = { showExercisePicker = true },
                        modifier = Modifier.weight(1f).height(48.dp),
                        colors = ButtonDefaults.buttonColors(containerColor = Color(0xFF007AFF)),
                        shape = RoundedCornerShape(8.dp)
                    ) {
                        Text("Add Exercise", color = MaterialTheme.colorScheme.onSurface, fontWeight = FontWeight.Bold)
                    }
                    Button(
                        onClick = { showAugmentPicker = true },
                        modifier = Modifier.weight(1f).height(48.dp),
                        colors = ButtonDefaults.buttonColors(containerColor = theme.surfaceRaised),
                        shape = RoundedCornerShape(8.dp)
                    ) {
                        Text("Add Augment", color = Color(0xFF00CCFF), fontWeight = FontWeight.Bold)
                    }
                }
            }
        } else {
            val lazyListState = rememberLazyListState()
            val canReorder = uiState.newRoutineExercises.size > 1
            val dragDropState = rememberRoutineExerciseDragDropState(
                lazyListState = lazyListState,
                itemCount = uiState.newRoutineExercises.size,
                onMove = { from, to -> viewModel.moveExerciseInNewRoutine(from, to) }
            )

            LazyColumn(
                state = lazyListState,
                userScrollEnabled = !dragDropState.isDragging,
                modifier = Modifier
                    .weight(1f)
                    .onGloballyPositioned { dragDropState.onListPositioned(it) }
            ) {
                itemsIndexed(
                    items = uiState.newRoutineExercises,
                    key = { index, item ->
                        uiState.newRoutineExerciseKeys.getOrNull(index) ?: "${item.exercise.id}_$index"
                    }
                ) { index, routineExercise ->
                    val itemKey = uiState.newRoutineExerciseKeys.getOrNull(index)
                        ?: "${routineExercise.exercise.id}_$index"
                    val isDragged = dragDropState.isItemDragged(itemKey)

                    RoutineExerciseItem(
                        routineExercise = routineExercise,
                        viewModel = viewModel,
                        modifier = Modifier
                            .animateItem(
                                placementSpec = if (isDragged) {
                                    null
                                } else {
                                    spring(
                                        stiffness = Spring.StiffnessMediumLow,
                                        visibilityThreshold = IntOffset(1, 1)
                                    )
                                }
                            )
                            .zIndex(if (isDragged) 1f else 0f)
                            .graphicsLayer {
                                translationY = if (isDragged) dragDropState.itemDisplacement(itemKey) else 0f
                                scaleX = if (isDragged) 1.02f else 1f
                                scaleY = if (isDragged) 1.02f else 1f
                            },
                        isDragged = isDragged,
                        showDragHandle = canReorder,
                        dragHandleModifier = Modifier.routineExerciseDragHandle(
                            key = itemKey,
                            enabled = canReorder,
                            dragDropState = dragDropState
                        ),
                        headerDragModifier = Modifier.routineExerciseLongPressDrag(
                            key = itemKey,
                            enabled = canReorder,
                            dragDropState = dragDropState
                        ),
                        onRemove = { viewModel.removeExerciseFromNewRoutine(routineExercise) }
                    )
                }
                items(
                    items = uiState.newRoutineAugments,
                    key = { "augment_${it.id}" }
                ) { augment ->
                    val color = Color(android.graphics.Color.parseColor(augment.colorHex))
                    Surface(
                        modifier = Modifier.padding(16.dp).fillMaxWidth(),
                        color = theme.surfaceRaised,
                        shape = RoundedCornerShape(12.dp),
                        border = BorderStroke(1.dp, color.copy(alpha = 0.5f))
                    ) {
                        Row(modifier = Modifier.padding(16.dp), verticalAlignment = Alignment.CenterVertically) {
                            Icon(Icons.Default.Bolt, contentDescription = null, tint = color)
                            Spacer(modifier = Modifier.width(12.dp))
                            Column(modifier = Modifier.weight(1f)) {
                                Text(augment.name, color = MaterialTheme.colorScheme.onSurface, fontWeight = FontWeight.Bold)
                                Text(augment.focusBodyPart, color = color, fontSize = 12.sp)
                            }
                            IconButton(onClick = { viewModel.removeAugmentFromNewRoutine(augment) }) {
                                Icon(Icons.Default.Close, contentDescription = null, tint = theme.inkMuted)
                            }
                        }
                    }
                }
                item(key = "add_routine_actions") {
                    Row(modifier = Modifier.padding(16.dp), horizontalArrangement = Arrangement.spacedBy(12.dp)) {
                        TextButton(onClick = { showExercisePicker = true }) {
                            Icon(Icons.Default.Add, contentDescription = null, tint = Color(0xFF007AFF))
                            Spacer(modifier = Modifier.width(8.dp))
                            Text("Exercise", color = Color(0xFF007AFF), fontWeight = FontWeight.Bold)
                        }
                        TextButton(onClick = { showAugmentPicker = true }) {
                            Icon(Icons.Default.Bolt, contentDescription = null, tint = Color(0xFF00CCFF))
                            Spacer(modifier = Modifier.width(8.dp))
                            Text("Augment", color = Color(0xFF00CCFF), fontWeight = FontWeight.Bold)
                        }
                    }
                }
            }
        }
    }

    if (showExercisePicker) {
        Dialog(onDismissRequest = { showExercisePicker = false }) {
            Surface(modifier = Modifier.fillMaxSize(), color = MaterialTheme.colorScheme.onPrimary) {
                ExercisePicker(
                    uiState = uiState,
                    families = exerciseFamilies,
                    onSearchChange = { viewModel.updateExerciseSearch(it) },
                    onDetailClick = { viewModel.showExerciseDetail(it) },
                    onSelect = {
                        viewModel.addExerciseToNewRoutine(it)
                        showExercisePicker = false
                    },
                    onSelectFamily = { viewModel.selectFamilyInPicker(it) },
                    onToggleShowAll = { viewModel.toggleShowAllVariants(it) },
                    onSaveCustomExercise = { name: String, muscle: String, equip: String, desc: String ->
                        viewModel.saveCustomExercise(name, muscle, equip, desc)
                    },
                    onDismiss = { showExercisePicker = false }
                )
            }
        }
    }
    
    if (showAugmentPicker) {
        Dialog(onDismissRequest = { showAugmentPicker = false }) {
            Surface(modifier = Modifier.fillMaxSize(), color = MaterialTheme.colorScheme.onPrimary) {
                AugmentPicker(
                    myAugments = uiState.augments,
                    libraryAugments = uiState.exploreAugments,
                    onSelect = {
                        viewModel.addAugmentToNewRoutine(it)
                        showAugmentPicker = false
                    },
                    onDismiss = { showAugmentPicker = false }
                )
            }
        }

    }
}

@Composable
fun CreateAugmentScreen(
    uiState: WorkoutUiState,
    onBack: () -> Unit,
    onSave: () -> Unit,
    onUpdateName: (String) -> Unit,
    onUpdateBodyPart: (String) -> Unit,
    viewModel: WorkoutViewModel
) {
    val theme = LocalNeonTheme.current
    var showExercisePicker by remember { mutableStateOf(false) }
    val exerciseFamilies by viewModel.exerciseFamilies.collectAsState()

    Column(
        modifier = Modifier
            .fillMaxSize()
            .statusBarsPadding()
    ) {
        // Header
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = 16.dp, vertical = 12.dp),
            horizontalArrangement = Arrangement.SpaceBetween,
            verticalAlignment = Alignment.CenterVertically
        ) {
            Text(
                "Cancel",
                color = Color(0xFF007AFF),
                modifier = Modifier.clickable { onBack() },
                fontSize = 17.sp
            )
            Text(
                "Create Augment",
                color = MaterialTheme.colorScheme.onSurface,
                fontWeight = FontWeight.Bold,
                fontSize = 17.sp
            )
            Text(
                "Save",
                color = if (uiState.newAugmentName.isNotBlank() && uiState.newAugmentExercises.isNotEmpty()) Color(0xFF00CCFF) else theme.inkMuted,
                modifier = Modifier.clickable(enabled = uiState.newAugmentName.isNotBlank() && uiState.newAugmentExercises.isNotEmpty()) { onSave() },
                fontSize = 17.sp,
                fontWeight = FontWeight.Bold
            )
        }

        // Title Input
        OutlinedTextField(
            value = uiState.newAugmentName,
            onValueChange = onUpdateName,
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = 16.dp),
            placeholder = { Text("Augment title (e.g. Gorilla Arms)", color = theme.inkMuted, fontSize = 20.sp, fontWeight = FontWeight.Bold) },
            colors = OutlinedTextFieldDefaults.colors(
                focusedBorderColor = Color(0xFF00CCFF),
                unfocusedBorderColor = theme.hairline,
                focusedTextColor = MaterialTheme.colorScheme.onSurface,
                unfocusedTextColor = MaterialTheme.colorScheme.onSurface
            ),
            textStyle = LocalTextStyle.current.copy(fontSize = 20.sp, fontWeight = FontWeight.Bold),
            singleLine = true
        )

        // Body Part Input
        OutlinedTextField(
            value = uiState.newAugmentBodyPart,
            onValueChange = onUpdateBodyPart,
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = 16.dp, vertical = 8.dp),
            placeholder = { Text("Focus Body Part (e.g. Biceps)", color = theme.inkMuted, fontSize = 14.sp) },
            colors = OutlinedTextFieldDefaults.colors(
                focusedBorderColor = Color(0xFF00CCFF),
                unfocusedBorderColor = theme.hairline,
                focusedTextColor = MaterialTheme.colorScheme.onSurface,
                unfocusedTextColor = MaterialTheme.colorScheme.onSurface
            ),
            textStyle = LocalTextStyle.current.copy(fontSize = 14.sp),
            singleLine = true
        )

        Spacer(modifier = Modifier.height(16.dp))

        if (uiState.newAugmentExercises.isEmpty()) {
            Column(
                modifier = Modifier
                    .weight(1f)
                    .fillMaxWidth(),
                horizontalAlignment = Alignment.CenterHorizontally,
                verticalArrangement = Arrangement.Center
            ) {
                Icon(
                    Icons.Default.Bolt,
                    contentDescription = null,
                    tint = theme.inkMuted,
                    modifier = Modifier.size(64.dp)
                )
                Spacer(modifier = Modifier.height(16.dp))
                Text(
                    "Select exercises to bundle into this sub-protocol.",
                    color = theme.inkMuted,
                    fontSize = 14.sp,
                    textAlign = TextAlign.Center,
                    modifier = Modifier.padding(horizontal = 48.dp)
                )
                Spacer(modifier = Modifier.height(24.dp))
                Button(
                    onClick = { showExercisePicker = true },
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(horizontal = 32.dp)
                        .height(48.dp),
                    colors = ButtonDefaults.buttonColors(containerColor = Color(0xFF00CCFF)),
                    shape = RoundedCornerShape(8.dp)
                ) {
                    Icon(Icons.Default.Add, contentDescription = null, tint = MaterialTheme.colorScheme.onPrimary)
                    Spacer(modifier = Modifier.width(8.dp))
                    Text("Add exercise", color = MaterialTheme.colorScheme.onPrimary, fontWeight = FontWeight.Bold)
                }
            }
        } else {
            val lazyListState = rememberLazyListState()
            val canReorder = uiState.newAugmentExercises.size > 1
            val dragDropState = rememberRoutineExerciseDragDropState(
                lazyListState = lazyListState,
                itemCount = uiState.newAugmentExercises.size,
                onMove = { from, to -> viewModel.moveExerciseInNewRoutine(from, to) }
            )

            LazyColumn(
                state = lazyListState,
                userScrollEnabled = !dragDropState.isDragging,
                modifier = Modifier
                    .weight(1f)
                    .onGloballyPositioned { dragDropState.onListPositioned(it) }
            ) {
                itemsIndexed(
                    items = uiState.newAugmentExercises,
                    key = { index, item ->
                        uiState.newAugmentExerciseKeys.getOrNull(index) ?: "${item.exercise.id}_$index"
                    }
                ) { index, routineExercise ->
                    val itemKey = uiState.newAugmentExerciseKeys.getOrNull(index)
                        ?: "${routineExercise.exercise.id}_$index"
                    val isDragged = dragDropState.isItemDragged(itemKey)

                    RoutineExerciseItem(
                        routineExercise = routineExercise,
                        viewModel = viewModel,
                        modifier = Modifier
                            .animateItem(
                                placementSpec = if (isDragged) {
                                    null
                                } else {
                                    spring(
                                        stiffness = Spring.StiffnessMediumLow,
                                        visibilityThreshold = IntOffset(1, 1)
                                    )
                                }
                            )
                            .zIndex(if (isDragged) 1f else 0f)
                            .graphicsLayer {
                                translationY = if (isDragged) dragDropState.itemDisplacement(itemKey) else 0f
                                scaleX = if (isDragged) 1.02f else 1f
                                scaleY = if (isDragged) 1.02f else 1f
                            },
                        isDragged = isDragged,
                        showDragHandle = canReorder,
                        dragHandleModifier = Modifier.routineExerciseDragHandle(
                            key = itemKey,
                            enabled = canReorder,
                            dragDropState = dragDropState
                        ),
                        headerDragModifier = Modifier.routineExerciseLongPressDrag(
                            key = itemKey,
                            enabled = canReorder,
                            dragDropState = dragDropState
                        ),
                        dragAccentColor = Color(0xFF00CCFF),
                        onRemove = { viewModel.removeExerciseFromNewRoutine(routineExercise) }
                    )
                }
                item(key = "add_augment_exercise_action") {
                    TextButton(
                        onClick = { showExercisePicker = true },
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(16.dp)
                    ) {
                        Row(verticalAlignment = Alignment.CenterVertically) {
                            Icon(Icons.Default.Add, contentDescription = null, tint = Color(0xFF00CCFF))
                            Spacer(modifier = Modifier.width(8.dp))
                            Text("Add exercise", color = Color(0xFF00CCFF), fontWeight = FontWeight.Bold)
                        }
                    }
                }
            }
        }
    }

    if (showExercisePicker) {
        Dialog(onDismissRequest = { showExercisePicker = false }) {
            Surface(
                modifier = Modifier.fillMaxSize(),
                color = MaterialTheme.colorScheme.onPrimary
            ) {
                ExercisePicker(
                    uiState = uiState,
                    families = exerciseFamilies,
                    onSearchChange = { viewModel.updateExerciseSearch(it) },
                    onDetailClick = { viewModel.showExerciseDetail(it) },
                    onSelect = {
                        viewModel.addExerciseToNewRoutine(it)
                        showExercisePicker = false
                    },
                    onSelectFamily = { viewModel.selectFamilyInPicker(it) },
                    onToggleShowAll = { viewModel.toggleShowAllVariants(it) },
                    onSaveCustomExercise = { name: String, muscle: String, equip: String, desc: String ->
                        viewModel.saveCustomExercise(name, muscle, equip, desc)
                    },
                    onDismiss = { showExercisePicker = false }
                )
            }
        }

    }
}

@Composable
fun RoutineExerciseItem(
    routineExercise: RoutineExercise,
    viewModel: WorkoutViewModel,
    isPrescriptive: Boolean = false,
    modifier: Modifier = Modifier,
    isDragged: Boolean = false,
    showDragHandle: Boolean = false,
    dragHandleModifier: Modifier = Modifier,
    headerDragModifier: Modifier = Modifier,
    dragAccentColor: Color = Color(0xFF007AFF),
    onRemove: () -> Unit
) {
    val theme = LocalNeonTheme.current
    var showSetTypeSelectorForIndex by remember { mutableStateOf<Int?>(null) }

    Box(
        modifier = modifier
            .fillMaxWidth()
            .padding(16.dp)
    ) {
        Surface(
            modifier = Modifier.fillMaxWidth(),
            color = theme.surfaceRaised,
            shape = RoundedCornerShape(12.dp),
            shadowElevation = if (isDragged) 12.dp else 0.dp,
            border = if (isDragged) BorderStroke(1.5.dp, dragAccentColor) else null
        ) {
            Column(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(16.dp)
            ) {
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .then(headerDragModifier),
            horizontalArrangement = Arrangement.SpaceBetween,
            verticalAlignment = Alignment.CenterVertically
        ) {
            if (showDragHandle) {
                Box(
                    modifier = Modifier
                        .size(width = 32.dp, height = 40.dp)
                        .then(dragHandleModifier),
                    contentAlignment = Alignment.CenterStart
                ) {
                    Icon(
                        Icons.Default.DragIndicator,
                        contentDescription = "Drag to reorder ${routineExercise.exercise.name}",
                        tint = if (isDragged) dragAccentColor else theme.inkMuted.copy(alpha = 0.7f),
                        modifier = Modifier.size(22.dp)
                    )
                }
            }
            Text(
                routineExercise.exercise.name,
                color = Color(0xFF007AFF),
                fontSize = 18.sp,
                fontWeight = FontWeight.Bold,
                modifier = Modifier.weight(1f),
                maxLines = 2,
                overflow = TextOverflow.Ellipsis
            )
            IconButton(onClick = onRemove) {
                Icon(Icons.Default.Close, contentDescription = "Remove", tint = theme.inkMuted, modifier = Modifier.size(20.dp))
            }
        }
        
        Spacer(modifier = Modifier.height(12.dp))
        
        // Set Table Header
        Row(modifier = Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
            Text("SET", color = theme.inkMuted, fontSize = 12.sp, modifier = Modifier.weight(1f))
            Text("GOAL", color = theme.inkMuted, fontSize = 12.sp, modifier = Modifier.weight(1.5f), textAlign = TextAlign.Center)
            Text("LBS", color = theme.inkMuted, fontSize = 12.sp, modifier = Modifier.weight(1.5f), textAlign = TextAlign.Center)
            Text("REPS", color = theme.inkMuted, fontSize = 12.sp, modifier = Modifier.weight(1.5f), textAlign = TextAlign.Center)
            Box(modifier = Modifier.size(24.dp)) // Spacer for remove button
        }

        Spacer(modifier = Modifier.height(8.dp))

        routineExercise.sets.forEachIndexed { index, set ->
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(vertical = 4.dp),
                verticalAlignment = Alignment.CenterVertically
            ) {
                // Set Label (Clickable to change type)
                Box(
                    modifier = Modifier
                        .weight(1f)
                        .clickable { showSetTypeSelectorForIndex = index },
                    contentAlignment = Alignment.CenterStart
                ) {
                    val label = when (set.type) {
                        SetType.NORMAL -> "${index + 1}"
                        SetType.WARMUP -> "W"
                        SetType.DROP -> "D"
                        SetType.FAILURE -> "F"
                        SetType.REST_PAUSE -> "RP"
                        SetType.WIDOWMAKER -> "WM"
                        SetType.POWER -> "P"
                        SetType.GS -> "GS"
                        SetType.PARTIAL -> "PAR"
                        SetType.STRETCH -> "STR"
                        SetType.MAX_EFFORT -> "ME"
                    }
                    val color = if (theme.mode == VisualMode.STEVE) theme.ink else when (set.type) {
                        SetType.WARMUP -> Color(0xFFFFA500)
                        SetType.DROP -> Color(0xFF00CCFF)
                        SetType.FAILURE -> Color(0xFFFF4444)
                        SetType.REST_PAUSE -> Color(0xFF00FFAA)
                        SetType.WIDOWMAKER -> Color(0xFFFF00FF)
                        SetType.POWER -> Color(0xFFFFD700)
                        SetType.GS -> Color(0xFF00CCFF)
                        SetType.PARTIAL -> MaterialTheme.colorScheme.primary
                        SetType.STRETCH -> Color(0xFFFF006E)
                        SetType.MAX_EFFORT -> Color(0xFFFF0000)
                        else -> MaterialTheme.colorScheme.onSurface
                    }
                    Text(label, color = color, fontWeight = FontWeight.Bold, fontSize = 16.sp)
                }

                // Goal Input
                val isGoalMandatory = set.type == SetType.WIDOWMAKER || isPrescriptive
                EditableValueBox(
                    value = set.goalReps ?: "",
                    onValueChange = { viewModel.updateRoutineExerciseSet(routineExercise, index, goalReps = it) },
                    modifier = Modifier.weight(1.5f),
                    keyboardType = KeyboardType.Text,
                    enabled = !isGoalMandatory
                )

                // Weight Input
                EditableValueBox(
                    value = if (set.weight % 1 == 0f) set.weight.toInt().toString() else set.weight.toString(),
                    onValueChange = { it.toFloatOrNull()?.let { w -> viewModel.updateRoutineExerciseSet(routineExercise, index, weight = w) } },
                    modifier = Modifier.weight(1.5f),
                    keyboardType = KeyboardType.Decimal
                )
                
                // Reps Input
                EditableValueBox(
                    value = set.reps.toString(),
                    onValueChange = { it.toIntOrNull()?.let { r -> viewModel.updateRoutineExerciseSet(routineExercise, index, reps = r) } },
                    modifier = Modifier.weight(1.5f),
                    keyboardType = KeyboardType.Number
                )

                // Remove Set button
                IconButton(
                    onClick = { viewModel.removeSetFromRoutineExercise(routineExercise, index) },
                    modifier = Modifier.size(24.dp)
                ) {
                    Icon(Icons.Default.RemoveCircleOutline, contentDescription = "Remove Set", tint = theme.inkMuted, modifier = Modifier.size(16.dp))
                }
            }
        }

        TextButton(
            onClick = { viewModel.addSetToRoutineExercise(routineExercise) },
            modifier = Modifier.fillMaxWidth()
        ) {
            Text("+ Add Set", color = Color(0xFF007AFF), fontSize = 14.sp)
        }
            }
        }
    }

    if (showSetTypeSelectorForIndex != null) {
        SetTypeSelectorBottomSheet(
            onTypeSelected = { type ->
                viewModel.updateRoutineExerciseSet(routineExercise, showSetTypeSelectorForIndex!!, type = type)
                showSetTypeSelectorForIndex = null
            },
            onRemoveSet = {
                viewModel.removeSetFromRoutineExercise(routineExercise, showSetTypeSelectorForIndex!!)
                showSetTypeSelectorForIndex = null
            },
            onDismiss = { showSetTypeSelectorForIndex = null }
        )

    }
}

@Composable
fun ActiveWorkoutContent(
    uiState: WorkoutUiState,
    viewModel: WorkoutViewModel,
    onRestTimerClick: () -> Unit,
    onViewInCodex: (String) -> Unit
) {
    val theme = LocalNeonTheme.current
    var showExercisePicker by remember { mutableStateOf(false) }
    var showAugmentPicker by remember { mutableStateOf(false) }
    var exerciseToReplace by remember { mutableStateOf<WorkoutLog?>(null) }
    var showActionMenuFor by remember { mutableStateOf<WorkoutLog?>(null) }
    var showSupersetMenuFor by remember { mutableStateOf<WorkoutLog?>(null) }
    val exerciseFamilies by viewModel.exerciseFamilies.collectAsState()
    val codexNavigation = onViewInCodex
    val lazyListState = rememberLazyListState()
    var hasRestoredScroll by remember(uiState.session?.id) { mutableStateOf(false) }

    LaunchedEffect(uiState.session?.id, uiState.logs.size, uiState.activeExerciseLogId) {
        if (!hasRestoredScroll && uiState.logs.isNotEmpty()) {
            hasRestoredScroll = true
            val targetLogId = resolveActiveExerciseLogId(
                logs = uiState.logs,
                currentActiveLogId = uiState.activeExerciseLogId,
                lastCompletedSetId = uiState.lastCompletedSetId
            )
            val targetIndex = if (targetLogId != null) {
                uiState.logs.indexOfFirst { it.first.id == targetLogId }
            } else -1
            if (targetIndex > 0 &&
                lazyListState.firstVisibleItemIndex == 0 &&
                lazyListState.firstVisibleItemScrollOffset == 0
            ) {
                lazyListState.scrollToItem(targetIndex)
            }
        }
    }

    LazyColumn(
        state = lazyListState,
        modifier = Modifier.fillMaxSize().imePadding(),
        contentPadding = PaddingValues(bottom = 200.dp)
    ) {
        items(uiState.logs, key = { it.first.id }) { (log, sets) ->
            WorkoutLogCard(
                log = log,
                sets = sets,
                viewModel = viewModel,
                onActionMenuClick = { showActionMenuFor = log },
                onRestTimerClick = onRestTimerClick,
                onViewInCodex = codexNavigation
            )
            Spacer(modifier = Modifier.height(24.dp))
        }

        item {
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(16.dp),
                horizontalArrangement = Arrangement.spacedBy(12.dp)
            ) {
                Button(
                    onClick = { 
                        exerciseToReplace = null
                        showExercisePicker = true 
                    },
                    modifier = Modifier
                        .weight(1f)
                        .height(48.dp),
                    colors = ButtonDefaults.buttonColors(containerColor = theme.surfaceRaised),
                    shape = RoundedCornerShape(8.dp)
                ) {
                    Text("Add Exercise", color = Color(0xFF007AFF), fontWeight = FontWeight.Bold)
                }

                Button(
                    onClick = { showAugmentPicker = true },
                    modifier = Modifier
                        .weight(1f)
                        .height(48.dp)
                        .border(1.dp, Color(0xFF00CCFF), RoundedCornerShape(8.dp)),
                    colors = ButtonDefaults.buttonColors(containerColor = theme.surface),
                    shape = RoundedCornerShape(8.dp)
                ) {
                    Icon(Icons.Default.Bolt, contentDescription = null, tint = Color(0xFF00CCFF), modifier = Modifier.size(20.dp))
                    Spacer(modifier = Modifier.width(8.dp))
                    Text("Augment", color = Color(0xFF00CCFF), fontWeight = FontWeight.Bold)
                }
            }
        }
    }

    if (showActionMenuFor != null) {
        val isPrescriptiveAugment = remember(showActionMenuFor, uiState.augments, uiState.exploreAugments) {
            showActionMenuFor?.augmentId != null && (uiState.augments + uiState.exploreAugments).any { it.id == showActionMenuFor?.augmentId && (it.isSystem) }
        }
        val isMandatoryGoal = uiState.session?.protocol == WorkoutProtocol.CYBER_CRAPP || isPrescriptiveAugment

        WorkoutExerciseActionMenu(
            workoutLog = showActionMenuFor!!,
            isMandatoryGoal = isMandatoryGoal,
            onReorder = { 
                viewModel.startReordering()
                showActionMenuFor = null
            },
            onReplace = {
                exerciseToReplace = showActionMenuFor
                showExercisePicker = true
                showActionMenuFor = null
            },
            onSubstitute = {
                viewModel.startSubstitution(showActionMenuFor!!.exerciseId)
                showActionMenuFor = null
            },
            onAddSuperset = { 
                showSupersetMenuFor = showActionMenuFor
                showActionMenuFor = null
            },
            onToggleGoalReps = {
                viewModel.toggleGoalReps(showActionMenuFor!!)
            },
            onRemove = {
                viewModel.removeWorkoutLog(showActionMenuFor!!)
                showActionMenuFor = null
            },
            onDismiss = { showActionMenuFor = null }
        )
    }

    if (showSupersetMenuFor != null) {
        SupersetSelectionMenu(
            sourceLog = showSupersetMenuFor!!,
            allLogs = uiState.logs.map { it.first },
            onLogSelected = { targetLog: WorkoutLog ->
                viewModel.createSuperset(showSupersetMenuFor!!, targetLog)
                showSupersetMenuFor = null
            },
            onDismiss = { showSupersetMenuFor = null }
        )
    }

    if (showExercisePicker) {
        Dialog(onDismissRequest = { showExercisePicker = false }) {
            Surface(
                modifier = Modifier.fillMaxSize(),
                color = MaterialTheme.colorScheme.onPrimary
            ) {
                ExercisePicker(
                    uiState = uiState,
                    families = exerciseFamilies,
                    onSearchChange = { viewModel.updateExerciseSearch(it) },
                    onDetailClick = { viewModel.showExerciseDetail(it) },
                    onSelect = {
                        if (exerciseToReplace != null) {
                            viewModel.replaceWorkoutLog(exerciseToReplace!!, it)
                            exerciseToReplace = null
                        } else {
                            viewModel.selectExercise(it)
                        }
                        showExercisePicker = false
                    },
                    onSelectFamily = { viewModel.selectFamilyInPicker(it) },
                    onToggleShowAll = { viewModel.toggleShowAllVariants(it) },
                    onSaveCustomExercise = { name: String, muscle: String, equip: String, desc: String ->
                        viewModel.saveCustomExercise(name, muscle, equip, desc)
                    },
                    onDismiss = { 
                        showExercisePicker = false
                        exerciseToReplace = null
                    }
                )
            }
        }
    }

    if (showAugmentPicker) {
        Dialog(onDismissRequest = { showAugmentPicker = false }) {
            Surface(
                modifier = Modifier.fillMaxSize(),
                color = MaterialTheme.colorScheme.onPrimary
            ) {
                AugmentPicker(
                    myAugments = uiState.augments,
                    libraryAugments = uiState.exploreAugments,
                    onSelect = {
                        viewModel.injectAugment(it)
                        showAugmentPicker = false
                    },
                    onDismiss = { showAugmentPicker = false }
                )
            }
        }

    }
}

@Composable
fun AugmentPicker(
    myAugments: List<WorkoutAugment>,
    libraryAugments: List<WorkoutAugment>,
    onSelect: (WorkoutAugment) -> Unit,
    onDismiss: () -> Unit
) {
    val theme = LocalNeonTheme.current
    var showLibrary by remember { mutableStateOf(false) }

    Column(modifier = Modifier.fillMaxSize().background(MaterialTheme.colorScheme.background)) {
        // Header
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = 16.dp, vertical = 12.dp),
            horizontalArrangement = Arrangement.SpaceBetween,
            verticalAlignment = Alignment.CenterVertically
        ) {
            Text(
                "Cancel",
                color = Color(0xFF007AFF),
                modifier = Modifier.clickable { onDismiss() }
            )
            Text(
                "Select Augment",
                color = MaterialTheme.colorScheme.onSurface,
                fontWeight = FontWeight.Bold,
                fontSize = 17.sp
            )
            Box(Modifier.size(48.dp))
        }

        LazyColumn(
            modifier = Modifier.fillMaxSize(),
            contentPadding = PaddingValues(16.dp),
            verticalArrangement = Arrangement.spacedBy(16.dp)
        ) {
            if (myAugments.isNotEmpty()) {
                item {
                    Text(
                        "MY SUB-PROTOCOLS",
                        color = theme.inkMuted,
                        fontSize = 12.sp,
                        fontWeight = FontWeight.Bold,
                        modifier = Modifier.padding(bottom = 8.dp)
                    )
                }

                items(myAugments) { augment ->
                    AugmentPickerItem(augment, onSelect)
                }
            }

            item {
                Spacer(modifier = Modifier.height(16.dp))
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .clickable { showLibrary = !showLibrary }
                        .padding(vertical = 8.dp),
                    horizontalArrangement = Arrangement.SpaceBetween,
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Text(
                        "LIBRARY / EXPLORE",
                        color = Color(0xFF00CCFF),
                        fontSize = 12.sp,
                        fontWeight = FontWeight.Bold
                    )
                    Icon(
                        if (showLibrary) Icons.Default.ArrowDropDown else Icons.AutoMirrored.Filled.ArrowRight,
                        contentDescription = null,
                        tint = Color(0xFF00CCFF)
                    )
                }
            }

            if (showLibrary) {
                items(libraryAugments) { augment ->
                    AugmentPickerItem(augment, onSelect)
                }
            }
        }

    }
}

@Composable
fun AugmentPickerItem(augment: WorkoutAugment, onSelect: (WorkoutAugment) -> Unit) {
    val theme = LocalNeonTheme.current
    val color = Color(android.graphics.Color.parseColor(augment.colorHex))
    Surface(
        modifier = Modifier
            .fillMaxWidth()
            .clickable { onSelect(augment) },
        color = theme.surfaceRaised,
        shape = RoundedCornerShape(12.dp),
        border = BorderStroke(1.dp, color.copy(alpha = 0.5f))
    ) {
        Column(modifier = Modifier.padding(16.dp)) {
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically
            ) {
                Text(
                    augment.name,
                    color = MaterialTheme.colorScheme.onSurface,
                    fontSize = 18.sp,
                    fontWeight = FontWeight.Bold
                )
                Box(
                    modifier = Modifier
                        .background(color.copy(alpha = 0.2f), RoundedCornerShape(4.dp))
                        .padding(horizontal = 8.dp, vertical = 4.dp)
                ) {
                    Text(
                        augment.focusBodyPart.uppercase(),
                        color = color,
                        fontSize = 10.sp,
                        fontWeight = FontWeight.Black
                    )
                }
            }
            Spacer(modifier = Modifier.height(8.dp))
            Text(
                augment.exercises.joinToString(" • ") { it.exercise.name },
                color = theme.inkMuted,
                fontSize = 13.sp
            )
        }

    }
}



@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun SupersetSelectionMenu(
    sourceLog: WorkoutLog,
    allLogs: List<WorkoutLog>,
    onLogSelected: (WorkoutLog) -> Unit,
    onDismiss: () -> Unit
) {
    val theme = LocalNeonTheme.current
    ModalBottomSheet(
        onDismissRequest = onDismiss,
        containerColor = theme.surfaceRaised,
        dragHandle = { BottomSheetDefaults.DragHandle(color = theme.inkMuted) }
    ) {
        Column(modifier = Modifier.padding(bottom = 32.dp)) {
            Column(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(vertical = 16.dp),
                horizontalAlignment = Alignment.CenterHorizontally
            ) {
                Text(
                    "Superset",
                    color = MaterialTheme.colorScheme.onSurface,
                    fontSize = 18.sp,
                    fontWeight = FontWeight.Bold
                )
                Text(
                    "Superset ${sourceLog.exerciseName} with...",
                    color = theme.inkMuted,
                    fontSize = 14.sp
                )
            }

            Spacer(modifier = Modifier.height(16.dp))

            allLogs.forEach { log ->
                val isSource = log.id == sourceLog.id
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .clickable(enabled = !isSource) { onLogSelected(log) }
                        .padding(horizontal = 24.dp, vertical = 16.dp),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.SpaceBetween
                ) {
                    Text(
                        text = log.exerciseName,
                        color = if (isSource) MaterialTheme.colorScheme.onSurface.copy(alpha = 0.5f) else MaterialTheme.colorScheme.onSurface,
                        fontSize = 16.sp,
                        modifier = Modifier.weight(1f)
                    )
                    if (isSource) {
                        Icon(
                            Icons.Default.Check,
                            contentDescription = null,
                            tint = Color(0xFF007AFF),
                            modifier = Modifier.size(24.dp)
                        )
                    }
                }
                HorizontalDivider(color = theme.inkMuted.copy(alpha = 0.1f), modifier = Modifier.padding(horizontal = 24.dp))
            }
        }

    }
}



@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun WorkoutRoutineActionMenu(
    routine: WorkoutRoutine,
    onShare: () -> Unit,
    onDuplicate: () -> Unit,
    onEdit: () -> Unit,
    onDelete: () -> Unit,
    onDismiss: () -> Unit
) {
    val theme = LocalNeonTheme.current
    ModalBottomSheet(
        onDismissRequest = onDismiss,
        containerColor = theme.surfaceRaised,
        dragHandle = { BottomSheetDefaults.DragHandle(color = theme.inkMuted) }
    ) {
        Column(modifier = Modifier.padding(bottom = 32.dp)) {
            Column(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(vertical = 8.dp),
                horizontalAlignment = Alignment.CenterHorizontally
            ) {
                Text(
                    routine.name,
                    color = MaterialTheme.colorScheme.onSurface,
                    fontSize = 18.sp,
                    fontWeight = FontWeight.Bold
                )
            }
            
            ActionMenuItem(
                icon = Icons.Default.Share,
                label = "Share Routine",
                onClick = {
                    onShare()
                    onDismiss()
                }
            )
            ActionMenuItem(
                icon = Icons.Default.ContentCopy,
                label = "Duplicate Routine",
                onClick = {
                    onDuplicate()
                    onDismiss()
                }
            )
            ActionMenuItem(
                icon = Icons.Default.Edit,
                label = "Edit Routine",
                onClick = {
                    onEdit()
                    onDismiss()
                }
            )
            
            HorizontalDivider(color = theme.inkMuted.copy(alpha = 0.2f))
            
            ActionMenuItem(
                icon = Icons.Default.Close,
                label = "Delete Routine",
                color = Color.Red,
                onClick = {
                    onDelete()
                    onDismiss()
                }
            )
        }

    }
}



@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun WorkoutAugmentActionMenu(
    augment: WorkoutAugment,
    activation: AugmentActivation? = null,
    onShare: () -> Unit,
    onDuplicate: () -> Unit,
    onEdit: () -> Unit,
    onToggleLibrary: () -> Unit,
    onSchedule: () -> Unit,
    onPause: (AugmentActivation) -> Unit,
    onEnd: (AugmentActivation) -> Unit,
    onDelete: () -> Unit,
    onDismiss: () -> Unit
) {
    val theme = LocalNeonTheme.current
    ModalBottomSheet(
        onDismissRequest = onDismiss,
        containerColor = theme.surfaceRaised,
        dragHandle = { BottomSheetDefaults.DragHandle(color = theme.inkMuted) }
    ) {
        Column(modifier = Modifier.padding(bottom = 32.dp)) {
            Column(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(vertical = 8.dp),
                horizontalAlignment = Alignment.CenterHorizontally
            ) {
                Text(
                    augment.name,
                    color = MaterialTheme.colorScheme.onSurface,
                    fontSize = 18.sp,
                    fontWeight = FontWeight.Bold
                )
            }
            
            if (activation != null) {
                if (activation.status == AugmentActivationStatus.ACTIVE) {
                    ActionMenuItem(
                        icon = Icons.Default.Pause,
                        label = "Pause Activation",
                        onClick = {
                            onPause(activation)
                            onDismiss()
                        }
                    )
                } else if (activation.status == AugmentActivationStatus.PAUSED) {
                    ActionMenuItem(
                        icon = Icons.Default.PlayArrow,
                        label = "Resume Activation",
                        onClick = {
                            onSchedule() // Re-use schedule/setup sheet to resume
                            onDismiss()
                        }
                    )
                }
                
                ActionMenuItem(
                    icon = Icons.Default.Stop,
                    label = "End Activation",
                    onClick = {
                        onEnd(activation)
                        onDismiss()
                    }
                )
                HorizontalDivider(color = theme.inkMuted.copy(alpha = 0.2f))
            }

            ActionMenuItem(
                icon = if (augment.isAddedToLibrary) Icons.Default.RemoveCircleOutline else Icons.Default.AddCircleOutline,
                label = if (augment.isAddedToLibrary) "Remove from My Sub-Protocols" else "Add to My Sub-Protocols",
                onClick = {
                    onToggleLibrary()
                    onDismiss()
                }
            )
            ActionMenuItem(
                icon = Icons.Default.Share,
                label = "Share Sub Protocol",
                onClick = {
                    onShare()
                    onDismiss()
                }
            )
            ActionMenuItem(
                icon = Icons.Default.ContentCopy,
                label = "Duplicate Sub Protocol",
                onClick = {
                    onDuplicate()
                    onDismiss()
                }
            )
            ActionMenuItem(
                icon = Icons.Default.Edit,
                label = "Edit Sub Protocol",
                onClick = {
                    onEdit()
                    onDismiss()
                }
            )
            ActionMenuItem(
                icon = Icons.Default.CalendarMonth,
                label = if (activation == null) "Setup & Activate" else "Update Schedule",
                onClick = {
                    onSchedule()
                    onDismiss()
                }
            )
            
            HorizontalDivider(color = theme.inkMuted.copy(alpha = 0.2f))
            
            ActionMenuItem(
                icon = Icons.Default.Close,
                label = "Delete Sub Protocol",
                color = Color.Red,
                onClick = {
                    onDelete()
                    onDismiss()
                }
            )
        }
    }
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun WorkoutExerciseActionMenu(
    workoutLog: WorkoutLog,
    isMandatoryGoal: Boolean,
    onReorder: () -> Unit,
    onReplace: () -> Unit,
    onSubstitute: () -> Unit,
    onAddSuperset: () -> Unit,
    onToggleGoalReps: () -> Unit,
    onRemove: () -> Unit,
    onDismiss: () -> Unit
) {
    val theme = LocalNeonTheme.current
    ModalBottomSheet(
        onDismissRequest = onDismiss,
        containerColor = theme.surfaceRaised,
        dragHandle = { BottomSheetDefaults.DragHandle(color = theme.inkMuted) }
    ) {
        Column(modifier = Modifier.padding(bottom = 32.dp)) {
            ActionMenuItem(
                icon = Icons.Default.SwapVert,
                label = "Reorder Exercises",
                onClick = {
                    onReorder()
                    onDismiss()
                }
            )
            ActionMenuItem(
                icon = Icons.Default.Refresh,
                label = "Replace Exercise",
                onClick = {
                    onReplace()
                }
            )
            ActionMenuItem(
                icon = Icons.Default.Autorenew,
                label = "Substitute (Force Rotation)",
                onClick = {
                    onSubstitute()
                    onDismiss()
                }
            )
            ActionMenuItem(
                icon = Icons.Default.Link,
                label = "PAIR LIFTS",
                onClick = {
                    onAddSuperset()
                    onDismiss()
                }
            )
            Text(
                "Pair two lifts. Not a program.",
                color = theme.inkMuted,
                fontSize = 11.sp,
                modifier = Modifier.padding(horizontal = 64.dp, vertical = 0.dp)
            )
            Spacer(Modifier.height(16.dp))

            if (!isMandatoryGoal) {
                ActionMenuItem(
                    icon = if (workoutLog.showGoalReps) Icons.Default.VisibilityOff else Icons.Default.Visibility,
                    label = if (workoutLog.showGoalReps) "Hide Goal Reps" else "Show Goal Reps",
                    onClick = {
                        onToggleGoalReps()
                        onDismiss()
                    }
                )
            }
            
            HorizontalDivider(color = theme.inkMuted.copy(alpha = 0.2f))
            
            ActionMenuItem(
                icon = Icons.Default.Close,
                label = "Remove Exercise",
                color = Color.Red,
                onClick = {
                    onRemove()
                }
            )
        }

    }
}

@Composable
fun ReorderExercisesScreen(
    uiState: WorkoutUiState,
    onBack: () -> Unit,
    onMove: (Int, Int) -> Unit,
    onRemove: (WorkoutLog) -> Unit,
    onDone: () -> Unit,
    onCommitOrder: () -> Unit = {}
) {
    val logs = uiState.logs
    val lazyListState = rememberLazyListState()
    val canReorder = logs.size > 1
    val dragDropState = rememberRoutineExerciseDragDropState(
        lazyListState = lazyListState,
        itemCount = logs.size,
        onMove = onMove,
        onDragFinished = onCommitOrder
    )

    val moveWithArrow: (Int, Int) -> Unit = { from, to ->
        val firstVisibleIndex = lazyListState.firstVisibleItemIndex
        val firstVisibleOffset = lazyListState.firstVisibleItemScrollOffset
        onMove(from, to)
        onCommitOrder()
        if (from == firstVisibleIndex || to == firstVisibleIndex) {
            lazyListState.requestScrollToItem(firstVisibleIndex, firstVisibleOffset)
        }
    }

    Column(
        modifier = Modifier
            .fillMaxSize()
            .statusBarsPadding()
            .background(MaterialTheme.colorScheme.background)
    ) {
        // Header
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = 16.dp, vertical = 12.dp),
            horizontalArrangement = Arrangement.SpaceBetween,
            verticalAlignment = Alignment.CenterVertically
        ) {
            IconButton(onClick = onBack) {
                Icon(Icons.AutoMirrored.Filled.ArrowBack, contentDescription = "Back", tint = MaterialTheme.colorScheme.onSurface)
            }
            Text(
                "Reorder",
                color = MaterialTheme.colorScheme.onSurface,
                fontWeight = FontWeight.Bold,
                fontSize = 17.sp
            )
            Box(Modifier.size(48.dp)) // Spacer for center alignment
        }

        Spacer(modifier = Modifier.height(8.dp))

        // Exercise List
        LazyColumn(
            state = lazyListState,
            userScrollEnabled = !dragDropState.isDragging,
            modifier = Modifier
                .weight(1f)
                .onGloballyPositioned { dragDropState.onListPositioned(it) },
            contentPadding = PaddingValues(top = 8.dp, bottom = 16.dp)
        ) {
            itemsIndexed(
                items = logs,
                key = { _, item -> item.first.id }
            ) { index, logPair ->
                val log = logPair.first
                val itemKey = log.id
                val isDragged = dragDropState.isItemDragged(itemKey)
                val exercise = remember(uiState.availableExercises, log.exerciseId) {
                    uiState.availableExercises.find { it.id == log.exerciseId }
                }

                ReorderExerciseItem(
                    log = log,
                    exercise = exercise,
                    isDragged = isDragged,
                    canMoveUp = index > 0,
                    canMoveDown = index < logs.size - 1,
                    modifier = Modifier
                        .animateItem(
                            placementSpec = if (isDragged) {
                                null
                            } else {
                                spring(
                                    stiffness = Spring.StiffnessMediumLow,
                                    visibilityThreshold = IntOffset(1, 1)
                                )
                            }
                        )
                        .zIndex(if (isDragged) 1f else 0f)
                        .graphicsLayer {
                            translationY = if (isDragged) dragDropState.itemDisplacement(itemKey) else 0f
                            scaleX = if (isDragged) 1.02f else 1f
                            scaleY = if (isDragged) 1.02f else 1f
                        },
                    rowLongPressModifier = Modifier.routineExerciseLongPressDrag(
                        key = itemKey,
                        enabled = canReorder,
                        dragDropState = dragDropState
                    ),
                    dragHandleModifier = Modifier.routineExerciseDragHandle(
                        key = itemKey,
                        enabled = canReorder,
                        dragDropState = dragDropState
                    ),
                    onRemove = { onRemove(log) },
                    onMoveUp = { if (index > 0) moveWithArrow(index, index - 1) },
                    onMoveDown = { if (index < logs.size - 1) moveWithArrow(index, index + 1) }
                )
            }
        }

        // Done Button - Fixed squish with padding and explicit height
        Box(
            modifier = Modifier
                .fillMaxWidth()
                .padding(16.dp)
                .navigationBarsPadding()
        ) {
            Button(
                onClick = onDone,
                modifier = Modifier
                    .fillMaxWidth()
                    .height(50.dp),
                colors = ButtonDefaults.buttonColors(containerColor = Color(0xFF007AFF)),
                shape = RoundedCornerShape(12.dp)
            ) {
                Text("Done", color = MaterialTheme.colorScheme.onSurface, fontWeight = FontWeight.Bold, fontSize = 17.sp)
            }
        }

    }
}

@Composable
fun ReorderExerciseItem(
    log: WorkoutLog,
    exercise: Exercise?,
    modifier: Modifier = Modifier,
    isDragged: Boolean = false,
    canMoveUp: Boolean = true,
    canMoveDown: Boolean = true,
    rowLongPressModifier: Modifier = Modifier,
    dragHandleModifier: Modifier = Modifier,
    onRemove: () -> Unit,
    onMoveUp: () -> Unit,
    onMoveDown: () -> Unit
) {
    val theme = LocalNeonTheme.current
    val dragAccent = Color(0xFF007AFF)

    Box(
        modifier = modifier
            .fillMaxWidth()
            .padding(horizontal = 8.dp, vertical = 2.dp)
    ) {
        Surface(
            modifier = Modifier
                .fillMaxWidth()
                .then(rowLongPressModifier),
            color = if (isDragged) theme.surfaceRaised else MaterialTheme.colorScheme.background,
            shape = RoundedCornerShape(12.dp),
            shadowElevation = if (isDragged) 10.dp else 0.dp,
            border = if (isDragged) BorderStroke(1.5.dp, dragAccent) else null
        ) {
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(vertical = 10.dp, horizontal = 8.dp),
                verticalAlignment = Alignment.CenterVertically
            ) {
                // Remove button
                IconButton(onClick = onRemove, modifier = Modifier.size(28.dp)) {
                    Icon(
                        Icons.Default.RemoveCircle,
                        contentDescription = "Remove",
                        tint = Color(0xFFEB5757),
                        modifier = Modifier.size(24.dp)
                    )
                }

                Spacer(modifier = Modifier.width(12.dp))

                // Thumbnail
                val exerciseIcon = when (exercise?.equipment?.firstOrNull()) {
                    "Cable", "Plate Loaded" -> Icons.Default.SettingsInputComponent
                    "Bodyweight", "Weighted" -> Icons.AutoMirrored.Filled.DirectionsRun
                    else -> Icons.Default.FitnessCenter
                }
                Box(
                    modifier = Modifier
                        .size(48.dp)
                        .background(MaterialTheme.colorScheme.onSurface, CircleShape),
                    contentAlignment = Alignment.Center
                ) {
                    Icon(exerciseIcon, contentDescription = null, tint = MaterialTheme.colorScheme.onPrimary, modifier = Modifier.size(24.dp))
                }

                Spacer(modifier = Modifier.width(16.dp))

                // Exercise Name
                Text(
                    log.exerciseName,
                    color = MaterialTheme.colorScheme.onSurface,
                    fontSize = 17.sp,
                    fontWeight = FontWeight.Normal,
                    modifier = Modifier.weight(1f)
                )

                // Navigation Controls (Arrows) + Drag Handle
                Row(verticalAlignment = Alignment.CenterVertically) {
                    IconButton(
                        onClick = onMoveUp,
                        enabled = canMoveUp,
                        modifier = Modifier.size(32.dp)
                    ) {
                        Icon(
                            Icons.Default.KeyboardArrowUp,
                            contentDescription = "Move Up",
                            tint = if (canMoveUp) theme.inkMuted else theme.inkMuted.copy(alpha = 0.25f)
                        )
                    }
                    IconButton(
                        onClick = onMoveDown,
                        enabled = canMoveDown,
                        modifier = Modifier.size(32.dp)
                    ) {
                        Icon(
                            Icons.Default.KeyboardArrowDown,
                            contentDescription = "Move Down",
                            tint = if (canMoveDown) theme.inkMuted else theme.inkMuted.copy(alpha = 0.25f)
                        )
                    }

                    Spacer(modifier = Modifier.width(4.dp))

                    Box(
                        modifier = Modifier
                            .size(40.dp)
                            .then(dragHandleModifier),
                        contentAlignment = Alignment.Center
                    ) {
                        Icon(
                            Icons.Default.DragIndicator,
                            contentDescription = "Drag to reorder ${log.exerciseName}",
                            tint = if (isDragged) dragAccent else theme.inkMuted.copy(alpha = 0.7f),
                            modifier = Modifier.size(24.dp)
                        )
                    }
                }
            }
        }
    }
}

@Composable
fun ActionMenuItem(
    icon: androidx.compose.ui.graphics.vector.ImageVector,
    label: String,
    color: Color = MaterialTheme.colorScheme.onSurface,
    onClick: () -> Unit
) {
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .clickable { onClick() }
            .padding(horizontal = 24.dp, vertical = 16.dp),
        verticalAlignment = Alignment.CenterVertically
    ) {
        Icon(icon, contentDescription = null, tint = color, modifier = Modifier.size(24.dp))
        Spacer(modifier = Modifier.width(16.dp))
        Text(label, color = color, fontSize = 16.sp)

    }
}

@OptIn(ExperimentalLayoutApi::class)
@Composable
fun ExercisePicker(
    uiState: WorkoutUiState,
    families: List<ExerciseFamily>,
    onSearchChange: (String) -> Unit,
    onDetailClick: (Exercise) -> Unit,
    onSelect: (Exercise) -> Unit,
    onSelectFamily: (String?) -> Unit,
    onToggleShowAll: (Boolean) -> Unit,
    onSaveCustomExercise: (String, String, String, String) -> Unit,
    onDismiss: () -> Unit
) {
    val theme = LocalNeonTheme.current
    var showCustomExerciseForm by remember { mutableStateOf(false) }

    if (showCustomExerciseForm) {
        CustomExerciseForm(
            onSave = { name: String, muscle: String, equip: String, desc: String ->
                onSaveCustomExercise(name, muscle, equip, desc)
                showCustomExerciseForm = false
            },
            onDismiss = { showCustomExerciseForm = false }
        )
    }

    Column(
        modifier = Modifier
            .fillMaxSize()
            .background(MaterialTheme.colorScheme.background)
    ) {
        // Header
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = 16.dp, vertical = 12.dp),
            horizontalArrangement = Arrangement.SpaceBetween,
            verticalAlignment = Alignment.CenterVertically
        ) {
            Text(
                if (uiState.selectedFamilyIdInPicker != null) "Back" else "Cancel",
                color = Color(0xFF007AFF),
                modifier = Modifier.clickable { 
                    if (uiState.selectedFamilyIdInPicker != null) onSelectFamily(null) else onDismiss() 
                },
                fontSize = 16.sp
            )
            Text(
                if (uiState.selectedFamilyIdInPicker != null) "Select Variant" else "Add Exercise",
                color = MaterialTheme.colorScheme.onSurface,
                fontWeight = FontWeight.Bold,
                fontSize = 17.sp
            )
            Text(
                "Create",
                color = Color(0xFF007AFF),
                modifier = Modifier.clickable { showCustomExerciseForm = true },
                fontSize = 16.sp
            )
        }

        // Search Bar
        TextField(
            value = uiState.exerciseSearchQuery,
            onValueChange = onSearchChange,
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = 16.dp)
                .heightIn(min = 44.dp),
            placeholder = { Text("Search family or variant...", color = theme.inkMuted, fontSize = 14.sp) },
            leadingIcon = { Icon(Icons.Default.Search, contentDescription = null, tint = theme.inkMuted) },
            colors = TextFieldDefaults.colors(
                focusedContainerColor = theme.surfaceRaised,
                unfocusedContainerColor = theme.surfaceRaised,
                focusedIndicatorColor = Color.Transparent,
                unfocusedIndicatorColor = Color.Transparent
            ),
            shape = RoundedCornerShape(10.dp),
            singleLine = true
        )

        Spacer(modifier = Modifier.height(10.dp))

        // Mode Toggle
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = 16.dp),
            horizontalArrangement = Arrangement.spacedBy(8.dp),
            verticalAlignment = Alignment.CenterVertically
        ) {
            FilterChip(
                selected = !uiState.isShowingAllVariants,
                onClick = { onToggleShowAll(false) },
                label = { Text("FAMILIES") },
                colors = FilterChipDefaults.filterChipColors(
                    selectedContainerColor = Color(0xFF007AFF).copy(alpha = 0.2f),
                    selectedLabelColor = Color(0xFF007AFF)
                )
            )
            FilterChip(
                selected = uiState.isShowingAllVariants,
                onClick = { onToggleShowAll(true) },
                label = { Text("ALL VARIANTS") },
                colors = FilterChipDefaults.filterChipColors(
                    selectedContainerColor = MaterialTheme.colorScheme.primary.copy(alpha = 0.2f),
                    selectedLabelColor = MaterialTheme.colorScheme.primary
                )
            )
        }

        Spacer(modifier = Modifier.height(12.dp))

        val selectedFamily = remember(uiState.selectedFamilyIdInPicker, families) {
            families.find { it.id == uiState.selectedFamilyIdInPicker }
        }

        Box(modifier = Modifier.weight(1f)) {
            if (selectedFamily != null) {
                VariantSelector(
                    family = selectedFamily,
                    onSelect = onSelect,
                    onDetailClick = onDetailClick
                )
            } else if (uiState.isShowingAllVariants || uiState.exerciseSearchQuery.length > 1) {
                AllVariantsList(
                    families = families,
                    onSelect = onSelect,
                    onDetailClick = onDetailClick
                )
            } else {
                LazyColumn(
                    modifier = Modifier.fillMaxSize(),
                    contentPadding = PaddingValues(bottom = 32.dp)
                ) {
                    items(families, key = { it.id }) { family ->
                        ExerciseFamilyItem(
                            family = family,
                            onClick = { onSelectFamily(family.id) }
                        )
                    }
                }
            }
        }
    }
}

@Composable
fun ExerciseFamilyItem(family: ExerciseFamily, onClick: () -> Unit) {
    val theme = LocalNeonTheme.current
    Column(
        modifier = Modifier
            .fillMaxWidth()
            .clickable { onClick() }
    ) {
        Row(
            modifier = Modifier.padding(16.dp),
            verticalAlignment = Alignment.CenterVertically
        ) {
            val primary = family.variants.find { it.isPrimaryVariant } ?: family.variants.firstOrNull()
            val exerciseIcon = when (primary?.equipment?.firstOrNull()) {
                "Cable", "Plate Loaded" -> Icons.Default.SettingsInputComponent
                "Bodyweight", "Weighted" -> Icons.AutoMirrored.Filled.DirectionsRun
                else -> Icons.Default.FitnessCenter
            }
            Box(
                modifier = Modifier.size(48.dp).background(MaterialTheme.colorScheme.onSurface.copy(alpha = 0.1f), CircleShape),
                contentAlignment = Alignment.Center
            ) {
                Icon(exerciseIcon, contentDescription = null, tint = MaterialTheme.colorScheme.onSurface, modifier = Modifier.size(24.dp))
            }
            Spacer(modifier = Modifier.width(16.dp))
            Column(modifier = Modifier.weight(1f)) {
                Text(family.name.uppercase(), color = MaterialTheme.colorScheme.onSurface, fontWeight = FontWeight.Black, fontSize = 16.sp, letterSpacing = 1.sp)
                Text("${family.variants.size} implements", color = theme.inkMuted, fontSize = 12.sp)
            }
            Icon(Icons.AutoMirrored.Filled.ArrowForward, contentDescription = null, tint = theme.hairline)
        }
        HorizontalDivider(modifier = Modifier.padding(start = 80.dp), color = theme.hairline.copy(alpha = 0.5f), thickness = 0.5.dp)
    }
}

@OptIn(ExperimentalLayoutApi::class)
@Composable
fun VariantSelector(
    family: ExerciseFamily,
    onSelect: (Exercise) -> Unit,
    onDetailClick: (Exercise) -> Unit
) {
    val theme = LocalNeonTheme.current
    var selectedImplement by remember { mutableStateOf<Implement?>(family.variants.firstOrNull()?.implement) }
    
    val implements = remember(family) { family.variants.map { it.implement }.distinct() }
    val variantsForImplement = remember(family, selectedImplement) {
        family.variants.filter { it.implement == selectedImplement }
    }
    val stances = remember(variantsForImplement) { variantsForImplement.map { it.stance }.distinct() }
    var selectedStance by remember(selectedImplement) { 
        mutableStateOf<Stance?>(variantsForImplement.find { it.isPrimaryVariant }?.stance ?: stances.firstOrNull()) 
    }
    
    val finalVariant = remember(variantsForImplement, selectedStance) {
        variantsForImplement.find { it.stance == selectedStance } ?: variantsForImplement.firstOrNull()
    }

    Column(modifier = Modifier.fillMaxSize().padding(16.dp)) {
        Text("1. CHOOSE IMPLEMENT", color = theme.inkMuted, fontSize = 10.sp, fontWeight = FontWeight.Black, letterSpacing = 1.sp)
        Spacer(Modifier.height(8.dp))
        FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
            implements.forEach { imp ->
                val isSelected = selectedImplement == imp
                FilterChip(
                    selected = isSelected,
                    onClick = { selectedImplement = imp },
                    label = { Text(imp.name.replace("_", " ")) },
                    colors = FilterChipDefaults.filterChipColors(
                        selectedContainerColor = MaterialTheme.colorScheme.primary.copy(alpha = 0.2f),
                        selectedLabelColor = MaterialTheme.colorScheme.primary
                    )
                )
            }
        }

        if (stances.size > 1) {
            Spacer(Modifier.height(24.dp))
            Text("2. CHOOSE STANCE", color = theme.inkMuted, fontSize = 10.sp, fontWeight = FontWeight.Black, letterSpacing = 1.sp)
            Spacer(Modifier.height(8.dp))
            FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                stances.forEach { stance ->
                    val isSelected = selectedStance == stance
                    FilterChip(
                        selected = isSelected,
                        onClick = { selectedStance = stance },
                        label = { Text(stance.name.replace("_", " ")) },
                        colors = FilterChipDefaults.filterChipColors(
                            selectedContainerColor = Color(0xFF00CCFF).copy(alpha = 0.2f),
                            selectedLabelColor = Color(0xFF00CCFF)
                        )
                    )
                }
            }
        }

        Spacer(modifier = Modifier.weight(1f))

        if (finalVariant != null) {
            Surface(
                modifier = Modifier.fillMaxWidth(),
                color = theme.surfaceRaised,
                shape = RoundedCornerShape(12.dp),
                border = BorderStroke(1.dp, MaterialTheme.colorScheme.primary.copy(alpha = 0.3f))
            ) {
                Row(modifier = Modifier.padding(16.dp), verticalAlignment = Alignment.CenterVertically) {
                    Column(modifier = Modifier.weight(1f)) {
                        Text(finalVariant.name.uppercase(), color = MaterialTheme.colorScheme.onSurface, fontWeight = FontWeight.Black, fontSize = 16.sp)
                        val details = buildString {
                            append(finalVariant.stance.name.replace("_", " "))
                            append(" · ")
                            append(finalVariant.specialtyBar ?: finalVariant.implement.name.replace("_", " "))
                        }
                        Text(details, color = theme.inkMuted, fontSize = 12.sp)
                    }
                    IconButton(onClick = { onDetailClick(finalVariant) }) {
                        Icon(Icons.Default.Info, contentDescription = "Info", tint = theme.inkMuted)
                    }
                    Button(
                        onClick = { onSelect(finalVariant) },
                        colors = ButtonDefaults.buttonColors(containerColor = MaterialTheme.colorScheme.primary),
                        shape = RoundedCornerShape(8.dp)
                    ) {
                        Text("ADD TO SESSION", color = MaterialTheme.colorScheme.onPrimary, fontWeight = FontWeight.Black)
                    }
                }
            }
        }
    }
}

@Composable
fun AllVariantsList(
    families: List<ExerciseFamily>,
    onSelect: (Exercise) -> Unit,
    onDetailClick: (Exercise) -> Unit
) {
    val allVariants = remember(families) { families.flatMap { it.variants }.distinctBy { it.id }.sortedBy { it.name } }
    LazyColumn(modifier = Modifier.fillMaxSize()) {
        items(allVariants, key = { it.id }) { variant ->
            ExerciseListItem(
                exercise = variant,
                onDetailClick = { onDetailClick(it) },
                onSelect = { onSelect(variant) }
            )
        }
    }
}

@Composable
fun FilterButton(label: String, onClick: () -> Unit, modifier: Modifier = Modifier) {
    val theme = LocalNeonTheme.current
    Surface(
        modifier = modifier
            .height(36.dp)
            .clickable { onClick() },
        color = theme.surfaceRaised,
        shape = RoundedCornerShape(8.dp)
    ) {
        Row(
            modifier = Modifier.fillMaxSize(),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.Center
        ) {
            Text(label, color = MaterialTheme.colorScheme.onSurface, fontSize = 14.sp)
            Icon(Icons.Default.ArrowDropDown, contentDescription = null, tint = theme.inkMuted)
        }

    }
}

@Composable
fun ExerciseListItem(exercise: Exercise, onDetailClick: (Exercise) -> Unit, onSelect: () -> Unit) {
    val theme = LocalNeonTheme.current
    Column(
        modifier = Modifier
            .fillMaxWidth()
    ) {
        Row(
            modifier = Modifier
                .padding(16.dp)
                .fillMaxWidth()
                .clickable { onSelect() },
            verticalAlignment = Alignment.CenterVertically
        ) {
            // Exercise Icon/Image
            val exerciseIcon = when (exercise.equipment.firstOrNull()) {
                "Cable", "Plate Loaded" -> Icons.Default.SettingsInputComponent
                "Bodyweight", "Weighted" -> Icons.AutoMirrored.Filled.DirectionsRun
                else -> Icons.Default.FitnessCenter
            }
            Box(
                modifier = Modifier
                    .size(48.dp)
                    .background(MaterialTheme.colorScheme.onSurface, CircleShape)
                    .clickable { onDetailClick(exercise) },
                contentAlignment = Alignment.Center
            ) {
                Icon(
                    exerciseIcon,
                    contentDescription = null,
                    tint = MaterialTheme.colorScheme.onPrimary,
                    modifier = Modifier.size(24.dp)
                )
            }

            Spacer(modifier = Modifier.width(16.dp))

            Column(
                modifier = Modifier
                    .weight(1f)
                    .clickable { onDetailClick(exercise) }
            ) {
                Text(
                    exercise.name,
                    color = MaterialTheme.colorScheme.onSurface,
                    fontSize = 16.sp,
                    fontWeight = FontWeight.Medium
                )
                Text(
                    exercise.muscleGroups.firstOrNull() ?: "",
                    color = theme.inkMuted,
                    fontSize = 14.sp
                )
            }

            IconButton(onClick = onSelect) {
                Icon(
                    Icons.Default.Add,
                    contentDescription = "Add",
                    tint = Color(0xFF007AFF),
                    modifier = Modifier.size(24.dp)
                )
            }
        }
        HorizontalDivider(
            modifier = Modifier.padding(start = 80.dp),
            color = theme.hairline,
            thickness = 0.5.dp
        )

    }
}

@Composable
fun CustomExerciseForm(
    onSave: (String, String, String, String) -> Unit,
    onDismiss: () -> Unit
) {
    val theme = LocalNeonTheme.current
    var name by remember { mutableStateOf("") }
    var muscleGroup by remember { mutableStateOf("") }
    var equipment by remember { mutableStateOf("") }
    var description by remember { mutableStateOf("") }

    Dialog(onDismissRequest = onDismiss) {
        Surface(
            modifier = Modifier
                .fillMaxWidth()
                .padding(16.dp),
            color = theme.surfaceRaised,
            shape = RoundedCornerShape(12.dp)
        ) {
            Column(
                modifier = Modifier
                    .padding(16.dp)
                    .verticalScroll(rememberScrollState())
            ) {
                Text(
                    "Create Custom Exercise",
                    color = MaterialTheme.colorScheme.onSurface,
                    fontSize = 18.sp,
                    fontWeight = FontWeight.Bold,
                    modifier = Modifier.padding(bottom = 16.dp)
                )

                OutlinedTextField(
                    value = name,
                    onValueChange = { name = it },
                    label = { Text("Exercise Name *", color = theme.inkMuted) },
                    modifier = Modifier.fillMaxWidth(),
                    colors = OutlinedTextFieldDefaults.colors(
                        focusedBorderColor = Color(0xFF007AFF),
                        unfocusedBorderColor = theme.hairline,
                        focusedTextColor = MaterialTheme.colorScheme.onSurface,
                        unfocusedTextColor = MaterialTheme.colorScheme.onSurface
                    ),
                    singleLine = true
                )

                Spacer(modifier = Modifier.height(12.dp))

                OutlinedTextField(
                    value = muscleGroup,
                    onValueChange = { muscleGroup = it },
                    label = { Text("Muscle Group", color = theme.inkMuted) },
                    modifier = Modifier.fillMaxWidth(),
                    colors = OutlinedTextFieldDefaults.colors(
                        focusedBorderColor = Color(0xFF007AFF),
                        unfocusedBorderColor = theme.hairline,
                        focusedTextColor = MaterialTheme.colorScheme.onSurface,
                        unfocusedTextColor = MaterialTheme.colorScheme.onSurface
                    ),
                    singleLine = true
                )

                Spacer(modifier = Modifier.height(12.dp))

                OutlinedTextField(
                    value = equipment,
                    onValueChange = { equipment = it },
                    label = { Text("Equipment", color = theme.inkMuted) },
                    modifier = Modifier.fillMaxWidth(),
                    colors = OutlinedTextFieldDefaults.colors(
                        focusedBorderColor = Color(0xFF007AFF),
                        unfocusedBorderColor = theme.hairline,
                        focusedTextColor = MaterialTheme.colorScheme.onSurface,
                        unfocusedTextColor = MaterialTheme.colorScheme.onSurface
                    ),
                    singleLine = true
                )

                Spacer(modifier = Modifier.height(12.dp))

                OutlinedTextField(
                    value = description,
                    onValueChange = { description = it },
                    label = { Text("Instructions", color = theme.inkMuted) },
                    modifier = Modifier.fillMaxWidth(),
                    colors = OutlinedTextFieldDefaults.colors(
                        focusedBorderColor = Color(0xFF007AFF),
                        unfocusedBorderColor = theme.hairline,
                        focusedTextColor = MaterialTheme.colorScheme.onSurface,
                        unfocusedTextColor = MaterialTheme.colorScheme.onSurface
                    ),
                    minLines = 3
                )

                Spacer(modifier = Modifier.height(24.dp))

                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.End
                ) {
                    TextButton(onClick = onDismiss) {
                        Text("Cancel", color = theme.inkMuted)
                    }
                    Button(
                        onClick = { onSave(name, muscleGroup, equipment, description) },
                        enabled = name.isNotBlank(),
                        colors = ButtonDefaults.buttonColors(containerColor = Color(0xFF007AFF))
                    ) {
                        Text("Save Exercise", color = MaterialTheme.colorScheme.onSurface)
                    }
                }
            }
        }

    }
}

@OptIn(ExperimentalLayoutApi::class)
@Composable
fun WorkoutLogCard(
    log: WorkoutLog,
    sets: List<SetLog>,
    viewModel: WorkoutViewModel,
    onActionMenuClick: () -> Unit,
    onRestTimerClick: () -> Unit,
    onViewInCodex: (String) -> Unit = {}
) {
    val uiState by viewModel.uiState.collectAsState()
    val previousLogs = uiState.previousLogs
    val previousSets = previousLogs[log.exerciseId] ?: emptyList()
    val progressionState = uiState.progressionStates[log.exerciseId]
    var showSetTypeSelector by remember { mutableStateOf<SetLog?>(null) }
    var showClusterDialogFor by remember { mutableStateOf<List<SetLog>?>(null) }
    var warmupsCollapsed by remember { mutableStateOf(true) }
    
    val exercise = remember(uiState.availableExercises, log.exerciseId) {
        uiState.availableExercises.find { it.id == log.exerciseId }
    }

    val repRange: RepRange? = remember(exercise) { 
        exercise?.movementType?.let { CyberCrappRules.getRepRange(it) } 
    }
    
    val showWeightIncrease = remember(progressionState, repRange) {
        progressionState != null && repRange != null && progressionState.bestClusterReps >= repRange.max
    }
    
    val showStall = remember(progressionState) {
        progressionState != null && progressionState.consecutiveMisses >= 2
    }

    val isPrescriptiveAugment = remember(log.augmentId, uiState.augments, uiState.exploreAugments) {
        log.augmentId != null && (uiState.augments + uiState.exploreAugments).any { it.id == log.augmentId && (it.isSystem) }
    }
    
    val isCC = uiState.currentUiMode == ProtocolUiMode.CLUSTER
    val showGoalColumn = isCC || log.showGoalReps || sets.any { it.goalReps != null || it.prescribedReps != null }
    
    val augmentColor = log.augmentColor?.let { Color(android.graphics.Color.parseColor(it)) } ?: Color(0xFF007AFF)
    val neonColor = MaterialTheme.colorScheme.primary

    var notesText by remember(exercise?.notes) { mutableStateOf(exercise?.notes ?: "") }
    var isEditing by remember { mutableStateOf(false) }
    var hasBeenFocused by remember { mutableStateOf(false) }
    val focusRequester = remember { FocusRequester() }

    LaunchedEffect(isEditing) {
        if (isEditing) {
            hasBeenFocused = false
            focusRequester.requestFocus()
        }
    }

    val theme = LocalNeonTheme.current
    Column(
        modifier = Modifier
            .padding(horizontal = 16.dp)
            .then(
                if (log.augmentId != null) {
                    Modifier
                        .background(theme.canvas)
                        .padding(2.dp)
                        .border(
                            width = 1.dp,
                            brush = androidx.compose.ui.graphics.Brush.verticalGradient(
                                colors = listOf(augmentColor, augmentColor.copy(alpha = 0.3f))
                            ),
                            shape = RoundedCornerShape(12.dp)
                        )
                        .padding(12.dp)
                } else {
                    Modifier
                }
            )
    ) {
        if (showWeightIncrease && isCC) {
            ProgressionBanner(
                text = "WEIGHT INCREASE DUE (+2.5-5 lb) ⚡",
                color = Color(0xFF00FFCC),
                icon = Icons.AutoMirrored.Filled.TrendingUp
            )
        }
        
        if (showStall && isCC) {
            ProgressionBanner(
                text = "STALL DETECTED: ROTATION RECOMMENDED ⚠️",
                color = Color(0xFFFF0066),
                icon = Icons.Default.Warning,
                onActionClick = { viewModel.startSubstitution(log.exerciseId) }
            )
        }

        if (log.augmentId != null) {
            Text(
                text = log.augmentName?.uppercase() ?: "AUGMENT",
                color = augmentColor,
                fontSize = 10.sp,
                fontWeight = FontWeight.Black,
                letterSpacing = 2.sp,
                modifier = Modifier.padding(bottom = 8.dp)
            )
        }

        Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.SpaceBetween,
            verticalAlignment = Alignment.CenterVertically
        ) {
            Row(
                verticalAlignment = Alignment.CenterVertically,
                modifier = Modifier
                    .weight(1f)
                    .clickable { 
                        uiState.availableExercises.find { it.id == log.exerciseId }?.let {
                            viewModel.showExerciseDetail(it)
                        }
                    }
            ) {
                val exerciseIcon = when (exercise?.equipment?.firstOrNull()) {
                    "Cable", "Plate Loaded" -> Icons.Default.SettingsInputComponent
                    "Bodyweight", "Weighted" -> Icons.AutoMirrored.Filled.DirectionsRun
                    else -> Icons.Default.FitnessCenter
                }
                Box(
                    modifier = Modifier
                        .size(36.dp)
                        .background(theme.surfaceRaised, CircleShape),
                    contentAlignment = Alignment.Center
                ) {
                    Icon(
                        exerciseIcon,
                        contentDescription = null,
                        tint = theme.ink.copy(alpha = 0.6f),
                        modifier = Modifier.size(18.dp)
                    )
                }
                Spacer(modifier = Modifier.width(8.dp))
                Column(modifier = Modifier.weight(1f, fill = false)) {
                    val displayName = exercise?.name ?: log.exerciseName
                    val variantTitle = remember(exercise, displayName) {
                        if (exercise != null) {
                            if (exercise.isPrimaryVariant) "" 
                            else {
                                val title = buildString {
                                    if (exercise.stance != Stance.STANDARD) {
                                        append(exercise.stance.name.replace("_", " "))
                                    }
                                    if ((exercise.implement != Implement.BARBELL && exercise.implement != Implement.OTHER) || 
                                        exercise.specialtyBar != null) {
                                        if (isNotEmpty()) append(" · ")
                                        append(exercise.specialtyBar ?: exercise.implement.name.replace("_", " "))
                                    }
                                }
                                // If the exercise name already contains the variant info (e.g. "Neck Extension"),
                                // don't show the subtitle.
                                if (title.isEmpty() || displayName.contains(title, ignoreCase = true)) ""
                                else title
                            }
                        } else {
                            ""
                        }
                    }

                    Text(
                        displayName.uppercase(),
                        color = neonColor,
                        fontSize = (16 * (if (uiState.zoomLevel >= 1.5f) 0.9f else 1.0f)).sp,
                        fontWeight = FontWeight.Black,
                        letterSpacing = 1.sp,
                        maxLines = 2
                    )

                    if (variantTitle.isNotEmpty()) {
                        Text(
                            variantTitle.uppercase(),
                            color = theme.inkMuted,
                            fontSize = 10.sp,
                            fontWeight = FontWeight.Black,
                            letterSpacing = 1.sp
                        )
                    }

                    Text(
                        "VIEW_IN_CODEX",
                        color = MaterialTheme.colorScheme.primary.copy(alpha = 0.5f),
                        fontSize = 8.sp,
                        fontFamily = FontFamily.Monospace,
                        modifier = Modifier.clickable { onViewInCodex(log.exerciseId) }
                    )
                    
                    // Comparison Logic
                    val comparisonText = remember(sets, previousSets, uiState.session?.protocol) {
                        val isCC = uiState.session?.protocol == WorkoutProtocol.CYBER_CRAPP
                        if (isCC) {
                            val prevClusterTotal = previousSets.filter { it.type == SetType.REST_PAUSE }.sumOf { it.reps }
                            val currentClusterTotal = sets.filter { it.type == SetType.REST_PAUSE }.sumOf { it.reps }
                            if (currentClusterTotal > 0 && prevClusterTotal > 0) {
                                val diff = currentClusterTotal - prevClusterTotal
                                "${if (diff >= 0) "+" else ""}$diff vs last 🔥"
                            } else null
                        } else {
                            val prevMaxW = previousSets.maxOfOrNull { it.weight } ?: 0f
                            val currentMaxW = sets.maxOfOrNull { it.weight } ?: 0f
                            if (currentMaxW > prevMaxW && prevMaxW > 0) "New Weight PR! 🚀"
                            else if (currentMaxW == prevMaxW && currentMaxW > 0) {
                                val prevMaxR = previousSets.filter { it.weight == prevMaxW }.maxOfOrNull { it.reps } ?: 0
                                val currentMaxR = sets.filter { it.weight == currentMaxW }.maxOfOrNull { it.reps } ?: 0
                                if (currentMaxR > prevMaxR) "+${currentMaxR - prevMaxR} reps vs last 🔥" else null
                            } else null
                        }
                    }
                    
                    comparisonText?.let {
                        Text(it, color = MaterialTheme.colorScheme.primary, fontSize = 12.sp, fontWeight = FontWeight.Bold)
                    }

                    // Accomplishments badge display
                    val acc = uiState.accomplishments[log.exerciseId]
                    if (acc != null && (acc.heaviestWeight > 0f || acc.maxEstimatedOneRepMax > 0f || acc.bestClusterReps > 0)) {
                        Row(
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(8.dp),
                            modifier = Modifier.padding(top = 2.dp)
                        ) {
                            if (acc.heaviestWeight > 0f) {
                                Text(
                                    "MAX: ${if (acc.heaviestWeight % 1 == 0f) acc.heaviestWeight.toInt() else acc.heaviestWeight}lbs × ${acc.heaviestWeightReps}",
                                    color = Color(0xFFFFD700),
                                    fontSize = 10.sp,
                                    fontWeight = FontWeight.SemiBold
                                )
                            }
                            if (acc.maxEstimatedOneRepMax > 0f) {
                                Text(
                                    "1RM: ~${acc.maxEstimatedOneRepMax.toInt()}lbs",
                                    color = Color(0xFF00FFAA),
                                    fontSize = 10.sp,
                                    fontWeight = FontWeight.SemiBold
                                )
                            }
                            if (acc.bestClusterReps > 0) {
                                Text(
                                    "RP: ${acc.bestClusterReps}r @ ${acc.bestClusterWeight.toInt()}lbs",
                                    color = Color(0xFF00CCFF),
                                    fontSize = 10.sp,
                                    fontWeight = FontWeight.SemiBold
                                )
                            }
                        }
                    }

                    // Neural Uplink Hints
                    val hint = remember(log.exerciseId, uiState.recoveryScore) {
                        viewModel.getHintForExercise(log.exerciseId)
                    }
                    hint?.let {
                        Text(
                            it,
                            color = Color(0xFFFFA500).copy(alpha = 0.8f),
                            fontSize = 11.sp,
                            fontStyle = androidx.compose.ui.text.font.FontStyle.Italic,
                            modifier = Modifier.padding(top = 2.dp)
                        )
                    }
                }
            }
            IconButton(
                onClick = onActionMenuClick,
                modifier = Modifier.size(40.dp)
            ) {
                Icon(
                    Icons.Default.MoreHoriz, 
                    contentDescription = "Exercise Actions", 
                    tint = MaterialTheme.colorScheme.onSurface.copy(alpha = 0.8f),
                    modifier = Modifier.size(24.dp)
                )
            }
        }

        if (log.supersetId != null) {
            val label = if (sets.any { it.type == SetType.GS }) "GIANT SET" else "SUPERSET"
            Row(
                verticalAlignment = Alignment.CenterVertically,
                modifier = Modifier.padding(top = 2.dp)
            ) {
                Icon(
                    Icons.Default.Link,
                    contentDescription = null,
                    tint = Color(0xFF007AFF),
                    modifier = Modifier.size(14.dp)
                )
                Spacer(modifier = Modifier.width(4.dp))
                Text(
                    label,
                    color = Color(0xFF007AFF),
                    fontSize = 12.sp,
                    fontWeight = FontWeight.Black,
                    letterSpacing = 1.sp
                )
            }
        }

        if (isEditing) {
            OutlinedTextField(
                value = notesText,
                onValueChange = { newValue ->
                    notesText = newValue
                    if (exercise != null) {
                        viewModel.updateExerciseNotes(exercise.id, newValue)
                    }
                },
                modifier = Modifier
                    .fillMaxWidth()
                    .focusRequester(focusRequester)
                    .onFocusChanged { focusState ->
                        if (focusState.isFocused) {
                            hasBeenFocused = true
                        }
                        if (hasBeenFocused && !focusState.isFocused) {
                            isEditing = false
                        }
                    }
                    .padding(vertical = 4.dp),
                placeholder = { Text("Add notes...", color = theme.inkMuted, fontSize = 14.sp) },
                colors = OutlinedTextFieldDefaults.colors(
                    focusedBorderColor = augmentColor,
                    unfocusedBorderColor = theme.hairline,
                    cursorColor = augmentColor,
                    focusedTextColor = MaterialTheme.colorScheme.onSurface,
                    unfocusedTextColor = MaterialTheme.colorScheme.onSurface,
                    focusedContainerColor = theme.surfaceRaised,
                    unfocusedContainerColor = theme.surfaceRaised
                ),
                textStyle = LocalTextStyle.current.copy(fontSize = 14.sp),
                maxLines = 3
            )
        } else if (notesText.isNotEmpty()) {
            Text(
                text = notesText,
                color = theme.inkMuted,
                fontSize = 14.sp,
                modifier = Modifier
                    .fillMaxWidth()
                    .clickable { isEditing = true }
                    .padding(vertical = 8.dp)
            )
        } else {
            Row(
                modifier = Modifier
                    .clickable { isEditing = true }
                    .padding(vertical = 6.dp),
                verticalAlignment = Alignment.CenterVertically
            ) {
                Icon(
                    Icons.Default.Edit,
                    contentDescription = null,
                    tint = theme.inkMuted.copy(alpha = 0.7f),
                    modifier = Modifier.size(14.dp)
                )
                Spacer(modifier = Modifier.width(6.dp))
                Text(
                    "Add notes...",
                    color = theme.inkMuted.copy(alpha = 0.7f),
                    fontSize = 13.sp
                )
            }
        }
        
        val timerText = if (uiState.isResting) {
            val minutes = uiState.restTimeRemaining / 60
            val seconds = uiState.restTimeRemaining % 60
            "RESTING: %d:%02d".format(minutes, seconds)
        } else if (uiState.showLoadedStretch) {
            "STRETCHING: ${uiState.stretchTimeRemaining}s"
        } else {
            val minutes = uiState.defaultRestTime / 60
            val seconds = uiState.defaultRestTime % 60
            "Rest Timer: %d:%02d".format(minutes, seconds)
        }

        Row(
            verticalAlignment = Alignment.CenterVertically,
            modifier = Modifier.clickable { onRestTimerClick() }
        ) {
            Icon(
                Icons.Default.Timer, 
                contentDescription = null, 
                tint = if (uiState.isResting || uiState.showLoadedStretch) MaterialTheme.colorScheme.primary else Color(0xFF007AFF), 
                modifier = Modifier.size(16.dp)
            )
            Spacer(modifier = Modifier.width(4.dp))
            Text(
                timerText, 
                color = if (uiState.isResting || uiState.showLoadedStretch) MaterialTheme.colorScheme.primary else Color(0xFF007AFF), 
                fontSize = 14.sp
            )
            
            if (!uiState.isResting && !uiState.showLoadedStretch) {
                Spacer(modifier = Modifier.width(8.dp))
                IconButton(onClick = { viewModel.startManualRestTimer() }, modifier = Modifier.size(24.dp)) {
                    Icon(Icons.Default.PlayArrow, contentDescription = "Start Timer", tint = Color(0xFF007AFF), modifier = Modifier.size(16.dp))
                }
            } else if (uiState.isResting) {
                Spacer(modifier = Modifier.width(8.dp))
                IconButton(onClick = { viewModel.stopRestTimer() }, modifier = Modifier.size(24.dp)) {
                    Icon(Icons.Default.Stop, contentDescription = "Stop Timer", tint = Color.Red, modifier = Modifier.size(16.dp))
                }
            }
        }

        Spacer(modifier = Modifier.height(16.dp))

        // Set Table Header
        val zoom = uiState.zoomLevel
        Row(modifier = Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
            val setLabel = if (zoom >= 1.5f) "S" else "SET"
            val lbsLabel = if (zoom >= 1.5f) "LB" else "LBS"
            val repsLabel = if (zoom >= 1.5f) "R" else "REPS"

            Text(setLabel, color = theme.inkMuted, fontSize = 12.sp, modifier = Modifier.weight(1f))
            if (showGoalColumn && zoom < 1.5f) {
                Text("GOAL", color = theme.inkMuted, fontSize = 12.sp, modifier = Modifier.weight(1.5f), textAlign = TextAlign.Center)
            }
            if (zoom < 1.5f) {
                val prevLabel = if (zoom <= 0.8f) "LAST BEST" else "PREVIOUS"
                Text(prevLabel, color = theme.inkMuted, fontSize = 12.sp, modifier = Modifier.weight(2f))
            }
            Text(lbsLabel, color = theme.inkMuted, fontSize = 12.sp, modifier = Modifier.weight(1.5f), textAlign = TextAlign.Center)
            Text(repsLabel, color = theme.inkMuted, fontSize = 12.sp, modifier = Modifier.weight(1.5f), textAlign = TextAlign.Center)
            Icon(Icons.Default.Check, contentDescription = null, tint = theme.inkMuted, modifier = Modifier.size(16.dp))
        }

        Spacer(modifier = Modifier.height(8.dp))

        // Grouping sets for display
        val displayItems = remember(sets, uiState.currentUiMode) {
            val items = mutableListOf<Any>()
            var handledCluster = false
            val isCCMode = uiState.currentUiMode == ProtocolUiMode.CLUSTER
            
            sets.forEach { set ->
                if (isCCMode && (set.clusterMiniSetIndex != null || set.type == SetType.PARTIAL || set.type == SetType.STRETCH)) {
                    if (!handledCluster) {
                        items.add(sets.filter { it.clusterMiniSetIndex != null || it.type == SetType.PARTIAL || it.type == SetType.STRETCH })
                        handledCluster = true
                    }
                } else {
                    items.add(set)
                }
            }
            items
        }

        val isDynamicMode = uiState.currentUiMode == ProtocolUiMode.DYNAMIC
        val workSets = displayItems.filterIsInstance<SetLog>().filter { it.type != SetType.WARMUP }
        val warmupSets = displayItems.filterIsInstance<SetLog>().filter { it.type == SetType.WARMUP }

        // Render Warmups
        if (uiState.currentUiMode == ProtocolUiMode.MAX_EFFORT && warmupSets.isNotEmpty() && warmupsCollapsed) {
            Text(
                "${warmupSets.size} WARMUPS COLLAPSED", 
                color = theme.inkMuted, 
                fontSize = 10.sp, 
                fontWeight = FontWeight.Bold, 
                modifier = Modifier.fillMaxWidth().clickable { warmupsCollapsed = false }.padding(vertical = 8.dp), 
                textAlign = TextAlign.Center
            )
        } else {
            val prevWarmupSets = previousSets.filter { it.type == SetType.WARMUP }
            warmupSets.forEachIndexed { i, s -> 
                val prevWarmup = prevWarmupSets.getOrNull(i)
                val warmupPrevText = if (prevWarmup != null && prevWarmup.weight > 0) {
                    if (prevWarmup.reps > 0) "${prevWarmup.weight.toInt()} × ${prevWarmup.reps}" else "${prevWarmup.weight.toInt()}lbs"
                } else "-"

                SetLogRow(
                    setNumber = i + 1,
                    set = s,
                    showGoal = showGoalColumn,
                    previousData = warmupPrevText,
                    previousWeight = prevWarmup?.weight,
                    previousReps = prevWarmup?.reps,
                    zoomLevel = uiState.zoomLevel,
                    prescribedWeight = s.prescribedWeight,
                    prescribedReps = s.prescribedReps,
                    percentOfMax = s.percentOfMax,
                    isAmrap = s.isAmrap,
                    onUpdateWeight = { viewModel.updateSet(s, weight = it) },
                    onUpdateReps = { viewModel.updateSet(s, reps = it) },
                    onUpdateGoal = { viewModel.updateSet(s, goalReps = it) },
                    onCompleteToggle = { viewModel.updateSet(s, isCompleted = !s.isCompleted) },
                    onSetLabelClick = { showSetTypeSelector = s }
                )
            }
        }

        // Render Work Sets
        if (isDynamicMode) {
            FlowRow(modifier = Modifier.fillMaxWidth(), maxItemsInEachRow = 2) {
                workSets.forEachIndexed { i, s -> 
                    val prevTypeSets = previousSets.filter { it.type == s.type && it.clusterMiniSetIndex == null }
                    val prevWork = prevTypeSets.getOrNull(i)
                    val workPrevText = if (prevWork != null && prevWork.weight > 0) {
                        if (prevWork.reps > 0) "${prevWork.weight.toInt()} × ${prevWork.reps}" else "${prevWork.weight.toInt()}lbs"
                    } else "-"

                    Box(modifier = Modifier.fillMaxWidth(0.5f)) {
                        SetLogRow(
                            setNumber = i + warmupSets.size + 1,
                            set = s,
                            showGoal = showGoalColumn,
                            previousData = workPrevText,
                            previousWeight = prevWork?.weight,
                            previousReps = prevWork?.reps,
                            zoomLevel = uiState.zoomLevel,
                            prescribedWeight = s.prescribedWeight,
                            prescribedReps = s.prescribedReps,
                            percentOfMax = s.percentOfMax,
                            isAmrap = s.isAmrap,
                            onUpdateWeight = { viewModel.updateSet(s, weight = it) },
                            onUpdateReps = { viewModel.updateSet(s, reps = it) },
                            onUpdateGoal = { viewModel.updateSet(s, goalReps = it) },
                            onCompleteToggle = { viewModel.updateSet(s, isCompleted = !s.isCompleted) },
                            onSetLabelClick = { showSetTypeSelector = s }
                        )
                    }
                }
            }
        } else {
            displayItems.filter { it !in warmupSets }.forEachIndexed { index, item ->
                if (item is List<*>) {
                    @Suppress("UNCHECKED_CAST")
                    val clusterSets = item as List<SetLog>
                    val clusterKey = clusterSets.firstOrNull()?.workoutLogId ?: "cluster_$index"
                    key(clusterKey) {
                        val prevClusterSets = previousSets.filter { it.clusterMiniSetIndex != null }
                        val prevW = prevClusterSets.firstOrNull()?.weight ?: progressionState?.weightAtBest
                        val prevR = if (prevClusterSets.isNotEmpty()) prevClusterSets.sumOf { it.reps } else (progressionState?.bestClusterReps ?: 0)
                        ClusterSetRow(
                            sets = clusterSets,
                            previousSets = prevClusterSets,
                            previousWeight = if (prevW != null && prevW > 0) prevW else null,
                            previousReps = if (prevR > 0) prevR else null,
                            zoomLevel = zoom,
                            onUpdateWeight = { weight -> clusterSets.forEach { viewModel.updateSet(it, weight = weight) } },
                            onUpdateGoal = { goal -> clusterSets.forEach { viewModel.updateSet(it, goalReps = goal) } },
                            onClick = { showClusterDialogFor = clusterSets },
                            onSetLabelClick = { showSetTypeSelector = clusterSets.first() }
                        )
                    }
                } else if (item is SetLog) {
                    val s = item
                    key(s.id) {
                        val prevTypeSets = previousSets.filter { it.type == s.type && it.clusterMiniSetIndex == null }
                        val workSetsOfType = sets.filter { it.type == s.type && it.clusterMiniSetIndex == null }
                        val setTypeIndex = workSetsOfType.indexOfFirst { it.id == s.id }
                        val prevWork = if (setTypeIndex >= 0) prevTypeSets.getOrNull(setTypeIndex) else null
                        val workPrevText = if (prevWork != null && prevWork.weight > 0) {
                            if (prevWork.reps > 0) "${prevWork.weight.toInt()} × ${prevWork.reps}" else "${prevWork.weight.toInt()}lbs"
                        } else if (s.type != SetType.WARMUP && progressionState?.weightAtBest != null && progressionState.weightAtBest > 0) {
                            if (progressionState.bestClusterReps > 0) "${progressionState.weightAtBest.toInt()} lbs · ${progressionState.bestClusterReps} total" else "${progressionState.weightAtBest.toInt()}lbs"
                        } else "-"

                        SetLogRow(
                            setNumber = index + warmupSets.size + 1,
                            set = s,
                            showGoal = showGoalColumn,
                            previousData = workPrevText,
                            previousWeight = prevWork?.weight,
                            previousReps = prevWork?.reps,
                            zoomLevel = uiState.zoomLevel,
                            prescribedWeight = s.prescribedWeight,
                            prescribedReps = s.prescribedReps,
                            percentOfMax = s.percentOfMax,
                            isAmrap = s.isAmrap,
                            onUpdateWeight = { viewModel.updateSet(s, weight = it) },
                            onUpdateReps = { viewModel.updateSet(s, reps = it) },
                            onUpdateGoal = { viewModel.updateSet(s, goalReps = it) },
                            onCompleteToggle = { viewModel.updateSet(s, isCompleted = !s.isCompleted) },
                            onSetLabelClick = { showSetTypeSelector = s }
                        )
                    }
                }
                
                // Inline Rest Timer Injection
                val isMatch = if (item is SetLog) {
                    item.id == uiState.lastCompletedSetId
                } else {
                    (item as? List<SetLog>)?.any { it.id == uiState.lastCompletedSetId } == true
                }
                
                val isClusterActiveTimer = uiState.workoutPhase == RestPausePhase.MINI_SET_2 ||
                                           uiState.workoutPhase == RestPausePhase.MINI_SET_3

                if (uiState.isResting && !isClusterActiveTimer && isMatch && 
                    (uiState.restTimerMode == RestTimerMode.INLINE || uiState.restTimerMode == RestTimerMode.BOTH)) {
                    InlineRestTimer(
                        remaining = uiState.restTimeRemaining,
                        total = uiState.restTimerTotalSeconds,
                        onAdjust = { viewModel.adjustRestTimer(it) },
                        onSkip = { viewModel.skipRestTimer() }
                    )
                }
                
                Spacer(modifier = Modifier.height(4.dp))
            }
        }

        Button(
            onClick = { 
                val lastWeight = sets.lastOrNull()?.weight ?: 0f
                val lastReps = sets.lastOrNull()?.reps ?: 0
                viewModel.logSet(log, lastWeight, lastReps) 
            },
            modifier = Modifier
                .fillMaxWidth()
                .padding(vertical = 8.dp)
                .height(36.dp),
            colors = ButtonDefaults.buttonColors(containerColor = theme.surfaceRaised),
            shape = RoundedCornerShape(4.dp)
        ) {
            Text("+ Add Set", color = MaterialTheme.colorScheme.onSurface, fontSize = 14.sp)
        }
    }

    if (showClusterDialogFor != null) {
        val currentSets = uiState.logs.find { it.first.id == log.id }?.second ?: showClusterDialogFor!!
        val clusterSetsInLog = currentSets.filter { it.clusterMiniSetIndex != null }
        ClusterLoggingDialog(
            sets = if (clusterSetsInLog.isNotEmpty()) clusterSetsInLog else showClusterDialogFor!!,
            previousSets = previousSets.filter { it.clusterMiniSetIndex != null },
            uiState = uiState,
            viewModel = viewModel,
            onDismiss = { showClusterDialogFor = null }
        )
    }

    if (showSetTypeSelector != null) {
        SetTypeSelectorBottomSheet(
            onTypeSelected = { type ->
                viewModel.updateSet(showSetTypeSelector!!, type = type)
                showSetTypeSelector = null
            },
            onRemoveSet = {
                viewModel.removeSet(showSetTypeSelector!!)
                showSetTypeSelector = null
            },
            onDismiss = { showSetTypeSelector = null }
        )

    }
}

@Composable
fun ProgressionBanner(
    text: String,
    color: Color,
    icon: ImageVector,
    onActionClick: (() -> Unit)? = null
) {
    val theme = LocalNeonTheme.current
    Surface(
        color = color.copy(alpha = 0.15f),
        shape = RoundedCornerShape(8.dp),
        border = BorderStroke(1.dp, color.copy(alpha = 0.5f)),
        modifier = Modifier
            .fillMaxWidth()
            .padding(bottom = 8.dp)
            .then(if (onActionClick != null) Modifier.clickable { onActionClick() } else Modifier)
    ) {
        Row(
            modifier = Modifier.padding(horizontal = 12.dp, vertical = 8.dp),
            verticalAlignment = Alignment.CenterVertically
        ) {
            Icon(icon, contentDescription = null, tint = color, modifier = Modifier.size(14.dp))
            Spacer(Modifier.width(8.dp))
            Text(
                text = text,
                color = color,
                fontSize = 11.sp,
                fontWeight = FontWeight.Black,
                letterSpacing = 1.sp
            )
        }

    }
}



@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun ExerciseSubstitutionDialog(
    oldExerciseId: String,
    recommendations: List<Exercise>,
    onSubstitute: (Exercise) -> Unit,
    onBrowseLibrary: () -> Unit,
    onDismiss: () -> Unit
) {
    val theme = LocalNeonTheme.current
    ModalBottomSheet(
        onDismissRequest = onDismiss,
        containerColor = theme.surfaceRaised,
        dragHandle = { BottomSheetDefaults.DragHandle(color = theme.inkMuted) }
    ) {
        Column(
            modifier = Modifier
                .padding(horizontal = 24.dp)
                .padding(bottom = 32.dp)
        ) {
            Text(
                text = "SUBSTITUTION RECOMMENDED",
                color = Color(0xFFFF0066),
                fontSize = 18.sp,
                fontWeight = FontWeight.Black,
                letterSpacing = 2.sp
            )
            Text(
                text = "Performance has plateaued. Select a similar movement to continue progression.",
                color = theme.inkMuted,
                fontSize = 12.sp,
                modifier = Modifier.padding(vertical = 8.dp)
            )
            
            Spacer(Modifier.height(16.dp))
            
            recommendations.forEach { exercise ->
                Surface(
                    onClick = { onSubstitute(exercise) },
                    color = MaterialTheme.colorScheme.onPrimary.copy(alpha = 0.5f),
                    shape = RoundedCornerShape(12.dp),
                    border = BorderStroke(1.dp, MaterialTheme.colorScheme.onSurface.copy(alpha = 0.1f)),
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(vertical = 4.dp)
                ) {
                    Row(
                        modifier = Modifier.padding(16.dp),
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Icon(Icons.Default.FitnessCenter, contentDescription = null, tint = MaterialTheme.colorScheme.onSurface)
                        Spacer(Modifier.width(16.dp))
                        Column {
                            Text(exercise.name, color = MaterialTheme.colorScheme.onSurface, fontWeight = FontWeight.Bold)
                            Text(exercise.equipment.joinToString(", "), color = theme.inkMuted, fontSize = 10.sp)
                        }
                    }
                }
            }
            
            Spacer(Modifier.height(16.dp))
            
            Button(
                onClick = onBrowseLibrary,
                modifier = Modifier.fillMaxWidth(),
                colors = ButtonDefaults.buttonColors(containerColor = MaterialTheme.colorScheme.onSurface.copy(alpha = 0.1f))
            ) {
                Text("BROWSE MAIN LIBRARY", color = MaterialTheme.colorScheme.onSurface)
            }
        }

    }
}

@Composable
fun ExerciseDetailModal(
    exercise: Exercise,
    availableExercises: List<Exercise>,
    onExerciseClick: (Exercise) -> Unit,
    onDismiss: () -> Unit
) {
    val theme = LocalNeonTheme.current
    val context = LocalContext.current
    Dialog(onDismissRequest = onDismiss) {
        Surface(
            modifier = Modifier
                .fillMaxWidth()
                .fillMaxHeight(0.85f),
            color = MaterialTheme.colorScheme.background,
            shape = RoundedCornerShape(16.dp),
            border = BorderStroke(1.dp, theme.inkMuted.copy(alpha = 0.3f))
        ) {
            Column(
                modifier = Modifier
                    .fillMaxSize()
                    .verticalScroll(rememberScrollState())
                    .padding(24.dp)
            ) {
                // Header
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.SpaceBetween,
                    verticalAlignment = Alignment.Top
                ) {
                    Text(
                        exercise.name.uppercase(),
                        color = MaterialTheme.colorScheme.onSurface,
                        fontSize = 24.sp,
                        fontWeight = FontWeight.Black,
                        modifier = Modifier.weight(1f)
                    )
                    IconButton(onClick = onDismiss, modifier = Modifier.size(32.dp)) {
                        Icon(Icons.Default.Close, contentDescription = "Close", tint = theme.inkMuted)
                    }
                }

                Spacer(modifier = Modifier.height(16.dp))

                // GIF Section
                Box(
                    modifier = Modifier
                        .fillMaxWidth()
                        .height(240.dp)
                        .background(theme.surfaceRaised, RoundedCornerShape(12.dp)),
                    contentAlignment = Alignment.Center
                ) {
                    if (exercise.gifAssetPath != null) {
                        val imageRequest = ImageRequest.Builder(context)
                            .data("file:///android_asset/${exercise.gifAssetPath}")
                            .decoderFactory(if (Build.VERSION.SDK_INT >= 28) ImageDecoderDecoder.Factory() else GifDecoder.Factory())
                            .build()
                        
                        AsyncImage(
                            model = imageRequest,
                            contentDescription = null,
                            modifier = Modifier.fillMaxSize()
                        )
                    } else {
                        Icon(
                            Icons.Default.FitnessCenter,
                            contentDescription = null,
                            tint = theme.inkMuted,
                            modifier = Modifier.size(64.dp)
                        )
                    }
                }

                Spacer(modifier = Modifier.height(24.dp))

                // Tags (Muscles & Equipment)
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.spacedBy(8.dp)
                ) {
                    exercise.muscleGroups.forEach { muscle ->
                        Surface(
                            color = MaterialTheme.colorScheme.primary.copy(alpha = 0.1f),
                            shape = RoundedCornerShape(4.dp),
                            border = BorderStroke(0.5.dp, MaterialTheme.colorScheme.primary.copy(alpha = 0.5f))
                        ) {
                            Text(
                                muscle.uppercase(),
                                color = MaterialTheme.colorScheme.primary,
                                fontSize = 10.sp,
                                fontWeight = FontWeight.Black,
                                modifier = Modifier.padding(horizontal = 8.dp, vertical = 4.dp)
                            )
                        }
                    }
                    exercise.equipment.forEach { equip ->
                        Surface(
                            color = theme.inkMuted.copy(alpha = 0.1f),
                            shape = RoundedCornerShape(4.dp),
                            border = BorderStroke(0.5.dp, theme.inkMuted.copy(alpha = 0.5f))
                        ) {
                            Text(
                                equip.uppercase(),
                                color = theme.inkMuted,
                                fontSize = 10.sp,
                                fontWeight = FontWeight.Bold,
                                modifier = Modifier.padding(horizontal = 8.dp, vertical = 4.dp)
                            )
                        }
                    }
                }

                Spacer(modifier = Modifier.height(24.dp))

                // Description
                Text(
                    "PROTOCOL DIRECTIVE",
                    color = theme.inkMuted,
                    fontSize = 12.sp,
                    fontWeight = FontWeight.Black,
                    letterSpacing = 2.sp
                )
                Text(
                    exercise.description,
                    color = MaterialTheme.colorScheme.onSurface.copy(alpha = 0.9f),
                    fontSize = 14.sp,
                    lineHeight = 20.sp,
                    modifier = Modifier.padding(top = 8.dp)
                )

                Spacer(modifier = Modifier.height(24.dp))

                // Cues
                if (exercise.cues.isNotEmpty()) {
                    Text(
                        "NEURAL CUES",
                        color = theme.inkMuted,
                        fontSize = 12.sp,
                        fontWeight = FontWeight.Black,
                        letterSpacing = 2.sp
                    )
                    exercise.cues.forEach { cue ->
                        Row(modifier = Modifier.padding(top = 12.dp)) {
                            Text("•", color = MaterialTheme.colorScheme.primary, fontWeight = FontWeight.Bold)
                            Spacer(modifier = Modifier.width(12.dp))
                            Text(
                                cue,
                                color = MaterialTheme.colorScheme.onSurface,
                                fontSize = 14.sp,
                                lineHeight = 18.sp
                            )
                        }
                    }
                }

                // Substitutions
                if (exercise.injurySubstitutions.isNotEmpty()) {
                    Spacer(modifier = Modifier.height(24.dp))
                    Text(
                        "INJURY SUBSTITUTIONS",
                        color = theme.inkMuted,
                        fontSize = 12.sp,
                        fontWeight = FontWeight.Black,
                        letterSpacing = 2.sp
                    )
                    exercise.injurySubstitutions.forEach { subId ->
                        val subName = availableExercises.find { it.id == subId }?.name ?: subId
                        Surface(
                            modifier = Modifier
                                .fillMaxWidth()
                                .padding(top = 8.dp)
                                .clickable { 
                                    availableExercises.find { it.id == subId }?.let {
                                        onExerciseClick(it)
                                    }
                                },
                            color = MaterialTheme.colorScheme.onSurface.copy(alpha = 0.05f),
                            shape = RoundedCornerShape(8.dp),
                            border = BorderStroke(0.5.dp, theme.inkMuted.copy(alpha = 0.3f))
                        ) {
                            Row(
                                modifier = Modifier.padding(12.dp),
                                verticalAlignment = Alignment.CenterVertically
                            ) {
                                Icon(Icons.Default.SwapHoriz, contentDescription = null, tint = MaterialTheme.colorScheme.primary, modifier = Modifier.size(16.dp))
                                Spacer(modifier = Modifier.width(12.dp))
                                Text(subName, color = MaterialTheme.colorScheme.onSurface, fontSize = 14.sp)
                            }
                        }
                    }
                }
                
                Spacer(modifier = Modifier.height(40.dp))
                
                Button(
                    onClick = onDismiss,
                    modifier = Modifier.fillMaxWidth().height(50.dp),
                    colors = ButtonDefaults.buttonColors(containerColor = MaterialTheme.colorScheme.onSurface.copy(alpha = 0.05f)),
                    shape = RoundedCornerShape(8.dp),
                    border = BorderStroke(1.dp, theme.inkMuted.copy(alpha = 0.2f))
                ) {
                    Text("RESUME PROTOCOL", color = MaterialTheme.colorScheme.onSurface, fontWeight = FontWeight.Bold)
                }
            }
        }

    }
}

@Composable
fun CyberFinisherDialog(onDone: (Int) -> Unit) {
    val theme = LocalNeonTheme.current
    var partialReps by remember { mutableStateOf(3) }
    
    Dialog(onDismissRequest = { /* Force completion */ }) {
        Surface(
            modifier = Modifier
                .fillMaxWidth()
                .padding(16.dp),
            color = MaterialTheme.colorScheme.background,
            shape = RoundedCornerShape(16.dp),
            border = BorderStroke(1.dp, MaterialTheme.colorScheme.primary)
        ) {
            Column(
                modifier = Modifier.padding(24.dp),
                horizontalAlignment = Alignment.CenterHorizontally
            ) {
                Text(
                    "CYBER FINISHER",
                    color = MaterialTheme.colorScheme.primary,
                    fontSize = 20.sp,
                    fontWeight = FontWeight.Black,
                    letterSpacing = 2.sp
                )
                
                Spacer(modifier = Modifier.height(16.dp))
                
                Text(
                    "LENGTHENED PARTIALS",
                    color = MaterialTheme.colorScheme.onSurface,
                    fontSize = 16.sp,
                    fontWeight = FontWeight.Bold
                )
                
                Text(
                    "Perform reps in the stretched position only. Focus on the bottom half of the movement.",
                    color = theme.inkMuted,
                    fontSize = 13.sp,
                    textAlign = TextAlign.Center,
                    modifier = Modifier.padding(top = 8.dp)
                )

                Spacer(modifier = Modifier.height(24.dp))
                
                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.Center,
                    modifier = Modifier.fillMaxWidth()
                ) {
                    IconButton(
                        onClick = { if (partialReps > 0) partialReps-- },
                        modifier = Modifier.size(48.dp)
                    ) {
                        Icon(Icons.Default.Remove, contentDescription = null, tint = MaterialTheme.colorScheme.primary)
                    }
                    
                    Text(
                        text = partialReps.toString(),
                        color = MaterialTheme.colorScheme.onSurface,
                        fontSize = 48.sp,
                        fontWeight = FontWeight.Black,
                        modifier = Modifier.padding(horizontal = 24.dp)
                    )
                    
                    IconButton(
                        onClick = { partialReps++ },
                        modifier = Modifier.size(48.dp)
                    ) {
                        Icon(Icons.Default.Add, contentDescription = null, tint = MaterialTheme.colorScheme.primary)
                    }
                }
                
                Text(
                    "TARGET: 3-5 REPS",
                    color = if (partialReps in 3..5) MaterialTheme.colorScheme.primary else theme.inkMuted,
                    fontSize = 12.sp,
                    fontWeight = FontWeight.Bold
                )

                Spacer(modifier = Modifier.height(32.dp))

                Button(
                    onClick = { onDone(partialReps) },
                    modifier = Modifier.fillMaxWidth().height(56.dp),
                    colors = ButtonDefaults.buttonColors(containerColor = MaterialTheme.colorScheme.primary),
                    shape = RoundedCornerShape(12.dp)
                ) {
                    Text("LOG & START STRETCH", color = MaterialTheme.colorScheme.onPrimary, fontWeight = FontWeight.Black)
                }
            }
        }
    }
}

@Composable
fun LoadedStretchDialog(
    remaining: Int,
    onSkip: () -> Unit
) {
    val theme = LocalNeonTheme.current
    Dialog(onDismissRequest = { /* Force completion */ }) {
        Surface(
            modifier = Modifier
                .fillMaxWidth()
                .padding(16.dp),
            color = MaterialTheme.colorScheme.background,
            shape = RoundedCornerShape(16.dp),
            border = BorderStroke(1.dp, Color(0xFFFF006E))
        ) {
            Column(
                modifier = Modifier.padding(24.dp),
                horizontalAlignment = Alignment.CenterHorizontally
            ) {
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.SpaceBetween,
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Box(modifier = Modifier.size(24.dp))
                    Text(
                        "LOADED STRETCH",
                        color = Color(0xFFFF006E),
                        fontSize = 20.sp,
                        fontWeight = FontWeight.Black,
                        letterSpacing = 2.sp
                    )
                    IconButton(onClick = onSkip, modifier = Modifier.size(24.dp)) {
                        Icon(
                            Icons.Default.Close,
                            contentDescription = "Skip Stretch",
                            tint = theme.inkMuted
                        )
                    }
                }
                
                Spacer(modifier = Modifier.height(20.dp))
                
                Box(contentAlignment = Alignment.Center) {
                    CircularProgressIndicator(
                        progress = { 1f },
                        modifier = Modifier.size(120.dp),
                        color = MaterialTheme.colorScheme.onSurface.copy(alpha = 0.1f),
                        strokeWidth = 8.dp
                    )
                    CircularProgressIndicator(
                        progress = { remaining / 45f },
                        modifier = Modifier.size(120.dp),
                        color = Color(0xFFFF006E),
                        strokeWidth = 8.dp
                    )
                    Text(
                        remaining.toString(),
                        color = MaterialTheme.colorScheme.onSurface,
                        fontSize = 32.sp,
                        fontWeight = FontWeight.Black
                    )
                }
                
                Spacer(modifier = Modifier.height(24.dp))
                
                val isInhale = (remaining % 6) >= 3
                Text(
                    text = if (isInhale) "BREATHE IN" else "BREATHE OUT",
                    color = MaterialTheme.colorScheme.onSurface,
                    fontSize = 18.sp,
                    fontWeight = FontWeight.Bold,
                    modifier = Modifier.graphicsLayer { alpha = if (remaining % 3 == 0) 0.5f else 1f }
                )
                
                Text(
                    "DEEP DIAPHRAGMATIC BREATHING",
                    color = theme.inkMuted,
                    fontSize = 12.sp,
                    modifier = Modifier.padding(top = 8.dp)
                )

                Spacer(modifier = Modifier.height(20.dp))

                LinearProgressIndicator(
                    progress = { remaining / 45f }, // Approx default
                    modifier = Modifier.fillMaxWidth().height(4.dp),
                    color = Color(0xFFFF006E),
                    trackColor = MaterialTheme.colorScheme.onSurface.copy(alpha = 0.1f)
                )

                Spacer(modifier = Modifier.height(16.dp))

                TextButton(
                    onClick = onSkip,
                    modifier = Modifier.fillMaxWidth()
                ) {
                    Text(
                        "SKIP STRETCH",
                        color = Color(0xFFFF006E),
                        fontWeight = FontWeight.Bold,
                        fontSize = 14.sp
                    )
                }
            }
        }
    }
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun ClusterLoggingDialog(
    sets: List<SetLog>,
    previousSets: List<SetLog>,
    uiState: WorkoutUiState,
    viewModel: WorkoutViewModel,
    onDismiss: () -> Unit
) {
    val theme = LocalNeonTheme.current
    val focusManager = LocalFocusManager.current
    var activeFieldEditor by remember { mutableStateOf<FieldEditor?>(null) }

    LaunchedEffect(uiState.workoutPhase) {
        if (uiState.workoutPhase == RestPausePhase.FINISHER || uiState.workoutPhase == RestPausePhase.LOADED_STRETCH) {
            onDismiss()
        }
    }

    Dialog(onDismissRequest = onDismiss) {
        Surface(
            modifier = Modifier
                .fillMaxWidth()
                .padding(16.dp),
            color = if (theme.mode == VisualMode.STEVE) theme.surface else MaterialTheme.colorScheme.background,
            shape = RoundedCornerShape(16.dp),
            border = BorderStroke(1.dp, if (theme.mode == VisualMode.STEVE) theme.hairline else Color(0xFF00FFAA).copy(alpha = 0.5f))
        ) {
            Column(modifier = Modifier.padding(20.dp)) {
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.SpaceBetween,
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Column {
                        Text(
                            "REST-PAUSE CLUSTER",
                            color = if (theme.mode == VisualMode.STEVE) theme.ink else Color(0xFF00FFAA),
                            fontSize = 18.sp,
                            fontWeight = FontWeight.Black,
                            letterSpacing = 1.sp
                        )
                        val weight = sets.firstOrNull()?.weight ?: 0f
                        Text(
                            "${if (weight % 1 == 0f) weight.toInt() else weight} LBS",
                            color = theme.inkMuted,
                            fontSize = 14.sp,
                            fontWeight = FontWeight.Bold
                        )
                    }
                    IconButton(onClick = onDismiss) {
                        Icon(Icons.Default.Close, contentDescription = "Close", tint = theme.inkMuted)
                    }
                }

                Spacer(modifier = Modifier.height(20.dp))

                // Timer Display if resting
                if (uiState.isResting) {
                    Column(
                        modifier = Modifier
                            .fillMaxWidth()
                            .background(if (theme.mode == VisualMode.STEVE) theme.surfaceRaised else Color(0xFF00FFAA).copy(alpha = 0.1f), RoundedCornerShape(8.dp))
                            .padding(16.dp),
                        horizontalAlignment = Alignment.CenterHorizontally
                    ) {
                        Text(
                            "NEURAL RECOVERY",
                            color = if (theme.mode == VisualMode.STEVE) theme.ink else Color(0xFF00FFAA),
                            fontSize = 10.sp,
                            fontWeight = FontWeight.Black,
                            letterSpacing = 2.sp
                        )
                        Text(
                            "${uiState.restTimeRemaining}s",
                            color = if (theme.mode == VisualMode.STEVE) theme.ink else Color(0xFF00FFAA),
                            fontSize = 32.sp,
                            fontWeight = FontWeight.Bold
                        )
                        LinearProgressIndicator(
                            progress = { uiState.restTimeRemaining / 15f },
                            modifier = Modifier
                                .fillMaxWidth()
                                .padding(top = 8.dp)
                                .height(2.dp),
                            color = if (theme.mode == VisualMode.STEVE) theme.ink else Color(0xFF00FFAA),
                            trackColor = theme.inkMuted.copy(alpha = 0.2f),
                        )
                    }
                    Spacer(modifier = Modifier.height(20.dp))
                }

                sets.sortedBy { it.clusterMiniSetIndex }.forEachIndexed { index, set ->
                    val prevSet = previousSets.find { it.clusterMiniSetIndex == set.clusterMiniSetIndex }
                    val isActive = !set.isCompleted && (index == 0 || sets[index - 1].isCompleted) && !uiState.isResting
                    val miniSetRowGreenHighlight = if (theme.mode == VisualMode.STEVE) {
                        Color(0xFF4CD964).copy(alpha = 0.32f)
                    } else if (theme.mode == VisualMode.PILOT) {
                        theme.accent.copy(alpha = 0.32f)
                    } else {
                        Color(0xFF00FF9C).copy(alpha = 0.28f)
                    }
                    val surfaceColor = if (set.isCompleted) {
                        miniSetRowGreenHighlight
                    } else if (isActive) {
                        if (theme.mode == VisualMode.PILOT) theme.accent.copy(alpha = 0.05f) else Color(0xFF00FFAA).copy(alpha = 0.05f)
                    } else {
                        Color.Transparent
                    }
                    val miniSetBorder = if (set.isCompleted) {
                        if (theme.mode == VisualMode.STEVE) BorderStroke(1.dp, Color(0xFF4CD964).copy(alpha = 0.8f))
                        else if (theme.mode == VisualMode.PILOT) BorderStroke(1.dp, theme.accent.copy(alpha = 0.8f))
                        else BorderStroke(1.dp, Color(0xFF00FF9C).copy(alpha = 0.7f))
                    } else if (isActive && !set.isCompleted) {
                        BorderStroke(1.dp, if (theme.mode == VisualMode.PILOT) theme.accent.copy(alpha = 0.3f) else Color(0xFF00FFAA).copy(alpha = 0.3f))
                    } else null

                    Surface(
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(vertical = 4.dp),
                        color = surfaceColor,
                        shape = RoundedCornerShape(8.dp),
                        border = miniSetBorder
                    ) {
                        Row(
                            modifier = Modifier.padding(8.dp),
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            Text(
                                "M-${index + 1}",
                                color = if (set.isCompleted) (if (theme.mode == VisualMode.STEVE) Color(0xFF1B5E20) else if (theme.mode == VisualMode.PILOT) theme.accent else Color(0xFF00FF9C)) else if (isActive) MaterialTheme.colorScheme.onSurface else theme.inkMuted,
                                fontSize = 16.sp,
                                fontWeight = FontWeight.Bold,
                                modifier = Modifier.width(40.dp)
                            )
                            
                            Column(modifier = Modifier.weight(1f)) {
                                Text("LAST", color = theme.inkMuted, fontSize = 10.sp)
                                Text(
                                    prevSet?.reps?.toString() ?: "-",
                                    color = MaterialTheme.colorScheme.onSurface,
                                    fontSize = 14.sp,
                                    fontWeight = FontWeight.Medium
                                )
                            }

                            val miniSetPlaceholder = set.prescribedReps?.toString()
                                ?: prevSet?.reps?.takeIf { it > 0 }?.toString()
                                ?: set.goalReps?.split("-", " ")?.firstOrNull()?.filter { it.isDigit() }?.takeIf { it.isNotEmpty() }
                                ?: "0"

                            EditableValueBox(
                                value = if (set.reps == 0 && !set.isCompleted) "" else set.reps.toString(),
                                readOnly = uiState.useCustomNumpadInFocusMode,
                                onValueChange = { 
                                    val newVal = it.toIntOrNull() ?: 0
                                    viewModel.updateSet(set, reps = newVal) 
                                },
                                onFocusChanged = { focused ->
                                    if (focused) {
                                        activeFieldEditor = FieldEditor(
                                            getValue = { set.reps.toString() },
                                            onValueChange = { str ->
                                                val newVal = if (str.isEmpty()) 0 else (str.toIntOrNull() ?: 0)
                                                viewModel.updateSet(set, reps = newVal)
                                            },
                                            onComplete = {
                                                viewModel.updateSet(set, isCompleted = true)
                                                focusManager.moveFocus(FocusDirection.Next)
                                            }
                                        )
                                    }
                                },
                                placeholder = miniSetPlaceholder,
                                modifier = Modifier.width(80.dp),
                                keyboardType = KeyboardType.Number
                            )

                            Spacer(modifier = Modifier.width(16.dp))

                            val checkBg = if (set.isCompleted) {
                                if (theme.mode == VisualMode.STEVE) Color(0xFF4CD964) else if (theme.mode == VisualMode.PILOT) theme.accent else Color(0xFF00FF9C)
                            } else theme.inkMuted.copy(alpha = 0.2f)

                            IconButton(
                                onClick = { viewModel.updateSet(set, isCompleted = !set.isCompleted) },
                                modifier = Modifier
                                    .size(36.dp)
                                    .background(
                                        checkBg,
                                        RoundedCornerShape(8.dp)
                                    )
                            ) {
                                Icon(
                                    Icons.Default.Check,
                                    contentDescription = null,
                                    tint = if (set.isCompleted) Color.Black else MaterialTheme.colorScheme.onSurface.copy(alpha = 0.5f),
                                    modifier = Modifier.size(20.dp)
                                )
                            }
                        }
                    }
                    if (uiState.userProfile?.rirCapturePerMiniSet == true) {
                        if (isActive || (set.isCompleted && set.rir != null)) {
                            Row(
                                modifier = Modifier.fillMaxWidth().padding(horizontal = 8.dp, vertical = 4.dp),
                                verticalAlignment = Alignment.CenterVertically,
                                horizontalArrangement = Arrangement.SpaceBetween
                            ) {
                                Text("REPS IN RESERVE", color = theme.inkMuted, fontSize = 10.sp, fontWeight = FontWeight.Bold)
                                Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                                    listOf(0, 1, 2, 3).forEach { rirValue ->
                                        val label = if (rirValue == 3) ">2" else rirValue.toString()
                                        val isSelected = set.rir == rirValue
                                        val chipColor = if (isSelected) Color(0xFF00FFAA) else theme.inkMuted.copy(alpha = 0.2f)
                                        
                                        Box(
                                            modifier = Modifier
                                                .size(width = 44.dp, height = 28.dp)
                                                .background(chipColor, RoundedCornerShape(4.dp))
                                                .clickable { viewModel.updateSet(set, rir = rirValue) },
                                            contentAlignment = Alignment.Center
                                        ) {
                                            Text(label, color = if (isSelected) MaterialTheme.colorScheme.onPrimary else MaterialTheme.colorScheme.onSurface, fontSize = 12.sp, fontWeight = FontWeight.Bold)
                                        }
                                    }
                                }
                            }
                        }
                    }
                }

                if (uiState.userProfile?.rirCapturePerMiniSet == false) {
                    val lastSet = sets.find { it.clusterMiniSetIndex == 3 }
                    if (lastSet != null) {
                        Spacer(modifier = Modifier.height(16.dp))
                        Row(
                            modifier = Modifier.fillMaxWidth().padding(horizontal = 8.dp),
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.SpaceBetween
                        ) {
                            Column {
                                Text("CLUSTER INTENSITY", color = MaterialTheme.colorScheme.onSurface, fontSize = 14.sp, fontWeight = FontWeight.Bold)
                                Text("How many left in the tank?", color = theme.inkMuted, fontSize = 10.sp)
                            }
                            Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                                listOf(0, 1, 2, 3).forEach { rirValue ->
                                    val label = if (rirValue == 3) ">2" else rirValue.toString()
                                    val isSelected = lastSet.rir == rirValue
                                    val chipColor = if (isSelected) Color(0xFF00FFAA) else theme.inkMuted.copy(alpha = 0.2f)
                                    
                                    Box(
                                        modifier = Modifier
                                            .size(width = 44.dp, height = 28.dp)
                                            .background(chipColor, RoundedCornerShape(4.dp))
                                            .clickable { viewModel.updateSet(lastSet, rir = rirValue) },
                                        contentAlignment = Alignment.Center
                                    ) {
                                        Text(label, color = if (isSelected) MaterialTheme.colorScheme.onPrimary else MaterialTheme.colorScheme.onSurface, fontSize = 12.sp, fontWeight = FontWeight.Bold)
                                    }
                                }
                            }
                        }
                    }
                }

                // Show Finishers if they exist
                val partials = sets.find { it.type == SetType.PARTIAL }
                val stretch = sets.find { it.type == SetType.STRETCH }
                
                if (partials != null || stretch != null) {
                    Spacer(modifier = Modifier.height(20.dp))
                    Text("CYBER FINISHERS", color = theme.inkMuted, fontSize = 10.sp, fontWeight = FontWeight.Black, letterSpacing = 1.sp)
                    Spacer(modifier = Modifier.height(8.dp))
                    
                    Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(12.dp)) {
                        if (partials != null) {
                            Surface(
                                modifier = Modifier.weight(1f),
                                color = MaterialTheme.colorScheme.primary.copy(alpha = 0.1f),
                                shape = RoundedCornerShape(8.dp),
                                border = BorderStroke(1.dp, MaterialTheme.colorScheme.primary.copy(alpha = 0.3f))
                            ) {
                                Column(Modifier.padding(12.dp), horizontalAlignment = Alignment.CenterHorizontally) {
                                    Text("PARTIALS", color = MaterialTheme.colorScheme.primary, fontSize = 10.sp, fontWeight = FontWeight.Bold)
                                    Text("${partials.reps}", color = MaterialTheme.colorScheme.onSurface, fontSize = 18.sp, fontWeight = FontWeight.Black)
                                }
                            }
                        }
                        
                        if (stretch != null) {
                            Surface(
                                modifier = Modifier.weight(1f),
                                color = Color(0xFFFF006E).copy(alpha = 0.1f),
                                shape = RoundedCornerShape(8.dp),
                                border = BorderStroke(1.dp, Color(0xFFFF006E).copy(alpha = 0.3f))
                            ) {
                                Column(Modifier.padding(12.dp), horizontalAlignment = Alignment.CenterHorizontally) {
                                    Text("STRETCH", color = Color(0xFFFF006E), fontSize = 10.sp, fontWeight = FontWeight.Bold)
                                    Text("${stretch.reps}s", color = MaterialTheme.colorScheme.onSurface, fontSize = 18.sp, fontWeight = FontWeight.Black)
                                }
                            }
                        }
                    }
                }

                Spacer(modifier = Modifier.height(24.dp))

                val totalReps = sets.filter { it.isCompleted && it.type == SetType.REST_PAUSE }.sumOf { it.reps }
                val prevTotal = previousSets.sumOf { it.reps }
                
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .background(MaterialTheme.colorScheme.onSurface.copy(alpha = 0.03f), RoundedCornerShape(8.dp))
                        .padding(16.dp),
                    horizontalArrangement = Arrangement.SpaceBetween,
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Column {
                        Text("TOTAL CLUSTER VOLUME", color = theme.inkMuted, fontSize = 10.sp, fontWeight = FontWeight.Bold)
                        Text("$totalReps REPS", color = MaterialTheme.colorScheme.onSurface, fontSize = 24.sp, fontWeight = FontWeight.Black)
                    }
                    
                    if (prevTotal > 0) {
                        val diff = totalReps - prevTotal
                        val color = if (diff >= 0) MaterialTheme.colorScheme.primary else Color(0xFFFF006E)
                        Column(horizontalAlignment = Alignment.End) {
                            Text("VS LAST", color = theme.inkMuted, fontSize = 10.sp)
                            Text(
                                "${if (diff >= 0) "+" else ""}$diff",
                                color = color,
                                fontSize = 20.sp,
                                fontWeight = FontWeight.Black
                            )
                        }
                    }
                }

                Spacer(modifier = Modifier.height(24.dp))

                if (uiState.useCustomNumpadInFocusMode) {
                    Spacer(modifier = Modifier.height(16.dp))
                    FocusCustomKeypad(
                        onKeyPress = { digit ->
                            if (activeFieldEditor != null) {
                                val editor = activeFieldEditor!!
                                val currentVal = editor.getValue()
                                val currentStr = if (currentVal == "0") "" else currentVal
                                val newStr = currentStr + digit
                                editor.onValueChange(newStr)
                            } else {
                                sets.find { !it.isCompleted }?.let { s ->
                                    val currentStr = s.reps.toString()
                                    val newStr = (if (currentStr == "0" || currentStr == "0.0") "" else currentStr) + digit
                                    newStr.toIntOrNull()?.let { r -> viewModel.updateSet(s, reps = r) }
                                }
                            }
                        },
                        onBackspace = {
                            if (activeFieldEditor != null) {
                                val editor = activeFieldEditor!!
                                val currentVal = editor.getValue()
                                val currentStr = if (currentVal == "0") "" else currentVal
                                val newStr = if (currentStr.length > 1) currentStr.dropLast(1) else "0"
                                editor.onValueChange(newStr)
                            } else {
                                sets.find { !it.isCompleted }?.let { s ->
                                    viewModel.updateSet(s, reps = 0)
                                }
                            }
                        },
                        onNext = {
                            focusManager.moveFocus(FocusDirection.Next)
                        },
                        onCompleteSet = {
                            if (activeFieldEditor != null) {
                                activeFieldEditor?.onComplete?.invoke()
                            } else {
                                sets.find { !it.isCompleted }?.let { s ->
                                    viewModel.updateSet(s, isCompleted = true)
                                    focusManager.moveFocus(FocusDirection.Next)
                                }
                            }
                        }
                    )
                    Spacer(modifier = Modifier.height(16.dp))
                }

                val isSteve = theme.mode == VisualMode.STEVE
                Button(
                    onClick = onDismiss,
                    modifier = Modifier
                        .fillMaxWidth()
                        .height(56.dp),
                    colors = ButtonDefaults.buttonColors(
                        containerColor = if (isSteve) theme.ink else Color(0xFF00FFAA),
                        contentColor = if (isSteve) theme.canvas else MaterialTheme.colorScheme.onPrimary
                    ),
                    shape = RoundedCornerShape(12.dp)
                ) {
                    Text("SYNC DATA", fontWeight = FontWeight.Black, fontSize = 16.sp)
                }
            }
        }

    }
}


@Composable
fun EditableValueBox(
    value: String,
    onValueChange: (String) -> Unit,
    onCommit: () -> Unit = {},
    modifier: Modifier = Modifier,
    keyboardType: KeyboardType = KeyboardType.Number,
    placeholder: String = "0",
    enabled: Boolean = true,
    readOnly: Boolean = false,
    isAutoIncremented: Boolean = false,
    autoIncrementReason: String? = null,
    onFocusChanged: (Boolean) -> Unit = {}
) {
    val theme = LocalNeonTheme.current
    val keyboardController = LocalSoftwareKeyboardController.current
    val focusRequester = remember { FocusRequester() }
    var text by remember { mutableStateOf(if (value == "0" || value == "0.0") "" else value) }
    var isFocused by remember { mutableStateOf(false) }
    var showInfoDialog by remember { mutableStateOf(false) }

    LaunchedEffect(value) {
        if (!isFocused || readOnly) {
            text = if (value == "0" || value == "0.0") "" else value
        }
    }

    val autoIncrementColor = Color(0xFF00FF9C)

    if (showInfoDialog) {
        AlertDialog(
            onDismissRequest = { showInfoDialog = false },
            confirmButton = {
                TextButton(onClick = { showInfoDialog = false }) {
                    Text("DISMISS", color = autoIncrementColor, fontFamily = FontFamily.Monospace)
                }
            },
            title = {
                Text(
                    text = "AUTO WEIGHT INCREMENT",
                    color = autoIncrementColor,
                    fontWeight = FontWeight.Bold,
                    fontFamily = FontFamily.Monospace,
                    fontSize = 14.sp
                )
            },
            text = {
                Text(
                    text = autoIncrementReason ?: "Working weight was automatically incremented because you reached your max rep goal.",
                    color = Color.White,
                    fontFamily = FontFamily.Monospace,
                    fontSize = 12.sp
                )
            },
            containerColor = Color(0xFF101418),
            shape = RoundedCornerShape(8.dp)
        )
    }

    Box(
        modifier = modifier
            .padding(horizontal = 4.dp)
            .background(if (enabled) (if (theme.mode == VisualMode.STEVE) theme.surface else theme.surfaceRaised) else Color.Transparent, RoundedCornerShape(4.dp))
            .border(
                width = if (isAutoIncremented) 1.dp else 0.dp,
                color = if (isAutoIncremented) autoIncrementColor else Color.Transparent,
                shape = RoundedCornerShape(4.dp)
            )
            .clickable(enabled = enabled) { focusRequester.requestFocus() }
            .padding(vertical = 4.dp),
        contentAlignment = Alignment.Center
    ) {
        if (isAutoIncremented) {
            Icon(
                imageVector = Icons.AutoMirrored.Filled.TrendingUp,
                contentDescription = "Auto Incremented",
                tint = autoIncrementColor,
                modifier = Modifier
                    .size(12.dp)
                    .align(Alignment.TopEnd)
                    .clickable { showInfoDialog = true }
            )
        }

        if (text.isEmpty()) {
            Text(
                text = placeholder,
                color = theme.inkMuted.copy(alpha = 0.5f),
                fontSize = 14.sp,
                textAlign = TextAlign.Center,
                fontFamily = FontFamily.Monospace
            )
        }

        BasicTextField(
            value = text,
            readOnly = readOnly,
            onValueChange = {
                val isValid = if (keyboardType == KeyboardType.Text) {
                    it.length <= 10
                } else {
                    it.isEmpty() || it.toDoubleOrNull() != null || it == "." || it == "," || it == "-"
                }
                
                if (isValid) {
                    text = it
                    onValueChange(it)
                }
            },
            enabled = enabled,
            textStyle = TextStyle(
                color = if (isAutoIncremented) autoIncrementColor else if (enabled) theme.ink else theme.inkMuted,
                fontSize = 14.sp,
                textAlign = TextAlign.Center,
                fontFamily = FontFamily.Monospace
            ),
            keyboardOptions = KeyboardOptions(
                keyboardType = keyboardType,
                autoCorrectEnabled = false,
                imeAction = androidx.compose.ui.text.input.ImeAction.Done
            ),
            keyboardActions = androidx.compose.foundation.text.KeyboardActions(
                onDone = { onCommit() }
            ),
            cursorBrush = SolidColor(theme.accent),
            singleLine = true,
            modifier = Modifier
                .fillMaxWidth()
                .focusRequester(focusRequester)
                .onFocusChanged { 
                    val wasFocused = isFocused
                    isFocused = it.isFocused
                    if (wasFocused != it.isFocused) {
                        if (it.isFocused && readOnly) {
                            keyboardController?.hide()
                        }
                        if (wasFocused && !it.isFocused) {
                            onCommit()
                        } else if (!wasFocused && it.isFocused) {
                            if (text == "0" || text == "0.0") {
                                text = ""
                            }
                        }
                        onFocusChanged(it.isFocused)
                    }
                }
        )
    }
}



@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun SetTypeSelectorBottomSheet(
    onTypeSelected: (SetType) -> Unit,
    onRemoveSet: () -> Unit,
    onDismiss: () -> Unit
) {
    val theme = LocalNeonTheme.current
    ModalBottomSheet(
        onDismissRequest = onDismiss,
        containerColor = theme.surfaceRaised,
        dragHandle = { BottomSheetDefaults.DragHandle(color = theme.inkMuted) }
    ) {
        Column(modifier = Modifier.padding(16.dp).padding(bottom = 32.dp)) {
            Text(
                "Select Set Type",
                color = MaterialTheme.colorScheme.onSurface,
                fontSize = 18.sp,
                fontWeight = FontWeight.Bold,
                modifier = Modifier.fillMaxWidth(),
                textAlign = TextAlign.Center
            )
            Spacer(modifier = Modifier.height(24.dp))
            
            SetTypeOption("W", "Warm Up Set", Color(0xFFFFA500)) { onTypeSelected(SetType.WARMUP) }
            SetTypeOption("1", "Normal Set", MaterialTheme.colorScheme.onSurface) { onTypeSelected(SetType.NORMAL) }
            SetTypeOption("P", "Power Set (Explosive)", Color(0xFFFFD700)) { onTypeSelected(SetType.POWER) }
            SetTypeOption("F", "Failure Set", Color(0xFFFF4444)) { onTypeSelected(SetType.FAILURE) }
            SetTypeOption("D", "Drop Set", Color(0xFF00CCFF)) { onTypeSelected(SetType.DROP) }
            SetTypeOption("RP", "Rest Pause", Color(0xFF00FFAA)) { onTypeSelected(SetType.REST_PAUSE) }
            SetTypeOption("WM", "Widowmaker (20 Reps)", Color(0xFFFF00FF)) { onTypeSelected(SetType.WIDOWMAKER) }
            SetTypeOption("GS", "Giant Set", Color(0xFF00CCFF)) { onTypeSelected(SetType.GS) }
            
            HorizontalDivider(color = theme.inkMuted.copy(alpha = 0.2f), modifier = Modifier.padding(vertical = 8.dp))
            
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .clickable { onRemoveSet() }
                    .padding(vertical = 12.dp),
                verticalAlignment = Alignment.CenterVertically
            ) {
                Icon(Icons.Default.Close, contentDescription = null, tint = Color.Red, modifier = Modifier.size(24.dp))
                Spacer(modifier = Modifier.width(16.dp))
                Text("Remove Set", color = Color.Red, fontSize = 16.sp)
            }
        }

    }
}

@Composable
fun SetTypeOption(label: String, description: String, color: Color, onClick: () -> Unit) {
    val theme = LocalNeonTheme.current
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .clickable { onClick() }
            .padding(vertical = 12.dp),
        verticalAlignment = Alignment.CenterVertically
    ) {
        Text(
            label,
            color = color,
            fontWeight = FontWeight.Bold,
            fontSize = 18.sp,
            modifier = Modifier.width(40.dp),
            textAlign = TextAlign.Center
        )
        Spacer(modifier = Modifier.width(16.dp))
        Text(description, color = MaterialTheme.colorScheme.onSurface, fontSize = 16.sp, modifier = Modifier.weight(1f))
        Icon(Icons.AutoMirrored.Filled.HelpOutline, contentDescription = null, tint = theme.inkMuted, modifier = Modifier.size(18.dp))
    }
    HorizontalDivider(color = theme.inkMuted.copy(alpha = 0.1f))
}

@OptIn(ExperimentalLayoutApi::class)
@Composable
fun WorkoutExploreScreen(
    uiState: WorkoutUiState,
    onBack: () -> Unit,
    onProtocolClick: (WorkoutProtocol) -> Unit,
    onAddProtocol: (WorkoutProtocol) -> Unit,
    onActivateAugment: (WorkoutAugment) -> Unit,
    onLaunchSoloAugment: (AugmentActivation) -> Unit,
    onAugmentDossier: (WorkoutAugment) -> Unit,
    onAugmentActionClick: (WorkoutAugment) -> Unit,
    onAddRoutine: (WorkoutRoutine) -> Unit,
    onOpenArsenal: () -> Unit = {}
) {
    val theme = LocalNeonTheme.current
    val sortedProtocols = remember {
        WorkoutProtocol.entries
            .filter { it.isSelectableEngine }
            .sortedBy { protocol ->
                when (protocol.dossier.recommendedLevel) {
                    ExperienceLevel.ANY -> 0
                    ExperienceLevel.NOVICE -> 1
                    ExperienceLevel.INTERMEDIATE -> 2
                    ExperienceLevel.ADVANCED -> 3
                }
            }
    }

    Column(
        modifier = Modifier
            .fillMaxSize()
            .background(theme.canvas)
            .statusBarsPadding()
    ) {
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .padding(16.dp),
            verticalAlignment = Alignment.CenterVertically
        ) {
            IconButton(onClick = onBack) {
                Icon(Icons.AutoMirrored.Filled.ArrowBack, contentDescription = "Back", tint = MaterialTheme.colorScheme.onSurface)
            }
            Text(
                "PROTOCOL ARCHIVE",
                color = MaterialTheme.colorScheme.onSurface,
                fontSize = 20.sp,
                fontWeight = FontWeight.Black,
                letterSpacing = 2.sp
            )
        }

        // Top Selector Switcher: PROTOCOLS vs ARSENAL
        Surface(
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = 16.dp, vertical = 4.dp),
            color = theme.surface,
            shape = RoundedCornerShape(8.dp),
            border = BorderStroke(1.dp, theme.accent.copy(alpha = 0.3f))
        ) {
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(4.dp),
                horizontalArrangement = Arrangement.SpaceBetween
            ) {
                Surface(
                    modifier = Modifier.weight(1f),
                    color = theme.accent.copy(alpha = 0.2f),
                    shape = RoundedCornerShape(6.dp),
                    border = BorderStroke(1.dp, theme.accent)
                ) {
                    Text(
                        text = "PROTOCOLS",
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(vertical = 10.dp),
                        color = theme.accent,
                        fontSize = 11.sp,
                        fontFamily = FontFamily.Monospace,
                        fontWeight = FontWeight.Bold,
                        textAlign = TextAlign.Center
                    )
                }

                Spacer(modifier = Modifier.width(6.dp))

                Surface(
                    modifier = Modifier
                        .weight(1f)
                        .clickable { onOpenArsenal() },
                    color = Color.Transparent,
                    shape = RoundedCornerShape(6.dp)
                ) {
                    Text(
                        text = "ARSENAL (LIFTS)",
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(vertical = 10.dp),
                        color = theme.inkMuted,
                        fontSize = 11.sp,
                        fontFamily = FontFamily.Monospace,
                        fontWeight = FontWeight.Bold,
                        textAlign = TextAlign.Center
                    )
                }
            }
        }

        Spacer(modifier = Modifier.height(8.dp))

        LazyColumn(
            modifier = Modifier
                .weight(1f)
                .padding(horizontal = 16.dp),
            verticalArrangement = Arrangement.spacedBy(16.dp)
        ) {
            item {
                Card(
                    modifier = Modifier
                        .fillMaxWidth()
                        .clickable { onOpenArsenal() }
                        .border(1.dp, theme.accent.copy(alpha = 0.5f), RoundedCornerShape(12.dp)),
                    colors = CardDefaults.cardColors(containerColor = theme.surfaceRaised)
                ) {
                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(16.dp),
                        horizontalArrangement = Arrangement.SpaceBetween,
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Column(modifier = Modifier.weight(1f)) {
                            Text(
                                text = "ARSENAL // LIFT CATALOG",
                                color = theme.accent,
                                fontSize = 15.sp,
                                fontFamily = FontFamily.Monospace,
                                fontWeight = FontWeight.Bold
                            )
                            Text(
                                text = "Browse movement slots, exercise families & rotation pools",
                                color = theme.inkMuted,
                                fontSize = 11.sp,
                                fontFamily = FontFamily.Monospace
                            )
                        }
                        Icon(
                            imageVector = Icons.Default.FitnessCenter,
                            contentDescription = null,
                            tint = theme.accent,
                            modifier = Modifier.size(22.dp)
                        )
                    }
                }
            }

            item {
                Text(
                    "CORE METHODOLOGIES",
                    color = MaterialTheme.colorScheme.primary,
                    fontSize = 10.sp,
                    fontWeight = FontWeight.Black,
                    letterSpacing = 1.sp,
                    modifier = Modifier.padding(bottom = 8.dp)
                )
            }

            items(sortedProtocols) { protocol ->
                val isActive = uiState.userProfile?.activeProtocol == protocol
                val dossier = protocol.dossier
                
                Surface(
                    modifier = Modifier
                        .fillMaxWidth(),
                    color = theme.surfaceRaised,
                    shape = RoundedCornerShape(12.dp),
                    border = BorderStroke(1.dp, if (isActive) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.onSurface.copy(alpha = 0.1f))
                ) {
                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .clickable { onProtocolClick(protocol) }
                            .padding(20.dp),
                        horizontalArrangement = Arrangement.SpaceBetween,
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Column(modifier = Modifier.weight(1f)) {
                            Row(verticalAlignment = Alignment.CenterVertically) {
                                Text(
                                    protocol.displayName,
                                    color = MaterialTheme.colorScheme.onSurface,
                                    fontSize = 18.sp,
                                    fontWeight = FontWeight.Black
                                )
                                if (isActive) {
                                    Spacer(modifier = Modifier.width(8.dp))
                                    Surface(
                                        color = MaterialTheme.colorScheme.primary,
                                        shape = RoundedCornerShape(4.dp)
                                    ) {
                                        Text(
                                            "ACTIVE",
                                            color = MaterialTheme.colorScheme.onPrimary,
                                            fontSize = 8.sp,
                                            fontWeight = FontWeight.Black,
                                            modifier = Modifier.padding(horizontal = 4.dp, vertical = 2.dp)
                                        )
                                    }
                                }
                            }
                            
                            Row(
                                modifier = Modifier.padding(top = 4.dp),
                                verticalAlignment = Alignment.CenterVertically,
                                horizontalArrangement = Arrangement.spacedBy(12.dp)
                            ) {
                                Text(
                                    protocol.loreName,
                                    color = MaterialTheme.colorScheme.primary.copy(alpha = 0.7f),
                                    fontSize = 10.sp,
                                    fontWeight = FontWeight.Bold,
                                    fontFamily = FontFamily.Monospace
                                )
                                
                                Text(
                                    protocol.frequencyCaption,
                                    color = MaterialTheme.colorScheme.onSurface.copy(alpha = 0.6f),
                                    fontSize = 10.sp,
                                    fontWeight = FontWeight.Bold
                                )
                                
                                val levelColor = when (dossier.recommendedLevel) {
                                    ExperienceLevel.ADVANCED -> Color(0xFFFF006E) // Cyber Red
                                    ExperienceLevel.INTERMEDIATE -> Color(0xFFFFA500) // Hazard Orange
                                    else -> MaterialTheme.colorScheme.primary // Cyber Green
                                }

                                Surface(
                                    color = levelColor.copy(alpha = 0.1f),
                                    shape = RoundedCornerShape(4.dp),
                                    border = BorderStroke(0.5.dp, levelColor.copy(alpha = 0.5f))
                                ) {
                                    Text(
                                        dossier.recommendedLevel.name,
                                        color = levelColor,
                                        fontSize = 8.sp,
                                        fontWeight = FontWeight.Black,
                                        modifier = Modifier.padding(horizontal = 6.dp, vertical = 2.dp)
                                    )
                                }
                            }
                        }
                        
                        Row(verticalAlignment = Alignment.CenterVertically) {
                            if (!isActive) {
                                IconButton(
                                    onClick = { onAddProtocol(protocol) },
                                    modifier = Modifier
                                        .size(32.dp)
                                        .background(MaterialTheme.colorScheme.primary.copy(alpha = 0.2f), CircleShape)
                                ) {
                                    Icon(
                                        Icons.Default.Add, 
                                        contentDescription = "Set Protocol Active", 
                                        tint = MaterialTheme.colorScheme.primary, 
                                        modifier = Modifier.size(20.dp)
                                    )
                                }
                            }
                        }
                    }
                }
            }

            item {
                Spacer(modifier = Modifier.height(24.dp))
                Text(
                    "AUGMENTATION MODULES",
                    color = Color(0xFFFF006E),
                    fontSize = 10.sp,
                    fontWeight = FontWeight.Black,
                    letterSpacing = 1.sp,
                    modifier = Modifier.padding(bottom = 8.dp)
                )
            }

            items(uiState.exploreAugments) { augment ->
                val activation = uiState.augmentActivations.find { it.augmentId == augment.id }
                AugmentCard(
                    augment = augment,
                    activation = activation,
                    onCardClick = { onAugmentDossier(augment) },
                    onActivate = { onActivateAugment(augment) },
                    onLaunchSolo = {
                        if (activation != null) {
                            onLaunchSoloAugment(activation)
                        }
                    },
                    onActionClick = { onAugmentActionClick(augment) }
                )
            }
        }

    }
}



@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun ProtocolConfigScreen(
    protocol: WorkoutProtocol,
    recommendedDays: Int,
    frequencyCopy: String,
    tempProfile: UserWorkoutProfile,
    onUpdateSchedule: (List<ScheduledDay>) -> Unit,
    onSave: () -> Unit,
    onCancel: () -> Unit
) {
    val theme = LocalNeonTheme.current
    val days = listOf("M", "T", "W", "T", "F", "S", "S")
    var showTimePickerForDay by remember { mutableStateOf<Int?>(null) }
    var applyTimeToAll by remember { mutableStateOf(true) }

    Column(
        modifier = Modifier
            .fillMaxSize()
            .background(MaterialTheme.colorScheme.background)
            .statusBarsPadding()
    ) {
        // Header
        Box(modifier = Modifier.fillMaxWidth().padding(16.dp)) {
            IconButton(onClick = onCancel, modifier = Modifier.align(Alignment.CenterStart)) {
                Icon(Icons.Default.Close, contentDescription = "Cancel", tint = MaterialTheme.colorScheme.onSurface)
            }
            Text(
                "REMINDERS · ${protocol.displayName} · ${recommendedDays}× / WEEK",
                color = MaterialTheme.colorScheme.onSurface,
                fontSize = 12.sp,
                fontWeight = FontWeight.Black,
                letterSpacing = 2.sp,
                modifier = Modifier.align(Alignment.Center)
            )
        }

        LazyColumn(
            modifier = Modifier.weight(1f).padding(horizontal = 24.dp)
        ) {
            item {
                Text(
                    "CALIBRATE UPLINK",
                    color = MaterialTheme.colorScheme.onSurface,
                    style = MaterialTheme.typography.headlineMedium,
                    fontWeight = FontWeight.Black
                )
                
                Text(
                    frequencyCopy,
                    color = theme.inkMuted,
                    style = MaterialTheme.typography.bodyMedium,
                    modifier = Modifier.padding(top = 8.dp)
                )

                Spacer(modifier = Modifier.height(32.dp))

                val selectedCount = tempProfile.scheduledDays.size
                if (selectedCount != recommendedDays) {
                    val warnText = when {
                        protocol == WorkoutProtocol.HST && selectedCount > recommendedDays -> "LADDER ASSUMES 3×. EXTRA DAYS COMPRESS THE WAVE."
                        protocol == WorkoutProtocol.STARTING_STRENGTH && selectedCount != recommendedDays -> "3× IS THE LINEAR PROGRESSION CADENCE."
                        protocol == WorkoutProtocol.FIVE_THREE_ONE && selectedCount < recommendedDays -> "4TH MAIN WILL LAG THIS CYCLE."
                        protocol == WorkoutProtocol.WESTSIDE && selectedCount != recommendedDays -> "MISSING A ME OR DE DAY."
                        else -> null
                    }
                    
                    warnText?.let {
                        Surface(
                            color = Color(0xFFFF006E).copy(alpha = 0.1f),
                            shape = RoundedCornerShape(8.dp),
                            border = BorderStroke(1.dp, Color(0xFFFF006E).copy(alpha = 0.5f)),
                            modifier = Modifier.padding(bottom = 24.dp)
                        ) {
                            Row(
                                modifier = Modifier.padding(horizontal = 12.dp, vertical = 8.dp),
                                verticalAlignment = Alignment.CenterVertically
                            ) {
                                Icon(Icons.Default.Warning, contentDescription = null, tint = Color(0xFFFF006E), modifier = Modifier.size(16.dp))
                                Spacer(Modifier.width(8.dp))
                                Text(it, color = Color(0xFFFF006E), fontSize = 11.sp, fontWeight = FontWeight.Bold)
                            }
                        }
                    }
                }

                Text(
                    "TRAINING SCHEDULE",
                    color = MaterialTheme.colorScheme.primary,
                    fontSize = 10.sp,
                    fontWeight = FontWeight.Black,
                    letterSpacing = 1.sp
                )

                Spacer(modifier = Modifier.height(16.dp))

                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(bottom = 24.dp),
                    horizontalArrangement = Arrangement.SpaceBetween,
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Text("APPLY SAME TIME TO ALL", color = MaterialTheme.colorScheme.onSurface, fontSize = 12.sp, fontWeight = FontWeight.Bold)
                    Switch(
                        checked = applyTimeToAll, 
                        onCheckedChange = { applyTimeToAll = it }, 
                        colors = SwitchDefaults.colors(checkedThumbColor = MaterialTheme.colorScheme.primary)
                    )
                }

                Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween) {
                    days.forEachIndexed { index, label ->
                        val dayId = index + 1
                        val scheduled = tempProfile.scheduledDays.find { it.dayOfWeek == dayId }
                        val isSelected = scheduled != null
                        Column(horizontalAlignment = Alignment.CenterHorizontally) {
                            Surface(
                                modifier = Modifier
                                    .size(40.dp)
                                    .clickable { 
                                        if (isSelected) {
                                            onUpdateSchedule(tempProfile.scheduledDays.filter { it.dayOfWeek != dayId })
                                        } else {
                                            val baseTime = tempProfile.scheduledDays.firstOrNull()?.time ?: "09:00"
                                            onUpdateSchedule(tempProfile.scheduledDays + ScheduledDay(dayId, baseTime))
                                        }
                                    }, 
                                color = if (isSelected) theme.ink else theme.inkMuted, 
                                shape = CircleShape, 
                                border = BorderStroke(1.dp, if (isSelected) MaterialTheme.colorScheme.primary else theme.hairline)
                            ) {
                                Box(contentAlignment = Alignment.Center) { 
                                    Text(label, color = if (isSelected) MaterialTheme.colorScheme.primary else theme.inkMuted, fontWeight = FontWeight.Bold) 
                                }
                            }
                            if (scheduled != null) {
                                Text(
                                    scheduled.time, 
                                    color = theme.inkMuted, 
                                    fontSize = 9.sp, 
                                    modifier = Modifier.padding(top = 4.dp).clickable { showTimePickerForDay = dayId }
                                )
                            }
                        }
                    }
                }

                Spacer(modifier = Modifier.height(48.dp))

                Text(
                    "NEURAL REMINDERS",
                    color = MaterialTheme.colorScheme.primary,
                    fontSize = 10.sp,
                    fontWeight = FontWeight.Black,
                    letterSpacing = 1.sp
                )
                
                Spacer(modifier = Modifier.height(16.dp))
                
                Surface(
                    modifier = Modifier.fillMaxWidth(),
                    color = theme.surfaceRaised,
                    shape = RoundedCornerShape(8.dp)
                ) {
                    Row(
                        modifier = Modifier.padding(16.dp),
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Icon(Icons.Default.NotificationsActive, contentDescription = null, tint = MaterialTheme.colorScheme.primary)
                        Spacer(Modifier.width(16.dp))
                        Column {
                            Text("PUSH NOTIFICATIONS", color = MaterialTheme.colorScheme.onSurface, fontSize = 14.sp, fontWeight = FontWeight.Bold)
                            Text("Receive pings at the start of your neural windows.", color = theme.inkMuted, fontSize = 11.sp)
                        }
                        Spacer(Modifier.weight(1f))
                        Switch(checked = true, onCheckedChange = {}, enabled = false, colors = SwitchDefaults.colors(checkedThumbColor = MaterialTheme.colorScheme.primary))
                    }
                }
            }
        }

        // Action Button
        Box(modifier = Modifier.padding(24.dp).navigationBarsPadding()) {
            Button(
                onClick = onSave,
                modifier = Modifier.fillMaxWidth().height(56.dp),
                colors = ButtonDefaults.buttonColors(containerColor = MaterialTheme.colorScheme.primary),
                shape = RoundedCornerShape(12.dp)
            ) {
                Text("ESTABLISH NEURAL LINK", color = MaterialTheme.colorScheme.onPrimary, fontWeight = FontWeight.Black)
            }
        }

        if (showTimePickerForDay != null) {
            val initialTime = tempProfile.scheduledDays.find { it.dayOfWeek == showTimePickerForDay }?.time ?: "09:00"
            val initialHour = initialTime.split(":")[0].toIntOrNull() ?: 9
            val initialMinute = initialTime.split(":")[1].toIntOrNull() ?: 0
            
            val timePickerState = rememberTimePickerState(
                initialHour = initialHour,
                initialMinute = initialMinute
            )

            AlertDialog(
                onDismissRequest = { showTimePickerForDay = null }, 
                confirmButton = { 
                    TextButton(onClick = { 
                        val newTime = "%02d:%02d".format(timePickerState.hour, timePickerState.minute)
                        if (applyTimeToAll) {
                            onUpdateSchedule(tempProfile.scheduledDays.map { it.copy(time = newTime) })
                        } else {
                            onUpdateSchedule(tempProfile.scheduledDays.map { if (it.dayOfWeek == showTimePickerForDay) it.copy(time = newTime) else it })
                        }
                        showTimePickerForDay = null 
                    }) { 
                        Text("CONFIRM", color = MaterialTheme.colorScheme.primary, fontWeight = FontWeight.Bold) 
                    } 
                },
                dismissButton = {
                    TextButton(onClick = { showTimePickerForDay = null }) {
                        Text("CANCEL", color = theme.inkMuted)
                    }
                },
                title = { 
                    Text(
                        "TRAINING TIME WINDOW", 
                        color = MaterialTheme.colorScheme.onSurface,
                        fontSize = 16.sp,
                        fontWeight = FontWeight.Black,
                        letterSpacing = 1.sp
                    ) 
                }, 
                text = { 
                    Box(
                        modifier = Modifier.fillMaxWidth().padding(vertical = 8.dp),
                        contentAlignment = Alignment.Center
                    ) {
                        TimePicker(state = timePickerState) 
                    }
                }, 
                containerColor = theme.surfaceRaised,
                shape = RoundedCornerShape(16.dp)
            )
        }

    }
}

@Composable
fun ProtocolDetailScreen(
    protocol: WorkoutProtocol,
    uiState: WorkoutUiState,
    viewModel: WorkoutViewModel,
    onBack: () -> Unit,
    onStartProtocol: (WorkoutProtocol) -> Unit,
    onAddProtocol: (WorkoutProtocol) -> Unit,
    onAddRoutine: (WorkoutRoutine) -> Unit,
    onRoutineClick: (WorkoutRoutine) -> Unit
) {
    val theme = LocalNeonTheme.current
    val dossier = protocol.dossier
    val isIntakeNeeded = viewModel.isIntakeNeededForProtocol(protocol)
    val isActive = uiState.userProfile?.activeProtocol == protocol

    Column(
        modifier = Modifier
            .fillMaxSize()
            .background(theme.canvas)
            .statusBarsPadding()
    ) {
        // Header
        Box(modifier = Modifier.fillMaxWidth().padding(16.dp)) {
            IconButton(onClick = onBack, modifier = Modifier.align(Alignment.CenterStart)) {
                Icon(Icons.AutoMirrored.Filled.ArrowBack, contentDescription = "Back", tint = MaterialTheme.colorScheme.onSurface)
            }
            Text(
                "PROTOCOL DOSSIER",
                color = MaterialTheme.colorScheme.onSurface,
                fontSize = 12.sp,
                fontWeight = FontWeight.Black,
                letterSpacing = 2.sp,
                modifier = Modifier.align(Alignment.Center),
                fontFamily = FontFamily.Monospace
            )
        }

        LazyColumn(
            modifier = Modifier.weight(1f).padding(horizontal = 24.dp),
            verticalArrangement = Arrangement.spacedBy(32.dp),
            contentPadding = PaddingValues(bottom = 32.dp)
        ) {
            item {
                Column {
                    Text(
                        dossier.displayName,
                        color = MaterialTheme.colorScheme.onSurface,
                        style = MaterialTheme.typography.headlineLarge,
                        fontWeight = FontWeight.Black
                    )
                    Text(
                        dossier.loreName,
                        color = MaterialTheme.colorScheme.primary,
                        fontSize = 12.sp,
                        fontWeight = FontWeight.Bold,
                        fontFamily = FontFamily.Monospace,
                        letterSpacing = 1.sp
                    )
                }
            }

            item { DossierSection("FOCUS", dossier.focus) }

            item { 
                DossierSection("RECOMMENDED", "") {
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        Surface(
                            color = MaterialTheme.colorScheme.primary.copy(alpha = 0.1f),
                            shape = RoundedCornerShape(4.dp),
                            border = BorderStroke(1.dp, MaterialTheme.colorScheme.primary)
                        ) {
                            Text(
                                dossier.recommendedLevel.name,
                                color = MaterialTheme.colorScheme.primary,
                                fontSize = 10.sp,
                                fontWeight = FontWeight.Black,
                                modifier = Modifier.padding(horizontal = 8.dp, vertical = 4.dp)
                            )
                        }
                        Spacer(Modifier.width(12.dp))
                        Text(dossier.alsoFits, color = theme.inkMuted, fontSize = 13.sp)
                    }
                }
            }

            item { DossierSection("FREQUENCY", "${dossier.daysPerWeek}× / WEEK") }

            item { DossierSection("CONTRACT", dossier.loggingContract) }

            item { DossierSection("INTAKE", dossier.intake) }

            if (protocol == WorkoutProtocol.CYBER_CRAPP) {
                item {
                    DossierSection("ROTATION MODE", "") {
                        Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                            Row(
                                modifier = Modifier.fillMaxWidth().selectableGroup(),
                                horizontalArrangement = Arrangement.spacedBy(8.dp)
                            ) {
                                CyberCrappRotationMode.entries.forEach { mode ->
                                    val isSelected = uiState.cyberCrappRotationMode == mode
                                    val buttonBg = if (isSelected) theme.surfaceRaised else theme.canvas
                                    val textColor = if (isSelected) theme.ink else theme.ink.copy(alpha = 0.5f)
                                    val borderColor = if (isSelected) theme.accent else theme.accent.copy(alpha = 0.2f)

                                    Surface(
                                        onClick = { viewModel.setCyberCrappRotationMode(mode) },
                                        modifier = Modifier.weight(1f).height(44.dp),
                                        shape = RoundedCornerShape(8.dp),
                                        color = buttonBg,
                                        border = BorderStroke(if (isSelected) 1.5.dp else 1.dp, borderColor)
                                    ) {
                                        Box(contentAlignment = Alignment.Center) {
                                            Text(
                                                text = if (mode == CyberCrappRotationMode.STRAIGHT) "STRAIGHT" else "A / B",
                                                color = textColor,
                                                fontWeight = FontWeight.Bold,
                                                fontSize = 12.sp,
                                                fontFamily = FontFamily.Monospace
                                            )
                                        }
                                    }
                                }
                            }
                            Text(
                                text = if (uiState.cyberCrappRotationMode == CyberCrappRotationMode.STRAIGHT)
                                    "Straight — strength focus, same lifts"
                                else
                                    "A/B — lower overuse risk, alternating variants",
                                color = theme.ink.copy(alpha = 0.6f),
                                fontSize = 12.sp
                            )
                        }
                    }
                }
            }

            item {
                DossierSection("TENETS", "") {
                    Column(verticalArrangement = Arrangement.spacedBy(12.dp)) {
                        dossier.tenets.forEachIndexed { index, tenet ->
                            Row {
                                Text("0", color = MaterialTheme.colorScheme.primary, fontSize = 13.sp, fontFamily = FontFamily.Monospace)
                                Text("${index + 1}", color = MaterialTheme.colorScheme.primary, fontSize = 13.sp, fontFamily = FontFamily.Monospace)
                                Spacer(Modifier.width(12.dp))
                                Text(tenet, color = MaterialTheme.colorScheme.onSurface.copy(alpha = 0.8f), fontSize = 14.sp)
                            }
                        }
                    }
                }
            }

            item { DossierSection("SESSION", dossier.sessionAnatomy) }

            item { DossierSection("NOT THIS", dossier.notThis) }
        }

        // Footer
        Box(modifier = Modifier.padding(24.dp).navigationBarsPadding()) {
            if (isActive) {
                Button(
                    onClick = onBack,
                    modifier = Modifier.fillMaxWidth().height(56.dp),
                    colors = ButtonDefaults.buttonColors(containerColor = theme.surfaceRaised),
                    shape = RoundedCornerShape(12.dp),
                    border = BorderStroke(1.dp, MaterialTheme.colorScheme.primary)
                ) {
                    Text("CURRENTLY ACTIVE", color = MaterialTheme.colorScheme.primary, fontWeight = FontWeight.Black)
                }
            } else {
                val cta = if (isIntakeNeeded) "CALIBRATE ENGINE" else "SET ACTIVE"
                Button(
                    onClick = { onAddProtocol(protocol) },
                    modifier = Modifier.fillMaxWidth().height(56.dp),
                    colors = ButtonDefaults.buttonColors(containerColor = MaterialTheme.colorScheme.primary),
                    shape = RoundedCornerShape(12.dp)
                ) {
                    Text(cta, color = MaterialTheme.colorScheme.onPrimary, fontWeight = FontWeight.Black)
                }
            }
        }
    }
}

@Composable
fun DossierSection(label: String, content: String, customContent: @Composable () -> Unit = {}) {
    val theme = LocalNeonTheme.current
    Column {
        Text(
            label,
            color = MaterialTheme.colorScheme.primary,
            fontSize = 10.sp,
            fontWeight = FontWeight.Black,
            letterSpacing = 2.sp,
            fontFamily = FontFamily.Monospace
        )
        Spacer(Modifier.height(8.dp))
        if (content.isNotEmpty()) {
            Text(
                content,
                color = MaterialTheme.colorScheme.onSurface.copy(alpha = 0.9f),
                fontSize = 15.sp,
                lineHeight = 22.sp
            )
        } else {
            customContent()
        }
    }
}

@Composable
fun RoutinePreviewScreen(
    routine: WorkoutRoutine,
    onBack: () -> Unit,
    onAdd: (WorkoutRoutine) -> Unit,
    onStart: (WorkoutRoutine) -> Unit
) {
    val theme = LocalNeonTheme.current
    Column(
        modifier = Modifier
            .fillMaxSize()
            .background(theme.canvas)
            .statusBarsPadding()
    ) {
        // Header
        Box(modifier = Modifier.fillMaxWidth().padding(16.dp)) {
            IconButton(onClick = onBack, modifier = Modifier.align(Alignment.CenterStart)) {
                Icon(Icons.AutoMirrored.Filled.ArrowBack, contentDescription = "Back", tint = MaterialTheme.colorScheme.onSurface)
            }
            Text(
                "ROUTINE PREVIEW",
                color = MaterialTheme.colorScheme.onSurface,
                fontSize = 12.sp,
                fontWeight = FontWeight.Black,
                letterSpacing = 2.sp,
                modifier = Modifier.align(Alignment.Center)
            )
        }

        LazyColumn(
            modifier = Modifier.weight(1f).padding(horizontal = 24.dp)
        ) {
            item {
                Text(
                    routine.name,
                    color = MaterialTheme.colorScheme.onSurface,
                    style = MaterialTheme.typography.headlineMedium,
                    fontWeight = FontWeight.Black
                )
                
                Text(
                    routine.protocol.displayName,
                    color = MaterialTheme.colorScheme.primary,
                    fontSize = 12.sp,
                    fontWeight = FontWeight.Black,
                    letterSpacing = 1.sp,
                    modifier = Modifier.padding(top = 4.dp)
                )

                routine.description?.let {
                    Text(
                        it,
                        color = theme.inkMuted,
                        style = MaterialTheme.typography.bodyMedium,
                        modifier = Modifier.padding(top = 16.dp)
                    )
                }

                Spacer(modifier = Modifier.height(32.dp))
                
                Text(
                    "PRESCRIBED EXERCISES",
                    color = MaterialTheme.colorScheme.primary,
                    fontSize = 10.sp,
                    fontWeight = FontWeight.Black,
                    letterSpacing = 1.sp
                )
                
                Spacer(modifier = Modifier.height(16.dp))
            }

            items(routine.exercises) { routineExercise ->
                Surface(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(bottom = 24.dp),
                    color = Color.Transparent
                ) {
                    Column {
                        Row(verticalAlignment = Alignment.CenterVertically) {
                            Text(
                                routineExercise.exercise.name.uppercase(),
                                color = MaterialTheme.colorScheme.onSurface,
                                fontSize = 16.sp,
                                fontWeight = FontWeight.Black
                            )
                            Spacer(Modifier.weight(1f))
                            Text(
                                "${routineExercise.sets.size} SETS",
                                color = MaterialTheme.colorScheme.primary,
                                fontSize = 12.sp,
                                fontWeight = FontWeight.Bold
                            )
                        }

                        if (routineExercise.exercise.muscleGroups.isNotEmpty()) {
                            Text(
                                routineExercise.exercise.muscleGroups.joinToString(" • ").uppercase(),
                                color = theme.inkMuted,
                                fontSize = 10.sp,
                                fontWeight = FontWeight.Bold,
                                modifier = Modifier.padding(top = 4.dp)
                            )
                        }

                        Spacer(modifier = Modifier.height(12.dp))

                        // Sets Preview
                        routineExercise.sets.forEachIndexed { index, set ->
                            Row(
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .padding(vertical = 4.dp),
                                verticalAlignment = Alignment.CenterVertically
                            ) {
                                val typeLabel = when (set.type) {
                                    SetType.WARMUP -> "WARMUP"
                                    SetType.REST_PAUSE -> "REST-PAUSE"
                                    SetType.POWER -> "POWER"
                                    SetType.WIDOWMAKER -> "WIDOWMAKER"
                                    SetType.GS -> "GIANT SET"
                                    SetType.PARTIAL -> "PARTIAL"
                                    SetType.STRETCH -> "STRETCH"
                                    else -> "SET ${index + 1}"
                                }
                                val typeColor = if (theme.mode == VisualMode.STEVE) theme.ink else when (set.type) {
                                    SetType.WARMUP -> Color(0xFFFFA500)
                                    SetType.REST_PAUSE -> Color(0xFF00FFAA)
                                    SetType.POWER -> Color(0xFFFFD700)
                                    SetType.WIDOWMAKER -> Color(0xFFFF00FF)
                                    SetType.GS -> Color(0xFF00CCFF)
                                    SetType.PARTIAL -> MaterialTheme.colorScheme.primary
                                    SetType.STRETCH -> Color(0xFFFF006E)
                                    else -> MaterialTheme.colorScheme.onSurface.copy(alpha = 0.7f)
                                }
                                
                                Text(
                                    typeLabel,
                                    color = typeColor,
                                    fontSize = 11.sp,
                                    fontWeight = FontWeight.Black,
                                    modifier = Modifier.width(100.dp)
                                )
                                
                                if (set.goalReps != null) {
                                    Text(
                                        "GOAL: ${set.goalReps}",
                                        color = MaterialTheme.colorScheme.onSurface,
                                        fontSize = 11.sp,
                                        fontWeight = FontWeight.Bold
                                    )
                                }
                            }
                        }

                        if (routineExercise.exercise.cues.isNotEmpty()) {
                            Spacer(modifier = Modifier.height(12.dp))
                            Surface(
                                modifier = Modifier.fillMaxWidth(),
                                color = theme.surfaceRaised.copy(alpha = 0.5f),
                                shape = RoundedCornerShape(4.dp)
                            ) {
                                Text(
                                    "NEURAL CUE: ${routineExercise.exercise.cues.first()}",
                                    color = theme.inkMuted,
                                    fontSize = 10.sp,
                                    lineHeight = 14.sp,
                                    modifier = Modifier.padding(8.dp)
                                )
                            }
                        }
                    }
                }
            }
        }

        // Bottom Actions
        Column(modifier = Modifier.padding(24.dp).navigationBarsPadding()) {
            Button(
                onClick = { onAdd(routine) },
                modifier = Modifier.fillMaxWidth().height(56.dp),
                colors = ButtonDefaults.buttonColors(containerColor = if (routine.isAddedToLibrary) theme.surface else theme.surfaceRaised),
                shape = RoundedCornerShape(12.dp),
                border = if (!routine.isAddedToLibrary) BorderStroke(1.dp, MaterialTheme.colorScheme.primary) else null
            ) {
                Icon(
                    if (routine.isAddedToLibrary) Icons.Default.CheckCircle else Icons.Default.Download,
                    contentDescription = null,
                    tint = if (routine.isAddedToLibrary) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.onSurface
                )
                Spacer(Modifier.width(12.dp))
                Text(
                    if (routine.isAddedToLibrary) "ROUTINE ARCHIVED" else "ADD TO MY ROUTINES",
                    color = if (routine.isAddedToLibrary) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.onSurface,
                    fontWeight = FontWeight.Black
                )
            }
            
            Spacer(modifier = Modifier.height(12.dp))

            Button(
                onClick = { onStart(routine) },
                modifier = Modifier.fillMaxWidth().height(56.dp),
                colors = ButtonDefaults.buttonColors(containerColor = MaterialTheme.colorScheme.primary),
                shape = RoundedCornerShape(12.dp)
            ) {
                Text("INITIALIZE SESSION", color = MaterialTheme.colorScheme.onPrimary, fontWeight = FontWeight.Black)
            }
        }

    }
}

@Composable
fun RestTimerAdjustmentDialog(
    uiState: WorkoutUiState,
    viewModel: WorkoutViewModel,
    onDismiss: () -> Unit
) {
    val theme = LocalNeonTheme.current
    Dialog(onDismissRequest = onDismiss) {
        Surface(
            modifier = Modifier
                .fillMaxWidth()
                .padding(16.dp),
            color = theme.surfaceRaised,
            shape = RoundedCornerShape(12.dp),
            border = BorderStroke(1.dp, Color(0xFF007AFF).copy(alpha = 0.5f))
        ) {
            Column(
                modifier = Modifier.padding(24.dp),
                horizontalAlignment = Alignment.CenterHorizontally
            ) {
                Text(
                    "UPDATE REST TIMERS",
                    color = MaterialTheme.colorScheme.onSurface,
                    fontSize = 18.sp,
                    fontWeight = FontWeight.Black,
                    letterSpacing = 1.sp
                )
                
                Text(
                    "Completed timers will not be affected. Durations will be saved for next time.",
                    color = theme.inkMuted,
                    fontSize = 11.sp,
                    textAlign = TextAlign.Center,
                    modifier = Modifier.padding(top = 8.dp, bottom = 24.dp)
                )
                
                TimerConfigRow("Work Set", uiState.workSetRestTime) { viewModel.updateWorkSetRestTime(it) }
                Spacer(Modifier.height(12.dp))
                TimerConfigRow("Warm-up Set", uiState.warmupSetRestTime) { viewModel.updateWarmupSetRestTime(it) }
                Spacer(Modifier.height(12.dp))
                TimerConfigRow("Drop Set", uiState.dropSetRestTime) { viewModel.updateDropSetRestTime(it) }
                
                Spacer(Modifier.height(24.dp))
                
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.SpaceBetween,
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Column {
                        Text("AUTO-START TIMER", color = MaterialTheme.colorScheme.onSurface, fontSize = 14.sp, fontWeight = FontWeight.Bold)
                        Text("Starts when set is completed", color = theme.inkMuted, fontSize = 11.sp)
                    }
                    Switch(
                        checked = uiState.isAutoStartTimerEnabled,
                        onCheckedChange = { viewModel.toggleAutoStartTimer() },
                        colors = SwitchDefaults.colors(checkedThumbColor = MaterialTheme.colorScheme.primary)
                    )
                }

                Spacer(Modifier.height(16.dp))

                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.SpaceBetween,
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Text("DISPLAY MODE", color = MaterialTheme.colorScheme.onSurface, fontSize = 14.sp, fontWeight = FontWeight.Bold)
                    
                    val modes = RestTimerMode.entries.filter { it != RestTimerMode.NONE }
                    Row {
                        modes.forEach { mode ->
                            val isSelected = uiState.restTimerMode == mode
                            Surface(
                                modifier = Modifier
                                    .padding(start = 4.dp)
                                    .clickable { viewModel.updateRestTimerMode(mode) },
                                color = if (isSelected) Color(0xFF007AFF) else theme.surface,
                                shape = RoundedCornerShape(4.dp)
                            ) {
                                Text(
                                    mode.name, 
                                    color = MaterialTheme.colorScheme.onSurface, 
                                    fontSize = 10.sp, 
                                    fontWeight = FontWeight.Bold,
                                    modifier = Modifier.padding(horizontal = 8.dp, vertical = 4.dp)
                                )
                            }
                        }
                    }
                }
                
                Spacer(modifier = Modifier.height(32.dp))
                
                Button(
                    onClick = onDismiss,
                    modifier = Modifier.fillMaxWidth().height(48.dp),
                    colors = ButtonDefaults.buttonColors(containerColor = Color(0xFF007AFF)),
                    shape = RoundedCornerShape(8.dp)
                ) {
                    Text("UPDATE REST TIMERS", color = MaterialTheme.colorScheme.onSurface, fontWeight = FontWeight.Bold)
                }
            }
        }

    }
}

@Composable
fun TimerConfigRow(label: String, currentSeconds: Int, onUpdate: (Int) -> Unit) {
    val theme = LocalNeonTheme.current
    Row(
        modifier = Modifier.fillMaxWidth(),
        horizontalArrangement = Arrangement.SpaceBetween,
        verticalAlignment = Alignment.CenterVertically
    ) {
        Text(label, color = MaterialTheme.colorScheme.onSurface, fontWeight = FontWeight.Bold, fontSize = 15.sp)
        
        Surface(
            color = MaterialTheme.colorScheme.onPrimary.copy(alpha = 0.3f),
            shape = RoundedCornerShape(8.dp),
            modifier = Modifier.width(100.dp).height(40.dp)
        ) {
            Row(
                modifier = Modifier.fillMaxSize(),
                horizontalArrangement = Arrangement.SpaceEvenly,
                verticalAlignment = Alignment.CenterVertically
            ) {
                IconButton(onClick = { onUpdate((currentSeconds - 15).coerceAtLeast(0)) }, modifier = Modifier.size(24.dp)) {
                    Icon(Icons.Default.Remove, contentDescription = null, tint = theme.inkMuted, modifier = Modifier.size(16.dp))
                }
                
                val minutes = currentSeconds / 60
                val seconds = currentSeconds % 60
                Text(
                    if (currentSeconds == 0) "None" else "%d:%02d".format(minutes, seconds),
                    color = MaterialTheme.colorScheme.onSurface,
                    fontSize = 14.sp,
                    fontFamily = FontFamily.Monospace
                )
                
                IconButton(onClick = { onUpdate((currentSeconds + 15).coerceAtMost(600)) }, modifier = Modifier.size(24.dp)) {
                    Icon(Icons.Default.Add, contentDescription = null, tint = theme.inkMuted, modifier = Modifier.size(16.dp))
                }
            }
        }

    }
}

@Composable
fun RestTimerPopup(
    remaining: Int,
    total: Int,
    onAdjust: (Int) -> Unit,
    onSkip: () -> Unit
) {
    val theme = LocalNeonTheme.current
    Dialog(onDismissRequest = { }) { // Non-dismissable by tapping outside
        Surface(
            modifier = Modifier
                .fillMaxWidth()
                .padding(16.dp),
            color = theme.surfaceRaised,
            shape = RoundedCornerShape(16.dp)
        ) {
            Column(
                modifier = Modifier.padding(24.dp),
                horizontalAlignment = Alignment.CenterHorizontally
            ) {
                Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween, verticalAlignment = Alignment.CenterVertically) {
                    IconButton(onClick = onSkip) { Icon(Icons.Default.Close, contentDescription = "Close", tint = theme.inkMuted) }
                    Text("Rest Timer", color = theme.ink, fontWeight = FontWeight.Bold, fontSize = 18.sp)
                    Box(Modifier.size(48.dp))
                }

                Text(
                    "Adjust duration via the +/- buttons.",
                    color = theme.inkMuted,
                    fontSize = 14.sp,
                    modifier = Modifier.padding(vertical = 16.dp)
                )

                Box(contentAlignment = Alignment.Center, modifier = Modifier.size(200.dp)) {
                    val progress = if (total > 0) remaining.toFloat() / total else 0f
                    CircularProgressIndicator(
                        progress = { 1f - progress },
                        modifier = Modifier.fillMaxSize(),
                        strokeWidth = 12.dp,
                        color = Color(0xFF007AFF).copy(alpha = 0.2f),
                        trackColor = Color.Transparent
                    )
                    CircularProgressIndicator(
                        progress = { progress },
                        modifier = Modifier.fillMaxSize(),
                        strokeWidth = 12.dp,
                        color = Color(0xFF007AFF),
                        strokeCap = androidx.compose.ui.graphics.StrokeCap.Round
                    )
                    Column(horizontalAlignment = Alignment.CenterHorizontally) {
                        val minutes = remaining / 60
                        val seconds = remaining % 60
                        Text(
                            "%d:%02d".format(minutes, seconds),
                            color = theme.ink,
                            fontSize = 48.sp,
                            fontWeight = FontWeight.Bold,
                            fontFamily = FontFamily.Monospace
                        )
                        val tMin = total / 60
                        val tSec = total % 60
                        Text(
                            "%d:%02d".format(tMin, tSec),
                            color = theme.inkMuted,
                            fontSize = 18.sp,
                            fontWeight = FontWeight.Bold
                        )
                    }
                }

                Spacer(modifier = Modifier.height(32.dp))

                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.spacedBy(8.dp)
                ) {
                    Button(
                        onClick = { onAdjust(-10) },
                        modifier = Modifier.weight(1f),
                        colors = ButtonDefaults.buttonColors(containerColor = theme.surface),
                        shape = RoundedCornerShape(8.dp)
                    ) {
                        Text("-10s", color = theme.ink, fontWeight = FontWeight.Bold)
                    }
                    Button(
                        onClick = { onAdjust(10) },
                        modifier = Modifier.weight(1f),
                        colors = ButtonDefaults.buttonColors(containerColor = theme.surface),
                        shape = RoundedCornerShape(8.dp)
                    ) {
                        Text("+10s", color = theme.ink, fontWeight = FontWeight.Bold)
                    }
                    Button(
                        onClick = onSkip,
                        modifier = Modifier.weight(1.2f),
                        colors = ButtonDefaults.buttonColors(containerColor = Color(0xFF007AFF)),
                        shape = RoundedCornerShape(8.dp)
                    ) {
                        Text("Skip", color = MaterialTheme.colorScheme.onSurface, fontWeight = FontWeight.Bold)
                    }
                }
            }
        }

    }
}

@Composable
fun InlineRestTimer(
    remaining: Int,
    total: Int,
    onAdjust: (Int) -> Unit,
    onSkip: () -> Unit
) {
    val theme = LocalNeonTheme.current
    Surface(
        modifier = Modifier
            .fillMaxWidth()
            .padding(vertical = 8.dp)
            .height(44.dp),
        color = Color(0xFF007AFF).copy(alpha = 0.1f),
        shape = RoundedCornerShape(8.dp),
        border = BorderStroke(1.dp, Color(0xFF007AFF).copy(alpha = 0.3f))
    ) {
        Box(modifier = Modifier.fillMaxSize()) {
            val progress = if (total > 0) remaining.toFloat() / total else 0f
            Box(
                modifier = Modifier
                    .fillMaxHeight()
                    .fillMaxWidth(progress)
                    .background(Color(0xFF007AFF).copy(alpha = 0.6f))
            )
            
            Row(
                modifier = Modifier
                    .fillMaxSize()
                    .padding(horizontal = 16.dp),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically
            ) {
                val minutes = remaining / 60
                val seconds = remaining % 60
                Text(
                    "%d:%02d".format(minutes, seconds),
                    color = MaterialTheme.colorScheme.onSurface,
                    fontWeight = FontWeight.Bold,
                    fontSize = 16.sp,
                    fontFamily = FontFamily.Monospace
                )
                
                Row(verticalAlignment = Alignment.CenterVertically) {
                    IconButton(onClick = { onAdjust(-10) }, modifier = Modifier.size(24.dp)) {
                        Icon(Icons.Default.Remove, contentDescription = null, tint = MaterialTheme.colorScheme.onSurface, modifier = Modifier.size(16.dp))
                    }
                    Spacer(Modifier.width(8.dp))
                    IconButton(onClick = { onAdjust(10) }, modifier = Modifier.size(24.dp)) {
                        Icon(Icons.Default.Add, contentDescription = null, tint = MaterialTheme.colorScheme.onSurface, modifier = Modifier.size(16.dp))
                    }
                    Spacer(Modifier.width(8.dp))
                    Text(
                        "Skip", 
                        color = MaterialTheme.colorScheme.onSurface, 
                        fontWeight = FontWeight.Bold, 
                        fontSize = 12.sp,
                        modifier = Modifier.clickable { onSkip() }
                    )
                }
            }
        }

    }
}

@Composable
fun StickyBottomTimer(
    remaining: Int,
    total: Int,
    onAdjust: (Int) -> Unit,
    onSkip: () -> Unit
) {
    val theme = LocalNeonTheme.current
    Box(modifier = Modifier.fillMaxSize().padding(bottom = 80.dp), contentAlignment = Alignment.BottomCenter) {
        Surface(
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = 16.dp)
                .height(56.dp),
            color = theme.surfaceRaised.copy(alpha = 0.95f),
            shape = RoundedCornerShape(12.dp),
            shadowElevation = 8.dp,
            border = BorderStroke(1.dp, Color(0xFF007AFF).copy(alpha = 0.5f))
        ) {
            Column {
                val progress = if (total > 0) remaining.toFloat() / total else 0f
                LinearProgressIndicator(
                    progress = { progress },
                    modifier = Modifier.fillMaxWidth().height(4.dp),
                    color = Color(0xFF007AFF),
                    trackColor = Color.Transparent
                )
                
                Row(
                    modifier = Modifier.fillMaxSize().padding(horizontal = 16.dp),
                    horizontalArrangement = Arrangement.SpaceBetween,
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        Icon(Icons.Default.Timer, contentDescription = null, tint = Color(0xFF007AFF), modifier = Modifier.size(20.dp))
                        Spacer(Modifier.width(12.dp))
                        val minutes = remaining / 60
                        val seconds = remaining % 60
                        Text(
                            "RESTING: %d:%02d".format(minutes, seconds),
                            color = MaterialTheme.colorScheme.onSurface,
                            fontWeight = FontWeight.Black,
                            fontSize = 14.sp,
                            fontFamily = FontFamily.Monospace
                        )
                    }
                    
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        TextButton(onClick = { onAdjust(15) }) {
                            Text("+15s", color = Color(0xFF007AFF), fontWeight = FontWeight.Bold)
                        }
                        Button(
                            onClick = onSkip,
                            colors = ButtonDefaults.buttonColors(containerColor = Color(0xFF007AFF)),
                            shape = RoundedCornerShape(8.dp),
                            contentPadding = PaddingValues(horizontal = 16.dp, vertical = 0.dp),
                            modifier = Modifier.height(32.dp)
                        ) {
                            Text("SKIP", color = MaterialTheme.colorScheme.onSurface, fontWeight = FontWeight.Black, fontSize = 12.sp)
                        }
                    }
                }
            }
        }

    }
}

@Composable
fun StagnationBadge(exerciseName: String, onRotate: () -> Unit) {
    Surface(
        modifier = Modifier
            .fillMaxWidth()
            .padding(horizontal = 16.dp, vertical = 8.dp),
        color = Color(0xFFFF4444).copy(alpha = 0.1f),
        shape = RoundedCornerShape(8.dp),
        border = BorderStroke(1.dp, Color(0xFFFF4444))
    ) {
        Row(
            modifier = Modifier.padding(12.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.SpaceBetween
        ) {
            Column(modifier = Modifier.weight(1f)) {
                Text(
                    "STAGNATION DETECTED",
                    color = Color(0xFFFF4444),
                    fontSize = 12.sp,
                    fontWeight = FontWeight.Black
                )
                Text(
                    "You've failed to beat the log for $exerciseName twice. System recommends rotation.",
                    color = MaterialTheme.colorScheme.onSurface,
                    fontSize = 13.sp,
                    modifier = Modifier.padding(top = 2.dp)
                )
            }
            
            Button(
                onClick = onRotate,
                colors = ButtonDefaults.buttonColors(containerColor = Color(0xFFFF4444)),
                contentPadding = PaddingValues(horizontal = 12.dp, vertical = 4.dp),
                modifier = Modifier.height(32.dp),
                shape = RoundedCornerShape(4.dp)
            ) {
                Text("ROTATE MISSION", color = MaterialTheme.colorScheme.onSurface, fontSize = 11.sp, fontWeight = FontWeight.Black)
            }
        }
    }
}

data class HstFamilyState(
    val rm15: String = "",
    val rm10: String = "",
    val rm5: String = "",
    val rm1: String = "",
    val manualFields: Set<String> = emptySet()
)

@Composable
fun HstIntakeScreen(
    onDismiss: () -> Unit,
    onSubmit: (Map<String, Triple<Float?, Float?, Float?>>) -> Unit,
    uiState: WorkoutUiState
) {
    val theme = LocalNeonTheme.current
    val families = listOf(
        "squat" to "SQUAT",
        "bench_press" to "BENCH PRESS",
        "rows" to "ROW",
        "overhead_press" to "OVERHEAD PRESS",
        "deadlift" to "RDL"
    )

    var familyStates by remember { 
        mutableStateOf(families.associate { it.first to HstFamilyState() }) 
    }

    LaunchedEffect(uiState.accomplishments) {
        val newState = familyStates.toMutableMap()
        var changed = false
        families.forEach { (id, _) ->
            val acc = uiState.accomplishments[id]
            if (acc != null && acc.maxEstimatedOneRepMax > 0f && newState[id]?.rm1.isNullOrEmpty()) {
                val current = newState[id] ?: HstFamilyState()
                newState[id] = current.copy(rm1 = acc.maxEstimatedOneRepMax.toInt().toString())
                changed = true
            }
        }
        if (changed) familyStates = newState
    }

    fun updateField(familyId: String, field: String, value: String) {
        val current = familyStates[familyId] ?: HstFamilyState()
        val nextManual = if (value.isEmpty()) current.manualFields - field else current.manualFields + field
        
        val nextState = current.copy(
            rm1 = if (field == "rm1") value else current.rm1,
            rm15 = if (field == "rm15") value else current.rm15,
            rm10 = if (field == "rm10") value else current.rm10,
            rm5 = if (field == "rm5") value else current.rm5,
            manualFields = nextManual
        )

        val nextMap = familyStates.toMutableMap()
        nextMap[familyId] = nextState
        familyStates = nextMap
    }

    fun performEstimation(familyId: String, sourceField: String) {
        val current = familyStates[familyId] ?: return
        val sourceVal = when(sourceField) {
            "rm1" -> current.rm1
            "rm15" -> current.rm15
            "rm10" -> current.rm10
            "rm5" -> current.rm5
            else -> ""
        }.toFloatOrNull() ?: 0f

        if (sourceVal < 20f) return 

        val pivot = when (sourceField) {
            "rm1" -> sourceVal
            "rm15" -> sourceVal / 0.65f
            "rm10" -> sourceVal / 0.75f
            "rm5" -> sourceVal / 0.86f
            else -> 0f
        }

        if (pivot <= 0) return

        fun roundToHst(v: Float) = Math.round(v).toString()

        val nextState = current.copy(
            rm1 = if (!current.manualFields.contains("rm1") || sourceField == "rm1") Math.round(pivot).toString() else current.rm1,
            rm15 = if (!current.manualFields.contains("rm15") || sourceField == "rm15") roundToHst(pivot * 0.65f) else current.rm15,
            rm10 = if (!current.manualFields.contains("rm10") || sourceField == "rm10") roundToHst(pivot * 0.75f) else current.rm10,
            rm5 = if (!current.manualFields.contains("rm5") || sourceField == "rm5") roundToHst(pivot * 0.86f) else current.rm5
        )

        val nextMap = familyStates.toMutableMap()
        nextMap[familyId] = nextState
        familyStates = nextMap
    }

    fun estimateEmpty(familyId: String) {
        val current = familyStates[familyId] ?: return
        val sourceField = when {
            current.rm1.isNotEmpty() -> "rm1"
            current.rm5.isNotEmpty() -> "rm5"
            current.rm10.isNotEmpty() -> "rm10"
            current.rm15.isNotEmpty() -> "rm15"
            else -> null
        } ?: return
        performEstimation(familyId, sourceField)
    }

    var showPreview by remember { mutableStateOf(false) }

    if (showPreview) {
        HstLadderPreview(
            rms = families.associate { (id, label) ->
                label to Triple(
                    familyStates[id]?.rm15?.toFloatOrNull() ?: 0f,
                    familyStates[id]?.rm10?.toFloatOrNull() ?: 0f,
                    familyStates[id]?.rm5?.toFloatOrNull() ?: 0f
                )
            },
            onConfirm = {
                onSubmit(families.associate { (id, _) ->
                    id to Triple(
                        familyStates[id]?.rm15?.toFloatOrNull(),
                        familyStates[id]?.rm10?.toFloatOrNull(),
                        familyStates[id]?.rm5?.toFloatOrNull()
                    )
                })
            },
            onBack = { showPreview = false }
        )
    } else {
        Column(
            modifier = Modifier
                .fillMaxSize()
                .background(MaterialTheme.colorScheme.background)
                .statusBarsPadding()
                .padding(24.dp)
        ) {
            Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween) {
                Text("INITIALIZATION", color = MaterialTheme.colorScheme.primary, fontSize = 12.sp, fontWeight = FontWeight.Black, letterSpacing = 2.sp)
                IconButton(onClick = onDismiss) { Icon(Icons.Default.Close, contentDescription = "Close", tint = theme.inkMuted) }
            }

            Text("HST", color = MaterialTheme.colorScheme.onSurface, style = MaterialTheme.typography.headlineLarge, fontWeight = FontWeight.Black)
            Text("ENTER 15 / 10 / 5 RMS. WE BUILD THE LADDER.", color = theme.inkMuted, fontSize = 12.sp, modifier = Modifier.padding(top = 8.dp))

            Spacer(modifier = Modifier.height(24.dp))

            LazyColumn(modifier = Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(24.dp)) {
                items(families) { (id, label) ->
                    val state = familyStates[id] ?: HstFamilyState()
                    HstFamilyInput(
                        label = label,
                        state = state,
                        onUpdate = { field, value -> updateField(id, field, value) },
                        onCommit = { field -> performEstimation(id, field) },
                        onEstimateEmpty = { estimateEmpty(id) }
                    )
                }
            }

            val allFilled = families.all { (id, _) ->
                val s = familyStates[id]
                s != null && s.rm15.isNotEmpty() && s.rm10.isNotEmpty() && s.rm5.isNotEmpty()
            }

            Button(
                onClick = { showPreview = true },
                enabled = allFilled,
                modifier = Modifier.fillMaxWidth().height(56.dp).padding(top = 16.dp),
                colors = ButtonDefaults.buttonColors(
                    containerColor = MaterialTheme.colorScheme.primary,
                    disabledContainerColor = theme.surfaceRaised
                )
            ) {
                Text("CALIBRATE ENGINE", color = if (allFilled) MaterialTheme.colorScheme.onPrimary else theme.inkMuted, fontWeight = FontWeight.Black)
            }
        }
    }
}

@Composable
fun HstFamilyInput(
    label: String,
    state: HstFamilyState,
    onUpdate: (String, String) -> Unit,
    onCommit: (String) -> Unit,
    onEstimateEmpty: () -> Unit
) {
    val theme = LocalNeonTheme.current
    Column {
        Text(label, color = MaterialTheme.colorScheme.onSurface, fontSize = 12.sp, fontWeight = FontWeight.Black)
        
        Spacer(modifier = Modifier.height(8.dp))
        
        Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            val isEst = !state.manualFields.contains("rm1")
            Column(modifier = Modifier.weight(1f)) {
                Text(if (isEst && state.rm1.isNotEmpty()) "1RM (EST)" else "1RM", color = if (isEst && state.rm1.isNotEmpty()) MaterialTheme.colorScheme.primary.copy(alpha = 0.6f) else theme.inkMuted, fontSize = 10.sp, fontWeight = FontWeight.Bold)
                EditableValueBox(
                    value = state.rm1,
                    onValueChange = { onUpdate("rm1", it) },
                    onCommit = { onCommit("rm1") },
                    placeholder = "1RM",
                    keyboardType = KeyboardType.Number
                )
            }
            Button(
                onClick = onEstimateEmpty,
                colors = ButtonDefaults.buttonColors(containerColor = theme.surfaceRaised),
                shape = RoundedCornerShape(4.dp),
                contentPadding = PaddingValues(horizontal = 12.dp),
                modifier = Modifier.align(Alignment.Bottom)
            ) {
                Text("ESTIMATE EMPTY", color = MaterialTheme.colorScheme.primary, fontSize = 10.sp, fontWeight = FontWeight.Bold)
            }
        }
        
        Spacer(modifier = Modifier.height(8.dp))
        
        Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            RmInputField("15RM", state.rm15, !state.manualFields.contains("rm15"), { onUpdate("rm15", it) }, { onCommit("rm15") }, Modifier.weight(1f))
            RmInputField("10RM", state.rm10, !state.manualFields.contains("rm10"), { onUpdate("rm10", it) }, { onCommit("rm10") }, Modifier.weight(1f))
            RmInputField("5RM", state.rm5, !state.manualFields.contains("rm5"), { onUpdate("rm5", it) }, { onCommit("rm5") }, Modifier.weight(1f))
        }
    }
}

@Composable
fun RmInputField(label: String, value: String, isEstimated: Boolean, onValueChange: (String) -> Unit, onCommit: () -> Unit, modifier: Modifier) {
    val theme = LocalNeonTheme.current
    Column(modifier = modifier) {
        Text(
            text = if (isEstimated && value.isNotEmpty()) "$label (EST)" else label, 
            color = if (isEstimated && value.isNotEmpty()) MaterialTheme.colorScheme.primary.copy(alpha = 0.6f) else theme.inkMuted, 
            fontSize = 10.sp, 
            fontWeight = FontWeight.Bold, 
            modifier = Modifier.fillMaxWidth(), 
            textAlign = TextAlign.Center
        )
        EditableValueBox(
            value = value,
            onValueChange = onValueChange,
            onCommit = onCommit,
            placeholder = "0",
            keyboardType = KeyboardType.Number
        )
    }
}

@Composable
fun HstLadderPreview(
    rms: Map<String, Triple<Float, Float, Float>>,
    onConfirm: () -> Unit,
    onBack: () -> Unit
) {
    val theme = LocalNeonTheme.current
    Column(
        modifier = Modifier
            .fillMaxSize()
            .background(MaterialTheme.colorScheme.background)
            .statusBarsPadding()
            .padding(24.dp)
    ) {
        Text("LADDER PREVIEW", color = MaterialTheme.colorScheme.primary, fontSize = 12.sp, fontWeight = FontWeight.Black, letterSpacing = 2.sp)
        Text("6 SESSIONS PER BLOCK", color = MaterialTheme.colorScheme.onSurface, fontSize = 20.sp, fontWeight = FontWeight.Black)
        
        Spacer(modifier = Modifier.height(24.dp))
        
        val previewFamilies = rms.keys.toList()
        
        LazyColumn(modifier = Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(16.dp)) {
            items(previewFamilies) { familyLabel ->
                val rmsValue = rms[familyLabel] ?: Triple(0f, 0f, 0f)
                Column(modifier = Modifier.background(theme.surfaceRaised, RoundedCornerShape(8.dp)).padding(16.dp)) {
                    Text(familyLabel, color = MaterialTheme.colorScheme.primary, fontWeight = FontWeight.Black, fontSize = 14.sp)
                    Spacer(modifier = Modifier.height(12.dp))
                    
                    Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween) {
                        LadderBlockPreview("15s", rmsValue.first)
                        LadderBlockPreview("10s", rmsValue.second)
                        LadderBlockPreview("5s", rmsValue.third)
                    }
                }
            }
        }
        
        Spacer(modifier = Modifier.height(24.dp))
        
        Button(
            onClick = onConfirm,
            modifier = Modifier.fillMaxWidth().height(56.dp),
            colors = ButtonDefaults.buttonColors(containerColor = MaterialTheme.colorScheme.primary)
        ) {
            Text("START CYCLE", color = MaterialTheme.colorScheme.onPrimary, fontWeight = FontWeight.Black)
        }
        
        TextButton(onClick = onBack, modifier = Modifier.fillMaxWidth()) {
            Text("BACK TO EDIT", color = theme.inkMuted)
        }
    }
}

@Composable
fun LadderBlockPreview(label: String, rm: Float) {
    val theme = LocalNeonTheme.current
    Column(horizontalAlignment = Alignment.CenterHorizontally, modifier = Modifier.padding(4.dp)) {
        Text(label, color = theme.inkMuted, fontSize = 10.sp, fontWeight = FontWeight.Bold)
        val start = rm * 0.8f
        val step = (rm - start) / 5f
        (0 until 6).forEach { i ->
            val weight = Math.round(start + i * step)
            Text("$weight", color = if (i == 5) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.onSurface, fontSize = 11.sp, fontWeight = if (i == 5) FontWeight.Black else FontWeight.Normal)
        }
    }
}

@Composable
fun ProtocolIntakeScreen(
    protocol: WorkoutProtocol,
    onDismiss: () -> Unit,
    onSubmit: (Map<String, Float>) -> Unit
) {
    val theme = LocalNeonTheme.current
    val families = when (protocol) {
        WorkoutProtocol.STARTING_STRENGTH -> listOf("squat", "bench_press", "overhead_press", "deadlift")
        WorkoutProtocol.FIVE_THREE_ONE -> listOf("overhead_press", "deadlift", "bench_press", "squat")
        WorkoutProtocol.WESTSIDE -> listOf("squat", "bench_press", "deadlift")
        WorkoutProtocol.DUP -> listOf("squat", "bench_press", "rows")
        else -> emptyList()
    }

    var weights by remember { mutableStateOf(families.associateWith { "" }) }

    Column(
        modifier = Modifier
            .fillMaxSize()
            .background(MaterialTheme.colorScheme.background)
            .statusBarsPadding()
            .padding(24.dp)
    ) {
        Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween) {
            Text("INITIALIZATION", color = MaterialTheme.colorScheme.primary, fontSize = 12.sp, fontWeight = FontWeight.Black, letterSpacing = 2.sp)
            IconButton(onClick = onDismiss) { Icon(Icons.Default.Close, contentDescription = "Close", tint = theme.inkMuted) }
        }

        Text(
            protocol.displayName,
            color = MaterialTheme.colorScheme.onSurface,
            style = MaterialTheme.typography.headlineLarge,
            fontWeight = FontWeight.Black
        )
        
        val intakeNote = when (protocol) {
            WorkoutProtocol.FIVE_THREE_ONE, WorkoutProtocol.WESTSIDE -> "ENTER CURRENT 1RM (ESTIMATED OK)"
            else -> "ENTER CURRENT WORKING WEIGHT (STRENGTH DAY)"
        }
        
        Text(intakeNote, color = theme.inkMuted, fontSize = 12.sp, modifier = Modifier.padding(top = 8.dp))

        Spacer(modifier = Modifier.height(32.dp))

        LazyColumn(verticalArrangement = Arrangement.spacedBy(16.dp)) {
            items(families) { familyId ->
                val label = familyId.replace("_", " ").uppercase()
                Column {
                    Text(label, color = MaterialTheme.colorScheme.onSurface, fontSize = 10.sp, fontWeight = FontWeight.Bold)
                    EditableValueBox(
                        value = weights[familyId] ?: "",
                        onValueChange = { val newMap = weights.toMutableMap(); newMap[familyId] = it; weights = newMap },
                        placeholder = "0.0",
                        modifier = Modifier.fillMaxWidth(),
                        keyboardType = KeyboardType.Decimal
                    )
                }
            }
        }

        Spacer(modifier = Modifier.weight(1f))

        Button(
            onClick = { 
                val results = weights.mapValues { it.value.toFloatOrNull() ?: 0f }
                onSubmit(results)
            },
            modifier = Modifier.fillMaxWidth().height(56.dp),
            colors = ButtonDefaults.buttonColors(containerColor = MaterialTheme.colorScheme.primary)
        ) {
            Text("CALIBRATE ENGINE", color = MaterialTheme.colorScheme.onPrimary, fontWeight = FontWeight.Black)
        }
    }
}

@Composable
fun StrategicDeconditioningWindow(onDismiss: () -> Unit) {
    val theme = LocalNeonTheme.current
    Box(
        modifier = Modifier
            .fillMaxSize()
            .background(theme.overlay),
        contentAlignment = Alignment.Center
    ) {
        Column(horizontalAlignment = Alignment.CenterHorizontally, modifier = Modifier.padding(32.dp)) {
            Icon(Icons.Default.HourglassEmpty, contentDescription = null, tint = Color(0xFF00CCFF), modifier = Modifier.size(64.dp))
            Spacer(modifier = Modifier.height(24.dp))
            Text("STRATEGIC DECONDITIONING", color = MaterialTheme.colorScheme.onSurface, fontSize = 20.sp, fontWeight = FontWeight.Black)
            Text(
                "Neural recovery in progress. System is purging systemic fatigue to restore hypertrophy sensitivity.",
                color = theme.inkMuted,
                textAlign = TextAlign.Center,
                modifier = Modifier.padding(top = 16.dp)
            )
            Spacer(modifier = Modifier.height(48.dp))
            Button(
                onClick = onDismiss,
                colors = ButtonDefaults.buttonColors(containerColor = Color(0xFF00CCFF))
            ) {
                Text("UNDERSTOOD", color = MaterialTheme.colorScheme.onPrimary, fontWeight = FontWeight.Black)
            }
        }
    }
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun SoftDeloadOfferSheet(
    offer: SoftDeloadOffer,
    onAccept: () -> Unit,
    onDelay: () -> Unit,
    onDismiss: () -> Unit
) {
    val theme = LocalNeonTheme.current

    ModalBottomSheet(
        onDismissRequest = onDismiss,
        containerColor = theme.surfaceRaised,
        scrimColor = Color.Black.copy(alpha = 0.6f)
    ) {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = 20.dp, vertical = 16.dp)
        ) {
            Row(
                verticalAlignment = Alignment.CenterVertically,
                modifier = Modifier.padding(bottom = 8.dp)
            ) {
                Surface(
                    color = Color(0xFFFFB703).copy(alpha = 0.2f),
                    shape = RoundedCornerShape(4.dp),
                    border = BorderStroke(1.dp, Color(0xFFFFB703))
                ) {
                    Text(
                        "SOFT DELOAD SUGGESTED",
                        color = Color(0xFFFFB703),
                        fontSize = 11.sp,
                        fontWeight = FontWeight.Bold,
                        modifier = Modifier.padding(horizontal = 8.dp, vertical = 4.dp)
                    )
                }
            }

            Text(
                text = if (offer.source == DeloadSource.RECOVERY) "Logbook Fatigue Detected" else "28-Day Blast Threshold Reached",
                color = MaterialTheme.colorScheme.onSurface,
                fontSize = 20.sp,
                fontWeight = FontWeight.Black,
                modifier = Modifier.padding(bottom = 6.dp)
            )

            Text(
                text = offer.reason,
                color = theme.inkMuted,
                fontSize = 13.sp,
                lineHeight = 18.sp,
                modifier = Modifier.padding(bottom = 12.dp)
            )

            Surface(
                color = MaterialTheme.colorScheme.primary.copy(alpha = 0.1f),
                shape = RoundedCornerShape(8.dp),
                border = BorderStroke(1.dp, MaterialTheme.colorScheme.primary.copy(alpha = 0.3f)),
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(bottom = 20.dp)
            ) {
                Text(
                    text = "Rest-pause clusters convert to 3 normal straight sets (RIR 3-4). Partials and extreme stretches minimized (~7-10 days).",
                    color = MaterialTheme.colorScheme.onSurface,
                    fontSize = 12.sp,
                    lineHeight = 16.sp,
                    modifier = Modifier.padding(12.dp)
                )
            }

            Button(
                onClick = onAccept,
                modifier = Modifier
                    .fillMaxWidth()
                    .height(48.dp),
                colors = ButtonDefaults.buttonColors(containerColor = MaterialTheme.colorScheme.primary),
                shape = RoundedCornerShape(8.dp)
            ) {
                Text("ACCEPT SOFT DELOAD", color = MaterialTheme.colorScheme.onPrimary, fontWeight = FontWeight.Black, fontSize = 13.sp)
            }

            Spacer(modifier = Modifier.height(8.dp))

            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.spacedBy(8.dp)
            ) {
                OutlinedButton(
                    onClick = onDelay,
                    modifier = Modifier
                        .weight(1f)
                        .height(44.dp),
                    shape = RoundedCornerShape(8.dp),
                    border = BorderStroke(1.dp, theme.hairline)
                ) {
                    Text("SNOOZE 24H", color = MaterialTheme.colorScheme.onSurface, fontSize = 12.sp, fontWeight = FontWeight.Bold)
                }

                OutlinedButton(
                    onClick = onDismiss,
                    modifier = Modifier
                        .weight(1f)
                        .height(44.dp),
                    shape = RoundedCornerShape(8.dp),
                    border = BorderStroke(1.dp, theme.hairline)
                ) {
                    Text("DISMISS", color = theme.inkMuted, fontSize = 12.sp, fontWeight = FontWeight.Bold)
                }
            }

            Spacer(modifier = Modifier.height(16.dp))
        }
    }
}

@Composable
fun BarbellLoadingAnimation(modifier: Modifier = Modifier) {
    val infiniteTransition = rememberInfiniteTransition(label = "barbell_bounce")
    val offsetY by infiniteTransition.animateFloat(
        initialValue = -20f,
        targetValue = 20f,
        animationSpec = infiniteRepeatable(
            animation = tween(800, easing = FastOutSlowInEasing),
            repeatMode = RepeatMode.Reverse
        ),
        label = "bounce"
    )
    val theme = LocalNeonTheme.current

    Box(modifier = modifier, contentAlignment = Alignment.Center) {
        Column(horizontalAlignment = Alignment.CenterHorizontally) {
            Box(
                modifier = Modifier.offset(y = offsetY.dp),
                contentAlignment = Alignment.Center
            ) {
                // Bar
                Box(modifier = Modifier.width(120.dp).height(4.dp).background(theme.inkMuted))
                // Left Plates
                Row(modifier = Modifier.align(Alignment.CenterStart).padding(start = 10.dp), horizontalArrangement = Arrangement.spacedBy(2.dp)) {
                    Box(modifier = Modifier.width(8.dp).height(40.dp).background(MaterialTheme.colorScheme.primary))
                    Box(modifier = Modifier.width(8.dp).height(40.dp).background(MaterialTheme.colorScheme.primary))
                }
                // Right Plates
                Row(modifier = Modifier.align(Alignment.CenterEnd).padding(end = 10.dp), horizontalArrangement = Arrangement.spacedBy(2.dp)) {
                    Box(modifier = Modifier.width(8.dp).height(40.dp).background(MaterialTheme.colorScheme.primary))
                    Box(modifier = Modifier.width(8.dp).height(40.dp).background(MaterialTheme.colorScheme.primary))
                }
            }
            Spacer(modifier = Modifier.height(40.dp))
            Text("RACKING WEIGHTS...", color = MaterialTheme.colorScheme.primary, fontSize = 12.sp, fontWeight = FontWeight.Black, fontFamily = FontFamily.Monospace, letterSpacing = 2.sp)
        }
    }
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun WorkoutDurationBottomSheet(
    uiState: WorkoutUiState,
    viewModel: WorkoutViewModel,
    onDismiss: () -> Unit
) {
    val theme = LocalNeonTheme.current
    var currentMinutes by remember { mutableLongStateOf(uiState.workoutDurationSeconds / 60) }
    val listState = rememberLazyListState(initialFirstVisibleItemIndex = currentMinutes.toInt().coerceAtLeast(0))
    val scope = rememberCoroutineScope()

    ModalBottomSheet(
        onDismissRequest = onDismiss,
        containerColor = theme.surfaceRaised,
        dragHandle = { BottomSheetDefaults.DragHandle(color = theme.inkMuted) }
    ) {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .padding(24.dp)
                .navigationBarsPadding(),
            horizontalAlignment = Alignment.CenterHorizontally
        ) {
            Text(
                "Duration",
                color = MaterialTheme.colorScheme.onSurface,
                fontSize = 20.sp,
                fontWeight = FontWeight.Bold
            )
            
            Spacer(modifier = Modifier.height(20.dp))
            
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically
            ) {
                Text("Duration", color = theme.inkMuted, fontSize = 16.sp)
                Text(
                    "${currentMinutes}m",
                    color = MaterialTheme.colorScheme.onSurface,
                    fontSize = 20.sp,
                    fontWeight = FontWeight.Bold,
                    fontFamily = FontFamily.Monospace
                )
            }

            Spacer(modifier = Modifier.height(16.dp))

            Surface(
                color = theme.surface,
                shape = RoundedCornerShape(12.dp),
                border = BorderStroke(1.dp, Color(0xFF007AFF).copy(alpha = 0.3f)),
                modifier = Modifier
                    .fillMaxWidth()
                    .height(160.dp)
            ) {
                Box(
                    modifier = Modifier.fillMaxSize(),
                    contentAlignment = Alignment.Center
                ) {
                    Box(
                        modifier = Modifier
                            .fillMaxWidth()
                            .height(44.dp)
                            .padding(horizontal = 16.dp)
                            .background(Color(0xFF007AFF).copy(alpha = 0.15f), RoundedCornerShape(8.dp))
                    )

                    val maxMinutes = 300
                    val minutesList = remember { (0..maxMinutes).toList() }

                    LazyColumn(
                        state = listState,
                        modifier = Modifier.fillMaxSize(),
                        contentPadding = PaddingValues(vertical = 58.dp),
                        horizontalAlignment = Alignment.CenterHorizontally
                    ) {
                        items(minutesList.size) { index ->
                            val minute = minutesList[index]
                            val isSelected = minute == currentMinutes.toInt()
                            Box(
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .height(44.dp)
                                    .clickable {
                                        currentMinutes = minute.toLong()
                                        scope.launch { listState.animateScrollToItem(index) }
                                    },
                                contentAlignment = Alignment.Center
                            ) {
                                Text(
                                    text = "$minute min",
                                    color = if (isSelected) MaterialTheme.colorScheme.onSurface else theme.inkMuted,
                                    fontSize = if (isSelected) 18.sp else 14.sp,
                                    fontWeight = if (isSelected) FontWeight.Bold else FontWeight.Normal,
                                    fontFamily = FontFamily.Monospace
                                )
                            }
                        }
                    }

                    LaunchedEffect(listState) {
                        snapshotFlow { listState.firstVisibleItemIndex }
                            .collect { index ->
                                val minutesList = (0..300).toList()
                                if (index in minutesList.indices) {
                                    currentMinutes = minutesList[index].toLong()
                                }
                            }
                    }
                }
            }

            Spacer(modifier = Modifier.height(20.dp))

            val startTimeText = remember(uiState.session?.date) {
                val date = uiState.session?.date ?: Instant.now()
                val formatter = java.time.format.DateTimeFormatter.ofPattern("d MMM yyyy, h:mm a", java.util.Locale.getDefault())
                    .withZone(java.time.ZoneId.systemDefault())
                formatter.format(date)
            }
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically
            ) {
                Text("Start time", color = theme.inkMuted, fontSize = 14.sp)
                Text(startTimeText, color = MaterialTheme.colorScheme.onSurface, fontSize = 14.sp, fontWeight = FontWeight.Medium)
            }

            Spacer(modifier = Modifier.height(20.dp))

            Button(
                onClick = {
                    if (uiState.isPaused) {
                        viewModel.resumeWorkout()
                    } else {
                        viewModel.pauseWorkout()
                    }
                },
                modifier = Modifier
                    .fillMaxWidth()
                    .height(48.dp),
                colors = ButtonDefaults.buttonColors(containerColor = Color(0xFF007AFF)),
                shape = RoundedCornerShape(8.dp)
            ) {
                Icon(
                    if (uiState.isPaused) Icons.Default.PlayArrow else Icons.Default.Pause,
                    contentDescription = null,
                    modifier = Modifier.size(20.dp)
                )
                Spacer(modifier = Modifier.width(8.dp))
                Text(
                    if (uiState.isPaused) "Resume Workout Timer" else "Pause Workout Timer",
                    color = Color.White,
                    fontWeight = FontWeight.Bold,
                    fontSize = 15.sp
                )
            }

            Spacer(modifier = Modifier.height(10.dp))

            Button(
                onClick = {
                    viewModel.updateWorkoutDuration(currentMinutes * 60)
                    onDismiss()
                },
                modifier = Modifier
                    .fillMaxWidth()
                    .height(46.dp),
                colors = ButtonDefaults.buttonColors(containerColor = theme.surface),
                shape = RoundedCornerShape(8.dp),
                border = BorderStroke(1.dp, Color(0xFF007AFF))
            ) {
                Text(
                    "Set Duration",
                    color = MaterialTheme.colorScheme.primary,
                    fontWeight = FontWeight.Bold,
                    fontSize = 15.sp
                )
            }
        }
    }
}


