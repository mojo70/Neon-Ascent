# Neon Ascent — Glucose Field Validation

**Status:** Lock  
**Depends on:** All prior Glucose packs (Data Layer through Multiple Share Accounts)  
**Goal:** Produce a practical real-device checklist and any small fixes required so the follower is trustworthy overnight and in daily use.  
**Date:** 2026-12-23

---

## Scope

This is a validation and hardening-verification pack, not a new feature.

- Real-device test checklist covering Doze, process death, reboot, multi-account, subject separation, Nightscout fallback, Neural Brief clause, and DECK/Codex surfaces.
- Fix only defects that the checklist surfaces.
- No new product scope.
- Dual visual modes verified on device.
- Document results (pass/fail + notes) in a short section of this file or a companion note after testing.

## Checklist

### Background & Reliability
- [ ] Follower continues after screen off / Doze
- [ ] Exact alarm still fires after several hours
- [ ] Process death → service restarts and resumes polling
- [ ] Reboot → follower restarts when preference is enabled
- [ ] Battery optimization exemption requested and respected
- [ ] One account’s network failure does not stop other accounts

### Alarms & Notifications
- [ ] Urgent low produces high-priority / full-screen intent when appropriate
- [ ] Snooze from notification works
- [ ] Alarm clears when condition clears
- [ ] Test alarm works with no live data
- [ ] No duplicate ongoing notifications

### Data & Subjects
- [ ] SELF and named OTHER stay strictly separated on DECK, Codex, and Neural Brief
- [ ] Switching subjects on DECK shows only that subject’s reading
- [ ] Codex chart never overlays two subjects
- [ ] Nightscout fallback engages only after Share failure or staleness, per account
- [ ] Stale / no-data state is visible and does not false-alarm indefinitely

### Surfaces
- [ ] DECK glucose section shows correct value, trend, age, color, and subject label
- [ ] Neural Brief clause appears only on real triggers and never mixes subjects
- [ ] Settings account list add/edit/remove works
- [ ] Dual visual modes (CYBER / STEVE / PILOT) remain readable

### Backup
- [ ] Account list + subject names survive a backup/restore round-trip (credentials behavior as previously documented)

## Out of Scope

- New features
- Treatment logging
- Official Dexcom API migration
- Automated UI test suite (manual checklist is sufficient for this pack)

## Deliverable

After running the checklist on a real device, note pass/fail for each item and any fixes applied. Update this file or add a short results section.

---

**Next:** Glucose Field Validation Gemini Prompt Pack (local only)
