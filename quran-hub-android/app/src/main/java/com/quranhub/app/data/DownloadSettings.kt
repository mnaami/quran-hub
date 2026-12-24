package com.quranhub.app.data

import android.content.Context
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.core.content.edit
import androidx.work.NetworkType

/**
 * Settings › Downloads › "Download over Wi-Fi only" and Settings › Audio › "Keep played audio"
 * (both on by default). Same as iOS DownloadSettings.
 */
object DownloadSettings {
    private const val KEY = "wifiOnly"
    private const val KEEP_KEY = "keepPlayed"
    var wifiOnly by mutableStateOf(false); private set
    /** A streamed file, once fully fetched, is saved with the downloads. */
    var keepPlayed by mutableStateOf(true); private set
    private var loaded = false

    fun load(context: Context) {
        if (loaded) return
        loaded = true
        val prefs = context.applicationContext.getSharedPreferences("downloads", Context.MODE_PRIVATE)
        wifiOnly = prefs.getBoolean(KEY, false)
        keepPlayed = prefs.getBoolean(KEEP_KEY, true)
    }

    fun changeKeepPlayed(context: Context, value: Boolean) {
        load(context)
        keepPlayed = value
        context.applicationContext.getSharedPreferences("downloads", Context.MODE_PRIVATE).edit { putBoolean(KEEP_KEY, value) }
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
