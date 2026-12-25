# Security and privacy

WG Home is a connectivity helper. It does not authenticate a network,
enforce traffic policy or guarantee availability. A network using a saved
SSID can cause WireGuard to disconnect. Android can delay or stop callbacks.
Treat services as exposed to the network selected by your routing setup.

## Android permissions

| Permission | Purpose |
| --- | --- |
| ACCESS_NETWORK_STATE, ACCESS_WIFI_STATE | Observe Wi-Fi independently of the active VPN. |
| ACCESS_COARSE_LOCATION, ACCESS_FINE_LOCATION | Android requests these together for precise access to Wi-Fi names. The app does not request coordinates. |
| ACCESS_BACKGROUND_LOCATION | Optional. Allows restarting the location foreground service after boot or update without an open activity. |
| FOREGROUND_SERVICE, FOREGROUND_SERVICE_LOCATION | Keep a visible Wi-Fi monitor running after the activity closes. |
| POST_NOTIFICATIONS | Show monitoring status and restart reminders. The notification may display the tunnel name. |
| RECEIVE_BOOT_COMPLETED | Resume enabled automation if the required permissions and device settings permit it. |
| com.wireguard.android.permission.CONTROL_TUNNELS | Request up or down for the configured tunnel through the official app’s receiver. |

The app has no INTERNET permission, analytics, advertising, update checks
or VPN key storage. Only portable.xml is included in Android device transfer and cloud
backup. Cloud backup requires client-side encryption capabilities.
That file contains the home SSIDs, tunnel name and logging preferences.
Automation state, last status and the private SQLite history are excluded.

The activity log records connected Wi-Fi names including non-home networks,
available BSSIDs, device IP addresses, tunnel commands and timestamps.
These can reveal location and routines. Recording defaults to seven days.
Android can delay the non-waking cleanup alarm.
The app does not upload events. Manually saving
or copying diagnostics includes real identifiers. Clipboard sensitivity
hides previews on supported devices but does not prevent pasting.
Only the official WireGuard package receives the control broadcast.
Granting control is powerful. Only grant it to apps you trust.

## Build and release trust

The production app uses Android APIs and Kotlin. Go, the HTTP probe and
the temporary WireGuard peer are confined to tests. The emulator test
verifies the official APK digest before install and uses disposable keys.
Do not attach network names, keys, device dumps or full logs to bug reports.

The Gradle wrapper pins a distribution checksum. Dependency verification
uses SHA-256 metadata bootstrapped from the first resolved build. This
detects later changes but does not independently establish the integrity
of every original download. Review every metadata change. CI actions use
commit hashes. The runner image, SDK packages and build environment remain
trusted inputs. Reproducible builds have not been established.

Before publishing, restrict the GitHub **release** environment to reviewed
version tags and protect tag creation. Use a backed-up single-key PKCS#12
keystore with matching store and key passwords. Set environment secrets
`ANDROID_KEYSTORE_BASE64` and `ANDROID_KEYSTORE_PASSWORD`. Never commit
the keystore. For each update, bump only `releaseVersion` in
`app/build.gradle.kts`. Use `major.minor.patch` with each number between
0 and 999. Gradle uses it as versionName and derives versionCode.

A pushed tag matching v plus versionName runs the tests and builds.
The signing job runs separately on a fresh runner without checking out
the repository. It signs the unsigned release artifact, verifies it,
and publishes the APK and checksum. The emulator exercises the debug
build. A checksum distributed with the APK cannot establish that the
build runner was uncompromised.

Report a security issue privately to the repository owner before
publishing details.

Release Drafter updates a draft after each push to main and proposes the
next patch version. Review the notes and adjust the draft tag and title
for a different version. Keep it a draft. Set the release environment
variable `ANDROID_SIGNER_SHA256` to the expected certificate SHA-256
digest in lowercase hexadecimal without separators. The signing job
checks the signer before uploading anything.

To publish, push the matching version tag on the tested main commit.
The workflow uploads both files to the matching draft and publishes it
only after the uploads succeed. Publishing the draft by hand skips this
sequence.
