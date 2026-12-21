package com.neon.ascent.core.domain.alarm

/**
 * Priority hint for downstream notification delivery without depending on Android framework types.
 */
enum class NotificationPriority {
    NORMAL,
    HIGH,
    MAX
}

/**
 * Pure domain output produced when evaluating glucose readings against an [AlarmRule].
 *
 * @property state Resulting [AlarmState] after evaluation.
 * @property shouldNotify Whether the caller should emit a new or updated alert notification.
 * @property message Human-readable alert summary for display or logging.
 * @property notificationPriority Suggested delivery urgency for downstream notification handling.
 */
data class AlarmDecision(
    val state: AlarmState,
    val shouldNotify: Boolean,
    val message: String,
    val notificationPriority: NotificationPriority = NotificationPriority.NORMAL,
)
