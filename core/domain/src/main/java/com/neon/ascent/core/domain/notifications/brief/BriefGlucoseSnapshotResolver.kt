package com.neon.ascent.core.domain.notifications.brief

import com.neon.ascent.core.domain.alarm.AlarmEngine
import com.neon.ascent.core.domain.alarm.AlarmRule
import com.neon.ascent.core.domain.alarm.AlarmState
import com.neon.ascent.core.domain.glucose.GlucoseAccount
import com.neon.ascent.core.domain.glucose.GlucoseAccountRepository
import com.neon.ascent.core.domain.glucose.GlucoseReading
import com.neon.ascent.core.domain.glucose.GlucoseRepository
import com.neon.ascent.core.domain.glucose.GlucoseSubject
import com.neon.ascent.core.domain.notifications.models.BriefGlucoseClause
import kotlinx.coroutines.flow.first

/**
 * Shared snapshot assembler used by both `BriefFactsBuilder` (AM/PM Neural Brief pipeline)
 * and DECK `DashboardViewModel` so subject isolation, follower expectation, per-account
 * alarm thresholds, and alarm-state evaluation stay 100% identical across card and shade.
 */
object BriefGlucoseSnapshotResolver {

    suspend fun resolveFromRepository(
        glucoseRepository: GlucoseRepository,
        followerEnabled: Boolean,
        alarmRule: AlarmRule,
        activeAlarmState: AlarmState = AlarmState.Idle,
        nowMillis: Long = System.currentTimeMillis(),
        accountRepository: GlucoseAccountRepository? = null,
        snoozedAlarmsBySubjectId: Map<String, AlarmState.Snoozed> = emptyMap(),
    ): BriefGlucoseClause? {
        val accounts = accountRepository?.getAccounts().orEmpty()
        val observedSubjects = glucoseRepository.observeSubjects().first()
        val subjects = mergeSubjects(accounts = accounts, observedSubjects = observedSubjects)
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
            accounts = accounts,
            snoozedAlarmsBySubjectId = snoozedAlarmsBySubjectId,
        )
    }

    fun resolveFromPairs(
        subjectReadings: List<Pair<GlucoseSubject, GlucoseReading?>>,
        activeSubject: GlucoseSubject,
        followerEnabled: Boolean,
        alarmRule: AlarmRule,
        activeAlarmState: AlarmState = AlarmState.Idle,
        nowMillis: Long = System.currentTimeMillis(),
        accounts: List<GlucoseAccount> = emptyList(),
        snoozedAlarmsBySubjectId: Map<String, AlarmState.Snoozed> = emptyMap(),
    ): BriefGlucoseClause? {
        if (subjectReadings.isEmpty() && accounts.isEmpty()) return null

        val accountsBySubjectId = accounts.associateBy { it.subjectId }
        val readingsBySubjectId = LinkedHashMap<String, Pair<GlucoseSubject, GlucoseReading?>>()
        subjectReadings.forEach { (subject, latest) ->
            readingsBySubjectId[subject.id] = subject to latest
        }
        accounts.sortedWith(GlucoseAccount.Comparator).forEach { account ->
            val accountSubject = account.toGlucoseSubject()
            val existingReading = readingsBySubjectId[accountSubject.id]?.second
            readingsBySubjectId[accountSubject.id] = accountSubject to existingReading
        }

        val hasAccounts = accounts.isNotEmpty()
        val alarmEngine = AlarmEngine()
        val snapshots = readingsBySubjectId.values.map { (subject, latest) ->
            val account = accountsBySubjectId[subject.id]
            val effectiveRule = account?.thresholds ?: alarmRule
            val isFollowerExpected = if (hasAccounts) {
                followerEnabled && (account?.enabled == true)
            } else {
                followerEnabled && subject.id == activeSubject.id
            }
            val persistedSnooze = snoozedAlarmsBySubjectId[subject.id]
                ?.takeIf { it.until > nowMillis }
            val currentStateForSubject = persistedSnooze ?: if (subject.id == activeSubject.id) {
                activeAlarmState
            } else {
                AlarmState.Idle
            }
            val hasActiveAlarm = isFollowerExpected &&
                effectiveRule.enabled &&
                alarmEngine.evaluate(
                    latest = latest,
                    rule = effectiveRule,
                    currentState = currentStateForSubject,
                    now = nowMillis,
                ).state is AlarmState.Active
            GlucoseSubjectSnapshot(
                subject = subject,
                latestReading = latest,
                isFollowerExpected = isFollowerExpected,
                hasActiveAlarm = hasActiveAlarm,
                rule = effectiveRule,
            )
        }
        return GlucoseClauseResolver.resolve(
            snapshots = snapshots,
            rule = alarmRule,
            nowMillis = nowMillis,
        )
    }

    private fun mergeSubjects(
        accounts: List<GlucoseAccount>,
        observedSubjects: List<GlucoseSubject>,
    ): List<GlucoseSubject> {
        val byId = LinkedHashMap<String, GlucoseSubject>()
        observedSubjects.forEach { byId[it.id] = it }
        accounts.sortedWith(GlucoseAccount.Comparator).forEach { account ->
            val subject = account.toGlucoseSubject()
            byId[subject.id] = subject
        }
        return byId.values.sortedWith(GlucoseSubject.Comparator)
    }
}
