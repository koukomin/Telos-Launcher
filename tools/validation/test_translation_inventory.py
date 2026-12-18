import sys
import unittest
from pathlib import Path
from unittest.mock import patch

with patch.object(sys, "path", [str(Path(__file__).resolve().parents[1] / "translations"), *sys.path]):
    from prepare import translation_targets


class TranslationInventoryTest(unittest.TestCase):
    def test_surfaced_alias_checks_existing_target_once(self):
        strings = {
            "cal_cancel": {"text": "@string/cancel"},
            "cancel": {"text": "@string/hc_cancel"},
            "hc_cancel": {"text": "Cancel"},
            "ok": {"text": "@android:string/ok"},
            "literal": {"text": r"\@string/title"},
        }
        self.assertEqual(
            translation_targets({"cal_cancel", "cancel", "ok", "literal"}, strings),
            {"hc_cancel", "literal"},
        )

    def test_cycle_is_reported(self):
        with self.assertRaisesRegex(ValueError, "Cyclic"):
            translation_targets({"a"}, {"a": {"text": "@string/b"}, "b": {"text": "@string/a"}})
