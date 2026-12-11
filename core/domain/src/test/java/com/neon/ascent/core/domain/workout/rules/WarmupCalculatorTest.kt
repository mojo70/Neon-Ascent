package com.neon.ascent.core.domain.workout.rules

import com.neon.ascent.core.domain.workout.models.UnitSystem
import org.junit.Assert.assertEquals
import org.junit.Test

class WarmupCalculatorTest {

    @Test
    fun `resolveWarmupWeight carries forward last warmup weight when warmup progression is OFF`() {
        val result = WarmupCalculator.resolveWarmupWeight(
            setIndex = 0,
            prevWarmupWeight = 135f,
            targetWorkingWeight = 230f,
            prevWorkingWeight = 225f,
            enableWarmupProgression = false,
            incrementStep = 5f,
            roundingStep = 5f,
            unitSystem = UnitSystem.IMPERIAL
        )
        assertEquals(135f, result, 0.01f)
    }

    @Test
    fun `resolveWarmupWeight increments by 5 lbs when warmup progression is ON and working weight increased`() {
        val result = WarmupCalculator.resolveWarmupWeight(
            setIndex = 0,
            prevWarmupWeight = 135f,
            targetWorkingWeight = 230f,
            prevWorkingWeight = 225f,
            enableWarmupProgression = true,
            incrementStep = 5f,
            roundingStep = 5f,
            unitSystem = UnitSystem.IMPERIAL
        )
        assertEquals(140f, result, 0.01f)
    }

    @Test
    fun `resolveWarmupWeight increments by 2,5 lbs when micro-plates are enabled`() {
        val result = WarmupCalculator.resolveWarmupWeight(
            setIndex = 0,
            prevWarmupWeight = 135f,
            targetWorkingWeight = 227.5f,
            prevWorkingWeight = 225f,
            enableWarmupProgression = true,
            incrementStep = 2.5f,
            roundingStep = 2.5f,
            unitSystem = UnitSystem.IMPERIAL
        )
        assertEquals(137.5f, result, 0.01f)
    }

    @Test
    fun `resolveWarmupWeight keeps previous warmup weight if working weight did not increase`() {
        val result = WarmupCalculator.resolveWarmupWeight(
            setIndex = 0,
            prevWarmupWeight = 135f,
            targetWorkingWeight = 225f,
            prevWorkingWeight = 225f,
            enableWarmupProgression = true,
            incrementStep = 5f,
            roundingStep = 5f,
            unitSystem = UnitSystem.IMPERIAL
        )
        assertEquals(135f, result, 0.01f)
    }

    @Test
    fun `resolveWarmupWeight calculates initial percentage warmups if no prior warmup history exists`() {
        val warmup1 = WarmupCalculator.resolveWarmupWeight(
            setIndex = 0,
            prevWarmupWeight = null,
            targetWorkingWeight = 200f,
            prevWorkingWeight = null,
            enableWarmupProgression = true,
            incrementStep = 5f,
            roundingStep = 5f,
            unitSystem = UnitSystem.IMPERIAL
        )
        val warmup2 = WarmupCalculator.resolveWarmupWeight(
            setIndex = 1,
            prevWarmupWeight = null,
            targetWorkingWeight = 200f,
            prevWorkingWeight = null,
            enableWarmupProgression = true,
            incrementStep = 5f,
            roundingStep = 5f,
            unitSystem = UnitSystem.IMPERIAL
        )
        assertEquals(100f, warmup1, 0.01f)
        assertEquals(150f, warmup2, 0.01f)
    }
}
