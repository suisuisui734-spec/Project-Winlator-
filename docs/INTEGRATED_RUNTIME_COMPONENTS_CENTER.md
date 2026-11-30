# Integrated Runtime Components Center

## Goal

Ship NXFORGE FUSION as one Android app that owns runtime lifecycle and offers an integrated Runtime Components Center. Users should not need to install a separate runtime-manager app. The launcher can bundle a small, verified baseline runtime and download optional runtime variants from a catalog.

This is an implementation plan, not a claim that Proton/ARM64EC is already bundled or that Windows games run near-native on all devices.

## Distribution model

- **APK baseline:** target compressed APK size 150–250 MB, subject to actual artifact measurement. Include launcher, manager UI, verified runtime manifest, and only the runtime payload selected as baseline.
- **Private runtime storage:** install runtime payloads into app-private files storage. Never extract executable runtime components to shared storage.
- **Optional catalog downloads:** install additional runtimes on demand. The APK stays relatively compact and users choose optional versions.
- **Runtime data is separate from game data:** removing/updating a runtime must not remove game files, saves, profiles, or shortcuts.
- **Install transaction:** download to temporary staging, validate manifest hash and size, extract safely, verify required files, then atomically activate. Keep prior working runtime for rollback.
- **Repair:** verify installed files against manifest; repair missing/corrupt files without touching game content.
- **Uninstall:** remove selected runtime only after confirmation and after checking active-profile references.

## Runtime catalog model

Each catalog entry should include:
- stable ID and display name
- upstream and release tag/version
- host ABI/device compatibility (ARM64 host; runtime variant such as ARM64EC or x86_64)
- payload size and compressed size
- download URI, SHA-256, license/attribution metadata
- release channel (stable, experimental, fallback)
- required and optional dependencies
- install state, update state, and verified timestamp

Do not ship a catalog entry as installable until its origin, license, checksum, and device compatibility are verified. Do not rely on UI labels alone to identify CPU/runtime architecture.

## Proposed default policy

- Keep **Automatic** as per-game default: choose among installed, verified runtime versions based on architecture and capability checks.
- **Stable baseline:** Proton 11.0-2 ARM64EC is a candidate for validation, not a confirmed compatible universal default.
- **Experimental:** Proton 11.0-3 ARM64EC should be opt-in until repeatable device/game validation.
- **Fallback:** GE-Proton ARM64EC and Proton 10 ARM64EC are catalog candidates only after their packaging, license, checksum, and device-specific requirements are confirmed.
- Do not bundle x86_64 runtime payloads in the ARM64 APK by default; expose them only for explicit compatibility needs.
- Runtime selection must never override game-specific CPU, graphics, or Windows API requirements without capability checks.

## Runtime Components Center UI

The user-facing page should provide:
- filters by component type, architecture, release channel, and catalog source
- search and sort by release/date/name/size
- entry cards with version, ABI, size, source, and installed status
- actions: Install, Update, Repair, Remove, Set as default, Details
- progress, pause/resume when supported, cancel, integrity verification, failure and retry states
- import runtime archive from a user-selected file with validation
- per-game runtime selection and Auto profile

No unverified direct-download buttons. Use a maintained manifest with immutable release assets and checksum verification.

## Runtime execution and compatibility

Keep the execution provider contract narrow. A runtime provider exposes availability, supported host ABI, capability probe, per-game profile, launch, session tracking, and error reporting. Runtime components must be isolated and loaded only by the provider that needs them. Do not introduce duplicate wrappers or parallel compatibility stacks just to bundle components.

Bundling is a distribution/integration change; it does not itself reduce translation overhead or guarantee FPS, stability, heat, or compatibility improvements. Measure sustained game sessions on physical Android/MediaTek devices.

## Build and release validation

- APK artifact size measured in CI and published with release notes.
- Runtime manifest and bundled archive checksums verified.
- Unit tests for catalog parsing, ABI filtering, install-state transitions, checksum mismatch, rollback, repair, uninstall reference safety, and profile resolution.
- Verify APK packaging excludes optional runtimes and unused host architectures.
- Verify first-run install/recovery with a clean app-private directory.
- Device test baseline and fallback game profiles for launch, crash, sustained FPS/frame time, CPU/GPU utilization, temperature, battery, and storage.
- Preserve upstream license notices for every bundled runtime component; confirm distribution terms before publishing.

## Status

Design and packaging target only. Bundled Proton payload, catalog download implementation, install/repair UI, APK size, and physical-device validation remain unimplemented until code and CI artifacts confirm them.
