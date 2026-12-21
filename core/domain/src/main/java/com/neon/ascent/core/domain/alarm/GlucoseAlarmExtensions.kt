package com.neon.ascent.core.domain.alarm

import com.neon.ascent.core.domain.glucose.GlucoseRepository
import kotlinx.coroutines.flow.first

/**
 * Fetches the latest persisted glucose reading from this [GlucoseRepository] and evaluates
 * it against [rule] and [currentState] using [engine].
 *
 * Keeps [GlucoseRepository] focused solely on glucose data access while giving callers
 * (such as a future FollowerService) a concise single-call entry point.
 *
 * @param rule Threshold and enablement configuration for alarm evaluation.
 * @param currentState Current alarm state prior to this evaluation.
 * @param engine [AlarmEngine] instance used to evaluate the latest reading.
 * @param now Current epoch timestamp in milliseconds (UTC).
 * @return [AlarmDecision] produced from the latest reading (or `null` if none exists).
 */
suspend fun GlucoseRepository.evaluateCurrentAlarm(
    rule: AlarmRule,
    currentState: AlarmState,
    engine: AlarmEngine = AlarmEngine(),
    now: Long = System.currentTimeMillis(),
): AlarmDecision {
    val latest = observeLatest().first()
    return engine.evaluate(
        latest = latest,
        rule = rule,
        currentState = currentState,
        now = now,
    )
}
