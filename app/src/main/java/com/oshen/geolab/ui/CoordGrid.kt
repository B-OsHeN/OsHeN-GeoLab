package com.oshen.geolab.ui

import android.graphics.Paint
import android.graphics.PointF
import android.graphics.Typeface
import androidx.compose.foundation.Canvas
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.drawscope.drawIntoCanvas
import androidx.compose.ui.graphics.nativeCanvas
import androidx.compose.ui.platform.LocalDensity
import com.oshen.geolab.crs.CoordFormat
import com.oshen.geolab.crs.Coordinates
import org.maplibre.android.geometry.LatLng
import org.maplibre.android.maps.MapLibreMap
import java.util.Locale
import kotlin.math.abs
import kotlin.math.ceil
import kotlin.math.cos
import kotlin.math.floor
import kotlin.math.log10
import kotlin.math.pow

enum class GridMode(val label: String) {
    OFF("Off"),
    GRATICULE("Lat/lon"),
    UTM("UTM")
}

/**
 * Lightweight coordinate grid drawn on top of the map with Compose Canvas.
 * Uses MapLibre's projection API, so no glyphs or extra style sources are needed:
 *  - GRATICULE: adaptive lat/lon lines with degree labels
 *  - UTM: adaptive easting/northing lines (metres) for the camera's UTM zone
 */
@Composable
fun CoordGridOverlay(
    map: MapLibreMap?,
    mode: GridMode,
    format: CoordFormat,
    camLat: Double,
    camZoom: Double,
    modifier: Modifier = Modifier
) {
    if (map == null || mode == GridMode.OFF) return
    val density = LocalDensity.current.density
    Canvas(modifier) {
        try {
            val projection = map.projection
            val w = size.width
            val h = size.height
            if (w <= 2f || h <= 2f) return@Canvas
            val linePaint = Paint().apply {
                color = android.graphics.Color.argb(120, 232, 163, 61)
                strokeWidth = 1.1f * density
                style = Paint.Style.STROKE
                isAntiAlias = true
            }
            val textPaint = Paint().apply {
                color = android.graphics.Color.argb(240, 242, 233, 218)
                textSize = 10f * density
                isAntiAlias = true
                typeface = Typeface.create(Typeface.MONOSPACE, Typeface.BOLD)
                setShadowLayer(2.5f * density, 0f, 0f, android.graphics.Color.BLACK)
            }

            fun screenOf(lat: Double, lon: Double): PointF {
                val p = projection.toScreenLocation(LatLng(lat, lon))
                return PointF(p.x, p.y)
            }

            drawIntoCanvas { canvas ->
                val nc = canvas.nativeCanvas
                val c00 = projection.fromScreenLocation(PointF(0f, 0f))
                val c10 = projection.fromScreenLocation(PointF(w, 0f))
                val c01 = projection.fromScreenLocation(PointF(0f, h))
                val c11 = projection.fromScreenLocation(PointF(w, h))

                if (mode == GridMode.GRATICULE) {
                    val step = when {
                        camZoom < 2 -> 30.0
                        camZoom < 3 -> 15.0
                        camZoom < 4 -> 10.0
                        camZoom < 5 -> 5.0
                        camZoom < 6 -> 2.0
                        camZoom < 7 -> 1.0
                        camZoom < 8 -> 0.5
                        camZoom < 9 -> 0.25
                        camZoom < 10 -> 0.1
                        camZoom < 11 -> 0.05
                        camZoom < 12 -> 0.02
                        else -> 0.01
                    }
                    val minLat = minOf(c00.latitude, c10.latitude, c01.latitude, c11.latitude).coerceAtLeast(-85.0)
                    val maxLat = maxOf(c00.latitude, c10.latitude, c01.latitude, c11.latitude).coerceAtMost(85.0)
                    var minLon = minOf(c00.longitude, c10.longitude, c01.longitude, c11.longitude)
                    var maxLon = maxOf(c00.longitude, c10.longitude, c01.longitude, c11.longitude)
                    if (maxLon - minLon > 350.0) {
                        minLon = -180.0
                        maxLon = 180.0
                    }
                    val decimals = when {
                        step >= 1.0 -> 0
                        step >= 0.1 -> 1
                        step >= 0.05 -> 2
                        else -> 3
                    }

                    var k = ceil(minLat / step).toInt()
                    val kMax = floor(maxLat / step).toInt()
                    var guard = 0
                    while (k <= kMax && guard < 80) {
                        guard++
                        val lat = k * step
                        val y = screenOf(lat, (minLon + maxLon) / 2.0).y
                        if (y in 0f..h) {
                            nc.drawLine(0f, y, w, y, linePaint)
                            val label = when (format) {
                                CoordFormat.DMS -> Coordinates.formatDms(lat, 0.0).substringBefore(" ") + "N/S"
                                else -> String.format(Locale.US, "%.${decimals}f°%s", abs(lat), if (lat >= 0) "N" else "S")
                            }
                            nc.drawText(label, 5f * density, (y - 3f * density).coerceIn(textPaint.textSize, h - 2f), textPaint)
                        }
                        k++
                    }

                    k = ceil(minLon / step).toInt()
                    val kLonMax = floor(maxLon / step).toInt()
                    guard = 0
                    while (k <= kLonMax && guard < 120) {
                        guard++
                        val lon = k * step
                        val x = screenOf((minLat + maxLat) / 2.0, lon).x
                        if (x in 0f..w) {
                            nc.drawLine(x, 0f, x, h, linePaint)
                            val label = if (format == CoordFormat.DMS) {
                                Coordinates.formatDms(0.0, lon).substringAfter(" ")
                            } else {
                                String.format(Locale.US, "%.${decimals}f°%s", abs(lon), if (lon >= 0) "E" else "W")
                            }
                            nc.drawText(label, (x + 3f * density).coerceAtMost(w - 70f * density), textPaint.textSize + 2f * density, textPaint)
                        }
                        k++
                    }
                } else {
                    drawUtmGrid(nc, density, linePaint, textPaint, projection, w, h, camLat, camZoom, format)
                }
            }
        } catch (_: Throwable) {
        }
    }
}

private fun drawUtmGrid(
    nc: android.graphics.Canvas,
    density: Float,
    linePaint: Paint,
    textPaint: Paint,
    projection: org.maplibre.android.maps.Projection,
    w: Float,
    h: Float,
    camLat: Double,
    camZoom: Double,
    format: CoordFormat
) {
    val p0 = projection.fromScreenLocation(PointF(0f, 0f))
    val p1 = projection.fromScreenLocation(PointF(w, 0f))
    val p2 = projection.fromScreenLocation(PointF(0f, h))
    val p3 = projection.fromScreenLocation(PointF(w, h))
    val corners = listOf(p0, p1, p2, p3)
    val ref = corners[1]
    val uRef = Coordinates.latLonToUtm(ref.latitude, ref.longitude) ?: return
    val zone = uRef.zone
    val north = uRef.north
    if (zone != Coordinates.zoneFor(p0.longitude) && zone != Coordinates.zoneFor(p2.longitude)) {
        // view spans a zone boundary: still draw for the reference zone
    }
    val us = corners.mapNotNull { c -> Coordinates.latLonToUtm(c.latitude, c.longitude) }
    if (us.size < 4) return
    val minE = us.minOf { it.easting }
    val maxE = us.maxOf { it.easting }
    val minN = us.minOf { it.northing }
    val maxN = us.maxOf { it.northing }
    val mPerPx = 40075016.686 * cos(Math.toRadians(camLat.coerceIn(-85.0, 85.0))) /
        (512.0 * 2.0.pow(camZoom) * density)
    var step = niceMetres(mPerPx * 130.0)
    var eCount = ((maxE - minE) / step).toInt()
    var nCount = ((maxN - minN) / step).toInt()
    var tries = 0
    while ((eCount > 28 || nCount > 28) && tries < 8) {
        step = niceMetres(step * 2.0)
        eCount = ((maxE - minE) / step).toInt()
        nCount = ((maxN - minN) / step).toInt()
        tries++
    }

    val path = android.graphics.Path()
    val samples = 8
    var e = ceil(minE / step) * step
    var guard = 0
    while (e <= maxE && guard < 60) {
        guard++
        path.reset()
        var first = true
        var lastX = 0f
        var lastY = 0f
        for (s in 0..samples) {
            val n = minN + (maxN - minN) * s / samples
            val ll = Coordinates.utmToLatLon(zone, north, e, n) ?: continue
            val sp = projection.toScreenLocation(LatLng(ll.first, ll.second))
            if (first) {
                path.moveTo(sp.x, sp.y)
                first = false
            } else {
                path.lineTo(sp.x, sp.y)
            }
            lastX = sp.x
            lastY = sp.y
        }
        if (!first) {
            nc.drawPath(path, linePaint)
            if (lastX in 0f..w && lastY in 0f..h) {
                val label = if (format == CoordFormat.MGRS) {
                    String.format(Locale.US, "E%.0f", e)
                } else {
                    String.format(Locale.US, "%.0f E", e)
                }
                nc.drawText(label, (lastX + 3f * density).coerceAtMost(w - 60f * density), (lastY - 4f * density).coerceAtLeast(textPaint.textSize), textPaint)
            }
        }
        e += step
    }

    var n = ceil(minN / step) * step
    guard = 0
    while (n <= maxN && guard < 70) {
        guard++
        path.reset()
        var first = true
        var lastX = 0f
        var lastY = 0f
        for (s in 0..samples) {
            val ee = minE + (maxE - minE) * s / samples
            val ll = Coordinates.utmToLatLon(zone, north, ee, n) ?: continue
            val sp = projection.toScreenLocation(LatLng(ll.first, ll.second))
            if (first) {
                path.moveTo(sp.x, sp.y)
                first = false
            } else {
                path.lineTo(sp.x, sp.y)
            }
            lastX = sp.x
            lastY = sp.y
        }
        if (!first) {
            nc.drawPath(path, linePaint)
            if (lastX in 0f..w && lastY in 0f..h) {
                val label = if (format == CoordFormat.MGRS) {
                    String.format(Locale.US, "N%.0f", n)
                } else {
                    String.format(Locale.US, "%.0f N", n)
                }
                nc.drawText(label, 5f * density, (lastY - 4f * density).coerceAtLeast(textPaint.textSize), textPaint)
            }
        }
        n += step
    }
}

private fun niceMetres(raw: Double): Double {
    if (raw <= 0.0 || !raw.isFinite()) return 1000.0
    val exp = floor(log10(raw))
    val base = 10.0.pow(exp)
    val f = raw / base
    val nice = when {
        f >= 5.0 -> 5.0
        f >= 2.0 -> 2.0
        else -> 1.0
    }
    return nice * base
}
