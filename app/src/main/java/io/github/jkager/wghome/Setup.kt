package io.github.jkager.wghome

data class Setup(
    val installed: Boolean, val control: Boolean, val precise: Boolean, val location: Boolean,
    val unrestricted: Boolean, val tunnel: String, val remote: Boolean, val approved: String,
) {
    val valid = tunnelName.matches(tunnel)
    val confirmed = valid && approved == tunnel
    val remaining = listOf(installed, control, precise, location, unrestricted, valid, remote, confirmed)
        .count { !it }
}
