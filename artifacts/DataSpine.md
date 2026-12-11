# Neon Ascent – Data spine (unify + tests)

**Status**: Design lock  
**Updated**: September 12, 2026  
**Repo**: `mojo70/Neon-Ascent` @ `0eef30c` (review was `467bc40`; re-read versions)  
**Studio pack**: `DataSpineGeminiPrompts.md`  
**Depends on**: `RepoHardening.md` (no wipe, no hardcoded passphrase). If those are not in HEAD, do hardening prompts 3–4 before any copy job.

This is **not** a smash-merge of the two SQLCipher files in one week. `AppDatabase` (`neon_ascent_v5_secure.db`, v59) and `NeonAscentDatabase` (`neon_ascent_database`, v53) both have a `goals` idea with different schemas. One `@Database` annotation that concatenates both entity lists will fail or drop a table.

PulseFixes 4–6 and RepoHardening 0–6 stay different queues. DECK chrome frozen.

---

## What lives where (HEAD)

| File | Module | Owns |
|---|---|---|
| `neon_ascent_v5_secure.db` | `:app` `AppDatabase` | Character, journal, chat, lore, books, prayer, quests, **legacy goals/tasks**, inventory, watchlist, net worth, biohacking logs, stories |
| `neon_ascent_database` | `:core:data` `NeonAscentDatabase` | Workouts, protocols, rollups, body samples, **ascension goals**, SPECIAL, insights, dopamine menu |

Identity Forge + `isCreationComplete` read **AppDatabase** character. Workout + CHARGE + Codex rollups read **core**. That is why Forge can look complete while OPS is empty after a core wipe, and the reverse.

Domain already has `CharacterRepository` (`getUserCharacter` / `saveCharacter`) and `UserCharacter` in `:core:domain`. Implementation still sits in `:app`.

---

## Non-negotiable

1. **No third database.** No `neon_ascent_v6`.
2. **No big-bang entity dump** into `NeonAscentDatabase` this pack.
3. **No `fallbackToDestructiveMigration`.** No `deleteDatabase` on copy failure. Copy is insert-if-absent / upsert-by-id. If copy throws, leave both files.
4. **Colliding names stay namespaced** until `GoalStack.md`: app `GoalEntity` ≠ core `goals` table. Do not `@Entity(tableName = "goals")` twice. Goals winner is Ascension V3, not a concatenated `@Database`.
5. First unify is **character**. Workout stays in core. Journal/chat/books stay in app until a later pack.
6. `"default_user"` is not an identity. Character id / profile userId must be the same string the workout profile uses, or document the map in one place.
7. Characterization tests for `RecoveryEngine` land **before** any copy job. Tests do not need Room.
8. DECK / Pulse / Garmin scrape out of scope.

---

## Target after this pack

- `:core:domain` `CharacterRepository` is the only API Forge, DECK startDestination, and workout somatotype read.
- Implementation may still *open* AppDatabase this week, but callers in feature modules do not import `app.data.local.UserCharacterDao`.
- If a core `OperativeProfile` / character row exists, it wins. App row is fallback until cutover prompt.
- `RecoveryEngineTest` covers the NeonCharge.md fixtures (empty, missing inputs, cake, CC RIR unused, <12h after RPE≥8).
- Both DB files still exist on disk. Deleting `neon_ascent_v5_secure.db` is **not** this pack.

---

## Copy rules (character only)

When the cutover prompt runs:

```
if core.character is null && app.character != null
    write domain UserCharacter → core row
    keep app row (rollback)
if both exist
    core wins for reads
    do not overwrite core with an older app row
if only core exists
    app write path is disabled
```

Full-field map. Architecture.MD already forbids partial character updates. Mutex on write stays.

---

## Tests that must exist

File: `core/domain/src/test/.../workout/rules/RecoveryEngineTest.kt`

| # | Fixture | Expect |
|---|---|---|
| 1 | 0 sessions | 100, `NO_LOGBOOK_YET`, OPTIMAL |
| 2 | 1 session, RPE null, joints null, no set RIR | 80, `RECOVERY_INPUTS_MISSING`, never 0, never NaN |
| 3 | 1 session RPE 4, joints 1, no stalls | OPTIMAL, score ≥ 85 |
| 4 | protocol CYBER_CRAPP, set RIR 0 | RIR term does not drop the score vs same session with RIR omitted |
| 5 | last session 6h ago, RPE 9 vs same 24h ago | 6h path is ≥ 10 points lower (the −10 hard-day cut) |
| 6 | 2+ stalls | summary contains `STALLS_2` (or the count token) |

If hardening prompt 8 has not landed, write the tests against **current** `calculateScore` and mark fixture 5 `@Ignore` with `HARDENING_P8` — do not “fix” the engine inside a test prompt.

---

## Out of scope

Merging goals, journals, chat, EPUB progress, stocks. Play Asset Delivery. WorkoutViewModel split (hardening 9–10). Sanctum T0. Official Garmin API.
