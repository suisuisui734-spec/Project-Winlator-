# Modular RootFS

## Goal

Replace the app's single packaged `imagefs.tzst` payload with independently generated Zstandard-compressed layers while preserving the existing runtime layout and installer behavior.

## Build pipeline

The Gradle task `prepareModularRootFs` downloads the existing upstream RootFS archive into `app/build/generated/rootfs-source/` as a build-only input. It streams the tar entries into three output archives:

| Layer | Included paths |
|---|---|
| `system.tzst` | All entries not assigned to the other layers |
| `libraries.tzst` | `/lib`, `/lib64`, `/usr/lib`, `/usr/lib64`, and `/usr/local/lib` |
| `shared-data.tzst` | `/usr/share` and `/usr/local/share` |

The generated files and `manifest.json` are placed in `app/build/generated/rootfs-assets/rootfs/` and added to the Android main asset source set. The `.tzst` assets are configured as APK `noCompress` files to avoid pointless ZIP recompression. The downloaded source archive remains outside the asset source set, so a clean build packages the three generated layers rather than the monolithic source archive.

The splitter streams entries and file contents; it does not expand the entire RootFS into a second uncompressed staging tree.

## Install pipeline

`ImageFsInstaller` checks the manifest format, layer names/order, file sizes, and SHA-256 hashes for all three layer assets before clearing the existing RootFS. When validation succeeds, it extracts the layers in this order:

1. `rootfs/system.tzst`
2. `rootfs/libraries.tzst`
3. `rootfs/shared-data.tzst`

Wine and graphics-driver installation then continue through the existing code. The RootFS version is advanced to 22 so an existing version-21 installation is rebuilt once. The installer keeps the existing home-directory preservation behavior.

If the modular package is unavailable, the installer can still use `imagefs.tzst` when a legacy asset is present. A failed partial modular extraction is cleared before attempting that legacy fallback.

## Compatibility boundaries

- The Linux RootFS is not removed. Wine, Box64/FEX, graphics drivers, Vulkan, audio, and container tools still need its files.
- The private directory remains `files/imagefs`; this avoids changing container paths and existing prefix references.
- The old archive is still the initial build-time source. This branch changes the payload format and installation flow; it does not yet provide independently maintained upstream module releases.
- The layers are extracted into one coherent directory, not mounted as an OverlayFS stack. This avoids requiring Android kernel OverlayFS support and preserves the current path model.
- Separate Zstandard streams may have different compression efficiency from one monolithic stream. No APK-size or performance gain is claimed until measured.
- A build requires network access to the same upstream archive currently used by the project.

## Validation checklist

Before merging or distributing an APK:

- Run `./gradlew :app:assembleStandardDebug` (and repeat for the other intended flavors).
- Confirm the APK contains `rootfs/manifest.json` and all three `.tzst` layers.
- Confirm the APK does not contain `imagefs.tzst` from the generated source archive.
- Install over a clean app data directory and confirm first-run RootFS installation completes.
- Upgrade an installation containing an existing `home` directory and verify user data is retained.
- Launch a container, verify Wine, audio, input, graphics wrappers, and Vulkan diagnostics.
- Compare APK size, installed RootFS size, install duration, startup time, RAM, and temperature on the same device and game settings.

CI compilation alone is not physical-device validation.
