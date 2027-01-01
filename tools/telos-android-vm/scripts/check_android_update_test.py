#!/usr/bin/env python3
"""Offline regression fixtures for both archived-image audit entrypoints."""
import contextlib
import importlib.util
import io
import json
from pathlib import Path
import tempfile
import unittest
from unittest.mock import patch

ROOT = Path(__file__).resolve().parents[2]
SCRIPTS = [ROOT / "telos-android-vm/scripts/check_android_update.py",
           ROOT / "windows-android-vm/scripts/check_android_update.py"]
PIN = "Bliss-v16.9.7-x86_64-OFFICIAL-foss-20241011"
NEXT = "Bliss-v16.9.8-x86_64-OFFICIAL-foss-20241101"
HASH = "735cb962ec6bd92b62eb82a812831a38d79a0dfdf12b7973d2d0f7ab001ba68e"


def load(path):
    spec = importlib.util.spec_from_file_location(path.parent.parent.name, path)
    module = importlib.util.module_from_spec(spec)
    spec.loader.exec_module(module)
    return module


def link(name):
    return "https://sourceforge.net/projects/blissos-x86/files/Official/BlissOS16/FOSS/Generic/" + name + ".iso/download"


def item(title, url):
    return f"<item><title><![CDATA[{title}.iso]]></title><link>{url}</link></item>"


def feed(*entries):
    return "<rss><channel>" + "".join(entries) + "</channel></rss>"


class AuditFixtures(unittest.TestCase):
    def test_checked_in_locks_match_reviewed_host_pin(self):
        for path in SCRIPTS:
            with self.subTest(path=path):
                data = json.loads((path.parent.parent / "android.lock.json").read_text(encoding="utf-8"))
                channels = data["channels"]
                stable = channels.get("x86_64", channels)["stable"]
                self.assertEqual(stable["id"], PIN)
                self.assertEqual(stable["version"], "16.9.7")
                self.assertEqual(stable["sha256"], HASH)
                self.assertIn(stable["url"], (link(PIN), load(path).DOWNLOAD + PIN + ".iso"))
        host = (ROOT / "telos-android-vm/src/TelosAndroidVm/VmImagePolicy.cs").read_text(encoding="utf-8")
        self.assertIn(f'ArchiveId = "{PIN}"', host)
        self.assertIn(f'ArchiveVersion = "16.9.7"', host)
        self.assertIn(f'ArchiveSha256 = "{HASH}"', host)

    def test_exact_filename_and_source(self):
        for path in SCRIPTS:
            with self.subTest(path=path):
                mod = load(path)
                self.assertEqual(mod.parse_latest_iso(feed(item(PIN, link(PIN))))["id"], PIN)
                self.assertEqual(mod.parse_latest_iso(feed(item(PIN, link(PIN)), item(NEXT, link(NEXT))))["id"], NEXT)
                self.assertIsNone(mod.parse_latest_iso(feed(item(NEXT, link(PIN)))))
                self.assertIsNone(mod.parse_latest_iso(feed(item(PIN, link(PIN).replace("sourceforge.net", "sourceforge.net.example.invalid")))))
                self.assertIsNone(mod.parse_latest_iso(feed(item(PIN, link(PIN) + "?x=1"))))
                self.assertIsNone(mod.parse_latest_iso(feed(item(PIN.replace("20241011", "20999999"), link(PIN.replace("20241011", "20999999"))))))
                with self.assertRaises(ValueError):
                    mod.parse_latest_iso("<!DOCTYPE rss [<!ENTITY x 'bad'>]>" + feed(item(PIN, link(PIN))))
                self.assertTrue(mod.is_official_https("https://mirror.dl.sourceforge.net/project/a"))
                self.assertFalse(mod.is_official_https("http" + "://sourceforge.net/project/a"))
                self.assertFalse(mod.is_official_https("https://sourceforge.net.example.invalid/project/a"))
                self.assertFalse(mod.is_official_https("https://user@sourceforge.net/project/a"))
                self.assertFalse(mod.is_official_https("https://sourceforge.net:8443/project/a"))

    def test_exact_sidecar_and_bounded_fetch(self):
        for path in SCRIPTS:
            with self.subTest(path=path):
                mod = load(path)
                filename = PIN + ".iso"
                self.assertEqual(mod.parse_checksum(HASH.upper() + "  *" + filename + "\n", filename), HASH)
                for bad in [HASH, HASH + "  another.iso", HASH + "  " + filename + "\n" + HASH + "  " + filename,
                            "HTML " + HASH + " " + filename]:
                    with self.assertRaises(ValueError):
                        mod.parse_checksum(bad, filename)
                class Response(io.BytesIO):
                    def __enter__(self):
                        return self
                    def __exit__(self, *exc):
                        self.close()
                with patch.object(mod.urllib.request, "build_opener") as opener:
                    opener.return_value.open.return_value = Response(b"12345")
                    with self.assertRaises(ValueError):
                        mod.fetch(mod.RSS_STABLE, 4)

    def test_review_only_never_mutates_lock(self):
        for path in SCRIPTS:
            with self.subTest(path=path), tempfile.TemporaryDirectory() as work:
                mod = load(path)
                lock = Path(work) / "android.lock.json"
                stable = {"id": PIN, "version": "16.9.7", "url": link(PIN), "sha256": HASH}
                channels = {"x86_64": {"stable": stable}} if "telos-android-vm" in str(path) else {"stable": stable}
                lock.write_text(json.dumps({"channels": channels}), encoding="utf-8")
                prior = lock.read_bytes()
                cases = [
                    (PIN, HASH + "  " + PIN + ".iso", 0, "matches the lock"),
                    (NEXT, "a" * 64 + "  " + NEXT + ".iso", 0, "manual source/code/lock review"),
                    (NEXT, HASH + "  " + PIN + ".iso", 1, "Kept the reviewed lock unchanged"),
                ]
                for name, checksum, code, message in cases:
                    out = io.StringIO()
                    with patch.object(mod, "LOCK_FILE", lock), patch.object(mod, "fetch", side_effect=[feed(item(name, link(name))), checksum]), contextlib.redirect_stdout(out):
                        self.assertEqual(mod.main(), code)
                    self.assertIn(message, out.getvalue())
                    self.assertEqual(lock.read_bytes(), prior)


if __name__ == "__main__":
    unittest.main()
