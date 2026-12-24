//go:build emulator

package e2e

import (
	"bytes"
	"image/png"
	"os/exec"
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
	app.tap("Add network")
	app.tap("Wi-Fi name (SSID)")
	app.must("shell", "input", "text", "Example")
	app.tap("button1")
	app.tap("Activity log")
	app.find("Home Wi-Fi list changed")
	app.tap("Log settings")
	app.tap("keep")
	app.tap("Keep forever")
	app.tap("button1")
	app.tap("Log settings")
	app.find("Keep until cleared")
	app.tap("keep")
	app.tap("Keep forever")
	app.tap("minutes")
	app.must("shell", "input", "text", "1")
	app.must("shell", "input", "keyevent", "KEYCODE_BACK")
	app.tap("button1")
	app.tap("Log settings")
	app.find("Keep for 0d 0h 1m")
	app.tap("button1")
	app.tap("back")
	time.Sleep(time.Minute)
	app.tap("Activity log")
	app.find("No activity yet")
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
