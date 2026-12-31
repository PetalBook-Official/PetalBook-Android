#!/usr/bin/env python3
"""Whether a signed package holds what the unsigned one does, and nothing else: same-package.py <unsigned> <signed>. Run with -I."""
import hashlib
import re
import sys
import zipfile

SIGNATURE = re.compile(r"META-INF/(MANIFEST\.MF|[A-Z0-9_-]+\.(SF|RSA|EC))")


def content(file, is_signed):
    with zipfile.ZipFile(file) as package:
        found = {}
        for entry in package.infolist():
            if is_signed and SIGNATURE.fullmatch(entry.filename):
                continue
            if entry.filename in found:
                sys.exit(f"{file}: {entry.filename} is there twice")
            with package.open(entry) as data:
                found[entry.filename] = hashlib.file_digest(data, "sha256").hexdigest()
        return found


unsigned, signed = content(sys.argv[1], False), content(sys.argv[2], True)
if unsigned != signed:
    other = sorted(name for name in unsigned.keys() | signed.keys() if unsigned.get(name) != signed.get(name))
    sys.exit(f"the signed package is not the one of this release: {', '.join(other[:5])}")
