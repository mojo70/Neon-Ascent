package com.neon.ascent.core.domain.glucose

/**
 * Pure domain representation of a blood glucose reading.
 *
 * @property value Glucose reading in mg/dL.
 * @property timestamp Reading timestamp in epoch milliseconds (UTC).
 * @property trend Direction and rate-of-change trend for this reading.
 * @property rawDt Optional raw Dexcom Share DT value (e.g. `"Date(1700000000000-0500)"`).
 * @property source Upstream CGM provider that supplied this reading (for diagnostics/fallback display).
 * @property subjectId Stable identifier of the [GlucoseSubject] this reading belongs to.
 */
data class GlucoseReading(
    val value: Int,
    val timestamp: Long,
    val trend: Trend = Trend.None,
    val rawDt: String? = null,
    val source: GlucoseDataSource = GlucoseDataSource.SHARE,
    val subjectId: String = GlucoseSubject.SELF_SUBJECT_ID,
)

/**
 * Glucose rate-of-change trend direction.
 */
enum class Trend(val arrow: String) {
    Flat("→"),
    FortyFiveUp("↗"),
    Up("↑"),
    DoubleUp("⇈"),
    FortyFiveDown("↘"),
    Down("↓"),
    DoubleDown("⇊"),
    None("");

    companion object {
        /**
         * Parses a Dexcom Share trend string or numeric trend code into a [Trend].
         */
        fun fromShareValue(raw: String?): Trend {
            return when (raw?.trim()?.lowercase()) {
                "flat", "4" -> Flat
                "fortyfiveup", "3" -> FortyFiveUp
                "singleup", "up", "2" -> Up
                "doubleup", "1" -> DoubleUp
                "fortyfivedown", "5" -> FortyFiveDown
                "singledown", "down", "6" -> Down
                "doubledown", "7" -> DoubleDown
                else -> None
            }
        }

        /**
         * Parses a Nightscout `direction` string and/or numeric `trend` code into a [Trend].
         */
        fun fromNightscoutValue(direction: String?, trend: String? = null): Trend {
            val fromDirection = when (direction?.trim()?.lowercase()) {
                "tripleup" -> DoubleUp
                "tripledown" -> DoubleDown
                else -> fromShareValue(direction)
            }
            if (fromDirection != None) return fromDirection
            return fromShareValue(trend)
        }
    }
}
