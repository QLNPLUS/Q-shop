#!/usr/bin/env python3
"""P0 release-tag validation. No network clients or publishing commands."""
import argparse
import hashlib
import json
import os
from pathlib import Path
import re
import shutil
import subprocess
import sys
import tomllib
import zipfile

TARGETS = {
    "forge120": ("Forge", "1.20.1", 17),
    "neo121": ("NeoForge", "1.21.1", 21),
    "neo126": ("NeoForge", "26.1.2", 25),
}


def require(condition, message):
    if not condition:
        raise ValueError(message)


def sha(path):
    return hashlib.sha256(path.read_bytes()).hexdigest()


def manifest_at(path):
    data = json.loads(path.read_text(encoding="utf-8"))
    require(data["schemaVersion"] == 1 and data["workflowMode"] == "validation-only", "Wrong baseline schema")
    rows = data["targets"]
    require(len(rows) == 3 and {t["id"] for t in rows} == TARGETS.keys(), "Wrong baseline targets")
    for t in rows:
        require((t["loader"], t["minecraft"], t["jdk"]) == TARGETS[t["id"]], "Wrong loader, MC, or JDK")
        for key in ("sourceSha", "tagObject"):
            require(re.fullmatch(r"[0-9a-f]{40}", t[key]), "Not an immutable SHA: " + key)
        expected_jar = f"qshop-{t['loader'].lower()}-{t['minecraft']}-{data['modVersion']}.jar"
        require(t["jar"] == expected_jar, "Wrong expected artifact name")
    return data


def run(cwd, *args):
    return subprocess.run([str(arg) for arg in args], cwd=cwd, check=True,
                          stdout=subprocess.PIPE, stderr=subprocess.STDOUT, encoding="utf-8",
                          errors="replace").stdout


def jdk_command(name):
    home = os.environ.get("JAVA_HOME")
    if home:
        candidate = Path(home) / "bin" / (name + (".exe" if os.name == "nt" else ""))
        require(candidate.is_file(), f"{name} missing under JAVA_HOME")
        return str(candidate)
    candidate = shutil.which(name)
    require(candidate is not None, f"Missing {name}")
    return candidate


def check_metadata(worktree, target, version):
    wrapper = (worktree / "gradle/wrapper/gradle-wrapper.properties").read_text(encoding="utf-8")
    require(f"gradle-{target['gradle']}-bin.zip" in wrapper, "Wrong Gradle wrapper version")
    plugin, plugin_version = target["buildPlugin"].split(":")
    build_file = (worktree / "build.gradle").read_text(encoding="utf-8")
    require(re.search(r"id\s+['\"]" + re.escape(plugin) + r"['\"]\s+version\s+['\"]" +
                      re.escape(plugin_version) + r"['\"]", build_file), "Wrong build plugin")
    loader_version = target["loaderVersion"]
    forge = target["loader"] == "Forge"
    if forge:
        require(f"net.minecraftforge:forge:{target['minecraft']}-{loader_version}" in build_file,
                "Wrong Forge dependency version")
    else:
        props = (worktree / "gradle.properties").read_text(encoding="utf-8")
        require(f"neo_version={loader_version}" in props.splitlines(), "Wrong NeoForge dependency version")

    jar = worktree / "build/libs" / target["jar"]
    with zipfile.ZipFile(jar) as z:
        require(z.testzip() is None, "Corrupt JAR")
        names = z.namelist()
        require(len(names) == len(set(names)), "Duplicate archive paths")
        config = tomllib.loads(z.read("META-INF/" + ("mods.toml" if forge else "neoforge.mods.toml"))
                              .decode("utf-8-sig"))
        mods = [m for m in config["mods"] if m.get("modId") == "qshop"]
        require(config["modLoader"] == "javafml" and len(mods) == 1, "Wrong mod ID/loader metadata")
        deps = {dep["modId"]: dep for dep in config["dependencies"]["qshop"]}
        for dep_id, expected_range in (
            ("minecraft", target["declaredMinecraftRange"]),
            (target["loader"].lower(), target["declaredLoaderRange"]),
        ):
            dep = deps[dep_id]
            require(dep["versionRange"] == expected_range and dep["side"] == "BOTH" and
                    (dep.get("mandatory") is True or dep.get("type") == "required"),
                    "Wrong declared target requirement: " + dep_id)
        if forge:
            metadata = z.read("META-INF/MANIFEST.MF").decode("utf-8")
            require(mods[0]["version"] == "${file.jarVersion}" and
                    re.search(r"(?m)^Implementation-Version:\s*" + re.escape(version) + r"\s*$", metadata),
                    "Wrong embedded Forge mod version")
        else:
            require(mods[0]["version"] == version, "Wrong embedded NeoForge mod version")
        for klass in ("com/qshop/QShopMod.class", "com/qshop/api/RandomMarketEngine.class",
                      "com/qshop/net/TradePacket.class"):
            data = z.read(klass)
            require(data[:4] == bytes.fromhex("cafebabe") and
                    int.from_bytes(data[6:8], "big") == target["jdk"] + 44,
                    "Wrong classfile version: " + klass)
    return jar


def verify(args, manifest):
    target = next(t for t in manifest["targets"] if t["id"] == args.target)
    root = args.manifest.resolve().parent.parent
    worktree = args.worktree.resolve()
    evidence = args.evidence.resolve()
    actual = run(worktree, "git", "rev-parse", "HEAD").strip()
    require(actual == target["sourceSha"], "Wrong source SHA; baseline validation stopped")
    require(not run(worktree, "git", "status", "--porcelain", "--untracked-files=no").strip(),
            "Baseline source contains tracked edits")
    java, javac = jdk_command("java"), jdk_command("javac")
    java_version = run(worktree, java, "-version")
    require(re.search(r'version\s+"' + str(target["jdk"]) + r'(?:[.+-]|")', java_version), "Wrong JDK")

    build_log = args.build_log.resolve()
    log = build_log.read_text(encoding="utf-8", errors="replace")
    for line in (
        "BUILD SUCCESSFUL",
        f"RandomMarketEngineTest: {target['assertions']['marketEngine']} checks passed",
        f"QShop entry pricing acceptance: {target['assertions']['entryPricing']} checks passed.",
        "QShop entry identity and pricing schema checks passed.",
    ):
        require(line in log, "Missing build evidence: " + line)
    jar = check_metadata(worktree, target, manifest["modVersion"])

    gold = manifest["golden"]
    fixture, runner = root / gold["fixture"], root / gold["source"]
    classes = worktree / "build/classes/java/main"
    require(classes.is_dir(), "Missing tagged build output classes")
    output = evidence / "golden-classes"
    output.mkdir(parents=True, exist_ok=True)
    run(worktree, javac, "--release", 17, "-encoding", "UTF-8", "-cp", classes, "-d", output, runner)
    golden_log = run(worktree, java, "-cp", os.pathsep.join([str(output), str(classes)]),
                     "com.qshop.api.PricingGoldenFixtures", fixture)
    summary = f"PricingGoldenFixtures: {gold['scenarios']} scenarios, {gold['observations']} observations passed"
    require(summary in golden_log, "Golden observations missing")
    (evidence / "golden.log").write_text(golden_log, encoding="utf-8")
    require(run(worktree, "git", "rev-parse", "HEAD").strip() == actual, "Source changed during verification")
    result = {
        "target": target["id"], "releaseTag": target["releaseTag"], "sourceSha": actual,
        "java": java_version.splitlines(), "buildLogSha256": sha(build_log),
        "artifact": {"name": jar.name, "bytes": jar.stat().st_size, "sha256": sha(jar)},
        "historicalArtifactReference": target["publishedArtifactReference"],
        "goldenFixtureSha256": sha(fixture), "goldenRunnerSha256": sha(runner), "golden": summary,
        "scope": "Automated build, package, and pricing fixtures; no game or release activity."
    }
    text = json.dumps(result, ensure_ascii=False, indent=2) + "\n"
    (evidence / "verification.json").write_text(text, encoding="utf-8")
    print(text, end="")


def main():
    parser = argparse.ArgumentParser(description=__doc__)
    parser.add_argument("--manifest", required=True, type=Path)
    sub = parser.add_subparsers(dest="mode", required=True)
    sub.add_parser("matrix")
    check = sub.add_parser("verify")
    check.add_argument("--target", required=True, choices=TARGETS)
    check.add_argument("--worktree", required=True, type=Path)
    check.add_argument("--build-log", required=True, type=Path)
    check.add_argument("--evidence", required=True, type=Path)
    args = parser.parse_args()
    manifest = manifest_at(args.manifest)
    if args.mode == "matrix":
        print(json.dumps({"include": [
            {"target": t["id"], "source_sha": t["sourceSha"], "java": str(t["jdk"]), "jar": t["jar"]}
            for t in manifest["targets"]
        ]}, separators=(",", ":")))
    else:
        verify(args, manifest)


if __name__ == "__main__":
    try:
        main()
    except subprocess.CalledProcessError as exc:
        print(exc.stdout or str(exc), file=sys.stderr)
        sys.exit(exc.returncode or 1)
    except (ValueError, OSError, KeyError, zipfile.BadZipFile) as exc:
        print(str(exc), file=sys.stderr)
        sys.exit(1)
