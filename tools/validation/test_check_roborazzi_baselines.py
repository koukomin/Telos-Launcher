"""Baseline-policy fixtures; never invoke Roborazzi or render actual UI."""
import importlib.util
from pathlib import Path
import struct
import tempfile
import unittest
import zlib

spec = importlib.util.spec_from_file_location(
    "check_roborazzi_baselines", Path(__file__).with_name("check-roborazzi-baselines.py")
)
check = importlib.util.module_from_spec(spec)
spec.loader.exec_module(check)


def chunk(kind, payload):
    return struct.pack(">I", len(payload)) + kind + payload + struct.pack(">I", zlib.crc32(kind + payload))


# Tiny valid PNG fixture used exclusively for inventory/format tests.
PNG = (
    b"\x89PNG\r\n\x1a\n"
    + chunk(b"IHDR", struct.pack(">IIBBBBB", 1, 1, 8, 2, 0, 0, 0))
    + chunk(b"IDAT", zlib.compress(b"\x00\xff\xff\xff"))
    + chunk(b"IEND", b"")
)


class PolicyTest(unittest.TestCase):
    def test_exact_authoritative_names(self):
        self.assertEqual(len(check.EXPECTED), 11)
        self.assertIn("de.mm20.launcher2.ui.screenshot.SearchEmptyStateScreenshotTest.searchEmptyState_light.png", check.EXPECTED)

    def test_pr_bootstrap_only_when_both_empty(self):
        self.assertEqual(check.choose_mode("pull_request", "", set(), set()), "record")

    def test_pr_deleting_all_or_some_baselines_fails(self):
        for head in (set(), set(list(check.EXPECTED)[:-1])):
            with self.assertRaisesRegex(ValueError, "inventory mismatch"):
                check.choose_mode("pull_request", "", check.EXPECTED, head)

    def test_pr_installing_complete_baselines_verifies(self):
        self.assertEqual(check.choose_mode("pull_request", "", set(), check.EXPECTED), "verify")

    def test_pr_with_complete_baselines_verifies_even_with_record_input(self):
        self.assertEqual(check.choose_mode("pull_request", "record", check.EXPECTED, check.EXPECTED), "verify")

    def test_manual_modes(self):
        self.assertEqual(check.choose_mode("workflow_dispatch", "record", set(), set()), "record")
        self.assertEqual(check.choose_mode("workflow_dispatch", "verify", set(), check.EXPECTED), "verify")
        with self.assertRaises(ValueError):
            check.choose_mode("workflow_dispatch", "verify", set(), set())
        with self.assertRaises(ValueError):
            check.choose_mode("workflow_dispatch", "other", set(), set())

    def test_extra_or_comparison_png_fails(self):
        with self.assertRaisesRegex(ValueError, "extra"):
            check.require_expected(check.EXPECTED | {"sample_compare.png"})

    def test_prepare_record_removes_only_known_stale_images(self):
        with tempfile.TemporaryDirectory() as temp:
            path = Path(temp)
            (path / next(iter(check.EXPECTED))).write_bytes(PNG)
            check.prepare_record(path)
            self.assertEqual(check.inventory(path), set())
            unknown = path / "unrelated.png"
            unknown.write_bytes(PNG)
            with self.assertRaises(ValueError):
                check.prepare_record(path)
            self.assertTrue(unknown.exists())

    def test_full_png_inventory(self):
        with tempfile.TemporaryDirectory() as temp:
            path = Path(temp)
            for name in check.EXPECTED:
                (path / name).write_bytes(PNG)
            check.validate_baselines(path)
            (path / "nested").mkdir()
            with self.assertRaises(ValueError):
                check.validate_baselines(path)

    def test_png_corruption(self):
        with tempfile.TemporaryDirectory() as temp:
            path = Path(temp) / "fixture.png"
            for bad in (b"", PNG[:-1], PNG[:42] + b"bad" + PNG[45:],
                        PNG[:33] + chunk(b"IDAT", b"not zlib") + chunk(b"IEND", b"")):
                path.write_bytes(bad)
                with self.assertRaises(ValueError):
                    check.validate_png(path)

    def test_test_result_report_exact_methods_and_skips(self):
        with tempfile.TemporaryDirectory() as temp:
            path = Path(temp)
            for cls, methods in check.CASES.items():
                qualified = check.PREFIX + cls
                cases = "".join(f'<testcase classname="{qualified}" name="{m}"/>' for m in methods)
                (path / f"TEST-{qualified}.xml").write_text("<testsuite>" + cases + "</testsuite>")
            check.validate_executed_tests(path)
            qualified = check.PREFIX + "SearchEmptyStateScreenshotTest"
            file = path / f"TEST-{qualified}.xml"
            file.write_text(file.read_text().replace("/>", "><skipped/></testcase>", 1))
            with self.assertRaisesRegex(ValueError, "not successful"):
                check.validate_executed_tests(path)
            file.unlink()
            with self.assertRaises(OSError):
                check.validate_executed_tests(path)


if __name__ == "__main__":
    unittest.main()
