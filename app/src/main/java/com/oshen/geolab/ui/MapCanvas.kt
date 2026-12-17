package com.oshen.geolab.ui

import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.PathEffect
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.unit.dp
import com.oshen.geolab.ui.theme.Amber
import com.oshen.geolab.ui.theme.Clay
import com.oshen.geolab.ui.theme.Ink2
import com.oshen.geolab.ui.theme.Line
import com.oshen.geolab.ui.theme.Moss
import com.oshen.geolab.ui.theme.Sand

/**
 * M0 placeholder map: graticule + demo permit polygon and veins.
 * Replaced by MapLibre Native in M1.
 */
@Composable
fun MapCanvas(modifier: Modifier = Modifier) {
    Canvas(modifier.background(Ink2)) {
        val grid = 44.dp.toPx()
        var x = 0f
        while (x < size.width) {
            drawLine(Line.copy(alpha = 0.30f), Offset(x, 0f), Offset(x, size.height), 1f)
            x += grid
        }
        var y = 0f
        while (y < size.height) {
            drawLine(Line.copy(alpha = 0.30f), Offset(0f, y), Offset(size.width, y), 1f)
            y += grid
        }

        // permit boundary (demo)
        val permit = Path().apply {
            moveTo(size.width * 0.16f, size.height * 0.26f)
            lineTo(size.width * 0.74f, size.height * 0.18f)
            lineTo(size.width * 0.88f, size.height * 0.54f)
            lineTo(size.width * 0.56f, size.height * 0.80f)
            lineTo(size.width * 0.14f, size.height * 0.62f)
            close()
        }
        drawPath(permit, Amber.copy(alpha = 0.08f))
        drawPath(
            permit,
            Amber.copy(alpha = 0.70f),
            style = Stroke(
                width = 2.dp.toPx(),
                pathEffect = PathEffect.dashPathEffect(floatArrayOf(16f, 10f))
            )
        )

        // veins (demo)
        drawLine(
            Amber,
            Offset(size.width * 0.28f, size.height * 0.68f),
            Offset(size.width * 0.42f, size.height * 0.36f),
            4.dp.toPx(),
            cap = StrokeCap.Round
        )
        drawLine(
            Clay,
            Offset(size.width * 0.52f, size.height * 0.74f),
            Offset(size.width * 0.64f, size.height * 0.44f),
            3.dp.toPx(),
            cap = StrokeCap.Round
        )
        drawLine(
            Moss,
            Offset(size.width * 0.70f, size.height * 0.50f),
            Offset(size.width * 0.80f, size.height * 0.32f),
            2.5.dp.toPx(),
            cap = StrokeCap.Round
        )

        // K2 / K3 clusters (demo)
        drawCircle(Amber, 7.dp.toPx(), Offset(size.width * 0.42f, size.height * 0.39f))
        drawCircle(Sand, 4.dp.toPx(), Offset(size.width * 0.42f, size.height * 0.39f))
        drawCircle(Amber, 6.dp.toPx(), Offset(size.width * 0.29f, size.height * 0.67f))
        drawCircle(Sand, 3.5.dp.toPx(), Offset(size.width * 0.29f, size.height * 0.67f))
    }
}
