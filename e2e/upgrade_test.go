//go:build emulator

package e2e

import (
	"os"
	"strings"
	"testing"
	"time"
)

// Exercise an enabled v0.1.0 installation with the same signer as the new APK.
func TestUpgrade(t *testing.T) {
	old, next := os.Getenv("WG_OLD_APK"), os.Getenv("WG_NEW_APK")
	if old == "" || next == "" {
		t.Skip("set WG_OLD_APK and WG_NEW_APK")
	}
	for _, mode := range []string{"foreground", "background"} {
		t.Run(mode, func(t *testing.T) {
			service := startEndpoint(t)
			phone := startEmulator(t, false)
			wg := installWireGuard(phone, service.client)
			wg.enable()
			phone.expectService(service, true)
			wg.disable()
			phone.expectService(service, false)
			wg.allowRemoteControl()
			phone.must("shell", "cmd", "deviceidle", "whitelist", "+com.wireguard.android")
			phone.must("install", old)
			app := homeApp{phone}
			app.open()
			app.tap("tunnel")
			app.must("shell", "input", "text", "HomeTest")
			app.must("shell", "input", "keyevent", "KEYCODE_ENTER")
			app.tap("Add current Wi-Fi")
			app.tap("permission_allow_foreground_only_button")
			app.find("AndroidWifi")
			app.tap("Enable automation")
			app.waitForElement("Disable automation", "permission_allow_button")
			if mode == "background" {
				phone.must("shell", "pm", "grant", "io.github.jkager.wghome", "android.permission.ACCESS_BACKGROUND_LOCATION")
			}
			phone.must("shell", "input", "keyevent", "KEYCODE_HOME")
			phone.must("install", "-r", next)
			if mode == "background" {
				phone.wait("automatic restart after update", 30*time.Second, func() bool {
					return strings.Contains(phone.must("shell", "dumpsys", "activity", "services", "io.github.jkager.wghome"), "isForeground=true")
				})
			}
			phone.must("shell", "am", "start", "-W", "-n", "io.github.jkager.wghome/.MainActivity")
			app.find("Setup checklist")
			app.tap("back")
			app.find("Disable automation")
			app.find("HomeTest")
			app.find("AndroidWifi")
			phone.setWiFi(false)
			phone.expectService(service, true)
		})
	}
}
