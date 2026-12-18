package com.oshen.geolab.track

import android.app.Notification
import android.app.NotificationChannel
import android.app.NotificationManager
import android.app.PendingIntent
import android.app.Service
import android.content.Context
import android.content.Intent
import android.content.pm.ServiceInfo
import android.location.Location
import android.location.LocationListener
import android.location.LocationManager
import android.os.Build
import android.os.Bundle
import android.os.Handler
import android.os.IBinder
import android.os.Looper
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateListOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import com.oshen.geolab.MainActivity
import java.util.Locale
import kotlin.math.asin
import kotlin.math.cos
import kotlin.math.sin
import kotlin.math.sqrt

data class TrackPt(
    val lat: Double,
    val lon: Double,
    val ele: Double,
    val timeMs: Long,
    val speed: Double
)

/**
 * In-process state of the GPS track recorder. Compose observes these snapshot states
 * directly, so the UI stays in sync with the foreground service.
 */
object TrackState {
    var active by mutableStateOf(false)
    var paused by mutableStateOf(false)
    var startedAt by mutableStateOf(0L)
    var activeMs by mutableStateOf(0L)
    var activeSince by mutableStateOf(0L)
    var clockMs by mutableStateOf(0L)
    var distanceM by mutableStateOf(0.0)
    var speedMps by mutableStateOf(0.0)
    var elevation by mutableStateOf(Double.NaN)
    var ascentM by mutableStateOf(0.0)
    var accuracy by mutableStateOf(Double.NaN)
    var fixCount by mutableStateOf(0)
    var version by mutableStateOf(0)
    val segments = mutableStateListOf<MutableList<TrackPt>>()

    /** Moving time excluding pauses. */
    fun elapsedMs(now: Long = System.currentTimeMillis()): Long =
        activeMs + if (active && !paused && activeSince > 0L) (now - activeSince).coerceAtLeast(0L) else 0L

    fun flatPoints(): List<Pair<Double, Double>> =
        segments.flatMap { seg -> seg.map { it.lat to it.lon } }

    fun segmentLists(): List<List<Pair<Double, Double>>> =
        segments.map { seg -> seg.map { it.lat to it.lon } }

    fun reset() {
        paused = false
        startedAt = System.currentTimeMillis()
        clockMs = startedAt
        activeMs = 0L
        activeSince = startedAt
        distanceM = 0.0
        speedMps = 0.0
        elevation = Double.NaN
        ascentM = 0.0
        accuracy = Double.NaN
        fixCount = 0
        segments.clear()
        active = true
        version++
    }

    fun newSegment() {
        segments.add(mutableListOf())
        version++
    }

    fun pause() {
        if (!active || paused) return
        val now = System.currentTimeMillis()
        if (activeSince > 0L) activeMs += (now - activeSince).coerceAtLeast(0L)
        activeSince = 0L
        paused = true
        speedMps = 0.0
        version++
    }

    fun resume() {
        if (!active || !paused) return
        paused = false
        activeSince = System.currentTimeMillis()
        segments.add(mutableListOf())
        version++
    }

    /** Drop the recorded segments and live stats (used when another project/track is loaded). */
    fun clear() {
        segments.clear()
        distanceM = 0.0
        speedMps = 0.0
        elevation = Double.NaN
        ascentM = 0.0
        accuracy = Double.NaN
        fixCount = 0
        if (!active) {
            activeMs = 0L
            clockMs = 0L
            startedAt = 0L
        }
        version++
    }

    fun finish() {
        if (active && !paused && activeSince > 0L) {
            activeMs += (System.currentTimeMillis() - activeSince).coerceAtLeast(0L)
        }
        activeSince = 0L
        paused = false
        active = false
        version++
    }

    fun addFix(lat: Double, lon: Double, ele: Double, timeMs: Long, speedIn: Double, acc: Double) {
        if (!active || paused) return
        if (acc.isFinite() && acc > 60.0) return // reject coarse cell-tower fixes
        if (segments.isEmpty()) segments.add(mutableListOf())
        if (segments.last().isEmpty() && segments.size > 1 && segments.dropLast(1).all { it.isEmpty() }) {
            // nothing to do; keeps empty segment harmless
        }
        val prev = segments.last().lastOrNull()
        var dist = 0.0
        if (prev != null) {
            dist = haversineMeters(prev.lat, prev.lon, lat, lon)
            if (dist < 0.5) return
            if (dist > 800.0) {
                // implausible jump: start a new segment instead of drawing a long straight line
                segments.add(mutableListOf())
            } else {
                distanceM += dist
            }
        }
        val target = segments.last()
        if (ele.isFinite() && TrackState.elevation.isFinite()) {
            val d = ele - TrackState.elevation
            if (d > 0.5) ascentM += d
        }
        if (ele.isFinite()) elevation = ele
        val spd = if (speedIn.isFinite() && speedIn >= 0.0) speedIn
        else if (prev != null && timeMs > prev.timeMs) dist / ((timeMs - prev.timeMs) / 1000.0) else 0.0
        speedMps = spd
        if (acc.isFinite() && acc >= 0.0) accuracy = acc
        target.add(TrackPt(lat, lon, ele, timeMs, spd))
        fixCount++
        version++
    }
}

private fun haversineMeters(lat1: Double, lon1: Double, lat2: Double, lon2: Double): Double {
    val r = 6371008.8
    val p1 = Math.toRadians(lat1)
    val p2 = Math.toRadians(lat2)
    val dLat = p2 - p1
    val dLon = Math.toRadians(lon2 - lon1)
    val h = sin(dLat / 2) * sin(dLat / 2) + cos(p1) * cos(p2) * sin(dLon / 2) * sin(dLon / 2)
    return 2 * r * asin(sqrt(h.coerceIn(0.0, 1.0)))
}

/**
 * Foreground service (type location) that records the GPS track even when the app is
 * in the background. Pause/resume splits the track into segments.
 */
class TrackService : Service() {
    companion object {
        const val ACTION_START = "com.oshen.geolab.track.START"
        const val ACTION_PAUSE = "com.oshen.geolab.track.PAUSE"
        const val ACTION_RESUME = "com.oshen.geolab.track.RESUME"
        const val ACTION_STOP = "com.oshen.geolab.track.STOP"
        private const val CHANNEL_ID = "track_recording"
        private const val NOTIF_ID = 4201

        fun send(context: Context, action: String) {
            try {
                val i = Intent(context, TrackService::class.java).setAction(action)
                if (action == ACTION_START) context.startForegroundService(i) else context.startService(i)
            } catch (_: Throwable) {
            }
        }
    }

    private val handler = Handler(Looper.getMainLooper())
    private var tickCount = 0
    private var listening = false

    private val listener = object : LocationListener {
        override fun onLocationChanged(location: Location) {
            TrackState.addFix(
                lat = location.latitude,
                lon = location.longitude,
                ele = if (location.hasAltitude()) location.altitude else Double.NaN,
                timeMs = if (location.time > 0) location.time else System.currentTimeMillis(),
                speedIn = if (location.hasSpeed()) location.speed.toDouble() else Double.NaN,
                acc = if (location.hasAccuracy()) location.accuracy.toDouble() else Double.NaN
            )
        }

        override fun onStatusChanged(provider: String?, status: Int, extras: Bundle?) {}
        override fun onProviderEnabled(provider: String) {}
        override fun onProviderDisabled(provider: String) {}
    }

    private val ticker = object : Runnable {
        override fun run() {
            if (!TrackState.active) return
            TrackState.clockMs = System.currentTimeMillis()
            tickCount++
            if (tickCount % 2 == 0) updateNotification()
            handler.postDelayed(this, 1000L)
        }
    }

    override fun onBind(intent: Intent?): IBinder? = null

    override fun onStartCommand(intent: Intent?, flags: Int, startId: Int): Int {
        when (intent?.action ?: ACTION_START) {
            ACTION_START -> {
                createChannel()
                TrackState.reset()
                TrackState.newSegment()
                startForegroundCompat()
                startLocation()
                handler.removeCallbacks(ticker)
                handler.post(ticker)
            }
            ACTION_PAUSE -> {
                if (TrackState.active) {
                    TrackState.pause()
                    updateNotification()
                }
            }
            ACTION_RESUME -> {
                if (TrackState.active) {
                    TrackState.resume()
                    ensureLocation()
                    updateNotification()
                }
            }
            ACTION_STOP -> {
                if (TrackState.active) TrackState.finish()
                stopLocation()
                handler.removeCallbacks(ticker)
                try {
                    stopForeground(true)
                } catch (_: Throwable) {
                }
                stopSelf()
            }
        }
        return START_NOT_STICKY
    }

    override fun onDestroy() {
        stopLocation()
        handler.removeCallbacks(ticker)
        super.onDestroy()
    }

    private fun createChannel() {
        try {
            val nm = getSystemService(Context.NOTIFICATION_SERVICE) as NotificationManager
            if (nm.getNotificationChannel(CHANNEL_ID) == null) {
                val ch = NotificationChannel(CHANNEL_ID, "Track recording", NotificationManager.IMPORTANCE_LOW).apply {
                    description = "GPS track recorder status"
                    setShowBadge(false)
                }
                nm.createNotificationChannel(ch)
            }
        } catch (_: Throwable) {
        }
    }

    private fun startForegroundCompat() {
        val notif = buildNotification()
        try {
            if (Build.VERSION.SDK_INT >= 29) {
                startForeground(NOTIF_ID, notif, ServiceInfo.FOREGROUND_SERVICE_TYPE_LOCATION)
            } else {
                startForeground(NOTIF_ID, notif)
            }
        } catch (_: Throwable) {
            try {
                startForeground(NOTIF_ID, notif)
            } catch (_: Throwable) {
            }
        }
    }

    private fun ensureLocation() {
        if (!listening) startLocation()
    }

    private fun startLocation() {
        val lm = getSystemService(Context.LOCATION_SERVICE) as LocationManager
        listening = true
        try {
            lm.requestLocationUpdates(LocationManager.GPS_PROVIDER, 2000L, 2f, listener, Looper.getMainLooper())
        } catch (_: Throwable) {
        }
        try {
            lm.requestLocationUpdates(LocationManager.NETWORK_PROVIDER, 5000L, 10f, listener, Looper.getMainLooper())
        } catch (_: Throwable) {
        }
    }

    private fun stopLocation() {
        if (!listening) return
        listening = false
        try {
            val lm = getSystemService(Context.LOCATION_SERVICE) as LocationManager
            lm.removeUpdates(listener)
        } catch (_: Throwable) {
        }
    }

    private fun updateNotification() {
        try {
            val nm = getSystemService(Context.NOTIFICATION_SERVICE) as NotificationManager
            nm.notify(NOTIF_ID, buildNotification())
        } catch (_: Throwable) {
        }
    }

    private fun buildNotification(): Notification {
        val now = System.currentTimeMillis()
        val el = TrackState.elapsedMs(now)
        val dist = TrackState.distanceM
        val spd = TrackState.speedMps
        val h = el / 3600000
        val m = (el / 60000) % 60
        val s = (el / 1000) % 60
        val title = if (TrackState.paused) "Track paused" else "Recording track"
        val text = String.format(
            Locale.US, "%02d:%02d:%02d · %s · %s · %d pts · seg %d",
            h, m, s,
            if (dist >= 1000.0) String.format(Locale.US, "%.2f km", dist / 1000.0) else String.format(Locale.US, "%.0f m", dist),
            String.format(Locale.US, "%.1f km/h", spd * 3.6),
            TrackState.fixCount,
            TrackState.segments.size.coerceAtLeast(1)
        )
        val open = PendingIntent.getActivity(
            this, 1,
            Intent(this, MainActivity::class.java).apply {
                flags = Intent.FLAG_ACTIVITY_SINGLE_TOP or Intent.FLAG_ACTIVITY_CLEAR_TOP
            },
            PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE
        )
        val toggleAction = if (TrackState.paused) ACTION_RESUME else ACTION_PAUSE
        val toggleLabel = if (TrackState.paused) "Resume" else "Pause"
        val togglePi = PendingIntent.getService(
            this, 2,
            Intent(this, TrackService::class.java).setAction(toggleAction),
            PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE
        )
        val stopPi = PendingIntent.getService(
            this, 3,
            Intent(this, TrackService::class.java).setAction(ACTION_STOP),
            PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE
        )
        @Suppress("DEPRECATION")
        val pauseIcon = if (TrackState.paused) android.R.drawable.ic_media_play else android.R.drawable.ic_media_pause
        return Notification.Builder(this, CHANNEL_ID)
            .setContentTitle(title)
            .setContentText(text)
            .setSmallIcon(android.R.drawable.ic_menu_mylocation)
            .setOngoing(true)
            .setOnlyAlertOnce(true)
            .setContentIntent(open)
            .addAction(Notification.Action.Builder(pauseIcon, toggleLabel, togglePi).build())
            .addAction(Notification.Action.Builder(android.R.drawable.ic_menu_close_clear_cancel, "Stop", stopPi).build())
            .build()
    }
}
