# Direct Container Runtime

## Product behavior

The launcher entry point opens the last usable container directly. The normal startup path does not display the Game Library, container list, settings drawer, runtime manager, or other management screens.

The management activity remains available internally as a first-run and recovery path. It is used only when the RootFS is missing/out of date, no container exists, or no installed Windows runtime matches an existing container. The app deliberately does not create an empty container automatically: creating a valid Wine prefix requires a compatible runtime and prefix template.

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

The ARM64-only application retains older compatibility archives for existing containers and games whose saved settings select them. Removing those archives before the component catalog can reliably install and validate every alternative would make some saved configurations fail. APK-size reduction is therefore deferred until on-demand installation and fallback behavior are verified end to end.

Runtime data, Wine prefixes, RootFS, game files, and caches remain in app storage rather than being embedded as a second filesystem copy inside the APK.

## Device validation

CI can validate source, compile, lint, and inspect APK contents. Actual FPS, 1% lows, frame pacing, temperature, battery drain, and long-session stability must be measured on physical hardware with the same game, scene, resolution, driver, and runtime settings. No FPS improvement is claimed from the launcher change alone.
