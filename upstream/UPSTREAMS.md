# Upstream source registry

This directory records the three external sources requested for NXForge Fusion. Each source is mounted as a Git submodule pinned to a specific commit. This preserves provenance and allows each source to be updated independently.

## Registered sources

| Source | Submodule path | Tracking branch | Pinned commit | License | Role |
|---|---|---|---|---|---|
| [GameNative](https://github.com/utkarshdalal/GameNative) | upstream/GameNative | master | 64d2ecdc017a | GPL-3.0 | Library and service integration reference |
| [Winlator Classic](https://github.com/brunodev85/winlator) | upstream/Winlator-Classic | main | 30aafbdb9eea | LGPL-2.1 | Runtime source reference |
| [GameHub Lite](https://github.com/Producdevity/gamehub-lite) | upstream/GameHub-Lite | master | 9de742e3b53b | No LICENSE detected | Reference-only APK patcher; not original GameHub source |

The authoritative full commit pins and policy notes are in upstreams.json.

## Clone with source references

    git clone --recurse-submodules https://github.com/suisuisui734-spec/Project-Winlator-.git
    cd Project-Winlator-
    git submodule status

If the repository is already cloned:

    git submodule update --init upstream/GameNative upstream/Winlator-Classic upstream/GameHub-Lite

The standard Android build also uses the existing app/src/main/cpp/adrenotools submodule. The three upstream source references are not linked into the APK and are not built as additional applications.

## Check for updates

Run python3 scripts/check-upstream-updates.py, or use the weekly/manual Check upstream source updates workflow. It compares the pinned commit with the latest commit on each configured branch; it does not update source pins.

## Update pinned commits

The manual Sync pinned upstream sources workflow updates selected submodule pins and opens a pull request. Review source diffs, changelogs, build impact, and license changes before merging.

Local equivalent:

    git submodule update --remote --merge -- upstream/GameNative
    git submodule update --remote --merge -- upstream/Winlator-Classic
    git submodule update --remote --merge -- upstream/GameHub-Lite

After updating, refresh pinned_commit fields in upstreams.json and commit both gitlink changes and the manifest.

## License and integration boundaries

- GameNative: repository is GPL-3.0. Inspect LICENSE, THIRD_PARTY_NOTICES, and each bundled component's license. Importing code into the app is a separate decision; the root repository's MIT label does not override GPL obligations.
- Winlator Classic: repository is LGPL-2.1. Individual submodules/assets may have separate licenses and notices. Port selected compatible changes into the existing Mali/Bionic runtime; do not bundle a second full runtime by default.
- GameHub Lite: no repository LICENSE file or SPDX license was detected during registration. The submodule pointer records provenance only; it is not permission to copy or redistribute its scripts, patches, or modified GameHub APK.

This registry does not claim that the three projects have been merged into one executable. It provides reproducible source references for audited, modular integration.
