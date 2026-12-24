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
const val STATUS = "status"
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
        val pending = goAsync()
        val reason = if (intent.action == Intent.ACTION_BOOT_COMPLETED) "Phone restarted" else "App updated"
        val enabled = settings().enabled
        val resume = enabled && granted(permission.ACCESS_BACKGROUND_LOCATION) &&
            granted(permission.ACCESS_FINE_LOCATION) && granted(CONTROL) && locationOn()
        val event = when {
            !enabled || !recording -> null
            resume -> "$reason · Resuming automation"
            else -> "$reason · Automation stopped, check permissions and Location"
        }
        LogBook.update(context, event, finished = { pending.finish() })
        if (!enabled) return
        if (resume) {
            startForegroundService(Intent(this, Monitor::class.java))
        } else {
            prefs.edit().putBoolean("enabled", false).remove(STATUS).apply()
            if (granted(permission.POST_NOTIFICATIONS)) {
                getSystemService(NotificationManager::class.java)!!.notify(2, notification(getString(R.string.resume)))
            }
        }
        Unit
    }
}

class Monitor : Service() {
    private val wifi by lazy { WifiObserver(this, ::evaluate) }
    private val checks = Handler(Looper.getMainLooper())
    private var seen: Wifi? = null
    private var last: Pair<String, Request>? = null
    private val locationChanged = object : BroadcastReceiver() {
        override fun onReceive(context: Context, intent: Intent) {
            record(if (locationOn()) "Location enabled" else "Location disabled")
            wifi.start()
        }
    }

    override fun onCreate() {
        registerReceiver(locationChanged, IntentFilter(LocationManager.MODE_CHANGED_ACTION), RECEIVER_NOT_EXPORTED)
    }

    override fun onStartCommand(intent: Intent?, flags: Int, startId: Int): Int {
        startForeground(1, notification(getString(R.string.checking)))
        if (!settings().enabled) {
            stopSelf()
            return START_NOT_STICKY
        }
        if (last == null) record("Monitoring started · ${settings().tunnel}")
        last = null
        wifi.start()
        return START_STICKY
    }

    private fun evaluate(network: Wifi?) {
        val config = settings()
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
                checks.removeCallbacksAndMessages(null)
                if (before != null) checks.postDelayed({
                    if (recording) {
                        val action = if (request == Request.UP) "on" else "off"
                        record("After requesting ${config.tunnel} $action\n${snapshot()}")
                    }
                }, 5000)
            }
            if (send || seen != network) {
                val event = observation(network, config.tunnel, request, send)
                record(if (before == null) event else "$event\nBefore · $before")
                seen = network
            }
            getString(when {
                request == Request.DOWN -> R.string.at_home
                ssid == null -> R.string.no_wifi
                else -> R.string.away
            }, config.tunnel)
        } catch (_: SecurityException) {
            last = null
            record("Control denied · ${config.tunnel}\n${snapshot()}")
            getString(R.string.no_control)
        }
        prefs.edit().putString(STATUS, text).apply()
        startForeground(1, notification(text))
    }

    override fun onDestroy() {
        checks.removeCallbacksAndMessages(null)
        wifi.stop()
        unregisterReceiver(locationChanged)
        super.onDestroy()
    }

    override fun onBind(intent: Intent): IBinder? = null
}
