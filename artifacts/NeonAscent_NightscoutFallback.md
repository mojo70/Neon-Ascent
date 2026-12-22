# Neon Ascent — Nightscout Fallback

**Status:** Lock  
**Depends on:** Data Layer + AlarmEngine + FollowerService + Glucose UI + Hardening + Integration  
**Goal:** Add Nightscout as a resilient backup source so the follower continues to deliver readings and alarms when Dexcom Share is unavailable or stale.  
**Date:** 2026-12-21

---

## Scope

Nightscout is a fallback, not a replacement.

- Primary source remains Dexcom Share.
- When Share fails (network, session expiry after retry, or stale beyond threshold), fall back to a configured Nightscout site.
- Map Nightscout entries into the existing `GlucoseReading` model so AlarmEngine, FollowerService, UI, and DECK section stay unchanged.
- Settings for Nightscout URL + API secret/token.
- Preferences included in backup + P2P.

No fifth wing. No treatment logging. No change to alarm logic.

## Data Source Abstraction

Introduce a thin source strategy (or extend the existing repository):

```
interface GlucoseSource {
    suspend fun fetchLatest(): Result<List<GlucoseReading>>
}

ShareSource : GlucoseSource
NightscoutSource : GlucoseSource
```

Repository or FollowerService chooses:
1. Try Share.
2. On failure or stale reading (configurable, default ~15–20 min), try Nightscout if configured.
3. Emit the best available reading with a source flag for debugging (not shown to user unless useful).

Do not duplicate alarm or UI logic.

## Nightscout Client

Minimal client for the common Nightscout API:

- Base URL (user-provided, e.g. `https://my-nightscout.herokuapp.com`)
- Auth: `api-secret` header or query token (support the common pattern used by most sites)
- Endpoint: `/api/v1/entries.json?count=12` (or equivalent) for recent SGV
- Parse: `sgv`, `date`, `direction` / `trend`
- Map direction to existing trend arrow
- Handle units (mg/dL assumed; convert if mmol is returned)
- Timeouts and clear errors (bad URL, 401, no entries)

Keep the client small. No full Nightscout feature set.

## Settings

- Nightscout URL
- API secret / token
- Enable/disable fallback (default off until configured)
- Optional: max Share age before fallback (default 15–20 min)

Secure storage for the token. Clear error states in UI when Nightscout is unreachable.

## UI Surface

- Settings section under the existing Glucose settings
- Optional small source indicator on GlucoseScreen or DECK section when on fallback (e.g. “via Nightscout”) — keep it subtle
- Dual visual modes respected

## Backup & P2P

Included in payload **v17** (`GlucosePreferencesBackupSection`) via the single export/restore pipeline (`FullDataBackupRepositoryImpl.exportBackupJson` / `restoreBackupJson`, shared by both file backup and P2P QR transfer):
- `nightscoutUrl` (sanitized base URL; any embedded `?token=` query parameter or URL userinfo is stripped before export)
- `nightscoutEnabled` (enabled flag)
- `nightscoutFallbackAgeMinutes` (fallback age threshold, clamped to 5–60 min)

**Token handling (Standing Rule #6 — No secrets):** The Nightscout API secret / access token stored in Android Keystore-backed `EncryptedNightscoutCredentialStore` is **intentionally excluded** from both file backups and P2P QR transfers and **requires re-entry** on the destination device after restore. Older v1–v16 payloads continue to restore cleanly without wiping existing Nightscout preferences.

## Out of Scope

- Nightscout as primary
- Uploading treatments or profiles
- Multiple Nightscout sites
- Full Nightscout graph or history browser
- Changes to AlarmEngine rules

---

**Next:** Nightscout Fallback Gemini Prompt Pack (local only)
