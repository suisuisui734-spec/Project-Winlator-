# Direct Container Runtime

## Product behavior

The launcher entry point opens the last usable container directly. The normal startup path does not display the Game Library, container list, settings drawer, runtime manager, or other management screens.

The management activity remains available internally as a first-run and recovery path. It is used when RootFS or storage permission is not ready, or when a compatible existing container cannot be resumed. A fresh installation prepares a default container from the bundled Proton prefix pack before returning to direct startup. A new **Settings** item in the active session drawer opens the current container's full settings editor, including resolution, graphics, audio, emulator, and advanced options. On a clean installation, once the bundled Proton runtime and its prefix pack are verified, the app creates one default container from that matching prefix template. It never fabricates an empty Wine prefix. Existing containers and their saved runtime selections are preserved. New containers prefer the bundled Proton 11.0-3 x86_64 runtime.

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

The ARM64-only APK bundles the Proton 11.0-3 x86_64 runtime and the validated direct Mali baseline: Box64 0.4.3, Wrapper ICD/Gladio support, DXVK 1.7.2, PulseAudio-GN, and the default Direct3D/VC runtime components. GitHub Actions verifies the Proton archive SHA-256 and inspects its runtime layout before packaging. The large legacy RootFS base archive is not embedded in the APK: first-run setup downloads it once, verifies its expected size and SHA-256, then transactionally extracts it into `files/rootfs`. This keeps the APK compact while Wine/Proton 11 itself remains available offline without downloading through Wine Manager.

Alternative DXVK/VKD3D, legacy Box64, WOWBox64/FEXCore, Adreno drivers, and alternate graphics wrappers are not duplicated in the default Mali APK. The existing content catalog and manual import paths remain available for optional variants. Before removing or changing an optional version used by an existing profile, install a compatible version or change that profile's selection. Existing RootFS data, Wine prefixes, games, and container settings remain in app storage.

## Device validation

CI can validate source, compile, lint, and inspect APK contents. Actual FPS, 1% lows, frame pacing, temperature, battery drain, and long-session stability must be measured on physical hardware with the same game, scene, resolution, driver, and runtime settings. No FPS improvement is claimed from the launcher change alone.
