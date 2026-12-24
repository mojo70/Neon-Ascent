package com.neon.ascent.core.data.glucose

import androidx.room.Entity
import androidx.room.PrimaryKey
import com.neon.ascent.core.domain.alarm.AlarmRule
import com.neon.ascent.core.domain.glucose.GlucoseAccount
import com.neon.ascent.core.domain.glucose.GlucoseSubject
import com.neon.ascent.core.domain.glucose.GlucoseSubjectType
import com.neon.ascent.core.domain.glucose.NightscoutFallbackSettings

/**
 * Room persistence model for non-secret [GlucoseAccount] configuration.
 *
 * All credentials (Dexcom Share username/password/session tokens and Nightscout API secret/token)
 * live strictly in [GlucoseAccountCredentialStore] (`EncryptedSharedPreferences`) and are never
 * stored in this table.
 */
@Entity(tableName = "glucose_accounts")
data class GlucoseAccountEntity(
    @PrimaryKey val id: String,
    val subject: String,
    val subjectId: String,
    val displayName: String?,
    val enabled: Boolean,
    val highThreshold: Int,
    val lowThreshold: Int,
    val urgentLowThreshold: Int,
    val noDataTimeoutMinutes: Int,
    val alarmsEnabled: Boolean,
    val nightscoutEnabled: Boolean,
    val nightscoutBaseUrl: String,
    val nightscoutStaleThresholdMinutes: Int,
    val shareCredentialsReentryPending: Boolean,
    val nightscoutTokenReentryPending: Boolean,
    val createdAt: Long,
)

fun GlucoseAccountEntity.toDomain(): GlucoseAccount {
    val parsedSubject = GlucoseSubjectType.entries.firstOrNull { it.name == subject }
        ?: if (subjectId == GlucoseSubject.SELF_SUBJECT_ID) {
            GlucoseSubjectType.SELF
        } else {
            GlucoseSubjectType.OTHER
        }

    val thresholds = GlucoseAccount.normalizeThresholds(
        AlarmRule(
            highThreshold = highThreshold,
            lowThreshold = lowThreshold,
            urgentLowThreshold = urgentLowThreshold,
            noDataTimeoutMinutes = noDataTimeoutMinutes,
            enabled = alarmsEnabled,
        )
    )
    val nightscout = GlucoseAccount.normalizeNightscout(
        NightscoutFallbackSettings(
            enabled = nightscoutEnabled,
            baseUrl = nightscoutBaseUrl,
            staleThresholdMinutes = nightscoutStaleThresholdMinutes,
        )
    )

    return if (parsedSubject == GlucoseSubjectType.SELF) {
        GlucoseAccount(
            id = id,
            subject = GlucoseSubjectType.SELF,
            displayName = null,
            subjectId = GlucoseSubject.SELF_SUBJECT_ID,
            enabled = enabled,
            thresholds = thresholds,
            nightscout = nightscout,
            shareCredentialsReentryPending = shareCredentialsReentryPending,
            nightscoutTokenReentryPending = nightscoutTokenReentryPending && nightscout.isConfigured,
            createdAt = createdAt,
        )
    } else {
        val safeName = displayName?.trim()?.takeIf { it.isNotBlank() } ?: subjectId.ifBlank { id }
        val safeSubjectId = subjectId.trim()
            .takeIf { it.isNotBlank() && it != GlucoseSubject.SELF_SUBJECT_ID }
            ?: GlucoseSubject.buildOtherSubjectId(safeName)
        GlucoseAccount(
            id = id,
            subject = GlucoseSubjectType.OTHER,
            displayName = safeName,
            subjectId = safeSubjectId,
            enabled = enabled,
            thresholds = thresholds,
            nightscout = nightscout,
            shareCredentialsReentryPending = shareCredentialsReentryPending,
            nightscoutTokenReentryPending = nightscoutTokenReentryPending && nightscout.isConfigured,
            createdAt = createdAt,
        )
    }
}

fun GlucoseAccount.toEntity(): GlucoseAccountEntity {
    val normalizedThresholds = GlucoseAccount.normalizeThresholds(thresholds)
    val normalizedNightscout = GlucoseAccount.normalizeNightscout(nightscout)
    return GlucoseAccountEntity(
        id = id.trim(),
        subject = subject.name,
        subjectId = if (isSelf) GlucoseSubject.SELF_SUBJECT_ID else subjectId.trim(),
        displayName = if (isSelf) null else resolvedDisplayName,
        enabled = enabled,
        highThreshold = normalizedThresholds.highThreshold,
        lowThreshold = normalizedThresholds.lowThreshold,
        urgentLowThreshold = normalizedThresholds.urgentLowThreshold,
        noDataTimeoutMinutes = normalizedThresholds.noDataTimeoutMinutes,
        alarmsEnabled = normalizedThresholds.enabled,
        nightscoutEnabled = normalizedNightscout.enabled,
        nightscoutBaseUrl = normalizedNightscout.baseUrl,
        nightscoutStaleThresholdMinutes = normalizedNightscout.staleThresholdMinutes,
        shareCredentialsReentryPending = shareCredentialsReentryPending,
        nightscoutTokenReentryPending = nightscoutTokenReentryPending && normalizedNightscout.isConfigured,
        createdAt = createdAt,
    )
}
