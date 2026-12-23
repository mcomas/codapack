# Building the Windows installer

CoDaPack's Windows x64 installer is built on Windows, even when the maintainer
works on Linux. The installer bundles a JDK, R, the required R packages and the
application. End users do not need to install Java or R separately.

## Build with GitHub Actions

1. Push the changes to GitHub. Application and packaging changes on `master`
   automatically run the **Windows installer** workflow.
2. Alternatively, open **Actions > Windows installer > Run workflow** and select
   the branch to build.
3. Wait for the build and installation tests to pass. Download the
   **CoDaPack-windows-x64** artifact from the workflow run (GitHub login required).
4. Extract it and keep these files:
   - `CoDaPack-VERSION-windows-x64-setup.exe`: the complete installer.
   - `CoDaPack-VERSION-windows-x64-update-input.zip`: application-only inputs
     for preparing a signed Internet update.
   - `SHA256SUMS.txt` and `runtime-versions.txt`: checksums and bundled R versions.

Artifacts are retained for 14 days. Download and archive successful builds before
that period ends. The workflow does not publish releases or deploy to the server.
The installer has no Windows Authenticode signature; Windows may show a publisher
warning. Internet updates use their separate existing release signature.

The automatic tests install into a path containing spaces, load R through JRI,
check the package dataset catalog and Water detection limits, exercise the import
dialog, and start the installed executable with its real bootstrap. Logs and a
GUI screenshot are included in the artifact. Before distribution, also open an
existing workspace and check a ternary plot, its variable selection and Reset.

## Build locally on Windows

Use Windows x64, PowerShell 7 (`pwsh`), Git, matching Rtools, a Windows x64 JDK 25 and a supported R
installation (minimum versions are in `update-requirements.json`). Set `JAVA_HOME`
to the JDK and make `Rscript.exe` available on `PATH`, or set `R_HOME`.
From the repository root, run:

```powershell
./tools/windows/setup-build-tools.ps1
./tools/windows/build-installer.ps1
./tools/windows/test-installer.ps1
```

The setup script downloads Maven 3.9.12 and Inno Setup 6.7.4 and verifies their
published checksums. Run the scripts in the same PowerShell session. Alternatively,
provide Maven on `PATH` and set `CODAPACK_ISCC` to `ISCC.exe`. `build-codapack.bat`
wraps the build script. Outputs are in `target/windows-dist/`.

The current CRAN rJava 1.0-18 Windows binary omits JRI. If its DLL is missing,
the build downloads the pinned rJava 1.0-18 source, verifies its SHA-256, applies
[upstream PR #356](https://github.com/s-u/rJava/pull/356) and compiles rJava/JRI
with Rtools against the bundled R and JDK. The patch is included in
`tools/windows/rjava-jri.patch`; provenance is recorded in `runtime-versions.txt`.
GitHub's R setup supplies Rtools. No compiler is needed by end users.

The build downloads other Windows binary R packages and rebuilds the application with
Windows JavaFX natives. Do not copy a Linux-built fat JAR into a Windows installer.
Installation is per user by default; configuration and updates use the user's
local application data directory. Uninstalling does not remove that user data.

## Prepare a Windows Internet update on Linux

Keep the signing private key on the maintainer's machine, outside the repository
and web directory. It is not needed by GitHub Actions. Download and extract the
successful workflow's update-input ZIP into a temporary directory, then run:

```bash
# Build the matching-version maintainer tools first (JDK 25).
mvn package
tools/prepare-imae-server --windows-input /tmp/windows-update-input
tools/publish-imae-server --dry-run
# Inspect the dry run before publishing:
tools/publish-imae-server
```

This produces signed metadata and an application archive under
`imae_server/updates/windows-x64/`. Both the local tool and the downloaded build
must have the same version. Existing release archives cannot be overwritten;
use a new version for a different build. The complete installer is distributed
separately. See [the update guide](updating.md) for deployment configuration.
