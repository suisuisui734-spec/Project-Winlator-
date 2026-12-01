# NXFORGE Compatibility Engine

## Purpose

The Compatibility Engine is a per-game configuration resolver layered over the existing Windows compatibility runtime. It analyzes a readable Windows PE executable, inspects its imported graphics libraries, checks the installed Wine runtime capability, and resolves a supported Box64 preset for the next launch.

It does **not** recompile a Windows EXE, produce an Android APK, or turn a game into a native ARM64 application. The game still runs through Wine/Proton, Box64, and the configured graphics translation stack.

## Execution path

```text
Windows game executable (x86 / x86_64)
                |
                v
       Bounded PE inspection
       - machine architecture
       - imported DLL names
       - graphics/input/runtime hints
                |
                v
        Runtime capability check
       - Wine x86_64 runtime
       - WoW64 files for x86 PE
       - ARM64EC excluded by NXFORGE policy
                |
                v
       Compatibility Engine resolver
       - requested user profile
       - automatic conservative profile
       - inherited container preset
       - fallback candidates
                |
                v
        XServerDisplayActivity
       - apply per-game Box64 preset
       - inspect Vulkan capabilities
       - use existing graphics safe fallback
                |
                v
       Wine / Proton + Box64
       DXVK / VKD3D / WineD3D
                |
                v
       Android ARM64 + device driver
```

The PE reader is bounded and read-only. It checks the executable metadata and a bounded set of import descriptors; it does not load or execute the selected file during analysis. Graphics import names are hints about likely API use, not proof of the actual rendering path. Dynamic API loading, launchers, middleware, anti-cheat, and game-specific behavior can make static imports incomplete.

## Automatic profile policy

The shortcut menu provides **Configure Compatibility Engine**. The default mode is **Automatic (detect per game)**.

| Evidence | Initial Box64 preset | Reason |
|---|---|---|
| x86 PE, or DirectDraw / Direct3D 8 / Direct3D 9 imports | COMPATIBILITY | Conservative choice for older or mixed-bitness workloads |
| x86_64 PE with other or unknown graphics imports | INTERMEDIATE | Conservative general starting point |
| User selects Performance | PERFORMANCE | Explicit user choice; never selected automatically from PE imports alone |
| User selects Stability | STABILITY | Explicit user choice |
| User selects Use container defaults | Container's saved preset | Removes the per-game override and inherits container configuration |

These are heuristics, not per-game benchmark results. PE architecture and imported DLLs cannot reveal CPU/GPU bottlenecks, frame pacing, thermal headroom, or whether a game benefits from aggressive Dynarec settings. Performance is therefore not automatically selected. The selected preset is stored in the shortcut metadata and is consumed by the existing guest launcher as its per-game Box64 preset.

## Runtime capability checks

- x86_64 executables are routed to the configured 64-bit Wine compatibility runtime.
- x86 executables require a detected WoW64-capable Wine runtime. Box64 or FEXCore alone does not provide the missing Wine 32-bit support files.
- ARM64EC is excluded from the selected NXFORGE compatibility policy. If the selected container points to an ARM64EC Wine runtime, the launcher stops before starting the session and asks the user to select a standard x86_64 Wine/Proton runtime with Box64.
- Unknown or unsupported PE formats are recorded as unsupported by the planning layer. The existing launch path remains available; the planner does not claim the game is compatible.

A capability result is not a guarantee that Wine can successfully launch every game. Runtime libraries, prefix state, DRM, launchers, anti-cheat, and individual game behavior still matter.

## Graphics capability fallback

The engine uses the existing Android Vulkan capability detector and graphics backend selector to record per-API recommendations. The current launcher also keeps the existing safe DX wrapper fallback: when the requested DXVK/VKD3D route is not supported by detected Vulkan capabilities, `GraphicsFallbackManager` can select the configured safe alternative before the wrapper DLLs are installed.

This remains separate from Box64 profile selection. The planner does not silently change the installed Wine/Proton version, Vulkan driver package, resolution, audio driver, controller layout, or Android thermal policy. The chosen and effective DX wrapper are saved for the execution-profile screen.

Graphics API import analysis and the device capability detector are best-effort signals. They do not replace actual in-game validation, and a Vulkan backend recommendation is not a promise of performance or correctness.

## Fallback and runtime feedback

After a guest process exits, NXFORGE stores its exit status. A zero exit clears the pending fallback suggestion. A non-zero status records a warning and exposes the next known Box64 preset from the engine's fallback order.

A non-zero exit code is **not automatically considered a crash**. It can be a normal application exit with an application-specific status. Therefore:

1. NXFORGE records the status.
2. It offers a fallback candidate in the game shortcut menu.
3. The user decides whether to apply it.
4. The next launch uses the newly saved per-game preset.

The fallback is not silently applied and does not modify the container-wide preset. A game should be compared using repeatable play sessions before deciding that one preset is better.

Fallback order for the known presets:

- PERFORMANCE → INTERMEDIATE → COMPATIBILITY → STABILITY
- INTERMEDIATE → COMPATIBILITY → STABILITY
- COMPATIBILITY → STABILITY → INTERMEDIATE
- STABILITY → COMPATIBILITY → INTERMEDIATE

## Removed approaches

This implementation intentionally excludes:

- Static-recompiled ARM64 package linking.
- Manual Android package-ID entry and third-party app launching.
- Extra package-visibility queries needed only for that package discovery.
- Automatic ARM64EC selection for this target compatibility route.

There is no universal x86/x64-to-ARM64 static recompiler in this project. A generic Windows EXE cannot be turned into an Android-native game by changing launcher settings.

## Current boundaries and validation

- The Compatibility Engine selects among existing runtime settings; it is not a replacement for Wine/Proton, Box64, DXVK, VKD3D, WineD3D, or the Android Vulkan driver.
- Automatic selection currently uses PE machine type and imported graphics library names. It does not yet use measured per-game FPS, GPU/CPU load, frame time, or thermal behavior.
- The current graphics capability path uses the installed device driver; Mali/MediaTek support depends on the actual driver and game.
- Performance profiles do not guarantee a specific FPS gain, lower temperature, or fewer crashes.
- Unit tests validate selection rules. CI does not replace sustained testing on the Infinix Hot 50 4G / Helio G100 / Mali-G57 MC2 or other physical devices.

Use repeatable in-game tests and compare frame time, stability, temperatures, power, and logs before accepting a profile. Do not infer performance from the profile name alone.
