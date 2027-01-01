#!/usr/bin/env python3
"""Exercise the actual publisher shell with isolated fake git/GitHub commands."""
import hashlib
import json
import os
from pathlib import Path
import runpy
import subprocess
import tempfile
import unittest

TOOLS = Path(__file__).resolve().parent
assets = runpy.run_path(str(TOOLS / "release-assets.py"))
SHA = "a" * 40
HOST = "linux-de-v2.0.17-" + SHA
ANDROID = "v1.46.537"

FAKE = r'''#!/usr/bin/env python3
import hashlib, json, os, sys
from pathlib import Path
p = Path(os.environ["FAKE_STATE"])
s = json.loads(p.read_text())
a = sys.argv[1:]
def save():
    p.write_text(json.dumps(s))
def field(name):
    return next(x.split("=", 1)[1] for x in a if x.startswith(name+"="))
def log(kind):
    s["calls"].append(kind)
    save()
if Path(sys.argv[0]).name == "git":
    if a[0] == "rev-parse": print(os.environ["GITHUB_SHA"])
    elif a[0] == "ls-remote":
        if s.get("tag_sha"): print(s["tag_sha"] + "\t" + a[2])
    elif a[0] == "push":
        assert not s.get("tag_sha")
        s["tag_sha"] = os.environ["GITHUB_SHA"]
        log("push-tag")
    elif a[0] not in ("fetch", "merge-base"): raise ValueError(a)
elif a[:2] == ["release", "view"]:
    if a[2] == "--repo":
        print(s.get("latest", "v1.46.538"))
    elif not s.get("release"): sys.exit(1)
    elif "--json" in a: print(s["release"]["id"])
elif a[:2] == ["release", "create"]:
    assert "--draft" in a and "--verify-tag" in a
    s["release"] = {"id": 123, "tag_name": a[2], "draft": True, "prerelease": "--prerelease" in a}
    log("create")
elif a[:2] == ["release", "upload"]:
    assert s["release"]["draft"] and s["release"]["tag_name"] == a[2]
    for name in a[a.index("--repo")+2:]:
        if name.startswith("--"): continue
        file = Path(name)
        data = file.read_bytes()
        s["assets"] = [x for x in s["assets"] if x["name"] != file.name]
        s["assets"].append({"name": file.name, "state": "uploaded", "size": len(data),
                            "digest": "sha256:"+hashlib.sha256(data).hexdigest()})
        if file.name == "SHA256SUMS.txt": s["manifest"] = data.decode("ascii")
    log("upload")
elif a[:2] == ["release", "download"]:
    (Path(a[a.index("--dir")+1])/"SHA256SUMS.txt").write_text(s["manifest"])
elif a[0] == "api":
    if "--method" in a:
        assert a[a.index("--method")+1] == "PATCH"
        assert a[a.index("PATCH")+1].endswith("/releases/123")
        assert s["release"]["draft"]
        assert field("tag_name") == s["release"]["tag_name"] and field("target_commitish") == os.environ["GITHUB_SHA"]
        assert field("draft") == "false"
        s["release"]["draft"] = False
        s["release"]["prerelease"] = field("prerelease") == "true"
        s["make_latest"] = field("make_latest")
        log("publish")
        print(json.dumps(s["release"]))
    elif a[1].endswith("/releases/123"): print(json.dumps(s["release"]))
    elif "/releases/123/assets?" in a[1]: print(json.dumps([s["assets"]]))
    else: raise ValueError(a)
else: raise ValueError(a)
'''


class PublisherTest(unittest.TestCase):
    def setUp(self):
        self.temp = tempfile.TemporaryDirectory()
        self.addCleanup(self.temp.cleanup)
        self.root = Path(self.temp.name)
        (self.root / "tools").symlink_to(TOOLS, target_is_directory=True)
        (self.root / "version.properties").write_text("versionName=1.46.537\nversionCode=137\n")
        (self.root / "notes.md").write_text("Notes")
        self.state = self.root / "state.json"
        self.state.write_text(json.dumps({"calls": [], "assets": []}))
        bin_dir = self.root / "bin"
        bin_dir.mkdir()
        fake = bin_dir / "git"
        fake.write_text(FAKE)
        fake.chmod(0o755)
        (bin_dir / "gh").symlink_to(fake)
        self.env = {**os.environ, "GITHUB_SHA": SHA, "GITHUB_REF": "refs/heads/main",
                    "GITHUB_REPOSITORY": "fixture/fixture", "GITHUB_RUN_NUMBER": "17",
                    "RUNNER_TEMP": str(self.root), "FAKE_STATE": str(self.state),
                    "PATH": str(bin_dir) + os.pathsep + os.environ["PATH"]}

    def stage(self, tag):
        directory = self.root / "artifacts"
        for artifact, names in assets["artifact_layout"](tag).items():
            (directory / artifact).mkdir(parents=True)
            for name in names:
                (directory / artifact / name).write_bytes(name.encode())
        self.staged = self.root / "staged"
        assets["stage"](tag, directory, self.staged)

    def invoke(self, tag):
        return subprocess.run(["bash", str(TOOLS / "publish-release.sh"), tag,
                               str(self.staged), str(self.root / "notes.md")],
                              cwd=self.root, env=self.env, capture_output=True, text=True, timeout=30)

    def read(self):
        return json.loads(self.state.read_text())

    def ok(self, result):
        self.assertEqual(result.returncode, 0, result.stdout + result.stderr)

    def test_host_published_nonlatest_exact_id_and_immutable_retry(self):
        self.stage(HOST)
        self.ok(self.invoke(HOST))
        state = self.read()
        self.assertEqual(state["calls"], ["push-tag", "create", "upload", "publish"])
        self.assertEqual(state["release"], {"id": 123, "tag_name": HOST, "draft": False, "prerelease": True})
        self.assertEqual(state["make_latest"], "false")
        self.ok(self.invoke(HOST))
        self.assertEqual(self.read()["calls"], state["calls"])
        state["assets"][0]["digest"] = "sha256:" + "0" * 64
        self.state.write_text(json.dumps(state))
        self.assertNotEqual(self.invoke(HOST).returncode, 0)
        self.assertEqual(self.read()["calls"], state["calls"])

    def test_android_release_does_not_displace_newer_latest(self):
        self.stage(ANDROID)
        self.ok(self.invoke(ANDROID))
        state = self.read()
        self.assertFalse(state["release"]["prerelease"])
        self.assertEqual(state["make_latest"], "false")

    def test_refuses_wrong_source_sha_before_write(self):
        self.stage(HOST)
        self.env["GITHUB_SHA"] = "b" * 40
        self.assertNotEqual(self.invoke(HOST).returncode, 0)
        self.assertEqual(self.read()["calls"], [])

    def test_refuses_unexpected_draft_asset_before_upload(self):
        self.stage(HOST)
        state = self.read()
        state.update(tag_sha=SHA, release={"id":123, "tag_name":HOST,"draft":True,"prerelease":True},
                     assets=[{"name":"unrelated.apk"}])
        self.state.write_text(json.dumps(state))
        self.assertNotEqual(self.invoke(HOST).returncode, 0)
        self.assertEqual(self.read()["calls"], [])


if __name__ == "__main__":
    unittest.main()
