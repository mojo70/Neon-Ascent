package com.neon.ascent.follower

import android.app.NotificationManager
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class GlucoseNotificationChannelsTest {

    private class FakeChannelRegistry(
        initialImportance: Map<String, Int> = emptyMap(),
    ) : NotificationChannelRegistry {
        val importanceById = initialImportance.toMutableMap()
        val registeredSpecs = mutableListOf<ChannelRegistrationSpec>()

        override fun getChannelImportance(channelId: String): Int? = importanceById[channelId]

        override fun registerChannel(spec: ChannelRegistrationSpec) {
            registeredSpecs += spec
            importanceById[spec.id] = spec.importance
        }
    }

    @Test
    fun channelImportanceConstants_matchExpectedLevels() {
        assertEquals(NotificationManager.IMPORTANCE_LOW, GlucoseNotificationChannels.STATUS_CHANNEL_IMPORTANCE)
        assertEquals(NotificationManager.IMPORTANCE_HIGH, GlucoseNotificationChannels.ALARM_CHANNEL_IMPORTANCE)
    }

    @Test
    fun createChannels_registersStatusLowSilentAndAlarmHighWithDndBypass() {
        val registry = FakeChannelRegistry()
        val channels = GlucoseNotificationChannels(registry = registry)

        channels.createChannels()

        assertEquals(2, registry.registeredSpecs.size)

        val status = registry.registeredSpecs.first {
            it.id == GlucoseNotificationChannels.CHANNEL_GLUCOSE_STATUS
        }
        assertEquals(NotificationManager.IMPORTANCE_LOW, status.importance)
        assertTrue(status.silent)
        assertFalse(status.bypassDnd)

        val alarm = registry.registeredSpecs.first {
            it.id == GlucoseNotificationChannels.CHANNEL_GLUCOSE_ALARM
        }
        assertEquals(NotificationManager.IMPORTANCE_HIGH, alarm.importance)
        assertFalse(alarm.silent)
        assertTrue(alarm.bypassDnd)
        assertTrue(channels.isAlarmChannelImportanceSufficient())
    }

    @Test
    fun createChannels_whenAlreadyCreated_doesNotOverrideExistingChannels() {
        val registry = FakeChannelRegistry(
            initialImportance = mapOf(
                GlucoseNotificationChannels.CHANNEL_GLUCOSE_STATUS to NotificationManager.IMPORTANCE_LOW,
                GlucoseNotificationChannels.CHANNEL_GLUCOSE_ALARM to NotificationManager.IMPORTANCE_HIGH,
            ),
        )
        val warnings = mutableListOf<String>()
        val channels = GlucoseNotificationChannels(
            registry = registry,
            onLowImportanceWarning = { warnings += it },
        )

        channels.createChannels()

        assertTrue("Existing channels should not be re-registered", registry.registeredSpecs.isEmpty())
        assertTrue(warnings.isEmpty())
        assertTrue(channels.isAlarmChannelImportanceSufficient())
    }

    @Test
    fun createChannels_whenAlarmImportanceDowngraded_logsWarningAndReportsInsufficient() {
        val registry = FakeChannelRegistry(
            initialImportance = mapOf(
                GlucoseNotificationChannels.CHANNEL_GLUCOSE_STATUS to NotificationManager.IMPORTANCE_LOW,
                GlucoseNotificationChannels.CHANNEL_GLUCOSE_ALARM to NotificationManager.IMPORTANCE_LOW,
            ),
        )
        val warnings = mutableListOf<String>()
        val channels = GlucoseNotificationChannels(
            registry = registry,
            onLowImportanceWarning = { warnings += it },
        )

        channels.createChannels()

        assertTrue("Downgraded channel should not be silently overridden", registry.registeredSpecs.isEmpty())
        assertEquals(1, warnings.size)
        assertFalse(channels.isAlarmChannelImportanceSufficient())
    }
}
