#include <jni.h>

#include <algorithm>
#include <cctype>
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
    OGRCoordinateTransformationH ct = OCTNewCoordinateTransformation(s, d);
    OSRDestroySpatialReference(s);
    OSRDestroySpatialReference(d);
    return ct;
}

extern "C" JNIEXPORT jstring JNICALL
Java_com_oshen_geolab_nativebridge_GdalBridge_gdalVersion(JNIEnv *env, jobject) {
    const char *v = GDALVersionInfo("RELEASE_NAME");
    return env->NewStringUTF(v ? v : "unknown");
}

// ---------------------------------------------------------------------------
// M6a: CRS support — PROJ data dir + WGS84 <-> any EPSG/PROJ CRS transform
// ---------------------------------------------------------------------------
extern "C" JNIEXPORT void JNICALL
Java_com_oshen_geolab_nativebridge_GdalBridge_setProjDataDir(JNIEnv *env, jobject, jstring jdir) {
    std::string dir = jstr(env, jdir);
    if (dir.empty()) return;
    const char *paths[2] = {dir.c_str(), nullptr};
    OSRSetPROJSearchPaths(paths);
}

// x,y are WGS84 lon,lat when inverse=false, or coordinates in `crs` when inverse=true.
extern "C" JNIEXPORT jstring JNICALL
Java_com_oshen_geolab_nativebridge_GdalBridge_crsTransform(JNIEnv *env, jobject, jdouble xIn, jdouble yIn, jstring jcrs, jboolean inverse) {
    if (jcrs == nullptr) return env->NewStringUTF("{\"ok\":false,\"error\":\"no CRS\"}");
    std::string crs = jstr(env, jcrs);
    OGRSpatialReferenceH wgs = OSRNewSpatialReference(nullptr);
    OGRSpatialReferenceH other = OSRNewSpatialReference(nullptr);
    if (wgs == nullptr || other == nullptr) {
        if (wgs) OSRDestroySpatialReference(wgs);
        if (other) OSRDestroySpatialReference(other);
        return env->NewStringUTF("{\"ok\":false,\"error\":\"out of memory\"}");
    }
    OSRSetAxisMappingStrategy(wgs, OAMS_TRADITIONAL_GIS_ORDER);
    OSRSetFromUserInput(wgs, "EPSG:4326");
    OSRSetAxisMappingStrategy(other, OAMS_TRADITIONAL_GIS_ORDER);
    if (OSRSetFromUserInput(other, crs.c_str()) != OGRERR_NONE) {
        std::string e = std::string("{\"ok\":false,\"error\":\"unknown CRS: ") + jsonEscape(crs.c_str()) + "\"}";
        OSRDestroySpatialReference(wgs);
        OSRDestroySpatialReference(other);
        return env->NewStringUTF(e.c_str());
    }
    OGRCoordinateTransformationH ct = OCTNewCoordinateTransformation(inverse ? other : wgs, inverse ? wgs : other);
    if (ct == nullptr) {
        OSRDestroySpatialReference(wgs);
        OSRDestroySpatialReference(other);
        return env->NewStringUTF("{\"ok\":false,\"error\":\"cannot create transformation\"}");
    }
    double x = xIn, y = yIn, z = 0.0;
    int ok = OCTTransform(ct, 1, &x, &y, &z);
    OCTDestroyCoordinateTransformation(ct);
    OSRDestroySpatialReference(wgs);
    OSRDestroySpatialReference(other);
    if (!ok || !std::isfinite(x) || !std::isfinite(y)) {
        return env->NewStringUTF("{\"ok\":false,\"error\":\"point outside CRS domain\"}");
    }
    std::string out = "{\"ok\":true,\"x\":" + fmtNum(x) + ",\"y\":" + fmtNum(y) + "}";
    return env->NewStringUTF(out.c_str());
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
        GDALClose(ds);
        return env->NewStringUTF("{\"ok\":false,\"error\":\"raster has no usable georeference\"}");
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

// ---------------------------------------------------------------------------
// M2: raster analysis — band math expressions, hillshade, slope
// ---------------------------------------------------------------------------

namespace {

struct Node {
    int type;      // 0 num, 1 band, 2 +, 3 -, 4 *, 5 /, 6 ^, 7 neg, 8 func
    float num;
    int band;
    int func;      // 1 sqrt, 2 abs, 3 log, 4 exp
    int a, b;
};

struct ExprParser {
    const std::string &s;
    size_t p = 0;
    std::vector<Node> nodes;
    std::string err;

    explicit ExprParser(const std::string &src) : s(src) {}

    void ws() {
        while (p < s.size() && (s[p] == ' ' || s[p] == '\t' || s[p] == '\n' || s[p] == '\r')) p++;
    }

    int add(int type, int a = -1, int b = -1, float num = 0, int band = 0, int func = 0) {
        nodes.push_back({type, num, band, func, a, b});
        return (int) nodes.size() - 1;
    }

    int parse() {
        int r = parseExpr();
        ws();
        if (err.empty() && p != s.size()) err = "unexpected '" + s.substr(p, 8) + "'";
        return r;
    }

    int parseExpr() {
        int a = parseTerm();
        while (err.empty()) {
            ws();
            if (p >= s.size()) break;
            char c = s[p];
            if (c == '+' || c == '-') {
                p++;
                int b = parseTerm();
                a = add(c == '+' ? 2 : 3, a, b);
            } else break;
        }
        return a;
    }

    int parseTerm() {
        int a = parseFactor();
        while (err.empty()) {
            ws();
            if (p >= s.size()) break;
            char c = s[p];
            if (c == '*' || c == '/') {
                p++;
                int b = parseFactor();
                a = add(c == '*' ? 4 : 5, a, b);
            } else break;
        }
        return a;
    }

    int parseFactor() {
        int a = parseUnary();
        ws();
        if (err.empty() && p < s.size() && s[p] == '^') {
            p++;
            int b = parseFactor();
            a = add(6, a, b);
        }
        return a;
    }

    int parseUnary() {
        ws();
        if (p < s.size() && s[p] == '-') {
            p++;
            int a = parseUnary();
            return add(7, a);
        }
        if (p < s.size() && s[p] == '+') {
            p++;
            return parseUnary();
        }
        return parsePrimary();
    }

    int parsePrimary() {
        ws();
        if (p >= s.size()) {
            err = "unexpected end";
            return -1;
        }
        char c = s[p];
        if (c == '(') {
            p++;
            int a = parseExpr();
            ws();
            if (p >= s.size() || s[p] != ')') {
                if (err.empty()) err = "missing )";
                return -1;
            }
            p++;
            return a;
        }
        if ((c >= '0' && c <= '9') || c == '.') {
            size_t start = p;
            while (p < s.size() && ((s[p] >= '0' && s[p] <= '9') || s[p] == '.' || s[p] == 'e' || s[p] == 'E' ||
                                     ((s[p] == '+' || s[p] == '-') && p > start && (s[p - 1] == 'e' || s[p - 1] == 'E')))) p++;
            float v = 0;
            try {
                v = std::stof(s.substr(start, p - start));
            } catch (...) {
                err = "bad number";
                return -1;
            }
            return add(0, -1, -1, v);
        }
        if ((c >= 'a' && c <= 'z') || (c >= 'A' && c <= 'Z') || c == '_') {
            size_t start = p;
            while (p < s.size() && ((s[p] >= 'a' && s[p] <= 'z') || (s[p] >= 'A' && s[p] <= 'Z') ||
                                    (s[p] >= '0' && s[p] <= '9') || s[p] == '_')) p++;
            std::string id = s.substr(start, p - start);
            std::string low;
            for (char ch : id) low += (char) std::tolower((unsigned char) ch);
            if ((low[0] == 'b' || low[0] == 'x') && low.size() > 1 && low.find_first_not_of("0123456789", 1) == std::string::npos) {
                int band = std::atoi(low.c_str() + 1);
                if (band < 1) {
                    err = "bad band index";
                    return -1;
                }
                return add(1, -1, -1, 0, band);
            }
            int fn = 0;
            if (low == "sqrt") fn = 1;
            else if (low == "abs") fn = 2;
            else if (low == "log" || low == "ln") fn = 3;
            else if (low == "exp") fn = 4;
            if (fn == 0) {
                err = "unknown name '" + id + "'";
                return -1;
            }
            ws();
            if (p >= s.size() || s[p] != '(') {
                err = "expected ( after " + id;
                return -1;
            }
            p++;
            int a = parseExpr();
            ws();
            if (p >= s.size() || s[p] != ')') {
                if (err.empty()) err = "missing )";
                return -1;
            }
            p++;
            return add(8, a, -1, 0, 0, fn);
        }
        err = std::string("unexpected '") + c + "'";
        return -1;
    }
};

float evalNode(const std::vector<Node> &nodes, int idx, const std::vector<float> &vals, bool &bad) {
    const Node &n = nodes[idx];
    switch (n.type) {
        case 0: return n.num;
        case 1: return (n.band >= 1 && n.band <= (int) vals.size()) ? vals[n.band - 1] : 0.0f;
        case 2: return evalNode(nodes, n.a, vals, bad) + evalNode(nodes, n.b, vals, bad);
        case 3: return evalNode(nodes, n.a, vals, bad) - evalNode(nodes, n.b, vals, bad);
        case 4: return evalNode(nodes, n.a, vals, bad) * evalNode(nodes, n.b, vals, bad);
        case 5: {
            float b = evalNode(nodes, n.b, vals, bad);
            float a = evalNode(nodes, n.a, vals, bad);
            if (b == 0.0f || !std::isfinite(b)) {
                bad = true;
                return 0.0f;
            }
            return a / b;
        }
        case 6: return std::pow(evalNode(nodes, n.a, vals, bad), evalNode(nodes, n.b, vals, bad));
        case 7: return -evalNode(nodes, n.a, vals, bad);
        case 8: {
            float v = evalNode(nodes, n.a, vals, bad);
            switch (n.func) {
                case 1: return v < 0 ? (bad = true, 0.0f) : std::sqrt(v);
                case 2: return std::fabs(v);
                case 3: return v <= 0 ? (bad = true, 0.0f) : std::log(v);
                case 4: return std::exp(std::min(v, 80.0f));
            }
            return 0.0f;
        }
    }
    return 0.0f;
}

void collectBands(const std::vector<Node> &nodes, int idx, std::vector<bool> &used) {
    if (idx < 0) return;
    const Node &n = nodes[idx];
    if (n.type == 1 && n.band >= 1 && n.band <= (int) used.size()) used[n.band - 1] = true;
    if (n.a >= 0) collectBands(nodes, n.a, used);
    if (n.b >= 0) collectBands(nodes, n.b, used);
}

const float RAMP[6][4] = {
    {0.00f, 12, 24, 38},
    {0.18f, 26, 61, 92},
    {0.40f, 44, 110, 120},
    {0.62f, 140, 140, 110},
    {0.82f, 232, 163, 61},
    {1.00f, 250, 240, 220},
};

} // namespace

extern "C" JNIEXPORT jstring JNICALL
Java_com_oshen_geolab_nativebridge_GdalBridge_analyzeRaster(JNIEnv *env, jobject, jstring jpath, jstring jformula, jstring joutPng) {
    if (jpath == nullptr || jformula == nullptr || joutPng == nullptr)
        return env->NewStringUTF("{\"ok\":false,\"error\":\"bad args\"}");
    std::string path = jstr(env, jpath);
    std::string formula = jstr(env, jformula);
    std::string outPng = jstr(env, joutPng);
    while (!formula.empty() && (formula.front() == ' ' || formula.front() == '\t')) formula.erase(formula.begin());
    while (!formula.empty() && (formula.back() == ' ' || formula.back() == '\t')) formula.pop_back();
    std::string flow;
    for (char ch : formula) flow += (char) std::tolower((unsigned char) ch);

    bool isHillshade = (flow == "hillshade");
    bool isSlope = (flow == "slope");
    bool isTerrain = isHillshade || isSlope;

    GDALAllRegister();
    GDALDatasetH ds = GDALOpenEx(path.c_str(), GDAL_OF_READONLY | GDAL_OF_RASTER | GDAL_OF_VERBOSE_ERROR, nullptr, nullptr, nullptr);
    if (ds == nullptr) {
        std::string e = std::string("{\"ok\":false,\"error\":\"") + jsonEscape(CPLGetLastErrorMsg()) + "\"}";
        return env->NewStringUTF(e.c_str());
    }
    int w = GDALGetRasterXSize(ds), h = GDALGetRasterYSize(ds), nb = GDALGetRasterCount(ds);
    if (w <= 0 || h <= 0 || nb <= 0) {
        GDALClose(ds);
        return env->NewStringUTF("{\"ok\":false,\"error\":\"no raster bands\"}");
    }

    // georeference
    double gt[6] = {0, 1, 0, 0, 0, 1};
    GDALGetGeoTransform(ds, gt);
    OGRSpatialReferenceH srcSrs = (OGRSpatialReferenceH) GDALGetSpatialRef(ds);
    OGRCoordinateTransformationH ct = makeToWgs84(srcSrs);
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
        minLon = std::min(minLon, x); maxLon = std::max(maxLon, x);
        minLat = std::min(minLat, y); maxLat = std::max(maxLat, y);
    }
    if (ct != nullptr) OCTDestroyCoordinateTransformation(ct);
    if (!cornerOk || !(maxLon - minLon < 350.0)) {
        minLon = -5.25; maxLon = -5.13; minLat = 30.65; maxLat = 30.74;
        lons[0] = minLon; lons[1] = maxLon; lons[2] = maxLon; lons[3] = minLon;
        lats[0] = maxLat; lats[1] = maxLat; lats[2] = minLat; lats[3] = minLat;
    }

    // decimated analysis grid
    int outW = w, outH = h;
    const int MAXDIM = 1536;
    if (w > MAXDIM || h > MAXDIM) {
        double s = (double) MAXDIM / (double) std::max(w, h);
        outW = std::max(1, (int) std::lround(w * s));
        outH = std::max(1, (int) std::lround(h * s));
    }
    size_t np = (size_t) outW * (size_t) outH;

    // decide bands
    std::vector<bool> used(std::min(nb, 32), false);
    ExprParser parser(formula);
    int root = -1;
    if (!isTerrain) {
        root = parser.parse();
        if (!parser.err.empty()) {
            GDALClose(ds);
            std::string e = std::string("{\"ok\":false,\"error\":\"formula: ") + jsonEscape(parser.err.c_str()) + "\"}";
            return env->NewStringUTF(e.c_str());
        }
        collectBands(parser.nodes, root, used);
        bool anyBand = false;
        for (size_t i = 0; i < used.size(); i++) {
            if (used[i]) {
                anyBand = true;
            }
        }
        if (!anyBand) {
            GDALClose(ds);
            return env->NewStringUTF("{\"ok\":false,\"error\":\"formula uses no band (use B1, B2...)\"}");
        }
        for (size_t i = 0; i < used.size(); i++) {
            if (used[i] && (int) i >= nb) {
                GDALClose(ds);
                std::string e = "{\"ok\":false,\"error\":\"formula uses B" + std::to_string(i + 1) + " but raster has " + std::to_string(nb) + " band" + (nb == 1 ? "" : "s") + "\"}";
                return env->NewStringUTF(e.c_str());
            }
        }
    } else {
        used[0] = true;
    }

    // read bands at grid size
    std::vector<std::vector<float>> bands(std::min(nb, 32));
    std::vector<std::vector<unsigned char>> valid(std::min(nb, 32));
    for (int b = 0; b < (int) used.size(); b++) {
        if (!used[b]) continue;
        GDALRasterBandH band = GDALGetRasterBand(ds, b + 1);
        bands[b].resize(np);
        CPLErr err = GDALRasterIO(band, GF_Read, 0, 0, w, h, bands[b].data(), outW, outH, GDT_Float32, 0, 0);
        if (err != CE_None) {
            GDALClose(ds);
            std::string e = std::string("{\"ok\":false,\"error\":\"") + jsonEscape(CPLGetLastErrorMsg()) + "\"}";
            return env->NewStringUTF(e.c_str());
        }
        int hnd = 0;
        double nd = GDALGetRasterNoDataValue(band, &hnd);
        valid[b].assign(np, 1);
        for (size_t i = 0; i < np; i++) {
            float v = bands[b][i];
            if (!std::isfinite(v) || (hnd && (double) v == nd)) valid[b][i] = 0;
        }
    }

    std::vector<float> out(np, 0.0f);
    std::vector<unsigned char> outOk(np, 0);

    if (isTerrain) {
        // cell size in metres
        double resX = std::sqrt(gt[1] * gt[1] + gt[4] * gt[4]);
        double resY = std::sqrt(gt[2] * gt[2] + gt[5] * gt[5]);
        bool geo = srcSrs != nullptr && OSRIsGeographic(srcSrs) == TRUE;
        if (geo) {
            double latC = (minLat + maxLat) * 0.5 * M_PI / 180.0;
            resX *= 111320.0 * std::cos(latC);
            resY *= 111320.0;
        }
        if (!(resX > 0)) resX = 1.0;
        if (!(resY > 0)) resY = 1.0;
        const std::vector<float> &z = bands[0];
        const std::vector<unsigned char> &ok = valid[0];
        auto at = [&](int r, int c) -> float {
            r = std::clamp(r, 0, outH - 1);
            c = std::clamp(c, 0, outW - 1);
            return ok[(size_t) r * outW + c] ? z[(size_t) r * outW + c] : 0.0f;
        };
        const double az = 315.0 * M_PI / 180.0;
        const double alt = 45.0 * M_PI / 180.0;
        for (int r = 0; r < outH; r++) {
            for (int c = 0; c < outW; c++) {
                size_t i = (size_t) r * outW + c;
                if (!ok[i]) continue;
                double dzdx = ((at(r - 1, c + 1) + 2 * at(r, c + 1) + at(r + 1, c + 1)) -
                               (at(r - 1, c - 1) + 2 * at(r, c - 1) + at(r + 1, c - 1))) / (8.0 * resX);
                double dzdyS = ((at(r + 1, c - 1) + 2 * at(r + 1, c) + at(r + 1, c + 1)) -
                                (at(r - 1, c - 1) + 2 * at(r - 1, c) + at(r - 1, c + 1))) / (8.0 * resY);
                if (isSlope) {
                    double sl = std::atan(std::sqrt(dzdx * dzdx + dzdyS * dzdyS)) * 180.0 / M_PI;
                    out[i] = (float) sl;
                    outOk[i] = 1;
                } else {
                    double nx = -dzdx, ny = dzdyS, nz = 1.0;
                    double len = std::sqrt(nx * nx + ny * ny + nz * nz);
                    nx /= len; ny /= len; nz /= len;
                    double sx = std::sin(az) * std::cos(alt);
                    double sy = std::cos(az) * std::cos(alt);
                    double sz = std::sin(alt);
                    double shade = nx * sx + ny * sy + nz * sz;
                    out[i] = (float) std::clamp(shade, 0.0, 1.0);
                    outOk[i] = 1;
                }
            }
        }
    } else {
        std::vector<float> vals(std::min(nb, 32), 0.0f);
        for (size_t i = 0; i < np; i++) {
            bool ok = true;
            for (int b = 0; b < (int) used.size(); b++) {
                if (!used[b]) continue;
                if (!valid[b][i]) {
                    ok = false;
                    break;
                }
                vals[b] = bands[b][i];
            }
            if (!ok) continue;
            bool bad = false;
            float v = evalNode(parser.nodes, root, vals, bad);
            if (bad || !std::isfinite(v)) continue;
            out[i] = v;
            outOk[i] = 1;
        }
    }

    // stats
    std::vector<float> sample;
    sample.reserve(np);
    double sum = 0.0;
    for (size_t i = 0; i < np; i++) {
        if (!outOk[i]) continue;
        sample.push_back(out[i]);
        sum += out[i];
    }
    GDALClose(ds);
    if (sample.empty()) {
        return env->NewStringUTF("{\"ok\":false,\"error\":\"no valid values\"}");
    }
    double mean = sum / (double) sample.size();
    double var = 0.0;
    for (float v : sample) {
        double d = (double) v - mean;
        var += d * d;
    }
    double sd = std::sqrt(var / (double) sample.size());
    std::sort(sample.begin(), sample.end());
    float p2 = sample[(size_t) (sample.size() * 0.02)];
    float p98 = sample[std::min(sample.size() - 1, (size_t) (sample.size() * 0.98))];
    float fmin = sample.front(), fmax = sample.back();
    if (!(p98 > p2)) p98 = p2 + 1.0f;

    std::vector<unsigned char> pr(np), pg(np), pb(np), pa(np);
    for (size_t i = 0; i < np; i++) {
        if (!outOk[i]) {
            pr[i] = pg[i] = pb[i] = pa[i] = 0;
            continue;
        }
        float t = std::clamp((out[i] - p2) / (p98 - p2), 0.0f, 1.0f);
        int k = 0;
        while (k < 4 && t > RAMP[k + 1][0]) k++;
        float f = std::clamp((t - RAMP[k][0]) / (RAMP[k + 1][0] - RAMP[k][0]), 0.0f, 1.0f);
        pr[i] = (unsigned char) (RAMP[k][1] + (RAMP[k + 1][1] - RAMP[k][1]) * f);
        pg[i] = (unsigned char) (RAMP[k][2] + (RAMP[k + 1][2] - RAMP[k][2]) * f);
        pb[i] = (unsigned char) (RAMP[k][3] + (RAMP[k + 1][3] - RAMP[k][3]) * f);
        pa[i] = 235;
    }

    GDALDriverH memDrv = GDALGetDriverByName("MEM");
    GDALDriverH pngDrv = GDALGetDriverByName("PNG");
    if (memDrv == nullptr || pngDrv == nullptr)
        return env->NewStringUTF("{\"ok\":false,\"error\":\"MEM or PNG driver missing\"}");
    GDALDatasetH mem = GDALCreate(memDrv, "", outW, outH, 4, GDT_Byte, nullptr);
    if (mem == nullptr)
        return env->NewStringUTF("{\"ok\":false,\"error\":\"cannot create memory dataset\"}");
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
        return env->NewStringUTF(e.c_str());
    }
    GDALClose(png);

    char buf[512];
    std::string outj = "{\"ok\":true,\"corners\":[";
    for (int i = 0; i < 4; i++) {
        if (i) outj += ",";
        outj += "[" + fmtNum(lats[i]) + "," + fmtNum(lons[i]) + "]";
    }
    outj += "],\"bounds\":[" + fmtNum(minLon) + "," + fmtNum(minLat) + "," + fmtNum(maxLon) + "," + fmtNum(maxLat) + "],\"stats\":{";
    snprintf(buf, sizeof(buf), "\"min\":%.6g,\"max\":%.6g,\"mean\":%.6g,\"std\":%.6g,\"p2\":%.6g,\"p98\":%.6g",
             fmin, fmax, mean, sd, p2, p98);
    outj += buf;
    outj += ",\"valid\":" + std::to_string((long long) sample.size()) + "}}";
    return env->NewStringUTF(outj.c_str());
}

// ---------------------------------------------------------------------------
// M3: full-resolution GeoTIFF export (tiled, streamed) for band math / terrain
// ---------------------------------------------------------------------------

extern "C" JNIEXPORT jstring JNICALL
Java_com_oshen_geolab_nativebridge_GdalBridge_exportRaster(JNIEnv *env, jobject, jstring jpath, jstring jformula, jstring joutTif) {
    if (jpath == nullptr || jformula == nullptr || joutTif == nullptr)
        return env->NewStringUTF("{\"ok\":false,\"error\":\"bad args\"}");
    std::string path = jstr(env, jpath);
    std::string formula = jstr(env, jformula);
    std::string outTif = jstr(env, joutTif);
    std::string flow;
    for (char ch : formula) flow += (char) std::tolower((unsigned char) ch);
    bool isHillshade = (flow == "hillshade");
    bool isSlope = (flow == "slope");
    bool isTerrain = isHillshade || isSlope;

    GDALAllRegister();
    GDALDatasetH ds = GDALOpenEx(path.c_str(), GDAL_OF_READONLY | GDAL_OF_RASTER, nullptr, nullptr, nullptr);
    if (ds == nullptr) {
        std::string e = std::string("{\"ok\":false,\"error\":\"") + jsonEscape(CPLGetLastErrorMsg()) + "\"}";
        return env->NewStringUTF(e.c_str());
    }
    int w = GDALGetRasterXSize(ds), h = GDALGetRasterYSize(ds), nb = GDALGetRasterCount(ds);
    if (w <= 0 || h <= 0 || nb <= 0) {
        GDALClose(ds);
        return env->NewStringUTF("{\"ok\":false,\"error\":\"no raster bands\"}");
    }
    double gt[6] = {0, 1, 0, 0, 0, 1};
    GDALGetGeoTransform(ds, gt);
    OGRSpatialReferenceH srcSrs = (OGRSpatialReferenceH) GDALGetSpatialRef(ds);

    std::vector<bool> used(std::min(nb, 32), false);
    ExprParser parser(formula);
    int root = -1;
    if (!isTerrain) {
        root = parser.parse();
        if (!parser.err.empty()) {
            GDALClose(ds);
            std::string e = std::string("{\"ok\":false,\"error\":\"formula: ") + jsonEscape(parser.err.c_str()) + "\"}";
            return env->NewStringUTF(e.c_str());
        }
        collectBands(parser.nodes, root, used);
        bool any = false;
        for (size_t i = 0; i < used.size(); i++) if (used[i]) any = true;
        if (!any) {
            GDALClose(ds);
            return env->NewStringUTF("{\"ok\":false,\"error\":\"formula uses no band\"}");
        }
        for (size_t i = 0; i < used.size(); i++) {
            if (used[i] && (int) i >= nb) {
                GDALClose(ds);
                std::string e = "{\"ok\":false,\"error\":\"formula uses B" + std::to_string(i + 1) + " but raster has " + std::to_string(nb) + "\"}";
                return env->NewStringUTF(e.c_str());
            }
        }
    } else {
        used[0] = true;
    }

    GDALDriverH tifDrv = GDALGetDriverByName("GTiff");
    if (tifDrv == nullptr) {
        GDALClose(ds);
        return env->NewStringUTF("{\"ok\":false,\"error\":\"GTiff driver missing\"}");
    }
    char **opts = nullptr;
    opts = CSLSetNameValue(opts, "COMPRESS", "LZW");
    opts = CSLSetNameValue(opts, "TILED", "YES");
    opts = CSLSetNameValue(opts, "BIGTIFF", "IF_SAFER");
    GDALDatasetH out = GDALCreate(tifDrv, outTif.c_str(), w, h, 1, GDT_Float32, opts);
    CSLDestroy(opts);
    if (out == nullptr) {
        std::string e = std::string("{\"ok\":false,\"error\":\"cannot create GeoTIFF: ") + jsonEscape(CPLGetLastErrorMsg()) + "\"}";
        GDALClose(ds);
        return env->NewStringUTF(e.c_str());
    }
    GDALSetGeoTransform(out, gt);
    const char *proj = GDALGetProjectionRef(ds);
    if (proj != nullptr && *proj != '\0') GDALSetProjection(out, proj);
    GDALRasterBandH outBand = GDALGetRasterBand(out, 1);
    GDALSetRasterNoDataValue(outBand, -9999.0);

    // terrain resolution
    double resX = 1.0, resY = 1.0;
    if (isTerrain) {
        resX = std::sqrt(gt[1] * gt[1] + gt[4] * gt[4]);
        resY = std::sqrt(gt[2] * gt[2] + gt[5] * gt[5]);
        bool geo = srcSrs != nullptr && OSRIsGeographic(srcSrs) == TRUE;
        if (geo) {
            double latC = gt[3] + (h * 0.5) * gt[5];
            if (std::fabs(latC) > 90) latC = 0;
            resX *= 111320.0 * std::cos(latC * M_PI / 180.0);
            resY *= 111320.0;
        }
        if (!(resX > 0)) resX = 1.0;
        if (!(resY > 0)) resY = 1.0;
    }
    const double az = 315.0 * M_PI / 180.0;
    const double alt = 45.0 * M_PI / 180.0;

    const int TILE = 512;
    int pad = isTerrain ? 1 : 0;
    double sum = 0.0;
    long long count = 0;
    float gmin = 1e30f, gmax = -1e30f;
    std::vector<float> vals(std::min(nb, 32), 0.0f);

    for (int ty = 0; ty < h; ty += TILE) {
        int th = std::min(TILE, h - ty);
        for (int tx = 0; tx < w; tx += TILE) {
            int tw = std::min(TILE, w - tx);
            int pw = tw + 2 * pad, ph = th + 2 * pad;
            std::vector<std::vector<float>> tileBands(std::min(nb, 32));
            std::vector<std::vector<unsigned char>> tileOk(std::min(nb, 32));

            for (int b = 0; b < (int) used.size(); b++) {
                if (!used[b]) continue;
                GDALRasterBandH band = GDALGetRasterBand(ds, b + 1);
                int rx0 = std::max(0, tx - pad);
                int ry0 = std::max(0, ty - pad);
                int rx1 = std::min(w, tx + tw + pad);
                int ry1 = std::min(h, ty + th + pad);
                int rw = rx1 - rx0, rh = ry1 - ry0;
                std::vector<float> tmp((size_t) rw * rh);
                if (GDALRasterIO(band, GF_Read, rx0, ry0, rw, rh, tmp.data(), rw, rh, GDT_Float32, 0, 0) != CE_None) {
                    GDALClose(out);
                    GDALClose(ds);
                    std::string e = std::string("{\"ok\":false,\"error\":\"read: ") + jsonEscape(CPLGetLastErrorMsg()) + "\"}";
                    return env->NewStringUTF(e.c_str());
                }
                int hnd = 0;
                double nd = GDALGetRasterNoDataValue(band, &hnd);
                tileBands[b].assign((size_t) pw * ph, 0.0f);
                tileOk[b].assign((size_t) pw * ph, 0);
                for (int pr = 0; pr < ph; pr++) {
                    for (int pc = 0; pc < pw; pc++) {
                        int gx = std::clamp(tx - pad + pc, 0, w - 1);
                        int gy = std::clamp(ty - pad + pr, 0, h - 1);
                        int sx = std::clamp(gx, rx0, rx1 - 1) - rx0;
                        int sy = std::clamp(gy, ry0, ry1 - 1) - ry0;
                        size_t si = (size_t) sy * rw + sx;
                        float v = tmp[si];
                        bool ok = std::isfinite(v) && !(hnd && (double) v == nd);
                        size_t di = (size_t) pr * pw + pc;
                        tileBands[b][di] = ok ? v : 0.0f;
                        tileOk[b][di] = ok ? 1 : 0;
                    }
                }
            }

            std::vector<float> tileOut((size_t) tw * th, -9999.0f);
            for (int r = 0; r < th; r++) {
                for (int c = 0; c < tw; c++) {
                    size_t di = (size_t) (r + pad) * pw + (c + pad);
                    bool ok = true;
                    for (int b = 0; b < (int) used.size(); b++) {
                        if (used[b] && !tileOk[b][di]) {
                            ok = false;
                            break;
                        }
                    }
                    if (!ok) continue;
                    float v = 0.0f;
                    if (isTerrain) {
                        const std::vector<float> &z = tileBands[0];
                        auto at = [&](int rr, int cc) -> float {
                            size_t i2 = (size_t) std::clamp(rr, 0, ph - 1) * pw + std::clamp(cc, 0, pw - 1);
                            return tileOk[0][i2] ? z[i2] : 0.0f;
                        };
                        int rr = r + pad, cc = c + pad;
                        double dzdx = ((at(rr - 1, cc + 1) + 2 * at(rr, cc + 1) + at(rr + 1, cc + 1)) -
                                       (at(rr - 1, cc - 1) + 2 * at(rr, cc - 1) + at(rr + 1, cc - 1))) / (8.0 * resX);
                        double dzdyS = ((at(rr + 1, cc - 1) + 2 * at(rr + 1, cc) + at(rr + 1, cc + 1)) -
                                        (at(rr - 1, cc - 1) + 2 * at(rr - 1, cc) + at(rr - 1, cc + 1))) / (8.0 * resY);
                        if (isSlope) {
                            v = (float) (std::atan(std::sqrt(dzdx * dzdx + dzdyS * dzdyS)) * 180.0 / M_PI);
                        } else {
                            double nx = -dzdx, ny = dzdyS, nz = 1.0;
                            double len = std::sqrt(nx * nx + ny * ny + nz * nz);
                            double shade = (nx / len) * std::sin(az) * std::cos(alt) +
                                           (ny / len) * std::cos(az) * std::cos(alt) +
                                           (nz / len) * std::sin(alt);
                            v = (float) std::clamp(shade, 0.0, 1.0);
                        }
                    } else {
                        for (int b = 0; b < (int) used.size(); b++) {
                            if (used[b]) vals[b] = tileBands[b][di];
                        }
                        bool bad = false;
                        v = evalNode(parser.nodes, root, vals, bad);
                        if (bad || !std::isfinite(v)) continue;
                    }
                    tileOut[(size_t) r * tw + c] = v;
                    sum += v;
                    count++;
                    gmin = std::min(gmin, v);
                    gmax = std::max(gmax, v);
                }
            }
            if (GDALRasterIO(outBand, GF_Write, tx, ty, tw, th, tileOut.data(), tw, th, GDT_Float32, 0, 0) != CE_None) {
                GDALClose(out);
                GDALClose(ds);
                std::string e = std::string("{\"ok\":false,\"error\":\"write: ") + jsonEscape(CPLGetLastErrorMsg()) + "\"}";
                return env->NewStringUTF(e.c_str());
            }
        }
    }

    GDALClose(out);
    GDALClose(ds);
    if (count == 0) return env->NewStringUTF("{\"ok\":false,\"error\":\"no valid values\"}");

    char buf[512];
    snprintf(buf, sizeof(buf),
             "{\"ok\":true,\"path\":\"%s\",\"width\":%d,\"height\":%d,\"valid\":%lld,\"stats\":{\"min\":%.6g,\"max\":%.6g,\"mean\":%.6g}}",
             jsonEscape(outTif.c_str()).c_str(), w, h, count, (double) gmin, (double) gmax, sum / (double) count);
    return env->NewStringUTF(buf);
}

// ---------------------------------------------------------------------------
// M3b: Rust spectral core wrappers (SAM, continuum removal, PCA)
// ---------------------------------------------------------------------------

extern "C" {
int gl_sam_match(const float *spectrum, int n, const float *library, int nlib, float *out_angles);
int gl_continuum_removed(const float *wl, const float *spec, int n, float *out);
int gl_pca(const float *data, int npix, int nbands, int ncomp,
           float *out_scores, float *out_loadings, float *out_eig);
}

extern "C" JNIEXPORT jfloatArray JNICALL
Java_com_oshen_geolab_nativebridge_GdalBridge_rasterMeanSpectrum(JNIEnv *env, jobject, jstring jpath) {
    if (jpath == nullptr) return nullptr;
    std::string path = jstr(env, jpath);
    GDALAllRegister();
    GDALDatasetH ds = GDALOpenEx(path.c_str(), GDAL_OF_READONLY | GDAL_OF_RASTER, nullptr, nullptr, nullptr);
    if (ds == nullptr) return nullptr;
    int w = GDALGetRasterXSize(ds), h = GDALGetRasterYSize(ds), nb = GDALGetRasterCount(ds);
    if (w <= 0 || h <= 0 || nb <= 0) {
        GDALClose(ds);
        return nullptr;
    }
    // sample on a stride grid up to ~200k pixels to keep it fast on huge files
    long long total = (long long) w * h;
    int stride = 1;
    while (total / ((long long) stride * stride) > 200000) stride++;
    int sw = (w + stride - 1) / stride, sh = (h + stride - 1) / stride;
    std::vector<double> sums(nb, 0.0);
    std::vector<long long> counts(nb, 0);
    for (int b = 0; b < nb; b++) {
        GDALRasterBandH band = GDALGetRasterBand(ds, b + 1);
        std::vector<float> buf((size_t) sw * sh);
        if (GDALRasterIO(band, GF_Read, 0, 0, w, h, buf.data(), sw, sh, GDT_Float32, 0, 0) != CE_None) {
            GDALClose(ds);
            return nullptr;
        }
        int hasNd = 0;
        double nd = GDALGetRasterNoDataValue(band, &hasNd);
        for (float v : buf) {
            if (!std::isfinite(v)) continue;
            if (hasNd && (double) v == nd) continue;
            sums[b] += (double) v;
            counts[b]++;
        }
    }
    GDALClose(ds);
    jfloatArray out = env->NewFloatArray(nb);
    if (out == nullptr) return nullptr;
    std::vector<float> means(nb, 0.0f);
    for (int b = 0; b < nb; b++) {
        means[b] = counts[b] > 0 ? (float) (sums[b] / (double) counts[b]) : 0.0f;
    }
    env->SetFloatArrayRegion(out, 0, nb, means.data());
    return out;
}

extern "C" JNIEXPORT jfloatArray JNICALL
Java_com_oshen_geolab_nativebridge_GdalBridge_samMatch(JNIEnv *env, jobject,
                                                       jfloatArray jspectrum, jfloatArray jlibrary, jint nlib) {
    if (jspectrum == nullptr || jlibrary == nullptr || nlib <= 0) return nullptr;
    jsize n = env->GetArrayLength(jspectrum);
    jsize libLen = env->GetArrayLength(jlibrary);
    if (n <= 0 || (long long) n * nlib > (long long) libLen) return nullptr;
    std::vector<float> spec(n), lib(libLen), out(nlib);
    env->GetFloatArrayRegion(jspectrum, 0, n, spec.data());
    env->GetFloatArrayRegion(jlibrary, 0, libLen, lib.data());
    if (gl_sam_match(spec.data(), n, lib.data(), nlib, out.data()) != 0) return nullptr;
    jfloatArray res = env->NewFloatArray(nlib);
    if (res == nullptr) return nullptr;
    env->SetFloatArrayRegion(res, 0, nlib, out.data());
    return res;
}

extern "C" JNIEXPORT jfloatArray JNICALL
Java_com_oshen_geolab_nativebridge_GdalBridge_continuumRemoved(JNIEnv *env, jobject,
                                                               jfloatArray jspec, jfloatArray jwl) {
    if (jspec == nullptr || jwl == nullptr) return nullptr;
    jsize n = env->GetArrayLength(jspec);
    if (n <= 0 || env->GetArrayLength(jwl) != n) return nullptr;
    std::vector<float> spec(n), wl(n), out(n);
    env->GetFloatArrayRegion(jspec, 0, n, spec.data());
    env->GetFloatArrayRegion(jwl, 0, n, wl.data());
    if (gl_continuum_removed(wl.data(), spec.data(), n, out.data()) != 0) return nullptr;
    jfloatArray res = env->NewFloatArray(n);
    if (res == nullptr) return nullptr;
    env->SetFloatArrayRegion(res, 0, n, out.data());
    return res;
}

extern "C" JNIEXPORT jstring JNICALL
Java_com_oshen_geolab_nativebridge_GdalBridge_pcaRun(JNIEnv *env, jobject,
                                                     jfloatArray jdata, jint npix, jint nbands, jint ncomp) {
    if (jdata == nullptr || npix <= 1 || nbands <= 0 || ncomp <= 0 || ncomp > nbands) {
        return env->NewStringUTF("{\"ok\":false,\"error\":\"bad args\"}");
    }
    jsize len = env->GetArrayLength(jdata);
    if ((long long) npix * nbands > (long long) len) {
        return env->NewStringUTF("{\"ok\":false,\"error\":\"data too short\"}");
    }
    std::vector<float> data((size_t) npix * nbands);
    env->GetFloatArrayRegion(jdata, 0, npix * nbands, data.data());
    std::vector<float> scores((size_t) npix * ncomp), loadings((size_t) ncomp * nbands), eig(ncomp);
    if (gl_pca(data.data(), npix, nbands, ncomp, scores.data(), loadings.data(), eig.data()) != 0) {
        return env->NewStringUTF("{\"ok\":false,\"error\":\"pca failed\"}");
    }
    std::string out = "{\"ok\":true,\"eigenvalues\":[";
    for (int i = 0; i < ncomp; i++) {
        char buf[64];
        snprintf(buf, sizeof(buf), "%s%.6g", i ? "," : "", (double) eig[i]);
        out += buf;
    }
    out += "],\"loadings\":[";
    for (int c = 0; c < ncomp; c++) {
        if (c) out += ",";
        out += "[";
        for (int b = 0; b < nbands; b++) {
            char buf[64];
            snprintf(buf, sizeof(buf), "%s%.6g", b ? "," : "", (double) loadings[c * nbands + b]);
            out += buf;
        }
        out += "]";
    }
    out += "],\"scores\":[";
    for (int p = 0; p < npix; p++) {
        if (p) out += ",";
        out += "[";
        for (int c = 0; c < ncomp; c++) {
            char buf[64];
            snprintf(buf, sizeof(buf), "%s%.6g", c ? "," : "", (double) scores[p * ncomp + c]);
            out += buf;
        }
        out += "]";
    }
    out += "]}";
    return env->NewStringUTF(out.c_str());
}

// ---------------------------------------------------------------------------
// M3b: PCA composite preview (PC1 -> red, PC2 -> green, PC3 -> blue)
// ---------------------------------------------------------------------------
extern "C" JNIEXPORT jstring JNICALL
Java_com_oshen_geolab_nativebridge_GdalBridge_pcaPreview(JNIEnv *env, jobject, jstring jpath, jstring joutPng) {
    if (jpath == nullptr || joutPng == nullptr) return env->NewStringUTF("{\"ok\":false,\"error\":\"bad args\"}");
    std::string path = jstr(env, jpath);
    std::string outPng = jstr(env, joutPng);
    GDALAllRegister();
    GDALDatasetH ds = GDALOpenEx(path.c_str(), GDAL_OF_READONLY | GDAL_OF_RASTER, nullptr, nullptr, nullptr);
    if (ds == nullptr) {
        std::string e = std::string("{\"ok\":false,\"error\":\"") + jsonEscape(CPLGetLastErrorMsg()) + "\"}";
        return env->NewStringUTF(e.c_str());
    }
    int w = GDALGetRasterXSize(ds), h = GDALGetRasterYSize(ds), nb = GDALGetRasterCount(ds);
    if (w <= 0 || h <= 0 || nb < 2) {
        GDALClose(ds);
        return env->NewStringUTF("{\"ok\":false,\"error\":\"PCA needs a multi-band raster (>=2 bands)\"}");
    }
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
        if (ct != nullptr && !OCTTransform(ct, 1, &x, &y, nullptr)) cornerOk = false;
        lons[i] = x; lats[i] = y;
        minLon = std::min(minLon, x); maxLon = std::max(maxLon, x);
        minLat = std::min(minLat, y); maxLat = std::max(maxLat, y);
    }
    if (ct != nullptr) OCTDestroyCoordinateTransformation(ct);
    if (!cornerOk || !(maxLon - minLon < 350.0) || std::isnan(minLat)) {
        GDALClose(ds);
        return env->NewStringUTF("{\"ok\":false,\"error\":\"raster has no usable georeference\"}");
    }

    int outW = w, outH = h;
    const int MAXDIM = 320;
    if (w > MAXDIM || h > MAXDIM) {
        double s = (double) MAXDIM / (double) std::max(w, h);
        outW = std::max(1, (int) std::lround(w * s));
        outH = std::max(1, (int) std::lround(h * s));
    }
    size_t np = (size_t) outW * outH;
    std::vector<std::vector<float>> bands(nb);
    std::vector<unsigned char> valid(np, 1);
    for (int b = 0; b < nb; b++) {
        GDALRasterBandH band = GDALGetRasterBand(ds, b + 1);
        bands[b].resize(np);
        if (GDALRasterIO(band, GF_Read, 0, 0, w, h, bands[b].data(), outW, outH, GDT_Float32, 0, 0) != CE_None) {
            GDALClose(ds);
            return env->NewStringUTF("{\"ok\":false,\"error\":\"read failed\"}");
        }
        int hnd = 0;
        double nd = GDALGetRasterNoDataValue(band, &hnd);
        for (size_t i = 0; i < np; i++) {
            float v = bands[b][i];
            if (!std::isfinite(v) || (hnd && (double) v == nd)) valid[i] = 0;
        }
    }
    // pack valid pixels into the PCA matrix
    std::vector<int> pixIndex;
    pixIndex.reserve(np);
    for (size_t i = 0; i < np; i++) if (valid[i]) pixIndex.push_back((int) i);
    if (pixIndex.size() < 4) {
        GDALClose(ds);
        return env->NewStringUTF("{\"ok\":false,\"error\":\"not enough valid pixels\"}");
    }
    int npix = (int) pixIndex.size();
    std::vector<float> data((size_t) npix * nb);
    for (int p = 0; p < npix; p++) {
        size_t i = (size_t) pixIndex[p];
        for (int b = 0; b < nb; b++) data[(size_t) p * nb + b] = bands[b][i];
    }
    int ncomp = std::min(3, nb);
    std::vector<float> scores((size_t) npix * ncomp), loadings((size_t) ncomp * nb), eig(ncomp);
    if (gl_pca(data.data(), npix, nb, ncomp, scores.data(), loadings.data(), eig.data()) != 0) {
        GDALClose(ds);
        return env->NewStringUTF("{\"ok\":false,\"error\":\"PCA failed\"}");
    }
    // stretch each PC between 2% and 98%
    std::vector<float> lo(ncomp), hi(ncomp);
    for (int c = 0; c < ncomp; c++) {
        std::vector<float> vals(npix);
        for (int p = 0; p < npix; p++) vals[p] = scores[(size_t) p * ncomp + c];
        std::sort(vals.begin(), vals.end());
        size_t n = vals.size();
        if (c < 3 && n > 10) {
            lo[c] = vals[(size_t) (n * 0.02)];
            hi[c] = vals[std::min(n - 1, (size_t) (n * 0.98))];
        } else {
            lo[c] = vals[0];
            hi[c] = vals[n - 1];
        }
        if (!(hi[c] > lo[c])) hi[c] = lo[c] + 1.0f;
    }
    std::vector<unsigned char> pr(np, 0), pg(np, 0), pb(np, 0), pa(np, 0);
    auto ramp = [](float t) -> unsigned char { return (unsigned char) (std::clamp(t, 0.0f, 1.0f) * 255.0f); };
    for (int p = 0; p < npix; p++) {
        size_t i = (size_t) pixIndex[p];
        float t0 = (scores[(size_t) p * ncomp + 0] - lo[0]) / (hi[0] - lo[0]);
        if (ncomp >= 3) {
            float t1 = (scores[(size_t) p * ncomp + 1] - lo[1]) / (hi[1] - lo[1]);
            float t2 = (scores[(size_t) p * ncomp + 2] - lo[2]) / (hi[2] - lo[2]);
            pr[i] = ramp(t0); pg[i] = ramp(t1); pb[i] = ramp(t2);
        } else {
            // 2-band raster: amber ramp on PC1
            float t = std::clamp(t0, 0.0f, 1.0f);
            pr[i] = (unsigned char) (12 + t * 238);
            pg[i] = (unsigned char) (24 + t * 216);
            pb[i] = (unsigned char) (38 + t * 182);
        }
        pa[i] = 235;
    }
    GDALDriverH memDrv = GDALGetDriverByName("MEM");
    GDALDriverH pngDrv = GDALGetDriverByName("PNG");
    if (memDrv == nullptr || pngDrv == nullptr) {
        GDALClose(ds);
        return env->NewStringUTF("{\"ok\":false,\"error\":\"MEM or PNG driver missing\"}");
    }
    GDALDatasetH mem = GDALCreate(memDrv, "", outW, outH, 4, GDT_Byte, nullptr);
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
        GDALClose(ds);
        return env->NewStringUTF("{\"ok\":false,\"error\":\"PNG write failed\"}");
    }
    GDALClose(png);
    double total = 0.0;
    for (int c = 0; c < ncomp; c++) total += (double) eig[c];
    std::string out = "{\"ok\":true,\"width\":" + std::to_string(outW) + ",\"height\":" + std::to_string(outH) +
                      ",\"ncomp\":" + std::to_string(ncomp) + ",\"eigenvalues\":[";
    for (int c = 0; c < ncomp; c++) {
        char buf[64];
        snprintf(buf, sizeof(buf), "%s%.6g", c ? "," : "", (double) eig[c]);
        out += buf;
    }
    out += "],\"variancePct\":[";
    for (int c = 0; c < ncomp; c++) {
        char buf[64];
        snprintf(buf, sizeof(buf), "%s%.2f", c ? "," : "", total > 0 ? 100.0 * (double) eig[c] / total : 0.0);
        out += buf;
    }
    out += "],\"corners\":[";
    for (int i = 0; i < 4; i++) {
        if (i) out += ",";
        out += "[" + fmtNum(lats[i]) + "," + fmtNum(lons[i]) + "]";
    }
    out += "],\"bounds\":[" + fmtNum(minLon) + "," + fmtNum(minLat) + "," + fmtNum(maxLon) + "," + fmtNum(maxLat) + "]}";
    GDALClose(ds);
    return env->NewStringUTF(out.c_str());
}
