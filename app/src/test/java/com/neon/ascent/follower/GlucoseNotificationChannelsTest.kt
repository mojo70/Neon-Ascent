package com.neon.ascent.follower

import android.app.NotificationManager
import com.neon.ascent.core.domain.glucose.GlucoseAlarmSounds
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class GlucoseNotificationChannelsTest {

    private class FakeChannelRegistry(
        initialImportance: Map<String, Int> = emptyMap(),
    ) : NotificationChannelRegistry {
        val importanceById = initialImportance.toMutableMap()
        val registeredSpecs = mutableListOf<ChannelRegistrationSpec>()
        val deletedChannelIds = mutableListOf<String>()

        override fun getChannelImportance(channelId: String): Int? = importanceById[channelId]

        override fun registerChannel(spec: ChannelRegistrationSpec) {
            registeredSpecs += spec
            importanceById[spec.id] = spec.importance
        }

        override fun listChannelIds(): List<String> = importanceById.keys.toList()

        override fun deleteChannel(channelId: String) {
            deletedChannelIds += channelId
            importanceById.remove(channelId)
        }
    }

    @Test
    fun channelImportanceConstants_matchExpectedLevels() {
        assertEquals(NotificationManager.IMPORTANCE_LOW, GlucoseNotificationChannels.STATUS_CHANNEL_IMPORTANCE)
        assertEquals(NotificationManager.IMPORTANCE_HIGH, GlucoseNotificationChannels.ALARM_CHANNEL_IMPORTANCE)
    }

    @Test
    fun createChannels_registersStatusUrgentLowAndStandardAlarmChannels() {
        val registry = FakeChannelRegistry()
        val channels = GlucoseNotificationChannels(registry = registry)

        channels.createChannels()

        assertEquals(3, registry.registeredSpecs.size)

        val status = registry.registeredSpecs.first {
            it.id == GlucoseNotificationChannels.CHANNEL_GLUCOSE_STATUS
        }
        assertEquals(NotificationManager.IMPORTANCE_LOW, status.importance)
        assertTrue(status.silent)
        assertFalse(status.bypassDnd)

        val urgentLow = registry.registeredSpecs.first {
            it.id == GlucoseNotificationChannels.CHANNEL_GLUCOSE_ALARM
        }
        assertEquals(NotificationManager.IMPORTANCE_HIGH, urgentLow.importance)
        assertFalse(urgentLow.silent)
        assertTrue(urgentLow.bypassDnd)
        assertTrue(urgentLow.isUrgentLow)
        assertNull(urgentLow.soundUri)

        val standard = registry.registeredSpecs.first {
            it.id == GlucoseNotificationChannels.CHANNEL_GLUCOSE_ALARM_STANDARD
        }
        assertEquals(NotificationManager.IMPORTANCE_HIGH, standard.importance)
        assertFalse(standard.silent)
        assertTrue(standard.bypassDnd)
        assertFalse(standard.isUrgentLow)
        assertNull(standard.soundUri)

        assertTrue(channels.isAlarmChannelImportanceSufficient())
        assertTrue(channels.isUrgentLowChannelHealthy())
        assertTrue(channels.isStandardAlarmChannelHealthy())
    }

    @Test
    fun createChannels_whenAlreadyCreated_doesNotOverrideExistingChannels() {
        val registry = FakeChannelRegistry(
            initialImportance = mapOf(
                GlucoseNotificationChannels.CHANNEL_GLUCOSE_STATUS to NotificationManager.IMPORTANCE_LOW,
                GlucoseNotificationChannels.CHANNEL_GLUCOSE_ALARM to NotificationManager.IMPORTANCE_HIGH,
                GlucoseNotificationChannels.CHANNEL_GLUCOSE_ALARM_STANDARD to NotificationManager.IMPORTANCE_HIGH,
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
        assertTrue(channels.isStandardAlarmChannelHealthy())
    }

    @Test
    fun createChannels_whenAlarmImportanceDowngraded_logsWarningAndReportsInsufficient() {
        val registry = FakeChannelRegistry(
            initialImportance = mapOf(
                GlucoseNotificationChannels.CHANNEL_GLUCOSE_STATUS to NotificationManager.IMPORTANCE_LOW,
                GlucoseNotificationChannels.CHANNEL_GLUCOSE_ALARM to NotificationManager.IMPORTANCE_LOW,
                GlucoseNotificationChannels.CHANNEL_GLUCOSE_ALARM_STANDARD to NotificationManager.IMPORTANCE_HIGH,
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
        assertFalse(channels.isUrgentLowChannelHealthy())
        assertTrue(channels.isStandardAlarmChannelHealthy())
    }

    @Test
    fun ensureAlarmChannels_withCustomSounds_createsSeparateVersionedChannelsAndCleansUpStaleOnes() {
        val registry = FakeChannelRegistry()
        val channels = GlucoseNotificationChannels(registry = registry)

        val urgentUri1 = "content://media/internal/audio/media/101"
        val standardUri1 = "content://media/internal/audio/media/202"
        val sounds1 = GlucoseAlarmSounds(
            urgentLowSoundUri = urgentUri1,
            standardAlarmSoundUri = standardUri1,
        )

        channels.ensureAlarmChannels(sounds1)

        val urgentId1 = GlucoseNotificationChannels.channelIdForUrgentLow(urgentUri1)
        val standardId1 = GlucoseNotificationChannels.channelIdForStandardAlarm(standardUri1)
        assertTrue(urgentId1.startsWith(GlucoseNotificationChannels.URGENT_LOW_CUSTOM_CHANNEL_PREFIX))
        assertTrue(standardId1.startsWith(GlucoseNotificationChannels.STANDARD_ALARM_CUSTOM_CHANNEL_PREFIX))
        assertNotEquals(urgentId1, standardId1)

        val registeredUrgent = registry.registeredSpecs.first { it.id == urgentId1 }
        val registeredStandard = registry.registeredSpecs.first { it.id == standardId1 }
        assertEquals(urgentUri1, registeredUrgent.soundUri)
        assertTrue(registeredUrgent.isUrgentLow)
        assertEquals(standardUri1, registeredStandard.soundUri)
        assertFalse(registeredStandard.isUrgentLow)
        assertTrue(channels.isUrgentLowChannelHealthy(sounds1))
        assertTrue(channels.isStandardAlarmChannelHealthy(sounds1))

        // Switching Urgent Low to a new tone cleans up the stale custom Urgent Low channel
        val urgentUri2 = "content://media/internal/audio/media/303"
        val sounds2 = sounds1.copy(urgentLowSoundUri = urgentUri2)
        channels.ensureAlarmChannels(sounds2)

        val urgentId2 = GlucoseNotificationChannels.channelIdForUrgentLow(urgentUri2)
        assertNotEquals(urgentId1, urgentId2)
        assertTrue("Stale Urgent Low channel should be deleted", urgentId1 in registry.deletedChannelIds)
        assertFalse("Active Standard channel should remain", standardId1 in registry.deletedChannelIds)
        assertTrue(channels.isUrgentLowChannelHealthy(sounds2))
    }
}
