package io.github.jkager.wghome

import android.Manifest.permission
import android.app.AlertDialog
import android.app.NotificationManager
import android.content.Intent
import android.net.Uri
import android.provider.Settings
import android.view.View
import android.widget.*

class SetupActivity : Screen() {
    private var expanded = false

    override fun onResume() {
        super.onResume()
        refresh()
    }

    private fun refresh() {
        val s = setup()
        body.removeAllViews()
        if (s.remaining > 0 || !prefs.getBoolean(SETUP_ACKNOWLEDGED, false)) showSummary(s)

        val automatic = listOf(
            Check(s.installed, "WireGuard", if (s.installed)
                packageManager.getPackageInfo(WG, 0).versionName.orEmpty() else "Install the official app") {
                if (s.installed) details(WG)
                else startActivity(Intent(Intent.ACTION_VIEW, Uri.parse("https://www.wireguard.com/install/")))
            },
            Check(s.control, "Tunnel control", if (s.control) "Permission granted" else "Allow WireGuard commands") {
                if (s.installed) allow(CONTROL) else toast(R.string.missing)
            },
            Check(s.precise, "Precise location", if (s.precise) "Allowed" else "Needed to read Wi-Fi names") {
                allow(permission.ACCESS_FINE_LOCATION)
            },
            Check(s.location, "Location services", if (s.location) "On" else "Turn on Location") {
                startActivity(Intent(Settings.ACTION_LOCATION_SOURCE_SETTINGS))
            },
            Check(s.unrestricted, "WireGuard battery usage",
                if (s.unrestricted) "Unrestricted" else "Choose Unrestricted in App battery usage") {
                if (s.installed) details(WG) else toast(R.string.missing)
            },
            Check(s.valid, "Tunnel name", if (s.valid) s.tunnel else "Enter the exact name from WireGuard") {
                editTunnel(::refresh)
            }
        )
        val pending = automatic.filterNot { it.done }
        if (pending.isNotEmpty()) {
            heading("Needs attention")
            val panel = card()
            pending.forEach { panel.check(it) }
        }
        heading("Confirm in WireGuard")
        val manual = card()
        manual.check(Check(s.remote, "Remote control", if (s.remote) "Confirmed by you" else "Allow remote control apps") {
            confirm(s, false)
        }, true)
        manual.check(Check(s.confirmed, "VPN approval", when {
            s.confirmed -> "Confirmed by you · ${s.tunnel}"
            s.valid -> "Verify ${s.tunnel} and connect once"
            else -> "Set a tunnel name first"
        }) { if (s.valid) confirm(s, true) else editTunnel(::refresh) }, true)
        body.label("Only you can confirm these two settings.").setPadding(12.dp, 8.dp, 0, 12.dp)

        val verified = automatic.filter { it.done }
        if (verified.isNotEmpty()) {
            val panel = card()
            panel.row(if (expanded) "Hide verified checks" else "Verified checks · ${verified.size}",
                icon = R.drawable.check) { expanded = !expanded; refresh() }
            if (expanded) verified.forEach { panel.check(it) }
        }
        heading("Recommended · optional")
        val optional = card()
        val background = granted(permission.ACCESS_BACKGROUND_LOCATION)
        optional.check(Check(background, "Background location", if (background) "Always allowed"
            else "Allow all the time for reboot and app updates") { details(packageName) }, optional = true)
        val notifications = getSystemService(NotificationManager::class.java)!!.areNotificationsEnabled()
        optional.check(Check(notifications, "Notifications", if (notifications) "Allowed" else "Show the latest request") {
            allow(permission.POST_NOTIFICATIONS)
        }, optional = true)
        val count = settings().home.size
        optional.check(Check(count > 0, "Home networks", if (count > 0) "$count saved" else "Add on the home screen") {
            finish()
        }, optional = true)
        body.label(buildInfo, 13).setPadding(12.dp, 20.dp, 12.dp, 8.dp)
    }

    private fun showSummary(s: Setup) {
        val summary = card(R.color.tint)
        summary.setPadding(18.dp, 16.dp, 18.dp, 16.dp)
        summary.label(when (s.remaining) {
            0 -> "Setup complete"
            1 -> "1 required step left"
            else -> "${s.remaining} required steps left"
        }, 19, R.color.primary, true)
        summary.addView(ProgressBar(this, null, android.R.attr.progressBarStyleHorizontal).apply {
            max = 8
            progress = 8 - s.remaining
        }, -1, 24.dp)
        if (s.remaining == 0) {
            summary.addView(Button(this).apply {
                setText(R.string.continue_home)
                isAllCaps = false
                setOnClickListener {
                    if (setup().remaining == 0) {
                        prefs.edit().putBoolean(SETUP_ACKNOWLEDGED, true).apply()
                        finish()
                    } else refresh()
                }
            })
        } else summary.label("You can return to WG Home at any time.")
    }

    private data class Check(val done: Boolean, val title: String, val detail: String, val action: () -> Unit)

    private fun LinearLayout.check(check: Check, manual: Boolean = false, optional: Boolean = false) {
        val color = when {
            check.done -> R.color.accent
            manual -> R.color.secondary
            optional -> R.color.amber
            else -> R.color.issue
        }
        val icon = if (check.done) R.drawable.check else R.drawable.attention
        row(check.title, check.detail, icon, color, check.action)
    }

    private fun confirm(s: Setup, vpn: Boolean) {
        if (!s.installed) return toast(R.string.missing)
        val confirmed = if (vpn) s.confirmed else s.remote
        AlertDialog.Builder(this).setTitle(if (vpn) "VPN approval" else "Remote control")
            .setMessage(if (vpn) "Check that “${s.tunnel}” exists in WireGuard. Connect it once and accept Android’s VPN prompt."
                else "In WireGuard, open Settings → Advanced and enable “Allow remote control apps”.")
            .setNeutralButton("Open WireGuard") { _, _ ->
                packageManager.getLaunchIntentForPackage(WG)?.let { startActivity(it) }
            }
            .setNegativeButton(android.R.string.cancel, null)
            .setPositiveButton(if (confirmed) "Undo" else "Confirm") { _, _ ->
                if (vpn) prefs.edit().putString("approved", if (confirmed) "" else s.tunnel).apply()
                else prefs.edit().putBoolean("remote", !confirmed).apply()
                refresh()
                if (setup().remaining == 0) requireViewById<View>(R.id.scroll).scrollTo(0, 0)
            }.show()
    }

    private fun allow(name: String) {
        if (granted(name) || prefs.getBoolean(name, false) && !shouldShowRequestPermissionRationale(name)) {
            details(packageName)
            return
        }
        prefs.edit().putBoolean(name, true).apply()
        val requested = if (name == permission.ACCESS_FINE_LOCATION)
            arrayOf(permission.ACCESS_COARSE_LOCATION, name) else arrayOf(name)
        requestPermissions(requested, 1)
    }

    private fun details(pkg: String) {
        startActivity(Intent(Settings.ACTION_APPLICATION_DETAILS_SETTINGS, Uri.parse("package:$pkg")))
    }

    private fun toast(id: Int) = Toast.makeText(this, id, Toast.LENGTH_LONG).show()
}
