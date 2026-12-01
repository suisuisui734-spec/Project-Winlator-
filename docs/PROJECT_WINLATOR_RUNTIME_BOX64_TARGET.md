# Project Winlator runtime + Box64 target

This branch uses the pinned bundled Proton/Wine 11 x86_64 component as the default
runtime. The archive is downloaded and checksum-verified by the Gradle build task,
then packaged as an APK asset. On-device first-run setup installs it locally;
the first-run route does not use Wine Manager or fetch the runtime from the network.
Wine Manager remains available for optional manual content management.

## Runtime and container defaults

- Runtime: bundled Proton-format Wine 11 x86_64 Android/Bionic component.
- CPU translator: Box64 for new default containers.
- ARM64EC: rejected for new default containers; legacy saved container data is preserved.
- Container setup: create a default Proton 11 + Box64 profile at 960x544 when the runtime is installed.
- Existing containers are not rewritten by the first-run path.

The bundled component is not the official Valve desktop Proton package; compatibility
must be evaluated against its component build and each game's requirements.

## Box64 profile

New containers select the Performance + Stability profile. This is a balanced
Dynarec profile, not a universal FPS booster. It explicitly enables Dynarec,
keeps conservative safe flags and floating-point settings, avoids CALL/RET and
special atomics shortcuts, and uses a moderate forward optimization value (256).
Game-specific regressions should be handled by selecting a compatibility profile
rather than globally forcing experimental options.

No overclock, synthetic memory pressure, or aggressive scheduler manipulation is
part of this target.

## Graphics and device constraints

Graphics wrappers are selected by API and device capability. Mali-G57 is not an
Adreno GPU; Adreno/Turnip payloads must not be treated as a default Mali driver.
DXVK, WineD3D, and VKD3D paths are not interchangeable and do not provide
universal game compatibility.

## Validation still required

- Run Gradle unit tests and build the ARM64 APK.
- Verify a clean install and first-run runtime extraction offline.
- Confirm the created container selects Box64 and Performance + Stability.
- Test game launches on physical Mali/MediaTek hardware and record frame pacing,
  thermals, memory use, and crash behavior. No FPS gain is claimed until measured.
