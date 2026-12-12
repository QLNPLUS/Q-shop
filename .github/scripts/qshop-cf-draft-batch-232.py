#!/usr/bin/env python3
"""One exact QShop batch. No rebuild, no GitHub Release publication, no fallback uploads."""
import argparse
from datetime import datetime, timezone
import hashlib
import json
import os
from pathlib import Path
import re
import secrets
import subprocess
import sys
from time import monotonic, sleep
from urllib.error import HTTPError, URLError
from urllib.parse import quote, urlencode, urlsplit
from urllib.request import HTTPRedirectHandler, Request, build_opener

REPO = "QLNPLUS/Q-shop"
REPO_ID = 1337296910
BRANCH = "ops/qshop-2.3.2-curseforge-actions"
ENVIRONMENT = "qshop-cf-2-3-2-owner-review"
OWNER = "QLNPLUS"
OWNER_ID = 92414532
SOURCE = "37251509f8d1befa17817d46166913fb89ed4ef5"
PROJECT = 1654563
VERSION = "2.3.2"
DRAFT_TAG = "qshop-cf-staging-2.3.2"
MANIFEST_SHA = "cec87dc11ad43991ce9ea09a2638618d7931b32a3a4a51b219f540d00af3f9ad"
ATTEMPT = f"qshop-cf-{PROJECT}-{VERSION}-attempt-{MANIFEST_SHA[:16]}"
ROOT = Path(__file__).resolve().parents[2]
GH_BASE = f"https://api.github.com/repos/{REPO}"
CF_PUBLIC = f"https://www.curseforge.com/api/v1/mods/{PROJECT}/files"
CF_AUTHOR = "https://minecraft.curseforge.com"
ASSET_HOSTS = {"release-assets.githubusercontent.com", "objects.githubusercontent.com"}


class Stop(Exception):
    pass


class WebError(Stop):
    def __init__(self, label, status=None):
        self.status = status
        suffix = f" (HTTP {status})" if status is not None else ""
        super().__init__(label + suffix)


class NoRedirect(HTTPRedirectHandler):
    def redirect_request(self, req, fp, code, msg, hdrs, newurl):
        return None


OPENER = build_opener(NoRedirect)


def need(value, reason):
    if not value:
        raise Stop(reason)


def digest(data):
    return hashlib.sha256(data).hexdigest()


def num(value):
    return re.fullmatch(r"[1-9][0-9]{0,19}", str(value)) is not None and type(value) in {int, str}


def unique_pairs(seq):
    obj = {}
    for key, value in seq:
        need(key not in obj, "Duplicate JSON field in trusted response/manifest")
        obj[key] = value
    return obj


def parse(data):
    try:
        return json.loads(data, object_pairs_hook=unique_pairs)
    except (UnicodeError, ValueError):
        raise Stop("Unexpected JSON response from a trusted endpoint") from None


def web(url, label, hosts, headers=None, method="GET", body=None, limit=4 * 1024 * 1024, redirects=()):
    """Never propagate origin credentials across redirects, even between trusted hosts."""
    try:
        u = urlsplit(url)
        safe = (u.scheme == "https" and u.hostname in hosts and u.username is None
                and u.password is None and u.port in (None, 443) and not u.fragment)
    except ValueError:
        safe = False
    need(safe, "Refused unexpected transport host")
    h = {"User-Agent": "QLNPLUS-QShop-Immutable-Release", **(headers or {})}
    req = Request(url, headers=h, method=method, data=body)
    try:
        with OPENER.open(req, timeout=35) as rsp:
            data = rsp.read(limit + 1)
            need(len(data) <= limit, f"{label}: response too large")
            return data
    except HTTPError as e:
        if method == "GET" and e.code in {301, 302, 303, 307, 308} and redirects:
            new = e.headers.get("Location")
            need(bool(new), f"{label}: missing redirect")
            return web(new, label, set(redirects), limit=limit)
        raise WebError(label, e.code) from None
    except (URLError, TimeoutError, OSError, ValueError):
        raise WebError(label + ": transport outcome unknown") from None


def gh(path, accept="application/vnd.github+json", binary=False, limit=2 * 1024 * 1024):
    need(path.startswith("/") and not path.startswith("//"), "Unexpected GitHub path")
    key = os.environ.get("GH_READ_TOKEN", "")
    need(key and "\n" not in key and "\r" not in key, "GitHub Actions read token unavailable")
    data = web(GH_BASE + path, "GitHub API request", {"api.github.com"},
               headers={"Authorization": f"Bearer {key}", "Accept": accept,
                        "X-GitHub-Api-Version": "2022-11-28"},
               limit=limit, redirects=ASSET_HOSTS if binary else ())
    return data if binary else parse(data)


def require_missing_tag(get):
    try:
        get(f"/git/ref/tags/{DRAFT_TAG}")
    except WebError as e:
        need(e.status == 404, "Cannot verify that staging tag was not published/created")
    else:
        raise Stop("Staging tag already exists; refusing to use it")


def load_manifest():
    data = Path(__file__).with_name("qshop-cf-batch-232.json").read_bytes()
    need(digest(data) == MANIFEST_SHA, "Frozen batch manifest digest mismatch")
    m = parse(data)
    need((m["repository"], m["source_sha"], m["project_id"], m["version"])
         == (REPO, SOURCE, PROJECT, VERSION), "Unexpected source or CurseForge project")
    need({r["target"] for r in m["assets"]} == {"forge120", "neo121", "neo126", "fabric120", "fabric121", "fabric126"}
         and len(m["assets"]) == 6, "Expected six fixed targets")
    return m


def valid_bytes(row, data):
    need(type(data) is bytes and data.startswith(b"PK") and len(data) == row["size"]
         and digest(data) == row["sha256"], f"Size or SHA-256 mismatch for {row['filename']}")
    return data


def stage(m, draft_id, get=gh):
    need(num(draft_id), "Enter a numeric draft release ID")
    base = "/releases/" + str(draft_id)
    draft = get(base)
    need(draft.get("url") == GH_BASE + base and str(draft.get("id")) == str(draft_id)
         and draft.get("draft") is True and "published_at" in draft and draft["published_at"] is None
         and draft.get("prerelease") is False and draft.get("tag_name") == DRAFT_TAG
         and draft.get("target_commitish") == SOURCE, "Not this repository's approved unpublished source draft")
    require_missing_tag(get)
    assets = get(base + "/assets?per_page=100")
    need(isinstance(assets, list) and len(assets) == 6, "Draft must contain exactly six assets")
    known = {r["filename"]: r for r in m["assets"]}
    need({a.get("name") for a in assets} == set(known)
         and len({a.get("id") for a in assets}) == 6, "Wrong draft filenames or duplicate asset IDs")
    need(isinstance(draft.get("assets"), list)
         and {(a.get("name"), a.get("id")) for a in draft["assets"]} == {(a.get("name"), a.get("id")) for a in assets},
         "Draft metadata and asset listing do not agree")
    result = {}
    for a in assets:
        row = known[a["name"]]
        aid = a.get("id")
        need(num(aid) and a.get("url") == GH_BASE + f"/releases/assets/{aid}"
             and a.get("state") == "uploaded" and a.get("size") == row["size"]
             and a.get("digest") == "sha256:" + row["sha256"],
             f"GitHub asset is not the approved immutable copy: {row['filename']}")
        data = get(f"/releases/assets/{aid}", accept="application/octet-stream", binary=True, limit=row["size"])
        result[row["filename"]] = valid_bytes(row, data)
    # Retest the draft around the staged bytes; a concurrent publish/edit fails closed.
    d2 = get(base)
    need(d2.get("draft") is True and "published_at" in d2 and d2["published_at"] is None
         and d2.get("tag_name") == DRAFT_TAG and d2.get("target_commitish") == SOURCE
         and {(a.get("id"), a.get("digest")) for a in d2.get("assets", [])} ==
             {(a.get("id"), a.get("digest")) for a in assets}, "Draft changed during verification")
    require_missing_tag(get)
    return result


def protected_environment(get=gh):
    path = "/environments/" + ENVIRONMENT
    e = get(path)
    need(e.get("name") == ENVIRONMENT and num(e.get("id")) and e.get("can_admins_bypass") is False,
         "Use the dedicated owner-review environment, with admin bypass disabled")
    rules = [x for x in (e.get("protection_rules") or []) if x.get("type") == "required_reviewers"]
    need(len(rules) == 1 and rules[0].get("prevent_self_review") is False,
         "Owner-only self-review must be explicitly configured for this dedicated environment")
    reviewers = rules[0].get("reviewers")
    need(type(reviewers) is list and len(reviewers) == 1 and reviewers[0].get("type") == "User"
         and (reviewers[0].get("reviewer") or {}).get("id") == OWNER_ID
         and (reviewers[0].get("reviewer") or {}).get("login") == OWNER,
         "Only the repository owner may review this deployment")
    need(e.get("deployment_branch_policy") == {"protected_branches": False, "custom_branch_policies": True},
         "Protected environment must restrict deployments to the exact ops branch")
    b = get(path + "/deployment-branch-policies?per_page=100")
    rows = b.get("branch_policies") or []
    need(b.get("total_count") == 1 and len(rows) == 1
         and rows[0].get("name") == BRANCH and rows[0].get("type") == "branch",
         "Protected environment branch allowlist does not match this workflow")
    return e["id"]


def owner_review(run_id, env_id, get=gh):
    reviews = get(f"/actions/runs/{run_id}/approvals")
    need(type(reviews) is list and len(reviews) == 1,
         "No unique personal deployment approval; do not retry")
    review = reviews[0]
    user = review.get("user") or {}
    envs = review.get("environments")
    need(review.get("state") == "approved" and user.get("id") == OWNER_ID and user.get("login") == OWNER
         and isinstance(envs, list) and len(envs) == 1
         and envs[0].get("id") == env_id and envs[0].get("name") == ENVIRONMENT,
         "The owner must personally approve in GitHub for this exact protected environment")


def artifact_gate(get=gh, marker=None, run_id=None):
    data = get("/actions/artifacts?" + urlencode({"name": ATTEMPT, "per_page": 100}))
    rows = data.get("artifacts")
    need(isinstance(rows, list) and len(rows) == data.get("total_count")
         and all(a.get("name") == ATTEMPT for a in rows), "Cannot establish complete attempt ledger")
    if marker is None:
        need(not rows, "An attempt marker already exists. Reconcile the author dashboard; do not retry.")
        return
    need(num(marker) and num(run_id) and len(rows) == 1 and str(rows[0].get("id")) == str(marker)
         and rows[0].get("expired") is False and str((rows[0].get("workflow_run") or {}).get("id")) == str(run_id),
         "Cannot verify exclusive ownership of this run's attempt before POST")


def duplicate_check(rows, m):
    keys = {f["filename"].casefold() for f in m["assets"]} | {f["display_name"].casefold() for f in m["assets"]}
    version = re.compile(r"(?<!\d)(?<!\d\.)2\.3\.2(?!\d|\.\d)")
    for row in rows:
        need(row.get("projectId") == PROJECT and num(row.get("id")), "Untrusted CurseForge list row")
        names = row.get("fileName"), row.get("displayName")
        need(all(type(n) is str and n for n in names), "Incomplete CurseForge duplicates evidence")
        need(not any(n.casefold() in keys or version.search(n) for n in names),
             f"Existing QShop 2.3.2 public submission {row['id']}. Reconcile before any upload.")


def public_pages(m, fetch=web):
    all_rows, total = [], None
    for index in range(100):
        query = urlencode({"pageIndex": index, "pageSize": 50, "sort": "dateCreated", "sortDescending": "true"})
        result = parse(fetch(CF_PUBLIC + "?" + query, "CurseForge public list", {"www.curseforge.com"},
                             headers={"Accept": "application/json"}))
        p = result.get("pagination") or {}
        rows = result.get("data")
        count = p.get("totalCount")
        need(type(count) is int and count >= 1 and (total is None or count == total)
             and p.get("index") == index and p.get("pageSize") == 50 and isinstance(rows, list),
             "CurseForge pagination incomplete or changed")
        total = count
        need(len(rows) == min(50, total - len(all_rows)), "Unexpected CurseForge page length")
        duplicate_check(rows, m)
        all_rows += rows
        if len(all_rows) == total:
            need(len({a["id"] for a in all_rows}) == total, "Repeated CurseForge file IDs")
            return total
    raise Stop("CurseForge public listing exceeded safety cap")


def cf_auth():
    key = os.environ.get("CF_UPLOAD_TOKEN", "")
    need(key and "\n" not in key and "\r" not in key, "Existing CurseForge repository upload secret unavailable")
    return {"X-Api-Token": key}


def verify_cf_tags(m, fetch=web, auth=cf_auth):
    rows = parse(fetch(CF_AUTHOR + "/api/game/versions", "CurseForge version registry",
                       {"minecraft.curseforge.com"}, headers=auth()))
    need(isinstance(rows, list), "CurseForge version registry response invalid")
    expected = {t["id"]: t["name"] for r in m["assets"] for t in r["game_tags"]}
    for ident, name in expected.items():
        matches = [r for r in rows if r.get("id") == ident]
        need(len(matches) == 1 and matches[0].get("name") == name,
             f"CurseForge version pin changed: {name} / {ident}")


def multipart(row, data):
    boundary = "qshop-232-" + secrets.token_hex(20)
    meta = {"displayName": row["display_name"], "releaseType": row["release_type"],
            "changelogType": "markdown", "changelog": row["changelog"],
            "gameVersions": [t["id"] for t in row["game_tags"]]}
    if row["required_dependencies"]:
        meta["relations"] = {"projects": [{"slug": slug, "type": "requiredDependency"}
                                          for slug in row["required_dependencies"]]}
    body = (f"--{boundary}\r\nContent-Disposition: form-data; name=\"metadata\"\r\n"
            "Content-Type: application/json; charset=UTF-8\r\n\r\n").encode()
    body += json.dumps(meta, ensure_ascii=False).encode("utf-8") + b"\r\n"
    body += (f"--{boundary}\r\nContent-Disposition: form-data; name=\"file\"; "
             f"filename=\"{row['filename']}\"\r\nContent-Type: application/java-archive\r\n\r\n").encode()
    body += data + f"\r\n--{boundary}--\r\n".encode()
    return body, f"multipart/form-data; boundary={boundary}"


def submit(m, staged, fetch=web, auth=cf_auth):
    host = {"minecraft.curseforge.com"}
    accepted = []
    need(set(staged) == {r["filename"] for r in m["assets"]}, "Wrong frozen batch")
    for row in m["assets"]:
        valid_bytes(row, staged[row["filename"]])
    for row in m["assets"]:
        body, content = multipart(row, staged[row["filename"]])
        try:
            response = parse(fetch(CF_AUTHOR + f"/api/projects/{PROJECT}/upload-file",
                                   "CurseForge upload", host, method="POST", body=body,
                                   headers={**auth(), "Content-Type": content},
                                   limit=128 * 1024))
            need(type(response) is dict and num(response.get("id")), "No accepted file ID returned")
        except (Stop, KeyError, TypeError, AttributeError):
            raise Stop(f"Stopped at {row['filename']}; outcome not verified. "
                       "Do not re-run or delete the attempt marker; reconcile CurseForge first.") from None
        receipt = {"filename": row["filename"], "sha256": row["sha256"], "cf_file_id": response["id"]}
        accepted.append(receipt)
        # No response bodies or credentials in logs. Print each accepted ID immediately.
        print(json.dumps(receipt), flush=True)
    return accepted


def approval_phrase(draft, commit):
    need(isinstance(commit, str) and re.fullmatch(r"[0-9a-f]{40}", commit), "No exact operations workflow SHA")
    # The binding covers all three values without putting the private draft ID in public run logs.
    binding = digest(json.dumps([str(draft), MANIFEST_SHA, commit], separators=(",", ":")).encode("ascii"))
    return f"APPROVE CF {PROJECT} QSHOP {VERSION} {binding}"


def approve(m, draft, supplied, commit):
    need(supplied == approval_phrase(draft, commit), "Approval does not match exact draft, manifest and ops commit")
    end = datetime.fromisoformat(m["batch_expires_at"].replace("Z", "+00:00"))
    need(datetime.now(timezone.utc) < end, "Batch expired; reconcile and approve a new, separately reviewed batch")


def verify_runner_source():
    checked = subprocess.check_output(["git", "rev-parse", "HEAD"], cwd=ROOT).decode().strip()
    need(checked == os.environ.get("GITHUB_SHA"), "Source checkout does not match the workflow SHA")
    cmd = ["git", "diff", "--name-only", SOURCE, "HEAD"]
    files = subprocess.check_output(cmd, cwd=ROOT).decode().splitlines()
    need(set(files) <= {".github/workflows/curseforge-publish.yml",
                        ".github/scripts/qshop-cf-draft-batch-232.py",
                        ".github/scripts/qshop-cf-batch-232.json",
                        ".github/scripts/test-qshop-cf-draft-batch-232.py",
                        "docs/qshop-cf-actions-2.3.2.md"}, "Unexpected source differences from relied-on candidate")


def transfer_name(which, run_id):
    need(which in {"cert", "cipher"} and num(run_id), "Invalid transfer name")
    return f"qshop-232-{which}-{run_id}"


def transfer_row(get, which, run_id, sha, total_bytes):
    name = transfer_name(which, run_id)
    data = get(f"/actions/runs/{run_id}/artifacts?" + urlencode({"name": name, "per_page": 100}))
    rows = data.get("artifacts")
    need(type(rows) is list and data.get("total_count") == len(rows) and len(rows) <= 1,
         "Missing or ambiguous encrypted transfer record")
    if not rows:
        return None
    row = rows[0]
    origin = row.get("workflow_run") or {}
    length = row.get("size_in_bytes")
    need(row.get("name") == name and row.get("expired") is False and num(row.get("id"))
         and str(origin.get("id")) == str(run_id) and origin.get("head_sha") == sha
         and origin.get("head_branch") == BRANCH and origin.get("repository_id") == REPO_ID
         and origin.get("head_repository_id") == REPO_ID and type(length) is int
         and 0 < length <= (64 * 1024 if which == "cert" else total_bytes + 64 * 1024),
         "Encrypted transport artifact is from wrong run, repository, commit or branch")
    return row


def wait_transfer(which, run_id, sha, total_bytes):
    expire = monotonic() + 240
    while monotonic() < expire:
        row = transfer_row(gh, which, run_id, sha, total_bytes)
        if row is not None:
            # Use the Action's exact immutable ID, not a matching name in another run.
            write_output(os.environ["GITHUB_OUTPUT"], f"artifact_id={row['id']}\n")
            return
        sleep(5)
    raise Stop("The matching encrypted transfer did not arrive")


def openssl(args, data=None):
    result = subprocess.run(["openssl", *map(str, args)], input=data, stdin=subprocess.DEVNULL if data is None else None,
                            stdout=subprocess.PIPE, stderr=subprocess.DEVNULL, timeout=45)
    need(result.returncode == 0, "OpenSSL encrypted transport verification failed")
    return result.stdout


def make_cert(private, out):
    os.umask(0o077)
    private.mkdir(mode=0o700, exist_ok=False)
    out.mkdir(mode=0o700, exist_ok=False)
    openssl(["req", "-x509", "-newkey", "rsa:3072", "-sha256", "-noenc",
             "-subj", "/CN=QShop temporary Actions recipient", "-days", "1",
             "-keyout", private / "recipient.key", "-out", out / "partner.pem"])


def seal(bundle, cert, dest):
    need(cert.is_file() and cert.stat().st_size < 8192, "Invalid transport public certificate")
    # Only OpenSSL consumes the data. No plaintext file/artifact, logs, or a shared symmetric secret.
    openssl(["cms", "-encrypt", "-aes-256-gcm", "-binary", "-outform", "DER", "-out", dest,
             "-recip", cert, "-keyopt", "rsa_padding_mode:oaep", "-keyopt", "rsa_oaep_md:sha256"], bundle)


def pack_bytes(m, staged):
    need(set(staged) == {row["filename"] for row in m["assets"]}, "Wrong staged batch contents")
    return b"".join(valid_bytes(row, staged[row["filename"]]) for row in m["assets"])


def split_bytes(m, data):
    result = {}
    length = 0
    for row in m["assets"]:
        end = length + row["size"]
        result[row["filename"]] = valid_bytes(row, data[length:end])
        length = end
    need(length == len(data), "Unexpected extra bytes in encrypted transfer")
    return result


def open_bundle(m, encrypted, private):
    cipher = encrypted / "payload.cms"
    need(cipher.is_file() and 0 < cipher.stat().st_size <= sum(row["size"] for row in m["assets"]) + 64 * 1024,
         "Missing or oversized encrypted transfer")
    data = openssl(["cms", "-decrypt", "-binary", "-inform", "DER", "-in", cipher,
                    "-inkey", private / "recipient.key"])
    return split_bytes(m, data)


def write_output(filename, value):
    with open(filename, "a", encoding="utf-8") as f:
        f.write(value)


def main():
    p = argparse.ArgumentParser(description=__doc__)
    p.add_argument("step", choices=("plan", "review", "make-cert", "wait-cert", "wrap", "wait-cipher",
                                    "begin", "submit"))
    args = p.parse_args()
    need(os.environ.get("GITHUB_ACTIONS") == "true" and os.environ.get("GITHUB_EVENT_NAME") == "workflow_dispatch"
         and os.environ.get("GITHUB_REPOSITORY") == REPO and os.environ.get("GITHUB_REF") == "refs/heads/" + BRANCH,
         "Refused non-approved Actions context")
    need(os.environ.get("GITHUB_REPOSITORY_ID") == str(REPO_ID), "Repository ID mismatch")
    verify_runner_source()
    need(os.environ.get("GITHUB_RUN_ATTEMPT") == "1", "Re-running an attempt is not allowed")
    m = load_manifest()
    # The workflow's local event payload is not echoed in public step environment logs.
    event = parse(Path(os.environ["GITHUB_EVENT_PATH"]).read_bytes())
    inputs = event.get("inputs")
    need(type(inputs) is dict, "Manual workflow inputs missing")
    draft = inputs.get("draft_id", "")
    need(num(draft), "Numeric draft ID is required")
    mode = inputs.get("mode", "")
    need(mode in {"plan", "submit"}, "Unexpected action mode")
    if mode == "submit":
        approve(m, draft, inputs.get("approval", ""), os.environ.get("GITHUB_SHA"))
        need(os.environ.get("GITHUB_ACTOR") == OWNER
             and os.environ.get("GITHUB_TRIGGERING_ACTOR") == OWNER,
             "Only the verified repository owner can queue this owner-review deployment")
        env_id = protected_environment()
    if args.step == "plan":
        stage(m, draft)
        count = public_pages(m)
        proof = f"Verified six exact draft assets; no duplicate among {count} public files.\n\n"
        proof += "Approval (if separately authorizing submit): " + approval_phrase(draft, os.environ.get("GITHUB_SHA")) + "\n\n"
        if mode == "submit":
            proof += "Owner: use Review deployments > Approve and deploy in GitHub. No review comment is required.\n\n"
        proof += "\n".join(f"- `{row['filename']}`: `{row['sha256']}`" for row in m["assets"])
        write_output(os.environ["GITHUB_STEP_SUMMARY"], proof + "\n")
        artifact_gate()
        if mode == "submit":
            write_output(os.environ["GITHUB_OUTPUT"], "ready=yes\n")
        return
    need(mode == "submit", "Plan-only mode cannot create an attempt or post")
    run_id = os.environ.get("GITHUB_RUN_ID", "")
    need(num(run_id), "GitHub run ID missing")
    owner_review(run_id, env_id)
    if args.step == "review":
        return
    temp = Path(os.environ["RUNNER_TEMP"])
    private = temp / "qshop-cf-private"
    cert_in = temp / "qshop-cf-cert-in"
    cipher_in = temp / "qshop-cf-cipher-in"
    if args.step == "make-cert":
        make_cert(private, temp / "qshop-cf-cert-out")
        return
    if args.step in {"wait-cert", "wait-cipher"}:
        which = args.step.removeprefix("wait-")
        wait_transfer(which, run_id, os.environ["GITHUB_SHA"], sum(row["size"] for row in m["assets"]))
        return
    if args.step == "wrap":
        artifact_gate()
        staged = stage(m, draft)
        bundle = pack_bytes(m, staged)
        out = temp / "qshop-cf-cipher-out"
        out.mkdir(exist_ok=False)
        seal(bundle, cert_in / "partner.pem", out / "payload.cms")
        return
    if args.step == "begin":
        artifact_gate()
        open_bundle(m, cipher_in, private)
        public_pages(m)
        marker_dir = Path(os.environ["RUNNER_TEMP"]) / "qshop-cf-attempt"
        marker_dir.mkdir(exist_ok=False)
        (marker_dir / "attempt.json").write_text(json.dumps({"run_id": run_id,
            "manifest_sha256": MANIFEST_SHA, "project": PROJECT, "time": datetime.now(timezone.utc).isoformat()}),
            encoding="utf-8")
        return
    artifact_gate(marker=os.environ.get("ATTEMPT_ARTIFACT_ID"), run_id=run_id)
    staged = open_bundle(m, cipher_in, private)
    public_pages(m)
    verify_cf_tags(m)
    accepted = submit(m, staged)
    need(len(accepted) == 6, "Not all six requests returned accepted IDs")
    write_output(os.environ["GITHUB_STEP_SUMMARY"],
                 "\n".join(f"- {r['filename']}: accepted file {r['cf_file_id']}" for r in accepted)
                 + "\n\nAccepted is not approved or publicly downloadable.\n")


if __name__ == "__main__":
    try:
        main()
    except Stop as e:
        print(f"STOP: {e}", file=sys.stderr)
        raise SystemExit(1)
    except (KeyError, IndexError, ValueError, TypeError, AttributeError, OSError, subprocess.SubprocessError):
        print("STOP: malformed trusted input or local verification failure. Do not retry a submission.",
              file=sys.stderr)
        raise SystemExit(1)
