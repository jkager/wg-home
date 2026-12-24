package io.github.jkager.wghome

import android.content.Context
import android.net.ConnectivityManager
import android.net.Network
import android.net.NetworkCapabilities
import android.net.NetworkRequest
import android.net.wifi.WifiInfo
import android.os.Handler
import android.os.Looper

// Watch physical Wi-Fi even while WireGuard owns the default route.
class WifiObserver(context: Context, private val changed: (Wifi?) -> Unit) {
    private val manager = context.getSystemService(ConnectivityManager::class.java)!!
    private val main = Handler(Looper.getMainLooper())
    private val names = mutableMapOf<Network, Wifi>()
    private val publish = Runnable { changed(names.values.lastOrNull()) }
    private var callback: ConnectivityManager.NetworkCallback? = null

    fun start() {
        stop()
        val request = NetworkRequest.Builder()
            .addTransportType(NetworkCapabilities.TRANSPORT_WIFI)
            .addCapability(NetworkCapabilities.NET_CAPABILITY_NOT_VPN)
            .build()
        val listener = object : ConnectivityManager.NetworkCallback(FLAG_INCLUDE_LOCATION_INFO) {
            override fun onCapabilitiesChanged(network: Network, caps: NetworkCapabilities) {
                if (callback !== this) return
                val info = caps.transportInfo as? WifiInfo
                names[network] = Wifi(decodeSsid(info?.ssid), accessPoint(info?.bssid))
                main.removeCallbacks(publish)
                publish.run()
            }

            override fun onLost(network: Network) {
                if (callback !== this) return
                names.remove(network)
                settle()
            }
        }
        callback = listener
        manager.registerNetworkCallback(request, listener, main)
        settle()
    }

    // Allow a moment for initial callbacks and access point handoffs.
    private fun settle() {
        main.removeCallbacks(publish)
        main.postDelayed(publish, 1500)
    }

    fun stop() {
        callback?.let { manager.unregisterNetworkCallback(it) }
        callback = null
        names.clear()
        main.removeCallbacks(publish)
    }
}
