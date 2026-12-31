#!/usr/bin/env python3
"""Check the identical JEI contract and the artifacts, never publish them."""
import argparse
from collections import Counter
from hashlib import sha256
import json
from pathlib import Path
import re
from runpy import run_path
import sys
import tomllib
from zipfile import BadZipFile, ZipFile


SHARED = run_path(str(Path(__file__).with_name("verify-qshop-shared.py")))
inside, listed_files, require = (SHARED[n] for n in ("inside", "listed_files", "require"))
ROOT = Path(__file__).resolve().parents[2]
PLATFORMS = {
    "forge120": ("forge-1.20.1", "META-INF/mods.toml", 43, 31),
    "neo121": ("neoforge-1.21.1", "META-INF/neoforge.mods.toml", 45, 31),
    "neo126": ("neoforge-26.1.2", "META-INF/neoforge.mods.toml", 43, None),
    "fabric120": ("fabric-1.20.1", "fabric.mod.json", 46, 34),
}
FABRIC = "platforms/fabric-1.20.1/"
JEI_SHARED_RESOURCES = "common/src/jei/resources"
JEI_LOCAL_RESOURCES = FABRIC + "src/jei/resources"
ATLAS = "assets/qshop/textures/gui/jei_offer.png"
LOCALES = ("en_us", "zh_cn")
ASSETS = frozenset([ATLAS] + [f"assets/qshop_jei/lang/{locale}.json" for locale in LOCALES])
JEI_CLASSES = {
    "com/qshop/compat/jei/QShopJeiPlugin.class",
    "com/qshop/compat/jei/JeiTradeCategory.class",
    "com/qshop/jei/JeiPolicy.class",
    "com/qshop/net/jei/JeiCatalogService.class",
    "com/qshop/net/jei/JeiCatalogText.class",
    "com/qshop/net/jei/StableEntryRef.class",
}
CONTRACT_SOURCES = (
    "src/main/java/com/qshop/jei/JeiPolicy.java",
    "src/main/java/com/qshop/net/jei/JeiCatalogText.java",
    "src/test/java/com/qshop/jei/JeiPolicyChecks.java",
)


def unique_object(pairs):
    result = {}
    for key, value in pairs:
        require(key not in result, "Duplicate JSON key: " + key)
        result[key] = value
    return result


def json_bytes(content):
    return json.loads(content.decode("utf-8"), object_pairs_hook=unique_object)


def lf(content):
    return content.replace(b"\r\n", b"\n")


def assets(root, relative):
    folder = inside(root, relative)
    require(folder.is_dir(), "Missing JEI resource root: " + relative)
    by_name = {p.relative_to(folder).as_posix(): p.read_bytes() for p in listed_files(folder)}
    require(set(by_name) == ASSETS, "Unexpected JEI resource layout: " + relative)
    require(by_name[ATLAS].startswith(b"\x89PNG\r\n\x1a\n"), "Invalid JEI atlas signature")
    languages = []
    for locale in LOCALES:
        lang = json_bytes(by_name[f"assets/qshop_jei/lang/{locale}.json"])
        require(len(lang) >= 18 and all(k.startswith("qshop.jei.") and isinstance(v, str) and v
                                        for k, v in lang.items()), "Invalid JEI translation table: " + locale)
        languages.append(set(lang))
    require(languages[0] == languages[1], "JEI locales have different translation keys")
    return by_name


def normalized_asset(name, data):
    return lf(data) if name.endswith(".json") else data


def check_sources(root):
    # Preserve Fabric's physical inputs while keeping shared Forge-family assets at parity.
    shared = assets(root, JEI_SHARED_RESOURCES)
    fabric = assets(root, JEI_LOCAL_RESOURCES)
    require(all(normalized_asset(k, shared[k]) == normalized_asset(k, fabric[k]) for k in ASSETS),
            "Shared Forge-family JEI resources differ from Fabric")
    # Loader-independent identities come directly from the shared Java source root.
    # A private copy in any adapter would shadow the single contract.
    relative = "src/main/java/com/qshop/net/jei/StableEntryRef.java"
    require(inside(root, "common/" + relative).is_file(), "Missing shared stable entry identity")
    require(not any((root / "platforms").glob("*/" + relative)), "Stable entry identity shadowed")
    for relative in CONTRACT_SOURCES:
        expected = lf(inside(root, FABRIC + relative).read_bytes())
        for target, _meta, _server, _json in PLATFORMS.values():
            require(lf(inside(root, f"platforms/{target}/{relative}").read_bytes()) == expected,
                    f"JEI pure contract drift: {target}/{relative}")
    return shared, fabric


def marker(log, prefix, floor):
    # Native launcher bootstrap may install Minecraft's stdout logger on the main thread.
    envelope = r"(?:\[\d{2}:\d{2}:\d{2}\] \[main/INFO\]: \[STDOUT\]: )?"
    suffix = r" checks" if prefix.endswith("passed: ") else r" checks passed"
    hits = re.findall("^" + envelope + re.escape(prefix) + r"([1-9][0-9]*)" + suffix + r"$", log, re.M)
    require(len(hits) == 1 and int(hits[0]) >= floor, f"Missing or insufficient fixture evidence: {prefix}")
    return int(hits[0])


def archive(path, metadata, contract):
    with ZipFile(path) as bundle:
        counts = Counter(name for name in bundle.namelist() if not name.endswith("/"))
        require(all(count == 1 for count in counts.values()), "Duplicate JAR member: " + path.name)
        require(JEI_CLASSES <= counts.keys(), "Missing native JEI bridge classes: " + path.name)
        require(not any("/" in name and name.startswith(("mezz/jei/", "dev/emi/emi/")) or
                        (name.endswith(".jar") and re.search(r"(^|/)(?:jei|emi)[.\\-]", name, re.I))
                        for name in counts), "Optional recipe runtime vendored in QShop JAR: " + path.name)
        require(not any(name.rsplit("/", 1)[-1].split("$", 1)[0].split(".", 1)[0] in
                        {"JeiPolicyChecks", "JeiCatalogServerAcceptance", "JeiJsonChecks"} for name in counts),
                "JEI test fixture leaked into artifact: " + path.name)
        require({n for n in counts if n.startswith("assets/qshop_jei/")} ==
                {n for n in ASSETS if n.startswith("assets/qshop_jei/")},
                "Unexpected JEI namespace in JAR: " + path.name)
        for name, content in contract.items():
            require(counts[name] == 1 and bundle.read(name) == content, "Wrong packaged JEI asset: " + name)
        for locale in LOCALES:
            base = json_bytes(bundle.read(f"assets/qshop/lang/{locale}.json"))
            require(not any(key.startswith("qshop.jei.") for key in base),
                    "JEI dictionaries collide with shared base locale: " + locale)
        if metadata == "fabric.mod.json":
            config = json_bytes(bundle.read(metadata))
            require("jei" not in config["depends"] and
                    config["entrypoints"]["jei_mod_plugin"] == ["com.qshop.compat.jei.QShopJeiPlugin"],
                    "Fabric JEI is no longer optional or its plugin was changed")
        else:
            config = tomllib.loads(bundle.read(metadata).decode("utf-8"))
            for dep in config.get("dependencies", {}).get("qshop", []):
                if dep.get("modId") == "jei":
                    optional = dep.get("mandatory") is False if metadata == "META-INF/mods.toml" else \
                        dep.get("type") == "optional" or dep.get("mandatory") is False
                    require(optional, f"JEI declared mandatory: {path.name}")


def main(argv=None):
    parser = argparse.ArgumentParser(description=__doc__)
    parser.add_argument("--source-sha", required=True)
    parser.add_argument("--target", choices=tuple(PLATFORMS))
    parser.add_argument("--build-log", type=Path)
    args = parser.parse_args(argv)
    require(bool(args.target) == bool(args.build_log), "--target and --build-log are required together")
    SHARED["confirm_source"](ROOT, args.source_sha, True)
    shared, fabric = check_sources(ROOT)
    if args.target:
        target, metadata, server_floor, json_floor = PLATFORMS[args.target]
        current = SHARED["active_artifacts"](ROOT)[args.target]
        require(current["path"] == f"platforms/{target}", "Active JEI target path differs")
        log_rel = args.build_log.absolute().relative_to(ROOT)
        require(log_rel.parts[:1] == ("build",), "JEI log must live in ignored build/")
        log = inside(ROOT, log_rel).read_text(encoding="utf-8", errors="replace")
        require(re.search(r"^BUILD SUCCESSFUL(?: in .+)?$", log, re.M), "Gradle build did not pass")
        policy = marker(log, "JeiPolicyChecks: ", 1257)
        server = marker(log, "JEI catalog server acceptance passed: ", server_floor)
        if json_floor is not None:
            marker(log, "JeiJsonChecks: ", json_floor)
        path = inside(ROOT, Path(current["path"]) / "build/libs" / current["jar"])
        archive(path, metadata, fabric if args.target == "fabric120" else shared)
        digest = sha256(path.read_bytes()).hexdigest()
        print(f"QSHOP_JEI_PACKAGE PASS target={target} sha={args.source_sha} "
              f"policy={policy} server={server} assets={len(ASSETS)} artifactSha256={digest}")
    else:
        print(f"QSHOP_JEI_PARITY PASS sha={args.source_sha} targets={len(PLATFORMS)} "
              f"contractFiles={len(CONTRACT_SOURCES)} assets={len(ASSETS)}")


if __name__ == "__main__":
    try:
        main()
    except (OSError, ValueError, RuntimeError, KeyError, TypeError, BadZipFile) as error:
        print(f"QShop JEI verification failed: {error}", file=sys.stderr)
        sys.exit(1)
