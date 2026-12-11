package com.neon.ascent.feature.codex.ui.importer

import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.neon.ascent.core.domain.workout.importer.ExerciseResolution
import com.neon.ascent.core.domain.workout.importer.HeavyImportCommitResult
import com.neon.ascent.core.domain.workout.importer.HeavyImportPreview
import com.neon.ascent.core.domain.workout.importer.HeavyImportUseCase
import com.neon.ascent.core.domain.workout.importer.OverlapResolution
import dagger.hilt.android.lifecycle.HiltViewModel
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch
import java.time.ZoneId
import javax.inject.Inject

enum class HeavyImportStep {
    IDLE,
    PARSING,
    PREVIEW,
    RESOLVE_UNKNOWNS,
    CONFIRM_OVERLAPS,
    IMPORTING,
    COMPLETE,
    NOTICE
}

data class HeavyImportUiState(
    val isSheetOpen: Boolean = false,
    val step: HeavyImportStep = HeavyImportStep.IDLE,
    val selectedFileName: String? = null,
    val preview: HeavyImportPreview? = null,
    val exerciseResolutions: Map<String, ExerciseResolution> = emptyMap(),
    val selectedOverlapResolution: OverlapResolution = OverlapResolution.SKIP_OVERLAPS,
    val commitResult: HeavyImportCommitResult? = null,
    val noticeTitle: String? = null,
    val noticeMessage: String? = null
) {
    val unresolvedUnknownCount: Int
        get() {
            val unknowns = preview?.unknownExercises.orEmpty()
            return unknowns.count { it.normalizedTitle !in exerciseResolutions }
        }

    val hasActionableCandidates: Boolean
        get() {
            val analysis = preview?.overlapAnalysis ?: return false
            return analysis.nonOverlappingCandidates.isNotEmpty() || analysis.hasOverlaps
        }

    val canDismiss: Boolean
        get() = step != HeavyImportStep.IMPORTING && step != HeavyImportStep.PARSING
}

/**
 * Pure coroutine state machine for the Heavy CSV import flow so both
 * [HeavyImportViewModel] and unit tests exercise the exact same logic.
 */
class HeavyImportStateMachine(
    private val heavyImportUseCase: HeavyImportUseCase
) {
    private val _uiState = MutableStateFlow(HeavyImportUiState())
    val uiState: StateFlow<HeavyImportUiState> = _uiState.asStateFlow()

    fun openImportSheet() {
        val current = _uiState.value
        if (current.step == HeavyImportStep.IMPORTING || current.step == HeavyImportStep.PARSING) {
            _uiState.update { it.copy(isSheetOpen = true) }
            return
        }
        _uiState.value = HeavyImportUiState(
            isSheetOpen = true,
            step = HeavyImportStep.IDLE
        )
    }

    fun dismissSheet() {
        if (!_uiState.value.canDismiss) return
        _uiState.value = HeavyImportUiState(isSheetOpen = false, step = HeavyImportStep.IDLE)
    }

    fun reportFileReadIssue(message: String) {
        _uiState.value = HeavyImportUiState(
            isSheetOpen = true,
            step = HeavyImportStep.NOTICE,
            noticeTitle = "FILE NOT READABLE",
            noticeMessage = message
        )
    }

    suspend fun parseCsvContent(
        fileName: String?,
        csvContent: String,
        zoneId: ZoneId = ZoneId.systemDefault()
    ) {
        _uiState.value = HeavyImportUiState(
            isSheetOpen = true,
            step = HeavyImportStep.PARSING,
            selectedFileName = fileName?.takeIf { it.isNotBlank() }
        )

        if (csvContent.isBlank()) {
            _uiState.value = HeavyImportUiState(
                isSheetOpen = true,
                step = HeavyImportStep.NOTICE,
                selectedFileName = fileName?.takeIf { it.isNotBlank() },
                noticeTitle = "EMPTY CSV FILE",
                noticeMessage = "The selected file contains no workout rows. Pick a Heavy or Strong CSV export."
            )
            return
        }

        val preview = try {
            heavyImportUseCase.preparePreview(csvContent = csvContent, zoneId = zoneId)
        } catch (_: Exception) {
            _uiState.value = HeavyImportUiState(
                isSheetOpen = true,
                step = HeavyImportStep.NOTICE,
                selectedFileName = fileName?.takeIf { it.isNotBlank() },
                noticeTitle = "UNABLE TO PARSE FILE",
                noticeMessage = "This file could not be read as a Heavy or Strong CSV export. Verify the file format and try again."
            )
            return
        }

        if (preview.parseResult.sessions.isEmpty()) {
            val skipped = preview.parseResult.summary.skippedRowCount
            val message = if (skipped > 0) {
                "No valid workout sessions were found ($skipped rows skipped). Confirm this is a Heavy or Strong CSV export."
            } else {
                "No workout sessions were found in this file. Confirm this is a Heavy or Strong CSV export."
            }
            _uiState.value = HeavyImportUiState(
                isSheetOpen = true,
                step = HeavyImportStep.NOTICE,
                selectedFileName = fileName?.takeIf { it.isNotBlank() },
                noticeTitle = "NO SESSIONS FOUND",
                noticeMessage = message
            )
            return
        }

        _uiState.value = HeavyImportUiState(
            isSheetOpen = true,
            step = HeavyImportStep.PREVIEW,
            selectedFileName = fileName?.takeIf { it.isNotBlank() },
            preview = preview,
            exerciseResolutions = emptyMap(),
            selectedOverlapResolution = OverlapResolution.SKIP_OVERLAPS
        )
    }

    fun setExerciseResolution(normalizedTitle: String, resolution: ExerciseResolution) {
        _uiState.update { current ->
            current.copy(
                exerciseResolutions = current.exerciseResolutions + (normalizedTitle to resolution)
            )
        }
    }

    fun clearExerciseResolution(normalizedTitle: String) {
        _uiState.update { current ->
            current.copy(
                exerciseResolutions = current.exerciseResolutions - normalizedTitle
            )
        }
    }

    fun openResolveUnknowns() {
        val preview = _uiState.value.preview ?: return
        if (preview.unknownExercises.isEmpty()) return
        _uiState.update { it.copy(step = HeavyImportStep.RESOLVE_UNKNOWNS) }
    }

    fun backToPreview() {
        if (_uiState.value.preview == null) return
        _uiState.update { it.copy(step = HeavyImportStep.PREVIEW) }
    }

    fun selectOverlapResolution(resolution: OverlapResolution) {
        _uiState.update { it.copy(selectedOverlapResolution = resolution) }
    }

    /**
     * Advances from PREVIEW:
     * 1. If actionable sessions exist and unknowns remain unresolved -> RESOLVE_UNKNOWNS.
     * 2. Else if overlaps exist -> CONFIRM_OVERLAPS (mandatory confirmation).
     * 3. Else commits non-overlapping (or reports up-to-date no-op) immediately.
     */
    suspend fun proceedFromPreview() {
        val state = _uiState.value
        val preview = state.preview ?: return

        if (state.hasActionableCandidates && state.unresolvedUnknownCount > 0) {
            _uiState.update { it.copy(step = HeavyImportStep.RESOLVE_UNKNOWNS) }
            return
        }

        if (preview.overlapAnalysis.hasOverlaps) {
            _uiState.update {
                it.copy(
                    step = HeavyImportStep.CONFIRM_OVERLAPS,
                    selectedOverlapResolution = OverlapResolution.SKIP_OVERLAPS
                )
            }
            return
        }

        commitWithResolution(OverlapResolution.SKIP_OVERLAPS)
    }

    /**
     * Advances from RESOLVE_UNKNOWNS once the user confirms their exercise mappings.
     * Unknowns left unmapped stay unresolved (never auto-created).
     */
    suspend fun proceedFromUnknowns() {
        val state = _uiState.value
        val preview = state.preview ?: return

        if (preview.overlapAnalysis.hasOverlaps) {
            _uiState.update {
                it.copy(
                    step = HeavyImportStep.CONFIRM_OVERLAPS,
                    selectedOverlapResolution = OverlapResolution.SKIP_OVERLAPS
                )
            }
            return
        }

        commitWithResolution(OverlapResolution.SKIP_OVERLAPS)
    }

    suspend fun confirmOverlapChoice(resolution: OverlapResolution = _uiState.value.selectedOverlapResolution) {
        if (resolution == OverlapResolution.CANCEL) {
            dismissSheet()
            return
        }
        commitWithResolution(resolution)
    }

    private suspend fun commitWithResolution(resolution: OverlapResolution) {
        val state = _uiState.value
        val preview = state.preview ?: return

        _uiState.update {
            it.copy(
                step = HeavyImportStep.IMPORTING,
                selectedOverlapResolution = resolution
            )
        }

        val result = try {
            heavyImportUseCase.commitImport(
                preview = preview,
                overlapResolution = resolution,
                exerciseResolutions = state.exerciseResolutions
            )
        } catch (_: Exception) {
            _uiState.update {
                it.copy(
                    step = HeavyImportStep.NOTICE,
                    noticeTitle = "IMPORT INTERRUPTED",
                    noticeMessage = "The archive could not finish writing this import. No partial sessions were saved; you can retry."
                )
            }
            return
        }

        _uiState.update {
            it.copy(
                step = HeavyImportStep.COMPLETE,
                commitResult = result
            )
        }
    }
}

@HiltViewModel
class HeavyImportViewModel @Inject constructor(
    heavyImportUseCase: HeavyImportUseCase
) : ViewModel() {

    private val stateMachine = HeavyImportStateMachine(heavyImportUseCase)
    val uiState: StateFlow<HeavyImportUiState> = stateMachine.uiState

    fun openImportSheet() = stateMachine.openImportSheet()

    fun dismissSheet() = stateMachine.dismissSheet()

    fun reportFileReadIssue(message: String) = stateMachine.reportFileReadIssue(message)

    fun parseCsvContent(
        fileName: String?,
        csvContent: String,
        zoneId: ZoneId = ZoneId.systemDefault()
    ) {
        viewModelScope.launch(Dispatchers.Default) {
            stateMachine.parseCsvContent(
                fileName = fileName,
                csvContent = csvContent,
                zoneId = zoneId
            )
        }
    }

    fun setExerciseResolution(normalizedTitle: String, resolution: ExerciseResolution) =
        stateMachine.setExerciseResolution(normalizedTitle, resolution)

    fun clearExerciseResolution(normalizedTitle: String) =
        stateMachine.clearExerciseResolution(normalizedTitle)

    fun openResolveUnknowns() = stateMachine.openResolveUnknowns()

    fun backToPreview() = stateMachine.backToPreview()

    fun selectOverlapResolution(resolution: OverlapResolution) =
        stateMachine.selectOverlapResolution(resolution)

    fun proceedFromPreview() {
        viewModelScope.launch(Dispatchers.Default) {
            stateMachine.proceedFromPreview()
        }
    }

    fun proceedFromUnknowns() {
        viewModelScope.launch(Dispatchers.Default) {
            stateMachine.proceedFromUnknowns()
        }
    }

    fun confirmOverlapChoice(resolution: OverlapResolution = uiState.value.selectedOverlapResolution) {
        viewModelScope.launch(Dispatchers.Default) {
            stateMachine.confirmOverlapChoice(resolution)
        }
    }
}
