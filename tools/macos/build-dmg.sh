#!/usr/bin/env bash
set -euo pipefail
project="$(cd "$(dirname "${BASH_SOURCE[0]}")/../.." && pwd)"
cd "$project"
app=/Applications/CoDaPack.app
[[ -f "$app/Contents/.codapack-build-stage" && $(cat "$app/Contents/.codapack-build-stage") == "$project" ]] || { echo 'The application was not prepared by this checkout.' >&2; exit 1; }
version="$(python3 -c 'import xml.etree.ElementTree as E; print(E.parse("pom.xml").findtext("{*}version"))')"
volume="$project/target/macos-dmg-volume"
[[ ! -e "$volume" ]] || { echo 'Move the previous target/macos-dmg-volume aside before rebuilding.' >&2; exit 1; }
mkdir -p "$volume" target/macos-dist
ditto "$app" "$volume/CoDaPack.app"
ln -s /Applications "$volume/Applications"
printf 'Drag CoDaPack to Applications, then open it there.\nRequires Apple Silicon and macOS 15 or newer.\nJava and R are included.\nThis development build is not Developer ID signed or notarized.\n' > "$volume/Read me.txt"
hdiutil create -volname CoDaPack -srcfolder "$volume" -fs HFS+ -format UDZO "target/macos-dist/CoDaPack-$version-macos-aarch64.dmg"
(cd target/macos-dist && shasum -a 256 ./*.dmg ./*-update-input.zip > SHA256SUMS.txt)
