# Neon Ascent — Glucose UI

**Status:** Lock  
**Depends on:** Data Layer + AlarmEngine + FollowerService  
**Goal:** Minimal, usable surface for current reading, mini graph, and alarm controls  
**Date:** 2026-12-21

---

## Scope

A focused Glucose feature module that shows:
- Current reading (big number + trend + age)
- Mini 3–6 hour graph
- Alarm status and basic controls
- Start/stop follower toggle
- Threshold settings

No full dashboard redesign. This can live as its own screen or a card on an existing hub.

## Module Placement

```
feature/
  glucose/
    ui/
      GlucoseScreen.kt
      GlucoseViewModel.kt
      components/
        ReadingCard.kt
        MiniGraph.kt
        AlarmControls.kt
```

## UI Requirements

### ReadingCard
- Large glucose value (mg/dL)
- Trend arrow (↑ ↑↑ → ↓ ↓↓)
- “X min ago” or “Just now”
- Color coding: green / yellow / red based on thresholds
- Shows “No data” state clearly

### MiniGraph
- Last 3–6 hours
- Simple line or area chart (use existing chart library if present, otherwise Canvas)
- Current point highlighted
- Threshold lines (optional)

### AlarmControls
- Current alarm state (Idle / Active reason / Snoozed)
- Snooze button (when active)
- Test alarm button
- Start / Stop follower toggle (binds to DataStore flag + service)

### Settings (can be same screen or separate)
- High / Low / Urgent Low thresholds
- No-data timeout
- Enable/disable alarms

## ViewModel Contract

```kotlin
data class GlucoseUiState(
    val latest: GlucoseReading?,
    val history: List<GlucoseReading>,
    val alarmDecision: AlarmDecision?,
    val isFollowing: Boolean,
    val rule: AlarmRule
)
```

- Observes repository + service state
- Exposes actions: startFollowing(), stopFollowing(), snooze(), updateRule()

## Integration

- Add navigation route (e.g. `glucose`)
- Entry point from Settings or a dedicated tab/card
- Dual visual mode (CYBER / STEVE / PILOT) respected if easy

## Out of Scope

- Full graph interactions
- Treatment logging
- Nightscout
- Complex rapid-change visualization

---

**Next:** Glucose UI Gemini Prompt Pack (local only)
