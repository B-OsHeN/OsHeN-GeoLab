package com.oshen.geolab.ui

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
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.oshen.geolab.ui.theme.Amber
import com.oshen.geolab.ui.theme.AmberDeep
import com.oshen.geolab.ui.theme.Clay
import com.oshen.geolab.ui.theme.Ink
import com.oshen.geolab.ui.theme.Ink2
import com.oshen.geolab.ui.theme.Ink3
import com.oshen.geolab.ui.theme.Line
import com.oshen.geolab.ui.theme.Moss
import com.oshen.geolab.ui.theme.Sand
import com.oshen.geolab.ui.theme.SandDim

enum class Tab(val label: String) {
    Layers("Layers"),
    Tools("Tools"),
    AI("AI")
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun GeoLabApp() {
    var tab by remember { mutableStateOf(Tab.Layers) }
    var sheetOpen by remember { mutableStateOf(false) }

    Scaffold(
        containerColor = Ink,
        contentWindowInsets = WindowInsets(0, 0, 0, 0),
        topBar = { TopBar() },
        bottomBar = {
            BottomBar(selected = tab) {
                tab = it
                sheetOpen = true
            }
        }
    ) { padding ->
        Box(Modifier.fillMaxSize().padding(padding)) {
            MapCanvas(Modifier.fillMaxSize())
            StatusChip(Modifier.align(Alignment.TopStart).padding(12.dp))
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
                Tab.Layers -> LayersSheet()
                Tab.Tools -> ToolsSheet()
                Tab.AI -> AiSheet()
            }
        }
    }
}

@Composable
private fun TopBar() {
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
            Surface(color = Ink3, shape = RoundedCornerShape(50)) {
                Text(
                    "M0",
                    color = Amber,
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
private fun StatusChip(modifier: Modifier = Modifier) {
    Surface(modifier = modifier, color = Ink.copy(alpha = 0.85f), shape = RoundedCornerShape(50)) {
        Text(
            "30.71° N · 5.20° W · 1 112 m · WGS 84",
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
        Text("500 m", color = Sand, fontSize = 11.sp)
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
private fun LayersSheet() {
    SheetScaffold(title = "Layers", subtitle = "Demo layers · real file loading arrives in M1") {
        LayerRow("Sentinel-2 · true colour", "10 m · 10 Dec 2026", Amber)
        LayerRow("ASTER SWIR · Al-OH ratio", "B05/B06 · 20 m grid", Clay)
        LayerRow("Permit boundary", "GeoPackage · 52.8 km²", Sand)
        LayerRow("Veins & trenches", "GeoPackage · 33 segments", Moss)
    }
}

@Composable
private fun LayerRow(name: String, sub: String, color: Color) {
    var on by remember { mutableStateOf(true) }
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
            onCheckedChange = { on = it },
            colors = SwitchDefaults.colors(checkedThumbColor = Ink, checkedTrackColor = Amber)
        )
    }
}

@Composable
private fun ToolsSheet() {
    SheetScaffold(title = "Tools", subtitle = "Analysis tools arrive in M2–M3") {
        ToolRow("Spectral", listOf("Indices", "Band math", "PCA/MNF", "SAM"))
        ToolRow("Terrain", listOf("Hillshade", "Slope", "Aspect", "Profile"))
        ToolRow("Output", listOf("GeoTIFF", "COG", "CSV", "Report"))
    }
}

@Composable
private fun ToolRow(group: String, tools: List<String>) {
    Text(
        group.uppercase(),
        color = SandDim,
        fontSize = 11.sp,
        fontWeight = FontWeight.SemiBold,
        modifier = Modifier.padding(top = 12.dp, bottom = 6.dp)
    )
    Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
        tools.forEach { tool ->
            Surface(
                modifier = Modifier.weight(1f),
                color = Ink3,
                shape = RoundedCornerShape(12.dp)
            ) {
                Text(
                    tool,
                    color = Sand,
                    fontSize = 12.sp,
                    textAlign = TextAlign.Center,
                    modifier = Modifier.fillMaxWidth().padding(vertical = 11.dp, horizontal = 2.dp)
                )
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
