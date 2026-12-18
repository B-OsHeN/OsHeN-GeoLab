package com.oshen.geolab.crs

import com.oshen.geolab.nativebridge.GdalBridge
import org.json.JSONObject
import java.util.Locale
import kotlin.math.abs
import kotlin.math.cos
import kotlin.math.floor
import kotlin.math.pow
import kotlin.math.sin
import kotlin.math.sqrt
import kotlin.math.tan

enum class CoordFormat(val label: String) {
    DD("DD"), DMS("DMS"), UTM("UTM"), MGRS("MGRS"), EPSG("EPSG")
}

data class UtmCoord(val zone: Int, val north: Boolean, val band: Char, val easting: Double, val northing: Double)

data class ParsedCoordinate(val lat: Double, val lon: Double, val note: String)

/**
 * Global coordinate utilities (WGS84 datum): UTM forward/inverse, MGRS, DD/DMS formatting,
 * and free-form coordinate parsing. Works anywhere on Earth; no network, no study-area assumptions.
 */
object Coordinates {
    private const val A = 6378137.0
    private const val F = 1.0 / 298.257223563
    private const val E2 = F * (2.0 - F)
    private const val EP2 = E2 / (1.0 - E2)
    private const val K0 = 0.9996

    private const val USABLE = "ABCDEFGHJKLMNPQRSTUVWXYZ"
    private const val BANDS = "CDEFGHJKLMNPQRSTUVWX"

    private val MIN_NORTHING: Map<Char, Double> = mapOf(
        'C' to 1100000.0, 'D' to 2000000.0, 'E' to 2800000.0, 'F' to 3700000.0,
        'G' to 4600000.0, 'H' to 5500000.0, 'J' to 6400000.0, 'K' to 7300000.0,
        'L' to 8200000.0, 'M' to 9100000.0, 'N' to 0.0, 'P' to 800000.0,
        'Q' to 1700000.0, 'R' to 2600000.0, 'S' to 3500000.0, 'T' to 4400000.0,
        'U' to 5300000.0, 'V' to 6200000.0, 'W' to 7000000.0, 'X' to 7900000.0
    )

    // ---------------------------------------------------------------- UTM zone

    fun zoneFor(lon: Double): Int {
        val l = ((lon + 180.0) % 360.0 + 360.0) % 360.0
        return (floor(l / 6.0).toInt() + 1).coerceIn(1, 60)
    }

    fun zoneAndBand(lat: Double, lon: Double): Pair<Int, Char>? {
        if (lat < -80.0 || lat >= 84.0) return null
        var zone = zoneFor(lon)
        // Norway exception
        if (lat >= 56.0 && lat < 64.0 && lon >= 3.0 && lon < 12.0) zone = 32
        // Svalbard exceptions
        if (lat >= 72.0 && lat < 84.0) {
            zone = when {
                lon >= 0.0 && lon < 9.0 -> 31
                lon >= 9.0 && lon < 21.0 -> 33
                lon >= 21.0 && lon < 33.0 -> 35
                lon >= 33.0 && lon < 42.0 -> 37
                else -> zone
            }
        }
        val band = BANDS[((lat + 80.0) / 8.0).toInt().coerceIn(0, 19)]
        return zone to band
    }

    // ------------------------------------------------------------ UTM forward

    fun latLonToUtm(lat: Double, lon: Double): UtmCoord? {
        val (zone, band) = zoneAndBand(lat, lon) ?: return null
        val latR = Math.toRadians(lat)
        val lonR = Math.toRadians(lon)
        val lon0 = Math.toRadians(6.0 * zone - 183.0)
        val sinLat = sin(latR)
        val cosLat = cos(latR)
        val tanLat = tan(latR)
        val n = A / sqrt(1.0 - E2 * sinLat * sinLat)
        val t = tanLat * tanLat
        val c = EP2 * cosLat * cosLat
        val a = cosLat * (lonR - lon0)
        val m = A * (
            (1.0 - E2 / 4.0 - 3.0 * E2 * E2 / 64.0 - 5.0 * E2 * E2 * E2 / 256.0) * latR -
                (3.0 * E2 / 8.0 + 3.0 * E2 * E2 / 32.0 + 45.0 * E2 * E2 * E2 / 1024.0) * sin(2.0 * latR) +
                (15.0 * E2 * E2 / 256.0 + 45.0 * E2 * E2 * E2 / 1024.0) * sin(4.0 * latR) -
                (35.0 * E2 * E2 * E2 / 3072.0) * sin(6.0 * latR)
            )
        val easting = K0 * n * (
            a + (1.0 - t + c) * a.pow(3) / 6.0 +
                (5.0 - 18.0 * t + t * t + 72.0 * c - 58.0 * EP2) * a.pow(5) / 120.0
            ) + 500000.0
        var northing = K0 * (
            m + n * tanLat * (
                a * a / 2.0 +
                    (5.0 - t + 9.0 * c + 4.0 * c * c) * a.pow(4) / 24.0 +
                    (61.0 - 58.0 * t + t * t + 600.0 * c - 330.0 * EP2) * a.pow(6) / 720.0
                )
            )
        val north = band >= 'N'
        if (!north) northing += 10000000.0
        return UtmCoord(zone, north, band, easting, northing)
    }

    // ------------------------------------------------------------ UTM inverse

    fun utmToLatLon(zone: Int, north: Boolean, easting: Double, northing: Double): Pair<Double, Double>? {
        if (zone !in 1..60) return null
        val x = easting - 500000.0
        val y = if (north) northing else northing - 10000000.0
        val m = y / K0
        val mu = m / (A * (1.0 - E2 / 4.0 - 3.0 * E2 * E2 / 64.0 - 5.0 * E2 * E2 * E2 / 256.0))
        val e1 = (1.0 - sqrt(1.0 - E2)) / (1.0 + sqrt(1.0 - E2))
        val phi1 = mu +
            (3.0 * e1 / 2.0 - 27.0 * e1.pow(3) / 32.0) * sin(2.0 * mu) +
            (21.0 * e1 * e1 / 16.0 - 55.0 * e1.pow(4) / 32.0) * sin(4.0 * mu) +
            (151.0 * e1.pow(3) / 96.0) * sin(6.0 * mu) +
            (1097.0 * e1.pow(4) / 512.0) * sin(8.0 * mu)
        val sinPhi = sin(phi1)
        val cosPhi = cos(phi1)
        val tanPhi = tan(phi1)
        val c1 = EP2 * cosPhi * cosPhi
        val t1 = tanPhi * tanPhi
        val n1 = A / sqrt(1.0 - E2 * sinPhi * sinPhi)
        val r1 = A * (1.0 - E2) / (1.0 - E2 * sinPhi * sinPhi).pow(1.5)
        val d = x / (n1 * K0)
        val lat = phi1 - (n1 * tanPhi / r1) * (
            d * d / 2.0 -
                (5.0 + 3.0 * t1 + 10.0 * c1 - 4.0 * c1 * c1 - 9.0 * EP2) * d.pow(4) / 24.0 +
                (61.0 + 90.0 * t1 + 298.0 * c1 + 45.0 * t1 * t1 - 252.0 * EP2 - 3.0 * c1 * c1) * d.pow(6) / 720.0
            )
        val lon = Math.toRadians(6.0 * zone - 183.0) + (
            d -
                (1.0 + 2.0 * t1 + c1) * d.pow(3) / 6.0 +
                (5.0 - 2.0 * c1 + 28.0 * t1 - 3.0 * c1 * c1 + 8.0 * EP2 + 24.0 * t1 * t1) * d.pow(5) / 120.0
            ) / cosPhi
        return Math.toDegrees(lat) to Math.toDegrees(lon)
    }

    // -------------------------------------------------------------------- MGRS

    fun latLonToMgrs(lat: Double, lon: Double): String? {
        val u = latLonToUtm(lat, lon) ?: return null
        val set = (u.zone - 1) % 3
        val colOrigin = when (set) {
            0 -> USABLE.indexOf('A')
            1 -> USABLE.indexOf('J')
            else -> USABLE.indexOf('S')
        }
        val col = floor(u.easting / 100000.0).toInt().coerceIn(1, 8)
        val colLetter = USABLE[(colOrigin + col - 1) % 24]
        val rowOrigin = if (set == 1) USABLE.indexOf('F') else USABLE.indexOf('A')
        val row = floor(u.northing / 100000.0).toInt() % 20
        val rowLetter = USABLE[(rowOrigin + row) % 24]
        val e = floor(u.easting % 100000.0).toInt().coerceIn(0, 99999)
        val n = floor(u.northing % 100000.0).toInt().coerceIn(0, 99999)
        return String.format(Locale.US, "%d%c%c%c%05d%05d", u.zone, u.band, colLetter, rowLetter, e, n)
    }

    fun mgrsToLatLon(mgrsRaw: String): Pair<Double, Double>? {
        val s = mgrsRaw.uppercase().replace(Regex("[\\s,;]+"), "")
        val m = Regex("^(\\d{1,2})([C-HJ-NP-X])([A-HJ-NP-Z])([A-HJ-NP-V])(\\d{1,10})$").matchEntire(s) ?: return null
        val zone = m.groupValues[1].toInt()
        if (zone !in 1..60) return null
        val band = m.groupValues[2][0]
        val sqCol = m.groupValues[3][0]
        val sqRow = m.groupValues[4][0]
        val digits = m.groupValues[5]
        if (digits.isEmpty() || digits.length % 2 != 0) return null
        val precision = digits.length / 2
        if (precision > 5) return null
        val scale = 10.0.pow(5 - precision)
        val eDigits = digits.substring(0, precision).toDouble() * scale
        val nDigits = digits.substring(precision).toDouble() * scale

        val set = (zone - 1) % 3
        val colOrigin = when (set) {
            0 -> USABLE.indexOf('A')
            1 -> USABLE.indexOf('J')
            else -> USABLE.indexOf('S')
        }
        val colIdx = (USABLE.indexOf(sqCol) - colOrigin + 24) % 24
        if (colIdx !in 0..7) return null
        val rowOrigin = if (set == 1) USABLE.indexOf('F') else USABLE.indexOf('A')
        val rowSeq = (0 until 20).map { USABLE[(rowOrigin + it) % 24] }
        val rowIdx = rowSeq.indexOf(sqRow)
        if (rowIdx < 0) return null

        val easting = (colIdx + 1) * 100000.0 + eDigits
        var northing = rowIdx * 100000.0 + nDigits
        val minN = MIN_NORTHING[band] ?: return null
        while (northing < minN) northing += 2000000.0
        val north = band >= 'N'
        val ll = utmToLatLon(zone, north, easting, northing) ?: return null
        if (ll.first < -90.0 || ll.first > 90.0) return null
        return ll
    }

    // -------------------------------------------------------------- formatting

    fun formatDd(lat: Double, lon: Double): String = String.format(
        Locale.US, "%.6f° %s, %.6f° %s",
        abs(lat), if (lat >= 0) "N" else "S", abs(lon), if (lon >= 0) "E" else "W"
    )

    fun formatDms(lat: Double, lon: Double): String =
        dmsPart(lat, if (lat >= 0) "N" else "S") + " " + dmsPart(lon, if (lon >= 0) "E" else "W")

    private fun dmsPart(value: Double, hemi: String): String {
        var d = floor(abs(value)).toInt()
        val mFull = (abs(value) - d) * 60.0
        var m = floor(mFull).toInt()
        var s = Math.round((mFull - m) * 60.0 * 10.0) / 10.0
        if (s >= 60.0) {
            s = 0.0
            m += 1
            if (m >= 60) {
                m = 0
                d += 1
            }
        }
        return String.format(Locale.US, "%d°%02d'%04.1f\"%s", d, m, s, hemi)
    }

    fun formatUtm(lat: Double, lon: Double): String? {
        val u = latLonToUtm(lat, lon) ?: return null
        return String.format(Locale.US, "%d%c %.0f E %.0f N", u.zone, u.band, u.easting, u.northing)
    }

    fun toCrsString(lon: Double, lat: Double, crs: String): String? {
        val x = transformToCrs(lon, lat, crs) ?: return null
        return String.format(Locale.US, "%.3f E, %.3f N · %s", x.first, x.second, crs)
    }

    fun format(lat: Double, lon: Double, fmt: CoordFormat, customCrs: String?): String = when (fmt) {
        CoordFormat.DD -> formatDd(lat, lon)
        CoordFormat.DMS -> formatDms(lat, lon)
        CoordFormat.UTM -> formatUtm(lat, lon) ?: "Polar area (no UTM) · " + formatDd(lat, lon)
        CoordFormat.MGRS -> latLonToMgrs(lat, lon) ?: "Polar area (no MGRS) · " + formatDd(lat, lon)
        CoordFormat.EPSG -> customCrs?.let { toCrsString(lon, lat, it) } ?: formatDd(lat, lon)
    }

    // ------------------------------------------------------- PROJ (JNI) bridge

    fun transformToCrs(lon: Double, lat: Double, crs: String): Pair<Double, Double>? {
        return try {
            val o = JSONObject(GdalBridge.crsTransform(lon, lat, crs, false))
            if (!o.optBoolean("ok")) null else o.getDouble("x") to o.getDouble("y")
        } catch (_: Throwable) {
            null
        }
    }

    fun transformFromCrs(x: Double, y: Double, crs: String): Pair<Double, Double>? {
        return try {
            val o = JSONObject(GdalBridge.crsTransform(x, y, crs, true))
            if (!o.optBoolean("ok")) null else o.getDouble("y") to o.getDouble("x") // lat, lon
        } catch (_: Throwable) {
            null
        }
    }

    /** Returns null if the CRS string is unknown to PROJ. */
    fun validateCrs(crs: String): Boolean {
        // Try a few points in both directions; some CRSs reject points outside their domain.
        val probes = listOf(
            Triple(0.0, 0.0, false),
            Triple(10.0, 45.0, false),
            Triple(500000.0, 5000000.0, true),
            Triple(500000.0, 5000000.0, false),
            Triple(0.0, 0.0, true)
        )
        for ((x, y, inv) in probes) {
            try {
                if (JSONObject(GdalBridge.crsTransform(x, y, crs, inv)).optBoolean("ok")) return true
            } catch (_: Throwable) {
            }
        }
        return false
    }

    // ----------------------------------------------------------------- parsing

    private val dmsRegex = Regex("""([+-]?\d+(?:\.\d+)?)\s*°\s*(?:(\d+(?:\.\d+)?)\s*['′’]\s*)?(?:(\d+(?:\.\d+)?)\s*["″”]\s*)?([NSEWnsew])?""")
    private val ddRe = Regex("""^\s*([NSEWnsew])?\s*([+-]?\d+(?:\.\d+)?)\s*°?\s*([NSEWnsew])?\s*[,;\s]+\s*([NSEWnsew])?\s*([+-]?\d+(?:\.\d+)?)\s*°?\s*([NSEWnsew])?\s*$""")
    private val utmRe = Regex("""^(\d{1,2})\s*([C-Xc-x])\s*[,;\s]\s*(-?\d+(?:\.\d+)?)\s*[,;\s]\s*(-?\d+(?:\.\d+)?)\s*$""")
    private val mgrsRe = Regex("""^(\d{1,2})([C-HJ-NP-X])([A-HJ-NP-Z])([A-HJ-NP-V])(\d{1,10})$""")
    private val epsgRe = Regex("""^\s*(EPSG:\d{3,6})\s*[,;\s]*(.+)$""", RegexOption.IGNORE_CASE)

    /**
     * Parse free-form coordinates. Accepts:
     *  - DD: "30.123 -5.456", "30.123°N, 5.456°W"
     *  - DMS: "30°07'24\"N 5°27'21\"W"
     *  - UTM: "29N 456789 3345678" (band letter or N/S hemisphere)
     *  - MGRS: "29SND1234567890" or spaced
     *  - EPSG: "EPSG:32629 456789 3345678" (x easting, y northing; or lon/lat for geographic CRS)
     */
    fun parse(input: String): ParsedCoordinate? {
        val raw = input.trim()
        if (raw.isEmpty()) return null

        epsgRe.matchEntire(raw)?.let { m ->
            val crs = m.groupValues[1].uppercase()
            val nums = Regex("""[+-]?\d+(?:\.\d+)?""").findAll(m.groupValues[2]).map { it.value.toDouble() }.toList()
            if (nums.size >= 2) {
                val ll = transformFromCrs(nums[0], nums[1], crs) ?: return null
                if (ll.first in -90.0..90.0 && ll.second in -180.0..180.0) {
                    return ParsedCoordinate(ll.first, ll.second, "from $crs")
                }
            }
            return null
        }

        val compact = raw.uppercase().replace(Regex("[\\s,;]+"), "")
        mgrsRe.matchEntire(compact)?.let { _ ->
            mgrsToLatLon(compact)?.let { ll ->
                if (ll.first in -90.0..90.0) return ParsedCoordinate(ll.first, ll.second, "from MGRS")
            }
        }

        utmRe.matchEntire(raw)?.let { m ->
            val zone = m.groupValues[1].toInt()
            val letter = m.groupValues[2].uppercase()[0]
            val easting = m.groupValues[3].toDouble()
            val northing = m.groupValues[4].toDouble()
            if (zone in 1..60) {
                val north = if (letter == 'N') true else if (letter == 'S') false else letter >= 'N'
                if (easting in 100000.0..900000.0 && northing in 0.0..10000000.0) {
                    utmToLatLon(zone, north, easting, northing)?.let { ll ->
                        return ParsedCoordinate(ll.first, ll.second, "from UTM ${zone}${letter}")
                    }
                }
            }
        }

        if (raw.contains("°")) {
            val parts = dmsRegex.findAll(raw).mapNotNull { m ->
                val deg = m.groupValues[1].toDoubleOrNull() ?: return@mapNotNull null
                val min = m.groupValues[2].toDoubleOrNull() ?: 0.0
                val sec = m.groupValues[3].toDoubleOrNull() ?: 0.0
                val hemi = m.groupValues[4].uppercase().firstOrNull()
                var v = abs(deg) + min / 60.0 + sec / 3600.0
                if (deg < 0) v = -v
                if (hemi == 'S' || hemi == 'W') v = -abs(v)
                if (hemi == 'N' || hemi == 'E') v = abs(v)
                Triple(v, hemi, true)
            }.toList()
            if (parts.size >= 2) {
                var lat = parts[0].first
                var lon = parts[1].first
                val h0 = parts[0].second
                val h1 = parts[1].second
                if ((h0 == 'E' || h0 == 'W') && (h1 == 'N' || h1 == 'S')) {
                    val t = lat; lat = lon; lon = t
                }
                if (lat in -90.0..90.0 && lon in -180.0..180.0) {
                    return ParsedCoordinate(lat, lon, "from DMS")
                }
            }
        }

        ddRe.matchEntire(raw)?.let { m ->
            var h1 = m.groupValues[1].uppercase().firstOrNull()
            var v1 = m.groupValues[2].toDouble()
            var h2 = m.groupValues[3].uppercase().firstOrNull() ?: m.groupValues[4].uppercase().firstOrNull()
            var v2 = m.groupValues[5].toDouble()
            var hLast = m.groupValues[6].uppercase().firstOrNull()
            if (h2 == null) h2 = hLast
            if (h1 != null) {
                if (h1 == 'S' || h1 == 'W') v1 = -abs(v1)
                if (h1 == 'N' || h1 == 'E') v1 = abs(v1)
            }
            if (h2 != null) {
                if (h2 == 'S' || h2 == 'W') v2 = -abs(v2)
                if (h2 == 'N' || h2 == 'E') v2 = abs(v2)
            }
            var lat = v1
            var lon = v2
            val firstIsLon = (h1 == 'E' || h1 == 'W') || (h2 == 'N' || h2 == 'S')
            if (firstIsLon && h1 != null && h2 != null) {
                lat = v2; lon = v1
            }
            if (lat in -90.0..90.0 && lon in -180.0..180.0) {
                return ParsedCoordinate(lat, lon, "from DD")
            }
        }
        return null
    }
}
