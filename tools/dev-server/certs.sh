#!/bin/sh
# A certificate authority for the test server alone, and its certificate for the name in server.json or PETALBOOK_ORIGIN. Never in Git.
set -eu
here=$(cd "$(dirname "$0")" && pwd)
origin=${PETALBOOK_ORIGIN:-$(sed -nE 's|.*"origin": *"([^"]+)".*|\1|p' "$here/../../server.json")}
host=${origin#https://}; host=${host%:*}
mkdir -p "$here/certs"; cd "$here/certs"
if [ -f server.crt ] && openssl x509 -in server.crt -noout -checkhost "id.$host" | grep -q "does match"; then exit 0; fi
umask 077
openssl req -x509 -newkey rsa:2048 -nodes -days 90 -keyout authority.key -out authority.crt -subj "/CN=Test authority" \
  -addext basicConstraints=critical,CA:TRUE -addext keyUsage=critical,keyCertSign 2>/dev/null
openssl req -newkey rsa:2048 -nodes -keyout server.key -out server.csr -subj "/CN=$host" 2>/dev/null
printf 'subjectAltName=DNS:%s,DNS:elsewhere.%s,DNS:id.%s\nextendedKeyUsage=serverAuth\nbasicConstraints=CA:FALSE\n' "$host" "$host" "$host" > extensions
openssl x509 -req -in server.csr -CA authority.crt -CAkey authority.key -CAcreateserial -days 90 -extfile extensions -out server.crt 2>/dev/null
rm server.csr extensions
