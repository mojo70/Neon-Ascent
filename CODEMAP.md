# Neon Ascent — Code Map

**Purpose:** Quick index so agents and humans can locate code without recursive tree dumps.
**Updated:** December 2, 2026

---

## Top-level layout

| Path | What lives here |
|---|---|
| `app/` | Android app module, Gradle config, ProGuard |
| `core/common/` | Shared UI: Neon theme, colors, haptics, effects, time utils |
| `core/data/` | Room database, DAOs, DataStores, repository impls, **schemas/** (auto-generated, noisy) |
| `core/domain/` | Pure domain logic: workout engines, rules, labs, health, goals, character, chronicle, backup models |
| `core/ai-litert/` | On-device Gemma/LiteRT AI core |
| `feature/codex/` | OPS_LOG, Vitals, Stack, Chronicle wings — main dashboard UI + ViewModel |
| `feature/goals/` | Ascension directives, missions, tasks, Neural Mentor, protocol library |
| `feature/dashboard/` | Self Map intake wizard |
| `feature/biohacking/` | Biohacking feature module stub |
| `feature/character-creation/` | Character creation flow |
| `model/` | Shared data classes like StrengthBenchmark |
| `*.md` | Design docs — treat as the source of truth for intent |

---

## Workout domain (the training brain)

`core/domain/src/main/java/com/neon/ascent/core/domain/workout/`

| Path | Role |
|---|---|
| `models/WorkoutModels.kt` | WorkoutSession, Exercise, ExerciseFamily, ProtocolDayType, SetType, MovementType, Implement, Stance, ProtocolCycle, ExerciseMax |
| `protocol/*Engine.kt` | One engine per protocol: CyberCrapp, DUP, 5/3/1, HST, Starting Strength, Westside, General |
| `protocol/ProtocolEngine.kt` | Shared engine contract |
| `rules/ProgressionCalculator.kt` | Next-weight math (fixed increment or %) |
| `rules/AccomplishmentEngine.kt` | Epley 1RM, heaviest weight, best cluster, session volume PRs |
| `rules/CyberCrappRules.kt` | Cluster/rest-pause rules |
| `rules/WorkoutRotationResolver.kt` | A/B/C day rotation + variant alternation |
| `rules/ExerciseRanking.kt` | Arsenal substitute ranking |
| `rules/RecoveryEngine.kt` | Recovery score from biometrics |
| `rules/SoftDeloadAdvisor.kt` | Deload recommendations |
| `rules/WarmupCalculator.kt` | Warmup set prescription |
| `rules/MacroCalculator.kt` | Nutrition macros |

## Codex UI (OPS_LOG surface)

`feature/codex/src/main/java/com/neon/ascent/feature/codex/ui/`

| File | Role |
|---|---|
| `CodexScreen.kt` | Main Codex UI — wings, strength board, session lists (~200KB, large) |
| `CodexViewModel.kt` | State: StrengthBoardState, StallItem, ExerciseDossier, PRs, vitals, stack panels |
| `SessionDetailSheet.kt` | Per-session drill-down |
| `ProtocolArchivePanel.kt` | Protocol dossiers |
| `DietArchivePanel.kt` / `SupplementArchivePanel.kt` | Stack sub-panels |
| `SelfMapWing.kt` | Self Map profile surface |

## Data spine

- Room DB: `core/data/.../NeonAscentDatabase.kt` — schemas 56–75 are versioned migrations, auto-generated JSON
- Key entities inferred from DAOs: WorkoutSession, WorkoutLog, SetLog, ExerciseAccomplishments, DailyVitalRollup, BodySample
- DataStores: HealthPreferences (codex period/wing), BiohackingProtocol preferences

## Design docs (read these first)

| Doc | Covers |
|---|---|
| `CyberCrapp.md` | Cluster protocol contract |
| `Arsenal.md` | Exercise catalog / slot-family-implement model |
| `CCProgram.md` | Program structure |
| `SoftDeload.md` | Deload logic |
| `HistoricalWorkoutDetail.md` | Session detail UX |
| `OPS_LOG_Strength_Todos.md` | Active strength-board to-do list |
| `ROADMAP.md` | Overall product direction |
| `Architecture.MD` | System architecture |

## Noise to avoid

- `core/data/schemas/**` — auto-generated Room schema dumps, 150KB+ each
- `.idea/**` — IDE files
- `.artifacts/**` — old implementation plans
- Any `*GeminiPrompts.md` — prompt drafts, not runtime code
