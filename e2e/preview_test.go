//go:build emulator

package e2e

import (
	"os"
	"os/signal"
	"testing"
)

// TestPreview keeps the real fixture alive for interaction, without driving WG Home.
func TestPreview(t *testing.T) {
	if os.Getenv("WG_HOME_PREVIEW") != "1" {
		t.Skip("use ./e2e/run-android.sh --preview")
	}
	app, _ := prepareHome(t, true)
	t.Log("Preview ready. Tunnel: HomeTest. Wi-Fi: AndroidWifi. Close the emulator to finish.")
	interrupt := make(chan os.Signal, 1)
	signal.Notify(interrupt, os.Interrupt)
	defer signal.Stop(interrupt)
	select {
	case <-app.done:
	case <-interrupt:
	}
}
