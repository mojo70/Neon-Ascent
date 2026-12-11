package com.neon.ascent.feature.codex.ui

import com.neon.ascent.core.domain.workout.models.ImbalanceAxis
import com.neon.ascent.core.domain.workout.models.ImbalanceCallout
import com.neon.ascent.core.domain.workout.models.ImbalanceDirection
import com.neon.ascent.core.domain.workout.models.MuscleMapSnapshot
import com.neon.ascent.core.domain.workout.models.MuscleRegion
import com.neon.ascent.core.domain.workout.models.MuscleRegionHeat
import org.junit.Assert.assertEquals
import org.junit.Test

class MuscleMapUiHelpersTest {

    @Test
    fun `buildRadialSectors aggregates 15 canonical regions into 8 anatomical compass sectors`() {
        val snapshot = MuscleMapSnapshot(
            regionHeats = listOf(
                MuscleRegionHeat(MuscleRegion.CHEST, 10_000.0, 0.25f, 1.0f, 10, 10),
                MuscleRegionHeat(MuscleRegion.LATS, 6_000.0, 0.15f, 0.6f, 6, 6),
                MuscleRegionHeat(MuscleRegion.UPPER_BACK, 4_000.0, 0.10f, 0.4f, 4, 4),
                MuscleRegionHeat(MuscleRegion.QUADS, 12_000.0, 0.30f, 1.0f, 8, 8),
                MuscleRegionHeat(MuscleRegion.HAMSTRINGS, 5_000.0, 0.125f, 0.42f, 4, 4),
                MuscleRegionHeat(MuscleRegion.GLUTES, 3_000.0, 0.075f, 0.25f, 4, 2)
            ),
            totalVolumeLoad = 40_000.0,
            totalWorkingSets = 36,
            callouts = emptyList(),
            includesHeavyData = false,
            hasBaselineData = false,
            hasUnilateralData = false
        )

        val sectors = buildRadialSectors(snapshot)
        assertEquals(8, sectors.size)

        val byLabel = sectors.associateBy { it.label }
        assertEquals(10_000.0, byLabel.getValue("CHEST").volumeLoad, 0.01)
        assertEquals(10_000.0, byLabel.getValue("BACK").volumeLoad, 0.01)
        assertEquals(8_000.0, byLabel.getValue("HAMS/GLUTE").volumeLoad, 0.01)
        assertEquals(1.0f, byLabel.getValue("QUADS").relativeHeat, 0.001f)
        assertEquals(0.0f, byLabel.getValue("CALVES").relativeHeat, 0.001f)
    }

    @Test
    fun `formatVolumeLoad formats raw thousands and millions compactly`() {
        assertEquals("850", formatVolumeLoad(850.0))
        assertEquals("14.6k", formatVolumeLoad(14_600.0))
        assertEquals("1.2M", formatVolumeLoad(1_200_000.0))
    }

    @Test
    fun `formatCalloutStatusTag and formatRatioLine render clear baseline-relative copy`() {
        val shifted = ImbalanceCallout(
            axis = ImbalanceAxis.PUSH_VS_PULL,
            label = "PUSH vs PULL",
            primarySideLabel = "Push",
            secondarySideLabel = "Pull",
            primaryVolume = 15_000.0,
            secondaryVolume = 10_000.0,
            currentRatio = 1.50f,
            baselineRatio = 1.10f,
            deltaVsBaselinePercent = 36.4f,
            direction = ImbalanceDirection.SHIFTED_PRIMARY,
            summaryText = "Push volume increased vs baseline."
        )
        assertEquals("↑ PUSH", formatCalloutStatusTag(shifted))
        assertEquals("CUR 1.50:1 · BASE 1.10:1", formatRatioLine(shifted))

        val noBase = shifted.copy(
            baselineRatio = null,
            deltaVsBaselinePercent = null,
            direction = ImbalanceDirection.NO_BASELINE
        )
        assertEquals("BASELINE BUILDING", formatCalloutStatusTag(noBase))
        assertEquals("CUR 1.50:1", formatRatioLine(noBase))
    }
}
