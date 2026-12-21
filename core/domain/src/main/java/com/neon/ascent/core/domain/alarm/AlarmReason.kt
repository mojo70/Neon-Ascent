package com.neon.ascent.core.domain.alarm

/**
 * Condition that caused a glucose alarm to activate.
 */
enum class AlarmReason {
    HIGH,
    LOW,
    URGENT_LOW,
    NO_DATA,
    RAPID_RISE,
    RAPID_FALL
}
