#!/usr/bin/env python3
"""Local only: actual frozen JAR bytes, in-memory remote response fixtures, zero writes to APIs."""
from contextlib import redirect_stdout
import copy
import io
import json
from pathlib import Path
from runpy import run_path
import sys
import unittest
from urllib.error import HTTPError

P = Path(__file__).absolute()
M = run_path(str(P.with_name("qshop-cf-draft-batch-232.py")))
META = M["load_manifest"]()
LIB_ROOT = Path(sys.argv.pop(1)).resolve()
JARS = {row["filename"]: (LIB_ROOT / row["filename"].removeprefix("qshop-").removesuffix("-2.3.2.jar")
                         / "build" / "libs" / row["filename"]).read_bytes() for row in META["assets"]}
DRAFT = "717"
URL = f"/releases/{DRAFT}"
NAMES = list(JARS)
REPO = M["GH_BASE"]
ATTEMPT = M["ATTEMPT"]
STOP = M["Stop"]


class MockDraft:
    def __init__(self):
        self.rows = [{"name": r["filename"], "id": i, "url": REPO + f"/releases/assets/{i}",
                      "state": "uploaded", "digest": "sha256:" + r["sha256"], "size": r["size"]}
                     for i, r in enumerate(META["assets"], start=100)]
        self.data = {"id": int(DRAFT), "url": REPO + URL, "draft": True, "published_at": None,
                     "prerelease": False, "tag_name": M["DRAFT_TAG"], "target_commitish": M["SOURCE"],
                     "assets": self.rows}
        self.bytes = dict(JARS)
        self.tag_exists = False

    def __call__(self, path, **opts):
        if path == URL:
            return copy.deepcopy(self.data)
        if path == URL + "/assets?per_page=100":
            return copy.deepcopy(self.rows)
        if path == "/git/ref/tags/" + M["DRAFT_TAG"]:
            if self.tag_exists:
                return {"ref": "exists"}
            raise M["WebError"]("Mock exact ref absent", 404)
        if path.startswith("/releases/assets/"):
            assert opts["binary"] is True and opts["accept"] == "application/octet-stream"
            return self.bytes[NAMES[int(path.rpartition("/")[2]) - 100]]
        self.fail(path)


class Batch(unittest.TestCase):
    def test_plan_six_actual_bytes(self):
        self.assertEqual(M["stage"](META, DRAFT, MockDraft()), JARS)
        self.assertEqual(M["public_pages"](META, lambda *a, **k: json.dumps(
            {"pagination": {"index": 0, "pageSize": 50, "totalCount": 1},
             "data": [{"id": 30, "projectId": 1654563, "fileName": "legacy-2.3.1.jar", "displayName": "prior"}]}
        ).encode()), 1)

    def test_bad_draft_scope(self):
        for key, value in [("draft", False), ("prerelease", True), ("published_at", "not null"),
                           ("url", "https://evil.example/releases/717"), ("target_commitish", "master")]:
            mock = MockDraft()
            mock.data[key] = value
            with self.subTest(key=key), self.assertRaises(STOP):
                M["stage"](META, DRAFT, mock)

    def test_tag_exists(self):
        mock = MockDraft()
        mock.tag_exists = True
        with self.assertRaises(STOP):
            M["stage"](META, DRAFT, mock)

    def test_asset_digest_wrong(self):
        mock = MockDraft()
        mock.rows[0]["digest"] = "sha256:" + "b" * 64
        with self.assertRaisesRegex(STOP, "not the approved"):
            M["stage"](META, DRAFT, mock)

    def test_asset_bad_url_and_extra(self):
        mock = MockDraft()
        mock.rows[0]["url"] = "https://evil.example/asset"
        with self.assertRaises(STOP):
            M["stage"](META, DRAFT, mock)
        mock = MockDraft()
        mock.rows += [dict(mock.rows[0], id=999, name="rogue.jar")]
        with self.assertRaisesRegex(STOP, "exactly six"):
            M["stage"](META, DRAFT, mock)

    def test_asset_byte_tampered(self):
        mock = MockDraft()
        old = mock.bytes[NAMES[0]]
        mock.bytes[NAMES[0]] = old[:-1] + bytes([old[-1] ^ 1])
        with self.assertRaisesRegex(STOP, "SHA-256 mismatch"):
            M["stage"](META, DRAFT, mock)

    def test_scope_of_approval(self):
        a, b = "a" * 40, "b" * 40
        phrase = M["approval_phrase"](DRAFT, a)
        with self.assertRaisesRegex(STOP, "does not match"):
            M["approve"](META, DRAFT, phrase, b)

    def test_duplicate_custom_name_blocks(self):
        for version, exists in [("qshop-custom-2.3.2.jar", True), ("qshop-custom-2.3.20.jar", False),
                                ("before-2.3.1.jar", False), (NAMES[0], True)]:
            rows = [{"id": 902, "projectId": 1654563, "fileName": version, "displayName": "alt"}]
            if exists:
                with self.assertRaises(STOP):
                    M["duplicate_check"](rows, META)
            else:
                M["duplicate_check"](rows, META)

    def test_incomplete_public_pagination(self):
        with self.assertRaises(STOP):
            M["public_pages"](META, lambda *a, **k: json.dumps(
                {"pagination": {"index": 0, "pageSize": 50, "totalCount": 15}, "data": []}).encode())

    def test_attempt_empty_wrong_and_own(self):
        M["artifact_gate"](lambda path: {"total_count": 0, "artifacts": []})
        raw = {"total_count": 1, "artifacts": [{"name": ATTEMPT, "id": 71, "expired": False,
                                               "workflow_run": {"id": 875}}]}
        with self.assertRaisesRegex(STOP, "already exists"):
            M["artifact_gate"](lambda path: raw)
        with self.assertRaisesRegex(STOP, "exclusive ownership"):
            M["artifact_gate"](lambda path: raw, marker="72", run_id="875")
        M["artifact_gate"](lambda path: raw, marker="71", run_id="875")

    def test_protected_environment(self):
        data = {"name": M["ENVIRONMENT"], "id": 999, "can_admins_bypass": False,
                "protection_rules": [{"type": "required_reviewers", "prevent_self_review": False,
                    "reviewers": [{"type": "User", "reviewer": {"login": M["OWNER"], "id": M["OWNER_ID"]}}]}],
                "deployment_branch_policy": {"custom_branch_policies": True, "protected_branches": False}}
        b = {"total_count": 1, "branch_policies": [{"name": M["BRANCH"], "type": "branch"}]}
        get = lambda path: b if "deployment-branch-policies" in path else data
        self.assertEqual(M["protected_environment"](get), 999)
        data["protection_rules"][0]["prevent_self_review"] = True
        with self.assertRaisesRegex(STOP, "Owner-only self-review"):
            M["protected_environment"](get)
        data["protection_rules"][0]["prevent_self_review"] = False
        data["can_admins_bypass"] = True
        with self.assertRaisesRegex(STOP, "admin bypass"):
            M["protected_environment"](get)
        data["can_admins_bypass"] = False
        data["protection_rules"][0]["reviewers"][0]["reviewer"]["id"] = 3
        with self.assertRaisesRegex(STOP, "Only the repository owner"):
            M["protected_environment"](get)

    def test_owner_approval_and_comment(self):
        row = {"state": "approved", "comment": M["REVIEW_COMMENT"],
               "user": {"login": M["OWNER"], "id": M["OWNER_ID"]},
               "environments": [{"id": 999, "name": M["ENVIRONMENT"]}]}
        M["owner_review"]("882", 999, lambda path: [row])
        for changed in [{}, {"state": "rejected"}, {"comment": ""},
                        {"user": {"login": M["OWNER"], "id": 3}},
                        {"environments": [{"id": 998, "name": M["ENVIRONMENT"]}]}]:
            with self.subTest(changed=changed), self.assertRaises(STOP):
                M["owner_review"]("882", 999, lambda path: [dict(row, **changed)] if changed else [])

    def test_verified_live_tag_shape(self):
        rows = {tag["id"]: tag for row in META["assets"] for tag in row["game_tags"]}
        check = lambda *a, **k: json.dumps(list(rows.values())).encode()
        M["verify_cf_tags"](META, fetch=check, auth=lambda: {})
        rows[7499] = {"id": 7499, "name": "Unverified"}
        with self.assertRaisesRegex(STOP, "version pin changed"):
            M["verify_cf_tags"](META, fetch=check, auth=lambda: {})

    def test_six_success_mock_http(self):
        sent = []
        def post(url, kind, hosts, **req):
            self.assertEqual(url, "https://minecraft.curseforge.com/api/projects/1654563/upload-file")
            self.assertEqual(hosts, {"minecraft.curseforge.com"})
            self.assertEqual(req["method"], "POST")
            row = META["assets"][len(sent)]
            self.assertIn(JARS[row["filename"]], req["body"])
            self.assertIn(b'"releaseType": "release"', req["body"])
            self.assertEqual(b'"requiredDependency"' in req["body"], row["target"].startswith("fabric"))
            sent.append(row["filename"])
            return json.dumps({"id": 4000 + len(sent)}).encode()
        with redirect_stdout(io.StringIO()):
            accepted = M["submit"](META, JARS, fetch=post, auth=lambda: {})
        self.assertEqual(len(sent), 6)
        self.assertEqual([r["filename"] for r in accepted], sent)

    def test_ambiguous_response_never_retries_or_continues(self):
        seen = []
        def post(*args, **req):
            seen.append(req["body"])
            if len(seen) == 1:
                return b'{"id": 4001}'
            raise M["WebError"]("mock timeout")
        with redirect_stdout(io.StringIO()) as msgs, self.assertRaisesRegex(STOP, "Do not re-run"):
            M["submit"](META, JARS, fetch=post, auth=lambda: {})
        self.assertEqual(len(seen), 2)
        self.assertIn("4001", msgs.getvalue())

    def test_redirect_does_not_forward_auth_or_follow_unknown_host(self):
        module_globals = M["web"].__globals__
        original = module_globals["OPENER"]
        seen = []
        class Response:
            def __enter__(self):return self
            def __exit__(self,*a):return False
            def read(self,n):return b"success"
        class Fake:
            target = "https://release-assets.githubusercontent.com/abc"
            def open(self,req,timeout):
                seen.append(req)
                if req.host == "api.github.com":
                    raise HTTPError(req.full_url, 302, "", {"Location": self.target}, None)
                return Response()
        fake = Fake()
        module_globals["OPENER"] = fake
        try:
            self.assertEqual(M["web"]("https://api.github.com/example", "asset", {"api.github.com"},
                headers={"Authorization": "mock-only"}, redirects=M["ASSET_HOSTS"]), b"success")
            self.assertNotIn("Authorization", seen[1].headers)
            fake.target = "https://unexpected.example/asset"
            with self.assertRaisesRegex(STOP, "unexpected transport host"):
                M["web"]("https://api.github.com/example", "asset", {"api.github.com"},
                    headers={"Authorization": "mock-only"}, redirects=M["ASSET_HOSTS"])
            self.assertEqual(len(seen), 3)
        finally:
            module_globals["OPENER"] = original


if __name__ == "__main__":
    unittest.main(verbosity=2)
