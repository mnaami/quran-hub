package com.quranhub.app.data

import android.content.Context
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.core.content.edit
import androidx.work.NetworkType

/** Settings › Downloads › "Download over Wi-Fi only" (on by default). Same as iOS DownloadSettings. */
object DownloadSettings {
    private const val KEY = "wifiOnly"
    var wifiOnly by mutableStateOf(true); private set
    private var loaded = false

    fun load(context: Context) {
        if (loaded) return
        loaded = true
        wifiOnly = context.applicationContext.getSharedPreferences("downloads", Context.MODE_PRIVATE).getBoolean(KEY, true)
    }

    fun change(context: Context, value: Boolean) {
        load(context)
        wifiOnly = value
        context.applicationContext.getSharedPreferences("downloads", Context.MODE_PRIVATE).edit { putBoolean(KEY, value) }
    }

    /** The network a bulk download may use. */
    fun networkType(context: Context): NetworkType {
        load(context)
        return if (wifiOnly) NetworkType.UNMETERED else NetworkType.CONNECTED
    }
}
