package com.neon.ascent.follower

import com.neon.ascent.core.domain.alarm.AlarmEngine
import com.neon.ascent.core.domain.alarm.AlarmReason
import com.neon.ascent.core.domain.alarm.AlarmState
import com.neon.ascent.core.domain.glucose.GlucoseAccount
import com.neon.ascent.core.domain.glucose.GlucoseReading
import com.neon.ascent.core.domain.glucose.GlucoseRefreshResult
import java.time.ZoneId

/**
 * Snapshot of a single enabled [GlucoseAccount] fed into [MultiAccountFollowerCoordinator].
 */
internal data class AccountEvaluationInput(
    val account: GlucoseAccount,
    val reading: GlucoseReading?,
    val lastSuccessfulPollMillis: Long?,
    val pollResult: GlucoseRefreshResult?,
)

/**
 * Per-account alarm notification action targeting that account's isolated [notificationId].
 */
internal data class AccountAlarmAction(
    val accountId: String,
    val notificationId: Int,
    val action: AlarmNotificationAction,
)

/**
 * Combined foreground status update and isolated per-account alarm actions produced by
 * [MultiAccountFollowerCoordinator].
 */
internal data class MultiAccountNotificationPlan(
    val statusUpdate: StatusNotificationSpec,
    val alarmActions: List<AccountAlarmAction>,
    val cancelledNotificationIds: Set<Int> = emptySet(),
)

/**
 * Manages independent [FollowerNotificationCoordinator] instances (and therefore independent
 * [AlarmEngine] states, thresholds, debounce windows, snooze timers, and alarm notification IDs)
 * for every enabled [GlucoseAccount].
 *
 * Guarantees:
 * - Existing [AlarmEngine] rules are reused verbatim per account.
 * - Readings, alarm transitions, snoozes, and poll failures never leak across accounts/subjects.
 * - The single ongoing foreground status notification ([FollowerService.STATUS_NOTIFICATION_ID])
 *   tracks the primary enabled subject (preferring `SELF`) without mixing readings across subjects.
 */
internal class MultiAccountFollowerCoordinator(
    private val alarmEngine: AlarmEngine = AlarmEngine(),
    private val zoneId: ZoneId = ZoneId.systemDefault(),
) {
    private val coordinators = LinkedHashMap<String, FollowerNotificationCoordinator>()
    private val notificationIds = LinkedHashMap<String, Int>()
    private var nextOtherSlot = 0

    /**
     * Seeds per-account coordinators from persisted [AlarmState.Snoozed] entries keyed by subject ID
     * after process death or service restart, preserving strict per-account isolation.
     */
    fun restoreSnoozedStates(
        accounts: List<GlucoseAccount>,
        snoozedBySubjectId: Map<String, AlarmState.Snoozed>,
        now: Long,
    ) {
        if (snoozedBySubjectId.isEmpty()) return
        accounts
            .filter { it.enabled }
            .forEach { account ->
                val snoozed = snoozedBySubjectId[account.subjectId] ?: return@forEach
                if (snoozed.until <= now) return@forEach
                val coordinator = coordinators.getOrPut(account.id) {
                    FollowerNotificationCoordinator(alarmEngine = alarmEngine, zoneId = zoneId)
                }
                resolveNotificationId(account)
                coordinator.restoreSnoozedState(snoozed = snoozed, now = now)
            }
    }

    /** Evaluates every enabled account independently and returns isolated alarm actions. */
    fun evaluateAll(
        inputs: List<AccountEvaluationInput>,
        now: Long,
        urgentLowChannelId: String = GlucoseNotificationChannels.CHANNEL_GLUCOSE_ALARM,
        standardAlarmChannelId: String = GlucoseNotificationChannels.CHANNEL_GLUCOSE_ALARM_STANDARD,
    ): MultiAccountNotificationPlan {
        val enabledInputs = inputs
            .filter { it.account.enabled }
            .sortedWith(compareBy(GlucoseAccount.Comparator) { it.account })
        val activeIds = enabledInputs.mapTo(HashSet()) { it.account.id }

        val cancelledIds = LinkedHashSet<Int>()
        val removedAccountIds = coordinators.keys.filter { it !in activeIds }
        for (removedId in removedAccountIds) {
            coordinators.remove(removedId)
            notificationIds.remove(removedId)?.let { cancelledIds.add(it) }
        }

        if (enabledInputs.isEmpty()) {
            return MultiAccountNotificationPlan(
                statusUpdate = StatusNotificationSpec(
                    notificationId = FollowerService.STATUS_NOTIFICATION_ID,
                    channelId = GlucoseNotificationChannels.CHANNEL_GLUCOSE_STATUS,
                    title = "Glucose Follower",
                    contentText = "No active accounts enabled",
                    readingTimestampMillis = null,
                ),
                alarmActions = emptyList(),
                cancelledNotificationIds = cancelledIds,
            )
        }

        val perAccountPlans = LinkedHashMap<String, FollowerNotificationPlan>(enabledInputs.size)
        val alarmActions = ArrayList<AccountAlarmAction>(enabledInputs.size)

        for (input in enabledInputs) {
            val account = input.account
            val coordinator = coordinators.getOrPut(account.id) {
                FollowerNotificationCoordinator(alarmEngine = alarmEngine, zoneId = zoneId)
            }
            val alarmNotificationId = resolveNotificationId(account)
            val subjectLabel = if (account.isSelf) null else account.resolvedDisplayName

            val plan = coordinator.evaluate(
                reading = input.reading,
                rule = account.thresholds,
                now = now,
                lastSuccessfulPollMillis = input.lastSuccessfulPollMillis,
                pollResult = input.pollResult,
                urgentLowChannelId = urgentLowChannelId,
                standardAlarmChannelId = standardAlarmChannelId,
                subjectLabel = subjectLabel,
                alarmNotificationId = alarmNotificationId,
                accountId = account.id,
            )
            perAccountPlans[account.id] = plan
            alarmActions.add(
                AccountAlarmAction(
                    accountId = account.id,
                    notificationId = alarmNotificationId,
                    action = plan.alarmAction,
                )
            )
        }

        val primaryAccount = GlucoseAccount.selectPrimary(enabledInputs.map { it.account })
        val statusUpdate = primaryAccount?.let { perAccountPlans[it.id]?.statusUpdate }
            ?: perAccountPlans.values.first().statusUpdate

        return MultiAccountNotificationPlan(
            statusUpdate = statusUpdate,
            alarmActions = alarmActions,
            cancelledNotificationIds = cancelledIds,
        )
    }

    /**
     * Snoozes either the specifically targeted [accountId] or, if omitted, the best matching
     * actively alarming account (preferring [reasonOverride]), leaving every other account's
     * alarm state untouched.
     */
    fun snooze(
        accountId: String?,
        reasonOverride: AlarmReason?,
        snoozeMinutes: Int,
        now: Long,
        isTestAlarm: Boolean,
        inputs: List<AccountEvaluationInput>,
    ): MultiAccountNotificationPlan {
        val enabledInputs = inputs
            .filter { it.account.enabled }
            .sortedWith(compareBy(GlucoseAccount.Comparator) { it.account })
        val inputById = enabledInputs.associateBy { it.account.id }

        if (isTestAlarm) {
            return MultiAccountNotificationPlan(
                statusUpdate = buildPrimaryStatusSpec(enabledInputs),
                alarmActions = emptyList(),
                cancelledNotificationIds = setOf(FollowerService.TEST_ALARM_NOTIFICATION_ID),
            )
        }

        val targetId = resolveSnoozeTargetAccountId(
            requestedAccountId = accountId,
            reasonOverride = reasonOverride,
            enabledInputs = enabledInputs,
        )

        val alarmActions = mutableListOf<AccountAlarmAction>()
        if (targetId != null) {
            val targetInput = inputById[targetId]
            val targetCoordinator = coordinators[targetId]
            val targetNotificationId = targetInput?.let { resolveNotificationId(it.account) }
                ?: notificationIds[targetId]
                ?: FollowerService.ALARM_NOTIFICATION_ID

            if (targetCoordinator != null) {
                targetCoordinator.snooze(
                    reasonOverride = reasonOverride,
                    snoozeMinutes = snoozeMinutes,
                    now = now,
                    isTestAlarm = false,
                    reading = targetInput?.reading,
                    lastSuccessfulPollMillis = targetInput?.lastSuccessfulPollMillis,
                    subjectLabel = targetInput?.account?.let { if (it.isSelf) null else it.resolvedDisplayName },
                )
            }
            alarmActions.add(
                AccountAlarmAction(
                    accountId = targetId,
                    notificationId = targetNotificationId,
                    action = AlarmNotificationAction.Cancel,
                )
            )
        }

        return MultiAccountNotificationPlan(
            statusUpdate = buildPrimaryStatusSpec(enabledInputs),
            alarmActions = alarmActions,
        )
    }

    /** Returns the isolated [AlarmState] for [accountId], or `null` if untracked. */
    fun alarmStateFor(accountId: String): AlarmState? = coordinators[accountId]?.currentState

    /** Returns the assigned alarm notification ID for [accountId], or `null` if untracked. */
    fun notificationIdFor(accountId: String): Int? = notificationIds[accountId]

    /** Returns all currently tracked per-account alarm notification IDs for clean teardown. */
    fun allTrackedNotificationIds(): Set<Int> =
        notificationIds.values.toSet() +
            FollowerService.ALARM_NOTIFICATION_ID +
            FollowerService.TEST_ALARM_NOTIFICATION_ID

    /** Clears all tracked per-account state on service stop. */
    fun reset() {
        coordinators.clear()
        notificationIds.clear()
        nextOtherSlot = 0
    }

    private fun resolveNotificationId(account: GlucoseAccount): Int {
        if (account.isSelf) {
            notificationIds[account.id] = FollowerService.ALARM_NOTIFICATION_ID
            return FollowerService.ALARM_NOTIFICATION_ID
        }
        val existing = notificationIds[account.id]
        if (existing != null &&
            existing != FollowerService.ALARM_NOTIFICATION_ID &&
            existing != FollowerService.TEST_ALARM_NOTIFICATION_ID
        ) {
            return existing
        }
        val used = notificationIds.values.toSet()
        var candidate = FollowerService.OTHER_ALARM_NOTIFICATION_ID_BASE + nextOtherSlot
        while (candidate in used ||
            candidate == FollowerService.STATUS_NOTIFICATION_ID ||
            candidate == FollowerService.ALARM_NOTIFICATION_ID ||
            candidate == FollowerService.TEST_ALARM_NOTIFICATION_ID
        ) {
            nextOtherSlot++
            candidate = FollowerService.OTHER_ALARM_NOTIFICATION_ID_BASE + nextOtherSlot
        }
        nextOtherSlot++
        notificationIds[account.id] = candidate
        return candidate
    }

    private fun resolveSnoozeTargetAccountId(
        requestedAccountId: String?,
        reasonOverride: AlarmReason?,
        enabledInputs: List<AccountEvaluationInput>,
    ): String? {
        val cleanRequested = requestedAccountId?.trim()?.takeIf { it.isNotBlank() }
        if (cleanRequested != null && cleanRequested in coordinators) {
            return cleanRequested
        }
        if (reasonOverride != null) {
            coordinators.entries.firstOrNull { (_, coordinator) ->
                (coordinator.currentState as? AlarmState.Active)?.reason == reasonOverride
            }?.let { return it.key }
        }
        coordinators.entries.firstOrNull { (_, coordinator) ->
            coordinator.currentState is AlarmState.Active
        }?.let { return it.key }
        return GlucoseAccount.selectPrimary(enabledInputs.map { it.account })?.id
            ?: coordinators.keys.firstOrNull()
    }

    private fun buildPrimaryStatusSpec(
        enabledInputs: List<AccountEvaluationInput>,
    ): StatusNotificationSpec {
        val primaryAccount = GlucoseAccount.selectPrimary(enabledInputs.map { it.account })
        val primaryInput = primaryAccount?.let { primary ->
            enabledInputs.firstOrNull { it.account.id == primary.id }
        } ?: enabledInputs.firstOrNull()

        if (primaryInput == null) {
            return StatusNotificationSpec(
                notificationId = FollowerService.STATUS_NOTIFICATION_ID,
                channelId = GlucoseNotificationChannels.CHANNEL_GLUCOSE_STATUS,
                title = "Glucose Follower",
                contentText = "No active accounts enabled",
                readingTimestampMillis = null,
            )
        }

        val coordinator = coordinators[primaryInput.account.id]
            ?: FollowerNotificationCoordinator(alarmEngine = alarmEngine, zoneId = zoneId)
        val subjectLabel = if (primaryInput.account.isSelf) {
            null
        } else {
            primaryInput.account.resolvedDisplayName
        }
        return coordinator.buildStatusSpec(
            reading = primaryInput.reading,
            lastSuccessfulPollMillis = primaryInput.lastSuccessfulPollMillis,
            subjectLabel = subjectLabel,
        )
    }
}
