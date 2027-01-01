#!/usr/bin/env python3
"""Unit tests for the same-run release inventory and fail-closed publication gate."""
import hashlib
from pathlib import Path
import runpy
import tempfile
import unittest
from unittest.mock import patch
from zipfile import ZipFile

assets = runpy.run_path(str(Path(__file__).with_name("release-assets.py")))
TAG = "v1.46.537"
VERSION = TAG[1:]
DESKTOP_VERSION = "2.0.17"
DESKTOP = f"desktop-v{DESKTOP_VERSION}-" + "a" * 40
LINUX = f"linux-de-v{DESKTOP_VERSION}-" + "b" * 40
MANIFEST = assets["MANIFEST"]
SIGNER = assets["SIGNER_SHA256"]


def fixture(root, tag=TAG):
    root.mkdir()
    for artifact, names in assets["artifact_layout"](tag).items():
        directory = root / artifact
        directory.mkdir()
        for name in names:
            (directory / name).write_bytes(name.encode())


def manifest_for(tag):
    return "".join(f"{hashlib.sha256(n.encode()).hexdigest()}  {n}\n"
                   for n in sorted(assets["expected_files"](tag))).encode()


def remote_assets(tag, manifest):
    entries = [
        {"name": name, "state": "uploaded", "size": len(name),
         "digest": "sha256:" + hashlib.sha256(name.encode()).hexdigest()}
        for name in sorted(assets["expected_files"](tag))
    ]
    entries.append({"name": MANIFEST, "state": "uploaded", "size": len(manifest),
                    "digest": "sha256:" + hashlib.sha256(manifest).hexdigest()})
    return entries


def signer_output(signer=SIGNER):
    return ("Verified using v1 scheme (JAR signing): false\n"
            "Verified using v2 scheme (APK Signature Scheme v2): true\n"
            "Verified using v3 scheme (APK Signature Scheme v3): true\n"
            "Verified using v4 scheme (APK Signature Scheme v4): true\n"
            "Number of signers: 1\n"
            f"V3.0 Signer: certificate SHA-256 digest: {signer}\n")


class ReleaseAssetsTest(unittest.TestCase):
    def test_exact_inventory(self):
        names = assets["expected_files"](TAG)
        self.assertEqual(len(names), 6)
        for abi in ("arm64-v8a", "armeabi-v7a", "x86_64"):
            self.assertIn(f"telos-{abi}.apk", names)
            self.assertIn(f"telos-{abi}.apk.idsig", names)
        desktop = assets["expected_files"](DESKTOP)
        self.assertEqual(len(desktop), 10)
        self.assertTrue(names.isdisjoint(desktop))
        for arch in ("x64", "arm64"):
            for name in (
                f"telos-android-vm-linux-{arch}-{DESKTOP_VERSION}.AppImage",
                f"telos-android-vm-linux-{arch}-{DESKTOP_VERSION}-portable.tar.gz",
                f"telos-android-vm-win-{arch}-{DESKTOP_VERSION}-portable.zip",
                f"telos-android-vm-win-{arch}-{DESKTOP_VERSION}-setup.exe",
                f"telos-android-vm-osx-{arch}-{DESKTOP_VERSION}.dmg",
            ):
                self.assertIn(name, desktop)
        self.assertEqual(assets["expected_files"](LINUX), {f"telos-linux-de-{DESKTOP_VERSION}-linux.tar.gz"})
        with self.assertRaises(ValueError):
            assets["expected_files"]("main")

    def test_independent_tags_and_inventories(self):
        for tag in (TAG, DESKTOP, LINUX):
            with self.subTest(tag=tag), tempfile.TemporaryDirectory() as work:
                root = Path(work)
                fixture(root / "artifacts", tag)
                assets["stage"](tag, root / "artifacts", root / "staged")
                manifest = (root / "staged" / MANIFEST).read_bytes()
                assets["verify_remote"](tag, manifest, remote_assets(tag, manifest))
                for other in (TAG, DESKTOP, LINUX):
                    if tag != other:
                        with self.assertRaises(ValueError):
                            assets["parse_manifest"](other, manifest)
        for tag in ("desktop-v2.0.17", "desktop-v2.0.0-" + "a" * 40,
                    "desktop-v2.0.65535-" + "a" * 40,
                    "desktop-v1.46.537-" + "a" * 40, "linux-de-v2.0.17-HEAD"):
            with self.assertRaises(ValueError):
                assets["expected_files"](tag)

    def test_stage_and_manifest(self):
        with tempfile.TemporaryDirectory() as work:
            root = Path(work)
            fixture(root / "artifacts")
            assets["stage"](TAG, root / "artifacts", root / "staged")
            manifest = (root / "staged" / MANIFEST).read_bytes()
            self.assertEqual(manifest, manifest_for(TAG))
            sizes = {p.name: p.stat().st_size for p in (root / "staged").iterdir()}
            assets["verify_remote"](TAG, manifest, remote_assets(TAG, manifest), sizes)
            (root / "staged" / "telos-arm64-v8a.apk").write_bytes(b"corrupted")
            with self.assertRaisesRegex(ValueError, "Checksum mismatch"):
                assets["verify_local"](TAG, root / "staged")

    def test_stage_rejects_missing_empty_misplaced_and_extra(self):
        for kind in ("missing", "empty", "wrong-version", "extra", "misplaced"):
            with self.subTest(kind=kind), tempfile.TemporaryDirectory() as work:
                root = Path(work)
                fixture(root / "artifacts", DESKTOP)
                directory = root / "artifacts" / "telos-desktop-linux-arm64"
                path = directory / f"telos-android-vm-linux-arm64-{DESKTOP_VERSION}.AppImage"
                if kind == "missing":
                    path.unlink()
                elif kind == "empty":
                    path.write_bytes(b"")
                elif kind == "wrong-version":
                    path.rename(directory / path.name.replace(DESKTOP_VERSION, "2.0.16"))
                elif kind == "extra":
                    (directory / "unexpected.bin").write_bytes(b"extra")
                else:
                    path.rename(root / "artifacts" / "telos-desktop-linux-x64" / path.name)
                with self.assertRaises(ValueError):
                    assets["stage"](DESKTOP, root / "artifacts", root / "staged")
                self.assertFalse((root / "staged").exists())

    def test_manifest_rejects_incomplete_duplicate_and_untrusted_paths(self):
        manifest = manifest_for(TAG)
        first = manifest.splitlines(keepends=True)[0]
        for invalid in (
            manifest[len(first):],
            manifest + first,
            manifest + b"0" * 64 + b"  ../../secret\n",
            manifest + b"0" * 64 + b"  SHA256SUMS.txt\n",
        ):
            with self.subTest(invalid=invalid[-100:]), self.assertRaises(ValueError):
                assets["parse_manifest"](TAG, invalid)

    def test_uploaded_inventory_and_checksum_gate(self):
        manifest = manifest_for(TAG)
        assets["verify_remote"](TAG, manifest, remote_assets(TAG, manifest))
        for kind in ("missing", "extra", "duplicate", "empty", "partial", "sha", "no-digest", "manifest"):
            with self.subTest(kind=kind):
                remote = remote_assets(TAG, manifest)
                if kind == "missing":
                    remote.pop()
                elif kind == "extra":
                    remote.append(dict(remote[0], name="old-version.apk"))
                elif kind == "duplicate":
                    remote.append(remote[0])
                elif kind == "empty":
                    remote[0]["size"] = 0
                elif kind == "partial":
                    remote[0]["state"] = "starter"
                elif kind == "sha":
                    remote[0]["digest"] = "sha256:" + "0" * 64
                elif kind == "no-digest":
                    remote[0]["digest"] = None
                else:
                    remote[-1]["size"] -= 1
                with self.assertRaises(ValueError):
                    assets["verify_remote"](TAG, manifest, remote)

    def test_retry_only_missing_or_mismatched_draft_assets(self):
        with tempfile.TemporaryDirectory() as work:
            root = Path(work)
            fixture(root / "artifacts")
            assets["stage"](TAG, root / "artifacts", root / "staged")
            manifest = (root / "staged" / MANIFEST).read_bytes()
            remote = remote_assets(TAG, manifest)
            self.assertEqual(assets["pending_uploads"](TAG, root / "staged", remote), [])
            lost = remote.pop()
            remote[0]["digest"] = "sha256:" + "0" * 64
            self.assertEqual(assets["pending_uploads"](TAG, root / "staged", remote),
                             sorted([lost["name"], remote[0]["name"]]))
            remote.append({"name": "unrelated-package"})
            with self.assertRaises(ValueError):
                assets["pending_uploads"](TAG, root / "staged", remote)

    def test_apk_signature_requires_real_v4_and_existing_signer(self):
        output = signer_output()
        assets["verify_signer_output"](output)
        for invalid in (
            output.replace("v4): true", "v4): false"),
            output.replace("v3): true", "v3): false"),
            output.replace("v2): true", "v2): false"),
            signer_output("0" * 64),
            output.replace("Number of signers: 1", "Number of signers: 2"),
        ):
            with self.assertRaises(ValueError):
                assets["verify_signer_output"](invalid)

    def test_apk_gate_checks_abi_package_and_sidecar_option(self):
        # Mock SDK tools only: actual APK contents are ZIPs and checked here.
        with tempfile.TemporaryDirectory() as work:
            root = Path(work)
            for abi in assets["ABIS"]:
                apk = root / f"telos-{abi}.apk"
                with ZipFile(apk, "w") as archive:
                    archive.writestr(f"lib/{abi}/libexample.so", b"fixture")
                (root / f"{apk.name}.idsig").write_bytes(b"fixture")

            calls = []
            def fake_tool(command):
                calls.append(command)
                if command[0].name == "apksigner":
                    return signer_output()
                return (f"package: name='com.dimitris.telos.release' "
                        f"versionCode='123' versionName='{VERSION}'\n")

            with patch.dict(assets["verify_apks"].__globals__, {"run_tool": fake_tool}), \
                    patch("subprocess.run") as zipalign:
                assets["verify_apks"](TAG, root, root, 123)
                self.assertEqual(zipalign.call_count, 3)
                for command in calls[::2]:
                    self.assertIn("--v4-signature-file", command)
                    self.assertEqual(command[-2].name, command[-1].name + ".idsig")
                with self.assertRaisesRegex(ValueError, "package or version mismatch"):
                    assets["verify_apks"](TAG, root, root, 124)
                with ZipFile(root / "telos-arm64-v8a.apk", "w") as archive:
                    archive.writestr("lib/x86_64/libexample.so", b"wrong")
                with self.assertRaisesRegex(ValueError, "ABI mismatch"):
                    assets["verify_apks"](TAG, root, root, 123)


if __name__ == "__main__":
    unittest.main()
