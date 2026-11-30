# DEVIL LAUNCHER

<p align="center">
  <strong>Universal PC Game Launcher for Android · ARM64</strong><br/>
  <em>File · Execute · Play — Android PC game launcher with integrated compatibility runtime.</em>
</p>

<p align="center">
  <img src="https://img.shields.io/badge/Platform-Android-3DDC84?logo=android&logoColor=white" alt="Android"/>
  <img src="https://img.shields.io/badge/Architecture-ARM64--v8a-8B5CF6" alt="ARM64"/>
  <img src="https://img.shields.io/badge/Execution-Native%20when%20available%20%7C%20Compatibility%20when%20needed-00B8D9" alt="Execution strategy"/>
</p>

## Product

DEVIL LAUNCHER is an Android-first **universal PC game launcher**. Its primary screen is the Game Library: organize PC games, keep game-specific launch profiles, select the appropriate execution route, and launch directly into a session.

The user-facing product is not a Windows desktop or a container manager. Runtime Profiles are an advanced compatibility tool used only when a game needs a distinct environment.

## Native-style execution strategy

The launcher prefers a real ARM64/native Android game build when one exists. Ordinary Windows x86/x64 games still need CPU and Windows API compatibility unless they have been separately ported or recompiled for Android. The current branch primarily provides that Windows compatibility execution backend; a general-purpose native porting engine is **not** implemented.

```text
Game Library
    → Game Profile
    → Execution Route Selector
        → ARM64 native game provider (when a real native build exists)
        → Windows compatibility provider (only when required)
    → Android graphics driver
    → GPU
```

The native-style goal is to remove duplicate wrappers, repeated setup work, and unnecessary background activity—not to delete compatibility components that a Windows game depends on. See [the universal launcher architecture](docs/UNIVERSAL_PC_GAME_LAUNCHER.md) and [runtime implementation/validation notes](docs/LEAN_DIRECT_RUNTIME.md).


### Bundled baseline runtime

The build pipeline now prepares a bundled baseline containing the RootFS base archive and Proton 11.0-3 ARM64EC v19. Both payloads are pinned by size and SHA-256 in `scripts/prepare-bundled-runtime.sh`; the app copies the RootFS payload from APK assets and refuses to mark the installation complete unless the bundled Proton runtime is extracted successfully. The two baseline archives total 317,453,120 bytes before APK packaging, in addition to the rest of the application. This removes the first-launch RootFS/Wine download for the bundled baseline; additional optional compatibility components still require their own packaging or installed system support. The Proton build has been device-tested upstream on a Snapdragon 8 Elite device, not on every Android GPU/SoC, so MediaTek/Mali validation remains pending. See [Integrated Runtime Components Center](docs/INTEGRATED_RUNTIME_COMPONENTS_CENTER.md) and [third-party notices](THIRD_PARTY_NOTICES.md).


## Current implementation status

- Game Library is the default home screen.
- **Add PC Game** imports a `.exe` from shared internal storage and creates the first default Runtime Profile automatically when an installed Windows runtime is available.
- **Add PC Game** imports a selected Windows `.exe` directly from shared internal storage, creates a default compatibility profile on first use when needed, and adds the game to the library without requiring manual profile setup.
- Game-Only launch skips the extra Wine Explorer desktop shell for ordinary game shortcuts.
- Every Windows game launch now resolves the shortcut through its profile drive map and runs a bounded PE preflight in release builds: CPU architecture, graphics DLL imports, and the selected Wine runtime's WoW64/ARM64EC capability are recorded per game.
- The shortcut menu exposes **Automatic Execution Profile** with the detected runtime route, CPU translator, graphics API hints, and compatibility status.
- Runtime Profiles are a secondary configuration surface.
- Graphics-wrapper installation is cached and the effective route is capability-checked before DLL setup.
- RAM Booster/LMK synthetic memory pressure has been removed.
- The build pipeline fetches and verifies the RootFS base and Proton 11.0-3 ARM64EC bundle at build time; first app launch reads these from APK assets rather than downloading the baseline runtime.
- The Android app identity is NXFORGE FUSION; the Universal package ID is `com.nxforge.fusion`.
- The current execution backend still uses Windows compatibility components where required. This is not yet a general native ARM64 port system. The current Add PC Game picker maps executables from shared internal storage; removable-volume and arbitrary cloud-provider path mapping are not implemented.

**Build status, compatibility, FPS, temperatures, and stability must be confirmed by CI and physical-device tests. No native-equivalent performance claim is made without those tests.**

## Technical lineage

This repository retains an existing ARM64 Windows-compatibility backend and gradually changes its front end and runtime architecture into a separate game launcher product. Internal source package names and some compatibility modules still reflect that legacy code lineage; they are implementation details, not the intended product experience.

## Technical implementation details

### Game Settings Center

The Game Library exposes per-game launch settings for supported options: display size/mode, graphics path, audio, CPU translation preferences, environment variables, controls, and thermal policy. Settings are applied through the game's saved profile. The editor does not claim to understand every game's private INI format.

### Lean execution backend

The current Windows compatibility provider:
- Skips the extra Wine Explorer desktop shell for ordinary Game-Only launches.
- Checks graphics capability before installing/activating a selected wrapper.
- Caches unchanged wrapper/Gladio/BCn payloads rather than decompressing on every launch.
- Avoids advisory PE preflight and redundant `ldd` work in normal release launches.
- Keeps required Wine, Box64/FEX, graphics, audio, input, and display components.
- Has removed the synthetic RAM Booster/LMK-pressure feature.

This reduces avoidable setup work and optional background activity. It is not proof of native execution or a measured FPS/temperature gain.

### Graphics diagnostics status

MaliForge GX remains an optional development diagnostics workstream, not a production game renderer.

| Component | Status |
|---|---|
| Host Vulkan diagnostics and device/queue discovery | Implemented in code; CI validation |
| Basic host Vulkan buffer-copy and offscreen image smoke tests | Implemented; device result depends on execution |
| Guest Vulkan queue/present diagnostics | Opt-in diagnostic layer; per-game results require hardware testing |
| Complete guest Vulkan renderer / replacement ICD | Not implemented or verified |
| Full native game renderer | Not implemented |
| Physical MediaTek/Mali device testing | Pending |

Diagnostics are hidden from the normal navigation by default. They must not run as a required layer in the Universal Game-Only path.

## Product roadmap

- **Game Library:** import flows, artwork, search, sorting, play history, and stable shortcut lifecycle.
- **Execution providers:** define a small provider contract separating genuine ARM64/native builds from Windows compatibility launches.
- **Execution routing:** PE architecture and API import preflight is integrated; complete capability-driven backend selection and per-title validation remain in progress.
- **Per-game profiles:** keep CPU, graphics, audio, controller, and display configuration attached to each game.
- **Session management:** launch state, reliable child-process tracking, return-to-library behavior, and crash recovery.
- **Device validation:** repeatable sustained-session benchmarks for FPS, 1% lows, frame times, CPU/GPU use, temperature, battery, and crashes.
- **Native ports:** integrate only when a real Android/ARM64 game build or game-specific port is available.

See [the universal launcher architecture](docs/UNIVERSAL_PC_GAME_LAUNCHER.md), [runtime implementation and validation](docs/LEAN_DIRECT_RUNTIME.md), and the documentation in [docs](docs/).

## Technical provenance

The current Windows compatibility backend descends from the Winlator Mali/Bionic source tree and selected upstream components. This is implementation lineage, not the intended NXFORGE user experience. Third-party components retain their respective licenses and attribution.

Registered upstream references:
- [Winlator Mali/Bionic](https://github.com/Pipetto-crypto/winlator) — source lineage for the current compatibility backend.
- [Winlator Classic](https://github.com/brunodev85/winlator) — LGPL-2.1; runtime source reference for compatible components.
- [GameNative](https://github.com/utkarshdalal/GameNative) — GPL-3.0; game-library and service-integration source reference.
- [GameHub Lite](https://github.com/Producdevity/gamehub-lite) — reference-only; no license clearance for reuse of its code or patches.

Submodules preserve provenance and reproducible source pins; they are not shipped as separate Android apps. See `upstream/UPSTREAMS.md` for clone, validation, synchronization, and license instructions.

## Installation

A verified DEVIL LAUNCHER release APK is not available yet. Do not treat an upstream Windows-compatibility app build as a NXFORGE release. When releases are published, use the repository **Releases** page and review device compatibility notes.

## Build from source

```bash
git clone --recurse-submodules https://github.com/suisuisui734-spec/Project-Winlator-.git
cd Project-Winlator-
bash scripts/prepare-bundled-runtime.sh
./gradlew :app:testUniversalDebugUnitTest :app:lintUniversalDebug
./gradlew :app:assembleUniversalDebug
```

Use the CI workflow to confirm the active JDK, Android SDK, NDK, flavor, and APK output path. On Windows, use `gradlew.bat`.

## Compatibility and testing

- Platform: Android.
- Primary host ABI: ARM64 (arm64-v8a).
- A true native route requires a real compatible Android/ARM64 game build.
- Windows x86/x64 game support depends on CPU translation, Windows APIs, graphics APIs, device drivers, and game-specific requirements.
- CI validates source/build integration; it cannot replace physical-device testing.
- No universal compatibility, native-equivalent FPS, or thermal guarantee is claimed.

## Development principles

Keep the normal user flow launcher-first. Hide internal compatibility machinery behind execution providers, avoid redundant runtime layers, preserve user game data, and make every optimization measurable and reversible.

## Roadmap

- [x] NXFORGE application branding and application ID for the Universal build.
- [x] Game Library as the default home screen.
- [x] Game-Only launch path without the extra Wine Explorer shell.
- [x] Runtime Profiles moved to a secondary navigation section.
- [x] Synthetic RAM-pressure booster removed.
- [x] Universal native-style execution architecture documented.
- [ ] Execution-provider contract and separate native/Windows compatibility providers.
- [x] Build-time pinned RootFS + Proton 11.0-3 ARM64EC baseline bundle; CI/device validation still pending.
- [ ] Bundle all optional CPU translators and every supported graphics backend; remove all remaining runtime-download dependencies.
- [ ] Automatic per-game CPU and graphics route selection.
- [ ] Full physical-device validation on MediaTek/Mali hardware.
- [ ] Verified NXFORGE APK release and game compatibility reports.

## Credits

DEVIL LAUNCHER uses third-party open-source components for its current Windows compatibility backend. Their copyright notices, license files, and upstream attributions must remain intact. Refer to source headers and bundled license files for the applicable terms.

---

<p align="center"><strong>DEVIL LAUNCHER</strong><br/>Universal PC Game Launcher for Android</p>
