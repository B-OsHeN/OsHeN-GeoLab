package com.oshen.geolab.agent

/** Result of understanding one natural-language request. */
data class AgentPlan(val tool: String, val argument: String? = null, val explanation: String)

/**
 * Deterministic offline intent parser / tool router for OsHeN GeoLab.
 * It maps natural-language requests to the same tool functions the UI buttons call,
 * so it works with zero model download and zero network. A local LLM (M5b) can sit
 * on top later to produce plans for the same registry.
 */
object GeoAgent {
    private val exprRegex = Regex("""[Bb]\d+""")

    private fun findFormula(text: String): String? {
        // Look for a token that looks like band math: B5/B6, (B8-B4)/(B8+B4), sqrt(B4^2+B5^2)
        val candidates = Regex("""[A-Za-z0-9_+\-*/^().]+""").findAll(text).map { it.value }
        for (c in candidates) {
            if (exprRegex.containsMatchIn(c) && c.any { it == '+' || it == '-' || it == '*' || it == '/' || it == '^' }) {
                // strip surrounding punctuation balance roughly
                val trimmed = c.trim('.', ',', ';', '?', '!')
                if (exprRegex.containsMatchIn(trimmed)) return trimmed
            }
        }
        return null
    }

    private fun sensorIn(text: String): String = when {
        text.contains("landsat") -> "landsat"
        text.contains("sentinel") || text.contains("s2") -> "sentinel"
        else -> "aster"
    }

    fun plan(raw: String, hasRaster: Boolean): AgentPlan {
        val text = raw.trim()
        val t = text.lowercase()
        if (t.isEmpty()) return AgentPlan("help", explanation = "Type a request or tap help.")

        // explicit custom band formula has priority
        val formula = findFormula(text)
        if (formula != null) {
            return AgentPlan(
                if (hasRaster) "analyze" else "need_raster",
                argument = formula,
                explanation = "Band math: recognise expression $formula → evaluate per pixel on the open raster (preview on map)."
            )
        }

        return when {
            t.contains("ndvi") -> rasterPlan(hasRaster, "analyze", "(B4-B3)/(B4+B3)", "NDVI = (B4-B3)/(B4+B3)")
            t.contains("ndwi") -> rasterPlan(hasRaster, "analyze", "(B3-B5)/(B3+B5)", "NDWI = (B3-B5)/(B3+B5)")
            t.contains("al-oh") || t.contains("aloh") || t.contains("al oh") || t.contains("alunite") && t.contains("ratio") ->
                rasterPlan(hasRaster, "analyze", "B5/B6", "Al-OH band ratio B5/B6")
            t.contains("kaolinite") -> rasterPlan(hasRaster, "analyze", "B7/B6", "Kaolinite band ratio B7/B6")
            t.contains("ferrous") -> rasterPlan(hasRaster, "analyze", "B5/B4", "Ferrous iron band ratio B5/B4")
            t.contains("iron oxide") || t.contains("iron-ox") -> rasterPlan(hasRaster, "analyze", "B2/B1", "Iron oxide band ratio B2/B1")
            t.contains("hillshade") || t.contains("shaded relief") -> rasterPlan(hasRaster, "analyze", "hillshade", "Hillshade (315°, 45°) on band 1 as DEM")
            t.contains("slope") -> rasterPlan(hasRaster, "analyze", "slope", "Slope in degrees on band 1 as DEM")
            t.contains("pca") || t.contains("principal component") -> rasterPlan(hasRaster, "pca", null, "PCA composite PC1→R, PC2→G, PC3→B")
            t.contains("continuum") || t.contains("absorption feature") -> rasterPlan(hasRaster, "continuum", sensorIn(t), "Continuum-removed scene spectrum (${sensorIn(t)})")
            t.contains("sam") || t.contains("spectral match") || t.contains("match") && (t.contains("library") || t.contains("mineral") || t.contains("usgs") || t.contains("ecostress")) || t.contains("identify mineral") ->
                rasterPlan(hasRaster, "sam", sensorIn(t), "SAM match of the scene mean spectrum against USGS v7 + ECOSTRESS (${sensorIn(t)})")
            t.contains("geotiff") || (t.contains("export") && (t.contains("tif") || t.contains("raster") || t.contains("result"))) ->
                rasterPlan(hasRaster, "export", null, "Export full-resolution GeoTIFF to Download/OsHeN-GeoLab")
            t.contains("report") || t.contains("pdf") -> AgentPlan("report", explanation = "Render the map + layers + field summary to PDF and PNG.")
            t.contains("dxf") || t.contains("cad") || t.contains("autocad") -> AgentPlan("dxf", explanation = "Export vectors and field data to DXF.")
            t.contains("waypoint") && (t.contains("csv") || t.contains("export")) -> AgentPlan("export_waypoints", explanation = "Export waypoints CSV.")
            t.contains("track") && (t.contains("csv") || t.contains("export")) -> AgentPlan("export_track", explanation = "Export track CSV.")
            t.contains("waypoint") || t.contains("capture") || t.contains("gps point") -> AgentPlan("waypoint", explanation = "Capture a GPS waypoint at the current position.")
            t.contains("track") || t.contains("record") -> AgentPlan("track", explanation = "Start/stop GPS track recording.")
            t.contains("measure") || t.contains("distance") || t.contains("area") -> AgentPlan("measure", explanation = "Toggle measure mode — tap the map to add points; distance/area shown live.")
            t.contains("open") || t.contains("load") || t.contains("import") -> AgentPlan("open", explanation = "Open the file picker (GeoTIFF/COG, GeoPackage, GeoJSON, KML, MBTiles…).")
            t.contains("help") || t == "?" || t.contains("what can you") -> AgentPlan("help", explanation = helpText())
            else -> AgentPlan("unknown", explanation = "I did not recognise a tool in that request yet. Try: NDVI, Al-OH ratio, hillshade, slope, SAM match with landsat, PCA, continuum removal, waypoint, track, measure, export GeoTIFF, report, DXF, help.")
        }
    }

    private fun rasterPlan(hasRaster: Boolean, tool: String, arg: String?, explanation: String): AgentPlan =
        if (hasRaster) AgentPlan(tool, arg, explanation)
        else AgentPlan("need_raster", argument = arg, explanation = "That tool needs an open raster. Open a GeoTIFF/COG first, then ask again. ($explanation)")

    fun helpText(): String = listOf(
        "I am the on-device GeoLab agent (offline, deterministic). I call the same tools as the buttons:",
        "• Band math: \"compute NDVI\", \"Al-OH ratio\", or a formula like (B8-B4)/(B8+B4)",
        "• Terrain: hillshade, slope (band 1 = DEM)",
        "• Spectral: SAM match scene in USGS/ECOSTRESS (ASTER, Landsat, Sentinel-2), continuum removal, PCA composite",
        "• Export: GeoTIFF, DXF, waypoints/track CSV, map report PDF+PNG",
        "• Field: capture waypoint, record track, measure distance/area",
        "• Open files: GeoTIFF/COG, vectors, MBTiles basemap"
    ).joinToString("\n")
}
