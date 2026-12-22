# Neon Ascent — Glucose Codex Archive

**Status:** Lock (updated)  
**Depends on:** Data Layer + Glucose UI + Integration + Nightscout Fallback  
**Goal:** Add a read-only historical glucose series to Codex so users can review trends without leaving the app.  
**Date:** 2026-12-22

---

## Subject Separation (required before this pack)

Glucose data is never mixed across people.

- Every reading / follower belongs to a **subject**:
  - `SELF` — the app user
  - `OTHER` — a followed person (requires a user-entered display name)
- `OTHER` data is tracked and stored, but **never integrated, averaged, or charted together** with `SELF` or with any other subject.
- Queries, charts, and DECK surfaces are always filtered by subject.
- A subject selector (or separate series entries) lets the user switch which person’s history they are viewing. Default to `SELF` when it exists.

This rule applies to Codex in this pack and must be respected by any later DECK / shade / multi-account work.

## Scope

Codex is the archive. Live reading stays on DECK and GlucoseScreen.

- Historical glucose series under an existing wing (prefer VITALS)
- No fifth wing
- Read-only: no editing, no new logging surface
- Chart consistent with other Codex VITALS series
- Dual visual modes
- Any new preference or field included in backup + P2P

## Placement

Preferred: under **VITALS** as a series (alongside STEPS / RHR / HRV / SLEEP / KCAL_TOTAL).

Alternative if VITALS is strictly non-glucose: a sub-panel under STACK, still no fifth wing.

Do not create a new top-level wing.

## Chart & Data

- Query existing glucose history from the repository, **always filtered by subject**
- Default window: 30D (match Codex first-open period)
- User can change range if the existing Codex chart chrome supports it
- Chart requirements (match existing VITALS series):
  - Y-axis ticks
  - X-axis ticks
  - Last value callout
  - Current point highlighted if recent
- Header or selector clearly shows the subject name (`You` or the entered name)
- Optional subtle source indicator (Share vs Nightscout) on the active subject’s series
- Empty state when the selected subject has no history
- Units: mg/dL

Never plot two subjects on the same chart.

## Interaction

- Subject selector (tabs, dropdown, or list) to switch whose history is shown
- Tap a point or day (if supported) shows the value for that subject only
- No treatment logging
- No alarm configuration here

## Dual Visual Modes

Chart, selector, and labels must work in CYBER / STEVE / PILOT. Use existing theme tokens.

## Backup & P2P

Include subject metadata (SELF / OTHER + display name) in the next payload version so history remains correctly separated after restore. Single restore path.

If additional preferences are added (default range, show-source toggle), include them too.

## Out of Scope

- Fifth wing
- Combined / overlaid charts across subjects
- Live polling or alarm changes
- Treatment or carb logging
- Predictive trends
- Editing historical readings

---

**Next:** Glucose Codex Archive Gemini Prompt Pack (local only, updated)
