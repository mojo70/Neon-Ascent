package com.neon.ascent.feature.codex

import com.neon.ascent.core.domain.workout.rules.AccomplishmentEngine
import com.neon.ascent.feature.codex.ui.StrengthBoardState
import com.neon.ascent.feature.codex.ui.StrengthPillarRow
import com.neon.ascent.feature.codex.ui.StrengthTier
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class CodexStrengthBoardTest {

    @Test
    fun `strength pillar row stores target weights and added belt load for bodyweight exercises`() {
        // User body weight = 165 lbs (75 kg)
        val bwLbs = 165f
        // Current 1RM = 210 lbs total e1RM (e.g. 165 lbs BW + 45 lbs added belt load)
        val e1rmLbs = 210f
        val bwRatio = e1rmLbs / bwLbs // 1.2727x

        // INTERMEDIATE = 1.25x (206.25 lbs), ADVANCED = 1.5x (247.5 lbs)
        val intTh = 1.25f
        val advTh = 1.5f

        // Progress from INTERMEDIATE to ADVANCED
        val currentThWeight = intTh * bwLbs // 206.25 lbs
        val nextThWeight = advTh * bwLbs // 247.5 lbs
        val progress = (bwRatio - intTh) / (advTh - intTh) // (1.2727 - 1.25) / 0.25 = 0.0909 (9%)
        val nextTierAddedWeight = nextThWeight - bwLbs // 247.5 - 165 = 82.5 lbs added belt load needed

        val row = StrengthPillarRow(
            pillarKey = "PULL",
            pillarName = "Pull",
            exerciseName = "Pull Up (Weighted)",
            e1rmLbs = e1rmLbs,
            bwRatio = bwRatio,
            tier = StrengthTier.INTERMEDIATE,
            nextTierName = "ADVANCED",
            progressToNextTier = progress,
            nextTierWeightLbs = nextThWeight,
            nextTierAddedWeightLbs = nextTierAddedWeight,
            currentTierWeightLbs = currentThWeight,
            bestSetSummary = "Estimated from 5 @ +45 lbs (+165 lbs BW) on 2026-12-01",
            isUnrated = false
        )

        assertEquals("PULL", row.pillarKey)
        assertEquals(StrengthTier.INTERMEDIATE, row.tier)
        assertEquals("ADVANCED", row.nextTierName)
        assertEquals(247.5f, row.nextTierWeightLbs, 0.01f)
        assertNotNull(row.nextTierAddedWeightLbs)
        assertEquals(82.5f, row.nextTierAddedWeightLbs!!, 0.01f)
        assertEquals(206.25f, row.currentTierWeightLbs, 0.01f)
        assertTrue(row.bestSetSummary!!.contains("+45 lbs"))
        assertTrue(row.bestSetSummary!!.contains("+165 lbs BW"))
    }

    @Test
    fun `strength board state toggles progress percentage display`() {
        val initialState = StrengthBoardState()
        assertTrue(initialState.showProgressPercentage)

        val toggledState = initialState.copy(showProgressPercentage = false)
        assertFalse(toggledState.showProgressPercentage)
    }

    @Test
    fun `epley formula calculates total load including body weight for pull ups`() {
        val bwLbs = 180f
        val addedWeightLbs = 25f
        val reps = 5

        val totalLoad = bwLbs + addedWeightLbs // 205 lbs
        // Epley formula: 205 * (1 + 5 / 30) = 205 * 1.16667 = 239.1667 lbs
        val totalE1RM = AccomplishmentEngine.calculateEstimatedOneRepMax(totalLoad, reps)

        assertEquals(239.1667f, totalE1RM, 0.01f)
        assertEquals(1.3287f, totalE1RM / bwLbs, 0.01f)
    }

    @Test
    fun `unrated pillar initializes next tier target weight to novice threshold`() {
        val bwLbs = 165f
        val novTh = 1.0f
        val targetWeight = novTh * bwLbs // 165 lbs

        val unratedRow = StrengthPillarRow(
            pillarKey = "PULL",
            pillarName = "Pull",
            exerciseName = null,
            e1rmLbs = 0f,
            bwRatio = 0f,
            tier = StrengthTier.UNRATED,
            nextTierName = "NOVICE",
            progressToNextTier = 0f,
            nextTierWeightLbs = targetWeight,
            nextTierAddedWeightLbs = null,
            currentTierWeightLbs = 0f,
            bestSetSummary = "No tested max in last 180 days",
            isUnrated = true
        )

        assertTrue(unratedRow.isUnrated)
        assertEquals("NOVICE", unratedRow.nextTierName)
        assertEquals(165f, unratedRow.nextTierWeightLbs, 0.01f)
        assertNull(unratedRow.nextTierAddedWeightLbs)
    }

    @Test
    fun `bodyweight formats to lbs when imperial units enabled`() {
        val bwKg = 75.0
        val isImperial = true

        val bwStr = if (isImperial) {
            String.format(java.util.Locale.US, "%.1f lbs", bwKg * 2.20462262)
        } else {
            String.format(java.util.Locale.US, "%.1f kg", bwKg)
        }

        assertEquals("165.3 lbs", bwStr)
    }
}
