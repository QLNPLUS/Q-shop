#!/usr/bin/env python3
"""Validate one committed QShop trial tree through its independent platform builds."""
import argparse
from hashlib import sha256
import json
import os
from pathlib import Path
from runpy import run_path
import re
import subprocess
import sys
import tempfile
import zipfile


BASELINE = run_path(str(Path(__file__).with_name("verify-qshop-baseline.py")))
require, run, sha = (BASELINE[n] for n in ("require", "run", "sha"))
P2_PLANNER_TEST = "common/src/test/java/com/qshop/trade/core/TradePlannerTest.java"
P2_PLANNER_CLASS = "com.qshop.trade.core.TradePlannerTest"
P2_CURRENCY_MATH_SOURCE = "com/qshop/trade/core/TradeCurrencyMath.java"
P2_CURRENCY_MATH_TEST = "common/src/test/java/com/qshop/trade/core/TradeCurrencyMathTest.java"
P2_CURRENCY_MATH_CLASS = "com.qshop.trade.core.TradeCurrencyMathTest"
P2_MARKET_RUNTIME_SOURCE = "com/qshop/market/EntryMarketRuntime.java"
P2_MARKET_RUNTIME_TEST = "common/src/test/java/com/qshop/market/EntryMarketRuntimeChecks.java"
P2_MARKET_RUNTIME_CLASS = "com.qshop.market.EntryMarketRuntimeChecks"
P2_NATIVE_INIT = ".github/scripts/qshop-native-persistence.init.gradle"
P2_NATIVE_MARKER = "LegacyPayloadChecks PASS (v2): typed SNBT load/save, and pending V2 bucket replay"
P2_NETWORK_SOURCE = "com/qshop/network/ShopSnapshot.java"
P2_WIRE_BASELINE = "9c767dae57212f36902eb6e37f822fd97463231a"
P2_WIRE_DIR = "common/src/test/fixtures/protocol6"
P2_WIRE_FIELDS = ("trade", "raw-trade", "open", "open-default", "edit", "edit-default")
TARGET_PATHS = {
    "forge120": "platforms/forge-1.20.1",
    "neo121": "platforms/neoforge-1.21.1",
    "neo126": "platforms/neoforge-26.1.2",
}


def linked(path):
    return path.is_symlink() or getattr(path, "is_junction", lambda: False)()


def inside(root, path):
    relative = Path(path)
    require(not relative.anchor and relative.parts and ".." not in relative.parts,
            "Expected a repository-relative path: " + str(path))
    candidate = root
    for part in relative.parts:
        candidate /= part
        require(not linked(candidate), "Linked file or directory is not allowed: " + str(candidate))
    return candidate


ACTIVE_ARTIFACT_MANIFEST = "docs/qshop-active-artifacts.json"


def active_artifacts(root):
    """Build-output expectations for the current source, not frozen production fixtures."""
    def unique_object(pairs):
        result = {}
        for key, value in pairs:
            require(key not in result, "Duplicate active artifact key: " + key)
            result[key] = value
        return result

    config = json.loads(inside(root, ACTIVE_ARTIFACT_MANIFEST).read_text(encoding="utf-8"),
                        object_pairs_hook=unique_object)
    require(set(config) == {"schemaVersion", "distribution", "stableVersion"}
            and type(config["schemaVersion"]) is int and config["schemaVersion"] == 2
            and config["distribution"] == "disabled", "Expected a build-only active artifact manifest")
    stable = config["stableVersion"]
    require(isinstance(stable, str) and
            re.fullmatch(r"(?:0|[1-9][0-9]*)(?:\.(?:0|[1-9][0-9]*)){2}", stable),
            "Invalid stable QShop version")

    targets = {
        "forge120": ("forge", "1.20.1", "17"),
        "neo121": ("neoforge", "1.21.1", "21"),
        "neo126": ("neoforge", "26.1.2", "25"),
        "fabric120": ("fabric", "1.20.1", "17"),
        "fabric121": ("fabric", "1.21.1", "21"),
        "fabric126": ("fabric", "26.1.2", "25"),
    }
    active = {}
    for target, (loader, minecraft, java) in targets.items():
        active[target] = {"target": target, "path": f"platforms/{loader}-{minecraft}",
                          "loader": loader, "minecraft": minecraft, "java": java,
                          "version": stable, "jar": f"qshop-{loader}-{minecraft}-{stable}.jar",
                          "channel": "release"}
    return active


def listed_files(path):
    entries = list(path.rglob("*"))
    require(not any(linked(item) for item in entries), "Shared input contains linked files: " + str(path))
    return [item for item in entries if item.is_file()]


def inputs(path):
    path = path.absolute()
    root = path.parent.parent.resolve()
    path = inside(root, path.relative_to(path.parent.parent))
    require(Path(run(root, "git", "rev-parse", "--show-toplevel").strip()).resolve() == root,
            "Manifest must be inside the exact checked-out repository")
    config = json.loads(path.read_text(encoding="utf-8"))
    require(type(config["schemaVersion"]) is int and config["schemaVersion"] in (1, 2) and
            config["mode"] == "local-trial-check-only" and config["distribution"] == "disabled",
            "Not the local trial check-only manifest")
    require({t["id"]: t["path"] for t in config["targets"]} == TARGET_PATHS and
            len(config["targets"]) == 3, "Unexpected trial matrix paths")
    shared = config["shared"]
    require(shared["pureJavaRelease"] == 17, "Standalone common Java release must be 17")
    for key in ("java", "platformCompatibilityJava", "assets", "pureEngineTest", "goldenRunner", "goldenFixture"):
        inside(root, shared[key])
    if config["schemaVersion"] == 2:
        require(config["trialPhase"] == "P2" and shared["purePlannerTest"] == P2_PLANNER_TEST,
                "Expected the P2 check-only planner contract")
        for source_key, count_key in (("pureJavaSources", "pureJavaSourceCount"),
                                      ("platformCompatibilityJavaSources", "platformCompatibilitySourceCount")):
            expected = shared[source_key]
            require(isinstance(expected, list) and all(isinstance(p, str) for p in expected) and
                    len(expected) == len(set(expected)) == shared[count_key],
                    "Expected one manifest entry per P2 Java source in " + source_key)
        require(inside(root, config["previousValidation"]).is_file(), "Missing previous validation")
        minimum = shared["plannerMinimumChecks"]
        require(type(minimum) is int and minimum > 0, "Invalid P2 planner check floor")
        inside(root, shared["purePlannerTest"])
        currency_math = P2_CURRENCY_MATH_SOURCE in shared["pureJavaSources"]
        require(currency_math == ("pureTradeCurrencyMathTest" in shared),
                "P2 numerical helper and test must be enabled together")
        if currency_math:
            floor = shared["tradeCurrencyMathMinimumChecks"]
            require(shared["pureTradeCurrencyMathTest"] == P2_CURRENCY_MATH_TEST and
                    type(floor) is int and floor > 0, "Invalid P2 trade currency arithmetic check")
            inside(root, shared["pureTradeCurrencyMathTest"])
        market_runtime = P2_MARKET_RUNTIME_SOURCE in shared["pureJavaSources"]
        require(market_runtime == ("pureMarketRuntimeTest" in shared) ==
                ("nativePersistenceInit" in config),
                "P2 shared market state requires both bare and native persistence fixtures")
        if market_runtime:
            floor = shared["marketRuntimeMinimumChecks"]
            require(shared["pureMarketRuntimeTest"] == P2_MARKET_RUNTIME_TEST and
                    config["nativePersistenceInit"] == P2_NATIVE_INIT and
                    type(floor) is int and floor > 0, "Invalid P2 market/lifecycle tests")
            inside(root, shared["pureMarketRuntimeTest"])
            require(inside(root, config["nativePersistenceInit"]).is_file(),
                    "Missing tracked native persistence launcher")
        require((P2_NETWORK_SOURCE in shared["pureJavaSources"]) == ("protocol6" in config),
                "P2 shared network DTOs require frozen protocol-6 checks")
        if "protocol6" in config:
            wire = config["protocol6"]
            hashes = wire["fixtureSha256Normalized"]
            require(wire["baselineSource"] == P2_WIRE_BASELINE and
                    wire["fixtureDirectory"] == P2_WIRE_DIR and
                    type(wire["minimumChecks"]) is int and wire["minimumChecks"] > 0 and
                    set(hashes) == set(TARGET_PATHS) and
                    all(re.fullmatch(r"[0-9a-f]{64}", digest) for digest in hashes.values()),
                    "Malformed frozen protocol-6 manifest")
            inside(root, P2_WIRE_DIR)
    baseline = BASELINE["manifest_at"](inside(root, config["baselineManifest"]))
    by_id = {target["id"]: target for target in baseline["targets"]}
    return root, config, baseline, by_id


def confirm_source(root, expected_sha, require_retired_root):
    require(re.fullmatch(r"[0-9a-f]{40}", expected_sha), "Expected a full 40-character source SHA")
    actual = run(root, "git", "rev-parse", "HEAD").strip()
    require(actual == expected_sha, "Trial checkout SHA does not match the requested common commit")
    require(not run(root, "git", "status", "--porcelain", "--untracked-files=all").strip(),
            "Commit the intended trial sources before claiming same-SHA evidence")
    root_build = root / "build.gradle"
    root_text = root_build.read_text(encoding="utf-8") if root_build.is_file() else ""
    root_loader = re.search(r"(?m)^[ \t]*id[ \t]+['\"]net\.minecraftforge\.gradle['\"]", root_text)
    root_sources = any(p.is_file() or p.is_symlink() for p in (root / "src/main").rglob("*"))
    legacy = root_sources or bool(root_loader)
    if require_retired_root:
        require(not legacy, "Legacy root Forge source/build is still present; P1 cutover is not complete")
        if root_build.is_file():
            settings = (root / "settings.gradle").read_text(encoding="utf-8")
            require("rootProject.name = 'qshop-legacy-root'" in settings and "includeBuild(" not in settings and
                    "layout.projectDirectory.dir('platforms/forge-1.20.1')" in root_text and
                    "tasks.register('forgeCheckBuild', Exec)" in root_text,
                    "Root wrapper is not the verified standalone Forge facade")
    return legacy


def shared_java(root, config, key, count_key):
    common = config["shared"]
    folder = inside(root, common[key])
    files = {path.relative_to(folder).as_posix(): path for path in listed_files(folder)
             if path.suffix == ".java"}
    require(len(files) == common[count_key], "Shared Java layer size differs: " + str(folder))
    if config["schemaVersion"] == 2:
        source_key = "pureJavaSources" if key == "java" else "platformCompatibilityJavaSources"
        expected = set(common[source_key])
        require(set(files) == expected, "P2 Java paths differ in " + key + "; missing " +
                repr(sorted(expected - set(files))) + ", unexpected " + repr(sorted(set(files) - expected)))
    return files


def check_common(root, config, evidence, source_sha):
    common = config["shared"]
    java_files = sorted(shared_java(root, config, "java", "pureJavaSourceCount").values())
    require(not any(p.name == "EntryPricingRule.java" for p in java_files),
            "Platform compatibility facade must stay outside the standalone Java slice")
    engine = inside(root, common["pureEngineTest"])
    tests = [engine]
    if config["schemaVersion"] == 2:
        tests.append(inside(root, common["purePlannerTest"]))
        if "pureTradeCurrencyMathTest" in common:
            tests.append(inside(root, common["pureTradeCurrencyMathTest"]))
        if "pureMarketRuntimeTest" in common:
            tests.append(inside(root, common["pureMarketRuntimeTest"]))
    if "pureRequesterVisibilityTest" in common:
        tests.append(inside(root, common["pureRequesterVisibilityTest"]))
    if "pureEntryGridLayoutTest" in common:
        tests.append(inside(root, common["pureEntryGridLayoutTest"]))
    if "pureTradeResultTest" in common:
        tests.append(inside(root, common["pureTradeResultTest"]))
    evidence.mkdir(parents=True, exist_ok=True)
    classes = Path(tempfile.mkdtemp(prefix="pure-classes-", dir=evidence))
    javac, java = (BASELINE["jdk_command"](tool) for tool in ("javac", "java"))
    require(re.search(r'version\s+"17(?:[.+-]|")', run(root, java, "-version")),
            "Common-only tests must use JDK 17")
    classpath = str(classes)
    if "com/qshop/market/LinkedMarketLedger.java" in common.get("pureJavaSources", []):
        # Use the standalone Gson library without importing a loader or Minecraft.
        from urllib.request import urlopen
        gson = next((Path.home() / ".gradle/caches/modules-2/files-2.1/com.google.code.gson/gson/2.10.1")
                    .glob("*/gson-2.10.1.jar"), None)
        if gson is None:
            gson = classes / "gson-2.10.1.jar"
            with urlopen("https://repo.maven.apache.org/maven2/com/google/code/gson/gson/2.10.1/gson-2.10.1.jar",
                         timeout=30) as response:
                gson.write_bytes(response.read())
        require(sha256(gson.read_bytes()).hexdigest() ==
                "4241c14a7727c34feea6507ec801318a3d4a90f070e4525681079fb94ee4c593", "Unexpected Gson JAR")
        classpath += os.pathsep + str(gson)
        tests.append(inside(root, "common/src/test/java/com/qshop/market/LinkedMarketChecks.java"))
    run(root, javac, "--release", 17, "-encoding", "UTF-8", "-cp", classpath, "-d", classes, *java_files, *tests)
    if any(test.name == "LinkedMarketChecks.java" for test in tests):
        linked_result = run(root, java, "-cp", classpath, "com.qshop.market.LinkedMarketChecks")
        require(re.search(r"LINKED_MARKET_CHECKS_PASS [1-9][0-9]*", linked_result), "Linked market checks failed")
        (evidence / "linked-market.log").write_text(linked_result, encoding="utf-8")
        print(linked_result, end="")
    result = run(root, java, "-cp", classpath, "com.qshop.api.RandomMarketEngineTest")
    require("RandomMarketEngineTest: 170 checks passed" in result,
            "Common pricing engine did not reproduce the P0 checks")
    (evidence / "common-engine.log").write_text(result, encoding="utf-8")
    print(result, end="")
    if config["schemaVersion"] == 2:
        planner = run(root, java, "-cp", classpath, P2_PLANNER_CLASS)
        (evidence / "common-trade-planner.log").write_text(planner, encoding="utf-8")
        marker = re.search(r"(?m)^TradePlannerTest: ([1-9][0-9]*) checks passed$", planner)
        require(marker and int(marker.group(1)) >= common["plannerMinimumChecks"],
                "Standalone Java 17 planner did not meet the P2 contract check floor")
        proof = {
            "checkedCommit": source_sha, "trialPhase": config["trialPhase"], "java": 17,
            "pureSources": len(java_files), "frozenEngineChecks": 170,
            "tradePlannerChecks": int(marker.group(1)), "distribution": "disabled",
            "scope": "Bare-Java tests only; no loader, settlement, network or runtime claim.",
        }
        if "pureTradeCurrencyMathTest" in common:
            math = run(root, java, "-cp", classpath, P2_CURRENCY_MATH_CLASS)
            (evidence / "common-trade-currency-math.log").write_text(math, encoding="utf-8")
            marker = re.search(r"(?m)^TradeCurrencyMathTest: ([1-9][0-9]*) checks passed$", math)
            require(marker and int(marker.group(1)) >= common["tradeCurrencyMathMinimumChecks"],
                    "Standalone Java 17 trade currency arithmetic check floor not met")
            proof["tradeCurrencyMathChecks"] = int(marker.group(1))
            print(math, end="")
        if "pureMarketRuntimeTest" in common:
            market = run(root, java, "-cp", classpath, P2_MARKET_RUNTIME_CLASS)
            (evidence / "common-entry-market-runtime.log").write_text(market, encoding="utf-8")
            marker = re.search(r"(?m)^EntryMarketRuntimeChecks: ([1-9][0-9]*) checks passed$", market)
            require(marker and int(marker.group(1)) >= common["marketRuntimeMinimumChecks"],
                    "Standalone Java 17 market lifecycle check floor not met")
            proof["entryMarketRuntimeChecks"] = int(marker.group(1))
            print(market, end="")
        if "pureRequesterVisibilityTest" in common:
            visibility = run(root, java, "-cp", classpath, "com.qshop.api.RequesterVisibilityChecks")
            (evidence / "common-requester-visibility.log").write_text(visibility, encoding="utf-8")
            marker = re.search(r"(?m)^RequesterVisibilityChecks: ([1-9][0-9]*) checks passed$", visibility)
            require(marker and int(marker.group(1)) >= common["requesterVisibilityMinimumChecks"],
                    "Requester visibility policy checks did not pass")
            proof["requesterVisibilityChecks"] = int(marker.group(1))
            print(visibility, end="")
        if "pureEntryGridLayoutTest" in common:
            grid = run(root, java, "-cp", classpath, "com.qshop.client.layout.EntryGridLayoutChecks")
            (evidence / "common-entry-grid-layout.log").write_text(grid, encoding="utf-8")
            marker = re.search(r"(?m)^EntryGridLayoutChecks: ([1-9][0-9]*) checks passed$", grid)
            require(marker and int(marker.group(1)) >= 35, "Trade grid layout checks did not pass")
            proof["entryGridLayoutChecks"] = int(marker.group(1))
            print(grid, end="")
        if "pureTradeResultTest" in common:
            result = run(root, java, "-cp", classpath, "com.qshop.api.TradeResultChecks")
            require("TradeResultChecks: public contract passed" in result, "TradeResult addon contract failed")
            proof["tradeResultContract"] = "passed"
            print(result, end="")
        (evidence / "verification.json").write_text(json.dumps(proof, indent=2) + "\n", encoding="utf-8")
        print(planner, end="")


def check_protocol6(root, config, target, platform_name, log_text):
    wire = config["protocol6"]
    fixture = inside(root, Path(wire["fixtureDirectory"]) / (platform_name + ".hex"))
    raw = fixture.read_bytes().replace(b"\r\n", b"\n")
    digest = sha256(raw).hexdigest()
    require(digest == wire["fixtureSha256Normalized"][target],
            "Frozen protocol-6 fixture digest changed: " + platform_name)
    lines = raw.decode("ascii").splitlines()
    require(len(lines) == 1 + len(P2_WIRE_FIELDS) and
            lines[0] == f"# QShop protocol-6 baseline {P2_WIRE_BASELINE} target={platform_name}" and
            tuple(line.split("=", 1)[0] for line in lines[1:]) == P2_WIRE_FIELDS and
            all(re.fullmatch(r"[^=]+=(?:[0-9a-f]{2})+", line) for line in lines[1:]),
            "Unexpected frozen protocol-6 fixture body set")
    # Keep the original baseline immutable. The linked codec compares against protocol7.
    if "linkedFixtureSha256Normalized" in wire:
        linked_path = inside(root, Path("common/src/test/fixtures/protocol7") / (platform_name + ".hex"))
        data = linked_path.read_bytes().replace(b"\r\n", b"\n")
        linked_digest = sha256(data).hexdigest()
        require(linked_digest == wire["linkedFixtureSha256Normalized"][target], "Linked fixture changed")
        records = data.decode("ascii").splitlines()
        require(records[0] == "# QShop linked market body with quote token and nonce target=" + platform_name
                and tuple(line.split("=", 1)[0] for line in records[1:]) ==
                ("trade", "linked-trade", *P2_WIRE_FIELDS[1:]), "Wrong linked fixture")
        markers = re.findall(r"(?m)^QSHOP_LINKED_WIRE PASS target=" + re.escape(platform_name)
                             + r" checks=([1-9][0-9]*)\r?$", log_text)
        require(len(markers) == 1 and int(markers[0]) >= 43 and "BASELINE_CAPTURE" not in log_text,
                "Missing linked packet comparison for " + platform_name)
        return {"baselineSource": P2_WIRE_BASELINE, "normalizedFixtureSha256": digest,
                "linkedFixtureSha256": linked_digest, "checks": int(markers[0]),
                "scope": "Protocol 6 baseline integrity and linked protocol 7 codec comparison."}
    marker = re.findall(r"(?m)^QSHOP_PROTOCOL6 PASS target=" + re.escape(platform_name) +
                        r" checks=([1-9][0-9]*)\r?$", log_text)
    require(len(marker) == 1 and int(marker[0]) >= wire["minimumChecks"] and
            "QSHOP_PROTOCOL6 BASELINE_CAPTURE" not in log_text,
            "Need actual frozen protocol-6 comparison, not baseline capture: " + platform_name)
    return {"baselineSource": P2_WIRE_BASELINE, "checks": int(marker[0]),
            "normalizedFixtureSha256": digest, "scope": "Native packet codecs, not a multiplayer handshake."}


def check_target(root, config, baseline, target, row, args, legacy):
    platform = inside(root, row["path"])
    pure = set(shared_java(root, config, "java", "pureJavaSourceCount"))
    compat = set(shared_java(root, config, "platformCompatibilityJava", "platformCompatibilitySourceCount"))
    require(not pure.intersection(compat), "Duplicate shared type across the common source layers")
    owned_classes = pure | compat
    for name in sorted(owned_classes):
        require(not (platform / "src/main/java" / name).exists(),
                "A common type still exists in the active local source set: " + name)

    java, javac = (BASELINE["jdk_command"](tool) for tool in ("java", "javac"))
    java_version = run(platform, java, "-version")
    require(re.search(r'version\s+"' + str(target["jdk"]) + r'(?:[.+-]|")', java_version),
            "Wrong JDK for " + target["id"])
    gold = baseline["golden"]
    expected = f"PricingGoldenFixtures: {gold['scenarios']} scenarios, {gold['observations']} observations passed"
    log = args.build_log.absolute()
    require(log.is_relative_to(root / "build"), "Build log must be in ignored build/")
    log = inside(root, log.relative_to(root))
    log_text = log.read_text(encoding="utf-8", errors="replace")
    for line in ("BUILD SUCCESSFUL",
                 f"RandomMarketEngineTest: {target['assertions']['marketEngine']} checks passed",
                 f"QShop entry pricing acceptance: {target['assertions']['entryPricing']} checks passed.",
                 "QShop entry identity and pricing schema checks passed.", expected):
        require(line in log_text, "Platform build evidence missing: " + line)
    if "nativePersistenceInit" in config:
        require(P2_NATIVE_MARKER in log_text, "Platform native persistence fixture did not pass")
    current = active_artifacts(root)[target["id"]]
    require((row["path"], target["loader"].lower(), target["minecraft"], str(target["jdk"])) ==
            (current["path"], current["loader"], current["minecraft"], current["java"]),
            "Active artifact target differs from the pinned loader or JDK")
    inside(root, Path(row["path"]) / "build/libs" / current["jar"])
    jar = BASELINE["check_metadata"](platform, {**target, "jar": current["jar"]}, current["version"])
    assets = inside(root, config["shared"]["assets"])
    require(assets.relative_to(root).as_posix().endswith("/assets/qshop"), "Unexpected shared assets root")
    overrides = set(row["resourceOverrides"])
    resources = listed_files(assets)
    require(len(resources) == config["shared"]["assetCount"], "Shared QShop asset count differs")
    with zipfile.ZipFile(jar) as bundle:
        for item in resources:
            entry = "assets/qshop/" + item.relative_to(assets).as_posix()
            overlay = inside(root, Path(row["path"]) / "src/main/resources" / entry)
            require(not overlay.exists() or entry in overrides, "Unapproved resource override: " + entry)
            expected_asset = overlay if overlay.exists() else item
            require(bundle.read(entry) == expected_asset.read_bytes(), "Packaged asset mismatch: " + entry)
        for name in sorted(owned_classes):
            require(name.removesuffix(".java") + ".class" in bundle.namelist(),
                    "Common or compatibility class not packaged: " + name)

    runner = inside(root, config["shared"]["goldenRunner"])
    fixture = inside(root, config["shared"]["goldenFixture"])
    for common, old in ((runner, gold["source"]), (fixture, gold["fixture"])):
        require(common.read_bytes().replace(b"\r\n", b"\n") ==
                inside(root, old).read_bytes().replace(b"\r\n", b"\n"),
                "P1 changed the P0 golden runner or observations: " + common.name)
    classes = platform / "build/classes/java/main"
    args.evidence.mkdir(parents=True, exist_ok=True)
    output = Path(tempfile.mkdtemp(prefix="golden-classes-", dir=args.evidence))
    run(platform, javac, "--release", 17, "-encoding", "UTF-8", "-cp", classes, "-d", output, runner)
    golden = run(platform, java, "-cp", os.pathsep.join([str(output), str(classes)]),
                 "com.qshop.api.PricingGoldenFixtures", fixture)
    require(expected in golden, "Shared-layout golden fixture failed")
    proof = {
        "checkedCommit": args.source_sha, "target": target["id"], "path": row["path"], "jdk": target["jdk"],
        "legacyRootForgeStillPresent": legacy,
        "artifact": {"name": jar.name, "version": current["version"],
                     "bytes": jar.stat().st_size, "sha256": sha(jar)},
        "sharedAssetsVerified": len(resources), "sharedClassesVerified": len(owned_classes),
        "buildLogSha256": sha(log), "fixtureSha256": sha(fixture), "golden": expected,
        "distribution": "disabled", "scope": "Same-commit package/build verification; no runtime claim.",
    }
    if config["schemaVersion"] == 2:
        proof["trialPhase"] = config["trialPhase"]
        if "nativePersistenceInit" in config:
            proof["nativePersistenceFixture"] = "Typed SNBT load/save and pending V2 bucket replay; not a live world."
        if "protocol6" in config:
            proof["protocol6"] = check_protocol6(root, config, target["id"], platform.name, log_text)
    (args.evidence.resolve() / "golden.log").write_text(golden, encoding="utf-8")
    text = json.dumps(proof, indent=2) + "\n"
    (args.evidence.resolve() / "verification.json").write_text(text, encoding="utf-8")
    print(text, end="")


def main():
    parser = argparse.ArgumentParser(description=__doc__)
    parser.add_argument("--manifest", required=True, type=Path)
    sub = parser.add_subparsers(dest="mode", required=True)
    sub.add_parser("matrix")
    sub.add_parser("artifacts", help="Print the current four-target build-only artifact contract")
    core = sub.add_parser("common")
    check = sub.add_parser("platform")
    for command in (core, check):
        command.add_argument("--source-sha", required=True)
        command.add_argument("--evidence", type=Path, required=True)
        command.add_argument("--require-retired-root", action="store_true")
    check.add_argument("--target", choices=TARGET_PATHS, required=True)
    check.add_argument("--build-log", type=Path, required=True)
    args = parser.parse_args()
    root, config, baseline, by_id = inputs(args.manifest)
    if args.mode in ("matrix", "artifacts"):
        current = active_artifacts(root)
        for t in config["targets"]:
            item = current[t["id"]]
            pinned = by_id[t["id"]]
            require((t["path"], pinned["loader"].lower(), pinned["minecraft"], str(pinned["jdk"])) ==
                    (item["path"], item["loader"], item["minecraft"], item["java"]),
                    "Active artifact matrix differs from the pinned loader or JDK")
        rows = [current[t["id"]] for t in config["targets"]] if args.mode == "matrix" else list(current.values())
        print(json.dumps({"include": rows}, separators=(",", ":")))
        return
    args.evidence = args.evidence.absolute()
    require(args.evidence.is_relative_to(root / "build"), "Evidence must be written inside ignored build/")
    args.evidence = inside(root, args.evidence.relative_to(root))
    legacy = confirm_source(root, args.source_sha, args.require_retired_root)
    if args.mode == "common":
        check_common(root, config, args.evidence.resolve(), args.source_sha)
    else:
        row = next(t for t in config["targets"] if t["id"] == args.target)
        check_target(root, config, baseline, by_id[args.target], row, args, legacy)
    confirm_source(root, args.source_sha, args.require_retired_root)


if __name__ == "__main__":
    try:
        main()
    except subprocess.CalledProcessError as exc:
        print(exc.stdout or str(exc), file=sys.stderr)
        sys.exit(exc.returncode or 1)
    except (OSError, ValueError, KeyError, zipfile.BadZipFile) as exc:
        print(str(exc), file=sys.stderr)
        sys.exit(1)
