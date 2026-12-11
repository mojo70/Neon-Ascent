package com.neon.ascent.core.domain.repository

import kotlinx.coroutines.flow.Flow

/**
 * Provides access to the app-wide chosen measurement unit ("Imperial" or "Metric").
 */
interface MeasurementUnitRepository {
    /**
     * Explicit app-wide measurement unit preference persisted by the user,
     * or `null` if no preference has been explicitly stored yet.
     */
    val explicitMeasurementUnit: Flow<String?>

    /**
     * Effective app-wide measurement unit ("Imperial" or "Metric").
     */
    val measurementUnit: Flow<String>
}
