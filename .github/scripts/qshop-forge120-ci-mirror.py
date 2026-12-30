#!/usr/bin/env python3
"""Prepare a narrow checksum-pinned local Maven input for ordinary Forge 1.20.1 CI.

The historical baseline is never edited. Gradle's ordinary Maven resolver sees
only the listed exact coordinates; its actual cold Forge remapper can also
retrieve the pinned tool classifiers. Other repositories remain intact.
No third-party files are committed or attached to release artifacts.
"""
import argparse
from concurrent.futures import ThreadPoolExecutor
import hashlib
import json
from pathlib import Path, PurePosixPath
import re
import time
import urllib.parse
import urllib.request

ORIGINS = {
    "forge": "https://maven.minecraftforge.net/",
    "central": "https://repo.maven.apache.org/maven2/",
    "mojang": "https://libraries.minecraft.net/",
}
HOSTS = {urllib.parse.urlsplit(url).hostname for url in ORIGINS.values()}
MANIFEST = Path(__file__).resolve().parents[2] / "docs/qshop-forge120-ci-inputs.json"

class OfficialRedirect(urllib.request.HTTPRedirectHandler):
    def redirect_request(self, req, fp, code, msg, headers, newurl):
        parsed = urllib.parse.urlsplit(newurl)
        if parsed.scheme != "https" or parsed.hostname not in HOSTS:
            raise RuntimeError("Unexpected artifact redirect")
        return super().redirect_request(req, fp, code, msg, headers, newurl)

def fetch(entry):
    reasons = []
    order = (entry["source"],) + tuple(o for o in ("central", "forge", "mojang") if o != entry["source"])
    for attempt in range(4):
        for origin in order:
            url = ORIGINS[origin] + entry["path"]
            try:
                opener = urllib.request.build_opener(OfficialRedirect())
                with opener.open(urllib.request.Request(url, headers={
                    "User-Agent": "QShop-Forge-CI/1.0",
                    "Accept": "*/*",
                }), timeout=60) as res:
                    data = res.read(entry["size"] + 1)
                if not valid(data, entry):
                    raise ValueError("Pinned byte identity does not match")
                return data
            except (OSError, ValueError, RuntimeError) as exc:
                reasons.append(f"{origin}: {exc}")
        time.sleep(min(2 ** attempt, 8))
    raise RuntimeError(f"Unable to retrieve exact dependency {entry['path']}: {reasons[-4:]}")

def valid(data, entry):
    return len(data) == entry["size"] and hashlib.sha256(data).hexdigest() == entry["sha256"] and hashlib.sha1(data).hexdigest() == entry["sha1"]

def coordinate(path):
    parts = PurePosixPath(path).parts
    if len(parts) < 4 or not all(re.fullmatch(r"[A-Za-z0-9._+-]+", p) and p not in (".", "..") for p in parts):
        raise ValueError(path)
    group = ".".join(parts[:-3])
    name, version, filename = parts[-3:]
    if not filename.startswith(f"{name}-{version}") or not filename.endswith((".pom", ".module", ".jar", ".zip")):
        raise ValueError(path)
    return group, name, version, filename

def main():
    p = argparse.ArgumentParser(description=__doc__)
    p.add_argument("--repo", required=True, type=Path)
    p.add_argument("--init", required=True, type=Path)
    p.add_argument("--local-gradle-cache", type=Path, help="Reuse only cache files with exact pinned bytes (optional for local verification)")
    p.add_argument("--forge-downloader-cache", type=Path, help="Populate only verified public inputs in a dedicated/ephemeral ForgeGradle maven_downloader directory")
    a = p.parse_args()
    a.repo.mkdir(parents=True, exist_ok=True)
    repo = a.repo.resolve()
    meta = json.loads(MANIFEST.read_text("utf-8"))
    entries = meta["artifacts"]
    assert meta["schema"] == 1 and len(set(x["path"] for x in entries)) == len(entries)
    coords = set()
    for e in entries:
        g, n, v, _ = coordinate(e["path"])
        if e["path"].endswith((".pom", ".module")):
            coords.add((g, n, v))
        assert e["source"] in ORIGINS and 0 < e["size"] <= 64 * 1024 * 1024
        assert re.fullmatch(r"[0-9a-f]{64}", e["sha256"]) and re.fullmatch(r"[0-9a-f]{40}", e["sha1"])
    def obtain(e):
        g, n, v, fn = coordinate(e["path"])
        dest = repo.joinpath(*PurePosixPath(e["path"]).parts)
        dest.parent.mkdir(parents=True, exist_ok=True)
        if dest.exists():
            if not valid(dest.read_bytes(), e):
                raise ValueError(f"Incorrect existing artifact {dest}")
            return
        data = None
        if a.local_gradle_cache:
            for local in (a.local_gradle_cache/g/n/v).glob("*/"+fn):
                b = local.read_bytes()
                if valid(b, e):
                    data = b
                    break
        if data is None:
            data = fetch(e)
        assert valid(data, e)
        tmp = dest.with_name(dest.name + ".tmp")
        tmp.write_bytes(data)
        tmp.replace(dest)
    with ThreadPoolExecutor(max_workers=6) as pool:
        list(pool.map(obtain, entries))
    for e in entries:
        dest = repo/e["path"]
        data = dest.read_bytes()
        assert valid(data, e)
        # ForgeGradle's separate MavenArtifactDownloader uses MD5 sidecars as a
        # cache handshake; these are derived only after the stronger pinned
        # SHA-256/size checks above. This does not replace any security hash.
        md5 = hashlib.md5(data).hexdigest()
        dest.with_name(dest.name + ".md5").write_text(md5, encoding="ascii")
        if a.forge_downloader_cache and dest.suffix in (".jar", ".zip"):
            # ForgeGradle also downloads tools directly, before normal Gradle
            # dependency metadata can necessarily be consulted. Populate only
            # authentic public tool/library bytes; never copy any generated
            # Minecraft client, server, merged, or mapped JAR.
            cache = a.forge_downloader_cache.joinpath(*PurePosixPath(e["path"]).parts)
            cache.parent.mkdir(parents=True, exist_ok=True)
            if cache.exists():
                assert valid(cache.read_bytes(), e), f"Refuse to overwrite different cached artifact {cache}"
            else:
                tmp = cache.with_name(cache.name + ".tmp")
                tmp.write_bytes(data)
                tmp.replace(cache)
            cache.with_name(cache.name + ".md5").write_text(md5, encoding="ascii")
    # A regular, narrowly filtered Maven repository is essential here.
    # ForgeGradle 6's MavenArtifactDownloader temporarily clears/re-adds
    # project repositories for generated-artifact resolution. Exclusive
    # content changes that fallback behavior during a cold MCP remap.
    # Do not register an exclusive repository or fabricate missing POMs.
    lines = [
        "gradle.beforeProject { project ->",
        "    project.repositories.maven {",
        "        name = 'qshopVerifiedForge120Inputs'",
        "        url = project.uri('" + repo.as_uri() + "')",
        "        metadataSources { gradleMetadata(); mavenPom() }",
        "        content {",
    ]
    for g,n,v in sorted(coords):
        lines.append(f"            includeVersion('{g}', '{n}', '{v}')")
    lines.extend(("        }", "    }", "}"))
    a.init.parent.mkdir(parents=True, exist_ok=True)
    a.init.write_text("\n".join(lines)+"\n", encoding="utf-8")
    print(f"Verified {len(entries)} dependency artifacts for {len(coords)} exact versions; no source/dependency version changes")

if __name__ == "__main__":
    main()
