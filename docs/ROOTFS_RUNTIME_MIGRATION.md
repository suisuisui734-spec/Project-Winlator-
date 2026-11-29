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
      .rootfs_version   # canonical version marker
      .img_version      # read once from upgraded legacy installs, not written by new builds
```

All internal runtime code uses `RootFs` and `RootFsInstaller`. `ImageFs` and `ImageFsInstaller` remain deprecated compatibility classes for external/source-level compatibility only; no app runtime component calls them. New code must not use the old API.

## Existing-install migration

On first RootFS lookup:

1. If `files/rootfs` does not exist and `files/imagefs` is a real directory, rename the old directory to `files/rootfs` in the same private files directory.
2. If a previous build left an `imagefs` symlink, remove the symlink itself without following it; the canonical `rootfs` tree is not traversed or deleted.
3. Read the old `.img_version` marker and create `.rootfs_version` when needed. New builds write only `.rootfs_version`.
4. If both real directories already exist, `files/rootfs` remains canonical. Preserve the separate legacy directory without reading, merging, or deleting its contents.

The migration uses a directory rename, not a full filesystem copy. This avoids doubling storage during the transition and preserves container home directories and configuration.

## Installation and recovery

The base bundle is downloaded into the app's runtime cache, checked against its pinned byte count and SHA-256, and extracted into a sibling staging directory. The active RootFS is not removed during download or extraction. After extraction succeeds, the installer moves the old RootFS to a backup, preserves its `home` directory, then activates the staged tree. A failed activation attempts rollback.

The shared TAR extractor rejects absolute entry paths and parent-traversal components. Symlink entries are retained because guest RootFS trees need Linux symlink semantics; path validation is lexical so absolute guest symlinks are not incorrectly resolved against Android's host filesystem.

## Distribution status and explicit limitation

The Android runtime directory and installer API have been migrated to RootFS. However, the only verified upstream base payload available to this project is still the legacy `imagefs.tzst` archive at its existing release URL. The installer downloads that verified archive under a RootFS-specific cache name and extracts it into `files/rootfs`.

This means:

- The runtime uses `files/rootfs` as its canonical directory and does not create or rely on an `imagefs` symlink.
- `files/imagefs` is referenced only by the one-time migration path for existing installations; an exceptional rename failure temporarily preserves the old directory for recovery.
- Wine and graphics-driver archives remain independently installed components.
- The verified Linux base bundle is **still a single upstream archive**.
- No independently published base RootFS layer URLs, version manifest, or checksums have been verified, so no fake or unverified modules are configured.
- This change does not claim a faster FPS, lower RAM usage, or lower temperature.

Removing the final monolithic base-archive dependency requires publishing and validating independently versioned base layers plus a manifest, then adding ordered layer installation and per-layer checksum verification.

## Validation status

Static source review is included in the migration branch. Gradle compilation, clean-install verification, in-place legacy migration, rollback simulation, container/home preservation, obsolete-symlink removal, and physical-device testing remain required before merge.
