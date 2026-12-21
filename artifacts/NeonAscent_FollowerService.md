# Neon Ascent — FollowerService

**Status:** Lock  
**Depends on:** Data Layer + AlarmEngine  
**Goal:** Reliable background execution, exact alarms, and high-priority notifications that survive Doze and battery optimization  
**Date:** 2026-12-21

---

## Scope

FollowerService is the Android runtime that:
1. Keeps the Share poller alive
2. Evaluates AlarmEngine on every new reading
3. Shows / updates / cancels high-priority notifications
4. Survives Doze, app standby, and reboot

## Core Components

### FollowerService (Foreground Service)
- Type: `FOREGROUND_SERVICE_TYPE_DATA_SYNC` (or health if preferred)
- Persistent notification showing current value + trend
- Started sticky
- Requests battery optimization exemption on first launch
- Observes `GlucoseRepository.observeLatest()` and calls `AlarmEngine.evaluate()`

### Exact Alarm Scheduler
- Uses `AlarmManager.setExactAndAllowWhileIdle`
- Wakes the service on a fixed cadence (default 90–120 seconds)
- Reschedules itself after each run
- Requires `SCHEDULE_EXACT_ALARM` permission (request at runtime)

### Notification Channels
Create early (Application or first service start):
- `glucose_status` — `IMPORTANCE_LOW` (ongoing reading)
- `glucose_alarm` — `IMPORTANCE_HIGH` or `MAX` (critical alarms)
- Enable vibration + custom sound on alarm channel
- Support full-screen intent for urgent lows when screen is off

### Boot Receiver
- `BOOT_COMPLETED` + `QUICKBOOT_POWERON`
- Restarts FollowerService if it was previously running

### Required Permissions (AndroidManifest)
```xml
<uses-permission android:name="android.permission.FOREGROUND_SERVICE" />
<uses-permission android:name="android.permission.FOREGROUND_SERVICE_DATA_SYNC" />
<uses-permission android:name="android.permission.POST_NOTIFICATIONS" />
<uses-permission android:name="android.permission.SCHEDULE_EXACT_ALARM" />
<uses-permission android:name="android.permission.REQUEST_IGNORE_BATTERY_OPTIMIZATIONS" />
<uses-permission android:name="android.permission.RECEIVE_BOOT_COMPLETED" />
<uses-permission android:name="android.permission.USE_FULL_SCREEN_INTENT" />
```

## Behavior Rules

- Poll interval: 90 seconds default (configurable later)
- On new reading → evaluate AlarmEngine → act on decision
- Same Active reason → update ongoing notification, do **not** re-alert
- New reason or snooze expiry → high-priority / full-screen notification
- No data → high-priority “No data” alert after timeout
- User can snooze from notification action

## Integration Points

- Start/stop from Settings or a dedicated Glucose screen
- Persist “service should be running” flag in DataStore
- Credential store already exists from data layer

## Out of Scope (this slice)

- Full UI screens
- Graph
- Rapid-change detection (can stub)
- Nightscout fallback

---

**Next:** FollowerService Gemini Prompt Pack (local only)
