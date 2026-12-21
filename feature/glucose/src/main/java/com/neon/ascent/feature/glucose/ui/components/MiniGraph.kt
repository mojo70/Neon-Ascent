package com.neon.ascent.feature.glucose.ui.components

import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.PathEffect
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.StrokeJoin
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.tooling.preview.Preview
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.neon.ascent.core.common.LocalNeonTheme
import com.neon.ascent.core.common.NeonThemeData
import com.neon.ascent.core.domain.alarm.AlarmRule
import com.neon.ascent.core.domain.glucose.GlucoseReading
import com.neon.ascent.core.domain.glucose.Trend
import kotlin.math.ceil
import kotlin.math.floor

private const val DEFAULT_WINDOW_HOURS = 6
private const val MILLIS_PER_HOUR = 60L * 60L * 1000L
private const val GAP_BREAK_MILLIS = 30L * 60L * 1000L
private const val Y_AXIS_STEP = 20
private const val GRAPH_VERTICAL_PAD_DP = 8

internal data class GlucoseGraphBounds(
    val minY: Int,
    val maxY: Int,
    val startTimeMillis: Long,
    val endTimeMillis: Long,
)

/**
 * Filters and chronologically orders [history] for a [windowHours]-hour graph window ending at
 * [nowMillis] (or the newest reading timestamp if later).
 */
internal fun prepareGraphReadings(
    history: List<GlucoseReading>,
    windowHours: Int,
    nowMillis: Long,
): Pair<List<GlucoseReading>, Pair<Long, Long>> {
    val safeHours = windowHours.coerceIn(1, 24)
    val latestTimestamp = history.maxOfOrNull { it.timestamp }
    val endTime = if (latestTimestamp != null) maxOf(nowMillis, latestTimestamp) else nowMillis
    val startTime = endTime - (safeHours.toLong() * MILLIS_PER_HOUR)

    val visible = history
        .asSequence()
        .filter { it.timestamp in startTime..endTime }
        .sortedBy { it.timestamp }
        .toList()

    return visible to (startTime to endTime)
}

/**
 * Computes clean Y-axis bounds that comfortably enclose both [readings] and [rule] thresholds.
 */
internal fun computeGraphYBounds(
    readings: List<GlucoseReading>,
    rule: AlarmRule,
): Pair<Int, Int> {
    val minReading = readings.minOfOrNull { it.value } ?: rule.lowThreshold
    val maxReading = readings.maxOfOrNull { it.value } ?: rule.highThreshold

    val rawMin = minOf(40, rule.urgentLowThreshold - 10, minReading - 15).coerceAtLeast(20)
    val rawMax = maxOf(240, rule.highThreshold + 30, maxReading + 15)

    val minY = (floor(rawMin.toDouble() / Y_AXIS_STEP).toInt() * Y_AXIS_STEP).coerceAtLeast(20)
    val maxY = (ceil(rawMax.toDouble() / Y_AXIS_STEP).toInt() * Y_AXIS_STEP).coerceAtLeast(minY + 40)
    return minY to maxY
}

/**
 * Compact 3–6 hour glucose trend line chart with threshold reference lines, highlighted latest
 * point, and graceful empty state.
 */
@Composable
fun MiniGraph(
    history: List<GlucoseReading>,
    modifier: Modifier = Modifier,
    rule: AlarmRule = AlarmRule(),
    windowHours: Int = DEFAULT_WINDOW_HOURS,
    nowMillis: Long = System.currentTimeMillis(),
) {
    val theme = LocalNeonTheme.current
    val safeWindowHours = windowHours.coerceIn(1, 24)

    val (visibleReadings, timeBounds) = remember(history, safeWindowHours, nowMillis) {
        prepareGraphReadings(
            history = history,
            windowHours = safeWindowHours,
            nowMillis = nowMillis,
        )
    }
    val (minY, maxY) = remember(visibleReadings, rule) {
        computeGraphYBounds(visibleReadings, rule)
    }
    val bounds = remember(minY, maxY, timeBounds) {
        GlucoseGraphBounds(
            minY = minY,
            maxY = maxY,
            startTimeMillis = timeBounds.first,
            endTimeMillis = timeBounds.second,
        )
    }

    val latest = visibleReadings.lastOrNull()
    val rangeSummary = if (visibleReadings.isNotEmpty()) {
        val lo = visibleReadings.minOf { it.value }
        val hi = visibleReadings.maxOf { it.value }
        if (lo == hi) "$lo mg/dL" else "$lo–$hi mg/dL"
    } else {
        "--"
    }

    val accessibilityText = if (visibleReadings.isEmpty()) {
        "Glucose trend chart for last $safeWindowHours hours: no readings available"
    } else {
        "Glucose trend chart for last $safeWindowHours hours with ${visibleReadings.size} readings, range $rangeSummary"
    }

    Surface(
        modifier = modifier
            .fillMaxWidth()
            .semantics { contentDescription = accessibilityText },
        color = theme.surface,
        shape = RoundedCornerShape(12.dp),
        border = BorderStroke(1.dp, theme.hairline),
    ) {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .padding(16.dp),
        ) {
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically,
            ) {
                Text(
                    text = "TREND // LAST ${safeWindowHours}H",
                    color = theme.inkMuted,
                    fontSize = 11.sp,
                    fontWeight = FontWeight.Bold,
                    fontFamily = FontFamily.Monospace,
                    letterSpacing = 1.2.sp,
                )
                Text(
                    text = rangeSummary,
                    color = theme.inkMuted,
                    fontSize = 11.sp,
                    fontFamily = FontFamily.Monospace,
                )
            }

            Spacer(modifier = Modifier.height(12.dp))

            if (visibleReadings.isEmpty()) {
                EmptyGraphState(
                    windowHours = safeWindowHours,
                    inkMuted = theme.inkMuted,
                    hairline = theme.hairline,
                    surfaceColor = theme.surface,
                )
            } else {
                val latestZone = classifyGlucoseZone(latest!!.value, rule)
                val latestColor = glucoseZoneColor(latestZone, theme)
                val inRangeColor = glucoseZoneColor(GlucoseZone.IN_RANGE, theme)
                val nearColor = glucoseZoneColor(GlucoseZone.NEAR_THRESHOLD, theme)
                val outColor = glucoseZoneColor(GlucoseZone.OUT_OF_RANGE, theme)
                val lineColor = theme.accent

                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .height(148.dp),
                ) {
                    // Left Y-axis scale labels aligned proportionally to exact canvas Y positions
                    GraphYAxisLabels(
                        minY = bounds.minY,
                        maxY = bounds.maxY,
                        highThreshold = rule.highThreshold,
                        lowThreshold = rule.lowThreshold,
                        mutedColor = theme.inkMuted,
                        highColor = nearColor.copy(alpha = 0.85f),
                        lowColor = outColor.copy(alpha = 0.85f),
                        modifier = Modifier
                            .width(34.dp)
                            .fillMaxHeight(),
                    )

                    Spacer(modifier = Modifier.width(8.dp))

                    Canvas(
                        modifier = Modifier
                            .weight(1f)
                            .fillMaxHeight(),
                    ) {
                        val verticalPad = GRAPH_VERTICAL_PAD_DP.dp.toPx()
                        val horizontalPad = 6.dp.toPx()
                        val plotLeft = horizontalPad
                        val plotRight = size.width - horizontalPad
                        val plotTop = verticalPad
                        val plotBottom = size.height - verticalPad
                        val plotWidth = (plotRight - plotLeft).coerceAtLeast(1f)
                        val plotHeight = (plotBottom - plotTop).coerceAtLeast(1f)

                        val ySpan = (bounds.maxY - bounds.minY).coerceAtLeast(1).toFloat()
                        val tSpan = (bounds.endTimeMillis - bounds.startTimeMillis)
                            .coerceAtLeast(1L)
                            .toFloat()

                        fun mapX(timestamp: Long): Float {
                            val fraction = ((timestamp - bounds.startTimeMillis).toFloat() / tSpan)
                                .coerceIn(0f, 1f)
                            return plotLeft + (fraction * plotWidth)
                        }

                        fun mapY(value: Int): Float {
                            val fraction = ((value - bounds.minY).toFloat() / ySpan)
                                .coerceIn(0f, 1f)
                            return plotBottom - (fraction * plotHeight)
                        }

                        // Soft in-range target band between low and high thresholds
                        val highY = mapY(rule.highThreshold)
                        val lowY = mapY(rule.lowThreshold)
                        if (lowY > highY) {
                            drawRect(
                                color = inRangeColor.copy(alpha = 0.07f),
                                topLeft = Offset(plotLeft, highY),
                                size = Size(plotWidth, lowY - highY),
                            )
                        }

                        // Dashed threshold lines
                        val dashedEffect = PathEffect.dashPathEffect(floatArrayOf(8f, 8f), 0f)
                        drawLine(
                            color = nearColor.copy(alpha = 0.45f),
                            start = Offset(plotLeft, highY),
                            end = Offset(plotRight, highY),
                            strokeWidth = 1.dp.toPx(),
                            pathEffect = dashedEffect,
                        )
                        drawLine(
                            color = outColor.copy(alpha = 0.50f),
                            start = Offset(plotLeft, lowY),
                            end = Offset(plotRight, lowY),
                            strokeWidth = 1.dp.toPx(),
                            pathEffect = dashedEffect,
                        )
                        if (rule.urgentLowThreshold < rule.lowThreshold) {
                            val urgentY = mapY(rule.urgentLowThreshold)
                            drawLine(
                                color = outColor.copy(alpha = 0.35f),
                                start = Offset(plotLeft, urgentY),
                                end = Offset(plotRight, urgentY),
                                strokeWidth = 1.dp.toPx(),
                                pathEffect = PathEffect.dashPathEffect(floatArrayOf(4f, 6f), 0f),
                            )
                        }

                        // Line + subtle area fill broken across large data gaps
                        val points = visibleReadings.map { reading ->
                            reading to Offset(mapX(reading.timestamp), mapY(reading.value))
                        }

                        if (points.size >= 2) {
                            val strokePath = Path()
                            val fillPath = Path()
                            var segmentStartOffset = points.first().second
                            var prevTimestamp = points.first().first.timestamp
                            var prevOffset = points.first().second

                            strokePath.moveTo(prevOffset.x, prevOffset.y)
                            fillPath.moveTo(prevOffset.x, plotBottom)
                            fillPath.lineTo(prevOffset.x, prevOffset.y)

                            for (index in 1 until points.size) {
                                val (reading, offset) = points[index]
                                val hasGap = (reading.timestamp - prevTimestamp) > GAP_BREAK_MILLIS
                                if (hasGap) {
                                    // Close previous fill segment
                                    fillPath.lineTo(prevOffset.x, plotBottom)
                                    fillPath.lineTo(segmentStartOffset.x, plotBottom)
                                    fillPath.close()

                                    // Start new segment
                                    strokePath.moveTo(offset.x, offset.y)
                                    fillPath.moveTo(offset.x, plotBottom)
                                    fillPath.lineTo(offset.x, offset.y)
                                    segmentStartOffset = offset
                                } else {
                                    strokePath.lineTo(offset.x, offset.y)
                                    fillPath.lineTo(offset.x, offset.y)
                                }
                                prevTimestamp = reading.timestamp
                                prevOffset = offset
                            }

                            // Close final fill segment
                            fillPath.lineTo(prevOffset.x, plotBottom)
                            fillPath.lineTo(segmentStartOffset.x, plotBottom)
                            fillPath.close()

                            drawPath(
                                path = fillPath,
                                brush = Brush.verticalGradient(
                                    colors = listOf(
                                        lineColor.copy(alpha = 0.18f),
                                        Color.Transparent,
                                    ),
                                    startY = plotTop,
                                    endY = plotBottom,
                                ),
                            )
                            drawPath(
                                path = strokePath,
                                color = lineColor,
                                style = Stroke(
                                    width = 2.2.dp.toPx(),
                                    cap = StrokeCap.Round,
                                    join = StrokeJoin.Round,
                                ),
                            )
                        }

                        // Historical point markers (subtle when count is moderate)
                        if (points.size <= 48) {
                            for (index in 0 until points.lastIndex) {
                                val (reading, offset) = points[index]
                                val pointColor = glucoseZoneColor(
                                    classifyGlucoseZone(reading.value, rule),
                                    theme,
                                )
                                drawCircle(
                                    color = pointColor.copy(alpha = 0.7f),
                                    radius = 2.dp.toPx(),
                                    center = offset,
                                )
                            }
                        }

                        // Highlight latest point with halo ring
                        val latestOffset = points.last().second
                        drawCircle(
                            color = latestColor.copy(alpha = 0.24f),
                            radius = 10.dp.toPx(),
                            center = latestOffset,
                        )
                        drawCircle(
                            color = latestColor,
                            radius = 5.dp.toPx(),
                            center = latestOffset,
                        )
                        drawCircle(
                            color = theme.surface,
                            radius = 2.dp.toPx(),
                            center = latestOffset,
                        )
                    }
                }

                Spacer(modifier = Modifier.height(6.dp))

                // Bottom X-axis labels aligned with plot area
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(start = 42.dp),
                    horizontalArrangement = Arrangement.SpaceBetween,
                ) {
                    Text(
                        text = "-${safeWindowHours}h",
                        color = theme.inkMuted,
                        fontSize = 10.sp,
                        fontFamily = FontFamily.Monospace,
                    )
                    if (safeWindowHours >= 2) {
                        val halfHours = safeWindowHours / 2
                        Text(
                            text = "-${halfHours}h",
                            color = theme.inkMuted,
                            fontSize = 10.sp,
                            fontFamily = FontFamily.Monospace,
                        )
                    }
                    Text(
                        text = "Now",
                        color = theme.inkMuted,
                        fontSize = 10.sp,
                        fontFamily = FontFamily.Monospace,
                    )
                }
            }
        }
    }
}

@Composable
private fun GraphYAxisLabels(
    minY: Int,
    maxY: Int,
    highThreshold: Int,
    lowThreshold: Int,
    mutedColor: Color,
    highColor: Color,
    lowColor: Color,
    modifier: Modifier = Modifier,
) {
    val entries = remember(minY, maxY, highThreshold, lowThreshold, mutedColor, highColor, lowColor) {
        buildList {
            add(maxY to mutedColor)
            if (highThreshold in (minY + 1) until maxY) {
                add(highThreshold to highColor)
            }
            if (lowThreshold in (minY + 1) until maxY) {
                add(lowThreshold to lowColor)
            }
            add(minY to mutedColor)
        }.distinctBy { it.first }
    }

    androidx.compose.ui.layout.Layout(
        modifier = modifier,
        content = {
            entries.forEach { (value, color) ->
                Text(
                    text = value.toString(),
                    color = color,
                    fontSize = 10.sp,
                    fontFamily = FontFamily.Monospace,
                    maxLines = 1,
                )
            }
        },
    ) { measurables, constraints ->
        val placeables = measurables.map { it.measure(constraints.copy(minHeight = 0)) }
        val width = constraints.maxWidth
        val height = constraints.maxHeight
        val padPx = GRAPH_VERTICAL_PAD_DP.dp.roundToPx()
        val plotTop = padPx.toFloat()
        val plotBottom = (height - padPx).toFloat().coerceAtLeast(plotTop + 1f)
        val plotHeight = (plotBottom - plotTop).coerceAtLeast(1f)
        val ySpan = (maxY - minY).coerceAtLeast(1).toFloat()

        layout(width, height) {
            placeables.forEachIndexed { index, placeable ->
                val value = entries[index].first
                val fraction = ((value - minY).toFloat() / ySpan).coerceIn(0f, 1f)
                val centerY = plotBottom - (fraction * plotHeight)
                val y = (centerY - (placeable.height / 2f))
                    .toInt()
                    .coerceIn(0, (height - placeable.height).coerceAtLeast(0))
                val x = (width - placeable.width).coerceAtLeast(0)
                placeable.placeRelative(x = x, y = y)
            }
        }
    }
}

@Composable
private fun EmptyGraphState(
    windowHours: Int,
    inkMuted: Color,
    hairline: Color,
    surfaceColor: Color,
) {
    Box(
        modifier = Modifier
            .fillMaxWidth()
            .height(148.dp),
        contentAlignment = Alignment.Center,
    ) {
        Canvas(modifier = Modifier.fillMaxSize()) {
            val midY = size.height / 2f
            drawLine(
                color = hairline.copy(alpha = 0.6f),
                start = Offset(0f, midY),
                end = Offset(size.width, midY),
                strokeWidth = 1.dp.toPx(),
                pathEffect = PathEffect.dashPathEffect(floatArrayOf(8f, 8f), 0f),
            )
        }
        Surface(
            color = surfaceColor,
            shape = RoundedCornerShape(8.dp),
        ) {
            Column(
                horizontalAlignment = Alignment.CenterHorizontally,
                modifier = Modifier.padding(horizontal = 14.dp, vertical = 8.dp),
            ) {
                Text(
                    text = "No history yet",
                    color = inkMuted,
                    fontSize = 14.sp,
                    fontWeight = FontWeight.SemiBold,
                    fontFamily = FontFamily.Monospace,
                )
                Spacer(modifier = Modifier.height(4.dp))
                Text(
                    text = "Readings from the last ${windowHours}h will plot here",
                    color = inkMuted.copy(alpha = 0.8f),
                    fontSize = 11.sp,
                    fontFamily = FontFamily.Monospace,
                    textAlign = TextAlign.Center,
                )
            }
        }
    }
}

@Preview(name = "MiniGraph — 6h History (Cyber)")
@Composable
private fun MiniGraphPopulatedPreview() {
    val now = 1_700_000_000_000L
    val sampleValues = listOf(108, 114, 125, 142, 165, 186, 178, 156, 138, 124, 116, 112)
    val history = sampleValues.mapIndexed { index, value ->
        val minutesAgo = (sampleValues.lastIndex - index) * 30L + 3L
        GlucoseReading(
            value = value,
            timestamp = now - (minutesAgo * 60_000L),
            trend = Trend.Flat,
        )
    }.reversed() // Newest-first, matching GlucoseRepository.getHistory()

    CompositionLocalProvider(LocalNeonTheme provides NeonThemeData.cyber()) {
        MiniGraph(
            history = history,
            nowMillis = now,
            modifier = Modifier.padding(12.dp),
        )
    }
}

@Preview(name = "MiniGraph — Empty State (Cyber)")
@Composable
private fun MiniGraphEmptyPreview() {
    CompositionLocalProvider(LocalNeonTheme provides NeonThemeData.cyber()) {
        MiniGraph(
            history = emptyList(),
            modifier = Modifier.padding(12.dp),
        )
    }
}

@Preview(name = "MiniGraph — 6h History (Steve Light)")
@Composable
private fun MiniGraphStevePreview() {
    val now = 1_700_000_000_000L
    val sampleValues = listOf(96, 102, 118, 134, 148, 132, 115, 98, 84, 74, 68)
    val history = sampleValues.mapIndexed { index, value ->
        val minutesAgo = (sampleValues.lastIndex - index) * 25L + 2L
        GlucoseReading(
            value = value,
            timestamp = now - (minutesAgo * 60_000L),
            trend = Trend.Down,
        )
    }.reversed()

    CompositionLocalProvider(LocalNeonTheme provides NeonThemeData.steve()) {
        MiniGraph(
            history = history,
            nowMillis = now,
            modifier = Modifier.padding(12.dp),
        )
    }
}
