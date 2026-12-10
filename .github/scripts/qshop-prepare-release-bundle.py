#!/usr/bin/env python3
"""Stage a QShop-only archive after the exact integration push package checks; never publish."""
import argparse
import json
import os
from pathlib import Path
import re
from runpy import run_path
import subprocess
import sys
import tempfile


ROOT = Path(__file__).resolve().parents[2]
SHARED = run_path(str(Path(__file__).with_name("verify-qshop-shared.py")))
REPOSITORY = "QLNPLUS/Q-shop"
BRANCH = "integration/qshop-multiversion-p1"
WORKFLOW = ".github/workflows/check-shared-multiversion.yml"
TARGETS = ("forge120", "neo121", "neo126", "fabric120")
inside, require, sha = (SHARED[name] for name in ("inside", "require", "sha"))


def push_context(env, target):
    ref = "refs/heads/" + BRANCH
    require(env.get("GITHUB_REPOSITORY") == REPOSITORY and env.get("GITHUB_EVENT_NAME") == "push"
            and env.get("GITHUB_REF") == ref and env.get("GITHUB_REF_NAME") == BRANCH
            and env.get("GITHUB_WORKFLOW_REF") == f"{REPOSITORY}/{WORKFLOW}@{ref}"
            and env.get("PREPARE_WORKFLOW_PATH") == WORKFLOW, "Not the allowlisted QShop integration push workflow")
    branch_key = "PREPARE_BRANCH_" + target.upper()
    require(env.get(branch_key) == BRANCH, "Prepare branch is not configured for the selected target")
    source = env.get("GITHUB_SHA", "")
    require(re.fullmatch(r"[0-9a-f]{40}", source) and source.strip("0")
            and env.get("GITHUB_WORKFLOW_SHA") == source, "Workflow and artifact must share the exact nonzero source SHA")
    numeric = [env.get(key, "") for key in ("PREPARE_WORKFLOW_ID", "GITHUB_RUN_ID", "GITHUB_RUN_ATTEMPT")]
    require(all(re.fullmatch(r"[1-9][0-9]{0,18}", value) for value in numeric), "Invalid workflow/run/attempt pin")
    return source, *numeric


def checked_jar(root, target, source, receipt_path):
    row = SHARED["active_artifacts"](root)[target]
    receipt = json.loads(receipt_path.read_text(encoding="utf-8"))
    artifact = receipt.get("artifact", {})
    require(receipt.get("distribution") == "disabled" and receipt.get("target") == target
            and receipt.get("checkedCommit") == source and artifact.get("name") == row["jar"]
            and artifact.get("version") == row["version"], "Package verifier receipt does not bind the exact target and source")
    jar = inside(root, Path(row["path"]) / "build/libs" / row["jar"])
    require(type(artifact.get("bytes")) is int and jar.stat().st_size == artifact["bytes"]
            and sha(jar) == artifact.get("sha256"), "JAR differs from the exact tested package")
    require(receipt.get("buildLogSha256") == sha(receipt_path.with_name("build-check.log")),
            "Build log differs from the package verifier receipt")
    return row, jar, artifact


def main(argv=None):
    parser = argparse.ArgumentParser(description=__doc__)
    parser.add_argument("--target", choices=TARGETS, required=True)
    args = parser.parse_args(argv)
    target = args.target
    source, workflow_id, run_id, attempt = push_context(os.environ, target)
    SHARED["confirm_source"](ROOT, source, True)
    receipt_path = inside(ROOT, Path("build/trial-evidence") / target / "verification.json")
    row, jar, artifact = checked_jar(ROOT, target, source, receipt_path)
    load_target = f"{row['loader']}-{row['minecraft']}"
    private_root = Path(os.environ["RUNNER_TEMP"]).resolve(strict=True)
    require(re.fullmatch(r"[-/._A-Za-z0-9]+", str(private_root)), "Nonliteral Actions staging path")
    staging = Path(tempfile.mkdtemp(prefix="qshop-prepare-", dir=private_root))
    lock = staging / "qshop-release-lock.json"
    scripts = Path(__file__).resolve().parent
    proposed = subprocess.check_output([sys.executable, "-B", str(scripts / "qshop-release-gate.py"), "describe",
                                        "--project", "qshop", "--target", load_target,
                                        "--source-sha", source, "--jar", str(jar)])
    proposed_rows = json.loads(proposed)["artifacts"]
    require(len(proposed_rows) == 1 and proposed_rows[0]["sha256"] == artifact["sha256"]
            and proposed_rows[0]["size"] == artifact["bytes"], "Proposed lock differs from checked package receipt")
    with lock.open("xb") as stream:
        stream.write(proposed)
    digest = sha(lock)
    bundle = staging / "bundle"
    subprocess.run([sys.executable, "-B", str(scripts / "qshop-release-origin.py"), "stage",
                    "--manifest", str(lock), "--artifact-dir", str(jar.parent), "--manifest-sha256", digest,
                    "--project", "qshop", "--target", load_target, "--repository", REPOSITORY,
                    "--workflow-id", workflow_id, "--workflow-path", WORKFLOW, "--branch", BRANCH,
                    "--head-sha", source, "--run-id", run_id, "--run-attempt", attempt, "--out", str(bundle)],
                   check=True)
    name = f"qshop-release-qshop-{load_target}-{source}-{attempt}"
    SHARED["confirm_source"](ROOT, source, True)
    with Path(os.environ["GITHUB_OUTPUT"]).open("a", encoding="utf-8", newline="\n") as stream:
        print(f"bundle_dir={bundle}", file=stream)
        print(f"bundle_name={name}", file=stream)
        print(f"manifest_sha256={digest}", file=stream)
    print(f"Staged Actions candidate {name}; proposed manifest SHA-256 {digest}; no release approval.")


if __name__ == "__main__":
    try:
        main()
    except (OSError, ValueError, KeyError, RuntimeError, subprocess.CalledProcessError) as exc:
        print(f"Cannot stage exact QShop release bundle: {exc}", file=sys.stderr)
        sys.exit(1)
