//go:build emulator

package e2e

import (
	"context"
	"fmt"
	"os"
	"os/exec"
	"path/filepath"
	"regexp"
	"strings"
	"testing"
	"time"
)

type androidDevice struct {
	t      *testing.T
	serial string
}

func startEmulator(t *testing.T) androidDevice {
	dir := t.TempDir()
	t.Setenv("ANDROID_AVD_HOME", dir)
	name := fmt.Sprintf("wg-home-%d", os.Getpid())
	d := androidDevice{t, "emulator-5580"}
	create := exec.Command("avdmanager", "create", "avd", "-n", name, "-k", "system-images;android-37.0;default;x86_64", "-d", "pixel_7")
	create.Stdin = strings.NewReader("no\n")
	if out, err := create.CombinedOutput(); err != nil {
		t.Fatalf("create AVD: %v: %s", err, out)
	}
	log, err := os.Create(filepath.Join(dir, "boot.log"))
	if err != nil {
		t.Fatal(err)
	}
	defer log.Close()
	emu := exec.Command("emulator", "-avd", name, "-port", "5580", "-no-window", "-no-audio", "-no-snapshot", "-gpu", "software", "-no-boot-anim", "-accel", "on", "-cores", "2", "-memory", "2048")
	emu.Stdout, emu.Stderr = log, log
	if err := emu.Start(); err != nil {
		t.Fatal(err)
	}
	done := make(chan error, 1)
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
			t.Fatalf("emulator exited (%v), check KVM and port 5580", err)
		default:
		}
		out, err := d.adb("shell", "getprop", "sys.boot_completed")
		return err == nil && out == "1"
	})
	if !strings.HasPrefix(d.must("emu", "avd", "name"), name+"\r\n") {
		t.Fatal("port 5580 belongs to another device")
	}
	if d.must("shell", "getprop", "ro.build.version.sdk") != "37" {
		t.Fatal("expected Android API 37")
	}
	return d
}

func (d androidDevice) wait(label string, limit time.Duration, ready func() bool) {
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

func (d androidDevice) adb(args ...string) (string, error) {
	ctx, cancel := context.WithTimeout(d.t.Context(), 30*time.Second)
	defer cancel()
	out, err := exec.CommandContext(ctx, "adb", append([]string{"-s", d.serial}, args...)...).CombinedOutput()
	return strings.TrimSpace(string(out)), err
}

func (d androidDevice) must(args ...string) string {
	d.t.Helper()
	out, err := d.adb(args...)
	if err != nil {
		d.t.Fatalf("adb %s: %v", strings.Join(args, " "), err)
	}
	return out
}

func (d androidDevice) setWiFi(enabled bool) {
	action := "disable"
	if enabled {
		action = "enable"
	}
	d.must("shell", "svc", "wifi", action)
	d.expectWiFi(enabled)
}

func (d androidDevice) expectWiFi(enabled bool) {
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

func (d androidDevice) expectService(e endpoint, up bool) {
	d.t.Helper()
	d.wait(fmt.Sprintf("VPN connected=%t", up), 30*time.Second, func() bool {
		state := d.must("shell", "dumpsys", "connectivity")
		return strings.Contains(state, "VPN CONNECTED extra: VPN:com.wireguard.android") == up
	})
	d.wait(fmt.Sprintf("service reachable=%t", up), 30*time.Second, func() bool {
		out, err := d.adb("shell", `printf 'GET /health HTTP/1.0\r\nHost: 10.77.0.1\r\n\r\n' | nc -w 3 -W 3 10.77.0.1 8080`)
		if err != nil && out == "nc: Timeout" {
			return !up
		}
		if err != nil {
			d.t.Fatalf("HTTP probe failed: %v", err)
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
