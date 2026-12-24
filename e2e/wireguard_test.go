//go:build emulator

package e2e

import (
	"encoding/base64"
	"encoding/xml"
	"fmt"
	"os"
	"path/filepath"
	"strings"
	"time"
)

type wireGuardApp struct{ androidDevice }

func installWireGuard(d androidDevice, p peer) wireGuardApp {
	if !strings.Contains(d.must("install", os.Getenv("WG_APK")), "Success") {
		d.t.Fatal("WireGuard install failed")
	}
	d.must("shell", "am", "start", "-n", "com.wireguard.android/.activity.MainActivity")
	enc := base64.StdEncoding.EncodeToString
	cfg := fmt.Sprintf("[Interface]\nPrivateKey = %s\nAddress = %s/32\n\n[Peer]\nPublicKey = %s\nAllowedIPs = %s/32\nEndpoint = 10.0.2.2:%d\n", enc(p.key.Bytes()), p.local, enc(p.remoteKey.Bytes()), p.allowed, p.remote.Port())
	path := filepath.Join(d.t.TempDir(), "HomeTest.conf")
	if err := os.WriteFile(path, []byte(cfg), 0600); err != nil {
		d.t.Fatal(err)
	}
	const dest = "/sdcard/Download/HomeTest.conf"
	d.must("push", path, dest)
	d.must("shell", "am", "broadcast", "-a", "android.intent.action.MEDIA_SCANNER_SCAN_FILE", "-d", "file://"+dest)
	d.tap("create_fab")
	d.tap("Import from file or archive")
	d.tap("HomeTest.conf")
	d.find("HomeTest")
	d.must("shell", "rm", dest)
	d.t.Log("Imported disposable WireGuard peer")
	return wireGuardApp{d}
}

func (w wireGuardApp) enable()  { w.tap("tunnel_switch"); w.tap("OK") }
func (w wireGuardApp) disable() { w.tap("tunnel_switch") }

type node struct {
	ID     string `xml:"resource-id,attr"`
	Text   string `xml:"text,attr"`
	Bounds string `xml:"bounds,attr"`
}

func (d androidDevice) find(selector string) string {
	var bounds string
	d.wait("UI element "+selector, 35*time.Second, func() bool {
		dump, err := d.adb("exec-out", "uiautomator", "dump", "/dev/tty")
		if err != nil {
			return false
		}
		dec := xml.NewDecoder(strings.NewReader(dump))
		for {
			tok, err := dec.Token()
			if err != nil {
				return false
			}
			start, ok := tok.(xml.StartElement)
			if !ok || start.Name.Local != "node" {
				continue
			}
			var n node
			for _, a := range start.Attr {
				switch a.Name.Local {
				case "resource-id":
					n.ID = a.Value
				case "text":
					n.Text = a.Value
				case "bounds":
					n.Bounds = a.Value
				}
			}
			if n.Text == selector || strings.HasSuffix(n.ID, "/"+selector) {
				bounds = n.Bounds
				return true
			}
		}
	})
	return bounds
}

func (d androidDevice) tap(selector string) {
	var l, t, r, b int
	if _, err := fmt.Sscanf(d.find(selector), "[%d,%d][%d,%d]", &l, &t, &r, &b); err != nil {
		d.t.Fatal(err)
	}
	d.must("shell", "input", "tap", fmt.Sprint((l+r)/2), fmt.Sprint((t+b)/2))
}
