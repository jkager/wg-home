package io.github.jkager.wghome

import android.app.Application
import android.net.ConnectivityManager
import android.net.Network

class WGHome : Application() {
    override fun onCreate() {
        super.onCreate()
        getSystemService(ConnectivityManager::class.java)!!.registerDefaultNetworkCallback(DefaultNetwork)
    }
}

// API 37 can return null from activeNetwork even while delivering a default
// network to this app. Keep only the handle and read fresh details per event.
private object DefaultNetwork : ConnectivityManager.NetworkCallback() {
    @Volatile var current: Network? = null
        private set

    override fun onAvailable(network: Network) {
        current = network
    }

    override fun onLost(network: Network) {
        if (network == current) current = null
    }
}

val ConnectivityManager.defaultNetwork get() = activeNetwork ?: DefaultNetwork.current
