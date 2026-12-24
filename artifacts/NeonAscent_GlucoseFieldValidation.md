# Neon Ascent — Glucose Field Validation

**Status:** Lock  
**Depends on:** All prior Glucose packs (Data Layer through Multiple Share Accounts)  
**Goal:** Produce a practical real-device checklist and any small fixes required so the follower is trustworthy overnight and in daily use.  
**Date:** 2026-12-23

---

## Scope

This is a validation and hardening-verification pack, not a new feature.

- Real-device test checklist covering Doze, process death, reboot, multi-account, subject separation, Nightscout fallback, Neural Brief clause, and DECK/Codex surfaces.
- Fix only defects that the checklist surfaces.
- No new product scope.
- Dual visual modes verified on device.
- Document results (pass/fail + notes) in a short section of this file or a companion note after testing.

## Checklist

### Background & Reliability
- [ ] Follower continues after screen off / Doze
- [ ] Exact alarm still fires after several hours
- [ ] Process death → service restarts and resumes polling
- [ ] Reboot → follower restarts when preference is enabled
- [ ] Battery optimization exemption requested and respected
- [ ] One account’s network failure does not stop other accounts

### Alarms & Notifications
- [ ] Urgent low produces high-priority / full-screen intent when appropriate
- [ ] Snooze from notification works
- [ ] Alarm clears when condition clears
- [ ] Test alarm works with no live data
- [ ] No duplicate ongoing notifications

### Data & Subjects
- [ ] SELF and named OTHER stay strictly separated on DECK, Codex, and Neural Brief
- [ ] Switching subjects on DECK shows only that subject’s reading
- [ ] Codex chart never overlays two subjects
- [ ] Nightscout fallback engages only after Share failure or staleness, per account
- [ ] Stale / no-data state is visible and does not false-alarm indefinitely

### Surfaces
- [ ] DECK glucose section shows correct value, trend, age, color, and subject label
- [ ] Neural Brief clause appears only on real triggers and never mixes subjects
- [ ] Settings account list add/edit/remove works
- [ ] Dual visual modes (CYBER / STEVE / PILOT) remain readable

### Backup
- [ ] Account list + subject names survive a backup/restore round-trip (credentials behavior as previously documented)

## Out of Scope

- New features
- Treatment logging
- Official Dexcom API migration
- Automated UI test suite (manual checklist is sufficient for this pack)

## Deliverable

After running the checklist on a real device, note pass/fail for each item and any fixes applied. Update this file or add a short results section.

---

## Results

**Validation Date:** 2026-12-24  
**Scope Executed:** Debug validation instrumentation (Prompt 1), full checklist audit & defect fixes (Prompt 2), and CYBER / STEVE / PILOT surface contrast & label spot-check (Prompt 3).  
**Build & Automated Checks:** `:app:assembleDebug`, `:core:domain:testDebugUnitTest`, `:core:data:testDebugUnitTest`, `:feature:glucose:testDebugUnitTest` (52/52), `:feature:codex:testDebugUnitTest` (26/26), and `:app:testDebugUnitTest` (73/73 across follower, Neural Brief shade/visual mode, and backup round-trip suites) — **all passing**. Compose Previews and Visual Lint verified across CYBER / STEVE / PILOT.

### Checklist Group Summary

| Checklist Group | Pre-Device Status | Notes |
| --- | --- | --- |
| **Background & Reliability** | **PASS (fixed & unit-verified)** — *pending overnight real-device soak* | Fixed Android 15 `dataSync` 6-hour FGS timeout & `BOOT_COMPLETED` block; unblocked `restoreIfEnabled()` at process startup; verified per-account network fault isolation and battery/exact-alarm health checks. |
| **Alarms & Notifications** | **PASS (fixed & unit-verified)** — *pending physical lockscreen/audio check* | Fixed lockscreen visibility for Urgent Low full-screen intent, persisted snooze survival across process death, `OTHER`-account snooze ID targeting, test-alarm ID collision, and ongoing status notification flicker. |
| **Data & Subjects** | **PASS (verified)** | Confirmed strict `subjectId` isolation across DECK, Codex, Neural Brief, and per-account Nightscout fallback/staleness logic. |
| **Surfaces (CYBER / STEVE / PILOT)** | **PASS (fixed & visually verified)** | Fixed WCAG AA contrast issues in CYBER muted ink, PILOT `NO_DATA` / selected chips / badges, Codex axis labels & chip scaling, and Settings account-row badge truncation & duplicate button semantics. |
| **Backup** | **PASS (unit-verified)** | Confirmed multi-account metadata and subject names survive full backup/restore round-trip (`FullDataBackupRepositoryImplTest`) with documented credential re-entry behavior preserved unchanged. |

### Fixes & Instrumentation Committed

#### 1. Debug Validation Affordances (`BuildConfig.DEBUG`-gated)
- Added `GlucoseDebugDiagnosticsCard` (`DEBUG // VALIDATION` card on `GlucoseScreen` via `showDebugDiagnostics = BuildConfig.DEBUG`) with a **Force Poll** action, active-subject `AlarmDecision` summary, and isolated per-account last successful poll timestamps + active source + Nightscout fallback tags.
- Surfaced per-account last successful poll timestamp & active source inside `GlucoseAccountsCard` rows when debug diagnostics are enabled (`GlucoseUiFormatting.kt`, `GlucoseAccountsSection.kt`, `GlucoseSettingsScreen.kt`, `GlucoseScreen.kt`, `AppNavigation.kt`).

#### 2. Background Reliability & Alarm/Notification Defect Fixes
- **Android 15 overnight FGS timeout & boot restart (`AndroidManifest.xml`, `FollowerService.kt`):** Switched `FollowerService` from `dataSync` (capped at 6 hours on API 35 and restricted from `BOOT_COMPLETED`) to `specialUse` with `PROPERTY_SPECIAL_USE_FGS_SUBTYPE`; updated `promoteToForeground` to pass `FOREGROUND_SERVICE_TYPE_SPECIAL_USE` on API 34+ (`0` on API 31–33) and added defensive `onTimeout(startId, fgsType)` re-scheduling via `exactAlarmScheduler.ensureScheduled()`.
- **Process-death startup latency (`NeonAscentApplication.kt`):** Moved `followerController.restoreIfEnabled()` into its own immediate IO coroutine so follower recovery no longer waits behind accomplishments recomputation, AI warmup, or chronicle import.
- **Urgent Low lockscreen full-screen intent (`MainActivity.kt`):** Added `applyUrgentAlarmWindowFlags(intent)` in `onCreate` and `onNewIntent` to toggle `setShowWhenLocked(true)` and `setTurnScreenOn(true)` when launched with `FollowerService.EXTRA_FROM_URGENT_ALARM`.
- **Persisted snooze survival & per-account snooze targeting (`FollowerService.kt`, `FollowerNotificationCoordinator.kt`, `MultiAccountFollowerCoordinator.kt`):** Hydrated persisted snoozes from `followerPreferencesDataStore.observeSnoozedAlarms()` on service start and passed `EXTRA_NOTIFICATION_ID` in snooze `PendingIntent`s so `SELF` and `OTHER` snoozes cancel the exact notification and persist under the exact `subjectId` even after process restart.
- **Test alarm notification ID collision (`FollowerService.kt`, `FollowerNotificationCoordinator.kt`, `MultiAccountFollowerCoordinator.kt`):** Assigned dedicated `TEST_ALARM_NOTIFICATION_ID = 42_003` so testing an alarm never overwrites or cancels a live `SELF` alarm notification.
- **Ongoing status notification flicker (`FollowerService.kt`):** Cached `lastStatusNotificationSpec` and reused it across `onStartCommand` poll ticks so multi-account status text does not flicker back to legacy `Idle` every 90 seconds.

#### 3. Dual Mode (CYBER / STEVE / PILOT) Contrast & Label Fixes
- **DECK & Glucose formatting (`GlucoseUiFormatting.kt`, `DeckGlucoseCard.kt`):** Replaced unreadable PILOT `NO_DATA` (`theme.inkFaint`, `2.9:1`) with `theme.inkMuted` (`6.4:1`), introduced `glucoseMutedInk` (`#8AA1AE` in CYBER) and `glucoseSelectedChipTextColor` (`theme.ink` in PILOT) so all badges, chips, and muted labels pass `>= 4.5:1`, tuned PILOT accent badge tint (`0.09f`) and STEVE muted reading alpha (`0.88f`).
- **Neural Brief clause (`DashboardScreen.kt`):** Updated CYBER `NO_DATA` clause color (`CyberBriefNoDataInk = #8AA1AE`) from `3.90:1` to `~7.7:1` while keeping STEVE and PILOT theme tokens intact.
- **Settings account list (`GlucoseAccountsSection.kt`, `GlucoseSettingsScreen.kt`, `GlucoseDebugDiagnosticsCard.kt`):** Applied `glucoseMutedInk` / `glucoseSelectedChipTextColor` across cards, chips, and dialogs; prevented long `OTHER` names from pushing `SELF · PRIMARY` / `OTHER` badges off-screen (`weight(1f, fill = false)`); added unique subject-scoped `contentDescription` semantics on `EDIT` and `REMOVE` buttons.
- **Codex glucose series (`GlucoseCodexChart.kt`, `CodexScreen.kt`):** Upgraded CYBER muted labels, PILOT selected chip/tab colors, and `8.sp` -> `10.sp` axis/source tag typography; replaced fixed-height `FilterChip` in `GlucoseSubjectSelectorRow` with an expandable horizontally scrollable `Surface` chip to prevent clipping at 180–200% font scale.

### Remaining Real-Device Sign-Off
Execute the unchecked manual items above on physical hardware (overnight Doze soak, force-stop + reboot recovery, physical lockscreen Urgent Low full-screen alert, and visual check in CYBER / STEVE / PILOT) and check off each box above once confirmed.

---

**Next:** Glucose Field Validation Gemini Prompt Pack (local only)
