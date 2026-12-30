# Proposed expansion after review

This document is based on the exact integrated default `18f0ddef77251cd15655f37e46ff0b095d7cfd0c`. It is a proposal, not a migration of the remaining targets.

## Existing layout, not 24 copies

There are six independently maintained native platform Java roots:

| Root | Java files |
| --- | ---: |
| platforms/fabric-1.20.1 | 111 |
| platforms/fabric-1.21.1 | 106 |
| platforms/fabric-26.1.2 | 63 |
| platforms/forge-1.20.1 | 109 |
| platforms/neoforge-1.21.1 | 108 |
| platforms/neoforge-26.1.2 | 107 |

`common/` already contains 52 production Java files (25 main, 10 platformCompat, 15 Sightplane UI, 2 CobbleDollars), and 14 test files. Do not move those classes into a second generated tree merely for Stonecutter. `platforms/shared-26x` already has 32 narrower native overlays (11 both, 6 Fabric, 7 NeoForge, 2 since 26.3, 1 NeoForge since 26.3, 4 at 26.4, 1 Fabric at 26.4).

The remaining 18 native build entry points reuse these source roots:

| Targets (each remains a separate native wrapper) | Source-selection implementation |
| --- | --- |
| Fabric 1.21.4, 1.21.5, 1.21.8, 1.21.10, 1.21.11 | shared-121/fabric.gradle, shared-26x/sources.gradle |
| NeoForge 1.21.4, 1.21.5, 1.21.8, 1.21.10, 1.21.11 | shared-26x/neoforge.gradle, shared-26x/sources.gradle |
| Fabric 26.2, 26.3, 26.4, 26.4.1 | shared-26x/fabric.gradle, shared-26x/sources.gradle |
| NeoForge 26.2, 26.3, 26.4, 26.4.1 | shared-26x/neoforge.gradle, shared-26x/sources.gradle |

The early 1.21.4/5/8 targets select same-loader 1.21.1 sources with small per-version overlays and explicit legacy transformations. The late 1.21.10/11 targets use the 26.1.2-era selection plus legacy transforms. The 26.2–26.4.1 roots select 26.1.2 implementations and progressively narrower overlays. Fabric 26.1.2 itself imports selected sources from NeoForge 26.1.2 and Fabric 1.21.1 plus generated GUI adaptations. A change to a base source can therefore also affect apparently untouched targets.

## Where shared code helps

Measured logical-line edits from the Fabric 1.21.1 implementation (SequenceMatcher with maximum replacement-span length per change; a candidate-selection signal, **not** semantics):

| File | Fabric 1.20.1 | Fabric 26.1.2 | Forge 1.20.1 | NeoForge 1.21.1 | NeoForge 26.1.2 |
| --- | ---: | ---: | ---: | ---: | ---: |
| CurrencyService (386 baseline lines) | 1 | 105 | 495 | 502 | 542 |
| DynamicPricingService (538) | 1 | 1 | 5 | 19 | 24 |
| ShopJson (814) | 34 | no local copy | 34 | 8 | 22 |
| QShopSavedData (61) | 10 | 26 | 10 | 4 | 26 |
| ShopScreen (4089) | 66 | no local copy | 1895 | 12 | 221 |

- **Next priority:** DynamicPricingService is a true six-root sharing candidate; split the small item identity / version and loader API differences into explicit adapters. The pilot demonstrates two Fabric nodes. Audit one extra loader and Fabric 26.1.2 independently, then run all 24 existing native build/behavior checks before replacing duplicate sources. Preserve persisted market IDs and pricing golden fixtures; check the old and new runtime item identity APIs.
- CurrencyService can share the closely related two Fabric roots, but Forge/Neo wallet event/capability implementations are substantively different. Keep those loader-owned business implementations separate; do not create a giant condition maze.
- The existing legacy transformations for NBT accessors, SavedDataType, ResourceLocation/Identifier, registry access, GUI pose/extraction, and network events are more useful Stonecutter adapter candidates than already-shared pricing algorithms. Start with narrowly scoped ShopJson/QShopSavedData, preserve serialization fixtures and world restart round-trips. These are also the highest-value reductions of brittle regex generation.
- ShopScreen has large common regions but rendering lifecycle, optional UI Lib integration, loader-specific network widgets, and real click behavior are not interchangeable. Only share verified components/adapter boundaries; stage after core/persistence and require actual UI and trading tests.

## Promotion design: one authoritative source, no tracked generated copies

1. Keep one version-controller at the root (Stonecutter 0.10.2, JDK 25/Gradle 9.8.0), using the actual native target metadata and same exact native wrappers. Do not introduce one controller or workspace per target; keep the native platform build and publication scripts untouched in the pilot.
2. For the two exact Fabric classes, the low-risk authoritative-source promotion is a single shared Fabric compatibility source set, with the true Minecraft API differences in tiny native ABI shims (ResourceLocation construction, legacy NBT/data-component item identity). Native wrappers still compile directly with their existing JDK17/21; no copies of the full 924 lines, no checked-in generated sources. Implement the same source selection in the existing 1.21.x/26.x source aggregator, not a new competing aggregator. The controller exports/validates the version-aware graph and selected sources.
3. For more complex true version conditions, Stonecutter may own an annotated canonical adapter template and export under each platform's ignored build directory on opt-in. A standalone legacy wrapper must not assume a prior ignored export exists or silently require a JDK25 install. If authoritative conditional templates ever become necessary in **regular** native builds, either use small native ABI shims (preferred) or one tightly scoped Gradle-compatible projection task whose outputs are checked against official Stonecutter for every supported node. Do not invent 24 custom parsers, vendor tool binaries, or maintain a second full source copy. If the narrow projection ceases to be maintainable, require a reviewed controller-driven build before retiring native direct entry points; do not silently change them.
4. Verify actual selected source inventory, normalized Java, complete class/resource parity where unchanged, all existing native wrappers, real transactions/persistence and optional Bubble/no-Bubble fallback. Only then consider deleting reviewed duplicate originals. Expand to addon repos one at a time after the core's integration approach is accepted.

The machine-readable compatibility snapshot records five separately versioned repositories. Exact Minecraft version and loader are the join key; loader/API version compatibility and runtime verification are separate gates. All 24 QShop family targets remain in scope even if a given mod has no matching optional partner. No new hard dependency, release/tag, CF upload, default merge, or forced branch change belongs to this pilot.
