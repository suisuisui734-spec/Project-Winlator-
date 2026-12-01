# Direct Container Runtime

## Product behavior

The launcher entry point opens the last usable container directly. The normal startup path does not display the Game Library, container list, settings drawer, runtime manager, or other management screens.

The management activity remains available internally as a first-run and recovery path. It is used when the RootFS, bundled Proton runtime, storage permission, or a usable container is missing. A new **Settings** item in the active session drawer opens the current container's full settings editor, including resolution, graphics, audio, emulator, and advanced options. The app does not create an empty Wine prefix automatically: a valid prefix is created from the matching runtime's own prefix template. New containers prefer the bundled Proton 11.0-3 x86_64 runtime; existing containers keep their saved runtime selection.

## Startup sequence

1. Android launches `DirectContainerActivity`.
2. A single background bootstrap task validates RootFS and enumerates existing containers.
3. It reads the last successfully launched container ID.
4. It checks that the selected container's Wine/Proton runtime is installed.
5. It launches the existing `XServerDisplayActivity` with `container_id`.
6. If any prerequisite is unavailable, it opens the existing management/setup flow with the Containers screen selected.

Container filesystem scanning and runtime catalog inspection are kept off the UI thread. A failed lookup does not delete or rewrite container data.

## Runtime and performance policy

- Keep the existing Wine/Proton, CPU translation, graphics, audio, input, and filesystem components required by the selected game.
- Do not introduce fake RAM boosters, synthetic memory pressure, clock forcing, or continuous polling.
- Keep optional diagnostics and management UI out of the ordinary startup path.
- Preserve existing container settings and runtime selection. This change does not globally force Box64, FEX, ARM64EC, DXVK, or a particular driver.
- Container UI removal from the normal launch path can reduce startup work; it is not by itself an FPS optimization.

## APK size policy

The ARM64-only APK includes the checksum-pinned compressed RootFS base archive and the Proton 11.0-3 x86_64 runtime package. GitHub Actions fetches both assets at build time and validates SHA-256 before packaging; the compressed archives are then stored uncompressed inside the APK so the installer can stream them without an additional compression pass. On first setup, RootFS and the runtime are extracted into app storage. The APK is therefore substantially larger, but the device does not need to download those two packages through the app or Wine Manager.

Older compatibility archives remain bundled for containers that already select them. Existing RootFS data, Wine prefixes, games, and container settings remain in app storage.

## Device validation

CI can validate source, compile, lint, and inspect APK contents. Actual FPS, 1% lows, frame pacing, temperature, battery drain, and long-session stability must be measured on physical hardware with the same game, scene, resolution, driver, and runtime settings. No FPS improvement is claimed from the launcher change alone.
