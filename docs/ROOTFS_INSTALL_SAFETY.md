# RootFS Installation Safety

## Current upstream behavior

The current `main` branch downloads the verified upstream `imagefs.tzst` archive into a temporary runtime directory, validates the expected size and SHA-256, extracts it into the private RootFS directory, then deletes the temporary archive after successful installation.

The earlier modular-packaging attempt was based on a stale revision and bundled generated layers into the APK. That conflicts with the current runtime-download model and was closed rather than merged.

## Corrected changes

- Extract the verified archive into a sibling staging directory instead of clearing the active RootFS first.
- Keep the current RootFS untouched if archive extraction fails.
- After extraction succeeds, move the old RootFS to a backup and move the staging directory into place.
- Preserve the existing `home` directory by moving it into the staged RootFS during the swap.
- Attempt rollback if activation of the staged directory fails.
- Recover an interrupted previous swap when a backup exists but the active RootFS is missing.
- Reject absolute and parent-traversal TAR entry paths in the shared extractor.

## Limits

This patch does not eliminate the upstream archive as the verified source payload. It also does not publish independent RootFS layers or create an OverlayFS mount stack. Those require a stable module source, versioned release assets, and a manifest with verified checksums. The existing runtime-download architecture remains intact to avoid embedding a large RootFS into the APK.

## Validation

Static review only. Gradle compilation, archive extraction, rollback, home-directory migration, and device testing remain to be run in CI or on a device.
