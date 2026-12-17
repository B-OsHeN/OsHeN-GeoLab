package com.oshen.geolab.nativebridge

/**
 * Thin JNI wrapper around libgdalbridge.so (GDAL 3.12 + PROJ + GEOS + SQLite,
 * built statically for arm64-v8a in CI).
 */
object GdalBridge {
    init {
        System.loadLibrary("gdalbridge")
    }

    external fun gdalVersion(): String
    external fun fileInfo(path: String): String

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
