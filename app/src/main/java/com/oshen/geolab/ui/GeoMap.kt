package com.oshen.geolab.ui

import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.viewinterop.AndroidView
import org.maplibre.android.camera.CameraPosition
import org.maplibre.android.camera.CameraUpdateFactory
import org.maplibre.android.geometry.LatLng
import org.maplibre.android.maps.MapLibreMap
import org.maplibre.android.maps.MapView
import org.maplibre.android.maps.Style

/**
 * MapLibre Native map hosted in Compose. Fully offline: the style JSON comes from
 * assets (empty obsidian canvas, no tile server, no glyphs). Any global location:
 * opened rasters/vectors are projected to WGS84 and drawn as overlays.
 */
@Composable
fun GeoMap(
    styleJson: String,
    modifier: Modifier = Modifier,
    onReady: (MapLibreMap) -> Unit = {},
    onCamera: (lat: Double, lon: Double, zoom: Double) -> Unit = { _, _, _ -> },
    onTap: (lat: Double, lon: Double) -> Unit = { _, _ -> }
) {
    val context = LocalContext.current
    val mapView = remember { MapView(context) }
    val currentOnReady = rememberUpdatedState(onReady)
    val currentOnCamera = rememberUpdatedState(onCamera)
    val currentOnTap = rememberUpdatedState(onTap)

    DisposableEffect(Unit) {
        mapView.onCreate(null)
        mapView.onStart()
        mapView.onResume()
        onDispose {
            mapView.onPause()
            mapView.onStop()
            mapView.onDestroy()
        }
    }

    AndroidView(
        modifier = modifier,
        factory = {
            mapView.getMapAsync { map ->
                map.setStyle(Style.Builder().fromJson(styleJson)) {
                    currentOnReady.value(map)
                    val pos = map.cameraPosition
                    pos.target?.let { currentOnCamera.value(it.latitude, it.longitude, pos.zoom) }
                }
                map.moveCamera(
                    CameraUpdateFactory.newCameraPosition(
                        CameraPosition.Builder()
                            .target(LatLng(20.0, 0.0))
                            .zoom(1.4)
                            .build()
                    )
                )
                map.addOnCameraIdleListener {
                    val pos = map.cameraPosition
                    pos.target?.let { currentOnCamera.value(it.latitude, it.longitude, pos.zoom) }
                }
                map.addOnMapClickListener { latLng ->
                    currentOnTap.value(latLng.latitude, latLng.longitude)
                    true
                }
            }
            mapView
        }
    )
}
