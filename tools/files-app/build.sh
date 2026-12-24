#!/bin/sh
# Makes files.apk, the other app of tools/checks/files.mjs, with the SDK's own tools: tools/files-app/build.sh <folder outside the repository>
# Signed with the key that Gradle makes for the debug builds of a computer.
set -eu
here=$(cd "$(dirname "$0")" && pwd)
out=${1:?a folder outside the repository}
tools=$ANDROID_HOME/build-tools/36.0.0 platform=$ANDROID_HOME/platforms/android-36/android.jar
mkdir -p "$out/classes"
"$tools/aapt2" link -o "$out/bare.apk" --manifest "$here/AndroidManifest.xml" -I "$platform"
javac -nowarn -source 17 -target 17 -encoding UTF-8 -cp "$platform" -d "$out/classes" "$here"/*.java
"$tools/d8" --min-api 30 --lib "$platform" --output "$out" "$out"/classes/app/petalbook/checks/files/*.class
(cd "$out" && zip -q bare.apk classes.dex)
"$tools/zipalign" -f 4 "$out/bare.apk" "$out/files.apk"
"$tools/apksigner" sign --ks "${ANDROID_USER_HOME:-$HOME/.android}/debug.keystore" --ks-pass pass:android "$out/files.apk"
