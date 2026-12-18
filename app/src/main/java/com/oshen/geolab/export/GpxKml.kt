package com.oshen.geolab.export

import android.util.Xml
import org.xmlpull.v1.XmlPullParser
import java.io.StringReader
import java.util.Locale

data class GpxWaypoint(val name: String, val lat: Double, val lon: Double, val notes: String = "", val time: String = "")
data class GpxTrack(val name: String, val pts: List<Pair<Double, Double>>)
data class GpxRoute(val name: String, val pts: List<Pair<Double, Double>>, val closed: Boolean = false)
data class GpxData(
    val waypoints: List<GpxWaypoint> = emptyList(),
    val tracks: List<GpxTrack> = emptyList(),
    val routes: List<GpxRoute> = emptyList()
)

private fun xmlEsc(s: String): String = s
    .replace("&", "&amp;")
    .replace("<", "&lt;")
    .replace(">", "&gt;")
    .replace("\"", "&quot;")
    .replace("'", "&apos;")

private fun fmtDeg(v: Double): String = String.format(Locale.US, "%.7f", v)

private fun isoTime(t: String): String {
    val trimmed = t.trim()
    if (trimmed.isEmpty()) return ""
    return if (trimmed.contains("T")) trimmed else trimmed.replace(' ', 'T') + "Z"
}

private fun attrDouble(parser: XmlPullParser, name: String): Double {
    val raw = parser.getAttributeValue(null, name) ?: return Double.NaN
    return raw.trim().toDoubleOrNull() ?: Double.NaN
}

private fun validLatLon(lat: Double, lon: Double): Boolean =
    lat.isFinite() && lon.isFinite() && lat in -90.0..90.0 && lon in -180.0..180.0

private fun localName(parser: XmlPullParser): String = (parser.name ?: "").substringAfter(':').lowercase(Locale.US)

/** GPX 1.1 writer/reader (pure Kotlin, no network, namespaces optional on read). */
object Gpx {
    fun build(waypoints: List<GpxWaypoint>, tracks: List<GpxTrack>, routes: List<GpxRoute>): String {
        val sb = StringBuilder()
        sb.append("<?xml version=\"1.0\" encoding=\"UTF-8\"?>\n")
        sb.append("<gpx version=\"1.1\" creator=\"OsHeN GeoLab\" xmlns=\"http://www.topografix.com/GPX/1/1\">\n")
        waypoints.forEach { w ->
            sb.append("  <wpt lat=\"").append(fmtDeg(w.lat)).append("\" lon=\"").append(fmtDeg(w.lon)).append("\">\n")
            if (w.name.isNotBlank()) sb.append("    <name>").append(xmlEsc(w.name)).append("</name>\n")
            if (w.notes.isNotBlank()) sb.append("    <desc>").append(xmlEsc(w.notes)).append("</desc>\n")
            val t = isoTime(w.time)
            if (t.isNotEmpty()) sb.append("    <time>").append(xmlEsc(t)).append("</time>\n")
            sb.append("  </wpt>\n")
        }
        routes.forEach { r ->
            val pts = if (r.closed && r.pts.size >= 3 && r.pts.first() != r.pts.last()) r.pts + r.pts.first() else r.pts
            if (pts.isNotEmpty()) {
                sb.append("  <rte>\n")
                if (r.name.isNotBlank()) sb.append("    <name>").append(xmlEsc(r.name)).append("</name>\n")
                pts.forEach { p ->
                    sb.append("    <rtept lat=\"").append(fmtDeg(p.first)).append("\" lon=\"").append(fmtDeg(p.second)).append("\"/>\n")
                }
                sb.append("  </rte>\n")
            }
        }
        tracks.forEach { t ->
            if (t.pts.isNotEmpty()) {
                sb.append("  <trk>\n")
                if (t.name.isNotBlank()) sb.append("    <name>").append(xmlEsc(t.name)).append("</name>\n")
                sb.append("    <trkseg>\n")
                t.pts.forEach { p ->
                    sb.append("      <trkpt lat=\"").append(fmtDeg(p.first)).append("\" lon=\"").append(fmtDeg(p.second)).append("\"/>\n")
                }
                sb.append("    </trkseg>\n  </trk>\n")
            }
        }
        sb.append("</gpx>\n")
        return sb.toString()
    }

    fun parse(xml: String): GpxData? {
        return try {
            val parser = Xml.newPullParser()
            try {
                parser.setFeature(XmlPullParser.FEATURE_PROCESS_NAMESPACES, false)
            } catch (_: Throwable) {
            }
            parser.setInput(StringReader(xml))
            val waypoints = mutableListOf<GpxWaypoint>()
            val tracks = mutableListOf<GpxTrack>()
            val routes = mutableListOf<GpxRoute>()
            var kind = "" // wpt / trk / rte
            var curName = ""
            var curDesc = ""
            var curTime = ""
            var curLat = Double.NaN
            var curLon = Double.NaN
            var curPts = mutableListOf<Pair<Double, Double>>()
            var field = ""
            val buf = StringBuilder()
            var sawGpx = false
            var event = parser.eventType
            while (event != XmlPullParser.END_DOCUMENT) {
                val tag = localName(parser)
                when (event) {
                    XmlPullParser.START_TAG -> when (tag) {
                        "gpx" -> sawGpx = true
                        "wpt" -> {
                            kind = "wpt"; curName = ""; curDesc = ""; curTime = ""; field = ""; buf.setLength(0)
                            curLat = attrDouble(parser, "lat"); curLon = attrDouble(parser, "lon")
                        }
                        "trk" -> {
                            kind = "trk"; curName = ""; field = ""; buf.setLength(0); curPts = mutableListOf()
                        }
                        "rte" -> {
                            kind = "rte"; curName = ""; field = ""; buf.setLength(0); curPts = mutableListOf()
                        }
                        "trkpt", "rtept" -> {
                            val la = attrDouble(parser, "lat")
                            val lo = attrDouble(parser, "lon")
                            if (validLatLon(la, lo)) curPts.add(la to lo)
                        }
                        "name" -> { field = "name"; buf.setLength(0) }
                        "desc", "cmt" -> { if (kind == "wpt") { field = "desc"; buf.setLength(0) } }
                        "time" -> { if (kind == "wpt") { field = "time"; buf.setLength(0) } }
                    }
                    XmlPullParser.TEXT -> {
                        if (field.isNotEmpty()) buf.append(parser.text ?: "")
                    }
                    XmlPullParser.END_TAG -> when (tag) {
                        "name", "desc", "cmt", "time" -> {
                            val v = buf.toString().trim()
                            if (field == "name" && v.isNotEmpty()) curName = v
                            else if (field == "desc") curDesc = v
                            else if (field == "time") curTime = v
                            field = ""
                            buf.setLength(0)
                        }
                        "wpt" -> {
                            if (kind == "wpt" && validLatLon(curLat, curLon)) {
                                waypoints.add(GpxWaypoint(curName, curLat, curLon, curDesc, curTime))
                            }
                            kind = ""
                        }
                        "rte" -> {
                            if (kind == "rte" && curPts.size >= 2) {
                                val closed = curPts.size >= 4 && curPts.first() == curPts.last()
                                val pts = if (closed) curPts.dropLast(1) else curPts
                                routes.add(GpxRoute(curName, pts, closed))
                            }
                            kind = ""
                        }
                        "trk" -> {
                            if (kind == "trk" && curPts.size >= 2) tracks.add(GpxTrack(curName, curPts))
                            kind = ""
                        }
                    }
                }
                event = parser.next()
            }
            if (!sawGpx && waypoints.isEmpty() && tracks.isEmpty() && routes.isEmpty()) null
            else GpxData(waypoints, tracks, routes)
        } catch (_: Throwable) {
            null
        }
    }
}

/** KML 2.2 writer/reader (pure Kotlin, handles Point / LineString / Polygon outer ring). */
object Kml {
    private fun coordList(pts: List<Pair<Double, Double>>): String =
        pts.joinToString(" ") { String.format(Locale.US, "%.7f,%.7f,0", it.second, it.first) }

    fun build(waypoints: List<GpxWaypoint>, tracks: List<GpxTrack>, routes: List<GpxRoute>, docName: String = "OsHeN GeoLab export"): String {
        val sb = StringBuilder()
        sb.append("<?xml version=\"1.0\" encoding=\"UTF-8\"?>\n")
        sb.append("<kml xmlns=\"http://www.opengis.net/kml/2.2\">\n<Document>\n")
        sb.append("  <name>").append(xmlEsc(docName)).append("</name>\n")
        waypoints.forEach { w ->
            sb.append("  <Placemark>\n")
            sb.append("    <name>").append(xmlEsc(w.name)).append("</name>\n")
            if (w.notes.isNotBlank()) sb.append("    <description>").append(xmlEsc(w.notes)).append("</description>\n")
            sb.append("    <Point><coordinates>").append(String.format(Locale.US, "%.7f,%.7f,0", w.lon, w.lat)).append("</coordinates></Point>\n")
            sb.append("  </Placemark>\n")
        }
        routes.forEach { r ->
            if (r.pts.size >= 2) {
                sb.append("  <Placemark>\n")
                sb.append("    <name>").append(xmlEsc(r.name)).append("</name>\n")
                if (r.closed && r.pts.size >= 3) {
                    val ring = if (r.pts.first() == r.pts.last()) r.pts else r.pts + r.pts.first()
                    sb.append("    <Polygon><outerBoundaryIs><LinearRing><coordinates>").append(coordList(ring)).append("</coordinates></LinearRing></outerBoundaryIs></Polygon>\n")
                } else {
                    sb.append("    <LineString><tessellate>1</tessellate><coordinates>").append(coordList(r.pts)).append("</coordinates></LineString>\n")
                }
                sb.append("  </Placemark>\n")
            }
        }
        tracks.forEach { t ->
            if (t.pts.size >= 2) {
                sb.append("  <Placemark>\n")
                sb.append("    <name>").append(xmlEsc(t.name.ifBlank { "Track" })).append("</name>\n")
                sb.append("    <LineString><tessellate>1</tessellate><coordinates>").append(coordList(t.pts)).append("</coordinates></LineString>\n")
                sb.append("  </Placemark>\n")
            }
        }
        sb.append("</Document>\n</kml>\n")
        return sb.toString()
    }

    private fun parseCoords(raw: String): List<Pair<Double, Double>> {
        val out = mutableListOf<Pair<Double, Double>>()
        raw.trim().split(Regex("\\s+")).forEach { tok ->
            if (tok.isNotEmpty()) {
                val parts = tok.split(',')
                if (parts.size >= 2) {
                    val lon = parts[0].trim().toDoubleOrNull()
                    val lat = parts[1].trim().toDoubleOrNull()
                    if (lat != null && lon != null && validLatLon(lat, lon)) out.add(lat to lon)
                }
            }
        }
        return out
    }

    fun parse(xml: String): GpxData? {
        return try {
            val parser = Xml.newPullParser()
            try {
                parser.setFeature(XmlPullParser.FEATURE_PROCESS_NAMESPACES, false)
            } catch (_: Throwable) {
            }
            parser.setInput(StringReader(xml))
            val waypoints = mutableListOf<GpxWaypoint>()
            val tracks = mutableListOf<GpxTrack>()
            val routes = mutableListOf<GpxRoute>()
            var inPlacemark = false
            var curName = ""
            var curDesc = ""
            var geom = "" // point / line / polygon
            var inCoords = false
            var field = ""
            val buf = StringBuilder()
            val coordBuf = StringBuilder()
            var curPts = mutableListOf<Pair<Double, Double>>()
            var sawKml = false
            var event = parser.eventType
            while (event != XmlPullParser.END_DOCUMENT) {
                val tag = localName(parser)
                when (event) {
                    XmlPullParser.START_TAG -> when (tag) {
                        "kml" -> sawKml = true
                        "placemark" -> {
                            inPlacemark = true; curName = ""; curDesc = ""; geom = ""; curPts = mutableListOf()
                            field = ""; buf.setLength(0)
                        }
                        "name" -> if (inPlacemark && geom.isEmpty()) { field = "name"; buf.setLength(0) }
                        "description" -> if (inPlacemark && geom.isEmpty()) { field = "desc"; buf.setLength(0) }
                        "point" -> if (inPlacemark) geom = "point"
                        "linestring" -> if (inPlacemark) geom = "line"
                        "polygon" -> if (inPlacemark) geom = "polygon"
                        "coordinates" -> if (inPlacemark) { inCoords = true; coordBuf.setLength(0) }
                    }
                    XmlPullParser.TEXT -> {
                        if (inCoords) coordBuf.append(parser.text ?: "")
                        else if (field.isNotEmpty()) buf.append(parser.text ?: "")
                    }
                    XmlPullParser.END_TAG -> when (tag) {
                        "name" -> { if (field == "name") { curName = buf.toString().trim(); field = ""; buf.setLength(0) } }
                        "description" -> { if (field == "desc") { curDesc = buf.toString().trim(); field = ""; buf.setLength(0) } }
                        "coordinates" -> {
                            if (inCoords) {
                                curPts.addAll(parseCoords(coordBuf.toString()))
                                inCoords = false
                                coordBuf.setLength(0)
                            }
                        }
                        "placemark" -> {
                            if (inPlacemark) {
                                when (geom) {
                                    "point" -> curPts.firstOrNull()?.let { p ->
                                        waypoints.add(GpxWaypoint(curName, p.first, p.second, curDesc))
                                    }
                                    "line" -> if (curPts.size >= 2) tracks.add(GpxTrack(curName, curPts.toList()))
                                    "polygon" -> if (curPts.size >= 3) {
                                        val closed = curPts.first() == curPts.last()
                                        val pts = if (closed) curPts.dropLast(1) else curPts.toList()
                                        if (pts.size >= 3) routes.add(GpxRoute(curName, pts, true))
                                    }
                                }
                            }
                            inPlacemark = false; geom = ""
                        }
                    }
                }
                event = parser.next()
            }
            if (!sawKml && waypoints.isEmpty() && tracks.isEmpty() && routes.isEmpty()) null
            else GpxData(waypoints, tracks, routes)
        } catch (_: Throwable) {
            null
        }
    }
}
