# Compatibility Port

## Purpose

Compatibility Port is the supported execution path for Windows PC games in NXFORGE. It keeps the original Windows executable and runs it through the existing compatibility stack. It is not static recompilation, does not generate an Android APK, and does not require the user to find or enter an Android package ID.

## Execution path

```text
Windows game executable (x86 / x86_64)
                |
                v
        Wine / Proton runtime
                |
                v
       Box64 or FEX CPU layer
                |
                v
  DXVK / VKD3D / WineD3D as configured
                |
                v
     Android ARM64 + device driver
                |
                v
            Mali GPU
```

The exact components are determined by the selected container, installed runtime, game settings, and the game's API requirements. The Android application UI and host-side services remain native Android/ARM64, while the Windows game itself still uses compatibility layers.

## Per-game profiles

The game context menu provides **Configure Compatibility Port**. Its choices map to Box64 presets already supported by the launcher:

| Profile | Box64 preset | Intent |
|---|---|---|
| Use container defaults | Inherited from container | Preserve the container's preset |
| Performance | PERFORMANCE | Favor throughput; compatibility may vary by game |
| Balanced | INTERMEDIATE | General-purpose compromise |
| Compatibility | COMPATIBILITY | Favor broader compatibility |
| Stability | STABILITY | Prefer conservative behavior |

The selected value is stored in the game's shortcut metadata. XServerDisplayActivity reads the per-game box64Preset and passes it to the guest launcher, so the setting is consumed by the existing runtime. The profile does not silently change the Vulkan driver, DXVK version, resolution, Wine/Proton version, or Android thermal policy. Those remain controlled by their existing game/container settings.

## Runtime routing

- A shortcut with a valid container uses COMPATIBILITY_PORT.
- A shortcut without a container is reported as unsupported rather than attempting a broken launch.
- The normal launch still opens XServerDisplayActivity with the selected container and Windows shortcut path.
- Existing game settings continue to supply the graphics wrapper, graphics driver, audio driver, CPU translator, environment variables, and resolution.

## Removed approaches

This implementation intentionally removes:
- Static-recompiled ARM64 package linking.
- Manual Android package-ID entry and third-party app launching.
- The extra package-visibility query that was needed only for package discovery.

There is no universal x86/x64-to-ARM64 static recompiler in this project. A generic Windows EXE cannot be turned into a native Android game by changing launcher settings.

## Performance and validation limits

The profiles select existing Box64 presets; they do not guarantee a specific FPS gain. The best setting depends on the game's CPU workload, graphics API, GPU load, and runtime compatibility. Validate performance with repeatable in-game tests, frame-time measurements, and sustained thermal checks on the target device. CI tests do not replace physical-device benchmarks.
