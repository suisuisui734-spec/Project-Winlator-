#!/usr/bin/env bash
set -euo pipefail

fail() {
  echo "::error::$1" >&2
  exit 1
}
pass() { echo "::notice::$1"; }

[[ -f settings.gradle ]] || fail "settings.gradle is missing"
[[ -f gradlew ]] || fail "Gradle wrapper is missing"
[[ -f app/src/main/AndroidManifest.xml ]] || fail "AndroidManifest.xml is missing"
[[ -f app/src/main/cpp/CMakeLists.txt ]] || fail "Native CMakeLists.txt is missing"
[[ ! -e upstream ]] || fail "Optional source-reference mirrors must not be checked into the lean application tree"
[[ ! -e android_sysvshm ]] || fail "The standalone Android SysVSHM copy is obsolete; the app builds its JNI implementation from app/src/main/cpp/winlator/sysvshared_memory.c"
[[ ! -e app/gradle && ! -e app/gradle.properties && ! -e app/gradlew && ! -e app/gradlew.bat ]] || fail "Use the single root Gradle wrapper; duplicate app-level wrappers are not supported"
[[ ! -e app/java_file_list.txt && ! -e app/dexopt_backup ]] || fail "Generated Java file lists and detached dexopt backups must not be kept in the app source tree"

grep -Eq "abiFilters[[:space:]]+['\"]arm64-v8a['\"]" app/build.gradle \
  || fail "Expected arm64-v8a ABI filter was not found"
grep -Fq "ndkVersion '29.0.14206865'" app/build.gradle \
  || fail "Expected NDK version is not configured"
grep -Fq "exclude 'imagefs.tzst'" app/build.gradle \
  || fail "The bulky RootFS base must stay out of the direct APK bundle"
grep -Fq "exclude 'fexcore/**'" app/build.gradle \
  || fail "Optional FEXCore archives must stay out of the device-focused direct APK"
grep -Fq "exclude 'graphics_driver/adrenotools-v819.tzst'" app/build.gradle \
  || fail "Adreno-only driver archives must stay out of the Mali direct APK"
grep -Fq "exclude 'graphics_driver/adrenotools-turnip25.1.0.tzst'" app/build.gradle \
  || fail "Turnip driver archives must stay out of the Mali direct APK"
# These checks follow the actual relative paths used by the Gradle main asset source set.
for source_exclude in \
  'imagefs.tzst' \
  'box64/box64-0.3.7.tzst' \
  'wowbox64/**' \
  'fexcore/**' \
  'pulseaudio.tzst' \
  'dxwrapper/d8vk-1.0.tzst' \
  'dxwrapper/dxvk-1.5.5.tzst' \
  'dxwrapper/dxvk-1.5.5-async.tzst' \
  'dxwrapper/dxvk-1.7-async.tzst' \
  'dxwrapper/dxvk-1.7.3-async.tzst' \
  'dxwrapper/dxvk-1.9.3.tzst' \
  'dxwrapper/dxvk-1.10.3.tzst' \
  'dxwrapper/dxvk-1.10.3-async.tzst' \
  'dxwrapper/dxvk-1.11.1-sarek.tzst' \
  'dxwrapper/dxvk-1.12.1-sarek.tzst' \
  'dxwrapper/dxvk-v2.3.1-stripped.tzst' \
  'dxwrapper/vkd3d-2.8.tzst' \
  'dxwrapper/vkd3d-2.14.1.tzst' \
  'graphics_driver/adrenotools-v819.tzst' \
  'graphics_driver/adrenotools-turnip25.1.0.tzst' \
  'graphics_driver/wrapper-1.1.tzst' \
  'graphics_driver/wrapper-v2.tzst' \
  'graphics_driver/wrapper-leegao.tzst' \
  'graphics_driver/wrapper-gamenative.tzst' \
  'graphics_driver/leegao_bcn_legacy.tzst'; do
  grep -Fq "exclude '$source_exclude'" app/build.gradle \
    || fail "Gradle asset source-set exclusion is missing: $source_exclude"
done
grep -Fq "ignoreAssetsPatterns.addAll([" app/build.gradle \
  || fail "AAPT must filter optional archives from the final Direct APK"
for asset_pattern in \
  'imagefs.tzst' \
  'box64/box64-0.3.7.tzst' \
  'wowbox64/wowbox64-0.3.7.tzst' \
  'wowbox64/wowbox64-0.4.3.tzst' \
  'fexcore/fexcore-2508.tzst' \
  'fexcore/fexcore-2601.tzst' \
  'fexcore/fexcore-2605.tzst' \
  'fexcore/fexcore-hybrid-x86.tzst' \
  'graphics_driver/adrenotools-v819.tzst' \
  'graphics_driver/adrenotools-turnip25.1.0.tzst' \
  'graphics_driver/wrapper-1.1.tzst' \
  'graphics_driver/wrapper-v2.tzst' \
  'graphics_driver/wrapper-leegao.tzst' \
  'graphics_driver/wrapper-gamenative.tzst' \
  'graphics_driver/leegao_bcn_legacy.tzst' \
  'dxwrapper/d8vk-1.0.tzst' \
  'dxwrapper/dxvk-1.5.5.tzst' \
  'dxwrapper/dxvk-1.5.5-async.tzst' \
  'dxwrapper/dxvk-1.7-async.tzst' \
  'dxwrapper/dxvk-1.7.3-async.tzst' \
  'dxwrapper/dxvk-1.9.3.tzst' \
  'dxwrapper/dxvk-1.10.3.tzst' \
  'dxwrapper/dxvk-1.10.3-async.tzst' \
  'dxwrapper/dxvk-1.11.1-sarek.tzst' \
  'dxwrapper/dxvk-1.12.1-sarek.tzst' \
  'dxwrapper/dxvk-v2.3.1-stripped.tzst' \
  'dxwrapper/vkd3d-2.8.tzst' \
  'dxwrapper/vkd3d-2.14.1.tzst' \
  'pulseaudio.tzst'; do
  grep -Fq "'$asset_pattern'" app/build.gradle \
    || fail "AAPT Direct APK filter is missing: $asset_pattern"
done

for asset in \
  app/src/main/assets/box64/box64-0.4.3.tzst \
  app/src/main/assets/dxwrapper/dxvk-1.7.2.tzst \
  app/src/main/assets/graphics_driver/wrapper.tzst \
  app/src/main/assets/graphics_driver/gladio-1.1.tzst \
  app/src/main/assets/graphics_driver/extra_libs.tzst \
  app/src/main/assets/graphics_driver/leegao_bcn.tzst \
  app/src/main/assets/layers.tzst \
  app/src/main/assets/pulseaudio-gamenative-20260612.tzst \
  app/src/main/assets/wincomponents/wincomponents.json \
  app/src/main/assets/wincomponents/direct3d.tzst \
  app/src/main/assets/wincomponents/vcrun2010.tzst \
  app/src/main/assets/proton-wine-11.0-3-x86_64.wcp.xz; do
  [[ -s "$asset" ]] || fail "Required direct runtime asset is missing or empty: $asset"
done
grep -Fq "mali_counters.cpp" app/src/main/cpp/CMakeLists.txt \
  || fail "Mali counter source is not part of the native build"
grep -Fq 'add_subdirectory(zerofg)' app/src/main/cpp/CMakeLists.txt \
  || fail "ZeroFG native target is not registered"
grep -Fq 'DEFAULT_GRAPHICS_DRIVER = "wrapper"' app/src/main/java/com/winlator/cmod/container/Container.java \
  || fail "The expected Wrapper default is missing"

grep -Fq 'direct {' app/build.gradle \
  || fail "The lean Direct product flavor is missing"
grep -Fq 'com.winlator.cmod.DirectContainerActivity' app/src/main/AndroidManifest.xml \
  || fail "DirectContainerActivity is not registered as the launcher entry point"
grep -Fq 'DirectContainerActivity.java' <(find app/src/main/java -name 'DirectContainerActivity.java' -print) \
  || fail "DirectContainerActivity source file is missing"

python3 - <<'PY'
import xml.etree.ElementTree as ET
from pathlib import Path

manifest = ET.parse("app/src/main/AndroidManifest.xml").getroot()
android = "{http://schemas.android.com/apk/res/android}"
application = manifest.find("application")
if application is None:
    raise SystemExit("AndroidManifest.xml has no application element")

launchers = []
activities = {}
for activity in application.findall("activity"):
    name = activity.get(android + "name", "")
    activities[name] = activity
    for intent in activity.findall("intent-filter"):
        actions = {node.get(android + "name") for node in intent.findall("action")}
        categories = {node.get(android + "name") for node in intent.findall("category")}
        if "android.intent.action.MAIN" in actions and "android.intent.category.LAUNCHER" in categories:
            launchers.append(name)

expected = "com.winlator.cmod.DirectContainerActivity"
if launchers != [expected]:
    raise SystemExit(f"Expected only {expected} as launcher, found: {launchers}")
main = activities.get("com.winlator.cmod.MainActivity")
if main is None or main.get(android + "exported") != "false":
    raise SystemExit("MainActivity must remain an internal management/recovery activity")

print("Direct launcher manifest: valid")
PY


python3 - <<'PY'
import json
from pathlib import Path

for name in ("box64_env_vars.json", "fexcore_env_vars.json", "gpu_cards.json"):
    path = Path("app/src/main/assets") / name
    if not path.is_file():
        raise SystemExit(f"Missing asset: {path}")
    try:
        data = json.loads(path.read_text(encoding="utf-8"))
    except Exception as exc:
        raise SystemExit(f"Invalid JSON in {path}: {exc}")
    if not isinstance(data, list):
        raise SystemExit(f"Expected a JSON array in {path}")
    if name != "gpu_cards.json" and (not data or any(not isinstance(item, dict) or not item.get("name") for item in data)):
        raise SystemExit(f"Invalid environment variable definitions in {path}")

print("JSON assets: valid")
PY

if [[ -f .gitmodules ]]; then
  paths="$(git config -f .gitmodules --get-regexp '^submodule\..*\.path$' | awk '{print $2}' || true)"
  unexpected="$(grep -vx 'app/src/main/cpp/adrenotools' <<<"$paths" || true)"
  [[ -z "$unexpected" ]] || fail "Unexpected root submodule(s): $unexpected"

  submodules="$(git submodule status -- app/src/main/cpp/adrenotools || true)"
  if grep -qE '^-' <<<"$submodules"; then
    fail "The required adrenotools Git submodule was not initialized"
  fi
  [[ -f app/src/main/cpp/adrenotools/CMakeLists.txt ]] \
    || fail "The adrenotools submodule CMakeLists.txt is missing"

  nested_submodules="$(git -C app/src/main/cpp/adrenotools submodule status --recursive || true)"
  if grep -qE '^-' <<<"$nested_submodules"; then
    fail "A required nested adrenotools submodule was not initialized"
  fi
  [[ -f app/src/main/cpp/adrenotools/lib/linkernsbypass/CMakeLists.txt ]] \
    || fail "The linkernsbypass nested submodule CMakeLists.txt is missing"
fi

pass "Lean Android structure, ARM64 configuration, Mali native source, required submodules, and JSON assets validated"
