# WireGuard tests

## Android prerequisites

Use Linux with writable `/dev/kvm`,
Go 1.26 or newer, JDK 21, curl and sha256sum. The launcher uses
`~/Android/JDK` if present, otherwise set `JAVA_HOME`. Set `ANDROID_HOME`
if the SDK is outside `~/Android/Sdk`. Install command-line tools 24.0
and these SDK packages after reviewing the Android SDK license.

```sh
sdkmanager platform-tools 'platforms;android-37.0' 'build-tools;37.0.0' emulator 'system-images;android-37.0;default;x86_64'
```

Run `./gradlew e2e` from the repository root. The launcher checks
the pinned APK digest before installation. It uses a local copy in
`~/Android` when available and otherwise downloads from WireGuard.
The Go test uses the `emulator` build tag and a temporary AVD directory.
It verifies the emulator name and API before installing the APK.
Run at most one instance of each mode at a time.

The test logs the last completed stage and reports the missing UI element,
transport or expected VPN state on timeout. It uses the stock English UI.
Do not publish UI dumps or emulator data. The peer configuration is
removed from Downloads after import. Go cleanup stops the emulator and
removes its data on normal test success or failure.

## 2026-12-24 · Local Linux proof of concept

Use an in-process Go fixture so the test owns both peers and cleanup.
Only WireGuard UDP crosses the host socket boundary. The HTTP probe uses
the peer's userspace dialer, with no proxy or host TCP fallback.

The first test failed before the fixture existed. The socket lifecycle
test then exposed a duplicate open that could leak the first socket.
The fixed implementation rejects the second open.

Go 1.27.5 passed all four tests, five race-enabled runs, vet and module
verification. Statement coverage reached 88.7%. Maximum CRAP was 5.2.
Dryer found no candidates at 0.8 similarity.

Mutator could not map coverage, so all sites ran without coverage
filtering. Of 25 mutations, tests caught 20 and four did not compile.
One disabled the HTTP header timeout and survived. The suite exercises
complete requests and has no slow-header test. No Android device or
GitHub runner participated in this check.

## 2026-12-24 · Manual Android 17 smoke test

An AOSP API 37.0 x86_64 emulator (image revision 6) ran the official
[WireGuard APK](https://download.wireguard.com/android-client/) 1.0.20260315.
Its SHA-256 matched the signed release list verified with the key in
the tagged WireGuard Android updater.

```text
f92971bc804f4c448e8845ae97e426095eab06ec09a2473a3fa2cfe7288e3298
```

A temporary Go test overlay held the existing endpoint open during
manual testing. The Android peer used the emulator host alias 10.0.2.2
and the endpoint's ephemeral UDP port. Only the test server's /32 went
through the tunnel. After importing the disposable configuration with
the Android file picker, we removed the import file and accepted the
emulator's VPN prompt.

An ADB shell HTTP request to the private service timed out with the
tunnel down. With WireGuard enabled, the response matched the fresh
challenge on AndroidWifi, simulated LTE and AndroidWifi again. After
disabling the tunnel, the request timed out again. Clearing WireGuard
data removed the test peer before shutdown.

This was a manual test of the official client. The overlay and keys
were discarded. The automated Android test now reproduces this scenario.

## 2026-12-24 · Automated Android test

The first automated run caught ADB's CRLF device-name output. The hosted
runner needed an explicit SDK tools path and a smaller emulator data
partition. On a slow boot the add button could remain visible after a
tap. The test now checks the active screen before reopening the menu and
only taps the tunnel switch once per transition.

A fresh local run passed in 52 seconds. The private challenge matched on
Wi-Fi, mobile data and Wi-Fi again. Both negative controls passed. A
deliberately invalid local APK was rejected before boot. Use the
[workflow history](https://github.com/jkager/wg-home/actions/workflows/endpoint.yml)
to check hosted results for a particular commit.

## 2026-12-24 · Startup readiness on GitHub Actions

Android reported an unresponsive app during first boot on a hosted
runner. A successful retry had selected Wait before import, without
establishing which app was affected. A later run recorded a stall in
`com.android.phone` before the WireGuard import. After boot, wait for
Android’s broadcast queues to drain (`am wait-for-broadcast-idle`, bounded
by a dedicated two-minute timeout), then require a visible launcher workspace
before installing either app. Only during this startup check may the test
select Wait within a two-minute deadline. A later unresponsive-app
prompt fails the UI step.

When Android shows this dialog, the test reports the latest `am_anr`
event with its process name, PID and UTC timestamp when available.
Check the time against the failing step because the event may predate
the dialog. The test omits free-form reasons and raw logcat output.

## 2026-12-24 · WG Home integration

The launcher builds the debug app locally. In CI, `--prebuilt` uses the
debug artifact from the app job. After proving the tunnel independently,
the emulator enables WireGuard remote control, installs WG Home and grants
permissions through the Android UI. It adds AndroidWifi, backgrounds WG
Home and verifies both directions of the switch using the private HTTP
challenge. It removes the SSID, checks that the tunnel comes up, disables
automation and adds the SSID back. The tunnel must remain usable.

This passed locally in 102 seconds. Separately, a disposable development
emulator restarted the foreground service after a reboot with background
location granted. That check established service startup only. Physical
phone behavior and real access point handoffs remain untested.

## Interactive preview

Run `./gradlew preview` on a Linux desktop to exercise
the same `prepareHome` setup as the automated test. It opens a visible
window, waits for you at WG Home and keeps the local endpoint alive
until the emulator closes. The controlled Android permission prompts
belong to the interactive user after handoff. No saved AVD is required.

## v0.1.0 verification

The switching test puts Android to sleep before disconnecting Wi-Fi. It
explicitly reconnects the emulator to AndroidWifi because switching the
radio on alone does not reliably trigger scanning with the screen off.
It checks both VPN and HTTP state before waking Android. This exercises
screen-off operation, without simulating a PIN lock or forcing deep Doze.

It checks the history, copy action, manual clearing and recovery from a
manually stopped tunnel with **Retry now**. Android’s local backup
transport backs up the app before the test clears its data and restores
it. Only the settings should return. A separate disposable emulator tests
both themes, unlimited retention and expiry after a minute.

For an in-place update test, set WG_OLD_APK and WG_NEW_APK to absolute
paths of two APKs signed with the same key. Set WG_APK to the verified
WireGuard APK and put the Android tools on PATH. From e2e run
`go test -tags emulator -count=1 -v -run '^TestUpgrade$' .`.

## v0.2.0 verification

The switching test exercises the checklist, both manual confirmations,
the badge and incomplete setup after relaunch. It grants the WireGuard
power exemption on the disposable emulator and idles WireGuard before
switching. The restore check expects a fresh checklist. The upgrade test
uses v0.1.0 as WG_OLD_APK and v0.2.0 as WG_NEW_APK. It leaves automation
on and verifies switching after updating with foreground-only location
and with background location. The latter must restart the service before
WG Home opens.
