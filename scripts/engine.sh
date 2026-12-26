#!/bin/bash
# Builds Core's engine (engine/) for Android at the commit in core.json, into vendor/engine, where the app takes it from:
#   scripts/engine.sh [a clone of Core that has the commit]
# Without a clone it is fetched from the address in core.json. Needs git, Go, and the NDK below, in ANDROID_NDK_HOME or
# beside the other tools in ANDROID_HOME. The same sources give the same bytes, wherever they are built.
set -euo pipefail
go=1.27.5 ndk=28.2.13676358 api=30
source=${1:-}
[ -z "$source" ] || source=$(cd "$source" && pwd)
cd "$(dirname "$0")/.."; here=$PWD
value() { sed -nE 's/.*"'"$1"'": *"([^"]+)".*/\1/p' core.json; }
commit=$(value commit)
[[ $commit =~ ^[0-9a-f]{40}$ ]] || { echo "core.json names no commit" >&2; exit 1; }
[ -n "$source" ] || source=$(value repository)

tools=${ANDROID_NDK_HOME:-${ANDROID_HOME:-}/ndk/$ndk}
grep -qx "Pkg.Revision = $ndk" "$tools/source.properties" 2>/dev/null || { echo "scripts/engine.sh: NDK $ndk is needed: sdkmanager 'ndk;$ndk'" >&2; exit 1; }
bin=$(echo "$tools"/toolchains/llvm/prebuilt/*/bin)

# Nothing of this computer's own settings, nor a go.work beside the repository.
export GOTOOLCHAIN=go$go GOENV=off GOWORK=off GOFLAGS=-mod=readonly
unset CGO_CFLAGS CGO_CPPFLAGS CGO_CXXFLAGS CGO_LDFLAGS GOEXPERIMENT GOARM64 GOAMD64 GOFIPS140 GOOS GOARCH

# The places are the same for every build: cgo writes them down.
work=$here/build/engine
rm -rf "$work" engine/gobind; mkdir -p "$work/core"
trap 'rm -rf "$work/out" "$work/libc" "$here/engine/gobind"' EXIT
git -C "$work/core" init -q
git -C "$work/core" fetch -q --depth 1 "$source" "$commit"
git -C "$work/core" checkout -q --detach "$commit"

cd engine
go build -o "$work/out/gobind" golang.org/x/mobile/cmd/gobind
# The Java and the C between the two, made from engine/bind.
GOOS=android CGO_ENABLED=1 GOARCH=arm64 CC=$bin/aarch64-linux-android$api-clang \
  "$work/out/gobind" -lang=go,java -javapkg=app.petalbook.go -outdir="$work/out/made" petalbook.app/android/engine/bind
mv "$work/out/made/src/gobind" gobind

# An emulator on a PC is x86_64. There modernc.org/libc makes system calls that Android ends an app for, so that build
# has a copy of it that makes the newer ones. arm64 has only those, and is built from the module as it is.
libc=$(go list -m -f '{{.Dir}}' modernc.org/libc)
cp -R "$libc" "$work/libc"; chmod -R u+w "$work/libc"
sed -i.was 's/unix\.Syscall6(/newerSyscall6(/g; s/unix\.Syscall(\(.*\))$/newerSyscall6(\1, 0, 0, 0)/' "$work/libc/syscall_musl.go"
if grep -q 'unix\.Syscall' "$work/libc/syscall_musl.go" || ! grep -q newerSyscall6 "$work/libc/syscall_musl.go"; then
  echo "scripts/engine.sh: modernc.org/libc makes its system calls in another way now" >&2; exit 1
fi
cp emulator/newersyscall.go.txt "$work/libc/newersyscall.go"
cp go.sum "$work/out/x86_64.sum"
cp go.mod "$work/out/x86_64.mod"
go mod edit -replace=modernc.org/libc=../build/engine/libc "$work/out/x86_64.mod"

build() { # <Android's name> <Go's> <the compiler's> [flags]
  local out=$work/out/jni/$1/libgojni.so
  # madvdontneed: Go on Android only marks the memory it does not need any more, and the system counts it as the app's.
  # Its symbols are left out; the trace of a crash has the names all the same.
  GOOS=android GOARCH=$2 CGO_ENABLED=1 CC=$bin/$3-linux-android$api-clang CGO_CFLAGS="-O2 -g0" \
    go build "${@:4}" -trimpath -buildvcs=false -buildmode=c-shared \
    -ldflags="-s -w -buildid= -X runtime.godebugDefault=madvdontneed=1 -extldflags=-Wl,-soname,libgojni.so,--build-id=none" -o "$out" ./gobind
  rm -f "${out%.so}.h"
  # Android 15 and later have devices with pages of 16 KB.
  "$bin/llvm-readelf" -lW "$out" | awk '$1 == "LOAD" && $NF != "0x4000" { bad = 1 } END { exit bad }' ||
    { echo "scripts/engine.sh: $1 is not made for pages of 16 KB" >&2; exit 1; }
}
build arm64-v8a arm64 aarch64
build x86_64 amd64 x86_64 -modfile="$work/out/x86_64.mod"

# The licences of what is in it: Core's own list, which has to name every module of this library but the binding's.
licenses=$work/core/internal/thirdparty/go-licenses.txt
for module in $(GOOS=android GOARCH=arm64 CGO_ENABLED=1 go list -deps -f '{{with .Module}}{{if not .Main}}{{.Path}}{{end}}{{end}}' ./gobind | sort -u); do
  case $module in petalbook.app/core | golang.org/x/mobile) continue ;; esac
  grep -q "^$module v" "$licenses" || { echo "scripts/engine.sh: no licence of $module in Core's list" >&2; exit 1; }
done

cd "$here"
rm -rf vendor/engine; mkdir -p vendor/engine/assets
mv "$work/out/made/java" "$work/out/jni" vendor/engine/
{ cat "$licenses"; printf '\ngolang.org/x/mobile\n\n'; cat "$(cd engine && go list -m -f '{{.Dir}}' golang.org/x/mobile)/LICENSE"; } > vendor/engine/assets/engine-licenses.txt
# Last, so that a build that broke off is not taken for a finished one. The Gradle build compares it with core.json.
echo "$commit" > vendor/engine/commit.txt
for so in vendor/engine/jni/*/libgojni.so; do
  echo "$so: $(wc -c < "$so") bytes, $(gzip -9c "$so" | wc -c) compressed, sha256 $(sha256sum "$so" | cut -c1-64)"
done
echo "vendor/engine: Core $commit, go$go, NDK $ndk"
