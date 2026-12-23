# Files to publish below https://imae.udg.edu/codapack/

The public directory scaffold is versioned in Git. Generated ZIPs, JSON
manifest files and signatures remain ignored. Signing private keys, local SSH
settings and workspaces never belong here. Binary release assets can be
distributed through GitHub Releases without adding them to the Git history.

```
updates/
  linux-x64/
    latest.json
    latest.json.sig
    releases/2.04.1/
      application.zip
      manifest.json
      manifest.sig
  linux-aarch64/README.txt
  windows-x64/README.txt
  macos-x64/README.txt
  macos-aarch64/README.txt
```

Only platforms built and prepared on their target system have signed manifests.
The other directories deliberately have no `latest.json` until a compatible
release has been built. Follow `docs/updating.md` in the source checkout.

The source checkout provides `tools/publish-imae-server --dry-run` and
`tools/publish-imae-server`, using an ignored local deployment configuration.
No SSH destination, credentials or private keys belong in this public tree.

For manual upload, transfer each versioned release directory before updating the two latest files.
Upload `latest.json.sig` before `latest.json`; clients reject a mismatched pair.
Do not overwrite a published version archive. Serve all files over HTTPS.
Directories must have public read/search permission (0755); public files,
including JSON and signatures, must be readable by the web server (0644). Disable
caching of latest metadata; immutable version archive URLs may be cached.
The manifest includes an expiry date. Keep metadata refreshed with the signing
key. Existing web pages and full installers are maintained separately.

For this initial 2.04.1 baseline, current 2.04.1 clients correctly report no newer
version. The automatic updater becomes useful when a higher version is prepared.
Older clients need a full installer to acquire the bootstrap and Java 25.
