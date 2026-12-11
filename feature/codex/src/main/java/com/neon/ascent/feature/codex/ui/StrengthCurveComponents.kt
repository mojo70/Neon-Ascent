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
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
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
import androidx.compose.ui.graphics.PathEffect
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.StrokeJoin
import androidx.compose.ui.graphics.drawscope.DrawScope
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.tooling.preview.Preview
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.neon.ascent.core.common.LocalNeonTheme
import com.neon.ascent.core.common.NeonThemeData
import com.neon.ascent.core.common.VisualMode
import com.neon.ascent.core.domain.workout.models.ProgressionRate
import com.neon.ascent.core.domain.workout.models.SessionSource
import com.neon.ascent.core.domain.workout.models.StallSignal
import com.neon.ascent.core.domain.workout.models.StrengthCurvePoint
import com.neon.ascent.core.domain.workout.models.StrengthCurveSeries
import java.time.LocalDate
import java.time.format.DateTimeFormatter
import java.util.Locale
import kotlin.math.abs
import kotlin.math.roundToInt

private val CURVE_DATE_FORMAT: DateTimeFormatter = DateTimeFormatter.ofPattern("M/d")

/**
 * Compact multi-lift sparkline grid surfaced on the OPS_LOG hub.
 * Read-only, theme-token driven across CYBER / STEVE / PILOT modes.
 */
@Composable
fun MajorLiftSparklinesCard(
    curves: List<StrengthCurveSeries>,
    repCap: Int?,
    preferNativeOverHeavy: Boolean,
    isImperial: Boolean,
    onSelectExercise: (String) -> Unit,
    modifier: Modifier = Modifier
) {
    val theme = LocalNeonTheme.current
    val unitLabel = if (isImperial) "lbs" else "kg"
    val anyHeavy = curves.any { it.includesHeavyData }

    Surface(
        modifier = modifier.fillMaxWidth(),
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
                    text = "E1RM_SPARKLINES // MAJOR_LIFTS",
                    color = theme.ink,
                    fontSize = 10.sp,
                    fontWeight = FontWeight.Bold,
                    fontFamily = FontFamily.Monospace,
                    letterSpacing = 1.sp
                )
                Row(
                    horizontalArrangement = Arrangement.spacedBy(6.dp),
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    if (anyHeavy) {
                        CurveBadgePill(
                            text = if (preferNativeOverHeavy) "NATIVE+HEAVY" else "HEAVY"
                        )
                    }
                    CurveBadgePill(
                        text = if (repCap != null) "≤${repCap}R" else "ALL REPS"
                    )
                }
            }

            Spacer(modifier = Modifier.height(10.dp))

            if (curves.isEmpty()) {
                Box(
                    modifier = Modifier
                        .fillMaxWidth()
                        .background(theme.surfaceRaised, RoundedCornerShape(4.dp))
                        .border(1.dp, theme.hairline, RoundedCornerShape(4.dp))
                        .padding(horizontal = 12.dp, vertical = 14.dp)
                ) {
                    Text(
                        text = "Log working sets to plot major-lift estimated 1RM curves.",
                        color = theme.inkMuted,
                        fontSize = 11.sp,
                        fontFamily = FontFamily.Monospace
                    )
                }
            } else {
                val rows = curves.chunked(2)
                Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    rows.forEach { rowItems ->
                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            horizontalArrangement = Arrangement.spacedBy(8.dp)
                        ) {
                            rowItems.forEach { series ->
                                MajorLiftSparklineTile(
                                    series = series,
                                    unitLabel = unitLabel,
                                    onClick = { onSelectExercise(series.exerciseId) },
                                    modifier = Modifier.weight(1f)
                                )
                            }
                            if (rowItems.size == 1) {
                                Spacer(modifier = Modifier.weight(1f))
                            }
                        }
                    }
                }
            }
        }
    }
}

@Composable
private fun MajorLiftSparklineTile(
    series: StrengthCurveSeries,
    unitLabel: String,
    onClick: () -> Unit,
    modifier: Modifier = Modifier
) {
    val theme = LocalNeonTheme.current
    val isStalled = series.stallSignal.isStalled
    val statusColor = when {
        isStalled && theme.mode != VisualMode.STEVE -> theme.accentDanger
        isStalled -> theme.ink
        else -> theme.accent
    }
    val lineColor = if (isStalled && theme.mode != VisualMode.STEVE) {
        theme.accentDanger
    } else {
        theme.accent
    }

    Surface(
        modifier = modifier
            .clip(RoundedCornerShape(4.dp))
            .clickable(onClick = onClick)
            .semantics { contentDescription = "SPARKLINE_${series.exerciseId}" },
        color = theme.surfaceRaised,
        shape = RoundedCornerShape(4.dp),
        border = BorderStroke(
            width = 1.dp,
            color = if (isStalled) statusColor.copy(alpha = 0.55f) else theme.hairline
        )
    ) {
        Column(modifier = Modifier.padding(10.dp)) {
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically
            ) {
                Text(
                    text = series.exerciseName.uppercase(Locale.US),
                    color = theme.ink,
                    fontSize = 10.sp,
                    fontWeight = FontWeight.Bold,
                    fontFamily = FontFamily.Monospace,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                    modifier = Modifier.weight(1f)
                )
                if (series.includesHeavyData) {
                    Spacer(modifier = Modifier.width(4.dp))
                    Text(
                        text = "H",
                        color = theme.inkMuted,
                        fontSize = 8.sp,
                        fontWeight = FontWeight.Bold,
                        fontFamily = FontFamily.Monospace,
                        modifier = Modifier
                            .border(1.dp, theme.hairline, RoundedCornerShape(2.dp))
                            .padding(horizontal = 3.dp, vertical = 1.dp)
                    )
                }
            }

            Spacer(modifier = Modifier.height(2.dp))

            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.Bottom
            ) {
                Text(
                    text = series.latestE1rm?.let { "${formatE1rm(it)} $unitLabel" } ?: "--",
                    color = theme.accent,
                    fontSize = 14.sp,
                    fontWeight = FontWeight.Black,
                    fontFamily = FontFamily.Monospace
                )
                Text(
                    text = "${series.points.size}d",
                    color = theme.inkMuted,
                    fontSize = 9.sp,
                    fontFamily = FontFamily.Monospace
                )
            }

            Spacer(modifier = Modifier.height(6.dp))

            SparklineCanvas(
                points = series.points,
                lineColor = lineColor,
                theme = theme,
                modifier = Modifier
                    .fillMaxWidth()
                    .height(42.dp)
            )

            Spacer(modifier = Modifier.height(6.dp))

            Text(
                text = formatShortTrendCopy(series, unitLabel),
                color = if (isStalled) statusColor else theme.inkMuted,
                fontSize = 9.sp,
                fontWeight = if (isStalled) FontWeight.Bold else FontWeight.Medium,
                fontFamily = FontFamily.Monospace,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis
            )
        }
    }
}

@Composable
private fun SparklineCanvas(
    points: List<StrengthCurvePoint>,
    lineColor: Color,
    theme: NeonThemeData,
    modifier: Modifier = Modifier
) {
    Canvas(modifier = modifier) {
        if (points.isEmpty()) return@Canvas

        val padX = 4.dp.toPx()
        val padY = 5.dp.toPx()
        val plotW = (size.width - padX * 2).coerceAtLeast(1f)
        val plotH = (size.height - padY * 2).coerceAtLeast(1f)

        val minVal = points.minOf { it.e1rm }
        val maxVal = points.maxOf { it.e1rm }
        val rawRange = maxVal - minVal
        val paddedMin = if (rawRange < 1f) minVal - 5f else minVal - rawRange * 0.1f
        val paddedMax = if (rawRange < 1f) maxVal + 5f else maxVal + rawRange * 0.1f
        val range = (paddedMax - paddedMin).coerceAtLeast(1f)

        fun xFor(index: Int): Float = if (points.size == 1) {
            padX + plotW / 2f
        } else {
            padX + (index.toFloat() / (points.size - 1)) * plotW
        }

        fun yFor(value: Float): Float {
            val norm = ((value - paddedMin) / range).coerceIn(0f, 1f)
            return padY + plotH - norm * plotH
        }

        // Subtle mid hairline
        drawLine(
            color = theme.grid,
            start = Offset(0f, padY + plotH / 2f),
            end = Offset(size.width, padY + plotH / 2f),
            strokeWidth = 1.dp.toPx()
        )

        // Soft-deload vertical window shading
        drawDeloadBands(
            points = points,
            xFor = ::xFor,
            plotLeft = padX,
            plotRight = padX + plotW,
            top = 0f,
            bottom = size.height,
            theme = theme
        )

        if (points.size >= 2) {
            val path = Path().apply {
                points.forEachIndexed { idx, point ->
                    val x = xFor(idx)
                    val y = yFor(point.e1rm)
                    if (idx == 0) moveTo(x, y) else lineTo(x, y)
                }
            }

            if (theme.glowEnabled) {
                drawPath(
                    path = path,
                    color = lineColor.copy(alpha = 0.22f),
                    style = Stroke(
                        width = 5.dp.toPx(),
                        cap = StrokeCap.Round,
                        join = StrokeJoin.Round
                    )
                )
            }

            drawPath(
                path = path,
                color = lineColor,
                style = Stroke(
                    width = 1.75.dp.toPx(),
                    cap = StrokeCap.Round,
                    join = StrokeJoin.Round
                )
            )
        }

        // Markers for deload, HEAVY, and latest point
        points.forEachIndexed { idx, point ->
            val center = Offset(xFor(idx), yFor(point.e1rm))
            val isLast = idx == points.lastIndex
            when {
                point.isDeload -> {
                    drawCircle(color = theme.surfaceRaised, radius = 2.6.dp.toPx(), center = center)
                    drawCircle(
                        color = theme.inkMuted,
                        radius = 2.6.dp.toPx(),
                        center = center,
                        style = Stroke(width = 1.2.dp.toPx())
                    )
                }
                point.source == SessionSource.HEAVY -> {
                    drawCircle(color = theme.surfaceRaised, radius = 2.5.dp.toPx(), center = center)
                    drawCircle(
                        color = lineColor,
                        radius = 2.5.dp.toPx(),
                        center = center,
                        style = Stroke(width = 1.2.dp.toPx())
                    )
                }
                isLast || points.size == 1 -> {
                    drawCircle(color = lineColor, radius = 3.dp.toPx(), center = center)
                }
            }
        }
    }
}

/**
 * Full estimated 1RM chart card for the OPS_LOG Exercise Dossier.
 * Supports period switching, native-preferred toggle, rep-cap toggle, soft-deload shading,
 * progression rate, and stall callouts in CYBER / STEVE / PILOT modes.
 */
@Composable
fun ExerciseE1rmCurveCard(
    series: StrengthCurveSeries?,
    selectedPeriod: CodexPeriod,
    preferNativeOverHeavy: Boolean,
    repCap: Int?,
    isImperial: Boolean,
    onPeriodSelected: (CodexPeriod) -> Unit,
    onTogglePreferNativeOverHeavy: () -> Unit,
    onToggleRepCap: () -> Unit,
    modifier: Modifier = Modifier
) {
    val theme = LocalNeonTheme.current
    val unitLabel = if (isImperial) "lbs" else "kg"

    Surface(
        modifier = modifier.fillMaxWidth(),
        color = theme.surface,
        shape = RoundedCornerShape(6.dp),
        border = BorderStroke(1.dp, theme.hairline)
    ) {
        Column(modifier = Modifier.padding(14.dp)) {
            // Header row
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically
            ) {
                Text(
                    text = "ESTIMATED_1RM_CURVE",
                    color = theme.ink,
                    fontSize = 11.sp,
                    fontWeight = FontWeight.Bold,
                    fontFamily = FontFamily.Monospace,
                    letterSpacing = 1.2.sp
                )
                if (series?.includesHeavyData == true) {
                    CurveBadgePill(text = "HEAVY")
                }
            }

            Spacer(modifier = Modifier.height(6.dp))

            // Period chips (reuses CodexPeriod)
            LazyRow(
                horizontalArrangement = Arrangement.spacedBy(6.dp),
                modifier = Modifier.fillMaxWidth()
            ) {
                items(CodexPeriod.entries) { period ->
                    val selected = period == selectedPeriod
                    CurveChip(
                        label = period.label,
                        selected = selected,
                        onClick = { onPeriodSelected(period) },
                        semanticsTag = "DOSSIER_PERIOD_${period.label}"
                    )
                }
            }

            Spacer(modifier = Modifier.height(2.dp))

            // Read-only filter toggles
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.spacedBy(8.dp)
            ) {
                CurveChip(
                    label = if (preferNativeOverHeavy) "PREFER NATIVE: ON" else "PREFER NATIVE: OFF",
                    selected = preferNativeOverHeavy,
                    onClick = onTogglePreferNativeOverHeavy,
                    semanticsTag = "DOSSIER_PREFER_NATIVE"
                )
                CurveChip(
                    label = if (repCap != null) "CAP ≤${repCap}R" else "CAP: ALL REPS",
                    selected = repCap != null,
                    onClick = onToggleRepCap,
                    semanticsTag = "DOSSIER_REP_CAP"
                )
            }

            Spacer(modifier = Modifier.height(8.dp))

            if (series == null || series.points.isEmpty()) {
                val emptyMessage = if (series != null && series.excludedHighRepSetCount > 0 && series.repCap != null) {
                    "${series.excludedHighRepSetCount} working sets exceeded the ≤${series.repCap} rep cap in ${selectedPeriod.label}."
                } else {
                    "No working sets recorded in ${selectedPeriod.label}."
                }
                Box(
                    modifier = Modifier
                        .fillMaxWidth()
                        .background(theme.surfaceRaised, RoundedCornerShape(4.dp))
                        .border(1.dp, theme.hairline, RoundedCornerShape(4.dp))
                        .padding(horizontal = 12.dp, vertical = 18.dp)
                ) {
                    Text(
                        text = emptyMessage,
                        color = theme.inkMuted,
                        fontSize = 11.sp,
                        fontFamily = FontFamily.Monospace
                    )
                }
                return@Column
            }

            // Summary stat strip
            val latestPoint = series.points.lastOrNull()
            val peakPoint = series.points.maxByOrNull { it.e1rm }
            val isStalled = series.stallSignal.isStalled
            val paceColor = when {
                isStalled && theme.mode != VisualMode.STEVE -> theme.accentDanger
                isStalled -> theme.ink
                series.progressionRate.hasEnoughData && series.progressionRate.deltaPer4Weeks > 0f -> theme.accent
                else -> theme.inkMuted
            }

            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.spacedBy(8.dp)
            ) {
                CurveStatTile(
                    label = "LATEST e1RM",
                    value = series.latestE1rm?.let { "${formatE1rm(it)} $unitLabel" } ?: "--",
                    subLabel = latestPoint?.let { "${formatE1rm(it.bestWeight)}×${it.bestReps}" } ?: "",
                    valueColor = theme.accent,
                    modifier = Modifier.weight(1f)
                )
                CurveStatTile(
                    label = "PEAK e1RM",
                    value = series.peakE1rm?.let { "${formatE1rm(it)} $unitLabel" } ?: "--",
                    subLabel = peakPoint?.date?.format(CURVE_DATE_FORMAT) ?: "",
                    valueColor = theme.ink,
                    modifier = Modifier.weight(1f)
                )
                CurveStatTile(
                    label = if (isStalled) "STATUS" else "4-WK PACE",
                    value = formatShortTrendCopy(series, unitLabel),
                    subLabel = if (series.progressionRate.hasEnoughData) {
                        "${series.progressionRate.sessionCount} sess"
                    } else {
                        "${series.points.size} pts"
                    },
                    valueColor = paceColor,
                    modifier = Modifier.weight(1.15f)
                )
            }

            // Stall callout (neutral observational copy, no ERROR language)
            if (isStalled) {
                Spacer(modifier = Modifier.height(10.dp))
                val stallAccent = if (theme.mode == VisualMode.STEVE) theme.ink else theme.accentDanger
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .background(
                            if (theme.mode == VisualMode.STEVE) theme.surfaceRaised else stallAccent.copy(alpha = 0.12f),
                            RoundedCornerShape(4.dp)
                        )
                        .border(1.dp, stallAccent.copy(alpha = 0.55f), RoundedCornerShape(4.dp))
                        .padding(horizontal = 10.dp, vertical = 7.dp),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.SpaceBetween
                ) {
                    Text(
                        text = "STALL FLAG · Flat e1RM across last ${series.stallSignal.sessionsEvaluated} working sessions",
                        color = stallAccent,
                        fontSize = 10.sp,
                        fontWeight = FontWeight.Bold,
                        fontFamily = FontFamily.Monospace
                    )
                }
            }

            Spacer(modifier = Modifier.height(12.dp))

            // Full e1RM chart with Y-axis ticks & X-axis dates
            DossierE1rmChart(
                points = series.points,
                unitLabel = unitLabel,
                isStalled = isStalled,
                theme = theme
            )

            Spacer(modifier = Modifier.height(10.dp))

            // Legend + excluded high-rep footnote
            val hasDeload = series.points.any { it.isDeload }
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically
            ) {
                Row(
                    horizontalArrangement = Arrangement.spacedBy(12.dp),
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    LegendDotItem(
                        label = "NATIVE",
                        fillColor = theme.accent,
                        borderColor = theme.accent,
                        textColor = theme.inkMuted
                    )
                    if (series.includesHeavyData) {
                        LegendDotItem(
                            label = "HEAVY",
                            fillColor = theme.surface,
                            borderColor = theme.accent,
                            textColor = theme.inkMuted
                        )
                    }
                    if (hasDeload) {
                        LegendSwatchItem(
                            label = "SOFT DELOAD",
                            swatchColor = deloadBandColor(theme),
                            borderColor = theme.inkMuted.copy(alpha = 0.5f),
                            textColor = theme.inkMuted
                        )
                    }
                }
                if (series.excludedHighRepSetCount > 0 && series.repCap != null) {
                    Text(
                        text = "${series.excludedHighRepSetCount} >${series.repCap}r excl.",
                        color = theme.inkMuted,
                        fontSize = 9.sp,
                        fontFamily = FontFamily.Monospace
                    )
                }
            }
        }
    }
}

@Composable
private fun DossierE1rmChart(
    points: List<StrengthCurvePoint>,
    unitLabel: String,
    isStalled: Boolean,
    theme: NeonThemeData
) {
    val rawMin = points.minOf { it.e1rm }
    val rawMax = points.maxOf { it.e1rm }
    val rawRange = rawMax - rawMin
    val pad = if (rawRange < 2f) 5f else rawRange * 0.14f
    val minAxis = (rawMin - pad).coerceAtLeast(0f)
    val maxAxis = rawMax + pad
    val midAxis = (minAxis + maxAxis) / 2f
    val range = (maxAxis - minAxis).coerceAtLeast(1f)

    val lineColor = if (isStalled && theme.mode != VisualMode.STEVE) {
        theme.accentDanger
    } else {
        theme.accent
    }

    Column(
        modifier = Modifier
            .fillMaxWidth()
            .background(theme.surfaceRaised, RoundedCornerShape(4.dp))
            .border(1.dp, theme.hairline, RoundedCornerShape(4.dp))
            .padding(10.dp)
    ) {
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .height(176.dp)
        ) {
            // Y-axis ticks
            Column(
                modifier = Modifier
                    .width(44.dp)
                    .fillMaxHeight()
                    .padding(vertical = 4.dp),
                verticalArrangement = Arrangement.SpaceBetween,
                horizontalAlignment = Alignment.End
            ) {
                Text(
                    text = formatE1rm(maxAxis),
                    color = theme.inkMuted,
                    fontSize = 9.sp,
                    fontFamily = FontFamily.Monospace
                )
                Text(
                    text = formatE1rm(midAxis),
                    color = theme.inkMuted,
                    fontSize = 9.sp,
                    fontFamily = FontFamily.Monospace
                )
                Text(
                    text = formatE1rm(minAxis),
                    color = theme.inkMuted,
                    fontSize = 9.sp,
                    fontFamily = FontFamily.Monospace
                )
            }

            Spacer(modifier = Modifier.width(8.dp))

            Canvas(
                modifier = Modifier
                    .weight(1f)
                    .fillMaxHeight()
            ) {
                val padX = 8.dp.toPx()
                val padY = 8.dp.toPx()
                val plotW = (size.width - padX * 2).coerceAtLeast(1f)
                val plotH = (size.height - padY * 2).coerceAtLeast(1f)

                fun xFor(index: Int): Float = if (points.size == 1) {
                    padX + plotW / 2f
                } else {
                    padX + (index.toFloat() / (points.size - 1)) * plotW
                }

                fun yFor(value: Float): Float {
                    val norm = ((value - minAxis) / range).coerceIn(0f, 1f)
                    return padY + plotH - norm * plotH
                }

                // Horizontal grid lines (top, mid, bottom)
                val dashEffect = PathEffect.dashPathEffect(floatArrayOf(6f, 6f), 0f)
                listOf(0f, 0.5f, 1f).forEach { fraction ->
                    val y = padY + plotH * fraction
                    drawLine(
                        color = theme.grid,
                        start = Offset(0f, y),
                        end = Offset(size.width, y),
                        strokeWidth = 1.dp.toPx(),
                        pathEffect = if (fraction == 0.5f) dashEffect else null
                    )
                }

                // Soft-deload vertical shaded windows
                drawDeloadBands(
                    points = points,
                    xFor = ::xFor,
                    plotLeft = padX,
                    plotRight = padX + plotW,
                    top = padY,
                    bottom = padY + plotH,
                    theme = theme
                )

                // e1RM line
                if (points.size >= 2) {
                    val path = Path().apply {
                        points.forEachIndexed { idx, point ->
                            val x = xFor(idx)
                            val y = yFor(point.e1rm)
                            if (idx == 0) moveTo(x, y) else lineTo(x, y)
                        }
                    }

                    // Glow strictly gated on theme.glowEnabled (CYBER only; STEVE & PILOT = false)
                    if (theme.glowEnabled) {
                        drawPath(
                            path = path,
                            color = lineColor.copy(alpha = 0.22f),
                            style = Stroke(
                                width = 6.dp.toPx(),
                                cap = StrokeCap.Round,
                                join = StrokeJoin.Round
                            )
                        )
                    }

                    drawPath(
                        path = path,
                        color = lineColor,
                        style = Stroke(
                            width = 2.2.dp.toPx(),
                            cap = StrokeCap.Round,
                            join = StrokeJoin.Round
                        )
                    )
                }

                // Point markers
                points.forEachIndexed { idx, point ->
                    val center = Offset(xFor(idx), yFor(point.e1rm))
                    when {
                        point.isDeload -> {
                            drawCircle(
                                color = theme.surfaceRaised,
                                radius = 4.dp.toPx(),
                                center = center
                            )
                            drawCircle(
                                color = theme.inkMuted,
                                radius = 4.dp.toPx(),
                                center = center,
                                style = Stroke(width = 1.6.dp.toPx())
                            )
                        }
                        point.source == SessionSource.HEAVY -> {
                            drawCircle(
                                color = theme.surfaceRaised,
                                radius = 4.dp.toPx(),
                                center = center
                            )
                            drawCircle(
                                color = lineColor,
                                radius = 4.dp.toPx(),
                                center = center,
                                style = Stroke(width = 1.8.dp.toPx())
                            )
                        }
                        else -> {
                            drawCircle(
                                color = lineColor,
                                radius = 3.8.dp.toPx(),
                                center = center
                            )
                        }
                    }
                }
            }
        }

        Spacer(modifier = Modifier.height(6.dp))

        // X-axis date labels aligned under plot area
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .padding(start = 52.dp),
            horizontalArrangement = Arrangement.SpaceBetween,
            verticalAlignment = Alignment.CenterVertically
        ) {
            Text(
                text = points.first().date.format(CURVE_DATE_FORMAT),
                color = theme.inkMuted,
                fontSize = 9.sp,
                fontFamily = FontFamily.Monospace
            )
            if (points.size >= 3) {
                Text(
                    text = points[points.size / 2].date.format(CURVE_DATE_FORMAT),
                    color = theme.inkMuted,
                    fontSize = 9.sp,
                    fontFamily = FontFamily.Monospace
                )
            }
            Text(
                text = if (points.size > 1) {
                    points.last().date.format(CURVE_DATE_FORMAT)
                } else {
                    unitLabel.uppercase(Locale.US)
                },
                color = theme.inkMuted,
                fontSize = 9.sp,
                fontFamily = FontFamily.Monospace
            )
        }
    }
}

private fun deloadBandColor(theme: NeonThemeData): Color = when (theme.mode) {
    VisualMode.STEVE -> theme.inkFaint.copy(alpha = 0.65f)
    VisualMode.PILOT -> theme.inkFaint.copy(alpha = 0.30f)
    VisualMode.CYBER -> theme.inkFaint.copy(alpha = 0.65f)
}

private fun DrawScope.drawDeloadBands(
    points: List<StrengthCurvePoint>,
    xFor: (Int) -> Float,
    plotLeft: Float,
    plotRight: Float,
    top: Float,
    bottom: Float,
    theme: NeonThemeData
) {
    val bandColor = deloadBandColor(theme)
    val borderColor = theme.inkMuted.copy(alpha = 0.32f)
    val minHalfWidth = 6.dp.toPx()

    points.forEachIndexed { idx, point ->
        if (!point.isDeload) return@forEachIndexed
        val cx = xFor(idx)
        val leftHalf = if (idx > 0) ((cx - xFor(idx - 1)) / 2f).coerceAtLeast(minHalfWidth) else minHalfWidth * 1.5f
        val rightHalf = if (idx < points.lastIndex) ((xFor(idx + 1) - cx) / 2f).coerceAtLeast(minHalfWidth) else minHalfWidth * 1.5f
        val left = (cx - leftHalf).coerceAtLeast(plotLeft - 4.dp.toPx())
        val right = (cx + rightHalf).coerceAtMost(plotRight + 4.dp.toPx())
        val width = (right - left).coerceAtLeast(2f)

        drawRect(
            color = bandColor,
            topLeft = Offset(left, top),
            size = Size(width, (bottom - top).coerceAtLeast(1f))
        )
        drawLine(
            color = borderColor,
            start = Offset(left, top),
            end = Offset(left, bottom),
            strokeWidth = 1.dp.toPx()
        )
        drawLine(
            color = borderColor,
            start = Offset(right, top),
            end = Offset(right, bottom),
            strokeWidth = 1.dp.toPx()
        )
    }
}

@Composable
private fun CurveStatTile(
    label: String,
    value: String,
    subLabel: String,
    valueColor: Color,
    modifier: Modifier = Modifier
) {
    val theme = LocalNeonTheme.current
    Column(
        modifier = modifier
            .background(theme.surfaceRaised, RoundedCornerShape(4.dp))
            .border(1.dp, theme.hairline, RoundedCornerShape(4.dp))
            .padding(horizontal = 8.dp, vertical = 7.dp)
    ) {
        Text(
            text = label,
            color = theme.inkMuted,
            fontSize = 8.sp,
            fontWeight = FontWeight.Bold,
            fontFamily = FontFamily.Monospace,
            maxLines = 1,
            overflow = TextOverflow.Ellipsis
        )
        Spacer(modifier = Modifier.height(2.dp))
        Text(
            text = value,
            color = valueColor,
            fontSize = 11.sp,
            fontWeight = FontWeight.Black,
            fontFamily = FontFamily.Monospace,
            maxLines = 1,
            overflow = TextOverflow.Ellipsis
        )
        if (subLabel.isNotBlank()) {
            Text(
                text = subLabel,
                color = theme.inkMuted,
                fontSize = 8.sp,
                fontFamily = FontFamily.Monospace,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis
            )
        }
    }
}

@Composable
private fun CurveChip(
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
private fun CurveBadgePill(
    text: String
) {
    val theme = LocalNeonTheme.current
    Text(
        text = text,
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

@Composable
private fun LegendDotItem(
    label: String,
    fillColor: Color,
    borderColor: Color,
    textColor: Color
) {
    Row(
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(4.dp)
    ) {
        Box(
            modifier = Modifier
                .size(7.dp)
                .clip(CircleShape)
                .background(fillColor)
                .border(1.2.dp, borderColor, CircleShape)
        )
        Text(
            text = label,
            color = textColor,
            fontSize = 8.sp,
            fontFamily = FontFamily.Monospace
        )
    }
}

@Composable
private fun LegendSwatchItem(
    label: String,
    swatchColor: Color,
    borderColor: Color,
    textColor: Color
) {
    Row(
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(4.dp)
    ) {
        Box(
            modifier = Modifier
                .width(10.dp)
                .height(7.dp)
                .background(swatchColor, RoundedCornerShape(1.dp))
                .border(1.dp, borderColor, RoundedCornerShape(1.dp))
        )
        Text(
            text = label,
            color = textColor,
            fontSize = 8.sp,
            fontFamily = FontFamily.Monospace
        )
    }
}

internal fun formatE1rm(value: Float): String {
    val rounded = value.roundToInt().toFloat()
    return if (abs(value - rounded) < 0.05f || value >= 100f) {
        value.roundToInt().toString()
    } else {
        String.format(Locale.US, "%.1f", value)
    }
}

internal fun formatShortTrendCopy(series: StrengthCurveSeries, unitLabel: String): String {
    if (series.stallSignal.isStalled) {
        return "STALLED · ${series.stallSignal.sessionsEvaluated} SESS"
    }
    val rate = series.progressionRate
    if (!rate.hasEnoughData) {
        return "BUILDING BASELINE"
    }
    if (abs(rate.deltaPer4Weeks) < 0.5f) {
        return "STEADY · 4WK"
    }
    val sign = if (rate.deltaPer4Weeks > 0f) "+" else "-"
    val mag = String.format(Locale.US, "%.1f", abs(rate.deltaPer4Weeks))
    return "$sign$mag $unitLabel/4wk"
}

// --- Sample Data & Dual-Mode Previews ---

private fun sampleProgressingCurve(): StrengthCurveSeries {
    val baseDate = LocalDate.of(2026, 3, 1)
    val points = listOf(
        StrengthCurvePoint(baseDate, "s1", 225f, 190f, 6, isDeload = false, source = SessionSource.HEAVY),
        StrengthCurvePoint(baseDate.plusDays(7), "s2", 232f, 195f, 6, isDeload = false, source = SessionSource.NATIVE),
        StrengthCurvePoint(baseDate.plusDays(14), "s3", 238f, 200f, 6, isDeload = false, source = SessionSource.NATIVE),
        StrengthCurvePoint(baseDate.plusDays(21), "s4", 198f, 165f, 6, isDeload = true, source = SessionSource.NATIVE),
        StrengthCurvePoint(baseDate.plusDays(28), "s5", 244f, 205f, 6, isDeload = false, source = SessionSource.NATIVE),
        StrengthCurvePoint(baseDate.plusDays(35), "s6", 252f, 210f, 6, isDeload = false, source = SessionSource.NATIVE)
    )
    return StrengthCurveSeries(
        exerciseId = "incline_bench",
        exerciseName = "Incline Barbell Press",
        familyId = "bench_press",
        points = points,
        latestE1rm = 252f,
        peakE1rm = 252f,
        progressionRate = ProgressionRate(
            deltaE1rm = 27f,
            percentChange = 12f,
            deltaPer4Weeks = 21.6f,
            windowDays = 35L,
            sessionCount = 5,
            hasEnoughData = true
        ),
        stallSignal = StallSignal(
            isStalled = false,
            sessionsEvaluated = 4,
            bestRecentE1rm = 252f,
            baselineE1rm = 232f,
            deltaE1rm = 20f
        ),
        includesHeavyData = true,
        repCap = 12,
        excludedHighRepSetCount = 2
    )
}

private fun sampleStalledCurve(): StrengthCurveSeries {
    val baseDate = LocalDate.of(2026, 3, 2)
    val points = listOf(
        StrengthCurvePoint(baseDate, "q1", 315f, 265f, 6, isDeload = false, source = SessionSource.NATIVE),
        StrengthCurvePoint(baseDate.plusDays(8), "q2", 316f, 265f, 6, isDeload = false, source = SessionSource.NATIVE),
        StrengthCurvePoint(baseDate.plusDays(16), "q3", 314f, 260f, 6, isDeload = false, source = SessionSource.NATIVE),
        StrengthCurvePoint(baseDate.plusDays(24), "q4", 315f, 265f, 6, isDeload = false, source = SessionSource.NATIVE)
    )
    return StrengthCurveSeries(
        exerciseId = "back_squat",
        exerciseName = "Back Squat",
        familyId = "squat",
        points = points,
        latestE1rm = 315f,
        peakE1rm = 316f,
        progressionRate = ProgressionRate(
            deltaE1rm = 0f,
            percentChange = 0f,
            deltaPer4Weeks = 0f,
            windowDays = 24L,
            sessionCount = 4,
            hasEnoughData = true
        ),
        stallSignal = StallSignal(
            isStalled = true,
            sessionsEvaluated = 4,
            bestRecentE1rm = 316f,
            baselineE1rm = 315f,
            deltaE1rm = 1f
        ),
        includesHeavyData = false,
        repCap = 12,
        excludedHighRepSetCount = 0
    )
}

private fun sampleSparklinesList(): List<StrengthCurveSeries> {
    val base = LocalDate.of(2026, 3, 1)
    val rdl = StrengthCurveSeries(
        exerciseId = "rdl",
        exerciseName = "Romanian Deadlift",
        familyId = "hinge",
        points = listOf(
            StrengthCurvePoint(base, "r1", 285f, 240f, 6, false, SessionSource.NATIVE),
            StrengthCurvePoint(base.plusDays(10), "r2", 295f, 245f, 6, false, SessionSource.NATIVE),
            StrengthCurvePoint(base.plusDays(20), "r3", 304f, 255f, 6, false, SessionSource.NATIVE)
        ),
        latestE1rm = 304f,
        peakE1rm = 304f,
        progressionRate = ProgressionRate(19f, 6.7f, 26.6f, 20L, 3, true),
        stallSignal = StallSignal(false, 3, 304f, 285f, 19f),
        includesHeavyData = false,
        repCap = 12
    )
    val chinup = StrengthCurveSeries(
        exerciseId = "weighted_chin",
        exerciseName = "Weighted Chin-Up",
        familyId = "vertical_pull",
        points = listOf(
            StrengthCurvePoint(base, "c1", 230f, 195f, 5, false, SessionSource.HEAVY),
            StrengthCurvePoint(base.plusDays(12), "c2", 236f, 200f, 5, false, SessionSource.NATIVE),
            StrengthCurvePoint(base.plusDays(24), "c3", 242f, 205f, 5, false, SessionSource.NATIVE)
        ),
        latestE1rm = 242f,
        peakE1rm = 242f,
        progressionRate = ProgressionRate(12f, 5.2f, 14f, 24L, 3, true),
        stallSignal = StallSignal(false, 3, 242f, 230f, 12f),
        includesHeavyData = true,
        repCap = 12
    )
    return listOf(sampleProgressingCurve(), sampleStalledCurve(), rdl, chinup)
}

@Composable
private fun PreviewStrengthCurveShowcase(theme: NeonThemeData) {
    CompositionLocalProvider(LocalNeonTheme provides theme) {
        Column(
            modifier = Modifier
                .background(theme.canvas)
                .padding(12.dp),
            verticalArrangement = Arrangement.spacedBy(12.dp)
        ) {
            MajorLiftSparklinesCard(
                curves = sampleSparklinesList(),
                repCap = 12,
                preferNativeOverHeavy = true,
                isImperial = true,
                onSelectExercise = {}
            )
            ExerciseE1rmCurveCard(
                series = sampleProgressingCurve(),
                selectedPeriod = CodexPeriod.NINETY_DAYS,
                preferNativeOverHeavy = true,
                repCap = 12,
                isImperial = true,
                onPeriodSelected = {},
                onTogglePreferNativeOverHeavy = {},
                onToggleRepCap = {}
            )
        }
    }
}

@Preview(name = "Strength Curves - CYBER", widthDp = 390, heightDp = 820)
@Composable
fun StrengthCurvesCyberPreview() {
    PreviewStrengthCurveShowcase(NeonThemeData.cyber())
}

@Preview(name = "Strength Curves - STEVE", widthDp = 390, heightDp = 820)
@Composable
fun StrengthCurvesStevePreview() {
    PreviewStrengthCurveShowcase(NeonThemeData.steve())
}

@Preview(name = "Strength Curves - PILOT", widthDp = 390, heightDp = 820)
@Composable
fun StrengthCurvesPilotPreview() {
    PreviewStrengthCurveShowcase(NeonThemeData.pilot())
}

@Preview(name = "Dossier Stalled - CYBER", widthDp = 390)
@Composable
fun ExerciseDossierStalledPreview() {
    CompositionLocalProvider(LocalNeonTheme provides NeonThemeData.cyber()) {
        Box(
            modifier = Modifier
                .background(NeonThemeData.cyber().canvas)
                .padding(12.dp)
        ) {
            ExerciseE1rmCurveCard(
                series = sampleStalledCurve(),
                selectedPeriod = CodexPeriod.THIRTY_DAYS,
                preferNativeOverHeavy = true,
                repCap = 12,
                isImperial = true,
                onPeriodSelected = {},
                onTogglePreferNativeOverHeavy = {},
                onToggleRepCap = {}
            )
        }
    }
}
