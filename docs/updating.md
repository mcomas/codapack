# Internet updates

Packaged CoDaPack 2.04.1 introduces a stable Java bootstrap and a small external
updater. The production server is `https://imae.udg.edu/codapack/updates/`.
The client appends its platform, for example `linux-x64/latest.json`.
Public release directories use mode 0755 and files use mode 0644 on POSIX.
The private runtime store keeps its separate restrictive permissions.

## User experience

- **Help > Check for updates...** checks manually. **Configuration > Check for
  updates at startup** enables/disables a background check 15 seconds after startup.
- The user can download/restart, postpone, or skip a specific version. Offline
  automatic checks do not interrupt startup; manual failures show an explanation.
- A download is accepted only after its signed metadata, exact size and SHA-256
  agree. Production requests use HTTPS and never follow redirects. Plain HTTP is
  supported only on loopback for tests. HTTP 200 and 203 responses are accepted;
  the content must still pass every signature and digest check. HTML error pages
  are rejected with an explicit public-access diagnostic.
- Java/R/package requirements are checked before downloading. A different runtime
  requires the full installer; the updater does not install R packages or runtimes.
- All tables, including newly imported ones, are snapshotted before closing and
  restored after restart. Detection limits are preserved by the workspace format.
  The restored session is marked as changed and retains the original workspace
  save path. Output/plot windows are not restored: the update prompt explicitly
  asks the user to save results before proceeding. Cancel leaves the session open.

## Files and rollback

The installed bootstrap jar and native Java/R/JRI installation are never changed.
Each complete new application (jar, YAML menu, R scripts and help) is extracted
into an immutable per-user release directory. Only an `active.json` pointer is
replaced, using an atomic same-filesystem move. A partially extracted release
cannot become active. Failed downloads/extractions leave the previous version
alone. The original installation is the fallback for the first update.

The bootstrap verifies the cached signed manifest and every release file before
launching it. It passes managed resource paths explicitly, so a saved legacy
`r-script-path` cannot mix old helpers with new code. Preferences, recent files
and user extensions remain in their existing locations. On macOS, downloaded
code/resources are outside the `.app`; its signed bundle and embedded R paths
are not modified. Native compatibility and packaging must still be verified on
each target OS before publishing there.

A separate JVM runs the new app. Startup acknowledgement requires the expected
version, loaded core menus and R availability. The supervisor allows 90 seconds;
if startup fails it restores the previous pointer and starts the old version with
the recovery workspace. Failed updates and launch logs are retained in the update
store. An interrupted extraction leaves the old pointer; an interrupted activation
leaves either the complete old or complete new pointer. A pending release is
checked again on the next launch. A confirmed previous release is retained.

Store roots (followed by an installation-specific ID):

- Linux: `$XDG_DATA_HOME/codapack/updates`, normally `~/.local/share/codapack/updates`.
- Windows: `%LOCALAPPDATA%/CoDaPack/updates`.
- macOS: `~/Library/Application Support/CoDaPack/updates`.

Recovery workspaces and logs are private user data. The store directory is mode
0700 where POSIX permissions are supported. It is not part of the server payload.
Old release/job directories are deliberately retained for recovery; this initial
implementation does not delete them automatically. Do not delete the active or
previous release while CoDaPack is running.

Existing releases without this bootstrap must first install 2.04.1 or later using
a full installer. Development execution through Maven/classes has no automatic
installation, though checking for a release still works. Packaged jars should be
launched via their manifest (`java -jar ...`), which enters `coda.update.Launcher`.

## Preparing imae_server

`imae_server/` has a versioned public scaffold: its README, platform instructions
and empty release-directory placeholders. Generated ZIPs, JSON manifests and
signatures are excluded by `.gitignore`. Once prepared, its contents mirror the
files to add below `/codapack/` on the web server. Existing
web pages and downloads are not replaced. Each platform has its own signed
manifest and archive because JavaFX contains platform-specific native libraries.
Build on the target OS/architecture; do not copy Linux manifests into the
Windows or macOS directories. A Windows build produced by GitHub Actions can
be signed on Linux with `tools/prepare-imae-server --windows-input DIRECTORY`;
see the [Windows installer guide](windows-installer.md). The Apple Silicon
workflow also supplies macOS update inputs, prepared with `--macos-input DIRECTORY`;
see the [macOS installer guide](macos-installer.md).

1. Update `pom.xml`, `CoDaPackConf.CoDaVersion`, packaging version and
   `update-release-notes.txt` consistently. Review `update-requirements.json` for
   R/package API requirements; the Java minimum is read from the built class
   format. Keep the existing public key.
2. Build with JDK 25 and `mvn package`. This also embeds the standalone updater.
3. Set `CODAPACK_SIGNING_KEY` to the private PKCS#8 Ed25519 key if it is not at
   `${XDG_DATA_HOME:-~/.local/share}/codapack-release/signing-private.pk8`.
4. Run `tools/prepare-imae-server`. The tool refuses to overwrite an existing
   version archive. It verifies the built jar version and platform natives, then
   creates the ZIP and signed metadata. For an unpublished local draft only,
   move its generated platform/release directory aside before rebuilding it.
5. Upload the immutable release directory first, then `latest.json.sig`, and
   `latest.json` last. During a signature/manifest mismatch clients reject the
   update and can retry. Configure the web server not to cache `latest.json`
   or its signature; version archive URLs can be cached as immutable.
6. Publish with `tools/publish-imae-server` as described below, or upload manually.
7. Test from a packaged installation of an older bootstrap-capable release.
   Verify the native environment, user extension folder, recovery and restart on
   each target platform. Publishing is an explicit maintainer command; CI never deploys.

The initial folder prepared here contains Linux x64's 2.04.1 payload. Other
platform directories contain instructions, not pretend release manifests.
No installer is generated or uploaded by this tool. The download-page button
opens `https://imae.udg.edu/codapack/` for full installers.

## Binary assets on GitHub

Keep generated release archives out of the Git history. When a release is ready
and its binaries correspond to the tagged source, attach the ZIP and its signed
manifest pair to the matching GitHub Release. Use platform-specific asset names,
for example `codapack-VERSION-linux-x64-application.zip`,
`codapack-VERSION-linux-x64-manifest.json` and
`codapack-VERSION-linux-x64-manifest.sig`, to avoid name collisions across
platforms. Renaming a ZIP does not change its bytes or digest.

The automatic updater still uses the platform layout on the project web server;
GitHub Release assets are an additional distribution channel. They are uploaded
explicitly when publishing a release, not by committing `imae_server` or by CI.

## Publishing through SSH and rsync

The public repository contains the publisher and a generic configuration example.
Your actual SSH destination belongs in `.imae-deploy.json` at the project root,
which is ignored by Git. It contains connection settings, not passwords or keys.
SSH authentication stays in the user's SSH configuration/agent. The signing key
is not needed for uploading already prepared releases.

Create the local configuration once:

```sh
cp tools/imae-deploy.example.json .imae-deploy.json
chmod 600 .imae-deploy.json
# Edit host, user, port, website path and public updates URL.
```

Then preview and publish:

```sh
tools/publish-imae-server --dry-run
tools/publish-imae-server
```

Use `--config /path/to/local-config.json` for an alternative local file. Keep
that file outside the repository if it is not the default ignored filename.
The helper needs Python 3, rsync, SSH, and OpenSSL with Ed25519 support. It uses
batch-mode SSH and requires an already trusted host key; it does not disable host
verification or prompt for credentials. There is no production destination in
the script or in the public example.

Before transferring, the publisher verifies signatures, manifest lifetime and
archive hashes. Only complete prepared platforms are selected. It checks hashes
of existing remote archives and refuses to replace a published ZIP with different
bytes. It transfers only the website's `updates/` subtree, with no deletion flags,
in three phases: archives, versioned metadata plus latest signatures, and latest
manifests. Files are staged by rsync and renamed into place, with directories
0755 and files 0644. Earlier releases and the rest of the website are retained.

A remote `.publish-lock` directory serializes publisher runs; a dry run creates
no lock and changes no remote files. After publishing, the helper checks public
HTTPS metadata byte-for-byte and the ZIP's HTTP size. If a connection failure
leaves a stale lock, inspect the remote `updates/.publish-lock` before removing
it; do not remove a lock while another publication is running.

Run the publisher's local tests with:

```sh
python3 -m unittest discover -s tools/tests -p 'test_*.py'
```

These tests mock SSH/rsync and never connect to or publish on the real server.

## Signing key and manifest lifetime

The public key is committed as `src/main/resources/updates/public-key.der` and
embedded in both jars. The private key is **outside Git and outside imae_server**.
Keep a protected backup: future automatic releases must use the same key. Losing
or rotating it requires a new trusted full installer for the affected clients;
there is no unsigned fallback or remote key replacement.

The signed manifest expires after 180 days; already installed releases continue
to boot after expiry. Publish a new release, or refresh the existing manifest
with the signing key before it expires (see the refresh command below). Archive
contents remain immutable. A version is never downgraded by a normal update.
The full installer URL is fixed in the client, not supplied by downloaded code.

Refresh metadata without changing archives:

```sh
tools/prepare-imae-server --refresh
```

Upload the refreshed signature and manifest pairs after running it. Refresh also
repairs public-read permissions on generated manifests and signatures. On the
web server, the update directories must be searchable/readable (0755), and all
public update files readable (0644). If JSON/signature requests return 403 while
the ZIP is accessible, check their permissions; do not make the signing key
public or place it in this tree.

## Verification

`mvn test` includes parser, signature verification, expiry, version comparison,
archive-path/size/digest validation, activation and rollback tests, plus a local
HTTP server. The tests need loopback networking but no internet, R or display.

Optional integration entry points in `target/test-classes`:

- `coda.update.UpdateProcessSmoke JAR TEMP_DIRECTORY` checks a real bootstrap,
  separate updater JVM, readiness failure/rollback and recovery argument passing.
  It copies the jars into the temporary directory and replaces their public key
  with an ephemeral test key; it does not use the release signing key.
- `coda.gui.UpdaterGuiSmoke PROJECT TEMP_DIRECTORY` checks the real Swing menu,
  signature error dialog, Java/R requirements, recovery save state and session
  preservation against a loopback release server. This needs R/JRI and a display.

The runtime override `-Dcodapack.update.home=...` isolates test stores.
Production server/key checks cannot be disabled by a manifest.
