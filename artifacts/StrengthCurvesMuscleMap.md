# Neon Ascent – Strength Curves + Muscle Map (Codex)

**Status**: Design lock  
**Updated**: December 10, 2026  
**Repo**: `mojo70/Neon-Ascent`  
**Depends on**: `HeavyImport.md`, `Codex.md`, `Arsenal.md`, `HistoricalWorkoutDetail.md`, `BackupCompleteness.md`  
**Studio pack**: `StrengthCurvesMuscleMapGeminiPrompts.md` (local only)  
**Not this pack**: New fifth wing, live coaching, invented readiness scores, editing historical sessions

Heavy Import is done. Native and HEAVY-sourced sessions now exist side-by-side. This slice surfaces the analysis the history enables: strength curves for the main lifts and a dedicated muscle-group map with imbalance callouts. Both live in Codex (read/query archive). No fifth wing.

---

## Why this exists

User wants to see whether strength is actually moving and where volume/strength is concentrated or missing across muscle groups. The muscle-group map is its own dedicated Codex panel (not a heatmap overlay or Self Map extension). Strength curves live with the existing OPS_LOG exercise dossier and strength board.

---

## Locked product calls

1. **Prefer native over HEAVY.**  
   When both a native Neon Ascent session and a HEAVY-sourced session exist for the same exercise on the same calendar day, strength curves and muscle-map volume use the native session only. HEAVY data fills gaps and older history. Source flag from HeavyImport is the discriminator. User can toggle “include HEAVY” later; default is native-preferred.

2. **Strength curves (OPS_LOG).**  
   - Estimated 1RM time series for major lifts (Bench, Squat, Deadlift, OHP, Row, Weighted Pull-Up, and any Arsenal-flagged primary).  
   - Formula: Epley (`weight * (1 + reps/30)`) or better multi-rep equivalent, with an optional rep-cap (default ≤12) so high-rep widowmakers do not dominate pure strength signal.  
   - Surfaces: exercise dossier (already planned) plus a compact multi-lift sparkline or period selector on the OPS_LOG hub.  
   - Show progression rate (lbs or % per 4–8 weeks) and simple stall flag (no meaningful e1RM increase over N sessions).  
   - Soft-deload windows already shaded; do not invent new recovery scores.

3. **Muscle Map is its own dedicated Codex panel.**  
   - Lives under OPS_LOG (or as a sibling sub-panel reachable from OPS_LOG hub). Not a fifth top-level wing. Not on Self Map.  
   - Exercises map via Arsenal Slot → Family → Implement to primary and secondary muscle groups (static mapping table or Arsenal tags).  
   - Display: radial or body-region heat showing recent volume load (weight × reps) or relative e1RM contribution. Period chips match OPS_LOG (7D / 30D / 90D / YTD / ALL).  
   - Imbalance callouts (text + visual):  
     - Push vs pull volume ratio  
     - Anterior vs posterior chain  
     - Quad vs hamstring/glute emphasis  
     - Unilateral gaps when data exists  
   - Callouts are relative to the user’s own rolling baseline, not external norms. No invented 0–100 muscle scores.

4. **Data contract.**  
   - Queries reuse existing session → log → set graph.  
   - Source preference applied at query time.  
   - Volume and e1RM computed on query or from precomputed rollups if already present; do not invent RPE/RIR.  
   - Muscle mapping is deterministic and versioned with the Arsenal catalog.

5. **Dual visual mode.**  
   Charts, radial map, and callout chips use `LocalNeonTheme` / `LocalVisualMode`. CYBER can accent; STEVE and PILOT stay inside their locked palettes (no forced glow, no gold).

6. **Backup + P2P in the same workstream.**  
   Any new preference (include HEAVY toggle, default period, muscle mapping overrides if added) rides the existing preferences or workout payload. Version bump, single restore path, round-trip test. Older backups still restore. No new durable user data beyond preferences.

7. **No fifth wing. No editing.**  
   Read-only. Corrections stay in the normal logging flow. Muscle Map does not become a write surface.

8. **Out of scope for this slice**  
   - ML prediction or next-session recommendations (LardAss later).  
   - Body-weight normalization (needs reliable BODY_LOG weight).  
   - Automatic exercise-to-muscle remapping UI.  
   - Live LABS cards for muscle balance.  
   - Changing Heavy Import behavior.

---

## Architecture fit

- Strength curves: repository query over SetLog + source flag → e1RM series → Compose chart in OPS_LOG dossier / hub.  
- Muscle Map: same query + static muscle mapping → aggregated volume by group → dedicated panel composable under OPS_LOG.  
- Preference for native-preferred lives in existing HealthPreferences or WorkoutPreferences DataStore.  
- All dual-mode via existing theme tokens.

---

## Surfaces

| Surface | Behavior |
|---|---|
| Codex OPS_LOG hub | Period chips + optional multi-lift e1RM sparkline; entry to Muscle Map panel |
| Exercise dossier | Full e1RM curve for the selected lift (native-preferred) |
| Muscle Map panel | Radial or region heat + imbalance callouts; period chips; source badge if HEAVY data is included |
| Settings (optional) | Toggle “Prefer native sessions” (default on) |

Copy stays short. No ERROR language. Neon theme.

---

## What it is not

- Not a fifth wing.  
- Not an extension of Self Map.  
- Not a live coaching or readiness score.  
- Not a replacement for the existing six-pillar strength board.  
- Not ML.  
- Not a write surface.

---

## Success criteria

- e1RM curves appear for main lifts and prefer native sessions when both exist.  
- Muscle Map is a dedicated Codex panel under OPS_LOG with volume heat and at least the four imbalance callouts.  
- Period selection works and matches existing OPS_LOG chips.  
- Dual visual mode holds.  
- Backup round-trip preserves any new preference.  
- No fifth wing, no invented scores, no silent overwrite of native data.
