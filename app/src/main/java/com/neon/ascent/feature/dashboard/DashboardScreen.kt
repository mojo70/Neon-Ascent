package com.neon.ascent.feature.dashboard

import androidx.compose.animation.*
import androidx.compose.animation.animateColorAsState
import androidx.compose.animation.core.*
import androidx.compose.foundation.*
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.interaction.collectIsPressedAsState
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.*
import androidx.compose.material.icons.filled.*
import androidx.compose.material.icons.outlined.CheckBoxOutlineBlank
import androidx.compose.material.icons.outlined.FavoriteBorder
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.alpha
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.clipToBounds
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.*
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.drawscope.rotate
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.foundation.shape.GenericShape
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontStyle
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.compose.foundation.text.BasicTextField
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.graphics.SolidColor
import androidx.hilt.navigation.compose.hiltViewModel
import com.neon.ascent.feature.settings.SettingsViewModel
import com.neon.ascent.feature.health.ui.HealthViewModel
import com.neon.ascent.feature.glucose.ui.components.DeckGlucoseSection
import com.neon.ascent.feature.biohacking.BiohackingViewModel
import com.neon.ascent.ui.components.ChargeInspectSheet
import com.neon.ascent.core.common.*
import com.neon.ascent.core.domain.character.models.UserCharacter
import com.neon.ascent.feature.health.domain.uplink.LiveBiometrics
import com.neon.ascent.core.domain.goals.models.*
import com.neon.ascent.core.domain.notifications.brief.DirectiveClauseResolver
import com.neon.ascent.core.domain.notifications.brief.GlucoseClauseResolver
import com.neon.ascent.core.domain.notifications.models.BriefGlucoseClause
import com.neon.ascent.core.domain.notifications.models.GlucoseClauseTrigger
import com.neon.ascent.feature.goals.ui.ascension.QuickTaskBottomSheet
import com.neon.ascent.core.common.CelebrationOverlay
import com.neon.ascent.ui.*
import com.neon.ascent.core.common.*
import com.neon.ascent.core.common.VisualMode
import java.time.LocalDateTime
import java.time.LocalDate
import java.time.LocalTime
import java.time.ZoneId
import java.time.format.DateTimeFormatter
import java.util.Locale

private fun formatNotificationTime(timeWindow: String?): String {
    if (timeWindow.isNullOrBlank()) return "AM"
    return try {
        val time = LocalTime.parse(timeWindow)
        val amPm = if (time.hour >= 12) "PM" else "AM"
        val displayHour = if (time.hour % 12 == 0) 12 else time.hour % 12
        String.format(Locale.US, "%d:%02d %s", displayHour, time.minute, amPm)
    } catch (_: Exception) {
        timeWindow
    }
}


@Composable
fun CyberCutFrame(
    modifier: Modifier = Modifier,
    borderColor: Color? = null,
    backgroundColor: Color? = null,
    content: @Composable () -> Unit
) {
    val theme = LocalNeonTheme.current
    val isSteve = theme.mode == VisualMode.STEVE
    val finalBorder = borderColor ?: theme.hairline
    val finalBg = backgroundColor ?: if (isSteve) theme.surface else theme.overlay

    Box(
        modifier = modifier
            .background(finalBg, CyberCutShape)
            .border(1.dp, finalBorder, CyberCutShape)
            .padding(16.dp)
    ) {
        content()
    }
}


@Composable
fun SlimChromeHeader(
    character: UserCharacter?,
    identity: OperatorIdentity,
    weatherState: WeatherState,
    liveMetrics: LiveBiometrics?,
    currentTime: LocalDateTime,
    onAvatarClick: () -> Unit,
    onSettingsClick: () -> Unit,
    systemColor: Color
) {
    val theme = LocalNeonTheme.current
    val accentColor = if (theme.mode == VisualMode.STEVE) theme.secondary else if (theme.mode == VisualMode.PILOT) theme.accent else Color(0xFFFF006E)

    Row(
        modifier = Modifier
            .fillMaxWidth()
            .padding(bottom = 12.dp),
        horizontalArrangement = Arrangement.SpaceBetween,
        verticalAlignment = Alignment.Top
    ) {
        // Left Section: Avatar and Info
        Row(
            modifier = Modifier.weight(1f),
            verticalAlignment = Alignment.CenterVertically
        ) {
            // Bracketed Avatar
            Box(
                modifier = Modifier
                    .size(56.dp)
                    .clickable { onAvatarClick() }
            ) {
                HudBracket(Modifier.align(Alignment.TopStart), theme.ink)
                HudBracket(Modifier.align(Alignment.TopEnd), theme.ink, rotate = 90f)
                HudBracket(Modifier.align(Alignment.BottomStart), theme.ink, rotate = 270f)
                HudBracket(Modifier.align(Alignment.BottomEnd), theme.ink, rotate = 180f)
                
                AvatarImage(
                    character = character,
                    modifier = Modifier.fillMaxSize().padding(6.dp),
                    contentScale = ContentScale.Crop
                )
            }
            
            Spacer(Modifier.width(16.dp))
            
            Column {
                Text(
                    text = "RUNNER // ${character?.netrunnerName?.uppercase() ?: "UNKNOWN"}",
                    color = theme.ink,
                    fontSize = 14.sp,
                    fontFamily = FontFamily.Monospace,
                    fontWeight = FontWeight.Bold,
                    letterSpacing = 1.sp,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis
                )
                Text(
                    text = "RANK_0${character?.level ?: 1}",
                    color = accentColor,
                    fontSize = 12.sp,
                    fontFamily = FontFamily.Monospace,
                    fontWeight = FontWeight.Bold
                )
            }
        }

        Spacer(Modifier.width(8.dp))

        // Right: Status Cluster
        Row(
            verticalAlignment = Alignment.Top,
            horizontalArrangement = Arrangement.End
        ) {
            Column(horizontalAlignment = Alignment.End) {
                Text(
                    text = currentTime.format(DateTimeFormatter.ofPattern("HH:mm:ss")),
                    color = systemColor,
                    fontSize = 15.sp,
                    fontFamily = FontFamily.Monospace,
                    fontWeight = FontWeight.Bold
                )
                Row(verticalAlignment = Alignment.CenterVertically) {
                    Text(
                        text = "${weatherState.temperature}°",
                        color = theme.inkMuted,
                        fontSize = 13.sp,
                        fontFamily = FontFamily.Monospace
                    )
                    if (liveMetrics?.heartRate != null && liveMetrics.heartRate!! > 0) {
                        Spacer(Modifier.width(8.dp))
                        Icon(
                            Icons.Outlined.FavoriteBorder,
                            contentDescription = null,
                            tint = accentColor,
                            modifier = Modifier.size(12.dp)
                        )
                    }
                }
            }

            Spacer(Modifier.width(12.dp))
            
            IconButton(
                onClick = onSettingsClick,
                modifier = Modifier.size(28.dp).padding(top = 2.dp)
            ) {
                Icon(
                    imageVector = Icons.Default.Adjust,
                    contentDescription = "JACK IN",
                    tint = accentColor,
                    modifier = Modifier.size(22.dp)
                )
            }
        }
    }
}


@Composable
fun HudBracket(modifier: Modifier = Modifier, color: Color, rotate: Float = 0f) {
    Canvas(modifier = modifier.size(8.dp).graphicsLayer { rotationZ = rotate }) {
        drawLine(color, Offset(0f, 0f), Offset(size.width, 0f), 2.dp.toPx())
        drawLine(color, Offset(0f, 0f), Offset(0f, size.height), 2.dp.toPx())
    }
}

internal val CyberBriefNoDataInk = Color(0xFF8AA1AE)

internal fun glucoseClauseColor(
    trigger: GlucoseClauseTrigger,
    theme: NeonThemeData,
): Color = when (theme.mode) {
    VisualMode.STEVE -> when (trigger) {
        GlucoseClauseTrigger.URGENT_LOW,
        GlucoseClauseTrigger.LOW,
        GlucoseClauseTrigger.HIGH -> theme.accentDanger
        GlucoseClauseTrigger.RAPID_FALL,
        GlucoseClauseTrigger.RAPID_RISE -> theme.ink
        GlucoseClauseTrigger.NO_DATA -> theme.inkMuted
    }
    VisualMode.PILOT -> when (trigger) {
        GlucoseClauseTrigger.URGENT_LOW,
        GlucoseClauseTrigger.LOW,
        GlucoseClauseTrigger.HIGH -> theme.ink
        GlucoseClauseTrigger.RAPID_FALL,
        GlucoseClauseTrigger.RAPID_RISE -> theme.accent
        GlucoseClauseTrigger.NO_DATA -> theme.inkMuted
    }
    VisualMode.CYBER -> when (trigger) {
        GlucoseClauseTrigger.URGENT_LOW,
        GlucoseClauseTrigger.LOW,
        GlucoseClauseTrigger.HIGH -> NeonRed
        GlucoseClauseTrigger.RAPID_FALL,
        GlucoseClauseTrigger.RAPID_RISE -> NeonYellow
        GlucoseClauseTrigger.NO_DATA -> CyberBriefNoDataInk
    }
}

@Composable
fun NeuralBriefCard(
    insight: String,
    neuralLoad: Float,
    primaryActionTask: AscensionTask?,
    onActionClick: (String) -> Unit,
    onWorkoutClick: (String) -> Unit,
    systemColor: Color,
    briefActive: Boolean = false,
    namedDirective: AscensionDirective? = null,
    namedDirectiveDaysLeft: Long? = null,
    onDirectiveClick: ((String) -> Unit)? = null,
    glucoseClause: BriefGlucoseClause? = null,
    stripPersistedGlucoseLines: Boolean = false,
    showAltarNudge: Boolean = false,
    onAltarClick: (() -> Unit)? = null,
    onDismissAltarNudge: (() -> Unit)? = null,
    onChargeClick: (() -> Unit)? = null
) {
    val theme = LocalNeonTheme.current
    val isWorkout = primaryActionTask?.tags?.any { 
        it.contains("workout", ignoreCase = true) || it.contains("lift", ignoreCase = true) 
    } == true
    val displayInsight = remember(insight, stripPersistedGlucoseLines) {
        if (stripPersistedGlucoseLines) {
            GlucoseClauseResolver.stripGlucoseClauseLines(insight)
        } else {
            insight
        }
    }
    
    CyberCutFrame(
        modifier = Modifier.fillMaxWidth()
    ) {
        Column {
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.Top
            ) {
                Column(modifier = Modifier.weight(1f)) {
                    Text(
                        text = "TODAY'S INTELLIGENCE // NEURAL_BRIEF /",
                        color = if (theme.mode == VisualMode.STEVE) theme.ink else if (theme.mode == VisualMode.PILOT) theme.accent else Color(0xFF00CCFF),
                        fontSize = 11.sp,
                        fontFamily = FontFamily.Monospace,
                        fontWeight = FontWeight.Bold,
                        modifier = Modifier.padding(bottom = 14.dp)
                    )
                    Text(
                        text = displayInsight.ifBlank { "Pulse sends after wake + 20m." },
                        color = theme.ink.copy(alpha = 0.8f),
                        fontSize = 14.sp,
                        fontFamily = FontFamily.Monospace,
                        fontStyle = FontStyle.Italic,
                        lineHeight = 18.sp
                    )
                    if (glucoseClause != null) {
                        val clauseColor = glucoseClauseColor(glucoseClause.trigger, theme)
                        val clauseWeight = when (glucoseClause.trigger) {
                            GlucoseClauseTrigger.URGENT_LOW,
                            GlucoseClauseTrigger.LOW,
                            GlucoseClauseTrigger.HIGH -> FontWeight.Bold
                            GlucoseClauseTrigger.RAPID_FALL,
                            GlucoseClauseTrigger.RAPID_RISE -> FontWeight.SemiBold
                            GlucoseClauseTrigger.NO_DATA -> FontWeight.Medium
                        }
                        Spacer(Modifier.height(8.dp))
                        Text(
                            text = glucoseClause.cardClauseText,
                            color = clauseColor,
                            fontSize = 12.sp,
                            fontFamily = FontFamily.Monospace,
                            fontWeight = clauseWeight,
                            lineHeight = 16.sp
                        )
                    }
                    if (namedDirective != null && namedDirectiveDaysLeft != null) {
                        Spacer(Modifier.height(10.dp))
                        Surface(
                            color = systemColor.copy(alpha = 0.12f),
                            shape = CyberCutShape,
                            border = BorderStroke(1.dp, systemColor.copy(alpha = 0.4f)),
                            modifier = Modifier.clickable {
                                onDirectiveClick?.invoke(namedDirective.id)
                            }
                        ) {
                            Row(
                                modifier = Modifier.padding(horizontal = 10.dp, vertical = 6.dp),
                                verticalAlignment = Alignment.CenterVertically
                            ) {
                                val token = namedDirective.priorityTier?.let { "[${it.name}] " } ?: ""
                                Text(
                                    text = "⚡ TODAY'S DIRECTIVE // $token${namedDirective.title.uppercase().take(22)} — ${namedDirectiveDaysLeft}d left",
                                    color = systemColor,
                                    fontSize = 11.sp,
                                    fontFamily = FontFamily.Monospace,
                                    fontWeight = FontWeight.Bold
                                )
                            }
                        }
                    }

                    if (showAltarNudge && onAltarClick != null) {
                        Spacer(Modifier.height(8.dp))
                        Row(
                            modifier = Modifier
                                .fillMaxWidth()
                                .background(Color.White.copy(alpha = 0.04f), RoundedCornerShape(4.dp))
                                .border(1.dp, systemColor.copy(alpha = 0.3f), RoundedCornerShape(4.dp))
                                .padding(horizontal = 8.dp, vertical = 5.dp),
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.SpaceBetween
                        ) {
                            Row(
                                modifier = Modifier
                                    .weight(1f)
                                    .clickable { onAltarClick() },
                                verticalAlignment = Alignment.CenterVertically
                            ) {
                                Text(
                                    text = "🕯 Short sit available // Altar open",
                                    color = systemColor,
                                    fontSize = 10.5.sp,
                                    fontFamily = FontFamily.Monospace,
                                    fontWeight = FontWeight.SemiBold
                                )
                            }
                            if (onDismissAltarNudge != null) {
                                Icon(
                                    imageVector = Icons.Default.Close,
                                    contentDescription = "Dismiss Nudge",
                                    tint = theme.ink.copy(alpha = 0.5f),
                                    modifier = Modifier
                                        .size(14.dp)
                                        .clickable { onDismissAltarNudge() }
                                )
                            }
                        }
                    }
                }
                
                Box(
                    contentAlignment = Alignment.Center,
                    modifier = Modifier
                        .padding(start = 16.dp)
                        .clickable { onChargeClick?.invoke() }
                ) {
                    Canvas(modifier = Modifier.size(80.dp)) {
                        drawArc(
                            color = theme.ink.copy(alpha = 0.1f),
                            startAngle = 0f,
                            sweepAngle = 360f,
                            useCenter = false,
                            style = Stroke(width = 4.dp.toPx())
                        )
                        drawArc(
                            color = systemColor,
                            startAngle = -90f,
                            sweepAngle = neuralLoad * 360f,
                            useCenter = false,
                            style = Stroke(width = 4.dp.toPx(), cap = StrokeCap.Round)
                        )
                    }
                    Column(horizontalAlignment = Alignment.CenterHorizontally) {
                        Text(
                            "${(neuralLoad * 100).toInt()}%",
                            color = theme.ink,
                            fontSize = 15.sp,
                            fontFamily = FontFamily.Monospace,
                            fontWeight = FontWeight.Bold
                        )
                        Text(
                            "CHARGE",
                            color = theme.ink.copy(alpha = 0.6f),
                            fontSize = 8.sp,
                            fontFamily = FontFamily.Monospace,
                            fontWeight = FontWeight.Bold
                        )
                    }
                }
            }
            
            if (primaryActionTask != null) {
                Spacer(Modifier.height(24.dp))
                val targetTime = primaryActionTask.timeWindows.firstOrNull()
                val notifTag = if (targetTime != null) " • NOTIF @ ${formatNotificationTime(targetTime)}" else ""
                val buttonText = if (isWorkout) {
                    "LOG WORKOUT // ${primaryActionTask.title.uppercase()}$notifTag"
                } else {
                    "COMPLETE PULSE // ${primaryActionTask.title.uppercase()}$notifTag"
                }
                
                Box(
                    modifier = Modifier
                        .fillMaxWidth()
                        .heightIn(min = 52.dp)
                        .border(1.dp, systemColor, CyberCutShape)
                        .clickable { 
                            if (isWorkout) onWorkoutClick(primaryActionTask.id)
                            else onActionClick(primaryActionTask.id) 
                        }
                        .padding(horizontal = 16.dp, vertical = 8.dp),
                    contentAlignment = Alignment.Center
                ) {
                    Text(
                        text = buttonText,
                        color = systemColor,
                        fontSize = 12.sp,
                        fontFamily = FontFamily.Monospace,
                        fontWeight = FontWeight.Bold,
                        letterSpacing = 1.1.sp,
                        textAlign = TextAlign.Center
                    )
                }
            } else if (briefActive) {
                Spacer(Modifier.height(24.dp))
                Box(
                    modifier = Modifier
                        .fillMaxWidth()
                        .heightIn(min = 52.dp)
                        .border(1.dp, systemColor, CyberCutShape)
                        .clickable { onActionClick("DASHBOARD") }
                        .padding(horizontal = 16.dp, vertical = 8.dp),
                    contentAlignment = Alignment.Center
                ) {
                    Text(
                        text = "TRAINING_COMPLETE // RECOVERY ACTIVE",
                        color = systemColor,
                        fontSize = 13.sp,
                        fontFamily = FontFamily.Monospace,
                        fontWeight = FontWeight.Bold,
                        letterSpacing = 1.2.sp,
                        textAlign = TextAlign.Center
                    )
                }
            }
        }
    }
}

@Composable
fun HeroPulseRow(
    task: AscensionTask,
    onComplete: () -> Unit,
    systemColor: Color
) {
    val theme = LocalNeonTheme.current
    val targetTime = task.timeWindows.firstOrNull()
    val timeLabel = if (targetTime != null) "NOTIF @ ${formatNotificationTime(targetTime)}" else "AM"

    Row(
        modifier = Modifier
            .fillMaxWidth()
            .border(1.dp, theme.hairline, CyberCutShape)
            .background(theme.overlay, CyberCutShape)
            .padding(vertical = 16.dp, horizontal = 18.dp),
        verticalAlignment = Alignment.CenterVertically
    ) {
        Icon(
            imageVector = Icons.Outlined.CheckBoxOutlineBlank,
            contentDescription = null,
            tint = theme.ink.copy(alpha = 0.4f),
            modifier = Modifier.size(20.dp).clickable { onComplete() }
        )
        Spacer(Modifier.width(14.dp))
        Text(
            text = "DIURNAL_PULSE • ${task.title.uppercase()}",
            color = theme.ink,
            fontSize = 12.sp,
            fontFamily = FontFamily.Monospace,
            modifier = Modifier.weight(1f)
        )
        Text(
            text = timeLabel,
            color = theme.inkMuted,
            fontSize = 11.sp,
            fontFamily = FontFamily.Monospace,
            modifier = Modifier.padding(end = 14.dp)
        )
        Text(
            text = "LOG >>",
            color = theme.ink,
            fontSize = 11.sp,
            fontFamily = FontFamily.Monospace,
            fontWeight = FontWeight.Bold
        )
    }
}

@Composable
fun MetricPillRow(
    steps: Int,
    kcal: Int,
    streak: Int
) {
    val theme = LocalNeonTheme.current
    Row(
        modifier = Modifier.fillMaxWidth(),
        horizontalArrangement = Arrangement.spacedBy(8.dp)
    ) {
        MetricPill(
            label = "STEPS",
            value = if (steps > 1000) String.format("%.1fK", steps / 1000f) else steps.toString(),
            color = Color(0xFF00CCFF),
            icon = Icons.AutoMirrored.Filled.DirectionsRun,
            modifier = Modifier.weight(1f).height(86.dp)
        )
        MetricPill(
            label = "KCAL",
            value = if (kcal > 1000) String.format("%.1fK", kcal / 1000f) else kcal.toString(),
            color = Color(0xFFFF8C00),
            icon = Icons.Default.LocalFireDepartment,
            modifier = Modifier.weight(1f).height(86.dp)
        )
        MetricPill(
            label = "STREAK",
            value = streak.toString(),
            color = theme.accent,
            icon = Icons.Default.Whatshot,
            modifier = Modifier.weight(1f).height(86.dp)
        )
    }
}

@Composable
fun MetricPill(label: String, value: String, color: Color, icon: ImageVector, modifier: Modifier = Modifier) {
    val theme = LocalNeonTheme.current
    val pillColor = if (theme.mode == VisualMode.STEVE) theme.ink else if (theme.mode == VisualMode.PILOT) theme.accent else color
    val pillBg = if (theme.mode == VisualMode.STEVE || theme.mode == VisualMode.PILOT) theme.surface else Color.Black.copy(alpha = 0.2f)
    val valueColor = if (theme.mode == VisualMode.PILOT) theme.ink else pillColor

    Column(
        modifier = modifier
            .border(1.dp, if (theme.mode == VisualMode.STEVE || theme.mode == VisualMode.PILOT) theme.hairline else color.copy(alpha = 0.4f), CyberCutShape)
            .background(pillBg, CyberCutShape)
            .padding(12.dp)
    ) {
        Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween) {
            Text(label, color = pillColor, fontSize = 10.sp, fontFamily = FontFamily.Monospace)
            Icon(icon, contentDescription = null, tint = pillColor.copy(alpha = 0.8f), modifier = Modifier.size(16.dp))
        }
        Spacer(Modifier.height(8.dp))
        Text(value, color = valueColor, fontSize = 22.sp, fontFamily = FontFamily.Monospace, fontWeight = FontWeight.Black)
    }
}

@Composable
fun MissionChipRow(missions: List<AscensionMission>) {
    val theme = LocalNeonTheme.current
    Row(
        modifier = Modifier.fillMaxWidth(),
        verticalAlignment = Alignment.CenterVertically
    ) {
        Text(
            "MISSION_CHIPS //",
            color = theme.ink.copy(alpha = 0.4f),
            fontSize = 10.sp,
            fontFamily = FontFamily.Monospace,
            modifier = Modifier.padding(end = 8.dp)
        )
        Row(
            modifier = Modifier.horizontalScroll(rememberScrollState()),
            horizontalArrangement = Arrangement.spacedBy(8.dp),
            verticalAlignment = Alignment.CenterVertically
        ) {
            missions.forEach { mission ->
                val chipColor = if (theme.mode == VisualMode.STEVE) theme.ink else if (theme.mode == VisualMode.PILOT) theme.accent else (if (mission.status == AscensionMissionStatus.RECOVERY) Color(0xFFFF8C00) else Color(0xFFFF006E))
                Box(
                    modifier = Modifier
                        .border(1.dp, chipColor.copy(alpha = 0.6f), RoundedCornerShape(4.dp))
                        .padding(horizontal = 8.dp, vertical = 4.dp)
                ) {
                    Text(
                        "${mission.title.uppercase()} ${(mission.progress * 100).toInt()}%",
                        color = chipColor,
                        fontSize = 9.sp,
                        fontFamily = FontFamily.Monospace,
                        fontWeight = FontWeight.Bold
                    )
                }
            }
            if (missions.size > 2) {
                Text(
                    "+${missions.size - 2}",
                    color = theme.ink.copy(alpha = 0.4f),
                    fontSize = 10.sp,
                    fontFamily = FontFamily.Monospace,
                    modifier = Modifier.border(1.dp, theme.hairline, RoundedCornerShape(4.dp)).padding(horizontal = 6.dp, vertical = 4.dp)
                )
            }
        }
    }
}

@Composable
fun DashboardScreen(
    viewModel: DashboardViewModel = hiltViewModel(),
    healthViewModel: HealthViewModel = hiltViewModel(),
    onAvatarClick: () -> Unit,
    onSettingsClick: () -> Unit,
    onTaskClick: (String) -> Unit,
    onNavigateToWorkout: (String?) -> Unit = {},
    onNavigateToGuide: () -> Unit = {},
    onDirectiveClick: (String) -> Unit = {},
    onAltarClick: () -> Unit = {},
    onGlucoseClick: () -> Unit = {}
) {
    val theme = LocalNeonTheme.current
    val userCharacter by viewModel.userCharacter.collectAsState()
    val weatherState by viewModel.weatherState.collectAsState()
    val systemAdvice by viewModel.systemAdvice.collectAsState()
    val state by viewModel.uiState.collectAsState()
    val briefTitle by viewModel.briefTitle.collectAsState()
    val briefBody by viewModel.briefBody.collectAsState()
    val briefCardBody by viewModel.briefCardBody.collectAsState()
    val liveMetrics by healthViewModel.liveMetrics.collectAsState()
    val vitalsSnapshot by healthViewModel.vitalsSnapshot.collectAsState()
    val neonCharge by viewModel.neonCharge.collectAsState()
    val currentTime = remember { mutableStateOf(LocalDateTime.now()) }
    
    val rawChargeVal = neonCharge?.let { it.value / 100f } ?: userCharacter?.neuralLoad ?: 0.62f
    val chargeVal by animateFloatAsState(
        targetValue = rawChargeVal,
        animationSpec = tween(durationMillis = 400, easing = FastOutSlowInEasing),
        label = "ChargeValAnim"
    )
    val neuralLoad = chargeVal
    
    val systemColor by animateColorAsState(
        targetValue = if (theme.mode == VisualMode.STEVE) theme.ink else if (theme.mode == VisualMode.PILOT) theme.accent else if (neuralLoad > 0.7f) Color(0xFFFF006E) else Color(0xFF00FF9C),
        animationSpec = tween(500),
        label = "SystemColor"
    )

    var isTerminalExpanded by rememberSaveable { mutableStateOf(false) }
    var showQuickTaskSheet by remember { mutableStateOf(false) }
    var showAllTasksDialog by remember { mutableStateOf(false) }
    var showChargeSheet by remember { mutableStateOf(false) }

    LaunchedEffect(Unit) {
        while(true) {
            kotlinx.coroutines.delay(1000)
            currentTime.value = LocalDateTime.now()
        }
    }

    if (showChargeSheet) {
        ChargeInspectSheet(
            charge = neonCharge,
            onDismiss = { showChargeSheet = false }
        )
    }

    Box(modifier = Modifier.fillMaxSize().background(theme.canvas)) {
        SoftGridBackground()
        if (theme.mode == VisualMode.CYBER) {
            Vignette()
        }
        
        HudCornerAccents(color = systemColor.copy(alpha = 0.1f))

        Column(
            modifier = Modifier
                .fillMaxSize()
                .statusBarsPadding()
                .padding(horizontal = 12.dp)
                .verticalScroll(rememberScrollState())
        ) {
            Spacer(Modifier.height(8.dp))
            
            SlimChromeHeader(
                character = userCharacter,
                identity = state.identity,
                weatherState = weatherState,
                liveMetrics = liveMetrics,
                currentTime = currentTime.value,
                onAvatarClick = onAvatarClick,
                onSettingsClick = onSettingsClick,
                systemColor = systemColor
            )

            Spacer(Modifier.height(24.dp))

            val candidate = remember(state.operationalDirectives, state.activeMissions) {
                DirectiveClauseResolver.resolveDirectiveCandidate(state.operationalDirectives, state.activeMissions)
            }

            val briefStatusVal by viewModel.briefStatus.collectAsState()
            val briefGlucoseClause by viewModel.briefGlucoseClause.collectAsState()
            val dismissedNudgeDate by viewModel.dismissedAltarNudgeDate.collectAsState()
            val todayDateStr = remember { LocalDate.now().toString() }
            val isNudgeDismissedToday = dismissedNudgeDate == todayDateStr

            val isShortSleep = vitalsSnapshot?.sleepDurationMinutes?.let { sleepMin ->
                val needMin = vitalsSnapshot?.sanctumResult?.needMin ?: 440L
                (needMin - sleepMin) >= 45L
            } ?: false

            val isStatusEligible = briefStatusVal == "THROTTLE" || briefStatusVal == "GROUNDED"
            val showNudge = !isNudgeDismissedToday && briefStatusVal != "OVERDRIVE" && (isStatusEligible || isShortSleep)

            NeuralBriefCard(
                insight = briefCardBody ?: if (briefTitle != null) "$briefTitle\n$briefBody" else "Pulse sends after wake + 20m.",
                neuralLoad = neuralLoad,
                primaryActionTask = state.todayPulses.firstOrNull(),
                onActionClick = { id -> viewModel.completePulse(id) },
                onWorkoutClick = { id -> onNavigateToWorkout(id) },
                systemColor = systemColor,
                briefActive = briefTitle != null || briefCardBody != null,
                namedDirective = candidate?.directive,
                namedDirectiveDaysLeft = candidate?.daysLeft,
                onDirectiveClick = onDirectiveClick,
                glucoseClause = briefGlucoseClause,
                stripPersistedGlucoseLines = true,
                showAltarNudge = showNudge,
                onAltarClick = onAltarClick,
                onDismissAltarNudge = { viewModel.dismissAltarNudge() },
                onChargeClick = { showChargeSheet = true }
            )

            Spacer(Modifier.height(24.dp))

            state.todayPulses.firstOrNull()?.let { heroTask ->
                HeroPulseRow(
                    task = heroTask,
                    onComplete = { viewModel.completePulse(heroTask.id) },
                    systemColor = systemColor
                )
                Spacer(Modifier.height(24.dp))
            }

            MetricPillRow(
                steps = (vitalsSnapshot?.steps ?: liveMetrics?.stepsToday)?.toInt() ?: 0,
                kcal = (vitalsSnapshot?.calories ?: liveMetrics?.caloriesToday)?.toInt() ?: 0,
                streak = state.totalHabitDays
            )

            Spacer(Modifier.height(10.dp))

            DeckGlucoseSection(
                onClick = onGlucoseClick,
                shape = CyberCutShape,
            )

            Spacer(Modifier.height(24.dp))

            if (state.activeMissions.isNotEmpty()) {
                MissionChipRow(missions = state.activeMissions)
                Spacer(Modifier.height(24.dp))
            }

            AiTerminal(
                messages = state.terminalMessages,
                inputValue = state.terminalInput,
                isProcessing = state.isTerminalProcessing,
                badgeLabel = state.aiEngineTelemetry.badgeLabel,
                onInputChange = viewModel::updateTerminalInput,
                onSend = viewModel::sendTerminalMessage,
                isExpanded = isTerminalExpanded,
                onToggleExpand = { isTerminalExpanded = !isTerminalExpanded },
                accentColor = systemColor,
                onGuideClick = onNavigateToGuide
            )

            Spacer(Modifier.height(24.dp))

            // Action Buttons
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.End,
                verticalAlignment = Alignment.CenterVertically
            ) {
                // Manual Session Log Chip
                Box(
                    modifier = Modifier
                        .border(1.dp, systemColor.copy(alpha = 0.6f), CircleShape)
                        .clickable { onNavigateToWorkout(null) }
                        .padding(horizontal = 12.dp, vertical = 6.dp)
                ) {
                    Text(
                        text = "⚡ LOG SESSION",
                        color = systemColor,
                        fontSize = 10.sp,
                        fontFamily = FontFamily.Monospace,
                        fontWeight = FontWeight.Bold
                    )
                }
                
                Spacer(Modifier.width(12.dp))

                SmallFloatingActionButton(
                    onClick = { viewModel.generateTodaysTasks() },
                    containerColor = Color.Transparent,
                    contentColor = systemColor,
                    modifier = Modifier.size(40.dp).border(1.dp, systemColor.copy(alpha = 0.6f), CircleShape),
                    shape = CircleShape
                ) {
                    Icon(Icons.Default.Refresh, contentDescription = "RECALIBRATE_TASKS", modifier = Modifier.size(18.dp))
                }
                Spacer(Modifier.width(16.dp))
                FloatingActionButton(
                    onClick = { showQuickTaskSheet = true },
                    containerColor = Color.Transparent,
                    contentColor = systemColor,
                    shape = CircleShape,
                    modifier = Modifier.size(40.dp).border(1.dp, systemColor, CircleShape)
                ) {
                    Icon(Icons.Default.Add, contentDescription = "QUICK_TASK_CREATION", modifier = Modifier.size(20.dp))
                }
            }

            Spacer(Modifier.height(100.dp)) // Padding for bottom bar
        }

        CelebrationOverlay(
            event = state.dopamineEvent,
            onFinished = { viewModel.clearDopamineEvent() }
        )
    }

    if (showQuickTaskSheet) {
        QuickTaskBottomSheet(
            onDismiss = { showQuickTaskSheet = false }
        )
    }

    if (showAllTasksDialog) {
        AllTasksDialog(
            tasks = state.todayPulses,
            onComplete = { viewModel.completePulse(it) },
            onTaskClick = { onTaskClick(it) },
            onNavigateToWorkout = onNavigateToWorkout,
            onDismiss = { showAllTasksDialog = false },
            systemColor = systemColor
        )
    }
}

@Composable
fun AiTerminal(
    messages: List<TerminalMessage>,
    inputValue: String,
    onInputChange: (String) -> Unit,
    onSend: () -> Unit,
    isExpanded: Boolean,
    onToggleExpand: () -> Unit,
    accentColor: Color,
    onGuideClick: () -> Unit = {},
    isProcessing: Boolean = false,
    badgeLabel: String = "[SOCRATIC_CORE]"
) {
    val theme = LocalNeonTheme.current
    val infiniteTransition = rememberInfiniteTransition(label = "terminal_processing")
    val dotAlpha by if (isProcessing) {
        infiniteTransition.animateFloat(
            initialValue = 0.2f,
            targetValue = 1.0f,
            animationSpec = infiniteRepeatable(
                animation = tween(600, easing = LinearEasing),
                repeatMode = RepeatMode.Reverse
            ),
            label = "dot_alpha"
        )
    } else {
        remember { mutableFloatStateOf(1.0f) }
    }
    val dotColor = if (isProcessing) theme.accentDanger else (if (theme.mode == VisualMode.STEVE) theme.ink else if (theme.mode == VisualMode.PILOT) theme.accent else Color(0xFF00F5FF))

    val scrollState = rememberScrollState()
    LaunchedEffect(messages.size, isProcessing) {
        if (isExpanded) {
            scrollState.animateScrollTo(scrollState.maxValue)
        }
    }

    CyberCutFrame(
        modifier = if (!isExpanded) Modifier.clickable { onToggleExpand() } else Modifier,
        borderColor = accentColor.copy(alpha = 0.2f)
    ) {
        Box(modifier = Modifier.fillMaxWidth()) {
            // Terminal indicator dot
            Box(
                modifier = Modifier
                    .size(8.dp)
                    .alpha(dotAlpha)
                    .background(dotColor, CircleShape)
                    .align(Alignment.TopEnd)
            )

            Column(modifier = Modifier.fillMaxWidth().animateContentSize()) {
                Text(
                    text = "AI_TERMINAL // CYBR-TES",
                    color = theme.ink.copy(alpha = 0.6f),
                    fontSize = 11.sp,
                    fontFamily = FontFamily.Monospace,
                    modifier = Modifier.padding(bottom = 10.dp)
                )

                if (isExpanded) {
                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(horizontal = 10.dp, vertical = 6.dp),
                        horizontalArrangement = Arrangement.SpaceBetween,
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Row(verticalAlignment = Alignment.CenterVertically) {
                            Text(
                                if (isProcessing) "PROCESSING_QUERY..." else "LINK_ACTIVE",
                                color = if (isProcessing) Color(0xFFFF006E) else accentColor.copy(alpha = 0.4f),
                                fontSize = 11.sp,
                                fontFamily = FontFamily.Monospace,
                                fontWeight = FontWeight.Bold
                            )
                            Spacer(Modifier.width(6.dp))
                            Text(
                                badgeLabel,
                                color = accentColor.copy(alpha = 0.8f),
                                fontSize = 10.sp,
                                fontFamily = FontFamily.Monospace,
                                fontWeight = FontWeight.Bold
                            )
                            Spacer(Modifier.width(10.dp))
                            Text(
                                "[NEON_GUIDE]",
                                color = if (theme.mode == VisualMode.STEVE) theme.ink else if (theme.mode == VisualMode.PILOT) theme.accent else Color(0xFF00FFFF),
                                fontSize = 11.sp,
                                fontFamily = FontFamily.Monospace,
                                fontWeight = FontWeight.Black,
                                modifier = Modifier
                                    .clickable { onGuideClick() }
                                    .padding(6.dp)
                            )
                        }
                        Text(
                            "[MINIMIZE]",
                            color = accentColor.copy(alpha = 0.8f),
                            fontSize = 11.sp,
                            fontFamily = FontFamily.Monospace,
                            fontWeight = FontWeight.Bold,
                            modifier = Modifier
                                .clickable { onToggleExpand() }
                                .padding(6.dp)
                        )
                    }

                    Column(
                        modifier = Modifier
                            .heightIn(max = 280.dp)
                            .verticalScroll(scrollState)
                            .padding(10.dp)
                    ) {
                        messages.forEach { msg ->
                            val formattedText = if (msg.isFromUser) {
                                "> ${msg.text}"
                            } else if (msg.text.startsWith("CYBR-TES")) {
                                msg.text
                            } else {
                                "CYBR-TES: ${msg.text}"
                            }
                            Text(
                                text = formattedText,
                                color = if (msg.isFromUser) theme.ink else accentColor,
                                fontSize = 13.sp,
                                fontFamily = FontFamily.Monospace,
                                modifier = Modifier.padding(vertical = 6.dp)
                            )
                        }
                        if (isProcessing) {
                            Row(
                                verticalAlignment = Alignment.CenterVertically,
                                horizontalArrangement = Arrangement.spacedBy(8.dp),
                                modifier = Modifier.padding(vertical = 6.dp)
                            ) {
                                CircularProgressIndicator(
                                    color = accentColor,
                                    modifier = Modifier.size(12.dp),
                                    strokeWidth = 1.5.dp
                                )
                                Text(
                                    text = "CYBR-TES SYNTHESIZING_RESPONSE...",
                                    color = accentColor.copy(alpha = 0.8f),
                                    fontSize = 12.sp,
                                    fontFamily = FontFamily.Monospace,
                                    fontStyle = FontStyle.Italic
                                )
                            }
                        }
                    }
                    
                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(10.dp)
                            .background(theme.surface.copy(alpha = 0.4f)),
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        BasicTextField(
                            value = inputValue,
                            onValueChange = onInputChange,
                            textStyle = TextStyle(
                                color = theme.ink,
                                fontFamily = FontFamily.Monospace,
                                fontSize = 13.sp
                            ),
                            enabled = !isProcessing,
                            modifier = Modifier.weight(1f).padding(10.dp),
                            cursorBrush = SolidColor(accentColor),
                            decorationBox = { innerTextField ->
                                if (inputValue.isEmpty()) {
                                    Text(
                                        text = if (isProcessing) "CYBR-TES IS THINKING..." else "ENTER_COMMAND...",
                                        color = theme.ink.copy(alpha = 0.3f),
                                        fontSize = 13.sp,
                                        fontFamily = FontFamily.Monospace
                                    )
                                }
                                innerTextField()
                            }
                        )
                        IconButton(
                            onClick = onSend,
                            enabled = !isProcessing && inputValue.isNotBlank()
                        ) {
                            if (isProcessing) {
                                CircularProgressIndicator(
                                    color = accentColor,
                                    modifier = Modifier.size(18.dp),
                                    strokeWidth = 1.5.dp
                                )
                            } else {
                                Icon(
                                    Icons.AutoMirrored.Filled.Send,
                                    contentDescription = "SEND",
                                    tint = if (inputValue.isNotBlank()) accentColor else accentColor.copy(alpha = 0.3f),
                                    modifier = Modifier.size(22.dp)
                                )
                            }
                        }
                    }
                } else {
                    if (isProcessing) {
                        Row(
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(8.dp),
                            modifier = Modifier.padding(10.dp)
                        ) {
                            CircularProgressIndicator(
                                color = accentColor,
                                modifier = Modifier.size(12.dp),
                                strokeWidth = 1.5.dp
                            )
                            Text(
                                text = "CYBR-TES SYNTHESIZING_RESPONSE...",
                                color = accentColor,
                                fontSize = 12.sp,
                                fontFamily = FontFamily.Monospace,
                                maxLines = 1,
                                overflow = TextOverflow.Ellipsis
                            )
                        }
                    } else {
                        Text(
                            text = messages.lastOrNull()?.text ?: "WAITING_FOR_INPUT...",
                            color = theme.ink,
                            fontSize = 12.sp,
                            fontFamily = FontFamily.Monospace,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis,
                            modifier = Modifier.padding(10.dp)
                        )
                    }
                }
            }
        }
    }
}

@Composable
fun AllTasksDialog(
    tasks: List<AscensionTask>,
    onComplete: (String) -> Unit,
    onTaskClick: (String) -> Unit,
    onNavigateToWorkout: (String?) -> Unit,
    onDismiss: () -> Unit,
    systemColor: Color
) {
    val theme = LocalNeonTheme.current
    androidx.compose.ui.window.Dialog(onDismissRequest = onDismiss) {
        Box(
            modifier = Modifier
                .fillMaxWidth()
                .clip(RoundedCornerShape(8.dp))
                .background(theme.canvas)
                .border(2.dp, systemColor, RoundedCornerShape(8.dp))
                .padding(24.dp)
        ) {
            Column(
                modifier = Modifier
                    .fillMaxWidth()
                    .heightIn(max = 500.dp)
            ) {
                Text(
                    "DIURNAL_PULSES",
                    color = systemColor,
                    style = MaterialTheme.typography.headlineSmall.copy(
                        fontWeight = FontWeight.Black,
                        fontFamily = FontFamily.Monospace,
                        letterSpacing = 2.sp
                    ),
                    modifier = Modifier.padding(bottom = 16.dp)
                )

                Column(
                    modifier = Modifier
                        .fillMaxWidth()
                        .weight(1f, fill = false)
                        .verticalScroll(rememberScrollState()),
                    verticalArrangement = Arrangement.spacedBy(8.dp)
                ) {
                    tasks.forEach { task ->
                        val isWorkout = task.tags.any { it.contains("workout", ignoreCase = true) || it.contains("lift", ignoreCase = true) }
                        DashboardTaskItem(
                            task = task,
                            onComplete = { onComplete(task.id) },
                            onClick = { 
                                if (isWorkout) onNavigateToWorkout(task.id)
                                else onTaskClick(task.id)
                            },
                            isWorkout = isWorkout
                        )
                    }
                }

                Spacer(Modifier.height(16.dp))

                Button(
                    onClick = onDismiss,
                    modifier = Modifier.fillMaxWidth(),
                    colors = ButtonDefaults.buttonColors(containerColor = systemColor)
                ) {
                    Text("CLOSE", color = theme.canvas, fontWeight = FontWeight.Bold)
                }
            }
        }
    }
}

@Composable
fun DashboardTaskItem(task: AscensionTask, onComplete: () -> Unit, onClick: () -> Unit, isWorkout: Boolean = false) {
    val theme = LocalNeonTheme.current
    val isCompleted = task.lastCompleted != null && 
        task.lastCompleted!!.atZone(ZoneId.systemDefault()).toLocalDate() == LocalDate.now()
    
    val workoutColor = if (theme.mode == VisualMode.STEVE) theme.ink else if (theme.mode == VisualMode.PILOT) theme.accent else Color(0xFF00CCFF)

    Row(
        modifier = Modifier
            .fillMaxWidth()
            .background(theme.overlay)
            .border(1.dp, if (isWorkout) workoutColor.copy(alpha = 0.5f) else if (isCompleted) theme.ink.copy(alpha = 0.3f) else theme.ink.copy(alpha = 0.1f))
            .clickable { if (!isCompleted) onClick() }
            .padding(12.dp),
        verticalAlignment = Alignment.CenterVertically
    ) {
        IconButton(
            onClick = { if (!isCompleted) onComplete() },
            modifier = Modifier.size(24.dp)
        ) {
            Box(
                modifier = Modifier
                    .size(18.dp)
                    .border(1.dp, if (isCompleted) theme.ink else theme.ink.copy(alpha = 0.4f))
                    .background(if (isCompleted) theme.ink.copy(alpha = 0.2f) else Color.Transparent),
                contentAlignment = Alignment.Center
            ) {
                if (isCompleted) {
                    Icon(Icons.Default.Favorite, contentDescription = null, tint = theme.ink, modifier = Modifier.size(12.dp))
                }
            }
        }
        Spacer(Modifier.width(12.dp))
        Column(modifier = Modifier.weight(1f)) {
            val targetTime = task.timeWindows.firstOrNull()
            val timeTag = if (targetTime != null) " [NOTIF @ ${formatNotificationTime(targetTime)}]" else ""
            val displayTitle = "${task.title}$timeTag"
            
            Text(
                displayTitle,
                color = if (isCompleted) theme.inkMuted else theme.ink,
                style = MaterialTheme.typography.bodyMedium.copy(
                    fontFamily = FontFamily.Monospace,
                    textDecoration = if (isCompleted) androidx.compose.ui.text.style.TextDecoration.LineThrough else null
                )
            )
            if (isWorkout && !isCompleted) {
                Text(
                    "LOG SESSION >>",
                    color = workoutColor,
                    fontSize = 10.sp,
                    fontFamily = FontFamily.Monospace,
                    fontWeight = FontWeight.Bold
                )
            }
        }
    }
}

@Composable
fun DashboardMissionCardV3(mission: AscensionMission, accentColor: Color? = null) {
    val theme = LocalNeonTheme.current
    val finalAccent = accentColor ?: theme.secondary
    CyberFrame(
        label = "MISSION // ${mission.title.uppercase()}",
        borderColor = finalAccent.copy(alpha = 0.4f)
    ) {
        Column {
            Text(
                mission.description,
                color = theme.ink.copy(alpha = 0.8f),
                style = MaterialTheme.typography.bodySmall.copy(fontFamily = FontFamily.Monospace),
                modifier = Modifier.padding(bottom = 8.dp)
            )
            Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween) {
                Text(
                    "STATUS: ${mission.status}",
                    color = theme.ink,
                    style = MaterialTheme.typography.labelSmall.copy(fontFamily = FontFamily.Monospace)
                )
                Text(
                    "${(mission.progress * 100).toInt()}%",
                    color = finalAccent,
                    style = MaterialTheme.typography.labelSmall.copy(fontFamily = FontFamily.Monospace, fontWeight = FontWeight.Bold)
                )
            }
            Spacer(Modifier.height(8.dp))
            Box(
                modifier = Modifier
                    .fillMaxWidth()
                    .height(4.dp)
                    .background(theme.ink.copy(alpha = 0.1f))
            ) {
                Box(
                    modifier = Modifier
                        .fillMaxWidth(mission.progress)
                        .fillMaxHeight()
                        .background(finalAccent)
                )
            }
        }
    }
}

@Composable
fun BioAgeDashboardCard(result: com.neon.ascent.model.BioAgeResult, modifier: Modifier = Modifier) {
    val theme = LocalNeonTheme.current
    val accentColor = if (theme.mode == VisualMode.STEVE) theme.ink else if (theme.mode == VisualMode.PILOT) theme.accent else Color(0xFF00FFFF)
    CyberFrame(
        label = "BIOLOGICAL_AGE_SCAN",
        accentColor = accentColor,
        borderColor = accentColor.copy(alpha = 0.6f),
        modifier = modifier
    ) {
        Column {
            Row(verticalAlignment = Alignment.CenterVertically) {
                Text(
                    text = String.format(java.util.Locale.US, "%.1f", result.biologicalAge),
                    color = accentColor,
                    style = MaterialTheme.typography.headlineMedium.copy(
                        fontWeight = FontWeight.Black,
                        fontFamily = FontFamily.Monospace
                    )
                )
                Spacer(Modifier.width(8.dp))
                Text(
                    "YEARS_OLD",
                    color = theme.ink.copy(alpha = 0.6f),
                    style = MaterialTheme.typography.labelSmall.copy(fontFamily = FontFamily.Monospace)
                )
            }
            Text(
                result.explanation.take(100) + "...",
                color = theme.ink.copy(alpha = 0.8f),
                style = MaterialTheme.typography.bodySmall.copy(fontFamily = FontFamily.Monospace),
                modifier = Modifier.padding(top = 8.dp)
            )
        }
    }
}
