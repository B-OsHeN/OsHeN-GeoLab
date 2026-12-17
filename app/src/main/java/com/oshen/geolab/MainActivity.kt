package com.oshen.geolab

import android.os.Bundle
import androidx.activity.ComponentActivity
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import com.oshen.geolab.ui.GeoLabApp
import com.oshen.geolab.ui.theme.GeoLabTheme

class MainActivity : ComponentActivity() {
    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        enableEdgeToEdge()
        setContent {
            GeoLabTheme {
                GeoLabApp()
            }
        }
    }
}
