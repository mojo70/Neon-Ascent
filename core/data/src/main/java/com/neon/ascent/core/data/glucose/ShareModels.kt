package com.neon.ascent.core.data.glucose

import kotlinx.serialization.SerialName
import kotlinx.serialization.Serializable

/**
 * Request payload for [ShareConstants.AUTHENTICATE].
 */
@Serializable
data class ShareAuthRequest(
    @SerialName("accountName") val accountName: String,
    @SerialName("password") val password: String,
    @SerialName("applicationId") val applicationId: String = ShareConstants.APPLICATION_ID
) {
    override fun toString(): String =
        "ShareAuthRequest(accountName=$accountName, password=***, applicationId=$applicationId)"
}

/**
 * Request payload for [ShareConstants.LOGIN_BY_ID].
 */
@Serializable
data class ShareLoginByIdRequest(
    @SerialName("accountId") val accountId: String,
    @SerialName("password") val password: String,
    @SerialName("applicationId") val applicationId: String = ShareConstants.APPLICATION_ID
) {
    override fun toString(): String =
        "ShareLoginByIdRequest(accountId=$accountId, password=***, applicationId=$applicationId)"
}

/**
 * Single glucose reading item returned by [ShareConstants.READ_GLUCOSE].
 *
 * @property dt Display time string in Dexcom Share format, e.g. `"Date(1700000000000-0500)"`.
 * @property st System time string in Dexcom Share format.
 * @property wt Wall (UTC) time string in Dexcom Share format, e.g. `"Date(1700000000000)"`.
 * @property value Glucose reading in mg/dL.
 * @property trend Trend label returned by Dexcom Share (e.g. `"Flat"`, `"FortyFiveUp"`, `"SingleUp"`).
 */
@Serializable
data class ShareGlucoseResponse(
    @SerialName("DT") val dt: String = "",
    @SerialName("ST") val st: String = "",
    @SerialName("WT") val wt: String = "",
    @SerialName("Value") val value: Int,
    @SerialName("Trend") val trend: String = ""
)

/**
 * Error payload returned by Dexcom Share on fault responses (commonly HTTP 500 or 401).
 */
@Serializable
data class ShareErrorResponse(
    @SerialName("Code") val code: String? = null,
    @SerialName("Message") val message: String? = null
)
