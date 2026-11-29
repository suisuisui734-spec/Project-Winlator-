# Project Winlator

<p align="center">
  <strong>Android Windows Gaming Environment · ARM64</strong><br/>
  <em>Independent Project Winlator development with MaliForge GX graphics diagnostics and runtime work.</em>
</p>

<p align="center">
  <img src="https://img.shields.io/badge/Platform-Android-3DDC84?logo=android&logoColor=white" alt="Android"/>
  <img src="https://img.shields.io/badge/Architecture-ARM64--v8a-8B5CF6" alt="ARM64"/>
  <img src="https://img.shields.io/badge/Graphics-Vulkan%20diagnostics-00B8D9" alt="Vulkan diagnostics"/>
  <img src="https://img.shields.io/badge/Project-MaliForge%20GX-F59E0B" alt="MaliForge GX"/>
</p>

## About

Project Winlator is an Android ARM64 project based on the Winlator Mali (Bionic Edition) source tree. It is evolving with independent branding, Android UI improvements, diagnostics, and additive MaliForge GX graphics/runtime development.

The goal is to provide tools and runtime integration for running Windows software and games on Android. Compatibility and performance vary by device, game, driver, and container configuration.

> **Development status:** CI/build success is not equivalent to physical-device testing or proof that a game runs correctly.

## Project identity

The app is adopting a distinct navy, cyan, and amber visual identity. Launcher icon resources, drawer cover/header, palette, toolbar, and navigation styling have been refreshed. The full screen redesign is still in progress.

### RootFS runtime migration

The active Linux runtime directory is `files/rootfs`. On first lookup, an existing `files/imagefs` installation is renamed in place to `files/rootfs`; no compatibility symlink is created. Internal runtime callers use `RootFs` and `RootFsInstaller`. The old `ImageFs` classes remain only as deprecated source-compatibility adapters and are no longer used by the app's runtime path. Existing container home data is preserved by the directory rename. Previous-build symlinks are removed without following them.

The installer verifies the available upstream base bundle by expected size and SHA-256, extracts into a staging directory, then activates it with backup/rollback. Wine and graphics-driver assets continue to be installed separately.

**Distribution limitation:** the only verified upstream base payload is still published as `imagefs.tzst`. The app now installs it into the RootFS runtime directory, but this change does not magically create independently downloadable base layers or remove the single base archive. The project must publish verified layer artifacts and a versioned manifest before that final packaging dependency can safely be removed.

## Features and status

### Game Settings Center

The shortcut menu exposes a per-game settings editor for the selected game. It saves supported overrides in the shortcut's own desktop metadata and applies them through the existing launch configuration path. Available controls include display size/mode, graphics driver and configuration, DX wrapper configuration, audio, emulator options, environment variables, and supported per-game performance settings. This avoids manual INI editing for settings the app explicitly supports; it is not a universal editor for every game's private INI schema.

### Winlator Lean Mode (initial implementation)

A user-selectable setting is available at **Settings → Performance → Winlator Lean Mode**. It is off by default to preserve existing behavior.

When enabled for a game session, it bypasses optional guest thread-priority/process scans, optional big-core affinity scans, Android sustained-performance requests, and OEM-specific boost hooks managed by the app. Android Game Mode signaling remains independently configurable. The mode does not remove or disable Wine, Box64/FEX, graphics drivers, Vulkan, audio, input, container management, or Android thermal safeguards.

This is an initial, focused implementation. It reduces work performed by Winlator's optional performance-management path; it is **not** a claim of higher FPS, lower measured RAM, or lower device temperature. Those outcomes require repeatable testing on physical devices.

### App
- Android ARM64 source project based on Winlator Mali (Bionic Edition).
- Project Winlator branding and refreshed navigation.
- Existing drivers, wrappers, and defaults are to be preserved; new work should be additive and reversible.

### MaliForge GX
MaliForge GX is the graphics diagnostics and native-runtime integration workstream.

| Component | Status |
|---|---|
| Host Vulkan diagnostics and GPU/driver information | Implemented in code; CI validation |
| Vulkan instance creation and GPU/queue-family discovery | Implemented |
| Minimal host Vulkan logical-device and graphics-queue bootstrap | Implemented diagnostic/bootstrap path |
| Host Vulkan command-buffer buffer-copy smoke test | Implemented in native runtime; device result depends on execution |
| Host Vulkan offscreen image clear/read-back smoke test | Implemented in native runtime; device result depends on execution |
| Host Vulkan color-attachment render-pass execution/read-back test | Implemented in native runtime; device result depends on execution |
| Guest Vulkan queue-submit/present pass-through telemetry | Implemented in diagnostic layer; per-game results require opt-in launch and hardware runtime |
| Diagnostics report copy/share | Implemented |
| Guest Vulkan renderer / complete game rendering path | Not complete or verified |
| Surface/swapchain, shaders, full guest ICD integration | Not yet complete |
| Physical Mali/MediaTek device testing | Pending |

These features do **not** mean a complete Vulkan renderer or guest graphics driver is ready. Device compatibility, stability, and performance require real-device validation.

## Functional roadmap

- **Diagnostics:** structured report/export, privacy-aware information handling, environment summary.
- **Profiles & recovery:** compatibility profiles, configuration snapshots, safe profile import/export.
- **Launch troubleshooting:** launch status, common error explanations, optional recovery.
- **Performance & thermal:** measured telemetry and reversible presets; no unverified FPS claims.
- **Storage:** usage visibility and safer maintenance.
- **Controls:** layout backup/restore, controller checks, accessibility.
- **Graphics runtime:** staged tests and integration after prerequisites and device validation.

See [Functional Feature Roadmap](docs/PROJECT_WINLATOR_FUNCTIONAL_FEATURE_ROADMAP.md) and the documentation in [docs](docs/).

## Registered upstream sources

NXForge tracks external source repositories as pinned Git submodules under the upstream directory:

- [GameNative](https://github.com/utkarshdalal/GameNative) — GPL-3.0; game-library and service-integration source reference.
- [Winlator Classic](https://github.com/brunodev85/winlator) — LGPL-2.1; runtime source reference for selected compatible changes.
- [GameHub Lite](https://github.com/Producdevity/gamehub-lite) — reference-only community APK patcher; no LICENSE file was detected, so its code and patches are not cleared for reuse.

These submodules preserve provenance and reproducible commit pins; they are not linked into the Android APK as additional apps or runtimes. The existing Winlator Mali/Bionic runtime remains the app base. See upstream/UPSTREAMS.md for clone, validation, sync, and license instructions.

Clone with source references:

    git clone --recurse-submodules https://github.com/suisuisui734-spec/Project-Winlator-.git

## Installation

No verified Project Winlator release APK is linked here yet. When releases are published, use the repository **Releases** page and review release notes and compatibility details.

Do not assume an APK from an upstream Winlator Mali release is a Project Winlator build.

## Build from source

Clone this repository:

```bash
git clone https://github.com/suisuisui734-spec/Project-Winlator-.git
cd Project-Winlator-
./gradlew tasks
```

Use the Gradle tasks and CI workflow files to confirm the current Android SDK, JDK, NDK, build variants, and APK output paths. On Windows, use `gradlew.bat`.

## Compatibility and testing

- Platform: Android.
- Primary architecture: ARM64 (arm64-v8a).
- Compatibility depends on device, Android version, GPU, driver, and game.
- CI validates build integration but cannot replace physical-device tests.
- Performance gains are not guaranteed; claims require repeatable measurements.

## Development principles

Preserve upstream source modifications, drivers, wrappers, and existing defaults. Prefer additive, reversible changes and document any user-selectable option and its impact.

## Roadmap

- [x] Project Winlator branding foundation (launcher resources, palette, drawer cover/header, toolbar and navigation)
- [x] Vulkan host diagnostics/preflight
- [x] Minimal host Vulkan logical-device bootstrap
- [x] Diagnostics report copy/share
- [ ] Full dashboard and library redesign
- [ ] Profiles, recovery, troubleshooting, storage and controls features
- [x] Host Vulkan command-buffer transfer smoke test (buffer copy, queue submit, fence and data verification)
- [x] Host Vulkan image allocation/layout-transition/clear/read-back smoke test
- [ ] Offscreen Vulkan shader/graphics-pipeline test harness and game-renderer integration
- [ ] Renderer/runtime validation on physical devices
- [ ] Publish verified releases and device-specific test reports

## Credits and upstream

Project Winlator builds on Winlator Mali/Bionic and upstream Winlator components. Third-party components retain their respective licenses and attribution. Refer to source headers, bundled license files, and upstream documentation for specific credits and licensing.

---

<p align="center"><strong>Project Winlator</strong><br/>Android ARM64 Windows gaming development</p>
