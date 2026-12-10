#!/bin/bash
# Build Free Fake GPS without Gradle.
#   ./build.sh            build a release-signed APK (build/free-fake-gps.apk)
#   ./build.sh <serial>   build the APK, install it on that device and launch it
#
# There is no Gradle on this machine, so aapt2, javac, d8, zipalign and
# apksigner are called directly. The app depends on nothing but the Android
# platform (junit and robolectric in app/build.gradle are test-only, and
# app/src/test is deliberately left out of the APK), so there is no dependency
# resolution to do and nothing a build system would add here.
#
# Two things the Android Gradle Plugin normally does that this script has to do
# itself, because app/build.gradle stays the source of truth for both:
#
#   * the package name. AGP injects it from `namespace`; a manual `aapt2 link`
#     does not, and without it aapt2 fails on `.MainActivity` with "No value
#     supplied for <android:name>". Rather than hardcode it into the manifest
#     and have two places to keep in step, the manifest is copied into build/
#     with package= added, and the committed manifest is left untouched.
#   * versionCode and versionName, which live in defaultConfig. aapt2 link
#     injects them from VERSION_CODE and VERSION_NAME below. Keep these three
#     values and app/build.gradle in step when the version changes.
#
# The APK is signed with the release key. That signature has to stay the same
# for every future update, or no one can install the update over the app they
# already have. Override the defaults with RELEASE_KEYSTORE, RELEASE_KEY_ALIAS
# and RELEASE_KEYSTORE_PASS_FILE if the key ever moves. If the release keystore
# is missing the build falls back to the debug key and says so, loudly: a
# debug-signed APK must never be shipped.
#
#
# No --key-pass here on purpose. apksigner reads a `file:` password source once
# and then hits end of file, so passing the same file to --ks-pass and
# --key-pass fails with "end of file reached". These keystores are PKCS12, where
# the key password is the keystore password, and apksigner falls back to the
# keystore password for the key when --key-pass is left out. A keystore with a
# separate key password would need its own file passed to --key-pass.
# DEBUGGABLE=1 marks the build debuggable, so `adb run-as` can read the app's
# private files while testing. Leave it unset for anything you hand over.
set -euo pipefail

SDK="${ANDROID_HOME:-$HOME/Library/Android/sdk}"
BT="$SDK/build-tools/36.0.0"
PLATFORM="$SDK/platforms/android-36/android.jar"
ADB="$SDK/platform-tools/adb"
MIN_SDK=26
TARGET_SDK=36
VERSION_CODE=2
VERSION_NAME=1.0.1
PKG=com.barak.gpspoint
APK=build/free-fake-gps.apk
RELEASE_KEYSTORE="${RELEASE_KEYSTORE:-$HOME/.android-keys/fake-gps-upload.jks}"
RELEASE_KEY_ALIAS="${RELEASE_KEY_ALIAS:-upload}"
RELEASE_KEYSTORE_PASS_FILE="${RELEASE_KEYSTORE_PASS_FILE:-$HOME/.android-keys/fake-gps-upload.pass}"

export JAVA_HOME="${JAVA_HOME:-$(/usr/libexec/java_home)}"
export PATH="$JAVA_HOME/bin:$PATH"

SERIAL="${1:-}"

cd "$(dirname "$0")"
for tool in "$BT/aapt2" "$BT/d8" "$BT/zipalign" "$BT/apksigner"; do
    [ -x "$tool" ] || { echo "missing build tool: $tool" >&2; exit 1; }
done
[ -f "$PLATFORM" ] || { echo "missing platform: $PLATFORM" >&2; exit 1; }

rm -rf build
mkdir -p build/gen build/cls build/dex

echo "[1/5] resources"
sed "s|<manifest |<manifest package=\"$PKG\" |" \
    app/src/main/AndroidManifest.xml > build/AndroidManifest.xml
grep -q "package=\"$PKG\"" build/AndroidManifest.xml || {
    echo "could not inject package= into the manifest copy" >&2; exit 1; }
"$BT/aapt2" compile --dir app/src/main/res -o build/res.zip
"$BT/aapt2" link -o build/linked.apk -I "$PLATFORM" \
    --manifest build/AndroidManifest.xml --java build/gen build/res.zip \
    --min-sdk-version $MIN_SDK --target-sdk-version $TARGET_SDK --auto-add-overlay \
    --version-code $VERSION_CODE --version-name $VERSION_NAME \
    ${DEBUGGABLE:+--debug-mode}

echo "[2/5] java"
# app/src/test is the host side unit test and needs junit, so it stays out.
javac -encoding UTF-8 --release 11 -Xlint:-options -cp "$PLATFORM" -d build/cls \
    $(find app/src/main/java build/gen -name '*.java')

echo "[3/5] dex"
"$BT/d8" --min-api $MIN_SDK --lib "$PLATFORM" --output build/dex \
    $(find build/cls -name '*.class')

echo "[4/5] package"
cp build/linked.apk build/unaligned.apk
(cd build/dex && zip -q ../unaligned.apk classes.dex)

echo "[5/5] align + sign"
"$BT/zipalign" -f 4 build/unaligned.apk build/aligned.apk
if [ -f "$RELEASE_KEYSTORE" ] && [ -f "$RELEASE_KEYSTORE_PASS_FILE" ]; then
    echo "      key: RELEASE, $RELEASE_KEYSTORE (alias $RELEASE_KEY_ALIAS)"
    "$BT/apksigner" sign --min-sdk-version $MIN_SDK \
        --ks "$RELEASE_KEYSTORE" \
        --ks-pass "file:$RELEASE_KEYSTORE_PASS_FILE" \
        --ks-key-alias "$RELEASE_KEY_ALIAS" \
        --out "$APK" build/aligned.apk
else
    echo "      key: DEBUG. No release keystore at $RELEASE_KEYSTORE." >&2
    echo "      This APK carries the public Android debug key, so anyone" >&2
    echo "      can forge an update to it. Test device only, NEVER publish it." >&2
    "$BT/apksigner" sign --min-sdk-version $MIN_SDK \
        --ks "$HOME/.android/debug.keystore" --ks-pass pass:android --key-pass pass:android \
        --ks-key-alias androiddebugkey \
        --out "$APK" build/aligned.apk
fi
"$BT/apksigner" verify "$APK"
"$BT/apksigner" verify --print-certs "$APK" | grep -i "SHA-256 digest"

echo "done: $APK ($(du -h "$APK" | cut -f1))"

if [ -n "$SERIAL" ]; then
    echo "installing on $SERIAL"
    "$ADB" -s "$SERIAL" install -r "$APK"
    "$ADB" -s "$SERIAL" shell am start -n $PKG/.MainActivity
fi
