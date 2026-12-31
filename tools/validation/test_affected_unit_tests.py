"""Regression coverage for flavored versus unflavored Android test tasks."""
import importlib.util
from pathlib import Path
import tempfile
import unittest

SPEC = importlib.util.spec_from_file_location(
    "affected_unit_tests", Path(__file__).with_name("affected-unit-tests.py")
)
SELECTOR = importlib.util.module_from_spec(SPEC)
SPEC.loader.exec_module(SELECTOR)


class UnitTestTaskTest(unittest.TestCase):
    def task(self, script):
        with tempfile.TemporaryDirectory() as directory:
            root = Path(directory)
            (root / "build.gradle.kts").write_text(script, encoding="utf-8")
            return SELECTOR.unit_test_task(directory).split(":")[-1]

    def test_unflavored_android_library(self):
        self.assertEqual(self.task('plugins { id("telos.android.library") }'), "testDebugUnitTest")

    def test_compose_convention(self):
        self.assertEqual(self.task('plugins { id("telos.android.library.compose") }'), "testDefaultDebugUnitTest")

    def test_explicit_default_flavor(self):
        script = 'plugins { id("telos.android.library") }\nandroid { productFlavors { create("default") {} } }'
        self.assertEqual(self.task(script), "testDefaultDebugUnitTest")

    def test_unknown_flavor_requires_explicit_selection(self):
        script = 'plugins { id("telos.android.library") }\nandroid { productFlavors { create("other") {} } }'
        with self.assertRaises(ValueError):
            self.task(script)
