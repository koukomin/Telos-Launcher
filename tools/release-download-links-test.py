#!/usr/bin/env python3
import hashlib
import json
from pathlib import Path
import runpy
import unittest
from unittest.mock import patch

links = runpy.run_path(str(Path(__file__).with_name("release-download-links.py")))
A = "a" * 40
B = "b" * 40
TAG = "desktop-v2.0.17-" + A
REPO = "koukomin/Telos-Launcher"


class DownloadLinksTest(unittest.TestCase):
    def test_select_independent_verified_source_tags_in_numeric_order(self):
        older = "desktop-v2.0.9-" + B
        refs = "\n".join([f"{A} refs/tags/{TAG}", f"{B} refs/tags/{older}",
                          f"{A} refs/tags/desktop-v2.0.18-{B}",
                          f"{A} refs/tags/v1.46.537",
                          f"{A} refs/tags/linux-de-v2.0.19-{A}"])
        self.assertEqual(links["candidates"](refs, "desktop"), [TAG, older])

    def test_verified_manifest_and_release_metadata(self):
        names = sorted(links["assets"]["expected_files"](TAG))
        manifest = "".join(f"{hashlib.sha256(n.encode()).hexdigest()}  {n}\n" for n in names).encode()
        entries = [{"name": n, "state": "uploaded", "size": len(n),
                    "digest": "sha256:" + hashlib.sha256(n.encode()).hexdigest()} for n in names]
        entries += [{"name": "SHA256SUMS.txt", "state": "uploaded", "size": len(manifest),
                     "digest": "sha256:" + hashlib.sha256(manifest).hexdigest()}]
        meta = {"id": 123, "tag_name": TAG, "draft": False, "prerelease": True}
        def fixture(metadata, remote):
            return [json.dumps(metadata).encode(), manifest, json.dumps([remote]).encode()]
        with patch.dict(links["verified_release"].__globals__, {"run": unittest.mock.Mock(side_effect=fixture(meta, entries))}):
            self.assertEqual(links["verified_release"](REPO, TAG), TAG)
        for bad_meta, bad_remote in ((dict(meta, draft=True), entries), (dict(meta, prerelease=False), entries),
                                     (dict(meta, tag_name="v1.46.1"), entries), (meta, entries[:-1])):
            with patch.dict(links["verified_release"].__globals__, {"run": unittest.mock.Mock(side_effect=fixture(bad_meta, bad_remote))}):
                with self.assertRaises(ValueError):
                    links["verified_release"](REPO, TAG)

    def test_discovery_skips_incomplete_newer_draft(self):
        older = "desktop-v2.0.9-" + B
        refs = f"{A} refs/tags/{TAG}\n{B} refs/tags/{older}\n".encode()
        with patch.dict(links["discover"].__globals__, {
                "run": unittest.mock.Mock(return_value=refs),
                "verified_release": unittest.mock.Mock(side_effect=[ValueError("incomplete"), older])}):
            self.assertEqual(links["discover"](REPO, "desktop"), older)

    def test_fallback_does_not_invent_asset_links(self):
        text = links["render"](REPO, {})
        self.assertNotIn("/download/", text)
        self.assertIn("no verified independent package", text)
        text = links["render"](REPO, {"desktop": TAG})
        for name in links["assets"]["expected_files"](TAG):
            self.assertIn(f"/download/{TAG}/{name}", text)
        self.assertNotIn("telos-linux-de-2.", text)


if __name__ == "__main__":
    unittest.main()
