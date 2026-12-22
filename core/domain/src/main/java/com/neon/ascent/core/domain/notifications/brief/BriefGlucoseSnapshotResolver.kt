package com.neon.ascent.core.domain.notifications.brief

import com.neon.ascent.core.domain.alarm.AlarmEngine
import com.neon.ascent.core.domain.alarm.AlarmRule
import com.neon.ascent.core.domain.alarm.AlarmState
import com.neon.ascent.core.domain.glucose.GlucoseReading
import com.neon.ascent.core.domain.glucose.GlucoseRepository
import com.neon.ascent.core.domain.glucose.GlucoseSubject
import com.neon.ascent.core.domain.notifications.models.BriefGlucoseClause
import kotlinx.coroutines.flow.first

/**
 * Shared snapshot assembler used by both `BriefFactsBuilder` (AM/PM Neural Brief pipeline)
 * and DECK `DashboardViewModel` so subject isolation, follower expectation, and alarm-state
 * evaluation (including optional snooze awareness) stay 100% identical across card and shade.
 */
object BriefGlucoseSnapshotResolver {

    suspend fun resolveFromRepository(
        glucoseRepository: GlucoseRepository,
        followerEnabled: Boolean,
        alarmRule: AlarmRule,
        activeAlarmState: AlarmState = AlarmState.Idle,
        nowMillis: Long = System.currentTimeMillis(),
    ): BriefGlucoseClause? {
        val subjects = glucoseRepository.observeSubjects().first()
        if (subjects.isEmpty()) return null
        val activeSubject = glucoseRepository.observeActiveSubject().first()
        val pairs = subjects.map { subject ->
            subject to glucoseRepository.observeLatestForSubject(subject.id).first()
        }
        return resolveFromPairs(
            subjectReadings = pairs,
            activeSubject = activeSubject,
            followerEnabled = followerEnabled,
            alarmRule = alarmRule,
            activeAlarmState = activeAlarmState,
            nowMillis = nowMillis,
        )
    }

    fun resolveFromPairs(
        subjectReadings: List<Pair<GlucoseSubject, GlucoseReading?>>,
        activeSubject: GlucoseSubject,
        followerEnabled: Boolean,
        alarmRule: AlarmRule,
        activeAlarmState: AlarmState = AlarmState.Idle,
        nowMillis: Long = System.currentTimeMillis(),
    ): BriefGlucoseClause? {
        if (subjectReadings.isEmpty()) return null
        val alarmEngine = AlarmEngine()
        val snapshots = subjectReadings.map { (subject, latest) ->
            val isFollowerExpected = followerEnabled && subject.id == activeSubject.id
            val hasActiveAlarm = isFollowerExpected &&
                alarmRule.enabled &&
                alarmEngine.evaluate(
                    latest = latest,
                    rule = alarmRule,
                    currentState = activeAlarmState,
                    now = nowMillis,
                ).state is AlarmState.Active
            GlucoseSubjectSnapshot(
                subject = subject,
                latestReading = latest,
                isFollowerExpected = isFollowerExpected,
                hasActiveAlarm = hasActiveAlarm,
            )
        }
        return GlucoseClauseResolver.resolve(
            snapshots = snapshots,
            rule = alarmRule,
            nowMillis = nowMillis,
        )
    }
}
