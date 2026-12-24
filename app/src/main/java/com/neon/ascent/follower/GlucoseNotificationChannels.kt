package com.neon.ascent.follower

import android.app.Notification
import android.app.NotificationChannel
import android.app.NotificationManager
import android.content.Context
import android.content.Intent
import android.media.AudioAttributes
import android.media.RingtoneManager
import android.net.Uri
import android.provider.Settings
import android.util.Log
import com.neon.ascent.core.domain.glucose.GlucoseAlarmSounds
import dagger.hilt.android.qualifiers.ApplicationContext
import java.security.MessageDigest
import javax.inject.Inject
import javax.inject.Singleton

internal data class ChannelRegistrationSpec(
    val id: String,
    val name: String,
    val importance: Int,
    val description: String,
    val silent: Boolean,
    val bypassDnd: Boolean,
    val soundUri: String? = null,
    val isUrgentLow: Boolean = true,
)

internal interface NotificationChannelRegistry {
    fun getChannelImportance(channelId: String): Int?
    fun registerChannel(spec: ChannelRegistrationSpec)
    fun listChannelIds(): List<String> = emptyList()
    fun deleteChannel(channelId: String) {}
}

/**
 * Registers and verifies notification channels required by [FollowerService] and the alarm engine.
 *
 * Maintains three logical channels:
 * - `glucose_status` (`IMPORTANCE_LOW`, silent ongoing status)
 * - Urgent Low alarm channel (`glucose_alarm` for system default, or `glucose_alarm_u_<hash>`
 *   when the user picks a custom Urgent Low ringtone, since Android channel sounds are immutable
 *   once created)
 * - Standard alarm channel for High / Low / No-Data / Rapid trend alerts (`glucose_alarm_standard`
 *   for system default, or `glucose_alarm_s_<hash>` when customized)
 *
 * Existing channels are never overwritten so channel importance and user OS customizations are
 * preserved. Inactive dynamic custom channels are cleaned up when the user switches tones.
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
     * Idempotently ensures the status and default Urgent Low / Standard alarm channels exist
     * without overriding existing channel configs.
     */
    fun createChannels() {
        ensureAlarmChannels(GlucoseAlarmSounds())
    }

    /**
     * Ensures the status channel and the active Urgent Low + Standard alarm channels matching
     * [sounds] are registered, and deletes any stale inactive custom-sound channels.
     */
    fun ensureAlarmChannels(sounds: GlucoseAlarmSounds) {
        if (registry.getChannelImportance(CHANNEL_GLUCOSE_STATUS) == null) {
            registry.registerChannel(statusChannelSpec())
        }

        val urgentChannelId = channelIdForUrgentLow(sounds.urgentLowSoundUri)
        val existingUrgentImportance = registry.getChannelImportance(urgentChannelId)
        if (existingUrgentImportance == null) {
            registry.registerChannel(
                urgentLowChannelSpec(
                    channelId = urgentChannelId,
                    soundUri = sounds.urgentLowSoundUri,
                ),
            )
        } else if (existingUrgentImportance < ALARM_CHANNEL_IMPORTANCE) {
            onLowImportanceWarning(
                "Notification channel '$urgentChannelId' importance is $existingUrgentImportance " +
                    "(expected >= $ALARM_CHANNEL_IMPORTANCE); user may have muted critical glucose alarms",
            )
        }

        val standardChannelId = channelIdForStandardAlarm(sounds.standardAlarmSoundUri)
        val existingStandardImportance = registry.getChannelImportance(standardChannelId)
        if (existingStandardImportance == null) {
            registry.registerChannel(
                standardAlarmChannelSpec(
                    channelId = standardChannelId,
                    soundUri = sounds.standardAlarmSoundUri,
                ),
            )
        } else if (existingStandardImportance < ALARM_CHANNEL_IMPORTANCE) {
            onLowImportanceWarning(
                "Notification channel '$standardChannelId' importance is $existingStandardImportance " +
                    "(expected >= $ALARM_CHANNEL_IMPORTANCE); user may have muted glucose alerts",
            )
        }

        cleanupStaleCustomChannels(
            activeUrgentChannelId = urgentChannelId,
            activeStandardChannelId = standardChannelId,
        )
    }

    /**
     * Returns `true` if the specified alarm channel (defaults to [CHANNEL_GLUCOSE_ALARM]) exists
     * and has at least [ALARM_CHANNEL_IMPORTANCE].
     */
    fun isAlarmChannelImportanceSufficient(channelId: String = CHANNEL_GLUCOSE_ALARM): Boolean {
        val importance = registry.getChannelImportance(channelId) ?: return false
        return importance >= ALARM_CHANNEL_IMPORTANCE
    }

    /** Returns `true` if the currently active Urgent Low alarm channel has sufficient importance. */
    fun isUrgentLowChannelHealthy(sounds: GlucoseAlarmSounds = GlucoseAlarmSounds()): Boolean =
        isAlarmChannelImportanceSufficient(channelIdForUrgentLow(sounds.urgentLowSoundUri))

    /** Returns `true` if the currently active Standard alarm channel has sufficient importance. */
    fun isStandardAlarmChannelHealthy(sounds: GlucoseAlarmSounds = GlucoseAlarmSounds()): Boolean =
        isAlarmChannelImportanceSufficient(channelIdForStandardAlarm(sounds.standardAlarmSoundUri))

    /** Builds a system settings [Intent] opening Android's notification settings for [channelId]. */
    fun createChannelSettingsIntent(context: Context, channelId: String): Intent =
        Intent(Settings.ACTION_CHANNEL_NOTIFICATION_SETTINGS).apply {
            putExtra(Settings.EXTRA_APP_PACKAGE, context.packageName)
            putExtra(Settings.EXTRA_CHANNEL_ID, channelId)
        }

    private fun cleanupStaleCustomChannels(
        activeUrgentChannelId: String,
        activeStandardChannelId: String,
    ) {
        val existingIds = registry.listChannelIds()
        existingIds.forEach { id ->
            val isStaleUrgent = id.startsWith(URGENT_LOW_CUSTOM_CHANNEL_PREFIX) && id != activeUrgentChannelId
            val isStaleStandard = id.startsWith(STANDARD_ALARM_CUSTOM_CHANNEL_PREFIX) && id != activeStandardChannelId
            if (isStaleUrgent || isStaleStandard) {
                registry.deleteChannel(id)
            }
        }
    }

    private fun statusChannelSpec(): ChannelRegistrationSpec = ChannelRegistrationSpec(
        id = CHANNEL_GLUCOSE_STATUS,
        name = "Glucose Status",
        importance = STATUS_CHANNEL_IMPORTANCE,
        description = "Ongoing blood glucose reading and trend status.",
        silent = true,
        bypassDnd = false,
        isUrgentLow = false,
    )

    private fun urgentLowChannelSpec(
        channelId: String,
        soundUri: String?,
    ): ChannelRegistrationSpec = ChannelRegistrationSpec(
        id = channelId,
        name = "Glucose Urgent Low Alarm",
        importance = ALARM_CHANNEL_IMPORTANCE,
        description = "Critical urgent low blood glucose alarms with Do Not Disturb bypass.",
        silent = false,
        bypassDnd = true,
        soundUri = soundUri?.trim()?.takeIf { it.isNotBlank() },
        isUrgentLow = true,
    )

    private fun standardAlarmChannelSpec(
        channelId: String,
        soundUri: String?,
    ): ChannelRegistrationSpec = ChannelRegistrationSpec(
        id = channelId,
        name = "Glucose Alerts (High / Low / No Data)",
        importance = ALARM_CHANNEL_IMPORTANCE,
        description = "High glucose, low glucose, rapid trend, and sensor no-data alerts.",
        silent = false,
        bypassDnd = true,
        soundUri = soundUri?.trim()?.takeIf { it.isNotBlank() },
        isUrgentLow = false,
    )

    private class AndroidNotificationChannelRegistry(
        private val context: Context,
    ) : NotificationChannelRegistry {
        private val notificationManager: NotificationManager?
            get() = context.getSystemService(Context.NOTIFICATION_SERVICE) as? NotificationManager

        override fun getChannelImportance(channelId: String): Int? =
            notificationManager?.getNotificationChannel(channelId)?.importance

        override fun listChannelIds(): List<String> =
            notificationManager?.notificationChannels?.map { it.id }.orEmpty()

        override fun deleteChannel(channelId: String) {
            notificationManager?.deleteNotificationChannel(channelId)
        }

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
                    val resolvedSound = resolveSoundUri(spec)
                    val audioUsage = if (spec.isUrgentLow) {
                        AudioAttributes.USAGE_ALARM
                    } else {
                        AudioAttributes.USAGE_NOTIFICATION
                    }
                    val audioAttributes = AudioAttributes.Builder()
                        .setUsage(audioUsage)
                        .setContentType(AudioAttributes.CONTENT_TYPE_SONIFICATION)
                        .build()
                    enableVibration(true)
                    vibrationPattern = if (spec.isUrgentLow) {
                        URGENT_LOW_VIBRATION_PATTERN
                    } else {
                        STANDARD_ALARM_VIBRATION_PATTERN
                    }
                    enableLights(true)
                    setSound(resolvedSound, audioAttributes)
                    setBypassDnd(spec.bypassDnd)
                }
            }
            manager.createNotificationChannel(channel)
        }

        private fun resolveSoundUri(spec: ChannelRegistrationSpec): Uri? {
            val customUri = spec.soundUri?.trim()?.takeIf { it.isNotBlank() }?.let { raw ->
                runCatching { Uri.parse(raw) }.getOrNull()
            }
            if (customUri != null) return customUri
            return if (spec.isUrgentLow) {
                RingtoneManager.getDefaultUri(RingtoneManager.TYPE_ALARM)
                    ?: RingtoneManager.getDefaultUri(RingtoneManager.TYPE_NOTIFICATION)
            } else {
                RingtoneManager.getDefaultUri(RingtoneManager.TYPE_NOTIFICATION)
                    ?: RingtoneManager.getDefaultUri(RingtoneManager.TYPE_ALARM)
            }
        }
    }

    companion object {
        private const val TAG = "GlucoseNotifChannels"

        const val CHANNEL_GLUCOSE_STATUS = "glucose_status"
        const val CHANNEL_GLUCOSE_ALARM = "glucose_alarm"
        const val CHANNEL_GLUCOSE_ALARM_STANDARD = "glucose_alarm_standard"

        internal const val URGENT_LOW_CUSTOM_CHANNEL_PREFIX = "glucose_alarm_u_"
        internal const val STANDARD_ALARM_CUSTOM_CHANNEL_PREFIX = "glucose_alarm_s_"

        const val STATUS_CHANNEL_IMPORTANCE = NotificationManager.IMPORTANCE_LOW
        const val ALARM_CHANNEL_IMPORTANCE = NotificationManager.IMPORTANCE_HIGH

        private val URGENT_LOW_VIBRATION_PATTERN = longArrayOf(0L, 400L, 200L, 400L, 200L, 600L)
        private val STANDARD_ALARM_VIBRATION_PATTERN = longArrayOf(0L, 250L, 150L, 250L)

        /** Resolves the channel ID for Urgent Low alerts given an optional custom [soundUri]. */
        fun channelIdForUrgentLow(soundUri: String?): String {
            val clean = soundUri?.trim()?.takeIf { it.isNotBlank() } ?: return CHANNEL_GLUCOSE_ALARM
            return "$URGENT_LOW_CUSTOM_CHANNEL_PREFIX${stableSoundHash(clean)}"
        }

        /** Resolves the channel ID for High / Low / No-Data alerts given an optional custom [soundUri]. */
        fun channelIdForStandardAlarm(soundUri: String?): String {
            val clean = soundUri?.trim()?.takeIf { it.isNotBlank() }
                ?: return CHANNEL_GLUCOSE_ALARM_STANDARD
            return "$STANDARD_ALARM_CUSTOM_CHANNEL_PREFIX${stableSoundHash(clean)}"
        }

        private fun stableSoundHash(uri: String): String {
            val digest = MessageDigest.getInstance("SHA-256").digest(uri.toByteArray(Charsets.UTF_8))
            return digest.take(4).joinToString("") { byte -> "%02x".format(byte) }
        }
    }
}
