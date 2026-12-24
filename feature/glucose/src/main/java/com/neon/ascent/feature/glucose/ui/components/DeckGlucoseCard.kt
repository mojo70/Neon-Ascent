package com.neon.ascent.feature.glucose.ui.components

import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.KeyboardArrowRight
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableLongStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Shape
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.SpanStyle
import androidx.compose.ui.text.buildAnnotatedString
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.text.withStyle
import androidx.compose.ui.tooling.preview.Preview
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.hilt.navigation.compose.hiltViewModel
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.neon.ascent.core.common.LocalNeonTheme
import com.neon.ascent.core.common.NeonThemeData
import com.neon.ascent.core.common.VisualMode
import com.neon.ascent.core.domain.alarm.AlarmRule
import com.neon.ascent.core.domain.glucose.GlucoseAccount
import com.neon.ascent.core.domain.glucose.GlucoseDataSource
import com.neon.ascent.core.domain.glucose.GlucoseReading
import com.neon.ascent.core.domain.glucose.GlucoseSubject
import com.neon.ascent.core.domain.glucose.GlucoseSubjectType
import com.neon.ascent.core.domain.glucose.Trend
import com.neon.ascent.feature.glucose.ui.GlucoseAccountItemUi
import com.neon.ascent.feature.glucose.ui.GlucoseReliabilityStatus
import com.neon.ascent.feature.glucose.ui.GlucoseUiState
import com.neon.ascent.feature.glucose.ui.GlucoseViewModel
import kotlinx.coroutines.delay
import kotlin.time.Duration.Companion.seconds

/**
 * Presentation model for the compact DECK glucose section.
 */
internal data class DeckGlucosePresentation(
    val sectionLabel: String,
    val valueText: String?,
    val trendArrow: String,
    val emptyHeadline: String?,
    val badgeLabel: String,
    val secondaryText: String,
    val valueZone: GlucoseZone,
    val badgeZone: GlucoseZone,
    val isWarningSecondary: Boolean,
    val isMutedReading: Boolean,
    val accessibilitySummary: String,
)

/**
 * Resolves the section label for the DECK glucose section.
 * Shows `"GLUCOSE · You"` or `"GLUCOSE · <Name>"` whenever configured Share account(s) exist,
 * more than one subject exists, or an [GlucoseSubjectType.OTHER] subject is active; falls back
 * to `"GLUCOSE"` only for the legacy single-SELF state without configured account records.
 */
internal fun resolveDeckGlucoseSectionLabel(
    activeSubject: GlucoseSubject,
    knownSubjects: List<GlucoseSubject>,
    accounts: List<GlucoseAccountItemUi> = emptyList(),
): String {
    val showSubject = accounts.isNotEmpty() ||
        knownSubjects.size > 1 ||
        activeSubject.type == GlucoseSubjectType.OTHER
    return if (showSubject) {
        "GLUCOSE · ${activeSubject.resolvedDisplayName}"
    } else {
        "GLUCOSE"
    }
}

/**
 * Resolves the ordered list of selectable subjects for the compact DECK switcher.
 * Fed by configured [GlucoseAccount]s when present (with SELF first), falling back to
 * [GlucoseUiState.knownSubjects] for legacy single-account installations.
 */
internal fun resolveDeckSwitchableSubjects(uiState: GlucoseUiState): List<GlucoseSubject> {
    val byId = LinkedHashMap<String, GlucoseSubject>()
    if (uiState.accounts.isNotEmpty()) {
        uiState.accounts
            .map { it.account }
            .sortedWith(GlucoseAccount.Comparator)
            .forEach { account ->
                val subject = account.toGlucoseSubject()
                byId[subject.id] = subject
            }
        byId.putIfAbsent(uiState.activeSubject.id, uiState.activeSubject)
    } else {
        uiState.knownSubjects.forEach { byId[it.id] = it }
        byId.putIfAbsent(uiState.activeSubject.id, uiState.activeSubject)
    }
    return byId.values.sortedWith(GlucoseSubject.Comparator)
}

/**
 * Resolves [GlucoseUiState] into a glanceable DECK summary while preserving clear
 * "No data" / "Not following" states, subject clarity, and shade-aligned threshold/trend urgency.
 */
internal fun resolveDeckGlucosePresentation(
    uiState: GlucoseUiState,
    nowMillis: Long,
): DeckGlucosePresentation {
    val sectionLabel = resolveDeckGlucoseSectionLabel(
        activeSubject = uiState.activeSubject,
        knownSubjects = uiState.knownSubjects,
        accounts = uiState.accounts,
    )
    val showSubjectInSpeech = uiState.accounts.isNotEmpty() ||
        uiState.knownSubjects.size > 1 ||
        uiState.activeSubject.type == GlucoseSubjectType.OTHER
    val spokenPrefix = if (showSubjectInSpeech) {
        "Glucose (${uiState.activeSubject.resolvedDisplayName})"
    } else {
        "Glucose"
    }

    if (uiState.isLoading) {
        return DeckGlucosePresentation(
            sectionLabel = sectionLabel,
            valueText = null,
            trendArrow = "",
            emptyHeadline = "--",
            badgeLabel = "LOADING",
            secondaryText = "Syncing...",
            valueZone = GlucoseZone.NO_DATA,
            badgeZone = GlucoseZone.NO_DATA,
            isWarningSecondary = false,
            isMutedReading = true,
            accessibilitySummary = "$spokenPrefix monitor loading",
        )
    }

    val reading = uiState.latest
    if (reading == null) {
        if (!uiState.isFollowing) {
            val hint = if (!uiState.hasCredentials) "Tap to connect" else "Tap to start"
            val spokenHint = if (!uiState.hasCredentials) "Credentials required" else "Follower stopped"
            return DeckGlucosePresentation(
                sectionLabel = sectionLabel,
                valueText = null,
                trendArrow = "",
                emptyHeadline = "Not following",
                badgeLabel = "OFF",
                secondaryText = hint,
                valueZone = GlucoseZone.NO_DATA,
                badgeZone = GlucoseZone.NO_DATA,
                isWarningSecondary = false,
                isMutedReading = true,
                accessibilitySummary = "$spokenPrefix: Not following, $spokenHint",
            )
        }

        return when (uiState.reliabilityStatus) {
            GlucoseReliabilityStatus.SHARE_UNREACHABLE -> DeckGlucosePresentation(
                sectionLabel = sectionLabel,
                valueText = null,
                trendArrow = "",
                emptyHeadline = "No data",
                badgeLabel = "SHARE OFFLINE",
                secondaryText = "Cannot reach Share",
                valueZone = GlucoseZone.OUT_OF_RANGE,
                badgeZone = GlucoseZone.OUT_OF_RANGE,
                isWarningSecondary = true,
                isMutedReading = false,
                accessibilitySummary = "$spokenPrefix: No data, cannot reach Share",
            )

            GlucoseReliabilityStatus.CREDENTIALS_REQUIRED -> DeckGlucosePresentation(
                sectionLabel = sectionLabel,
                valueText = null,
                trendArrow = "",
                emptyHeadline = "No data",
                badgeLabel = "SETUP NEEDED",
                secondaryText = "Add credentials",
                valueZone = GlucoseZone.NEAR_THRESHOLD,
                badgeZone = GlucoseZone.NEAR_THRESHOLD,
                isWarningSecondary = true,
                isMutedReading = false,
                accessibilitySummary = "$spokenPrefix: No data, credentials required",
            )

            GlucoseReliabilityStatus.NO_SENSOR_DATA,
            GlucoseReliabilityStatus.HEALTHY,
            -> DeckGlucosePresentation(
                sectionLabel = sectionLabel,
                valueText = null,
                trendArrow = "",
                emptyHeadline = "No data",
                badgeLabel = "NO DATA",
                secondaryText = "Waiting for sensor",
                valueZone = GlucoseZone.NO_DATA,
                badgeZone = GlucoseZone.NEAR_THRESHOLD,
                isWarningSecondary = false,
                isMutedReading = false,
                accessibilitySummary = "$spokenPrefix: No data from sensor",
            )
        }
    }

    val baseValueZone = classifyGlucoseZone(reading.value, uiState.rule)
    val ageText = formatReadingAge(reading.timestamp, nowMillis)
    val isViaNightscout = reading.source == GlucoseDataSource.NIGHTSCOUT
    val ageWithSource = if (isViaNightscout) "$ageText · via Nightscout" else ageText
    val stale = isReadingStale(reading, uiState.rule, nowMillis)
    val trendSpoken = trendAccessibilityDescription(reading.trend)
    val isShareOffline = uiState.isFollowing &&
        uiState.reliabilityStatus == GlucoseReliabilityStatus.SHARE_UNREACHABLE
    val isRapidTrend = reading.trend == Trend.DoubleDown || reading.trend == Trend.DoubleUp

    val valueZone: GlucoseZone
    val badgeLabel: String
    val badgeZone: GlucoseZone
    val secondaryText: String
    val isWarningSecondary: Boolean
    val isMutedReading: Boolean

    when {
        !uiState.isFollowing -> {
            valueZone = baseValueZone
            badgeLabel = "NOT FOLLOWING"
            badgeZone = GlucoseZone.NO_DATA
            secondaryText = ageWithSource
            isWarningSecondary = false
            isMutedReading = true
        }

        isShareOffline -> {
            valueZone = baseValueZone
            badgeLabel = "SHARE OFFLINE"
            badgeZone = GlucoseZone.OUT_OF_RANGE
            secondaryText = ageWithSource
            isWarningSecondary = true
            isMutedReading = false
        }

        stale -> {
            valueZone = baseValueZone
            badgeLabel = "NO DATA"
            badgeZone = GlucoseZone.NEAR_THRESHOLD
            secondaryText = "$ageText · Stale"
            isWarningSecondary = true
            isMutedReading = false
        }

        baseValueZone != GlucoseZone.OUT_OF_RANGE && isRapidTrend -> {
            // Align rapid rise/fall urgency color & badge with the Neural Brief shade.
            valueZone = GlucoseZone.NEAR_THRESHOLD
            badgeLabel = if (reading.trend == Trend.DoubleDown) "FALLING FAST" else "RISING FAST"
            badgeZone = GlucoseZone.NEAR_THRESHOLD
            secondaryText = ageWithSource
            isWarningSecondary = false
            isMutedReading = false
        }

        else -> {
            valueZone = baseValueZone
            badgeLabel = statusLabelFor(reading, uiState.rule)
            badgeZone = baseValueZone
            secondaryText = ageWithSource
            isWarningSecondary = false
            isMutedReading = false
        }
    }

    val statusSpoken = when {
        !uiState.isFollowing -> "not following"
        isShareOffline -> "Share offline"
        stale -> "stale reading"
        else -> badgeLabel.lowercase()
    }
    val sourceSpoken = if (isViaNightscout) ", via Nightscout" else ""

    return DeckGlucosePresentation(
        sectionLabel = sectionLabel,
        valueText = reading.value.toString(),
        trendArrow = reading.trend.arrow,
        emptyHeadline = null,
        badgeLabel = badgeLabel,
        secondaryText = secondaryText,
        valueZone = valueZone,
        badgeZone = badgeZone,
        isWarningSecondary = isWarningSecondary,
        isMutedReading = isMutedReading,
        accessibilitySummary = "$spokenPrefix ${reading.value} milligrams per deciliter, $trendSpoken, $statusSpoken, $ageText$sourceSpoken",
    )
}

/**
 * Stateful DECK glucose section backed by the existing [GlucoseViewModel].
 * Observes live telemetry lifecycle-aware and ticks reading age without duplicating repository logic.
 */
@Composable
fun DeckGlucoseSection(
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
    shape: Shape = RoundedCornerShape(10.dp),
    viewModel: GlucoseViewModel = hiltViewModel(),
) {
    val uiState by viewModel.uiState.collectAsStateWithLifecycle()
    var nowMillis by remember { mutableLongStateOf(System.currentTimeMillis()) }

    LaunchedEffect(Unit) {
        while (true) {
            delay(30.seconds)
            nowMillis = System.currentTimeMillis()
        }
    }

    DeckGlucoseCard(
        uiState = uiState,
        nowMillis = nowMillis,
        onClick = onClick,
        onSelectSubject = viewModel::selectSubject,
        modifier = modifier,
        shape = shape,
    )
}

/**
 * Stateless compact DECK card showing current glucose value, trend arrow, relative age,
 * threshold color coding, clear "No data" / "Not following" states, and a compact subject
 * switcher when multiple accounts exist across CYBER, STEVE, and PILOT modes.
 */
@Composable
fun DeckGlucoseCard(
    uiState: GlucoseUiState,
    nowMillis: Long,
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
    shape: Shape = RoundedCornerShape(10.dp),
    onSelectSubject: (GlucoseSubject) -> Unit = {},
) {
    val theme = LocalNeonTheme.current
    val presentation = remember(uiState, nowMillis) {
        resolveDeckGlucosePresentation(uiState, nowMillis)
    }
    val switchableSubjects = remember(uiState.accounts, uiState.knownSubjects, uiState.activeSubject) {
        resolveDeckSwitchableSubjects(uiState)
    }

    val valueColor = glucoseZoneColor(presentation.valueZone, theme)
    val badgeColor = glucoseZoneColor(presentation.badgeZone, theme)
    val mutedInk = glucoseMutedInk(theme)

    val containerBg = when (theme.mode) {
        VisualMode.STEVE, VisualMode.PILOT -> theme.surface
        VisualMode.CYBER -> theme.canvas.copy(alpha = 0.25f)
    }

    val borderColor = when {
        presentation.badgeZone == GlucoseZone.OUT_OF_RANGE -> badgeColor.copy(alpha = 0.6f)
        theme.mode == VisualMode.STEVE || theme.mode == VisualMode.PILOT -> theme.hairline
        presentation.valueZone != GlucoseZone.NO_DATA && !presentation.isMutedReading ->
            valueColor.copy(alpha = 0.45f)
        else -> theme.hairline
    }

    val displayValueColor = if (presentation.isMutedReading) {
        val mutedAlpha = if (theme.mode == VisualMode.STEVE) 0.88f else 0.78f
        valueColor.copy(alpha = mutedAlpha)
    } else {
        valueColor
    }

    val secondaryColor = if (presentation.isWarningSecondary) badgeColor else mutedInk

    Column(
        modifier = modifier
            .fillMaxWidth()
            .clip(shape)
            .background(containerBg, shape)
            .border(1.dp, borderColor, shape),
    ) {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .clickable(
                    role = Role.Button,
                    onClickLabel = "Open Glucose Monitor",
                    onClick = onClick,
                )
                .semantics(mergeDescendants = true) {
                    contentDescription = presentation.accessibilitySummary
                }
                .padding(horizontal = 12.dp, vertical = 10.dp),
        ) {
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically,
            ) {
                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    modifier = Modifier.weight(1f),
                ) {
                    Box(
                        modifier = Modifier
                            .size(7.dp)
                            .clip(CircleShape)
                            .background(badgeColor),
                    )
                    Spacer(modifier = Modifier.width(6.dp))
                    val sectionAnnotated = remember(presentation.sectionLabel, theme.ink, mutedInk) {
                        val separator = " · "
                        val sepIndex = presentation.sectionLabel.indexOf(separator)
                        if (sepIndex >= 0) {
                            buildAnnotatedString {
                                withStyle(SpanStyle(color = mutedInk)) {
                                    append(presentation.sectionLabel.substring(0, sepIndex + separator.length))
                                }
                                withStyle(SpanStyle(color = theme.ink)) {
                                    append(presentation.sectionLabel.substring(sepIndex + separator.length))
                                }
                            }
                        } else {
                            buildAnnotatedString {
                                withStyle(SpanStyle(color = mutedInk)) {
                                    append(presentation.sectionLabel)
                                }
                            }
                        }
                    }
                    Text(
                        text = sectionAnnotated,
                        fontSize = 10.sp,
                        fontWeight = FontWeight.Bold,
                        fontFamily = FontFamily.Monospace,
                        letterSpacing = 1.sp,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis,
                    )
                }

                Spacer(modifier = Modifier.width(8.dp))

                DeckStatusBadge(
                    text = presentation.badgeLabel,
                    color = badgeColor,
                    fallbackSurface = theme.surfaceRaised,
                )
            }

            Spacer(modifier = Modifier.height(6.dp))

            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.Bottom,
            ) {
                if (presentation.valueText != null) {
                    Row(
                        verticalAlignment = Alignment.CenterVertically,
                    ) {
                        Text(
                            text = presentation.valueText,
                            color = displayValueColor,
                            fontSize = 26.sp,
                            lineHeight = 28.sp,
                            fontWeight = FontWeight.Black,
                            fontFamily = FontFamily.Monospace,
                        )
                        if (presentation.trendArrow.isNotEmpty()) {
                            Spacer(modifier = Modifier.width(4.dp))
                            Text(
                                text = presentation.trendArrow,
                                color = displayValueColor,
                                fontSize = 22.sp,
                                lineHeight = 24.sp,
                                fontWeight = FontWeight.Bold,
                            )
                        }
                        Spacer(modifier = Modifier.width(6.dp))
                        Text(
                            text = "mg/dL",
                            color = mutedInk,
                            fontSize = 10.sp,
                            fontFamily = FontFamily.Monospace,
                            modifier = Modifier.padding(top = 6.dp),
                        )
                    }
                } else {
                    val emptyColor = when {
                        presentation.isMutedReading -> mutedInk
                        presentation.badgeZone != GlucoseZone.NO_DATA -> badgeColor
                        else -> mutedInk
                    }
                    Text(
                        text = presentation.emptyHeadline ?: "No data",
                        color = emptyColor,
                        fontSize = 16.sp,
                        fontWeight = FontWeight.Bold,
                        fontFamily = FontFamily.Monospace,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis,
                    )
                }

                Spacer(modifier = Modifier.width(8.dp))

                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    modifier = Modifier.padding(bottom = 2.dp),
                ) {
                    Text(
                        text = presentation.secondaryText,
                        color = secondaryColor,
                        fontSize = 11.sp,
                        fontWeight = if (presentation.isWarningSecondary) FontWeight.SemiBold else FontWeight.Normal,
                        fontFamily = FontFamily.Monospace,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis,
                    )
                    Spacer(modifier = Modifier.width(2.dp))
                    Icon(
                        imageVector = Icons.AutoMirrored.Filled.KeyboardArrowRight,
                        contentDescription = null,
                        tint = mutedInk,
                        modifier = Modifier.size(16.dp),
                    )
                }
            }
        }

        if (switchableSubjects.size > 1) {
            HorizontalDivider(color = theme.hairline.copy(alpha = 0.7f))
            DeckGlucoseSubjectSwitchRow(
                subjects = switchableSubjects,
                activeSubject = uiState.activeSubject,
                onSelectSubject = onSelectSubject,
            )
        }
    }
}

@Composable
private fun DeckGlucoseSubjectSwitchRow(
    subjects: List<GlucoseSubject>,
    activeSubject: GlucoseSubject,
    onSelectSubject: (GlucoseSubject) -> Unit,
) {
    val theme = LocalNeonTheme.current
    val mutedInk = glucoseMutedInk(theme)
    val selectedTextColor = glucoseSelectedChipTextColor(theme)
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .horizontalScroll(rememberScrollState())
            .padding(horizontal = 12.dp, vertical = 7.dp),
        horizontalArrangement = Arrangement.spacedBy(6.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        subjects.forEach { subject ->
            val isSelected = subject.id == activeSubject.id
            Surface(
                onClick = { onSelectSubject(subject) },
                color = if (isSelected) theme.accent.copy(alpha = 0.16f) else Color.Transparent,
                shape = RoundedCornerShape(6.dp),
                border = BorderStroke(
                    width = 1.dp,
                    color = if (isSelected) theme.accent else theme.hairline,
                ),
                modifier = Modifier.semantics {
                    contentDescription = "Switch DECK glucose subject to ${subject.resolvedDisplayName}"
                },
            ) {
                Text(
                    text = subject.resolvedDisplayName,
                    color = if (isSelected) selectedTextColor else mutedInk,
                    fontSize = 10.sp,
                    fontWeight = if (isSelected) FontWeight.Bold else FontWeight.Medium,
                    fontFamily = FontFamily.Monospace,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                    modifier = Modifier.padding(horizontal = 8.dp, vertical = 3.dp),
                )
            }
        }
    }
}

@Composable
private fun DeckStatusBadge(
    text: String,
    color: Color,
    fallbackSurface: Color,
) {
    val theme = LocalNeonTheme.current
    val tintAlpha = if (theme.mode == VisualMode.PILOT && color == theme.accent) 0.09f else 0.14f
    Surface(
        color = color.copy(alpha = tintAlpha).takeIf { color.alpha > 0f } ?: fallbackSurface,
        shape = RoundedCornerShape(4.dp),
        border = BorderStroke(1.dp, color.copy(alpha = 0.45f)),
    ) {
        Text(
            text = text,
            color = color,
            fontSize = 9.sp,
            fontWeight = FontWeight.Bold,
            fontFamily = FontFamily.Monospace,
            letterSpacing = 0.6.sp,
            modifier = Modifier.padding(horizontal = 6.dp, vertical = 2.dp),
        )
    }
}

@Preview(name = "DECK Glucose — In Range (Cyber)")
@Composable
private fun DeckGlucoseCyberInRangePreview() {
    val now = 1_700_000_000_000L
    CompositionLocalProvider(LocalNeonTheme provides NeonThemeData.cyber()) {
        Box(
            modifier = Modifier
                .background(NeonThemeData.cyber().canvas)
                .padding(12.dp),
        ) {
            DeckGlucoseCard(
                uiState = GlucoseUiState(
                    latest = GlucoseReading(
                        value = 114,
                        timestamp = now - 2 * 60_000L,
                        trend = Trend.Flat,
                    ),
                    isFollowing = true,
                    rule = AlarmRule(),
                    isLoading = false,
                ),
                nowMillis = now,
                onClick = {},
            )
        }
    }
}

@Preview(name = "DECK Glucose — Urgent Low (Cyber)")
@Composable
private fun DeckGlucoseCyberUrgentLowPreview() {
    val now = 1_700_000_000_000L
    CompositionLocalProvider(LocalNeonTheme provides NeonThemeData.cyber()) {
        Box(
            modifier = Modifier
                .background(NeonThemeData.cyber().canvas)
                .padding(12.dp),
        ) {
            DeckGlucoseCard(
                uiState = GlucoseUiState(
                    latest = GlucoseReading(
                        value = 54,
                        timestamp = now - 25_000L,
                        trend = Trend.DoubleDown,
                    ),
                    isFollowing = true,
                    rule = AlarmRule(),
                    isLoading = false,
                ),
                nowMillis = now,
                onClick = {},
            )
        }
    }
}

@Preview(name = "DECK Glucose — Not Following (Cyber)")
@Composable
private fun DeckGlucoseCyberNotFollowingPreview() {
    val now = 1_700_000_000_000L
    CompositionLocalProvider(LocalNeonTheme provides NeonThemeData.cyber()) {
        Box(
            modifier = Modifier
                .background(NeonThemeData.cyber().canvas)
                .padding(12.dp),
        ) {
            DeckGlucoseCard(
                uiState = GlucoseUiState(
                    latest = null,
                    isFollowing = false,
                    hasCredentials = false,
                    isLoading = false,
                ),
                nowMillis = now,
                onClick = {},
            )
        }
    }
}

@Preview(name = "DECK Glucose — No Data (Cyber)")
@Composable
private fun DeckGlucoseCyberNoDataPreview() {
    val now = 1_700_000_000_000L
    CompositionLocalProvider(LocalNeonTheme provides NeonThemeData.cyber()) {
        Box(
            modifier = Modifier
                .background(NeonThemeData.cyber().canvas)
                .padding(12.dp),
        ) {
            DeckGlucoseCard(
                uiState = GlucoseUiState(
                    latest = null,
                    isFollowing = true,
                    hasCredentials = true,
                    reliabilityStatus = GlucoseReliabilityStatus.NO_SENSOR_DATA,
                    isLoading = false,
                ),
                nowMillis = now,
                onClick = {},
            )
        }
    }
}

@Preview(name = "DECK Glucose — In Range (Steve)")
@Composable
private fun DeckGlucoseStevePreview() {
    val now = 1_700_000_000_000L
    CompositionLocalProvider(LocalNeonTheme provides NeonThemeData.steve()) {
        Box(
            modifier = Modifier
                .background(NeonThemeData.steve().canvas)
                .padding(12.dp),
        ) {
            DeckGlucoseCard(
                uiState = GlucoseUiState(
                    latest = GlucoseReading(
                        value = 122,
                        timestamp = now - 2 * 60_000L,
                        trend = Trend.FortyFiveUp,
                    ),
                    isFollowing = true,
                    rule = AlarmRule(),
                    isLoading = false,
                ),
                nowMillis = now,
                onClick = {},
            )
        }
    }
}

@Preview(name = "DECK Glucose — In Range (Pilot)")
@Composable
private fun DeckGlucosePilotPreview() {
    val now = 1_700_000_000_000L
    CompositionLocalProvider(LocalNeonTheme provides NeonThemeData.pilot()) {
        Box(
            modifier = Modifier
                .background(NeonThemeData.pilot().canvas)
                .padding(12.dp),
        ) {
            DeckGlucoseCard(
                uiState = GlucoseUiState(
                    latest = GlucoseReading(
                        value = 108,
                        timestamp = now - 3 * 60_000L,
                        trend = Trend.Flat,
                    ),
                    isFollowing = true,
                    rule = AlarmRule(),
                    isLoading = false,
                ),
                nowMillis = now,
                onClick = {},
            )
        }
    }
}

@Preview(name = "DECK Glucose — Multi-Account (Steve)")
@Composable
private fun DeckGlucoseMultiAccountStevePreview() {
    val now = 1_700_000_000_000L
    val self = GlucoseAccount.self()
    val maya = GlucoseAccount.other(displayName = "Maya", id = "acct_maya")
    CompositionLocalProvider(LocalNeonTheme provides NeonThemeData.steve()) {
        Box(
            modifier = Modifier
                .background(NeonThemeData.steve().canvas)
                .padding(12.dp),
        ) {
            DeckGlucoseCard(
                uiState = GlucoseUiState(
                    latest = GlucoseReading(
                        value = 118,
                        timestamp = now - 2 * 60_000L,
                        trend = Trend.Flat,
                    ),
                    isFollowing = true,
                    rule = AlarmRule(),
                    isLoading = false,
                    activeSubject = self.toGlucoseSubject(),
                    knownSubjects = listOf(self.toGlucoseSubject(), maya.toGlucoseSubject()),
                    accounts = listOf(
                        GlucoseAccountItemUi(account = self, hasShareCredentials = true),
                        GlucoseAccountItemUi(account = maya, hasShareCredentials = true),
                    ),
                ),
                nowMillis = now,
                onClick = {},
            )
        }
    }
}

@Preview(name = "DECK Glucose — Multi-Account (Pilot)")
@Composable
private fun DeckGlucoseMultiAccountPilotPreview() {
    val now = 1_700_000_000_000L
    val self = GlucoseAccount.self()
    val maya = GlucoseAccount.other(displayName = "Maya", id = "acct_maya")
    CompositionLocalProvider(LocalNeonTheme provides NeonThemeData.pilot()) {
        Box(
            modifier = Modifier
                .background(NeonThemeData.pilot().canvas)
                .padding(12.dp),
        ) {
            DeckGlucoseCard(
                uiState = GlucoseUiState(
                    latest = GlucoseReading(
                        value = 188,
                        timestamp = now - 4 * 60_000L,
                        trend = Trend.FortyFiveUp,
                        subjectId = maya.subjectId,
                    ),
                    isFollowing = true,
                    rule = AlarmRule(),
                    isLoading = false,
                    activeSubject = maya.toGlucoseSubject(),
                    knownSubjects = listOf(self.toGlucoseSubject(), maya.toGlucoseSubject()),
                    accounts = listOf(
                        GlucoseAccountItemUi(account = self, hasShareCredentials = true),
                        GlucoseAccountItemUi(account = maya, hasShareCredentials = true),
                    ),
                ),
                nowMillis = now,
                onClick = {},
            )
        }
    }
}
