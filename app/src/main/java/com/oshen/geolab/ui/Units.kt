package com.oshen.geolab.ui

import java.util.Locale

enum class UnitSystem(val label: String) {
    METRIC("Metric"),
    IMPERIAL("Imperial")
}

private const val METERS_PER_FOOT = 0.3048
private const val METERS_PER_MILE = 1609.344
private const val SQFT_PER_M2 = 10.7639104
private const val SQFT_PER_ACRE = 43560.0

/** Format a distance in metres using the chosen unit system. */
fun formatDistance(meters: Double, units: UnitSystem, decimals: Int = 2): String {
    if (!meters.isFinite()) return "—"
    return if (units == UnitSystem.METRIC) {
        val a = kotlin.math.abs(meters)
        if (a < 10.0) String.format(Locale.US, "%.1f m", meters)
        else if (a < 1000.0) String.format(Locale.US, "%.0f m", meters)
        else String.format(Locale.US, "%.${decimals}f km", meters / 1000.0)
    } else {
        val feet = meters / METERS_PER_FOOT
        val a = kotlin.math.abs(feet)
        if (a < 5280.0) String.format(Locale.US, "%.0f ft", feet)
        else String.format(Locale.US, "%.${decimals}f mi", meters / METERS_PER_MILE)
    }
}

/** Format an area in square metres using the chosen unit system. */
fun formatArea(squareMeters: Double, units: UnitSystem, decimals: Int = 3): String {
    if (!squareMeters.isFinite()) return "—"
    return if (units == UnitSystem.METRIC) {
        val a = kotlin.math.abs(squareMeters)
        if (a < 10000.0) String.format(Locale.US, "%.0f m²", squareMeters)
        else String.format(Locale.US, "%.${decimals}f km²", squareMeters / 1e6)
    } else {
        val sqft = squareMeters * SQFT_PER_M2
        val a = kotlin.math.abs(sqft)
        if (a < SQFT_PER_ACRE) String.format(Locale.US, "%.0f ft²", sqft)
        else if (a < SQFT_PER_ACRE * 640.0) String.format(Locale.US, "%.2f ac", sqft / SQFT_PER_ACRE)
        else String.format(Locale.US, "%.${decimals}f mi²", squareMeters / (METERS_PER_MILE * METERS_PER_MILE))
    }
}

/** Format a duration in milliseconds as h:mm:ss or m:ss. */
fun formatDuration(ms: Long): String {
    val totalSec = kotlin.math.max(0L, ms) / 1000L
    val h = totalSec / 3600
    val m = (totalSec / 60) % 60
    val sec = totalSec % 60
    return if (h > 0) String.format(Locale.US, "%d:%02d:%02d", h, m, sec)
    else String.format(Locale.US, "%d:%02d", m, sec)
}

/** Format a speed in metres/second using the chosen unit system. */
fun formatSpeed(mps: Double, units: UnitSystem): String {
    if (!mps.isFinite() || mps < 0.0) return "—"
    return if (units == UnitSystem.METRIC) String.format(Locale.US, "%.1f km/h", mps * 3.6)
    else String.format(Locale.US, "%.1f mph", mps * 2.2369363)
}
