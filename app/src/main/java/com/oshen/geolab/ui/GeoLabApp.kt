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
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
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
import com.oshen.geolab.ui.theme.Amber
import com.oshen.geolab.ui.theme.Clay
import com.oshen.geolab.ui.theme.Ink
import com.oshen.geolab.ui.theme.Ink2
import com.oshen.geolab.ui.theme.Ink3
import com.oshen.geolab.ui.theme.Line
import com.oshen.geolab.ui.theme.Moss
import com.oshen.geolab.ui.theme.Sand
import com.oshen.geolab.ui.theme.SandDim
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
import org.maplibre.android.style.layers.RasterLayer
import org.maplibre.android.style.sources.GeoJsonSource
import org.maplibre.android.style.sources.ImageSource
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import org.maplibre.android.style.layers.PropertyFactory.visibility
import java.io.File
import java.util.Locale

enum class Tab(val label: String) {
    Layers("Layers"),
    Tools("Tools"),
    AI("AI")
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun GeoLabApp() {
    val context = LocalContext.current
    var tab by remember { mutableStateOf(Tab.Layers) }
    var sheetOpen by remember { mutableStateOf(false) }

    val styleJson = remember { readAsset(context, "demo_style.json") }
    val mapRef = remember { mutableStateOf<MapLibreMap?>(null) }

    var showPermit by remember { mutableStateOf(true) }
    var showVeins by remember { mutableStateOf(true) }
    var showClusters by remember { mutableStateOf(true) }
    var status by remember { mutableStateOf("30.7030° N · 5.1930° W · zoom 11.5") }
    var openedFile by remember { mutableStateOf<String?>(null) }

    val scope = rememberCoroutineScope()
    var activeRasterPath by remember { mutableStateOf<String?>(null) }
    var activeRasterName by remember { mutableStateOf("") }
    var lastFormula by remember { mutableStateOf("B1") }
    var lastTitle by remember { mutableStateOf("Band 1") }

    val analyze: (String, String) -> Unit = { formula, title ->
        val src = activeRasterPath
        if (src == null) {
            openedFile = "Open a raster first (Open) — analysis needs a raster layer"
        } else {
            lastFormula = formula
            lastTitle = title
            openedFile = "Computing $title…"
            scope.launch {
                val res = withContext(Dispatchers.IO) { analyzeRaster(src, activeRasterName, title, formula) }
                openedFile = res.label
                mapRef.value?.let { map -> res.raster?.let { addRasterOverlay(map, it) } }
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
                if (result.raster != null) {
                    activeRasterPath = result.raster.sourcePath
                    activeRasterName = result.raster.name
                } else if (result.vectorJson != null) {
                    activeRasterPath = null
                    activeRasterName = ""
                }
                val map = mapRef.value
                if (map != null) {
                    result.vectorJson?.let { addVectorOverlay(map, it) }
                    result.raster?.let { addRasterOverlay(map, it) }
                }
            }
        }
    }

    LaunchedEffect(showPermit, showVeins, showClusters, mapRef.value) {
        val style = mapRef.value?.style ?: return@LaunchedEffect
        style.getLayer("permit_fill")?.setProperties(visibility(if (showPermit) "visible" else "none"))
        style.getLayer("permit_line")?.setProperties(visibility(if (showPermit) "visible" else "none"))
        style.getLayer("veins_line")?.setProperties(visibility(if (showVeins) "visible" else "none"))
        style.getLayer("clusters_circle")?.setProperties(visibility(if (showClusters) "visible" else "none"))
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
                onTap = { lat, lon, feature ->
                    val ns = if (lat >= 0) "N" else "S"
                    val ew = if (lon >= 0) "E" else "W"
                    val base = String.format(Locale.US, "%.4f° %s · %.4f° %s", kotlin.math.abs(lat), ns, kotlin.math.abs(lon), ew)
                    status = if (feature != null) "$base · $feature" else base
                }
            )
            StatusChip(status, Modifier.align(Alignment.TopStart).padding(12.dp))
            ScaleBar(Modifier.align(Alignment.BottomStart).padding(16.dp))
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
                    showPermit = showPermit,
                    showVeins = showVeins,
                    showClusters = showClusters,
                    onPermit = { showPermit = it },
                    onVeins = { showVeins = it },
                    onClusters = { showClusters = it },
                    openedFile = openedFile,
                    onOpen = { openLauncher.launch(arrayOf("*/*")) }
                )
                Tab.Tools -> ToolsSheet(rasterLoaded = activeRasterPath != null, onAnalyze = analyze, exportTitle = lastTitle, onExport = exportTif)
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
    val name: String = ""
)

private data class InspectResult(
    val label: String,
    val vectorJson: String? = null,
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
                    return InspectResult("$name · $layer · $count feature${if (count == 1) "" else "s"} · GDAL $version", vectorJson = padJson.toString())
                }
            }
        }

        // 2) Raster?
        val png = File(context.cacheDir, "preview_$safe.png")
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
                    val bands = r.optInt("bands")
                    return InspectResult(
                        "$name · ${w} x ${h} px · $bands band${if (bands == 1) "" else "s"} · preview on map",
                        raster = RasterPreview(png.absolutePath, corners, bounds, sourcePath = path, name = name)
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
        val out = File(File(path).parentFile ?: File("/"), "analysis_preview.png")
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
        val label = "$name · $title · min ${fmt(min)}  max ${fmt(max)}  mean ${fmt(mean)}"
        InspectResult(label, raster = RasterPreview(out.absolutePath, corners, bounds, sourcePath = path, name = name))
    } catch (t: Throwable) {
        InspectResult("$name · $title failed: ${t.message ?: t.javaClass.simpleName}")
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
    val a = kotlin.math.abs(v)
    return when {
        a >= 1000 -> String.format(Locale.US, "%.0f", v)
        a >= 1 -> String.format(Locale.US, "%.3f", v)
        a >= 0.001 -> String.format(Locale.US, "%.4f", v)
        else -> String.format(Locale.US, "%.2e", v)
    }
}

private fun addVectorOverlay(map: MapLibreMap, geojson: String) {
    val style = map.style ?: return
    try {
        val env = JSONObject(geojson)
        val fc = env.getString("geojson")
        val bbox = env.getJSONArray("bbox")
        listOf("user_vec_line", "user_vec_pt").forEach { id ->
            style.getLayer(id)?.let { style.removeLayer(it) }
        }
        style.getSource("user_vec")?.let { style.removeSource(it) }
        style.addSource(GeoJsonSource("user_vec", fc))
        style.addLayer(
            LineLayer("user_vec_line", "user_vec").withProperties(
                lineColor("#E8A33D"),
                lineWidth(2f)
            )
        )
        style.addLayer(
            CircleLayer("user_vec_pt", "user_vec").withProperties(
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

private fun addRasterOverlay(map: MapLibreMap, r: RasterPreview) {
    val style = map.style ?: return
    try {
        listOf("user_raster_layer").forEach { id ->
            style.getLayer(id)?.let { style.removeLayer(it) }
        }
        style.getSource("user_raster")?.let { style.removeSource(it) }
        val bmp = BitmapFactory.decodeFile(r.pngPath) ?: return
        val quad = LatLngQuad(
            LatLng(r.corners[0].first, r.corners[0].second),
            LatLng(r.corners[1].first, r.corners[1].second),
            LatLng(r.corners[2].first, r.corners[2].second),
            LatLng(r.corners[3].first, r.corners[3].second)
        )
        style.addSource(ImageSource("user_raster", quad, bmp))
        val layer = RasterLayer("user_raster_layer", "user_raster").withProperties(rasterOpacity(0.82f))
        style.addLayerBelow(layer, "permit_fill")
        val bounds = LatLngBounds.Builder()
            .include(LatLng(r.bounds[3], r.bounds[0]))
            .include(LatLng(r.bounds[1], r.bounds[2]))
            .build()
        map.animateCamera(CameraUpdateFactory.newLatLngBounds(bounds, 80))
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
                Text("Geology · Remote sensing · Offline", color = SandDim, fontSize = 11.sp)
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
private fun ScaleBar(modifier: Modifier = Modifier) {
    Column(modifier) {
        Box(Modifier.width(86.dp).height(2.dp).background(Sand))
        Spacer(Modifier.height(3.dp))
        Text("~5 km", color = Sand, fontSize = 11.sp)
    }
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
    showPermit: Boolean,
    showVeins: Boolean,
    showClusters: Boolean,
    onPermit: (Boolean) -> Unit,
    onVeins: (Boolean) -> Unit,
    onClusters: (Boolean) -> Unit,
    openedFile: String?,
    onOpen: () -> Unit
) {
    SheetScaffold(title = "Layers", subtitle = "MapLibre map · GDAL 3.12 native · band math + full-res GeoTIFF export") {
        Surface(
            onClick = onOpen,
            color = Ink3,
            shape = RoundedCornerShape(14.dp),
            modifier = Modifier.fillMaxWidth()
        ) {
            Column(Modifier.padding(horizontal = 14.dp, vertical = 10.dp)) {
                Text("Open file…", color = Amber, fontSize = 14.sp, fontWeight = FontWeight.SemiBold)
                Text(
                    openedFile ?: "GeoTIFF, COG, GeoPackage, KML, GeoJSON · draws on the map",
                    color = SandDim,
                    fontSize = 12.sp
                )
            }
        }
        Spacer(Modifier.height(8.dp))
        LayerRow("Permit boundary", "GeoJSON · demo · 52.8 km²", Sand, showPermit, onPermit)
        LayerRow("Veins & trenches", "GeoJSON · demo · 3 lines", Amber, showVeins, onVeins)
        LayerRow("K2 / K3 / T04", "GeoJSON · demo points", Clay, showClusters, onClusters)
        LayerRow("Sentinel-2 · true colour", "10 m · 10 Dec 2026", Moss, false, {})
    }
}

@Composable
private fun LayerRow(name: String, sub: String, color: Color, on: Boolean, onChange: (Boolean) -> Unit) {
    Row(
        modifier = Modifier.fillMaxWidth().padding(vertical = 6.dp),
        verticalAlignment = Alignment.CenterVertically
    ) {
        Box(Modifier.size(12.dp).clip(CircleShape).background(color))
        Spacer(Modifier.width(12.dp))
        Column(Modifier.weight(1f)) {
            Text(name, color = Sand, fontSize = 15.sp)
            Text(sub, color = SandDim, fontSize = 12.sp)
        }
        Switch(
            checked = on,
            onCheckedChange = onChange,
            colors = SwitchDefaults.colors(checkedThumbColor = Ink, checkedTrackColor = Amber)
        )
    }
}

private data class ToolItem(val label: String, val formula: String?, val title: String)

@Composable
private fun ToolsSheet(
    rasterLoaded: Boolean,
    onAnalyze: (String, String) -> Unit,
    exportTitle: String,
    onExport: () -> Unit
) {
    var custom by remember { mutableStateOf("") }
    SheetScaffold(
        title = "Tools",
        subtitle = if (rasterLoaded) "Running on the open raster · preview on map + full-res GeoTIFF export"
        else "Open a raster (GeoTIFF / COG) to run these tools"
    ) {
        ToolGroup(
            "Spectral indices (ASTER / general)",
            if (rasterLoaded) listOf(
                ToolItem("Al-OH  B5/B6", "B5/B6", "Al-OH ratio (B5/B6)"),
                ToolItem("Kaolinite  B7/B6", "B7/B6", "Kaolinite ratio (B7/B6)"),
                ToolItem("Ferrous  B5/B4", "B5/B4", "Ferrous iron ratio (B5/B4)"),
                ToolItem("Iron ox  B2/B1", "B2/B1", "Iron oxide ratio (B2/B1)"),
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
            "CUSTOM BAND MATH",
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
            placeholder = { Text("e.g. (B5-B6)/(B5+B6) · sqrt(B4^2+B5^2) · B5/B6", color = SandDim, fontSize = 12.sp) },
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
            "Open keys 1–7 are the source raster's bands (ASTER 07XT: B1 0.56 µm VNIR … B7 2.26 µm SWIR, order per file header).",
            color = SandDim,
            fontSize = 11.sp,
            lineHeight = 16.sp
        )
    }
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
    SheetScaffold(title = "AI assistant", subtitle = "Agent arrives in M5 · it drives the same tools you tap") {
        OutlinedTextField(
            value = question,
            onValueChange = { question = it },
            modifier = Modifier.fillMaxWidth(),
            shape = RoundedCornerShape(14.dp),
            placeholder = { Text("Ask GeoLab… e.g. Al-OH ratio on ASTER", color = SandDim, fontSize = 13.sp) },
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
            "Planned: local Gemma 4 E4B via LiteRT-LM, optional cloud key. It will understand the request, call the tools, and show every step on the map.",
            color = SandDim,
            fontSize = 12.sp,
            lineHeight = 17.sp
        )
    }
}
