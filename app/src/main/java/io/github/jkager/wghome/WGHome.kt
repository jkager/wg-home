package io.github.jkager.wghome

import android.app.Application
import android.net.ConnectivityManager
import android.net.Network
import android.net.NetworkCapabilities
import android.os.Handler

class WGHome : Application() {
    override fun onCreate() {
        super.onCreate()
        getSystemService(ConnectivityManager::class.java)!!.registerDefaultNetworkCallback(DefaultNetwork, Handler(mainLooper))
    }
}

// API 37 can return null from activeNetwork even while delivering a default
// network to this app. Keep its handle for diagnostics and its transports for Home.
internal object DefaultNetwork : ConnectivityManager.NetworkCallback() {
    @Volatile var current: Network? = null
        private set

    val listeners = mutableSetOf<() -> Unit>()
    var vpn: Boolean? = null
        private set
    var cellular = false
        private set

    override fun onAvailable(network: Network) {
        current = network
    }

    override fun onCapabilitiesChanged(network: Network, caps: NetworkCapabilities) {
        if (network == current) update(caps)
    }

    override fun onLost(network: Network) {
        if (network != current) return
        current = null
        update(null)
    }

    private fun update(caps: NetworkCapabilities?) {
        val visible = caps?.hasTransport(NetworkCapabilities.TRANSPORT_VPN)
        val mobile = caps?.hasTransport(NetworkCapabilities.TRANSPORT_CELLULAR) == true
        if (vpn == visible && cellular == mobile) return
        vpn = visible
        cellular = mobile
        listeners.forEach { it() }
    }
}

val ConnectivityManager.defaultNetwork get() = activeNetwork ?: DefaultNetwork.current
