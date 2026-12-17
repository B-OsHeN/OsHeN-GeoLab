package com.oshen.geolab.ui

import android.content.Context
import android.database.sqlite.SQLiteDatabase
import android.net.Uri
import java.io.BufferedOutputStream
import java.io.BufferedReader
import java.io.File
import java.io.InputStreamReader
import java.net.InetAddress
import java.net.ServerSocket
import java.net.Socket

/**
 * Minimal localhost tile server for offline MBTiles raster basemaps.
 * Serves /t/{z}/{x}/{y} from the `tiles` table (TMS row flip handled here) so MapLibre
 * can draw an offline basemap without any network access beyond 127.0.0.1.
 */
class MbtilesServer {
    private var db: SQLiteDatabase? = null
    private var server: ServerSocket? = null
    private var thread: Thread? = null
    var port: Int = 0
        private set
    var info: String = ""
        private set

    /** Copies the SAF document to cache and starts serving. Returns true on success. */
    fun start(context: Context, uri: Uri): Boolean {
        stop()
        return try {
            val f = File(context.cacheDir, "basemap.mbtiles")
            context.contentResolver.openInputStream(uri)?.use { input ->
                f.outputStream().use { out -> input.copyTo(out) }
            } ?: return false
            val d = SQLiteDatabase.openDatabase(f.absolutePath, null, SQLiteDatabase.OPEN_READONLY)
            val name = meta(d, "name") ?: "Offline MBTiles basemap"
            val minz = meta(d, "minzoom") ?: "?"
            val maxz = meta(d, "maxzoom") ?: "?"
            // validate tiles table
            d.rawQuery("SELECT 1 FROM tiles LIMIT 1", null).use { c -> c.moveToFirst() }
            val ss = ServerSocket(0, 32, InetAddress.getByName("127.0.0.1"))
            db = d
            server = ss
            port = ss.localPort
            info = "$name · zoom $minz–$maxz · ${meta(d, "format") ?: "png"} tiles"
            thread = Thread {
                while (!ss.isClosed) {
                    try {
                        val client = ss.accept()
                        client.use { handle(it) }
                    } catch (_: Exception) {
                        if (ss.isClosed) break
                    }
                }
            }.apply {
                isDaemon = true
                start()
            }
            true
        } catch (t: Throwable) {
            info = t.message ?: t.javaClass.simpleName
            stop()
            false
        }
    }

    fun stop() {
        try { server?.close() } catch (_: Exception) {}
        server = null
        thread = null
        try { db?.close() } catch (_: Exception) {}
        db = null
        port = 0
    }

    private fun meta(d: SQLiteDatabase, key: String): String? {
        return try {
            d.rawQuery("SELECT value FROM metadata WHERE name=?", arrayOf(key)).use { c ->
                if (c.moveToFirst()) c.getString(0) else null
            }
        } catch (_: Exception) {
            null
        }
    }

    private fun handle(socket: Socket) {
        socket.soTimeout = 5000
        val reader = BufferedReader(InputStreamReader(socket.getInputStream()))
        val requestLine = reader.readLine() ?: return
        // drain headers
        while (true) {
            val line = reader.readLine() ?: break
            if (line.isEmpty()) break
        }
        val out = BufferedOutputStream(socket.getOutputStream())
        val parts = requestLine.split(" ")
        val path = parts.getOrNull(1) ?: ""
        val m = Regex("^/t/(\\d+)/(\\d+)/(\\d+)(?:\\.[a-zA-Z]+)?$").find(path)
        val d = db
        if (m == null || d == null) {
            out.write("HTTP/1.1 404 Not Found\r\nContent-Length: 0\r\nConnection: close\r\n\r\n".toByteArray())
            out.flush()
            return
        }
        val z = m.groupValues[1].toInt()
        val x = m.groupValues[2].toInt()
        val y = m.groupValues[3].toInt()
        val tmsRow = (1 shl z) - 1 - y
        val bytes: ByteArray? = try {
            d.rawQuery(
                "SELECT tile_data FROM tiles WHERE zoom_level=? AND tile_column=? AND tile_row=? LIMIT 1",
                arrayOf(z.toString(), x.toString(), tmsRow.toString())
            ).use { c ->
                if (c.moveToFirst()) c.getBlob(0) else null
            }
        } catch (_: Exception) {
            null
        }
        if (bytes == null || bytes.isEmpty()) {
            out.write("HTTP/1.1 404 Not Found\r\nContent-Length: 0\r\nConnection: close\r\n\r\n".toByteArray())
        } else {
            val head = "HTTP/1.1 200 OK\r\nContent-Type: image/png\r\nContent-Length: ${bytes.size}\r\nCache-Control: max-age=3600\r\nConnection: close\r\n\r\n"
            out.write(head.toByteArray())
            out.write(bytes)
        }
        out.flush()
    }
}
