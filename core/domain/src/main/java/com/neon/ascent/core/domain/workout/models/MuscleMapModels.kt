package com.neon.ascent.core.domain.workout.models

/**
 * Anatomical chain classification used for Anterior vs Posterior balance callouts.
 */
enum class KineticChain {
    ANTERIOR,
    POSTERIOR,
    NEUTRAL
}

/**
 * Upper-body movement plane classification used for Push vs Pull balance callouts.
 */
enum class PushPullPlane {
    PUSH,
    PULL,
    NEUTRAL
}

/**
 * Canonical muscle groups rendered on the Codex OPS_LOG Muscle Map panel.
 */
enum class MuscleRegion(
    val displayName: String,
    val shortLabel: String,
    val chain: KineticChain
) {
    CHEST("Chest", "CHEST", KineticChain.ANTERIOR),
    SHOULDERS_ANTERIOR("Front Delts", "F_DELT", KineticChain.ANTERIOR),
    SHOULDERS_LATERAL("Side Delts", "S_DELT", KineticChain.NEUTRAL),
    REAR_DELTS("Rear Delts", "R_DELT", KineticChain.POSTERIOR),
    LATS("Lats", "LATS", KineticChain.POSTERIOR),
    UPPER_BACK("Upper Back", "U_BACK", KineticChain.POSTERIOR),
    LOWER_BACK("Lower Back", "L_BACK", KineticChain.POSTERIOR),
    BICEPS("Biceps", "BICEPS", KineticChain.NEUTRAL),
    TRICEPS("Triceps", "TRICEPS", KineticChain.NEUTRAL),
    FOREARMS("Forearms", "FOREARM", KineticChain.NEUTRAL),
    QUADS("Quads", "QUADS", KineticChain.ANTERIOR),
    HAMSTRINGS("Hamstrings", "HAMS", KineticChain.POSTERIOR),
    GLUTES("Glutes", "GLUTES", KineticChain.POSTERIOR),
    CALVES("Calves", "CALVES", KineticChain.NEUTRAL),
    CORE("Core / Abs", "CORE", KineticChain.ANTERIOR)
}

/**
 * Deterministic muscle-group mapping for an Arsenal exercise variant.
 */
data class ExerciseMuscleProfile(
    val primary: List<MuscleRegion>,
    val secondary: List<MuscleRegion>,
    val pushPull: PushPullPlane,
    val isUnilateral: Boolean,
    val catalogVersion: Int
)

/**
 * Aggregated volume load (`weight * reps`) for one [MuscleRegion] over a queried window.
 *
 * Volume is allocated via a normalized primary-weighted share (`primary = 1.0`,
 * `secondary = 0.5`, divided by the exercise's total weight sum) so total volume load
 * is conserved across regions without double-counting inflation.
 *
 * [relativeHeat] is purely a `0f..1f` visual normalization against the highest-volume
 * region in the window (not an external 0–100 score).
 */
data class MuscleRegionHeat(
    val region: MuscleRegion,
    val volumeLoad: Double,
    val shareOfTotal: Float,
    val relativeHeat: Float,
    val setCount: Int,
    val primarySetCount: Int
)

enum class ImbalanceAxis {
    PUSH_VS_PULL,
    ANTERIOR_VS_POSTERIOR,
    QUAD_VS_HAM_GLUTE,
    UNILATERAL_SHARE
}

enum class ImbalanceDirection {
    BALANCED_WITH_BASELINE,
    SHIFTED_PRIMARY,
    SHIFTED_SECONDARY,
    NO_BASELINE,
    INSUFFICIENT_DATA
}

/**
 * Balance callout comparing the user's current period volume ratio against their own
 * rolling baseline over the same period length. No external norms or 0–100 scores.
 */
data class ImbalanceCallout(
    val axis: ImbalanceAxis,
    val label: String,
    val primarySideLabel: String,
    val secondarySideLabel: String,
    val primaryVolume: Double,
    val secondaryVolume: Double,
    val currentRatio: Float?,
    val baselineRatio: Float?,
    val deltaVsBaselinePercent: Float?,
    val direction: ImbalanceDirection,
    val summaryText: String
)

/**
 * Complete read-only Muscle Map aggregation payload for the Codex OPS_LOG Muscle Map panel.
 */
data class MuscleMapSnapshot(
    val regionHeats: List<MuscleRegionHeat>,
    val totalVolumeLoad: Double,
    val totalWorkingSets: Int,
    val callouts: List<ImbalanceCallout>,
    val includesHeavyData: Boolean,
    val hasBaselineData: Boolean,
    val hasUnilateralData: Boolean
)
