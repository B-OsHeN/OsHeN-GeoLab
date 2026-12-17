#include <jni.h>

#include <string>

#include <gdal.h>
#include <cpl_error.h>
#include <cpl_string.h>

extern "C" JNIEXPORT jstring JNICALL
Java_com_oshen_geolab_nativebridge_GdalBridge_gdalVersion(JNIEnv *env, jobject) {
    const char *v = GDALVersionInfo("RELEASE_NAME");
    return env->NewStringUTF(v ? v : "unknown");
}

extern "C" JNIEXPORT jstring JNICALL
Java_com_oshen_geolab_nativebridge_GdalBridge_fileInfo(JNIEnv *env, jobject, jstring jpath) {
    if (jpath == nullptr) return env->NewStringUTF("no path");
    const char *path = env->GetStringUTFChars(jpath, nullptr);
    if (path == nullptr) return env->NewStringUTF("no path");

    GDALAllRegister();
    GDALDatasetH ds = GDALOpenEx(
        path,
        GDAL_OF_READONLY | GDAL_OF_RASTER | GDAL_OF_VECTOR | GDAL_OF_VERBOSE_ERROR,
        nullptr, nullptr, nullptr);

    std::string out;
    if (ds == nullptr) {
        const char *msg = CPLGetLastErrorMsg();
        out = std::string("cannot open (") + (msg ? msg : "unknown error") + ")";
    } else {
        const char *drv = GDALGetDescription(GDALGetDatasetDriver(ds));
        int w = GDALGetRasterXSize(ds);
        int h = GDALGetRasterYSize(ds);
        int nb = GDALGetRasterCount(ds);
        int nl = GDALDatasetGetLayerCount(ds);
        out = std::string(drv ? drv : "?");
        if (nb > 0) {
            out += " | " + std::to_string(w) + " x " + std::to_string(h) +
                   " px | " + std::to_string(nb) + " band" + (nb == 1 ? "" : "s");
            double gt[6];
            if (GDALGetGeoTransform(ds, gt) == CE_None) {
                out += " | georef ok";
            }
        }
        if (nl > 0) {
            out += " | " + std::to_string(nl) + " layer" + (nl == 1 ? "" : "s");
            for (int i = 0; i < nl && i < 4; i++) {
                OGRLayerH layer = GDALDatasetGetLayer(ds, i);
                if (layer == nullptr) continue;
                const char *lname = OGR_L_GetName(layer);
                out += " [" + std::string(lname ? lname : "?") +
                       ": " + std::to_string(OGR_L_GetFeatureCount(layer, TRUE)) + "]";
            }
        }
        GDALClose(ds);
    }

    env->ReleaseStringUTFChars(jpath, path);
    return env->NewStringUTF(out.c_str());
}
