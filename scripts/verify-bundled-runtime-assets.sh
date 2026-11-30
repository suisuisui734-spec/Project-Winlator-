#!/usr/bin/env bash
set -euo pipefail

ROOT_DIR="$(cd "$(dirname "${BASH_SOURCE[0]}")/.." && pwd)"
ASSET_DIR="$ROOT_DIR/app/src/main/assets"
GRADLE_FILE="$ROOT_DIR/app/build.gradle"

required=(
  "rootfs-base.tzst"
  "proton-11.0-3-arm64ec.tzst"
  "box64/box64-0.3.7.tzst"
  "box64/box64-0.4.3.tzst"
  "wowbox64/wowbox64-0.3.7.tzst"
  "wowbox64/wowbox64-0.4.3.tzst"
  "fexcore/fexcore-2508.tzst"
  "fexcore/fexcore-2601.tzst"
  "fexcore/fexcore-2605.tzst"
  "fexcore/fexcore-hybrid-x86.tzst"
  "dxwrapper/d8vk-1.0.tzst"
  "dxwrapper/dxvk-1.5.5.tzst"
  "dxwrapper/dxvk-1.5.5-async.tzst"
  "dxwrapper/dxvk-1.7-async.tzst"
  "dxwrapper/dxvk-1.7.2.tzst"
  "dxwrapper/dxvk-1.7.3-async.tzst"
  "dxwrapper/dxvk-1.9.3.tzst"
  "dxwrapper/dxvk-1.10.3.tzst"
  "dxwrapper/dxvk-1.10.3-async.tzst"
  "dxwrapper/dxvk-1.11.1-sarek.tzst"
  "dxwrapper/dxvk-1.12.1-sarek.tzst"
  "dxwrapper/dxvk-v2.3.1-stripped.tzst"
  "dxwrapper/vkd3d-2.8.tzst"
  "dxwrapper/vkd3d-2.14.1.tzst"
  "ddrawrapper/cnc-ddraw.tzst"
  "ddrawrapper/dd7to9.tzst"
  "ddrawrapper/nglide.tzst"
  "graphics_driver/adrenotools-v819.tzst"
  "graphics_driver/adrenotools-turnip25.1.0.tzst"
  "graphics_driver/extra_libs.tzst"
  "graphics_driver/gladio-1.1.tzst"
  "graphics_driver/wrapper.tzst"
  "graphics_driver/wrapper-1.1.tzst"
  "graphics_driver/wrapper-v2.tzst"
  "graphics_driver/wrapper-leegao.tzst"
  "graphics_driver/wrapper-gamenative.tzst"
  "graphics_driver/leegao_bcn.tzst"
  "graphics_driver/leegao_bcn_legacy.tzst"
)

missing=0
total_bytes=0
for relative in "${required[@]}"; do
    file="$ASSET_DIR/$relative"
    if [[ ! -s "$file" ]]; then
        echo "MISSING OR EMPTY: app/src/main/assets/$relative" >&2
        missing=1
    else
        size="$(wc -c < "$file" | tr -d '[:space:]')"
        total_bytes=$((total_bytes + size))
        echo "OK $relative ($size bytes)"
    fi
done

if [[ "$missing" -ne 0 ]]; then
    echo "One or more required baseline/optional runtime assets are missing." >&2
    exit 1
fi

if ! grep -Fq "noCompress += ['tzst']" "$GRADLE_FILE"; then
    echo "Gradle must keep pre-compressed .tzst runtime assets uncompressed." >&2
    exit 1
fi

echo "Verified ${#required[@]} bundled runtime/graphics archives."
echo "Required archive bytes (uncompressed APK payload total): $total_bytes"
