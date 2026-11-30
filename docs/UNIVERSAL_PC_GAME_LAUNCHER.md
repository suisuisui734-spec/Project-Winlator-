# NXFORGE FUSION — Universal PC Game Launcher

## Product promise

NXFORGE is a game launcher for Android. A user should be able to browse a game library, import a PC game, select its game profile, press Play, and return to the library when the session ends.

The launcher must not require the user to think in terms of a Windows desktop, desktop shell, or container for ordinary gameplay. Runtime Profiles remain an advanced compatibility setting rather than the main product workflow.

## Why "native-style" is a strategy, not a universal binary converter

A dedicated native port can remove most of the compatibility work because the game has been adapted or recompiled for the target platform. A universal launcher cannot assume this for arbitrary Windows games.

There are two distinct cases:

1. **A genuine Android/ARM64 build exists.** The launcher can delegate to that native build or a game-specific native execution provider. Wine and x86/x64 CPU translation are not required for that build.
2. **Only a Windows x86/x64 build exists.** The launcher still needs CPU instruction compatibility and Windows API compatibility. A graphics translator may also be needed. Removing these components globally would break the game rather than make it native.

NXFORGE should hide these implementation details from the user and choose the shortest correct execution route automatically. It must not label an ordinary Wine/Box64 launch as a native port.

## Target architecture

```text
                 ANDROID GAME LAUNCHER
                          |
                          v
                     GAME LIBRARY
                          |
                          v
                  GAME PROFILE STORE
                          |
                          v
                 EXECUTION ROUTE SELECTOR
                    /             \
                   /               \
      NATIVE ANDROID/ARM64       WINDOWS PC BUILD
          PROVIDER                   PROVIDER
              |                         |
              v                         v
       Android native APIs       Minimal compatibility core
              |                  CPU translation if needed
              |                  Windows API if needed
              |                         |
              |                         v
              |                   Graphics API router
              |                  D3D9/10/11 -> DXVK
              |                  D3D12     -> VKD3D
              |                  fallback  -> WineD3D
              |                         |
              +-------------+-----------+
                            |
                            v
                 ANDROID GRAPHICS DRIVER
                            |
                            v
                           GPU
```

This is the target architecture. The current branch implements the launcher-facing changes and a lean Windows compatibility path. A release-build PE preflight now resolves a shortcut's host executable through its profile drive map, checks the PE architecture and static graphics imports, and inspects the installed Wine runtime for WoW64/ARM64EC capability. Its result is saved with the per-game shortcut and exposed through **Automatic Execution Profile** in the game menu. This is a conservative route/diagnostic step; it does not convert Windows binaries or dynamically rewrite every game's runtime settings. Complete capability-driven provider selection and the native Android provider remain unfinished.

## User-facing application

### Primary surface — Game Library

- **Add PC Game** opens the Android document picker for a Windows `.exe`.
- The original executable and neighboring game files remain in the selected shared-storage folder; the launcher stores a DOS-path shortcut rather than copying only the executable.
- If no Runtime Profile exists, the launcher creates a default one from an installed Wine/Proton runtime. If no runtime is installed, the runtime setup dialog is opened.
- The current path bridge supports shared internal storage mapped to the profile's `F:` drive. Removable SD/USB volumes and arbitrary cloud document providers are not automatically mapped yet.
- The launcher resolves the original executable path rather than copying only the executable, so files beside the game remain in the same installation directory.
- If no Runtime Profile exists, the launcher selects an installed Wine/Proton runtime and creates a default compatibility profile automatically. If no Windows runtime is installed, the runtime setup dialog is shown.
- The current path bridge maps games inside shared internal storage to the existing profile drive mapping. Removable-volume and arbitrary cloud-provider mapping are not yet implemented.

- Opens first on a clean launch.
- Shows installed/imported PC game shortcuts and artwork.
- Supports search, sorting, per-game launch settings, and direct launch.
- Uses Game-Only launch by default; no extra Windows desktop shell is started for a normal shortcut.
- Returns to the library after backing out of a game session.

### Secondary surface — Runtime Profiles

- Not the first screen.
- Used only when a game requires a separate set of runtime dependencies or compatibility options.
- Should be presented as execution profiles, not Windows containers.
- Existing profile data must remain accessible during the transition.

### Advanced tools

Graphics drivers, runtime components, controller mapping, file access, and diagnostic tools are secondary. Developer diagnostics should be hidden or disabled during ordinary play sessions.

## Execution rules

1. Prefer a genuine native ARM64 Android build when one is available and verified.
2. Use Wine/Proton only for Windows API compatibility that a Windows build needs.
3. Use Box64/FEX only for guest CPU architectures that require translation on the host.
4. Select only the graphics translation components needed by the active Direct3D APIs and game. Some games use more than one graphics API, so routing is per API requirement, not one blindly selected DLL for everything.
5. Do not stack duplicate wrappers, injectors, overlays, shader managers, frame controllers, or optimizer processes.
6. Keep audio, input, display, filesystem, and networking bridges only where the selected execution provider requires them.
7. Use event-driven thermal/device signals and let Android own scheduling, thermal throttling, and memory reclamation.
8. Never allocate artificial memory pressure or force-stop Android background apps as a game optimization.
9. Cache runtime assets by version/source identity; do not decompress unchanged payloads each launch.
10. Preserve saves, prefixes, game files, and recovery paths.

## What "universal" means

Universal refers to the launcher workflow and extensible provider architecture—not a guarantee that every PC game will run. Each title may depend on unsupported APIs, DRM/anti-cheat, codecs, CPU features, drivers, or external services. Compatibility must be measured per game.

A native route is available only when a real native game build or supported game-specific port exists. The launcher cannot transform arbitrary Windows executables into native Android binaries simply by removing Wine or renaming the runtime.

## Implementation phases

### Phase 1 — Launcher identity and workflow
- NXFORGE application identity and package IDs.
- Game Library as the default home screen.
- Game-Only launch as the default for shortcuts.
- Runtime Profiles moved out of the primary game-library experience.
- RAM Booster and synthetic memory pressure removed.
- Diagnostic tools hidden from the normal launcher navigation.

### Phase 2 — Execution provider separation
- Release-build PE preflight now resolves DOS/drive-mapped shortcuts to their actual host files rather than treating a DOS path as an Android file path.
- Detect PE machine architecture and static imports for Direct3D, OpenGL, and Vulkan; persist the conservative execution plan per game.
- Check installed Wine runtime layout for WoW64 files and verify ARM64EC runtime selection before reporting support.
- Show the saved route, status, CPU translator, and graphics API hints in the library's per-game menu.
- Define an execution request containing game path, working directory, arguments, architecture, graphics requirements, and profile reference.
- Separate native Android execution from the existing Windows compatibility backend.
- Keep the existing Windows launch path working while the provider contract is introduced.
- Do not route to a native provider unless a valid native build is present.

### Phase 3 — Automatic compatibility routing
- Detect executable architecture and relevant graphics API requirements.
- Check device and driver capabilities.
- Choose the minimum compatible CPU/API/graphics path.
- Preserve an explicit per-game override and safe fallback.

### Phase 4 — Device validation
- Build and run Android unit tests/lint.
- Validate import, launch, exit, and relaunch flows.
- Test native provider only with a real supported ARM64 game build.
- Test Windows compatibility games across x86/x64, Direct3D API, and GPU-driver combinations.
- Measure average FPS, 1% lows, frame times, CPU/GPU utilization, temperature trend, battery use, and crashes during sustained sessions.

## Current limitations

- The current branch primarily launches Windows executables through a compatibility backend.
- A general native ARM64 game provider is not implemented.
- There is no general-purpose engine recompiler or binary translator that converts arbitrary Windows games to native Android.
- Universal game compatibility and native-equivalent performance are not claimed.
- The UI rebrand and launcher-first workflow do not by themselves change how a Windows game executes.
