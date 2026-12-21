# Neon Ascent — Dexcom Share Follower Module

**Status:** Architecture & Implementation Plan  
**Target:** Integrate a minimal, reliable Dexcom Share follower + alarm engine into Neon Ascent  
**Primary Goal:** Consistent, high-priority alarms and current glucose display for family use (son's Dexcom)  
**Approach:** Clean reimplementation inside Neon Ascent (not grafting xDrip+ code)  
**Date:** 2026-12-20

---

## Why This Module

Official Dexcom Follow on Android has inconsistent alarms (Doze, battery optimization, notification delivery).  
We will own the reliability layer inside Neon Ascent so glucose data can also feed RPG/biohacking/mission systems later.

## High-Level Architecture

```
┌──────────────────┐     ┌───────────────────────┐     ┌─────────────────────┐
│  ShareApiClient │────▶│  GlucoseRepository   │────▶│   AlarmEngine       │
│  (polls Dexcom) │     │  (Room + Flow)       │     │  (thresholds,       │
└─────────────────┘     └───────────────────────┘     │   notifications)    │
                                                     └─────────────────────┘
                                                              │
                                                              ▼
                                                     ┌─────────────────────┐
                                                     │  FollowerService    │
                                                     │  (Foreground +      │
                                                     │   Exact Alarms)     │
                                                     └─────────────────────┘
```

## Module Placement (aligned with Neon Ascent Clean Architecture)

```
core/
  domain/
    glucose/          ← GlucoseReading, AlarmRule, repository interfaces
  data/
    glucose/          ← Room entities, DAOs, ShareApiClient, repository impl
feature/
  glucose/            ← Compose UI (reading card, mini-graph, alarm settings)
app/ or service/
  FollowerService     ← Foreground service + AlarmManager orchestration
```

## Core Components

### 1. ShareApiClient
- Unofficial Dexcom Share API (real-time)
- US base: `https://share2.dexcom.com/ShareWebServices/Services`
- Auth flow:
  1. `POST General/AuthenticatePublisherAccount` → accountId
  2. `POST General/LoginPublisherAccountById` → sessionId
  3. `POST Publisher/ReadPublisherLatestGlucoseValues?sessionId=...&minutes=...&maxCount=...`
- Common applicationId: `d89443d2-327c-4a6f-89e5-496bbb0317db`
- Handle session expiry / re-auth
- Store credentials securely (EncryptedSharedPreferences + Android Keystore)

### 2. GlucoseRepository
- Single source of truth
- Room: `GlucoseReading` entity (value, timestamp, trend, raw DT string)
- Expose `Flow<GlucoseReading?>` for latest + history queries
- Track last successful poll time

### 3. AlarmEngine
- Observes repository
- Rules: high, low, urgent low, no-data timeout, rapid change (optional)
- State: Idle / Active / Snoozed
- Emits alarm events for the service/notification layer

### 4. FollowerService (Foreground)
- Persistent notification with current value
- Exact alarms via `AlarmManager.setExactAndAllowWhileIdle` for polling
- Requests battery optimization exemption
- Restarts on boot
- High-priority notification channel (`IMPORTANCE_HIGH` / `MAX`)
- Full-screen intents for critical alarms

### 5. UI Surface (minimal first)
- Current reading (big number + trend arrow + age)
- Mini 3–6 hour graph
- Alarm threshold controls + test button
- Status: Following / No Data / Alarm Active

## Critical Reliability Checklist

- [ ] Foreground service + ongoing notification
- [ ] Exact alarms that survive Doze
- [ ] High-priority notification channel created early
- [ ] Battery optimization exemption flow
- [ ] Independent “no data” timeout
- [ ] Session refresh + graceful degradation
- [ ] Boot receiver
- [ ] `POST_NOTIFICATIONS`, `SCHEDULE_EXACT_ALARM`, full-screen intent handling

## Implementation Order

1. **Data Layer** — ShareApiClient + models + repository (this prompt pack)
2. **AlarmEngine** — pure domain logic + unit tests
3. **FollowerService** — foreground + exact alarms + notifications
4. **UI** — reading card + mini graph + settings
5. **Integration** — wire into Neon Ascent navigation / dashboard
6. **Hardening** — Doze tests, reboot, edge cases

## Security Notes

- Never log credentials or session IDs
- Prefer EncryptedSharedPreferences
- Credentials are the parent’s Dexcom Share login (publisher account)

## Next Files

- `Gemini_Prompt_Pack_01_DataLayer.md` — first implementation prompts
- Subsequent packs for AlarmEngine, Service, UI

---

**Let's roll.** Start with the data layer.  
The Share API surface is small; the real engineering is in the background reliability (later packs).
