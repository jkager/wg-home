//go:build emulator

package e2e

import (
	"encoding/base64"
	"fmt"
	"os"
	"path/filepath"
	"strings"
)

type wireGuardApp struct{ *androidDevice }

func installWireGuard(d *androidDevice, p peer) wireGuardApp {
	if !strings.Contains(d.must("install", os.Getenv("WG_APK")), "Success") {
		d.t.Fatal("WireGuard install failed")
	}
	d.must("shell", "am", "start", "-W", "-n", "com.wireguard.android/.activity.MainActivity")
	enc := base64.StdEncoding.EncodeToString
	cfg := fmt.Sprintf("[Interface]\nPrivateKey = %s\nAddress = %s/32\n\n[Peer]\nPublicKey = %s\nAllowedIPs = %s/32\nEndpoint = 10.0.2.2:%d\n", enc(p.key.Bytes()), p.local, enc(p.remoteKey.Bytes()), p.allowed, p.remote.Port())
	path := filepath.Join(d.t.TempDir(), "HomeTest.conf")
	if err := os.WriteFile(path, []byte(cfg), 0600); err != nil {
		d.t.Fatal(err)
	}
	const dest = "/sdcard/Download/HomeTest.conf"
	d.must("push", path, dest)
	if err := os.Remove(path); err != nil {
		d.t.Fatal(err)
	}
	d.must("shell", "am", "broadcast", "-a", "android.intent.action.MEDIA_SCANNER_SCAN_FILE", "-d", "file://"+dest)
	const importFile = "Import from file or archive"
	d.tapBounds(importFile, d.waitForElement(importFile, "create_fab"))
	d.tap("HomeTest.conf")
	d.find("HomeTest")
	d.must("shell", "rm", dest)
	d.t.Log("Imported disposable WireGuard peer")
	return wireGuardApp{d}
}

func (w wireGuardApp) enable() {
	w.tap("tunnel_switch")
	w.find("Connection request")
	w.tap("OK")
}
func (w wireGuardApp) disable() { w.tap("tunnel_switch") }

func (w wireGuardApp) allowRemoteControl() {
	w.tap("menu_settings")
	w.tap("Advanced")
	w.tap("Allow remote control apps")
	w.find("External apps may toggle tunnels (advanced)")
}
