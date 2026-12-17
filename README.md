# OsHeN GeoLab

Native Android GIS + remote-sensing app: QGIS-class viewer and raster analysis,
ENVI-style spectral tools, field/work tools and an on-device AI agent.
Own branding, English UI, fully offline. Global: works with any location, projection or sensor — not tied to any study area.

**Status:** M5 — offline global map (any place on Earth, empty start — no demo data), GDAL 3.12 native vector/raster loading from any CRS, band-ratio presets + custom band math for any sensor, hillshade/slope, preview overlay, full-resolution GeoTIFF export, Rust spectral core (SAM, continuum removal, PCA) with bundled USGS v7 + ECOSTRESS spectral library SQLite (2494 spectra), sensor-aware SAM scene matching (ASTER / Landsat 8-9 / Sentinel-2), continuum-removal spectrum plot and PCA composite (PC1/2/3) map preview, plus field tools: GPS waypoints, GPS track recording, on-map distance/area measurement, CSV + DXF export to Download/OsHeN-GeoLab, and offline MBTiles raster basemaps served from localhost, map reports (PDF + PNG snapshot), and an offline on-device AI tool agent that understands natural-language requests (band math, indices, SAM, PCA, continuum removal, field tools, exports) and drives the same tools as the UI.

## Stack
- Kotlin + Jetpack Compose + Material 3 (dark obsidian/amber theme)
- MapLibre Native Android 11.11.0 (offline style JSON, AndroidView)
- GDAL 3.12 + PROJ + GEOS + SQLite (static, arm64-android)
- Rust core via cargo-ndk + UniFFI (M3)
- USGS Spectral Library v7 + ECOSTRESS (M3)

## Build
CI builds a debug APK on every push to `main`:
**Actions → Build Debug APK → OsHeN-GeoLab-debug-apk**.

Local: `./gradlew assembleDebug` (Android SDK + JDK 17 required).

## Roadmap
M0 shell · M1 map + file loading · M2 raster analysis · M3 spectral core ·
M4 field/work · M5 AI agent · M6 polish.
Full plan: `~/.opencode/plan/geolab-master-plan.md` (local).
