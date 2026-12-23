#!/usr/bin/env bash
set -euo pipefail
project="$(cd "$(dirname "${BASH_SOURCE[0]}")/../.." && pwd)"
[[ $(uname -s) == Darwin && $(uname -m) == arm64 ]] || { echo 'Use Apple Silicon macOS 15 or newer.' >&2; exit 1; }
[[ $(sw_vers -productVersion | cut -d. -f1) -ge 15 ]] || { echo 'This legacy runtime needs macOS 15 or newer.' >&2; exit 1; }
export CODAPACK_APP=/Applications/CoDaPack.app
if [[ -e "$CODAPACK_APP" ]]; then echo "Refusing to overwrite $CODAPACK_APP. Move any existing application aside before building." >&2; exit 1; fi
[[ -x ${JAVA_HOME:-}/bin/javac ]] || { echo 'Set JAVA_HOME to an ARM64 JDK 25.' >&2; exit 1; }
cache="$project/target/macos-runtime-cache"
mkdir -p "$CODAPACK_APP/Contents" "$cache" "$project/target/macos-test"
printf '%s\n' "$project" > "$CODAPACK_APP/Contents/.codapack-build-stage"
if [[ -f "$cache/runtime.tar.gz" ]]; then
    tar -xzf "$cache/runtime.tar.gz" -C "$CODAPACK_APP/Contents"
else
    downloads="$project/target/macos-downloads"
    mkdir -p "$downloads"
    dmg="${CODAPACK_LEGACY_DMG:-$downloads/CoDaPack-2.03.11_arm.dmg}"
    if [[ ! -f "$dmg" ]]; then
        url="$(python3 -c 'import json,sys; print(json.load(open(sys.argv[1]))["url"])' "$project/tools/macos/legacy-runtime.json")"
        curl --fail --location --retry 3 "$url" -o "$dmg"
    fi
    python3 - "$dmg" "$project/tools/macos/legacy-runtime.json" <<'PYCODE'
import sys,json,hashlib
h=hashlib.sha256()
with open(sys.argv[1],'rb') as f:
    while chunk:=f.read(1024*1024):h.update(chunk)
assert h.hexdigest()==json.load(open(sys.argv[2]))['sha256'],'Legacy DMG checksum mismatch'
PYCODE
    mount="$(mktemp -d "${TMPDIR:-/tmp}/codapack-legacy.XXXXXX")"
    trap 'hdiutil detach "$mount" >/dev/null 2>&1 || true; rmdir "$mount" 2>/dev/null || true' EXIT
    hdiutil attach -readonly -nobrowse -mountpoint "$mount" "$dmg"
    for directory in R_internal Rlibraries gfortran local_libs; do
        [[ -d "$mount/CoDaPack.app/Contents/$directory" ]] || { echo "Missing runtime directory: $directory" >&2; exit 1; }
        ditto "$mount/CoDaPack.app/Contents/$directory" "$CODAPACK_APP/Contents/$directory"
    done
    hdiutil detach "$mount"
    rmdir "$mount"
    trap - EXIT
fi
source "$project/tools/macos/runtime-env.sh"
export SDKROOT="$(xcrun --sdk macosx --show-sdk-path)"
export MACOSX_DEPLOYMENT_TARGET=15.0
export MAKEFLAGS=-j1
# Reuse the bundled Fortran compiler with the current runner's macOS SDK.
makevars="$project/target/macos-test/Makevars"
cat > "$makevars" <<EOF
FC = $CODAPACK_APP/Contents/gfortran/bin/gfortran -isysroot $SDKROOT
F77 = $CODAPACK_APP/Contents/gfortran/bin/gfortran -isysroot $SDKROOT
CXXFLAGS = -O1 -g0
CXX11FLAGS = -O1 -g0
CXX14FLAGS = -O1 -g0
CXX17FLAGS = -O1 -g0
EOF
export R_MAKEVARS_USER="$makevars"
"$R_HOME/bin/Rscript" --vanilla "$project/tools/macos/install-runtime-packages.R" "$R_LIBS" "$project" install
# Only cache a complete, validated environment. Shell/JDK/application are rebuilt separately.
if [[ ! -f "$cache/runtime.tar.gz" ]]; then
    COPYFILE_DISABLE=1 tar -czf "$cache/runtime.tar.gz.tmp" -C "$CODAPACK_APP/Contents" R_internal Rlibraries gfortran local_libs
    mv "$cache/runtime.tar.gz.tmp" "$cache/runtime.tar.gz"
fi
cp "$CODAPACK_APP/Contents/runtime-versions.txt" "$cache/runtime-versions.txt"
