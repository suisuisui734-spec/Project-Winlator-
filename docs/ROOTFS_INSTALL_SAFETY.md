# RootFS Installation Safety

## Current upstream behavior

The legacy runtime directory was `files/imagefs`. The RootFS migration moves an existing real directory to `files/rootfs` on first lookup. It does not create a new compatibility symlink; a symlink left by an earlier build is removed without following it. Internal app code uses `RootFs` and `RootFsInstaller`. `ImageFs` and `ImageFsInstaller` remain deprecated adapters only, with no active runtime callers.

The only verified upstream base payload is still named `imagefs.tzst`. It is cached as a RootFS base bundle, checked by expected size and SHA-256, and extracted into the canonical RootFS directory.

## Corrected changes

- Extract the verified archive into a sibling staging directory instead of clearing the active RootFS first.
- Keep the current RootFS untouched if archive extraction fails.
- After extraction succeeds, move the old RootFS to a backup and move the staging directory into place.
- Preserve the existing `home` directory by moving it into the staged RootFS during the swap.
- Attempt rollback if activation of the staged directory fails.
- Recover an interrupted previous swap when a backup exists but the active RootFS is missing.
- Reject absolute and parent-traversal TAR entry paths in the shared extractor.

## Limits

The runtime directory/API is decoupled from the ImageFs Java API and active `files/imagefs` path. The distribution payload is not yet independently modular. No verified base-layer URLs, release assets, or layer checksums are available in this repository. The current single upstream base archive therefore remains the bootstrap source; no OverlayFS stack or modular base update is claimed. The Wine and graphics-driver assets continue to be installed separately.

## Validation

Static review only. Gradle compilation, archive extraction, rollback, home-directory migration, and device testing remain to be run in CI or on a device.


See [ROOTFS_RUNTIME_MIGRATION.md](ROOTFS_RUNTIME_MIGRATION.md) for the directory migration, compatibility contract, and remaining packaging work.
