package com.neon.ascent.feature.workout.ui

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class OnboardingInductionImportTest {

    @Test
    fun inductionIncludesOptionalHevyImportAsStepSeven() {
        assertEquals(7, OnboardingUiState.TOTAL_STEPS)
        val initial = OnboardingUiState()
        assertEquals(1, initial.currentStep)
        assertFalse(initial.hasImportedHeavyHistory)
        assertEquals(0, initial.importedHeavySessionsCount)
        assertEquals(0, initial.importedHeavySetsCount)
    }

    @Test
    fun importedHeavySummaryMarksStepSevenAsImported() {
        val afterImport = OnboardingUiState(
            currentStep = OnboardingUiState.TOTAL_STEPS,
            importedHeavySessionsCount = 12,
            importedHeavySetsCount = 148
        )
        assertTrue(afterImport.hasImportedHeavyHistory)
        assertEquals(12, afterImport.importedHeavySessionsCount)
        assertEquals(148, afterImport.importedHeavySetsCount)
    }
}
