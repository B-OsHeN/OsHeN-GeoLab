#include <jni.h>

#include <algorithm>
#include <cmath>
#include <cstdio>
#include <cstring>
#include <string>
#include <vector>

#include <gdal.h>
#include <cpl_error.h>
#include <cpl_string.h>
#include <cpl_vsi.h>
#include <ogr_api.h>
#include <ogr_srs_api.h>

static std::string jstr(JNIEnv *env, jstring s) {
    if (s == nullptr) return std::string();
    const char *c = env->GetStringUTFChars(s, nullptr);
    std::string out = c ? c : "";
    if (c) env->ReleaseStringUTFChars(s, c);
    return out;
}

static std::string jsonEscape(const char *s) {
    std::string out;
    if (!s) return out;
    for (const unsigned char *p = (const unsigned char *) s; *p; ++p) {
        switch (*p) {
            case '"': out += "\\\""; break;
            case '\\': out += "\\\\"; break;
            case '\n': out += "\\n"; break;
            case '\r': out += "\\r"; break;
            case '\t': out += "\\t"; break;
            default:
                if (*p < 0x20) {
                    char buf[8];
                    snprintf(buf, sizeof(buf), "\\u%04x", *p);
                    out += buf;
                } else {
                    out += (char) *p;
                }
        }
    }
    return out;
}

static std::string fmtNum(double v) {
    if (!std::isfinite(v)) return "0";
    char buf[64];
    snprintf(buf, sizeof(buf), "%.7f", v);
    std::string s = buf;
    // trim trailing zeros
    size_t dot = s.find('.');
    if (dot != std::string::npos) {
        size_t end = s.find_last_not_of('0');
        if (end == dot) end--;
        s.erase(end + 1);
    }
    return s;
}

static OGRCoordinateTransformationH makeToWgs84(OGRSpatialReferenceH src) {
    if (src == nullptr) return nullptr;
    OGRSpatialReferenceH s = OSRClone(src);
    if (s == nullptr) return nullptr;
    OSRSetAxisMappingStrategy(s, OAMS_TRADITIONAL_GIS_ORDER);
    OGRSpatialReferenceH d = OSRNewSpatialReference(nullptr);
    OSRSetFromUserInput(d, "EPSG:4326");
    OSRSetAxisMappingStrategy(d, OAMS_TRADITIONAL_GIS_ORDER);
    OGRCoordinateTransformationH ct = OGRCreateCoordinateTransformation(s, d);
    OSRDestroySpatialReference(s);
    OSRDestroySpatialReference(d);
    return ct;
}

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

extern "C" JNIEXPORT jstring JNICALL
Java_com_oshen_geolab_nativebridge_GdalBridge_vectorGeoJson(JNIEnv *env, jobject, jstring jpath, jint maxFeatures) {
    if (jpath == nullptr) return env->NewStringUTF("{\"ok\":false}");
    std::string path = jstr(env, jpath);
    GDALAllRegister();
    GDALDatasetH ds = GDALOpenEx(path.c_str(), GDAL_OF_READONLY | GDAL_OF_VECTOR, nullptr, nullptr, nullptr);
    if (ds == nullptr) return env->NewStringUTF("{\"ok\":false}");

    int nl = GDALDatasetGetLayerCount(ds);
    if (nl <= 0) {
        GDALClose(ds);
        return env->NewStringUTF("{\"ok\":false}");
    }

    OGRLayerH layer = GDALDatasetGetLayer(ds, 0);
    const char *lname = OGR_L_GetName(layer);
    OGRCoordinateTransformationH ct = makeToWgs84(OGR_L_GetSpatialRef(layer));

    std::string features;
    int count = 0;
    bool any = false;
    double minx = 1e300, miny = 1e300, maxx = -1e300, maxy = -1e300;

    OGR_L_ResetReading(layer);
    OGRFeatureH f = nullptr;
    while ((f = OGR_L_GetNextFeature(layer)) != nullptr) {
        if (maxFeatures > 0 && count >= maxFeatures) {
            OGR_F_Destroy(f);
            break;
        }
        OGRGeometryH g = OGR_F_GetGeometryRef(f);
        if (g == nullptr) {
            OGR_F_Destroy(f);
            continue;
        }
        OGRGeometryH gc = OGR_G_Clone(g);
        if (ct != nullptr) {
            OGR_G_Transform(gc, ct);
        }
        char *gjson = OGR_G_ExportToJson(gc);
        if (gjson != nullptr) {
            if (any) features += ",";
            features += "{\"type\":\"Feature\",\"properties\":{";
            bool firstField = true;
            int fc = OGR_F_GetFieldCount(f);
            for (int i = 0; i < fc; i++) {
                OGRFieldDefnH fdef = OGR_F_GetFieldDefnRef(f, i);
                if (fdef == nullptr) continue;
                OGRFieldType ft = (OGRFieldType) OGR_Fld_GetType(fdef);
                if (ft == OFTBinary) continue;
                if (!OGR_F_IsFieldSet(f, i)) continue;
                const char *fname = OGR_Fld_GetNameRef(fdef);
                if (!firstField) features += ",";
                firstField = false;
                features += "\"" + jsonEscape(fname) + "\":";
                if (ft == OFTInteger) {
                    features += std::to_string(OGR_F_GetFieldAsInteger(f, i));
                } else if (ft == OFTInteger64) {
                    features += std::to_string(OGR_F_GetFieldAsInteger64(f, i));
                } else if (ft == OFTReal) {
                    features += fmtNum(OGR_F_GetFieldAsDouble(f, i));
                } else {
                    features += "\"" + jsonEscape(OGR_F_GetFieldAsString(f, i)) + "\"";
                }
            }
            features += "},\"geometry\":";
            features += gjson;
            features += "}";
            CPLFree(gjson);
            any = true;
            count++;
            OGREnvelope e;
            OGR_G_GetEnvelope(gc, &e);
            if (std::isfinite(e.MinX)) {
                minx = std::min(minx, e.MinX);
                miny = std::min(miny, e.MinY);
                maxx = std::max(maxx, e.MaxX);
                maxy = std::max(maxy, e.MaxY);
            }
        }
        OGR_G_DestroyGeometry(gc);
        OGR_F_Destroy(f);
    }

    if (ct != nullptr) OCTDestroyCoordinateTransformation(ct);
    GDALClose(ds);

    std::string out = "{\"ok\":true,\"layer\":\"" + jsonEscape(lname ? lname : "layer") +
                      "\",\"count\":" + std::to_string(count) + ",\"bbox\":[";
    if (any && minx <= maxx) {
        out += fmtNum(minx) + "," + fmtNum(miny) + "," + fmtNum(maxx) + "," + fmtNum(maxy);
    } else {
        out += "-180,-85,180,85";
    }
    out += "],\"geojson\":{\"type\":\"FeatureCollection\",\"features\":[" + features + "]}}";
    return env->NewStringUTF(out.c_str());
}

extern "C" JNIEXPORT jstring JNICALL
Java_com_oshen_geolab_nativebridge_GdalBridge_rasterPng(JNIEnv *env, jobject, jstring jpath, jstring joutPng) {
    if (jpath == nullptr || joutPng == nullptr) return env->NewStringUTF("{\"ok\":false,\"error\":\"bad args\"}");
    std::string path = jstr(env, jpath);
    std::string outPng = jstr(env, joutPng);

    GDALAllRegister();
    GDALDatasetH ds = GDALOpenEx(path.c_str(), GDAL_OF_READONLY | GDAL_OF_RASTER | GDAL_OF_VERBOSE_ERROR, nullptr, nullptr, nullptr);
    if (ds == nullptr) {
        std::string err = std::string("{\"ok\":false,\"error\":\"") + jsonEscape(CPLGetLastErrorMsg()) + "\"}";
        return env->NewStringUTF(err.c_str());
    }

    int w = GDALGetRasterXSize(ds);
    int h = GDALGetRasterYSize(ds);
    int nb = GDALGetRasterCount(ds);
    if (w <= 0 || h <= 0 || nb <= 0) {
        GDALClose(ds);
        return env->NewStringUTF("{\"ok\":false,\"error\":\"no raster bands\"}");
    }

    // corners -> WGS84
    double gt[6] = {0, 1, 0, 0, 0, 1};
    GDALGetGeoTransform(ds, gt);
    OGRCoordinateTransformationH ct = makeToWgs84((OGRSpatialReferenceH) GDALGetSpatialRef(ds));
    double px[4] = {0, (double) w, (double) w, 0};
    double py[4] = {0, 0, (double) h, (double) h};
    double lats[4], lons[4];
    double minLon = 1e300, minLat = 1e300, maxLon = -1e300, maxLat = -1e300;
    bool cornerOk = true;
    for (int i = 0; i < 4; i++) {
        double x = gt[0] + px[i] * gt[1] + py[i] * gt[2];
        double y = gt[3] + px[i] * gt[4] + py[i] * gt[5];
        if (ct != nullptr) {
            if (!OCTTransform(ct, 1, &x, &y, nullptr)) cornerOk = false;
        }
        lons[i] = x;
        lats[i] = y;
        minLon = std::min(minLon, x);
        maxLon = std::max(maxLon, x);
        minLat = std::min(minLat, y);
        maxLat = std::max(maxLat, y);
    }
    if (ct != nullptr) OCTDestroyCoordinateTransformation(ct);
    if (!cornerOk || !(maxLon - minLon < 350.0) || std::isnan(minLat)) {
        // No usable georeference: fall back to a neutral box (should not happen for georeferenced files)
        minLon = -5.25; maxLon = -5.13; minLat = 30.65; maxLat = 30.74;
        lons[0] = minLon; lons[1] = maxLon; lons[2] = maxLon; lons[3] = minLon;
        lats[0] = maxLat; lats[1] = maxLat; lats[2] = minLat; lats[3] = minLat;
    }

    int outW = w, outH = h;
    const int MAXDIM = 1024;
    if (w > MAXDIM || h > MAXDIM) {
        double s = (double) MAXDIM / (double) std::max(w, h);
        outW = std::max(1, (int) std::lround(w * s));
        outH = std::max(1, (int) std::lround(h * s));
    }

    int useBands = nb >= 3 ? 3 : 1;
    std::vector<std::vector<float>> data(useBands);
    std::vector<float> lo(useBands), hi(useBands);
    std::vector<bool> hasNd(useBands, false);
    std::vector<double> ndVal(useBands, 0.0);
    size_t np = (size_t) outW * (size_t) outH;

    for (int b = 0; b < useBands; b++) {
        GDALRasterBandH band = GDALGetRasterBand(ds, b + 1);
        data[b].resize(np);
        CPLErr err = GDALRasterIO(band, GF_Read, 0, 0, w, h, data[b].data(), outW, outH, GDT_Float32, 0, 0);
        if (err != CE_None) {
            GDALClose(ds);
            std::string e = std::string("{\"ok\":false,\"error\":\"") + jsonEscape(CPLGetLastErrorMsg()) + "\"}";
            return env->NewStringUTF(e.c_str());
        }
        int hnd = 0;
        double nd = GDALGetRasterNoDataValue(band, &hnd);
        if (hnd) {
            hasNd[b] = true;
            ndVal[b] = nd;
        }
        // 2% / 98% percentile stretch from a sample
        std::vector<float> sample;
        size_t step = std::max<size_t>(1, np / 20000);
        sample.reserve(np / step + 1);
        for (size_t i = 0; i < np; i += step) {
            float v = data[b][i];
            if (!std::isfinite(v)) continue;
            if (hasNd[b] && (double) v == ndVal[b]) continue;
            sample.push_back(v);
        }
        if (sample.empty()) {
            lo[b] = 0.0f;
            hi[b] = 1.0f;
        } else {
            std::sort(sample.begin(), sample.end());
            lo[b] = sample[(size_t)(sample.size() * 0.02)];
            hi[b] = sample[std::min(sample.size() - 1, (size_t)(sample.size() * 0.98))];
            if (!(hi[b] > lo[b])) hi[b] = lo[b] + 1.0f;
        }
    }

    std::vector<unsigned char> pr(np), pg(np), pb(np), pa(np);

    if (useBands == 3) {
        for (size_t i = 0; i < np; i++) {
            float r = data[0][i], g = data[1][i], bl = data[2][i];
            if (!std::isfinite(r) || !std::isfinite(g) || !std::isfinite(bl) ||
                (hasNd[0] && (double) r == ndVal[0])) {
                pr[i] = pg[i] = pb[i] = pa[i] = 0;
                continue;
            }
            float tr = std::clamp((r - lo[0]) / (hi[0] - lo[0]), 0.0f, 1.0f);
            float tg = std::clamp((g - lo[1]) / (hi[1] - lo[1]), 0.0f, 1.0f);
            float tb = std::clamp((bl - lo[2]) / (hi[2] - lo[2]), 0.0f, 1.0f);
            pr[i] = (unsigned char) (tr * 255.0f);
            pg[i] = (unsigned char) (tg * 255.0f);
            pb[i] = (unsigned char) (tb * 255.0f);
            pa[i] = 235;
        }
    } else {
        // single band: obsidian -> teal -> sand -> amber ramp
        static const float stops[6][4] = {
            {0.00f, 12, 24, 38},
            {0.18f, 26, 61, 92},
            {0.40f, 44, 110, 120},
            {0.62f, 140, 140, 110},
            {0.82f, 232, 163, 61},
            {1.00f, 250, 240, 220},
        };
        for (size_t i = 0; i < np; i++) {
            float v = data[0][i];
            if (!std::isfinite(v) || (hasNd[0] && (double) v == ndVal[0])) {
                pr[i] = pg[i] = pb[i] = pa[i] = 0;
                continue;
            }
            float t = std::clamp((v - lo[0]) / (hi[0] - lo[0]), 0.0f, 1.0f);
            int k = 0;
            while (k < 4 && t > stops[k + 1][0]) k++;
            float f = (t - stops[k][0]) / (stops[k + 1][0] - stops[k][0]);
            f = std::clamp(f, 0.0f, 1.0f);
            pr[i] = (unsigned char) (stops[k][1] + (stops[k + 1][1] - stops[k][1]) * f);
            pg[i] = (unsigned char) (stops[k][2] + (stops[k + 1][2] - stops[k][2]) * f);
            pb[i] = (unsigned char) (stops[k][3] + (stops[k + 1][3] - stops[k][3]) * f);
            pa[i] = 225;
        }
    }

    GDALDriverH memDrv = GDALGetDriverByName("MEM");
    GDALDriverH pngDrv = GDALGetDriverByName("PNG");
    if (memDrv == nullptr || pngDrv == nullptr) {
        GDALClose(ds);
        return env->NewStringUTF("{\"ok\":false,\"error\":\"MEM or PNG driver missing\"}");
    }

    GDALDatasetH mem = GDALCreate(memDrv, "", outW, outH, 4, GDT_Byte, nullptr);
    if (mem == nullptr) {
        GDALClose(ds);
        return env->NewStringUTF("{\"ok\":false,\"error\":\"cannot create memory dataset\"}");
    }
    const std::vector<unsigned char> *planes[4] = {&pr, &pg, &pb, &pa};
    const GDALColorInterp interp[4] = {GCI_RedBand, GCI_GreenBand, GCI_BlueBand, GCI_AlphaBand};
    for (int b = 0; b < 4; b++) {
        GDALRasterBandH mb = GDALGetRasterBand(mem, b + 1);
        GDALSetRasterColorInterpretation(mb, interp[b]);
        GDALRasterIO(mb, GF_Write, 0, 0, outW, outH, const_cast<unsigned char *>(planes[b]->data()), outW, outH, GDT_Byte, 0, 0);
    }

    char **opts = nullptr;
    opts = CSLSetNameValue(opts, "ZLEVEL", "6");
    GDALDatasetH png = GDALCreateCopy(pngDrv, outPng.c_str(), mem, FALSE, opts, nullptr, nullptr);
    CSLDestroy(opts);
    GDALClose(mem);
    if (png == nullptr) {
        std::string e = std::string("{\"ok\":false,\"error\":\"PNG write: ") + jsonEscape(CPLGetLastErrorMsg()) + "\"}";
        GDALClose(ds);
        return env->NewStringUTF(e.c_str());
    }
    GDALClose(png);

    const char *drv = GDALGetDescription(GDALGetDatasetDriver(ds));
    std::string out = "{\"ok\":true,\"driver\":\"" + jsonEscape(drv ? drv : "?") +
                      "\",\"width\":" + std::to_string(w) + ",\"height\":" + std::to_string(h) +
                      ",\"bands\":" + std::to_string(nb) +
                      ",\"corners\":[";
    for (int i = 0; i < 4; i++) {
        if (i) out += ",";
        out += "[" + fmtNum(lats[i]) + "," + fmtNum(lons[i]) + "]";
    }
    out += "],\"bounds\":[" + fmtNum(minLon) + "," + fmtNum(minLat) + "," + fmtNum(maxLon) + "," + fmtNum(maxLat) + "]}";
    GDALClose(ds);
    return env->NewStringUTF(out.c_str());
}
