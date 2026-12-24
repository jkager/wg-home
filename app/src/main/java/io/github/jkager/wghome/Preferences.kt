package io.github.jkager.wghome

import android.content.Context
import android.content.SharedPreferences

// v0.0.0 stored everything in "settings". Keep device state there and
// migrate only user configuration to the file Android may back up.
val Context.prefs get() = getSharedPreferences("settings", Context.MODE_PRIVATE)!!
val Context.portable: SharedPreferences
    get() = getSharedPreferences("portable", Context.MODE_PRIVATE)!!.also { store ->
        if (!store.contains("home") && (prefs.contains("home") || prefs.contains("tunnel"))) {
            val migrated = store.edit().putStringSet("home", prefs.getStringSet("home", emptySet()))
                .putString("tunnel", prefs.getString("tunnel", "")).commit()
            if (migrated) prefs.edit().remove("home").remove("tunnel").apply()
        }
    }

fun Context.settings() = Settings(
    prefs.getBoolean("enabled", false),
    portable.getString("tunnel", "").orEmpty(),
    portable.getStringSet("home", emptySet()).orEmpty(),
)

const val SETUP_ACKNOWLEDGED = "setupAcknowledged"

fun Context.resetSetupAcknowledgment() {
    if (prefs.contains(SETUP_ACKNOWLEDGED)) prefs.edit().remove(SETUP_ACKNOWLEDGED).apply()
}
