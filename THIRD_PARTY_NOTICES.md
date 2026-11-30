# Third-party runtime notices

This file records the provenance of the binary runtime payloads assembled by
`scripts/prepare-bundled-runtime.sh`. It is a provenance index, not a legal
opinion or a complete substitute for the notices distributed with each
component.

## RootFS base archive

- Upstream project/release: [Winlator-Extras](https://github.com/GunaCharanTeja/Winlator-Extras/releases/tag/Sd)
- Upstream asset name: `imagefs.tzst`
- APK asset name: `rootfs-base.tzst`
- SHA-256 and size: pinned in `scripts/prepare-bundled-runtime.sh`
- The upstream asset is installed into the application's private RootFS directory.
  The application does not mount an ImageFS as the live game runtime.
- Preserve every copyright, license, and attribution notice contained in the
  archive. This repository has not independently enumerated every binary and
  library contained in that archive.

## Proton / Wine baseline

- Upstream build project: [The412Banner/proton-wine](https://github.com/The412Banner/proton-wine)
- Release: `build-bionic-layers-20261129-v19`
- Component: Proton 11.0-3 ARM64EC (v19)
- Upstream asset: `proton-11.0-3-arm64ec.wcp`
- APK asset name: `proton-11.0-3-arm64ec.tzst`
- SHA-256 and size: pinned in `scripts/prepare-bundled-runtime.sh`
- Upstream release credits Valve/Proton, Wine, GloriousEggroll, CachyOS,
  GameNative, DroidDeck-Proton, and other contributors. See the release page
  and the package's embedded notice/license files for exact component terms.
- Retain and ship the upstream copyright, license, source-offer, and attribution
  materials required by the included components. The release summary alone is
  not a complete legal audit.

## Existing source and Android dependencies

The repository retains the upstream source notices and dependency declarations
for the existing Winlator-derived Android compatibility engine. The top-level
`LICENSE` applies only to the project content it is legally able to cover; it
does not replace the license of third-party dependencies or bundled runtime
payloads.

Before publishing a distributable APK, maintainers must verify that all
upstream licenses and corresponding-source obligations are satisfied, and
include the applicable license texts and source availability information in the
release package. Do not remove upstream notices when rebuilding or repackaging
runtime assets.
