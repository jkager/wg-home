package io.github.jkager.wghome

import java.net.InetAddress

const val DEFAULT_RETENTION = 7 * 86400000L

// Zero means manual cleanup only. Keep enough headroom for epoch timestamps.
fun duration(days: Long, hours: Int, minutes: Int): Long? {
    if (days !in 0..Int.MAX_VALUE.toLong() || hours !in 0..23 || minutes !in 0..59) return null
    return ((days * 24 + hours) * 60 + minutes) * 60000
}

fun ipDetails(addresses: List<InetAddress>): String {
    val ips = addresses.filterNot { it.isAnyLocalAddress || it.isLoopbackAddress || it.isLinkLocalAddress }
        .mapNotNull { it.hostAddress }.distinct()
    return "IP · " + ips.joinToString().ifEmpty { "unavailable" }
}

data class Wifi(val ssid: String?, val bssid: String?)

private val mac = Regex("([a-fA-F0-9]{2}:){5}[a-fA-F0-9]{2}")

fun accessPoint(raw: String?) = raw?.takeIf {
    mac.matches(it) && it != "02:00:00:00:00:00" && it != "00:00:00:00:00:00"
}

// Network names are untrusted. Escape line breaks without hiding the name.
private fun singleLine(name: String) = name.replace("\\", "\\\\")
    .replace("\r", "\\r").replace("\n", "\\n")
    .replace("\u2028", "\\u2028").replace("\u2029", "\\u2029")

fun observation(wifi: Wifi?, tunnel: String, request: Request, sent: Boolean) = buildString {
    if (sent) appendLine("Requested $tunnel " + if (request == Request.UP) "on" else "off")
    when {
        wifi == null -> append("No Wi-Fi")
        wifi.ssid == null -> append("Wi-Fi name unreadable")
        request == Request.DOWN -> append("Home Wi-Fi · “${singleLine(wifi.ssid)}”")
        else -> append("Other Wi-Fi · “${singleLine(wifi.ssid)}”")
    }
    if (wifi?.bssid != null) append("\nAP · ${wifi.bssid}")
    if (!sent) append("\nNo new request for $tunnel")
}

data class Entry(val time: Long, val message: String)

fun report(rows: List<Entry>) = rows.asReversed().joinToString("\n\n") {
    "${java.time.Instant.ofEpochMilli(it.time)}  ${it.message}"
}
