#!/usr/bin/env bash
set -euo pipefail

ROOT_DIR="$(cd "$(dirname "${BASH_SOURCE[0]}")/.." && pwd)"
ASSET_DIR="$ROOT_DIR/app/src/main/assets"
mkdir -p "$ASSET_DIR"

download_verified() {
    local url="$1"
    local destination="$2"
    local expected_size="$3"
    local expected_sha256="$4"
    local temporary="$destination.part"

    rm -f "$temporary"
    echo "Downloading $(basename "$destination")"
    curl --fail --location --retry 3 --retry-delay 2 \
        --connect-timeout 30 --max-time 1800 \
        --user-agent "NXFORGE-FUSION-build" \
        "$url" --output "$temporary"

    local actual_size
    actual_size="$(wc -c < "$temporary" | tr -d '[:space:]')"
    if [[ "$actual_size" != "$expected_size" ]]; then
        rm -f "$temporary"
        echo "Unexpected size for $(basename "$destination"): $actual_size (expected $expected_size)" >&2
        return 1
    fi

    if ! printf '%s  %s\n' "$expected_sha256" "$temporary" | sha256sum --check --status; then
        rm -f "$temporary"
        echo "SHA-256 verification failed for $(basename "$destination")" >&2
        return 1
    fi

    mv "$temporary" "$destination"
    echo "Verified $(basename "$destination") ($actual_size bytes)"
}

# The original upstream filename is imagefs.tzst; the app installs it into
# its own RootFS directory and does not mount ImageFS as a runtime dependency.
download_verified \
    "https://github.com/GunaCharanTeja/Winlator-Extras/releases/download/Sd/imagefs.tzst" \
    "$ASSET_DIR/rootfs-base.tzst" \
    "199788880" \
    "0c8c6c1c7653766323378f3294be6618392075bd354d50b2416a534a6e231620"

# Proton 11.0-3 ARM64EC v19 is a single verified WCP runtime layer. It is
# packaged under a .tzst asset name because the existing RootFS asset installer
# extracts Zstandard tar archives from Android assets.
download_verified \
    "https://github.com/The412Banner/proton-wine/releases/download/build-bionic-layers-20261129-v19/proton-11.0-3-arm64ec.wcp" \
    "$ASSET_DIR/proton-11.0-3-arm64ec.tzst" \
    "117664240" \
    "bebf3122330d0df9ab98da3b9c79a9a5ac6af186e3e34f2fbc6e9f68eb4b0e04"

cat > "$ASSET_DIR/bundled-runtime-manifest.txt" <<'MANIFEST'
NXFORGE FUSION bundled baseline runtime
RootFS source: https://github.com/GunaCharanTeja/Winlator-Extras/releases/tag/Sd
RootFS asset: imagefs.tzst (installed into app-private RootFS)
RootFS size: 199788880
RootFS SHA-256: 0c8c6c1c7653766323378f3294be6618392075bd354d50b2416a534a6e231620

Proton source: https://github.com/The412Banner/proton-wine/releases/tag/build-bionic-layers-20261129-v19
Proton layer: Proton 11.0-3 ARM64EC v19
Proton asset size: 117664240
Proton SHA-256: bebf3122330d0df9ab98da3b9c79a9a5ac6af186e3e34f2fbc6e9f68eb4b0e04
MANIFEST

# These engine/runtime/translation and graphics archives are already committed as APK assets.
# Fail the build if a future source cleanup silently drops one of the required components.
required_assets=(
    "box64/box64-0.4.3.tzst"
    "wowbox64/wowbox64-0.4.3.tzst"
    "fexcore/fexcore-2605.tzst"
    "fexcore/fexcore-hybrid-x86.tzst"
    "dxwrapper/dxvk-1.10.3.tzst"
    "dxwrapper/vkd3d-2.14.1.tzst"
    "ddrawrapper/cnc-ddraw.tzst"
    "ddrawrapper/dd7to9.tzst"
    "graphics_driver/wrapper.tzst"
    "graphics_driver/wrapper-1.1.tzst"
    "graphics_driver/wrapper-v2.tzst"
    "graphics_driver/wrapper-leegao.tzst"
    "graphics_driver/wrapper-gamenative.tzst"
)
for relative in "${required_assets[@]}"; do
    file="$ASSET_DIR/$relative"
    if [[ ! -s "$file" ]]; then
        echo "Required bundled runtime component is missing or empty: $relative" >&2
        exit 1
    fi
done

# Produce a reproducible component inventory for APK inspection and release diagnostics.
{
    echo "DEVIL LAUNCHER bundled compatibility components"
    echo "Generated at build time; all payloads remain under app/src/main/assets."
    for relative in "${required_assets[@]}"; do
        file="$ASSET_DIR/$relative"
        size="$(wc -c < "$file" | tr -d '[:space:]')"
        hash="$(sha256sum "$file" | awk '{print $1}')"
        printf "%s  %s  %s\n" "$relative" "$size" "$hash"
    done
} > "$ASSET_DIR/bundled-components-manifest.txt"

echo "Bundled baseline runtime prepared successfully."
