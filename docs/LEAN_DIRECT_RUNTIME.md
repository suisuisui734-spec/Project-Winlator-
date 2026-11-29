# Lean Direct Runtime

## Intent

Project Winlator is moving toward a **Lean Direct Runtime**: keep the compatibility work that Windows software actually needs, but remove duplicate setup work and optional app-side activity from the game's hot path.

This is the same *engineering principle* used by a native-style port of one game—avoid unnecessary translation and middleware—but Winlator still targets many unrelated Windows applications. It therefore cannot discard Wine, instruction translation, or graphics translation globally and remain a universal Windows compatibility environment.

## Runtime shape

```text
Windows game
    |
    v
Wine compatibility runtime
    |  (only the CPU translation path required by the selected guest architecture)
    v
One selected graphics path
    |  DXVK for compatible D3D paths
    |  VKD3D for compatible D3D12 paths
    |  WineD3D/OpenGL fallback where required
    v
Android Vulkan/OpenGL driver
    |
    v
GPU
```

The diagram describes the intended shape, not a claim that every game uses Vulkan or the same backend. A game's architecture, DirectX version, driver capabilities, extensions, and compatibility requirements determine which path is viable. A wrapper that is unnecessary for one game may be required by another.

## Rules

1. **Do not stack duplicate translation layers.** Do not add another wrapper, injector, optimizer, shader controller, or frame controller when an existing component already owns that job.
2. **Select one effective graphics route per game.** Keep the user's explicit per-game configuration. Use safe fallbacks only when a capability check gives a reliable reason.
3. **Keep Wine and CPU translation when required.** Box64/FEX and Wine are compatibility components, not optional cosmetic layers. Do not replace them with a fake direct/native path.
4. **Keep diagnostics out of release hot paths.** PE import inspection and verbose backend recommendations are developer diagnostics; normal release launches should not perform advisory analysis that does not affect execution.
5. **Make installation idempotent.** Do not decompress an unchanged graphics payload on every game launch. Cache the active installed variant and reinstall only when the source/variant changes or a required output is missing.
6. **Prefer event-driven Android signals.** Keep one thermal-state listener and let Android own thermal policy. Do not poll process or device state continuously just to apply speculative boosts.
7. **Preserve user data and recovery paths.** RootFS migrations, graphics payload updates, and per-game configuration changes must be reversible and must not silently delete old data.

## Implemented in this refactor branch

- The active graphics-wrapper archive is cached by selected variant and source identity. The wrapper ICD manifest is checked before reusing the cached installation.
- Gladio is cached by bundled version or downloaded override identity; its four expected GL/GLX symlinks are left alone when already correct.
- The BCn layer is installed only when enabled for the current GPU/profile, and the active current/legacy variant is cached. Switching variants causes the selected variant to be installed.
- Bundled asset cache identities include the app build and `DefaultVersion.GRAPHICS_LAYER_REVISION`. Increment that revision whenever bundled wrapper, Gladio, or BCn archive contents change without changing their versioned filename. Downloaded archive overrides use their file size and modification time.
- Failed extraction does not write a success marker. The next launch therefore retries the installation.
- Vulkan capability probing is skipped when the selected DX wrapper does not contain DXVK or VKD3D. PE import/runtime preflight is debug-build-only because it is advisory and does not change the selected runtime.
- The effective DX wrapper is selected against the available Vulkan baseline before wrapper DLLs are extracted. If DXVK is rejected, Wine builtin DLLs are restored; if VKD3D is rejected, the D3D12 DLLs are restored. The effective selection is cached so an unchanged fallback is not repeatedly extracted.
- The launch path no longer spawns a standalone `ldd` process whose output was only logged and never used for runtime decisions. Wine/Box64 executable permissions are updated only when the executable bit is missing.
- Separate D8VK and NGlide legacy shims are opt-in and default off. Disabling D8VK restores Wine's builtin `d3d8.dll`; custom Wine-prefix files are not broadly deleted to avoid damaging unrelated game installations.
- Lean Direct Runtime is the default for a clean installation. The saved preference is respected under Global/Balanced policies; a per-game Cool or Sustained profile remains an explicit override. The setting disables optional app-managed thread-priority scans, big-core affinity scans, sustained-performance requests, and OEM boost hooks; it does not disable compatibility components or Android thermal protection.
- The synthetic RAM Booster/LMK-pressure feature was removed from the runtime, container/game settings, and native build. The launcher no longer polls memory every two seconds or deliberately allocates memory to pressure Android's memory manager.

## Game-Only launch mode

Shortcut launches default to **Game-Only**: Winlator invokes the existing game handler through Wine directly and does not start the extra `wine explorer /desktop=...` shell command first. This avoids starting the Windows desktop shell for ordinary game shortcuts.

A per-shortcut **Game-Only Launch** option is available in Game Settings Center. Turn it off to use the Wine Explorer desktop path for applications, installers, or launchers that rely on Explorer or desktop-shell behavior. This mode does not remove Wine, Box64/FEX, wineserver, RPC, device services, audio/input services, or other compatibility dependencies. The number of remaining processes is therefore game- and prefix-dependent; no fixed process count is promised.

The launch handler (`winhandler.exe`) remains in place because it owns the existing shortcut argument/working-directory behavior. Bypassing it requires a separate, validated direct-executable launch path, including correct handling for .lnk shortcuts, DOS drive mappings, working directories, and child-process tracking.

## Deliberately retained

- Wine, the selected Box64/FEX runtime, Wine prefixes, and required Linux userspace.
- The selected graphics driver and the one compatible translation path required by the game.
- XServer/display, audio, input/controller support, networking support, and container filesystems.
- Android's own scheduler, thermal, and memory policies.
- User-configured per-game overrides and safe compatibility fallbacks.

The network-info component is event-driven and updates the guest network files when connectivity changes. No synthetic memory-pressure feature runs in the launcher; Android remains responsible for memory reclamation and process policy.

## Not implemented or not claimed

- This does not turn arbitrary Windows games into native Android ports.
- This does not eliminate all Wine/Box64/FEX/DXVK/VKD3D work.
- This does not yet provide a universal direct Vulkan renderer or a complete guest Vulkan replacement. MaliForge GX diagnostics/smoke tests are not a production game renderer.
- This does not make the upstream base RootFS bundle fully modular. The verified upstream base image is still distributed as one `imagefs.tzst` payload, installed into the canonical RootFS directory.
- No FPS, temperature, battery, or RAM improvement is claimed without repeatable physical-device testing.

## Validation plan

1. Build and run unit tests/lint for the standard Android ARM64 flavor.
2. Verify first launch installs selected wrapper, Gladio, and enabled BCn payloads; a second launch should log cache hits and avoid decompression.
3. Change the selected graphics wrapper and confirm the active variant is reinstalled; switch back and confirm it is reinstalled again.
4. Test a downloaded graphics-archive override, then replace it with a different size or modification time and confirm reinstallation.
5. Verify BCn-disabled and Adreno paths do not unpack the BCn layer.
6. Test DXVK/VKD3D selections and WineD3D/OpenGL configurations, including capability fallback and user override preservation.
7. On physical Mali/MediaTek devices, compare identical game scenes and settings over repeated sessions. Record average FPS, 1% lows/frame times, CPU/GPU load, temperature trend, battery use, and crashes. Do not optimize only for a brief peak-FPS run.

A successful CI build proves source/build integration only. Runtime behavior and performance remain pending until these device tests are recorded.
