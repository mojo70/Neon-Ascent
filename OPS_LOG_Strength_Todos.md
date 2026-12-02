# Neon Ascent To-Dos — OPS_LOG Strength Notes

**Captured:** December 2, 2026
**Source:** Voice session with Ara

---

## 1. Fix Pull Rating to Include Body Weight

**Problem:** The pull rating in the Codex OPS_LOG / neural archive is inaccurate. It only factors in the added weight (e.g., plates on a weighted pull-up belt) and ignores body weight. For bodyweight-relative movements like weighted pull-ups and chin-ups, the true load is body weight plus added weight.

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
