# Neon Ascent — Glucose Codex Archive

**Status:** Lock  
**Depends on:** Data Layer + Glucose UI + Integration + Nightscout Fallback  
**Goal:** Add a read-only historical glucose series to Codex so users can review trends without leaving the app.  
**Date:** 2026-12-21

---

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

- Query existing glucose history from the repository (Share + Nightscout mapped readings)
- Default window: 30D (match Codex first-open period)
- User can change range if the existing Codex chart chrome supports it
- Chart requirements (match existing VITALS series):
  - Y-axis ticks
  - X-axis ticks
  - Last value callout
  - Current point highlighted if recent
- Optional subtle source indicator on individual points or in the series header when data came from Nightscout
- Empty state when no history exists
- Units: mg/dL (consistent with the rest of the glucose feature)

## Interaction

- Tap a point or day (if supported by existing chart) may open a simple detail or just show the value
- No treatment logging
- No alarm configuration here (that stays on GlucoseScreen / Settings)

## Dual Visual Modes

Chart and any new labels must work in CYBER / STEVE / PILOT. Use existing theme tokens.

## Backup & P2P

If any new preference is introduced (e.g. default chart range, show-source-indicator toggle), include it in the next payload version with the single restore path.

If no new preferences or fields are added (pure query of existing data), document that no payload change is required.

## Out of Scope

- Fifth wing
- Live polling or alarm changes
- Treatment or carb logging
- Predictive trends
- Full interactive Nightscout-style graph
- Editing historical readings

---

**Next:** Glucose Codex Archive Gemini Prompt Pack (local only)
