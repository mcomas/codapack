# CoDaPack web-server scaffold

This tree describes the files served below `https://imae.udg.edu/codapack/`.
Git contains the instructions and empty directory structure. Release ZIPs,
JSON manifests and detached signatures are generated locally and ignored.

```text
updates/
  linux-x64/       README.txt, releases/.gitkeep
  linux-aarch64/   README.txt, releases/.gitkeep
  windows-x64/     README.txt, releases/.gitkeep
  macos-x64/       README.txt, releases/.gitkeep
  macos-aarch64/   README.txt, releases/.gitkeep
```

A prepared platform additionally contains:

```text
updates/PLATFORM/
  latest.json
  latest.json.sig
  releases/VERSION/
    application.zip
    manifest.json
    manifest.sig
```

Build the application on the target platform and run
`tools/prepare-imae-server` from the source checkout. The command creates the
release archive, signs the metadata and sets public file permissions. It
refuses to replace an already prepared version archive. Other platforms stay
as placeholders until their compatible builds have been prepared.

The maintainer can then use `tools/publish-imae-server --dry-run` followed by
`tools/publish-imae-server`. The local SSH destination is in the ignored
`.imae-deploy.json`, outside this tree. The signing private key also stays
outside both this tree and Git. Only public release files are uploaded.

For manual deployment, transfer each complete version archive first, the
metadata/signatures next, and `latest.json` last. Directories need public
read/search permission (0755), and release files need public read permission
(0644). Keep existing web pages and earlier releases.

Binary packages may also be attached to a matching **GitHub Release** when
that release is ready. They belong among the release assets rather than in
the Git history. The automatic updater continues to use the web-server paths.

See [the maintainer guide](../docs/updating.md) for signing, platform builds,
publication order, expiry renewal and recovery details.
