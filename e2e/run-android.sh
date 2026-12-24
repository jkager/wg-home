#!/usr/bin/env bash
set -euo pipefail
cd "$(dirname "$0")"
suite='(WireGuardConnectivity|History)'
case "${1:-}:${2:-}" in
  :|--prebuilt:|--preview:) ;;
  --prebuilt:WireGuardConnectivity|--prebuilt:History) suite=$2 ;;
  *) echo "Usage: $0 [--preview|--prebuilt [WireGuardConnectivity|History]]" >&2; exit 2 ;;
esac
export ANDROID_HOME="${ANDROID_HOME:-$HOME/Android/Sdk}"
if [[ -z ${JAVA_HOME:-} && -d "$HOME/Android/JDK" ]]; then
  export JAVA_HOME="$HOME/Android/JDK"
fi
export PATH="$JAVA_HOME/bin:$ANDROID_HOME/platform-tools:$ANDROID_HOME/emulator:$PATH:$ANDROID_HOME/cmdline-tools/latest/bin"
apk=com.wireguard.android-1.0.20260315.apk
export WG_APK="$HOME/Android/$apk"
if [[ ! -f "$WG_APK" ]]; then
  tmp=$(mktemp -d)
  trap 'rm -f "$WG_APK"; rmdir "$tmp"' EXIT
  export WG_APK="$tmp/$apk"
  curl -fsSL --retry 2 -o "$WG_APK" "https://download.wireguard.com/android-client/$apk"
fi
echo "f92971bc804f4c448e8845ae97e426095eab06ec09a2473a3fa2cfe7288e3298  $WG_APK" | sha256sum --check
if [[ ${1:-} != --prebuilt ]]; then
  (cd .. && ./gradlew --no-daemon :app:assembleDebug)
fi
if [[ ${1:-} == --preview || ${WG_HOME_PREVIEW:-0} == 1 ]]; then
  WG_HOME_PREVIEW=1 go test -tags emulator -timeout 0 -count=1 -v -run '^TestPreview$' .
else
  go test -tags emulator -timeout 18m -count=1 -v -run "^Test${suite}$" .
fi
