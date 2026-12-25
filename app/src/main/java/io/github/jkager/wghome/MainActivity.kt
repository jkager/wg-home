package io.github.jkager.wghome

import android.Manifest.permission
import android.app.AlertDialog
import android.content.Intent
import android.content.SharedPreferences
import android.net.ConnectivityManager
import android.net.NetworkCapabilities
import android.os.Bundle
import android.view.View
import android.widget.*
import java.text.DateFormat

class MainActivity : Screen(), SharedPreferences.OnSharedPreferenceChangeListener {
    private var checkOnLaunch = false
    private var observed: String? = null
    private val current get() = if (Monitor.running) Monitor.status?.ssid else observed
    private val wifi by lazy {
        WifiObserver(this) {
            if (observed != it?.ssid) {
                observed = it?.ssid
                if (!Monitor.running) render()
            }
        }
    }

    override fun onCreate(state: Bundle?) {
        super.onCreate(state)
        requireViewById<View>(R.id.history).setOnClickListener {
            startActivity(Intent(this, LogActivity::class.java))
        }
        requireViewById<View>(R.id.setup).setOnClickListener { checklist() }
        checkOnLaunch = state == null
    }

    override fun onNewIntent(intent: Intent) {
        super.onNewIntent(intent)
        checkOnLaunch = true
    }

    override fun onPostResume() {
        super.onPostResume()
        // Android can deliver both creation and a new intent when reopening
        // an existing task after an update. Open at most one checklist.
        if (checkOnLaunch) {
            checkOnLaunch = false
            if (setup().remaining > 0) checklist()
        }
    }

    private fun checklist() = startActivity(Intent(this, SetupActivity::class.java))

    override fun onResume() {
        super.onResume()
        Monitor.listeners.add(::render)
        prefs.registerOnSharedPreferenceChangeListener(this)
        if (granted(permission.ACCESS_FINE_LOCATION)) wifi.start()
        render()
    }

    override fun onPause() {
        wifi.stop()
        observed = null
        Monitor.listeners.remove(::render)
        prefs.unregisterOnSharedPreferenceChangeListener(this)
        super.onPause()
    }

    override fun onSharedPreferenceChanged(sharedPreferences: SharedPreferences, key: String?) {
        render()
    }

    private fun render() {
        val config = settings()
        val remaining = setup().remaining
        requireViewById<TextView>(R.id.badge).apply {
            text = java.text.NumberFormat.getIntegerInstance().format(remaining)
            visibility = if (remaining > 0) View.VISIBLE else View.GONE
        }
        requireViewById<View>(R.id.setup).contentDescription =
            if (remaining == 0) "Setup checklist" else "Setup checklist · $remaining remaining"
        body.removeAllViews()
        status(config)
        heading("Automation")
        val automation = card()
        val toggle = Switch(this).apply {
            isChecked = config.enabled
            contentDescription = getString(if (config.enabled) R.string.disable else R.string.enable)
            setOnClickListener {
                if (config.enabled) disable()
                else if (setup().remaining > 0) {
                    isChecked = false
                    checklist()
                } else {
                    prefs.edit().putBoolean("enabled", true).remove("requestedAt").apply()
                    startForegroundService(Intent(context, Monitor::class.java))
                }
            }
        }
        automation.row("Automatic switching", if (config.enabled) "On away from home, off at home" else "Off").apply {
            addView(toggle)
            setOnClickListener { toggle.performClick() }
        }
        automation.row("WireGuard tunnel", config.tunnel.ifEmpty { "Set tunnel name" }, R.drawable.edit) {
            editTunnel(::render)
        }
        heading("Home Wi-Fi")
        val networks = card()
        for (name in config.home.sorted()) {
            networks.row(name, if (name == current && locationOn()) "Connected" else "", R.drawable.wifi) {
                AlertDialog.Builder(this).setTitle(name).setMessage("Remove this network from home Wi-Fi?")
                    .setPositiveButton("Remove") { _, _ -> save(config.home - name) }
                    .setNegativeButton(android.R.string.cancel, null).show()
            }.contentDescription = "Manage $name"
        }
        networks.row("Add network", icon = R.drawable.plus) { editName(false, current.takeIf { locationOn() }.orEmpty()) {
            save(settings().home + it)
        } }
        body.label(if (config.home.isEmpty()) "With no home networks the tunnel is requested on everywhere."
            else "A matching Wi-Fi name turns the tunnel off.").setPadding(12.dp, 10.dp, 12.dp, 0)
    }

    private fun status(config: Settings) {
        val location = locationOn()
        val home = location && current in config.home
        val cm = getSystemService(ConnectivityManager::class.java)!!
        val network = cm.getNetworkCapabilities(cm.defaultNetwork)
        val visible = network?.hasTransport(NetworkCapabilities.TRANSPORT_VPN)
        val time = prefs.getLong("requestedAt", 0)
        val paused = config.enabled && !Monitor.running
        val warning = config.enabled && !home && visible == false && prefs.getBoolean("checkUp", false)
        val panel = card(if (warning || paused) R.color.warning else R.color.tint)
        panel.setPadding(18.dp, 16.dp, 18.dp, 14.dp)
        panel.label(when {
            !location -> "Location off · Wi-Fi name unavailable"
            home -> "Home Wi-Fi"
            current != null -> "Other Wi-Fi · $current"
            network?.hasTransport(NetworkCapabilities.TRANSPORT_CELLULAR) == true -> "Mobile data"
            else -> "No readable Wi-Fi"
        }, 14, if (warning) R.color.amber else R.color.accent, true)
        panel.label(when {
            paused -> "Monitoring paused"
            !config.enabled -> "Automation paused"
            warning -> "No VPN detected"
            home -> current.orEmpty()
            else -> "Away from home"
        }, 24, R.color.primary, true).setPadding(0, 7.dp, 0, 4.dp)
        if (paused) {
            panel.label(if (canMonitor()) "Reopen WG Home to resume monitoring."
                else "Open the setup checklist to restore access.")
            return
        }
        if (!config.enabled) {
            panel.label("WireGuard stays as you left it.")
            return
        }
        val text = Monitor.status?.message?.substringAfter(" · ") ?: getString(R.string.checking)
        val stamp = if (time > 0) " · " + DateFormat.getTimeInstance(DateFormat.SHORT).format(time) else ""
        panel.label(text + stamp)
        if (warning) panel.label("No VPN visible to WG Home. Check WireGuard.", 14, R.color.amber)
        else if (visible == true) panel.label("Android reports a VPN connection.")
        if (!location) return
        panel.addView(Button(this, null, android.R.attr.borderlessButtonStyle).apply {
            setText(R.string.retry)
            isAllCaps = false
            setTextColor(getColor(if (warning) R.color.amber else R.color.accent))
            setOnClickListener {
                if (!canMonitor()) return@setOnClickListener checklist()
                record("Manual retry")
                startForegroundService(Intent(context, Monitor::class.java))
            }
        }, -2, -2)
    }

    private fun save(names: Set<String>) {
        if (names == settings().home) return
        portable.edit().putStringSet("home", names).apply()
        record("Home Wi-Fi list changed")
        render()
        if (settings().enabled && canMonitor()) startForegroundService(Intent(this, Monitor::class.java))
    }
}
