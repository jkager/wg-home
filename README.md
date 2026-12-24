# WG Home

WG Home keeps home services within reach by controlling one tunnel in the
official WireGuard app. It targets Android 17 (API 37) and WireGuard
1.0.20260315. This is a development build tested on an emulator.

| When automation is enabled | Request |
| --- | --- |
| Connected Wi-Fi name exactly matches a saved name | Turn the tunnel off |
| Other Wi-Fi, no Wi-Fi or unreadable name | Turn the tunnel on |
| Edit the home network list | Recheck the connection |

Names are case-sensitive and spaces matter. An empty list means the
tunnel is requested on everywhere. A 1.5-second grace period on Wi-Fi
loss allows for handoffs. A new Wi-Fi connection is evaluated as soon
as Android supplies its details. Disabling automation leaves the tunnel
alone. Disable it before changing the tunnel name.

## Setup

1. Install [WireGuard](https://www.wireguard.com/install/) and configure
   a working tunnel. Connect once and approve Android’s VPN prompt.
   Confirm that your home services work over mobile data.
2. In WireGuard, open **Settings → Advanced → Allow remote control apps**.
3. In WG Home, enter the exact tunnel name. Use **Add current Wi-Fi**
   or **Enter name** to save each Wi-Fi network with direct home access.
   The × button removes a name.
4. Choose **Enable automation**. Allow precise location and WireGuard
   tunnel control. Leave Android Location on. Allow notifications to
   see the latest request while the app is in the background.
5. For automatic restart after reboot or app update, open **App permissions**
   in WG Home and set **Permissions → Location → Allow all the time**.
   Otherwise, reopen WG Home and enable automation after restart.

The status line reports the request. WireGuard does not send an
acknowledgment. If nothing happens, check the exact name, remote control
setting, permissions and the tunnel in WireGuard. The app does not poll
WireGuard or override manual changes continuously.

## Limits

The app never tests whether a home service is reachable. A copied SSID can
cause the same decision as your home network. Choose only networks where
direct access works. WireGuard owns the keys, routing and DNS. Transitions
can interrupt connections. There is no kill switch or leak prevention.
See [security and permissions](SECURITY.md).

## Try the UI locally

From the repository root, run

```sh
./e2e/run-android.sh --preview
```

Wait for **Preview ready** in the terminal. The test fixture installs
both apps in a disposable Android 17 emulator, imports the temporary
**HomeTest** tunnel, approves VPN access and enables remote control.
It checks the tunnel, turns it off and opens WG Home for you.

Enter **HomeTest**, tap **Add current Wi-Fi** to save **AndroidWifi**,
then enable automation and grant the prompts. Switch Wi-Fi off and
back on in Android Quick Settings. Check the tunnel switch in WireGuard
and the request in WG Home. Only the test service is routed through
the disposable peer.

Leave the terminal running. Close the emulator window to end the session.
The next run starts fresh. Preview and automated tests share the same
emulator port, so run one at a time. See the [prerequisites](e2e/README.md).

## Build and test

Use JDK 21, the Android 17 SDK and build tools 37.0.0. Set
`ANDROID_HOME` and `JAVA_HOME` to their installation directories.
On the original Linux development host these are `~/Android/Sdk`
and `~/Android/JDK`.

```sh
./gradlew testDebugUnitTest lintDebug assembleDebug
(cd e2e && go test -count=1 -race ./...)
./e2e/run-android.sh
```

The first command produces `app/build/outputs/apk/debug/app-debug.apk`.
The second needs Go 1.26 or later. The third runs a disposable Android 17
emulator, installs both apps and checks real WireGuard traffic. See the
[emulator setup and verification log](e2e/README.md).

[GitHub Actions](https://github.com/jkager/wg-home/actions/workflows/endpoint.yml)
runs on pull requests, pushes to main, version tags and manual dispatch.
The debug APK is a test artifact. Disposable CI signing keys can differ
between runs. Use a consistently signed release for long-term installation.

## License

[MIT](LICENSE)
