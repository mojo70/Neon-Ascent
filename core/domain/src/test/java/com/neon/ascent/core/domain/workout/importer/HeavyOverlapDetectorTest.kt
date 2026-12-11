package com.neon.ascent.core.domain.workout.importer

import com.neon.ascent.core.domain.repository.WorkoutRepository
import com.neon.ascent.core.domain.workout.models.SetLog
import com.neon.ascent.core.domain.workout.models.WorkoutLog
import com.neon.ascent.core.domain.workout.models.WorkoutProtocol
import com.neon.ascent.core.domain.workout.models.WorkoutSession
import kotlinx.coroutines.flow.flowOf
import kotlinx.coroutines.runBlocking
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertTrue
import org.junit.Test
import java.lang.reflect.Proxy
import java.time.Duration
import java.time.Instant
import java.time.LocalDateTime
import java.time.ZoneOffset

class HeavyOverlapDetectorTest {

    private val utc = ZoneOffset.UTC

    private val sampleCsv = """
        title,start_time,end_time,exercise_title,set_index,set_type,weight_lbs,reps,notes
        "Push A",2026-10-01 09:00:00,2026-10-01 09:45:00,"Bench Press",0,normal,225,8,""
        "Pull A",2026-10-03 09:00:00,2026-10-03 09:50:00,"Barbell Row",0,normal,185,10,""
        "Legs A",2026-10-05 09:00:00,2026-10-05 10:00:00,"Back Squat",0,normal,315,5,""
    """.trimIndent()

    @Test
    fun `clean file with no overlap returns all candidates as non-overlapping`() {
        val parseResult = HeavyCsvParser.parse(sampleCsv, zoneId = utc)
        val existingOutsideRange = listOf(
            ExistingSessionSnapshot(
                sessionId = "native_sep_20",
                date = LocalDateTime.of(2026, 9, 20, 10, 0).toInstant(utc),
                titleOrProtocol = "CYBERCRAPP",
                exerciseCount = 4,
                setCount = 12
            )
        )

        val analysis = HeavyOverlapDetector.analyze(
            parseResult = parseResult,
            existingSessions = existingOutsideRange,
            zoneId = utc
        )

        assertFalse(analysis.hasOverlaps)
        assertEquals(0, analysis.overlapCount)
        assertEquals(3, analysis.nonOverlappingCandidates.size)
        assertTrue(analysis.overlappingCandidates.isEmpty())
        assertTrue(analysis.alreadyImportedCandidates.isEmpty())
        assertEquals(3, analysis.summary.sessionCount)
        assertEquals(3, analysis.summary.totalSetCount)
        assertEquals(
            LocalDateTime.of(2026, 10, 1, 9, 0).toInstant(utc).minus(HeavyOverlapDetector.DEFAULT_TIMEZONE_BUFFER),
            analysis.queryWindowStart
        )
        assertEquals(
            LocalDateTime.of(2026, 10, 5, 10, 0).toInstant(utc).plus(HeavyOverlapDetector.DEFAULT_TIMEZONE_BUFFER),
            analysis.queryWindowEnd
        )
    }

    @Test
    fun `file with partial date overlap separates non-overlapping and overlapping candidates with existing ids`() {
        val parseResult = HeavyCsvParser.parse(sampleCsv, zoneId = utc)
        val existingNative = ExistingSessionSnapshot(
            sessionId = "native_oct_03_cc",
            date = LocalDateTime.of(2026, 10, 3, 17, 30).toInstant(utc),
            titleOrProtocol = "CC_A",
            exerciseCount = 5,
            setCount = 15,
            exerciseNames = listOf("Barbell Row", "Pull Up")
        )

        val analysis = HeavyOverlapDetector.analyze(
            parseResult = parseResult,
            existingSessions = listOf(existingNative),
            zoneId = utc
        )

        assertTrue(analysis.hasOverlaps)
        assertEquals(1, analysis.overlapCount)
        assertEquals(2, analysis.nonOverlappingCandidates.size)
        assertEquals(listOf("Push A", "Legs A"), analysis.nonOverlappingCandidates.map { it.title })

        val overlap = analysis.overlappingCandidates.single()
        assertEquals("Pull A", overlap.candidate.title)
        assertEquals(listOf("native_oct_03_cc"), overlap.existingSessionIds)
        assertEquals(OverlapMatchReason.SAME_CALENDAR_DAY, overlap.matchReason)
        assertEquals(setOf("native_oct_03_cc"), analysis.existingOverlappingSessionIds)
    }

    @Test
    fun `timezone shift near midnight is caught by time window margin`() {
        val lateNightCsv = """
            title,start_time,end_time,exercise_title,set_index,set_type,weight_lbs,reps,notes
            "Late Session",2026-10-08 23:30:00,2026-10-09 00:15:00,"Overhead Press",0,normal,135,6,""
        """.trimIndent()
        val parseResult = HeavyCsvParser.parse(lateNightCsv, zoneId = utc)
        val existingJustAfterMidnight = ExistingSessionSnapshot(
            sessionId = "native_oct_09_early",
            date = LocalDateTime.of(2026, 10, 9, 0, 45).toInstant(utc),
            titleOrProtocol = "CYBERCRAPP",
            exerciseCount = 3,
            setCount = 9
        )

        val analysis = HeavyOverlapDetector.analyze(
            parseResult = parseResult,
            existingSessions = listOf(existingJustAfterMidnight),
            zoneId = utc
        )

        assertTrue(analysis.hasOverlaps)
        val overlap = analysis.overlappingCandidates.single()
        assertEquals(listOf("native_oct_09_early"), overlap.existingSessionIds)
        assertEquals(OverlapMatchReason.TIME_WINDOW, overlap.matchReason)
    }

    @Test
    fun `re-import of already imported session classifies as alreadyImported rather than overlap`() {
        val parseResult = HeavyCsvParser.parse(sampleCsv, zoneId = utc)
        val alreadyImportedSession = parseResult.sessions[0]
        val existingHeavy = ExistingSessionSnapshot(
            sessionId = alreadyImportedSession.sessionIdempotencyKey,
            date = alreadyImportedSession.startTime,
            titleOrProtocol = "OPS / FREE",
            exerciseCount = 1,
            setCount = 1,
            source = com.neon.ascent.core.domain.workout.models.SessionSource.HEAVY
        )

        val analysis = HeavyOverlapDetector.analyze(
            parseResult = parseResult,
            existingSessions = listOf(existingHeavy),
            zoneId = utc
        )

        assertFalse(analysis.hasOverlaps)
        assertEquals(1, analysis.alreadyImportedCandidates.size)
        assertEquals(alreadyImportedSession.sessionIdempotencyKey, analysis.alreadyImportedCandidates[0].sessionIdempotencyKey)
        assertEquals(2, analysis.nonOverlappingCandidates.size)
    }

    @Test
    fun `detectOverlaps queries WorkoutRepository with buffered range and performs no writes`() = runBlocking {
        val parseResult = HeavyCsvParser.parse(sampleCsv, zoneId = utc)
        val existingSession = WorkoutSession(
            id = "native_oct_05",
            date = LocalDateTime.of(2026, 10, 5, 18, 0).toInstant(utc),
            protocol = WorkoutProtocol.CYBER_CRAPP,
            durationSeconds = 2400
        )
        val existingLog = WorkoutLog(
            id = "log_1",
            sessionId = existingSession.id,
            exerciseId = "squat_barbell",
            order = 0,
            exerciseName = "Back Squat"
        )
        val existingSet = SetLog(
            id = "set_1",
            workoutLogId = existingLog.id,
            weight = 315f,
            reps = 8,
            isCompleted = true,
            clusterMiniSetIndex = 1
        )

        var queriedFrom: Instant? = null
        var queriedTo: Instant? = null
        var writeMethodCalled = false

        val fakeRepo = Proxy.newProxyInstance(
            WorkoutRepository::class.java.classLoader,
            arrayOf(WorkoutRepository::class.java)
        ) { _, method, args ->
            when (method.name) {
                "getSessionsBetween" -> {
                    queriedFrom = args[0] as Instant
                    queriedTo = args[1] as Instant
                    flowOf(listOf(existingSession to listOf(existingLog to listOf(existingSet))))
                }
                else -> {
                    if (method.name.startsWith("save") || method.name.startsWith("delete") || method.name.startsWith("upsert")) {
                        writeMethodCalled = true
                    }
                    throw UnsupportedOperationException("Unexpected call: ${method.name}")
                }
            }
        } as WorkoutRepository

        val detector = HeavyOverlapDetector(fakeRepo)
        val buffer = Duration.ofHours(6)
        val analysis = detector.detectOverlaps(parseResult, zoneId = utc, timezoneBuffer = buffer)

        assertFalse(writeMethodCalled)
        assertNotNull(queriedFrom)
        assertNotNull(queriedTo)
        assertEquals(
            LocalDateTime.of(2026, 10, 1, 9, 0).toInstant(utc).minus(buffer),
            queriedFrom
        )
        assertEquals(
            LocalDateTime.of(2026, 10, 5, 10, 0).toInstant(utc).plus(buffer),
            queriedTo
        )
        assertEquals(2, analysis.nonOverlappingCandidates.size)
        assertEquals(1, analysis.overlappingCandidates.size)
        assertEquals(listOf("native_oct_05"), analysis.overlappingCandidates.single().existingSessionIds)
        assertEquals(1, analysis.overlappingCandidates.single().existingSessions.single().exerciseCount)
        assertEquals(1, analysis.overlappingCandidates.single().existingSessions.single().setCount)
    }
}
