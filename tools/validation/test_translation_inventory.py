import sys
import unittest
from pathlib import Path
from unittest.mock import patch

with patch.object(sys, "path", [str(Path(__file__).resolve().parents[1] / "translations"), *sys.path]):
    from prepare import translation_keys


class TranslationInventoryTest(unittest.TestCase):
    def test_new_aliases_inventory_the_target_once(self):
        sources = {
            "new": {"text": "@string/intermediate"},
            "intermediate": {"text": "@string/existing"},
            "existing": {"text": "Apply"},
            "ok": {"text": "@android:string/ok"},
            "literal": {"text": r"\@string/existing"},
        }
        self.assertEqual(
            translation_keys({"new", "intermediate", "ok", "literal"}, sources),
            {"existing", "literal"},
        )

    def test_circular_reference_is_reported(self):
        sources = {"a": {"text": "@string/b"}, "b": {"text": "@string/a"}}
        with self.assertRaisesRegex(ValueError, "Circular string alias"):
            translation_keys({"a"}, sources)
