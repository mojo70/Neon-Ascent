# Neon Ascent To-Dos — OPS_LOG Strength Notes

**Captured:** December 2, 2026
**Source:** Voice session with Ara
**Last updated:** December 2, 2026 (added section 6: repo searchability)

---

## 1. Fix Pull Rating to Include Body Weight

**Problem:** The pull rating in the Codex OPS_LOG / neural archive is inaccurate. It only factors in the added weight (e.g., plates on a weighted pull-up belt) and ignores body weight. For bodyweight-relative movements like weighted pull-ups and chin-ups, the true load is body weight plus added weight.

**Context:** This lives on the OPS_LOG strength board's six pillars — squat, hinge, bench, press, row, pull. The pull pillar is the one affected.

**Required changes:**
- Update the pull rating calculation to use total load = body weight + added weight
- Body weight comes from the user's profile (Self Map intake) or most recent logged body weight
- Recompute correctly for historical sessions, not just new logs
- Surface the corrected rating in the OPS_LOG neural archive alongside the existing display

**Acceptance:**
- A logged weighted pull-up session shows a rating based on total load, not added weight alone
- Changing body weight in profile updates the rating on re-open
- Historical sessions recompute with the new formula
- Backup + P2P coverage for any new persisted field in the same workstream

---

## 2. Strength Progression Visualization with Target Weight Prediction

**Goal:** Add a strength progression view in the OPS_LOG / neural archive showing how quickly the user is progressing on each exercise, with visuals and a prediction of when they'll hit a target weight.

**Requirements:**
- Per-exercise progression chart: plot top set weight (and/or total cluster reps for CyberCrapp) over time across sessions
- Visual representation: line or bar chart per exercise, filterable by muscle group / A-B-C day type
- Target weight prediction: given recent rate of progression, estimate when the user will reach a user-specified target weight
- Prediction based on actual logged data (linear or rolling trend), clearly labeled as an estimate
- Show progression rate (lbs per week or per session) as a headline number alongside the chart

**Accuracy considerations:**
- Only use non-warmup, non-deload working sets for the trend
- Handle weight jumps and stalls honestly (CyberCrapp rotation rule: two consecutive fails to beat the log = rotation)
- Prediction confidence degrades when data is sparse or progression is non-linear
- Do not overfit to short windows; prefer a longer baseline with recent weighting

**Acceptance:**
- Selecting an exercise from the OPS_LOG shows its progression chart with rate and predicted date to hit a chosen target
- Works across CyberCrapp cluster exercises and straight-set accessories
- Dual visual mode (CYBER / STEVE / PILOT) respected
- No new wing; hosted inside existing OPS_LOG surface
- **Data source:** ExerciseAccomplishments already stores heaviest weight, best cluster reps, estimated 1RM with dates — use that rather than re-querying raw SetLogs

---

## 3. Persist Custom Exercise Swaps and Set Changes Per Session Type

**Problem:** When the user swaps an exercise or changes the set count during a workout (e.g., modified yesterday's push session), the changes are not saved to the session template. When that same session type comes around again next week, it reverts to the default library prescription instead of the user's custom version.

**Required changes:**
- Persist per-session-type customizations: swapped exercises and modified set counts must be stored against the A/B/C day type (or the specific scheduled session instance)
- When the next occurrence of that session type is generated/scheduled, load the user's customized version, not the library default
- Provide a way to reset back to library defaults if desired
- Backup + P2P coverage for the new persisted customization fields in the same workstream

**Root cause (from code review):** WorkoutRotationResolver always resolves from the seeded routine library with no overlay for user modifications. The session logs what was done, but next-routine generation ignores it.

**Acceptance:**
- Swap an exercise and change set count in a push session, save, complete it
- Next week's push session loads with the swapped exercise and custom set count
- Library default remains available as a reset option
- Works for all three day types (A/B/C) and any custom protocols

---

## 4. Indicator When Auto Weight Increment Fires

**Problem:** The app automatically increments weight when the user has exceeded the rep range goal for an exercise, but gives no visual or textual indicator that the weight was increased. The user only discovers it by noticing the number changed.

**Required changes:**
- When an auto weight increment triggers, show a clear indicator: a toast/banner, accent highlight, or terminal log line stating the new weight and that it was auto-incremented due to hitting the range goal
- Indicator should appear at the moment the increment happens (during or right after the session)
- Optionally log it in the OPS_LOG / neural archive as an event tied to that exercise
- Respect dual visual mode (CYBER / STEVE / PILOT)

**Acceptance:**
- Complete a set that exceeds the range goal → weight increments → visible indicator confirms the new weight and reason
- The increment event is traceable in the log/archive
- No silent changes to working weight

---

## 5. Strength Level Progress Percentage on the Six Pillars

**Context:** The OPS_LOG strength board already has six pillars — squat, hinge, bench, press, row, pull — each with beginner / intermediate / advanced level thresholds and the user's current rating. Section 1's body-weight fix feeds directly into the pull pillar's rating here.

**Goal:** Show the user what percentage of the way they are from their current level to the next one, and what weight that next level requires.

**Display options (pick one or combine):**
- A progress bar or ring under each pillar showing percent to next level
- Tap-to-reveal tooltip on a pillar showing: current rating, next level name, the weight required to reach it, and percent complete
- A compact secondary line of text under the pillar rating (e.g., "62% to Advanced — 315 required")

**Requirements:**
- Use the existing level thresholds already defined on the strength board; do not invent new ones
- Percent = (current rating − current level threshold) / (next level threshold − current level threshold), clamped 0–100
- For the pull pillar, the rating must reflect the body-weight-corrected total load (ties to section 1)
- Include a settings toggle to show or hide the percentage display
- Dual visual mode (CYBER / STEVE / PILOT) respected
- No new wing; hosted inside the existing strength board surface

**Implementation note:** StrengthPillarRow in CodexViewModel already has progressToNextTier and nextTierName fields — verify CodexScreen renders them before building new computation.

**Acceptance:**
- Each pillar shows percent to next level and the target weight for that level
- Toggle in settings can hide the display entirely
- Pull pillar percent is accurate only after the body-weight fix from section 1 lands
- Works whether the user is at beginner, intermediate, or advanced

---

## 6. Repo Searchability & Token Efficiency

**Problem:** Recursive tree dumps of the full repo consume hundreds of thousands of tokens before locating a single file. Database schema JSONs (150KB+ each, 17 versions) and IDE files add massive noise.

**Done:**
- Added CODEMAP.md at repo root — one-page index of packages, workout rules, Codex UI, data spine, and design docs

**Ongoing / to mature:**
- Keep CODEMAP.md updated whenever a new top-level package or major feature module is added
- Evaluate gitignoring or relocating core/data/schemas/** auto-generated Room schema dumps
- Continue treating *.md design docs as the primary intent index; keep them current with code changes
- Consider a scripts/ or tools/ folder for any generated artifacts that don't need to live in source

**Acceptance:**
- A new agent can locate the workout rules, Codex UI, and data layer from CODEMAP.md alone without recursive tree exploration
- Schema noise no longer dominates search results
