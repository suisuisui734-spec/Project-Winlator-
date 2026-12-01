#!/usr/bin/env python3
"""Inspect APK metadata, native ABI payload, and large bundled assets."""

import argparse
import json
import re
import sys
import zipfile
from collections import defaultdict
from pathlib import Path


def main() -> int:
    parser = argparse.ArgumentParser()
    parser.add_argument("apk", type=Path)
    parser.add_argument("--badging", type=Path, required=True)
    parser.add_argument("--output", type=Path, required=True)
    args = parser.parse_args()

    if not args.apk.is_file():
        raise SystemExit(f"APK not found: {args.apk}")
    if not args.badging.is_file():
        raise SystemExit(f"aapt badging output not found: {args.badging}")

    badging = args.badging.read_text(encoding="utf-8", errors="replace")
    match = re.search(
        r"^package: name='([^']+)' versionCode='([^']+)' versionName='([^']*)'",
        badging,
        re.MULTILINE,
    )
    if not match:
        raise SystemExit("aapt did not report valid package/version metadata")

    with zipfile.ZipFile(args.apk) as apk:
        entries = [item for item in apk.infolist() if not item.is_dir()]
        names = {item.filename for item in entries}
        if "AndroidManifest.xml" not in names:
            raise SystemExit("APK is missing AndroidManifest.xml")

        # The direct APK carries one self-contained Wine 11 / Box64 / Mali baseline.
        # RootFS is fetched once on first setup; optional emulator/driver variants are
        # installed through the existing content catalog when a profile needs them.
        required_assets = {
            "assets/box64/box64-0.4.3.tzst",
            "assets/dxwrapper/dxvk-1.7.2.tzst",
            "assets/graphics_driver/wrapper.tzst",
            "assets/graphics_driver/gladio-1.1.tzst",
            "assets/graphics_driver/extra_libs.tzst",
            "assets/graphics_driver/leegao_bcn.tzst",
            "assets/layers.tzst",
            "assets/input_dlls.tzst",
            "assets/pulseaudio-gamenative-20260612.tzst",
            "assets/wincomponents/wincomponents.json",
            "assets/wincomponents/direct3d.tzst",
            "assets/wincomponents/vcrun2010.tzst",
            "assets/proton-wine-11.0-3-x86_64.wcp.xz",
        }
        missing_assets = sorted(required_assets - names)
        if missing_assets:
            raise SystemExit(f"APK is missing required direct runtime assets: {missing_assets}")

        forbidden_assets = {
            "assets/imagefs.tzst",
            "assets/box64/box64-0.3.7.tzst",
            "assets/wowbox64/wowbox64-0.3.7.tzst",
            "assets/wowbox64/wowbox64-0.4.3.tzst",
            "assets/fexcore/fexcore-2508.tzst",
            "assets/fexcore/fexcore-2601.tzst",
            "assets/fexcore/fexcore-2605.tzst",
            "assets/fexcore/fexcore-hybrid-x86.tzst",
            "assets/graphics_driver/adrenotools-v819.tzst",
            "assets/graphics_driver/adrenotools-turnip25.1.0.tzst",
            "assets/graphics_driver/wrapper-1.1.tzst",
            "assets/graphics_driver/wrapper-v2.tzst",
            "assets/graphics_driver/wrapper-leegao.tzst",
            "assets/graphics_driver/wrapper-gamenative.tzst",
            "assets/graphics_driver/leegao_bcn_legacy.tzst",
            "assets/dxwrapper/d8vk-1.0.tzst",
            "assets/dxwrapper/dxvk-1.5.5.tzst",
            "assets/dxwrapper/dxvk-1.5.5-async.tzst",
            "assets/dxwrapper/dxvk-1.7-async.tzst",
            "assets/dxwrapper/dxvk-1.7.3-async.tzst",
            "assets/dxwrapper/dxvk-1.9.3.tzst",
            "assets/dxwrapper/dxvk-1.10.3.tzst",
            "assets/dxwrapper/dxvk-1.10.3-async.tzst",
            "assets/dxwrapper/dxvk-1.11.1-sarek.tzst",
            "assets/dxwrapper/dxvk-1.12.1-sarek.tzst",
            "assets/dxwrapper/dxvk-v2.3.1-stripped.tzst",
            "assets/dxwrapper/vkd3d-2.8.tzst",
            "assets/dxwrapper/vkd3d-2.14.1.tzst",
            "assets/pulseaudio.tzst",
        }
        present_forbidden = sorted(forbidden_assets & names)
        if present_forbidden:
            raise SystemExit(f"Optional payloads unexpectedly bundled in direct APK: {present_forbidden}")

        native = [
            item for item in entries
            if item.filename.startswith("lib/") and item.filename.endswith(".so")
        ]
        abis = sorted({
            item.filename.split("/")[1]
            for item in native if len(item.filename.split("/")) > 2
        })
        if "arm64-v8a" not in abis:
            raise SystemExit(f"APK does not contain arm64-v8a native libraries: {abis}")
        if any(abi != "arm64-v8a" for abi in abis):
            raise SystemExit(f"Unexpected native ABI packaged: {abis}")

        asset_groups = defaultdict(lambda: {
            "entries": 0, "uncompressed_bytes": 0, "compressed_bytes": 0
        })
        assets = [item for item in entries if item.filename.startswith("assets/")]
        for item in assets:
            parts = item.filename.split("/")
            group = parts[1] if len(parts) > 1 else "(root)"
            asset_groups[group]["entries"] += 1
            asset_groups[group]["uncompressed_bytes"] += item.file_size
            asset_groups[group]["compressed_bytes"] += item.compress_size

        largest = sorted(entries, key=lambda item: item.file_size, reverse=True)[:20]
        report = {
            "apk_path": str(args.apk),
            "apk_size_bytes": args.apk.stat().st_size,
            "package_name": match.group(1),
            "version_code": match.group(2),
            "version_name": match.group(3),
            "zip_entry_count": len(entries),
            "native_abis": abis,
            "native_library_count": len(native),
            "native_library_uncompressed_bytes": sum(item.file_size for item in native),
            "asset_entry_count": len(assets),
            "asset_uncompressed_bytes": sum(item.file_size for item in assets),
            "asset_compressed_bytes": sum(item.compress_size for item in assets),
            "asset_groups": dict(sorted(asset_groups.items())),
            "largest_entries": [
                {
                    "path": item.filename,
                    "uncompressed_bytes": item.file_size,
                    "compressed_bytes": item.compress_size,
                }
                for item in largest
            ],
        }

    args.output.parent.mkdir(parents=True, exist_ok=True)
    args.output.write_text(json.dumps(report, indent=2) + "\n", encoding="utf-8")
    print(json.dumps(report, indent=2))
    return 0


if __name__ == "__main__":
    sys.exit(main())
