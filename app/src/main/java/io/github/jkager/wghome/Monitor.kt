package io.github.jkager.wghome

import android.Manifest.permission
import android.app.*
import android.content.*
import android.content.pm.PackageManager
import android.location.LocationManager
import android.os.IBinder
import android.os.Handler
import android.os.Looper

const val CONTROL = "com.wireguard.android.permission.CONTROL_TUNNELS"
const val WG = "com.wireguard.android"
const val RETRY = "io.github.jkager.wghome.RETRY"
private const val CHANNEL = "monitor"

fun Context.granted(name: String) = checkSelfPermission(name) == PackageManager.PERMISSION_GRANTED
fun Context.locationOn() = getSystemService(LocationManager::class.java)!!.isLocationEnabled
private fun Context.notification(message: String): Notification {
    val channel = NotificationChannel(CHANNEL, getString(R.string.channel), NotificationManager.IMPORTANCE_LOW)
    getSystemService(NotificationManager::class.java)!!.createNotificationChannel(channel)
    val open = PendingIntent.getActivity(this, 0, Intent(this, MainActivity::class.java), PendingIntent.FLAG_IMMUTABLE)
    return Notification.Builder(this, CHANNEL)
        .setSmallIcon(R.drawable.home)
        .setContentTitle(getString(R.string.app_name))
        .setContentText(message)
        .setContentIntent(open)
        .setOngoing(true)
        .build()
}

class BootReceiver : BroadcastReceiver() {
    override fun onReceive(context: Context, intent: Intent) = with(context) {
        if (intent.action != Intent.ACTION_BOOT_COMPLETED && intent.action != Intent.ACTION_MY_PACKAGE_REPLACED) return
        val enabled = settings().enabled
        val reason = if (intent.action == Intent.ACTION_BOOT_COMPLETED) "Phone restarted" else "App updated"
        val resumed = enabled && granted(permission.ACCESS_BACKGROUND_LOCATION) && resumeMonitoring()
        val event = when {
            !enabled || !recording -> null
            resumed -> "$reason · Resuming automation"
            else -> "$reason · Monitoring paused until WG Home can resume"
        }
        val pending = goAsync()
        LogBook.update(context, event, finished = { pending.finish() })
        if (enabled && !resumed && granted(permission.POST_NOTIFICATIONS)) {
            getSystemService(NotificationManager::class.java)!!.notify(2, notification(getString(R.string.resume)))
        }
    }
}

// "enabled" is the user's choice. An unavailable permission or a background
// start restriction must never overwrite it during an upgrade or reboot.
private fun Context.monitorPermissions() = granted(permission.ACCESS_FINE_LOCATION) && granted(CONTROL)
fun Context.canMonitor() = monitorPermissions() && locationOn()

fun Context.resumeMonitoring(): Boolean {
    if (!settings().enabled || !canMonitor()) return false
    if (Monitor.running) return true
    return try {
        startForegroundService(Intent(this, Monitor::class.java)) != null
    } catch (_: ForegroundServiceStartNotAllowedException) {
        false
    } catch (_: SecurityException) {
        false
    }
}

class Monitor : Service() {
    data class Status(val message: String, val ssid: String?)

    companion object {
        // Only a live service can report status. All transitions happen on the main thread.
        val listeners = mutableSetOf<() -> Unit>()
        val running get() = status != null
        var status: Status? = null
            private set(value) {
                if (field == value) return
                field = value
                listeners.forEach { it() }
            }
    }

    private val wifi by lazy { WifiObserver(this, ::evaluate) }
    private val checks = Handler(Looper.getMainLooper())
    private var seen: Wifi? = null
    private var last: Pair<String, Request>? = null
    private val locationChanged = object : BroadcastReceiver() {
        override fun onReceive(context: Context, intent: Intent) {
            val enabled = locationOn()
            if (!enabled) resetSetupAcknowledgment()
            record(if (enabled) "Location enabled" else "Location disabled")
            wifi.start()
        }
    }

    override fun onCreate() {
        registerReceiver(locationChanged, IntentFilter(LocationManager.MODE_CHANGED_ACTION), RECEIVER_NOT_EXPORTED)
    }

    // Android checks foreground eligibility again at promotion, even after a successful start.
    private fun promote(message: String): Boolean = try {
        startForeground(1, notification(message))
        true
    } catch (_: ForegroundServiceStartNotAllowedException) {
        false
    } catch (_: SecurityException) {
        false
    }

    override fun onStartCommand(intent: Intent?, flags: Int, startId: Int): Int {
        // Explicit starts owe Android a foreground promotion even if setup just changed.
        // A sticky restart can keep watching for Location to return with permissions intact.
        if (!promote(getString(R.string.checking)) || !settings().enabled || !monitorPermissions()) {
            stopSelf()
            return START_NOT_STICKY
        }
        status = Status(getString(R.string.checking), null)
        getSystemService(NotificationManager::class.java)!!.cancel(2)
        if (last == null) record("Monitoring started · ${settings().tunnel}")
        if (intent?.action == RETRY) last = null
        wifi.start()
        return START_STICKY
    }

    private fun evaluate(observed: Wifi?) {
        val config = settings()
        val location = locationOn()
        val network = if (location) observed else observed?.let { Wifi(null, null) }
        val ssid = network?.ssid
        val request = config.request(ssid) ?: return
        val target = config.tunnel to request
        val text = try {
            if (!granted(CONTROL)) throw SecurityException()
            val send = last != target
            val before = if (send && recording) snapshot() else null
            if (send) {
                val command = Intent("$WG.action.SET_TUNNEL_${request.name}")
                    .setClassName(WG, "$WG.model.TunnelManager\$IntentReceiver")
                    .putExtra("tunnel", config.tunnel)
                sendBroadcast(command)
                last = target
                prefs.edit().putLong("requestedAt", System.currentTimeMillis()).remove("checkUp").apply()
                checks.removeCallbacksAndMessages(null)
                checks.postDelayed({
                    prefs.edit().putBoolean("checkUp", request == Request.UP).apply()
                    if (recording) {
                        val action = if (request == Request.UP) "on" else "off"
                        record("After requesting ${config.tunnel} $action", snapshot())
                    }
                }, 5000)
            }
            if (send || seen != network) {
                val event = observation(network, config.tunnel, request, send)
                record(event, before?.let { "Before · $it" })
                seen = network
            }
            getString(when {
                !location -> R.string.location_off
                request == Request.DOWN -> R.string.at_home
                ssid == null -> R.string.no_wifi
                else -> R.string.away
            }, config.tunnel)
        } catch (_: SecurityException) {
            last = null
            resetSetupAcknowledgment()
            record("Control denied · ${config.tunnel}", snapshot())
            getString(R.string.no_control)
        }
        if (status?.message != text && !promote(text)) {
            stopSelf()
            return
        }
        status = Status(text, ssid)
    }

    override fun onDestroy() {
        status = null
        checks.removeCallbacksAndMessages(null)
        wifi.stop()
        unregisterReceiver(locationChanged)
        super.onDestroy()
    }

    override fun onBind(intent: Intent): IBinder? = null
}
