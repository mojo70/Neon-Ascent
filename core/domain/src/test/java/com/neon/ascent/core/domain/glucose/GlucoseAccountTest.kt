package com.neon.ascent.core.domain.glucose

import com.neon.ascent.core.domain.alarm.AlarmRule
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class GlucoseAccountTest {

    @Test
    fun `self factory creates valid SELF account bound to self subjectId`() {
        val account = GlucoseAccount.self(
            thresholds = AlarmRule(highThreshold = 200, lowThreshold = 75, urgentLowThreshold = 55),
            nightscout = NightscoutFallbackSettings(enabled = true, baseUrl = " https://ns.example.com "),
            createdAt = 1_000L,
        )

        assertTrue(account.isSelf)
        assertEquals(GlucoseSubjectType.SELF, account.subject)
        assertEquals(GlucoseSubject.SELF_SUBJECT_ID, account.subjectId)
        assertEquals("You", account.resolvedDisplayName)
        assertNull(account.displayName)
        assertEquals("https://ns.example.com", account.nightscout.baseUrl)
        assertTrue(account.nightscout.enabled)
        assertEquals(GlucoseSubject.self(), account.toGlucoseSubject())
    }

    @Test
    fun `other factory requires non-blank displayName and isolates subjectId`() {
        val account = GlucoseAccount.other(
            displayName = "  Maya  ",
            id = "acct_maya",
            createdAt = 2_000L,
        )

        assertFalse(account.isSelf)
        assertEquals(GlucoseSubjectType.OTHER, account.subject)
        assertEquals("Maya", account.displayName)
        assertEquals("Maya", account.resolvedDisplayName)
        assertEquals("other_maya", account.subjectId)
        assertEquals(
            GlucoseSubject(id = "other_maya", type = GlucoseSubjectType.OTHER, displayName = "Maya"),
            account.toGlucoseSubject(),
        )
    }

    @Test(expected = IllegalArgumentException::class)
    fun `other account rejects blank displayName`() {
        GlucoseAccount.other(displayName = "   ")
    }

    @Test(expected = IllegalArgumentException::class)
    fun `self account rejects non-self subjectId`() {
        GlucoseAccount(
            id = "acct_1",
            subject = GlucoseSubjectType.SELF,
            subjectId = "other_someone",
        )
    }

    @Test(expected = IllegalArgumentException::class)
    fun `other account rejects self subjectId`() {
        GlucoseAccount(
            id = "acct_1",
            subject = GlucoseSubjectType.OTHER,
            displayName = "Jordan",
            subjectId = GlucoseSubject.SELF_SUBJECT_ID,
        )
    }

    @Test
    fun `normalizeThresholds enforces valid ordering`() {
        val normalized = GlucoseAccount.normalizeThresholds(
            AlarmRule(
                highThreshold = 60,
                lowThreshold = 70,
                urgentLowThreshold = 90,
                noDataTimeoutMinutes = 0,
                enabled = true,
            )
        )

        assertEquals(70, normalized.lowThreshold)
        assertEquals(70, normalized.urgentLowThreshold)
        assertEquals(71, normalized.highThreshold)
        assertEquals(1, normalized.noDataTimeoutMinutes)
    }

    @Test
    fun `normalizeNightscout disables fallback when url is blank and clamps threshold`() {
        val blank = GlucoseAccount.normalizeNightscout(
            NightscoutFallbackSettings(enabled = true, baseUrl = "   ", staleThresholdMinutes = 120)
        )
        assertFalse(blank.enabled)
        assertEquals("", blank.baseUrl)
        assertEquals(NightscoutFallbackSettings.MAX_STALE_THRESHOLD_MINUTES, blank.staleThresholdMinutes)

        val valid = GlucoseAccount.normalizeNightscout(
            NightscoutFallbackSettings(enabled = true, baseUrl = " https://cgm.example.com ", staleThresholdMinutes = 1)
        )
        assertTrue(valid.enabled)
        assertEquals("https://cgm.example.com", valid.baseUrl)
        assertEquals(NightscoutFallbackSettings.MIN_STALE_THRESHOLD_MINUTES, valid.staleThresholdMinutes)
    }

    @Test
    fun `comparator places SELF first then OTHER alphabetically`() {
        val zoe = GlucoseAccount.other(displayName = "Zoe", id = "acct_z")
        val alex = GlucoseAccount.other(displayName = "Alex", id = "acct_a")
        val self = GlucoseAccount.self()

        val sorted = listOf(zoe, alex, self).sortedWith(GlucoseAccount.Comparator)
        assertEquals(listOf(self, alex, zoe), sorted)
    }

    @Test
    fun `selectPrimary prefers enabled SELF else enabled OTHER else disabled SELF`() {
        val selfEnabled = GlucoseAccount.self(enabled = true)
        val selfDisabled = GlucoseAccount.self(enabled = false)
        val alexEnabled = GlucoseAccount.other(displayName = "Alex", id = "acct_a", enabled = true)
        val mayaDisabled = GlucoseAccount.other(displayName = "Maya", id = "acct_m", enabled = false)

        assertEquals(selfEnabled, GlucoseAccount.selectPrimary(listOf(alexEnabled, selfEnabled)))
        assertEquals(alexEnabled, GlucoseAccount.selectPrimary(listOf(selfDisabled, alexEnabled)))
        assertEquals(selfDisabled, GlucoseAccount.selectPrimary(listOf(mayaDisabled, selfDisabled)))
        assertEquals(mayaDisabled, GlucoseAccount.selectPrimary(listOf(mayaDisabled)))
        assertNull(GlucoseAccount.selectPrimary(emptyList()))
    }

    @Test
    fun `credential carriers redact sensitive values in toString`() {
        val creds = ShareCredentials(username = "secret-user@example.com", password = "super-secret-password")
        val credsStr = creds.toString()
        assertFalse(credsStr.contains("secret-user"))
        assertFalse(credsStr.contains("super-secret-password"))

        val status = GlucoseAccountCredentialStatus(
            accountId = "acct_1",
            hasShareCredentials = true,
            shareUsername = "secret-user@example.com",
            hasNightscoutSecret = true,
        )
        val statusStr = status.toString()
        assertFalse(statusStr.contains("secret-user"))
        assertTrue(statusStr.contains("<redacted>"))
    }
}
