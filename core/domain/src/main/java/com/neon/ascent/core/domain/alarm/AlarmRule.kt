package com.neon.ascent.core.domain.alarm

/**
 * Threshold and enablement configuration governing glucose alarm evaluation.
 *
 * @property highThreshold Upper glucose threshold in mg/dL (inclusive).
 * @property lowThreshold Lower glucose threshold in mg/dL (inclusive).
 * @property urgentLowThreshold Critical lower glucose threshold in mg/dL (inclusive).
 * @property noDataTimeoutMinutes Maximum elapsed minutes without a reading before triggering [AlarmReason.NO_DATA].
 * @property enabled Whether alarm evaluation is active. When `false`, evaluation resolves to [AlarmState.Idle].
 */
data class AlarmRule(
    val highThreshold: Int = 180,
    val lowThreshold: Int = 70,
    val urgentLowThreshold: Int = 55,
    val noDataTimeoutMinutes: Int = 20,
    val enabled: Boolean = true,
)
