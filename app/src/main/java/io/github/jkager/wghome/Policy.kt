package io.github.jkager.wghome

enum class Request { UP, DOWN }

data class Settings(val enabled: Boolean, val tunnel: String, val home: Set<String>) {
    fun request(ssid: String?): Request? = when {
        !enabled || !tunnelName.matches(tunnel) -> null
        ssid in home -> Request.DOWN
        else -> Request.UP
    }
}

// WifiInfo returns a quoted UTF-8 name or an unquoted sentinel/hex string.
fun decodeSsid(raw: String?): String? =
    raw?.takeIf { it.length > 2 && it.first() == '"' && it.last() == '"' }
        ?.substring(1, raw.lastIndex)

val tunnelName = Regex("[a-zA-Z0-9_=+.-]{1,15}")
