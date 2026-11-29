# Helio G99/G100 Upstream Integration Audit

Status: initial source and license audit; no upstream code has been copied into this branch.

## Hardware target

MediaTek's published specifications identify both Helio G99 and Helio G100 with:
- 2x Arm Cortex-A76 up to 2.2 GHz
- 6x Arm Cortex-A55 up to 2.0 GHz
- Arm Mali-G57-class graphics; the G99/G100 target devices commonly expose Mali-G57 MC2
- 6 nm process and LPDDR4X memory support

Official specifications:
- https://www.mediatek.com/products/smartphones/mediatek-helio-g99
- https://www.mediatek.com/products/smartphones/mediatek-helio-g100

The initial code in this branch only identifies the MT6789 + Mali-G57 family for diagnostics. It does not force performance settings or claim a frame-rate improvement.

## Upstream inventory and integration decision

| Upstream | What the repository actually contains | License / boundary | Decision |
|---|---|---|---|
| GameNative — https://github.com/utkarshdalal/GameNative | A complete Android app with game-library/store integrations, container management, input, profiles, and runtime integration | App source declares GPL-3.0. Its THIRD_PARTY_NOTICES also identifies separately licensed and proprietary bundled components, including libredirect.so | Use selected open-source design/code only after a file-level license review. Do not copy proprietary binaries or assume every bundled component is GPL-3.0. |
| GameHub Lite — https://github.com/Producdevity/gamehub-lite | A community patcher for GameHub 5.1.0 APK: decompiles an APK, applies smali/resource patches, rebuilds and signs it. It is not the original GameHub application source | No repository LICENSE file was found during this audit; the upstream GameHub APK and its code/assets remain separate proprietary material | Do not vendor the APK, smali patches, or redistributed modified binaries. Reimplement generic launcher, import, and lightweight-UX ideas independently. |
| Winlator Classic — https://github.com/brunodev85/winlator | Winlator Android app source plus runtime packages and installable components | Repository root LICENSE is LGPL-2.1; individual bundled components may have their own licenses and notices | Treat as a runtime reference/upstream for selected fixes. Do not add a second complete Wine/Box64/container runtime beside the existing Winlator Mali/Bionic base. |

### Important project licensing note

Project Winlator currently has a root MIT LICENSE and describes its base as Winlator Mali/Bionic. That root file does not replace the licenses of imported upstream components. Before copying or distributing GameNative code, the project needs a complete license/notice review and an explicit decision about the resulting distribution license. Preserve attribution, source offers, and component-specific notices.

## Proposed architecture

1. Keep one Winlator runtime/container implementation as the execution core.
2. Treat GameNative as a source of separately reviewed launcher, library, controller, profile, and cache implementation ideas. Avoid bringing in a second runtime copy.
3. Build GameHub-like import and simplified setup screens from original code. Do not reuse GameHub's proprietary APK or GameHub Lite's unlicensed patch set.
4. Keep MaliForge GX as a capability/diagnostics layer. Backend selection must be based on detected API capabilities and a successful initialization test, not a device-name guess.
5. Add explicit device-family profiles for MT6789 + Mali-G57, but make all changes reversible and user-visible.

## G99/G100 tuning plan

### Graphics
- Keep the Android system Mali driver as the initial baseline.
- Never offer Qualcomm Adreno Turnip as a Mali driver.
- Prefer a backend only after Vulkan/OpenGL capabilities, required extensions, and backend initialization have been verified.
- Retain a WineD3D/OpenGL fallback for titles whose Vulkan path fails or performs poorly.
- Do not bundle alternative GPU drivers until their ABI, license, and device compatibility are verified.

### CPU and scheduling
- Do not pin guest threads to Cortex-A76 cores by default. Android's scheduler and OEM thermal policy should remain in control.
- Benchmark Box64 presets per title and expose reversible per-game choices.
- Keep performance hints optional; never write CPU/GPU frequencies or voltages.

### Memory and caches
- Measure process RSS/PSS and system memory pressure before adjusting cache limits.
- Use bounded, persistent shader/FEX caches; avoid unbounded growth and avoid deleting caches during active sessions.
- Keep runtime assets separate from the launcher APK where licensing and update integrity permit.

### Thermal and frame pacing
- Preserve Android thermal safeguards.
- Prefer a stable frame-time profile over a short-lived peak-FPS result.
- Keep adaptive profile suggestions advisory until repeated observations confirm the same condition.

## Validation gates

No “smooth on G99/G100” or FPS claim is accepted until:
1. Standard ARM64 debug APK builds successfully.
2. JVM tests and source validation pass.
3. A real Helio G99 device and a real Helio G100 device are tested, where available.
4. The same game build, container, runtime, resolution, driver, and settings are used for comparisons.
5. Measurements include average FPS, 1% low, frame-time percentiles, RAM PSS, and thermal state at start and after a sustained 15-minute run.
6. A failed backend can be rolled back to the last known-good profile without damaging the container.

## Changes in this branch

- Adds conservative MT6789 + Mali-G57 target-family detection to the device diagnostic summary.
- Adds JVM tests for positive and negative identification cases.
- Does not alter clocks, affinity, drivers, containers, benchmark identity, or thermal controls.
