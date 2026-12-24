//go:build emulator

package e2e

import "testing"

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
	// Both Android dialogs have the same button ID. Wait for the app
	// to reappear instead of assuming exactly two taps were delivered.
	app.waitForElement("Disable automation", "permission_allow_button")
}
