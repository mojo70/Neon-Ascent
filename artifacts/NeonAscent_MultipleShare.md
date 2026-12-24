# Neon Ascent — Multiple Share Accounts

**Status:** Lock  
**Depends on:** Data Layer + Glucose Integration + subject separation (Codex lock) + Nightscout Fallback  
**Goal:** Allow more than one Dexcom Share follower (SELF + one or more named OTHER subjects) without mixing their data.  
**Date:** 2026-12-22

---

## Scope

Extend the existing single-follower model to support multiple independent Share accounts.

- Each account is bound to exactly one subject: `SELF` or `OTHER` (with a required display name).
- Data, alarms, history, and DECK/Codex views remain strictly separated by subject.
- Nightscout fallback, if configured, is per-account (or clearly scoped to one subject).
- Dual visual modes.
- Backup + P2P includes the account list and subject metadata.

No fifth wing. No combined charts or mixed pulse clauses.

## Account Model

```
GlucoseAccount
  id
  subject: SELF | OTHER
  displayName: String?          // required for OTHER
  shareUsername
  sharePassword (secure)
  enabled: Boolean
  thresholds (high / low / urgent low)
  nightscoutUrl / token (optional, per account)
```

Rules:
- At most one `SELF` account.
- Zero or more `OTHER` accounts; each must have a non-empty display name.
- Credentials stored securely (EncryptedSharedPreferences or equivalent). Never logged.

## Polling & Service

- FollowerService (or equivalent) polls each enabled account independently.
- Failures on one account do not stop the others.
- Each account can fall back to its own Nightscout config if Share is stale or fails.
- Alarm decisions stay per-account / per-subject. Existing AlarmEngine rules are reused, not rewritten.

## UI Surfaces

### Settings
- List of accounts
- Add / edit / remove
- Subject toggle (SELF vs OTHER) + name field
- Per-account thresholds and optional Nightscout
- Clear which account is SELF

### DECK
- Existing glucose section shows the primary subject (prefer SELF if present and enabled).
- If multiple accounts exist, provide a simple way to switch the displayed subject (or show a compact labeled chip per subject if space allows without breaking chrome).
- Label always shows `You` or the display name.

### Codex
- Already subject-filtered. Ensure the account list feeds the same subject selector.

### Neural Brief
- Existing shade rules still apply (prefer SELF, else the OTHER with an active alarm). No multi-subject sentence.

## Backup & P2P

Include the account list (subject, display name, enabled flag, thresholds, Nightscout URL/enabled) in payload **v19** (`glucoseAccounts`).

Credentials policy (locked): raw Dexcom Share passwords and Nightscout API secrets/tokens are **excluded** from backup and P2P QR payloads and require re-entry after restore. On fresh restore, restored accounts set `shareCredentialsReentryPending` (and `nightscoutTokenReentryPending` when a Nightscout URL is present); on `REPLACE` restore, credentials for removed local accounts are wiped. Both file restore and P2P migration share the single `restoreBackupJson` path.

## Out of Scope

- Mixing readings across accounts
- Shared thresholds that override per-account settings
- Treatment logging
- More than a practical small number of accounts (implementation may cap at a reasonable limit, e.g. 5)

---

**Next:** Multiple Share Accounts Gemini Prompt Pack (local only)
