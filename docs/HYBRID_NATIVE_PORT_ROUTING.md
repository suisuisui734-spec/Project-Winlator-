# Hybrid Native-Port Routing

## Purpose

NXFORGE can use a real Android build of a game when one is available, while keeping the Windows compatibility runtime for ordinary Windows executables.

## Routes

1. **Android native port** — an already-installed, game-specific Android/ARM64 application that the user explicitly links to a Windows library entry.
2. **Static-recompiled ARM64 build** — an already-built, game-specific Android/ARM64 application produced by a separate supported recompilation project. NXFORGE only launches the installed result; it does not contain a general-purpose x86-to-ARM64 static recompiler.
3. **Windows compatibility** — the existing Wine/Proton + Box64/FEX + graphics translation path.

## Runtime selection

- A native route is selected only when a valid package ID and build kind are stored on the game shortcut and Android resolves a launcher activity for that package. This confirms only that the package is installed and launchable; the declared game identity and ARM64 ABI are not independently verified.
- If the linked app is absent or not launchable, the selector falls back to the existing Windows compatibility path.
- If neither provider can be used, the route is reported as unsupported.
- ARM64 Windows PE files are never treated as Android applications merely because their CPU architecture is ARM64.

## User workflow

Open a game's context menu and choose either **Link Android native port** or **Link static-recompiled ARM64 build**. Enter the Android package ID of the installed game port. Clear the field to remove the association.

The link is explicit and per game. The launcher does not search for arbitrary installed apps, download third-party ports, or silently replace the Windows executable. The linked Android app is responsible for its own game data, licence checks, saves, and updates.

## Limits

This is provider routing, not a general static recompiler. Static recompilation is game-specific and normally requires lawful access to compatible source code or a supported game-specific recompiler, plus a separate ARM64 Android build. A generic Windows .exe cannot be transformed into a native Android game by changing launcher settings.

The Windows route remains the fallback and continues to require its normal compatibility components. No FPS improvement is claimed until the native port and Windows fallback have been benchmarked on physical devices, including frame time, thermals, and stability.
