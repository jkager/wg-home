package io.github.jkager.wghome

import android.Manifest.permission
import android.app.Activity
import android.app.AlertDialog
import android.app.NotificationManager
import android.content.Intent
import android.content.SharedPreferences
import android.net.Uri
import android.os.Bundle
import android.provider.Settings.ACTION_APPLICATION_DETAILS_SETTINGS
import android.provider.Settings.ACTION_LOCATION_SOURCE_SETTINGS
import android.text.InputType
import android.view.View
import android.view.WindowInsets
import android.widget.*

class MainActivity : Activity(), SharedPreferences.OnSharedPreferenceChangeListener {
    private lateinit var tunnel: EditText
    private lateinit var toggle: Button
    private val wifi by lazy {
        WifiObserver(this) {
            current = it?.ssid
            if (addWhenReady) {
                addWhenReady = false
                addCurrent()
            }
        }
    }
    private var current: String? = null
    private var addWhenReady = false

    override fun onCreate(state: Bundle?) {
        super.onCreate(state)
        setContentView(R.layout.main)
        applyInsets()
        requireViewById<Button>(R.id.history).setOnClickListener {
            startActivity(Intent(this, LogActivity::class.java))
        }
        requireViewById<Button>(R.id.retry).setOnClickListener {
            if (settings().enabled) {
                record("Manual retry")
                startForegroundService(Intent(this, Monitor::class.java))
            }
        }
        tunnel = requireViewById(R.id.tunnel)
        tunnel.setText(settings().tunnel)
        toggle = requireViewById(R.id.toggle)
        toggle.setOnClickListener {
            if (settings().enabled) disable() else enable()
        }
        requireViewById<Button>(R.id.current).setOnClickListener { addCurrent() }
        requireViewById<Button>(R.id.manual).setOnClickListener { enterName() }
        requireViewById<Button>(R.id.permissions).setOnClickListener {
            startActivity(Intent(ACTION_APPLICATION_DETAILS_SETTINGS, Uri.parse("package:$packageName")))
        }
        showNetworks()
    }

    override fun onResume() {
        super.onResume()
        getSystemService(NotificationManager::class.java)!!.cancel(2)
        prefs.registerOnSharedPreferenceChangeListener(this)
        if (granted(permission.ACCESS_FINE_LOCATION)) wifi.start()
        if (settings().enabled && (!granted(CONTROL) || !granted(permission.ACCESS_FINE_LOCATION))) disable()
        showStatus()
    }

    override fun onPause() {
        wifi.stop()
        current = null
        prefs.unregisterOnSharedPreferenceChangeListener(this)
        super.onPause()
    }

    override fun onSharedPreferenceChanged(sharedPreferences: SharedPreferences, key: String?) {
        showStatus()
    }

    private fun showStatus() {
        val active = settings().enabled
        toggle.setText(if (active) R.string.disable else R.string.enable)
        requireViewById<View>(R.id.retry).visibility = if (active) View.VISIBLE else View.GONE
        tunnel.isEnabled = !active
        requireViewById<TextView>(R.id.status).text = if (active) {
            prefs.getString(STATUS, getString(R.string.checking))
        } else getString(R.string.inactive)
        requireViewById<TextView>(R.id.boot).visibility =
            if (granted(permission.ACCESS_BACKGROUND_LOCATION)) View.GONE else View.VISIBLE
    }

    private fun enable() {
        val name = tunnel.text.toString()
        when {
            !tunnelName.matches(name) -> tunnel.error = getString(R.string.invalid_name)
            packageManager.getLaunchIntentForPackage(WG) == null -> message(R.string.missing)
            !locationOn() -> openLocation()
            !granted(permission.ACCESS_FINE_LOCATION) || !granted(CONTROL) -> {
                requestPermissions(arrayOf(permission.ACCESS_COARSE_LOCATION,
                    permission.ACCESS_FINE_LOCATION, CONTROL), ENABLE)
            }
            else -> {
                portable.edit().putString("tunnel", name).apply()
                prefs.edit().putBoolean("enabled", true).remove(STATUS).apply()
                startForegroundService(Intent(this, Monitor::class.java))
                if (!granted(permission.POST_NOTIFICATIONS)) {
                    requestPermissions(arrayOf(permission.POST_NOTIFICATIONS), NOTIFY)
                }
            }
        }
    }

    private fun disable() {
        record("Automation disabled · ${settings().tunnel}")
        prefs.edit().putBoolean("enabled", false).remove(STATUS).apply()
        stopService(Intent(this, Monitor::class.java))
    }

    private fun addCurrent() {
        when {
            !locationOn() -> openLocation()
            !granted(permission.ACCESS_FINE_LOCATION) -> requestPermissions(
                arrayOf(permission.ACCESS_COARSE_LOCATION, permission.ACCESS_FINE_LOCATION), ADD
            )
            else -> current?.let { save(settings().home + it) } ?: message(R.string.no_ssid)
        }
    }

    override fun onRequestPermissionsResult(code: Int, permissions: Array<out String>, results: IntArray) {
        super.onRequestPermissionsResult(code, permissions, results)
        when {
            code == NOTIFY -> return
            !granted(permission.ACCESS_FINE_LOCATION) -> message(R.string.need_location)
            code == ADD -> addWhenReady = true
            !granted(CONTROL) -> message(R.string.no_control)
            else -> enable()
        }
    }

    private fun openLocation() {
        message(R.string.location_off)
        startActivity(Intent(ACTION_LOCATION_SOURCE_SETTINGS))
    }

    private fun enterName() {
        val field = EditText(this).apply {
            hint = getString(R.string.ssid)
            inputType = InputType.TYPE_CLASS_TEXT or InputType.TYPE_TEXT_FLAG_NO_SUGGESTIONS
            isSingleLine = true
        }
        val dialog = AlertDialog.Builder(this).setTitle(R.string.add_name)
            .setView(field).setPositiveButton(R.string.add, null)
            .setNegativeButton(android.R.string.cancel, null).show()
        dialog.getButton(AlertDialog.BUTTON_POSITIVE).setOnClickListener {
            val name = field.text.toString()
            if (name.toByteArray().size !in 1..32) {
                field.error = getString(R.string.invalid_ssid)
            } else {
                save(settings().home + name)
                dialog.dismiss()
            }
        }
    }

    private fun save(names: Set<String>) {
        if (names == settings().home) return
        portable.edit().putStringSet("home", names).apply()
        record("Home Wi-Fi list changed")
        showNetworks()
        if (settings().enabled) startForegroundService(Intent(this, Monitor::class.java))
    }

    private fun showNetworks() {
        val list = requireViewById<LinearLayout>(R.id.networks)
        list.removeAllViews()
        val names = settings().home
        if (names.isEmpty()) list.addView(TextView(this).apply { setText(R.string.empty) })
        for (name in names.sorted()) {
            val row = LinearLayout(this)
            row.gravity = android.view.Gravity.CENTER_VERTICAL
            row.addView(TextView(this).apply { text = name; textSize = 17f },
                LinearLayout.LayoutParams(0, -2, 1f))
            row.addView(ImageButton(this).apply {
                setImageResource(android.R.drawable.ic_menu_close_clear_cancel)
                contentDescription = getString(R.string.remove, name)
                setOnClickListener { save(names - name) }
            })
            list.addView(row)
        }
    }

    private fun message(id: Int) {
        record(getString(id))
        Toast.makeText(this, id, Toast.LENGTH_LONG).show()
    }

    private companion object {
        const val ADD = 1
        const val ENABLE = 2
        const val NOTIFY = 3
    }
}

internal fun Activity.applyInsets() {
    requireViewById<View>(android.R.id.content).setOnApplyWindowInsetsListener { view, insets ->
        val bars = insets.getInsets(WindowInsets.Type.systemBars() or WindowInsets.Type.ime() or WindowInsets.Type.displayCutout())
        view.setPadding(bars.left, bars.top, bars.right, bars.bottom)
        insets
    }
}
