//go:build emulator

package e2e

import (
	"bytes"
	"image/png"
	"os/exec"
	"regexp"
	"strings"
	"testing"
	"time"
)

func TestHistory(t *testing.T) {
	phone := startEmulator(t, false)
	app := installHome(phone)
	app.tap("back")
	for _, mode := range []string{"yes", "no"} {
		app.must("shell", "cmd", "uimode", "night", mode)
		app.find("Activity log")
		app.expectTheme(mode)
		app.tap("Activity log")
		app.find("Log settings")
		app.expectTheme(mode)
		app.tap("back")
	}
	// A deliberate one-minute window tests the real clock and SQLite expiry.
	app.expectWiFi(true)
	app.tap("Add network")
	app.tap("Wi-Fi name (SSID)")
	app.must("shell", "input", "text", "Example")
	app.tap("button1")
	app.tap("Activity log")
	app.find("Log settings")
	ip := regexp.MustCompile(`inet ([0-9.]+)/`).FindStringSubmatch(app.must("shell", "ip", "-4", "addr", "show", "wlan0"))
	if len(ip) != 2 {
		t.Fatal("missing emulator Wi-Fi address")
	}
	app.wait("activity with the device IP address", 10*time.Second, func() bool {
		dump, err := app.adb("exec-out", "uiautomator", "dump", "/dev/tty")
		return err == nil && strings.Contains(dump, "Home Wi-Fi list changed") && strings.Contains(dump, ip[1])
	})
	app.tap("More actions")
	app.tap("Export diagnostics")
	app.expectIPDisclosure("export dialog")
	app.must("shell", "input", "keyevent", "KEYCODE_BACK")
	app.tap("Log settings")
	app.expectIPDisclosure("log settings")
	app.tap("keep")
	app.tap("Keep forever")
	app.tap("button1")
	app.tap("Log settings")
	app.find("Keep until cleared")
	app.shortenFromForever()
	app.tap("Log settings")
	app.find("Keep for 0d 0h 1m")
	app.tap("button1")
	app.tap("back")
	time.Sleep(time.Minute)
	app.tap("Activity log")
	app.find("No activity yet")
	app.checkDeletionFailures()
}

func (app homeApp) expectIPDisclosure(dialog string) {
	app.wait("IP disclosure in "+dialog, 10*time.Second, func() bool {
		dump, err := app.adb("exec-out", "uiautomator", "dump", "/dev/tty")
		return err == nil && strings.Contains(dump, "IP addresses")
	})
}

func (app homeApp) shortenFromForever() {
	app.tap("keep")
	app.tap("Keep forever")
	app.tap("minutes")
	app.must("shell", "input", "text", "1")
	app.must("shell", "input", "keyevent", "KEYCODE_BACK")
	app.tap("button1")
}

func (app homeApp) checkDeletionFailures() {
	// Keep the app's settings writable but make reopening the database fail.
	app.tap("Log settings")
	app.tap("keep")
	app.tap("Keep forever")
	app.tap("button1")
	// Leave the activity so pending preference writes finish before process death.
	app.tap("Log settings")
	app.find("Keep until cleared")
	app.tap("button1")
	app.tap("back")
	app.find("Activity log")
	const pkg = "io.github.jkager.wghome"
	app.must("shell", "am", "force-stop", pkg)
	app.must("shell", "run-as", pkg, "chmod", "000", "databases")
	defer app.must("shell", "run-as", pkg, "chmod", "700", "databases")
	app.launchSetup()
	app.tap("back")
	app.tap("Activity log")
	app.find("Cannot access the activity log")
	app.tap("More actions")
	app.tap("Clear log")
	app.tap("button1")
	app.find("Could not clear the activity log. Try again.")
	app.tap("button1")
	app.tap("Log settings")
	app.shortenFromForever()
	app.find("Could not remove expired entries. WG Home will retry when you open the log.")
}

func (app homeApp) expectTheme(mode string) {
	data, err := exec.Command("adb", "-s", app.serial, "exec-out", "screencap", "-p").Output()
	if err != nil {
		app.t.Fatal(err)
	}
	frame, err := png.Decode(bytes.NewReader(data))
	if err != nil {
		app.t.Fatal(err)
	}
	_, green, _, _ := frame.At(5, frame.Bounds().Dy()/2).RGBA()
	if (green < 0x8000) != (mode == "yes") {
		app.t.Fatalf("screen background does not follow night mode %s", mode)
	}
}
