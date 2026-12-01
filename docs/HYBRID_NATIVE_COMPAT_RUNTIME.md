# Hybrid Native + Compatibility Runtime

## Objective

Provide a truthful, capability-driven route for games that have a real Android port, a game-specific ARM64 recompilation artifact, or only a Windows executable. The route selector must prefer a verified native build, but must never label an arbitrary Windows executable as native.

## Route order

1. **Native Android port** — only when a matching port manifest is supplied, the Android package is already installed, the package name is valid, the manifest's supported ABI includes the host ABI, and the device API level meets the declared minimum.
2. **Static-recompiled ARM64 artifact** — only when a game-specific artifact is present, its manifest matches the game, its SHA-256 has been checked by the artifact provider, and its ABI is exactly the host `arm64-v8a`.
3. **Static-recompiled ARM64 + Wine API compatibility** — used when the verified ARM64 artifact explicitly declares that it still needs Windows APIs and an ARM64 Wine API runtime is available.
4. **Windows compatibility** — the fallback for ordinary x86/x64 Windows game executables. Existing `RuntimeSelector` rules still apply, including explicit WoW64 capability for x86 and explicit capability for ARM64EC.
5. **Unsupported** — when no route has the capabilities required by the game.

## What this implementation adds

- A pure-Java `HybridExecutionRouter` decision layer.
- Explicit candidate models for installed Android ports and prebuilt ARM64 recompilation artifacts.
- Priority and fallback rules, including manifest/ABI/API/hash evidence.
- Unit tests for route priority, unsupported candidates, SHA-256 gating, Wine API dependencies, WoW64 requirements, and disabled-by-default ARM64EC.

## Boundaries and non-goals

- This is **not** a generic x86-to-ARM64 static recompiler. Static recompilation is game-specific and requires a compatible toolchain, a supported executable/engine, and legally usable source or binary analysis inputs.
- The router does not create or download native ports, verify artifact signatures/checksums itself, launch another Android package, or execute a recompiled binary. Providers must perform package/manifest discovery, cryptographic verification, installation checks, and launch/session handling before creating candidates.
- A static-recompiled ARM64 program may still depend on Windows APIs. The manifest must declare that requirement; such a build is not selected without the appropriate ARM64 Windows API compatibility runtime.
- An ARM64 Windows PE is not automatically an Android application. The Android package route requires an installed Android package.
- Windows x86/x64 games still use the existing compatibility path unless a verified game-specific native/recompiled build is available.
- No FPS, latency, battery, thermal, or compatibility gain is claimed until repeatable physical-device benchmarks are completed.

## Integration sequence

1. Providers discover and validate candidate builds.
2. The preflight layer passes the verified candidate evidence and PE architecture to `HybridExecutionRouter`.
3. The launcher dispatches according to the returned route:
   - Android package provider for `NATIVE_ANDROID_PORT`.
   - Game-specific artifact provider for the two ARM64 recompilation routes.
   - Existing Proton/Wine + Box64/DXVK provider for `WINDOWS_COMPATIBILITY`.
4. Each provider reports launch result and session metrics. Failed native routes may fall back only when the game has a known Windows executable and a valid compatibility plan.
5. Device benchmarks compare average FPS, 1% lows, frame-time variance, CPU/GPU load, memory, temperature, and crash rate.

## Target-device policy

For the Helio G100 / Mali-G57 device family, keep the existing Windows route conservative:
- x86_64 Windows games: use the configured Box64 path.
- x86 Windows games: require verified Wine WoW64 capability.
- ARM64EC: do not select by default; require an explicit runtime capability and per-game validation.
- Native/recompiled ARM64 routes: require matching manifest evidence and a compatible ARM64 artifact.
- Do not force driver replacements, CPU affinity, clock changes, or synthetic memory boosters.

## Validation

Run the execution unit tests and Android build/lint jobs in CI. A green CI run validates the Java routing policy and packaging only; it does not validate real game launches or performance on an Infinix Hot 50 4G. Physical-device testing is still required.
