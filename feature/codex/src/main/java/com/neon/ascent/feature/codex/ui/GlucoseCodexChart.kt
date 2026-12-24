package com.neon.ascent.feature.codex.ui

import androidx.compose.animation.AnimatedVisibility
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.gestures.detectDragGestures
import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.foundation.horizontalScroll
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
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Close
import androidx.compose.material3.Icon
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.PathEffect
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.selected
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
import com.neon.ascent.core.domain.glucose.GlucoseDataSource
import com.neon.ascent.core.domain.glucose.GlucoseReading
import com.neon.ascent.core.domain.glucose.GlucoseSubject
import com.neon.ascent.core.domain.glucose.Trend
import java.time.LocalDate
import java.time.ZoneOffset
import java.time.format.DateTimeFormatter
import java.time.temporal.ChronoUnit
import java.util.Locale

private val GLUCOSE_AXIS_DATE_FORMATTER: DateTimeFormatter = DateTimeFormatter.ofPattern("M/d")

/**
 * Read-only historical glucose series chart for Codex VITALS.
 *
 * Mirrors the layout and chrome of [VitalsChart] (Y-axis ticks, X-axis ticks, last-value callout,
 * tap/drag inspection, and optional training-day ticks) while adding a recency highlight on the
 * most recent point, an optional subtle Nightscout provenance indicator, and full dual visual
 * mode support via [LocalNeonTheme] tokens (CYBER / STEVE / PILOT).
 */
@Composable
fun GlucoseCodexChart(
    archive: GlucoseCodexArchiveState,
    sessionSummaries: List<SessionSummary>,
    periodLabel: String,
    modifier: Modifier = Modifier,
    subjects: List<GlucoseSubject> = listOf(archive.subject),
    selectedSubject: GlucoseSubject = archive.subject,
    onSubjectSelected: (String) -> Unit = {},
    customTitle: String = "GLUCOSE_TIMELINE",
    nowMillis: Long = System.currentTimeMillis()
) {
    val theme = LocalNeonTheme.current
    val points = archive.points
    val subjectLabel = selectedSubject.resolvedDisplayName

    Column(
        modifier = modifier.fillMaxWidth(),
        verticalArrangement = Arrangement.spacedBy(10.dp)
    ) {
        if (subjects.size > 1) {
            GlucoseSubjectSelectorRow(
                subjects = subjects,
                selectedSubject = selectedSubject,
                onSubjectSelected = onSubjectSelected
            )
        }

        if (points.isEmpty()) {
            GlucoseCodexEmptyState(
                periodLabel = periodLabel,
                subject = selectedSubject
            )
            return@Column
        }

        val seriesColor = theme.accent
        val accentTextColor = codexSelectedAccentInk(theme)
        val labelColor = codexMutedInk(theme)
        val gridColor = when (theme.mode) {
            VisualMode.PILOT -> theme.hairline.copy(alpha = 0.35f)
            VisualMode.STEVE -> theme.hairline
            VisualMode.CYBER -> theme.hairline.copy(alpha = 0.7f)
        }
        val sessionTickColor = when (theme.mode) {
            VisualMode.STEVE -> theme.inkFaint
            VisualMode.PILOT -> theme.accent.copy(alpha = 0.22f)
            VisualMode.CYBER -> theme.accent.copy(alpha = 0.22f)
        }
        val selectionContainerColor = when (theme.mode) {
            VisualMode.STEVE -> theme.surfaceRaised
            VisualMode.PILOT, VisualMode.CYBER -> theme.accent.copy(alpha = 0.14f)
        }
        val recentHaloAlpha = if (theme.mode == VisualMode.STEVE) 0.18f else 0.28f

        var selectedIndex by remember(points, selectedSubject.id) { mutableStateOf<Int?>(null) }

        val bounds = remember(points) { computeGlucoseYAxisBounds(points) }
        val minY = bounds.minY
        val midY = bounds.midY
        val maxY = bounds.maxY
        val rangeY = bounds.rangeY

        val lastPoint = points.last()
        val headerText = formatHeaderValue(lastPoint.averageMgDl, VitalsType.GLUCOSE)
        val highlightCurrentPoint = shouldHighlightCurrentGlucosePoint(archive, nowMillis)
        val headerSourceBadge = resolveGlucoseSourceBadge(archive = archive)

        val startDate = points.first().date
        val endDate = lastPoint.date
        val daysRange = ChronoUnit.DAYS.between(startDate, endDate).coerceAtLeast(1)
        val midDate = points[points.size / 2].date

        val startDateStr = startDate.format(GLUCOSE_AXIS_DATE_FORMATTER)
        val midDateStr = midDate.format(GLUCOSE_AXIS_DATE_FORMATTER)
        val endDateStr = endDate.format(GLUCOSE_AXIS_DATE_FORMATTER)

        val maxLabel = formatAxisValue(maxY, VitalsType.GLUCOSE)
        val midLabel = formatAxisValue(midY, VitalsType.GLUCOSE)
        val minLabel = formatAxisValue(minY, VitalsType.GLUCOSE)

        Surface(
            modifier = Modifier
                .fillMaxWidth()
                .semantics {
                    contentDescription = "Glucose history chart for $subjectLabel, latest $headerText"
                },
            color = theme.surface,
            shape = RoundedCornerShape(4.dp),
            border = BorderStroke(1.dp, theme.hairline)
        ) {
            Column(modifier = Modifier.padding(12.dp)) {
                // Header row: Series title + Last value callout
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.SpaceBetween,
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Text(
                        text = customTitle,
                        color = labelColor,
                        fontSize = 10.sp,
                        fontWeight = FontWeight.Bold,
                        letterSpacing = 1.sp,
                        fontFamily = FontFamily.Monospace,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis,
                        modifier = Modifier.weight(1f)
                    )
                    Spacer(modifier = Modifier.width(8.dp))
                    Text(
                        text = headerText,
                        color = accentTextColor,
                        fontSize = 12.sp,
                        fontWeight = FontWeight.Black,
                        fontFamily = FontFamily.Monospace
                    )
                }

                // Active subject + optional subtle Nightscout provenance tag
                Spacer(modifier = Modifier.height(4.dp))
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.spacedBy(8.dp),
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    GlucoseSourceTag(
                        label = "SUBJECT: ${subjectLabel.uppercase(Locale.US)}",
                        accented = true
                    )
                    if (headerSourceBadge != null) {
                        GlucoseSourceTag(label = headerSourceBadge)
                    }
                }

                // Interactive tap/drag selection callout (strictly scoped to selectedSubject)
                AnimatedVisibility(visible = selectedIndex != null) {
                    val sel = points.getOrNull(selectedIndex ?: -1)
                    if (sel != null) {
                        val selectionText = formatGlucosePointSelection(sel, selectedSubject)
                        val pointSourceBadge = resolveGlucoseSourceBadge(
                            archive = archive,
                            selectedPoint = sel
                        )
                        Row(
                            modifier = Modifier
                                .fillMaxWidth()
                                .padding(top = 8.dp)
                                .background(selectionContainerColor, RoundedCornerShape(2.dp))
                                .border(1.dp, seriesColor, RoundedCornerShape(2.dp))
                                .padding(horizontal = 8.dp, vertical = 4.dp),
                            horizontalArrangement = Arrangement.SpaceBetween,
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            Column(
                                modifier = Modifier.weight(1f),
                                verticalArrangement = Arrangement.spacedBy(2.dp)
                            ) {
                                Text(
                                    text = selectionText,
                                    color = theme.ink,
                                    fontSize = 11.sp,
                                    fontWeight = FontWeight.Bold,
                                    fontFamily = FontFamily.Monospace
                                )
                                if (pointSourceBadge != null) {
                                    Text(
                                        text = pointSourceBadge,
                                        color = labelColor,
                                        fontSize = 10.sp,
                                        fontWeight = FontWeight.Bold,
                                        letterSpacing = 0.6.sp,
                                        fontFamily = FontFamily.Monospace
                                    )
                                }
                            }
                            Icon(
                                imageVector = Icons.Default.Close,
                                contentDescription = "Clear Selection",
                                tint = accentTextColor,
                                modifier = Modifier
                                    .clickable { selectedIndex = null }
                                    .padding(4.dp)
                                    .size(16.dp)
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
                        .width(44.dp)
                        .fillMaxHeight(),
                    verticalArrangement = Arrangement.SpaceBetween,
                    horizontalAlignment = Alignment.End
                ) {
                    Text(
                        text = maxLabel,
                        color = labelColor,
                        fontSize = 10.sp,
                        fontFamily = FontFamily.Monospace,
                        maxLines = 1
                    )
                    Text(
                        text = midLabel,
                        color = labelColor,
                        fontSize = 10.sp,
                        fontFamily = FontFamily.Monospace,
                        maxLines = 1
                    )
                    Text(
                        text = minLabel,
                        color = labelColor,
                        fontSize = 10.sp,
                        fontFamily = FontFamily.Monospace,
                        maxLines = 1
                    )
                }

                Spacer(modifier = Modifier.width(6.dp))

                Canvas(
                    modifier = Modifier
                        .weight(1f)
                        .fillMaxHeight()
                        .pointerInput(points) {
                            detectTapGestures { offset ->
                                val inset = 8.dp.toPx()
                                val plotWidth = (size.width - inset * 2f).coerceAtLeast(1f)
                                selectedIndex = findNearestGlucosePointIndex(
                                    points = points,
                                    touchX = offset.x,
                                    plotLeft = inset,
                                    plotWidth = plotWidth
                                )
                            }
                        }
                        .pointerInput(points) {
                            detectDragGestures(
                                onDragStart = { offset ->
                                    val inset = 8.dp.toPx()
                                    val plotWidth = (size.width - inset * 2f).coerceAtLeast(1f)
                                    selectedIndex = findNearestGlucosePointIndex(
                                        points = points,
                                        touchX = offset.x,
                                        plotLeft = inset,
                                        plotWidth = plotWidth
                                    )
                                },
                                onDrag = { change, _ ->
                                    val inset = 8.dp.toPx()
                                    val plotWidth = (size.width - inset * 2f).coerceAtLeast(1f)
                                    selectedIndex = findNearestGlucosePointIndex(
                                        points = points,
                                        touchX = change.position.x,
                                        plotLeft = inset,
                                        plotWidth = plotWidth
                                    )
                                }
                            )
                        }
                ) {
                    val insetX = 8.dp.toPx()
                    val insetY = 8.dp.toPx()
                    val plotLeft = insetX
                    val plotRight = (size.width - insetX).coerceAtLeast(plotLeft + 1f)
                    val plotTop = insetY
                    val plotBottom = (size.height - insetY).coerceAtLeast(plotTop + 1f)
                    val plotWidth = plotRight - plotLeft
                    val plotHeight = plotBottom - plotTop
                    val plotMidY = (plotTop + plotBottom) / 2f

                    fun xForDate(date: LocalDate): Float {
                        if (points.size == 1) return size.width / 2f
                        val dayOffset = ChronoUnit.DAYS.between(startDate, date).toFloat()
                        return plotLeft + (dayOffset / daysRange) * plotWidth
                    }

                    fun yForValue(value: Double): Float {
                        val normalized = ((value - minY) / rangeY).toFloat().coerceIn(0f, 1f)
                        return plotBottom - normalized * plotHeight
                    }

                    // 3 Horizontal Grid lines corresponding to Y-axis ticks
                    drawLine(gridColor, Offset(0f, plotTop), Offset(size.width, plotTop), strokeWidth = 1f)
                    drawLine(gridColor, Offset(0f, plotMidY), Offset(size.width, plotMidY), strokeWidth = 1f)
                    drawLine(gridColor, Offset(0f, plotBottom), Offset(size.width, plotBottom), strokeWidth = 1f)

                    // Vertical training session ticks matching other VITALS charts
                    if (points.size > 1) {
                        sessionSummaries.forEach { session ->
                            if (!session.date.isBefore(startDate) && !session.date.isAfter(endDate)) {
                                val x = xForDate(session.date)
                                drawLine(
                                    color = sessionTickColor,
                                    start = Offset(x, plotTop),
                                    end = Offset(x, plotBottom),
                                    strokeWidth = 1.dp.toPx()
                                )
                            }
                        }
                    }

                    // Line path
                    if (points.size > 1) {
                        val path = Path()
                        points.forEachIndexed { index, point ->
                            val x = xForDate(point.date)
                            val y = yForValue(point.averageMgDl)
                            if (index == 0) {
                                path.moveTo(x, y)
                            } else {
                                path.lineTo(x, y)
                            }
                        }
                        drawPath(
                            path = path,
                            color = seriesColor,
                            style = Stroke(width = 2.dp.toPx())
                        )
                    }

                    // Data points
                    points.forEachIndexed { index, point ->
                        val x = xForDate(point.date)
                        val y = yForValue(point.averageMgDl)
                        val isLast = index == points.lastIndex
                        val hasNightscout = GlucoseDataSource.NIGHTSCOUT in point.sources

                        if (hasNightscout && !isLast) {
                            // Subtle ring marker for days with Nightscout fallback readings
                            drawCircle(
                                color = theme.surface,
                                radius = 3.5.dp.toPx(),
                                center = Offset(x, y)
                            )
                            drawCircle(
                                color = seriesColor,
                                radius = 3.5.dp.toPx(),
                                center = Offset(x, y),
                                style = Stroke(width = 1.5.dp.toPx())
                            )
                        } else {
                            drawCircle(
                                color = seriesColor,
                                radius = 2.5.dp.toPx(),
                                center = Offset(x, y)
                            )
                        }
                    }

                    // Highlight current / most recent point when recent
                    if (highlightCurrentPoint) {
                        val lastX = xForDate(lastPoint.date)
                        val lastY = yForValue(lastPoint.averageMgDl)
                        drawCircle(
                            color = seriesColor.copy(alpha = recentHaloAlpha),
                            radius = 8.5.dp.toPx(),
                            center = Offset(lastX, lastY)
                        )
                        drawCircle(
                            color = theme.surface,
                            radius = 4.5.dp.toPx(),
                            center = Offset(lastX, lastY)
                        )
                        drawCircle(
                            color = seriesColor,
                            radius = 3.dp.toPx(),
                            center = Offset(lastX, lastY)
                        )
                    }

                    // Selected point guideline and highlight
                    val idx = selectedIndex
                    if (idx != null && idx in points.indices) {
                        val selPoint = points[idx]
                        val selX = xForDate(selPoint.date)
                        val selY = yForValue(selPoint.averageMgDl)

                        drawLine(
                            color = theme.ink.copy(alpha = 0.55f),
                            start = Offset(selX, plotTop),
                            end = Offset(selX, plotBottom),
                            strokeWidth = 1.dp.toPx(),
                            pathEffect = PathEffect.dashPathEffect(floatArrayOf(10f, 10f), 0f)
                        )

                        drawCircle(
                            color = seriesColor.copy(alpha = recentHaloAlpha),
                            radius = 8.dp.toPx(),
                            center = Offset(selX, selY)
                        )
                        drawCircle(
                            color = theme.surface,
                            radius = 4.5.dp.toPx(),
                            center = Offset(selX, selY)
                        )
                        drawCircle(
                            color = seriesColor,
                            radius = 2.5.dp.toPx(),
                            center = Offset(selX, selY)
                        )
                    }
                }
            }

            Spacer(modifier = Modifier.height(6.dp))

            // X-axis dates row (M/d)
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(start = 50.dp),
                horizontalArrangement = Arrangement.SpaceBetween
            ) {
                Text(
                    text = startDateStr,
                    color = labelColor,
                    fontSize = 10.sp,
                    fontFamily = FontFamily.Monospace
                )
                if (points.size > 2) {
                    Text(
                        text = midDateStr,
                        color = labelColor,
                        fontSize = 10.sp,
                        fontFamily = FontFamily.Monospace
                    )
                }
                if (points.size > 1) {
                    Text(
                        text = endDateStr,
                        color = labelColor,
                        fontSize = 10.sp,
                        fontFamily = FontFamily.Monospace
                    )
                }
            }
        }
    }
    }
}

private fun codexMutedInk(theme: NeonThemeData): Color = when (theme.mode) {
    VisualMode.CYBER -> Color(0xFF8AA1AE)
    VisualMode.STEVE, VisualMode.PILOT -> theme.inkMuted
}

private fun codexSelectedAccentInk(theme: NeonThemeData): Color = when (theme.mode) {
    VisualMode.PILOT -> theme.ink
    VisualMode.STEVE, VisualMode.CYBER -> theme.accent
}

@Composable
private fun GlucoseSubjectSelectorRow(
    subjects: List<GlucoseSubject>,
    selectedSubject: GlucoseSubject,
    onSubjectSelected: (String) -> Unit,
    modifier: Modifier = Modifier
) {
    val theme = LocalNeonTheme.current
    val mutedInk = codexMutedInk(theme)
    val selectedTextColor = codexSelectedAccentInk(theme)
    Row(
        modifier = modifier
            .fillMaxWidth()
            .horizontalScroll(rememberScrollState()),
        horizontalArrangement = Arrangement.spacedBy(8.dp),
        verticalAlignment = Alignment.CenterVertically
    ) {
        subjects.forEach { subject ->
            val isSelected = subject.id == selectedSubject.id
            val label = subject.resolvedDisplayName.uppercase(Locale.US)
            Surface(
                onClick = { onSubjectSelected(subject.id) },
                modifier = Modifier.semantics {
                    contentDescription = "GLUCOSE_SUBJECT_${subject.id}"
                    selected = isSelected
                },
                color = when {
                    !isSelected -> theme.surface
                    theme.mode == VisualMode.STEVE -> theme.surfaceRaised
                    else -> theme.accent.copy(alpha = 0.16f)
                },
                shape = RoundedCornerShape(8.dp),
                border = BorderStroke(
                    width = 1.dp,
                    color = if (isSelected) theme.accent else theme.hairline
                )
            ) {
                Text(
                    text = label,
                    color = if (isSelected) selectedTextColor else mutedInk,
                    fontSize = 11.sp,
                    fontFamily = FontFamily.Monospace,
                    fontWeight = if (isSelected) FontWeight.Bold else FontWeight.Medium,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                    modifier = Modifier.padding(horizontal = 12.dp, vertical = 7.dp)
                )
            }
        }
    }
}

@Composable
private fun GlucoseSourceTag(
    label: String,
    modifier: Modifier = Modifier,
    accented: Boolean = false
) {
    val theme = LocalNeonTheme.current
    val mutedInk = codexMutedInk(theme)
    Surface(
        modifier = modifier,
        color = theme.surfaceRaised,
        shape = RoundedCornerShape(2.dp),
        border = BorderStroke(
            1.dp,
            if (accented) theme.accent.copy(alpha = 0.45f) else theme.hairline
        )
    ) {
        Text(
            text = label,
            color = if (accented) theme.ink else mutedInk,
            fontSize = 10.sp,
            fontWeight = FontWeight.Bold,
            letterSpacing = 0.5.sp,
            fontFamily = FontFamily.Monospace,
            modifier = Modifier.padding(horizontal = 6.dp, vertical = 2.dp)
        )
    }
}

@Composable
fun GlucoseCodexEmptyState(
    periodLabel: String,
    modifier: Modifier = Modifier,
    subject: GlucoseSubject = GlucoseSubject.self()
) {
    val theme = LocalNeonTheme.current
    val mutedInk = codexMutedInk(theme)
    Surface(
        modifier = modifier
            .fillMaxWidth()
            .height(180.dp),
        color = theme.surface,
        shape = RoundedCornerShape(4.dp),
        border = BorderStroke(1.dp, theme.hairline)
    ) {
        Box(
            modifier = Modifier.padding(16.dp),
            contentAlignment = Alignment.Center
        ) {
            Column(
                horizontalAlignment = Alignment.CenterHorizontally,
                verticalArrangement = Arrangement.spacedBy(6.dp)
            ) {
                Text(
                    text = "NO_GLUCOSE_HISTORY",
                    color = theme.ink,
                    fontSize = 12.sp,
                    fontWeight = FontWeight.Bold,
                    fontFamily = FontFamily.Monospace
                )
                Text(
                    text = "No glucose readings for ${subject.resolvedDisplayName} in $periodLabel window (mg/dL).",
                    color = mutedInk,
                    fontSize = 11.sp,
                    fontFamily = FontFamily.Monospace,
                    textAlign = TextAlign.Center
                )
            }
        }
    }
}

private val previewSubjects = listOf(
    GlucoseSubject.self(),
    GlucoseSubject.other(displayName = "Alex", id = "other_alex")
)

private fun previewSampleArchive(
    nowMillis: Long,
    subject: GlucoseSubject = GlucoseSubject.self()
): GlucoseCodexArchiveState {
    val baseDate = LocalDate.of(2026, 12, 12)
    val values = listOf(108, 115, 124, 119, 132, 128, 114, 110, 121, 118, 126)
    val readings = values.mapIndexed { idx, mgDl ->
        val day = baseDate.plusDays(idx.toLong())
        val ts = if (idx == values.lastIndex) {
            nowMillis - 15L * 60L * 1000L
        } else {
            day.atTime(12, 0).toInstant(ZoneOffset.UTC).toEpochMilli()
        }
        val source = if (idx >= values.lastIndex - 1) {
            GlucoseDataSource.NIGHTSCOUT
        } else {
            GlucoseDataSource.SHARE
        }
        GlucoseReading(
            value = mgDl,
            timestamp = ts,
            trend = Trend.Flat,
            source = source,
            subjectId = subject.id
        )
    }
    return buildGlucoseCodexArchive(
        readings = readings,
        startMillis = baseDate.minusDays(1).atStartOfDay(ZoneOffset.UTC).toInstant().toEpochMilli(),
        endMillis = nowMillis + 60_000L,
        subject = subject,
        zone = ZoneOffset.UTC
    )
}

@Preview(name = "Glucose Codex Chart (CYBER)")
@Composable
private fun GlucoseCodexChartCyberPreview() {
    val now = LocalDate.of(2026, 12, 22).atTime(14, 0).toInstant(ZoneOffset.UTC).toEpochMilli()
    CompositionLocalProvider(LocalNeonTheme provides NeonThemeData.cyber()) {
        Box(modifier = Modifier.background(NeonThemeData.cyber().canvas).padding(16.dp)) {
            GlucoseCodexChart(
                archive = previewSampleArchive(now, previewSubjects.first()),
                sessionSummaries = emptyList(),
                periodLabel = "30D",
                subjects = previewSubjects,
                selectedSubject = previewSubjects.first(),
                nowMillis = now
            )
        }
    }
}

@Preview(name = "Glucose Codex Chart (STEVE)")
@Composable
private fun GlucoseCodexChartStevePreview() {
    val now = LocalDate.of(2026, 12, 22).atTime(14, 0).toInstant(ZoneOffset.UTC).toEpochMilli()
    CompositionLocalProvider(LocalNeonTheme provides NeonThemeData.steve()) {
        Box(modifier = Modifier.background(NeonThemeData.steve().canvas).padding(16.dp)) {
            GlucoseCodexChart(
                archive = previewSampleArchive(now, previewSubjects.last()),
                sessionSummaries = emptyList(),
                periodLabel = "30D",
                subjects = previewSubjects,
                selectedSubject = previewSubjects.last(),
                nowMillis = now
            )
        }
    }
}

@Preview(name = "Glucose Codex Chart (PILOT)")
@Composable
private fun GlucoseCodexChartPilotPreview() {
    val now = LocalDate.of(2026, 12, 22).atTime(14, 0).toInstant(ZoneOffset.UTC).toEpochMilli()
    CompositionLocalProvider(LocalNeonTheme provides NeonThemeData.pilot()) {
        Box(modifier = Modifier.background(NeonThemeData.pilot().canvas).padding(16.dp)) {
            GlucoseCodexChart(
                archive = previewSampleArchive(now, previewSubjects.first()),
                sessionSummaries = emptyList(),
                periodLabel = "30D",
                subjects = previewSubjects,
                selectedSubject = previewSubjects.first(),
                nowMillis = now
            )
        }
    }
}

@Preview(name = "Glucose Codex Empty State (STEVE)")
@Composable
private fun GlucoseCodexEmptyStevePreview() {
    CompositionLocalProvider(LocalNeonTheme provides NeonThemeData.steve()) {
        Box(modifier = Modifier.background(NeonThemeData.steve().canvas).padding(16.dp)) {
            GlucoseCodexEmptyState(
                periodLabel = "30D",
                subject = previewSubjects.last()
            )
        }
    }
}
