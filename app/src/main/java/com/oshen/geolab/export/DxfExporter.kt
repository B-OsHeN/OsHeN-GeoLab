package com.oshen.geolab.export

import org.json.JSONArray
import org.json.JSONObject
import java.util.Locale

/**
 * Minimal ASCII DXF (R12) writer. Coordinates are written in the source layer's
 * geographic units (degrees for WGS84 GeoJSON / field data).
 */
object DxfExporter {
    private fun sb() = StringBuilder()

    private fun line(s: StringBuilder, layer: String, x1: Double, y1: Double, x2: Double, y2: Double) {
        s.append("0\nLINE\n8\n").append(layer)
            .append("\n10\n").append(fmt(x1))
            .append("\n20\n").append(fmt(y1))
            .append("\n30\n0.0\n11\n").append(fmt(x2))
            .append("\n21\n").append(fmt(y2))
            .append("\n31\n0.0\n")
    }

    private fun point(s: StringBuilder, layer: String, x: Double, y: Double, label: String? = null) {
        s.append("0\nPOINT\n8\n").append(layer)
            .append("\n10\n").append(fmt(x))
            .append("\n20\n").append(fmt(y))
            .append("\n30\n0.0\n")
        if (!label.isNullOrEmpty()) {
            s.append("0\nTEXT\n8\n").append(layer)
                .append("\n10\n").append(fmt(x))
                .append("\n20\n").append(fmt(y))
                .append("\n30\n0.0\n40\n0.0008\n1\n").append(label).append("\n")
        }
    }

    private fun fmt(v: Double): String = String.format(Locale.US, "%.7f", v)

    private fun ringToLines(s: StringBuilder, layer: String, ring: JSONArray) {
        if (ring.length() < 2) return
        for (i in 0 until ring.length() - 1) {
            val a = ring.optJSONArray(i) ?: continue
            val b = ring.optJSONArray(i + 1) ?: continue
            line(s, layer, a.optDouble(0), a.optDouble(1), b.optDouble(0), b.optDouble(1))
        }
    }

    private fun addGeometry(s: StringBuilder, layer: String, geom: JSONObject?, label: String? = null) {
        if (geom == null) return
        when (val type = geom.optString("type")) {
            "Point" -> {
                val c = geom.optJSONArray("coordinates") ?: return
                point(s, layer, c.optDouble(0), c.optDouble(1), label)
            }
            "MultiPoint" -> {
                val cs = geom.optJSONArray("coordinates") ?: return
                for (i in 0 until cs.length()) {
                    val c = cs.optJSONArray(i) ?: continue
                    point(s, layer, c.optDouble(0), c.optDouble(1))
                }
            }
            "LineString" -> {
                val cs = geom.optJSONArray("coordinates") ?: return
                ringToLines(s, layer, cs)
            }
            "MultiLineString", "Polygon" -> {
                val cs = geom.optJSONArray("coordinates") ?: return
                for (i in 0 until cs.length()) {
                    val ring = cs.optJSONArray(i) ?: continue
                    // Polygon rings are arrays of coordinates; MultiLineString lines are too
                    ringToLines(s, layer, ring)
                }
            }
            "MultiPolygon" -> {
                val cs = geom.optJSONArray("coordinates") ?: return
                for (i in 0 until cs.length()) {
                    val poly = cs.optJSONArray(i) ?: continue
                    for (j in 0 until poly.length()) {
                        val ring = poly.optJSONArray(j) ?: continue
                        ringToLines(s, layer, ring)
                    }
                }
            }
            else -> if (type.isNotEmpty()) { /* unsupported geometry: skip */ }
        }
    }

    /**
     * Build a DXF document.
     * @param geoJsonLayers list of (layerName, FeatureCollection JSON string)
     * @param waypoints list of (name, lat, lon)
     * @param track list of (lat, lon)
     * @param measure list of (lat, lon)
     */
    fun build(
        geoJsonLayers: List<Pair<String, String>>,
        waypoints: List<Triple<String, Double, Double>>,
        track: List<Pair<Double, Double>>,
        measure: List<Pair<Double, Double>>
    ): String {
        val s = sb()
        s.append("0\nSECTION\n2\nHEADER\n9\n\$ACADVER\n1\nAC1009\n0\nENDSEC\n")
        s.append("0\nSECTION\n2\nENTITIES\n")

        for ((name, json) in geoJsonLayers) {
            try {
                val obj = JSONObject(json)
                val fc = if (obj.has("geojson")) JSONObject(obj.getString("geojson")) else obj
                val feats = fc.optJSONArray("features") ?: continue
                val layer = sanitizeLayer(name)
                for (i in 0 until feats.length()) {
                    val f = feats.optJSONObject(i) ?: continue
                    val geom = f.optJSONObject("geometry")
                    val props = f.optJSONObject("properties")
                    val label = props?.optString("name")?.takeIf { it.isNotBlank() }
                        ?: props?.optString("NAME")?.takeIf { it.isNotBlank() }
                    addGeometry(s, layer, geom, label)
                }
            } catch (_: Exception) {
            }
        }

        waypoints.forEach { (name, lat, lon) -> point(s, "WAYPOINTS", lon, lat, name) }
        if (track.size >= 2) {
            for (i in 0 until track.size - 1) {
                line(s, "TRACK", track[i].second, track[i].first, track[i + 1].second, track[i + 1].first)
            }
        }
        if (measure.size >= 2) {
            for (i in 0 until measure.size - 1) {
                line(s, "MEASURE", measure[i].second, measure[i].first, measure[i + 1].second, measure[i + 1].first)
            }
            if (measure.size >= 3) {
                line(s, "MEASURE", measure.last().second, measure.last().first, measure.first().second, measure.first().first)
            }
        }
        s.append("0\nENDSEC\n0\nEOF\n")
        return s.toString()
    }

    private fun sanitizeLayer(name: String): String {
        val t = name.substringBeforeLast('.').replace(Regex("[^A-Za-z0-9_]"), "_").take(24)
        return t.ifEmpty { "VECTOR" }.uppercase()
    }
}
