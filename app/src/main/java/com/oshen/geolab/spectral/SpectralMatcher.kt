package com.oshen.geolab.spectral

import android.content.Context
import android.database.sqlite.SQLiteDatabase
import com.oshen.geolab.nativebridge.GdalBridge
import java.io.File
import java.nio.ByteBuffer
import java.nio.ByteOrder
import java.util.Locale
import kotlin.math.abs

/** Common sensor band-centre wavelengths (micrometres), one preset per instrument. */
enum class SensorPreset(val label: String, val wavelengths: List<Float>) {
    ASTER(
        "ASTER 07XT (9 bands)",
        listOf(0.560f, 0.660f, 0.807f, 1.650f, 2.165f, 2.205f, 2.260f, 2.330f, 2.395f)
    ),
    LANDSAT89(
        "Landsat 8/9 OLI (7 bands)",
        listOf(0.443f, 0.482f, 0.561f, 0.655f, 0.865f, 1.609f, 2.201f)
    ),
    SENTINEL2(
        "Sentinel-2 MSI (12 bands)",
        listOf(0.443f, 0.490f, 0.560f, 0.665f, 0.705f, 0.740f, 0.783f, 0.842f, 0.865f, 0.945f, 1.610f, 2.190f)
    )
}

private const val GRID_MIN = 0.40f
private const val GRID_STEP = 0.01f
private const val LIB_BANDS = 211

data class LibrarySpectrum(val id: Int, val name: String, val chapter: String, val instrument: String, val refl: FloatArray)
data class SamHit(val name: String, val chapter: String, val angleDeg: Double)

private fun libraryFile(context: Context): File {
    val out = File(context.cacheDir, "spectral.db")
    if (!out.exists() || out.length() < 1000) {
        context.assets.open("spectral.db").use { input -> out.outputStream().use { input.copyTo(it) } }
    }
    return out
}

fun loadLibrary(context: Context): List<LibrarySpectrum> {
    val db = SQLiteDatabase.openDatabase(libraryFile(context).absolutePath, null, SQLiteDatabase.OPEN_READONLY)
    val list = ArrayList<LibrarySpectrum>(1600)
    db.rawQuery("SELECT id,name,chapter,instrument,refl FROM spectra ORDER BY chapter,name", null).use { c ->
        while (c.moveToNext()) {
            val blob = c.getBlob(4) ?: continue
            val fb = ByteBuffer.wrap(blob).order(ByteOrder.LITTLE_ENDIAN).asFloatBuffer()
            val refl = FloatArray(fb.remaining())
            fb.get(refl)
            if (refl.size == LIB_BANDS) {
                list.add(LibrarySpectrum(c.getInt(0), c.getString(1), c.getString(2), c.getString(3), refl))
            }
        }
    }
    db.close()
    return list
}

/** Linear interpolation of a library spectrum (0.40..2.50 um, 0.01 um step) at given wavelengths. */
private fun sampleAt(refl: FloatArray, wl: Float): Float {
    val pos = (wl - GRID_MIN) / GRID_STEP
    val i0 = pos.toInt().coerceIn(0, LIB_BANDS - 2)
    val t = (pos - i0).coerceIn(0f, 1f)
    return refl[i0] * (1f - t) + refl[i0 + 1] * t
}

/**
 * SAM match of the raster's mean spectrum against the bundled USGS v7 library.
 * Uses the first k bands of the raster with the first k sensor wavelengths (k = min(nBands, sensor.wl)).
 */
fun matchSceneSpectrum(context: Context, rasterPath: String, sensor: SensorPreset): List<SamHit> {
    val mean = GdalBridge.rasterMeanSpectrum(rasterPath) ?: return emptyList()
    if (mean.isEmpty()) return emptyList()
    val sensorWl = sensor.wavelengths
    val k = minOf(mean.size, sensorWl.size)
    val query = FloatArray(k) { i -> mean[i] }
    val entries = loadLibrary(context)
    val libFlat = FloatArray(entries.size * k)
    for ((idx, e) in entries.withIndex()) {
        val base = idx * k
        for (b in 0 until k) libFlat[base + b] = sampleAt(e.refl, sensorWl[b])
    }
    val angles = GdalBridge.samMatch(query, libFlat, entries.size) ?: return emptyList()
    val hits = entries.indices.map { i ->
        SamHit(entries[i].name.substringBeforeLast(" ").trim(), entries[i].chapter, angles[i].toDouble())
    }.sortedBy { it.angleDeg }
    return hits.take(10)
}

/** Continuum-removed spectrum of the scene mean on the sensor's band grid (absorption features). */
fun continuumRemovedMean(context: Context, rasterPath: String, sensor: SensorPreset): FloatArray? {
    val mean = GdalBridge.rasterMeanSpectrum(rasterPath) ?: return null
    val k = minOf(mean.size, sensor.wavelengths.size)
    if (k < 3) return null
    return GdalBridge.continuumRemoved(mean.copyOf(k), sensor.wavelengths.take(k).toFloatArray())
}

fun formatHits(sensor: SensorPreset, hits: List<SamHit>): String {
    if (hits.isEmpty()) return "No match — need a raster with at least 2 bands and enough valid pixels."
    val sb = StringBuilder()
    sb.append(String.format(Locale.US, "Top matches · %s · SAM angle (lower = closer)\n", sensor.label))
    hits.forEachIndexed { i, h ->
        sb.append(String.format(Locale.US, "%d. %.2f°  %s  [%s]\n", i + 1, h.angleDeg, h.name, h.chapter))
    }
    return sb.toString().trim()
}

@Suppress("unused")
private fun almostEqual(a: Float, b: Float) = abs(a - b) < 1e-6f
