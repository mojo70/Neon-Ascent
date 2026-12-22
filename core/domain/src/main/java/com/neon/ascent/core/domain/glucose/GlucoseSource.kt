package com.neon.ascent.core.domain.glucose

/**
 * Identifies which upstream CGM provider supplied a glucose reading or poll result.
 */
enum class GlucoseDataSource {
    SHARE,
    NIGHTSCOUT,
}

/**
 * Thin abstraction over a remote CGM data source capable of fetching recent [GlucoseReading]s.
 */
interface GlucoseSource {
    suspend fun fetchLatest(): Result<List<GlucoseReading>>
}
