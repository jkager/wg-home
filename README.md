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

The first development target is a disposable local WireGuard peer for
automated tests. Local debug builds and emulator tests will precede
signed APK releases through GitHub Actions.

## Terms

- **Home SSID** means a saved Wi-Fi network name where direct access is expected.
- **Tunnel** means the named connection managed by the official WireGuard app.
- **Test endpoint** means a temporary peer hosting a tunnel-only service.
