//go:build emulator

package e2e

import (
	"bytes"
	"context"
	"encoding/xml"
	"fmt"
	"net"
	"net/url"
	"os"
	"os/exec"
	"regexp"
	"strings"
	"testing"
	"time"
)

type androidDevice struct {
	t      *testing.T
	serial string
	done   <-chan error
}

func startEmulator(t *testing.T, visible bool) *androidDevice {
	dir := t.TempDir()
	t.Setenv("ANDROID_AVD_HOME", dir)
	name := fmt.Sprintf("wg-home-%d", os.Getpid())
	// Let the emulator allocate its own console/ADB pair, even for concurrent runs.
	socket := &net.UnixAddr{Name: dir + "/console.sock", Net: "unix"}
	console, err := net.ListenUnix("unix", socket)
	if err != nil {
		t.Fatal(err)
	}
	defer console.Close()
	d := &androidDevice{t: t}
	// Boot at 768x1280 and 320 dpi to avoid resizing the launcher during startup.
	create := exec.Command("avdmanager", "create", "avd", "-n", name, "-k", "system-images;android-37.0;default;x86_64", "-d", "Nexus 4")
	create.Stdin = strings.NewReader("no\n")
	if out, err := create.CombinedOutput(); err != nil {
		t.Fatalf("create AVD: %v: %s", err, out)
	}
	emu := exec.Command("emulator", "-avd", name, "-report-console", "unix:"+socket.Name, "-no-audio", "-no-snapshot", "-gpu", "software", "-no-boot-anim", "-accel", "on", "-cores", "2", "-memory", "3072", "-partition-size", "3072")
	if !visible {
		emu.Args = append(emu.Args, "-no-window")
	}
	var boot bytes.Buffer
	emu.Stdout, emu.Stderr = &boot, &boot
	if err := emu.Start(); err != nil {
		t.Fatal(err)
	}
	done := make(chan error, 1)
	d.done = done
	go func() { done <- emu.Wait(); close(done) }()
	t.Cleanup(func() {
		_ = emu.Process.Signal(os.Interrupt)
		select {
		case <-done:
		case <-time.After(12 * time.Second):
			_ = emu.Process.Kill()
			<-done
		}
	})
	t.Log("Booting disposable API 37 emulator")
	d.wait("Android boot", 3*time.Minute, func() bool {
		select {
		case err := <-done:
			// Only report startup failures before provisioning the peer.
			for _, line := range strings.Split(boot.String(), "\n") {
				if strings.Contains(line, "ERROR") || strings.Contains(line, "FATAL") || strings.Contains(line, "PANIC") || strings.Contains(line, "error while loading") {
					t.Log(line)
				}
			}
			t.Fatalf("emulator exited (%v), check KVM", err)
		default:
		}
		if d.serial == "" {
			console.SetDeadline(time.Now().Add(time.Second))
			conn, err := console.Accept()
			if err != nil {
				if os.IsTimeout(err) {
					return false
				}
				t.Fatal(err)
			}
			defer conn.Close()
			conn.SetReadDeadline(time.Now().Add(5 * time.Second))
			var port uint16
			if _, err := fmt.Fscan(conn, &port); err != nil {
				t.Fatalf("read emulator console port: %v", err)
			}
			d.serial = fmt.Sprintf("emulator-%d", port)
			t.Logf("Using %s", d.serial)
		}
		out, err := d.adb("shell", "getprop", "sys.boot_completed")
		return err == nil && out == "1"
	})
	actual, _, _ := strings.Cut(d.must("emu", "avd", "name"), "\n")
	if strings.TrimSpace(actual) != name {
		t.Fatalf("%s belongs to another device", d.serial)
	}
	if d.must("shell", "getprop", "ro.build.version.sdk") != "37" {
		t.Fatal("expected Android API 37")
	}
	// Slow, headless runners can lock the screen during first boot.
	d.must("shell", "settings", "put", "system", "screen_off_timeout", "600000")
	d.must("shell", "input", "keyevent", "KEYCODE_WAKEUP")
	d.must("shell", "wm", "dismiss-keyguard")
	for _, name := range []string{"window_animation_scale", "transition_animation_scale", "animator_duration_scale"} {
		d.must("shell", "settings", "put", "global", name, "0")
	}
	// The launcher can appear while system apps are still handling boot broadcasts.
	started := time.Now()
	if _, err := d.adbWithTimeout(2*time.Minute, "shell", "am", "wait-for-broadcast-idle"); err != nil {
		t.Fatalf("waiting for boot broadcasts after %s: %v", time.Since(started).Round(time.Second), err)
	}
	d.t.Logf("Boot broadcasts drained in %s", time.Since(started).Round(time.Millisecond))
	d.find(homeScreen)
	return d
}

const homeScreen = "workspace"

func (d *androidDevice) wait(label string, limit time.Duration, ready func() bool) {
	d.t.Helper()
	end := time.Now().Add(limit)
	for time.Now().Before(end) {
		if ready() {
			return
		}
		time.Sleep(500 * time.Millisecond)
	}
	d.t.Fatalf("timeout waiting for %s on %s", label, d.serial)
}

func (d *androidDevice) adb(args ...string) (string, error) {
	return d.adbWithTimeout(30*time.Second, args...)
}

func (d *androidDevice) adbWithTimeout(limit time.Duration, args ...string) (string, error) {
	ctx, cancel := context.WithTimeout(d.t.Context(), limit)
	defer cancel()
	out, err := exec.CommandContext(ctx, "adb", append([]string{"-s", d.serial}, args...)...).CombinedOutput()
	return strings.TrimSpace(string(out)), err
}

func (d *androidDevice) must(args ...string) string {
	d.t.Helper()
	out, err := d.adb(args...)
	if err != nil {
		d.t.Fatalf("adb %s: %v", strings.Join(args, " "), err)
	}
	return out
}

func (d *androidDevice) setWiFi(enabled bool) {
	action := "disable"
	if enabled {
		action = "enable"
	}
	d.must("shell", "svc", "wifi", action)
	d.expectWiFi(enabled)
}

func (d *androidDevice) expectWiFi(enabled bool) {
	transport := "MOBILE"
	if enabled {
		transport = "WIFI"
	}
	d.wait("default transport "+transport, 45*time.Second, func() bool {
		state := d.must("shell", "dumpsys", "connectivity")
		id := regexp.MustCompile(`Active default network: (\d+)`).FindStringSubmatch(state)
		return len(id) == 2 && regexp.MustCompile(`NetworkAgentInfo\{network\{`+id[1]+`\}.*ni\{`+transport+`.* CONNECTED`).MatchString(state)
	})
	d.t.Log("Default transport:", transport)
}

func (d *androidDevice) expectService(e endpoint, up bool) {
	d.t.Helper()
	d.wait(fmt.Sprintf("VPN connected=%t", up), 30*time.Second, func() bool {
		state := d.must("shell", "dumpsys", "connectivity")
		return strings.Contains(state, "VPN CONNECTED extra: VPN:com.wireguard.android") == up
	})
	service, err := url.Parse(e.url)
	if err != nil {
		d.t.Fatal(err)
	}
	probe := fmt.Sprintf(`printf 'GET %s HTTP/1.0\r\nHost: %s\r\n\r\n' | nc -w 3 -W 3 %s %s`, service.Path, service.Hostname(), service.Hostname(), service.Port())
	d.wait(fmt.Sprintf("service reachable=%t", up), 30*time.Second, func() bool {
		out, err := d.adb("shell", probe)
		if err != nil && (out == "nc: Timeout" || out == "nc: connect: Connection refused") {
			return !up
		}
		if err != nil {
			d.t.Fatalf("Android HTTP probe failed (expected reachable=%t): %v", up, err)
		}
		_, body, _ := strings.Cut(out, "\r\n\r\n")
		if !strings.HasPrefix(out, "HTTP/1.0 200 ") || body != e.challenge {
			d.t.Fatal("unexpected response from test service")
		}
		if !up {
			d.t.Fatal("private service reachable without VPN")
		}
		return true
	})
	d.t.Logf("Verified VPN and service reachable=%t", up)
}

type node struct {
	ID          string `xml:"resource-id,attr"`
	Description string `xml:"content-desc,attr"`
	Text        string `xml:"text,attr"`
	Bounds      string `xml:"bounds,attr"`
	Children    []node `xml:"node"`
}

func (n node) find(selector string) string {
	if n.Text == selector || n.Description == selector || strings.HasSuffix(n.ID, "/"+selector) {
		return n.Bounds
	}
	for _, child := range n.Children {
		if b := child.find(selector); b != "" {
			return b
		}
	}
	return ""
}

func (d *androidDevice) find(selector string) string { return d.waitForElement(selector, "") }

// Advance only while the expected prerequisite button is on screen.
// Never repeat an action that toggles the VPN.
func (d *androidDevice) waitForElement(selector, prerequisite string) string {
	d.t.Helper()
	var bounds string
	var lastIDs []string
	allowStartupWait := selector == homeScreen
	timeout := 50 * time.Second
	if allowStartupWait {
		timeout = 2 * time.Minute
	}
	defer func() {
		if bounds == "" {
			d.t.Logf("Last visible resource IDs: %v", lastIDs)
		}
	}()
	d.wait("UI element "+selector, timeout, func() bool {
		dump, err := d.adb("exec-out", "uiautomator", "dump", "/dev/tty")
		var root node
		if err != nil || xml.Unmarshal([]byte(dump), &root) != nil {
			return false
		}
		lastIDs = regexp.MustCompile(`resource-id="[^"]+"`).FindAllString(dump, 30)
		if button := root.find("aerr_wait"); button != "" {
			events, err := d.adb("logcat", "-b", "events", "-d", "-v", "threadtime", "-v", "epoch", "-s", "am_anr:I")
			if err != nil {
				events = ""
			}
			d.t.Logf("While waiting for %s, latest Android ANR event: %s", selector, latestANR(events))
			if !allowStartupWait {
				d.t.Fatal("Android reported an unresponsive app while waiting for " + selector)
			}
			d.tapBounds("Android: wait for home screen before installing WireGuard", button)
			return false
		}
		bounds = root.find(selector)
		if bounds == "" && prerequisite != "" {
			if button := root.find(prerequisite); button != "" {
				d.tapBounds(prerequisite, button)
			}
		}
		return bounds != ""
	})
	return bounds
}

func (d *androidDevice) tap(selector string) {
	d.tapBounds(selector, d.find(selector))
}

func (d *androidDevice) tapBounds(selector, bounds string) {
	var l, t, r, b int
	if _, err := fmt.Sscanf(bounds, "[%d,%d][%d,%d]", &l, &t, &r, &b); err != nil {
		d.t.Fatal(err)
	}
	d.t.Log("Tapping", selector)
	d.must("shell", "input", "tap", fmt.Sprint((l+r)/2), fmt.Sprint((t+b)/2))
}
