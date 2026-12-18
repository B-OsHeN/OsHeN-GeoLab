package com.oshen.geolab

import android.content.Context
import android.content.Intent
import android.net.Uri
import android.provider.OpenableColumns
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue

/** A location or file handed to GeoLab from another app (ACTION_VIEW / ACTION_SEND). */
data class SharedPayload(
    val kind: String, // "geo", "text", "file"
    val text: String = "",
    val uri: Uri? = null,
    val mime: String = "",
    val name: String = ""
)

object IncomingIntent {
    var pending by mutableStateOf<SharedPayload?>(null)
}

object IntentIntake {
    @Suppress("DEPRECATION")
    fun handle(context: Context, intent: Intent?): Boolean {
        if (intent == null) return false
        val payload: SharedPayload = when (intent.action) {
            Intent.ACTION_VIEW -> {
                val data = intent.data ?: return false
                val scheme = data.scheme?.lowercase() ?: ""
                if (scheme == "geo") {
                    SharedPayload("geo", text = data.schemeSpecificPart ?: data.toString())
                } else {
                    SharedPayload("file", uri = data, mime = intent.type ?: "", name = displayName(context, data))
                }
            }
            Intent.ACTION_SEND -> {
                val text = intent.getStringExtra(Intent.EXTRA_TEXT) ?: ""
                val stream = try {
                    intent.getParcelableExtra<Uri>(Intent.EXTRA_STREAM)
                } catch (_: Throwable) {
                    null
                }
                when {
                    stream != null -> SharedPayload(
                        "file",
                        text = text,
                        uri = stream,
                        mime = intent.type ?: "",
                        name = displayName(context, stream)
                    )
                    text.isNotBlank() -> SharedPayload("text", text = text)
                    else -> return false
                }
            }
            else -> return false
        }
        IncomingIntent.pending = payload
        return true
    }

    private fun displayName(context: Context, uri: Uri): String {
        var name = uri.lastPathSegment ?: "shared_file"
        try {
            context.contentResolver.query(uri, null, null, null, null)?.use { c ->
                if (c.moveToFirst()) {
                    val idx = c.getColumnIndex(OpenableColumns.DISPLAY_NAME)
                    if (idx >= 0) name = c.getString(idx) ?: name
                }
            }
        } catch (_: Exception) {
        }
        return name
    }
}
