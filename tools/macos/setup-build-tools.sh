#!/usr/bin/env bash
set -euo pipefail
[[ $(uname -s) == Darwin && $(uname -m) == arm64 ]] || { echo 'Use an Apple Silicon macOS runner.' >&2; exit 1; }
tools_root="${RUNNER_TEMP:-${TMPDIR:-/tmp}}/codapack-build-tools"
mkdir -p "$tools_root"
archive="$tools_root/maven.tar.gz"
url='https://archive.apache.org/dist/maven/maven-3/3.9.12/binaries/apache-maven-3.9.12-bin.tar.gz'
curl --fail --location --retry 3 "$url" -o "$archive"
curl --fail --location --retry 3 "$url.sha512" -o "$archive.sha512"
python3 - "$archive" <<'PYCODE'
import sys,pathlib,hashlib
p=pathlib.Path(sys.argv[1]);expected=p.with_suffix(p.suffix+'.sha512').read_text().split()[0]
assert hashlib.sha512(p.read_bytes()).hexdigest().lower()==expected.lower(),'Maven checksum mismatch'
PYCODE
tar -xzf "$archive" -C "$tools_root"
if [[ -n ${GITHUB_PATH:-} ]]; then echo "$tools_root/apache-maven-3.9.12/bin" >> "$GITHUB_PATH"; fi
printf 'Maven: %s/apache-maven-3.9.12/bin/mvn\n' "$tools_root"
