# Integrated Runtime Components Center

## Current product decision

The default installation contains **one Android-compatible x86_64 Wine runtime packaged as a Proton component**. First-run setup installs it from the APK itself. A user does not need to open Wine Manager or download the default runtime.

The selected package is **CachyOS Wine 11.0-20261005 for Android (x86_64)**, published by the Winlator skyNET components project as a Proton component. It is not an official Valve Proton build. It is rebuilt for Android/Bionic and intended to run with Box64.

## Runtime package provenance

- Release: https://github.com/skynetigor/winlator-skynet-components/releases/tag/proton-cachyos-11.0-20261005
- Upstream archive: `exp-cachyos-11.0-20261005-x86_64.wcp` (XZ-compressed TAR)
- Upstream size: `60,715,604` bytes
- SHA-256: `36de3c0418ac93267ff1df1cdca911b2c725bd8ad6af5b0c664659c2387296f7`
- Package profile version code: `3`
- Source Wine tree: https://github.com/CachyOS/wine-cachyos/commit/2ce6b44caa66a56ec99c7826ae564c088abc1b9f
- Android patch series: https://github.com/skynetigor/proton-wine-cachyos/commit/50cb1c90c5a5f2cf7e1715adda708d5726b74754

The release notes identify Wine as LGPL-2.1-or-later and state the Android patches use the same terms. Keep source references and license notices in distributions. The package is third-party and experimental; the release notes report a successful container and game launch on one Samsung device, while other devices, broad game compatibility, audio/graphics coverage, and 32-bit game behavior remain unverified.

## Build-time packaging

- Gradle downloads the immutable upstream WCP during APK build and verifies its exact byte count and SHA-256.
- The build validates the XZ stream, then converts the TAR stream to Zstandard (`.tzst`) and verifies both Zstandard integrity and the required TAR entries.
- The generated `assets/bundled_runtime/exp-cachyos-11.0-20261005-x86_64.tzst` asset is stored without extra APK compression.
- This intentionally avoids relying on the device's XZ TAR path for the bundled runtime. The final APK size is measured from the build artifact.
- A successful build requires network access to the pinned GitHub release unless a previously verified generated asset is already present.

This is a build-server/build-machine download, not a phone download. After installation, runtime extraction and container creation are local operations and work without contacting the runtime catalog.

## First-run installation

1. Wait until the app's RootFS is valid and at the required version.
2. If there are no user containers, check for the exact bundled runtime profile.
3. If it is not installed, extract the bundled Zstandard TAR from APK assets into app-private cache staging.
4. Validate that it is a Proton profile, x86_64 (not ARM64EC), version code 3, with the required Wine executable, libraries, and prefix pack.
5. Register the runtime under the app-private Proton contents directory.
6. Create and activate `Container-1` using the bundled runtime, Box64, the balanced preset, and 960×544.
7. Mark first-run setup complete. Existing containers are not replaced or migrated.

The automatic setup path never calls the remote Wine catalog. The manual Wine Manager remains available elsewhere in the app for users who explicitly choose to manage other content.

## New-container baseline for native-like responsiveness

New manual and automatic containers use the same baseline: bundled Proton 11 x86_64 when present, Box64, Performance + Stability, and 960×544. The manual creation screen filters ARM64EC out of new-profile choices and selects the bundled x86_64 runtime first. Existing saved containers retain their saved runtime, resolution, graphics wrapper, and Box64 preset.

The balanced profile sets:

| Box64 variable | Value | Intent |
|---|---:|---|
| `BOX64_DYNAREC` | `1` | Ensure dynamic recompilation is enabled when supported by the binary |
| `BOX64_DYNAREC_SAFEFLAGS` | `1` | Upstream balanced CALL/RET flag handling |
| `BOX64_DYNAREC_FASTNAN` | `1` | Use upstream fast NaN handling |
| `BOX64_DYNAREC_FASTROUND` | `1` | Use upstream fast rounding |
| `BOX64_DYNAREC_X87DOUBLE` | `0` | Keep the faster default x87 precision mode |
| `BOX64_DYNAREC_BIGBLOCK` | `2` | Use the upstream default block policy |
| `BOX64_DYNAREC_STRONGMEM` | `0` | Avoid additional strong-memory barriers |
| `BOX64_DYNAREC_FORWARD` | `256` | Use a moderate forward-block optimization value |
| `BOX64_DYNAREC_CALLRET` | `0` | Keep the jump-table path for broad JIT compatibility |
| `BOX64_DYNAREC_ALIGNED_ATOMICS` | `0` | Preserve unaligned atomic handling |
| `BOX64_DYNAREC_DIRTY` | `0` | Do not run potentially dirty code blocks |
| `BOX64_DYNAREC_WAIT` | `1` | Wait for DynaRec blocks to finish building |

The profile deliberately avoids CALL/RET shortcuts, forced double-precision x87, aligned-only atomics, and dirty-block execution as global defaults. These may help particular workloads but can reduce compatibility or cause faults. FASTNAN and FASTROUND follow Box64's faster defaults, so games sensitive to numeric edge cases can switch to the separate Stability or Compatibility profiles.

No overclocking, CPU affinity forcing, or thermal-policy bypass is added. The Android scheduler and thermal manager remain in control.

## Graphics and device constraints

- The new-container DXVK baseline is **1.11.1-sarek** (already packaged in this repository); **1.10.3** remains a selectable fallback. Treat this as a test baseline, not a guarantee that it is fastest for every title.
- The generated DXVK config uses a conservative shader-compiler thread limit and valid optional memory caps only. It does not globally force experimental barrier changes or undocumented mobile-only switches.

- Existing DXVK, WineD3D, and VKD3D components remain selectable based on game API requirements.
- The app must not assume Adreno Turnip drivers work on the Infinix Hot 50 4G's Mali-G57 MC2.
- No universal graphics wrapper is forced on every title.
- The initial container resolution is 960×544 as a low-cost baseline; the actual best setting depends on the game and frame pacing.
- Per-game ECO/BALANCED/COMPATIBILITY FPS targets are applied through the existing X Present output pacer when there is no explicit Screen Effects FPS limit and frame generation is disabled. This caps presentation cadence, not the game's internal simulation rate; render-scale remains advisory.
- Proton/Wine and Box64 do not remove GPU-driver, Vulkan-version, memory, DRM, anti-cheat, or game-specific compatibility limits.

## Validation status

Source defaults and the bundled runtime packaging are integrated on the feature branch. CI validates source, native smoke tests, unit tests/lint, APK assembly, and package inspection; physical-device performance is not yet claimed. Required device checks:

- Run `testUniversalDebugUnitTest`, lint, and APK assembly.
- Inspect APK assets and verify the generated Zstandard TAR is present and stored without APK recompression.
- Confirm at least 350 MiB of internal app storage is available, then clean-install the APK with the device offline; verify first-run local extraction and container creation.
- Verify the created container resolves the installed runtime path and unpacks its prefix pack.
- On the Infinix Hot 50 4G, test several games and capture launch success, crash rate, average FPS, 1% lows, frame-time consistency, CPU/GPU utilization, thermal trend, and memory use.
- Check legacy containers with missing/older fields to ensure no silent runtime migration occurs.

No broad old/new game compatibility claim or performance percentage should be made until those tests pass.
