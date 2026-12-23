#!/usr/bin/env bash
set -euo pipefail
project="$(cd "$(dirname "${BASH_SOURCE[0]}")/../.." && pwd)"
cd "$project"
app=/Applications/CoDaPack.app
[[ -f "$app/Contents/.codapack-build-stage" && $(cat "$app/Contents/.codapack-build-stage") == "$project" ]] || { echo 'Run tools/macos/prepare-runtime.sh first; an existing user application will not be overwritten.' >&2; exit 1; }
version="$(python3 -c 'import xml.etree.ElementTree as E; print(E.parse("pom.xml").findtext("{*}version"))')"
jar="target/CoDaPack-$version-jar-with-dependencies.jar"
[[ -f "$jar" ]] || { echo 'Run mvn package first.' >&2; exit 1; }
mkdir -p "$app/Contents/MacOS/target" "$app/Contents/Resources"
ditto "$JAVA_HOME" "$app/Contents/Java"
cp "$jar" "$app/Contents/MacOS/target/"
for directory in Rscripts Help; do ditto "$directory" "$app/Contents/MacOS/$directory"; done
cp codapack_structure.yaml install_packages.R "$app/Contents/MacOS/"
cp license.txt "$app/Contents/Resources/"
cp src/main/resources/mac.icns "$app/Contents/Resources/AppIcon.icns"
sed "s/@VERSION@/$version/g" tools/macos/CoDaPack > "$app/Contents/MacOS/CoDaPack"
chmod +x "$app/Contents/MacOS/CoDaPack"
python3 - "$app" "$version" <<'PYCODE'
import plistlib,sys,pathlib
app=pathlib.Path(sys.argv[1]);version=sys.argv[2]
p={'CFBundleExecutable':'CoDaPack','CFBundleIconFile':'AppIcon.icns','CFBundleName':'CoDaPack',
   'CFBundleDisplayName':'CoDaPack','CFBundleShortVersionString':version,'CFBundleVersion':version,
   'CFBundleIdentifier':'com.coda.codaPack','CFBundlePackageType':'APPL','LSMinimumSystemVersion':'15.0',
   'NSHighResolutionCapable':True,'NSHumanReadableCopyright':'Universitat de Girona'}
with (app/'Contents/Info.plist').open('wb') as f:plistlib.dump(p,f)
PYCODE
mkdir -p target/macos-update-input/target target/macos-update-input/tools target/macos-dist
cp "$jar" target/macos-update-input/target/
for directory in Rscripts Help; do ditto "$directory" "target/macos-update-input/$directory"; done
cp codapack_structure.yaml install_packages.R update-requirements.json update-release-notes.txt pom.xml target/macos-update-input/
cp tools/server-README.md target/macos-update-input/tools/
(cd target/macos-update-input && /usr/bin/zip -qr "../macos-dist/CoDaPack-$version-macos-aarch64-update-input.zip" .)
cp "$app/Contents/runtime-versions.txt" target/macos-dist/
"$app/Contents/Java/bin/java" -version 2>> target/macos-dist/runtime-versions.txt
printf 'Source: %s\nLegacy runtime SHA-256: %s\n' "${GITHUB_SHA:-local-build}" "$(python3 -c 'import json; print(json.load(open("tools/macos/legacy-runtime.json"))["sha256"])')" > target/macos-dist/BUILD.txt
