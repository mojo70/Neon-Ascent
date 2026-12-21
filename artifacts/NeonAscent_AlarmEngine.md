# Neon Ascent — AlarmEngine

**Status:** Lock  
**Depends on:** Data Layer (GlucoseRepository + GlucoseReading)  
**Goal:** Pure domain alarm logic that turns glucose readings into reliable alarm decisions  
**Date:** 2026-12-21

---

## Scope

AlarmEngine is **pure Kotlin domain logic**.  
No Android framework dependencies (no Notification, no Context, no AlarmManager).  
It observes readings and emits decisions. The FollowerService (next pack) will act on those decisions.

## Core Types

### AlarmRule
```kotlin
data class AlarmRule(
    val highThreshold: Int = 180,
    val lowThreshold: Int = 70,
    val urgentLowThreshold: Int = 55,
    val noDataTimeoutMinutes: Int = 20,
    val enabled: Boolean = true
)
```

### AlarmState
```kotlin
sealed class AlarmState {
    object Idle : AlarmState()
    data class Active(val reason: AlarmReason, val since: Long) : AlarmState()
    data class Snoozed(val until: Long, val previousReason: AlarmReason) : AlarmState()
}
```

### AlarmReason
```kotlin
enum class AlarmReason {
    HIGH, LOW, URGENT_LOW, NO_DATA, RAPID_RISE, RAPID_FALL
}
```

### AlarmDecision
```kotlin
data class AlarmDecision(
    val state: AlarmState,
    val shouldNotify: Boolean,
    val notificationPriority: NotificationPriority, // HIGH / MAX / NORMAL
    val message: String
)
```

## AlarmEngine Contract

```kotlin
class AlarmEngine {
    fun evaluate(
        latest: GlucoseReading?,
        history: List<GlucoseReading>,
        rule: AlarmRule,
        currentState: AlarmState,
        now: Long = System.currentTimeMillis()
    ): AlarmDecision
}
```

### Evaluation Rules (order matters)

1. **No data** — if `latest == null` or `now - latest.timestamp > noDataTimeoutMinutes` → `NO_DATA`
2. **Urgent low** — value ≤ urgentLowThreshold → `URGENT_LOW`
3. **Low** — value ≤ lowThreshold → `LOW`
4. **High** — value ≥ highThreshold → `HIGH`
5. **Rapid change** (optional, can stub for now)
6. Otherwise → `Idle`

### State Transitions

- Idle → Active when a reason is triggered
- Active → Active (same reason) = no re-notify (debounce)
- Active → Active (different reason) = new notify
- Active → Snoozed on user snooze
- Snoozed → Active if snooze expires and condition still true
- Any → Idle when condition clears

## Unit Test Requirements

Must cover:
- No data timeout
- High / Low / Urgent low thresholds
- Debounce (same reason does not re-notify)
- Snooze expiry
- Transition back to Idle
- Disabled rule → always Idle

## Integration Point (next pack)

FollowerService will:
1. Observe `GlucoseRepository.observeLatest()`
2. Call `AlarmEngine.evaluate(...)`
3. Act on `AlarmDecision` (show/update/cancel notification)

## Out of Scope (this slice)

- Notifications
- Foreground service
- Exact alarms
- UI
- Credential storage

---

**Next:** AlarmEngine Gemini Prompt Pack (local only)
