package com.neon.ascent.feature.workout.ui

import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.BasicTextField
import androidx.compose.foundation.text.KeyboardActions
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Check
import androidx.compose.material.icons.automirrored.filled.TrendingUp
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.focus.onFocusChanged
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.SolidColor
import androidx.compose.ui.platform.LocalSoftwareKeyboardController
import androidx.compose.ui.text.TextRange
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.text.input.TextFieldValue
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.neon.ascent.core.common.LocalNeonTheme
import com.neon.ascent.core.common.VisualMode
import com.neon.ascent.core.domain.workout.models.SetLog
import com.neon.ascent.core.domain.workout.models.SetType

import com.neon.ascent.feature.workout.ui.FieldEditor

@Composable
fun FocusClusterSetRow(
    sets: List<SetLog>,
    previousSets: List<SetLog>,
    previousWeight: Float? = null,
    previousReps: Int? = null,
    useCustomNumpad: Boolean = false,
    onUpdateWeight: (Float) -> Unit,
    onClick: () -> Unit,
    onSetLabelClick: (() -> Unit)? = null,
    onRegisterWeightEditor: ((FieldEditor) -> Unit)? = null,
    modifier: Modifier = Modifier
) {
    val theme = LocalNeonTheme.current
    val totalReps = sets.filter { it.isCompleted && it.type == SetType.REST_PAUSE }.sumOf { it.reps }
    val isCompleted = sets.filter { it.type == SetType.REST_PAUSE }.all { it.isCompleted } && sets.isNotEmpty()
    val weight = sets.firstOrNull()?.weight ?: 0f
    val goalReps = sets.firstOrNull()?.goalReps ?: ""
    val prevTotalReps = if (previousSets.isNotEmpty()) previousSets.sumOf { it.reps } else (previousReps ?: 0)
    val weightPlaceholder = previousWeight?.let { if (it % 1 == 0f) it.toInt().toString() else it.toString() } ?: "0"

    val weightValueStr = if (weight % 1 == 0f) weight.toInt().toString() else weight.toString()

    val primaryColor = MaterialTheme.colorScheme.primary
    val rpColor = if (theme.mode == VisualMode.STEVE) theme.ink else Color(0xFF00FFAA)

    val containerBg = if (isCompleted) {
        if (theme.mode == VisualMode.STEVE) Color(0xFF1B5E20).copy(alpha = 0.25f)
        else if (theme.mode == VisualMode.PILOT) theme.accent.copy(alpha = 0.25f)
        else Color(0xFF00FF9C).copy(alpha = 0.18f)
    } else theme.surfaceRaised

    val borderStroke = if (isCompleted) {
        BorderStroke(2.dp, if (theme.mode == VisualMode.STEVE) Color(0xFF4CD964) else if (theme.mode == VisualMode.PILOT) theme.accent else Color(0xFF00FF9C))
    } else {
        BorderStroke(1.dp, if (theme.mode == VisualMode.PILOT) theme.hairline else rpColor.copy(alpha = 0.4f))
    }

    Surface(
        modifier = modifier
            .fillMaxWidth()
            .clickable { onClick() },
        color = containerBg,
        shape = RoundedCornerShape(12.dp),
        border = borderStroke
    ) {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .padding(12.dp)
        ) {
            // Header Row
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically
            ) {
                Box(
                    modifier = Modifier
                        .clickable { onSetLabelClick?.invoke() ?: onClick() }
                        .background(rpColor.copy(alpha = 0.2f), RoundedCornerShape(6.dp))
                        .padding(horizontal = 10.dp, vertical = 4.dp)
                ) {
                    Text(
                        text = "REST-PAUSE",
                        color = rpColor,
                        fontSize = 12.sp,
                        fontWeight = FontWeight.Black,
                        fontFamily = FontFamily.Monospace
                    )
                }

                Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    if (goalReps.isNotEmpty()) {
                        Text(
                            text = "GOAL: $goalReps",
                            color = primaryColor,
                            fontSize = 12.sp,
                            fontWeight = FontWeight.Bold,
                            fontFamily = FontFamily.Monospace
                        )
                    }
                    val prevW = previousWeight ?: previousSets.firstOrNull()?.weight
                    val prevWeightStr = if (prevW != null && prevW > 0f) {
                        if (prevW % 1f == 0f) "${prevW.toInt()} lbs" else "$prevW lbs"
                    } else null
                    val prevSummary = when {
                        prevWeightStr != null && prevTotalReps > 0 -> "$prevWeightStr · $prevTotalReps total"
                        prevWeightStr != null -> prevWeightStr
                        prevTotalReps > 0 -> "$prevTotalReps total"
                        else -> "-"
                    }
                    Text(
                        text = "PREV: $prevSummary",
                        color = theme.inkMuted,
                        fontSize = 12.sp,
                        fontWeight = FontWeight.Bold,
                        fontFamily = FontFamily.Monospace
                    )
                }
            }

            Spacer(Modifier.height(10.dp))

            // Main Input & Action Row (Matches FocusSetLogRow)
            Row(
                modifier = Modifier.fillMaxWidth(),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(8.dp)
            ) {
                val isAutoInc = sets.any { it.isAutoIncremented }
                val autoIncReason = sets.firstOrNull { it.isAutoIncremented }?.autoIncrementReason

                // Weight Large Input Box
                ClusterWeightValueBox(
                    value = weightValueStr,
                    label = "LBS",
                    placeholder = weightPlaceholder,
                    readOnly = useCustomNumpad,
                    isAutoIncremented = isAutoInc,
                    autoIncrementReason = autoIncReason,
                    onValueChange = { str ->
                        if (str.isEmpty()) onUpdateWeight(0f)
                        else str.toFloatOrNull()?.let { w -> onUpdateWeight(w) }
                    },
                    onImeAction = { onClick() },
                    onRegisterEditor = onRegisterWeightEditor,
                    modifier = Modifier.weight(1f)
                )

                // Total Reps Large Touch Box (Clicking opens ClusterLoggingDialog!)
                Box(
                    modifier = Modifier
                        .weight(1f)
                        .height(56.dp)
                        .background(rpColor.copy(alpha = 0.12f), RoundedCornerShape(8.dp))
                        .border(1.dp, rpColor.copy(alpha = 0.5f), RoundedCornerShape(8.dp))
                        .clickable { onClick() }
                        .padding(horizontal = 8.dp, vertical = 4.dp),
                    contentAlignment = Alignment.Center
                ) {
                    Text(
                        text = "TOTAL REPS",
                        color = rpColor,
                        fontSize = 9.sp,
                        fontWeight = FontWeight.Black,
                        fontFamily = FontFamily.Monospace,
                        modifier = Modifier.align(Alignment.TopStart)
                    )

                    Text(
                        text = if (totalReps > 0) "$totalReps" else "-",
                        color = rpColor,
                        fontSize = 26.sp,
                        fontWeight = FontWeight.Black,
                        fontFamily = FontFamily.Monospace,
                        textAlign = TextAlign.Center
                    )
                }

                // Giant Action / Check Button (56dp x 56dp)
                val checkBg = if (isCompleted) {
                    if (theme.mode == VisualMode.STEVE) Color(0xFF4CD964) else if (theme.mode == VisualMode.PILOT) theme.accent else Color(0xFF00FF9C)
                } else if (theme.mode == VisualMode.PILOT) theme.accent.copy(alpha = 0.2f) else rpColor.copy(alpha = 0.2f)

                Box(
                    modifier = Modifier
                        .size(56.dp)
                        .background(checkBg, RoundedCornerShape(10.dp))
                        .border(
                            1.dp,
                            if (isCompleted) Color.Transparent else rpColor,
                            RoundedCornerShape(10.dp)
                        )
                        .clickable { onClick() },
                    contentAlignment = Alignment.Center
                ) {
                    Icon(
                        Icons.Default.Check,
                        contentDescription = "Log Rest Pause",
                        tint = if (isCompleted) Color.Black else rpColor,
                        modifier = Modifier.size(28.dp)
                    )
                }
            }
        }
    }
}

@Composable
private fun ClusterWeightValueBox(
    value: String,
    label: String,
    placeholder: String,
    readOnly: Boolean = false,
    isAutoIncremented: Boolean = false,
    autoIncrementReason: String? = null,
    onValueChange: (String) -> Unit,
    onImeAction: () -> Unit,
    onRegisterEditor: ((FieldEditor) -> Unit)? = null,
    modifier: Modifier = Modifier
) {
    val theme = LocalNeonTheme.current
    val keyboardController = LocalSoftwareKeyboardController.current
    val focusRequester = remember { androidx.compose.ui.focus.FocusRequester() }
    var isFocused by remember { mutableStateOf(false) }
    var showInfoDialog by remember { mutableStateOf(false) }

    val rawText = if (value == "0" || value == "0.0") "" else value
    var textFieldValue by remember { mutableStateOf(TextFieldValue(rawText)) }

    LaunchedEffect(value) {
        if (!isFocused) {
            val fresh = if (value == "0" || value == "0.0") "" else value
            textFieldValue = TextFieldValue(text = fresh, selection = TextRange(fresh.length))
        }
    }

    val primaryColor = MaterialTheme.colorScheme.primary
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
            .height(56.dp)
            .background(
                if (isFocused) primaryColor.copy(alpha = 0.12f) else theme.surface,
                RoundedCornerShape(8.dp)
            )
            .border(
                width = if (isFocused) 2.dp else 1.dp,
                color = if (isAutoIncremented) autoIncrementColor else if (isFocused) primaryColor else theme.hairline,
                shape = RoundedCornerShape(8.dp)
            )
            .clickable { focusRequester.requestFocus() }
            .padding(horizontal = 8.dp, vertical = 4.dp),
        contentAlignment = Alignment.Center
    ) {
        Text(
            text = label,
            color = if (isAutoIncremented) autoIncrementColor else if (isFocused) primaryColor else theme.inkMuted,
            fontSize = 9.sp,
            fontWeight = FontWeight.Black,
            fontFamily = FontFamily.Monospace,
            modifier = Modifier.align(Alignment.TopStart)
        )

        if (isAutoIncremented) {
            Icon(
                imageVector = Icons.AutoMirrored.Filled.TrendingUp,
                contentDescription = "Auto Incremented",
                tint = autoIncrementColor,
                modifier = Modifier
                    .size(16.dp)
                    .align(Alignment.TopEnd)
                    .clickable { showInfoDialog = true }
            )
        }

        if (textFieldValue.text.isEmpty()) {
            Text(
                text = placeholder,
                color = theme.inkMuted.copy(alpha = 0.4f),
                fontSize = 24.sp,
                fontWeight = FontWeight.Bold,
                fontFamily = FontFamily.Monospace,
                textAlign = TextAlign.Center
            )
        }

        BasicTextField(
            value = textFieldValue,
            readOnly = readOnly,
            onValueChange = { newTfv ->
                val str = newTfv.text
                val isValid = str.isEmpty() || str.toDoubleOrNull() != null || str == "." || str == ","
                if (isValid) {
                    textFieldValue = newTfv
                    onValueChange(str)
                }
            },
            textStyle = TextStyle(
                color = if (isAutoIncremented) autoIncrementColor else MaterialTheme.colorScheme.onSurface,
                fontSize = 26.sp,
                fontWeight = FontWeight.Black,
                fontFamily = FontFamily.Monospace,
                textAlign = TextAlign.Center
            ),
            keyboardOptions = KeyboardOptions(
                keyboardType = KeyboardType.Decimal,
                autoCorrectEnabled = false,
                imeAction = ImeAction.Next
            ),
            keyboardActions = KeyboardActions(
                onNext = { onImeAction() }
            ),
            cursorBrush = SolidColor(primaryColor),
            singleLine = true,
            modifier = Modifier
                .fillMaxWidth()
                .focusRequester(focusRequester)
                .onFocusChanged { focusState ->
                    val wasFocused = isFocused
                    isFocused = focusState.isFocused
                    if (wasFocused != focusState.isFocused) {
                        if (focusState.isFocused) {
                            if (readOnly) {
                                keyboardController?.hide()
                            }
                            textFieldValue = textFieldValue.copy(
                                selection = TextRange(0, textFieldValue.text.length)
                            )
                            onRegisterEditor?.invoke(
                                FieldEditor(
                                    getValue = { textFieldValue.text },
                                    onValueChange = { newStr ->
                                        textFieldValue = TextFieldValue(text = newStr, selection = TextRange(newStr.length))
                                        val isValid = newStr.isEmpty() || newStr.toDoubleOrNull() != null || newStr == "." || newStr == ","
                                        if (isValid) {
                                            onValueChange(newStr)
                                        }
                                    },
                                    onComplete = { onImeAction() }
                                )
                            )
                        }
                    }
                }
        )
    }
}
