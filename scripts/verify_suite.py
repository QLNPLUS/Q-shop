"""Validate and bundle matching local builds. Requires Python 3.11 or newer."""
import argparse
import csv
import hashlib
import io
import json
from pathlib import Path
import tomllib
from zipfile import ZipFile, ZIP_DEFLATED

VERSIONS = ("26.4.1", "1.21.11", "1.21.10", "1.21.8", "1.21.5", "1.21.4")
LOADERS = ("fabric", "neoforge")
MODULES = {
    "qshop": ("QShop", "QShopMod", "client/ShopScreen", "api/QShopAddonApi"),
    "qshop_requester": ("QShop-Requester", "requester/RequesterMod",
                        "requester/RequesterBlockEntity", "requester/client/RequesterScreen"),
    "qshop_sellbox": ("QShop-SellBox", "sellbox/SellBoxMod",
                      "sellbox/SellBoxBlockEntity", "sellbox/SellBoxScreen"),
}


def require(condition, reason):
    if not condition:
        raise ValueError(reason)


def verify(path, mod, loader, game, version):
    with ZipFile(path) as jar:
        names = set(jar.namelist())
        require(len(names) == len(jar.infolist()) and jar.testzip() is None, "Bad archive")
        require(not any(n.endswith(".jar") or n.startswith(("mezz/jei/", "snownee/jade/",
                "net/minecraft/", "dev/latvian/", "dev/ftb/")) for n in names), "Bundled dependency")
        for name in names:
            if name.endswith(".json"):
                json.loads(jar.read(name))
        if mod != "qshop":
            block = {"qshop_requester": "requester", "qshop_sellbox": "sell_box"}[mod]
            for directory in ("assets/{}/items", "assets/{}/models/block", "assets/{}/blockstates",
                              "data/{}/recipe", "data/{}/loot_table/blocks"):
                resource = f"{directory.format(mod)}/{block}.json"
                require(resource in names, f"Missing {resource}")
        for entry in MODULES[mod][1:]:
            require(f"com/qshop/{entry}.class" in names, f"Missing {entry}")
        fabric = loader == "fabric"
        require(("fabric.mod.json" in names) == fabric and
                ("META-INF/neoforge.mods.toml" in names) != fabric, "Loader mismatch")
        if fabric:
            meta = json.loads(jar.read("fabric.mod.json"))
            require(meta["id"] == mod and meta["version"] == version, "Wrong Fabric mod")
            deps = meta["depends"]
            require(deps["minecraft"] == game and "fabric-api" in deps, "Wrong Fabric target")
            for entries in meta["entrypoints"].values():
                for entry in entries:
                    require(entry.replace(".", "/") + ".class" in names, f"Missing {entry}")
            require(meta["accessWidener"] in names, "Missing access widener")
        else:
            meta = tomllib.loads(jar.read("META-INF/neoforge.mods.toml").decode())
            info, = meta["mods"]
            require(info["modId"] == mod and info["version"] == version, "Wrong NeoForge mod")
            deps = {item["modId"]: item["versionRange"] for item in meta["dependencies"][mod]
                    if item["type"] == "required"}
            require(deps["minecraft"] == f"[{game}]" and "neoforge" in deps, "Wrong NeoForge target")
        if mod != "qshop":
            require("qshop" in deps, "Missing QShop dependency")
        classes = {n for n in names if n.endswith(".class")}
        expected = 69 if game.startswith("26.") else 65
        for entry in classes:
            header = jar.read(entry)[:8]
            require(header[:4] == bytes.fromhex("cafebabe") and
                    int.from_bytes(header[6:], "big") == expected, f"Wrong bytecode in {entry}")
        return classes


def bundle(root, output, loader, game):
    target = f"{loader}-{game}"
    rows, classes, archives = [], set(), {}
    for mod, (repo, *_) in MODULES.items():
        project = root / repo / "platforms" / target
        props = dict(line.split("=", 1) for line in (project / "gradle.properties").read_text(
            encoding="utf-8").splitlines() if "=" in line and not line.startswith("#"))
        version = props["mod_version"]
        path = project / "build/libs" / f"{mod.replace('_', '-')}-{target}-{version}.jar"
        try:
            found = verify(path, mod, loader, game, version)
            require(not classes.intersection(found), "Duplicate classes across modules")
        except Exception as error:
            raise ValueError(f"{path}: {error}") from error
        classes.update(found)
        archives[path.name] = path.read_bytes()
        rows.append([game, loader, mod, version, path.name, hashlib.sha256(archives[path.name]).hexdigest()])
    checksums = "".join(f"{row[-1]}  {row[-2]}\n" for row in rows)
    dest = output / target
    dest.mkdir(parents=True, exist_ok=True)
    for name, data in archives.items():
        (dest / name).write_bytes(data)
    (dest / "SHA256.txt").write_text(checksums, encoding="utf-8")
    package = output / f"QShop-suite-{target}.zip"
    with ZipFile(package, "w", ZIP_DEFLATED) as bundle_zip:
        for name, data in archives.items():
            bundle_zip.writestr(name, data)
    with ZipFile(package) as check:
        require(set(check.namelist()) == set(archives) and check.testzip() is None, "Bundle mismatch")
    print(f"{target}: {len(classes)} unique classes")
    return rows


if __name__ == "__main__":
    parser = argparse.ArgumentParser(description=__doc__)
    parser.add_argument("output", type=Path)
    parser.add_argument("--workspace", type=Path, default=Path(__file__).resolve().parents[2])
    parser.add_argument("--game", choices=VERSIONS)
    parser.add_argument("--loader", choices=LOADERS)
    args = parser.parse_args()
    report = io.StringIO()
    writer = csv.writer(report)
    writer.writerow(["minecraft", "loader", "mod", "version", "filename", "sha256"])
    for game in (args.game,) if args.game else VERSIONS:
        for loader in (args.loader,) if args.loader else LOADERS:
            writer.writerows(bundle(args.workspace, args.output, loader, game))
    name = "-".join(filter(None, ["manifest", args.loader, args.game]))
    (args.output / (name + ".csv")).write_bytes(report.getvalue().encode())

    if not args.loader and not args.game:
        with ZipFile(args.output / "QShop-suite-all.zip", "w", ZIP_DEFLATED) as combined:
            combined.write(args.output / "manifest.csv", "manifest.csv")
            for game in VERSIONS:
                for loader in LOADERS:
                    target = f"{loader}-{game}"
                    with ZipFile(args.output / f"QShop-suite-{target}.zip") as package:
                        for filename in package.namelist():
                            combined.writestr(f"{target}/{filename}", package.read(filename))
                    combined.write(args.output / target / "SHA256.txt", f"{target}/SHA256.txt")
