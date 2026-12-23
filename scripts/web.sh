#!/bin/bash
# Builds Core's web interface at the commit in core.json, into vendor/assets/web, where the app takes it from:
#   scripts/web.sh [a clone of Core that has the commit]
# Without a clone it is fetched from the address in core.json. Needs git, and the Go and Node.js that Core asks for.
set -euo pipefail
source=${1:-}
[ -z "$source" ] || source=$(cd "$source" && pwd)
cd "$(dirname "$0")/.."
value() { sed -nE 's/.*"'"$1"'": *"([^"]+)".*/\1/p' core.json; }
commit=$(value commit)
[[ $commit =~ ^[0-9a-f]{40}$ ]] || { echo "core.json names no commit" >&2; exit 1; }
[ -n "$source" ] || source=$(value repository)

# A checkout of its own: nothing of a working tree is in what is built.
tree=$PWD/build/core
rm -rf "$tree"; mkdir -p "$tree"; trap 'rm -rf "$tree"' EXIT
git -C "$tree" init -q
git -C "$tree" fetch -q --depth 1 "$source" "$commit"
git -C "$tree" checkout -q --detach "$commit"
(cd "$tree/web" && npm ci --no-audit --no-fund && npm run build)
# Core's own tool adds the version of the interface and the entries of the bar at the bottom.
version=$(cd "$tree" && go run ./scripts/interface stamp web/dist)

rm -rf vendor/assets/web; mkdir -p vendor/assets
cp -R "$tree/web/dist" vendor/assets/web
# Last, so that a build that broke off is not taken for a finished one. The Gradle build compares it with core.json.
echo "$commit" > vendor/assets/web/commit.txt
echo "vendor/assets/web: interface $version, Core $commit"
