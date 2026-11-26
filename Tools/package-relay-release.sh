#!/bin/sh
set -eu
cd "$(dirname "$0")/.."

if [ "$#" -ne 0 ]; then
    printf '%s\n' 'Usage: Tools/package-relay-release.sh' >&2
    exit 1
fi

version=$(sed -n 's/^RELAY_VERSION_NAME=//p' gradle.properties)
version_code=$(sed -n 's/^RELAY_VERSION_CODE=//p' gradle.properties)
sdk=${ANDROID_SDK_ROOT:-${ANDROID_HOME:-}}
if ! printf '%s\n' "$version" | awk 'NR == 1 && /^[0-9]+\.[0-9]+\.[0-9]+$/ { ok = 1 } END { exit !(NR == 1 && ok) }'; then
    printf '%s\n' 'Set RELAY_VERSION_NAME to MAJOR.MINOR.PATCH in gradle.properties.' >&2
    exit 1
fi
if [ ! -x "$sdk/build-tools/36.0.0/apksigner" ]; then
    printf '%s\n' 'Point ANDROID_HOME or ANDROID_SDK_ROOT to Android SDK with Build Tools 36.0.0.' >&2
    exit 1
fi

if [ -n "$(git ls-files -- relay.local.properties .relay-signing TMessagesProj_AppStandalone/src/afat/google-services.json)" ]; then
    printf '%s\n' 'Remove private build configuration from Git before publishing.' >&2
    exit 1
fi
if [ -n "$(git status --porcelain)" ]; then
    printf '%s\n' 'Commit the complete source for this release first.' >&2
    exit 1
fi
if git submodule status | grep -q '^[+U-]'; then
    printf '%s\n' 'Check out the pinned Android submodules before building.' >&2
    exit 1
fi
revision=$(git rev-parse HEAD)
output="release/Relay-$version"
lock="${output}.lock"
mkdir -p release
mkdir "$lock" || exit 1
trap 'rmdir "$lock"' EXIT
if [ -e "$output" ]; then
    printf '%s\n' "Release already exists at $output." >&2
    exit 1
fi

Tools/build-relay.sh -PrelayPublic
apk="TMessagesProj_AppStandalone/build/outputs/apk/afat/standalone/Relay-$version.apk"
build_tools="$sdk/build-tools/36.0.0"
"$build_tools/apksigner" verify "$apk"
metadata=$("$build_tools/aapt2" dump badging "$apk")
printf '%s\n' "$metadata" | grep -F "package: name='dev.relay.android' versionCode='$version_code' versionName='$version'" >/dev/null
printf '%s\n' "$metadata" | grep -Fx "targetSdkVersion:'36'" >/dev/null
for abi in armeabi-v7a arm64-v8a x86 x86_64; do
    printf '%s\n' "$metadata" | grep "^native-code:.*'$abi'" >/dev/null
done
if printf '%s\n' "$metadata" | grep -qE "^application-debuggable|^uses-permission: name='android[.]permission[.](READ_CALL_LOG|WRITE_CALL_LOG|PROCESS_OUTGOING_CALLS|CALL_PHONE|READ_PHONE_STATE|READ_PHONE_NUMBERS|SEND_SMS|READ_SMS|RECEIVE_SMS)'"; then
    printf '%s\n' 'Public APK contains a debug flag or a restricted permission.' >&2
    exit 1
fi
if [ "$(git rev-parse HEAD)" != "$revision" ] || [ -n "$(git status --porcelain)" ]; then
    printf '%s\n' 'Source changed during the build. Rebuild from the release revision.' >&2
    exit 1
fi

stage=$(mktemp -d release/.relay-package.XXXXXXXX)
trap 'rm -f "$stage/Relay-$version.apk" "$stage/SHA256SUMS" "$stage/SOURCE.txt"; rmdir "$stage" "$lock"' EXIT
cp "$apk" "$stage/"
(cd "$stage" && shasum -a 256 "Relay-$version.apk" > SHA256SUMS)
printf 'Version: %s\nSource commit: %s\nRelease tag: v%s\n' "$version" "$revision" "$version" > "$stage/SOURCE.txt"
mv "$stage" "$output"
trap 'rmdir "$lock"' EXIT
printf 'Release files are ready in %s\n' "$output"
