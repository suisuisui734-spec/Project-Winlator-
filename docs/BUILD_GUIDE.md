# NXFORGE FUSION Build Guide

## Requirements

- JDK 17
- Android SDK platform 34
- Android Build Tools 35.0.0
- Android NDK 29.0.14206865
- CMake 3.22.1
- Git with submodule support

The Android app currently targets the `arm64-v8a` ABI and the `universal` product flavor.

## Clone

```bash
git clone --recurse-submodules https://github.com/suisuisui734-spec/Project-Winlator-.git
cd Project-Winlator-
```

The only direct submodule is `app/src/main/cpp/adrenotools`, a required native CMake dependency. If the repository was cloned without submodules, initialize that dependency and its nested requirements:

```bash
git submodule update --init --recursive app/src/main/cpp/adrenotools
```

The former `upstream/` source-reference submodules and their synchronization workflows are intentionally not part of the application build.

## Validate, test, lint, and build

```bash
bash scripts/validate-source.sh
./gradlew :app:testUniversalDebugUnitTest :app:lintUniversalDebug
./gradlew :app:assembleUniversalDebug
```

The debug APK is expected under:

```text
app/build/outputs/apk/universal/debug/
```

For a release build, run:

```bash
./gradlew :app:assembleUniversalRelease
```

A release build falls back to the debug signing configuration unless a valid release key is configured locally. Do not commit keystores, signing passwords, or private keys.

## GitHub Actions

The `Build Project Winlator APK` workflow runs source validation, MaliForge GX software smoke tests, Android unit tests/lint, and APK packaging inspection. The workflow uploads the APK and inspection reports as temporary artifacts; it does not publish a GitHub Release.

## Troubleshooting

- Initialize the required `adrenotools` submodule recursively.
- Confirm that the installed JDK, Android SDK, NDK, Build Tools, and CMake match the versions above.
- Check the first causal error in the GitHub Actions or Gradle log.
- Do not delete Wine, Box64/FEX, graphics wrappers, audio, input, or runtime assets as a build-size shortcut. Trace their runtime dependencies first.
- Device compatibility, sustained FPS, heat, and throttling require physical Android/MediaTek/Mali testing.

## Runtime data safety

RootFS and Wine prefixes are separate from imported game files and saves. Back up the active runtime and profile before migration or repair. Do not replace a user's RootFS with an unverified archive.
