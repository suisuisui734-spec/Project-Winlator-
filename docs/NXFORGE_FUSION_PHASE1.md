# NXForge Fusion — Phase 1

## Scope

This phase adds a usable per-shortcut profile selector to Project Winlator while retaining the existing Winlator Mali/Bionic runtime.

## Implemented

- Adds a **MaliForge GX Game Profile** action to each game shortcut's overflow menu.
- Supports ECO, BALANCED, PERFORMANCE, and COMPATIBILITY preset records.
- Persists the selected profile per container and game using the existing `GXProfileStore`.
- Uses Steam App ID when available; otherwise uses the shortcut file's absolute path as the game identity.
- Allows clearing a saved profile.
- Leaves container, driver, Wine/Box64 configuration, CPU affinity, device clocks, and Android thermal policy unchanged.

## Important limitation

The existing GX profile schema contains target FPS, render-scale reference, shader-cache, thermal-awareness, safe-mode, and backend preference fields. This phase stores and displays those values as a per-game recommendation. It does **not** yet connect every field to the native Wine/Box64 launch pipeline. The UI states this limitation to users and does not imply that selecting a profile changes FPS or applies driver settings.

## Upstream integration boundary

- GameNative remains a source of reviewed design and code candidates. GPL-3.0 and each component's own license/notices must be respected.
- GameHub Lite is an APK patcher, not original GameHub source. This phase does not copy the GameHub APK or patch set.
- Winlator Classic remains a source for selected compatible fixes; it is not installed as a second full runtime.

## Validation target

GitHub Actions runs source validation, MaliForge GX smoke tests, JVM tests/lint, ARM64 APK build and package inspection for this branch. A successful CI build is not a physical-device performance test.

## Next integration work

1. Bind saved per-game profiles to launch-time configuration through a reversible adapter.
2. Review GameNative's updated Mali wrapper metadata and component license before considering driver asset changes.
3. Add compatibility records for Mali-G57 and collect actual Helio G99/G100 game benchmarks.
4. Add import/export for profile records with schema validation.
