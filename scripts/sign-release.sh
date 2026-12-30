#!/usr/bin/env bash
# Signs a package of a release where its key is (docs/release.md):
#   scripts/sign-release.sh play PetalBook-1.2.0-play-unsigned.aab upload.p12      with the upload key, for Google Play
#   scripts/sign-release.sh site PetalBook-1.2.0-android-unsigned.apk app.p12      with the app signing key, for the website
#   scripts/sign-release.sh check PetalBook-1.2.0-android-unsigned.apk PetalBook-1.2.0-android.apk      whether that was done rightly; needs no key
# It makes a file beside it without "unsigned" in its name, and leaves the first as it is. The password is asked for, or comes in STORE_PASSWORD;
# it is on no command line and in no file. APP_SIGNING_CERT: the SHA-256 that the certificate for the website must have; else it is that in signing.json.
set -euo pipefail
export LC_ALL=C
root=$(cd "$(dirname "$0")/.." && pwd)
kind=${1-}; file=${2-}; store=${3-}
case $kind:$file in play:*-unsigned.aab|site:*-unsigned.apk|check:*-unsigned.apk) ;; *) sed -n '2,7s/^# //p' "$0" >&2; exit 2 ;; esac
[ -f "$file" ] || { echo "$file is not there" >&2; exit 1; }
[ -f "$store" ] || { echo "$(basename "$store") is not there" >&2; exit 1; }
plain() { tr -d ': \n' | tr a-f A-F; }
expected=$(printf %s "${APP_SIGNING_CERT-$(sed -n 's/.*"app": *"\([^"]*\)".*/\1/p' "$root/signing.json")}" | plain)
if [ "$kind" != play ]; then
  signer=$(command -v apksigner || ls -d "${ANDROID_HOME-}"/build-tools/*/apksigner 2> /dev/null | sort -V | tail -1) || true
  [ -n "$signer" ] || { echo "apksigner is missing: it is in the Android SDK's build tools (ANDROID_HOME)" >&2; exit 1; }
fi
# Signed by that key and by no other.
holds() { local said; said=$("$signer" verify --print-certs "$1") && [ "$(sed -n 's/.*certificate SHA-256 digest: //p' <<< "$said" | plain)" = "$expected" ]; }
if [ "$kind" = check ]; then
  holds "$store" || { echo "$(basename "$store") is not signed with the app signing key: phones that have the app would refuse it" >&2; exit 1; }
  python3 -I "$root/scripts/same-package.py" "$file" "$store"
  echo "$(basename "$store"): the package of this release, signed with the app signing key"
  exit
fi
to=${file/-unsigned/}
if [ -z "${STORE_PASSWORD-}" ]; then read -rsp "Password of $(basename "$store"): " STORE_PASSWORD; echo; fi
export STORE_PASSWORD
listed=$(keytool -list -v -keystore "$store" -storepass:env STORE_PASSWORD 2> /dev/null) || { echo "the key store does not open: is the password right?" >&2; exit 1; }
alias=$(sed -n 's/^Alias name: //p' <<< "$listed")
[ "$(wc -l <<< "$alias")" = 1 ] && [ -n "$alias" ] && grep -q '^Entry type: PrivateKeyEntry' <<< "$listed" || { echo "the key store must hold one private key and nothing else" >&2; exit 1; }
cert=$(sed -n 's/^[[:space:]]*SHA256: //p' <<< "$listed" | head -1 | plain)
work=$(mktemp -d "$(dirname "$to")/.sign-XXXXXX"); trap 'rm -rf "$work"' EXIT
part=$work/part
if [ "$kind" = play ]; then
  jarsigner -keystore "$store" -storepass:env STORE_PASSWORD -sigalg SHA256withRSA -digestalg SHA-256 -signedjar "$part" "$file" "$alias" > "$work/said" 2>&1 || { grep -i error "$work/said" >&2; exit 1; }
  # A certificate that nobody has vouched for is what Google asks for. An entry without a signature is not.
  said=$(jarsigner -verify "$part" 2>&1)
  grep -q '^jar verified' <<< "$said" && ! grep -q 'unsigned entries' <<< "$said" || { echo "the signature does not hold" >&2; exit 1; }
else
  [ "$cert" = "$expected" ] || { echo "this is not the app signing key: its certificate is $cert. A package signed with it could never be updated" >&2; exit 1; }
  "$signer" sign --ks "$store" --ks-key-alias "$alias" --ks-pass env:STORE_PASSWORD --key-pass env:STORE_PASSWORD --v4-signing-enabled false --out "$part" "$file"
  holds "$part" || { echo "the signature does not hold" >&2; exit 1; }
fi
python3 -I "$root/scripts/same-package.py" "$file" "$part"
chmod 644 "$part"; mv "$part" "$to"
echo "signed: $to"
echo "certificate, SHA-256: $(sed 's/../&:/g; s/:$//' <<< "$cert")"
