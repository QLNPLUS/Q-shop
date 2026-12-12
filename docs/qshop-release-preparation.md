# QShop release preparation and verification

> **Scope:** This is the original four-target 2.3.0 release-preparation record. For current 2.3.2 development builds, see the [six-target build guide](qshop-development.md) and [active artifact manifest](qshop-active-artifacts.json). The historical locks and publisher allowlist below are not expanded by adding modern Fabric build jobs. No public release is implied.

This is a **build/verification recipe, not release approval**. It covers exactly one QShop loader
per Actions candidate. The active version contract is [qshop-active-artifacts.json](qshop-active-artifacts.json);
all four targets are stable 2.3.0 candidates: Forge 1.20.1, NeoForge 1.21.1 and 26.1.2, and
Fabric 1.20.1. Fabric now uses the Release upload type, still requires Fabric API, and retains
optional JEI. This does not supersede frozen 2.2.0 checks or historical Fabric Alpha evidence.

## Verify local preparation

Use a private, fresh staging directory. Copy the exact reviewed production JAR, not a sources,
dev, or renamed archive. Identify its full source revision from the trusted build receipt and
compare the JAR's raw SHA-256 with that receipt. The local verifier cannot infer Git provenance
from a JAR. For example, from the repository root (POSIX shell, Python 3.11+):

```bash
# SOURCE_SHA is the full revision in the trusted build receipt.
# TARGET is one of forge-1.20.1, neoforge-1.21.1, neoforge-26.1.2, fabric-1.20.1.
# JAR is the exact production basename already staged inside STAGE.
python3 -B .github/scripts/qshop-release-gate.py describe \
  --project qshop --target "$TARGET" --source-sha "$SOURCE_SHA" --jar "$STAGE/$JAR" \
  > "$STAGE/qshop-release.proposed.json"
sha256sum "$STAGE/qshop-release.proposed.json"
```

Review the exact project, target, filename, embedded version, source, size and JAR hash.
Record the proposed lock SHA-256 independently before verifying it; do not calculate the
expected digest from an untrusted, freshly downloaded lock. On PowerShell use an explicit
UTF-8 file writer for JSON (Windows PowerShell plain redirection can write UTF-16) and use
Get-FileHash -Algorithm SHA256. No build, network, mutations to the input, or upload occurs here:

```bash
python3 -B .github/scripts/qshop-release-gate.py verify \
  --manifest "$STAGE/qshop-release.proposed.json" --expected-manifest-sha256 "$APPROVED_LOCK_SHA" \
  --artifact-dir "$STAGE" --project qshop --target "$TARGET"
```

For an inventory of all four exact local JARs, describe each target in its own lock, then
use the gate's merge subcommand with the four locks and verify the merged lock without
selecting a target. Keep the original four single-target locks for the Actions bundle format.
A bundle stages one selected release; an inventory is not a multi-file upload.

## Produce an original Actions bundle

The non-publishing producer is .github/workflows/check-shared-multiversion.yml. Its opt-in
steps run only on the canonical integration/qshop-multiversion-p1 push, never on a PR,
manual dispatch or release event. Ordinary development validation works with the opt-in unset.
It builds with the correct per-target wrapper, validates the versioned JAR, frozen protocol
and persistence fixtures where applicable, and checks the optional JEI package. After those
checks, the new producer binds the package receipt and build log to the real workflow revision,
target and checked JAR digest. It calls the frozen release gate and origin stage commands before
the official Actions upload. It uploads only a flat bundle containing the exact production JAR,
qshop-release-lock.json and qshop-build-origin.json. Old trial-evidence ZIPs and hand-repacked
ZIPs are not eligible. Package jobs and the aggregate run must all complete successfully.

Only once the approved source/control workflow is deployed, set repository variables:
- QSHOP_PREPARE_WORKFLOW_PATH = .github/workflows/check-shared-multiversion.yml
- QSHOP_PREPARE_WORKFLOW_ID = the actual numeric GitHub Actions workflow ID for that exact file
- QSHOP_PREPARE_BRANCH_FORGE120, QSHOP_PREPARE_BRANCH_NEO121, QSHOP_PREPARE_BRANCH_NEO126,
  QSHOP_PREPARE_BRANCH_FABRIC120 = integration/qshop-multiversion-p1 for the four intended lanes.

These settings have **not** been configured here. Do not set the path/ID without the
branch variables. The original Actions ZIP for each target bears a
qshop-release-qshop-<loader>-<minecraft>-<source-sha>-<run-attempt> name; the job summary
reports the artifact ID, original ZIP SHA-256 and proposed lock SHA-256. Retain the exact
successful run, attempt, source and these independently reviewed hashes. No fallback to the
latest run, URL, filename or rebuilt JAR. Actions artifact retention here is 14 days and repo
access governs who may download it.

## Later manual verification, then separate upload approval

This local workflow replacement does **not** change GitHub's current default branch or its
legacy publisher. **Do not use the legacy workflow or create a GitHub Release to test this.**
The new publisher intentionally skips work on any non-default branch; adopting the reviewed
replacement on the authoritative default is a separate explicit decision. Until that
happens, verify locally, or use only the non-publishing producer when separately deployed.
There is no live prepare-origin receipt from the local test and no live upload exercise.

On the trusted default with the new workflow in place, use Verify (the default) first.
Supply the exact target, source SHA, run ID, run attempt, artifact ID, approved original ZIP
digest and approved exact lock digest. The launcher reads GitHub run provenance and rechecks
the exact ZIP and JAR, then reads the bilingual changelog from that same source SHA.
It does not rebuild or check out an old QShop branch, publish a release, or need a CurseForge token.

A future upload needs separate user authorization for that exact file, exact printed APPROVE CF
line, and required reviewers on the curseforge-publish GitHub environment restricted to the
trusted default branch. Block self-review when available. Set the enabling variable
QSHOP_CURSEFORGE_PUBLISH_ENABLED=yes and the distinct QSHOP_CURSEFORGE_ENV_TOKEN
**only** on that environment, never at repository scope. Verify never refers to that
environment or receives its publishing credential. The protected job repeats exact archive
verification, then submits only the returned exact JAR to the static project 1654563
(with Fabric API declared required for Fabric); it neither rebuilds nor requests another
platform. Check the published file before retrying an ambiguous upload. Tags, release records,
environment settings, or uploads are not changed by this preparation.
