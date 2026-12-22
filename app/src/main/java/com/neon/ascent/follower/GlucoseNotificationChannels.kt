package com.neon.ascent.follower

import android.app.Notification
import android.app.NotificationChannel
import android.app.NotificationManager
import android.content.Context
import android.media.AudioAttributes
import android.media.RingtoneManager
import android.util.Log
import dagger.hilt.android.qualifiers.ApplicationContext
import javax.inject.Inject
import javax.inject.Singleton

internal data class ChannelRegistrationSpec(
    val id: String,
    val name: String,
    val importance: Int,
    val description: String,
    val silent: Boolean,
    val bypassDnd: Boolean,
)

internal interface NotificationChannelRegistry {
    fun getChannelImportance(channelId: String): Int?
    fun registerChannel(spec: ChannelRegistrationSpec)
}

/**
 * Registers and verifies notification channels required by [FollowerService] and the alarm engine.
 *
 * Call [createChannels] early on app startup so channels exist before any foreground service
 * or critical alarm notification is posted. Existing channels are never overwritten so channel
 * importance and user sound customizations are preserved.
 */
@Singleton
class GlucoseNotificationChannels internal constructor(
    private val registry: NotificationChannelRegistry,
    private val onLowImportanceWarning: (String) -> Unit = { msg ->
        runCatching { Log.w(TAG, msg) }
    },
) {

    @Inject
    constructor(
        @ApplicationContext context: Context,
    ) : this(
        registry = AndroidNotificationChannelRegistry(context),
    )

    /**
     * Idempotently ensures the `glucose_status` (`IMPORTANCE_LOW`) and `glucose_alarm`
     * (`IMPORTANCE_HIGH`) notification channels exist without overriding existing channel configs.
     */
    fun createChannels() {
        if (registry.getChannelImportance(CHANNEL_GLUCOSE_STATUS) == null) {
            registry.registerChannel(statusChannelSpec())
        }

        val existingAlarmImportance = registry.getChannelImportance(CHANNEL_GLUCOSE_ALARM)
        if (existingAlarmImportance == null) {
            registry.registerChannel(alarmChannelSpec())
        } else if (existingAlarmImportance < ALARM_CHANNEL_IMPORTANCE) {
            onLowImportanceWarning(
                "Notification channel '$CHANNEL_GLUCOSE_ALARM' importance is $existingAlarmImportance " +
                    "(expected >= $ALARM_CHANNEL_IMPORTANCE); user may have muted critical glucose alarms",
            )
        }
    }

    /**
     * Returns `true` if the `glucose_alarm` channel exists and has at least [ALARM_CHANNEL_IMPORTANCE].
     */
    fun isAlarmChannelImportanceSufficient(): Boolean {
        val importance = registry.getChannelImportance(CHANNEL_GLUCOSE_ALARM) ?: return false
        return importance >= ALARM_CHANNEL_IMPORTANCE
    }

    private fun statusChannelSpec(): ChannelRegistrationSpec = ChannelRegistrationSpec(
        id = CHANNEL_GLUCOSE_STATUS,
        name = "Glucose Status",
        importance = STATUS_CHANNEL_IMPORTANCE,
        description = "Ongoing blood glucose reading and trend status.",
        silent = true,
        bypassDnd = false,
    )

    private fun alarmChannelSpec(): ChannelRegistrationSpec = ChannelRegistrationSpec(
        id = CHANNEL_GLUCOSE_ALARM,
        name = "Glucose Critical Alarms",
        importance = ALARM_CHANNEL_IMPORTANCE,
        description = "Critical high, low, urgent low, and no-data glucose alerts.",
        silent = false,
        bypassDnd = true,
    )

    private class AndroidNotificationChannelRegistry(
        private val context: Context,
    ) : NotificationChannelRegistry {
        private val notificationManager: NotificationManager?
            get() = context.getSystemService(Context.NOTIFICATION_SERVICE) as? NotificationManager

        override fun getChannelImportance(channelId: String): Int? =
            notificationManager?.getNotificationChannel(channelId)?.importance

        override fun registerChannel(spec: ChannelRegistrationSpec) {
            val manager = notificationManager ?: return
            val channel = NotificationChannel(spec.id, spec.name, spec.importance).apply {
                description = spec.description
                lockscreenVisibility = Notification.VISIBILITY_PUBLIC
                if (spec.silent) {
                    setShowBadge(false)
                    setSound(null, null)
                    enableVibration(false)
                    enableLights(false)
                } else {
                    val alarmSound = RingtoneManager.getDefaultUri(RingtoneManager.TYPE_ALARM)
                        ?: RingtoneManager.getDefaultUri(RingtoneManager.TYPE_NOTIFICATION)
                    val alarmAudioAttributes = AudioAttributes.Builder()
                        .setUsage(AudioAttributes.USAGE_ALARM)
                        .setContentType(AudioAttributes.CONTENT_TYPE_SONIFICATION)
                        .build()
                    enableVibration(true)
                    vibrationPattern = ALARM_VIBRATION_PATTERN
                    enableLights(true)
                    setSound(alarmSound, alarmAudioAttributes)
                    setBypassDnd(spec.bypassDnd)
                }
            }
            manager.createNotificationChannel(channel)
        }
    }

    companion object {
        private const val TAG = "GlucoseNotifChannels"

        const val CHANNEL_GLUCOSE_STATUS = "glucose_status"
        const val CHANNEL_GLUCOSE_ALARM = "glucose_alarm"

        const val STATUS_CHANNEL_IMPORTANCE = NotificationManager.IMPORTANCE_LOW
        const val ALARM_CHANNEL_IMPORTANCE = NotificationManager.IMPORTANCE_HIGH

        private val ALARM_VIBRATION_PATTERN = longArrayOf(0L, 400L, 200L, 400L, 200L, 600L)
    }
}
