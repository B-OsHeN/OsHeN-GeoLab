package com.oshen.geolab.project

import android.content.Context
import android.net.Uri
import org.json.JSONArray
import org.json.JSONObject
import java.io.File
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale

data class ProjectWaypoint(
    val id: Int,
    val name: String,
    val lat: Double,
    val lon: Double,
    val time: String,
    val notes: String = "",
    val color: String = "#F2E9DA"
)

data class ProjectShape(
    val id: Int,
    val name: String,
    val kind: String, // "Polygon" or "Route"
    val pts: List<Pair<Double, Double>>, // lat, lon
    val color: String,
    val time: String
)

data class ProjectRaster(
    val pngPath: String,
    val corners: List<Pair<Double, Double>>, // lat, lon
    val bounds: List<Double>,
    val sourcePath: String = "",
    val name: String = "",
    val width: Int = 0,
    val height: Int = 0,
    val bands: Int = 1
)

data class ProjectLayer(
    val id: String,
    val name: String,
    val kind: String,
    val sub: String,
    val colorArgb: Int,
    val layerIds: List<String>,
    val visible: Boolean = true,
    val geojson: String? = null,
    val raster: ProjectRaster? = null
)

/**
 * Everything the field binder persists. Versioned JSON (schema version 1) stored as
 * `<filesDir>/projects/autosave/geolab_project.json` with raster previews kept in
 * `<filesDir>/projects/autosave/attachments/`. Coordinates are WGS84 (EPSG:4326) degrees.
 */
data class ProjectData(
    val version: Int = ProjectStore.VERSION,
    val savedAt: String = "",
    val camLat: Double = 20.0,
    val camLon: Double = 0.0,
    val camZoom: Double = 1.4,
    val coordFormat: String = "DD",
    val customCrs: String? = null,
    val gridMode: String = "OFF",
    val worldBaseOn: Boolean = true,
    val units: String = "METRIC",
    val wpCounter: Int = 1,
    val nextLayerId: Int = 1,
    val shapeCounter: Int = 1,
    val waypoints: List<ProjectWaypoint> = emptyList(),
    val shapes: List<ProjectShape> = emptyList(),
    val track: List<Pair<Double, Double>> = emptyList(), // lat, lon
    val measure: List<Pair<Double, Double>> = emptyList(), // lat, lon
    val lastTap: Pair<Double, Double>? = null, // lat, lon
    val layers: List<ProjectLayer> = emptyList()
) {
    fun toJson(): String {
        val root = JSONObject()
        root.put("format", "oshen-geolab-project")
        root.put("version", version)
        root.put("savedAt", savedAt.ifEmpty { now() })
        root.put("camLat", camLat)
        root.put("camLon", camLon)
        root.put("camZoom", camZoom)
        root.put("coordFormat", coordFormat)
        root.put("customCrs", customCrs ?: JSONObject.NULL)
        root.put("gridMode", gridMode)
        root.put("worldBaseOn", worldBaseOn)
        root.put("units", units)
        root.put("wpCounter", wpCounter)
        root.put("nextLayerId", nextLayerId)
        root.put("shapeCounter", shapeCounter)
        root.put("lastTap", lastTap?.let { JSONArray().put(it.first).put(it.second) } ?: JSONObject.NULL)

        root.put("waypoints", JSONArray().also { a ->
            waypoints.forEach { w ->
                a.put(JSONObject().apply {
                    put("id", w.id); put("name", w.name); put("lat", w.lat); put("lon", w.lon)
                    put("time", w.time); put("notes", w.notes); put("color", w.color)
                })
            }
        })
        root.put("shapes", JSONArray().also { a ->
            shapes.forEach { s ->
                a.put(JSONObject().apply {
                    put("id", s.id); put("name", s.name); put("kind", s.kind)
                    put("pts", lonLatArray(s.pts)); put("color", s.color); put("time", s.time)
                })
            }
        })
        root.put("track", lonLatArray(track))
        root.put("measure", lonLatArray(measure))
        root.put("layers", JSONArray().also { a ->
            layers.forEach { l ->
                a.put(JSONObject().apply {
                    put("id", l.id); put("name", l.name); put("kind", l.kind); put("sub", l.sub)
                    put("colorArgb", l.colorArgb); put("layers", JSONArray(l.layerIds))
                    put("visible", l.visible)
                    if (l.geojson != null) put("geojson", l.geojson)
                    l.raster?.let { r ->
                        put("raster", JSONObject().apply {
                            put("pngPath", r.pngPath)
                            put("corners", JSONArray().also { ca -> r.corners.forEach { ca.put(JSONArray().put(it.first).put(it.second)) } })
                            put("bounds", JSONArray(r.bounds))
                            put("sourcePath", r.sourcePath); put("name", r.name)
                            put("width", r.width); put("height", r.height); put("bands", r.bands)
                        })
                    }
                })
            }
        })
        return root.toString()
    }

    companion object {
        fun now(): String = SimpleDateFormat("yyyy-MM-dd HH:mm:ss", Locale.US).format(Date())

        fun fromJson(text: String): ProjectData? {
            return try {
                val o = JSONObject(text)
                val v = o.optInt("version", 0)
                if (v <= 0 || v > ProjectStore.VERSION) return null
                val waypoints = o.optJSONArray("waypoints")?.let { a ->
                    (0 until a.length()).mapNotNull { i ->
                        val w = a.optJSONObject(i) ?: return@mapNotNull null
                        ProjectWaypoint(
                            id = w.optInt("id", i + 1),
                            name = w.optString("name", "WP"),
                            lat = w.optDouble("lat"),
                            lon = w.optDouble("lon"),
                            time = w.optString("time", ""),
                            notes = w.optString("notes", ""),
                            color = w.optString("color", "#F2E9DA")
                        )
                    }.filter { it.lat.isFinite() && it.lon.isFinite() && it.lat in -90.0..90.0 && it.lon in -180.0..180.0 }
                } ?: emptyList()
                val shapes = o.optJSONArray("shapes")?.let { a ->
                    (0 until a.length()).mapNotNull { i ->
                        val s = a.optJSONObject(i) ?: return@mapNotNull null
                        val pts = latLonList(s.optJSONArray("pts"))
                        if (pts.size < 2) return@mapNotNull null
                        ProjectShape(
                            id = s.optInt("id", i + 1),
                            name = s.optString("name", "Shape"),
                            kind = s.optString("kind", if (pts.size >= 3) "Polygon" else "Route"),
                            pts = pts,
                            color = s.optString("color", "#3FB8AF"),
                            time = s.optString("time", "")
                        )
                    }
                } ?: emptyList()
                val layers = o.optJSONArray("layers")?.let { a ->
                    (0 until a.length()).mapNotNull { i ->
                        val l = a.optJSONObject(i) ?: return@mapNotNull null
                        val ids = l.optJSONArray("layers")?.let { la -> (0 until la.length()).map { la.optString(it) } } ?: emptyList()
                        val raster = l.optJSONObject("raster")?.let { r ->
                            val corners = r.optJSONArray("corners")?.let { ca ->
                                (0 until ca.length()).mapNotNull { k ->
                                    val p = ca.optJSONArray(k) ?: return@mapNotNull null
                                    if (p.length() >= 2) p.getDouble(0) to p.getDouble(1) else null
                                }
                            } ?: emptyList()
                            val bounds = r.optJSONArray("bounds")?.let { ba -> (0 until ba.length()).map { ba.optDouble(it) } } ?: emptyList()
                            if (corners.size != 4 || bounds.size != 4) return@let null
                            ProjectRaster(
                                pngPath = r.optString("pngPath", ""),
                                corners = corners,
                                bounds = bounds,
                                sourcePath = r.optString("sourcePath", ""),
                                name = r.optString("name", l.optString("name", "")),
                                width = r.optInt("width"),
                                height = r.optInt("height"),
                                bands = r.optInt("bands", 1)
                            )
                        }
                        ProjectLayer(
                            id = l.optString("id", "lyr_$i"),
                            name = l.optString("name", "Layer"),
                            kind = l.optString("kind", "Vector"),
                            sub = l.optString("sub", ""),
                            colorArgb = l.optInt("colorArgb", 0xFFE8A33D.toInt()),
                            layerIds = ids,
                            visible = l.optBoolean("visible", true),
                            geojson = if (l.has("geojson") && !l.isNull("geojson")) l.optString("geojson") else null,
                            raster = raster
                        )
                    }
                } ?: emptyList()
                val lastTap = o.optJSONArray("lastTap")?.let { t ->
                    if (t.length() >= 2) t.getDouble(0) to t.getDouble(1) else null
                }
                ProjectData(
                    version = v,
                    savedAt = o.optString("savedAt", ""),
                    camLat = o.optDouble("camLat", 20.0).takeIf { it.isFinite() } ?: 20.0,
                    camLon = o.optDouble("camLon", 0.0).takeIf { it.isFinite() } ?: 0.0,
                    camZoom = o.optDouble("camZoom", 1.4).takeIf { it.isFinite() } ?: 1.4,
                    coordFormat = o.optString("coordFormat", "DD"),
                    customCrs = if (o.has("customCrs") && !o.isNull("customCrs")) o.optString("customCrs").takeIf { it.isNotBlank() } else null,
                    gridMode = o.optString("gridMode", "OFF"),
                    worldBaseOn = o.optBoolean("worldBaseOn", true),
                    units = o.optString("units", "METRIC"),
                    wpCounter = o.optInt("wpCounter", (waypoints.maxOfOrNull { it.id } ?: 0) + 1),
                    nextLayerId = o.optInt("nextLayerId", layers.size + 1),
                    shapeCounter = o.optInt("shapeCounter", (shapes.maxOfOrNull { it.id } ?: 0) + 1),
                    waypoints = waypoints,
                    shapes = shapes,
                    track = latLonList(o.optJSONArray("track")),
                    measure = latLonList(o.optJSONArray("measure")),
                    lastTap = lastTap,
                    layers = layers
                )
            } catch (_: Throwable) {
                null
            }
        }

        private fun lonLatArray(pts: List<Pair<Double, Double>>): JSONArray = JSONArray().also { a ->
            pts.forEach { p -> a.put(JSONArray().put(p.second).put(p.first)) }
        }

        private fun latLonList(a: JSONArray?): List<Pair<Double, Double>> {
            if (a == null) return emptyList()
            return (0 until a.length()).mapNotNull { i ->
                val p = a.optJSONArray(i) ?: return@mapNotNull null
                if (p.length() < 2) return@mapNotNull null
                val lon = p.getDouble(0)
                val lat = p.getDouble(1)
                if (lat.isFinite() && lon.isFinite() && lat in -90.0..90.0 && lon in -180.0..180.0) lat to lon else null
            }
        }
    }
}

object ProjectStore {
    const val VERSION = 1
    const val FILE_NAME = "geolab_project.json"

    fun projectDir(context: Context): File = File(context.filesDir, "projects/autosave").apply { mkdirs() }
    fun attachmentsDir(context: Context): File = File(projectDir(context), "attachments").apply { mkdirs() }
    fun autosaveFile(context: Context): File = File(projectDir(context), FILE_NAME)

    /** Copy a preview attachment into the project attachment dir and return its stored path. */
    fun ensureAttachment(context: Context, srcPath: String): String {
        return try {
            if (srcPath.isEmpty()) return srcPath
            val src = File(srcPath)
            if (!src.exists()) return srcPath
            val att = attachmentsDir(context)
            val dst = File(att, src.name)
            if (dst.absolutePath == src.absolutePath) return srcPath
            if (!dst.exists() || dst.length() != src.length()) src.copyTo(dst, overwrite = true)
            dst.absolutePath
        } catch (_: Throwable) {
            srcPath
        }
    }

    fun saveAutosave(context: Context, data: ProjectData): Boolean {
        return try {
            val prepared = data.copy(
                savedAt = ProjectData.now(),
                layers = data.layers.map { l ->
                    val r = l.raster
                    if (r != null) l.copy(raster = r.copy(pngPath = ensureAttachment(context, r.pngPath))) else l
                }
            )
            val tmp = File(projectDir(context), "$FILE_NAME.tmp")
            tmp.writeText(prepared.toJson())
            val dst = autosaveFile(context)
            if (dst.exists()) dst.delete()
            val ok = tmp.renameTo(dst)
            if (!ok) {
                dst.writeText(tmp.readText())
                tmp.delete()
            }
            true
        } catch (_: Throwable) {
            false
        }
    }

    fun loadAutosave(context: Context): ProjectData? {
        return try {
            val f = autosaveFile(context)
            if (!f.exists() || f.length() == 0L) null else ProjectData.fromJson(f.readText())
        } catch (_: Throwable) {
            null
        }
    }

    fun writeToUri(context: Context, uri: Uri, json: String): String? {
        return try {
            context.contentResolver.openOutputStream(uri, "wt")?.use { it.write(json.toByteArray(Charsets.UTF_8)) }
                ?: return "cannot open output file"
            null
        } catch (t: Throwable) {
            t.message ?: t.javaClass.simpleName
        }
    }

    fun readFromUri(context: Context, uri: Uri): String? {
        return try {
            context.contentResolver.openInputStream(uri)?.bufferedReader()?.use { it.readText() }
        } catch (_: Throwable) {
            null
        }
    }

    /** Copy attachments referenced by an imported project into the app attachment dir. */
    fun importAttachments(context: Context, data: ProjectData): ProjectData =
        data.copy(layers = data.layers.map { l ->
            val r = l.raster
            if (r != null) l.copy(raster = r.copy(pngPath = ensureAttachment(context, r.pngPath))) else l
        })
}
