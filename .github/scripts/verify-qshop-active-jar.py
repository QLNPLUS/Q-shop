#!/usr/bin/env python3
"""Inspect the active build's metadata and optional bridges; never publish."""
import argparse
import hashlib
import json
from pathlib import Path
from runpy import run_path
import tomllib
import zipfile

HERE = Path(__file__).resolve().parent
ROOT = HERE.parent.parent
ACTIVE = run_path(str(HERE / "verify-qshop-shared.py"))["active_artifacts"](ROOT)
KUBEJS_TARGETS = {"forge120", "fabric120", "neo121", "neo126"}
NEO_KUBEJS = {"neo121": "2101.7.2-build.374", "neo126": "26.1.2-8.0.6"}
FABRIC_API = {"fabric120": ">=0.92.12",
              "fabric121": ">=0.116.18+1.21.1", "fabric126": ">=0.155.3+26.1.2"}
FABRIC_LOADER = {"fabric120": ">=0.16.14", "fabric121": ">=0.20.1", "fabric126": ">=0.20.1"}
PLUGIN = "com.qshop.kubejs.QShopKubeJSPlugin"


def require(condition, message):
    if not condition:
        raise ValueError(message)


def verify(target):
    row = ACTIVE[target]
    jar = ROOT / row["path"] / "build" / "libs" / row["jar"]
    supported = target in KUBEJS_TARGETS
    with zipfile.ZipFile(jar) as z:
        files = z.namelist()
        names = set(files)
        require(len(files) == len(names), "Duplicate JAR entries")
        version = row["version"]
        main = z.read("com/qshop/QShopMod.class")
        major = int.from_bytes(main[6:8], "big")
        require(main[:4] == bytes.fromhex("cafebabe") and major == int(row["java"]) + 44,
                "Wrong QShop Java bytecode")
        require((PLUGIN.replace(".", "/") + ".class" in names) == supported, "KubeJS plugin class mismatch")
        require(("kubejs.plugins.txt" in names) == supported, "KubeJS discovery marker mismatch")
        if supported:
            require(z.read("kubejs.plugins.txt").decode().splitlines() == [PLUGIN],
                    "Unexpected KubeJS discovery entry")

        if row["loader"] == "fabric":
            metadata = json.loads(z.read("fabric.mod.json"))
            require(metadata["id"] == "qshop" and metadata["version"] == version,
                    "Fabric QShop version mismatch")
            need = metadata["depends"]
            require(need == {"minecraft": row["minecraft"], "java": ">=" + row["java"],
                             "fabric-api": FABRIC_API[target], "fabricloader": FABRIC_LOADER[target]},
                    "Fabric mandatory dependency mismatch")
            require(("kubejs" in metadata.get("suggests", {})) == supported, "KubeJS suggestion mismatch")
        else:
            forge = row["loader"] == "forge"
            modinfo = "META-INF/" + ("mods.toml" if forge else "neoforge.mods.toml")
            metadata = tomllib.loads(z.read(modinfo).decode("utf-8"))
            namespace = next(m for m in metadata["mods"] if m["modId"] == "qshop")
            if forge:
                attrs = dict(l.split(": ", 1) for l in z.read("META-INF/MANIFEST.MF").decode().splitlines()
                             if ": " in l)
                require(namespace["version"] == "${file.jarVersion}" and attrs.get("Implementation-Version") == version,
                        "Forge version mismatch")
            else:
                require(namespace["version"] == version, "NeoForge version mismatch")
            relations = {x["modId"]: x for x in metadata["dependencies"]["qshop"]}
            for optional in ("kubejs", "ftbquests"):
                dep = relations[optional]
                require(dep.get("mandatory") is False if forge else dep.get("type") == "optional",
                        "Unexpected required " + optional)
            if not forge:
                require(relations["kubejs"]["versionRange"] == f"[{NEO_KUBEJS[target]},)",
                        "NeoForge KubeJS compiled-against adapter version changed")

        require("com/qshop/ftb/QShopFtb.class" in names, "Missing packaged FTB Quests bridge")
        require("com/qshop/compat/jei/QShopJeiPlugin.class" in names, "Missing packaged JEI bridge")
        require(not any(n.startswith(("dev/latvian/mods/", "dev/ftb/mods/", "mezz/jei/")) for n in names),
                "Optional integrations must not bundle upstream libraries")
    return {"target": target, "version": version, "java_class_major": major, "jar": jar.name,
            "sha256": hashlib.sha256(jar.read_bytes()).hexdigest(), "size_bytes": jar.stat().st_size,
            "kubejs": "optional" if supported else "not integrated", "ftbquests": "optional", "jei": "optional"}


if __name__ == "__main__":
    parser = argparse.ArgumentParser(description=__doc__)
    parser.add_argument("--target", choices=ACTIVE, required=True)
    print(json.dumps(verify(parser.parse_args().target), indent=2))
