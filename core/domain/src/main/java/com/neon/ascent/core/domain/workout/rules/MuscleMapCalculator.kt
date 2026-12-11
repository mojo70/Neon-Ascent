package com.neon.ascent.core.domain.workout.rules

import com.neon.ascent.core.domain.workout.importer.StrengthCurveSourceFilter
import com.neon.ascent.core.domain.workout.models.CompletedWorkingSet
import com.neon.ascent.core.domain.workout.models.Exercise
import com.neon.ascent.core.domain.workout.models.ImbalanceAxis
import com.neon.ascent.core.domain.workout.models.ImbalanceCallout
import com.neon.ascent.core.domain.workout.models.ImbalanceDirection
import com.neon.ascent.core.domain.workout.models.KineticChain
import com.neon.ascent.core.domain.workout.models.MuscleMapSnapshot
import com.neon.ascent.core.domain.workout.models.MuscleRegion
import com.neon.ascent.core.domain.workout.models.MuscleRegionHeat
import com.neon.ascent.core.domain.workout.models.PushPullPlane
import com.neon.ascent.core.domain.workout.models.SessionSource
import com.neon.ascent.core.domain.workout.models.SetType
import java.time.ZoneId
import java.util.Locale

/**
 * Pure-domain Muscle Map volume aggregator and rolling-baseline imbalance analyzer.
 *
 * Volume allocation policy:
 * Each valid completed working set contributes `volume = weight * reps` split across
 * the exercise's mapped primary (`1.0`) and secondary (`0.5`) [MuscleRegion]s, normalized
 * so that allocated shares sum to `1.0` (strict conservation of volume load).
 *
 * Imbalance policy:
 * Every ratio (Push/Pull, Anterior/Posterior, Quad vs Hamstring+Glute, and Unilateral
 * share when unilateral data exists) is compared strictly against the user's own
 * rolling baseline over the matching period length — never external norms or 0–100 scores.
 */
object MuscleMapCalculator {

    /** Minimum relative ratio shift vs the user's own baseline to flag directional drift. */
    const val BASELINE_DRIFT_THRESHOLD_PERCENT: Float = 15f

    private val NON_WORKING_SET_TYPES = setOf(
        SetType.WARMUP,
        SetType.STRETCH,
        SetType.PARTIAL
    )

    private data class WindowRollup(
        val regionVolumes: Map<MuscleRegion, Double>,
        val regionSetCounts: Map<MuscleRegion, Int>,
        val regionPrimarySetCounts: Map<MuscleRegion, Int>,
        val totalVolume: Double,
        val workingSetCount: Int,
        val pushVolume: Double,
        val pullVolume: Double,
        val anteriorVolume: Double,
        val posteriorVolume: Double,
        val quadVolume: Double,
        val hamGluteVolume: Double,
        val unilateralVolume: Double,
        val bilateralVolume: Double,
        val includesHeavy: Boolean
    )

    fun computeSnapshot(
        currentSets: List<CompletedWorkingSet>,
        baselineSets: List<CompletedWorkingSet>,
        exercisesById: Map<String, Exercise>,
        preferNativeOverHeavy: Boolean = true,
        driftThresholdPercent: Float = BASELINE_DRIFT_THRESHOLD_PERCENT,
        zoneId: ZoneId = ZoneId.systemDefault()
    ): MuscleMapSnapshot {
        val current = aggregateWindow(currentSets, exercisesById, preferNativeOverHeavy, zoneId)
        val baseline = aggregateWindow(baselineSets, exercisesById, preferNativeOverHeavy, zoneId)

        val peakVolume = current.regionVolumes.values.maxOrNull() ?: 0.0
        val regionHeats = MuscleRegion.entries
            .map { region ->
                val vol = current.regionVolumes[region] ?: 0.0
                val share = if (current.totalVolume > 0.0) (vol / current.totalVolume).toFloat() else 0f
                val heat = if (peakVolume > 0.0) (vol / peakVolume).toFloat().coerceIn(0f, 1f) else 0f
                MuscleRegionHeat(
                    region = region,
                    volumeLoad = vol,
                    shareOfTotal = share,
                    relativeHeat = heat,
                    setCount = current.regionSetCounts[region] ?: 0,
                    primarySetCount = current.regionPrimarySetCounts[region] ?: 0
                )
            }
            .sortedWith(compareByDescending<MuscleRegionHeat> { it.volumeLoad }.thenBy { it.region.ordinal })

        val hasUnilateralData = current.unilateralVolume > 0.0 || baseline.unilateralVolume > 0.0
        val callouts = mutableListOf(
            buildCallout(
                axis = ImbalanceAxis.PUSH_VS_PULL,
                label = "PUSH vs PULL",
                primarySideLabel = "Push",
                secondarySideLabel = "Pull",
                primaryVolume = current.pushVolume,
                secondaryVolume = current.pullVolume,
                baselinePrimaryVolume = baseline.pushVolume,
                baselineSecondaryVolume = baseline.pullVolume,
                driftThresholdPercent = driftThresholdPercent
            ),
            buildCallout(
                axis = ImbalanceAxis.ANTERIOR_VS_POSTERIOR,
                label = "ANTERIOR vs POSTERIOR",
                primarySideLabel = "Anterior",
                secondarySideLabel = "Posterior",
                primaryVolume = current.anteriorVolume,
                secondaryVolume = current.posteriorVolume,
                baselinePrimaryVolume = baseline.anteriorVolume,
                baselineSecondaryVolume = baseline.posteriorVolume,
                driftThresholdPercent = driftThresholdPercent
            ),
            buildCallout(
                axis = ImbalanceAxis.QUAD_VS_HAM_GLUTE,
                label = "QUAD vs HAM/GLUTE",
                primarySideLabel = "Quads",
                secondarySideLabel = "Ham+Glute",
                primaryVolume = current.quadVolume,
                secondaryVolume = current.hamGluteVolume,
                baselinePrimaryVolume = baseline.quadVolume,
                baselineSecondaryVolume = baseline.hamGluteVolume,
                driftThresholdPercent = driftThresholdPercent
            )
        )

        if (hasUnilateralData) {
            callouts.add(
                buildCallout(
                    axis = ImbalanceAxis.UNILATERAL_SHARE,
                    label = "UNILATERAL vs BILATERAL",
                    primarySideLabel = "Unilateral",
                    secondarySideLabel = "Bilateral",
                    primaryVolume = current.unilateralVolume,
                    secondaryVolume = current.bilateralVolume,
                    baselinePrimaryVolume = baseline.unilateralVolume,
                    baselineSecondaryVolume = baseline.bilateralVolume,
                    driftThresholdPercent = driftThresholdPercent
                )
            )
        }

        return MuscleMapSnapshot(
            regionHeats = regionHeats,
            totalVolumeLoad = current.totalVolume,
            totalWorkingSets = current.workingSetCount,
            callouts = callouts,
            includesHeavyData = current.includesHeavy,
            hasBaselineData = baseline.totalVolume > 0.0,
            hasUnilateralData = hasUnilateralData
        )
    }

    private fun aggregateWindow(
        sets: List<CompletedWorkingSet>,
        exercisesById: Map<String, Exercise>,
        preferNativeOverHeavy: Boolean,
        zoneId: ZoneId
    ): WindowRollup {
        val resolvedSets = StrengthCurveSourceFilter.filterWorkingSetsPreferringNative(
            sets = sets,
            preferNativeOverHeavy = preferNativeOverHeavy,
            zoneId = zoneId
        ).filter { it.weight > 0f && it.reps > 0 && it.setType !in NON_WORKING_SET_TYPES }

        val regionVolumes = LinkedHashMap<MuscleRegion, Double>()
        val regionSetCounts = LinkedHashMap<MuscleRegion, Int>()
        val regionPrimarySetCounts = LinkedHashMap<MuscleRegion, Int>()

        var totalVolume = 0.0
        var workingSetCount = 0
        var pushVolume = 0.0
        var pullVolume = 0.0
        var unilateralVolume = 0.0
        var bilateralVolume = 0.0
        var includesHeavy = false

        resolvedSets.forEach { set ->
            val exercise = exercisesById[set.exerciseId] ?: return@forEach
            val profile = ArsenalMuscleMapCatalog.resolveProfile(exercise)
            val shares = ArsenalMuscleMapCatalog.computeRegionShares(profile)
            if (shares.isEmpty()) return@forEach

            val setVolume = set.weight.toDouble() * set.reps.toDouble()
            totalVolume += setVolume
            workingSetCount++
            if (set.sessionSource == SessionSource.HEAVY) {
                includesHeavy = true
            }

            shares.forEach { (region, share) ->
                regionVolumes[region] = (regionVolumes[region] ?: 0.0) + (setVolume * share)
                regionSetCounts[region] = (regionSetCounts[region] ?: 0) + 1
            }
            profile.primary.forEach { region ->
                regionPrimarySetCounts[region] = (regionPrimarySetCounts[region] ?: 0) + 1
            }

            when (profile.pushPull) {
                PushPullPlane.PUSH -> pushVolume += setVolume
                PushPullPlane.PULL -> pullVolume += setVolume
                PushPullPlane.NEUTRAL -> Unit
            }

            if (profile.isUnilateral) {
                unilateralVolume += setVolume
            } else {
                bilateralVolume += setVolume
            }
        }

        val anteriorVolume = regionVolumes.entries
            .filter { it.key.chain == KineticChain.ANTERIOR }
            .sumOf { it.value }
        val posteriorVolume = regionVolumes.entries
            .filter { it.key.chain == KineticChain.POSTERIOR }
            .sumOf { it.value }
        val quadVolume = regionVolumes[MuscleRegion.QUADS] ?: 0.0
        val hamGluteVolume = (regionVolumes[MuscleRegion.HAMSTRINGS] ?: 0.0) +
            (regionVolumes[MuscleRegion.GLUTES] ?: 0.0)

        return WindowRollup(
            regionVolumes = regionVolumes,
            regionSetCounts = regionSetCounts,
            regionPrimarySetCounts = regionPrimarySetCounts,
            totalVolume = totalVolume,
            workingSetCount = workingSetCount,
            pushVolume = pushVolume,
            pullVolume = pullVolume,
            anteriorVolume = anteriorVolume,
            posteriorVolume = posteriorVolume,
            quadVolume = quadVolume,
            hamGluteVolume = hamGluteVolume,
            unilateralVolume = unilateralVolume,
            bilateralVolume = bilateralVolume,
            includesHeavy = includesHeavy
        )
    }

    private fun buildCallout(
        axis: ImbalanceAxis,
        label: String,
        primarySideLabel: String,
        secondarySideLabel: String,
        primaryVolume: Double,
        secondaryVolume: Double,
        baselinePrimaryVolume: Double,
        baselineSecondaryVolume: Double,
        driftThresholdPercent: Float
    ): ImbalanceCallout {
        val currentRatio = if (primaryVolume > 0.0 && secondaryVolume > 0.0) {
            (primaryVolume / secondaryVolume).toFloat()
        } else {
            null
        }
        val baselineRatio = if (baselinePrimaryVolume > 0.0 && baselineSecondaryVolume > 0.0) {
            (baselinePrimaryVolume / baselineSecondaryVolume).toFloat()
        } else {
            null
        }
        val deltaPercent = if (currentRatio != null && baselineRatio != null && baselineRatio > 0f) {
            ((currentRatio - baselineRatio) / baselineRatio) * 100f
        } else {
            null
        }

        val (direction, summary) = when {
            primaryVolume <= 0.0 && secondaryVolume <= 0.0 -> {
                ImbalanceDirection.INSUFFICIENT_DATA to
                    "No $primarySideLabel / $secondarySideLabel volume in window"
            }
            primaryVolume > 0.0 && secondaryVolume <= 0.0 -> {
                ImbalanceDirection.SHIFTED_PRIMARY to
                    "$primarySideLabel logged with 0 $secondarySideLabel volume in window"
            }
            primaryVolume <= 0.0 && secondaryVolume > 0.0 -> {
                ImbalanceDirection.SHIFTED_SECONDARY to
                    "$secondarySideLabel logged with 0 $primarySideLabel volume in window"
            }
            baselineRatio == null || deltaPercent == null -> {
                ImbalanceDirection.NO_BASELINE to
                    "${formatRatio(currentRatio!!)} $primarySideLabel:$secondarySideLabel · no prior baseline"
            }
            deltaPercent >= driftThresholdPercent -> {
                val pctStr = "+${deltaPercent.toInt()}%"
                ImbalanceDirection.SHIFTED_PRIMARY to
                    "${formatRatio(currentRatio!!)} ($pctStr $primarySideLabel vs your ${formatRatio(baselineRatio)} baseline)"
            }
            deltaPercent <= -driftThresholdPercent -> {
                val pctStr = "${deltaPercent.toInt()}%"
                ImbalanceDirection.SHIFTED_SECONDARY to
                    "${formatRatio(currentRatio!!)} ($pctStr vs your ${formatRatio(baselineRatio)} baseline · more $secondarySideLabel)"
            }
            else -> {
                ImbalanceDirection.BALANCED_WITH_BASELINE to
                    "${formatRatio(currentRatio!!)} (aligned with your ${formatRatio(baselineRatio)} baseline)"
            }
        }

        return ImbalanceCallout(
            axis = axis,
            label = label,
            primarySideLabel = primarySideLabel,
            secondarySideLabel = secondarySideLabel,
            primaryVolume = primaryVolume,
            secondaryVolume = secondaryVolume,
            currentRatio = currentRatio,
            baselineRatio = baselineRatio,
            deltaVsBaselinePercent = deltaPercent,
            direction = direction,
            summaryText = summary
        )
    }

    private fun formatRatio(ratio: Float): String =
        String.format(Locale.US, "%.2f:1", ratio)
}
