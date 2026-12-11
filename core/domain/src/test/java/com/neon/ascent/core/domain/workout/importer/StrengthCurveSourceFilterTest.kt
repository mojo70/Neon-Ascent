package com.neon.ascent.core.domain.workout.importer

import com.neon.ascent.core.domain.workout.models.SessionSource
import com.neon.ascent.core.domain.workout.models.SetLog
import com.neon.ascent.core.domain.workout.models.SetType
import com.neon.ascent.core.domain.workout.models.WorkoutLog
import org.junit.Assert.assertEquals
import org.junit.Test
import java.time.Instant
import java.time.ZoneOffset

class StrengthCurveSourceFilterTest {

    private fun logWithSet(
        logId: String,
        sessionId: String,
        weight: Float,
        timestampIso: String
    ): Pair<WorkoutLog, List<SetLog>> {
        val log = WorkoutLog(
            id = logId,
            sessionId = sessionId,
            exerciseId = "bench_barbell",
            order = 0,
            exerciseName = "Barbell Bench Press"
        )
        val set = SetLog(
            id = "set_$logId",
            workoutLogId = logId,
            weight = weight,
            reps = 5,
            type = SetType.NORMAL,
            isCompleted = true,
            timestamp = Instant.parse(timestampIso)
        )
        return log to listOf(set)
    }

    @Test
    fun preferNativeEnabled_dropsHeavyLogOnSameCalendarDayAsNative_keepsHeavyOnlyDays() {
        val day1HeavyOnly = logWithSet("l1", "heavy_1", 215f, "2026-01-10T17:00:00Z")
        val day2Native = logWithSet("l2", "native_2", 225f, "2026-01-12T17:30:00Z")
        val day2Heavy = logWithSet("l3", "heavy_2", 220f, "2026-01-12T18:00:00Z")
        val day3NativeOnly = logWithSet("l4", "native_3", 230f, "2026-01-15T17:00:00Z")

        val sources = mapOf(
            "heavy_1" to SessionSource.HEAVY,
            "native_2" to SessionSource.NATIVE,
            "heavy_2" to SessionSource.HEAVY,
            "native_3" to SessionSource.NATIVE
        )

        val filtered = StrengthCurveSourceFilter.filterLogsPreferringNative(
            logs = listOf(day1HeavyOnly, day2Native, day2Heavy, day3NativeOnly),
            sessionSourcesById = sources,
            preferNativeOverHeavy = true,
            zoneId = ZoneOffset.UTC
        )

        assertEquals(listOf("l1", "l2", "l4"), filtered.map { it.first.id })
    }

    @Test
    fun preferNativeDisabled_keepsBothNativeAndHeavyLogsOnSameDay() {
        val day2Native = logWithSet("l2", "native_2", 225f, "2026-01-12T17:30:00Z")
        val day2Heavy = logWithSet("l3", "heavy_2", 220f, "2026-01-12T18:00:00Z")

        val sources = mapOf(
            "native_2" to SessionSource.NATIVE,
            "heavy_2" to SessionSource.HEAVY
        )

        val filtered = StrengthCurveSourceFilter.filterLogsPreferringNative(
            logs = listOf(day2Native, day2Heavy),
            sessionSourcesById = sources,
            preferNativeOverHeavy = false,
            zoneId = ZoneOffset.UTC
        )

        assertEquals(listOf("l2", "l3"), filtered.map { it.first.id })
    }
}
