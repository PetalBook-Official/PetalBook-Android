#!/usr/bin/env bash
# Builds the packages of a release, both without any signature (docs/release.md):
#   scripts/release-packages.sh 1.2.0-rc.1 <folder>          a candidate, for the server in PETALBOOK_ORIGIN
#   scripts/release-packages.sh 1.2.0 <folder>               a release, for the one in server.json
#   scripts/release-packages.sh --play 0.1.0-rc.1 <folder>   the package for Google Play alone, as for the very first upload
# PETALBOOK_FIREBASE names Google's file, without which no notices reach a closed app. scripts/web.sh and scripts/engine.sh come first.
set -euo pipefail
only=; if [ "${1-}" = --play ]; then only=play; shift; fi
version=${1:?the version, 1.2.0 or 1.2.0-rc.1}; out=${2:?a folder for the packages}
mkdir -p "$out"; out=$(cd "$out" && pwd)
cd "$(dirname "$0")/.."
code=$(node scripts/update-list.mjs code --version "$version")
case $version in *-rc.*) type=Internal ;; *) type=Release ;; esac
small=${type,}
site=yes; [ -z "$only" ] || site=
if [ -n "$site" ] && ! node -e 'process.exit(JSON.parse(require("fs").readFileSync("updates.json")).address ? 0 : 1)'; then
  [ "$type" = Internal ] || { echo "updates.json has no address: a release needs the package for the website too (docs/updates.md)" >&2; exit 1; }
  echo "::warning::updates.json has no address: only the package for Google Play is made, none for the website"
  site=
fi
[ -n "${PETALBOOK_FIREBASE-}" ] || echo "::warning::PETALBOOK_FIREBASE is not given: no notices will reach a closed app"

export PETALBOOK_VERSION=$version
unset PETALBOOK_UPDATES
# Of an earlier version nothing may be taken for this one.
rm -rf "app/build/outputs/bundle/play$type" "app/build/outputs/apk/site/$small" app/build/reader
tasks=("bundlePlay$type"); [ -z "$site" ] || tasks+=("assembleSite$type" "readSite${type}List")
./gradlew "${tasks[@]}"

# Whoever has the file can tell by its name what is still missing.
aab=$out/PetalBook-$version-play-unsigned.aab
cp "app/build/outputs/bundle/play$type/app-play-$small.aab" "$aab"
if [ -n "$(unzip -Z1 "$aab" 'META-INF/*.RSA' 'META-INF/*.EC' 2> /dev/null)" ]; then echo "the package for Google Play is signed already" >&2; exit 1; fi
if [ -n "$site" ]; then
  made=app/build/outputs/apk/site/$small
  node -e '
    const [folder, version, code] = process.argv.slice(1), all = JSON.parse(require("fs").readFileSync(folder + "/output-metadata.json")).elements
    if (all.length !== 1 || all[0].versionName !== version || all[0].versionCode !== Number(code)) { console.error("the package is of another version than its tag"); process.exit(1) }' "$made" "$version" "$code"
  cp "$made/app-site-$small-unsigned.apk" "$out/PetalBook-$version-android-unsigned.apk"
  cp "app/build/reader/site$type/update-reader.jar" "$out/PetalBook-$version-update-reader.jar"
fi
echo "version $version, versionCode $code"
ls -l "$out"
[ -z "$only" ] || echo "Signing it for Google Play, where the upload key is:
  scripts/sign-release.sh play '$aab' <the upload key, .p12>"
