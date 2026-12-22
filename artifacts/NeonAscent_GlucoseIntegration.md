# Neon Ascent — Glucose Integration

**Status:** Lock  
**Depends on:** Data Layer + AlarmEngine + FollowerService + Glucose UI + Hardening  
**Goal:** Wire the Glucose feature into Neon Ascent so it feels native. Primary surface is a live glucose section on the main DECK screen.  
**Date:** 2026-12-21

---

## Scope

Make the follower usable in daily life without leaving the main experience.

- Live glucose section on DECK (main screen)
- Full GlucoseScreen reachable from that section and from Settings
- Credential and threshold entry
- Dual visual modes (CYBER / STEVE / PILOT)
- Preferences included in backup + P2P payload

No fifth wing. No treatment logging. Nightscout remains out of scope for this pack.

## DECK Glucose Section

Primary request: a section on the main screen that shows current glucose.

Placement options (implement the least disruptive that still feels first-class):

1. Compact chip/card in the existing chrome area (alongside or under STEPS / KCAL / STREAK), or
2. Dedicated card in the DECK content area that does not break SlimChromeHeader layout.

Required content on DECK:
- Current glucose value (large enough to read at a glance)
- Trend arrow
- Age (“2 min ago” / “Just now”)
- Color coding (green / yellow / red) based on thresholds
- Clear “No data” or “Not following” state
- Tap target that opens the full GlucoseScreen

The section must respect dual visual modes and not invent new chrome that violates the frozen DECK header contract.

## Navigation & Entry Points

- Route: `glucose` (or equivalent existing pattern)
- Primary entry: tap on the DECK glucose section
- Secondary entry: Settings row or hub card
- Deep link support is optional but preferred if the navigation system already supports it

## Settings & Credentials

- Username / password (or Share credentials) entry screen
- High / Low / Urgent Low thresholds
- No-data timeout
- Enable/disable alarms
- Start/stop follower toggle (mirrors service state)
- Clear error when credentials are missing or invalid

Store credentials securely (EncryptedSharedPreferences or equivalent already used in the app). Never log credentials.

## Dual Visual Modes

All new UI (DECK section, GlucoseScreen, settings) must work in:
- CYBER (default)
- STEVE
- PILOT

Use existing theme tokens. No hardcoded neon that breaks STEVE or PILOT.

## Backup & P2P

Per standing rule (`BackupCompleteness.md`), glucose preferences are included in payload **v16** (`GlucosePreferencesBackupSection` on `NeonAscentBackupPayload`) across both file backup and P2P QR migration via the single `FullDataBackupRepositoryImpl.restoreBackupJson` path:
- Thresholds (`highThreshold`, `lowThreshold`, `urgentLowThreshold`)
- No-data timeout (`noDataTimeoutMinutes`)
- Follow enabled flag (`glucoseFollowerEnabled`)
- Alarm enable flag (`alarmsEnabled`) and snooze duration (`snoozeMinutes`)
- Additive & backwards-compatible: v1–v15 backups without `glucosePreferencesPayload` restore cleanly without clobbering local glucose preferences.

**Credential policy (Standing Rule #6 — No secrets):** Dexcom Share credentials (username, password, cached `accountId`, and `sessionId` stored in Android Keystore-backed `EncryptedDexcomCredentialStore`) are **intentionally excluded** from backup and P2P payloads and require re-entry on the restored device. Until credentials are re-entered, `GlucoseViewModel` and `SettingsViewModel` safely surface the missing-credentials prompt.

## Out of Scope

- Nightscout fallback
- Treatment logging
- Multiple share accounts
- Predictive or rate-of-change advanced alarms beyond what AlarmEngine already supports
- Changes to frozen DECK header contract beyond the glucose section itself

---

**Next:** Glucose Integration Gemini Prompt Pack (local only)
