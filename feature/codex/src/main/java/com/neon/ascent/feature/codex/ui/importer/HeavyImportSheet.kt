package com.neon.ascent.feature.codex.ui.importer

import android.provider.OpenableColumns
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ArrowBack
import androidx.compose.material.icons.filled.CheckCircle
import androidx.compose.material.icons.filled.Close
import androidx.compose.material.icons.filled.Info
import androidx.compose.material.icons.filled.UploadFile
import androidx.compose.material.icons.filled.Warning
import androidx.compose.material3.BottomSheetDefaults
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.ModalBottomSheet
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.OutlinedTextFieldDefaults
import androidx.compose.material3.RadioButton
import androidx.compose.material3.RadioButtonDefaults
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.rememberModalBottomSheetState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.tooling.preview.Preview
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.neon.ascent.core.common.LocalNeonTheme
import com.neon.ascent.core.common.LocalVisualMode
import com.neon.ascent.core.common.NeonThemeData
import com.neon.ascent.core.common.VisualMode
import com.neon.ascent.core.domain.workout.importer.ExerciseMatchCandidate
import com.neon.ascent.core.domain.workout.importer.ExerciseMatchResult
import com.neon.ascent.core.domain.workout.importer.ExerciseMatchStatus
import com.neon.ascent.core.domain.workout.importer.ExerciseResolution
import com.neon.ascent.core.domain.workout.importer.ExistingSessionSnapshot
import com.neon.ascent.core.domain.workout.importer.HeavyExerciseCandidate
import com.neon.ascent.core.domain.workout.importer.HeavyImportCommitResult
import com.neon.ascent.core.domain.workout.importer.HeavyImportPreview
import com.neon.ascent.core.domain.workout.importer.HeavyOverlapAnalysisResult
import com.neon.ascent.core.domain.workout.importer.HeavyParseResult
import com.neon.ascent.core.domain.workout.importer.HeavyParseSummary
import com.neon.ascent.core.domain.workout.importer.HeavySessionCandidate
import com.neon.ascent.core.domain.workout.importer.HeavySetCandidate
import com.neon.ascent.core.domain.workout.importer.OverlapMatchReason
import com.neon.ascent.core.domain.workout.importer.OverlapResolution
import com.neon.ascent.core.domain.workout.importer.OverlappingSessionCandidate
import com.neon.ascent.core.domain.workout.models.ArsenalSlots
import com.neon.ascent.core.domain.workout.models.Exercise
import com.neon.ascent.core.domain.workout.models.Implement
import com.neon.ascent.core.domain.workout.models.MovementType
import com.neon.ascent.core.domain.workout.models.SessionSource
import com.neon.ascent.core.domain.workout.models.SetType
import com.neon.ascent.core.domain.workout.models.Stance
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import java.text.NumberFormat
import java.time.Instant
import java.time.ZoneId
import java.time.format.DateTimeFormatter
import java.util.Locale

/**
 * Shared SAF document picker launcher for Hevy / Strong CSV exports.
 * Reads the display filename and UTF-8 content off the main thread.
 */
@Composable
fun rememberHeavyCsvPickerLauncher(
    onCsvLoaded: (fileName: String?, csvContent: String) -> Unit,
    onReadIssue: (String) -> Unit
): () -> Unit {
    val context = LocalContext.current
    val coroutineScope = rememberCoroutineScope()

    val launcher = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.OpenDocument()
    ) { uri ->
        if (uri == null) return@rememberLauncherForActivityResult
        coroutineScope.launch(Dispatchers.IO) {
            try {
                val displayName = context.contentResolver.query(
                    uri,
                    arrayOf(OpenableColumns.DISPLAY_NAME),
                    null,
                    null,
                    null
                )?.use { cursor ->
                    if (cursor.moveToFirst()) {
                        val idx = cursor.getColumnIndex(OpenableColumns.DISPLAY_NAME)
                        if (idx >= 0) cursor.getString(idx) else null
                    } else null
                } ?: uri.lastPathSegment

                val csvText = context.contentResolver.openInputStream(uri)
                    ?.bufferedReader(Charsets.UTF_8)
                    ?.use { it.readText() }

                if (csvText == null) {
                    onReadIssue(
                        "Unable to open the selected file. Choose a Hevy or Strong CSV export stored on your device."
                    )
                } else {
                    onCsvLoaded(displayName, csvText)
                }
            } catch (_: Exception) {
                onReadIssue(
                    "Unable to read the selected file. Make sure it is a plain UTF-8 CSV export and try again."
                )
            }
        }
    }

    return remember(launcher) {
        {
            launcher.launch(
                arrayOf(
                    "text/csv",
                    "text/comma-separated-values",
                    "application/csv",
                    "text/plain",
                    "*/*"
                )
            )
        }
    }
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun HeavyImportSheet(
    uiState: HeavyImportUiState,
    onPickCsvFile: () -> Unit,
    onDismiss: () -> Unit,
    onProceedFromPreview: () -> Unit,
    onOpenResolveUnknowns: () -> Unit,
    onBackToPreview: () -> Unit,
    onSetExerciseResolution: (String, ExerciseResolution) -> Unit,
    onClearExerciseResolution: (String) -> Unit,
    onProceedFromUnknowns: () -> Unit,
    onSelectOverlapResolution: (OverlapResolution) -> Unit,
    onConfirmOverlapChoice: (OverlapResolution) -> Unit
) {
    val theme = LocalNeonTheme.current
    val sheetState = rememberModalBottomSheetState(skipPartiallyExpanded = true)

    ModalBottomSheet(
        onDismissRequest = {
            if (uiState.canDismiss) onDismiss()
        },
        sheetState = sheetState,
        containerColor = theme.canvas,
        contentColor = theme.ink,
        dragHandle = {
            BottomSheetDefaults.DragHandle(color = theme.accent.copy(alpha = 0.55f))
        }
    ) {
        HeavyImportSheetContent(
            uiState = uiState,
            onPickCsvFile = onPickCsvFile,
            onDismiss = onDismiss,
            onProceedFromPreview = onProceedFromPreview,
            onOpenResolveUnknowns = onOpenResolveUnknowns,
            onBackToPreview = onBackToPreview,
            onSetExerciseResolution = onSetExerciseResolution,
            onClearExerciseResolution = onClearExerciseResolution,
            onProceedFromUnknowns = onProceedFromUnknowns,
            onSelectOverlapResolution = onSelectOverlapResolution,
            onConfirmOverlapChoice = onConfirmOverlapChoice
        )
    }
}

@Composable
fun HeavyImportSheetContent(
    uiState: HeavyImportUiState,
    onPickCsvFile: () -> Unit,
    onDismiss: () -> Unit,
    onProceedFromPreview: () -> Unit,
    onOpenResolveUnknowns: () -> Unit,
    onBackToPreview: () -> Unit,
    onSetExerciseResolution: (String, ExerciseResolution) -> Unit,
    onClearExerciseResolution: (String) -> Unit,
    onProceedFromUnknowns: () -> Unit,
    onSelectOverlapResolution: (OverlapResolution) -> Unit,
    onConfirmOverlapChoice: (OverlapResolution) -> Unit,
    modifier: Modifier = Modifier
) {
    val theme = LocalNeonTheme.current

    Column(
        modifier = modifier
            .fillMaxWidth()
            .background(theme.canvas)
            .padding(horizontal = 20.dp, vertical = 12.dp)
            .verticalScroll(rememberScrollState())
    ) {
        // Header bar
        Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.SpaceBetween,
            verticalAlignment = Alignment.CenterVertically
        ) {
            Row(
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(8.dp)
            ) {
                if (uiState.step == HeavyImportStep.RESOLVE_UNKNOWNS ||
                    uiState.step == HeavyImportStep.CONFIRM_OVERLAPS
                ) {
                    IconButton(
                        onClick = onBackToPreview,
                        modifier = Modifier.size(28.dp)
                    ) {
                        Icon(
                            imageVector = Icons.AutoMirrored.Filled.ArrowBack,
                            contentDescription = "Back to preview",
                            tint = theme.accent,
                            modifier = Modifier.size(18.dp)
                        )
                    }
                }
                Text(
                    text = stepHeaderTitle(uiState.step),
                    color = theme.accent,
                    fontSize = 11.sp,
                    fontFamily = FontFamily.Monospace,
                    fontWeight = FontWeight.Bold,
                    letterSpacing = 1.sp
                )
            }

            if (uiState.canDismiss) {
                IconButton(
                    onClick = onDismiss,
                    modifier = Modifier.size(28.dp)
                ) {
                    Icon(
                        imageVector = Icons.Default.Close,
                        contentDescription = "Close",
                        tint = theme.inkMuted,
                        modifier = Modifier.size(18.dp)
                    )
                }
            }
        }

        Spacer(modifier = Modifier.height(12.dp))

        when (uiState.step) {
            HeavyImportStep.IDLE -> IdleStepContent(
                onPickCsvFile = onPickCsvFile,
                onDismiss = onDismiss
            )

            HeavyImportStep.PARSING -> ProgressStepContent(
                title = "READING HEAVY CSV",
                subtitle = uiState.selectedFileName?.let {
                    "Analyzing $it and checking archive overlaps..."
                } ?: "Parsing workout history and checking archive overlaps..."
            )

            HeavyImportStep.PREVIEW -> {
                val preview = uiState.preview
                if (preview != null) {
                    PreviewStepContent(
                        fileName = uiState.selectedFileName,
                        preview = preview,
                        unresolvedUnknownCount = uiState.unresolvedUnknownCount,
                        hasActionableCandidates = uiState.hasActionableCandidates,
                        onPickCsvFile = onPickCsvFile,
                        onOpenResolveUnknowns = onOpenResolveUnknowns,
                        onProceed = onProceedFromPreview,
                        onCancel = onDismiss
                    )
                }
            }

            HeavyImportStep.RESOLVE_UNKNOWNS -> {
                val preview = uiState.preview
                if (preview != null) {
                    ResolveUnknownsStepContent(
                        preview = preview,
                        exerciseResolutions = uiState.exerciseResolutions,
                        unresolvedUnknownCount = uiState.unresolvedUnknownCount,
                        onSetResolution = onSetExerciseResolution,
                        onClearResolution = onClearExerciseResolution,
                        onBack = onBackToPreview,
                        onProceed = onProceedFromUnknowns
                    )
                }
            }

            HeavyImportStep.CONFIRM_OVERLAPS -> {
                val preview = uiState.preview
                if (preview != null) {
                    ConfirmOverlapsStepContent(
                        preview = preview,
                        selectedResolution = uiState.selectedOverlapResolution,
                        onSelectResolution = onSelectOverlapResolution,
                        onBack = onBackToPreview,
                        onConfirm = { onConfirmOverlapChoice(uiState.selectedOverlapResolution) }
                    )
                }
            }

            HeavyImportStep.IMPORTING -> ProgressStepContent(
                title = "IMPORTING HISTORY",
                subtitle = "Writing accepted sessions to the archive and updating strength records..."
            )

            HeavyImportStep.COMPLETE -> {
                val result = uiState.commitResult
                if (result != null) {
                    CompleteStepContent(
                        result = result,
                        onDone = onDismiss,
                        onPickAnother = onPickCsvFile
                    )
                }
            }

            HeavyImportStep.NOTICE -> NoticeStepContent(
                title = uiState.noticeTitle ?: "IMPORT NOTICE",
                message = uiState.noticeMessage ?: "Pick a Heavy or Strong CSV export to continue.",
                onPickAnother = onPickCsvFile,
                onDismiss = onDismiss
            )
        }

        Spacer(modifier = Modifier.height(24.dp))
    }
}

private fun stepHeaderTitle(step: HeavyImportStep): String = when (step) {
    HeavyImportStep.IDLE -> "HEAVY_CSV_IMPORT // SELECT"
    HeavyImportStep.PARSING -> "HEAVY_CSV_IMPORT // ANALYZING"
    HeavyImportStep.PREVIEW -> "HEAVY_CSV_IMPORT // PREVIEW"
    HeavyImportStep.RESOLVE_UNKNOWNS -> "HEAVY_CSV_IMPORT // MAP_EXERCISES"
    HeavyImportStep.CONFIRM_OVERLAPS -> "HEAVY_CSV_IMPORT // OVERLAPS"
    HeavyImportStep.IMPORTING -> "HEAVY_CSV_IMPORT // WRITING"
    HeavyImportStep.COMPLETE -> "HEAVY_CSV_IMPORT // SUMMARY"
    HeavyImportStep.NOTICE -> "HEAVY_CSV_IMPORT // NOTICE"
}

@Composable
private fun IdleStepContent(
    onPickCsvFile: () -> Unit,
    onDismiss: () -> Unit
) {
    val theme = LocalNeonTheme.current

    Surface(
        modifier = Modifier.fillMaxWidth(),
        color = theme.surface,
        shape = RoundedCornerShape(6.dp),
        border = BorderStroke(1.dp, theme.hairline)
    ) {
        Column(modifier = Modifier.padding(16.dp)) {
            Row(
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(10.dp)
            ) {
                Icon(
                    imageVector = Icons.Default.UploadFile,
                    contentDescription = null,
                    tint = theme.accent,
                    modifier = Modifier.size(22.dp)
                )
                Text(
                    text = "IMPORT HEAVY / STRONG CSV",
                    color = theme.ink,
                    fontSize = 15.sp,
                    fontFamily = FontFamily.Monospace,
                    fontWeight = FontWeight.Black
                )
            }

            Spacer(modifier = Modifier.height(10.dp))

            Text(
                text = "Preview your workout history before anything is written. Existing sessions in the same date range are checked for overlap, and unfamiliar lifts are confirmed against Arsenal.",
                color = theme.inkMuted,
                fontSize = 12.sp,
                lineHeight = 18.sp
            )

            Spacer(modifier = Modifier.height(12.dp))

            RestPauseFidelityCallout()
        }
    }

    Spacer(modifier = Modifier.height(16.dp))

    Row(
        modifier = Modifier.fillMaxWidth(),
        horizontalArrangement = Arrangement.spacedBy(10.dp)
    ) {
        OutlinedButton(
            onClick = onDismiss,
            modifier = Modifier.weight(1f),
            shape = RoundedCornerShape(4.dp),
            border = BorderStroke(1.dp, theme.hairline),
            colors = ButtonDefaults.outlinedButtonColors(contentColor = theme.inkMuted)
        ) {
            Text(
                text = "CANCEL",
                fontFamily = FontFamily.Monospace,
                fontSize = 12.sp,
                fontWeight = FontWeight.Bold
            )
        }

        Button(
            onClick = onPickCsvFile,
            modifier = Modifier.weight(1.4f),
            shape = RoundedCornerShape(4.dp),
            colors = ButtonDefaults.buttonColors(
                containerColor = theme.accent,
                contentColor = theme.canvas
            )
        ) {
            Text(
                text = "PICK CSV FILE",
                fontFamily = FontFamily.Monospace,
                fontSize = 12.sp,
                fontWeight = FontWeight.Black
            )
        }
    }
}

@Composable
private fun ProgressStepContent(
    title: String,
    subtitle: String
) {
    val theme = LocalNeonTheme.current

    Surface(
        modifier = Modifier.fillMaxWidth(),
        color = theme.surface,
        shape = RoundedCornerShape(6.dp),
        border = BorderStroke(1.dp, theme.hairline)
    ) {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .padding(vertical = 32.dp, horizontal = 20.dp),
            horizontalAlignment = Alignment.CenterHorizontally
        ) {
            CircularProgressIndicator(
                color = theme.accent,
                trackColor = theme.inkFaint,
                strokeWidth = 3.dp,
                modifier = Modifier.size(36.dp)
            )
            Spacer(modifier = Modifier.height(16.dp))
            Text(
                text = title,
                color = theme.ink,
                fontSize = 14.sp,
                fontFamily = FontFamily.Monospace,
                fontWeight = FontWeight.Black
            )
            Spacer(modifier = Modifier.height(6.dp))
            Text(
                text = subtitle,
                color = theme.inkMuted,
                fontSize = 12.sp,
                lineHeight = 18.sp
            )
        }
    }
}

@Composable
private fun PreviewStepContent(
    fileName: String?,
    preview: HeavyImportPreview,
    unresolvedUnknownCount: Int,
    hasActionableCandidates: Boolean,
    onPickCsvFile: () -> Unit,
    onOpenResolveUnknowns: () -> Unit,
    onProceed: () -> Unit,
    onCancel: () -> Unit
) {
    val theme = LocalNeonTheme.current
    val summary = preview.parseResult.summary
    val overlap = preview.overlapAnalysis

    // File banner
    Row(
        modifier = Modifier.fillMaxWidth(),
        horizontalArrangement = Arrangement.SpaceBetween,
        verticalAlignment = Alignment.CenterVertically
    ) {
        Column(modifier = Modifier.weight(1f)) {
            Text(
                text = "PARSED EXPORT",
                color = theme.inkMuted,
                fontSize = 10.sp,
                fontFamily = FontFamily.Monospace,
                fontWeight = FontWeight.Bold
            )
            Text(
                text = fileName ?: "heavy_export.csv",
                color = theme.ink,
                fontSize = 14.sp,
                fontFamily = FontFamily.Monospace,
                fontWeight = FontWeight.Black,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis
            )
        }
        TextButton(onClick = onPickCsvFile) {
            Text(
                text = "CHANGE FILE",
                color = theme.accent,
                fontSize = 11.sp,
                fontFamily = FontFamily.Monospace,
                fontWeight = FontWeight.Bold
            )
        }
    }

    Spacer(modifier = Modifier.height(10.dp))

    // 2x2 Summary Metrics
    Row(
        modifier = Modifier.fillMaxWidth(),
        horizontalArrangement = Arrangement.spacedBy(8.dp)
    ) {
        SummaryMetricCard(
            label = "DATE RANGE",
            value = formatDateRange(summary.earliestStartTime, summary.latestStartTime),
            modifier = Modifier.weight(1f)
        )
        SummaryMetricCard(
            label = "SESSIONS",
            value = summary.sessionCount.toString(),
            modifier = Modifier.weight(1f)
        )
    }

    Spacer(modifier = Modifier.height(8.dp))

    Row(
        modifier = Modifier.fillMaxWidth(),
        horizontalArrangement = Arrangement.spacedBy(8.dp)
    ) {
        SummaryMetricCard(
            label = "TOTAL SETS",
            value = formatCount(summary.totalSetCount),
            modifier = Modifier.weight(1f)
        )
        SummaryMetricCard(
            label = "UNIQUE LIFTS",
            value = summary.uniqueExerciseCount.toString(),
            modifier = Modifier.weight(1f)
        )
    }

    Spacer(modifier = Modifier.height(8.dp))

    // Secondary stats strip
    Surface(
        modifier = Modifier.fillMaxWidth(),
        color = theme.surface,
        shape = RoundedCornerShape(6.dp),
        border = BorderStroke(1.dp, theme.hairline)
    ) {
        Column(
            modifier = Modifier.padding(12.dp),
            verticalArrangement = Arrangement.spacedBy(6.dp)
        ) {
            KeyValueLine(
                label = "WORKING VOLUME",
                value = "${formatVolumeLbs(summary.workingVolumeLoad)} lbs"
            )
            val nonOverlapCount = overlap.nonOverlappingCandidates.size
            KeyValueLine(
                label = "NEW NON-OVERLAPPING",
                value = "$nonOverlapCount ${if (nonOverlapCount == 1) "session" else "sessions"}"
            )
            if (overlap.alreadyImportedCandidates.isNotEmpty()) {
                val alreadyCount = overlap.alreadyImportedCandidates.size
                KeyValueLine(
                    label = "ALREADY IN ARCHIVE",
                    value = "$alreadyCount ${if (alreadyCount == 1) "session" else "sessions"} (no-op)"
                )
            }
            if (summary.skippedRowCount > 0) {
                KeyValueLine(
                    label = "MALFORMED ROWS SKIPPED",
                    value = summary.skippedRowCount.toString()
                )
            }
        }
    }

    Spacer(modifier = Modifier.height(10.dp))

    // Rest-pause fidelity callout (locked product rule)
    RestPauseFidelityCallout()

    Spacer(modifier = Modifier.height(10.dp))

    // Arsenal exercise matching status
    Surface(
        modifier = Modifier.fillMaxWidth(),
        color = theme.surface,
        shape = RoundedCornerShape(6.dp),
        border = BorderStroke(1.dp, theme.hairline)
    ) {
        Column(modifier = Modifier.padding(12.dp)) {
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically
            ) {
                Text(
                    text = "ARSENAL MATCHING",
                    color = theme.inkMuted,
                    fontSize = 10.sp,
                    fontFamily = FontFamily.Monospace,
                    fontWeight = FontWeight.Bold
                )
                if (preview.hasUnknownExercises) {
                    Text(
                        text = if (unresolvedUnknownCount == 0) "ALL RESOLVED" else "$unresolvedUnknownCount TO CONFIRM",
                        color = if (unresolvedUnknownCount == 0) theme.accent else theme.accentDanger,
                        fontSize = 10.sp,
                        fontFamily = FontFamily.Monospace,
                        fontWeight = FontWeight.Bold
                    )
                } else {
                    Text(
                        text = "ALL MATCHED",
                        color = theme.accent,
                        fontSize = 10.sp,
                        fontFamily = FontFamily.Monospace,
                        fontWeight = FontWeight.Bold
                    )
                }
            }

            Spacer(modifier = Modifier.height(6.dp))

            Text(
                text = "${preview.matchedExercises.size} matched to Arsenal · ${preview.unknownExercises.size} unfamiliar",
                color = theme.ink,
                fontSize = 12.sp,
                fontFamily = FontFamily.Monospace
            )

            if (preview.hasUnknownExercises) {
                Spacer(modifier = Modifier.height(6.dp))
                val sampleNames = preview.unknownExercises.take(3).joinToString(", ") { it.rawTitle }
                val overflowSuffix = if (preview.unknownExercises.size > 3) {
                    " +${preview.unknownExercises.size - 3} more"
                } else ""
                Text(
                    text = "$sampleNames$overflowSuffix",
                    color = theme.inkMuted,
                    fontSize = 11.sp,
                    maxLines = 2,
                    overflow = TextOverflow.Ellipsis
                )

                val resolvedCount = preview.unknownExercises.size - unresolvedUnknownCount
                Spacer(modifier = Modifier.height(8.dp))
                OutlinedButton(
                    onClick = onOpenResolveUnknowns,
                    shape = RoundedCornerShape(4.dp),
                    border = BorderStroke(1.dp, theme.accent.copy(alpha = 0.6f)),
                    contentPadding = PaddingValues(horizontal = 12.dp, vertical = 6.dp),
                    colors = ButtonDefaults.outlinedButtonColors(contentColor = theme.accent)
                ) {
                    Text(
                        text = if (resolvedCount > 0) {
                            "EDIT UNKNOWN MAPPINGS ($resolvedCount/${preview.unknownExercises.size})"
                        } else {
                            "MAP UNKNOWNS (${preview.unknownExercises.size})"
                        },
                        fontFamily = FontFamily.Monospace,
                        fontSize = 11.sp,
                        fontWeight = FontWeight.Bold
                    )
                }
            }
        }
    }

    // Overlap warning banner if overlaps exist
    if (overlap.hasOverlaps) {
        Spacer(modifier = Modifier.height(10.dp))
        Surface(
            modifier = Modifier.fillMaxWidth(),
            color = theme.surfaceRaised,
            shape = RoundedCornerShape(6.dp),
            border = BorderStroke(1.dp, theme.accentDanger.copy(alpha = 0.65f))
        ) {
            Row(
                modifier = Modifier.padding(12.dp),
                horizontalArrangement = Arrangement.spacedBy(10.dp),
                verticalAlignment = Alignment.Top
            ) {
                Icon(
                    imageVector = Icons.Default.Warning,
                    contentDescription = null,
                    tint = theme.accentDanger,
                    modifier = Modifier.size(18.dp)
                )
                Column {
                    Text(
                        text = "${overlap.overlapCount} OVERLAPPING SESSION${if (overlap.overlapCount == 1) "" else "S"} FOUND",
                        color = theme.ink,
                        fontSize = 11.sp,
                        fontFamily = FontFamily.Monospace,
                        fontWeight = FontWeight.Black
                    )
                    Spacer(modifier = Modifier.height(2.dp))
                    Text(
                        text = "You will review colliding sessions and choose Skip (recommended), Replace, Import all, or Cancel before any write.",
                        color = theme.inkMuted,
                        fontSize = 11.sp,
                        lineHeight = 16.sp
                    )
                }
            }
        }
    }

    Spacer(modifier = Modifier.height(16.dp))

    val primaryCtaLabel = when {
        hasActionableCandidates && unresolvedUnknownCount > 0 ->
            "REVIEW UNKNOWNS ($unresolvedUnknownCount)"
        overlap.hasOverlaps ->
            "REVIEW OVERLAPS (${overlap.overlapCount})"
        !hasActionableCandidates ->
            "FINISH (UP TO DATE)"
        else ->
            "IMPORT ${overlap.nonOverlappingCandidates.size} SESSION${if (overlap.nonOverlappingCandidates.size == 1) "" else "S"}"
    }

    Row(
        modifier = Modifier.fillMaxWidth(),
        horizontalArrangement = Arrangement.spacedBy(10.dp)
    ) {
        OutlinedButton(
            onClick = onCancel,
            modifier = Modifier.weight(1f),
            shape = RoundedCornerShape(4.dp),
            border = BorderStroke(1.dp, theme.hairline),
            colors = ButtonDefaults.outlinedButtonColors(contentColor = theme.inkMuted)
        ) {
            Text(
                text = "CANCEL",
                fontFamily = FontFamily.Monospace,
                fontSize = 12.sp,
                fontWeight = FontWeight.Bold
            )
        }

        Button(
            onClick = onProceed,
            modifier = Modifier.weight(1.5f),
            shape = RoundedCornerShape(4.dp),
            colors = ButtonDefaults.buttonColors(
                containerColor = theme.accent,
                contentColor = theme.canvas
            )
        ) {
            Text(
                text = primaryCtaLabel,
                fontFamily = FontFamily.Monospace,
                fontSize = 12.sp,
                fontWeight = FontWeight.Black
            )
        }
    }
}

@Composable
private fun ResolveUnknownsStepContent(
    preview: HeavyImportPreview,
    exerciseResolutions: Map<String, ExerciseResolution>,
    unresolvedUnknownCount: Int,
    onSetResolution: (String, ExerciseResolution) -> Unit,
    onClearResolution: (String) -> Unit,
    onBack: () -> Unit,
    onProceed: () -> Unit
) {
    val theme = LocalNeonTheme.current
    val unknowns = preview.unknownExercises
    val resolvedCount = unknowns.size - unresolvedUnknownCount

    Row(
        modifier = Modifier.fillMaxWidth(),
        horizontalArrangement = Arrangement.SpaceBetween,
        verticalAlignment = Alignment.CenterVertically
    ) {
        Text(
            text = "CONFIRM UNFAMILIAR LIFTS ($resolvedCount/${unknowns.size})",
            color = theme.ink,
            fontSize = 13.sp,
            fontFamily = FontFamily.Monospace,
            fontWeight = FontWeight.Black
        )
        if (unresolvedUnknownCount > 0) {
            TextButton(
                onClick = {
                    unknowns.forEach { item ->
                        if (item.normalizedTitle !in exerciseResolutions) {
                            onSetResolution(item.normalizedTitle, ExerciseResolution.Skip)
                        }
                    }
                },
                contentPadding = PaddingValues(horizontal = 6.dp, vertical = 2.dp)
            ) {
                Text(
                    text = "SKIP REST",
                    color = theme.inkMuted,
                    fontSize = 10.sp,
                    fontFamily = FontFamily.Monospace,
                    fontWeight = FontWeight.Bold
                )
            }
        }
    }

    Text(
        text = "Map each unfamiliar lift to an Arsenal movement, create a slotted custom movement, or skip it. Confirmed mappings are saved for future imports.",
        color = theme.inkMuted,
        fontSize = 11.sp,
        lineHeight = 16.sp
    )

    Spacer(modifier = Modifier.height(12.dp))

    Column(verticalArrangement = Arrangement.spacedBy(12.dp)) {
        unknowns.forEach { unknown ->
            UnknownExerciseResolverCard(
                matchResult = unknown,
                catalog = preview.catalog,
                currentResolution = exerciseResolutions[unknown.normalizedTitle],
                onSetResolution = { res -> onSetResolution(unknown.normalizedTitle, res) },
                onClearResolution = { onClearResolution(unknown.normalizedTitle) }
            )
        }
    }

    Spacer(modifier = Modifier.height(16.dp))

    val nextLabel = when {
        unresolvedUnknownCount > 0 -> "RESOLVE $unresolvedUnknownCount REMAINING"
        preview.overlapAnalysis.hasOverlaps -> "REVIEW OVERLAPS (${preview.overlapAnalysis.overlapCount})"
        else -> "IMPORT ${preview.overlapAnalysis.nonOverlappingCandidates.size} SESSIONS"
    }

    Row(
        modifier = Modifier.fillMaxWidth(),
        horizontalArrangement = Arrangement.spacedBy(10.dp)
    ) {
        OutlinedButton(
            onClick = onBack,
            modifier = Modifier.weight(1f),
            shape = RoundedCornerShape(4.dp),
            border = BorderStroke(1.dp, theme.hairline),
            colors = ButtonDefaults.outlinedButtonColors(contentColor = theme.inkMuted)
        ) {
            Text(
                text = "BACK",
                fontFamily = FontFamily.Monospace,
                fontSize = 12.sp,
                fontWeight = FontWeight.Bold
            )
        }

        Button(
            onClick = onProceed,
            enabled = unresolvedUnknownCount == 0,
            modifier = Modifier.weight(1.6f),
            shape = RoundedCornerShape(4.dp),
            colors = ButtonDefaults.buttonColors(
                containerColor = theme.accent,
                contentColor = theme.canvas,
                disabledContainerColor = theme.surfaceRaised,
                disabledContentColor = theme.inkMuted
            )
        ) {
            Text(
                text = nextLabel,
                fontFamily = FontFamily.Monospace,
                fontSize = 12.sp,
                fontWeight = FontWeight.Black
            )
        }
    }
}

private enum class UnknownResolveTab { MAP, CUSTOM, SKIP }

@OptIn(ExperimentalLayoutApi::class)
@Composable
private fun UnknownExerciseResolverCard(
    matchResult: ExerciseMatchResult,
    catalog: List<Exercise>,
    currentResolution: ExerciseResolution?,
    onSetResolution: (ExerciseResolution) -> Unit,
    onClearResolution: () -> Unit
) {
    val theme = LocalNeonTheme.current

    var activeTab by remember(matchResult.normalizedTitle) {
        mutableStateOf(
            when (currentResolution) {
                is ExerciseResolution.CreateCustomFamily,
                is ExerciseResolution.CreateCustomVariant -> UnknownResolveTab.CUSTOM
                is ExerciseResolution.Skip -> UnknownResolveTab.SKIP
                else -> UnknownResolveTab.MAP
            }
        )
    }
    var searchQuery by remember(matchResult.normalizedTitle) { mutableStateOf("") }
    var customName by remember(matchResult.normalizedTitle) { mutableStateOf(matchResult.rawTitle) }
    var selectedSlotId by remember(matchResult.normalizedTitle) {
        mutableStateOf(
            (currentResolution as? ExerciseResolution.CreateCustomFamily)?.slotId
                ?: ArsenalSlots.all.first().id
        )
    }
    var selectedImplement by remember(matchResult.normalizedTitle) {
        mutableStateOf(
            (currentResolution as? ExerciseResolution.CreateCustomFamily)?.implement
                ?: Implement.MACHINE
        )
    }
    var selectedStance by remember(matchResult.normalizedTitle) {
        mutableStateOf(
            (currentResolution as? ExerciseResolution.CreateCustomFamily)?.stance
                ?: Stance.STANDARD
        )
    }

    val isResolved = currentResolution != null
    val borderColor = if (isResolved) theme.accent.copy(alpha = 0.5f) else theme.hairline

    Surface(
        modifier = Modifier.fillMaxWidth(),
        color = theme.surface,
        shape = RoundedCornerShape(6.dp),
        border = BorderStroke(1.dp, borderColor)
    ) {
        Column(modifier = Modifier.padding(12.dp)) {
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically
            ) {
                Text(
                    text = matchResult.rawTitle,
                    color = theme.ink,
                    fontSize = 13.sp,
                    fontFamily = FontFamily.Monospace,
                    fontWeight = FontWeight.Black,
                    modifier = Modifier.weight(1f)
                )
                if (isResolved) {
                    Text(
                        text = "CHANGE",
                        color = theme.accent,
                        fontSize = 10.sp,
                        fontFamily = FontFamily.Monospace,
                        fontWeight = FontWeight.Bold,
                        modifier = Modifier
                            .clickable(onClick = onClearResolution)
                            .padding(start = 8.dp, top = 2.dp, bottom = 2.dp)
                    )
                }
            }

            if (currentResolution != null) {
                Spacer(modifier = Modifier.height(6.dp))
                val resolutionSummary = when (currentResolution) {
                    is ExerciseResolution.MapToExisting -> {
                        val targetName = catalog.find { it.id == currentResolution.exerciseId }?.name
                            ?: currentResolution.exerciseId
                        "MAPPED → $targetName"
                    }
                    is ExerciseResolution.CreateCustomFamily -> {
                        val slotTitle = ArsenalSlots.byId(currentResolution.slotId)?.title
                            ?: currentResolution.slotId
                        "CUSTOM → ${currentResolution.name} ($slotTitle · ${formatEnumLabel(currentResolution.implement.name)})"
                    }
                    is ExerciseResolution.CreateCustomVariant -> {
                        "CUSTOM VARIANT → ${currentResolution.name} (${currentResolution.parentFamilyName})"
                    }
                    ExerciseResolution.Skip -> "SKIPPED — sets for this title will not be imported"
                }
                Box(
                    modifier = Modifier
                        .fillMaxWidth()
                        .background(theme.surfaceRaised, RoundedCornerShape(4.dp))
                        .border(1.dp, theme.hairline, RoundedCornerShape(4.dp))
                        .padding(horizontal = 8.dp, vertical = 6.dp)
                ) {
                    Text(
                        text = resolutionSummary,
                        color = theme.accent,
                        fontSize = 11.sp,
                        fontFamily = FontFamily.Monospace,
                        fontWeight = FontWeight.Bold
                    )
                }
            } else {
                Spacer(modifier = Modifier.height(8.dp))

                // Mode tabs: MAP / CUSTOM / SKIP
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.spacedBy(6.dp)
                ) {
                    ResolveTabChip(
                        label = "MAP ARSENAL",
                        selected = activeTab == UnknownResolveTab.MAP,
                        onClick = { activeTab = UnknownResolveTab.MAP },
                        modifier = Modifier.weight(1f)
                    )
                    ResolveTabChip(
                        label = "NEW CUSTOM",
                        selected = activeTab == UnknownResolveTab.CUSTOM,
                        onClick = { activeTab = UnknownResolveTab.CUSTOM },
                        modifier = Modifier.weight(1f)
                    )
                    ResolveTabChip(
                        label = "SKIP",
                        selected = activeTab == UnknownResolveTab.SKIP,
                        onClick = {
                            activeTab = UnknownResolveTab.SKIP
                            onSetResolution(ExerciseResolution.Skip)
                        },
                        modifier = Modifier.weight(0.75f)
                    )
                }

                Spacer(modifier = Modifier.height(10.dp))

                when (activeTab) {
                    UnknownResolveTab.MAP -> {
                        if (matchResult.suggestions.isNotEmpty()) {
                            Text(
                                text = "SUGGESTED MATCHES",
                                color = theme.inkMuted,
                                fontSize = 9.sp,
                                fontFamily = FontFamily.Monospace,
                                fontWeight = FontWeight.Bold
                            )
                            Spacer(modifier = Modifier.height(6.dp))
                            FlowRow(
                                horizontalArrangement = Arrangement.spacedBy(6.dp),
                                verticalArrangement = Arrangement.spacedBy(6.dp)
                            ) {
                                matchResult.suggestions.forEach { candidate ->
                                    SelectableChip(
                                        label = candidate.exercise.name,
                                        selected = false,
                                        onClick = {
                                            onSetResolution(
                                                ExerciseResolution.MapToExisting(candidate.exercise.id)
                                            )
                                        }
                                    )
                                }
                            }
                            Spacer(modifier = Modifier.height(8.dp))
                        }

                        OutlinedTextField(
                            value = searchQuery,
                            onValueChange = { searchQuery = it },
                            placeholder = {
                                Text(
                                    text = "Search Arsenal catalog...",
                                    color = theme.inkMuted,
                                    fontSize = 11.sp,
                                    fontFamily = FontFamily.Monospace
                                )
                            },
                            singleLine = true,
                            modifier = Modifier.fillMaxWidth(),
                            colors = OutlinedTextFieldDefaults.colors(
                                focusedBorderColor = theme.accent,
                                unfocusedBorderColor = theme.hairline,
                                focusedTextColor = theme.ink,
                                unfocusedTextColor = theme.ink,
                                cursorColor = theme.accent
                            )
                        )

                        val filtered = remember(searchQuery, catalog) {
                            val q = searchQuery.trim()
                            if (q.isEmpty()) {
                                catalog.take(5)
                            } else {
                                catalog.filter {
                                    it.name.contains(q, ignoreCase = true) ||
                                        it.familyName.contains(q, ignoreCase = true)
                                }.take(6)
                            }
                        }

                        Spacer(modifier = Modifier.height(6.dp))
                        Column(verticalArrangement = Arrangement.spacedBy(4.dp)) {
                            filtered.forEach { exercise ->
                                Row(
                                    modifier = Modifier
                                        .fillMaxWidth()
                                        .background(theme.surfaceRaised, RoundedCornerShape(4.dp))
                                        .border(1.dp, theme.hairline, RoundedCornerShape(4.dp))
                                        .clickable {
                                            onSetResolution(ExerciseResolution.MapToExisting(exercise.id))
                                        }
                                        .padding(horizontal = 10.dp, vertical = 8.dp),
                                    horizontalArrangement = Arrangement.SpaceBetween,
                                    verticalAlignment = Alignment.CenterVertically
                                ) {
                                    Column(modifier = Modifier.weight(1f)) {
                                        Text(
                                            text = exercise.name,
                                            color = theme.ink,
                                            fontSize = 12.sp,
                                            fontFamily = FontFamily.Monospace,
                                            fontWeight = FontWeight.Bold
                                        )
                                        Text(
                                            text = "${exercise.familyName} · ${formatEnumLabel(exercise.implement.name)}",
                                            color = theme.inkMuted,
                                            fontSize = 10.sp,
                                            fontFamily = FontFamily.Monospace
                                        )
                                    }
                                    Text(
                                        text = "SELECT",
                                        color = theme.accent,
                                        fontSize = 10.sp,
                                        fontFamily = FontFamily.Monospace,
                                        fontWeight = FontWeight.Bold
                                    )
                                }
                            }
                        }
                    }

                    UnknownResolveTab.CUSTOM -> {
                        Text(
                            text = "CUSTOM NAME",
                            color = theme.inkMuted,
                            fontSize = 9.sp,
                            fontFamily = FontFamily.Monospace,
                            fontWeight = FontWeight.Bold
                        )
                        Spacer(modifier = Modifier.height(4.dp))
                        OutlinedTextField(
                            value = customName,
                            onValueChange = { customName = it },
                            singleLine = true,
                            modifier = Modifier.fillMaxWidth(),
                            colors = OutlinedTextFieldDefaults.colors(
                                focusedBorderColor = theme.accent,
                                unfocusedBorderColor = theme.hairline,
                                focusedTextColor = theme.ink,
                                unfocusedTextColor = theme.ink,
                                cursorColor = theme.accent
                            )
                        )

                        Spacer(modifier = Modifier.height(10.dp))
                        Text(
                            text = "ARSENAL SLOT (REQUIRED)",
                            color = theme.inkMuted,
                            fontSize = 9.sp,
                            fontFamily = FontFamily.Monospace,
                            fontWeight = FontWeight.Bold
                        )
                        Spacer(modifier = Modifier.height(6.dp))
                        Row(
                            modifier = Modifier
                                .fillMaxWidth()
                                .horizontalScroll(rememberScrollState()),
                            horizontalArrangement = Arrangement.spacedBy(6.dp)
                        ) {
                            ArsenalSlots.all.forEach { slot ->
                                SelectableChip(
                                    label = slot.title,
                                    selected = selectedSlotId == slot.id,
                                    onClick = { selectedSlotId = slot.id }
                                )
                            }
                        }

                        Spacer(modifier = Modifier.height(10.dp))
                        Text(
                            text = "IMPLEMENT",
                            color = theme.inkMuted,
                            fontSize = 9.sp,
                            fontFamily = FontFamily.Monospace,
                            fontWeight = FontWeight.Bold
                        )
                        Spacer(modifier = Modifier.height(6.dp))
                        Row(
                            modifier = Modifier
                                .fillMaxWidth()
                                .horizontalScroll(rememberScrollState()),
                            horizontalArrangement = Arrangement.spacedBy(6.dp)
                        ) {
                            Implement.entries.forEach { impl ->
                                SelectableChip(
                                    label = formatEnumLabel(impl.name),
                                    selected = selectedImplement == impl,
                                    onClick = { selectedImplement = impl }
                                )
                            }
                        }

                        Spacer(modifier = Modifier.height(10.dp))
                        Text(
                            text = "STANCE",
                            color = theme.inkMuted,
                            fontSize = 9.sp,
                            fontFamily = FontFamily.Monospace,
                            fontWeight = FontWeight.Bold
                        )
                        Spacer(modifier = Modifier.height(6.dp))
                        Row(
                            modifier = Modifier
                                .fillMaxWidth()
                                .horizontalScroll(rememberScrollState()),
                            horizontalArrangement = Arrangement.spacedBy(6.dp)
                        ) {
                            Stance.entries.forEach { stance ->
                                SelectableChip(
                                    label = formatEnumLabel(stance.name),
                                    selected = selectedStance == stance,
                                    onClick = { selectedStance = stance }
                                )
                            }
                        }

                        Spacer(modifier = Modifier.height(12.dp))
                        Button(
                            onClick = {
                                onSetResolution(
                                    ExerciseResolution.CreateCustomFamily(
                                        name = customName.trim().ifBlank { matchResult.rawTitle },
                                        slotId = selectedSlotId,
                                        implement = selectedImplement,
                                        stance = selectedStance
                                    )
                                )
                            },
                            modifier = Modifier.fillMaxWidth(),
                            shape = RoundedCornerShape(4.dp),
                            colors = ButtonDefaults.buttonColors(
                                containerColor = theme.accent,
                                contentColor = theme.canvas
                            )
                        ) {
                            Text(
                                text = "SAVE SLOTTED CUSTOM",
                                fontFamily = FontFamily.Monospace,
                                fontSize = 11.sp,
                                fontWeight = FontWeight.Black
                            )
                        }
                    }

                    UnknownResolveTab.SKIP -> {
                        Text(
                            text = "Sets for this exercise will be skipped.",
                            color = theme.inkMuted,
                            fontSize = 11.sp
                        )
                    }
                }
            }
        }
    }
}

@Composable
private fun ConfirmOverlapsStepContent(
    preview: HeavyImportPreview,
    selectedResolution: OverlapResolution,
    onSelectResolution: (OverlapResolution) -> Unit,
    onBack: () -> Unit,
    onConfirm: () -> Unit
) {
    val theme = LocalNeonTheme.current
    val overlap = preview.overlapAnalysis
    val nonOverlapCount = overlap.nonOverlappingCandidates.size
    val totalImportableCount = nonOverlapCount + overlap.overlapCount
    val existingCollidingCount = overlap.existingOverlappingSessionIds.size

    // Mandatory rest-pause + protection callout
    Surface(
        modifier = Modifier.fillMaxWidth(),
        color = theme.surfaceRaised,
        shape = RoundedCornerShape(6.dp),
        border = BorderStroke(1.dp, theme.accentDanger.copy(alpha = 0.7f))
    ) {
        Row(
            modifier = Modifier.padding(12.dp),
            horizontalArrangement = Arrangement.spacedBy(10.dp),
            verticalAlignment = Alignment.Top
        ) {
            Icon(
                imageVector = Icons.Default.Warning,
                contentDescription = null,
                tint = theme.accentDanger,
                modifier = Modifier.size(18.dp)
            )
            Column {
                Text(
                    text = "DATE OVERLAP DETECTED",
                    color = theme.ink,
                    fontSize = 12.sp,
                    fontFamily = FontFamily.Monospace,
                    fontWeight = FontWeight.Black
                )
                Spacer(modifier = Modifier.height(4.dp))
                Text(
                    text = "Heavy does not preserve rest-pause or cluster structure. Skipping overlaps protects your existing Neon Ascent logs.",
                    color = theme.inkMuted,
                    fontSize = 12.sp,
                    lineHeight = 17.sp
                )
            }
        }
    }

    Spacer(modifier = Modifier.height(12.dp))

    // List of colliding sessions
    Text(
        text = "COLLIDING SESSIONS (${overlap.overlapCount})",
        color = theme.inkMuted,
        fontSize = 10.sp,
        fontFamily = FontFamily.Monospace,
        fontWeight = FontWeight.Bold
    )
    Spacer(modifier = Modifier.height(6.dp))

    Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
        overlap.overlappingCandidates.forEach { collision ->
            CollidingSessionCard(collision = collision)
        }
    }

    Spacer(modifier = Modifier.height(14.dp))

    // Four required options
    Text(
        text = "CHOOSE HOW TO PROCEED",
        color = theme.inkMuted,
        fontSize = 10.sp,
        fontFamily = FontFamily.Monospace,
        fontWeight = FontWeight.Bold
    )
    Spacer(modifier = Modifier.height(6.dp))

    Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
        OverlapOptionCard(
            title = "Skip overlaps",
            badge = "RECOMMENDED",
            description = "Keep existing Neon Ascent logs and import only the $nonOverlapCount non-overlapping session${if (nonOverlapCount == 1) "" else "s"}.",
            selected = selectedResolution == OverlapResolution.SKIP_OVERLAPS,
            onClick = { onSelectResolution(OverlapResolution.SKIP_OVERLAPS) }
        )
        OverlapOptionCard(
            title = "Replace overlaps",
            badge = null,
            description = "Replace $existingCollidingCount colliding archive session${if (existingCollidingCount == 1) "" else "s"} with the incoming Heavy sessions.",
            selected = selectedResolution == OverlapResolution.REPLACE_OVERLAPS,
            onClick = { onSelectResolution(OverlapResolution.REPLACE_OVERLAPS) }
        )
        OverlapOptionCard(
            title = "Import all anyway",
            badge = null,
            description = "Keep existing logs and also write all $totalImportableCount Heavy sessions alongside them.",
            selected = selectedResolution == OverlapResolution.IMPORT_ALL_ANYWAY,
            onClick = { onSelectResolution(OverlapResolution.IMPORT_ALL_ANYWAY) }
        )
        OverlapOptionCard(
            title = "Cancel",
            badge = null,
            description = "Close without writing any sessions to the archive.",
            selected = selectedResolution == OverlapResolution.CANCEL,
            onClick = { onSelectResolution(OverlapResolution.CANCEL) }
        )
    }

    Spacer(modifier = Modifier.height(16.dp))

    val confirmLabel = when (selectedResolution) {
        OverlapResolution.SKIP_OVERLAPS -> "SKIP & IMPORT ($nonOverlapCount)"
        OverlapResolution.REPLACE_OVERLAPS -> "REPLACE & IMPORT ($totalImportableCount)"
        OverlapResolution.IMPORT_ALL_ANYWAY -> "IMPORT ALL ($totalImportableCount)"
        OverlapResolution.CANCEL -> "CANCEL IMPORT"
    }

    Row(
        modifier = Modifier.fillMaxWidth(),
        horizontalArrangement = Arrangement.spacedBy(10.dp)
    ) {
        OutlinedButton(
            onClick = onBack,
            modifier = Modifier.weight(1f),
            shape = RoundedCornerShape(4.dp),
            border = BorderStroke(1.dp, theme.hairline),
            colors = ButtonDefaults.outlinedButtonColors(contentColor = theme.inkMuted)
        ) {
            Text(
                text = "BACK",
                fontFamily = FontFamily.Monospace,
                fontSize = 12.sp,
                fontWeight = FontWeight.Bold
            )
        }

        Button(
            onClick = onConfirm,
            modifier = Modifier.weight(1.6f),
            shape = RoundedCornerShape(4.dp),
            colors = ButtonDefaults.buttonColors(
                containerColor = if (selectedResolution == OverlapResolution.REPLACE_OVERLAPS) {
                    theme.accentDanger
                } else {
                    theme.accent
                },
                contentColor = theme.canvas
            )
        ) {
            Text(
                text = confirmLabel,
                fontFamily = FontFamily.Monospace,
                fontSize = 12.sp,
                fontWeight = FontWeight.Black
            )
        }
    }
}

@Composable
private fun CollidingSessionCard(
    collision: OverlappingSessionCandidate
) {
    val theme = LocalNeonTheme.current
    val incoming = collision.candidate

    Surface(
        modifier = Modifier.fillMaxWidth(),
        color = theme.surface,
        shape = RoundedCornerShape(6.dp),
        border = BorderStroke(1.dp, theme.hairline)
    ) {
        Column(modifier = Modifier.padding(12.dp)) {
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically
            ) {
                Text(
                    text = "INCOMING · ${formatSessionDateTime(incoming.startTime)}",
                    color = theme.accent,
                    fontSize = 10.sp,
                    fontFamily = FontFamily.Monospace,
                    fontWeight = FontWeight.Bold
                )
                Text(
                    text = "${incoming.exerciseCount} ${if (incoming.exerciseCount == 1) "lift" else "lifts"} · ${incoming.setCount} ${if (incoming.setCount == 1) "set" else "sets"}",
                    color = theme.inkMuted,
                    fontSize = 10.sp,
                    fontFamily = FontFamily.Monospace
                )
            }
            Text(
                text = incoming.title,
                color = theme.ink,
                fontSize = 13.sp,
                fontFamily = FontFamily.Monospace,
                fontWeight = FontWeight.Bold,
                modifier = Modifier.padding(top = 2.dp)
            )

            Spacer(modifier = Modifier.height(8.dp))
            HorizontalDivider(color = theme.hairline, thickness = 1.dp)
            Spacer(modifier = Modifier.height(8.dp))

            collision.existingSessions.forEachIndexed { idx, existing ->
                if (idx > 0) Spacer(modifier = Modifier.height(6.dp))
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.SpaceBetween,
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Row(
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(6.dp),
                        modifier = Modifier.weight(1f)
                    ) {
                        Text(
                            text = "EXISTING · ${formatSessionDateTime(existing.date)}",
                            color = theme.inkMuted,
                            fontSize = 10.sp,
                            fontFamily = FontFamily.Monospace,
                            fontWeight = FontWeight.Bold
                        )
                        if (existing.source == SessionSource.HEAVY) {
                            HeavySourcePill()
                        }
                    }
                    Text(
                        text = "${existing.exerciseCount} ${if (existing.exerciseCount == 1) "lift" else "lifts"} · ${existing.setCount} ${if (existing.setCount == 1) "set" else "sets"}",
                        color = theme.inkMuted,
                        fontSize = 10.sp,
                        fontFamily = FontFamily.Monospace
                    )
                }
                Text(
                    text = existing.titleOrProtocol,
                    color = theme.ink,
                    fontSize = 12.sp,
                    fontFamily = FontFamily.Monospace,
                    modifier = Modifier.padding(top = 2.dp)
                )
            }
        }
    }
}

@Composable
private fun OverlapOptionCard(
    title: String,
    badge: String?,
    description: String,
    selected: Boolean,
    onClick: () -> Unit
) {
    val theme = LocalNeonTheme.current
    val border = if (selected) theme.accent else theme.hairline
    val bg = if (selected) theme.surfaceRaised else theme.surface

    Surface(
        modifier = Modifier
            .fillMaxWidth()
            .clickable(onClick = onClick),
        color = bg,
        shape = RoundedCornerShape(6.dp),
        border = BorderStroke(if (selected) 1.5.dp else 1.dp, border)
    ) {
        Row(
            modifier = Modifier.padding(horizontal = 10.dp, vertical = 10.dp),
            verticalAlignment = Alignment.Top
        ) {
            RadioButton(
                selected = selected,
                onClick = onClick,
                colors = RadioButtonDefaults.colors(
                    selectedColor = theme.accent,
                    unselectedColor = theme.inkMuted
                ),
                modifier = Modifier.size(24.dp)
            )
            Spacer(modifier = Modifier.width(10.dp))
            Column(modifier = Modifier.weight(1f)) {
                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(8.dp)
                ) {
                    Text(
                        text = title.uppercase(),
                        color = theme.ink,
                        fontSize = 12.sp,
                        fontFamily = FontFamily.Monospace,
                        fontWeight = FontWeight.Black
                    )
                    if (badge != null) {
                        Box(
                            modifier = Modifier
                                .background(theme.accent.copy(alpha = 0.14f), RoundedCornerShape(3.dp))
                                .border(1.dp, theme.accent.copy(alpha = 0.6f), RoundedCornerShape(3.dp))
                                .padding(horizontal = 6.dp, vertical = 1.dp)
                        ) {
                            Text(
                                text = badge,
                                color = theme.accent,
                                fontSize = 9.sp,
                                fontFamily = FontFamily.Monospace,
                                fontWeight = FontWeight.Bold
                            )
                        }
                    }
                }
                Spacer(modifier = Modifier.height(3.dp))
                Text(
                    text = description,
                    color = theme.inkMuted,
                    fontSize = 11.sp,
                    lineHeight = 16.sp
                )
            }
        }
    }
}

@Composable
private fun CompleteStepContent(
    result: HeavyImportCommitResult,
    onDone: () -> Unit,
    onPickAnother: () -> Unit
) {
    val theme = LocalNeonTheme.current

    val isPartial = result.importedSessionCount > 0 &&
        (result.skippedOverlapCount > 0 || result.unresolvedExerciseTitles.isNotEmpty())
    val headline = when {
        isPartial -> "PARTIAL IMPORT COMPLETE"
        result.importedSessionCount > 0 -> "IMPORT COMPLETE"
        result.skippedAlreadyImportedCount > 0 && result.skippedOverlapCount == 0 -> "ARCHIVE ALREADY UP TO DATE"
        else -> "NO NEW SESSIONS WRITTEN"
    }
    val subcopy = when {
        isPartial -> "Non-overlapping sessions were archived and existing Neon Ascent logs were preserved."
        result.importedSessionCount > 0 -> "Imported history is tagged HEAVY and strength records have been updated."
        result.skippedAlreadyImportedCount > 0 -> "All sessions in this export were already imported previously."
        result.skippedOverlapCount > 0 -> "All sessions in this export overlapped existing logs and were skipped."
        else -> "No sessions were added to the archive."
    }

    Surface(
        modifier = Modifier.fillMaxWidth(),
        color = theme.surface,
        shape = RoundedCornerShape(6.dp),
        border = BorderStroke(1.dp, theme.accent.copy(alpha = 0.55f))
    ) {
        Column(modifier = Modifier.padding(16.dp)) {
            Row(
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(10.dp)
            ) {
                Icon(
                    imageVector = Icons.Default.CheckCircle,
                    contentDescription = null,
                    tint = theme.accent,
                    modifier = Modifier.size(22.dp)
                )
                Text(
                    text = headline,
                    color = theme.ink,
                    fontSize = 14.sp,
                    fontFamily = FontFamily.Monospace,
                    fontWeight = FontWeight.Black
                )
            }
            Spacer(modifier = Modifier.height(6.dp))
            Text(
                text = subcopy,
                color = theme.inkMuted,
                fontSize = 12.sp,
                lineHeight = 17.sp
            )

            Spacer(modifier = Modifier.height(14.dp))
            HorizontalDivider(color = theme.hairline, thickness = 1.dp)
            Spacer(modifier = Modifier.height(10.dp))

            Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
                KeyValueLine("SESSIONS IMPORTED", result.importedSessionCount.toString())
                KeyValueLine("SETS IMPORTED", formatCount(result.importedSetCount))
                if (result.importedWorkingVolumeLoad > 0f) {
                    KeyValueLine("WORKING VOLUME", "${formatVolumeLbs(result.importedWorkingVolumeLoad)} lbs")
                }
                if (result.replacedSessionCount > 0) {
                    KeyValueLine("SESSIONS REPLACED", result.replacedSessionCount.toString())
                }
                if (result.skippedOverlapCount > 0) {
                    KeyValueLine("OVERLAPS SKIPPED", result.skippedOverlapCount.toString())
                }
                if (result.skippedAlreadyImportedCount > 0) {
                    KeyValueLine("ALREADY ARCHIVED", result.skippedAlreadyImportedCount.toString())
                }
                if (result.createdCustomExerciseCount > 0) {
                    KeyValueLine("CUSTOM LIFTS SLOTTED", result.createdCustomExerciseCount.toString())
                }
            }

            if (result.unresolvedExerciseTitles.isNotEmpty()) {
                Spacer(modifier = Modifier.height(10.dp))
                Text(
                    text = "Unmapped titles skipped: ${result.unresolvedExerciseTitles.joinToString(", ")}",
                    color = theme.inkMuted,
                    fontSize = 11.sp,
                    lineHeight = 15.sp
                )
            }
        }
    }

    Spacer(modifier = Modifier.height(16.dp))

    Row(
        modifier = Modifier.fillMaxWidth(),
        horizontalArrangement = Arrangement.spacedBy(10.dp)
    ) {
        OutlinedButton(
            onClick = onPickAnother,
            modifier = Modifier.weight(1f),
            shape = RoundedCornerShape(4.dp),
            border = BorderStroke(1.dp, theme.hairline),
            colors = ButtonDefaults.outlinedButtonColors(contentColor = theme.inkMuted)
        ) {
            Text(
                text = "IMPORT ANOTHER",
                fontFamily = FontFamily.Monospace,
                fontSize = 11.sp,
                fontWeight = FontWeight.Bold
            )
        }

        Button(
            onClick = onDone,
            modifier = Modifier.weight(1.2f),
            shape = RoundedCornerShape(4.dp),
            colors = ButtonDefaults.buttonColors(
                containerColor = theme.accent,
                contentColor = theme.canvas
            )
        ) {
            Text(
                text = "DONE",
                fontFamily = FontFamily.Monospace,
                fontSize = 12.sp,
                fontWeight = FontWeight.Black
            )
        }
    }
}

@Composable
private fun NoticeStepContent(
    title: String,
    message: String,
    onPickAnother: () -> Unit,
    onDismiss: () -> Unit
) {
    val theme = LocalNeonTheme.current

    Surface(
        modifier = Modifier.fillMaxWidth(),
        color = theme.surface,
        shape = RoundedCornerShape(6.dp),
        border = BorderStroke(1.dp, theme.hairline)
    ) {
        Column(modifier = Modifier.padding(16.dp)) {
            Row(
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(8.dp)
            ) {
                Icon(
                    imageVector = Icons.Default.Info,
                    contentDescription = null,
                    tint = theme.accent,
                    modifier = Modifier.size(20.dp)
                )
                Text(
                    text = title,
                    color = theme.ink,
                    fontSize = 14.sp,
                    fontFamily = FontFamily.Monospace,
                    fontWeight = FontWeight.Black
                )
            }
            Spacer(modifier = Modifier.height(8.dp))
            Text(
                text = message,
                color = theme.inkMuted,
                fontSize = 12.sp,
                lineHeight = 18.sp
            )
        }
    }

    Spacer(modifier = Modifier.height(16.dp))

    Row(
        modifier = Modifier.fillMaxWidth(),
        horizontalArrangement = Arrangement.spacedBy(10.dp)
    ) {
        OutlinedButton(
            onClick = onDismiss,
            modifier = Modifier.weight(1f),
            shape = RoundedCornerShape(4.dp),
            border = BorderStroke(1.dp, theme.hairline),
            colors = ButtonDefaults.outlinedButtonColors(contentColor = theme.inkMuted)
        ) {
            Text(
                text = "CLOSE",
                fontFamily = FontFamily.Monospace,
                fontSize = 12.sp,
                fontWeight = FontWeight.Bold
            )
        }

        Button(
            onClick = onPickAnother,
            modifier = Modifier.weight(1.3f),
            shape = RoundedCornerShape(4.dp),
            colors = ButtonDefaults.buttonColors(
                containerColor = theme.accent,
                contentColor = theme.canvas
            )
        ) {
            Text(
                text = "PICK ANOTHER CSV",
                fontFamily = FontFamily.Monospace,
                fontSize = 12.sp,
                fontWeight = FontWeight.Black
            )
        }
    }
}

@Composable
private fun RestPauseFidelityCallout() {
    val theme = LocalNeonTheme.current

    Surface(
        modifier = Modifier.fillMaxWidth(),
        color = theme.surfaceRaised,
        shape = RoundedCornerShape(6.dp),
        border = BorderStroke(1.dp, theme.hairline)
    ) {
        Row(
            modifier = Modifier.padding(12.dp),
            horizontalArrangement = Arrangement.spacedBy(8.dp),
            verticalAlignment = Alignment.Top
        ) {
            Icon(
                imageVector = Icons.Default.Info,
                contentDescription = null,
                tint = theme.inkMuted,
                modifier = Modifier.size(16.dp)
            )
            Text(
                text = "Heavy does not preserve rest-pause or cluster structure. Imported sets keep weight, reps, volume load, and estimated 1RM without inventing RPE/RIR or cluster indices.",
                color = theme.inkMuted,
                fontSize = 11.sp,
                lineHeight = 16.sp
            )
        }
    }
}

@Composable
private fun SummaryMetricCard(
    label: String,
    value: String,
    modifier: Modifier = Modifier
) {
    val theme = LocalNeonTheme.current

    Surface(
        modifier = modifier,
        color = theme.surface,
        shape = RoundedCornerShape(6.dp),
        border = BorderStroke(1.dp, theme.hairline)
    ) {
        Column(modifier = Modifier.padding(12.dp)) {
            Text(
                text = label,
                color = theme.inkMuted,
                fontSize = 9.sp,
                fontFamily = FontFamily.Monospace,
                fontWeight = FontWeight.Bold
            )
            Spacer(modifier = Modifier.height(4.dp))
            Text(
                text = value,
                color = theme.ink,
                fontSize = 14.sp,
                fontFamily = FontFamily.Monospace,
                fontWeight = FontWeight.Black,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis
            )
        }
    }
}

@Composable
private fun KeyValueLine(
    label: String,
    value: String
) {
    val theme = LocalNeonTheme.current

    Row(
        modifier = Modifier.fillMaxWidth(),
        horizontalArrangement = Arrangement.SpaceBetween,
        verticalAlignment = Alignment.CenterVertically
    ) {
        Text(
            text = label,
            color = theme.inkMuted,
            fontSize = 10.sp,
            fontFamily = FontFamily.Monospace,
            fontWeight = FontWeight.Bold
        )
        Text(
            text = value,
            color = theme.ink,
            fontSize = 12.sp,
            fontFamily = FontFamily.Monospace,
            fontWeight = FontWeight.Bold
        )
    }
}

@Composable
private fun ResolveTabChip(
    label: String,
    selected: Boolean,
    onClick: () -> Unit,
    modifier: Modifier = Modifier
) {
    val theme = LocalNeonTheme.current
    Box(
        modifier = modifier
            .background(
                if (selected) theme.accent else theme.surfaceRaised,
                RoundedCornerShape(4.dp)
            )
            .border(
                1.dp,
                if (selected) theme.accent else theme.hairline,
                RoundedCornerShape(4.dp)
            )
            .clickable(onClick = onClick)
            .padding(vertical = 7.dp),
        contentAlignment = Alignment.Center
    ) {
        Text(
            text = label,
            color = if (selected) theme.canvas else theme.inkMuted,
            fontSize = 10.sp,
            fontFamily = FontFamily.Monospace,
            fontWeight = FontWeight.Bold,
            maxLines = 1
        )
    }
}

@Composable
private fun SelectableChip(
    label: String,
    selected: Boolean,
    onClick: () -> Unit
) {
    val theme = LocalNeonTheme.current
    Box(
        modifier = Modifier
            .background(
                if (selected) theme.accent else theme.surfaceRaised,
                RoundedCornerShape(4.dp)
            )
            .border(
                1.dp,
                if (selected) theme.accent else theme.hairline,
                RoundedCornerShape(4.dp)
            )
            .clickable(onClick = onClick)
            .padding(horizontal = 10.dp, vertical = 6.dp)
    ) {
        Text(
            text = label,
            color = if (selected) theme.canvas else theme.ink,
            fontSize = 11.sp,
            fontFamily = FontFamily.Monospace,
            fontWeight = if (selected) FontWeight.Black else FontWeight.Medium
        )
    }
}

@Composable
fun HeavySourcePill(modifier: Modifier = Modifier) {
    val theme = LocalNeonTheme.current
    Box(
        modifier = modifier
            .background(theme.surfaceRaised, RoundedCornerShape(3.dp))
            .border(1.dp, theme.hairline, RoundedCornerShape(3.dp))
            .padding(horizontal = 5.dp, vertical = 1.dp)
    ) {
        Text(
            text = "HEAVY",
            color = theme.inkMuted,
            fontSize = 9.sp,
            fontFamily = FontFamily.Monospace,
            fontWeight = FontWeight.Bold
        )
    }
}

private fun formatDateRange(earliest: Instant?, latest: Instant?): String {
    if (earliest == null || latest == null) return "—"
    val zone = ZoneId.systemDefault()
    val startDate = earliest.atZone(zone).toLocalDate()
    val endDate = latest.atZone(zone).toLocalDate()
    val shortFmt = DateTimeFormatter.ofPattern("MMM d", Locale.US)
    val fullFmt = DateTimeFormatter.ofPattern("MMM d, yy", Locale.US)
    return when {
        startDate == endDate -> startDate.format(fullFmt)
        startDate.year == endDate.year -> "${startDate.format(shortFmt)} – ${endDate.format(fullFmt)}"
        else -> "${startDate.format(fullFmt)} – ${endDate.format(fullFmt)}"
    }
}

private fun formatSessionDateTime(instant: Instant): String {
    val fmt = DateTimeFormatter.ofPattern("MMM d, yyyy · HH:mm", Locale.US)
    return instant.atZone(ZoneId.systemDefault()).format(fmt).uppercase(Locale.US)
}

private fun formatCount(value: Int): String =
    NumberFormat.getIntegerInstance(Locale.US).format(value)

private fun formatVolumeLbs(volume: Float): String =
    NumberFormat.getIntegerInstance(Locale.US).format(volume.toLong())

private fun formatEnumLabel(raw: String): String =
    raw.lowercase(Locale.US)
        .split('_')
        .joinToString(" ") { part -> part.replaceFirstChar { it.uppercase(Locale.US) } }

// --- Previews across CYBER / STEVE / PILOT visual modes ---

private fun samplePreviewData(): HeavyImportPreview {
    val benchExercise = Exercise(
        id = "bench_barbell",
        name = "Barbell Bench Press",
        description = "",
        cues = emptyList(),
        muscleGroups = listOf("Chest"),
        equipment = listOf("barbell"),
        movementType = MovementType.COMPOUND_UPPER,
        familyId = "bench",
        familyName = "Bench Press",
        implement = Implement.BARBELL
    )
    val t1 = Instant.parse("2026-01-10T17:00:00Z")
    val t2 = Instant.parse("2026-01-12T17:00:00Z")
    val set1 = HeavySetCandidate(
        setIdempotencyKey = "heavy_set_1",
        setIndex = 0,
        setType = SetType.NORMAL,
        rawSetType = "normal",
        weightLbs = 225f,
        reps = 5,
        volumeLoad = 1125f,
        estimatedOneRepMax = 262.5f
    )
    val ex1 = HeavyExerciseCandidate(
        logIdempotencyKey = "heavy_log_1",
        order = 0,
        rawTitle = "Bench Press (Barbell)",
        normalizedTitle = "bench press barbell",
        sets = listOf(set1, set1, set1)
    )
    val s1 = HeavySessionCandidate(
        sessionIdempotencyKey = "heavy_sess_1",
        title = "Upper Push",
        startTime = t1,
        endTime = t1.plusSeconds(3200),
        durationSeconds = 3200,
        exercises = listOf(ex1)
    )
    val s2 = HeavySessionCandidate(
        sessionIdempotencyKey = "heavy_sess_2",
        title = "Upper Pull",
        startTime = t2,
        endTime = t2.plusSeconds(2800),
        durationSeconds = 2800,
        exercises = listOf(ex1)
    )
    val summary = HeavyParseSummary(
        earliestStartTime = t1,
        latestStartTime = t2,
        sessionCount = 2,
        exerciseCount = 2,
        uniqueExerciseTitles = listOf("Bench Press (Barbell)", "Viking Press"),
        uniqueExerciseCount = 2,
        totalSetCount = 6,
        workingVolumeLoad = 6750f,
        skippedRowCount = 0
    )
    val parseResult = HeavyParseResult(sessions = listOf(s1, s2), summary = summary)
    val overlapAnalysis = HeavyOverlapAnalysisResult(
        queryWindowStart = t1,
        queryWindowEnd = t2,
        summary = summary,
        nonOverlappingCandidates = listOf(s1),
        overlappingCandidates = listOf(
            OverlappingSessionCandidate(
                candidate = s2,
                existingSessions = listOf(
                    ExistingSessionSnapshot(
                        sessionId = "native_1",
                        date = t2.plusSeconds(900),
                        titleOrProtocol = "CYBERCRAPP",
                        exerciseCount = 4,
                        setCount = 12,
                        source = SessionSource.NATIVE
                    )
                ),
                matchReason = OverlapMatchReason.SAME_CALENDAR_DAY
            )
        )
    )
    return HeavyImportPreview(
        parseResult = parseResult,
        overlapAnalysis = overlapAnalysis,
        matchedExercises = listOf(
            ExerciseMatchResult(
                rawTitle = "Bench Press (Barbell)",
                normalizedTitle = "bench press barbell",
                status = ExerciseMatchStatus.AUTO_MATCHED,
                matchedExercise = benchExercise,
                confidence = 0.96f
            )
        ),
        unknownExercises = listOf(
            ExerciseMatchResult(
                rawTitle = "Viking Press",
                normalizedTitle = "viking press",
                status = ExerciseMatchStatus.UNKNOWN,
                matchedExercise = null,
                confidence = 0.4f,
                suggestions = listOf(ExerciseMatchCandidate(benchExercise, 0.4f))
            )
        ),
        catalog = listOf(benchExercise)
    )
}

@Composable
private fun ThemedImportPreviewWrapper(
    mode: VisualMode,
    uiState: HeavyImportUiState
) {
    val theme = when (mode) {
        VisualMode.CYBER -> NeonThemeData.cyber()
        VisualMode.STEVE -> NeonThemeData.steve()
        VisualMode.PILOT -> NeonThemeData.pilot()
    }
    CompositionLocalProvider(
        LocalNeonTheme provides theme,
        LocalVisualMode provides mode
    ) {
        HeavyImportSheetContent(
            uiState = uiState,
            onPickCsvFile = {},
            onDismiss = {},
            onProceedFromPreview = {},
            onOpenResolveUnknowns = {},
            onBackToPreview = {},
            onSetExerciseResolution = { _, _ -> },
            onClearExerciseResolution = {},
            onProceedFromUnknowns = {},
            onSelectOverlapResolution = {},
            onConfirmOverlapChoice = {}
        )
    }
}

@Preview(name = "Heavy Import Preview (CYBER)")
@Composable
private fun HeavyImportPreviewCyber() {
    ThemedImportPreviewWrapper(
        mode = VisualMode.CYBER,
        uiState = HeavyImportUiState(
            isSheetOpen = true,
            step = HeavyImportStep.PREVIEW,
            selectedFileName = "heavy_2026_export.csv",
            preview = samplePreviewData()
        )
    )
}

@Preview(name = "Heavy Import Preview (STEVE)")
@Composable
private fun HeavyImportPreviewSteve() {
    ThemedImportPreviewWrapper(
        mode = VisualMode.STEVE,
        uiState = HeavyImportUiState(
            isSheetOpen = true,
            step = HeavyImportStep.PREVIEW,
            selectedFileName = "heavy_2026_export.csv",
            preview = samplePreviewData()
        )
    )
}

@Preview(name = "Heavy Import Preview (PILOT)")
@Composable
private fun HeavyImportPreviewPilot() {
    ThemedImportPreviewWrapper(
        mode = VisualMode.PILOT,
        uiState = HeavyImportUiState(
            isSheetOpen = true,
            step = HeavyImportStep.PREVIEW,
            selectedFileName = "heavy_2026_export.csv",
            preview = samplePreviewData()
        )
    )
}

@Preview(name = "Heavy Overlap Confirmation (CYBER)")
@Composable
private fun HeavyOverlapConfirmCyber() {
    ThemedImportPreviewWrapper(
        mode = VisualMode.CYBER,
        uiState = HeavyImportUiState(
            isSheetOpen = true,
            step = HeavyImportStep.CONFIRM_OVERLAPS,
            selectedFileName = "heavy_2026_export.csv",
            preview = samplePreviewData(),
            selectedOverlapResolution = OverlapResolution.SKIP_OVERLAPS
        )
    )
}

@Preview(name = "Heavy Overlap Confirmation (STEVE)")
@Composable
private fun HeavyOverlapConfirmSteve() {
    ThemedImportPreviewWrapper(
        mode = VisualMode.STEVE,
        uiState = HeavyImportUiState(
            isSheetOpen = true,
            step = HeavyImportStep.CONFIRM_OVERLAPS,
            selectedFileName = "heavy_2026_export.csv",
            preview = samplePreviewData(),
            selectedOverlapResolution = OverlapResolution.SKIP_OVERLAPS
        )
    )
}

@Preview(name = "Heavy Overlap Confirmation (PILOT)")
@Composable
private fun HeavyOverlapConfirmPilot() {
    ThemedImportPreviewWrapper(
        mode = VisualMode.PILOT,
        uiState = HeavyImportUiState(
            isSheetOpen = true,
            step = HeavyImportStep.CONFIRM_OVERLAPS,
            selectedFileName = "heavy_2026_export.csv",
            preview = samplePreviewData(),
            selectedOverlapResolution = OverlapResolution.SKIP_OVERLAPS
        )
    )
}
