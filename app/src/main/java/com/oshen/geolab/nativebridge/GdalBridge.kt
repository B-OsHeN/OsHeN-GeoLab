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
}
