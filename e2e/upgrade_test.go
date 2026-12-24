//go:build emulator

package e2e

import (
	"os"
	"testing"
)

// Use two APKs signed by the same key on a fresh, disposable device.
func TestUpgrade(t *testing.T) {
	old, next := os.Getenv("WG_OLD_APK"), os.Getenv("WG_NEW_APK")
	if old == "" || next == "" {
		t.Skip("set WG_OLD_APK and WG_NEW_APK")
	}
	service := startEndpoint(t)
	phone := startEmulator(t, false)
	wg := installWireGuard(phone, service.client)
	wg.allowRemoteControl()
	phone.must("install", old)
	app := homeApp{phone}
	app.open()
	app.configure("HomeTest")
	app.tap("Disable automation")
	phone.must("install", "-r", next)
	app.open()
	app.find("AndroidWifi")
	app.find("HomeTest")
	app.find("Enable automation")
	app.tap("Activity log")
	app.find("Record activity")
}
