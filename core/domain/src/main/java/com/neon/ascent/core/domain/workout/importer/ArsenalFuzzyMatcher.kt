package com.neon.ascent.core.domain.workout.importer

import com.neon.ascent.core.domain.workout.models.Exercise
import com.neon.ascent.core.domain.workout.models.Implement
import com.neon.ascent.core.domain.workout.models.Stance
import java.util.Locale
import kotlin.math.max
import kotlin.math.min

/**
 * Fuzzy matcher that maps Heavy/Strong `exercise_title` strings onto the Arsenal
 * catalog (`Slot -> Family -> Implement`).
 *
 * - Previously confirmed mappings ([HeavyExerciseMapping]) take top priority when the target
 *   exercise still exists in the catalog.
 * - High-confidence matches auto-match; ambiguous or unknown titles are returned as
 *   [ExerciseMatchStatus.UNKNOWN] with ranked suggestions for explicit user confirmation.
 * - Never auto-creates exercises.
 */
object ArsenalFuzzyMatcher {

    const val AUTO_MATCH_THRESHOLD = 0.84f
    const val SUGGESTION_MIN_SCORE = 0.30f
    private const val MAX_SUGGESTIONS = 5
    private const val MIN_AMBIGUITY_MARGIN = 0.04f

    private val implementKeywords: Map<Implement, List<String>> = mapOf(
        Implement.BARBELL to listOf("barbell", "bb", "olympic"),
        Implement.DUMBBELL to listOf("dumbbell", "dumbbells", "db"),
        Implement.KETTLEBELL to listOf("kettlebell", "kettlebells", "kb"),
        Implement.EZ_BAR to listOf("ez bar", "ez-bar", "ezbar", "cambered"),
        Implement.MACHINE to listOf("machine", "lever", "selectorized", "pec deck", "hack", "leg press"),
        Implement.SMITH to listOf("smith", "smith machine"),
        Implement.PLATE_LOADED to listOf("plate loaded", "plate-loaded", "hammer strength", "iso lateral"),
        Implement.CABLE to listOf("cable", "rope", "pulley", "pulldown", "pushdown", "face pull"),
        Implement.BODYWEIGHT to listOf("bodyweight", "body weight", "bw", "weighted", "calisthenics"),
        Implement.BAND to listOf("band", "banded", "resistance band")
    )

    private val stanceKeywords: Map<Stance, List<String>> = mapOf(
        Stance.INCLINE to listOf("incline", "inclined"),
        Stance.DECLINE to listOf("decline", "declined"),
        Stance.SEATED to listOf("seated"),
        Stance.STANDING to listOf("standing"),
        Stance.CHEST_SUPPORTED to listOf("chest supported", "chest-supported", "t bar", "t-bar", "seal"),
        Stance.FRONT to listOf("front"),
        Stance.BACK to listOf("back squat", "high bar", "low bar"),
        Stance.ZERCHER to listOf("zercher"),
        Stance.GOBLET to listOf("goblet"),
        Stance.SINGLE_ARM to listOf("single arm", "single-arm", "one arm", "one-arm", "unilateral"),
        Stance.SINGLE_LEG to listOf("single leg", "single-leg", "one leg", "bulgarian", "split"),
        Stance.DEFICIT to listOf("deficit"),
        Stance.FLOOR to listOf("floor"),
        Stance.CLOSE_GRIP to listOf("close grip", "close-grip", "narrow grip"),
        Stance.BOX to listOf("box"),
        Stance.SUMO to listOf("sumo"),
        Stance.BENT_OVER to listOf("bent over", "bent-over", "pendlay")
    )

    private val abbreviationExpansions: Map<String, String> = mapOf(
        "db" to "dumbbell",
        "bb" to "barbell",
        "kb" to "kettlebell",
        "bw" to "bodyweight",
        "ohp" to "overhead press",
        "rdl" to "romanian deadlift",
        "sldl" to "stiff leg deadlift",
        "ez" to "ez bar",
        "pullup" to "pull up",
        "pullups" to "pull up",
        "chinup" to "chin up",
        "chinups" to "chin up",
        "pushup" to "push up",
        "pushups" to "push up",
        "facepull" to "face pull",
        "pulldowns" to "pulldown",
        "pushdowns" to "pushdown",
        "curls" to "curl",
        "rows" to "row",
        "squats" to "squat",
        "deadlifts" to "deadlift",
        "raises" to "raise",
        "extensions" to "extension",
        "presses" to "press",
        "dips" to "dip",
        "lunges" to "lunge",
        "crunches" to "crunch",
        "flies" to "fly",
        "flyes" to "fly",
        "triceps" to "tricep",
        "biceps" to "bicep"
    )

    private val implementStopWords: Set<String> = setOf(
        "barbell", "dumbbell", "kettlebell", "cable", "machine", "smith", "band",
        "bodyweight", "weighted", "plate", "loaded", "ez", "bar", "leverage"
    )

    fun matchAll(
        uniqueRawTitles: List<String>,
        catalog: List<Exercise>,
        savedMappings: List<HeavyExerciseMapping> = emptyList()
    ): List<ExerciseMatchResult> {
        val mappingsByNorm = savedMappings.associateBy { it.normalizedTitle }
        val catalogById = catalog.associateBy { it.id }

        return uniqueRawTitles
            .distinctBy { HeavyCsvParser.normalizeKey(it) }
            .map { raw ->
                matchSingle(
                    rawTitle = raw,
                    catalog = catalog,
                    catalogById = catalogById,
                    savedMappingsByNormalized = mappingsByNorm
                )
            }
    }

    fun matchSingle(
        rawTitle: String,
        catalog: List<Exercise>,
        catalogById: Map<String, Exercise> = catalog.associateBy { it.id },
        savedMappingsByNormalized: Map<String, HeavyExerciseMapping> = emptyMap()
    ): ExerciseMatchResult {
        val normTitle = HeavyCsvParser.normalizeKey(rawTitle)

        // 1. Check persisted user mapping first
        val saved = savedMappingsByNormalized[normTitle]
        if (saved != null) {
            val existing = catalogById[saved.exerciseId]
            if (existing != null) {
                return ExerciseMatchResult(
                    rawTitle = rawTitle,
                    normalizedTitle = normTitle,
                    status = ExerciseMatchStatus.SAVED_MAPPING,
                    matchedExercise = existing,
                    confidence = 1.0f,
                    suggestions = listOf(ExerciseMatchCandidate(existing, 1.0f))
                )
            }
        }

        if (catalog.isEmpty() || normTitle.isBlank()) {
            return ExerciseMatchResult(
                rawTitle = rawTitle,
                normalizedTitle = normTitle,
                status = ExerciseMatchStatus.UNKNOWN,
                matchedExercise = null,
                confidence = 0f,
                suggestions = emptyList()
            )
        }

        val queryCanonical = canonicalize(rawTitle)
        val queryTokens = tokenize(queryCanonical)
        val queryCoreTokens = queryTokens.filterNot { it in implementStopWords }.toSet()
        val queryImplement = detectImplement(rawTitle)
        val queryStance = detectStance(rawTitle)

        val scored = catalog.map { exercise ->
            val score = scoreCandidate(
                rawQuery = rawTitle,
                queryCanonical = queryCanonical,
                queryTokens = queryTokens,
                queryCoreTokens = queryCoreTokens,
                queryImplement = queryImplement,
                queryStance = queryStance,
                candidate = exercise
            )
            ExerciseMatchCandidate(exercise = exercise, score = score)
        }.sortedWith(
            compareByDescending<ExerciseMatchCandidate> { it.score }
                .thenByDescending { it.exercise.isPrimaryVariant }
                .thenBy { it.exercise.name }
        )

        val top = scored.first()
        val runnerUp = scored.getOrNull(1)
        val topSuggestions = scored
            .filter { it.score >= SUGGESTION_MIN_SCORE }
            .take(MAX_SUGGESTIONS)

        val isExactMatch = top.score >= 0.99f
        val hasClearMargin = runnerUp == null || (top.score - runnerUp.score) >= MIN_AMBIGUITY_MARGIN ||
            (top.exercise.isPrimaryVariant && !runnerUp.exercise.isPrimaryVariant && top.score >= 0.90f)

        val isAutoMatch = (isExactMatch || (top.score >= AUTO_MATCH_THRESHOLD && hasClearMargin))

        return if (isAutoMatch) {
            ExerciseMatchResult(
                rawTitle = rawTitle,
                normalizedTitle = normTitle,
                status = ExerciseMatchStatus.AUTO_MATCHED,
                matchedExercise = top.exercise,
                confidence = top.score,
                suggestions = topSuggestions
            )
        } else {
            ExerciseMatchResult(
                rawTitle = rawTitle,
                normalizedTitle = normTitle,
                status = ExerciseMatchStatus.UNKNOWN,
                matchedExercise = null,
                confidence = top.score,
                suggestions = topSuggestions
            )
        }
    }

    private fun scoreCandidate(
        rawQuery: String,
        queryCanonical: String,
        queryTokens: Set<String>,
        queryCoreTokens: Set<String>,
        queryImplement: Implement?,
        queryStance: Stance?,
        candidate: Exercise
    ): Float {
        val nameCanonical = canonicalize(candidate.name)
        val labelCanonical = canonicalize(candidate.displayLabel)
        val familyCanonical = canonicalize(candidate.familyName)

        // Exact normalized string equality
        if (queryCanonical == nameCanonical || queryCanonical == labelCanonical) {
            return 1.0f
        }

        val candidateTokens = tokenize(nameCanonical) + tokenize(familyCanonical) +
            tokenize(candidate.implement.name.lowercase(Locale.ENGLISH).replace('_', ' ')) +
            if (candidate.stance != Stance.STANDARD) {
                tokenize(candidate.stance.name.lowercase(Locale.ENGLISH).replace('_', ' '))
            } else {
                emptySet()
            }
        val candidateNameTokens = tokenize(nameCanonical)
        val candidateCoreTokens = (candidateNameTokens + tokenize(familyCanonical))
            .filterNot { it in implementStopWords }
            .toSet()

        // Token Jaccard on core movement words + full token Dice
        val coreJaccard = jaccard(queryCoreTokens, candidateCoreTokens)
        val fullDice = dice(queryTokens, candidateNameTokens)
        val familyOverlap = jaccard(queryCoreTokens, tokenize(familyCanonical))
        val levenshteinName = normalizedLevenshtein(queryCanonical, nameCanonical)
        val levenshteinLabel = normalizedLevenshtein(queryCanonical, labelCanonical)
        val bestLex = max(levenshteinName, levenshteinLabel)

        // Weighted movement similarity
        var score = (coreJaccard * 0.48f) + (fullDice * 0.27f) + (bestLex * 0.25f)

        // If query is just the family name (e.g. "Bench Press" or "Pull Up") with no implement/stance specified,
        // strongly favor the primary variant of that exact family.
        if (queryImplement == null && queryStance == null &&
            (queryCanonical == familyCanonical || familyOverlap >= 0.99f) &&
            candidate.stance == Stance.STANDARD
        ) {
            score = max(score, if (candidate.isPrimaryVariant) 0.92f else 0.80f)
        }

        // Implement agreement / conflict
        if (queryImplement != null) {
            val candidateMatchesImplement = candidate.implement == queryImplement ||
                (queryImplement == Implement.BODYWEIGHT && candidate.allowsAddedLoad && rawQuery.contains("weighted", ignoreCase = true))
            if (candidateMatchesImplement) {
                score += 0.12f
            } else {
                // Hard penalty when user explicitly specifies an implement that disagrees
                score -= 0.26f
            }
        } else if (candidate.isPrimaryVariant) {
            score += 0.03f
        }

        // Stance agreement / conflict
        if (queryStance != null) {
            if (candidate.stance == queryStance) {
                score += 0.10f
            } else {
                score -= 0.22f
            }
        } else if (candidate.stance != Stance.STANDARD) {
            // Query didn't ask for a specialized stance (e.g. "Bench Press" shouldn't beat flat bench with Decline Bench)
            val stanceTokenInQuery = tokenize(candidate.stance.name.lowercase(Locale.ENGLISH).replace('_', ' '))
                .any { it in queryTokens }
            if (!stanceTokenInQuery) {
                score -= 0.14f
            }
        }

        // Weighted vs bodyweight pull-up / chin-up / dip distinction
        val queryWeighted = "weighted" in queryTokens
        if (queryWeighted && candidate.implement == Implement.BODYWEIGHT) {
            score += if (candidate.allowsAddedLoad) 0.08f else -0.15f
        } else if (!queryWeighted && candidate.implement == Implement.BODYWEIGHT && candidate.allowsAddedLoad &&
            "bodyweight" in queryTokens
        ) {
            score -= 0.15f
        }

        // Bonus when every token in query is present in the enriched candidate tokens
        if (queryTokens.isNotEmpty() && queryTokens.all { it in candidateTokens } && queryImplement == candidate.implement) {
            score = max(score, 0.90f)
        }

        return score.coerceIn(0f, 1.0f)
    }

    internal fun canonicalize(raw: String): String {
        val cleaned = raw.lowercase(Locale.ENGLISH)
            .replace(Regex("[^a-z0-9]+"), " ")
            .trim()
        if (cleaned.isBlank()) return ""
        val expanded = cleaned.split(Regex("\\s+")).joinToString(" ") { token ->
            abbreviationExpansions[token] ?: token
        }
        return expanded.replace(Regex("\\s+"), " ").trim()
    }

    private fun tokenize(canonical: String): Set<String> {
        if (canonical.isBlank()) return emptySet()
        return canonical.split(" ").filter { it.isNotBlank() }.toSet()
    }

    private fun detectImplement(raw: String): Implement? {
        val lowered = raw.lowercase(Locale.ENGLISH).replace(Regex("[^a-z0-9]+"), " ")
        val padded = " $lowered "
        // Check more specific implements before generic ones
        val order = listOf(
            Implement.EZ_BAR,
            Implement.PLATE_LOADED,
            Implement.SMITH,
            Implement.KETTLEBELL,
            Implement.DUMBBELL,
            Implement.BARBELL,
            Implement.CABLE,
            Implement.MACHINE,
            Implement.BAND,
            Implement.BODYWEIGHT
        )
        for (impl in order) {
            val keys = implementKeywords[impl].orEmpty()
            if (keys.any { key -> padded.contains(" $key ") }) {
                return impl
            }
        }
        return null
    }

    private fun detectStance(raw: String): Stance? {
        val lowered = raw.lowercase(Locale.ENGLISH).replace(Regex("[^a-z0-9]+"), " ")
        val padded = " $lowered "
        val order = listOf(
            Stance.CHEST_SUPPORTED,
            Stance.CLOSE_GRIP,
            Stance.SINGLE_ARM,
            Stance.SINGLE_LEG,
            Stance.BENT_OVER,
            Stance.INCLINE,
            Stance.DECLINE,
            Stance.SEATED,
            Stance.STANDING,
            Stance.ZERCHER,
            Stance.GOBLET,
            Stance.DEFICIT,
            Stance.FLOOR,
            Stance.SUMO,
            Stance.BOX,
            Stance.FRONT,
            Stance.BACK
        )
        for (stance in order) {
            val keys = stanceKeywords[stance].orEmpty()
            if (keys.any { key -> padded.contains(" $key ") }) {
                return stance
            }
        }
        return null
    }

    private fun jaccard(a: Set<String>, b: Set<String>): Float {
        if (a.isEmpty() && b.isEmpty()) return 1f
        if (a.isEmpty() || b.isEmpty()) return 0f
        val intersection = a.intersect(b).size
        val union = a.union(b).size
        return intersection.toFloat() / union.toFloat()
    }

    private fun dice(a: Set<String>, b: Set<String>): Float {
        if (a.isEmpty() && b.isEmpty()) return 1f
        if (a.isEmpty() || b.isEmpty()) return 0f
        val intersection = a.intersect(b).size
        return (2f * intersection) / (a.size + b.size).toFloat()
    }

    private fun normalizedLevenshtein(a: String, b: String): Float {
        if (a == b) return 1f
        val maxLen = max(a.length, b.length)
        if (maxLen == 0) return 1f
        val dist = levenshtein(a, b)
        return (1f - (dist.toFloat() / maxLen.toFloat())).coerceIn(0f, 1f)
    }

    private fun levenshtein(a: String, b: String): Int {
        val m = a.length
        val n = b.length
        var prev = IntArray(n + 1) { it }
        var curr = IntArray(n + 1)
        for (i in 1..m) {
            curr[0] = i
            for (j in 1..n) {
                val cost = if (a[i - 1] == b[j - 1]) 0 else 1
                curr[j] = min(
                    min(curr[j - 1] + 1, prev[j] + 1),
                    prev[j - 1] + cost
                )
            }
            val tmp = prev
            prev = curr
            curr = tmp
        }
        return prev[n]
    }
}
