package com.neon.ascent.core.domain.workout.rules

import com.neon.ascent.core.domain.workout.models.UnitSystem
import kotlin.math.round

object WarmupCalculator {

    /**
     * Calculates progressive warmup weights based on a target working weight.
     * Weights are rounded to the nearest [roundingStep] (defaults to 5.0 Imperial / 2.5 Metric).
     */
    fun calculateWarmupWeights(
        targetWeight: Float,
        unitSystem: UnitSystem,
        roundingStep: Float = if (unitSystem == UnitSystem.IMPERIAL) 5.0f else 2.5f
    ): List<Float> {
        if (targetWeight <= 0) return emptyList()

        val baseRounding = roundingStep.coerceAtLeast(0.5f)
        
        val warmup1 = roundWeight(targetWeight * 0.5f, baseRounding)
        val warmup2 = roundWeight(targetWeight * 0.75f, baseRounding)

        // Ensure warmup2 is actually greater than warmup1 if target is high enough
        val finalWarmup2 = if (warmup2 <= warmup1 && targetWeight > baseRounding * 2) {
            warmup1 + baseRounding
        } else {
            warmup2
        }

        return listOf(warmup1, finalWarmup2).filter { it > 0 && it < targetWeight }
    }

    /**
     * Resolves the prescribed warmup set weight based on historical set log data,
     * warmup progression settings, and plate rounding increments.
     *
     * Rules:
     * - If a previous warmup weight exists (`prevWarmupWeight > 0f`):
     *   - If warmup progression is OFF or working weight did not increase: carry forward `prevWarmupWeight`.
     *   - If warmup progression is ON and working weight increased: increment off `prevWarmupWeight` by `incrementStep`,
     *     rounded to `roundingStep`.
     * - If no previous warmup weight exists: calculate initial warmup suggestion from `targetWorkingWeight`.
     */
    fun resolveWarmupWeight(
        setIndex: Int,
        prevWarmupWeight: Float?,
        targetWorkingWeight: Float,
        prevWorkingWeight: Float?,
        enableWarmupProgression: Boolean,
        incrementStep: Float,
        roundingStep: Float,
        unitSystem: UnitSystem
    ): Float {
        val baseRounding = roundingStep.coerceAtLeast(0.5f)

        if (prevWarmupWeight != null && prevWarmupWeight > 0f) {
            val workingWeightIncreased = prevWorkingWeight != null && prevWorkingWeight > 0f && targetWorkingWeight > prevWorkingWeight
            return if (enableWarmupProgression && workingWeightIncreased) {
                val inc = incrementStep.coerceAtLeast(baseRounding)
                val candidate = roundWeight(prevWarmupWeight + inc, baseRounding)
                if (targetWorkingWeight > 0f && candidate >= targetWorkingWeight) prevWarmupWeight else candidate
            } else {
                prevWarmupWeight
            }
        }

        if (targetWorkingWeight <= 0f) return 0f

        val calculated = calculateWarmupWeights(targetWorkingWeight, unitSystem, baseRounding)
        val fallback = if (setIndex == 0) targetWorkingWeight * 0.5f else targetWorkingWeight * 0.75f
        val rawW = calculated.getOrNull(setIndex) ?: fallback
        val candidate = roundWeight(rawW, baseRounding)
        return if (candidate > 0f && candidate < targetWorkingWeight) candidate else 0f
    }

    private fun roundWeight(weight: Float, base: Float): Float {
        return round(weight / base) * base
    }
}
