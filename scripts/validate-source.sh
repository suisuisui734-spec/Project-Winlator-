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
grep -Fq "mali_counters.cpp" app/src/main/cpp/CMakeLists.txt \
  || fail "Mali counter source is not part of the native build"
grep -Fq 'add_subdirectory(zerofg)' app/src/main/cpp/CMakeLists.txt \
  || fail "ZeroFG native target is not registered"
grep -Fq 'DEFAULT_GRAPHICS_DRIVER = "wrapper"' app/src/main/java/com/winlator/cmod/container/Container.java \
  || fail "The expected Wrapper default is missing"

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
