package io.github.jkager.wghome

import android.Manifest.permission
import android.app.KeyguardManager
import android.content.Context
import android.net.ConnectivityManager
import android.net.NetworkCapabilities.*
import android.os.Build
import android.os.PowerManager

// Observations are about this app's default network. They cannot identify a tunnel.
fun Context.snapshot(): String {
    val cm = getSystemService(ConnectivityManager::class.java)!!
    val caps = cm.getNetworkCapabilities(cm.activeNetwork)
    val power = getSystemService(PowerManager::class.java)!!
    val lock = getSystemService(KeyguardManager::class.java)!!
    return buildString {
        if (caps == null) append("No default network") else {
            append(if (caps.hasTransport(TRANSPORT_VPN)) "VPN visible" else "No VPN visible")
            if (caps.hasTransport(TRANSPORT_WIFI)) append(" · Wi-Fi")
            if (caps.hasTransport(TRANSPORT_CELLULAR)) append(" · mobile")
            append(if (caps.hasCapability(NET_CAPABILITY_VALIDATED)) " · validated" else " · unvalidated")
        }
        if (!power.isInteractive) append(" · screen off")
        if (lock.isKeyguardLocked) append(" · locked")
        if (power.isDeviceIdleMode) append(" · idle")
        if (power.isPowerSaveMode) append(" · battery saver")
        if (!locationOn()) append(" · Location off")
        if (!granted(permission.ACCESS_FINE_LOCATION)) append(" · no precise location")
        if (!granted(CONTROL)) append(" · no control permission")
        if (packageManager.getLaunchIntentForPackage(WG) == null) append(" · WireGuard unavailable")
    }
}

fun Context.diagnostics(rows: List<Entry>): String {
    return buildString {
        appendLine("$buildInfo · API ${Build.VERSION.SDK_INT}")
        appendLine("WireGuard " + runCatching { packageManager.getPackageInfo(WG, 0).versionName }.getOrNull())
        appendLine("WireGuard battery exemption=${unrestricted()}")
        appendLine("Automation=${settings().enabled} recording=$recording control=${granted(CONTROL)}")
        appendLine("Location=${locationOn()} precise=${granted(permission.ACCESS_FINE_LOCATION)} background=${granted(permission.ACCESS_BACKGROUND_LOCATION)}")
        appendLine("Now · ${snapshot()}")
        appendLine("VPN visibility is for WG Home only. WireGuard does not confirm requests.")
        appendLine(report(rows))
    }
}

fun Context.unrestricted() = getSystemService(PowerManager::class.java)!!.isIgnoringBatteryOptimizations(WG)

val buildInfo = "WG Home ${BuildConfig.VERSION_NAME} (${BuildConfig.VERSION_CODE}) · Built " +
    BuildConfig.BUILT_AT.replace('T', ' ').replace("Z", " UTC")
