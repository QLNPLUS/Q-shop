# QShop core: isolated Stonecutter pilot

This is an **opt-in development experiment**, not a replacement for the existing multi-version build, artifact, release, or CI system. It begins from the verified combined development/default source at `18f0ddef77251cd15655f37e46ff0b095d7cfd0c`. No current native platform or common source has been changed.

## Why a small pilot

QShop already has 66 common Java sources shared by its 24 native target builds. Six main source roots, plus shared/generated 26.x adapters, already serve the platform-specific surface. Rewriting all of these would reintroduce duplication and risk the existing releases.

The two Fabric nodes 1.20.1 and 1.21.1 use different Minecraft APIs but closely related implementations. Two real duplicated classes provide a measurable boundary:

- CurrencyService: 386 logical Java lines; the version-specific difference is the ResourceLocation construction API.
- DynamicPricingService: 538 logical Java lines; the difference is legacy NBT versus data component-patch item identity.

Both use exactly one reviewed two-arm Stonecutter condition each. The older source originals remain untouched for normal native build and for strict pilot baseline comparison. A later promotion could replace one duplicate copy only after reviewing native integration and all dependent generated targets.

## Reproduce

Use the same native toolchains as before, plus JDK 25 for the standalone Stonecutter 0.10.2 / Gradle 9.8.0 controller. The controller's Gradle distribution is SHA-256 locked. The native versions continue their exact existing Java and Gradle wrappers.

Set JAVA17_HOME, JAVA21_HOME, JAVA25_HOME to installed JDK roots. Run from this folder:

```sh
python -B build.py --matrix
python -B build.py --generate-only
python -B -m unittest test_build
python -B build.py --baseline-root /path/to/independently-verified-2.4.3-checkout
```

Use --offline only if the required exact dependencies have already been populated normally.

The generator invokes the real official Stonecutter version export, rejects additional or missing Java source files, removes only the reviewed inactive-arm wrapper for exact native input parity, and compares every resulting Java line to the independent original. The opt-in init script substitutes only the two validated sources in native compileJava, reruns real check/build, records actual compile inputs by SHA-256, and compares every class/resource inside the produced JAR against the independently verified 2.4.3 artifact. No root build files or CI workflow are modified.

The two baseline production JAR whole-file SHA-256 values are locked in build.py. The successful pilot reproduced both complete JAR hashes, not only normalized contents. The regular native wrappers still work without any Stonecutter argument.

Runtime observer is a separate client-only QA mod (never part of QShop, never published):

```sh
python -B build_observer.py fabric-1.20.1 --offline
python -B build_observer.py fabric-1.21.1 --offline
```

The optional Windows local runtime harness verify_runtime.py loads exact newly-built QShop pilot JARs with the canonical stable Minecraft toolchains; pass --help for paths and options. It uses a disposable loopback dedicated server and authentic client input on a private desktop, checks dynamic pricing 10→11 and money/item readback plus conditional Bubble / native chat notice behavior. Outputs are kept under project-local build/qa rather than used as production dependencies.

## Compatibility matrix

compatibility-snapshot.json is an exact Minecraft-version + loader join of the five repositories' verified declared targets, with the actual source revisions documented. It distinguishes declared compatibility from tested runtime behavior; no dependency is added or implied solely by an overlapping target. QShop and both addons share all 24 keys; Bubble shares 5; Smart Clean shares 8; all five share 5. Preserve every target, and test actual minimum compatible loader/API versions when expanding. Do not start the addon Stonecutter migration from this pilot until the core pilot is reviewed.

No CurseForge uploads, GitHub Releases, tags, production version changes or default-branch merge are part of this pilot.
