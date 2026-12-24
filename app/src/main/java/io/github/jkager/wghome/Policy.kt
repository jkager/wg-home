package io.github.jkager.wghome

enum class Request { UP, DOWN }

data class Settings(val enabled: Boolean, val tunnel: String, val home: Set<String>) {
    fun request(ssid: String?): Request? = when {
        !enabled || tunnel.isBlank() -> null
        ssid in home -> Request.DOWN
        else -> Request.UP
    }
}
