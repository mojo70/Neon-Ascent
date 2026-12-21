package com.neon.ascent.follower

import android.app.Notification
import android.app.NotificationChannel
import android.app.NotificationManager
import android.content.Context
import android.media.AudioAttributes
import android.media.RingtoneManager
import dagger.hilt.android.qualifiers.ApplicationContext
import javax.inject.Inject
import javax.inject.Singleton

/**
 * Registers notification channels required by the Dexcom follower service and alarm engine.
 *
 * Call [createChannels] early on app startup so channels exist before any foreground service
 * or critical alarm notification is posted.
 */
@Singleton
class GlucoseNotificationChannels @Inject constructor(
    @param:ApplicationContext private val context: Context,
) {

    /**
     * Idempotently creates the `glucose_status` and `glucose_alarm` notification channels.
     */
    fun createChannels() {
        val notificationManager =
            context.getSystemService(Context.NOTIFICATION_SERVICE) as? NotificationManager ?: return

        val statusChannel = NotificationChannel(
            CHANNEL_GLUCOSE_STATUS,
            "Glucose Status",
            NotificationManager.IMPORTANCE_LOW,
        ).apply {
            description = "Ongoing blood glucose reading and trend status."
            setShowBadge(false)
            lockscreenVisibility = Notification.VISIBILITY_PUBLIC
        }

        val alarmSound = RingtoneManager.getDefaultUri(RingtoneManager.TYPE_ALARM)
            ?: RingtoneManager.getDefaultUri(RingtoneManager.TYPE_NOTIFICATION)
        val alarmAudioAttributes = AudioAttributes.Builder()
            .setUsage(AudioAttributes.USAGE_ALARM)
            .setContentType(AudioAttributes.CONTENT_TYPE_SONIFICATION)
            .build()

        val alarmChannel = NotificationChannel(
            CHANNEL_GLUCOSE_ALARM,
            "Glucose Critical Alarms",
            NotificationManager.IMPORTANCE_HIGH,
        ).apply {
            description = "Critical high, low, urgent low, and no-data glucose alerts."
            enableVibration(true)
            vibrationPattern = ALARM_VIBRATION_PATTERN
            enableLights(true)
            setSound(alarmSound, alarmAudioAttributes)
            setBypassDnd(true)
            lockscreenVisibility = Notification.VISIBILITY_PUBLIC
        }

        notificationManager.createNotificationChannels(listOf(statusChannel, alarmChannel))
    }

    companion object {
        const val CHANNEL_GLUCOSE_STATUS = "glucose_status"
        const val CHANNEL_GLUCOSE_ALARM = "glucose_alarm"

        private val ALARM_VIBRATION_PATTERN = longArrayOf(0L, 400L, 200L, 400L, 200L, 600L)
    }
}
