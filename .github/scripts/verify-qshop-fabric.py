#!/usr/bin/env python3
"""Validate the same-commit Fabric build; never publish or launch the game."""
import argparse
import hashlib
import json
import re
from pathlib import Path, PurePosixPath
from runpy import run_path
import subprocess
import sys
import zipfile

SHARED = run_path(str(Path(__file__).with_name("verify-qshop-shared.py")))
require, run, sha, jdk_command = (SHARED["BASELINE"][key]
                                  for key in ("require", "run", "sha", "jdk_command"))
inside, listed_files = (SHARED[key] for key in ("inside", "listed_files"))

MANIFEST_PATH = "docs/qshop-p3-fabric-target.json"
P2_MANIFEST = "docs/qshop-p2-trial-targets.json"
PLATFORM_PATH = "platforms/fabric-1.20.1"
REQUIRED_METADATA = ("fabricloader", "minecraft", "java", "fabric-api")
PINS = {
    "target": "fabric120",
    "path": PLATFORM_PATH,
    "minecraft": "1.20.1",
    "jdk": 17,
    "classMajor": 61,
    "gradle": "8.8",
    "loom": "1.7.4",
    "loader": "0.16.14",
    "api": "0.92.12+1.20.1",
}
FORBIDDEN_OLD_METADATA = frozenset(("META-INF/mods.toml", "META-INF/neoforge.mods.toml"))
PLUGIN_FILE = "kubejs.plugins.txt"
FABRIC_COMPAT = {
    "kubejsPlugin": "com.qshop.kubejs.QShopKubeJSPlugin",
    "suggests": {"ftbquests": "*", "kubejs": "*", "cobbledollars": "1.5.2+1.20.1"},
    "ftbClasses": ["QShopFtb", "QShopMoneyTask", "QShopMoneyReward"],
}
FOREIGN_PACKAGE_PREFIXES = ("net/minecraft/", "net/fabricmc/", "net/minecraftforge/", "net/neoforged/")
JEI_PLUGIN = "com.qshop.compat.jei.QShopJeiPlugin"
JEI_VERSION = "15.20.0.129"
JEI_ASSETS = frozenset((
    "assets/qshop/textures/gui/jei_offer.png",
    "assets/qshop_jei/lang/en_us.json",
    "assets/qshop_jei/lang/zh_cn.json",
))
TEST_CLASSES = (
    "com/qshop/jei/JeiPolicyChecks", "com/qshop/net/jei/JeiCatalogServerAcceptance",
    "com/qshop/shop/JeiJsonChecks",
    "com/qshop/api/RandomMarketEngineTest", "com/qshop/api/PricingGoldenFixtures",
    "com/qshop/net/FabricProtocolFixtures", "com/qshop/net/Protocol6Fixtures",
    "com/qshop/net/Protocol6Target", "com/qshop/trade/FabricServerAcceptance",
    "com/qshop/trade/core/TradePlannerTest", "com/qshop/wallet/FabricWalletPersistenceChecks",
)


def unique_object(pairs):
    result = {}
    for key, value in pairs:
        require(key not in result, f"Duplicate JSON field: {key}")
        result[key] = value
    return result


def json_loads(source):
    return json.loads(source, object_pairs_hook=unique_object)


def inputs(manifest):
    absolute = manifest.absolute()
    root = absolute.parent.parent.resolve()
    expected = inside(root, MANIFEST_PATH)
    require(absolute.resolve() == expected and expected.is_file(), "Use the tracked P3 Fabric manifest")
    require(Path(run(root, "git", "rev-parse", "--show-toplevel").strip()).resolve() == root,
            "Manifest must be in the exact checkout")
    config = json_loads(expected.read_text(encoding="utf-8"))
    require(type(config["schemaVersion"]) is int and config["schemaVersion"] == 2
            and config["mode"] == "local-trial-check-only" and config["distribution"] == "disabled"
            and config["p2Manifest"] == P2_MANIFEST
            and config["activeArtifactManifest"] == SHARED["ACTIVE_ARTIFACT_MANIFEST"],
            "Wrong P3 check-only policy")
    current = SHARED["active_artifacts"](root)[PINS["target"]]
    require((current["path"], current["minecraft"], current["java"], current["channel"]) ==
            (PINS["path"], PINS["minecraft"], str(PINS["jdk"]), "release"), "Wrong active Fabric target")
    require(all(config["build"].get(k) == v for k, v in PINS.items()), "Unexpected Fabric build pins")
    require(all(re.fullmatch(r"[0-9a-f]{64}", config["build"][key])
                for key in ("distributionSha256", "wrapperJarSha256")), "Invalid Gradle SHA-256 pins")
    properties = {
        "minecraft_version": PINS["minecraft"],
        "loader_version": PINS["loader"],
        "fabric_api_version": PINS["api"],
    }
    require(config["lockedGradleProperties"] == properties, "Fabric Gradle property pins disagree")
    meta = config["metadata"]
    entrypoint_keys = {"main", "client"}
    jei = config.get("optionalJei")
    if jei is not None:
        entrypoint_keys.add("jei_mod_plugin")
        require(jei["version"] == JEI_VERSION and frozenset(jei["assets"]) == JEI_ASSETS
                and len(jei["assets"]) == len(JEI_ASSETS)
                and meta["entrypoints"].get("jei_mod_plugin") == JEI_PLUGIN, "Wrong optional JEI contract")
    require(set(meta["depends"]) == set(REQUIRED_METADATA)
            and meta["depends"]["minecraft"] == PINS["minecraft"]
            and meta["depends"]["java"] == ">=17"
            and meta["depends"]["fabricloader"] == ">=0.16.14"
            and meta["depends"]["fabric-api"] == ">=0.92.12"
            and set(meta["entrypoints"]) == entrypoint_keys
            and all(re.fullmatch(r"com\.qshop(?:\.[A-Za-z_][A-Za-z0-9_]*)+", name)
                    for name in meta["entrypoints"].values())
            and len(set(meta["entrypoints"].values())) == len(entrypoint_keys), "Unexpected Fabric metadata contract")
    if "optionalQuestAndScriptProviders" in config:
        require(config["optionalQuestAndScriptProviders"] == FABRIC_COMPAT,
                "Wrong optional Fabric FTB/KubeJS contract")
    tests = config["automatedTests"]
    require(isinstance(tests, list) and len(tests) >= 3
            and all(isinstance(t, str) and t.strip() == t and t for t in tests)
            and len(tests) == len(set(tests)), "Invalid Fabric automated test markers")
    protocol_checks = config["fabricProtocolMinimumChecks"]
    require(type(protocol_checks) is int and protocol_checks >= 83, "Fabric protocol and lifecycle receipt needs at least 83 checks")
    _, shared, _, _ = SHARED["inputs"](inside(root, P2_MANIFEST))
    return root, config, shared, current


def check_toolchain(root, platform, config, current):
    java_version = run(platform, jdk_command("java"), "-version")
    require(re.search(r'version\s+"17(?:[.+-]|")', java_version), "Fabric needs actual Java 17")
    build = config["build"]
    wrapper = inside(root, f"{PLATFORM_PATH}/gradle/wrapper/gradle-wrapper.properties")
    raw = wrapper.read_text(encoding="utf-8").splitlines()
    launcher = inside(root, f"{PLATFORM_PATH}/gradle/wrapper/gradle-wrapper.jar")
    require(launcher.is_file() and sha(launcher) == build["wrapperJarSha256"], "Wrong Gradle 8.8 wrapper JAR")
    require([line.replace(r"\:", ":") for line in raw if line.startswith("distributionUrl=")] ==
            [f"distributionUrl=https://services.gradle.org/distributions/gradle-{build['gradle']}-bin.zip"],
            "Wrong official Gradle wrapper URL")
    require([line for line in raw if line.startswith("distributionSha256Sum=")] ==
            [f"distributionSha256Sum={build['distributionSha256']}"], "Gradle distribution checksum changed")
    properties = inside(root, f"{PLATFORM_PATH}/gradle.properties").read_text(encoding="utf-8").splitlines()
    for key, value in {**config["lockedGradleProperties"], "mod_version": current["version"]}.items():
        require([line for line in properties if line.startswith(key + "=")] == [f"{key}={value}"],
                f"Wrong Fabric toolchain property: {key}")
    gradle = inside(root, f"{PLATFORM_PATH}/build.gradle").read_text(encoding="utf-8")
    require(re.search(r"""(?m)^\s*id\s+['"]fabric-loom['"]\s+version\s+['"]"""
                      + re.escape(build["loom"]) + r"""['"]\s*$""", gradle),
            "Fabric Loom version must be pinned in the target build")
    if config.get("optionalJei") is not None:
        require(re.search(r"(?m)^\s*def jeiVersion = '" + re.escape(JEI_VERSION) + r"'\s*$", gradle)
                and "modCompileOnly " in gradle and "jei-1.20.1-fabric-api" in gradle,
                "Fabric JEI must use the pinned optional build API")
    return java_version.splitlines()


def archive_contract(jar, config, current, assets, shared_classes, jei_assets):
    with zipfile.ZipFile(jar) as bundle:
        entries = bundle.infolist()
        names = set(bundle.namelist())
        require(0 < len(entries) <= 5000 and len(entries) == len(names), "Duplicate or oversized archive listing")
        require(sum(item.file_size for item in entries) < 64 * 1024 * 1024, "Archive inflated size is too large")
        for name in names:
            relative = PurePosixPath(name)
            require(name and not relative.is_absolute() and ".." not in relative.parts and "\\" not in name,
                    f"Unexpected archive path: {name}")
        require(bundle.testzip() is None, "Corrupt Fabric JAR")
        require(not (names & FORBIDDEN_OLD_METADATA)
                and not any(x.startswith(FOREIGN_PACKAGE_PREFIXES) for x in names)
                and not any(x.endswith(".jar") or x.startswith("META-INF/services/dev.latvian.mods.kubejs")
                            for x in names),
                "Fabric must not bundle another loader, dependency, or development code")
        metadata = json_loads(bundle.read("fabric.mod.json").decode("utf-8"))
        pinned = config["metadata"]
        require(type(metadata["schemaVersion"]) is int and metadata["schemaVersion"] == 1 and metadata["id"] == "qshop"
                and metadata["version"] == current["version"] and metadata["environment"] == "*",
                "Wrong Fabric mod id/version/environment")
        description = metadata.get("description")
        require(isinstance(description, str) and description.strip() and
                not re.search(r"\balpha\b", description, re.I), "Fabric release still has Alpha metadata")
        require(metadata["depends"] == pinned["depends"], "Fabric dependency declarations changed")
        compat = config.get("optionalQuestAndScriptProviders")
        ftb_classes = {f"com/qshop/ftb/{name}.class" for name in FABRIC_COMPAT["ftbClasses"]}
        plugin_class = FABRIC_COMPAT["kubejsPlugin"].replace(".", "/") + ".class"
        if compat is None:
            require(not (({PLUGIN_FILE, plugin_class} | ftb_classes) & names)
                    and not (set(FABRIC_COMPAT["suggests"]) & set(metadata.get("suggests", {}))),
                    "Historical Fabric target must not contain the newly added adapters")
        else:
            require(compat == FABRIC_COMPAT and metadata.get("suggests") == compat["suggests"],
                    "FTB/KubeJS must be optional Fabric integrations")
            require(ftb_classes | {PLUGIN_FILE, plugin_class} <= names,
                    "Missing Fabric FTB/KubeJS adapters or plugin discovery file")
            require(bundle.read(PLUGIN_FILE).decode("utf-8").splitlines() == [compat["kubejsPlugin"]],
                    "Unexpected Fabric KubeJS plugin discovery entry")
        require(metadata["entrypoints"] == {k: [v] for k, v in pinned["entrypoints"].items()},
                "Wrong Fabric main/client/optional plugin entrypoints")
        for entry in pinned["entrypoints"].values():
            require(entry.replace(".", "/") + ".class" in names, f"Missing Fabric entrypoint class: {entry}")
        require(shared_classes <= names, f"Missing shared classes: {sorted(shared_classes - names)}")
        client = bundle.read(pinned["entrypoints"]["client"].replace(".", "/") + ".class")
        require(b"net/minecraft/class_310" in client and b"net/minecraft/client/Minecraft" not in client,
                "Fabric client class is not remapped to the pinned 1.20.1 intermediary namespace")
        require(not any(name == typ + ".class" or name.startswith(typ + "$")
                        for typ in TEST_CLASSES for name in names),
                "Fabric artifact contains a test fixture class")
        for asset, source in assets.items():
            require(asset in names and bundle.read(asset) == source.read_bytes(), f"Wrong shared asset: {asset}")
        require(not set(jei_assets) & set(assets), "Fabric JEI shadows a shared path")
        for asset, source in jei_assets.items():
            require(asset in names and bundle.read(asset) == source.read_bytes(), f"Wrong Fabric JEI asset: {asset}")
        require(set(name for name in names if name.startswith("assets/qshop_jei/") and not name.endswith("/"))
                == {name for name in jei_assets if name.startswith("assets/qshop_jei/")},
                "Unexpected Fabric JEI localization overlay")
        if jei_assets:
            for locale in ("en_us", "zh_cn"):
                name = f"assets/qshop_jei/lang/{locale}.json"
                text = json_loads(bundle.read(name).decode("utf-8"))
                require(len(text) == 18 and all(key.startswith("qshop.jei.") and isinstance(value, str) and value
                                               for key, value in text.items()), f"Wrong JEI locale overlay: {locale}")
        for raw in metadata.get("mixins", ()):
            mixin = raw if isinstance(raw, str) else raw["config"]
            require(mixin in names and mixin.endswith(".json"), f"Missing declared mixin configuration: {mixin}")
            json_loads(bundle.read(mixin).decode("utf-8"))

        classes = [name for name in names if name.endswith(".class")]
        for name in classes:
            require(name.startswith("com/qshop/"), f"Unexpected bundled class: {name}")
            with bundle.open(name) as stream:
                class_header = stream.read(8)
            require(len(class_header) == 8 and class_header[:6] == bytes.fromhex("cafebabe0000")
                    and int.from_bytes(class_header[6:8], "big") == PINS["classMajor"],
                    f"Non-Java-17 or preview bytecode: {name}")
        return len(classes)


def build_evidence(log, source_sha, config):
    text = log.read_text(encoding="utf-8")
    require(re.findall(r"(?m)^QSHOP_FABRIC_SOURCE ([0-9a-f]{40})$", text) == [source_sha],
            "Build log is not tied to this single source SHA")
    require(re.search(r"(?m)^BUILD SUCCESSFUL\b", text) is not None, "Fabric build did not succeed")
    require(re.findall(r"(?m)^> Task :remapJar$", text) == ["> Task :remapJar"],
            "No actual Loom remapJar task in the successful run")
    # Stock Minecraft Bootstrap redirects fixture stdout through this exact Log4j prefix.
    receipts = re.sub(r"(?m)^\[[0-9]{2}:[0-9]{2}:[0-9]{2}\] \[main/INFO\]: \[STDOUT\]: ", "", text)
    lines = set(receipts.splitlines())
    for marker in config["automatedTests"]:
        require(marker in lines, f"Fabric build evidence missing: {marker}")
    wire_checks = re.findall(r"(?m)^QSHOP_FABRIC_PROTOCOL PASS target=fabric-1\.20\.1 checks=([1-9][0-9]*)$", receipts)
    require(len(wire_checks) == 1 and int(wire_checks[0]) >= config["fabricProtocolMinimumChecks"],
            "Actual Fabric login/channel/codec fixture did not meet the configured check floor")
    return hashlib.sha256(log.read_bytes()).hexdigest(), int(wire_checks[0])


def verify(root, config, shared, current, args):
    SHARED["confirm_source"](root, args.source_sha, True)
    platform = inside(root, PLATFORM_PATH)
    require(platform.is_dir(), "Fabric target not yet on disk")
    java = check_toolchain(root, platform, config, current)
    log = inside(root, args.build_log.absolute().relative_to(root))
    require(log.is_relative_to(root / "build") and log.is_file(), "Use an ignored build log in build/")
    log_sha, wire_checks = build_evidence(log, args.source_sha, config)

    p2 = shared["shared"]
    assets_root = inside(root, p2["assets"])
    assets = {"assets/qshop/" + f.relative_to(assets_root).as_posix(): f for f in listed_files(assets_root)}
    require(len(assets) == p2["assetCount"], "Changed P2 shared asset count")
    for name in assets:
        require(not inside(root, f"{PLATFORM_PATH}/src/main/resources/{name}").exists(),
                "Fabric shadows shared resource: " + name)
    production = set(SHARED["shared_java"](root, shared, "java", "pureJavaSourceCount"))
    compat = set(SHARED["shared_java"](root, shared, "platformCompatibilityJava", "platformCompatibilitySourceCount"))
    require(not production.intersection(compat), "Two common definitions of one class")
    for name in production | compat:
        require(not inside(root, f"{PLATFORM_PATH}/src/main/java/{name}").exists(),
                "Fabric shadows shared Java type: " + name)
    shared_classes = {src.removesuffix(".java") + ".class" for src in production | compat}

    jar = inside(root, Path(PLATFORM_PATH) / "build/libs" / current["jar"])
    require(jar.is_file() and jar.stat().st_size < 32 * 1024 * 1024, "Missing or unexpected remapped Fabric JAR")
    jei_assets = {
        name: inside(root, f"{PLATFORM_PATH}/src/jei/resources/{name}")
        for name in config.get("optionalJei", {}).get("assets", ())
    }
    count = archive_contract(jar, config, current, assets, shared_classes, jei_assets)
    SHARED["confirm_source"](root, args.source_sha, True)
    evidence = inside(root, args.evidence.absolute().relative_to(root))
    require(evidence.is_relative_to(root / "build") and evidence != root / "build",
            "Write evidence in a subfolder of root build/")
    evidence.mkdir(parents=True, exist_ok=True)
    proof = {
        "checkedCommit": args.source_sha,
        "target": PINS["target"],
        "java": java,
        "distribution": "disabled",
        "artifact": {"name": jar.name, "version": current["version"],
                     "bytes": jar.stat().st_size, "sha256": sha(jar)},
        "buildLogSha256": log_sha,
        "classCount": count,
        "fabricProtocolChecks": wire_checks,
        "sharedAssetsVerified": len(assets),
        "optionalJeiAssetsVerified": len(jei_assets),
        "sharedClassesVerified": len(shared_classes),
        "scope": "Fabric release-candidate build/remapped package and automated markers; no runtime or release claim.",
    }
    detail = json.dumps(proof, indent=2) + "\n"
    proof_path = inside(root, (evidence / "verification.json").relative_to(root))
    proof_path.write_text(detail, encoding="utf-8")
    print(detail, end="")


def main():
    parser = argparse.ArgumentParser(description=__doc__)
    parser.add_argument("--manifest", required=True, type=Path)
    command = parser.add_subparsers(dest="mode", required=True)
    command.add_parser("matrix")
    check = command.add_parser("verify")
    check.add_argument("--source-sha", required=True)
    check.add_argument("--build-log", required=True, type=Path)
    check.add_argument("--evidence", required=True, type=Path)
    args = parser.parse_args()
    root, config, shared, current = inputs(args.manifest)
    if args.mode == "matrix":
        print(json.dumps({"include": [current]}, separators=(",", ":")))
    else:
        verify(root, config, shared, current, args)


if __name__ == "__main__":
    try:
        main()
    except subprocess.CalledProcessError as exc:
        print(exc.stdout or str(exc), file=sys.stderr)
        sys.exit(exc.returncode or 1)
    except (ValueError, OSError, KeyError, TypeError, zipfile.BadZipFile) as exc:
        print(str(exc), file=sys.stderr)
        sys.exit(1)
