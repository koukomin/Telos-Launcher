"""Regression tests for the explicit desktop x86_64 Shizuku validation path."""
import importlib.util
from pathlib import Path
import struct
import tempfile
import unittest
from zipfile import ZipFile

spec = importlib.util.spec_from_file_location(
    "shizuku_native_check", Path(__file__).with_name("release-shizuku-native-check.py")
)
check = importlib.util.module_from_spec(spec)
spec.loader.exec_module(check)


class ShizukuDesktopAbiTest(unittest.TestCase):
    def apk(self, directory, machine=62, omitted=None):
        data = bytearray(64)
        data[:6] = b"\x7fELF\x02\x01"
        struct.pack_into("<H", data, 18, machine)
        path = Path(directory) / "test.apk"
        with ZipFile(path, "w") as archive:
            for library in ("libadb.so", "librish.so", "libshizuku.so"):
                if library != omitted:
                    archive.writestr(f"lib/x86_64/{library}", data)
        return path

    def test_explicit_x86_64(self):
        with tempfile.TemporaryDirectory() as directory:
            apk = self.apk(directory)
            check.check_apk(apk, allow_x86_64=True)
            with self.assertRaises(AssertionError):
                check.check_apk(apk)

    def test_rejects_arm_disguised_as_x86_64(self):
        with tempfile.TemporaryDirectory() as directory:
            with self.assertRaises(AssertionError):
                check.check_apk(self.apk(directory, machine=183), allow_x86_64=True)

    def test_missing_native_library_fails(self):
        with tempfile.TemporaryDirectory() as directory:
            with self.assertRaises(AssertionError):
                check.check_apk(self.apk(directory, omitted="libadb.so"), allow_x86_64=True)


if __name__ == "__main__":
    unittest.main()
