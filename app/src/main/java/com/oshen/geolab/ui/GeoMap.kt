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
 * assets (no tile server, no glyphs).
 */
@Composable
fun GeoMap(
    styleJson: String,
    modifier: Modifier = Modifier,
    onReady: (MapLibreMap) -> Unit = {},
    onTap: (lat: Double, lon: Double, feature: String?) -> Unit = { _, _, _ -> }
) {
    val context = LocalContext.current
    val mapView = remember { MapView(context) }
    val currentOnReady = rememberUpdatedState(onReady)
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
                }
                map.moveCamera(
                    CameraUpdateFactory.newCameraPosition(
                        CameraPosition.Builder()
                            .target(LatLng(30.703, -5.193))
                            .zoom(11.5)
                            .build()
                    )
                )
                map.addOnMapClickListener { latLng ->
                    val feature = try {
                        val point = map.projection.toScreenLocation(latLng)
                        map.queryRenderedFeatures(point, "clusters_circle")
                            .firstOrNull()
                            ?.getStringProperty("name")
                    } catch (_: Exception) {
                        null
                    }
                    currentOnTap.value(latLng.latitude, latLng.longitude, feature)
                    true
                }
            }
            mapView
        }
    )
}
