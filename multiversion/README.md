# QShop multiversion: authoritative dynamic pricing source

> For current builds and CI, see [the checkout-root build controller](BUILD.md). The native commands below remain available as fallback.

This development migration builds on the exact verified default `18f0ddef77251cd15655f37e46ff0b095d7cfd0c`. It does not change pricing, currency wallets, persistence schema, mod versions, dependency pins, target loaders, network protocol, publication workflows, or the two addon repositories.

## Source ownership

The 24 existing native targets already share six directly maintained platform roots plus the existing common source sets and narrower `platforms/shared-26x` adapters. DynamicPricingService previously had 3,257 lines across six copies despite only small differences. The new authoritative Stonecutter template has 607 lines and ten strictly bounded named-flag regions. Only the six verified copies are retired, in this experimental branch. Their exact previous source remains in the base commit.

The preserved version/family differences are intentional:

- 1.20.1 uses NBT stack tags; modern Fabric uses data component patches.
- NeoForge 1.21.1 fingerprints persistent components with stable StringTagVisitor ordering; NeoForge 26.x preserves its existing empty CUSTOM_DATA cleanup and encoded components. These are persisted market identity semantics, not interchangeable cosmetic choices.
- Fabric resets use CurrencyService wallet access; Forge/NeoForge retain WalletCapability access for resets.
- The overworld clock accessor changes in 26.x.

`dynamic-pricing-routing.properties` explicitly maps all 24 targets to the previously selected **intermediate** six source flavors. Early 1.21.4/5/8 nodes use same-loader 1.21.1 flavors; the later 1.21.10/11 and 26.x reuse the 26.1.2 flavors. The existing native legacy/26.x transforms still run on the intermediate source. No unrelated selector or shared source tree is duplicated.

## Native builds remain standalone

Continue to run each platform's existing Gradle wrapper with its pinned JDK and the ordinary tasks, e.g.:

```sh
cd platforms/fabric-1.20.1
./gradlew clean check build
```

The shared `gradle/stonecutter-pricing.gradle` projection task supports **only** the finite named flags and non-nested conditional markers in this one template. It rejects unexpected syntax, incorrect VCS branch comment state, or an accidental duplicate native compile input. The projected source goes under that platform's ignored build directory; nothing is checked in. Each actual JavaCompile task checks the single final source path and records its digest. No external JDK25/controller execution is needed for JDK17/21 native builds.

The official standalone Stonecutter controller is pinned to 0.10.2, Gradle 9.8.0 (distribution SHA-256 in wrapper properties), and JDK25. It independently exports the same authoritative template for all 24 actual target nodes. It is the development/version management and source parity gate, not a second source authority or a prerequisite for direct native builds.

## Verify the migration

From this directory, with JDK25 selected for the controller:

```sh
./gradlew :fabric-1.20.1:exportDynamicPricingSources
# Repeat for every target listed in dynamic-pricing-routing.properties.
python -B verify_projection.py
python -B -m unittest test_projection
```

The export verifier unwraps only the branch actually selected by real Stonecutter; independently checks comment state against the profile mapping, compares each normalized source to the exact base commit, and records the source hashes. Run the native clean/check/build matrix using installed JAVA17_HOME, JAVA21_HOME, JAVA25_HOME and an independently verified 72-artifact baseline receipt (locked checksum) with the stable exact JEI Maven mirror:

```sh
python -B verify_native_matrix.py --baseline-receipt /path/to/verified-receipt.json --maven-mirror /path/to/stable-mirror --only-six
python -B verify_native_matrix.py --baseline-receipt /path/to/verified-receipt.json --maven-mirror /path/to/stable-mirror --resume
```

Verification compares every production JAR entry/class/resource and metadata to the frozen target 2.4.3 artifact. Only the directly observed already-existing volatile Implementation-Timestamp manifest field in Forge 1.20.1, NeoForge 1.21.1, and NeoForge 26.1.2 may be normalized, and then only if the entire remaining manifest is byte-identical; raw hash/differences are always reported too. JDK/API versions and real class/resource contents may not be normalized away. Existing test tasks remain in the normal native build.

A future extension should use explicit small native ABI adapters or similarly reviewed narrow Stonecutter templates only where they genuinely reduce duplication. Leave common Java, unrelated wallet implementations, native loader/event ownership, and other mod-specific UI behavior in their existing homes. Expansion into the addons or default branch is a separate reviewed step. No CurseForge publication, release, or tag is triggered by this workspace.
## Real client/server regression

The separate runtime probe is test-only: it is never included in any QShop production artifact. It uses shared observer logic and tiny Fabric/Forge/NeoForge client event adapters. Build each needed observer with its normal native wrapper, not an old QA dependency:

```sh
python -B build_runtime_probe.py fabric-1.20.1 fabric-1.21.1 forge-1.20.1 neoforge-1.21.1
python -B verify_runtime.py fabric-1.20.1 bubble --toolchains /path/to/stable/minecraft --bubble-root /path/to/verified/bubble-source-build --observer /path/to/probe.jar
python -B verify_runtime.py fabric-1.21.1 native --toolchains /path/to/stable/minecraft --observer /path/to/probe.jar
```

The Windows test harness launches only fresh disposable loopback servers and a genuine private-desktop client, loads the newly built candidate with exact verified artifact hash, purchases twice through real UI input, reads back server inventory and client wallet, and verifies unique Bubble business notifications or native chat when Bubble is not installed. Unrelated vanilla toast conversion is off during the Bubble-specific test; the isolated Forge test uses the proven local protocol configuration without network compression. Neither changes a real server, saved world, or production default. Minecraft 26.1.2 targets are covered by normal native build/check and exact archived JAR parity; the runtime probe is deliberately limited to the available exact tested 1.20/1.21 toolchains.

QShop family, Bubble and Smart Clean's exact prior declared Minecraft+loader overlap is recorded on the separate completed pilot branch, `feature/stonecutter-core-pilot-20261230`, in `stonecutter-pilot/compatibility-snapshot.json` (SHA-256 0af0797d82cf936868d1ac9a04098338c6feb3ff061df1f383d40794f32e65f7). This source migration preserves all 24 target metadata/wrappers and therefore preserves that declared overlap; it does not infer or force a new optional dependency.
