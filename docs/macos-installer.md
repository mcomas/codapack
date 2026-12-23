# Building the macOS installer

The **macOS installer** GitHub Actions workflow builds CoDaPack for **Apple Silicon
(ARM64), macOS 15 or newer**. It reuses the custom R 4.5.1 environment from the
previous CoDaPack 2.03.11 ARM DMG; R and gfortran are not rebuilt.

## GitHub Actions

Push application or packaging changes to `master`, or select **Actions > macOS
installer > Run workflow**. The default runner is macOS 26; the manual runner
selector also allows macOS 15. Native package compilation targets macOS 15 in
both cases. Wait for all tests to succeed, then download the
**CoDaPack-macos-aarch64** artifact. It contains:

- `CoDaPack-VERSION-macos-aarch64.dmg`, with Java, R and the required packages.
- `CoDaPack-VERSION-macos-aarch64-update-input.zip`, for signing application-only updates on Linux.
- `SHA256SUMS.txt`, `runtime-versions.txt`, build provenance and test logs.

Artifacts are retained for 14 days. The workflow does not publish a release or
deploy to the website. This stage does not use a Developer ID certificate or
Apple notarization; those distribution steps will be configured separately.

## How the runtime is prepared

`tools/macos/legacy-runtime.json` pins the old DMG URL and SHA-256. The workflow
mounts it read-only with `hdiutil` and preserves these four directories:
`R_internal`, `Rlibraries`, `gfortran` and `local_libs`.

Their native libraries contain absolute references to
`/Applications/CoDaPack.app/Contents/`. The build and installed application must
use that location. Copying R alone is insufficient. The previous Intel DMG does
not include this standalone R runtime and is not used by this workflow.

Only missing/outdated packages and their required dependencies are compiled
against the bundled R. Their exact source versions and SHA-256 digests are in
`tools/macos/packages.csv`. This updates coda.base and zCompositions, adds glmnet,
and preserves the legacy JRI build. The included gfortran compiler and the
runner's Apple Command Line Tools provide the compilers. A validated runtime
cache avoids compiling these packages again for unrelated application changes.

The application uses a fresh Temurin JDK 25 and macOS ARM JavaFX natives.
Preferences and Internet updates live in user storage outside the app bundle.

## Tests

The workflow runs the Java suite, creates a DMG, mounts that new DMG and installs
its application into `/Applications/CoDaPack.app`. It verifies all required R
namespaces, executes compiled glmnet code, imports the package datasets with
Water detection limits, exercises the import dialog, and starts the actual
bundle executable and Finder/LaunchServices entry through the stable bootstrap. The artifact includes a GUI
screenshot and logs. Before distribution, also check plots,
workspace handling and the signed/notarized download on a separate Mac.

## Build locally

Use an Apple Silicon Mac with macOS 15+, an ARM64 JDK 25, Maven 3.9.12, Python 3
and Apple's Command Line Tools. Set `JAVA_HOME` to the JDK's `Contents/Home`.
Move any existing `/Applications/CoDaPack.app` aside first: the build refuses
to overwrite it. It assembles the new app at that path because the reused R
libraries require it.

```bash
# Optional Maven bootstrap (add the printed Maven bin directory to PATH locally):
bash tools/macos/setup-build-tools.sh
bash build-codapack-macos
```

Set `CODAPACK_LEGACY_DMG` to a local copy of the exact old ARM DMG to avoid its
download. Outputs are in `target/macos-dist/`. The source DMG, runtime cache and
all generated binaries stay outside Git history under `target/`.

## Prepare an Internet update on Linux

Extract the successful workflow's update-input ZIP into a temporary directory.
Build the matching-version maintainer JAR with JDK 25, then run:

```bash
mvn package
tools/prepare-imae-server --macos-input /tmp/macos-update-input
tools/publish-imae-server --dry-run
```

The signing private key stays outside the repository and web tree on the
maintainer's machine; it is never supplied to GitHub Actions. This signature
is separate from Apple's Developer ID. Existing release archives cannot be
overwritten. See [the update guide](updating.md) before publishing.
