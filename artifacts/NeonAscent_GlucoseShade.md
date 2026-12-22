# Neon Ascent — Glucose Neural Brief & DECK Shade

**Status:** Lock  
**Depends on:** Glucose Integration + Glucose Codex (subject separation) + existing Neural Brief pulse  
**Goal:** Add a light, facts-first glucose clause to Neural Brief and keep the DECK glucose section consistent with it, without inventing a new card or mixing subjects.  
**Date:** 2026-12-22

---

## Scope

Neural Brief already owns the pulse. This pack only adds an optional glucose clause.

- Facts-first. No ERROR copy. No notify-on-open.
- Shade is one action shorter than the card.
- Respect existing pulse rules (AM / PM slots, TARGET_WAKE, etc.).
- Subject separation is mandatory: never mix SELF and OTHER in the same clause.
- Dual visual modes.
- No fifth wing. No new DECK chrome beyond the existing glucose section.

## Subject Rules

- Primary shade subject is `SELF` when a SELF follower exists.
- If the user is only following an `OTHER`, the clause may reference that named person (use the display name).
- Never combine two subjects in one sentence or status.
- If multiple OTHER subjects exist, pick the one with an active alarm or the most recent urgent reading; do not list everyone.

## Neural Brief Clause

Add an optional short clause to the existing Neural Brief card (inside NeuralBriefCard only).

Triggers (deterministic, no invented scores):
- Urgent low
- Low
- High
- Rapid rise or fall (if trend is available)
- No data beyond the configured timeout (only if the follower is expected to be running)

Copy style:
- Facts only. Example patterns: “Glucose 62 ↓”, “Son’s glucose 54 urgent low”, “No glucose data 25 min”.
- One clause. Do not replace the rest of the pulse.
- Shade (the shorter line) drops the least important detail.

Placement:
- AM and/or PM shade slots, following existing Neural Brief timing.
- Do not create a new notification channel or change the 1/day id 8888 behavior.

## DECK Glucose Section

The existing DECK glucose section already shows live value + trend.

This pack only:
- Ensures the section label clearly shows the subject (`You` or the entered name) when more than one subject exists.
- Optionally mirrors the same color coding / urgency the shade uses.
- Does not add a second glucose card or change SlimChromeHeader.

## Out of Scope

- New Neural Brief card
- Combined subject summaries
- Alarm sound or full-screen intent changes (those stay in FollowerService)
- Predictive text
- Changes to existing pulse drivers (SANCTUM, Directive, etc.)

## Backup & P2P

If any new preference is added (e.g. “include glucose in Neural Brief” toggle), include it in the next payload. If none, document that no change is required.

**Status:** No backup/P2P payload change is required. No new preferences or DataStore keys were introduced by this pack. All state consumed by `GlucoseClauseResolver` and `DeckGlucoseCard` (`BriefPreferencesDataStore`, `FollowerPreferencesDataStore.alarmRule`, `glucoseFollowerEnabled`, `activeSubject`, `glucose_subjects`, and `glucose_readings`) is already exported and restored through the existing single restore path in `FullDataBackupRepositoryImpl`.

---

**Next:** Glucose Neural Brief & DECK Shade Gemini Prompt Pack (local only)
