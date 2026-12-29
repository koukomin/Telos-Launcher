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


def elf64(machine, loads=((0, 0, 16384),)):
    """Build an ELF64 header followed by PT_LOAD headers given as (offset, vaddr, align)."""
    size = 64 + 56 * len(loads)
    data = bytearray(size)
    data[:6] = b"\x7fELF\x02\x01"
    struct.pack_into("<H", data, 18, machine)
    struct.pack_into("<Q", data, 32, 64)
    struct.pack_into("<HH", data, 54, 56, len(loads))
    for i, (offset, vaddr, align) in enumerate(loads):
        struct.pack_into("<IIQQQQQQ", data, 64 + 56 * i, 1, 5, offset, vaddr, vaddr, size, size, align)
    return bytes(data)


class ShizukuDesktopAbiTest(unittest.TestCase):
    def apk(self, directory, machine=62, omitted=None, loads=((0, 0, 16384),), extra=()):
        data = elf64(machine, loads)
        path = Path(directory) / "test.apk"
        with ZipFile(path, "w") as archive:
            for library in ("libadb.so", "librish.so", "libshizuku.so"):
                if library != omitted:
                    archive.writestr(f"lib/x86_64/{library}", data)
            for name in extra:
                archive.writestr(name, b"payload")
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

    def test_x86_64_without_load_segments_fails(self):
        with tempfile.TemporaryDirectory() as directory:
            with self.assertRaises(AssertionError):
                check.check_apk(self.apk(directory, loads=()), allow_x86_64=True)

    def test_x86_64_4k_aligned_load_fails(self):
        with tempfile.TemporaryDirectory() as directory:
            with self.assertRaises(AssertionError):
                check.check_apk(self.apk(directory, loads=((0, 0, 4096),)), allow_x86_64=True)
            with self.assertRaises(AssertionError):
                check.check_apk(self.apk(directory, loads=((4096, 0, 16384),)), allow_x86_64=True)

    def test_x86_64_rejects_arm64_daemon_asset(self):
        with tempfile.TemporaryDirectory() as directory:
            apk = self.apk(directory, extra=("assets/arm64-v8a/appopsnextd",))
            with self.assertRaises(AssertionError):
                check.check_apk(apk, allow_x86_64=True)


if __name__ == "__main__":
    unittest.main()
