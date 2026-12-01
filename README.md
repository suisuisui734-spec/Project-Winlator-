# NXFORGE FUSION

**Android-first ARM64 PC game launcher and Windows-compatibility runtime.**

NXFORGE FUSION puts the game library first. Import a Windows executable, keep settings with that game, and launch through the smallest compatible execution route available on the device.

## Product behavior

- **Game Library first:** imported games, artwork, search, sorting, play history, and per-game actions are the primary experience.
- **Import without manual container setup:** select a game's `.exe` from shared internal storage. The launcher keeps the original executable path so files beside the executable remain available. It creates a default compatibility profile when an installed Windows runtime is available.
- **Game-Only launch:** ordinary game shortcuts launch without opening an extra Wine Explorer desktop shell.
- **Per-game settings:** supported display, graphics, audio, CPU-translation, environment, and controller options are stored with the game profile.
- **Per-game Compatibility Engine:** performs bounded, read-only PE analysis, detects imported graphics libraries, checks Wine runtime capabilities, and resolves a conservative Box64 preset for each game. ARM64EC Wine runtimes are rejected for this selected x86_64 + Box64 path.
- **Automatic and manual profiles:** older x86/DirectDraw/Direct3D 8/9 workloads start with the Compatibility preset; other x86_64 games start Balanced. Performance and Stability remain user-selectable rather than guessed from EXE metadata.
- **Graphics capability fallback:** records per-API backend hints and uses the existing Vulkan-safe DX wrapper fallback before installing DXVK/VKD3D wrappers.
- **Runtime feedback:** records the guest process exit status and offers a user-confirmed Box64 fallback. Non-zero exit codes are warnings, not automatic proof of a crash.
- **RootFS-centered runtime:** the active compatibility filesystem is managed through RootFS paths. Runtime migration and repair must preserve game data, saves, prefixes, and recovery options.
- **RootFS migration is not yet fully ImageFS-independent:** the canonical runtime directory is `files/rootfs`, but the current installer still consumes the verified legacy `imagefs.tzst` base archive and extracts it into RootFS. Independent, versioned base layers and their verified checksums are not yet available, so no unverified replacement archive is configured.
- **Diagnostics stay optional:** MaliForge GX diagnostics are developer/diagnostic facilities and are not required in the normal Game-Only launch path.

## Execution model

```text
Android Game Library
        |
        v
Bounded PE + imported-library analysis
        |
        v
Compatibility Engine resolver
        |
        +--> Runtime capability check (x86_64 / WoW64)
        +--> Automatic or user-selected Box64 preset
        +--> Vulkan capability hints and safe DX wrapper fallback
        +--> Exit feedback and user-confirmed fallback
        |
        v
Existing Windows compatibility runtime
        |
        +--> Wine / Proton Windows API compatibility
        |
        +--> Box64 / FEX CPU translation (selected by runtime)
        |
        +--> DXVK / VKD3D / WineD3D graphics translation
        |
        v
Android ARM64 services + device Vulkan driver
        |
        v
GPU
```

The Compatibility Engine keeps the original Windows executable and uses the existing Wine/Proton, Box64, and graphics-translation stack. It resolves a per-game Box64 preset from PE architecture and imported graphics DLLs, checks the Wine runtime capability, records device Vulkan recommendations, and exposes manual fallback after a non-zero process exit. The fallback is never applied automatically. This is a smarter configuration and compatibility layer over the existing runtime—not a new CPU emulator, static recompiler, or native Android port.

## Current implementation and limits

- Platform: Android, primary host ABI `arm64-v8a`.
- The current provider primarily executes Windows games through the existing compatibility backend.
- The Add PC Game path currently maps executables from shared internal storage. Removable SD/USB volumes and arbitrary cloud document providers are not automatically mapped.
- The Compatibility Engine now connects bounded PE/import analysis, conservative per-game Box64 preset resolution, existing Vulkan-safe DX wrapper fallback, and user-confirmed runtime fallback. Its rules remain heuristic; performance is not benchmark-predicted.
- MaliForge GX includes diagnostics and experimental graphics-runtime work. It is **not** a complete replacement Vulkan ICD or a universal game renderer.
- The Runtime Components Center is a planned lifecycle manager. Optional runtime catalog installation, repair, and removal must be checksum-verified and transactional before being treated as production-ready.
- Universal compatibility, native-equivalent performance, a 28–30 FPS result, and thermal improvements are not guaranteed. CI cannot replace sustained tests on physical MediaTek/Mali devices.

See:
- [Compatibility Port architecture and profiles](docs/COMPATIBILITY_PORT.md)
- [Universal launcher architecture](docs/UNIVERSAL_PC_GAME_LAUNCHER.md)
- [Lean direct runtime design and current status](docs/LEAN_DIRECT_RUNTIME.md)
- [RootFS migration safety](docs/ROOTFS_RUNTIME_MIGRATION.md)
- [RootFS installation safety](docs/ROOTFS_INSTALL_SAFETY.md)
- [Integrated Runtime Components Center plan](docs/INTEGRATED_RUNTIME_COMPONENTS_CENTER.md)
- [Helio G100 audit](docs/HELIO_G100_AUDIT.md)
- [MaliForge GX final audit](docs/MALIFORGE_GX_FINAL_AUDIT.md)

## Build

The project uses JDK 17, Android SDK 34, Build Tools 35.0.0, NDK 29.0.14206865, and CMake 3.22.1.

Clone the project with its required native dependency:

```bash
git clone --recurse-submodules https://github.com/suisuisui734-spec/Project-Winlator-.git
cd Project-Winlator-
```

The only direct submodule in this repository is `app/src/main/cpp/adrenotools`, which is required by the native CMake build. External project mirrors and reference repositories are not stored as submodules.

Validate, test, lint, and build the Android ARM64 debug APK:

```bash
bash scripts/validate-source.sh
./gradlew :app:testUniversalDebugUnitTest :app:lintUniversalDebug
./gradlew :app:assembleUniversalDebug
```

Expected debug APK directory:

```text
app/build/outputs/apk/universal/debug/
```

CI artifacts are test builds, not official release packages. A verified release APK should be treated as available only when a tagged release and its device notes are published. Release signing keys must remain outside the repository.

## Source lineage and licensing

The Windows-compatibility backend descends from the Winlator Mali/Bionic source lineage and contains third-party components with their own licenses and notices. See the source headers, bundled notices, and [LICENSE](LICENSE) before redistributing. Removing optional source-reference submodules does not remove third-party license or attribution obligations.

## Development principles

1. Keep the normal workflow launcher-first and Android-native.
2. Keep required compatibility components; remove duplicate wrappers, redundant setup, and unnecessary background work.
3. Keep runtime and game data separate, with verified migration and rollback.
4. Make graphics and CPU routing capability-driven and reversible.
5. Respect Android scheduling, memory reclamation, and thermal management.
6. Measure FPS, frame pacing, utilization, temperature, battery, and stability on physical devices before claiming performance gains.
7. Preserve upstream copyright notices and third-party licenses for every component that remains in the app.
