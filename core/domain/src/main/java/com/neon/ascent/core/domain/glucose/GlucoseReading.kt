package com.neon.ascent.core.domain.glucose

/**
 * Pure domain representation of a blood glucose reading.
 *
 * @property value Glucose reading in mg/dL.
 * @property timestamp Reading timestamp in epoch milliseconds (UTC).
 * @property trend Direction and rate-of-change trend for this reading.
 * @property rawDt Optional raw Dexcom Share DT value (e.g. `"Date(1700000000000-0500)"`).
 */
data class GlucoseReading(
    val value: Int,
    val timestamp: Long,
    val trend: Trend = Trend.None,
    val rawDt: String? = null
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
    }
}
