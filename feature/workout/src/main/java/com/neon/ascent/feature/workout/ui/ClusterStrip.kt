package com.neon.ascent.feature.workout.ui

import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Check
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.neon.ascent.core.common.LocalNeonTheme
import com.neon.ascent.core.common.VisualMode
import com.neon.ascent.core.domain.workout.models.SetLog
import com.neon.ascent.core.domain.workout.models.SetType

@Composable
fun ClusterSetRow(
    sets: List<SetLog>,
    previousSets: List<SetLog>,
    previousWeight: Float? = null,
    previousReps: Int? = null,
    zoomLevel: Float = 1.0f,
    onUpdateWeight: (Float) -> Unit,
    onUpdateGoal: (String) -> Unit,
    onClick: () -> Unit,
    onSetLabelClick: (() -> Unit)? = null
) {
    val theme = LocalNeonTheme.current
    val totalReps = sets.filter { it.isCompleted && it.type == SetType.REST_PAUSE }.sumOf { it.reps }
    val isCompleted = sets.filter { it.type == SetType.REST_PAUSE }.all { it.isCompleted } && sets.isNotEmpty()
    val weight = sets.firstOrNull()?.weight ?: 0f
    val goalReps = sets.firstOrNull()?.goalReps ?: ""
    val prevTotalReps = if (previousSets.isNotEmpty()) previousSets.sumOf { it.reps } else (previousReps ?: 0)
    val weightPlaceholder = previousWeight?.let { if (it % 1 == 0f) it.toInt().toString() else it.toString() } ?: "0"

    val rowGreenHighlight = if (theme.mode == VisualMode.STEVE) {
        Color(0xFF4CD964).copy(alpha = 0.32f)
    } else if (theme.mode == VisualMode.PILOT) {
        theme.accent.copy(alpha = 0.32f)
    } else {
        Color(0xFF00FF9C).copy(alpha = 0.28f)
    }
    val defaultBackgroundColor = if (theme.mode == VisualMode.STEVE || theme.mode == VisualMode.PILOT) theme.surfaceRaised.copy(alpha = 0.5f) else Color(0xFF00FFAA).copy(alpha = 0.05f)
    val rowBackgroundColor = if (isCompleted) rowGreenHighlight else defaultBackgroundColor
    val completedBorder = if (isCompleted) {
        if (theme.mode == VisualMode.STEVE) {
            BorderStroke(1.dp, Color(0xFF4CD964).copy(alpha = 0.8f))
        } else if (theme.mode == VisualMode.PILOT) {
            BorderStroke(1.dp, theme.accent.copy(alpha = 0.8f))
        } else {
            BorderStroke(1.dp, Color(0xFF00FF9C).copy(alpha = 0.7f))
        }
    } else null

    Column(
        modifier = Modifier
            .fillMaxWidth()
            .then(
                if (completedBorder != null) Modifier.border(completedBorder, RoundedCornerShape(4.dp))
                else Modifier
            )
            .background(rowBackgroundColor, RoundedCornerShape(4.dp))
            .padding(vertical = 4.dp, horizontal = 4.dp)
    ) {
        Row(
            modifier = Modifier.fillMaxWidth(),
            verticalAlignment = Alignment.CenterVertically
        ) {
            // Label (Clickable area)
            Box(
                modifier = Modifier
                    .weight(1f)
                    .clickable { onSetLabelClick?.invoke() ?: onClick() }
                    .padding(vertical = 4.dp)
            ) {
                Text(
                    "RP",
                    color = if (isCompleted) (if (theme.mode == VisualMode.STEVE) Color(0xFF1B5E20) else if (theme.mode == VisualMode.PILOT) theme.accent else Color(0xFF00FF9C)) else if (theme.mode == VisualMode.STEVE || theme.mode == VisualMode.PILOT) theme.ink else Color(0xFF00FFAA),
                    fontWeight = FontWeight.Black,
                    fontSize = 16.sp
                )
            }

            // Goal Input (Standard)
            if (zoomLevel < 1.5f) {
                EditableValueBox(
                    value = goalReps,
                    onValueChange = { onUpdateGoal(it) },
                    modifier = Modifier.weight(1.5f),
                    keyboardType = KeyboardType.Text
                )
            }

            // Previous (Standard area)
            if (zoomLevel < 1.5f) {
                Box(
                    modifier = Modifier
                        .weight(2f)
                        .clickable { onClick() }
                        .padding(vertical = 4.dp)
                ) {
                    Column {
                        val prevW = previousWeight ?: previousSets.firstOrNull()?.weight
                        val prevWeightStr = if (prevW != null && prevW > 0f) {
                            if (prevW % 1f == 0f) "${prevW.toInt()} lbs" else "$prevW lbs"
                        } else null
                        val prevText = when {
                            prevWeightStr != null && prevTotalReps > 0 -> "$prevWeightStr · $prevTotalReps total"
                            prevWeightStr != null -> prevWeightStr
                            prevTotalReps > 0 -> "${prevTotalReps} total"
                            else -> "-"
                        }
                        Text(
                            prevText,
                            color = theme.inkMuted,
                            fontSize = 12.sp
                        )
                        
                        val partials = sets.find { it.type == SetType.PARTIAL }
                        val stretch = sets.find { it.type == SetType.STRETCH }
                        
                        if (partials != null || stretch != null) {
                            Row(verticalAlignment = Alignment.CenterVertically, modifier = Modifier.padding(top = 2.dp)) {
                                if (partials != null) {
                                    Text("P:${partials.reps}", color = MaterialTheme.colorScheme.primary, fontSize = 10.sp, fontWeight = FontWeight.Bold)
                                    if (stretch != null) Spacer(Modifier.width(6.dp))
                                }
                                if (stretch != null) {
val stretchColor = if (theme.mode == VisualMode.STEVE) theme.ink else Color(0xFFFF006E)
                                    Text("S:${stretch.reps}s", color = stretchColor, fontSize = 10.sp, fontWeight = FontWeight.Bold)
                                }
                            }
                        }
                    }
                }
            }

            val isAutoInc = sets.any { it.isAutoIncremented }
            val autoIncReason = sets.firstOrNull { it.isAutoIncremented }?.autoIncrementReason

            // Weight Input
            EditableValueBox(
                value = if (weight % 1 == 0f) weight.toInt().toString() else weight.toString(),
                onValueChange = { it.toFloatOrNull()?.let { w -> onUpdateWeight(w) } },
                placeholder = weightPlaceholder,
                isAutoIncremented = isAutoInc,
                autoIncrementReason = autoIncReason,
                modifier = Modifier.weight(1.5f),
                keyboardType = KeyboardType.Decimal
            )

            // Total Reps (Clickable area)
            Box(
                modifier = Modifier
                    .weight(1.5f)
                    .clickable { onClick() }
                    .padding(vertical = 4.dp),
                contentAlignment = Alignment.Center
            ) {
val totalRepsColor = if (theme.mode == VisualMode.STEVE) theme.ink else Color(0xFF00FFAA)
                Text(
                    if (totalReps > 0) totalReps.toString() else "-",
                    color = totalRepsColor,
                    fontSize = 16.sp,
                    fontWeight = FontWeight.Bold,
                    textAlign = TextAlign.Center
                )
            }

            // Completion Check (Clickable area)
            val checkBgColor = if (isCompleted) {
                if (theme.mode == VisualMode.STEVE) Color(0xFF4CD964) else if (theme.mode == VisualMode.PILOT) theme.accent else Color(0xFF00FF9C)
            } else theme.inkMuted.copy(alpha = 0.5f)

            Box(
                modifier = Modifier
                    .size(24.dp)
                    .background(
                        checkBgColor,
                        RoundedCornerShape(4.dp)
                    )
                    .clickable { onClick() },
                contentAlignment = Alignment.Center
            ) {
                if (isCompleted) {
                    Icon(Icons.Default.Check, contentDescription = null, tint = Color.Black, modifier = Modifier.size(16.dp))
                }
            }
        }

        // Sub-row for Stacked Data (Zoom >= 1.5f)
        if (zoomLevel >= 1.5f) {
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(start = 32.dp, top = 2.dp, end = 32.dp),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically
            ) {
                Text(
                    "GOAL: $goalReps", 
                    color = theme.inkMuted, 
                    fontSize = 10.sp, 
                    fontWeight = FontWeight.Bold,
                    modifier = Modifier.weight(1f)
                )
                
                Row(modifier = Modifier.weight(1f), horizontalArrangement = Arrangement.End) {
                    Text(
                        "PREV: $prevTotalReps", 
                        color = theme.inkMuted, 
                        fontSize = 10.sp, 
                        fontWeight = FontWeight.Bold
                    )
                    
                    val partials = sets.find { it.type == SetType.PARTIAL }
                    val stretch = sets.find { it.type == SetType.STRETCH }
                    if (partials != null || stretch != null) {
                        Spacer(Modifier.width(8.dp))
                        if (partials != null) {
                            Text("P:${partials.reps}", color = MaterialTheme.colorScheme.primary, fontSize = 10.sp, fontWeight = FontWeight.Bold)
                            if (stretch != null) Spacer(Modifier.width(4.dp))
                        }
                        if (stretch != null) {
                            Text("S:${stretch.reps}s", color = Color(0xFFFF006E), fontSize = 10.sp, fontWeight = FontWeight.Bold)
                        }
                    }
                }
            }
        }
    }
}
