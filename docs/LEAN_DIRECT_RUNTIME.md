# NXFORGE FUSION — Universal PC Game Launcher

## Product direction

NXFORGE FUSION is an Android-first **PC game launcher**. Its primary product experience is a game library: import or discover a PC game, keep its artwork and launch settings, choose a compatible execution route, and press Play.

The user-facing product is not a Windows desktop, virtual PC, or container manager. Runtime profiles are an advanced implementation detail used to isolate dependencies where necessary. The launcher opens directly to the Game Library.

## The native-style principle

The engineering principle is inspired by dedicated native ports of individual games: remove work that the game does not need and use the shortest correct path to the device hardware.

That does **not** make every Windows executable a native Android application. A game built for ARM64/Android can use a native execution provider. A Windows x86/x64 executable still needs CPU instruction compatibility and Windows API compatibility unless that game has been separately ported or recompiled for Android/ARM64.

## Target execution architecture

```text
                       NXFORGE GAME LIBRARY
                                |
                                v
                      GAME PROFILE / PLAY
                                |
                                v
                     EXECUTION ROUTE SELECTOR
                        /               \
                       /                 \
          ARM64 NATIVE GAME         WINDOWS PC GAME
                  |                       |
                  v                       v
          ANDROID NATIVE CORE       MINIMAL COMPAT CORE
                  |                 CPU translation only
                  |                 Windows API only
                  |                       |
                  |                       v
                  |                 GRAPHICS ROUTER
                  |             DXVK / VKD3D / fallback
                  |                       |
                  +-----------+-----------+
                              |
                              v
                       ANDROID GPU DRIVER
                              |
                              v
                             GPU
```

This is the **target architecture**, not a claim that both providers are fully implemented. The current branch still primarily uses the Windows compatibility backend. A true native provider requires a compatible ARM64 Android build or game-specific port; it cannot be created by renaming Wine or removing translation libraries.

## Product rules

1. **Game Library first.** Open to the game library, not a container list or Windows desktop.
2. **Play directly.** Game shortcuts default to Game-Only launch and skip the extra Wine Explorer desktop shell.
3. **Hide implementation details.** Expose Runtime Profiles only as an advanced way to manage per-game dependencies. Do not make the user manage a Windows desktop to launch a game.
4. **Native when genuinely available.** Select an ARM64/native provider only when a compatible native game build exists.
5. **Compatibility only when required.** Windows games use only the CPU/API compatibility components they need. Keep Wine/Box64/FEX and a graphics translator when the binary requires them.
6. **One effective route for each graphics API.** Avoid duplicate wrappers, injectors, frame controllers, shader managers, or optimizer processes. Different APIs used by a game may still require different translation components.
7. **No synthetic boosters.** Do not allocate fake memory pressure, continuously poll the device, or fight Android's scheduler and thermal manager.
8. **Event-driven device policy.** Respect Android thermal and memory policies. Keep optional diagnostics disabled in ordinary play sessions.
9. **Cache only what is reusable.** Do not unpack unchanged drivers, wrappers, or runtime assets every launch.
10. **Protect game data.** Runtime migration and profile changes must preserve game files and offer recovery paths.

## Add PC Game flow

The Game Library's **Add PC Game** action accepts a Windows `.exe` selected from Android shared internal storage. It records the original executable path in a library shortcut rather than copying only the executable, so adjacent game files remain in the installation directory.

On a clean first launch, after RootFS is ready, NXFORGE installs its pinned Proton-type 11.0 x86_64 runtime from an APK asset into app-private storage and creates one default Box64 profile. The first-run path does not open Wine Manager or download a runtime. Existing containers are never overwritten. Wine Manager remains available for intentional manual component management, but it is not required for the built-in runtime.

The default profile maps shared internal storage to the existing `F:` guest drive. Removable SD/USB volumes and arbitrary cloud document providers are not automatically mapped yet; the current importer therefore requires the executable to be located under shared internal storage. This is still a Windows compatibility launch, not a native Android port.

## Implemented in this branch

- The application branding/application IDs now identify NXFORGE FUSION rather than Winlator/benchmark-package identities.
- The Game Library is the default home screen and the Back navigation returns to it.
- User-facing navigation says Game Library and Runtime Profiles rather than Shortcuts and Containers.
- Shortcuts default to Game-Only launch, skipping the extra `wine explorer /desktop=...` shell command.
- Runtime Profiles remain available for compatibility setup, but are no longer the first screen or the main product concept.
- RAM Booster/LMK synthetic pressure was removed from the Java runtime, settings UI, config model, community profile export, and native build.
- Optional MaliForge GX diagnostics are hidden from the normal navigation by default.
- Each Windows game launch performs a bounded PE preflight in release and debug builds using the resolved host executable path. The plan checks the PE machine type, static graphics DLL imports, and the installed Wine runtime's WoW64/ARM64EC capability.
- The preflight result is persisted in the game's `.desktop` metadata and can be viewed from **Automatic Execution Profile** in the game's library menu.
- Repeated driver/wrapper extraction is cached, and the active graphics route is capability-checked before wrapper DLL installation.
- RootFS is the canonical runtime filesystem for the current compatibility backend. Wine/Proton catalog discovery, direct runtime installation, graphics compatibility payload destinations, and prefix-template paths now resolve through RootFS rather than `files/imagefs`.
- Android builds pin one CachyOS Wine 11.0 x86_64 package published in the Winlator Proton component format; the Gradle task verifies its exact byte size and SHA-256 before adding it to APK assets.
- First-run runtime installation extracts that packaged asset locally, validates its Proton/x86_64 profile and prefix files, registers it in app-private storage, and creates a Proton 11 + Box64 container at 960×544 without a Wine Manager download.
- New containers default to Box64 when no translator is specified and use the balanced Performance + Stability preset when no Box64 profile is supplied; saved legacy container files are loaded independently.
- New default containers require the bundled Proton 11 x86_64 runtime. New ARM64EC containers are rejected; already-saved legacy containers are not rewritten.

## Compatibility backend retained internally

For general Windows executable support, the current backend still needs:
- Wine/Proton Windows API compatibility and wineserver services.
- Box64 or FEX where a guest CPU instruction set differs from Android ARM64.
- DXVK for supported Direct3D 9/10/11 paths, VKD3D for supported Direct3D 12 paths, or WineD3D/other fallbacks when necessary.
- Android display, audio, input/controller, filesystem, and networking bridges used by the selected game.

These components are not automatically redundant. Removing them globally would make many ordinary Windows games fail to launch. The product should conceal these internals from the normal launcher workflow, not pretend they no longer exist.

## Not yet implemented / not claimed

- Arbitrary Windows games are not automatically converted to ARM64 native games.
- The native ARM64 provider is an architectural target, not a completed general-purpose porting engine.
- Not every DirectX game can use one universal Vulkan path.
- Game compatibility is not universal; individual titles have different CPU, API, driver, media, and anti-cheat requirements.
- The bundled "Proton" component is a third-party Android/Bionic rebuild of CachyOS Wine 11.0, not an official Valve Proton release. Its release notes report a narrow device/game test; this repository has not yet completed CI or physical-device validation for the Infinix Hot 50 4G.
- No near-native performance percentage or FPS guarantee is claimed without repeatable physical-device testing.

## Validation plan

1. Run Android unit tests and lint, then build the ARM64 APK.
2. Verify clean install opens directly to Game Library.
3. Verify game shortcuts use Game-Only launch and Desktop compatibility remains available when explicitly requested.
4. Verify Runtime Profiles still create and preserve existing game environments.
5. Verify community profile import/export works without RAM Booster fields.
6. On physical MediaTek/Mali devices, compare the same game scenes for average FPS, 1% lows, frame-time consistency, CPU/GPU load, thermal trend, battery use, and stability.
7. Add a native execution provider only alongside a real compatible ARM64 game build and integration tests.
