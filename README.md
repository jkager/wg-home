# WG Home · Automatic WireGuard switching on Android

<img align="right" width="240" src="docs/home.png" alt="WG Home on Android with automatic switching enabled and the HomeTest tunnel requested off on home Wi-Fi">

WG Home asks WireGuard to **disconnect when you join your home Wi-Fi**
and **connect automatically when you leave**. That way you can reach your
home services directly at home and through the VPN on mobile data or other
Wi-Fi networks.

Choose one tunnel and save one or more home Wi-Fi names (SSIDs).
The official [WireGuard app](https://www.wireguard.com/install/) manages
the tunnel and keeps your keys. WG Home has no internet permission.

Requires Android 13 or newer and the official WireGuard app.
Tested on Android 17 with WireGuard 1.0.20260315.

[Download the signed APK](https://github.com/jkager/wg-home/releases/latest).
Install updates over the existing app to keep your settings.

**Anyone can copy a Wi-Fi name.** WG Home can't verify that you're at
home or prevent traffic leaks. Only save networks where you can reach
home services directly. See [Security and permissions](SECURITY.md).

## Make it your own

I built WG Home for my own home network and plan to keep it focused on
that setup. You're welcome to use it as it is, fork it, or give this
repository to your coding agent and ask it to build your own version.

For example, you could ask your agent to pause automatic switching for
an hour and then check the current network before resuming.

Start with the [switching rule](app/src/main/java/io/github/jkager/wghome/Policy.kt)
and its [tests](app/src/test/java/io/github/jkager/wghome/PolicyTest.kt).
You can [test your changes](#build-and-test) with the official WireGuard
app and a temporary tunnel on an Android emulator.

## Setup

1. In WireGuard, set up your tunnel. Connect once, approve Android’s VPN
   prompt and check that you can reach your home services over mobile data.
2. In WireGuard, turn on **Settings → Advanced → Allow remote control apps**.
3. In Android settings, set **WireGuard → App battery usage → Unrestricted**
   so WireGuard can start while the phone is idle. Keep **Location** on.
4. Open WG Home. In the **Setup checklist**, allow tunnel control and precise
   location. Enter the exact tunnel name and confirm remote control and VPN
   approval. WG Home can’t verify these settings in WireGuard.
5. Tap **Continue to WG Home → Add network**. Save your home Wi-Fi name,
   then turn on **Automatic switching**. Tap a saved name to remove it.

To resume after a reboot or update, set WG Home’s location access to
**Allow all the time**. Otherwise, open WG Home to resume.
Notifications are optional.

## How switching works

- Wi-Fi names must match exactly, including capitals and spaces. If the list
  is empty or the name is unreadable, WG Home asks WireGuard to turn the
  tunnel on. This also happens if you turn Location off while monitoring.
- When Wi-Fi drops, WG Home waits 1.5 seconds for another connection.
  It checks new connections as soon as Android reports their details.
- WG Home skips repeat commands. For example, if you turn the tunnel off
  manually, adding an unrelated Wi-Fi name won’t turn it back on.
- Turning off automation leaves the tunnel as it is. Changing the tunnel
  name pauses automation.

## Troubleshooting

WG Home shows what it requested. WireGuard doesn’t confirm the result,
and Android may show a different VPN. If the tunnel doesn’t start, wait
five seconds, check the tunnel and remote control in WireGuard, then tap
**Retry now** in WG Home.

**Activity log** keeps seven days of history by default. Use **Log settings**
to change how long entries are kept or stop recording. Use **More actions**
to clear the log or export diagnostics.

**Review diagnostics before sharing.** Reports include up to 100 recent
entries, Wi-Fi names, access point addresses, IP addresses and tunnel names.
Clearing the log leaves exported files and clipboard copies intact.

## Moving to another phone

Android may restore your tunnel name, home Wi-Fi list and log settings.
Set up the tunnel in WireGuard again, complete the checklist and turn on
automatic switching. Activity history stays on the old phone.

## Build and test

Use JDK 21, the Android 17 SDK and build tools 37.0.0. Set `JAVA_HOME` and
`ANDROID_HOME`. Go tests and the emulator require Go 1.26 or newer.
See [emulator setup](e2e/README.md).

Run from the repository root.

| Command | Purpose |
| --- | --- |
| `./gradlew goTest test lint assembleDebug` | Run fast checks and build the debug APK |
| `./gradlew e2e` | Test switching and history on disposable emulators |
| `./gradlew preview` | Try the app with a temporary WireGuard tunnel |

For the preview, wait for **Preview ready**. Complete setup for **HomeTest**,
save **AndroidWifi** and enable automatic switching. Turn Wi-Fi off and on
to test the tunnel. Close the emulator to discard the test device.

[GitHub Actions](https://github.com/jkager/wg-home/actions/workflows/endpoint.yml)
runs the checks. A separate job signs and publishes tagged releases.

## Development

WG Home was coded entirely with OpenAI Codex and reviewed by Claude.

## License

[MIT](LICENSE)
