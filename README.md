# NXFORGE DIRECT

**Android-first ARM64 Windows-compatibility runtime with direct container startup.**

NXFORGE DIRECT opens the last usable Windows container immediately. The management interface is reserved for first-run setup and recovery; normal startup does not pass through a Home screen, game library, or navigation drawer.

## Product behavior

- **Direct Container first:** launch the last valid container and its existing Windows desktop environment automatically.
- **Safe first-run path:** when RootFS, a Windows runtime, or a valid container is missing, the existing management screen opens for setup. The app does not create an empty Wine prefix automatically.
- **Resume last container:** the last successfully launched container is remembered and reused when its Wine/Proton runtime is still installed.
- **Keep compatibility components:** Wine/Proton, CPU translation, graphics translation, audio, input, and filesystem layers remain available when required by the Windows game.
- **No synthetic boosters:** the runtime does not fake memory pressure or force CPU/GPU clocks.
- **Lean direct packaging:** the APK bundles Proton 11.0-3, Box64 0.4.3, the validated Mali Wrapper stack, default DXVK 1.7.2, and the Direct3D/VC runtime baseline. Other legacy/alternate runtime archives are installed on demand from the existing content catalog or imported by the user.
- **RootFS-centered runtime:** the active compatibility filesystem is managed through RootFS paths. Runtime migration and repair must preserve game data, saves, prefixes, and recovery options.
- **RootFS first-run setup:** the large, checksum-pinned legacy `imagefs.tzst` base archive is downloaded once during first setup and SHA-256 verified before extraction into canonical `files/rootfs`. It is intentionally not embedded in the compact APK. The Wine/Proton 11 runtime remains bundled in the APK, so installing the Windows runtime does not require Wine Manager.
- **Diagnostics stay optional:** MaliForge GX diagnostics are developer/diagnostic facilities and are not required in the normal Game-Only launch path.

## Execution model

```text
Android Launcher Entry
        |
        v
Direct Container Bootstrap
        |
        v
Last usable container + installed Wine/Proton runtime
        |
        v
Existing XServer / Windows compatibility stack
        |
        v
Android graphics driver -> GPU

If first-run or recovery is needed:
Direct Launcher -> Container Management UI
```

A real native route is available only when a compatible Android/ARM64 game build or game-specific port exists. Removing Wine or CPU translation does not convert an arbitrary Windows executable into an Android game. Windows games continue to need the compatibility components their binaries and APIs require.

The lean-runtime rule is to remove duplicate or unnecessary work—not to remove required compatibility layers. A game may need Wine, Box64 or FEX, a Direct3D translator, audio/input bridges, and filesystem services. The launcher should activate only the components required by the selected route and preserve a safe fallback.

## Current implementation and limits

- Platform: Android, primary host ABI `arm64-v8a`.
- The current provider primarily executes Windows games through the existing compatibility backend.
- The internal management interface retains the game import and profile tools for setup and recovery. The normal launcher path does not open those screens.
- Automatic execution-profile detection reports evidence and compatibility hints. Full capability-driven route selection is still in progress.
- MaliForge GX includes diagnostics and experimental graphics-runtime work. It is **not** a complete replacement Vulkan ICD or a universal game renderer.
- The Runtime Components Center is a planned lifecycle manager. Optional runtime catalog installation, repair, and removal must be checksum-verified and transactional before being treated as production-ready.
- Direct startup reduces launcher and setup work but does not itself guarantee higher in-game FPS. FPS, 1% lows, frame pacing, thermal behavior, and long-session stability still require repeatable testing on physical MediaTek/Mali devices.
- The Direct APK keeps one validated offline runtime baseline. Optional DXVK/VKD3D, Box64/FEX, and graphics variants are kept out of the default package to reduce duplication; install or import them when a particular container or game needs them. Existing RootFS data, Wine prefixes, games, and container settings remain in app storage.

See:
- [Universal launcher architecture](docs/UNIVERSAL_PC_GAME_LAUNCHER.md)
- [Direct Container runtime design and validation](docs/DIRECT_CONTAINER_RUNTIME.md)
- [Lean runtime design and historical status](docs/LEAN_DIRECT_RUNTIME.md)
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
./gradlew :app:testDirectDebugUnitTest :app:lintDirectDebug
./gradlew :app:assembleDirectDebug
```

Expected debug APK directory:

```text
app/build/outputs/apk/direct/debug/
```

CI artifacts are test builds, not official release packages. A verified release APK should be treated as available only when a tagged release and its device notes are published. Release signing keys must remain outside the repository.

## Source lineage and licensing

The Windows-compatibility backend descends from the Winlator Mali/Bionic source lineage and contains third-party components with their own licenses and notices. See the source headers, bundled notices, and [LICENSE](LICENSE) before redistributing. Removing optional source-reference submodules does not remove third-party license or attribution obligations.

## Development principles

1. Keep the normal workflow direct-to-container with minimal Android startup work.
2. Keep required compatibility components; remove duplicate wrappers, redundant setup, and unnecessary background work.
3. Keep runtime and game data separate, with verified migration and rollback.
4. Make graphics and CPU routing capability-driven and reversible.
5. Respect Android scheduling, memory reclamation, and thermal management.
6. Measure FPS, frame pacing, utilization, temperature, battery, and stability on physical devices before claiming performance gains.
7. Preserve upstream copyright notices and third-party licenses for every component that remains in the app.
