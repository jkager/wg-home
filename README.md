# WG Home

WG Home is a planned Android companion for the official WireGuard app.
Its goal is to keep home services reachable at the same addresses at home
and away. There is no Android app or installable APK yet.

With automation enabled, an exact, case-sensitive match against any saved
home Wi-Fi name requests the configured tunnel **down**. Every other state,
including an unknown SSID or no Wi-Fi, requests it **up**. Disabling
automation leaves the tunnel alone.

A home SSID is a convenience signal. Names can be copied, and connecting
to Wi-Fi does not prove that home services are reachable. Switching takes
time. This app cannot guarantee uninterrupted connectivity or prevent leaks.

## Privacy and development

WireGuard keeps the VPN keys and handles routing. The companion should
need no internet permission, analytics, or access to tunnel configuration.
Android may restrict SSID visibility. Test permission loss explicitly.

The test infrastructure exercises the official WireGuard app against a
disposable local peer. Automatic SSID-based switching is still to come.

## Terms

- **Home SSID** means a saved Wi-Fi network name where direct access is expected.
- **Tunnel** means the named connection managed by the official WireGuard app.
- **Test endpoint** means a temporary peer hosting a tunnel-only service.

## Run the endpoint tests

[GitHub Actions](https://github.com/jkager/wg-home/actions/workflows/endpoint.yml)
runs the Go and Android suites in separate jobs on pushes to
`main`, pull requests and manual runs.

On Linux with Go 1.26 or newer, run the following as a regular user.

```sh
cd e2e
go mod verify
go test -count=1 -v ./...
```

The first build downloads pinned modules. The tests need only local UDP
sockets. No Docker, kernel WireGuard interface, Android SDK, or home
network credentials are required. Use `go test -race -count=1 ./...`
to check concurrent access with a race-enabled Go toolchain.

Each test starts its own wireguard-go peers on ephemeral IPv4 loopback
ports. The HTTP listener lives inside the server's userspace IP stack.
The positive test fetches a fresh challenge through the client's stack
and then checks that the server port was released. The negative test
changes the client's key and expects the connection attempt to time out.
Keys live in memory only. Go runs cleanup when each test ends.

## Run the Android 17 test

From the repository root on Linux with KVM and Go, run

```sh
./e2e/run-android.sh
```

The test creates a fresh Android 17 device on emulator port 5580. It
imports a disposable peer into WireGuard 1.0.20260315, accepts the VPN
prompt and checks the private service on Wi-Fi, simulated mobile data
and Wi-Fi again. It checks that the service is unreachable before and
after the tunnel. It runs without a phone or home VPN.

See [Android prerequisites and test notes](e2e/README.md) for SDK setup,
isolation and failure diagnostics.
