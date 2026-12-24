//go:build emulator

package e2e

import "testing"

func TestWireGuardConnectivity(t *testing.T) {
	service := startEndpoint(t)
	phone := startEmulator(t)
	wg := installWireGuard(phone, service.client)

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
}
