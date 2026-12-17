# OsHeN GeoLab

Native Android GIS + remote-sensing app: QGIS-class viewer and raster analysis,
ENVI-style spectral tools, field/work tools and an on-device AI agent.
Own branding, English UI, fully offline.

**Status:** M2 — MapLibre offline map, GDAL 3.12 native (open raster/vector, draw on map), raster analysis tools: band-math spectral indices (ASTER Al-OH B5/B6, kaolinite B7/B6, ferrous B5/B4, iron oxide B2/B1, NDVI, NDWI) and terrain hillshade/slope, each with min/max/mean stats and obsidian→amber preview on the map.

## Stack
- Kotlin + Jetpack Compose + Material 3 (dark obsidian/amber theme)
- MapLibre Native Android 11.11.0 (offline style JSON, AndroidView)
- GDAL 3.13 + PROJ + GEOS + SpatiaLite (M1)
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
