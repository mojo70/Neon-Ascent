# Neon Ascent – Heavy Import (CSV History with Overlap Protection)

**Status**: Design lock  
**Updated**: December 10, 2026  
**Repo**: `mojo70/Neon-Ascent`  
**Depends on**: `Arsenal.md`, `HistoricalWorkoutDetail.md`, `BackupCompleteness.md`, `DataSpine.md`  
**Studio pack**: `HeavyImportGeminiPrompts.md` (local only)  
**Not this pack**: Changing how rest-pause is logged in-session, new analytics surfaces beyond what Codex already supports, fifth wing

Heavy (or compatible Strong-style) CSV exports contain useful multi-year weight/reps history but flatten or misrepresent rest-pause and cluster sets. Neon Ascent already stores those correctly as individual `SetLog` rows with `clusterMiniSetIndex`. Import must never silently overwrite or duplicate existing higher-fidelity sessions.

---

## Why this exists

User wants to bring historical Heavy data into Neon Ascent so Codex OPS_LOG, strength curves, volume trends, and future muscle-group maps can use it. At the same time, any date overlap with sessions already logged in the app must be gated by an explicit ask, because Heavy does not correctly log rest-pause structure.

---

## Locked product calls

1. **Import is opt-in and preview-first.**  
   User selects a CSV (SAF or share). App parses sessions (grouped by `start_time` + title), exercises, and sets. Shows a summary (date range, session count, set count, unique exercises) before any write.

2. **Overlap detection is mandatory.**  
   Before any insert, query existing `WorkoutSession` rows whose start time falls inside the incoming file’s date range (small buffer allowed for timezone noise). Optionally refine with exercise or title similarity.  
   If any overlap is found, surface a confirmation sheet listing the overlapping days/sessions (date, title, exercise count, set count) and the options:
   - **Skip overlaps** (recommended default)
   - **Replace overlaps** (explicit, rare)
   - **Import all anyway**
   - Cancel  

   Copy must note that Heavy does not preserve rest-pause / cluster structure and that skipping protects existing Neon Ascent data.

3. **Only the non-overlapping (or user-chosen) portion is written.**  
   Proceed with mapping and insert solely for the accepted sessions.

4. **Exercise mapping into Arsenal.**  
   Fuzzy match `exercise_title` against existing Arsenal catalog (Slot → Family → Implement).  
   Unknowns are presented for confirmation or creation as customs (must still slot). First-import confirmation is required; subsequent imports of the same exercise reuse the mapping.

5. **Source flag on imported rows.**  
   Mark sessions and/or sets with a durable source (`HEAVY` or equivalent). Later analysis (strength curves, volume, muscle maps) can prefer native Neon Ascent sessions when both exist for the same lift on the same day, or offer a filter.

6. **Idempotency.**  
   Hash session identity + exercise + set identity so re-import of the same non-overlapping data is a no-op. Overlap decisions are respected on re-import.

7. **Derived fields.**  
   Compute volume load (weight × reps) and estimated 1RM (Epley or better multi-rep formula, with optional rep cap for pure strength curves) on ingest or on query. Do not invent RPE or RIR that the CSV does not contain.

8. **Backup + P2P in the same workstream.**  
   Source flag, any new mapping tables or preferences, and the imported data itself ride the existing workout backup section. Payload version bump, single restore path, round-trip test. Older backups still restore.

9. **Dual visual mode.**  
   Import preview and overlap confirmation sheets use `LocalNeonTheme` / `LocalVisualMode`. No fifth wing. Surfaces stay inside existing Settings / Codex / logging entry points.

10. **Out of scope for this slice**  
    - Editing the imported sessions after the fact (corrections stay in the normal logging flow).  
    - Automatic rest-pause reconstruction from Heavy data (impossible without better source fidelity).  
    - New permanent analytics wing.  
    - Changing in-session cluster logging behavior.

---

## Architecture fit

- Sessions → existing `WorkoutSessionEntity`.  
- Exercises → `WorkoutLogEntity` linked to Arsenal.  
- Sets → `SetLogEntity` (no forced `clusterMiniSetIndex` on imported rows; leave null).  
- Overlap query and confirmation live in the import ViewModel / repository layer.  
- Source flag is a simple column or enum on the session (or a side table) so queries can distinguish origin.  
- All writes go through the normal Room path; no direct SQL.

---

## Surfaces

| Surface | Behavior |
|---|---|
| Settings or Codex import entry | Pick CSV → parse summary → overlap sheet if needed → confirm → progress → done |
| Overlap sheet | List of colliding sessions + Skip / Replace / Import all / Cancel |
| Codex OPS_LOG | Imported sessions appear in heatmap and history; source can be shown as a small badge if desired |
| Historical Workout Detail | Works unchanged; imported sets simply have no cluster mini-index |

Copy stays short. No ERROR language. Neon theme, dual visual mode.

---

## What it is not

- Not a silent merge.  
- Not a replacement for native rest-pause logging.  
- Not a fifth wing or permanent import route that bypasses confirmation.  
- Not a change to Arsenal ranking or CyberCrapp rules.  
- Not an ML or strength-curve surface (those are follow-on consumers of the imported data).

---

## Success criteria

- Non-overlapping Heavy history lands as proper sessions / logs / sets.  
- Overlapping dates require an explicit choice; default path skips them.  
- Existing rest-pause clusters remain untouched.  
- Re-import of the same file is idempotent.  
- Backup round-trip preserves source flag and imported data.  
- Dual visual mode holds on all new sheets.
