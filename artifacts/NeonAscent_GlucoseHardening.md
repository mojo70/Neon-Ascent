# Neon Ascent — Glucose Hardening

**Status:** Lock  
**Depends on:** Data Layer + AlarmEngine + FollowerService + Glucose UI  
**Goal:** Make the follower survive real-world Android conditions (Doze, battery optimization, process death, reboot, network blips)  
**Date:** 2026-12-21

---

## Scope

Hardening focuses on reliability edge cases that the previous packs intentionally left for later.

## Hardening Checklist

### Background Survival
- [ ] Service restarts after process death
- [ ] Exact alarm continues after Doze
- [ ] Boot receiver reliably restarts follower when preference is true
- [ ] Battery optimization exemption is requested and re-checked

### Notification Reliability
- [ ] High-priority channel actually breaks through Doze
- [ ] Full-screen intent works when screen is off (urgent low)
- [ ] Ongoing notification updates without creating duplicates
- [ ] Snooze action works from the notification shade
- [ ] Alarm cancels cleanly when condition clears

### Data Resilience
- [ ] Session expiry triggers automatic re-auth (once)
- [ ] Temporary network failure does not kill the service
- [ ] Stale reading correctly triggers NO_DATA after timeout
- [ ] Clock changes / timezone do not break timestamps

### User Experience
- [ ] Clear error state when credentials are missing or invalid
- [ ] “Last successful poll” visible in UI
- [ ] Stopping the follower cleanly cancels alarms and notifications
- [ ] Test alarm button works even when no live data

### Observability (debug only)
- [ ] Optional debug log of poll success/failure and alarm decisions (no credentials)
- [ ] Easy way to force a poll from the UI for testing

## Out of Scope

- Nightscout fallback
- Multiple followers
- Treatment entry
- Advanced predictive alarms

---

**Next:** Hardening Gemini Prompt Pack (local only)
