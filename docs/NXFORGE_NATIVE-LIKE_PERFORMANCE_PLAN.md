# NXFORGE Native-like Performance Plan

## Goal
Improve the perceived responsiveness, frame pacing, CPU translation overhead, graphics compatibility, runtime setup reliability, and stability on Android devices. This is an optimization target, not a promise of native-port performance; Windows API translation and x86-64 emulation remain unavoidable overheads.

## Device baseline
The current test target is Infinix Hot 50 4G / Helio G100 / Mali-G57 MC2. Mali driver support is the limiting compatibility variable; do not assume Adreno Turnip is a suitable default.

## Existing defaults
- Bundled Proton 11 x86_64; no Wine Manager download at first-run
- Box64 x86_64; ARM64EC is not the preferred path
- DXVK 1.11.1-sarek baseline, DXVK 1.10.3 fallback
- 960x544 initial resolution
- Box64 PERFORMANCE_STABILITY global preset
- No overclocking or voltage/frequency manipulation

## Integrated profile policy
GX ECO maps to Box64 STABILITY.
GX BALANCED maps to Box64 PERFORMANCE_STABILITY.
GX PERFORMANCE maps to Box64 PERFORMANCE (use only after compatibility testing).
GX COMPATIBILITY maps to Box64 COMPATIBILITY.
GX ADAPTIVE maps the measured recommendation at next launch, and falls back to BALANCED.
GX CUSTOM preserves the container/shortcut Box64 selection.

The policy is applied on game launch. Android performance hints and Box64 preset selection are distinct: Android hints do not alter CPU/GPU clocks, voltages, or thermal protection. FPS caps affect X Present pacing only; they do not force a game's simulation FPS. Render-scale values are advisory until a verified scaling implementation exists.

## Work streams
1. Runtime packaging/setup: pinned source, checksum verification, build-time archive conversion, integrity tests, storage preflight, no runtime downloads.
2. CPU translation: safe default and explicit profile mapping; avoid speculative flags globally; add profile tests and regressions.
3. Graphics: keep Mali-compatible DXVK baseline, provide tested fallbacks, separate D3D9/10/11 and D3D12 paths, never force unsupported Vulkan extensions.
4. Cache and memory: audit shader/cache lifetime, prevent unbounded growth, preserve game data, handle low storage/memory gracefully.
5. Frame pacing/telemetry: measure frame times and FPS only from available guest-frame signals; recommendations require sufficient samples and apply on next launch.
6. UX: expose a small profile choice, explain effects accurately, avoid fake controls or unsupported claims.

## Validation
CI builds and unit tests validate packaging and software policy only. Actual FPS, frame pacing, GPU compatibility, thermal behavior, and long-session stability require device testing on the target phone and game-by-game checks.
