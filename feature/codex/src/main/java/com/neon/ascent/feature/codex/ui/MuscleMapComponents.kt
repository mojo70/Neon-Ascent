package com.neon.ascent.feature.codex.ui

import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.StrokeJoin
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.tooling.preview.Preview
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.neon.ascent.core.common.LocalNeonTheme
import com.neon.ascent.core.common.NeonThemeData
import com.neon.ascent.core.common.VisualMode
import com.neon.ascent.core.domain.workout.models.ImbalanceAxis
import com.neon.ascent.core.domain.workout.models.ImbalanceCallout
import com.neon.ascent.core.domain.workout.models.ImbalanceDirection
import com.neon.ascent.core.domain.workout.models.KineticChain
import com.neon.ascent.core.domain.workout.models.MuscleMapSnapshot
import com.neon.ascent.core.domain.workout.models.MuscleRegion
import com.neon.ascent.core.domain.workout.models.MuscleRegionHeat
import java.util.Locale
import kotlin.math.PI
import kotlin.math.cos
import kotlin.math.roundToInt
import kotlin.math.sin

/**
 * Sub-panel switcher mounted inside OPS_LOG (never a fifth top-level Codex wing).
 * Strictly theme-token driven across CYBER / STEVE / PILOT modes.
 */
@Composable
fun OpsLogSubPanelSwitcher(
    selectedSubPanel: CodexOpsLogSubPanel,
    onSubPanelSelected: (CodexOpsLogSubPanel) -> Unit,
    modifier: Modifier = Modifier
) {
    val theme = LocalNeonTheme.current
    Row(
        modifier = modifier
            .fillMaxWidth()
            .background(theme.surface, RoundedCornerShape(4.dp))
            .border(1.dp, theme.hairline, RoundedCornerShape(4.dp))
            .padding(2.dp)
            .semantics { contentDescription = "OPS_LOG_SUB_PANEL_SWITCHER" },
        horizontalArrangement = Arrangement.spacedBy(4.dp)
    ) {
        CodexOpsLogSubPanel.entries.forEach { panel ->
            val isSelected = selectedSubPanel == panel
            val bgColor = when {
                isSelected && theme.mode == VisualMode.STEVE -> theme.ink
                isSelected -> theme.accent.copy(alpha = 0.16f)
                else -> Color.Transparent
            }
            val borderColor = if (isSelected) theme.accent else Color.Transparent
            val textColor = when {
                isSelected && theme.mode == VisualMode.STEVE -> theme.canvas
                isSelected -> theme.accent
                else -> theme.inkMuted
            }

            Box(
                modifier = Modifier
                    .weight(1f)
                    .height(30.dp)
                    .clip(RoundedCornerShape(3.dp))
                    .background(bgColor)
                    .border(1.dp, borderColor, RoundedCornerShape(3.dp))
                    .clickable { onSubPanelSelected(panel) }
                    .semantics { contentDescription = "OPS_LOG_PANEL_${panel.name}" },
                contentAlignment = Alignment.Center
            ) {
                Text(
                    text = panel.label,
                    color = textColor,
                    fontSize = 10.sp,
                    fontWeight = if (isSelected) FontWeight.Bold else FontWeight.Medium,
                    fontFamily = FontFamily.Monospace,
                    letterSpacing = 1.sp
                )
            }
        }
    }
}

/**
 * Dedicated read-only Muscle Map panel under OPS_LOG.
 * Displays radial volume heat, canonical muscle-group volume breakdown, and rolling-baseline
 * imbalance callouts. Uses LocalNeonTheme tokens only.
 */
@Composable
fun MuscleMapPanel(
    snapshot: MuscleMapSnapshot?,
    selectedPeriod: CodexPeriod,
    preferNativeOverHeavy: Boolean,
    isImperial: Boolean,
    onPeriodSelected: (CodexPeriod) -> Unit,
    onTogglePreferNativeOverHeavy: () -> Unit,
    modifier: Modifier = Modifier
) {
    val theme = LocalNeonTheme.current
    val unitLabel = if (isImperial) "lbs" else "kg"

    Column(
        modifier = modifier
            .fillMaxSize()
            .verticalScroll(rememberScrollState())
            .padding(horizontal = 16.dp, vertical = 12.dp),
        verticalArrangement = Arrangement.spacedBy(16.dp)
    ) {
        // Header + Period chips + optional HEAVY source badge
        MuscleMapHeaderCard(
            selectedPeriod = selectedPeriod,
            preferNativeOverHeavy = preferNativeOverHeavy,
            includesHeavyData = snapshot?.includesHeavyData == true,
            totalVolumeLoad = snapshot?.totalVolumeLoad ?: 0.0,
            totalWorkingSets = snapshot?.totalWorkingSets ?: 0,
            unitLabel = unitLabel,
            onPeriodSelected = onPeriodSelected,
            onTogglePreferNativeOverHeavy = onTogglePreferNativeOverHeavy
        )

        if (snapshot == null || snapshot.totalWorkingSets == 0 || snapshot.totalVolumeLoad <= 0.0) {
            Surface(
                modifier = Modifier.fillMaxWidth(),
                color = theme.surface,
                shape = RoundedCornerShape(6.dp),
                border = BorderStroke(1.dp, theme.hairline)
            ) {
                Column(modifier = Modifier.padding(16.dp)) {
                    Text(
                        text = "RADIAL_VOLUME_HEAT // ${selectedPeriod.label}",
                        color = theme.ink,
                        fontSize = 10.sp,
                        fontWeight = FontWeight.Bold,
                        fontFamily = FontFamily.Monospace,
                        letterSpacing = 1.sp
                    )
                    Spacer(modifier = Modifier.height(10.dp))
                    Text(
                        text = "No completed working sets logged in ${selectedPeriod.label}. Volume heat and rolling-baseline balance ratios populate automatically once sets are recorded.",
                        color = theme.inkMuted,
                        fontSize = 11.sp,
                        fontFamily = FontFamily.Monospace
                    )
                }
            }
            Spacer(modifier = Modifier.height(48.dp))
            return@Column
        }

        // Radial Volume Heat Map
        RadialMuscleHeatCard(
            snapshot = snapshot,
            unitLabel = unitLabel
        )

        // Imbalance Callouts (relative to user's own rolling baseline)
        ImbalanceCalloutsCard(
            snapshot = snapshot,
            selectedPeriod = selectedPeriod,
            unitLabel = unitLabel
        )

        // Canonical Region Breakdown (all trained regions + quiet summary of untrained regions)
        MuscleRegionBreakdownCard(
            regionHeats = snapshot.regionHeats,
            unitLabel = unitLabel
        )

        Spacer(modifier = Modifier.height(56.dp))
    }
}

@Composable
private fun MuscleMapHeaderCard(
    selectedPeriod: CodexPeriod,
    preferNativeOverHeavy: Boolean,
    includesHeavyData: Boolean,
    totalVolumeLoad: Double,
    totalWorkingSets: Int,
    unitLabel: String,
    onPeriodSelected: (CodexPeriod) -> Unit,
    onTogglePreferNativeOverHeavy: () -> Unit
) {
    val theme = LocalNeonTheme.current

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
                    text = "MUSCLE_MAP // VOLUME_HEAT",
                    color = theme.ink,
                    fontSize = 11.sp,
                    fontWeight = FontWeight.Bold,
                    fontFamily = FontFamily.Monospace,
                    letterSpacing = 1.2.sp
                )
                if (includesHeavyData) {
                    MuscleMapHeavyBadge()
                }
            }

            Spacer(modifier = Modifier.height(6.dp))

            // Period chips: 7D / 30D / 90D / YTD / ALL
            LazyRow(
                horizontalArrangement = Arrangement.spacedBy(6.dp),
                modifier = Modifier.fillMaxWidth()
            ) {
                items(CodexPeriod.entries) { period ->
                    MuscleMapChip(
                        label = period.label,
                        selected = period == selectedPeriod,
                        onClick = { onPeriodSelected(period) },
                        semanticsTag = "MUSCLE_MAP_PERIOD_${period.label}"
                    )
                }
            }

            Spacer(modifier = Modifier.height(2.dp))

            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically
            ) {
                MuscleMapChip(
                    label = if (preferNativeOverHeavy) "PREFER NATIVE: ON" else "PREFER NATIVE: OFF",
                    selected = preferNativeOverHeavy,
                    onClick = onTogglePreferNativeOverHeavy,
                    semanticsTag = "MUSCLE_MAP_PREFER_NATIVE"
                )
                Text(
                    text = "${formatVolumeLoad(totalVolumeLoad)} $unitLabel · ${totalWorkingSets}s",
                    color = theme.inkMuted,
                    fontSize = 10.sp,
                    fontWeight = FontWeight.Bold,
                    fontFamily = FontFamily.Monospace
                )
            }
        }
    }
}

internal data class RadialSectorHeat(
    val label: String,
    val volumeLoad: Double,
    val relativeHeat: Float,
    val shareOfTotal: Float
)

internal fun buildRadialSectors(snapshot: MuscleMapSnapshot): List<RadialSectorHeat> {
    val volumeByRegion = snapshot.regionHeats.associate { it.region to it.volumeLoad }

    fun sumOfRegions(vararg regions: MuscleRegion): Double =
        regions.sumOf { volumeByRegion[it] ?: 0.0 }

    val raw = listOf(
        "CHEST" to sumOfRegions(MuscleRegion.CHEST),
        "DELTS" to sumOfRegions(
            MuscleRegion.SHOULDERS_ANTERIOR,
            MuscleRegion.SHOULDERS_LATERAL,
            MuscleRegion.REAR_DELTS
        ),
        "ARMS" to sumOfRegions(MuscleRegion.BICEPS, MuscleRegion.TRICEPS, MuscleRegion.FOREARMS),
        "CORE" to sumOfRegions(MuscleRegion.CORE),
        "QUADS" to sumOfRegions(MuscleRegion.QUADS),
        "CALVES" to sumOfRegions(MuscleRegion.CALVES),
        "HAMS/GLUTE" to sumOfRegions(MuscleRegion.HAMSTRINGS, MuscleRegion.GLUTES),
        "BACK" to sumOfRegions(MuscleRegion.LATS, MuscleRegion.UPPER_BACK, MuscleRegion.LOWER_BACK)
    )

    val maxVol = raw.maxOfOrNull { it.second }?.takeIf { it > 0.0 } ?: 1.0
    val totalVol = snapshot.totalVolumeLoad.takeIf { it > 0.0 } ?: 1.0

    return raw.map { (label, vol) ->
        RadialSectorHeat(
            label = label,
            volumeLoad = vol,
            relativeHeat = (vol / maxVol).toFloat().coerceIn(0f, 1f),
            shareOfTotal = (vol / totalVol).toFloat().coerceIn(0f, 1f)
        )
    }
}

@Composable
private fun RadialMuscleHeatCard(
    snapshot: MuscleMapSnapshot,
    unitLabel: String
) {
    val theme = LocalNeonTheme.current
    val sectors = buildRadialSectors(snapshot)

    Surface(
        modifier = Modifier.fillMaxWidth(),
        color = theme.surface,
        shape = RoundedCornerShape(6.dp),
        border = BorderStroke(1.dp, theme.hairline)
    ) {
        Column(modifier = Modifier.padding(14.dp)) {
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically
            ) {
                Text(
                    text = "RADIAL_VOLUME_HEAT",
                    color = theme.ink,
                    fontSize = 10.sp,
                    fontWeight = FontWeight.Bold,
                    fontFamily = FontFamily.Monospace,
                    letterSpacing = 1.sp
                )
                Text(
                    text = "WEIGHT × REPS SHARE",
                    color = theme.inkMuted,
                    fontSize = 8.sp,
                    fontFamily = FontFamily.Monospace
                )
            }

            Spacer(modifier = Modifier.height(10.dp))

            // Compass layout: top label, middle row (left labels + radial canvas + right labels), bottom label
            Column(
                modifier = Modifier
                    .fillMaxWidth()
                    .background(theme.surfaceRaised, RoundedCornerShape(4.dp))
                    .border(1.dp, theme.hairline, RoundedCornerShape(4.dp))
                    .padding(vertical = 12.dp, horizontal = 8.dp),
                horizontalAlignment = Alignment.CenterHorizontally
            ) {
                // Top: CHEST (0)
                RadialSectorLabel(sectors[0], Alignment.CenterHorizontally)

                Spacer(modifier = Modifier.height(4.dp))

                Row(
                    modifier = Modifier.fillMaxWidth(),
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    // Left column: BACK (7), HAMS/GLUTE (6), CALVES (5)
                    Column(
                        modifier = Modifier.width(80.dp),
                        verticalArrangement = Arrangement.spacedBy(26.dp),
                        horizontalAlignment = Alignment.End
                    ) {
                        RadialSectorLabel(sectors[7], Alignment.End)
                        RadialSectorLabel(sectors[6], Alignment.End)
                        RadialSectorLabel(sectors[5], Alignment.End)
                    }

                    // Center radial heat canvas
                    Box(
                        modifier = Modifier
                            .weight(1f)
                            .height(190.dp),
                        contentAlignment = Alignment.Center
                    ) {
                        RadialHeatCanvas(
                            sectors = sectors,
                            theme = theme,
                            modifier = Modifier.size(180.dp)
                        )
                        Column(horizontalAlignment = Alignment.CenterHorizontally) {
                            Text(
                                text = formatVolumeLoad(snapshot.totalVolumeLoad),
                                color = theme.ink,
                                fontSize = 12.sp,
                                fontWeight = FontWeight.Black,
                                fontFamily = FontFamily.Monospace
                            )
                            Text(
                                text = unitLabel.uppercase(Locale.US),
                                color = theme.inkMuted,
                                fontSize = 8.sp,
                                fontFamily = FontFamily.Monospace
                            )
                        }
                    }

                    // Right column: DELTS (1), ARMS (2), CORE (3)
                    Column(
                        modifier = Modifier.width(80.dp),
                        verticalArrangement = Arrangement.spacedBy(26.dp),
                        horizontalAlignment = Alignment.Start
                    ) {
                        RadialSectorLabel(sectors[1], Alignment.Start)
                        RadialSectorLabel(sectors[2], Alignment.Start)
                        RadialSectorLabel(sectors[3], Alignment.Start)
                    }
                }

                Spacer(modifier = Modifier.height(4.dp))

                // Bottom: QUADS (4)
                RadialSectorLabel(sectors[4], Alignment.CenterHorizontally)
            }
        }
    }
}

@Composable
private fun RadialSectorLabel(
    sector: RadialSectorHeat,
    alignment: Alignment.Horizontal
) {
    val theme = LocalNeonTheme.current
    val pct = (sector.shareOfTotal * 100f).roundToInt()
    Column(horizontalAlignment = alignment) {
        Text(
            text = sector.label,
            color = if (sector.volumeLoad > 0.0) theme.ink else theme.inkMuted,
            fontSize = 8.sp,
            fontWeight = FontWeight.Bold,
            fontFamily = FontFamily.Monospace,
            maxLines = 1,
            overflow = TextOverflow.Ellipsis
        )
        Text(
            text = if (sector.volumeLoad > 0.0) "$pct%" else "—",
            color = if (sector.relativeHeat >= 0.65f) theme.accent else theme.inkMuted,
            fontSize = 9.sp,
            fontWeight = if (sector.relativeHeat >= 0.65f) FontWeight.Black else FontWeight.Medium,
            fontFamily = FontFamily.Monospace
        )
    }
}

@Composable
private fun RadialHeatCanvas(
    sectors: List<RadialSectorHeat>,
    theme: NeonThemeData,
    modifier: Modifier = Modifier
) {
    Canvas(modifier = modifier) {
        val count = sectors.size
        if (count == 0) return@Canvas

        val center = Offset(size.width / 2f, size.height / 2f)
        val maxRadius = (minOf(size.width, size.height) / 2f) - 8.dp.toPx()
        val innerRadius = maxRadius * 0.28f
        val sweepDeg = 360f / count

        // Concentric reference rings
        listOf(0.28f, 0.52f, 0.76f, 1.0f).forEach { frac ->
            drawCircle(
                color = theme.grid,
                radius = maxRadius * frac,
                center = center,
                style = Stroke(width = 1.dp.toPx())
            )
        }

        // Radial spokes & heat wedges
        sectors.forEachIndexed { idx, sector ->
            val centerAngleDeg = -90f + idx * sweepDeg
            val startAngleDeg = centerAngleDeg - sweepDeg * 0.42f
            val wedgeSweep = sweepDeg * 0.84f

            // Spoke line
            val rad = centerAngleDeg * (PI / 180.0)
            val spokeEnd = Offset(
                x = center.x + (maxRadius * cos(rad)).toFloat(),
                y = center.y + (maxRadius * sin(rad)).toFloat()
            )
            drawLine(
                color = theme.grid,
                start = center,
                end = spokeEnd,
                strokeWidth = 1.dp.toPx()
            )

            // Filled heat wedge scaled by relativeHeat
            if (sector.relativeHeat > 0f) {
                val wedgeRadius = innerRadius + (maxRadius - innerRadius) * sector.relativeHeat
                val alpha = when (theme.mode) {
                    VisualMode.STEVE -> 0.12f + sector.relativeHeat * 0.42f
                    VisualMode.PILOT -> 0.14f + sector.relativeHeat * 0.36f
                    VisualMode.CYBER -> 0.14f + sector.relativeHeat * 0.34f
                }
                drawArc(
                    color = theme.accent.copy(alpha = alpha),
                    startAngle = startAngleDeg,
                    sweepAngle = wedgeSweep,
                    useCenter = true,
                    topLeft = Offset(center.x - wedgeRadius, center.y - wedgeRadius),
                    size = Size(wedgeRadius * 2f, wedgeRadius * 2f)
                )
            }
        }

        // Connecting radar polygon across sector peaks
        val polygonPath = Path().apply {
            sectors.forEachIndexed { idx, sector ->
                val angleRad = (-90.0 + idx * sweepDeg) * (PI / 180.0)
                val r = innerRadius + (maxRadius - innerRadius) * sector.relativeHeat
                val pt = Offset(
                    x = center.x + (r * cos(angleRad)).toFloat(),
                    y = center.y + (r * sin(angleRad)).toFloat()
                )
                if (idx == 0) moveTo(pt.x, pt.y) else lineTo(pt.x, pt.y)
            }
            close()
        }

        if (theme.glowEnabled) {
            drawPath(
                path = polygonPath,
                color = theme.accent.copy(alpha = 0.22f),
                style = Stroke(
                    width = 5.dp.toPx(),
                    cap = StrokeCap.Round,
                    join = StrokeJoin.Round
                )
            )
        }

        drawPath(
            path = polygonPath,
            color = theme.accent,
            style = Stroke(
                width = 1.8.dp.toPx(),
                cap = StrokeCap.Round,
                join = StrokeJoin.Round
            )
        )

        // Vertex markers on active sectors
        sectors.forEachIndexed { idx, sector ->
            if (sector.relativeHeat > 0f) {
                val angleRad = (-90.0 + idx * sweepDeg) * (PI / 180.0)
                val r = innerRadius + (maxRadius - innerRadius) * sector.relativeHeat
                val pt = Offset(
                    x = center.x + (r * cos(angleRad)).toFloat(),
                    y = center.y + (r * sin(angleRad)).toFloat()
                )
                drawCircle(
                    color = theme.accent,
                    radius = 2.8.dp.toPx(),
                    center = pt
                )
            }
        }

        // Inner hub mask for crisp center readout
        drawCircle(
            color = theme.surfaceRaised,
            radius = innerRadius,
            center = center
        )
        drawCircle(
            color = theme.hairline,
            radius = innerRadius,
            center = center,
            style = Stroke(width = 1.dp.toPx())
        )
    }
}

@Composable
private fun ImbalanceCalloutsCard(
    snapshot: MuscleMapSnapshot,
    selectedPeriod: CodexPeriod,
    unitLabel: String
) {
    val theme = LocalNeonTheme.current

    Surface(
        modifier = Modifier.fillMaxWidth(),
        color = theme.surface,
        shape = RoundedCornerShape(6.dp),
        border = BorderStroke(1.dp, theme.hairline)
    ) {
        Column(modifier = Modifier.padding(14.dp)) {
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically
            ) {
                Text(
                    text = "BALANCE_CALLOUTS // VS_OWN_BASELINE",
                    color = theme.ink,
                    fontSize = 10.sp,
                    fontWeight = FontWeight.Bold,
                    fontFamily = FontFamily.Monospace,
                    letterSpacing = 1.sp
                )
                Text(
                    text = when {
                        selectedPeriod == CodexPeriod.ALL -> "ALL-TIME"
                        snapshot.hasBaselineData -> "PRIOR ${selectedPeriod.label}"
                        else -> "NO PRIOR"
                    },
                    color = theme.inkMuted,
                    fontSize = 8.sp,
                    fontFamily = FontFamily.Monospace
                )
            }

            Spacer(modifier = Modifier.height(10.dp))

            Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
                snapshot.callouts.forEach { callout ->
                    ImbalanceCalloutRow(
                        callout = callout,
                        unitLabel = unitLabel
                    )
                }

                if (!snapshot.hasUnilateralData) {
                    Box(
                        modifier = Modifier
                            .fillMaxWidth()
                            .background(theme.surfaceRaised, RoundedCornerShape(4.dp))
                            .border(1.dp, theme.hairline, RoundedCornerShape(4.dp))
                            .padding(horizontal = 10.dp, vertical = 8.dp)
                    ) {
                        Text(
                            text = "UNILATERAL vs BILATERAL · No unilateral working sets logged in ${selectedPeriod.label}.",
                            color = theme.inkMuted,
                            fontSize = 9.sp,
                            fontFamily = FontFamily.Monospace
                        )
                    }
                }
            }
        }
    }
}

@Composable
private fun ImbalanceCalloutRow(
    callout: ImbalanceCallout,
    unitLabel: String
) {
    val theme = LocalNeonTheme.current
    val isShifted = callout.direction == ImbalanceDirection.SHIFTED_PRIMARY ||
        callout.direction == ImbalanceDirection.SHIFTED_SECONDARY
    val highlightColor = when {
        isShifted && theme.mode != VisualMode.STEVE -> theme.accentDanger
        isShifted -> theme.ink
        callout.direction == ImbalanceDirection.BALANCED_WITH_BASELINE -> theme.accent
        else -> theme.inkMuted
    }

    val totalVol = callout.primaryVolume + callout.secondaryVolume
    val primaryFraction = if (totalVol > 0.0) {
        (callout.primaryVolume / totalVol).toFloat().coerceIn(0f, 1f)
    } else {
        0.5f
    }
    val baselineFraction = callout.baselineRatio?.let { ratio ->
        if (ratio >= 0f) (ratio / (1f + ratio)).coerceIn(0.02f, 0.98f) else null
    }

    Column(
        modifier = Modifier
            .fillMaxWidth()
            .background(theme.surfaceRaised, RoundedCornerShape(4.dp))
            .border(
                width = 1.dp,
                color = if (isShifted) highlightColor.copy(alpha = 0.55f) else theme.hairline,
                shape = RoundedCornerShape(4.dp)
            )
            .padding(10.dp)
            .semantics { contentDescription = "CALLOUT_${callout.axis.name}" }
    ) {
        Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.SpaceBetween,
            verticalAlignment = Alignment.CenterVertically
        ) {
            Text(
                text = callout.label,
                color = theme.ink,
                fontSize = 10.sp,
                fontWeight = FontWeight.Bold,
                fontFamily = FontFamily.Monospace
            )
            Text(
                text = formatCalloutStatusTag(callout),
                color = highlightColor,
                fontSize = 8.sp,
                fontWeight = FontWeight.Bold,
                fontFamily = FontFamily.Monospace,
                modifier = Modifier
                    .background(theme.surface, RoundedCornerShape(3.dp))
                    .border(
                        1.dp,
                        if (isShifted) highlightColor.copy(alpha = 0.55f) else theme.hairline,
                        RoundedCornerShape(3.dp)
                    )
                    .padding(horizontal = 5.dp, vertical = 2.dp)
            )
        }

        Spacer(modifier = Modifier.height(6.dp))

        // Side labels with volume load
        Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.SpaceBetween
        ) {
            Text(
                text = "${callout.primarySideLabel.uppercase(Locale.US)} ${formatVolumeLoad(callout.primaryVolume)} $unitLabel",
                color = theme.inkMuted,
                fontSize = 9.sp,
                fontFamily = FontFamily.Monospace
            )
            Text(
                text = "${formatVolumeLoad(callout.secondaryVolume)} $unitLabel ${callout.secondarySideLabel.uppercase(Locale.US)}",
                color = theme.inkMuted,
                fontSize = 9.sp,
                fontFamily = FontFamily.Monospace
            )
        }

        Spacer(modifier = Modifier.height(5.dp))

        // Split balance indicator bar with baseline tick marker
        Canvas(
            modifier = Modifier
                .fillMaxWidth()
                .height(10.dp)
        ) {
            val barH = 6.dp.toPx()
            val barTop = (size.height - barH) / 2f

            // Secondary background track
            drawRect(
                color = theme.grid,
                topLeft = Offset(0f, barTop),
                size = Size(size.width, barH)
            )

            // Primary fill segment
            if (totalVol > 0.0) {
                drawRect(
                    color = if (isShifted && theme.mode != VisualMode.STEVE) {
                        theme.accentDanger.copy(alpha = 0.75f)
                    } else {
                        theme.accent.copy(alpha = if (theme.mode == VisualMode.STEVE) 0.85f else 0.70f)
                    },
                    topLeft = Offset(0f, barTop),
                    size = Size(size.width * primaryFraction, barH)
                )
            }

            // Center 50/50 hairline reference
            drawLine(
                color = theme.hairline,
                start = Offset(size.width / 2f, barTop),
                end = Offset(size.width / 2f, barTop + barH),
                strokeWidth = 1.dp.toPx()
            )

            // Rolling baseline tick mark (when prior baseline exists)
            if (baselineFraction != null) {
                val tickX = size.width * baselineFraction
                drawLine(
                    color = theme.ink,
                    start = Offset(tickX, 0f),
                    end = Offset(tickX, size.height),
                    strokeWidth = 2.dp.toPx()
                )
            }
        }

        Spacer(modifier = Modifier.height(6.dp))

        // Ratio metrics + short baseline-relative summary copy
        Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.SpaceBetween,
            verticalAlignment = Alignment.CenterVertically
        ) {
            Text(
                text = formatRatioLine(callout),
                color = theme.ink,
                fontSize = 9.sp,
                fontWeight = FontWeight.Bold,
                fontFamily = FontFamily.Monospace
            )
            callout.deltaVsBaselinePercent?.let { delta ->
                val sign = if (delta >= 0f) "+" else ""
                Text(
                    text = "$sign${delta.roundToInt()}% vs base",
                    color = highlightColor,
                    fontSize = 9.sp,
                    fontWeight = FontWeight.Bold,
                    fontFamily = FontFamily.Monospace
                )
            }
        }

        Spacer(modifier = Modifier.height(2.dp))

        Text(
            text = callout.summaryText,
            color = theme.inkMuted,
            fontSize = 9.sp,
            fontFamily = FontFamily.Monospace
        )
    }
}

@Composable
private fun MuscleRegionBreakdownCard(
    regionHeats: List<MuscleRegionHeat>,
    unitLabel: String
) {
    val theme = LocalNeonTheme.current
    val activeRegions = regionHeats.filter { it.volumeLoad > 0.0 }
    val untouchedRegions = regionHeats.filter { it.volumeLoad <= 0.0 }

    Surface(
        modifier = Modifier.fillMaxWidth(),
        color = theme.surface,
        shape = RoundedCornerShape(6.dp),
        border = BorderStroke(1.dp, theme.hairline)
    ) {
        Column(modifier = Modifier.padding(14.dp)) {
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically
            ) {
                Text(
                    text = "REGION_HEAT_BREAKDOWN",
                    color = theme.ink,
                    fontSize = 10.sp,
                    fontWeight = FontWeight.Bold,
                    fontFamily = FontFamily.Monospace,
                    letterSpacing = 1.sp
                )
                Text(
                    text = "${activeRegions.size}/${regionHeats.size} GROUPS",
                    color = theme.inkMuted,
                    fontSize = 8.sp,
                    fontFamily = FontFamily.Monospace
                )
            }

            Spacer(modifier = Modifier.height(10.dp))

            Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                activeRegions.forEach { item ->
                    val sharePct = (item.shareOfTotal * 100f).roundToInt()
                    val chainTag = when (item.region.chain) {
                        KineticChain.ANTERIOR -> "ANT"
                        KineticChain.POSTERIOR -> "POST"
                        KineticChain.NEUTRAL -> ""
                    }
                    Column(modifier = Modifier.fillMaxWidth()) {
                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            horizontalArrangement = Arrangement.SpaceBetween,
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            Row(
                                verticalAlignment = Alignment.CenterVertically,
                                horizontalArrangement = Arrangement.spacedBy(6.dp)
                            ) {
                                Text(
                                    text = item.region.displayName.uppercase(Locale.US),
                                    color = theme.ink,
                                    fontSize = 10.sp,
                                    fontWeight = FontWeight.Bold,
                                    fontFamily = FontFamily.Monospace
                                )
                                if (chainTag.isNotEmpty()) {
                                    Text(
                                        text = chainTag,
                                        color = theme.inkMuted,
                                        fontSize = 8.sp,
                                        fontFamily = FontFamily.Monospace
                                    )
                                }
                            }
                            Text(
                                text = "${formatVolumeLoad(item.volumeLoad)} $unitLabel · $sharePct% · ${item.setCount}s",
                                color = theme.inkMuted,
                                fontSize = 9.sp,
                                fontFamily = FontFamily.Monospace
                            )
                        }

                        Spacer(modifier = Modifier.height(3.dp))

                        Box(
                            modifier = Modifier
                                .fillMaxWidth()
                                .height(6.dp)
                                .background(theme.grid, RoundedCornerShape(2.dp))
                        ) {
                            val barAlpha = when (theme.mode) {
                                VisualMode.STEVE -> 0.35f + item.relativeHeat * 0.65f
                                else -> 0.30f + item.relativeHeat * 0.70f
                            }
                            Box(
                                modifier = Modifier
                                    .fillMaxWidth(item.relativeHeat.coerceIn(0.03f, 1f))
                                    .height(6.dp)
                                    .background(
                                        theme.accent.copy(alpha = barAlpha),
                                        RoundedCornerShape(2.dp)
                                    )
                            )
                        }
                    }
                }
            }

            if (untouchedRegions.isNotEmpty()) {
                Spacer(modifier = Modifier.height(12.dp))
                Text(
                    text = "NO VOLUME IN WINDOW: ${untouchedRegions.joinToString(" · ") { it.region.shortLabel }}",
                    color = theme.inkMuted,
                    fontSize = 8.sp,
                    fontFamily = FontFamily.Monospace,
                    textAlign = TextAlign.Start
                )
            }
        }
    }
}

@Composable
private fun MuscleMapChip(
    label: String,
    selected: Boolean,
    onClick: () -> Unit,
    semanticsTag: String
) {
    val theme = LocalNeonTheme.current
    val bgColor = if (selected) {
        if (theme.mode == VisualMode.STEVE) theme.ink else theme.accent.copy(alpha = 0.16f)
    } else {
        theme.surfaceRaised
    }
    val borderColor = if (selected) theme.accent else theme.hairline
    val textColor = if (selected) {
        if (theme.mode == VisualMode.STEVE) theme.canvas else theme.accent
    } else {
        theme.inkMuted
    }

    Surface(
        onClick = onClick,
        shape = RoundedCornerShape(4.dp),
        color = bgColor,
        border = BorderStroke(1.dp, borderColor),
        modifier = Modifier.semantics { contentDescription = semanticsTag }
    ) {
        Text(
            text = label,
            color = textColor,
            fontSize = 9.sp,
            fontWeight = FontWeight.Bold,
            fontFamily = FontFamily.Monospace,
            modifier = Modifier.padding(horizontal = 8.dp, vertical = 5.dp)
        )
    }
}

@Composable
private fun MuscleMapHeavyBadge() {
    val theme = LocalNeonTheme.current
    Text(
        text = "HEAVY",
        color = theme.inkMuted,
        fontSize = 8.sp,
        fontWeight = FontWeight.Bold,
        fontFamily = FontFamily.Monospace,
        modifier = Modifier
            .background(theme.surfaceRaised, RoundedCornerShape(3.dp))
            .border(1.dp, theme.hairline, RoundedCornerShape(3.dp))
            .padding(horizontal = 5.dp, vertical = 2.dp)
    )
}

internal fun formatVolumeLoad(volume: Double): String = when {
    volume >= 1_000_000.0 -> String.format(Locale.US, "%.1fM", volume / 1_000_000.0)
    volume >= 1_000.0 -> String.format(Locale.US, "%.1fk", volume / 1_000.0)
    else -> volume.roundToInt().toString()
}

internal fun formatCalloutStatusTag(callout: ImbalanceCallout): String = when (callout.direction) {
    ImbalanceDirection.BALANCED_WITH_BASELINE -> "ON BASELINE"
    ImbalanceDirection.SHIFTED_PRIMARY -> "↑ ${callout.primarySideLabel.uppercase(Locale.US)}"
    ImbalanceDirection.SHIFTED_SECONDARY -> "↑ ${callout.secondarySideLabel.uppercase(Locale.US)}"
    ImbalanceDirection.NO_BASELINE -> "BASELINE BUILDING"
    ImbalanceDirection.INSUFFICIENT_DATA -> "LOW DATA"
}

internal fun formatRatioLine(callout: ImbalanceCallout): String {
    val cur = callout.currentRatio?.let { String.format(Locale.US, "%.2f:1", it) } ?: "—"
    val base = callout.baselineRatio?.let { String.format(Locale.US, "%.2f:1", it) }
    return if (base != null) {
        "CUR $cur · BASE $base"
    } else {
        "CUR $cur"
    }
}

// --- Sample Data & Dual-Mode Previews ---

private fun sampleMuscleMapSnapshot(): MuscleMapSnapshot {
    val heats = listOf(
        MuscleRegionHeat(MuscleRegion.CHEST, 28_400.0, 0.21f, 1.00f, 18, 14),
        MuscleRegionHeat(MuscleRegion.QUADS, 24_800.0, 0.18f, 0.87f, 15, 12),
        MuscleRegionHeat(MuscleRegion.LATS, 18_200.0, 0.13f, 0.64f, 14, 10),
        MuscleRegionHeat(MuscleRegion.HAMSTRINGS, 14_600.0, 0.11f, 0.51f, 10, 6),
        MuscleRegionHeat(MuscleRegion.GLUTES, 12_200.0, 0.09f, 0.43f, 12, 4),
        MuscleRegionHeat(MuscleRegion.UPPER_BACK, 11_400.0, 0.08f, 0.40f, 12, 6),
        MuscleRegionHeat(MuscleRegion.TRICEPS, 7_600.0, 0.06f, 0.27f, 16, 4),
        MuscleRegionHeat(MuscleRegion.SHOULDERS_ANTERIOR, 6_400.0, 0.05f, 0.23f, 14, 4),
        MuscleRegionHeat(MuscleRegion.BICEPS, 5_100.0, 0.04f, 0.18f, 12, 4),
        MuscleRegionHeat(MuscleRegion.SHOULDERS_LATERAL, 3_600.0, 0.03f, 0.13f, 6, 6),
        MuscleRegionHeat(MuscleRegion.LOWER_BACK, 2_800.0, 0.02f, 0.10f, 8, 0),
        MuscleRegionHeat(MuscleRegion.CORE, 2_100.0, 0.015f, 0.07f, 6, 4),
        MuscleRegionHeat(MuscleRegion.REAR_DELTS, 1_400.0, 0.01f, 0.05f, 4, 2),
        MuscleRegionHeat(MuscleRegion.CALVES, 0.0, 0f, 0f, 0, 0),
        MuscleRegionHeat(MuscleRegion.FOREARMS, 0.0, 0f, 0f, 0, 0)
    )
    val callouts = listOf(
        ImbalanceCallout(
            axis = ImbalanceAxis.PUSH_VS_PULL,
            label = "PUSH vs PULL",
            primarySideLabel = "Push",
            secondarySideLabel = "Pull",
            primaryVolume = 42_400.0,
            secondaryVolume = 31_000.0,
            currentRatio = 1.37f,
            baselineRatio = 1.08f,
            deltaVsBaselinePercent = 26.8f,
            direction = ImbalanceDirection.SHIFTED_PRIMARY,
            summaryText = "Push volume is 27% above your prior baseline ratio."
        ),
        ImbalanceCallout(
            axis = ImbalanceAxis.ANTERIOR_VS_POSTERIOR,
            label = "ANTERIOR vs POSTERIOR",
            primarySideLabel = "Anterior",
            secondarySideLabel = "Posterior",
            primaryVolume = 61_700.0,
            secondaryVolume = 60_600.0,
            currentRatio = 1.02f,
            baselineRatio = 1.00f,
            deltaVsBaselinePercent = 2.0f,
            direction = ImbalanceDirection.BALANCED_WITH_BASELINE,
            summaryText = "Anterior/Posterior volume is tracking close to your baseline."
        ),
        ImbalanceCallout(
            axis = ImbalanceAxis.QUAD_VS_HAM_GLUTE,
            label = "QUAD vs HAM/GLUTE",
            primarySideLabel = "Quads",
            secondarySideLabel = "Ham+Glute",
            primaryVolume = 24_800.0,
            secondaryVolume = 26_800.0,
            currentRatio = 0.93f,
            baselineRatio = 0.95f,
            deltaVsBaselinePercent = -2.1f,
            direction = ImbalanceDirection.BALANCED_WITH_BASELINE,
            summaryText = "Quad vs Ham+Glute ratio aligns with your recent baseline."
        ),
        ImbalanceCallout(
            axis = ImbalanceAxis.UNILATERAL_SHARE,
            label = "UNILATERAL vs BILATERAL",
            primarySideLabel = "Unilateral",
            secondarySideLabel = "Bilateral",
            primaryVolume = 14_200.0,
            secondaryVolume = 124_400.0,
            currentRatio = 0.11f,
            baselineRatio = 0.18f,
            deltaVsBaselinePercent = -38.9f,
            direction = ImbalanceDirection.SHIFTED_SECONDARY,
            summaryText = "Unilateral share dipped 39% below your prior baseline."
        )
    )
    return MuscleMapSnapshot(
        regionHeats = heats,
        totalVolumeLoad = 138_600.0,
        totalWorkingSets = 96,
        callouts = callouts,
        includesHeavyData = true,
        hasBaselineData = true,
        hasUnilateralData = true
    )
}

@Composable
private fun PreviewMuscleMapShowcase(theme: NeonThemeData) {
    CompositionLocalProvider(LocalNeonTheme provides theme) {
        Column(
            modifier = Modifier
                .fillMaxSize()
                .background(theme.canvas)
        ) {
            OpsLogSubPanelSwitcher(
                selectedSubPanel = CodexOpsLogSubPanel.MUSCLE_MAP,
                onSubPanelSelected = {},
                modifier = Modifier.padding(horizontal = 16.dp, vertical = 8.dp)
            )
            MuscleMapPanel(
                snapshot = sampleMuscleMapSnapshot(),
                selectedPeriod = CodexPeriod.THIRTY_DAYS,
                preferNativeOverHeavy = true,
                isImperial = true,
                onPeriodSelected = {},
                onTogglePreferNativeOverHeavy = {}
            )
        }
    }
}

@Preview(name = "Muscle Map - CYBER", widthDp = 390, heightDp = 1280)
@Composable
fun MuscleMapCyberPreview() {
    PreviewMuscleMapShowcase(NeonThemeData.cyber())
}

@Preview(name = "Muscle Map - STEVE", widthDp = 390, heightDp = 1280)
@Composable
fun MuscleMapStevePreview() {
    PreviewMuscleMapShowcase(NeonThemeData.steve())
}

@Preview(name = "Muscle Map - PILOT", widthDp = 390, heightDp = 1280)
@Composable
fun MuscleMapPilotPreview() {
    PreviewMuscleMapShowcase(NeonThemeData.pilot())
}
