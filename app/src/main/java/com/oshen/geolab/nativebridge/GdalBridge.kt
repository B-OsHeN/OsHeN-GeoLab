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
}
