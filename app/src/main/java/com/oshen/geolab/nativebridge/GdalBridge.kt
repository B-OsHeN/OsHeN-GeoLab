package com.oshen.geolab.nativebridge

import android.content.Context
import java.io.File

/**
 * Thin JNI wrapper around libgdalbridge.so (GDAL 3.12 + PROJ + GEOS + SQLite,
 * built statically for arm64-v8a in CI).
 */
object GdalBridge {
    init {
        System.loadLibrary("gdalbridge")
    }

    @Volatile
    private var projReady = false

    /**
     * Extract bundled PROJ data (proj.db) from assets to app files and point PROJ at it.
     * Must be called once before any CRS/GDAL operation. Safe to call repeatedly.
     */
    fun initProj(context: Context) {
        if (projReady) return
        synchronized(this) {
            if (projReady) return
            try {
                val app = context.applicationContext
                val dir = File(app.filesDir, "proj").apply { mkdirs() }
                val db = File(dir, "proj.db")
                if (!db.exists() || db.length() == 0L) {
                    val names = try { app.assets.list("proj") } catch (_: Throwable) { null } ?: emptyArray()
                    for (name in names) {
                        try {
                            app.assets.open("proj/$name").use { input ->
                                File(dir, name).outputStream().use { out -> input.copyTo(out) }
                            }
                        } catch (_: Throwable) {
                        }
                    }
                }
                if (db.exists() && db.length() > 0L) {
                    setProjDataDir(dir.absolutePath)
                }
            } catch (_: Throwable) {
            }
            projReady = true
        }
    }

    external fun gdalVersion(): String
    external fun fileInfo(path: String): String

    /** Point PROJ at a directory that contains proj.db. */
    external fun setProjDataDir(dir: String)

    /**
     * Transform a point between WGS84 and `target` (any "EPSG:xxxx" or PROJ string).
     * inverse=false: (x=lon, y=lat) WGS84 -> target x,y. inverse=true: target x,y -> (x=lon, y=lat) WGS84.
     * Returns {"ok":true,"x":..,"y":..} or {"ok":false,"error":".."}.
     */
    external fun crsTransform(x: Double, y: Double, target: String, inverse: Boolean): String

    /** First vector layer as a WGS84 GeoJSON FeatureCollection wrapped in a JSON envelope, or {"ok":false}. */
    external fun vectorGeoJson(path: String, maxFeatures: Int): String

    /** Renders a stretched preview PNG (<=1024 px) + WGS84 corners/bounds as JSON, or {"ok":false,"error":...}. */
    external fun rasterPng(path: String, outPng: String): String

    /**
     * M2 raster analysis: band-math expression (B1..Bn, + - * / ^, sqrt/abs/log/exp)
     * or "hillshade" / "slope" on band 1. Writes a PNG preview, returns
     * {"ok":true,"corners":[...],"bounds":[...],"stats":{"min","max","mean","std","p2","p98","valid"}}.
     */
    external fun analyzeRaster(path: String, formula: String, outPng: String): String

    /**
     * M3 full-resolution export to a GeoTIFF (Float32, LZW, tiled, same CRS/geotransform,
     * nodata -9999). Returns {"ok":true,"path","width","height","valid","stats":{min,max,mean}}.
     */
    external fun exportRaster(path: String, formula: String, outTif: String): String

    /** Mean (valid pixels) value of every band of a raster, sampled on a stride grid. */
    external fun rasterMeanSpectrum(path: String): FloatArray?

    /** Spectral Angle Mapper (Rust core): angles in degrees for nlib library rows of n bands. */
    external fun samMatch(spectrum: FloatArray, library: FloatArray, nlib: Int): FloatArray?

    /** Continuum removal (Rust core): spectrum divided by its upper convex hull. */
    external fun continuumRemoved(spectrum: FloatArray, wavelengths: FloatArray): FloatArray?

    /** PCA (Rust core) on npix x nbands row-major data; returns JSON eigenvalues/loadings/scores. */
    external fun pcaRun(data: FloatArray, npix: Int, nbands: Int, ncomp: Int): String

    /** PCA composite preview (PC1->R, PC2->G, PC3->B) written as PNG; returns corners/bounds/variance JSON. */
    external fun pcaPreview(path: String, outPng: String): String
}
