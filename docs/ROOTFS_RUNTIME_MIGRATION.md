# RootFS Runtime Migration

## Runtime contract

The canonical Linux filesystem tree is stored in the app-private directory:

```text
files/
  rootfs/
    usr/
    opt/
    home/
    .winlator/
      .rootfs_version
      .img_version       # compatibility marker
```

The runtime installer and new code use `RootFs` and `RootFsInstaller`. `ImageFs` and `ImageFsInstaller` remain deprecated compatibility adapters so existing Winlator components and integrations can continue to compile while their callers are migrated.

## Existing-install migration

On first RootFS lookup:

1. If `files/rootfs` does not exist and `files/imagefs` is a real directory, rename the old directory to `files/rootfs` in the same private files directory.
2. Create `files/imagefs` as a symlink to `files/rootfs` so legacy hard-coded path users continue to resolve the same data.
3. Migrate the legacy `.img_version` marker to `.rootfs_version` and keep the old marker for downgrade compatibility.
4. If both real directories already exist, do not delete or merge either automatically. Keep both and log a warning because either may contain user data.

The migration uses a directory rename, not a full filesystem copy. This avoids doubling storage during the transition and preserves container home directories and configuration.

## Installation and recovery

The base bundle is downloaded into the app's runtime cache, checked against its pinned byte count and SHA-256, and extracted into a sibling staging directory. The active RootFS is not removed during download or extraction. After extraction succeeds, the installer moves the old RootFS to a backup, preserves its `home` directory, then activates the staged tree. A failed activation attempts rollback.

The shared TAR extractor rejects absolute entry paths and parent-traversal components. Symlink entries are retained because guest RootFS trees need Linux symlink semantics; path validation is lexical so absolute guest symlinks are not incorrectly resolved against Android's host filesystem.

## Distribution status and explicit limitation

The Android runtime directory and installer API have been migrated to RootFS. However, the only verified upstream base payload available to this project is still the legacy `imagefs.tzst` archive at its existing release URL. The installer downloads that verified archive under a RootFS-specific cache name and extracts it into `files/rootfs`.

This means:

- The runtime no longer uses `files/imagefs` as its canonical directory.
- Wine and graphics-driver archives remain independently installed components.
- The verified Linux base bundle is **still a single upstream archive**.
- No independently published base RootFS layer URLs, version manifest, or checksums have been verified, so no fake or unverified modules are configured.
- This change does not claim a faster FPS, lower RAM usage, or lower temperature.

Removing the final monolithic base-archive dependency requires publishing and validating independently versioned base layers plus a manifest, then adding ordered layer installation and per-layer checksum verification.

## Validation status

Static source review is included in the migration branch. Gradle compilation, clean-install verification, in-place legacy migration, rollback simulation, container/home preservation, symlink compatibility checks, and physical-device testing remain required before merge.
