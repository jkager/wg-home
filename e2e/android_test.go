//go:build emulator

package e2e

import (
	"strings"
	"testing"
	"time"
)

func prepareHome(t *testing.T, visible bool) (homeApp, endpoint) {
	service := startEndpoint(t)
	phone := startEmulator(t, visible)
	wg := installWireGuard(phone, service.client)

	// Prove the endpoint and obtain Android VPN consent before testing WG Home.
	phone.expectWiFi(true)
	phone.expectService(service, false)
	wg.enable()
	phone.expectService(service, true)
	phone.setWiFi(false)
	phone.expectService(service, true)
	phone.setWiFi(true)
	phone.expectService(service, true)
	wg.disable()
	phone.expectService(service, false)

	wg.allowRemoteControl()
	return installHome(phone), service
}

func TestWireGuardConnectivity(t *testing.T) {
	app, service := prepareHome(t, false)
	phone := app.androidDevice
	app.configure("HomeTest")
	app.tap("Setup checklist")
	app.find("VPN approval")
	details := phone.must("exec-out", "uiautomator", "dump", "/dev/tty")
	if strings.Contains(details, "Setup complete") || strings.Contains(details, "Continue to WG Home") {
		t.Fatal("setup summary returned after Continue")
	}
	app.tap("VPN approval")
	app.tap("button1")
	app.find("1 required step left")
	app.tap("VPN approval")
	app.tap("button1")
	app.find("Setup complete")
	app.tap("Continue to WG Home")
	phone.expectService(service, false)
	// A running monitor treats unreadable Wi-Fi as away, even on home Wi-Fi.
	phone.must("shell", "cmd", "location", "set-location-enabled", "false")
	phone.expectService(service, true)
	app.find("Location off · Wi-Fi name unavailable")
	app.wait("active monitoring with Location off", 15*time.Second, func() bool {
		ui, err := phone.adb("exec-out", "uiautomator", "dump", "/dev/tty")
		return err == nil && strings.Contains(ui, "Requested HomeTest on") && !strings.Contains(ui, "Monitoring paused")
	})
	phone.must("shell", "cmd", "location", "set-location-enabled", "true")
	phone.expectService(service, false)
	app.find("Connected")
	phone.must("shell", "input", "keyevent", "KEYCODE_HOME")
	phone.must("shell", "am", "kill", "com.wireguard.android")
	phone.must("shell", "am", "make-uid-idle", "com.wireguard.android")
	phone.must("shell", "input", "keyevent", "KEYCODE_SLEEP")
	phone.expectScreenOff()
	phone.setWiFi(false)
	phone.expectService(service, true)
	phone.must("shell", "svc", "wifi", "enable")
	phone.wait("Wi-Fi enabled", 20*time.Second, func() bool { return strings.Contains(phone.must("shell", "cmd", "wifi", "status"), "Wifi is enabled") })
	phone.must("shell", "cmd", "wifi", "connect-network", "AndroidWifi", "open")
	phone.expectWiFi(true)
	phone.expectService(service, false)
	phone.expectScreenOff()
	phone.must("shell", "input", "keyevent", "KEYCODE_WAKEUP")
	phone.must("shell", "wm", "dismiss-keyguard")

	// An edit takes effect immediately. Disabling must leave the active tunnel alone.
	app.open()
	app.tap("Activity log")
	app.find("Log settings")
	dump := phone.must("exec-out", "uiautomator", "dump", "/dev/tty")
	if !strings.Contains(dump, "Requested HomeTest on") {
		phone.must("shell", "input", "swipe", "380", "1050", "380", "550", "350")
		dump += phone.must("exec-out", "uiautomator", "dump", "/dev/tty")
	}
	for _, expected := range []string{"Requested HomeTest on", "Requested HomeTest off", "AndroidWifi"} {
		if !strings.Contains(dump, expected) {
			t.Fatalf("missing log detail %s", expected)
		}
	}
	app.tap("More actions")
	app.tap("Export diagnostics")
	app.tap("button3")
	app.tap("More actions")
	app.tap("Clear log")
	app.tap("button1")
	app.find("No activity yet")
	phone.must("shell", "input", "keyevent", "KEYCODE_BACK")
	app.tap("Manage AndroidWifi")
	app.tap("button1")
	phone.expectService(service, true)
	// Simulate a missing tunnel while the last request is still "on".
	phone.must("shell", "am", "start", "-W", "--activity-clear-top", "-n", "com.wireguard.android/.activity.MainActivity")
	wireGuardApp{phone}.disable()
	phone.expectService(service, false)
	app.open()
	// A list edit that leaves the target unchanged must respect manual control.
	app.tap("Add network")
	app.tap("AndroidWifi")
	phone.must("shell", "input", "keyevent", "KEYCODE_MOVE_END")
	phone.must("shell", "input", "text", "Guest")
	app.tap("button1")
	app.find("Manage AndroidWifiGuest")
	phone.expectService(service, false)
	app.tap("Manage AndroidWifiGuest")
	app.tap("button1")
	phone.expectService(service, false)
	app.tap("Retry now")
	phone.expectService(service, true)
	// Keep Home visible beyond the five-second check. Only the VPN changes.
	time.Sleep(6 * time.Second)
	app.find("Android reports a VPN connection.")
	phone.must("shell", "am", "force-stop", "com.wireguard.android")
	phone.expectService(service, false)
	app.find("No VPN detected")

	// Android requires an explicit launch after force-stop.
	phone.must("shell", "am", "start", "-W", "-n", "com.wireguard.android/.activity.MainActivity")
	app.open()
	app.tap("Retry now")
	phone.expectService(service, true)
	app.tap("Disable automation")
	app.tap("Add network")
	app.find("AndroidWifi")
	app.tap("button1")
	app.find("AndroidWifi")
	phone.expectService(service, true)
	// The rendered checklist can go stale before the tap.
	phone.must("shell", "cmd", "location", "set-location-enabled", "false")
	app.tap("Enable automation")
	app.find("Needs attention")
	phone.must("shell", "cmd", "location", "set-location-enabled", "true")
	app.tap("back")
	app.tap("Enable automation")
	app.find("Disable automation")
	phone.expectService(service, false)
	app.checkLocationRevocation()
	app.checkRestore()
}

type homeApp struct{ *androidDevice }

func installHome(d *androidDevice) homeApp {
	d.must("install", "../app/build/outputs/apk/debug/app-debug.apk")
	app := homeApp{d}
	app.launchSetup()
	return app
}

func (app homeApp) open() {
	app.must("shell", "am", "start", "-W", "-n", "io.github.jkager.wghome/.MainActivity")
	app.find("WG Home")
}

func (app homeApp) launchSetup() {
	app.must("shell", "am", "start", "-W", "-n", "io.github.jkager.wghome/.MainActivity")
	app.find("Setup checklist")
}

func (app homeApp) configure(tunnel string) {
	app.find("WireGuard battery usage")
	app.must("shell", "cmd", "deviceidle", "whitelist", "+com.wireguard.android")
	app.tap("Tunnel control")
	app.tap("permission_allow_button")
	app.tap("Precise location")
	app.tap("permission_allow_foreground_only_button")
	app.tap("Tunnel name")
	app.tap("Exact tunnel name")
	app.must("shell", "input", "text", tunnel)
	app.tap("button1")
	app.find("2 required steps left")
	app.tap("Remote control")
	app.tap("button1")
	app.find("1 required step left")
	app.tap("back")
	app.find("Setup checklist · 1 remaining")
	app.must("shell", "am", "force-stop", "io.github.jkager.wghome")
	app.launchSetup()
	app.tap("VPN approval")
	app.tap("button1")
	app.tap("Continue to WG Home")
	app.find("Setup checklist")
	app.tap("Add network")
	app.find("AndroidWifi")
	app.tap("button1")
	app.find("Manage AndroidWifi")
	app.tap("Enable automation")
	app.find("Disable automation")
}

func (d *androidDevice) expectScreenOff() {
	d.wait("screen off", 10*time.Second, func() bool {
		return strings.Contains(d.must("shell", "dumpsys", "power"), "mWakefulness=Asleep")
	})
}

// A sticky service restart after Android kills the process must tolerate lost permissions.
func (app homeApp) checkLocationRevocation() {
	const pkg = "io.github.jkager.wghome"
	const fine = "android.permission.ACCESS_FINE_LOCATION"
	const coarse = "android.permission.ACCESS_COARSE_LOCATION"
	app.must("shell", "input", "keyevent", "KEYCODE_HOME")
	starts := func() int {
		events := app.must("logcat", "-b", "events", "-d", "-s", "am_proc_start:I")
		return strings.Count(events, pkg+",started")
	}
	before := starts()
	app.must("shell", "pm", "revoke", pkg, fine)
	app.must("shell", "pm", "revoke", pkg, coarse)
	// Verify Android actually attempted a sticky restart before checking its outcome.
	app.wait("monitor process restart", 45*time.Second, func() bool { return starts() > before })
	time.Sleep(5 * time.Second)
	if strings.Contains(app.must("logcat", "-b", "events", "-d", "-s", "am_crash:I"), pkg) {
		app.t.Fatal("WG Home crashed after location access was revoked")
	}
	monitorRunning := func() bool {
		return strings.Contains(app.must("shell", "dumpsys", "activity", "services", pkg), "isForeground=true")
	}
	if monitorRunning() {
		app.t.Fatal("monitor still running without location permission")
	}
	app.launchSetup()
	app.find("Precise location")
	app.must("shell", "pm", "grant", pkg, coarse)
	app.must("shell", "pm", "grant", pkg, fine)
	app.tap("back")
	app.find("Disable automation")
	app.wait("monitor resumed after restoring location access", 30*time.Second, monitorRunning)
}

// Android's local test transport simulates a device transfer without a Google account.
func (app homeApp) checkRestore() {
	const pkg = "io.github.jkager.wghome"
	app.must("shell", "settings", "put", "secure", "backup_local_transport_parameters", "is_device_transfer=true")
	app.must("shell", "bmgr", "enable", "true")
	if !strings.Contains(app.must("shell", "bmgr", "list", "transports"), "* com.android.localtransport/.LocalTransport") {
		app.t.Fatal("expected local backup transport")
	}
	app.must("shell", "input", "keyevent", "KEYCODE_HOME")
	if !strings.Contains(app.must("shell", "bmgr", "backupnow", pkg), pkg+" with result: Success") {
		app.t.Fatal("backup failed")
	}
	app.must("shell", "pm", "clear", pkg)
	if !strings.Contains(app.must("shell", "bmgr", "restore", "1", pkg), "restoreFinished: 0") {
		app.t.Fatal("restore failed")
	}
	app.launchSetup()
	app.find("Remote control")
	app.tap("back")
	app.find("HomeTest")
	app.find("AndroidWifi")
	app.find("Enable automation")
	app.tap("Activity log")
	app.find("No activity yet")
}
