package com.neon.ascent.core.domain.notifications.brief

import com.neon.ascent.core.domain.alarm.AlarmRule
import com.neon.ascent.core.domain.glucose.GlucoseReading
import com.neon.ascent.core.domain.glucose.GlucoseSubject
import com.neon.ascent.core.domain.glucose.GlucoseSubjectType
import com.neon.ascent.core.domain.glucose.Trend
import com.neon.ascent.core.domain.notifications.models.BriefDirectiveClause
import com.neon.ascent.core.domain.notifications.models.BriefFacts
import com.neon.ascent.core.domain.notifications.models.BriefNextSession
import com.neon.ascent.core.domain.notifications.models.BriefSlot
import com.neon.ascent.core.domain.notifications.models.BriefStance
import com.neon.ascent.core.domain.notifications.models.BriefVitals
import com.neon.ascent.core.domain.notifications.models.GlucoseClauseTrigger
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class GlucoseClauseResolverTest {

    private val now = 1_750_000_000_000L
    private val minMs = 60_000L
    private val defaultRule = AlarmRule(
        highThreshold = 180,
        lowThreshold = 70,
        urgentLowThreshold = 55,
        noDataTimeoutMinutes = 20,
        enabled = true,
    )

    @Test
    fun `prefers SELF when both SELF and OTHER have triggers and never mentions OTHER`() {
        val self = GlucoseSubject.self()
        val son = GlucoseSubject.other("Son")

        val clause = GlucoseClauseResolver.resolve(
            snapshots = listOf(
                GlucoseSubjectSnapshot(
                    subject = son,
                    latestReading = GlucoseReading(
                        value = 54,
                        timestamp = now - 2 * minMs,
                        trend = Trend.Down,
                        subjectId = son.id,
                    ),
                    isFollowerExpected = false,
                    hasActiveAlarm = true,
                ),
                GlucoseSubjectSnapshot(
                    subject = self,
                    latestReading = GlucoseReading(
                        value = 62,
                        timestamp = now - 3 * minMs,
                        trend = Trend.Down,
                        subjectId = self.id,
                    ),
                    isFollowerExpected = true,
                    hasActiveAlarm = true,
                ),
            ),
            rule = defaultRule,
            nowMillis = now,
        )

        assertNotNull(clause)
        assertEquals(GlucoseSubjectType.SELF, clause!!.subjectType)
        assertEquals(GlucoseClauseTrigger.LOW, clause.trigger)
        assertEquals("Glucose 62 ↓ low", clause.cardClauseText)
        assertEquals("Glucose 62 ↓", clause.shadeClauseText)
        assertFalse(clause.cardClauseText.contains("Son", ignoreCase = true))
        assertFalse(clause.shadeClauseText.contains("Son", ignoreCase = true))
        assertTrue(clause.shadeClauseText.length < clause.cardClauseText.length)
    }

    @Test
    fun `when SELF follower is present and in range omits clause instead of mixing in OTHER`() {
        val self = GlucoseSubject.self()
        val son = GlucoseSubject.other("Son")

        val clause = GlucoseClauseResolver.resolve(
            snapshots = listOf(
                GlucoseSubjectSnapshot(
                    subject = self,
                    latestReading = GlucoseReading(
                        value = 108,
                        timestamp = now - 2 * minMs,
                        trend = Trend.Flat,
                        subjectId = self.id,
                    ),
                    isFollowerExpected = true,
                ),
                GlucoseSubjectSnapshot(
                    subject = son,
                    latestReading = GlucoseReading(
                        value = 54,
                        timestamp = now - 2 * minMs,
                        trend = Trend.Down,
                        subjectId = son.id,
                    ),
                    isFollowerExpected = false,
                    hasActiveAlarm = true,
                ),
            ),
            rule = defaultRule,
            nowMillis = now,
        )

        assertNull(clause)
    }

    @Test
    fun `uses named OTHER when only following OTHER and SELF has no active or fresh data`() {
        val self = GlucoseSubject.self()
        val son = GlucoseSubject.other("Son")

        val clause = GlucoseClauseResolver.resolve(
            snapshots = listOf(
                GlucoseSubjectSnapshot(
                    subject = self,
                    latestReading = GlucoseReading(
                        value = 60,
                        timestamp = now - 180 * minMs, // stale, not followed
                        trend = Trend.Down,
                        subjectId = self.id,
                    ),
                    isFollowerExpected = false,
                ),
                GlucoseSubjectSnapshot(
                    subject = son,
                    latestReading = GlucoseReading(
                        value = 54,
                        timestamp = now - 2 * minMs,
                        trend = Trend.Down,
                        subjectId = son.id,
                    ),
                    isFollowerExpected = true,
                    hasActiveAlarm = true,
                ),
            ),
            rule = defaultRule,
            nowMillis = now,
        )

        assertNotNull(clause)
        assertEquals(son.id, clause!!.subjectId)
        assertEquals(GlucoseSubjectType.OTHER, clause.subjectType)
        assertEquals(GlucoseClauseTrigger.URGENT_LOW, clause.trigger)
        assertEquals("Son's glucose 54 ↓ urgent low", clause.cardClauseText)
        assertEquals("Son's glucose 54 urgent low", clause.shadeClauseText)
        assertTrue(clause.shadeClauseText.length < clause.cardClauseText.length)
        assertTrue(BriefCopyValidator.isValid(clause.cardClauseText))
        assertTrue(BriefCopyValidator.isValid(clause.shadeClauseText))
    }

    @Test
    fun `multiple OTHER subjects picks active alarm first and never mentions second subject`() {
        val son = GlucoseSubject.other("Son")
        val maya = GlucoseSubject.other("Maya")

        val clause = GlucoseClauseResolver.resolve(
            snapshots = listOf(
                GlucoseSubjectSnapshot(
                    subject = maya,
                    latestReading = GlucoseReading(
                        value = 52,
                        timestamp = now - 1 * minMs,
                        trend = Trend.DoubleDown,
                        subjectId = maya.id,
                    ),
                    isFollowerExpected = false,
                    hasActiveAlarm = false,
                ),
                GlucoseSubjectSnapshot(
                    subject = son,
                    latestReading = GlucoseReading(
                        value = 215,
                        timestamp = now - 4 * minMs,
                        trend = Trend.Up,
                        subjectId = son.id,
                    ),
                    isFollowerExpected = true,
                    hasActiveAlarm = true,
                ),
            ),
            rule = defaultRule,
            nowMillis = now,
        )

        assertNotNull(clause)
        assertEquals(son.id, clause!!.subjectId)
        assertEquals(GlucoseClauseTrigger.HIGH, clause.trigger)
        assertEquals("Son's glucose 215 ↑ high", clause.cardClauseText)
        assertEquals("Son's glucose 215 ↑", clause.shadeClauseText)
        assertFalse(clause.cardClauseText.contains("Maya", ignoreCase = true))
        assertFalse(clause.shadeClauseText.contains("Maya", ignoreCase = true))
    }

    @Test
    fun `multiple OTHER subjects without active alarm picks most urgent then most recent reading`() {
        val son = GlucoseSubject.other("Son")
        val maya = GlucoseSubject.other("Maya")

        // Urgent low beats high even if high is slightly newer
        val urgentWins = GlucoseClauseResolver.resolve(
            snapshots = listOf(
                GlucoseSubjectSnapshot(
                    subject = maya,
                    latestReading = GlucoseReading(
                        value = 230,
                        timestamp = now - 1 * minMs,
                        trend = Trend.Up,
                        subjectId = maya.id,
                    ),
                ),
                GlucoseSubjectSnapshot(
                    subject = son,
                    latestReading = GlucoseReading(
                        value = 53,
                        timestamp = now - 5 * minMs,
                        trend = Trend.Down,
                        subjectId = son.id,
                    ),
                ),
            ),
            rule = defaultRule,
            nowMillis = now,
        )

        assertNotNull(urgentWins)
        assertEquals(son.id, urgentWins!!.subjectId)
        assertFalse(urgentWins.cardClauseText.contains("Maya", ignoreCase = true))

        // Same urgency -> most recent reading wins
        val newerWins = GlucoseClauseResolver.resolve(
            snapshots = listOf(
                GlucoseSubjectSnapshot(
                    subject = son,
                    latestReading = GlucoseReading(
                        value = 64,
                        timestamp = now - 8 * minMs,
                        trend = Trend.Down,
                        subjectId = son.id,
                    ),
                ),
                GlucoseSubjectSnapshot(
                    subject = maya,
                    latestReading = GlucoseReading(
                        value = 66,
                        timestamp = now - 2 * minMs,
                        trend = Trend.Down,
                        subjectId = maya.id,
                    ),
                ),
            ),
            rule = defaultRule,
            nowMillis = now,
        )

        assertNotNull(newerWins)
        assertEquals(maya.id, newerWins!!.subjectId)
        assertFalse(newerWins.cardClauseText.contains("Son", ignoreCase = true))
    }

    @Test
    fun `triggers rapid fall and rapid rise when value is in range and trend is available`() {
        val self = GlucoseSubject.self()

        val rapidFall = GlucoseClauseResolver.resolve(
            snapshots = listOf(
                GlucoseSubjectSnapshot(
                    subject = self,
                    latestReading = GlucoseReading(
                        value = 112,
                        timestamp = now - 2 * minMs,
                        trend = Trend.DoubleDown,
                        subjectId = self.id,
                    ),
                    isFollowerExpected = true,
                )
            ),
            rule = defaultRule,
            nowMillis = now,
        )

        assertNotNull(rapidFall)
        assertEquals(GlucoseClauseTrigger.RAPID_FALL, rapidFall!!.trigger)
        assertEquals("Glucose 112 ⇊ falling fast", rapidFall.cardClauseText)
        assertEquals("Glucose 112 ⇊", rapidFall.shadeClauseText)
        assertTrue(rapidFall.shadeClauseText.length < rapidFall.cardClauseText.length)

        val rapidRise = GlucoseClauseResolver.resolve(
            snapshots = listOf(
                GlucoseSubjectSnapshot(
                    subject = self,
                    latestReading = GlucoseReading(
                        value = 140,
                        timestamp = now - 2 * minMs,
                        trend = Trend.DoubleUp,
                        subjectId = self.id,
                    ),
                    isFollowerExpected = true,
                )
            ),
            rule = defaultRule,
            nowMillis = now,
        )

        assertNotNull(rapidRise)
        assertEquals(GlucoseClauseTrigger.RAPID_RISE, rapidRise!!.trigger)
        assertEquals("Glucose 140 ⇈ rising fast", rapidRise.cardClauseText)
        assertEquals("Glucose 140 ⇈", rapidRise.shadeClauseText)
        assertTrue(rapidRise.shadeClauseText.length < rapidRise.cardClauseText.length)
    }

    @Test
    fun `triggers no data past timeout only when follower is expected to be running`() {
        val self = GlucoseSubject.self()
        val staleReading = GlucoseReading(
            value = 110,
            timestamp = now - 25 * minMs,
            trend = Trend.Flat,
            subjectId = self.id,
        )

        val whenExpected = GlucoseClauseResolver.resolve(
            snapshots = listOf(
                GlucoseSubjectSnapshot(
                    subject = self,
                    latestReading = staleReading,
                    isFollowerExpected = true,
                )
            ),
            rule = defaultRule,
            nowMillis = now,
        )

        assertNotNull(whenExpected)
        assertEquals(GlucoseClauseTrigger.NO_DATA, whenExpected!!.trigger)
        assertEquals(25L, whenExpected.noDataMinutes)
        assertEquals("No glucose data for 25 min", whenExpected.cardClauseText)
        assertEquals("No glucose data 25 min", whenExpected.shadeClauseText)
        assertTrue(whenExpected.shadeClauseText.length < whenExpected.cardClauseText.length)
        assertFalse(whenExpected.cardClauseText.contains("ERROR", ignoreCase = true))

        val whenNotExpected = GlucoseClauseResolver.resolve(
            snapshots = listOf(
                GlucoseSubjectSnapshot(
                    subject = self,
                    latestReading = staleReading,
                    isFollowerExpected = false,
                )
            ),
            rule = defaultRule,
            nowMillis = now,
        )

        assertNull(whenNotExpected)
    }

    @Test
    fun `ignores reading with mismatched subjectId to enforce strict subject isolation`() {
        val self = GlucoseSubject.self()
        val son = GlucoseSubject.other("Son")

        val clause = GlucoseClauseResolver.resolve(
            snapshots = listOf(
                GlucoseSubjectSnapshot(
                    subject = self,
                    latestReading = GlucoseReading(
                        value = 50,
                        timestamp = now - 1 * minMs,
                        trend = Trend.Down,
                        subjectId = son.id, // mismatched!
                    ),
                    isFollowerExpected = false,
                )
            ),
            rule = defaultRule,
            nowMillis = now,
        )

        assertNull(clause)
    }

    @Test
    fun `AmTemplateWriter appends glucose clause without replacing pulse or adding second action`() {
        val self = GlucoseSubject.self()
        val glucoseClause = GlucoseClauseResolver.resolve(
            snapshots = listOf(
                GlucoseSubjectSnapshot(
                    subject = self,
                    latestReading = GlucoseReading(
                        value = 62,
                        timestamp = now - 2 * minMs,
                        trend = Trend.Down,
                        subjectId = self.id,
                    ),
                    isFollowerExpected = true,
                )
            ),
            rule = defaultRule,
            nowMillis = now,
        )

        val facts = BriefFacts(
            slot = BriefSlot.AM,
            vitals = BriefVitals(
                sleepMinutes = 327,
                needMin = 440,
                rhrLast = 62.0,
                rhrBaseline7d = 54.0,
            ),
            nextSession = BriefNextSession(
                scheduled = true,
                dayType = "Push",
                isWeeklyTargetMet = false,
            ),
            directiveClause = BriefDirectiveClause(
                clauseText = "Ship protocol — 12d left",
                namedDirectiveId = "dir_1",
            ),
            glucoseClause = glucoseClause,
        )

        val copy = AmTemplateWriter.write(facts, BriefStance.HOLD)

        assertEquals("Short night — 5h27 of 7h20", copy.shadeHeadline)
        assertTrue(copy.cardBody.contains("THROTTLE — RHR 62 (usual 54) — keep intensity easy"))
        assertTrue(copy.cardBody.contains("Glucose 62 ↓ low"))
        assertTrue(copy.cardBody.contains("Ship protocol — 12d left"))
        assertTrue(copy.shadeBody.contains("Glucose 62 ↓"))
        assertFalse(copy.shadeBody.contains("Glucose 62 ↓ low"))
        assertTrue(copy.actions.size <= 1)
        assertTrue(BriefCopyValidator.isValid(copy.shadeBody, facts))
        assertTrue(BriefCopyValidator.isValid(copy.cardBody, facts))
    }

    @Test
    fun `PmTemplateWriter includes glucose clause without altering PM shadeAllowed timing rule`() {
        val son = GlucoseSubject.other("Son")
        val glucoseClause = GlucoseClauseResolver.resolve(
            snapshots = listOf(
                GlucoseSubjectSnapshot(
                    subject = son,
                    latestReading = GlucoseReading(
                        value = 54,
                        timestamp = now - 2 * minMs,
                        trend = Trend.Down,
                        subjectId = son.id,
                    ),
                    isFollowerExpected = true,
                    hasActiveAlarm = true,
                )
            ),
            rule = defaultRule,
            nowMillis = now,
        )

        // On-track evening: shadeAllowed must remain false (existing PM timing unchanged)
        val onTrackFacts = BriefFacts(
            slot = BriefSlot.PM,
            vitals = BriefVitals(chargeNow = 70, seed = 80, needMin = 440),
            glucoseClause = glucoseClause,
        )
        val onTrackCopy = PmTemplateWriter.write(onTrackFacts, BriefStance.HOLD)
        assertFalse(onTrackCopy.shadeAllowed)
        assertTrue(onTrackCopy.cardBody.contains("Son's glucose 54 ↓ urgent low"))
        assertTrue(onTrackCopy.shadeBody.contains("Son's glucose 54 urgent low"))
        assertFalse(onTrackCopy.shadeBody.contains("Son's glucose 54 ↓ urgent low"))

        // Low-charge evening: shadeAllowed remains true and includes shorter shade clause
        val needFacts = BriefFacts(
            slot = BriefSlot.PM,
            vitals = BriefVitals(chargeNow = 30, seed = 80, needMin = 440),
            glucoseClause = glucoseClause,
        )
        val needCopy = PmTemplateWriter.write(needFacts, BriefStance.HOLD)
        assertTrue(needCopy.shadeAllowed)
        assertTrue(needCopy.shadeBody.contains("Tank dropped 50"))
        assertTrue(needCopy.shadeBody.contains("Son's glucose 54 urgent low"))
        assertEquals(1, needCopy.actions.size)
    }

    @Test
    fun `stripGlucoseClauseLines removes persisted glucose lines while preserving pulse lines`() {
        val cardBody = listOf(
            "Short night — 5h 27m of 7h 20m.",
            "THROTTLE — RHR 62 (usual 54) — keep intensity easy",
            "Glucose 62 ↓ low",
            "Son's glucose 54 ↓ urgent low",
            "No glucose data for 25 min",
            "Ship protocol — 12d left",
        ).joinToString("\n")

        val stripped = GlucoseClauseResolver.stripGlucoseClauseLines(cardBody)
        assertEquals(
            "Short night — 5h 27m of 7h 20m.\n" +
                "THROTTLE — RHR 62 (usual 54) — keep intensity easy\n" +
                "Ship protocol — 12d left",
            stripped,
        )
    }
}
