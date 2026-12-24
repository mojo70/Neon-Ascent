package com.neon.ascent.core.domain.glucose

import com.neon.ascent.core.domain.alarm.AlarmReason
import com.neon.ascent.core.domain.alarm.AlarmState
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

class GlucoseAlarmSnoozeCodecTest {

    @Test
    fun encodeAndDecode_roundTripsMultipleSubjectsCleanly() {
        val original = mapOf(
            "self" to AlarmState.Snoozed(until = 1_700_000_900_000L, previousReason = AlarmReason.LOW),
            "other_maya" to AlarmState.Snoozed(until = 1_700_001_800_000L, previousReason = AlarmReason.URGENT_LOW),
        )

        val encoded = GlucoseAlarmSnoozeCodec.encode(original)
        val decoded = GlucoseAlarmSnoozeCodec.decode(encoded)

        assertEquals(original, decoded)
    }

    @Test
    fun decode_ignoresBlankAndMalformedLines() {
        val raw = buildString {
            appendLine("")
            appendLine("malformed_line_without_tabs")
            appendLine("other_alex\tUNKNOWN_REASON\t1700000900000")
            appendLine("other_sam\tHIGH\tnot_a_number")
            appendLine("other_zero\tLOW\t0")
            appendLine("other_maya\tURGENT_LOW\t1700001800000")
        }

        val decoded = GlucoseAlarmSnoozeCodec.decode(raw)

        assertEquals(1, decoded.size)
        assertEquals(
            AlarmState.Snoozed(until = 1_700_001_800_000L, previousReason = AlarmReason.URGENT_LOW),
            decoded["other_maya"],
        )
    }

    @Test
    fun encode_emptyMapProducesEmptyString_andDecodeNullReturnsEmpty() {
        assertEquals("", GlucoseAlarmSnoozeCodec.encode(emptyMap()))
        assertTrue(GlucoseAlarmSnoozeCodec.decode(null).isEmpty())
        assertTrue(GlucoseAlarmSnoozeCodec.decode("   ").isEmpty())
    }
}
