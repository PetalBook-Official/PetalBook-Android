#!/bin/sh
# Has debug builds of this machine talk to a test server on it: scripts/dev-server.sh <port> <certificate authority, PEM>
# The server is a proxy (tools/dev-server); the device reaches it by `adb reverse tcp:<port> tcp:<port>`.
# `scripts/dev-server.sh off` takes it away again. Builds made before keep what they were built with.
set -eu
here=$(cd "$(dirname "$0")/.." && pwd)
[ "${1:?usage: scripts/dev-server.sh <port> <certificate authority> | off}" != off ] || { rm -rf "$here/dev"; exit 0; }
port=$1 authority=${2:?a certificate authority}
case $port in *[!0-9]*) echo "not a port: $port" >&2; exit 1 ;; esac
rm -rf "$here/dev"; mkdir -p "$here/dev/res/raw" "$here/dev/res/xml" "$here/dev/res/values"
cp "$authority" "$here/dev/res/raw/dev_authority.crt"
# Read by its name, which lint cannot see.
echo "<resources xmlns:tools=\"http://schemas.android.com/tools\"><integer name=\"dev_server_port\" tools:ignore=\"UnusedResources\">$port</integer></resources>" > "$here/dev/res/values/dev.xml"
# In place of the app's own: the test server's authority is trusted beside the system's. A release never has it.
cat > "$here/dev/res/xml/network_security_config.xml" <<X
<network-security-config>
    <base-config cleartextTrafficPermitted="false">
        <trust-anchors><certificates src="system" /><certificates src="@raw/dev_authority" /></trust-anchors>
    </base-config>
</network-security-config>
X
