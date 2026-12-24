package com.neon.ascent.feature.codex.ui

import com.neon.ascent.core.domain.glucose.GlucoseAccount
import com.neon.ascent.core.domain.glucose.GlucoseDataSource
import com.neon.ascent.core.domain.glucose.GlucoseReading
import com.neon.ascent.core.domain.glucose.GlucoseSubject
import com.neon.ascent.core.domain.glucose.Trend
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import java.time.LocalDate
import java.time.ZoneOffset

class GlucoseCodexSeriesTest {

    private val utc = ZoneOffset.UTC

    @Test
    fun `glucose lives under VITALS without creating a fifth Codex wing`() {
        assertEquals(
            listOf(CodexWing.OPS_LOG, CodexWing.VITALS, CodexWing.STACK, CodexWing.CHRONICLE),
            CodexWing.entries
        )
        assertTrue(VitalsGroup.entries.contains(VitalsGroup.GLUCOSE))
        assertTrue(VitalsType.entries.contains(VitalsType.GLUCOSE))
        assertEquals(CodexPeriod.THIRTY_DAYS, CodexUiState().selectedPeriod)
    }

    @Test
    fun `empty reading history produces empty archive state`() {
        val start = LocalDate.of(2026, 11, 22).atStartOfDay(utc).toInstant().toEpochMilli()
        val end = LocalDate.of(2026, 12, 23).atStartOfDay(utc).toInstant().toEpochMilli()

        val archive = buildGlucoseCodexArchive(
            readings = emptyList(),
            startMillis = start,
            endMillis = end,
            zone = utc
        )

        assertTrue(archive.isEmpty)
        assertTrue(archive.points.isEmpty())
        assertTrue(archive.vitalsPoints.isEmpty())
        assertEquals(0, archive.totalReadings)
        assertNull(archive.latestReading)
        assertTrue(archive.sourcesPresent.isEmpty())
    }

    @Test
    fun `combines Share and Nightscout readings in 30D window chronologically in mg per dL`() {
        val day1 = LocalDate.of(2026, 12, 1)
        val day2 = LocalDate.of(2026, 12, 10)
        val outsideDay = LocalDate.of(2026, 11, 1)

        val start = LocalDate.of(2026, 11, 22).atStartOfDay(utc).toInstant().toEpochMilli()
        val end = LocalDate.of(2026, 12, 23).atStartOfDay(utc).toInstant().toEpochMilli()

        val day1Morning = day1.atTime(8, 0).toInstant(utc).toEpochMilli()
        val day1Evening = day1.atTime(20, 0).toInstant(utc).toEpochMilli()
        val day2Noon = day2.atTime(12, 0).toInstant(utc).toEpochMilli()
        val tooOld = outsideDay.atTime(12, 0).toInstant(utc).toEpochMilli()

        val readings = listOf(
            GlucoseReading(value = 140, timestamp = day2Noon, trend = Trend.Up, source = GlucoseDataSource.NIGHTSCOUT),
            GlucoseReading(value = 100, timestamp = day1Morning, trend = Trend.Flat, source = GlucoseDataSource.SHARE),
            GlucoseReading(value = 120, timestamp = day1Evening, trend = Trend.FortyFiveUp, source = GlucoseDataSource.SHARE),
            GlucoseReading(value = 95, timestamp = tooOld, trend = Trend.Flat, source = GlucoseDataSource.SHARE),
            GlucoseReading(value = 0, timestamp = day1Morning + 60_000L, trend = Trend.None, source = GlucoseDataSource.SHARE)
        )

        val archive = buildGlucoseCodexArchive(
            readings = readings,
            startMillis = start,
            endMillis = end,
            zone = utc
        )

        assertEquals(2, archive.points.size)
        assertEquals(3, archive.totalReadings)
        assertEquals(setOf(GlucoseDataSource.SHARE, GlucoseDataSource.NIGHTSCOUT), archive.sourcesPresent)
        assertEquals(140, archive.latestReading?.value)
        assertEquals(GlucoseDataSource.NIGHTSCOUT, archive.latestReading?.source)

        // Chronological order: day1 then day2
        assertEquals(day1, archive.points[0].date)
        assertEquals(110.0, archive.points[0].averageMgDl, 0.001)
        assertEquals(100, archive.points[0].minMgDl)
        assertEquals(120, archive.points[0].maxMgDl)
        assertEquals(120, archive.points[0].latestMgDl)
        assertEquals(2, archive.points[0].readingCount)
        assertEquals(setOf(GlucoseDataSource.SHARE), archive.points[0].sources)

        assertEquals(day2, archive.points[1].date)
        assertEquals(140.0, archive.points[1].averageMgDl, 0.001)
        assertEquals(1, archive.points[1].readingCount)
        assertEquals(setOf(GlucoseDataSource.NIGHTSCOUT), archive.points[1].sources)

        assertEquals(listOf(VitalsPoint(day1, 110.0), VitalsPoint(day2, 140.0)), archive.vitalsPoints)
    }

    @Test
    fun `glucose formatting always uses mg per dL regardless of unit system`() {
        assertEquals("118 mg/dL", formatHeaderValue(118.4, VitalsType.GLUCOSE, isImperial = true))
        assertEquals("118 mg/dL", formatHeaderValue(118.4, VitalsType.GLUCOSE, isImperial = false))
        assertEquals("119 mg/dL", formatHeaderValue(118.6, VitalsType.GLUCOSE, isImperial = true))
        assertEquals("118", formatAxisValue(118.4, VitalsType.GLUCOSE, isImperial = true))
        assertEquals("118", formatAxisValue(118.4, VitalsType.GLUCOSE, isImperial = false))
    }

    @Test
    fun `highlights current point only when latest reading is recent`() {
        val now = LocalDate.of(2026, 12, 22).atTime(14, 0).toInstant(utc).toEpochMilli()
        val start = LocalDate.of(2026, 11, 22).atStartOfDay(utc).toInstant().toEpochMilli()
        val end = LocalDate.of(2026, 12, 23).atStartOfDay(utc).toInstant().toEpochMilli()

        val recentArchive = buildGlucoseCodexArchive(
            readings = listOf(
                GlucoseReading(value = 114, timestamp = now - 30L * 60L * 1000L, trend = Trend.Flat)
            ),
            startMillis = start,
            endMillis = end,
            zone = utc
        )
        assertTrue(shouldHighlightCurrentGlucosePoint(recentArchive, nowMillis = now))

        val staleArchive = buildGlucoseCodexArchive(
            readings = listOf(
                GlucoseReading(value = 114, timestamp = now - 48L * 60L * 60L * 1000L, trend = Trend.Flat)
            ),
            startMillis = start,
            endMillis = end,
            zone = utc
        )
        assertEquals(false, shouldHighlightCurrentGlucosePoint(staleArchive, nowMillis = now))
        assertEquals(false, shouldHighlightCurrentGlucosePoint(GlucoseCodexArchiveState(), nowMillis = now))
    }

    @Test
    fun `resolves subtle Nightscout source badge only when Nightscout supplied data`() {
        val start = LocalDate.of(2026, 11, 22).atStartOfDay(utc).toInstant().toEpochMilli()
        val end = LocalDate.of(2026, 12, 23).atStartOfDay(utc).toInstant().toEpochMilli()
        val day1Ts = LocalDate.of(2026, 12, 10).atTime(12, 0).toInstant(utc).toEpochMilli()
        val day2Ts = LocalDate.of(2026, 12, 11).atTime(12, 0).toInstant(utc).toEpochMilli()

        val shareOnly = buildGlucoseCodexArchive(
            readings = listOf(
                GlucoseReading(value = 110, timestamp = day1Ts, source = GlucoseDataSource.SHARE)
            ),
            startMillis = start,
            endMillis = end,
            zone = utc
        )
        assertNull(resolveGlucoseSourceBadge(shareOnly))
        assertNull(resolveGlucoseSourceBadge(shareOnly, shareOnly.points.first()))

        val latestNightscout = buildGlucoseCodexArchive(
            readings = listOf(
                GlucoseReading(value = 110, timestamp = day1Ts, source = GlucoseDataSource.SHARE),
                GlucoseReading(value = 132, timestamp = day2Ts, source = GlucoseDataSource.NIGHTSCOUT)
            ),
            startMillis = start,
            endMillis = end,
            zone = utc
        )
        assertEquals("VIA NIGHTSCOUT", resolveGlucoseSourceBadge(latestNightscout))
        assertNull(resolveGlucoseSourceBadge(latestNightscout, latestNightscout.points[0]))
        assertEquals("VIA NIGHTSCOUT", resolveGlucoseSourceBadge(latestNightscout, latestNightscout.points[1]))

        val mixedSeriesLatestShare = buildGlucoseCodexArchive(
            readings = listOf(
                GlucoseReading(value = 128, timestamp = day1Ts, source = GlucoseDataSource.NIGHTSCOUT),
                GlucoseReading(value = 115, timestamp = day2Ts, source = GlucoseDataSource.SHARE)
            ),
            startMillis = start,
            endMillis = end,
            zone = utc
        )
        assertEquals("INCL. NIGHTSCOUT", resolveGlucoseSourceBadge(mixedSeriesLatestShare))
    }

    @Test
    fun `computes distinct padded Y-axis bounds and formats selection callout`() {
        val singleDay = GlucoseArchivePoint(
            date = LocalDate.of(2026, 12, 15),
            averageMgDl = 115.0,
            minMgDl = 115,
            maxMgDl = 115,
            latestMgDl = 115,
            latestTimestampMillis = 1_000L,
            readingCount = 1,
            sources = setOf(GlucoseDataSource.SHARE)
        )
        val bounds = computeGlucoseYAxisBounds(listOf(singleDay))
        assertTrue(bounds.minY < bounds.midY)
        assertTrue(bounds.midY < bounds.maxY)
        assertEquals("110", formatAxisValue(bounds.minY, VitalsType.GLUCOSE))
        assertEquals("115", formatAxisValue(bounds.midY, VitalsType.GLUCOSE))
        assertEquals("120", formatAxisValue(bounds.maxY, VitalsType.GLUCOSE))

        assertEquals("Tue, Dec 15: 115 mg/dL", formatGlucosePointSelection(singleDay))

        val multiDay = singleDay.copy(minMgDl = 96, maxMgDl = 142, readingCount = 12)
        assertEquals("Tue, Dec 15: 115 mg/dL avg (96-142)", formatGlucosePointSelection(multiDay))
    }

    @Test
    fun `point hit test resolves nearest plotted day cleanly`() {
        assertNull(findNearestGlucosePointIndex(emptyList(), touchX = 50f, plotLeft = 10f, plotWidth = 100f))

        val day1 = GlucoseArchivePoint(
            date = LocalDate.of(2026, 12, 1),
            averageMgDl = 105.0,
            minMgDl = 105,
            maxMgDl = 105,
            latestMgDl = 105,
            latestTimestampMillis = 1_000L,
            readingCount = 1,
            sources = setOf(GlucoseDataSource.SHARE)
        )
        assertEquals(0, findNearestGlucosePointIndex(listOf(day1), touchX = 999f, plotLeft = 10f, plotWidth = 100f))

        val day4 = day1.copy(date = LocalDate.of(2026, 12, 4), averageMgDl = 125.0)
        val day11 = day1.copy(date = LocalDate.of(2026, 12, 11), averageMgDl = 112.0)
        val series = listOf(day1, day4, day11)
        // Plot spans 10 days across [10f, 110f]: day1 @ 10f, day4 @ 40f, day11 @ 110f
        assertEquals(0, findNearestGlucosePointIndex(series, touchX = 12f, plotLeft = 10f, plotWidth = 100f))
        assertEquals(1, findNearestGlucosePointIndex(series, touchX = 48f, plotLeft = 10f, plotWidth = 100f))
        assertEquals(2, findNearestGlucosePointIndex(series, touchX = 95f, plotLeft = 10f, plotWidth = 100f))
    }

    @Test
    fun `subject resolution defaults to SELF when present and preserves explicit selection`() {
        val self = GlucoseSubject.self()
        val alex = GlucoseSubject.other(displayName = "Alex", id = "other_alex")
        val zara = GlucoseSubject.other(displayName = "Zara", id = "other_zara")

        // Defaults to SELF even if list starts with OTHER
        assertEquals(self, resolveSelectedGlucoseSubject(listOf(alex, self, zara), currentSelectionId = null))

        // Preserves explicit valid selection
        assertEquals(alex, resolveSelectedGlucoseSubject(listOf(self, alex), currentSelectionId = alex.id))

        // Falls back to SELF when explicit selection disappears
        assertEquals(self, resolveSelectedGlucoseSubject(listOf(self, zara), currentSelectionId = alex.id))

        // Falls back to first OTHER when SELF is not present
        assertEquals(alex, resolveSelectedGlucoseSubject(listOf(alex, zara), currentSelectionId = null))

        // Empty list returns SELF
        assertEquals(self, resolveSelectedGlucoseSubject(emptyList(), currentSelectionId = null))
    }

    @Test
    fun `archive strictly isolates readings by subject and never mixes or averages across subjects`() {
        val self = GlucoseSubject.self()
        val alex = GlucoseSubject.other(displayName = "Alex", id = "other_alex")

        val day = LocalDate.of(2026, 12, 15)
        val tsMorning = day.atTime(9, 0).toInstant(utc).toEpochMilli()
        val tsNoon = day.atTime(12, 0).toInstant(utc).toEpochMilli()
        val start = LocalDate.of(2026, 12, 1).atStartOfDay(utc).toInstant().toEpochMilli()
        val end = LocalDate.of(2026, 12, 23).atStartOfDay(utc).toInstant().toEpochMilli()

        val mixedReadings = listOf(
            GlucoseReading(value = 100, timestamp = tsMorning, subjectId = self.id, source = GlucoseDataSource.SHARE),
            GlucoseReading(value = 110, timestamp = tsNoon, subjectId = self.id, source = GlucoseDataSource.SHARE),
            GlucoseReading(value = 210, timestamp = tsMorning, subjectId = alex.id, source = GlucoseDataSource.NIGHTSCOUT),
            GlucoseReading(value = 230, timestamp = tsNoon, subjectId = alex.id, source = GlucoseDataSource.NIGHTSCOUT)
        )

        val selfArchive = buildGlucoseCodexArchive(
            readings = mixedReadings,
            startMillis = start,
            endMillis = end,
            subject = self,
            zone = utc
        )
        assertEquals(self, selfArchive.subject)
        assertEquals(2, selfArchive.totalReadings)
        assertEquals(105.0, selfArchive.points.single().averageMgDl, 0.001)
        assertEquals(setOf(GlucoseDataSource.SHARE), selfArchive.sourcesPresent)
        assertEquals(
            "You · Tue, Dec 15: 105 mg/dL avg (100-110)",
            formatGlucosePointSelection(selfArchive.points.single(), self)
        )

        val alexArchive = buildGlucoseCodexArchive(
            readings = mixedReadings,
            startMillis = start,
            endMillis = end,
            subject = alex,
            zone = utc
        )
        assertEquals(alex, alexArchive.subject)
        assertEquals(2, alexArchive.totalReadings)
        assertEquals(220.0, alexArchive.points.single().averageMgDl, 0.001)
        assertEquals(setOf(GlucoseDataSource.NIGHTSCOUT), alexArchive.sourcesPresent)
        assertEquals(
            "Alex · Tue, Dec 15: 220 mg/dL avg (210-230)",
            formatGlucosePointSelection(alexArchive.points.single(), alex)
        )
    }

    @Test
    fun `resolveCodexGlucoseSubjects feeds selector from account list and updates display names`() {
        val selfAccount = GlucoseAccount.self()
        val mayaAccount = GlucoseAccount.other(
            displayName = "Maya Updated",
            id = "acct_maya",
            subjectId = "other_maya"
        )
        val staleArchiveMaya = GlucoseSubject.other(displayName = "Maya Old", id = "other_maya")
        val legacyArchivedAlex = GlucoseSubject.other(displayName = "Alex", id = "other_alex")

        val resolved = resolveCodexGlucoseSubjects(
            accounts = listOf(mayaAccount, selfAccount),
            archiveSubjects = listOf(staleArchiveMaya, legacyArchivedAlex)
        )

        assertEquals(
            listOf("You", "Alex", "Maya Updated"),
            resolved.map { it.resolvedDisplayName }
        )
        assertEquals(
            listOf("self", "other_alex", "other_maya"),
            resolved.map { it.id }
        )
        assertEquals(listOf(GlucoseSubject.self()), resolveCodexGlucoseSubjects(emptyList(), emptyList()))
    }
}
