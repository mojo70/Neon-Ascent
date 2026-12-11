package com.neon.ascent.core.domain.workout.importer

import com.neon.ascent.core.domain.workout.models.SetType
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotEquals
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import java.time.Instant
import java.time.LocalDateTime
import java.time.ZoneOffset

class HeavyCsvParserTest {

    private val utc = ZoneOffset.UTC

    @Test
    fun `parses clean Heavy CSV and groups by start_time and title with summary stats`() {
        val csv = """
            title,start_time,end_time,exercise_title,set_index,set_type,weight_lbs,reps,notes
            "Upper A",2026-10-01 08:00:00,2026-10-01 08:50:00,"Bench Press (Barbell)",0,warmup,135,10,"Warmup, felt smooth"
            "Upper A",2026-10-01 08:00:00,2026-10-01 08:50:00,"Bench Press (Barbell)",1,normal,225,8,"Top set"
            "Upper A",2026-10-01 08:00:00,2026-10-01 08:50:00,"Pull Up",0,normal,,12,"Bodyweight"
            "Lower A",2026-10-03 09:30:00,2026-10-03 10:15:00,"Squat (Barbell)",0,normal,315,5,""
            "Lower A",2026-10-03 09:30:00,2026-10-03 10:15:00,"Squat (Barbell)",1,dropset,225,10,"Back-off"
            "Lower A",2026-10-03 09:30:00,2026-10-03 10:15:00,"Bench Press (Barbell)",0,failure,205,9,"Paused"
        """.trimIndent()

        val result = HeavyCsvParser.parse(csv, zoneId = utc)

        assertEquals(2, result.sessions.size)
        assertEquals(2, result.summary.sessionCount)
        assertEquals(4, result.summary.exerciseCount)
        assertEquals(3, result.summary.uniqueExerciseCount)
        assertEquals(6, result.summary.totalSetCount)
        assertEquals(0, result.summary.skippedRowCount)

        val expectedEarliest = LocalDateTime.of(2026, 10, 1, 8, 0).toInstant(utc)
        val expectedLatest = LocalDateTime.of(2026, 10, 3, 9, 30).toInstant(utc)
        assertEquals(expectedEarliest, result.summary.earliestStartTime)
        assertEquals(expectedLatest, result.summary.latestStartTime)

        val upper = result.sessions[0]
        assertEquals("Upper A", upper.title)
        assertEquals(3000L, upper.durationSeconds)
        assertEquals(2, upper.exerciseCount)
        assertEquals(3, upper.setCount)

        val bench = upper.exercises[0]
        assertEquals("Bench Press (Barbell)", bench.rawTitle)
        assertEquals(SetType.WARMUP, bench.sets[0].setType)
        assertEquals("Warmup, felt smooth", bench.sets[0].notes)
        assertEquals(0f, bench.sets[0].estimatedOneRepMax, 0.01f)
        assertEquals(SetType.NORMAL, bench.sets[1].setType)
        assertEquals(225f * (1f + 8f / 30f), bench.sets[1].estimatedOneRepMax, 0.05f)
        // Working volume excludes warmup set (225 * 8 = 1800)
        assertEquals(1800f, bench.workingVolumeLoad, 0.01f)

        val pullUp = upper.exercises[1]
        assertEquals(0f, pullUp.sets[0].weightLbs, 0.001f)
        assertEquals(12, pullUp.sets[0].reps)

        val lower = result.sessions[1]
        assertEquals("Lower A", lower.title)
        assertEquals(SetType.DROP, lower.exercises[0].sets[1].setType)
        assertEquals(SetType.FAILURE, lower.exercises[1].sets[0].setType)
    }

    @Test
    fun `supports Heavy human-readable date format and separates distinct titles at same start_time`() {
        val csv = """
            title,start_time,end_time,exercise_title,set_index,set_type,weight_lbs,reps,notes
            "Push Day","15 Oct 2026, 07:30","15 Oct 2026, 08:15","Incline Dumbbell Press",0,normal,80,10,""
            "Push Finisher","15 Oct 2026, 07:30","15 Oct 2026, 08:25","Lateral Raise",0,normal,25,15,""
        """.trimIndent()

        val result = HeavyCsvParser.parse(csv, zoneId = utc)

        assertEquals(2, result.sessions.size)
        assertEquals(2, result.summary.sessionCount)
        assertEquals(0, result.summary.skippedRowCount)
        assertNotEquals(
            result.sessions[0].sessionIdempotencyKey,
            result.sessions[1].sessionIdempotencyKey
        )
    }

    @Test
    fun `skips malformed rows gracefully while keeping valid rows`() {
        val csv = """
            title,start_time,end_time,exercise_title,set_index,set_type,weight_lbs,reps,notes
            "Valid Day",2026-10-05 10:00:00,2026-10-05 10:45:00,"Deadlift",0,normal,405,5,"Clean pull"
            "Bad Date",not-a-date,2026-10-05 10:45:00,"Deadlift",1,normal,405,5,""
            "Missing Exercise",2026-10-05 10:00:00,2026-10-05 10:45:00,"",1,normal,405,5,""
            "Bad Reps",2026-10-05 10:00:00,2026-10-05 10:45:00,"Deadlift",2,normal,405,0,""
            "Non Numeric Reps",2026-10-05 10:00:00,2026-10-05 10:45:00,"Deadlift",3,normal,405,abc,""
            "Negative Weight",2026-10-05 10:00:00,2026-10-05 10:45:00,"Deadlift",4,normal,-50,5,""
            "Bad Weight Text",2026-10-05 10:00:00,2026-10-05 10:45:00,"Deadlift",5,normal,heavy,5,""
            "Truncated Row",2026-10-05 10:00:00
            "Valid Day",2026-10-05 10:00:00,2026-10-05 10:45:00,"Deadlift",1,normal,415,3,"Second valid set"
        """.trimIndent()

        val result = HeavyCsvParser.parse(csv, zoneId = utc)

        assertEquals(1, result.sessions.size)
        assertEquals(2, result.summary.totalSetCount)
        assertEquals(7, result.summary.skippedRowCount)
        assertEquals(7, result.summary.skippedRows.size)
        assertEquals(405f, result.sessions[0].exercises[0].sets[0].weightLbs, 0.01f)
        assertEquals(415f, result.sessions[0].exercises[0].sets[1].weightLbs, 0.01f)
    }

    @Test
    fun `missing required header returns empty sessions with diagnostic skipped row`() {
        val csv = """
            foo,bar,baz
            1,2,3
        """.trimIndent()

        val result = HeavyCsvParser.parse(csv, zoneId = utc)

        assertTrue(result.sessions.isEmpty())
        assertEquals(0, result.summary.sessionCount)
        assertNull(result.summary.earliestStartTime)
        assertEquals(1, result.summary.skippedRowCount)
    }

    @Test
    fun `idempotency keys are deterministic across whitespace and case changes and distinct on content changes`() {
        val start = Instant.parse("2026-10-10T14:00:00Z")

        val keyA = HeavyCsvParser.generateSessionIdempotencyKey(start, "Upper   A")
        val keyB = HeavyCsvParser.generateSessionIdempotencyKey(start, "  upper a  ")
        val keyDifferentTitle = HeavyCsvParser.generateSessionIdempotencyKey(start, "Upper B")
        val keyDifferentTime = HeavyCsvParser.generateSessionIdempotencyKey(start.plusSeconds(60), "Upper A")

        assertTrue(keyA.startsWith("heavy_sess_"))
        assertEquals(keyA, keyB)
        assertNotEquals(keyA, keyDifferentTitle)
        assertNotEquals(keyA, keyDifferentTime)

        val logA = HeavyCsvParser.generateLogIdempotencyKey(keyA, 0, "Bench Press")
        val logB = HeavyCsvParser.generateLogIdempotencyKey(keyB, 0, "  bench   press ")
        val logOrder1 = HeavyCsvParser.generateLogIdempotencyKey(keyA, 1, "Bench Press")
        assertTrue(logA.startsWith("heavy_log_"))
        assertEquals(logA, logB)
        assertNotEquals(logA, logOrder1)

        val setA = HeavyCsvParser.generateSetIdempotencyKey(logA, 0, 225.0f, 8, SetType.NORMAL)
        val setB = HeavyCsvParser.generateSetIdempotencyKey(logB, 0, 225f, 8, SetType.NORMAL)
        val setDiffReps = HeavyCsvParser.generateSetIdempotencyKey(logA, 0, 225f, 9, SetType.NORMAL)
        val setDiffWeight = HeavyCsvParser.generateSetIdempotencyKey(logA, 0, 230f, 8, SetType.NORMAL)
        val setDiffType = HeavyCsvParser.generateSetIdempotencyKey(logA, 0, 225f, 8, SetType.WARMUP)

        assertTrue(setA.startsWith("heavy_set_"))
        assertEquals(setA, setB)
        assertNotEquals(setA, setDiffReps)
        assertNotEquals(setA, setDiffWeight)
        assertNotEquals(setA, setDiffType)

        // Parsing the same CSV twice produces identical session, log, and set keys
        val csv = """
            title,start_time,end_time,exercise_title,set_index,set_type,weight_lbs,reps,notes
            "Upper A",2026-10-10T14:00:00Z,2026-10-10T14:45:00Z,"Bench Press",0,normal,225,8,""
        """.trimIndent()
        val first = HeavyCsvParser.parse(csv, zoneId = utc)
        val second = HeavyCsvParser.parse(csv, zoneId = utc)
        assertNotNull(first.sessions.firstOrNull())
        assertEquals(first.sessions[0].sessionIdempotencyKey, second.sessions[0].sessionIdempotencyKey)
        assertEquals(
            first.sessions[0].exercises[0].logIdempotencyKey,
            second.sessions[0].exercises[0].logIdempotencyKey
        )
        assertEquals(
            first.sessions[0].exercises[0].sets[0].setIdempotencyKey,
            second.sessions[0].exercises[0].sets[0].setIdempotencyKey
        )
    }
}
