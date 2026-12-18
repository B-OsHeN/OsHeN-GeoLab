package com.oshen.geolab.ui

import android.Manifest
import android.content.ClipData
import android.content.ClipboardManager
import android.content.Context
import android.content.pm.PackageManager
import android.location.Location
import android.location.LocationListener
import android.location.LocationManager
import android.content.Intent
import android.graphics.Bitmap
import android.graphics.BitmapFactory
import android.graphics.Canvas as AndroidCanvas
import android.graphics.Color as AndroidColor
import android.graphics.Paint
import android.graphics.Rect
import android.graphics.Typeface
import android.graphics.pdf.PdfDocument
import android.net.Uri
import android.provider.OpenableColumns
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ColumnScope
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.BottomSheetDefaults
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.ModalBottomSheet
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.OutlinedTextFieldDefaults
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Surface
import androidx.compose.material3.Switch
import androidx.compose.material3.SwitchDefaults
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateListOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.runtime.snapshotFlow
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.toArgb
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.core.content.ContextCompat
import org.maplibre.android.style.layers.PropertyFactory.visibility
import org.maplibre.android.style.sources.GeoJsonSource
import com.oshen.geolab.IncomingIntent
import com.oshen.geolab.agent.GeoAgent
import com.oshen.geolab.crs.CoordFormat
import com.oshen.geolab.crs.Coordinates
import com.oshen.geolab.crs.ParsedCoordinate
import com.oshen.geolab.export.DxfExporter
import com.oshen.geolab.export.Gpx
import com.oshen.geolab.export.GpxRoute
import com.oshen.geolab.export.GpxTrack
import com.oshen.geolab.export.GpxWaypoint
import com.oshen.geolab.export.Kml
import com.oshen.geolab.nativebridge.GdalBridge
import com.oshen.geolab.project.ProjectData
import com.oshen.geolab.project.ProjectLayer
import com.oshen.geolab.project.ProjectRaster
import com.oshen.geolab.project.ProjectShape
import com.oshen.geolab.project.ProjectStore
import com.oshen.geolab.track.TrackService
import com.oshen.geolab.track.TrackState
import com.oshen.geolab.project.ProjectWaypoint
import com.oshen.geolab.spectral.SensorPreset
import com.oshen.geolab.spectral.continuumRemovedMean
import com.oshen.geolab.spectral.formatHits
import com.oshen.geolab.spectral.matchSceneSpectrum
import com.oshen.geolab.ui.theme.Amber
import com.oshen.geolab.ui.theme.Clay
import com.oshen.geolab.ui.theme.Ink
import com.oshen.geolab.ui.theme.Ink2
import com.oshen.geolab.ui.theme.Ink3
import com.oshen.geolab.ui.theme.Line
import com.oshen.geolab.ui.theme.Moss
import com.oshen.geolab.ui.theme.Sand
import com.oshen.geolab.ui.theme.SandDim
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.collectLatest
import org.maplibre.android.style.expressions.Expression
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import org.json.JSONArray
import org.json.JSONObject
import org.maplibre.android.camera.CameraUpdateFactory
import org.maplibre.android.geometry.LatLng
import org.maplibre.android.geometry.LatLngBounds
import org.maplibre.android.geometry.LatLngQuad
import org.maplibre.android.maps.MapLibreMap
import org.maplibre.android.style.layers.CircleLayer
import org.maplibre.android.style.layers.FillLayer
import org.maplibre.android.style.layers.LineLayer
import org.maplibre.android.style.layers.PropertyFactory.circleColor
import org.maplibre.android.style.layers.PropertyFactory.circleRadius
import org.maplibre.android.style.layers.PropertyFactory.circleStrokeColor
import org.maplibre.android.style.layers.PropertyFactory.circleStrokeWidth
import org.maplibre.android.style.layers.PropertyFactory.fillColor
import org.maplibre.android.style.layers.PropertyFactory.fillOpacity
import org.maplibre.android.style.layers.PropertyFactory.lineColor
import org.maplibre.android.style.layers.PropertyFactory.lineWidth
import org.maplibre.android.style.layers.PropertyFactory.rasterOpacity
import org.maplibre.android.style.layers.RasterLayer
import org.maplibre.android.style.sources.ImageSource
import org.maplibre.android.style.sources.RasterSource
import java.io.File
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale
import kotlin.math.abs
import kotlin.math.cos
import kotlin.math.pow

enum class Tab(val label: String) {
    Layers("Layers"),
    Tools("Tools"),
    AI("AI")
}

private val WP_COLORS = listOf("#F2E9DA", "#E8A33D", "#3FB8AF", "#D9694F", "#5B9BD5", "#7FA65A")
private val SHAPE_COLORS = listOf("#3FB8AF", "#E8A33D", "#D9694F", "#5B9BD5")

private data class Waypoint(
    val id: Int,
    val name: String,
    val lat: Double,
    val lon: Double,
    val time: String,
    val notes: String = "",
    val color: String = WP_COLORS[0]
)

private data class ShapeEntry(
    val id: Int,
    val name: String,
    val kind: String,
    val pts: List<Pair<Double, Double>>,
    val color: String,
    val time: String
)

private data class LayerEntry(
    val id: String,
    val name: String,
    val kind: String,
    val sub: String,
    val color: Color,
    val layerIds: List<String>,
    val visible: Boolean = true,
    val geojson: String? = null,
    val raster: RasterPreview? = null
)

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun GeoLabApp() {
    val context = LocalContext.current
    remember { GdalBridge.initProj(context.applicationContext); true }
    var tab by remember { mutableStateOf(Tab.Layers) }
    var sheetOpen by remember { mutableStateOf(false) }

    val styleJson = remember { readAsset(context, "demo_style.json") }
    val mapRef = remember { mutableStateOf<MapLibreMap?>(null) }
    val scope = rememberCoroutineScope()

    val restored = remember { ProjectStore.loadAutosave(context) }

    var status by remember { mutableStateOf("Drag to pan the world · tap the map for coordinates") }
    var openedFile by remember { mutableStateOf<String?>(null) }
    var camLat by remember { mutableStateOf(restored?.camLat ?: 20.0) }
    var camLon by remember { mutableStateOf(restored?.camLon ?: 0.0) }
    var camZoom by remember { mutableStateOf(restored?.camZoom ?: 1.4) }

    // M6a: coordinates HUD, grid overlay, bundled world outline (persisted in the project)
    val worldLand = remember { readAsset(context, "ne_110m_countries_compact.geojson") }
    val worldCoast = remember { readAsset(context, "ne_110m_coastline_compact.geojson") }
    var coordFormat by remember {
        mutableStateOf(runCatching { CoordFormat.valueOf(restored?.coordFormat ?: "DD") }.getOrDefault(CoordFormat.DD))
    }
    var customCrs by remember { mutableStateOf(restored?.customCrs) }
    var gridMode by remember {
        mutableStateOf(runCatching { GridMode.valueOf(restored?.gridMode ?: "OFF") }.getOrDefault(GridMode.OFF))
    }
    var worldBaseOn by remember { mutableStateOf(restored?.worldBaseOn ?: true) }
    var lastTap by remember { mutableStateOf(restored?.lastTap) }
    var units by remember {
        mutableStateOf(runCatching { UnitSystem.valueOf(restored?.units ?: "METRIC") }.getOrDefault(UnitSystem.METRIC))
    }
    var pendingFocus by remember { mutableStateOf<Pair<Double, Double>?>(null) }
    var gotoText by remember { mutableStateOf("") }
    val hudLine: String = lastTap?.let {
        Coordinates.format(it.first, it.second, coordFormat, customCrs)
    } ?: "Tap the map for coordinates"

    val layers = remember {
        mutableStateListOf<LayerEntry>().apply { restored?.layers?.forEach { add(it.toLayerEntry()) } }
    }
    var nextLayerId by remember { mutableStateOf(restored?.nextLayerId ?: 1) }

    // M4/M6b field tools: waypoints (with notes/colour), saved shapes, GPS track, distance/area measurement
    val waypoints = remember {
        mutableStateListOf<Waypoint>().apply { restored?.waypoints?.forEach { add(it.toWaypoint()) } }
    }
    var wpCounter by remember { mutableStateOf(restored?.wpCounter ?: 1) }
    val shapes = remember {
        mutableStateListOf<ShapeEntry>().apply { restored?.shapes?.forEach { add(it.toShape()) } }
    }
    var shapeCounter by remember { mutableStateOf(restored?.shapeCounter ?: 1) }
    val track = remember {
        mutableStateListOf<Pair<Double, Double>>().apply { restored?.track?.forEach { add(it) } }
    }
    var measuring by remember { mutableStateOf(false) }
    val measurePts = remember {
        mutableStateListOf<Pair<Double, Double>>().apply { restored?.measure?.forEach { add(it) } }
    }
    var lastSaved by remember { mutableStateOf(restored?.savedAt?.takeIf { it.isNotEmpty() }) }
    var editingWp by remember { mutableStateOf<Waypoint?>(null) }
    val locManager = remember { context.getSystemService(Context.LOCATION_SERVICE) as LocationManager }
    val mbtiles = remember { MbtilesServer() }
    var afterGrant by remember { mutableStateOf<(() -> Unit)?>(null) }
    var notifAfter by remember { mutableStateOf<(() -> Unit)?>(null) }
    val permLauncher = rememberLauncherForActivityResult(ActivityResultContracts.RequestPermission()) { granted ->
        val action = afterGrant
        afterGrant = null
        if (granted) action?.invoke() else openedFile = "Location permission denied — use the map or allow Location in app settings"
    }
    val notifLauncher = rememberLauncherForActivityResult(ActivityResultContracts.RequestPermission()) { _ ->
        val action = notifAfter
        notifAfter = null
        action?.invoke()
    }
    fun withLocation(onOk: () -> Unit) {
        if (ContextCompat.checkSelfPermission(context, Manifest.permission.ACCESS_FINE_LOCATION) == PackageManager.PERMISSION_GRANTED) {
            onOk()
        } else {
            afterGrant = onOk
            permLauncher.launch(Manifest.permission.ACCESS_FINE_LOCATION)
        }
    }
    val tracking = TrackState.active
    val trackingPaused = TrackState.paused
    val trackVersion = TrackState.version
    val trackSegs: () -> List<List<Pair<Double, Double>>> = {
        if (TrackState.segments.isNotEmpty()) TrackState.segmentLists() else emptyList()
    }
    fun syncField() {
        mapRef.value?.let { pushFieldOverlays(it, waypoints, track, measurePts, shapes, trackSegs()) }
    }
    // M7a: mirror the foreground recorder's points into the project track + map overlay
    LaunchedEffect(trackVersion) {
        if (TrackState.segments.isNotEmpty()) {
            val pts = TrackState.flatPoints()
            track.clear()
            pts.forEach { track.add(it) }
            syncField()
        }
    }
    val captureWaypoint: () -> Unit = {
        withLocation {
            val loc = lastKnownLocation(locManager)
            val lat = loc?.first ?: camLat
            val lon = loc?.second ?: camLon
            val name = String.format(Locale.US, "WP%02d", wpCounter)
            val time = SimpleDateFormat("yyyy-MM-dd HH:mm:ss", Locale.US).format(Date())
            waypoints.add(Waypoint(wpCounter, name, lat, lon, time))
            wpCounter++
            syncField()
            openedFile = String.format(Locale.US, "%s · %.5f°, %.5f°%s", name, lat, lon, if (loc == null) " (map centre — no GPS fix yet)" else "")
        }
    }
    val startTrack: () -> Unit = {
        withLocation {
            val proceed: () -> Unit = {
                TrackService.send(context, TrackService.ACTION_START)
                openedFile = "Track recording started in background (foreground service) — waiting for GPS fixes…"
            }
            if (android.os.Build.VERSION.SDK_INT >= 33 &&
                ContextCompat.checkSelfPermission(context, Manifest.permission.POST_NOTIFICATIONS) != PackageManager.PERMISSION_GRANTED
            ) {
                notifAfter = proceed
                notifLauncher.launch(Manifest.permission.POST_NOTIFICATIONS)
            } else {
                proceed()
            }
        }
    }
    val pauseTrack: () -> Unit = {
        TrackService.send(context, TrackService.ACTION_PAUSE)
        openedFile = "Track paused — resume to start a new segment"
    }
    val resumeTrack: () -> Unit = {
        TrackService.send(context, TrackService.ACTION_RESUME)
        openedFile = "Track resumed — new segment started"
    }
    val stopTrack: () -> Unit = {
        TrackService.send(context, TrackService.ACTION_STOP)
        openedFile = "Track stopped · ${track.size} points · ${formatDistance(TrackState.distanceM, units)}"
    }
    val newTrackSegment: () -> Unit = {
        if (TrackState.active) {
            TrackState.newSegment()
            openedFile = "New track segment started (${TrackState.segments.size})"
        }
    }
    val clearTrack: () -> Unit = {
        if (TrackState.active) {
            openedFile = "Stop recording before clearing the track"
        } else {
            TrackState.clear()
            track.clear()
            syncField()
            openedFile = "Track cleared"
        }
    }
    val clearField: () -> Unit = {
        measurePts.clear()
        measuring = false
        syncField()
        openedFile = "Measurement cleared"
    }
    val saveShape: () -> Unit = {
        if (measurePts.size < 2) {
            openedFile = "Add at least 2 points in Measure mode, then save as shape"
        } else {
            val id = shapeCounter++
            val kind = if (measurePts.size >= 3) "Polygon" else "Route"
            val time = SimpleDateFormat("yyyy-MM-dd HH:mm:ss", Locale.US).format(Date())
            val name = String.format(Locale.US, "Shape%02d", id)
            val color = SHAPE_COLORS[(id - 1).mod(SHAPE_COLORS.size)]
            shapes.add(ShapeEntry(id, name, kind, measurePts.toList(), color, time))
            val n = measurePts.size
            measurePts.clear()
            measuring = false
            syncField()
            openedFile = "Saved $name · $kind · $n points (persisted in project)"
        }
    }
    val focusLatLon: (Double, Double, Double) -> Unit = { lat, lon, minZoom ->
        lastTap = lat to lon
        val z = if (camZoom < minZoom) minZoom else camZoom
        mapRef.value?.animateCamera(CameraUpdateFactory.newLatLngZoom(LatLng(lat, lon), z))
    }
    val focusShape: (ShapeEntry) -> Unit = { sh ->
        val map = mapRef.value
        if (map != null && sh.pts.isNotEmpty()) {
            try {
                val lat0 = sh.pts.minOf { it.first }
                val lat1 = sh.pts.maxOf { it.first }
                val lon0 = sh.pts.minOf { it.second }
                val lon1 = sh.pts.maxOf { it.second }
                if (lat1 - lat0 < 1e-6 && lon1 - lon0 < 1e-6) {
                    map.animateCamera(CameraUpdateFactory.newLatLngZoom(LatLng(lat0, lon0), 14.0))
                } else {
                    val b = LatLngBounds.Builder().include(LatLng(lat0, lon0)).include(LatLng(lat1, lon1)).build()
                    map.animateCamera(CameraUpdateFactory.newLatLngBounds(b, 140))
                }
                lastTap = sh.pts.first()
            } catch (_: Exception) {
            }
        }
    }
    val deleteShape: (ShapeEntry) -> Unit = { sh ->
        shapes.removeAll { it.id == sh.id }
        syncField()
        openedFile = "Deleted ${sh.name}"
    }
    val updateWp: (Waypoint) -> Unit = { w ->
        val i = waypoints.indexOfFirst { it.id == w.id }
        if (i >= 0) waypoints[i] = w
        syncField()
        openedFile = "Updated ${w.name}"
    }
    val deleteWp: (Waypoint) -> Unit = { w ->
        waypoints.removeAll { it.id == w.id }
        syncField()
        openedFile = "Deleted ${w.name}"
    }
    val copyHud: () -> Unit = {
        try {
            val cm = context.getSystemService(Context.CLIPBOARD_SERVICE) as ClipboardManager
            cm.setPrimaryClip(ClipData.newPlainText("GeoLab coordinate", hudLine))
            openedFile = "Copied to clipboard: $hudLine"
        } catch (t: Throwable) {
            openedFile = "Copy failed: ${t.message ?: t.javaClass.simpleName}"
        }
    }
    val shareHud: () -> Unit = {
        try {
            val ll = lastTap
            val geo = if (ll != null) String.format(Locale.US, "geo:%.6f,%.6f", ll.first, ll.second) else ""
            val body = hudLine + (if (geo.isNotEmpty()) "\n$geo" else "") + "\n— OsHeN GeoLab"
            val send = Intent(Intent.ACTION_SEND).apply {
                type = "text/plain"
                putExtra(Intent.EXTRA_TEXT, body)
            }
            context.startActivity(Intent.createChooser(send, "Share coordinates"))
        } catch (t: Throwable) {
            openedFile = "Share failed: ${t.message ?: t.javaClass.simpleName}"
        }
    }
    val cycleFormat: () -> Unit = {
        val formats = if (customCrs != null) CoordFormat.entries else CoordFormat.entries.filter { it != CoordFormat.EPSG }
        val idx = formats.indexOf(coordFormat)
        coordFormat = formats[(idx + 1) % formats.size]
    }
    val cycleGrid: () -> Unit = {
        val modes = GridMode.entries
        gridMode = modes[(modes.indexOf(gridMode) + 1) % modes.size]
    }
    val setWorldBase: (Boolean) -> Unit = { on ->
        worldBaseOn = on
        val st = mapRef.value?.style
        if (st != null) {
            try {
                listOf("world_fill", "world_line").forEach { lid ->
                    st.getLayer(lid)?.setProperties(visibility(if (on) "visible" else "none"))
                }
            } catch (_: Exception) {
            }
        }
    }
    val goToCoordinate: () -> Unit = {
        val parsed = Coordinates.parse(gotoText)
        if (parsed == null) {
            openedFile = "Could not parse that coordinate — try 30.12 -5.45 · 30°07'N 5°27'W · 29N 456789 3345678 · 29SND1234567890 · EPSG:32629 456789 3345678"
        } else {
            lastTap = parsed.lat to parsed.lon
            val z = if (camZoom < 5.0) 10.0 else camZoom
            mapRef.value?.animateCamera(CameraUpdateFactory.newLatLngZoom(LatLng(parsed.lat, parsed.lon), z))
            openedFile = "Go to ${Coordinates.formatDd(parsed.lat, parsed.lon)} (${parsed.note})"
        }
    }
    val applyCrs: (String) -> Unit = { raw ->
        val crs = raw.trim().uppercase().replace(" ", "")
        if (crs.isEmpty()) {
            customCrs = null
            if (coordFormat == CoordFormat.EPSG) coordFormat = CoordFormat.DD
            openedFile = "Custom CRS cleared — HUD back to WGS84"
        } else if (!Regex("^EPSG:\\d{3,6}$").matches(crs)) {
            openedFile = "Enter a CRS code like EPSG:32629 or EPSG:2154"
        } else if (!Coordinates.validateCrs(crs)) {
            openedFile = "CRS $crs not recognised by PROJ (proj.db missing or unknown code)"
        } else {
            customCrs = crs
            coordFormat = CoordFormat.EPSG
            openedFile = "Custom CRS set: $crs — HUD now shows coordinates in $crs"
        }
    }
    val exportWaypoints: () -> Unit = {
        if (waypoints.isEmpty()) openedFile = "No waypoints yet — capture one first"
        else scope.launch {
            openedFile = withContext(Dispatchers.IO) {
                val sb = StringBuilder("name,latitude,longitude,time,color,notes\n")
                waypoints.forEach { w ->
                    val notes = "\"" + w.notes.replace("\"", "\"\"") + "\""
                    val name = "\"" + w.name.replace("\"", "\"\"") + "\""
                    sb.append("$name,${w.lat},${w.lon},${w.time},${w.color},$notes\n")
                }
                writeCsvToDownloads(context, "geolab_waypoints.csv", sb.toString())
            }
        }
    }
    val exportTrack: () -> Unit = {
        if (track.isEmpty()) openedFile = "No track points yet — record a track first"
        else scope.launch {
            openedFile = withContext(Dispatchers.IO) {
                val sb = StringBuilder("seq,latitude,longitude\n")
                track.forEachIndexed { i, p -> sb.append("${i + 1},${p.first},${p.second}\n") }
                writeCsvToDownloads(context, "geolab_track.csv", sb.toString())
            }
        }
    }
    val exportDxf: () -> Unit = {
        val vecLayers = layers.mapNotNull { e -> e.geojson?.let { e.name to it } }
        if (vecLayers.isEmpty() && waypoints.isEmpty() && track.isEmpty() && measurePts.isEmpty()) {
            openedFile = "Nothing to export yet — open a vector layer or capture field data first"
        } else {
            scope.launch {
                openedFile = withContext(Dispatchers.IO) {
                    try {
                        val content = DxfExporter.build(
                            geoJsonLayers = vecLayers,
                            waypoints = waypoints.map { Triple(it.name, it.lat, it.lon) },
                            track = track.toList(),
                            measure = measurePts.toList()
                        )
                        val dir = File(context.cacheDir, "exports").apply { mkdirs() }
                        val f = File(dir, "geolab_export.dxf")
                        f.writeText(content)
                        publishToDownloads(context, f, "geolab_export.dxf", "application/dxf")
                        "Saved DXF → geolab_export.dxf (${vecLayers.size} vector layer${if (vecLayers.size == 1) "" else "s"}, ${waypoints.size} waypoints, ${track.size} track pts) in Download/OsHeN-GeoLab"
                    } catch (t: Throwable) {
                        "DXF export failed: ${t.message ?: t.javaClass.simpleName}"
                    }
                }
            }
        }
    }
    val gpxWaypoints: () -> List<GpxWaypoint> = {
        waypoints.map { GpxWaypoint(it.name, it.lat, it.lon, it.notes, it.time) }
    }
    val gpxRoutes: () -> List<GpxRoute> = {
        shapes.map { GpxRoute(it.name, it.pts, it.kind == "Polygon") }
    }
    val gpxTracks: () -> List<GpxTrack> = {
        if (track.size >= 2) listOf(GpxTrack("GPS track", track.toList())) else emptyList()
    }
    val exportGpx: () -> Unit = {
        if (waypoints.isEmpty() && shapes.isEmpty() && track.size < 2) {
            openedFile = "Nothing to export yet — capture waypoints, record a track or save a shape first"
        } else {
            scope.launch {
                openedFile = withContext(Dispatchers.IO) {
                    try {
                        val content = Gpx.build(gpxWaypoints(), gpxTracks(), gpxRoutes())
                        val dir = File(context.cacheDir, "exports").apply { mkdirs() }
                        val f = File(dir, "geolab_export.gpx")
                        f.writeText(content)
                        publishToDownloads(context, f, "geolab_export.gpx", "application/gpx+xml")
                        "Saved GPX → geolab_export.gpx (${waypoints.size} waypoints, ${shapes.size} routes/polygons, ${track.size} track pts) in Download/OsHeN-GeoLab"
                    } catch (t: Throwable) {
                        "GPX export failed: ${t.message ?: t.javaClass.simpleName}"
                    }
                }
            }
        }
    }
    val exportKml: () -> Unit = {
        if (waypoints.isEmpty() && shapes.isEmpty() && track.size < 2) {
            openedFile = "Nothing to export yet — capture waypoints, record a track or save a shape first"
        } else {
            scope.launch {
                openedFile = withContext(Dispatchers.IO) {
                    try {
                        val content = Kml.build(gpxWaypoints(), gpxTracks(), gpxRoutes())
                        val dir = File(context.cacheDir, "exports").apply { mkdirs() }
                        val f = File(dir, "geolab_export.kml")
                        f.writeText(content)
                        publishToDownloads(context, f, "geolab_export.kml", "application/vnd.google-earth.kml+xml")
                        "Saved KML → geolab_export.kml (${waypoints.size} placemarks, ${shapes.size} shapes, ${track.size} track pts) in Download/OsHeN-GeoLab"
                    } catch (t: Throwable) {
                        "KML export failed: ${t.message ?: t.javaClass.simpleName}"
                    }
                }
            }
        }
    }
    val importGpxKmlText: (String, String) -> String = { fileName, xml ->
        val isKml = fileName.lowercase(Locale.US).endsWith(".kml") ||
            xml.take(2000).contains("<kml", ignoreCase = true)
        val parsed = if (isKml) Kml.parse(xml) else Gpx.parse(xml)
        if (parsed == null) {
            "Could not parse $fileName — expected GPX or KML"
        } else {
            var nWp = 0
            var nShape = 0
            parsed.waypoints.forEach { w ->
                val id = wpCounter++
                val nm = w.name.ifBlank { String.format(Locale.US, "WP%02d", id) }
                val tm = w.time.ifBlank { ProjectData.now() }
                waypoints.add(Waypoint(id, nm.take(60), w.lat, w.lon, tm, w.notes.take(500), WP_COLORS[0]))
                nWp++
            }
            parsed.routes.forEach { r ->
                val pts = if (r.closed && r.pts.size >= 3 && r.pts.first() == r.pts.last()) r.pts.dropLast(1) else r.pts
                if (pts.size >= 2) {
                    val id = shapeCounter++
                    val kind = if (r.closed && pts.size >= 3) "Polygon" else "Route"
                    val nm = r.name.ifBlank { String.format(Locale.US, "Shape%02d", id) }
                    shapes.add(ShapeEntry(id, nm.take(60), kind, pts, SHAPE_COLORS[(id - 1).mod(SHAPE_COLORS.size)], ProjectData.now()))
                    nShape++
                }
            }
            parsed.tracks.forEach { t ->
                if (t.pts.size >= 2) {
                    if (track.isEmpty()) {
                        if (!TrackState.active) TrackState.clear()
                        track.clear()
                        t.pts.forEach { track.add(it) }
                    } else {
                        val id = shapeCounter++
                        val nm = t.name.ifBlank { String.format(Locale.US, "Route%02d", id) }
                        shapes.add(ShapeEntry(id, nm.take(60), "Route", t.pts, SHAPE_COLORS[(id - 1).mod(SHAPE_COLORS.size)], ProjectData.now()))
                    }
                    nShape++
                }
            }
            syncField()
            "Imported $fileName · $nWp waypoint(s), $nShape route/track/shape(s)"
        }
    }
    val makeReport: () -> Unit = {
        val map = mapRef.value
        if (map == null) {
            openedFile = "Map is not ready yet"
        } else {
            openedFile = "Rendering map report…"
            map.snapshot(object : MapLibreMap.SnapshotReadyCallback {
                override fun onSnapshotReady(snapshot: Bitmap) {
                    val layerNames = layers.map { it.name }
                    val wp = waypoints.toList()
                    val tr = track.toList()
                    val mp = measurePts.toList()
                    val camInfo = String.format(Locale.US, "Centre %.4f°, %.4f° · zoom %.2f", camLat, camLon, camZoom)
                    scope.launch {
                        openedFile = withContext(Dispatchers.IO) {
                            saveMapReport(context, snapshot, layerNames, wp, tr, mp, camInfo)
                        }
                    }
                }
            })
        }
    }
    DisposableEffect(Unit) {
        onDispose {
            mbtiles.stop()
        }
    }

    var activeRasterPath by remember { mutableStateOf<String?>(null) }
    var activeRasterName by remember { mutableStateOf("") }
    var activeRasterLayerId by remember { mutableStateOf<String?>(null) }
    var lastFormula by remember { mutableStateOf("B1") }
    var lastTitle by remember { mutableStateOf("Band 1") }
    val aiLog = remember { mutableStateListOf<String>() }

    // M6b: project bundle (versioned JSON + attachments in app files, SAF export/import, debounced autosave)
    val projectSnapshot: () -> ProjectData = {
        ProjectData(
            camLat = camLat,
            camLon = camLon,
            camZoom = camZoom,
            coordFormat = coordFormat.name,
            customCrs = customCrs,
            gridMode = gridMode.name,
            worldBaseOn = worldBaseOn,
            units = units.name,
            wpCounter = wpCounter,
            nextLayerId = nextLayerId,
            shapeCounter = shapeCounter,
            waypoints = waypoints.map { it.toProject() },
            shapes = shapes.map { it.toProject() },
            track = track.toList(),
            measure = measurePts.toList(),
            lastTap = lastTap,
            layers = layers.map { it.toProject() }
        )
    }
    val applyProject: (ProjectData) -> Unit = { data ->
        val map = mapRef.value
        val st = map?.style
        layers.forEach { entry ->
            if (st != null) {
                entry.layerIds.forEach { lid -> st.getLayer(lid)?.let { l -> st.removeLayer(l) } }
                st.getSource(entry.id)?.let { src -> st.removeSource(src) }
            }
        }
        layers.clear()
        waypoints.clear(); data.waypoints.forEach { waypoints.add(it.toWaypoint()) }
        shapes.clear(); data.shapes.forEach { shapes.add(it.toShape()) }
        if (!TrackState.active) TrackState.clear()
        track.clear(); data.track.forEach { track.add(it) }
        measurePts.clear(); data.measure.forEach { measurePts.add(it) }
        data.layers.forEach { layers.add(it.toLayerEntry()) }
        wpCounter = maxOf(data.wpCounter, (waypoints.maxOfOrNull { it.id } ?: 0) + 1)
        shapeCounter = maxOf(data.shapeCounter, (shapes.maxOfOrNull { it.id } ?: 0) + 1)
        nextLayerId = maxOf(data.nextLayerId, layers.size + 1)
        coordFormat = runCatching { CoordFormat.valueOf(data.coordFormat) }.getOrDefault(CoordFormat.DD)
        customCrs = data.customCrs
        gridMode = runCatching { GridMode.valueOf(data.gridMode) }.getOrDefault(GridMode.OFF)
        worldBaseOn = data.worldBaseOn
        units = runCatching { UnitSystem.valueOf(data.units) }.getOrDefault(UnitSystem.METRIC)
        lastTap = data.lastTap
        camLat = data.camLat
        camLon = data.camLon
        camZoom = data.camZoom
        if (map != null) {
            try {
                listOf("world_fill", "world_line").forEach { lid ->
                    st?.getLayer(lid)?.setProperties(visibility(if (data.worldBaseOn) "visible" else "none"))
                }
            } catch (_: Exception) {
            }
            restoreLayersOnMap(map, data.layers, fit = false)
            map.moveCamera(CameraUpdateFactory.newLatLngZoom(LatLng(data.camLat, data.camLon), data.camZoom))
        }
        val ras = data.layers.firstOrNull { it.raster != null && File(it.raster.pngPath).exists() }
        if (ras?.raster != null) {
            activeRasterPath = ras.raster.sourcePath
            activeRasterName = ras.raster.name.ifEmpty { ras.name }
            activeRasterLayerId = ras.id
        } else {
            activeRasterPath = null
            activeRasterName = ""
            activeRasterLayerId = null
        }
        syncField()
    }
    val exportProjectLauncher = rememberLauncherForActivityResult(ActivityResultContracts.CreateDocument("application/json")) { uri ->
        if (uri != null) {
            scope.launch {
                val data = projectSnapshot()
                openedFile = withContext(Dispatchers.IO) {
                    val err = ProjectStore.writeToUri(context, uri, data.toJson())
                    if (err == null) {
                        "Project exported · ${data.layers.size} layer(s), ${data.waypoints.size} waypoint(s), ${data.shapes.size} shape(s), ${data.track.size} track pts"
                    } else {
                        "Project export failed: $err"
                    }
                }
            }
        }
    }
    val importProjectLauncher = rememberLauncherForActivityResult(ActivityResultContracts.OpenDocument()) { uri ->
        if (uri != null) {
            scope.launch {
                openedFile = withContext(Dispatchers.IO) {
                    val text = ProjectStore.readFromUri(context, uri)
                    val data = text?.let { ProjectData.fromJson(it) }
                    if (data == null) {
                        "Not a GeoLab project — expected ${ProjectStore.FILE_NAME} (format version 1)"
                    } else {
                        val imported = ProjectStore.importAttachments(context, data)
                        withContext(Dispatchers.Main) { applyProject(imported) }
                        "Project opened · ${imported.layers.size} layer(s), ${imported.waypoints.size} waypoint(s), ${imported.shapes.size} shape(s)"
                    }
                }
            }
        }
    }
    LaunchedEffect(Unit) {
        snapshotFlow { projectSnapshot() }
            .collectLatest { data ->
                delay(1200)
                val ok = withContext(Dispatchers.IO) { ProjectStore.saveAutosave(context, data) }
                if (ok) lastSaved = SimpleDateFormat("HH:mm:ss", Locale.US).format(Date())
            }
    }

    val analyze: (String, String) -> Unit = { formula, title ->
        val src = activeRasterPath
        val targetId = activeRasterLayerId
        if (src == null || targetId == null) {
            openedFile = "Open a raster first (Open) — analysis needs a raster layer"
        } else {
            lastFormula = formula
            lastTitle = title
            openedFile = "Computing $title…"
            scope.launch {
                val res = withContext(Dispatchers.IO) { analyzeRaster(src, activeRasterName, title, formula) }
                openedFile = res.label
                mapRef.value?.let { map ->
                    res.raster?.let { r ->
                        replaceRasterOverlay(map, targetId, r)
                        val i = layers.indexOfFirst { it.id == targetId }
                        if (i >= 0) {
                            layers[i] = layers[i].copy(sub = "GeoTIFF · preview: $title · ${r.width} × ${r.height} px", raster = r)
                        }
                    }
                }
            }
        }
    }

    val exportTif: () -> Unit = {
        val src = activeRasterPath
        if (src == null) {
            openedFile = "Open a raster first (Open) — export needs a raster layer"
        } else {
            val formula = lastFormula
            val title = lastTitle
            openedFile = "Exporting full-resolution GeoTIFF…"
            scope.launch {
                openedFile = withContext(Dispatchers.IO) {
                    exportRasterFile(context, src, activeRasterName, title, formula)
                }
            }
        }
    }
    val runPca: () -> Unit = {
        val src = activeRasterPath
        val targetId = activeRasterLayerId
        if (src == null || targetId == null) {
            openedFile = "Open a raster first (Open) — PCA needs a multi-band raster"
        } else {
            openedFile = "Computing PCA composite…"
            scope.launch {
                val res = withContext(Dispatchers.IO) { pcaRaster(src, activeRasterName) }
                openedFile = res.label
                mapRef.value?.let { map ->
                    res.raster?.let { r ->
                        replaceRasterOverlay(map, targetId, r)
                        val i = layers.indexOfFirst { it.id == targetId }
                        if (i >= 0) {
                            layers[i] = layers[i].copy(sub = "GeoTIFF · preview: PCA composite · ${r.width} × ${r.height} px", raster = r)
                        }
                    }
                }
            }
        }
    }

    val openAsLayer: (Uri) -> Unit = { uri ->
        openedFile = "Reading…"
        scope.launch {
            val result = withContext(Dispatchers.IO) { inspectFile(context, uri) }
            openedFile = result.label
            val map = mapRef.value
            val id = "lyr_${nextLayerId++}"
            if (result.raster != null) {
                activeRasterPath = result.raster.sourcePath
                activeRasterName = result.raster.name
                activeRasterLayerId = id
                layers.add(
                    0,
                    LayerEntry(
                        id = id,
                        name = result.raster.name,
                        kind = "Raster",
                        sub = "GDAL · ${result.raster.width} × ${result.raster.height} px · ${result.raster.bands} band${if (result.raster.bands == 1) "" else "s"}",
                        color = Moss,
                        layerIds = listOf("${id}_layer"),
                        raster = result.raster
                    )
                )
                if (map != null) addRasterOverlay(map, id, result.raster)
            } else if (result.vectorJson != null) {
                layers.add(
                    0,
                    LayerEntry(
                        id = id,
                        name = result.vectorName.ifEmpty { "Vector layer" },
                        kind = "Vector",
                        sub = "GDAL · ${result.vectorSub}",
                        color = Amber,
                        layerIds = listOf("${id}_line", "${id}_pt"),
                        geojson = result.vectorJson
                    )
                )
                if (map != null) addVectorOverlay(map, id, result.vectorJson)
            }
        }
    }
    val openPicked: (Uri) -> Unit = { uri ->
        try {
            context.contentResolver.takePersistableUriPermission(uri, Intent.FLAG_GRANT_READ_URI_PERMISSION)
        } catch (_: Exception) {
        }
        val picked = displayName(context, uri)
        val lower = picked.lowercase(Locale.US)
        if (lower.endsWith(".mbtiles")) {
            openedFile = "Opening offline basemap…"
            scope.launch {
                val ok = withContext(Dispatchers.IO) { mbtiles.start(context, uri) }
                if (ok) {
                    val map = mapRef.value
                    if (map != null) addBasemapLayer(map, mbtiles.port)
                    openedFile = "Offline basemap · ${mbtiles.info}"
                } else {
                    openedFile = "MBTiles failed: ${mbtiles.info}"
                }
            }
        } else if (lower.endsWith(".gpx") || lower.endsWith(".kml")) {
            openedFile = "Reading $picked…"
            scope.launch {
                val text = withContext(Dispatchers.IO) { ProjectStore.readFromUri(context, uri) }
                openedFile = if (text == null) "Cannot read $picked" else importGpxKmlText(picked, text)
            }
        } else if (lower.endsWith(".json")) {
            openedFile = "Reading…"
            scope.launch {
                val text = withContext(Dispatchers.IO) { ProjectStore.readFromUri(context, uri) }
                val project = if (text != null && text.contains("oshen-geolab-project")) ProjectData.fromJson(text) else null
                if (project != null) {
                    val imported = withContext(Dispatchers.IO) { ProjectStore.importAttachments(context, project) }
                    applyProject(imported)
                    openedFile = "Project opened · ${imported.layers.size} layer(s), ${imported.waypoints.size} waypoint(s), ${imported.shapes.size} shape(s)"
                } else {
                    openAsLayer(uri)
                }
            }
        } else {
            openAsLayer(uri)
        }
    }
    val openLauncher = rememberLauncherForActivityResult(ActivityResultContracts.OpenDocument()) { uri ->
        if (uri != null) openPicked(uri)
    }

    // M6c: locations / files shared into GeoLab from other apps (ACTION_VIEW geo: and ACTION_SEND)
    val sharedPayload = IncomingIntent.pending
    LaunchedEffect(sharedPayload) {
        val p = sharedPayload ?: return@LaunchedEffect
        IncomingIntent.pending = null
        fun openTarget(lat: Double, lon: Double, note: String, label: String) {
            lastTap = lat to lon
            gotoText = Coordinates.formatDd(lat, lon)
            val map = mapRef.value
            if (map != null) {
                map.animateCamera(CameraUpdateFactory.newLatLngZoom(LatLng(lat, lon), if (camZoom < 5.0) 12.0 else camZoom))
            } else {
                pendingFocus = lat to lon
            }
            openedFile = "$label ${Coordinates.formatDd(lat, lon)} ($note)"
        }
        when (p.kind) {
            "file" -> p.uri?.let { openPicked(it) }
            "geo" -> {
                val parsed = parseGeoUri(p.text)
                if (parsed != null) openTarget(parsed.lat, parsed.lon, parsed.note, "Opened shared location")
                else {
                    gotoText = p.text.take(200)
                    openedFile = "Shared location could not be parsed — check the Go to field"
                }
            }
            else -> {
                val parsed = extractCoordinateText(p.text)
                if (parsed != null) openTarget(parsed.lat, parsed.lon, parsed.note, "Opened shared coordinate")
                else {
                    gotoText = p.text.take(200)
                    openedFile = "Shared text placed in Go to — edit it or paste coordinates"
                }
            }
        }
    }

    val toggleLayer: (LayerEntry, Boolean) -> Unit = { entry, on ->
        val i = layers.indexOfFirst { it.id == entry.id }
        if (i >= 0) layers[i] = layers[i].copy(visible = on)
        val style = mapRef.value?.style
        if (style != null) {
            entry.layerIds.forEach { lid ->
                style.getLayer(lid)?.setProperties(visibility(if (on) "visible" else "none"))
            }
        }
    }

    val removeLayer: (LayerEntry) -> Unit = { entry ->
        val style = mapRef.value?.style
        if (style != null) {
            entry.layerIds.forEach { lid -> style.getLayer(lid)?.let { style.removeLayer(it) } }
            style.getSource(entry.id)?.let { style.removeSource(it) }
        }
        layers.remove(entry)
        if (activeRasterLayerId == entry.id) {
            activeRasterLayerId = null
            activeRasterPath = null
            activeRasterName = ""
        }
    }

    val runAgent: (String) -> Unit = { raw ->
        val plan = GeoAgent.plan(raw, activeRasterPath != null)
        aiLog.add("You: ${raw.trim()}")
        aiLog.add("Agent: ${plan.explanation}")
        when (plan.tool) {
            "analyze" -> {
                val f = plan.argument ?: ""
                val title = when (f) {
                    "(B4-B3)/(B4+B3)" -> "NDVI (B4-B3)/(B4+B3)"
                    "(B3-B5)/(B3+B5)" -> "NDWI (B3-B5)/(B3+B5)"
                    "B5/B6" -> "Ratio B5/B6"
                    "B7/B6" -> "Ratio B7/B6"
                    "B5/B4" -> "Ratio B5/B4"
                    "B2/B1" -> "Ratio B2/B1"
                    "hillshade" -> "Hillshade (315°, 45°)"
                    "slope" -> "Slope (degrees)"
                    else -> "Custom: ${f.take(24)}"
                }
                analyze(f, title)
            }
            "pca" -> runPca()
            "export" -> exportTif()
            "waypoint" -> captureWaypoint()
            "track" -> if (TrackState.active) stopTrack() else startTrack()
            "measure" -> {
                measuring = !measuring
                if (!measuring) syncField()
                openedFile = if (measuring) "Measure mode ON — tap the map to add points" else "Measure mode OFF"
            }
            "report" -> makeReport()
            "dxf" -> exportDxf()
            "export_waypoints" -> exportWaypoints()
            "export_track" -> exportTrack()
            "open" -> openLauncher.launch(arrayOf("*/*"))
            "sam" -> {
                val path = activeRasterPath
                if (path != null) {
                    val sensor = when (plan.argument) {
                        "landsat" -> SensorPreset.LANDSAT89
                        "sentinel" -> SensorPreset.SENTINEL2
                        else -> SensorPreset.ASTER
                    }
                    scope.launch {
                        val text = withContext(Dispatchers.IO) {
                            try {
                                formatHits(sensor, matchSceneSpectrum(context, path, sensor))
                            } catch (t: Throwable) {
                                "SAM failed: ${t.message ?: t.javaClass.simpleName}"
                            }
                        }
                        aiLog.add("Agent · SAM (${sensor.label}):\n$text")
                    }
                }
            }
            "continuum" -> {
                val path = activeRasterPath
                if (path != null) {
                    val sensor = when (plan.argument) {
                        "landsat" -> SensorPreset.LANDSAT89
                        "sentinel" -> SensorPreset.SENTINEL2
                        else -> SensorPreset.ASTER
                    }
                    scope.launch {
                        val text = withContext(Dispatchers.IO) {
                            try {
                                val arr = continuumRemovedMean(context, path, sensor)
                                if (arr == null) "Continuum removal needs a raster with >= 3 bands."
                                else "Continuum-removed mean (${sensor.label}): " +
                                    arr.joinToString(" ") { String.format(Locale.US, "%.3f", it) } +
                                    "  (1 = continuum, <1 = absorption dip; bands " +
                                    sensor.wavelengths.take(arr.size).joinToString(", ") { String.format(Locale.US, "%.2f", it) } + " µm)"
                            } catch (t: Throwable) {
                                "Continuum removal failed: ${t.message ?: t.javaClass.simpleName}"
                            }
                        }
                        aiLog.add("Agent · continuum: $text")
                    }
                }
            }
            else -> { /* help / unknown / need_raster: explanation already logged */ }
        }
    }

    Scaffold(
        containerColor = Ink,
        contentWindowInsets = WindowInsets(0, 0, 0, 0),
        topBar = {
            TopBar(onOpen = { openLauncher.launch(arrayOf("*/*")) })
        },
        bottomBar = {
            BottomBar(selected = tab) {
                tab = it
                sheetOpen = true
            }
        }
    ) { padding ->
        Box(Modifier.fillMaxSize().padding(padding)) {
            GeoMap(
                styleJson = styleJson,
                modifier = Modifier.fillMaxSize(),
                onReady = { map ->
                    mapRef.value = map
                    addWorldBase(map, worldLand, worldCoast)
                    if (!worldBaseOn) {
                        try {
                            listOf("world_fill", "world_line").forEach { lid ->
                                map.style?.getLayer(lid)?.setProperties(visibility("none"))
                            }
                        } catch (_: Exception) {
                        }
                    }
                    ensureFieldLayers(map)
                    if (restored != null) {
                        if (restored.layers.isNotEmpty()) {
                            restoreLayersOnMap(map, restored.layers, fit = false)
                            val ras = restored.layers.firstOrNull { it.raster != null && File(it.raster.pngPath).exists() }
                            if (ras?.raster != null) {
                                activeRasterPath = ras.raster.sourcePath
                                activeRasterName = ras.raster.name.ifEmpty { ras.name }
                                activeRasterLayerId = ras.id
                            }
                        }
                        map.moveCamera(CameraUpdateFactory.newLatLngZoom(LatLng(restored.camLat, restored.camLon), restored.camZoom))
                    } else if (layers.isNotEmpty()) {
                        restoreLayersOnMap(map, layers.map { it.toProject() }, fit = false)
                    }
                    pendingFocus?.let { ll ->
                        map.moveCamera(CameraUpdateFactory.newLatLngZoom(LatLng(ll.first, ll.second), 12.0))
                        pendingFocus = null
                    }
                    pushFieldOverlays(map, waypoints, track, measurePts, shapes)
                },
                onCamera = { lat, lon, zoom ->
                    camLat = lat
                    camLon = lon
                    camZoom = zoom
                },
                onTap = { lat, lon ->
                    lastTap = lat to lon
                    if (measuring) {
                        measurePts.add(lat to lon)
                        syncField()
                        val dist = measureDistance(measurePts)
                        val area = measureArea(measurePts)
                        status = if (measurePts.size >= 3)
                            "Measure · ${formatDistance(dist, units)} line · ${formatArea(area, units)} area · ${measurePts.size} pts"
                        else
                            "Measure · ${formatDistance(dist, units)} · ${measurePts.size} pts (tap more map points)"
                    } else {
                        val ns = if (lat >= 0) "N" else "S"
                        val ew = if (lon >= 0) "E" else "W"
                        status = String.format(
                            Locale.US, "%.4f° %s · %.4f° %s · zoom %.1f",
                            abs(lat), ns, abs(lon), ew, camZoom
                        )
                    }
                }
            )
            CoordGridOverlay(
                map = mapRef.value,
                mode = gridMode,
                format = coordFormat,
                camLat = camLat,
                camZoom = camZoom,
                modifier = Modifier.fillMaxSize()
            )
            Column(Modifier.align(Alignment.TopStart).padding(12.dp)) {
                StatusChip(hudLine, Modifier.clickable { copyHud() })
                if (measuring) {
                    Spacer(Modifier.height(4.dp))
                    StatusChip(status)
                }
                Spacer(Modifier.height(6.dp))
                Row(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                    MiniChip(coordFormat.label, onClick = cycleFormat)
                    MiniChip("Grid: ${gridMode.label}", onClick = cycleGrid)
                    MiniChip("Copy", onClick = copyHud)
                    MiniChip("Share", onClick = shareHud)
                }
                if (tracking) {
                    Spacer(Modifier.height(6.dp))
                    StatusChip(recordingHudLine(units))
                    Spacer(Modifier.height(4.dp))
                    Row(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                        MiniChip(if (trackingPaused) "Resume" else "Pause", onClick = { if (trackingPaused) resumeTrack() else pauseTrack() })
                        MiniChip("New seg", onClick = newTrackSegment)
                        MiniChip("Stop", onClick = stopTrack)
                    }
                }
            }
            ScaleBar(camLat, camZoom, units, Modifier.align(Alignment.BottomStart).padding(16.dp))
        }
    }

    if (sheetOpen) {
        ModalBottomSheet(
            onDismissRequest = { sheetOpen = false },
            containerColor = Ink2,
            contentColor = Sand,
            dragHandle = { BottomSheetDefaults.DragHandle(color = Line) }
        ) {
            when (tab) {
                Tab.Layers -> LayersSheet(
                    layers = layers,
                    openedFile = openedFile,
                    onOpen = { openLauncher.launch(arrayOf("*/*")) },
                    onToggle = toggleLayer,
                    onRemove = removeLayer,
                    worldBaseOn = worldBaseOn,
                    onWorldBase = setWorldBase,
                    gridMode = gridMode,
                    onGridCycle = cycleGrid,
                    coordFormat = coordFormat,
                    onFormatCycle = cycleFormat,
                    onExportProject = { exportProjectLauncher.launch(ProjectStore.FILE_NAME) },
                    onImportProject = { importProjectLauncher.launch(arrayOf("application/json", "text/plain", "*/*")) }
                )
                Tab.Tools -> ToolsSheet(
                    rasterLoaded = activeRasterPath != null,
                    rasterPath = activeRasterPath,
                    onAnalyze = analyze,
                    onPca = runPca,
                    exportTitle = lastTitle,
                    onExport = exportTif,
                    wpCount = waypoints.size,
                    trackCount = track.size,
                    measuring = measuring,
                    measureCount = measurePts.size,
                    onWaypoint = captureWaypoint,
                    onTrackStart = startTrack,
                    onTrackPause = pauseTrack,
                    onTrackResume = resumeTrack,
                    onTrackStop = stopTrack,
                    onTrackNewSeg = newTrackSegment,
                    onTrackClear = clearTrack,
                    onMeasureToggle = {
                        measuring = !measuring
                        if (!measuring) syncField()
                        openedFile = if (measuring) "Measure mode ON — tap the map to add points" else "Measure mode OFF"
                    },
                    onMeasureClear = clearField,
                    onExportWaypoints = exportWaypoints,
                    onExportTrack = exportTrack,
                    onExportDxf = exportDxf,
                    onReport = makeReport,
                    coordLine = hudLine,
                    coordFormat = coordFormat,
                    customCrs = customCrs,
                    gridMode = gridMode,
                    gotoText = gotoText,
                    onGotoText = { gotoText = it },
                    onGoto = goToCoordinate,
                    onFormat = { coordFormat = it },
                    onGrid = { gridMode = it },
                    onApplyCrs = applyCrs,
                    lastSaved = lastSaved,
                    savedWaypoints = waypoints.toList(),
                    savedShapes = shapes.toList(),
                    trackPts = track.toList(),
                    onSaveShape = saveShape,
                    onFocusWaypoint = { w -> focusLatLon(w.lat, w.lon, 12.0) },
                    onEditWaypoint = { editingWp = it },
                    onDeleteWaypoint = deleteWp,
                    onFocusShape = focusShape,
                    onDeleteShape = deleteShape,
                    onExportProject = { exportProjectLauncher.launch(ProjectStore.FILE_NAME) },
                    onImportProject = { importProjectLauncher.launch(arrayOf("application/json", "text/plain", "*/*")) },
                    units = units,
                    onUnits = { units = it },
                    onExportGpx = exportGpx,
                    onExportKml = exportKml,
                    onImportFile = { openLauncher.launch(arrayOf("*/*")) }
                )
                Tab.AI -> AiSheet(aiLog = aiLog, onAsk = runAgent)
            }
        }
    }

    editingWp?.let { w ->
        var name by remember(w.id) { mutableStateOf(w.name) }
        var notes by remember(w.id) { mutableStateOf(w.notes) }
        var color by remember(w.id) { mutableStateOf(w.color) }
        AlertDialog(
            onDismissRequest = { editingWp = null },
            containerColor = Ink2,
            titleContentColor = Sand,
            textContentColor = Sand,
            title = { Text("Edit waypoint", color = Sand, fontSize = 16.sp, fontWeight = FontWeight.SemiBold) },
            text = {
                Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    OutlinedTextField(
                        value = name,
                        onValueChange = { name = it },
                        modifier = Modifier.fillMaxWidth(),
                        singleLine = true,
                        label = { Text("Name", color = SandDim, fontSize = 11.sp) },
                        colors = OutlinedTextFieldDefaults.colors(
                            focusedBorderColor = Amber,
                            unfocusedBorderColor = Line,
                            focusedTextColor = Sand,
                            unfocusedTextColor = Sand,
                            cursorColor = Amber
                        )
                    )
                    OutlinedTextField(
                        value = notes,
                        onValueChange = { notes = it },
                        modifier = Modifier.fillMaxWidth(),
                        label = { Text("Field notes", color = SandDim, fontSize = 11.sp) },
                        colors = OutlinedTextFieldDefaults.colors(
                            focusedBorderColor = Amber,
                            unfocusedBorderColor = Line,
                            focusedTextColor = Sand,
                            unfocusedTextColor = Sand,
                            cursorColor = Amber
                        )
                    )
                    Text("Colour", color = SandDim, fontSize = 11.sp)
                    Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                        WP_COLORS.forEach { hex ->
                            val selected = hex.equals(color, ignoreCase = true)
                            Box(
                                Modifier.size(28.dp).clip(CircleShape).background(if (selected) Sand else Color.Transparent).clickable { color = hex },
                                contentAlignment = Alignment.Center
                            ) {
                                Box(Modifier.size(if (selected) 19.dp else 22.dp).clip(CircleShape).background(parseHex(hex)))
                            }
                        }
                    }
                    Text(
                        String.format(Locale.US, "%.6f°, %.6f° · %s", w.lat, w.lon, w.time),
                        color = SandDim,
                        fontSize = 11.sp
                    )
                }
            },
            confirmButton = {
                TextButton(onClick = {
                    updateWp(w.copy(name = name.trim().ifEmpty { w.name }.take(40), notes = notes.take(500), color = color))
                    editingWp = null
                }) { Text("Save", color = Amber, fontWeight = FontWeight.SemiBold) }
            },
            dismissButton = {
                Row {
                    TextButton(onClick = { deleteWp(w); editingWp = null }) { Text("Delete", color = Clay) }
                    TextButton(onClick = { editingWp = null }) { Text("Cancel", color = SandDim) }
                }
            }
        )
    }
}

private fun readAsset(context: Context, name: String): String =
    context.assets.open(name).bufferedReader().use { it.readText() }

private fun displayName(context: Context, uri: Uri): String {
    var name = uri.lastPathSegment ?: "file"
    try {
        context.contentResolver.query(uri, null, null, null, null)?.use { c ->
            if (c.moveToFirst()) {
                val nameIdx = c.getColumnIndex(OpenableColumns.DISPLAY_NAME)
                if (nameIdx >= 0) name = c.getString(nameIdx) ?: name
            }
        }
    } catch (_: Exception) {
    }
    return name
}

@Composable
private fun TrackStat(label: String, value: String, modifier: Modifier = Modifier) {
    Column(modifier) {
        Text(label.uppercase(Locale.US), color = SandDim, fontSize = 9.sp, fontWeight = FontWeight.SemiBold)
        Text(value, color = Sand, fontSize = 14.sp, fontWeight = FontWeight.SemiBold, maxLines = 1)
    }
}

private fun recordingHudLine(units: UnitSystem): String {
    val el = TrackState.elapsedMs(TrackState.clockMs)
    val parts = mutableListOf(
        if (TrackState.paused) "Track PAUSED" else "Track REC",
        formatDuration(el),
        formatDistance(TrackState.distanceM, units),
        formatSpeed(TrackState.speedMps, units)
    )
    if (TrackState.elevation.isFinite()) {
        parts.add(
            if (units == UnitSystem.IMPERIAL) String.format(Locale.US, "%.0f ft", TrackState.elevation / 0.3048)
            else String.format(Locale.US, "%.0f m", TrackState.elevation)
        )
    }
    if (TrackState.segments.size > 1) parts.add("seg ${TrackState.segments.size}")
    return parts.joinToString(" · ")
}

private fun parseGeoUri(raw: String): ParsedCoordinate? {
    val body = raw.trim().removePrefix("geo:").substringBefore(";")
    val first = body.substringBefore("?").trim()
    val query = body.substringAfter("?", "")
    val nums = first.split(",").mapNotNull { it.trim().toDoubleOrNull() }
    if (nums.size >= 2 && (nums[0] != 0.0 || nums[1] != 0.0) && nums[0] in -90.0..90.0 && nums[1] in -180.0..180.0) {
        return ParsedCoordinate(nums[0], nums[1], "geo: link")
    }
    val q = Regex("[?&]q=([^&]+)").find(query)?.groupValues?.get(1)
    if (q != null) {
        val decoded = runCatching { java.net.URLDecoder.decode(q, "UTF-8") }.getOrDefault(q)
        return extractCoordinateText(decoded) ?: Coordinates.parse(decoded.substringBefore("(").replace(",", " "))
    }
    return Coordinates.parse(first.replaceFirst(",", " "))
}

/** Pull a WGS84 lat/lon out of shared text, map links or geo: URLs. */
private fun extractCoordinateText(raw: String): ParsedCoordinate? {
    val t = raw.trim()
    if (t.isEmpty()) return null
    if (t.startsWith("geo:", ignoreCase = true)) return parseGeoUri(t)
    val pair = Regex("""(-?\d{1,2}\.\d+)\s*[,;]\s*(-?\d{1,3}\.\d+)""").find(t)
    if (pair != null) {
        val a = pair.groupValues[1].toDoubleOrNull()
        val b = pair.groupValues[2].toDoubleOrNull()
        if (a != null && b != null) {
            if (a in -90.0..90.0 && b in -180.0..180.0) return ParsedCoordinate(a, b, "from shared text")
            if (b in -90.0..90.0 && a in -180.0..180.0) return ParsedCoordinate(b, a, "from shared text")
        }
    }
    return Coordinates.parse(t)
}

private data class RasterPreview(
    val pngPath: String,
    val corners: List<Pair<Double, Double>>,
    val bounds: List<Double>,
    val sourcePath: String = "",
    val name: String = "",
    val width: Int = 0,
    val height: Int = 0,
    val bands: Int = 1
)

private data class InspectResult(
    val label: String,
    val vectorJson: String? = null,
    val vectorName: String = "",
    val vectorSub: String = "",
    val raster: RasterPreview? = null
)

private fun inspectFile(context: Context, uri: Uri): InspectResult {
    return try {
        val name = displayName(context, uri)
        val safe = name.replace(Regex("[^A-Za-z0-9._-]"), "_")
        val tmp = File(context.cacheDir, "picked_$safe")
        context.contentResolver.openInputStream(uri)?.use { input ->
            tmp.outputStream().use { out -> input.copyTo(out) }
        } ?: return InspectResult("$name · cannot read")
        val version = GdalBridge.gdalVersion()
        val path = tmp.absolutePath
        val info = GdalBridge.fileInfo(path)
        val base = "$name · GDAL $version · $info"

        // 1) Vector?
        val vjson = try { GdalBridge.vectorGeoJson(path, 20000) } catch (_: Throwable) { "" }
        if (vjson.isNotEmpty()) {
            val v = JSONObject(vjson)
            if (v.optBoolean("ok")) {
                val layer = v.optString("layer")
                val count = v.optInt("count")
                val geojson = v.optJSONObject("geojson")?.toString()
                val bbox = v.optJSONArray("bbox")
                if (geojson != null && bbox != null && bbox.length() == 4) {
                    val padJson = JSONObject()
                    padJson.put("geojson", geojson)
                    padJson.put("bbox", bbox)
                    return InspectResult(
                        "$name · $layer · $count feature${if (count == 1) "" else "s"} · GDAL $version",
                        vectorJson = padJson.toString(),
                        vectorName = name,
                        vectorSub = "$layer · $count feature${if (count == 1) "" else "s"}"
                    )
                }
            }
        }

        // 2) Raster?
        val png = File(context.cacheDir, "preview_${safe}_${System.nanoTime()}.png")
        val rjson = try { GdalBridge.rasterPng(path, png.absolutePath) } catch (_: Throwable) { "" }
        if (rjson.isNotEmpty()) {
            val r = JSONObject(rjson)
            if (r.optBoolean("ok")) {
                val c = r.optJSONArray("corners")
                val b = r.optJSONArray("bounds")
                if (c != null && c.length() == 4 && b != null && b.length() == 4 && png.exists()) {
                    val corners = (0 until 4).map { i ->
                        val pair = c.getJSONArray(i)
                        pair.getDouble(0) to pair.getDouble(1)
                    }
                    val bounds = (0 until 4).map { i -> b.getDouble(i) }
                    val w = r.optInt("width")
                    val h = r.optInt("height")
                    val bands = r.optInt("bands", 1)
                    return InspectResult(
                        "$name · ${w} x ${h} px · $bands band${if (bands == 1) "" else "s"} · preview on map",
                        raster = RasterPreview(png.absolutePath, corners, bounds, sourcePath = path, name = name, width = w, height = h, bands = bands)
                    )
                }
            } else {
                return InspectResult("$base · preview: ${r.optString("error", "failed")}")
            }
        }

        InspectResult(base)
    } catch (t: Throwable) {
        InspectResult("Error: ${t.message ?: t.javaClass.simpleName}")
    }
}

private fun analyzeRaster(path: String, name: String, title: String, formula: String): InspectResult {
    return try {
        val out = File(File(path).parentFile ?: File("/"), "analysis_preview_${System.nanoTime()}.png")
        val rjson = GdalBridge.analyzeRaster(path, formula, out.absolutePath)
        val r = JSONObject(rjson)
        if (!r.optBoolean("ok")) {
            return InspectResult("$name · $title failed: ${r.optString("error", "unknown")}")
        }
        val c = r.optJSONArray("corners")
        val b = r.optJSONArray("bounds")
        if (c == null || c.length() != 4 || b == null || b.length() != 4 || !out.exists()) {
            return InspectResult("$name · $title: bad result")
        }
        val corners = (0 until 4).map { i ->
            val pair = c.getJSONArray(i)
            pair.getDouble(0) to pair.getDouble(1)
        }
        val bounds = (0 until 4).map { i -> b.getDouble(i) }
        val st = r.optJSONObject("stats")
        val min = st?.optDouble("min") ?: 0.0
        val max = st?.optDouble("max") ?: 0.0
        val mean = st?.optDouble("mean") ?: 0.0
        val w = r.optInt("width")
        val h = r.optInt("height")
        val label = "$name · $title · min ${fmt(min)}  max ${fmt(max)}  mean ${fmt(mean)}"
        InspectResult(label, raster = RasterPreview(out.absolutePath, corners, bounds, sourcePath = path, name = name, width = w, height = h))
    } catch (t: Throwable) {
        InspectResult("$name · $title failed: ${t.message ?: t.javaClass.simpleName}")
    }
}

private fun pcaRaster(path: String, name: String): InspectResult {
    return try {
        val out = File(File(path).parentFile ?: File("/"), "pca_preview_${System.nanoTime()}.png")
        val rjson = GdalBridge.pcaPreview(path, out.absolutePath)
        val r = JSONObject(rjson)
        if (!r.optBoolean("ok")) {
            return InspectResult("$name · PCA failed: ${r.optString("error", "unknown")}")
        }
        val c = r.optJSONArray("corners")
        val b = r.optJSONArray("bounds")
        if (c == null || c.length() != 4 || b == null || b.length() != 4 || !out.exists()) {
            return InspectResult("$name · PCA: bad result")
        }
        val corners = (0 until 4).map { i ->
            val pair = c.getJSONArray(i)
            pair.getDouble(0) to pair.getDouble(1)
        }
        val bounds = (0 until 4).map { i -> b.getDouble(i) }
        val vp = r.optJSONArray("variancePct")
        val ncomp = r.optInt("ncomp")
        val vtxt = (0 until (vp?.length() ?: 0)).joinToString(" / ") { String.format(Locale.US, "%.1f%%", vp?.optDouble(it) ?: 0.0) }
        val label = "$name · PCA composite (PC1→R, PC2→G, PC3→B) · variance $vtxt"
        InspectResult(label, raster = RasterPreview(out.absolutePath, corners, bounds, sourcePath = path, name = name, width = r.optInt("width"), height = r.optInt("height"), bands = ncomp))
    } catch (t: Throwable) {
        InspectResult("$name · PCA failed: ${t.message ?: t.javaClass.simpleName}")
    }
}

private fun exportRasterFile(context: Context, path: String, name: String, title: String, formula: String): String {
    return try {
        val dir = File(context.cacheDir, "exports").apply { mkdirs() }
        val base = name.substringBeforeLast('.').replace(Regex("[^A-Za-z0-9._-]"), "_").ifEmpty { "raster" }
        val tag = title.replace(Regex("[^A-Za-z0-9]+"), "_").trim('_').take(28).ifEmpty { "result" }
        val outName = "${base}_${tag}.tif"
        val f = File(dir, outName)
        val rjson = GdalBridge.exportRaster(path, formula, f.absolutePath)
        val r = JSONObject(rjson)
        if (!r.optBoolean("ok")) return "$name · export failed: ${r.optString("error", "unknown")}"
        val saved = publishToDownloads(context, f, outName)
        val st = r.optJSONObject("stats")
        val w = r.optInt("width")
        val h = r.optInt("height")
        "$name · $title · GeoTIFF ${w}x$h → $saved (min ${fmt(st?.optDouble("min") ?: 0.0)}, max ${fmt(st?.optDouble("max") ?: 0.0)})"
    } catch (t: Throwable) {
        "$name · export failed: ${t.message ?: t.javaClass.simpleName}"
    }
}

private fun publishToDownloads(context: Context, file: File, displayName: String, mime: String = "image/tiff"): String {
    return try {
        if (android.os.Build.VERSION.SDK_INT >= 29) {
            val values = android.content.ContentValues().apply {
                put(android.provider.MediaStore.MediaColumns.DISPLAY_NAME, displayName)
                put(android.provider.MediaStore.MediaColumns.MIME_TYPE, mime)
                put(android.provider.MediaStore.MediaColumns.RELATIVE_PATH, "Download/OsHeN-GeoLab")
            }
            val resolver = context.contentResolver
            val uri = resolver.insert(android.provider.MediaStore.Downloads.EXTERNAL_CONTENT_URI, values)
            if (uri != null) {
                resolver.openOutputStream(uri)?.use { out -> file.inputStream().use { it.copyTo(out) } }
                "Download/OsHeN-GeoLab/$displayName"
            } else file.absolutePath
        } else {
            val dir = android.os.Environment.getExternalStoragePublicDirectory(android.os.Environment.DIRECTORY_DOWNLOADS)
            val target = File(File(dir, "OsHeN-GeoLab").apply { mkdirs() }, displayName)
            file.copyTo(target, overwrite = true)
            target.absolutePath
        }
    } catch (t: Throwable) {
        file.absolutePath
    }
}

private fun saveMapReport(
    context: Context,
    snapshot: Bitmap,
    layerNames: List<String>,
    waypoints: List<Waypoint>,
    track: List<Pair<Double, Double>>,
    measure: List<Pair<Double, Double>>,
    camInfo: String
): String {
    return try {
        val dir = File(context.cacheDir, "exports").apply { mkdirs() }
        val stamp = SimpleDateFormat("yyyyMMdd_HHmmss", Locale.US).format(Date())
        val pngName = "geolab_map_${stamp}.png"
        val pdfName = "geolab_report_${stamp}.pdf"
        val pngFile = File(dir, pngName)
        pngFile.outputStream().use { out -> snapshot.compress(Bitmap.CompressFormat.PNG, 100, out) }
        publishToDownloads(context, pngFile, pngName, "image/png")

        val pageW = 595
        val pageH = 842
        val doc = PdfDocument()
        val page = doc.startPage(PdfDocument.PageInfo.Builder(pageW, pageH, 1).create())
        val canvas: AndroidCanvas = page.canvas
        canvas.drawColor(AndroidColor.WHITE)
        val dark = Paint().apply { color = AndroidColor.rgb(18, 23, 29) }
        val grey = Paint().apply { color = AndroidColor.rgb(90, 98, 108) }
        val title = Paint().apply {
            color = AndroidColor.rgb(18, 23, 29)
            textSize = 20f
            typeface = Typeface.create(Typeface.DEFAULT, Typeface.BOLD)
            isAntiAlias = true
        }
        val body = Paint().apply {
            color = AndroidColor.rgb(40, 46, 54)
            textSize = 10f
            isAntiAlias = true
        }
        val small = Paint().apply {
            color = AndroidColor.rgb(90, 98, 108)
            textSize = 8.5f
            isAntiAlias = true
        }
        canvas.drawText("OsHeN GeoLab · Map Report", 36f, 46f, title)
        canvas.drawText(SimpleDateFormat("yyyy-MM-dd HH:mm", Locale.US).format(Date()) + " · " + camInfo, 36f, 62f, small)

        // map frame
        val mapLeft = 36f
        val mapTop = 78f
        val mapW = (pageW - 72).toFloat()
        val mapH = mapW * snapshot.height.toFloat() / snapshot.width.coerceAtLeast(1)
        val drawH = minOf(mapH, 470f)
        val drawW = drawH * snapshot.width.toFloat() / snapshot.height.coerceAtLeast(1)
        val offX = mapLeft + (mapW - drawW) / 2f
        canvas.drawRect(mapLeft - 1f, mapTop - 1f, mapLeft + mapW + 1f, mapTop + drawH + 1f, dark)
        canvas.drawBitmap(snapshot, Rect(0, 0, snapshot.width, snapshot.height), Rect(offX.toInt(), mapTop.toInt(), (offX + drawW).toInt(), (mapTop + drawH).toInt()), Paint().apply { isFilterBitmap = true })

        var y = mapTop + drawH + 24f
        canvas.drawText("Layers (${layerNames.size})", 36f, y, Paint(body).apply { typeface = Typeface.DEFAULT_BOLD })
        y += 14f
        if (layerNames.isEmpty()) {
            canvas.drawText("No layers loaded", 36f, y, body)
            y += 13f
        } else {
            layerNames.take(8).forEach { n ->
                canvas.drawText("• " + n.take(90), 36f, y, body)
                y += 13f
            }
        }
        y += 6f
        canvas.drawText("Field data", 36f, y, Paint(body).apply { typeface = Typeface.DEFAULT_BOLD })
        y += 14f
        canvas.drawText("Waypoints: ${waypoints.size} · Track points: ${track.size} · Measure points: ${measure.size}", 36f, y, body)
        y += 13f
        if (measure.size >= 2) {
            canvas.drawText(String.format(Locale.US, "Measured line: %.2f km · polygon: %.3f km²", measureDistance(measure) / 1000.0, measureArea(measure) / 1e6), 36f, y, body)
            y += 13f
        }
        if (waypoints.isNotEmpty()) {
            y += 4f
            waypoints.take(10).forEach { w ->
                if (y < pageH - 40) {
                    canvas.drawText(String.format(Locale.US, "%s  %.5f°, %.5f°  %s", w.name, w.lat, w.lon, w.time), 36f, y, small)
                    y += 11f
                }
            }
        }
        canvas.drawText("Coordinates: WGS84 · Generated offline on device", 36f, pageH - 28f, grey.apply { textSize = 8f })
        doc.finishPage(page)
        val pdfFile = File(dir, pdfName)
        pdfFile.outputStream().use { out -> doc.writeTo(out) }
        doc.close()
        publishToDownloads(context, pdfFile, pdfName, "application/pdf")
        "Saved map report → Download/OsHeN-GeoLab/$pdfName + $pngName"
    } catch (t: Throwable) {
        "Report failed: ${t.message ?: t.javaClass.simpleName}"
    }
}

private fun fmt(v: Double): String {
    val a = abs(v)
    return when {
        a >= 1000 -> String.format(Locale.US, "%.0f", v)
        a >= 1 -> String.format(Locale.US, "%.3f", v)
        a >= 0.001 -> String.format(Locale.US, "%.4f", v)
        else -> String.format(Locale.US, "%.2e", v)
    }
}

private fun addBasemapLayer(map: MapLibreMap, port: Int) {
    val style = map.style ?: return
    try {
        style.getLayer("basemap_layer")?.let { style.removeLayer(it) }
        style.getSource("basemap_src")?.let { style.removeSource(it) }
        val url = "http://127.0.0.1:$port/t/{z}/{x}/{y}"
        style.addSource(RasterSource("basemap_src", url, 256))
        val layer = RasterLayer("basemap_layer", "basemap_src")
        // sit above the bundled world outline but below user overlays/field layers
        if (style.getLayer("world_line") != null) style.addLayerAbove(layer, "world_line") else style.addLayer(layer)
    } catch (_: Exception) {
    }
}

private fun addVectorOverlay(map: MapLibreMap, id: String, geojson: String, fit: Boolean = true) {
    val style = map.style ?: return
    try {
        val env = JSONObject(geojson)
        val fc = env.getString("geojson")
        val bbox = env.getJSONArray("bbox")
        style.addSource(GeoJsonSource(id, fc))
        style.addLayer(
            LineLayer("${id}_line", id).withProperties(
                lineColor("#E8A33D"),
                lineWidth(2f)
            )
        )
        style.addLayer(
            CircleLayer("${id}_pt", id).withProperties(
                circleRadius(5f),
                circleColor("#F2E9DA"),
                circleStrokeColor("#E8A33D"),
                circleStrokeWidth(1.5f)
            )
        )
        if (fit) {
            val bounds = LatLngBounds.Builder()
                .include(LatLng(bbox.getDouble(1), bbox.getDouble(0)))
                .include(LatLng(bbox.getDouble(3), bbox.getDouble(2)))
                .build()
            map.animateCamera(CameraUpdateFactory.newLatLngBounds(bounds, 120))
        }
    } catch (_: Exception) {
    }
}

private fun addRasterOverlay(map: MapLibreMap, id: String, r: RasterPreview, fit: Boolean = true) {
    val style = map.style ?: return
    try {
        val bmp = BitmapFactory.decodeFile(r.pngPath) ?: return
        val quad = LatLngQuad(
            LatLng(r.corners[0].first, r.corners[0].second),
            LatLng(r.corners[1].first, r.corners[1].second),
            LatLng(r.corners[2].first, r.corners[2].second),
            LatLng(r.corners[3].first, r.corners[3].second)
        )
        style.addSource(ImageSource(id, quad, bmp))
        style.addLayer(RasterLayer("${id}_layer", id).withProperties(rasterOpacity(0.85f)))
        if (fit) {
            val bounds = LatLngBounds.Builder()
                .include(LatLng(r.bounds[3], r.bounds[0]))
                .include(LatLng(r.bounds[1], r.bounds[2]))
                .build()
            map.animateCamera(CameraUpdateFactory.newLatLngBounds(bounds, 80))
        }
    } catch (_: Exception) {
    }
}

private fun replaceRasterOverlay(map: MapLibreMap, id: String, r: RasterPreview) {
    val style = map.style ?: return
    try {
        style.getLayer("${id}_layer")?.let { style.removeLayer(it) }
        style.getSource(id)?.let { style.removeSource(it) }
        val layer = RasterLayer("${id}_layer", id)
        val bmp = BitmapFactory.decodeFile(r.pngPath) ?: return
        val quad = LatLngQuad(
            LatLng(r.corners[0].first, r.corners[0].second),
            LatLng(r.corners[1].first, r.corners[1].second),
            LatLng(r.corners[2].first, r.corners[2].second),
            LatLng(r.corners[3].first, r.corners[3].second)
        )
        style.addSource(ImageSource(id, quad, bmp))
        style.addLayer(layer.withProperties(rasterOpacity(0.85f)))
    } catch (_: Exception) {
    }
}

@Composable
private fun TopBar(onOpen: () -> Unit) {
    Surface(color = Ink, contentColor = Sand) {
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .statusBarsPadding()
                .padding(horizontal = 16.dp, vertical = 10.dp),
            verticalAlignment = Alignment.CenterVertically
        ) {
            Box(
                modifier = Modifier.size(36.dp).clip(RoundedCornerShape(11.dp)).background(Ink3),
                contentAlignment = Alignment.Center
            ) {
                Canvas(Modifier.size(22.dp)) {
                    val w = size.width
                    val h = size.height
                    drawLine(Amber, Offset(w * 0.14f, h * 0.74f), Offset(w * 0.86f, h * 0.74f), 3.dp.toPx(), StrokeCap.Round)
                    drawLine(Amber.copy(alpha = 0.55f), Offset(w * 0.26f, h * 0.52f), Offset(w * 0.74f, h * 0.52f), 3.dp.toPx(), StrokeCap.Round)
                    drawCircle(Sand, h * 0.13f, Offset(w * 0.62f, h * 0.26f))
                }
            }
            Spacer(Modifier.width(10.dp))
            Column(Modifier.weight(1f)) {
                Text("OsHeN GeoLab", color = Sand, fontSize = 17.sp, fontWeight = FontWeight.SemiBold)
                Text("GIS · Remote sensing · Offline · Worldwide", color = SandDim, fontSize = 11.sp)
            }
            Surface(
                onClick = onOpen,
                color = Ink3,
                shape = RoundedCornerShape(50)
            ) {
                Text(
                    "Open",
                    color = Amber,
                    fontSize = 12.sp,
                    fontWeight = FontWeight.SemiBold,
                    modifier = Modifier.padding(horizontal = 12.dp, vertical = 6.dp)
                )
            }
            Spacer(Modifier.width(8.dp))
            Surface(color = Ink3, shape = RoundedCornerShape(50)) {
                Text(
                    "M6",
                    color = SandDim,
                    fontSize = 11.sp,
                    fontWeight = FontWeight.SemiBold,
                    modifier = Modifier.padding(horizontal = 10.dp, vertical = 4.dp)
                )
            }
        }
    }
}

@Composable
private fun BottomBar(selected: Tab, onSelect: (Tab) -> Unit) {
    Surface(color = Ink, contentColor = Sand) {
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .navigationBarsPadding()
                .padding(horizontal = 10.dp, vertical = 6.dp),
            horizontalArrangement = Arrangement.SpaceEvenly,
            verticalAlignment = Alignment.CenterVertically
        ) {
            Tab.entries.forEach { tab ->
                val active = tab == selected
                Column(
                    modifier = Modifier
                        .weight(1f)
                        .clip(RoundedCornerShape(14.dp))
                        .clickable { onSelect(tab) }
                        .padding(vertical = 8.dp),
                    horizontalAlignment = Alignment.CenterHorizontally
                ) {
                    Glyph(tab, active)
                    Spacer(Modifier.height(4.dp))
                    Text(
                        tab.label,
                        color = if (active) Amber else SandDim,
                        fontSize = 12.sp,
                        fontWeight = if (active) FontWeight.SemiBold else FontWeight.Normal
                    )
                }
            }
        }
    }
}

@Composable
private fun Glyph(tab: Tab, active: Boolean) {
    val color = if (active) Amber else SandDim
    Canvas(Modifier.size(20.dp)) {
        val w = size.width
        val h = size.height
        when (tab) {
            Tab.Layers -> {
                repeat(3) { i ->
                    val y = h * (0.26f + i * 0.24f)
                    drawLine(color, Offset(w * 0.16f, y), Offset(w * 0.84f, y), 2.4.dp.toPx(), StrokeCap.Round)
                }
            }
            Tab.Tools -> {
                drawCircle(color, radius = w * 0.26f, style = Stroke(2.4.dp.toPx()))
                drawLine(color, Offset(w * 0.5f, h * 0.06f), Offset(w * 0.5f, h * 0.94f), 2.4.dp.toPx(), StrokeCap.Round)
                drawLine(color, Offset(w * 0.06f, h * 0.5f), Offset(w * 0.94f, h * 0.5f), 2.4.dp.toPx(), StrokeCap.Round)
            }
            Tab.AI -> {
                val p = Path().apply {
                    moveTo(w * 0.5f, h * 0.06f)
                    lineTo(w * 0.94f, h * 0.5f)
                    lineTo(w * 0.5f, h * 0.94f)
                    lineTo(w * 0.06f, h * 0.5f)
                    close()
                }
                drawPath(p, color, style = Stroke(2.4.dp.toPx()))
            }
        }
    }
}

@Composable
private fun StatusChip(text: String, modifier: Modifier = Modifier) {
    Surface(modifier = modifier, color = Ink.copy(alpha = 0.85f), shape = RoundedCornerShape(50)) {
        Text(
            text,
            color = Sand,
            fontSize = 11.sp,
            modifier = Modifier.padding(horizontal = 12.dp, vertical = 6.dp)
        )
    }
}

@Composable
private fun MiniChip(text: String, onClick: () -> Unit) {
    Surface(onClick = onClick, color = Ink.copy(alpha = 0.85f), shape = RoundedCornerShape(50)) {
        Text(
            text,
            color = Amber,
            fontSize = 10.sp,
            fontWeight = FontWeight.SemiBold,
            modifier = Modifier.padding(horizontal = 10.dp, vertical = 5.dp)
        )
    }
}

@Composable
private fun FormatChip(label: String, selected: Boolean, onClick: () -> Unit) {
    Surface(
        onClick = onClick,
        color = if (selected) Amber else Ink3,
        shape = RoundedCornerShape(50)
    ) {
        Text(
            label,
            color = if (selected) Ink else Sand,
            fontSize = 11.sp,
            fontWeight = if (selected) FontWeight.Bold else FontWeight.Normal,
            modifier = Modifier.padding(horizontal = 10.dp, vertical = 6.dp)
        )
    }
}

@Composable
private fun ScaleBar(lat: Double, zoom: Double, units: UnitSystem = UnitSystem.METRIC, modifier: Modifier = Modifier) {
    // metres per dp (MapLibre world = 512 dp at zoom 0)
    val mPerDp = 78271.517 * cos(Math.toRadians(lat.coerceIn(-85.0, 85.0))) / 2.0.pow(zoom)
    val rawM = mPerDp * 88.0
    val barMeters: Double
    val label: String
    if (units == UnitSystem.METRIC) {
        val nice = niceDistance(rawM)
        barMeters = nice
        label = if (nice >= 1000) String.format(Locale.US, "%s km", fmt(nice / 1000)) else String.format(Locale.US, "%s m", fmt(nice))
    } else {
        val rawFt = rawM / 0.3048
        if (rawFt >= 5280.0) {
            val niceMi = niceDistance(rawFt / 5280.0)
            barMeters = niceMi * 1609.344
            label = String.format(Locale.US, "%s mi", fmt(niceMi))
        } else {
            val niceFt = niceDistance(rawFt)
            barMeters = niceFt * 0.3048
            label = String.format(Locale.US, "%s ft", fmt(niceFt))
        }
    }
    val barDp = (barMeters / mPerDp).coerceIn(18.0, 140.0)
    Column(modifier) {
        Box(Modifier.width(barDp.dp).height(2.dp).background(Sand))
        Spacer(Modifier.height(3.dp))
        Text(label, color = Sand, fontSize = 11.sp)
    }
}

private fun niceDistance(raw: Double): Double {
    if (raw <= 0 || !raw.isFinite()) return 0.0
    val exp = kotlin.math.floor(kotlin.math.log10(raw))
    val base = 10.0.pow(exp)
    val f = raw / base
    val nice = when {
        f >= 5 -> 5.0
        f >= 2 -> 2.0
        else -> 1.0
    }
    return nice * base
}

@Composable
private fun SheetScaffold(
    title: String,
    subtitle: String,
    content: @Composable ColumnScope.() -> Unit
) {
    Column(
        modifier = Modifier
            .fillMaxWidth()
            .verticalScroll(rememberScrollState())
            .padding(horizontal = 20.dp)
            .padding(bottom = 28.dp)
    ) {
        Text(title, color = Sand, fontSize = 20.sp, fontWeight = FontWeight.SemiBold)
        Text(subtitle, color = SandDim, fontSize = 12.sp)
        Spacer(Modifier.height(12.dp))
        content()
        Spacer(Modifier.height(12.dp))
    }
}

@Composable
private fun LayersSheet(
    layers: List<LayerEntry>,
    openedFile: String?,
    onOpen: () -> Unit,
    onToggle: (LayerEntry, Boolean) -> Unit,
    onRemove: (LayerEntry) -> Unit,
    worldBaseOn: Boolean,
    onWorldBase: (Boolean) -> Unit,
    gridMode: GridMode,
    onGridCycle: () -> Unit,
    coordFormat: CoordFormat,
    onFormatCycle: () -> Unit,
    onExportProject: () -> Unit,
    onImportProject: () -> Unit
) {
    SheetScaffold(title = "Layers", subtitle = "Opened layers from any location on Earth · projected to WGS84") {
        Surface(
            onClick = onOpen,
            color = Ink3,
            shape = RoundedCornerShape(14.dp),
            modifier = Modifier.fillMaxWidth()
        ) {
            Column(Modifier.padding(horizontal = 14.dp, vertical = 10.dp)) {
                Text("Open file…", color = Amber, fontSize = 14.sp, fontWeight = FontWeight.SemiBold)
                Text(
                    openedFile ?: "GeoTIFF, COG, GeoPackage, Shapefile zip, KML, GeoJSON · any CRS, any country",
                    color = SandDim,
                    fontSize = 12.sp
                )
            }
        }
        Spacer(Modifier.height(8.dp))
        Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
            Column(Modifier.weight(1f)) {
                Text("World outline (offline fallback)", color = Sand, fontSize = 13.sp)
                Text("Bundled Natural Earth 110m · shown under your layers", color = SandDim, fontSize = 11.sp)
            }
            Switch(
                checked = worldBaseOn,
                onCheckedChange = onWorldBase,
                colors = SwitchDefaults.colors(checkedThumbColor = Ink, checkedTrackColor = Amber)
            )
        }
        Row(horizontalArrangement = Arrangement.spacedBy(8.dp), modifier = Modifier.padding(vertical = 6.dp)) {
            MiniChip("Coords: ${coordFormat.label}", onClick = onFormatCycle)
            MiniChip("Grid: ${gridMode.label}", onClick = onGridCycle)
        }
        Row(horizontalArrangement = Arrangement.spacedBy(8.dp), modifier = Modifier.padding(bottom = 6.dp)) {
            MiniChip("Export project", onClick = onExportProject)
            MiniChip("Open project", onClick = onImportProject)
        }
        if (layers.isEmpty()) {
            Text(
                "No layers yet. Open a vector or raster file — it is drawn on the map and appears here.",
                color = SandDim,
                fontSize = 12.sp,
                lineHeight = 17.sp,
                modifier = Modifier.padding(top = 6.dp)
            )
        }
        layers.forEach { entry ->
            LayerRow(entry, onToggle, onRemove)
        }
    }
}

@Composable
private fun LayerRow(entry: LayerEntry, onToggle: (LayerEntry, Boolean) -> Unit, onRemove: (LayerEntry) -> Unit) {
    Row(
        modifier = Modifier.fillMaxWidth().padding(vertical = 6.dp),
        verticalAlignment = Alignment.CenterVertically
    ) {
        Box(Modifier.size(12.dp).clip(CircleShape).background(entry.color))
        Spacer(Modifier.width(12.dp))
        Column(Modifier.weight(1f)) {
            Text(entry.name, color = Sand, fontSize = 14.sp, maxLines = 1)
            Text(entry.sub, color = SandDim, fontSize = 11.sp, maxLines = 2)
        }
        Switch(
            checked = entry.visible,
            onCheckedChange = { onToggle(entry, it) },
            colors = SwitchDefaults.colors(checkedThumbColor = Ink, checkedTrackColor = Amber)
        )
        Spacer(Modifier.width(4.dp))
        Surface(
            onClick = { onRemove(entry) },
            color = Ink3,
            shape = RoundedCornerShape(50)
        ) {
            Text(
                "✕",
                color = SandDim,
                fontSize = 13.sp,
                modifier = Modifier.padding(horizontal = 9.dp, vertical = 5.dp)
            )
        }
    }
}

private data class ToolItem(val label: String, val formula: String?, val title: String)

@Composable
private fun ToolsSheet(
    rasterLoaded: Boolean,
    rasterPath: String?,
    onAnalyze: (String, String) -> Unit,
    onPca: () -> Unit,
    exportTitle: String,
    onExport: () -> Unit,
    wpCount: Int,
    trackCount: Int,
    measuring: Boolean,
    measureCount: Int,
    onWaypoint: () -> Unit,
    onTrackStart: () -> Unit,
    onTrackPause: () -> Unit,
    onTrackResume: () -> Unit,
    onTrackStop: () -> Unit,
    onTrackNewSeg: () -> Unit,
    onTrackClear: () -> Unit,
    onMeasureToggle: () -> Unit,
    onMeasureClear: () -> Unit,
    onExportWaypoints: () -> Unit,
    onExportTrack: () -> Unit,
    onExportDxf: () -> Unit,
    onReport: () -> Unit,
    coordLine: String,
    coordFormat: CoordFormat,
    customCrs: String?,
    gridMode: GridMode,
    gotoText: String,
    onGotoText: (String) -> Unit,
    onGoto: () -> Unit,
    onFormat: (CoordFormat) -> Unit,
    onGrid: (GridMode) -> Unit,
    onApplyCrs: (String) -> Unit,
    lastSaved: String?,
    savedWaypoints: List<Waypoint>,
    savedShapes: List<ShapeEntry>,
    trackPts: List<Pair<Double, Double>>,
    onSaveShape: () -> Unit,
    onFocusWaypoint: (Waypoint) -> Unit,
    onEditWaypoint: (Waypoint) -> Unit,
    onDeleteWaypoint: (Waypoint) -> Unit,
    onFocusShape: (ShapeEntry) -> Unit,
    onDeleteShape: (ShapeEntry) -> Unit,
    onExportProject: () -> Unit,
    onImportProject: () -> Unit,
    units: UnitSystem,
    onUnits: (UnitSystem) -> Unit,
    onExportGpx: () -> Unit,
    onExportKml: () -> Unit,
    onImportFile: () -> Unit
) {
    var custom by remember { mutableStateOf("") }
    var crsInput by remember { mutableStateOf(customCrs ?: "") }
    var savedQuery by remember { mutableStateOf("") }
    val toolScope = rememberCoroutineScope()
    val context = LocalContext.current
    var sensor by remember { mutableStateOf(SensorPreset.ASTER) }
    var matching by remember { mutableStateOf(false) }
    var matchText by remember { mutableStateOf("") }
    var continuum by remember { mutableStateOf<FloatArray?>(null) }
    var continuumMsg by remember { mutableStateOf("") }
    SheetScaffold(
        title = "Tools",
        subtitle = if (rasterLoaded) "Running on the open raster · preview on map + full-res GeoTIFF export"
        else "Open a raster (GeoTIFF / COG) to run these tools"
    ) {
        Text(
            "PROJECT · AUTOSAVE & PORTABLE BUNDLE",
            color = SandDim,
            fontSize = 11.sp,
            fontWeight = FontWeight.SemiBold,
            modifier = Modifier.padding(top = 4.dp, bottom = 6.dp)
        )
        Surface(color = Ink3, shape = RoundedCornerShape(12.dp), modifier = Modifier.fillMaxWidth()) {
            Column(Modifier.padding(horizontal = 12.dp, vertical = 9.dp)) {
                Text(
                    "Autosave on" + (lastSaved?.let { " · last saved $it" } ?: " · saving…"),
                    color = Sand,
                    fontSize = 12.sp
                )
                Text(
                    "geolab_project.json v1 in app files · raster previews in projects/autosave/attachments · camera, layers, waypoints, shapes, track & measure",
                    color = SandDim,
                    fontSize = 11.sp,
                    lineHeight = 15.sp
                )
            }
        }
        Spacer(Modifier.height(6.dp))
        Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            FieldButton("Export project", "SAF · geolab_project.json", Amber, onExportProject, Modifier.weight(1f))
            FieldButton("Open project", "import JSON bundle", Amber, onImportProject, Modifier.weight(1f))
        }
        Spacer(Modifier.height(12.dp))

        Text(
            "SAVED ITEMS · OFFLINE SEARCH",
            color = SandDim,
            fontSize = 11.sp,
            fontWeight = FontWeight.SemiBold,
            modifier = Modifier.padding(top = 4.dp, bottom = 6.dp)
        )
        OutlinedTextField(
            value = savedQuery,
            onValueChange = { savedQuery = it },
            modifier = Modifier.fillMaxWidth(),
            shape = RoundedCornerShape(14.dp),
            singleLine = true,
            placeholder = { Text("Search waypoints, notes, shapes, track…", color = SandDim, fontSize = 12.sp) },
            colors = OutlinedTextFieldDefaults.colors(
                focusedBorderColor = Amber,
                unfocusedBorderColor = Line,
                focusedTextColor = Sand,
                unfocusedTextColor = Sand,
                cursorColor = Amber
            )
        )
        Spacer(Modifier.height(6.dp))
        val q = savedQuery.trim().lowercase(Locale.US)
        val wpHits = savedWaypoints.filter { w ->
            q.isEmpty() || w.name.lowercase(Locale.US).contains(q) || w.notes.lowercase(Locale.US).contains(q) ||
                String.format(Locale.US, "%.4f %.4f", w.lat, w.lon).contains(q)
        }
        val shapeHits = savedShapes.filter { sh ->
            q.isEmpty() || sh.name.lowercase(Locale.US).contains(q) || sh.kind.lowercase(Locale.US).contains(q)
        }
        val trackHit = q.isEmpty() || "gps track route".contains(q)
        if (savedWaypoints.isEmpty() && savedShapes.isEmpty() && trackCount == 0) {
            Text(
                "Nothing saved yet — capture a waypoint, record a track or save a measured shape.",
                color = SandDim,
                fontSize = 12.sp,
                lineHeight = 17.sp
            )
        } else if (wpHits.isEmpty() && shapeHits.isEmpty() && !(trackHit && trackCount > 0)) {
            Text("No saved item matches \"$savedQuery\".", color = SandDim, fontSize = 12.sp)
        }
        wpHits.forEach { w ->
            Surface(
                onClick = { onFocusWaypoint(w) },
                color = Ink3,
                shape = RoundedCornerShape(12.dp),
                modifier = Modifier.fillMaxWidth().padding(bottom = 6.dp)
            ) {
                Row(Modifier.padding(horizontal = 10.dp, vertical = 8.dp), verticalAlignment = Alignment.CenterVertically) {
                    Box(Modifier.size(12.dp).clip(CircleShape).background(parseHex(w.color)))
                    Spacer(Modifier.width(10.dp))
                    Column(Modifier.weight(1f)) {
                        Text(w.name, color = Sand, fontSize = 13.sp, fontWeight = FontWeight.SemiBold, maxLines = 1)
                        Text(
                            String.format(Locale.US, "%.5f°, %.5f°", w.lat, w.lon) + (if (w.notes.isNotBlank()) " · ${w.notes}" else ""),
                            color = SandDim,
                            fontSize = 11.sp,
                            maxLines = 2
                        )
                    }
                    Surface(onClick = { onEditWaypoint(w) }, color = Ink2, shape = RoundedCornerShape(50)) {
                        Text(
                            "Edit",
                            color = Amber,
                            fontSize = 11.sp,
                            fontWeight = FontWeight.SemiBold,
                            modifier = Modifier.padding(horizontal = 9.dp, vertical = 5.dp)
                        )
                    }
                }
            }
        }
        shapeHits.forEach { sh ->
            val dist = measureDistance(sh.pts)
            val area = measureArea(sh.pts)
            val metric = if (sh.kind == "Polygon")
                formatArea(area, units) + " · " + formatDistance(dist, units) + " perimeter"
            else
                formatDistance(dist, units) + " route"
            Surface(
                onClick = { onFocusShape(sh) },
                color = Ink3,
                shape = RoundedCornerShape(12.dp),
                modifier = Modifier.fillMaxWidth().padding(bottom = 6.dp)
            ) {
                Row(Modifier.padding(horizontal = 10.dp, vertical = 8.dp), verticalAlignment = Alignment.CenterVertically) {
                    Box(Modifier.size(12.dp).clip(CircleShape).background(parseHex(sh.color)))
                    Spacer(Modifier.width(10.dp))
                    Column(Modifier.weight(1f)) {
                        Text("${sh.name} · ${sh.kind}", color = Sand, fontSize = 13.sp, fontWeight = FontWeight.SemiBold, maxLines = 1)
                        Text("${sh.pts.size} pts · $metric · ${sh.time}", color = SandDim, fontSize = 11.sp, maxLines = 2)
                    }
                    Surface(onClick = { onDeleteShape(sh) }, color = Ink2, shape = RoundedCornerShape(50)) {
                        Text("✕", color = SandDim, fontSize = 12.sp, modifier = Modifier.padding(horizontal = 9.dp, vertical = 5.dp))
                    }
                }
            }
        }
        if (trackHit && trackPts.isNotEmpty()) {
            Surface(color = Ink3, shape = RoundedCornerShape(12.dp), modifier = Modifier.fillMaxWidth().padding(bottom = 6.dp)) {
                Row(Modifier.padding(horizontal = 10.dp, vertical = 8.dp), verticalAlignment = Alignment.CenterVertically) {
                    Box(Modifier.size(12.dp).clip(CircleShape).background(parseHex("#3FB8AF")))
                    Spacer(Modifier.width(10.dp))
                    Column(Modifier.weight(1f)) {
                        Text("GPS track", color = Sand, fontSize = 13.sp, fontWeight = FontWeight.SemiBold)
                        Text(
                            "${trackPts.size} points · " + formatDistance(measureDistance(trackPts), units),
                            color = SandDim,
                            fontSize = 11.sp
                        )
                    }
                }
            }
        }
        Spacer(Modifier.height(8.dp))

        Text(
            "COORDINATES & GRID · ANY LOCATION / CRS",
            color = SandDim,
            fontSize = 11.sp,
            fontWeight = FontWeight.SemiBold,
            modifier = Modifier.padding(top = 4.dp, bottom = 6.dp)
        )
        Surface(color = Ink3, shape = RoundedCornerShape(12.dp), modifier = Modifier.fillMaxWidth()) {
            Column(Modifier.padding(horizontal = 12.dp, vertical = 9.dp)) {
                Text("Position: $coordLine", color = Sand, fontSize = 12.sp)
                Text(
                    "Datum WGS84 (EPSG:4326)" + (customCrs?.let { " · custom display CRS $it" } ?: ""),
                    color = SandDim,
                    fontSize = 11.sp
                )
            }
        }
        Spacer(Modifier.height(8.dp))
        Row(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
            listOf(CoordFormat.DD, CoordFormat.DMS, CoordFormat.UTM, CoordFormat.MGRS).forEach { f ->
                FormatChip(f.label, f == coordFormat, onClick = { onFormat(f) })
            }
            if (customCrs != null) FormatChip(customCrs, coordFormat == CoordFormat.EPSG, onClick = { onFormat(CoordFormat.EPSG) })
        }
        Spacer(Modifier.height(6.dp))
        Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(6.dp)) {
            Text("Units", color = SandDim, fontSize = 11.sp)
            UnitSystem.entries.forEach { u ->
                FormatChip(u.label, u == units, onClick = { onUnits(u) })
            }
            Text(
                if (units == UnitSystem.METRIC) "m · km · km²" else "ft · mi · ac",
                color = SandDim,
                fontSize = 11.sp
            )
        }
        Spacer(Modifier.height(8.dp))
        OutlinedTextField(
            value = gotoText,
            onValueChange = onGotoText,
            modifier = Modifier.fillMaxWidth(),
            shape = RoundedCornerShape(14.dp),
            singleLine = true,
            placeholder = { Text("Go to: 30.12 -5.45 · 30°07'N 5°27'W · 29N 456789 3345678 · 29SND1234567890 · EPSG:32629 456789 3345678", color = SandDim, fontSize = 11.sp) },
            colors = OutlinedTextFieldDefaults.colors(
                focusedBorderColor = Amber,
                unfocusedBorderColor = Line,
                focusedTextColor = Sand,
                unfocusedTextColor = Sand,
                cursorColor = Amber
            )
        )
        Spacer(Modifier.height(6.dp))
        Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(8.dp), verticalAlignment = Alignment.CenterVertically) {
            Button(
                onClick = onGoto,
                enabled = gotoText.isNotBlank(),
                shape = RoundedCornerShape(14.dp),
                colors = ButtonDefaults.buttonColors(containerColor = Amber, contentColor = Ink)
            ) {
                Text("Go to", fontWeight = FontWeight.SemiBold)
            }
            Text("Grid", color = SandDim, fontSize = 11.sp)
            GridMode.entries.forEach { g ->
                FormatChip(g.label, g == gridMode, onClick = { onGrid(g) })
            }
        }
        Spacer(Modifier.height(8.dp))
        Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(6.dp), verticalAlignment = Alignment.CenterVertically) {
            OutlinedTextField(
                value = crsInput,
                onValueChange = { crsInput = it },
                modifier = Modifier.weight(1f),
                shape = RoundedCornerShape(12.dp),
                singleLine = true,
                placeholder = { Text("Display CRS e.g. EPSG:32629", color = SandDim, fontSize = 11.sp) },
                colors = OutlinedTextFieldDefaults.colors(
                    focusedBorderColor = Amber,
                    unfocusedBorderColor = Line,
                    focusedTextColor = Sand,
                    unfocusedTextColor = Sand,
                    cursorColor = Amber
                )
            )
            Surface(onClick = { onApplyCrs(crsInput) }, color = Ink3, shape = RoundedCornerShape(12.dp)) {
                Text("Set CRS", color = Amber, fontSize = 12.sp, fontWeight = FontWeight.SemiBold, modifier = Modifier.padding(horizontal = 10.dp, vertical = 9.dp))
            }
            if (customCrs != null) {
                Surface(onClick = { crsInput = ""; onApplyCrs("") }, color = Ink3, shape = RoundedCornerShape(12.dp)) {
                    Text("Clear", color = SandDim, fontSize = 12.sp, modifier = Modifier.padding(horizontal = 10.dp, vertical = 9.dp))
                }
            }
        }
        Spacer(Modifier.height(12.dp))

        Text(
            "FIELD TOOLS · works anywhere on Earth",
            color = SandDim,
            fontSize = 11.sp,
            fontWeight = FontWeight.SemiBold,
            modifier = Modifier.padding(top = 4.dp, bottom = 6.dp)
        )
        Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
            val recActive = TrackState.active
            val recPaused = TrackState.paused
            val recSegs = TrackState.segments.size.coerceAtLeast(if (recActive) 1 else 0)
            Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                FieldButton("Waypoint (GPS)", "captured: $wpCount", Amber, onWaypoint, Modifier.weight(1f))
                if (!recActive) {
                    FieldButton("Record track", "background FGS · $trackCount pts", Amber, onTrackStart, Modifier.weight(1f))
                } else {
                    FieldButton(if (recPaused) "Resume" else "Pause", if (recPaused) "paused" else "split segment", if (recPaused) Amber else Clay, { if (recPaused) onTrackResume() else onTrackPause() }, Modifier.weight(1f))
                }
            }
            if (recActive || trackCount > 0) {
                val now = if (recActive) TrackState.clockMs else System.currentTimeMillis()
                val el = if (recActive) TrackState.elapsedMs(now) else TrackState.activeMs
                val distM = TrackState.distanceM
                val speed = TrackState.speedMps
                val ele = TrackState.elevation
                val acc = TrackState.accuracy
                Surface(color = Ink3, shape = RoundedCornerShape(14.dp), modifier = Modifier.fillMaxWidth()) {
                    Column(Modifier.padding(11.dp), verticalArrangement = Arrangement.spacedBy(6.dp)) {
                        Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                            Box(Modifier.size(8.dp).clip(CircleShape).background(if (recActive && !recPaused) Clay else SandDim))
                            Text(
                                when {
                                    !recActive -> "TRACK RECORDER · STOPPED (saved)"
                                    recPaused -> "TRACK RECORDER · PAUSED"
                                    else -> "TRACK RECORDER · RECORDING IN BACKGROUND"
                                },
                                color = if (recActive && !recPaused) Clay else Sand,
                                fontSize = 11.sp,
                                fontWeight = FontWeight.SemiBold
                            )
                        }
                        Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                            TrackStat("Time", formatDuration(if (recActive) el else if (TrackState.activeMs > 0) TrackState.activeMs else 0L), Modifier.weight(1f))
                            TrackStat("Distance", formatDistance(distM, units), Modifier.weight(1f))
                            TrackStat("Speed", formatSpeed(speed, units), Modifier.weight(1f))
                        }
                        Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                            TrackStat("Elevation", if (ele.isFinite()) (if (units == UnitSystem.IMPERIAL) String.format(Locale.US, "%.0f ft", ele / 0.3048) else String.format(Locale.US, "%.0f m", ele)) else "—", Modifier.weight(1f))
                            TrackStat("Ascent", if (units == UnitSystem.IMPERIAL) String.format(Locale.US, "%.0f ft", TrackState.ascentM / 0.3048) else String.format(Locale.US, "%.0f m", TrackState.ascentM), Modifier.weight(1f))
                            TrackStat("Accuracy", if (acc.isFinite()) String.format(Locale.US, "±%.0f m", acc) else "—", Modifier.weight(1f))
                        }
                        Text(
                            "${TrackState.fixCount} fixes · $recSegs segment${if (recSegs == 1) "" else "s"} · saved track $trackCount pts",
                            color = SandDim,
                            fontSize = 11.sp
                        )
                        if (recActive) {
                            Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                                FieldButton("New segment", "split line", SandDim, onTrackNewSeg, Modifier.weight(1f))
                                FieldButton("Stop & keep", "saved to project", Clay, onTrackStop, Modifier.weight(1f))
                            }
                        } else {
                            Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                                FieldButton("Clear track", "discard saved line", SandDim, onTrackClear, Modifier.weight(1f))
                            }
                        }
                    }
                }
            }
            Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                FieldButton(if (measuring) "Measure: ON" else "Measure", "points: $measureCount", if (measuring) Clay else Amber, onMeasureToggle, Modifier.weight(1f))
                FieldButton("Save shape", if (measureCount >= 2) "polygon/route" else "measure first", if (measureCount >= 2) Amber else SandDim, onSaveShape, Modifier.weight(1f))
                FieldButton("Clear measure", "distance & area", SandDim, onMeasureClear, Modifier.weight(1f))
            }
            Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                FieldButton("Export waypoints CSV", "Download/OsHeN-GeoLab", SandDim, onExportWaypoints, Modifier.weight(1f))
                FieldButton("Export track CSV", "Download/OsHeN-GeoLab", SandDim, onExportTrack, Modifier.weight(1f))
            }
            FieldButton("Export DXF (vectors + field data)", "AutoCAD R12 · WGS84 degrees · Download/OsHeN-GeoLab", SandDim, onExportDxf, Modifier.fillMaxWidth())
            Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                FieldButton("Export GPX", "GPS Exchange 1.1", SandDim, onExportGpx, Modifier.weight(1f))
                FieldButton("Export KML", "Google Earth 2.2", SandDim, onExportKml, Modifier.weight(1f))
            }
            FieldButton("Import GPX / KML", "file picker — or share a geo:/GPX/KML file to GeoLab", SandDim, onImportFile, Modifier.fillMaxWidth())
            FieldButton("Map report (PDF + PNG)", "Map snapshot + layers & field summary · Download/OsHeN-GeoLab", Amber, onReport, Modifier.fillMaxWidth())
        }
        Spacer(Modifier.height(6.dp))

        ToolGroup(
            "Band ratio presets (ASTER 07XT band order)",
            if (rasterLoaded) listOf(
                ToolItem("B5 / B6  (Al-OH)", "B5/B6", "Ratio B5/B6"),
                ToolItem("B7 / B6  (Kaolinite)", "B7/B6", "Ratio B7/B6"),
                ToolItem("B5 / B4  (Ferrous)", "B5/B4", "Ratio B5/B4"),
                ToolItem("B2 / B1  (Iron oxide)", "B2/B1", "Ratio B2/B1"),
                ToolItem("NDVI  (B4-B3)/(B4+B3)", "(B4-B3)/(B4+B3)", "NDVI (B4-B3)/(B4+B3)"),
                ToolItem("NDWI  (B3-B5)/(B3+B5)", "(B3-B5)/(B3+B5)", "NDWI (B3-B5)/(B3+B5)")
            ) else emptyList(),
            onAnalyze
        )
        ToolGroup(
            "Terrain (band 1 = DEM)",
            if (rasterLoaded) listOf(
                ToolItem("Hillshade", "hillshade", "Hillshade (315°, 45°)"),
                ToolItem("Slope °", "slope", "Slope (degrees)")
            ) else emptyList(),
            onAnalyze
        )

        Text(
            "CUSTOM BAND MATH — ANY SENSOR (LANDSAT, SENTINEL-2, ASTER, DEM…)",
            color = SandDim,
            fontSize = 11.sp,
            fontWeight = FontWeight.SemiBold,
            modifier = Modifier.padding(top = 12.dp, bottom = 6.dp)
        )
        OutlinedTextField(
            value = custom,
            onValueChange = { custom = it },
            modifier = Modifier.fillMaxWidth(),
            shape = RoundedCornerShape(14.dp),
            singleLine = true,
            placeholder = { Text("e.g. (B8-B4)/(B8+B4) · (B5-B6)/(B5+B6) · sqrt(B4^2+B5^2)", color = SandDim, fontSize = 12.sp) },
            colors = OutlinedTextFieldDefaults.colors(
                focusedBorderColor = Amber,
                unfocusedBorderColor = Line,
                focusedTextColor = Sand,
                unfocusedTextColor = Sand,
                cursorColor = Amber
            )
        )
        Spacer(Modifier.height(8.dp))
        Button(
            onClick = {
                val expr = custom.trim()
                if (expr.isNotEmpty()) onAnalyze(expr, "Custom: ${expr.take(24)}")
            },
            enabled = rasterLoaded && custom.isNotBlank(),
            shape = RoundedCornerShape(14.dp),
            colors = ButtonDefaults.buttonColors(containerColor = Amber, contentColor = Ink)
        ) {
            Text("Run custom formula", fontWeight = FontWeight.SemiBold)
        }

        Text(
            "SPECTRAL LIBRARY · USGS v7 + ECOSTRESS (2494 spectra)",
            color = SandDim,
            fontSize = 11.sp,
            fontWeight = FontWeight.SemiBold,
            modifier = Modifier.padding(top = 14.dp, bottom = 6.dp)
        )
        Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(6.dp)) {
            SensorPreset.entries.forEach { p ->
                val active = p == sensor
                Surface(
                    onClick = { sensor = p },
                    color = if (active) Amber else Ink3,
                    shape = RoundedCornerShape(10.dp),
                    modifier = Modifier.weight(1f)
                ) {
                    Text(
                        when (p) {
                            SensorPreset.ASTER -> "ASTER"
                            SensorPreset.LANDSAT89 -> "Landsat 8/9"
                            SensorPreset.SENTINEL2 -> "Sentinel-2"
                        },
                        color = if (active) Ink else Sand,
                        fontSize = 11.sp,
                        fontWeight = FontWeight.SemiBold,
                        textAlign = TextAlign.Center,
                        modifier = Modifier.fillMaxWidth().padding(vertical = 8.dp, horizontal = 2.dp)
                    )
                }
            }
        }
        Spacer(Modifier.height(8.dp))
        Button(
            onClick = {
                val path = rasterPath ?: return@Button
                matching = true
                matchText = "Matching scene spectrum against USGS v7…"
                toolScope.launch {
                    val text = withContext(Dispatchers.IO) {
                        try {
                            formatHits(sensor, matchSceneSpectrum(context, path, sensor))
                        } catch (t: Throwable) {
                            "SAM failed: ${t.message ?: t.javaClass.simpleName}"
                        }
                    }
                    matchText = text
                    matching = false
                }
            },
            enabled = rasterLoaded && !matching,
            shape = RoundedCornerShape(14.dp),
            colors = ButtonDefaults.buttonColors(containerColor = Amber, contentColor = Ink)
        ) {
            Text(if (matching) "Matching…" else "SAM match scene spectrum", fontWeight = FontWeight.SemiBold)
        }
        if (matchText.isNotEmpty()) {
            Spacer(Modifier.height(8.dp))
            Surface(color = Ink3, shape = RoundedCornerShape(12.dp), modifier = Modifier.fillMaxWidth()) {
                Text(
                    matchText,
                    color = Sand,
                    fontSize = 11.sp,
                    lineHeight = 16.sp,
                    modifier = Modifier.padding(horizontal = 12.dp, vertical = 10.dp)
                )
            }
        }
        Spacer(Modifier.height(8.dp))
        Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            Surface(
                onClick = onPca,
                enabled = rasterLoaded,
                color = if (rasterLoaded) Ink3 else Ink2,
                shape = RoundedCornerShape(12.dp),
                modifier = Modifier.weight(1f)
            ) {
                Text(
                    "PCA composite (PC1/2/3)",
                    color = if (rasterLoaded) Amber else SandDim,
                    fontSize = 12.sp,
                    fontWeight = FontWeight.SemiBold,
                    textAlign = TextAlign.Center,
                    modifier = Modifier.fillMaxWidth().padding(vertical = 11.dp, horizontal = 4.dp)
                )
            }
            Surface(
                onClick = {
                    val path = rasterPath
                    if (path != null) {
                        continuumMsg = "Computing…"
                        toolScope.launch {
                            val (arr, msg) = withContext(Dispatchers.IO) {
                                try {
                                    val a = continuumRemovedMean(context, path, sensor)
                                    if (a == null) Pair(null, "Continuum removal needs a raster with >= 3 bands.")
                                    else Pair(a, "Continuum-removed scene mean · ${sensor.label}")
                                } catch (t: Throwable) {
                                    Pair(null, "Continuum removal failed: ${t.message ?: t.javaClass.simpleName}")
                                }
                            }
                            continuum = arr
                            continuumMsg = msg
                        }
                    }
                },
                enabled = rasterLoaded,
                color = if (rasterLoaded) Ink3 else Ink2,
                shape = RoundedCornerShape(12.dp),
                modifier = Modifier.weight(1f)
            ) {
                Text(
                    "Continuum removal",
                    color = if (rasterLoaded) Amber else SandDim,
                    fontSize = 12.sp,
                    fontWeight = FontWeight.SemiBold,
                    textAlign = TextAlign.Center,
                    modifier = Modifier.fillMaxWidth().padding(vertical = 11.dp, horizontal = 4.dp)
                )
            }
        }
        if (continuumMsg.isNotEmpty()) {
            Spacer(Modifier.height(8.dp))
            Surface(color = Ink3, shape = RoundedCornerShape(12.dp), modifier = Modifier.fillMaxWidth()) {
                Column(Modifier.padding(horizontal = 12.dp, vertical = 10.dp)) {
                    Text(continuumMsg, color = SandDim, fontSize = 11.sp)
                    val arr = continuum
                    if (arr != null && arr.size >= 2) {
                        Spacer(Modifier.height(6.dp))
                        ContinuumChart(sensor, arr)
                    }
                }
            }
        }

        Text(
            "EXPORT",
            color = SandDim,
            fontSize = 11.sp,
            fontWeight = FontWeight.SemiBold,
            modifier = Modifier.padding(top = 14.dp, bottom = 6.dp)
        )
        Surface(
            onClick = onExport,
            enabled = rasterLoaded,
            color = if (rasterLoaded) Ink3 else Ink2,
            shape = RoundedCornerShape(14.dp),
            modifier = Modifier.fillMaxWidth()
        ) {
            Column(Modifier.padding(horizontal = 14.dp, vertical = 10.dp)) {
                Text("Export $exportTitle → GeoTIFF", color = if (rasterLoaded) Amber else SandDim, fontSize = 14.sp, fontWeight = FontWeight.SemiBold)
                Text("Full resolution · Float32 · LZW · same CRS & georeference · saved to Download/OsHeN-GeoLab", color = SandDim, fontSize = 11.sp)
            }
        }
        Spacer(Modifier.height(6.dp))
        Text(
            "B1…Bn are the source raster's bands in file order. Use the custom formula for any sensor or index; the formula is evaluated per pixel from the file's own bands, whatever the projection or country.",
            color = SandDim,
            fontSize = 11.sp,
            lineHeight = 16.sp
        )
    }
}

@Composable
private fun ContinuumChart(sensor: SensorPreset, values: FloatArray) {
    val wl = sensor.wavelengths.take(values.size)
    if (wl.size < 2) return
    Canvas(
        Modifier
            .fillMaxWidth()
            .height(110.dp)
            .clip(RoundedCornerShape(8.dp))
            .background(Ink)
    ) {
        val w = size.width
        val h = size.height
        val pad = 10.dp.toPx()
        val wMin = wl.first()
        val wMax = wl.last()
        val span = (wMax - wMin).coerceAtLeast(0.001f)
        val yMin = 0f
        val yMax = 1.05f
        // continuum reference line at 1.0
        val yOne = h - pad - (1.0f - yMin) / (yMax - yMin) * (h - 2 * pad)
        drawLine(Line.copy(alpha = 0.7f), Offset(pad, yOne), Offset(w - pad, yOne), 1.dp.toPx())
        val path = Path()
        values.forEachIndexed { i, v ->
            val x = pad + (wl[i] - wMin) / span * (w - 2 * pad)
            val y = h - pad - ((v - yMin) / (yMax - yMin)).coerceIn(0f, 1f) * (h - 2 * pad)
            if (i == 0) path.moveTo(x, y) else path.lineTo(x, y)
        }
        drawPath(path, Amber, style = Stroke(2.dp.toPx(), cap = StrokeCap.Round))
        values.forEachIndexed { i, v ->
            val x = pad + (wl[i] - wMin) / span * (w - 2 * pad)
            val y = h - pad - ((v - yMin) / (yMax - yMin)).coerceIn(0f, 1f) * (h - 2 * pad)
            drawCircle(Sand, 2.5.dp.toPx(), Offset(x, y))
        }
    }
    Spacer(Modifier.height(4.dp))
    Text(
        "Bands: " + wl.joinToString(" · ") { String.format(Locale.US, "%.2f", it) } + " µm (dips = absorption features)",
        color = SandDim,
        fontSize = 10.sp
    )
}

@Composable
private fun ToolGroup(group: String, tools: List<ToolItem>, onAnalyze: (String, String) -> Unit) {
    Text(
        group.uppercase(),
        color = SandDim,
        fontSize = 11.sp,
        fontWeight = FontWeight.SemiBold,
        modifier = Modifier.padding(top = 12.dp, bottom = 6.dp)
    )
    if (tools.isEmpty()) {
        Text("Open a raster first", color = Line, fontSize = 12.sp)
        return
    }
    Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
        tools.chunked(2).forEach { row ->
            Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                row.forEach { tool ->
                    Surface(
                        onClick = { tool.formula?.let { onAnalyze(it, tool.title) } },
                        modifier = Modifier.weight(1f),
                        color = Ink3,
                        shape = RoundedCornerShape(12.dp)
                    ) {
                        Text(
                            tool.label,
                            color = Sand,
                            fontSize = 12.sp,
                            textAlign = TextAlign.Center,
                            modifier = Modifier.fillMaxWidth().padding(vertical = 12.dp, horizontal = 4.dp)
                        )
                    }
                }
                if (row.size == 1) Spacer(Modifier.weight(1f))
            }
        }
    }
}

@Composable
private fun AiSheet(aiLog: List<String>, onAsk: (String) -> Unit) {
    var question by remember { mutableStateOf("") }
    SheetScaffold(
        title = "AI assistant",
        subtitle = "Offline tool agent (no network, no model download) · understands requests and runs the tools"
    ) {
        OutlinedTextField(
            value = question,
            onValueChange = { question = it },
            modifier = Modifier.fillMaxWidth(),
            shape = RoundedCornerShape(14.dp),
            placeholder = { Text("Ask GeoLab… e.g. compute NDVI · hillshade · SAM match with Landsat · measure", color = SandDim, fontSize = 12.sp) },
            colors = OutlinedTextFieldDefaults.colors(
                focusedBorderColor = Amber,
                unfocusedBorderColor = Line,
                focusedTextColor = Sand,
                unfocusedTextColor = Sand,
                cursorColor = Amber
            )
        )
        Spacer(Modifier.height(10.dp))
        Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            Button(
                onClick = {
                    val q = question.trim()
                    if (q.isNotEmpty()) {
                        onAsk(q)
                        question = ""
                    }
                },
                shape = RoundedCornerShape(14.dp),
                colors = ButtonDefaults.buttonColors(containerColor = Amber, contentColor = Ink)
            ) {
                Text("Ask", fontWeight = FontWeight.SemiBold)
            }
            Surface(
                onClick = { onAsk("help") },
                color = Ink3,
                shape = RoundedCornerShape(14.dp)
            ) {
                Text(
                    "Help",
                    color = Sand,
                    fontSize = 13.sp,
                    modifier = Modifier.padding(horizontal = 14.dp, vertical = 10.dp)
                )
            }
        }
        if (aiLog.isNotEmpty()) {
            Spacer(Modifier.height(12.dp))
            aiLog.takeLast(14).forEach { entry ->
                val isUser = entry.startsWith("You:")
                Surface(
                    color = if (isUser) Ink3 else Ink,
                    shape = RoundedCornerShape(12.dp),
                    modifier = Modifier.fillMaxWidth().padding(bottom = 6.dp)
                ) {
                    Text(
                        entry,
                        color = if (isUser) SandDim else Sand,
                        fontSize = 12.sp,
                        lineHeight = 17.sp,
                        modifier = Modifier.padding(horizontal = 12.dp, vertical = 9.dp)
                    )
                }
            }
        } else {
            Spacer(Modifier.height(12.dp))
            Text(
                "Try: \"compute NDVI\", \"Al-OH ratio\", \"(B8-B4)/(B8+B4)\", \"hillshade\", \"slope\", \"SAM match with Sentinel-2\", \"PCA\", \"continuum removal\", \"capture waypoint\", \"record track\", \"measure\", \"export GeoTIFF\", \"map report\", \"export DXF\", or \"help\".",
                color = SandDim,
                fontSize = 12.sp,
                lineHeight = 17.sp
            )
        }
        Spacer(Modifier.height(8.dp))
        Text(
            "This deterministic on-device agent needs no download and no internet. A local LLM (LiteRT-LM/Gemma) can be added on top later as an optional planner for the same tool registry.",
            color = SandDim,
            fontSize = 11.sp,
            lineHeight = 16.sp
        )
    }
}

@Composable
private fun FieldButton(title: String, sub: String, accent: Color, onClick: () -> Unit, modifier: Modifier = Modifier) {
    Surface(onClick = onClick, color = Ink3, shape = RoundedCornerShape(12.dp), modifier = modifier) {
        Column(Modifier.padding(horizontal = 10.dp, vertical = 9.dp)) {
            Text(title, color = accent, fontSize = 12.sp, fontWeight = FontWeight.SemiBold)
            Text(sub, color = SandDim, fontSize = 10.sp)
        }
    }
}

private fun lastKnownLocation(lm: LocationManager): Pair<Double, Double>? {
    for (provider in listOf(LocationManager.GPS_PROVIDER, LocationManager.NETWORK_PROVIDER)) {
        try {
            val l = lm.getLastKnownLocation(provider)
            if (l != null) return l.latitude to l.longitude
        } catch (_: SecurityException) {
        } catch (_: Exception) {
        }
    }
    return null
}

private fun haversineMeters(a: Pair<Double, Double>, b: Pair<Double, Double>): Double {
    val r = 6371008.8
    val lat1 = Math.toRadians(a.first)
    val lat2 = Math.toRadians(b.first)
    val dLat = lat2 - lat1
    val dLon = Math.toRadians(b.second - a.second)
    val h = kotlin.math.sin(dLat / 2) * kotlin.math.sin(dLat / 2) +
        kotlin.math.cos(lat1) * kotlin.math.cos(lat2) * kotlin.math.sin(dLon / 2) * kotlin.math.sin(dLon / 2)
    return 2 * r * kotlin.math.asin(kotlin.math.sqrt(h.coerceIn(0.0, 1.0)))
}

private fun measureDistance(pts: List<Pair<Double, Double>>): Double {
    var d = 0.0
    for (i in 1 until pts.size) d += haversineMeters(pts[i - 1], pts[i])
    return d
}

private fun measureArea(pts: List<Pair<Double, Double>>): Double {
    if (pts.size < 3) return 0.0
    val lat0 = Math.toRadians(pts.map { it.first }.average())
    val mPerDegLat = 111132.92
    val mPerDegLon = 111412.84 * kotlin.math.cos(lat0)
    var sum = 0.0
    for (i in pts.indices) {
        val a = pts[i]
        val b = pts[(i + 1) % pts.size]
        val ax = a.second * mPerDegLon
        val ay = a.first * mPerDegLat
        val bx = b.second * mPerDegLon
        val by = b.first * mPerDegLat
        sum += ax * by - bx * ay
    }
    return kotlin.math.abs(sum) / 2.0
}

private fun writeCsvToDownloads(context: Context, fileName: String, content: String): String {
    return try {
        val dir = File(context.cacheDir, "exports").apply { mkdirs() }
        val f = File(dir, fileName)
        f.writeText(content)
        publishToDownloads(context, f, fileName, "text/csv")
        "Saved CSV → $fileName (${content.lines().size - 1} rows) in Download/OsHeN-GeoLab"
    } catch (t: Throwable) {
        "CSV export failed: ${t.message ?: t.javaClass.simpleName}"
    }
}

private fun parseHex(hex: String): Color = try {
    Color(AndroidColor.parseColor(hex))
} catch (_: Throwable) {
    Sand
}

private fun Waypoint.toProject() = ProjectWaypoint(id, name, lat, lon, time, notes, color)
private fun ProjectWaypoint.toWaypoint() = Waypoint(id, name, lat, lon, time, notes, color)
private fun ShapeEntry.toProject() = ProjectShape(id, name, kind, pts, color, time)
private fun ProjectShape.toShape() = ShapeEntry(id, name, kind, pts, color, time)
private fun RasterPreview.toProject() = ProjectRaster(pngPath, corners, bounds, sourcePath, name, width, height, bands)
private fun ProjectRaster.toPreview() = RasterPreview(pngPath, corners, bounds, sourcePath, name, width, height, bands)
private fun LayerEntry.toProject() = ProjectLayer(
    id = id,
    name = name,
    kind = kind,
    sub = sub,
    colorArgb = color.toArgb(),
    layerIds = layerIds,
    visible = visible,
    geojson = geojson,
    raster = raster?.toProject()
)

private fun ProjectLayer.toLayerEntry() = LayerEntry(
    id = id,
    name = name,
    kind = kind,
    sub = sub,
    color = Color(colorArgb),
    layerIds = layerIds,
    visible = visible,
    geojson = geojson,
    raster = raster?.toPreview()
)

private fun restoreLayersOnMap(map: MapLibreMap, list: List<ProjectLayer>, fit: Boolean) {
    // list is newest-first; add oldest first so the stacking order matches the Layers list
    list.reversed().forEach { pl ->
        try {
            if (pl.geojson != null) {
                addVectorOverlay(map, pl.id, pl.geojson, fit)
            } else {
                pl.raster?.let { r ->
                    val preview = r.toPreview()
                    if (File(preview.pngPath).exists()) addRasterOverlay(map, pl.id, preview, fit)
                }
            }
            if (!pl.visible) {
                map.style?.let { st ->
                    pl.layerIds.forEach { lid -> st.getLayer(lid)?.setProperties(visibility("none")) }
                }
            }
        } catch (_: Exception) {
        }
    }
}

private fun addWorldBase(map: MapLibreMap, landJson: String, coastJson: String) {
    val style = map.style ?: return
    try {
        if (style.getSource("world_land") == null) {
            style.addSource(GeoJsonSource("world_land", landJson))
            style.addLayer(FillLayer("world_fill", "world_land").withProperties(fillColor("#1B232D")))
        }
        if (style.getSource("world_coast") == null) {
            style.addSource(GeoJsonSource("world_coast", coastJson))
            style.addLayer(LineLayer("world_line", "world_coast").withProperties(lineColor("#3B4859"), lineWidth(0.8f)))
        }
    } catch (_: Exception) {
    }
}

@Suppress("DEPRECATION")
private fun ensureFieldLayers(map: MapLibreMap) {
    val style = map.style ?: return
    try {
        if (style.getSource("field_wp") == null) {
            style.addSource(GeoJsonSource("field_wp", "{\"type\":\"FeatureCollection\",\"features\":[]}"))
            WP_COLORS.forEachIndexed { idx, hex ->
                style.addLayer(
                    CircleLayer("field_wp_layer_$idx", "field_wp")
                        .withFilter(Expression.eq(Expression.get("c"), Expression.literal(idx.toLong())))
                        .withProperties(
                            circleRadius(6.5f),
                            circleColor(hex),
                            circleStrokeColor("#12171D"),
                            circleStrokeWidth(1.8f)
                        )
                )
            }
        }
        if (style.getSource("field_track") == null) {
            style.addSource(GeoJsonSource("field_track", "{\"type\":\"FeatureCollection\",\"features\":[]}"))
            style.addLayer(
                LineLayer("field_track_layer", "field_track").withProperties(
                    lineColor("#3FB8AF"),
                    lineWidth(3f)
                )
            )
        }
        if (style.getSource("field_measure") == null) {
            style.addSource(GeoJsonSource("field_measure", "{\"type\":\"FeatureCollection\",\"features\":[]}"))
            style.addLayer(
                LineLayer("field_measure_layer", "field_measure").withProperties(
                    lineColor("#E8A33D"),
                    lineWidth(2.5f)
                )
            )
            style.addSource(GeoJsonSource("field_measure_pts", "{\"type\":\"FeatureCollection\",\"features\":[]}"))
            style.addLayer(
                CircleLayer("field_measure_pts_layer", "field_measure_pts").withProperties(
                    circleRadius(4.5f),
                    circleColor("#E8A33D"),
                    circleStrokeColor("#12171D"),
                    circleStrokeWidth(1.5f)
                )
            )
        }
        if (style.getSource("field_shapes") == null) {
            style.addSource(GeoJsonSource("field_shapes", "{\"type\":\"FeatureCollection\",\"features\":[]}"))
            style.addLayer(
                FillLayer("field_shapes_fill", "field_shapes").withProperties(
                    fillColor("#3FB8AF"),
                    fillOpacity(0.18f)
                )
            )
            style.addLayer(
                LineLayer("field_shapes_line", "field_shapes").withProperties(
                    lineColor("#3FB8AF"),
                    lineWidth(2.5f)
                )
            )
        }
    } catch (_: Exception) {
    }
}

private fun pushFieldOverlays(
    map: MapLibreMap,
    waypoints: List<Waypoint>,
    track: List<Pair<Double, Double>>,
    measurePts: List<Pair<Double, Double>>,
    shapes: List<ShapeEntry> = emptyList(),
    trackSegments: List<List<Pair<Double, Double>>> = emptyList()
) {
    val style = map.style ?: return
    try {
        val wpFeatures = JSONArray()
        waypoints.forEach { w ->
            val f = JSONObject()
            f.put("type", "Feature")
            val ci = WP_COLORS.indexOfFirst { it.equals(w.color, ignoreCase = true) }.coerceAtLeast(0)
            f.put("properties", JSONObject().put("name", w.name).put("notes", w.notes).put("c", ci).put("color", w.color))
            f.put("geometry", JSONObject().put("type", "Point").put("coordinates", JSONArray().put(w.lon).put(w.lat)))
            wpFeatures.put(f)
        }
        style.getSourceAs<GeoJsonSource>("field_wp")?.setGeoJson(JSONObject().put("type", "FeatureCollection").put("features", wpFeatures).toString())

        val trackFeatures = JSONArray()
        if (trackSegments.isNotEmpty()) {
            trackSegments.forEach { seg ->
                if (seg.size >= 2) {
                    val coords = JSONArray()
                    seg.forEach { coords.put(JSONArray().put(it.second).put(it.first)) }
                    trackFeatures.put(
                        JSONObject().put("type", "Feature").put("properties", JSONObject())
                            .put("geometry", JSONObject().put("type", "LineString").put("coordinates", coords))
                    )
                }
            }
        } else if (track.size >= 2) {
            val coords = JSONArray()
            track.forEach { coords.put(JSONArray().put(it.second).put(it.first)) }
            val f = JSONObject().put("type", "Feature").put("properties", JSONObject())
                .put("geometry", JSONObject().put("type", "LineString").put("coordinates", coords))
            trackFeatures.put(f)
        }
        style.getSourceAs<GeoJsonSource>("field_track")?.setGeoJson(JSONObject().put("type", "FeatureCollection").put("features", trackFeatures).toString())

        val mFeatures = JSONArray()
        val mPts = JSONArray()
        if (measurePts.size >= 2) {
            val coords = JSONArray()
            measurePts.forEach { coords.put(JSONArray().put(it.second).put(it.first)) }
            mFeatures.put(JSONObject().put("type", "Feature").put("properties", JSONObject())
                .put("geometry", JSONObject().put("type", "LineString").put("coordinates", coords)))
        }
        measurePts.forEach { p ->
            mPts.put(JSONObject().put("type", "Feature").put("properties", JSONObject())
                .put("geometry", JSONObject().put("type", "Point").put("coordinates", JSONArray().put(p.second).put(p.first))))
        }
        style.getSourceAs<GeoJsonSource>("field_measure")?.setGeoJson(JSONObject().put("type", "FeatureCollection").put("features", mFeatures).toString())
        style.getSourceAs<GeoJsonSource>("field_measure_pts")?.setGeoJson(JSONObject().put("type", "FeatureCollection").put("features", mPts).toString())

        val sFeatures = JSONArray()
        shapes.forEach { sh ->
            if (sh.pts.size >= 2) {
                val coords = JSONArray()
                sh.pts.forEach { coords.put(JSONArray().put(it.second).put(it.first)) }
                val geom = if (sh.kind == "Polygon" && sh.pts.size >= 3) {
                    JSONObject().put("type", "Polygon").put("coordinates", JSONArray().put(coords))
                } else {
                    JSONObject().put("type", "LineString").put("coordinates", coords)
                }
                sFeatures.put(
                    JSONObject().put("type", "Feature")
                        .put("properties", JSONObject().put("name", sh.name).put("kind", sh.kind).put("color", sh.color))
                        .put("geometry", geom)
                )
            }
        }
        style.getSourceAs<GeoJsonSource>("field_shapes")?.setGeoJson(JSONObject().put("type", "FeatureCollection").put("features", sFeatures).toString())
    } catch (_: Exception) {
    }
}
