package com.quranhub.app.audio

import android.content.Context
import android.net.ConnectivityManager
import android.net.Network
import android.net.NetworkCapabilities
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow

/** Whether the phone has a network and whether it is metered. Same as iOS NetworkMonitor. */
object NetworkMonitor {
    var isOnline by mutableStateOf(true); private set
    /** Metered (mobile data, a hotspot): prefer smaller files. */
    var isExpensive by mutableStateOf(false); private set
    private val onlineFlow = MutableStateFlow(true)
    /** [isOnline] for non-Compose code. */
    val online: StateFlow<Boolean> get() = onlineFlow
    private var started = false

    @Synchronized
    fun start(context: Context) {
        if (started) return
        started = true
        val manager = context.applicationContext.getSystemService(ConnectivityManager::class.java)
        update(manager.getNetworkCapabilities(manager.activeNetwork))
        manager.registerDefaultNetworkCallback(object : ConnectivityManager.NetworkCallback() {
            override fun onCapabilitiesChanged(network: Network, capabilities: NetworkCapabilities) = update(capabilities)
            override fun onLost(network: Network) = update(null)
        })
    }

    private fun update(capabilities: NetworkCapabilities?) {
        val online = capabilities?.hasCapability(NetworkCapabilities.NET_CAPABILITY_INTERNET) == true
        isOnline = online
        isExpensive = online && capabilities?.hasCapability(NetworkCapabilities.NET_CAPABILITY_NOT_METERED) != true
        onlineFlow.value = online
    }
}
