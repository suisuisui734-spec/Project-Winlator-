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

echo "Bundled baseline runtime prepared successfully."
