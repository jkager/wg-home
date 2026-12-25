# WG Home

WG Home keeps home services within reach by controlling one tunnel in the
official WireGuard app. It targets Android 17 (API 37) and WireGuard
1.0.20260315. Download the [signed APK](https://github.com/jkager/wg-home/releases/latest)
and install it over the previous release to keep your settings. Both
screens follow the phone’s light or dark theme.

| When automation is enabled | Request |
| --- | --- |
| Connected Wi-Fi name exactly matches a saved name | Turn the tunnel off |
| Other Wi-Fi, no Wi-Fi or unreadable name | Turn the tunnel on |
| Edit the home network list | Recheck the connection and send only if the target changes |

Names are case-sensitive and spaces matter. An empty list means the
tunnel is requested on everywhere. A 1.5-second grace period on Wi-Fi
loss allows for handoffs. A new Wi-Fi connection is evaluated as soon
as Android supplies its details. Disabling automation leaves the tunnel
alone. Changing the tunnel name pauses automation.

## Setup

1. Install [WireGuard](https://www.wireguard.com/install/) and configure
   a working tunnel. Connect once and approve Android’s VPN prompt.
   Confirm that your home services work over mobile data.
2. In WireGuard, open **Settings → Advanced → Allow remote control apps**.
3. Open WG Home. **Setup checklist** opens when any required step is
   missing. Allow tunnel control and precise location. Keep Android
   Location on. Set **WireGuard → App battery usage → Unrestricted**.
   This allows WireGuard to start its VPN service when idle.
4. Enter the exact tunnel name. Confirm remote control and VPN approval
   manually after checking them in WireGuard. WG Home checks the name
   format only. It cannot list tunnels or read these WireGuard settings.
5. Choose **Continue to WG Home**, then **Add network**. Save the current
   Wi-Fi name or type a different one. Tap a saved network to remove it.
   Turn on **Automatic switching**.

Back always opens Home from the checklist. The checklist icon shows a red
count of missing requirements. Recommendations do not affect that count.
After you tap **Continue to WG Home**, the completion card stays hidden
on this device. If WG Home detects a missing requirement, the card
returns when all required steps are complete again. Using Back instead keeps the
card available for your next visit.
The version, version code and UTC build time are at the bottom of the
checklist and in exported diagnostics.

**Updates and restarts** preserve the automatic switching preference.
For automatic restart, grant **Location → Allow all the time**. Without
that permission, open WG Home after a reboot or update to resume monitoring.
Allow notifications for status and restart reminders. When upgrading from
v0.1.0, complete the two new confirmations. An already enabled monitor
continues to use the saved tunnel while confirmation is pending.

If you turn Location off while monitoring, WG Home treats Wi-Fi as unreadable
and requests the tunnel on. Starting a stopped monitor requires Location.

The status line reports the request. WireGuard does not send an
acknowledgment. If nothing happens, check the exact name, remote control
setting, permissions and the tunnel in WireGuard. The app does not poll
WireGuard or override manual changes continuously.

## Activity log and troubleshooting

Recording is on by default for seven days. Open **Activity log → Log settings** and tap
the retention button to set days, hours and minutes. Select **Keep forever** to keep
entries until you clear them. Shortening the duration removes old events.
Android may defer background cleanup while asleep. The app also removes
expired entries before display or export and on new activity. Unchecking
**Record activity** stops new entries. Use **More actions → Clear log** to delete history.

If the tunnel fails to start, wait at least five seconds, check WireGuard
and tap **Retry now** in WG Home. This checks Wi-Fi again and resends the
current request. Automatic repeat requests are suppressed to allow manual
control. The log shows the SSID and access point address (BSSID) when
available, the requested tunnel and the default network before a command
and about five seconds later. A newer command supersedes the pending check.
Each new entry includes the IPv4 and IPv6 addresses Android reports for
WG Home’s default network at that moment, or “unavailable” during a
disconnect. This can be the VPN address while connected. WG Home skips
loopback and link-local addresses and never contacts an IP lookup service.
VPN visibility is specific to WG Home. Another VPN or an app exclusion
can make this different from the state of the intended WireGuard tunnel.

**Activity log → More actions → Export diagnostics** offers **Save file** or **Copy**.
Both include the latest 100 entries with UTC timestamps, app versions,
permissions and current network state. The screen uses local time.
**These reports contain real network names, access point addresses, IP
addresses and tunnel names.** Review them before sharing. Clearing history
does not delete files or clipboard copies.

## Moving to another phone

Android can restore the saved tunnel name, home Wi-Fi list and logging
preferences through device transfer or an eligible encrypted backup.
Availability depends on the device, installer and backup provider.
History, monitoring state and last request stay out of backups. Configure
the actual tunnel separately in WireGuard, check permissions and enable
automation on the new phone. Manual confirmations are device-specific.

## Limits

The app never tests whether a home service is reachable. A copied SSID can
cause the same decision as your home network. Choose only networks where
direct access works. WireGuard owns the keys, routing and DNS. Transitions
can interrupt connections. There is no kill switch or leak prevention.
See [security and permissions](SECURITY.md).

## Try the UI locally

From the repository root, run

```sh
./gradlew preview
```

Leave the window alone until the terminal says **Preview ready**. The test fixture installs
both apps in a disposable Android 17 emulator, imports the temporary
**HomeTest** tunnel, approves VPN access and enables remote control.
It checks the tunnel, turns it off and opens WG Home for you.

Complete the checklist for **HomeTest**, use **Add network** to save
**AndroidWifi**, then turn on automatic switching. Switch Wi-Fi off and
back on in Android Quick Settings. Check the tunnel switch in WireGuard
and the request in WG Home. Only the test service is routed through
the disposable peer.

Gradle builds the debug APK and starts the Go fixture. The Go process
creates the WireGuard peer in memory and listens on a random loopback
UDP port. The emulator reaches it through 10.0.2.2. No Docker, root
access, production keys or separate server command are needed.

Keep the terminal running. Close the emulator window to stop the peer
and discard the temporary device. The next run starts fresh. Android
selects a free emulator port for each session. See the
[prerequisites](e2e/README.md).

## Build and test

Run these commands from the repository root using the included Gradle
wrapper. No system Gradle installation is needed.

| Command | What it does |
| --- | --- |
| `./gradlew tasks` | List available tasks. |
| `./gradlew preview` | Build and open the interactive emulator with a live test peer. |
| `./gradlew e2e` | Build and run the complete headless Android switching test. |
| `./gradlew goTest` | Run the Go peer tests with race detection and no emulator. |
| `./gradlew test` | Run Kotlin unit tests. |
| `./gradlew lint` | Run Android Lint. |
| `./gradlew assembleDebug` | Build `app/build/outputs/apk/debug/app-debug.apk`. |
| `./gradlew goTest test lint assembleDebug` | Run the fast checks and build the app. |

Use JDK 21, the Android 17 SDK and build tools 37.0.0. Set
`ANDROID_HOME` and `JAVA_HOME` to their installation directories.
You can also specify `sdk.dir` in the untracked `local.properties`.
On Linux the wrapper uses `~/Android/JDK` if present when `JAVA_HOME`
is unset. The Go and emulator tasks also need Go 1.26 or newer.
See the [emulator setup and verification log](e2e/README.md).

[GitHub Actions](https://github.com/jkager/wg-home/actions/workflows/endpoint.yml)
runs on pull requests, pushes to main, version tags and manual dispatch.
The debug build, Go race tests and Android checks start in parallel.
Once the debug APK is ready, connectivity and history tests each run
on a fresh emulator. CI caches Gradle dependencies, Go modules and Go
build output. Both emulator suites run on every build.

On version tags, a separate job signs and publishes the release
APK after all checks pass. It uses no build caches and only this job
receives the signing credentials.

The debug APK is a test artifact. Disposable CI signing keys can differ
between runs. Use a consistently signed release for long-term installation.

## License

[MIT](LICENSE)
