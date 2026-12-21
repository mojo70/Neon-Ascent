package com.neon.ascent.core.data.glucose

/**
 * Endpoints and static configuration for the Dexcom Share API.
 */
object ShareConstants {
    const val US_BASE_URL = "https://share2.dexcom.com/ShareWebServices/Services"
    const val APPLICATION_ID = "d89443d2-327c-4a6f-89e5-496bbb0317db"

    const val AUTHENTICATE = "General/AuthenticatePublisherAccount"
    const val LOGIN_BY_ID = "General/LoginPublisherAccountById"
    const val READ_GLUCOSE = "Publisher/ReadPublisherLatestGlucoseValues"
}
