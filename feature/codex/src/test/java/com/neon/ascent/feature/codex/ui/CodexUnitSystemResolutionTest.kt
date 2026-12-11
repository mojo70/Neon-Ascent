package com.neon.ascent.feature.codex.ui

import com.neon.ascent.core.domain.workout.models.UnitSystem
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class CodexUnitSystemResolutionTest {

    @Test
    fun `explicit app-wide Imperial preference overrides stale Metric workout profile`() {
        val resolved = resolveCodexUnitSystem(
            explicitPreferenceUnit = "Imperial",
            characterUnits = "Imperial",
            workoutProfileUnitSystem = UnitSystem.METRIC
        )

        assertEquals(UnitSystem.IMPERIAL, resolved)
        assertTrue(CodexUiState(unitSystem = resolved).isImperial)
    }

    @Test
    fun `explicit app-wide Metric preference overrides Imperial workout profile`() {
        val resolved = resolveCodexUnitSystem(
            explicitPreferenceUnit = "Metric",
            characterUnits = "Metric",
            workoutProfileUnitSystem = UnitSystem.IMPERIAL
        )

        assertEquals(UnitSystem.METRIC, resolved)
        assertFalse(CodexUiState(unitSystem = resolved).isImperial)
    }

    @Test
    fun `falls back to character units when explicit preference has not been persisted`() {
        val resolvedImperial = resolveCodexUnitSystem(
            explicitPreferenceUnit = null,
            characterUnits = "Imperial",
            workoutProfileUnitSystem = UnitSystem.METRIC
        )
        assertEquals(UnitSystem.IMPERIAL, resolvedImperial)

        val resolvedMetric = resolveCodexUnitSystem(
            explicitPreferenceUnit = null,
            characterUnits = "metric",
            workoutProfileUnitSystem = UnitSystem.IMPERIAL
        )
        assertEquals(UnitSystem.METRIC, resolvedMetric)
    }

    @Test
    fun `falls back to workout profile then Imperial default when higher sources are absent`() {
        assertEquals(
            UnitSystem.METRIC,
            resolveCodexUnitSystem(
                explicitPreferenceUnit = null,
                characterUnits = null,
                workoutProfileUnitSystem = UnitSystem.METRIC
            )
        )
        assertEquals(
            UnitSystem.IMPERIAL,
            resolveCodexUnitSystem(
                explicitPreferenceUnit = null,
                characterUnits = "",
                workoutProfileUnitSystem = null
            )
        )
    }
}
