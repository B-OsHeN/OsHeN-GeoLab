package com.oshen.geolab

import android.content.Intent
import android.os.Bundle
import androidx.activity.ComponentActivity
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import com.oshen.geolab.ui.GeoLabApp
import com.oshen.geolab.ui.theme.GeoLabTheme
import org.maplibre.android.MapLibre

class MainActivity : ComponentActivity() {
    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        MapLibre.getInstance(this)
        IntentIntake.handle(this, intent)
        enableEdgeToEdge()
        setContent {
            GeoLabTheme {
                GeoLabApp()
            }
        }
    }

    override fun onNewIntent(intent: Intent) {
        super.onNewIntent(intent)
        setIntent(intent)
        IntentIntake.handle(this, intent)
    }
}
