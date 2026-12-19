import unittest

from prepare import translation_keys


class TranslationKeysTest(unittest.TestCase):
    def test_follow_aliases_without_generating_duplicate_overrides(self):
        strings = {
            "apply": {"text": "Apply"},
            "alias": {"text": "@string/apply"},
            "wallpaper": {"text": "@string/alias"},
            "system": {"text": "@android:string/ok"},
            "literal": {"text": r"\@string/apply"},
        }
        self.assertEqual(
            translation_keys({"wallpaper", "system", "literal", "other_module"}, strings),
            {"apply", "literal"},
        )

    def test_reject_cycles(self):
        with self.assertRaisesRegex(ValueError, "Circular"):
            translation_keys({"a"}, {"a": {"text": "@string/b"}, "b": {"text": "@string/a"}})
