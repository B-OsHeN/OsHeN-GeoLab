package com.oshen.geolab.ui

import android.content.Context
import android.content.Intent
import android.graphics.BitmapFactory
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
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateListOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.oshen.geolab.nativebridge.GdalBridge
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
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import org.json.JSONObject
import org.maplibre.android.camera.CameraUpdateFactory
import org.maplibre.android.geometry.LatLng
import org.maplibre.android.geometry.LatLngBounds
import org.maplibre.android.geometry.LatLngQuad
import org.maplibre.android.maps.MapLibreMap
import org.maplibre.android.style.layers.CircleLayer
import org.maplibre.android.style.layers.LineLayer
import org.maplibre.android.style.layers.PropertyFactory.circleColor
import org.maplibre.android.style.layers.PropertyFactory.circleRadius
import org.maplibre.android.style.layers.PropertyFactory.circleStrokeColor
import org.maplibre.android.style.layers.PropertyFactory.circleStrokeWidth
import org.maplibre.android.style.layers.PropertyFactory.lineColor
import org.maplibre.android.style.layers.PropertyFactory.lineWidth
import org.maplibre.android.style.layers.PropertyFactory.rasterOpacity
import org.maplibre.android.style.layers.PropertyFactory.visibility
import org.maplibre.android.style.layers.RasterLayer
import org.maplibre.android.style.sources.GeoJsonSource
import org.maplibre.android.style.sources.ImageSource
import java.io.File
import java.util.Locale
import kotlin.math.abs
import kotlin.math.cos
import kotlin.math.pow

enum class Tab(val label: String) {
    Layers("Layers"),
    Tools("Tools"),
    AI("AI")
}

private data class LayerEntry(
    val id: String,
    val name: String,
    val kind: String,
    val sub: String,
    val color: Color,
    val layerIds: List<String>,
    val visible: Boolean = true
)

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun GeoLabApp() {
    val context = LocalContext.current
    var tab by remember { mutableStateOf(Tab.Layers) }
    var sheetOpen by remember { mutableStateOf(false) }

    val styleJson = remember { readAsset(context, "demo_style.json") }
    val mapRef = remember { mutableStateOf<MapLibreMap?>(null) }

    var status by remember { mutableStateOf("Drag to pan the world · tap the map for coordinates") }
    var openedFile by remember { mutableStateOf<String?>(null) }
    var camLat by remember { mutableStateOf(20.0) }
    var camZoom by remember { mutableStateOf(1.4) }

    val layers = remember { mutableStateListOf<LayerEntry>() }
    var nextLayerId by remember { mutableStateOf(1) }

    val scope = rememberCoroutineScope()
    var activeRasterPath by remember { mutableStateOf<String?>(null) }
    var activeRasterName by remember { mutableStateOf("") }
    var activeRasterLayerId by remember { mutableStateOf<String?>(null) }
    var lastFormula by remember { mutableStateOf("B1") }
    var lastTitle by remember { mutableStateOf("Band 1") }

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
                            layers[i] = layers[i].copy(sub = "GeoTIFF · preview: $title · ${r.width} × ${r.height} px")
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
                            layers[i] = layers[i].copy(sub = "GeoTIFF · preview: PCA composite · ${r.width} × ${r.height} px")
                        }
                    }
                }
            }
        }
    }

    val openLauncher = rememberLauncherForActivityResult(ActivityResultContracts.OpenDocument()) { uri ->
        if (uri != null) {
            try {
                context.contentResolver.takePersistableUriPermission(uri, Intent.FLAG_GRANT_READ_URI_PERMISSION)
            } catch (_: Exception) {
            }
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
                            layerIds = listOf("${id}_layer")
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
                            layerIds = listOf("${id}_line", "${id}_pt")
                        )
                    )
                    if (map != null) addVectorOverlay(map, id, result.vectorJson)
                } else if (map != null) {
                    result.raster?.let { addRasterOverlay(map, id, it) }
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
                onReady = { map -> mapRef.value = map },
                onCamera = { lat, _, zoom ->
                    camLat = lat
                    camZoom = zoom
                },
                onTap = { lat, lon ->
                    val ns = if (lat >= 0) "N" else "S"
                    val ew = if (lon >= 0) "E" else "W"
                    status = String.format(
                        Locale.US, "%.4f° %s · %.4f° %s · zoom %.1f",
                        abs(lat), ns, abs(lon), ew, camZoom
                    )
                }
            )
            StatusChip(status, Modifier.align(Alignment.TopStart).padding(12.dp))
            ScaleBar(camLat, camZoom, Modifier.align(Alignment.BottomStart).padding(16.dp))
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
                    onRemove = removeLayer
                )
                Tab.Tools -> ToolsSheet(rasterLoaded = activeRasterPath != null, rasterPath = activeRasterPath, onAnalyze = analyze, onPca = runPca, exportTitle = lastTitle, onExport = exportTif)
                Tab.AI -> AiSheet()
            }
        }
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

private fun publishToDownloads(context: Context, file: File, displayName: String): String {
    return try {
        if (android.os.Build.VERSION.SDK_INT >= 29) {
            val values = android.content.ContentValues().apply {
                put(android.provider.MediaStore.MediaColumns.DISPLAY_NAME, displayName)
                put(android.provider.MediaStore.MediaColumns.MIME_TYPE, "image/tiff")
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

private fun fmt(v: Double): String {
    val a = abs(v)
    return when {
        a >= 1000 -> String.format(Locale.US, "%.0f", v)
        a >= 1 -> String.format(Locale.US, "%.3f", v)
        a >= 0.001 -> String.format(Locale.US, "%.4f", v)
        else -> String.format(Locale.US, "%.2e", v)
    }
}

private fun addVectorOverlay(map: MapLibreMap, id: String, geojson: String) {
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
        val bounds = LatLngBounds.Builder()
            .include(LatLng(bbox.getDouble(1), bbox.getDouble(0)))
            .include(LatLng(bbox.getDouble(3), bbox.getDouble(2)))
            .build()
        map.animateCamera(CameraUpdateFactory.newLatLngBounds(bounds, 120))
    } catch (_: Exception) {
    }
}

private fun addRasterOverlay(map: MapLibreMap, id: String, r: RasterPreview) {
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
        val bounds = LatLngBounds.Builder()
            .include(LatLng(r.bounds[3], r.bounds[0]))
            .include(LatLng(r.bounds[1], r.bounds[2]))
            .build()
        map.animateCamera(CameraUpdateFactory.newLatLngBounds(bounds, 80))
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
                    "M3",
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
private fun ScaleBar(lat: Double, zoom: Double, modifier: Modifier = Modifier) {
    // metres per dp (MapLibre world = 512 dp at zoom 0)
    val mPerDp = 78271.517 * cos(Math.toRadians(lat.coerceIn(-85.0, 85.0))) / 2.0.pow(zoom)
    val raw = mPerDp * 88.0
    val nice = niceDistance(raw)
    val barDp = (nice / mPerDp).coerceIn(18.0, 140.0)
    Column(modifier) {
        Box(Modifier.width(barDp.dp).height(2.dp).background(Sand))
        Spacer(Modifier.height(3.dp))
        Text(
            if (nice >= 1000) "${fmt(nice / 1000)} km" else "${fmt(nice)} m",
            color = Sand,
            fontSize = 11.sp
        )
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
    onRemove: (LayerEntry) -> Unit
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
    onExport: () -> Unit
) {
    var custom by remember { mutableStateOf("") }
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
private fun AiSheet() {
    var question by remember { mutableStateOf("") }
    SheetScaffold(title = "AI assistant", subtitle = "Offline agent arrives in M5 · it drives the same tools you tap") {
        OutlinedTextField(
            value = question,
            onValueChange = { question = it },
            modifier = Modifier.fillMaxWidth(),
            shape = RoundedCornerShape(14.dp),
            placeholder = { Text("Ask GeoLab… e.g. compute NDVI on the open raster", color = SandDim, fontSize = 13.sp) },
            colors = OutlinedTextFieldDefaults.colors(
                focusedBorderColor = Amber,
                unfocusedBorderColor = Line,
                focusedTextColor = Sand,
                unfocusedTextColor = Sand,
                cursorColor = Amber
            )
        )
        Spacer(Modifier.height(10.dp))
        Button(
            onClick = { },
            shape = RoundedCornerShape(14.dp),
            colors = ButtonDefaults.buttonColors(containerColor = Amber, contentColor = Ink)
        ) {
            Text("Ask", fontWeight = FontWeight.SemiBold)
        }
        Spacer(Modifier.height(12.dp))
        Text(
            "Planned: local LLM via LiteRT-LM, optional cloud key. It will understand the request, call the tools, and show every step on the map.",
            color = SandDim,
            fontSize = 12.sp,
            lineHeight = 17.sp
        )
    }
}
