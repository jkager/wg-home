//go:build emulator

package e2e

import "testing"

func TestWireGuardConnectivity(t *testing.T) {
	service := startEndpoint(t)
	phone := startEmulator(t)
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
	app := installHome(phone)
	app.configure("HomeTest")
	phone.must("shell", "input", "keyevent", "KEYCODE_HOME")
	phone.setWiFi(false)
	phone.expectService(service, true)
	phone.setWiFi(true)
	phone.expectService(service, false)

	// An edit takes effect immediately. Disabling must leave the active tunnel alone.
	app.open()
	app.tap("Remove AndroidWifi")
	phone.expectService(service, true)
	app.tap("Disable automation")
	app.tap("Add current Wi-Fi")
	app.find("AndroidWifi")
	phone.expectService(service, true)
}

type homeApp struct{ *androidDevice }

func installHome(d *androidDevice) homeApp {
	d.must("install", "../app/build/outputs/apk/debug/app-debug.apk")
	app := homeApp{d}
	app.open()
	return app
}

func (app homeApp) open() {
	app.must("shell", "am", "start", "-W", "-n", "io.github.jkager.wghome/.MainActivity")
	app.find("WG Home")
}

func (app homeApp) configure(tunnel string) {
	app.tap("tunnel")
	app.must("shell", "input", "text", tunnel)
	app.must("shell", "input", "keyevent", "KEYCODE_ENTER")
	app.tap("Add current Wi-Fi")
	app.tap("permission_allow_foreground_only_button")
	app.find("AndroidWifi")
	app.tap("Enable automation")
	app.tap("permission_allow_button") // WireGuard control
	app.tap("permission_allow_button") // Notifications
	app.find("Disable automation")
}
